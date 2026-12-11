package com.beenexus.features.macro

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.beenexus.appContainer
import com.beenexus.core.common.BssReading
import com.beenexus.core.common.ScreenshotParser
import com.beenexus.core.database.ScreenSampleEntity
import com.beenexus.core.models.DataSource
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.features.autoimport.domain.AutoMetrics
import com.beenexus.features.macro.domain.CalPoint
import com.beenexus.features.macro.domain.MacroBrain
import com.beenexus.features.macro.domain.MacroConfig
import com.beenexus.features.macro.domain.MacroMode
import com.beenexus.features.macro.domain.Move
import com.beenexus.features.macro.domain.NPoint
import com.beenexus.features.macro.domain.Patterns
import com.beenexus.features.macro.domain.RouteAction
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.min

/**
 * BEE NEXUS MACRO — макрос через «Спец. возможности» Android.
 *
 * Делает то же, что игрок пальцами: жесты джойстика, тапы для взмахов инструментом, кнопку Make Honey.
 * Для решений читает HUD (мёд, рюкзак) со снимка экрана. В память или клиент Roblox не вмешивается.
 * Нажимает только когда на экране Roblox; стоп — кнопкой на панели, в приложении или громкостью вниз.
 * Разработчик Bee Swarm Simulator разрешает макросы для сбора и фарма (в отличие от эксплойтов).
 */
class MacroAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    @Volatile private var foreground: String? = null
    private var recognizer: TextRecognizer? = null
    private var sessionId: Long? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        MacroRuntime.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            if (pkg != packageName && !pkg.startsWith("com.android.systemui")) foreground = pkg
        }
    }

    override fun onInterrupt() {
        stopMacro("прервано системой")
    }

    /** Аварийная остановка кнопкой громкости вниз. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (job?.isActive == true && event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && event.action == KeyEvent.ACTION_DOWN) {
            stopMacro("кнопка громкости")
            return true
        }
        return false
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        recognizer?.close()
        recognizer = null
        MacroRuntime.detach()
        super.onDestroy()
    }

    fun startMacro(request: MacroRequest) {
        job?.cancel()
        job = scope.launch {
            MacroRuntime.update { it.copy(running = true, cycles = 0, startedAt = System.currentTimeMillis()) }
            try {
                when (request) {
                    is MacroRequest.Run -> runMacro(request)
                    is MacroRequest.TestRoute -> testRoute(request)
                }
            } catch (e: CancellationException) {
                // штатная остановка
            } catch (e: Exception) {
                MacroRuntime.log("Ошибка: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                withContext(NonCancellable) { finishSession() }
                MacroRuntime.update { it.copy(running = false, phase = MacroPhase.IDLE) }
            }
        }
    }

    fun stopMacro(reason: String) {
        if (job?.isActive == true) MacroRuntime.log("Стоп: $reason")
        job?.cancel()
        job = null
    }

    // ------------------------------------------------------------------ сценарии

    private suspend fun config(): MacroConfig = appContainer.settings.macroConfig.first()

    private suspend fun runMacro(req: MacroRequest.Run) {
        val cfg = config()
        if (cfg.missingPoints.isNotEmpty()) {
            MacroRuntime.log("Не откалиброваны точки: ${cfg.missingPoints.joinToString { it.title }}")
            return
        }
        val field = chooseField(cfg)
        if (cfg.mode == MacroMode.FULL && (field == null || cfg.route(field) == null)) {
            MacroRuntime.log("Нет маршрута к полю — задай его в разделе «Маршруты»")
            return
        }
        if (cfg.mode == MacroMode.FULL && cfg.returnRoute(field!!) == null) {
            MacroRuntime.log("Маршрут с пушкой: задай отдельный путь «поле → улей»")
            return
        }
        MacroRuntime.update { it.copy(fieldId = field) }
        MacroRuntime.log("Старт: ${cfg.mode.title}, поле ${GameCatalog.field(field)?.name ?: "текущее"}, узор ${cfg.pattern.title}")
        waitForRoblox()
        val first = readHud()
        sessionId = appContainer.sessions.start(field, first?.honey, null)

        if (req.startAtHive && cfg.mode == MacroMode.FULL) travel(cfg, field!!, toField = true)
        else placeSprinklers(cfg)

        while (coroutineContext.isActive) {
            val decision = gather(cfg)
            if (decision is MacroBrain.GatherDecision.Stop) { MacroRuntime.log("Стоп: ${decision.reason}"); return }
            if (cfg.mode == MacroMode.GATHER_ONLY) continue
            MacroRuntime.log("Конвертация: ${(decision as MacroBrain.GatherDecision.Convert).reason}")
            val currentField = MacroRuntime.state.value.fieldId ?: field!!
            travel(cfg, currentField, toField = false)
            if (!convert(cfg)) return
            MacroRuntime.update { it.copy(cycles = it.cycles + 1) }
            // Поле на следующий круг: Adaptive AI мог выбрать другое (маршрут должен быть задан).
            val next = chooseField(cfg)?.takeIf { cfg.route(it) != null } ?: currentField
            if (next != currentField) MacroRuntime.log("Adaptive AI: меняю поле на ${GameCatalog.field(next)?.name}")
            MacroRuntime.update { it.copy(fieldId = next) }
            travel(cfg, next, toField = true)
        }
    }

    private suspend fun testRoute(req: MacroRequest.TestRoute) {
        val cfg = config()
        val moves = if (req.back) cfg.returnRoute(req.fieldId) else cfg.route(req.fieldId)
        if (moves == null) { MacroRuntime.log("Маршрут не задан"); return }
        if (CalPoint.JOYSTICK !in cfg.points) { MacroRuntime.log("Не откалиброван джойстик"); return }
        MacroRuntime.log("Тест маршрута ${if (req.back) "поле → улей" else "улей → поле"}: ${GameCatalog.field(req.fieldId)?.name}")
        waitForRoblox()
        MacroRuntime.update { it.copy(phase = MacroPhase.TEST) }
        moves.forEach { runMove(cfg, it, taps = false) }
        MacroRuntime.log("Тест завершён")
    }

    private fun chooseField(cfg: MacroConfig): String? {
        cfg.fixedField?.let { return it }
        val adaptive = appContainer.state.snapshot.value.adaptive?.open?.map { it.field.id }.orEmpty()
        return adaptive.firstOrNull { cfg.route(it) != null } ?: cfg.routes.keys.firstOrNull()
    }

    /** Сбор по узору до решения: конвертировать или остановиться. */
    private suspend fun gather(cfg: MacroConfig): MacroBrain.GatherDecision {
        MacroRuntime.update { it.copy(phase = MacroPhase.GATHER) }
        val start = System.currentTimeMillis()
        var lastRead = 0L
        var missed = 0
        val pattern = Patterns.build(cfg.pattern, cfg.size)
        while (coroutineContext.isActive) {
            for (move in pattern) {
                runMove(cfg, move, taps = true)
                if (System.currentTimeMillis() - lastRead >= HUD_INTERVAL_MS) {
                    lastRead = System.currentTimeMillis()
                    val r = readHud()
                    missed = if (r?.capacity != null) 0 else missed + 1
                    val d = MacroBrain.afterGatherStep(MacroRuntime.state.value.fill, missed, System.currentTimeMillis() - start, cfg)
                    if (d !is MacroBrain.GatherDecision.Continue) return d
                }
            }
        }
        return MacroBrain.GatherDecision.Stop("остановлен")
    }

    private suspend fun travel(cfg: MacroConfig, fieldId: String, toField: Boolean) {
        val moves = if (toField) cfg.route(fieldId) else cfg.returnRoute(fieldId)
        if (moves == null) { MacroRuntime.log("Нет маршрута для ${GameCatalog.field(fieldId)?.name}"); throw CancellationException() }
        MacroRuntime.update { it.copy(phase = if (toField) MacroPhase.TRAVEL else MacroPhase.RETURN) }
        moves.forEach { runMove(cfg, it, taps = false) }
        if (toField) placeSprinklers(cfg)
    }

    /** Спринклеры по прибытии на поле: слот хотбара → поставить, отойти, следующий… и назад в центр. */
    private suspend fun placeSprinklers(cfg: MacroConfig) {
        if (cfg.sprinklers <= 0 || CalPoint.SPRINKLER !in cfg.points) return
        MacroRuntime.log("Ставлю спринклеры: ${cfg.sprinklers}")
        Patterns.sprinklerLayout(cfg.sprinklers, SPRINKLER_SPACING_MS).forEach { step ->
            if (step == null) {
                tap(cfg, CalPoint.SPRINKLER)
                delay(800)
            } else {
                runMove(cfg, step, taps = false)
            }
        }
    }

    /**
     * Привязка к улью: ищем на экране надпись «Make Honey». Если её нет — обходим по спирали,
     * проверяя после каждого шага. Так ошибки маршрута не накапливаются от круга к кругу.
     */
    private suspend fun locateHive(cfg: MacroConfig): Pair<Float, Float>? {
        findText(HIVE_WORDS)?.let { return it }
        MacroRuntime.log("Надписи Make Honey не видно — ищу улей по спирали")
        for (step in Patterns.searchSpiral(SEARCH_STEP_MS, SEARCH_STEPS)) {
            runMove(cfg, step, taps = false)
            delay(400)
            findText(HIVE_WORDS)?.let { MacroRuntime.log("Улей найден"); return it }
        }
        return null
    }

    /** Make Honey и ожидание, пока пыльца переработается. false — к улью не дошли, макрос остановлен. */
    private suspend fun convert(cfg: MacroConfig): Boolean {
        MacroRuntime.update { it.copy(phase = MacroPhase.CONVERT) }
        val before = readHud()?.let { fillOf(it) } ?: MacroRuntime.state.value.fill
        val hiveButton = locateHive(cfg)
        var reached: Boolean? = null
        repeat(2) { attempt ->
            if (reached == true) return@repeat
            if (hiveButton != null) tapAt(hiveButton) else tap(cfg, CalPoint.MAKE_HONEY)
            delay(MacroBrain.HIVE_CHECK_MS)
            reached = MacroBrain.reachedHive(before, readHud()?.let { fillOf(it) })
            if (reached == false && attempt == 0) MacroRuntime.log("Пыльца не уменьшается — жму Make Honey ещё раз")
        }
        if (reached == false) {
            MacroRuntime.log("Не дошёл до улья: пыльца не перерабатывается. Поправь маршрут «поле → улей».")
            return false
        }
        val start = System.currentTimeMillis()
        while (coroutineContext.isActive) {
            delay(3_000)
            readHud()
            if (MacroBrain.convertFinished(MacroRuntime.state.value.fill, System.currentTimeMillis() - start, cfg)) break
        }
        MacroRuntime.log("Конвертация завершена, мёд: ${MacroRuntime.state.value.honey ?: "—"}")
        return true
    }

    // ------------------------------------------------------------------ ввод

    private suspend fun waitForRoblox() {
        var waited = 0L
        while (!isRobloxOnScreen()) {
            if (waited == 0L) MacroRuntime.log("Жду, пока на экране будет Roblox…")
            MacroRuntime.update { it.copy(phase = MacroPhase.WAITING_ROBLOX) }
            delay(1_000)
            waited += 1_000
            if (waited > 10 * 60_000L) {
                MacroRuntime.log("Roblox не открыт 10 минут — останавливаюсь")
                throw CancellationException("Roblox не открыт")
            }
        }
    }

    private fun isRobloxOnScreen(): Boolean {
        val active = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        val pkg = if (active != null && active != packageName) active else foreground
        return pkg == ROBLOX_PACKAGE
    }

    private fun screen(): Pair<Float, Float> {
        val wm = getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            val b = wm.currentWindowMetrics.bounds
            return b.width().toFloat() to b.height().toFloat()
        }
        val m = resources.displayMetrics
        return m.widthPixels.toFloat() to m.heightPixels.toFloat()
    }

    private fun px(p: NPoint): Pair<Float, Float> {
        val (w, h) = screen()
        return (p.x * w).coerceIn(1f, w - 1f) to (p.y * h).coerceIn(1f, h - 1f)
    }

    private suspend fun dispatch(g: GestureDescription): Boolean = suspendCancellableCoroutine { cont ->
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(true) }
            override fun onCancelled(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(false) }
        }, null)
        if (!ok && cont.isActive) cont.resume(false)
    }

    private suspend fun tap(cfg: MacroConfig, point: CalPoint) {
        val p = cfg.points[point] ?: return
        waitForRoblox()
        val (x, y) = px(p)
        val path = Path().apply { moveTo(x, y) }
        dispatch(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build())
    }

    private suspend fun tapAt(point: Pair<Float, Float>) {
        waitForRoblox()
        val path = Path().apply { moveTo(point.first, point.second) }
        dispatch(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build())
    }

    /** Один шаг: джойстик в направлении на время шага + тапы-взмахи (если [taps]). Делится на куски ≤ 2 с. */
    private suspend fun runMove(cfg: MacroConfig, move: Move, taps: Boolean) {
        if (move.jump) tap(cfg, CalPoint.JUMP)
        if (move.action == RouteAction.CANNON) {
            // Пушка: жмём кнопку действия (по надписи, если её видно), затем ждём взлёт; руление — следующими шагами.
            val button = findText(CANNON_WORDS)
            if (button != null) tapAt(button) else tap(cfg, CalPoint.MAKE_HONEY)
            MacroRuntime.log("Пушка: выстрел")
            delay(move.ms)
            return
        }
        val joystick = cfg.points[CalPoint.JOYSTICK]?.let { px(it) }
        val tapPoint = cfg.points[CalPoint.TAP_AREA]?.let { px(it) }
        val (w, h) = screen()
        val radius = 120f * resources.displayMetrics.density
        var remaining = move.ms
        while (remaining > 0 && coroutineContext.isActive) {
            waitForRoblox()
            val seg = min(remaining, SEGMENT_MS)
            val builder = GestureDescription.Builder()
            var strokes = 0
            val dir = move.dir
            if (dir != null && joystick != null) {
                val (jx, jy) = joystick
                val ex = (jx + dir.dx * radius).coerceIn(1f, w - 1f)
                val ey = (jy + dir.dy * radius).coerceIn(1f, h - 1f)
                val path = Path().apply { moveTo(jx, jy); lineTo(ex, ey) }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0, seg))
                strokes++
            }
            if (taps && tapPoint != null) {
                val maxStrokes = GestureDescription.getMaxStrokeCount()
                var t = 0L
                while (t + TAP_MS <= seg && strokes < maxStrokes) {
                    val (tx, ty) = tapPoint
                    builder.addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(tx, ty) }, t, TAP_MS))
                    strokes++
                    t += cfg.tapIntervalMs
                }
            }
            if (strokes == 0) delay(seg) else dispatch(builder.build())
            remaining -= seg
        }
    }

    // ------------------------------------------------------------------ чтение HUD

    private fun fillOf(r: BssReading): Double? {
        val p = r.pollen ?: return null
        val c = r.capacity ?: return null
        return if (c > 0) (p.toDouble() / c).coerceIn(0.0, 1.0) else null
    }

    /** Снимок экрана → OCR верхней полосы HUD → профиль, автозамеры, состояние макроса. */
    private suspend fun readHud(): BssReading? {
        if (Build.VERSION.SDK_INT < 30) return null
        val bmp = capture() ?: return null
        // HUD (мёд и рюкзак) — в верхней пятой части экрана; остальное не распознаём.
        val top = Bitmap.createBitmap(bmp, 0, 0, bmp.width, (bmp.height * 0.2f).toInt().coerceAtLeast(1))
        if (top !== bmp) bmp.recycle()
        val text = ocr(top)
        top.recycle()
        val r = text?.let { ScreenshotParser.parseBss(it) }?.takeIf { it.reliable } ?: return null
        val c = appContainer
        val prev = c.profiles.current()
        val honey = r.honey?.takeIf { AutoMetrics.plausibleHoney(prev.honey, it) }
        val now = System.currentTimeMillis()
        c.database.sampleDao().insert(ScreenSampleEntity(0, now, honey, r.pollen, r.capacity, "macro:$now"))
        c.profiles.update { p ->
            p.copy(honey = honey ?: p.honey, pollen = r.pollen ?: p.pollen, bagCapacity = r.capacity ?: p.bagCapacity, source = DataSource.SCREENSHOT)
        }
        MacroRuntime.update { s -> s.copy(fill = fillOf(r) ?: s.fill, honey = honey ?: s.honey) }
        return r
    }

    /**
     * Ищет надпись (например «Make Honey») в нижней части экрана и возвращает центр в координатах экрана.
     * Нужен Android 11+ (снимок экрана службой).
     */
    private suspend fun findText(words: List<String>): Pair<Float, Float>? {
        if (Build.VERSION.SDK_INT < 30) return null
        val bmp = capture() ?: return null
        val top = (bmp.height * 0.4f).toInt()
        val part = Bitmap.createBitmap(bmp, 0, top, bmp.width, bmp.height - top)
        val (sw, sh) = screen()
        val scaleX = sw / bmp.width
        val scaleY = sh / bmp.height
        bmp.recycle()
        val rec = recognizer ?: return null
        val result = suspendCancellableCoroutine<com.google.mlkit.vision.text.Text?> { cont ->
            rec.process(InputImage.fromBitmap(part, 0))
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }
        part.recycle()
        val line = result?.textBlocks?.flatMap { it.lines }?.firstOrNull { l ->
            val t = l.text.lowercase()
            words.any { t.contains(it) }
        } ?: return null
        val box = line.boundingBox ?: return null
        return box.exactCenterX() * scaleX to (box.exactCenterY() + top) * scaleY
    }

    private suspend fun capture(): Bitmap? {
        if (Build.VERSION.SDK_INT < 30) return null
        return suspendCancellableCoroutine { cont ->
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val hb = result.hardwareBuffer
                    val bmp = runCatching {
                        Bitmap.wrapHardwareBuffer(hb, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    }.getOrNull()
                    hb.close()
                    if (cont.isActive) cont.resume(bmp)
                }

                override fun onFailure(errorCode: Int) {
                    if (cont.isActive) cont.resume(null)
                }
            })
        }
    }

    private suspend fun ocr(bitmap: Bitmap): String? {
        val rec = recognizer ?: return null
        return suspendCancellableCoroutine { cont ->
            rec.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { if (cont.isActive) cont.resume(it.text) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }
    }

    private suspend fun finishSession() {
        val id = sessionId ?: return
        sessionId = null
        val st = MacroRuntime.state.value
        runCatching { appContainer.sessions.stop(id, st.honey, null, "Макрос: циклов ${st.cycles}") }
    }

    companion object {
        const val ROBLOX_PACKAGE = "com.roblox.client"
        private const val SEGMENT_MS = 2_000L
        private const val TAP_MS = 40L
        private const val HUD_INTERVAL_MS = 5_000L
        private const val SPRINKLER_SPACING_MS = 450L
        private const val SEARCH_STEP_MS = 350L
        private const val SEARCH_STEPS = 12
        private val HIVE_WORDS = listOf("make honey", "honey")
        private val CANNON_WORDS = listOf("cannon", "fire", "launch", "пушк")
    }
}
