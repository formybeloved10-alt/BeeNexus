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
import com.beenexus.features.macro.domain.Dir
import com.beenexus.features.macro.domain.RouteParser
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
import kotlin.math.abs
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

    // Палец на джойстике: штрих продолжается между шагами (willContinue), чтобы персонаж не останавливался.
    private var joyStroke: GestureDescription.StrokeDescription? = null
    private var joyEndX = 0f
    private var joyEndY = 0f
    private var wiggle = 1f
    /** Где была видна кнопка у пушки (последний раз) и найденная кнопка Make Honey. */
    private var promptPoint: Pair<Float, Float>? = null
    private var promptAt = 0L
    private var hivePoint: Pair<Float, Float>? = null
    private var lastCaptureAt = 0L
    /** Что OCR прочитал в последний раз — для журнала, если надпись не нашлась. */
    private var lastOcrText = ""
    private val cancelTimes = ArrayDeque<Long>()
    /** Держать палец на джойстике между шагами (продолжение штриха). Отключается сам, если прошивка мешает. */
    private var continuous = true
    private var continueFails = 0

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
                    is MacroRequest.TestJump -> testJump()
                }
            } catch (e: CancellationException) {
                // штатная остановка
            } catch (e: Exception) {
                MacroRuntime.log("Ошибка (${MacroRuntime.state.value.phase.title}): ${e.message ?: e.javaClass.simpleName}")
            } finally {
                withContext(NonCancellable) { releaseJoystick(); finishSession() }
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
        val cfg0 = config()
        // Число пчёл берём из улья в приложении: от него зависят пушки на обратном пути.
        val bees = appContainer.state.snapshot.value.hive.size.takeIf { it > 0 }
        val cfg = if (bees != null && bees != cfg0.bees) cfg0.copy(bees = bees).also { appContainer.settings.saveMacroConfig(it) } else cfg0
        if (cfg.missingPoints.isNotEmpty()) {
            MacroRuntime.log("Не откалиброваны точки: ${cfg.missingPoints.joinToString { it.title }}")
            return
        }
        val field = chooseField(cfg)
        if (cfg.mode == MacroMode.FULL && (field == null || cfg.route(field) == null || cfg.returnRoute(field) == null)) {
            MacroRuntime.log("Нет маршрута к полю ${field?.let { GameCatalog.field(it)?.name } ?: ""}")
            return
        }
        MacroRuntime.update { it.copy(fieldId = field) }
        MacroRuntime.log("Важно: в настройках Roblox «Режим камеры» = Классический, Shift Lock выключен")
        MacroRuntime.log("Старт: ${cfg.mode.title}, поле ${GameCatalog.field(field)?.name ?: "текущее"} (${field?.let { cfg.routeSource(it) } ?: "—"}), улей №${cfg.hiveSlot}, скорость ${cfg.speed.toInt()}")
        waitForRoblox()
        val first = readHud()
        sessionId = appContainer.sessions.start(field, first?.honey, null)

        // «Полный цикл»: СТАРТ всегда у улья — сразу идём на выбранное поле, ничего не делая у улья.
        // («Только сбор» — когда уже стоишь на поле.)
        if (cfg.mode == MacroMode.FULL) {
            if (findText(HIVE_WORDS) == null) {
                MacroRuntime.log("Make Honey не вижу, но иду на поле: СТАРТ в полном цикле — от улья")
                if (lastOcrText.isNotBlank()) MacroRuntime.log("На экране прочитал: $lastOcrText")
            }
            MacroRuntime.log("Иду от улья на ${GameCatalog.field(field)?.name}")
            travel(cfg, field!!, toField = true)
        } else {
            placeSprinklers(cfg)
        }

        while (coroutineContext.isActive) {
            val c = config() // номер улья мог уточниться на прошлом круге
            val decision = gather(c)
            if (decision is MacroBrain.GatherDecision.Stop) { MacroRuntime.log("Стоп: ${decision.reason}"); return }
            if (c.mode == MacroMode.GATHER_ONLY) continue
            MacroRuntime.log("Конвертация: ${(decision as MacroBrain.GatherDecision.Convert).reason}")
            val currentField = MacroRuntime.state.value.fieldId ?: field!!
            travel(c, currentField, toField = false)
            if (!convert(config())) return
            MacroRuntime.update { it.copy(cycles = it.cycles + 1) }
            // Поле на следующий круг: Adaptive AI мог выбрать другое (маршрут должен быть задан).
            val fresh = config()
            val next = chooseField(fresh)?.takeIf { fresh.route(it) != null } ?: currentField
            if (next != currentField) MacroRuntime.log("Adaptive AI: меняю поле на ${GameCatalog.field(next)?.name}")
            MacroRuntime.update { it.copy(fieldId = next) }
            travel(fresh, next, toField = true)
        }
    }

    /** Проверка калибровки: через 2 с прыжок, затем двойной прыжок (парашют работает только в воздухе после пушки). */
    private suspend fun testJump() {
        val cfg = config()
        if (CalPoint.JUMP !in cfg.points) { MacroRuntime.log("Прыжок не откалиброван"); return }
        MacroRuntime.update { it.copy(phase = MacroPhase.TEST) }
        waitForRoblox()
        delay(2_000)
        MacroRuntime.log("Тест: прыжок")
        tap(cfg, CalPoint.JUMP)
        delay(1_500)
        MacroRuntime.log("Тест: прыжок с движением вперёд")
        runMove(cfg, Move(Dir.UP, 900, jumps = 1), taps = false)
        releaseJoystick()
        MacroRuntime.log("Тест прыжка завершён. Если персонаж не прыгнул — откалибруй «Прыжок» заново, точно по кнопке")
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
        releaseJoystick()
        MacroRuntime.log("Тест завершён")
    }

    private fun chooseField(cfg: MacroConfig): String? {
        cfg.fixedField?.let { return it }
        val adaptive = appContainer.state.snapshot.value.adaptive?.open?.map { it.field.id }.orEmpty()
        return adaptive.firstOrNull { cfg.hasRoute(it) } ?: cfg.routes.keys.firstOrNull() ?: "sunflower"
    }

    /** Сбор по узору до решения: конвертировать или остановиться. */
    private suspend fun gather(cfg: MacroConfig): MacroBrain.GatherDecision {
        MacroRuntime.update { it.copy(phase = MacroPhase.GATHER) }
        val start = System.currentTimeMillis()
        var lastRead = 0L
        var missed = 0
        val pattern = Patterns.build(cfg.pattern, cfg.size, cfg.speed)
        MacroRuntime.log("Сбор: узор «${cfg.pattern.title}», размер ×${"%.2f".format(cfg.size)}")
        while (coroutineContext.isActive) {
            for (move in pattern) {
                runMove(cfg, move, taps = true)
                if (System.currentTimeMillis() - lastRead >= HUD_INTERVAL_MS) {
                    releaseJoystick() // пока читаем экран, персонаж стоит, иначе узор «уедет»
                    lastRead = System.currentTimeMillis()
                    val r = readHud()
                    missed = if (r?.capacity != null) 0 else missed + 1
                    val d = MacroBrain.afterGatherStep(MacroRuntime.state.value.fill, missed, System.currentTimeMillis() - start, cfg)
                    if (d !is MacroBrain.GatherDecision.Continue) { releaseJoystick(); return d }
                }
            }
        }
        releaseJoystick()
        return MacroBrain.GatherDecision.Stop("остановлен")
    }

    private suspend fun travel(cfg: MacroConfig, fieldId: String, toField: Boolean) {
        val moves = if (toField) cfg.route(fieldId) else cfg.returnRoute(fieldId)
        if (moves == null) { MacroRuntime.log("Нет маршрута для ${GameCatalog.field(fieldId)?.name}"); throw CancellationException() }
        MacroRuntime.update { it.copy(phase = if (toField) MacroPhase.TRAVEL else MacroPhase.RETURN) }
        MacroRuntime.log(if (toField) "Иду на ${GameCatalog.field(fieldId)?.name}" else "Иду к улью")
        hivePoint = null
        moves.forEach { runMove(cfg, it, taps = false) }
        releaseJoystick()
        if (toField) placeSprinklers(cfg)
    }

    /** Спринклеры по прибытии на поле: слот хотбара → поставить, отойти, следующий… и назад в центр. */
    private suspend fun placeSprinklers(cfg: MacroConfig) {
        if (cfg.sprinklers <= 0 || CalPoint.SPRINKLER !in cfg.points) return
        MacroRuntime.log("Ставлю спринклеры: ${cfg.sprinklers}")
        var placed = 0
        Patterns.sprinklerLayout(cfg.sprinklers, SPRINKLER_SPACING_MS).forEach { step ->
            if (step == null) {
                if (placed > 0 && CalPoint.JUMP in cfg.points) {
                    // Второй и следующие ставим в прыжке: так игра даёт поставить их рядом с первым.
                    jumpAndTap(cfg, CalPoint.SPRINKLER)
                } else {
                    tap(cfg, CalPoint.SPRINKLER)
                }
                placed++
                delay(900)
            } else {
                runMove(cfg, step, taps = false)
            }
        }
        releaseJoystick()
    }

    /** Прыжок и в верхней точке — нажатие [point] (одним жестом, чтобы ничего не потерялось). */
    private suspend fun jumpAndTap(cfg: MacroConfig, point: CalPoint) {
        val jump = cfg.points[CalPoint.JUMP]?.let { px(it) } ?: return
        val target = cfg.points[point]?.let { px(it) } ?: return
        waitForRoblox()
        releaseJoystick()
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(jump.first, jump.second) }, 0, BUTTON_MS))
            .addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(target.first, target.second) }, JUMP_PLACE_MS, BUTTON_MS))
            .build()
        dispatch(g)
    }

    /**
     * Привязка к улью: ищем на экране надпись «Make Honey». Если её нет — обходим по спирали,
     * проверяя после каждого шага. Так ошибки маршрута не накапливаются от круга к кругу.
     */
    private suspend fun locateHive(cfg: MacroConfig): Pair<Float, Float>? {
        hivePoint?.let { return it }
        findText(HIVE_WORDS)?.let { return it }
        MacroRuntime.log("Надписи Make Honey не видно — ищу улей по спирали")
        for (step in Patterns.searchSpiral(SEARCH_STEP_MS, SEARCH_STEPS)) {
            runMove(cfg, step, taps = false)
            releaseJoystick()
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

    /** Полный размер экрана (как в калибровке): с вырезом камеры и системными полосами. */
    private fun screen(): Pair<Float, Float> {
        val wm = getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            val b = wm.maximumWindowMetrics.bounds
            // maximumWindowMetrics не зависит от поворота у некоторых прошивок — подстраиваемся под ориентацию.
            val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val w = b.width().toFloat(); val h = b.height().toFloat()
            return if (landscape == (w >= h)) w to h else h to w
        }
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION") wm?.defaultDisplay?.getRealMetrics(m)
        return if (m.widthPixels > 0) m.widthPixels.toFloat() to m.heightPixels.toFloat()
        else resources.displayMetrics.let { it.widthPixels.toFloat() to it.heightPixels.toFloat() }
    }

    private fun px(p: NPoint): Pair<Float, Float> {
        val (w, h) = screen()
        return (p.x * w).coerceIn(1f, w - 1f) to (p.y * h).coerceIn(1f, h - 1f)
    }

    private suspend fun dispatch(g: GestureDescription): Boolean = suspendCancellableCoroutine { cont ->
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(true) }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                // Считаем только текущий жест (поздние отмены старых жестов не в счёт).
                if (!cont.isActive) return
                joyStroke = null
                onGestureCancelled()
                cont.resume(false)
            }
        }, null)
        if (!ok && cont.isActive) cont.resume(false)
    }

    /**
     * Одиночная отмена жеста бывает и без касания (прошивка, всплывающее окно) — макрос просто продолжает.
     * Если жесты отменяются раз за разом, значит, человек держит палец на экране: останавливаемся.
     */
    private fun onGestureCancelled() {
        val now = System.currentTimeMillis()
        cancelTimes.addLast(now)
        while (cancelTimes.isNotEmpty() && now - cancelTimes.first() > CANCEL_WINDOW_MS) cancelTimes.removeFirst()
        if (cancelTimes.size >= CANCEL_LIMIT && job?.isActive == true) {
            MacroRuntime.log("Стоп: жесты постоянно прерываются — похоже, ты трогаешь экран")
            cancelTimes.clear()
            job?.cancel()
        }
    }

    private suspend fun tap(cfg: MacroConfig, point: CalPoint) {
        val p = cfg.points[point] ?: return
        waitForRoblox()
        releaseJoystick()
        val (x, y) = px(p)
        val path = Path().apply { moveTo(x, y) }
        dispatch(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, BUTTON_MS)).build())
    }

    private suspend fun tapAt(point: Pair<Float, Float>) {
        waitForRoblox()
        releaseJoystick()
        val path = Path().apply { moveTo(point.first, point.second) }
        dispatch(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build())
    }

    /**
     * Один шаг маршрута или узора.
     * Палец на джойстике не отрывается между шагами (продолжение штриха), поэтому персонаж идёт без рывков,
     * а время шага считается по часам — задержки системы не накапливаются.
     */
    private suspend fun runMove(cfg: MacroConfig, move: Move, taps: Boolean) {
        when (move.action) {
            RouteAction.CANNON -> {
                // Пушка: жмём кнопку действия (по надписи, если её видно), затем ждём взлёт; руление — следующими шагами.
                val button = findText(CANNON_WORDS)
                if (button != null) tapAt(button) else tap(cfg, CalPoint.MAKE_HONEY)
                MacroRuntime.log("Пушка: выстрел")
                delay(move.ms)
                return
            }
            RouteAction.AT_CANNON -> { goToCannon(cfg); return }
            RouteAction.FIND_HIVE -> { hivePoint = walkToHive(cfg); return }
            null -> Unit
        }
        waitForRoblox()
        val end = System.currentTimeMillis() + move.ms
        val joystick = cfg.points[CalPoint.JOYSTICK]?.let { px(it) }
        val quick = quickTaps(cfg, move)
        val dir = move.dir
        if (dir == null || joystick == null) {
            releaseJoystick()
            if (quick.isNotEmpty()) dispatch(GestureDescription.Builder().apply { quick.forEach { addStroke(it) } }.build())
            val left = end - System.currentTimeMillis()
            if (left > 0) delay(left)
            return
        }
        val (tx, ty) = joyTarget(joystick, dir)
        val tapPoint = cfg.points[CalPoint.TAP_AREA]?.let { px(it) }
        if (!continuous) { holdSimple(cfg, joystick, tx, ty, end, quick, if (taps) tapPoint else null); return }
        // Быстро ставим палец в нужное направление (вместе с прыжками / кнопкой действия).
        val needMove = joyStroke == null || abs(joyEndX - tx) > 3f || abs(joyEndY - ty) > 3f
        if (needMove || quick.isNotEmpty()) {
            if (!joyTo(joystick, tx, ty, LEAD_MS, quick)) delay(40)
        }
        while (coroutineContext.isActive) {
            if (!continuous) { holdSimple(cfg, joystick, tx, ty, end, emptyList(), if (taps) tapPoint else null); return }
            val left = end - System.currentTimeMillis()
            if (left <= 15) break
            waitForRoblox()
            val seg = min(left, SEGMENT_MS)
            val extra = tapStrokes(cfg, if (taps) tapPoint else null, seg, 1)
            // Удержание: сдвиг на 1 px туда-обратно, чтобы штрих не был нулевой длины.
            wiggle = -wiggle
            val ok = if (joyStroke == null) joyTo(joystick, tx, ty, LEAD_MS, emptyList()) && joyTo(joystick, tx + wiggle, ty, (seg - LEAD_MS).coerceAtLeast(1), extra)
            else joyTo(joystick, tx + wiggle, ty, seg, extra)
            if (!ok) delay(40) // жест отменили — ставим палец заново на следующем витке
        }
    }

    private fun tapStrokes(cfg: MacroConfig, tapPoint: Pair<Float, Float>?, seg: Long, reserved: Int): List<GestureDescription.StrokeDescription> {
        if (tapPoint == null) return emptyList()
        val out = mutableListOf<GestureDescription.StrokeDescription>()
        val maxStrokes = GestureDescription.getMaxStrokeCount() - reserved
        var t = 0L
        while (t + TAP_MS <= seg && out.size < maxStrokes) {
            out += GestureDescription.StrokeDescription(Path().apply { moveTo(tapPoint.first, tapPoint.second) }, t, TAP_MS)
            t += cfg.tapIntervalMs
        }
        return out
    }

    /**
     * Запасной способ, если прошивка не даёт держать палец между жестами: каждый кусок — отдельный жест.
     * Палец быстро уходит к краю джойстика и «дрожит» на 2 px — так почти всё время он стоит в нужном направлении.
     */
    private suspend fun holdSimple(
        cfg: MacroConfig, joystick: Pair<Float, Float>, tx: Float, ty: Float, end: Long,
        quick: List<GestureDescription.StrokeDescription>, tapPoint: Pair<Float, Float>?
    ) {
        var first = true
        while (coroutineContext.isActive) {
            val left = end - System.currentTimeMillis()
            if (left <= 15) break
            waitForRoblox()
            val seg = min(left, if (tapPoint == null) SIMPLE_SEGMENT_MS else SEGMENT_MS)
            val path = Path().apply {
                moveTo(joystick.first, joystick.second)
                lineTo(tx, ty)
                // Время жеста делится по длине пути: «дрожание» у края должно быть намного длиннее разгона,
                // чтобы палец доходил до края за ~40 мс и дальше держался там.
                val dist = kotlin.math.hypot(tx - joystick.first, ty - joystick.second)
                val zig = (dist * (seg / 40f - 1f) / 6f).toInt().coerceIn(40, 20_000)
                for (i in 0 until zig) lineTo(tx + if (i % 2 == 0) 3f else -3f, ty)
            }
            val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, seg))
            val extra = (if (first) quick else emptyList()) + tapStrokes(cfg, tapPoint, seg, 1 + (if (first) quick.size else 0))
            extra.forEach { g.addStroke(it) }
            first = false
            val ok = runCatching { g.build() }.getOrNull()?.let { dispatch(it) } ?: false
            if (!ok) delay(40)
        }
    }

    /** Тапы в начале шага: прыжки (с паузой — второй раскрывает парашют) и кнопка действия. */
    private fun quickTaps(cfg: MacroConfig, move: Move): List<GestureDescription.StrokeDescription> {
        val out = mutableListOf<GestureDescription.StrokeDescription>()
        if (move.press) {
            val p = promptPoint?.takeIf { System.currentTimeMillis() - promptAt < PROMPT_FRESH_MS }
                ?: cfg.points[CalPoint.MAKE_HONEY]?.let { px(it) }
            p?.let {
                out += GestureDescription.StrokeDescription(Path().apply { moveTo(it.first, it.second) }, 0, BUTTON_MS)
                // Второе нажатие — на случай, если игра не заметила первое (после выстрела кнопка исчезает, тап уходит в пустоту).
                out += GestureDescription.StrokeDescription(Path().apply { moveTo(it.first, it.second) }, 130, BUTTON_MS)
            }
        }
        val jump = cfg.points[CalPoint.JUMP]?.let { px(it) }
        if (jump != null) {
            val start = if (move.press) 260L else 0L
            repeat(move.jumps.coerceIn(0, 3)) { i ->
                out += GestureDescription.StrokeDescription(Path().apply { moveTo(jump.first, jump.second) }, start + i * JUMP_GAP_MS, BUTTON_MS)
            }
        }
        return out
    }

    private fun joyTarget(center: Pair<Float, Float>, dir: Dir): Pair<Float, Float> {
        val (w, h) = screen()
        val radius = 80f * resources.displayMetrics.density
        return (center.first + dir.dx * radius).coerceIn(2f, w - 2f) to (center.second + dir.dy * radius).coerceIn(2f, h - 2f)
    }

    /** Ведёт палец джойстика в (x, y) за [ms] мс и оставляет прижатым. [extra] — тапы в том же жесте. */
    private suspend fun joyTo(center: Pair<Float, Float>, x: Float, y: Float, ms: Long, extra: List<GestureDescription.StrokeDescription>): Boolean {
        val prev = joyStroke
        val sx = if (prev != null) joyEndX else center.first
        val sy = if (prev != null) joyEndY else center.second
        val path = Path().apply { moveTo(sx, sy); lineTo(x, y) }
        val dur = ms.coerceIn(1L, 59_000L)
        val stroke = runCatching {
            prev?.continueStroke(path, 0, dur, true) ?: GestureDescription.StrokeDescription(path, 0, dur, true)
        }.getOrElse { GestureDescription.StrokeDescription(path, 0, dur, true) }
        val g = GestureDescription.Builder().addStroke(stroke)
        extra.forEach { g.addStroke(it) }
        val ok = runCatching { g.build() }.getOrNull()?.let { dispatch(it) } ?: false
        if (ok) {
            joyStroke = stroke; joyEndX = x; joyEndY = y
        } else {
            joyStroke = null
            if (prev != null && continuous && ++continueFails >= 2) {
                continuous = false
                MacroRuntime.log("Телефон не даёт держать палец между жестами — перехожу на простой режим")
            }
        }
        return ok
    }

    /** Отпустить джойстик (персонаж останавливается). */
    private suspend fun releaseJoystick() {
        val prev = joyStroke ?: return
        joyStroke = null
        val path = Path().apply { moveTo(joyEndX, joyEndY); lineTo(joyEndX + wiggle, joyEndY) }
        runCatching {
            dispatch(GestureDescription.Builder().addStroke(prev.continueStroke(path, 0, 30, false)).build())
        }
    }

    private suspend fun walk(cfg: MacroConfig, dir: Dir, tiles: Double, jumps: Int = 0) {
        runMove(cfg, Move(dir, RouteParser.tilesToMs(tiles, cfg.speed), jumps = jumps), taps = false)
    }

    /**
     * От рампы к красной пушке (как в Natro): прыжок вправо, 2 плитки вправо, 1.5 по диагонали вперёд-вправо.
     * Затем ищем надпись у пушки; если проскочили — шаг влево. Если надписи не видно — жмём кнопку действия по калибровке.
     */
    private suspend fun goToCannon(cfg: MacroConfig) {
        walk(cfg, Dir.RIGHT, 2.0, jumps = 1)
        walk(cfg, Dir.UP_RIGHT, 1.5)
        releaseJoystick()
        // Ждём кнопку пушки на месте (не двигаемся — иначе можно упасть с платформы).
        repeat(3) {
            delay(300)
            val p = findText(CANNON_WORDS)
            if (p != null) {
                promptPoint = p; promptAt = System.currentTimeMillis()
                MacroRuntime.log("У пушки")
                return
            }
        }
        promptPoint = null
        MacroRuntime.log("Кнопку пушки не прочитал — жму кнопку действия по калибровке")
    }

    /**
     * Обратный путь заканчивается у рампы. Идём влево вдоль ульев короткими шагами, пока не появится «Make Honey»
     * (она видна только у своего улья). По пройденному пути уточняем номер улья.
     */
    private suspend fun walkToHive(cfg: MacroConfig): Pair<Float, Float>? {
        releaseJoystick()
        findText(HIVE_WORDS)?.let { return it }
        var walked = 0.0
        while (walked < HIVE_MAX_TILES && coroutineContext.isActive) {
            walk(cfg, Dir.LEFT, HIVE_STEP_TILES)
            releaseJoystick()
            walked += HIVE_STEP_TILES
            delay(120)
            val p = findText(HIVE_WORDS) ?: continue
            MacroRuntime.log("Улей найден (${"%.0f".format(walked)} плиток от рампы)")
            val slot = MacroBrain.inferHiveSlot(walked)
            if (slot != null && slot != cfg.hiveSlot) {
                appContainer.settings.saveMacroConfig(config().copy(hiveSlot = slot))
                MacroRuntime.log("Номер улья уточнён: №$slot")
            }
            return p
        }
        MacroRuntime.log("Не нашёл свой улей вдоль ряда ульев")
        return null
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
     * Ищет надпись (например «Make Honey») на экране (кроме самой верхней полосы со счётчиками)
     * и возвращает её центр в координатах экрана. Нужен Android 11+ (снимок экрана службой).
     */
    private suspend fun findText(words: List<String>): Pair<Float, Float>? {
        if (Build.VERSION.SDK_INT < 30) return null
        val bmp = capture() ?: return null
        val top = 0   // кнопка пушки / Make Honey — сверху посередине, ничего не обрезаем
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
        lastOcrText = result?.text?.replace('\n', ' ')?.take(120).orEmpty()
        val line = result?.textBlocks?.flatMap { it.lines }?.firstOrNull { l ->
            val t = l.text.lowercase().trim()
            val letters = t.filter { it.isLetter() }
            // «=слово» — только точное совпадение строки (короткое «Honey» иначе находится где попало).
            // Сравниваем и без пробелов: OCR может прочитать «Tap Make Honey» как «TapMakeHoney».
            words.any { w ->
                if (w.startsWith("=")) letters == w.drop(1).filter { it.isLetter() }
                else t.contains(w) || letters.contains(w.filter { it.isLetter() })
            }
        } ?: return null
        val box = line.boundingBox ?: return null
        return box.exactCenterX() * scaleX to (box.exactCenterY() + top) * scaleY
    }

    /**
     * Снимок экрана. Android разрешает не чаще ~3 снимков в секунду: если сделать второй сразу после первого,
     * он не получится (из-за этого макрос не видел Make Honey и думал, что стоит на поле). Поэтому выдерживаем
     * паузу между снимками и повторяем при неудаче.
     */
    private suspend fun capture(): Bitmap? {
        if (Build.VERSION.SDK_INT < 30) return null
        repeat(3) {
            val wait = lastCaptureAt + CAPTURE_GAP_MS - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            lastCaptureAt = System.currentTimeMillis()
            captureOnce()?.let { return it }
            delay(CAPTURE_GAP_MS)
        }
        return null
    }

    private suspend fun captureOnce(): Bitmap? {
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
        private const val LEAD_MS = 45L
        private const val CAPTURE_GAP_MS = 400L
        private const val CANCEL_WINDOW_MS = 6_000L
        private const val CANCEL_LIMIT = 5
        private const val JUMP_GAP_MS = 260L
        private const val JUMP_PLACE_MS = 280L
        /** В простом режиме жестов палец отрывается реже: длинные куски для ходьбы. */
        private const val SIMPLE_SEGMENT_MS = 8_000L
        private const val PROMPT_FRESH_MS = 8_000L
        private const val HIVE_STEP_TILES = 1.5
        private const val HIVE_MAX_TILES = 72.0
        private const val TAP_MS = 50L
        /** Кнопки (прыжок, действие) жмём дольше: Roblox может не заметить слишком короткое касание. */
        private const val BUTTON_MS = 110L
        private const val HUD_INTERVAL_MS = 5_000L
        private const val SPRINKLER_SPACING_MS = 450L
        private const val SEARCH_STEP_MS = 350L
        private const val SEARCH_STEPS = 12
        private val HIVE_WORDS = listOf("make honey", "makehoney", "akehone", "=honey", "сделать мёд", "сделать мед")
        private val CANNON_WORDS = listOf("cannon", "annon", "fire", "launch", "пушк", "выстрел")
    }
}
