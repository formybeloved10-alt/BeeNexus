package com.beenexus.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.beenexus.MainActivity
import com.beenexus.R
import com.beenexus.appContainer
import com.beenexus.design.NexusTheme
import com.beenexus.features.macro.domain.CalPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import com.beenexus.features.macro.MacroRuntime
import kotlinx.coroutines.launch

/**
 * Плавающая панель BEE NEXUS: Foreground Service + WindowManager + Compose.
 *
 * - Запускается только явно пользователем и только при выданном SYSTEM_ALERT_WINDOW.
 * - Показывает рекомендации и таймеры из приложения; никаких действий в других приложениях.
 * - FLAG_NOT_FOCUSABLE: касания вне панели уходят в игру как обычно.
 * - Полное отключение — кнопка на панели или действие «Выключить» в уведомлении.
 */
class OverlayService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner {

    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var showRequested = false
    private var snapAnimator: ValueAnimator? = null
    private var calibrationView: ComposeView? = null

    /** Режим панели: кружок, развёрнутая панель или спрятанный язычок у края экрана. */
    private val mode = MutableStateFlow(PanelMode.BUBBLE)

    override fun onCreate() {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        super.onCreate()
        _running.value = true
        appContainer.screenshots.attach("overlay")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_TOGGLE_HIDE && overlayView != null) {
            setMode(if (mode.value == PanelMode.HIDDEN) PanelMode.BUBBLE else PanelMode.HIDDEN)
            return START_NOT_STICKY
        }
        // startForeground вызывается сразу: этого требует startForegroundService().
        startInForeground()
        if (!OverlayController.canDraw(this)) {
            // Разрешение отозвано — не показываем панель и сразу останавливаемся.
            stopSelf()
            return START_NOT_STICKY
        }
        if (!showRequested) {
            showRequested = true
            showOverlay()
        }
        return START_NOT_STICKY
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.overlay_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val hideIntent = PendingIntent.getService(
            this, 3, Intent(this, OverlayService::class.java).setAction(ACTION_TOGGLE_HIDE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openIntent = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_overlay)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Скрыть / показать", hideIntent)
            .addAction(0, getString(R.string.overlay_stop), stopIntent)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun showOverlay() {
        val wm = getSystemService(WindowManager::class.java) ?: run { stopSelf(); return }
        windowManager = wm
        lifecycleScope.launch {
            val container = appContainer
            val pos = container.settings.overlayPosition.first()
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = pos.x
                y = pos.y
            }
            params = lp
            mode.value = if (pos.expanded) PanelMode.EXPANDED else PanelMode.BUBBLE
            val actions = OverlayActions(container, container.appScope)
            val view = ComposeView(this@OverlayService).apply {
                setViewTreeLifecycleOwner(this@OverlayService)
                setViewTreeSavedStateRegistryOwner(this@OverlayService)
                setViewTreeViewModelStoreOwner(this@OverlayService)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    NexusTheme {
                        OverlayPanel(
                            state = container.state.snapshot,
                            mode = mode,
                            onModeChange = this@OverlayService::setMode,
                            onDrag = this@OverlayService::moveBy,
                            onDragEnd = this@OverlayService::onDragEnd,
                            onSize = this@OverlayService::onPanelSize,
                            onOpenApp = this@OverlayService::openApp,
                            actions = actions,
                            onCalibrate = this@OverlayService::showCalibration,
                            onClose = { stopSelf() }
                        )
                    }
                }
            }
            try {
                wm.addView(view, lp)
                overlayView = view
                watchMacro()
            } catch (e: Exception) {
                // BadTokenException / SecurityException: разрешение пропало между проверкой и показом.
                stopSelf()
            }
        }
    }

    /** Полноэкранный слой калибровки поверх игры. */
    private fun showCalibration() {
        if (calibrationView != null) return
        val wm = windowManager ?: return
        lifecycleScope.launch {
            val container = appContainer
            val cfg = container.settings.macroConfig.first()
            setMode(PanelMode.HIDDEN)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            val close: () -> Unit = {
                calibrationView?.let { v -> runCatching { wm.removeView(v) } }
                calibrationView = null
                setMode(PanelMode.EXPANDED)
            }
            val view = ComposeView(this@OverlayService).apply {
                setViewTreeLifecycleOwner(this@OverlayService)
                setViewTreeSavedStateRegistryOwner(this@OverlayService)
                setViewTreeViewModelStoreOwner(this@OverlayService)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    NexusTheme {
                        CalibrationLayer(
                            initial = cfg.points,
                            order = listOf(CalPoint.JOYSTICK, CalPoint.TAP_AREA, CalPoint.JUMP, CalPoint.MAKE_HONEY, CalPoint.SPRINKLER),
                            toNorm = { o, _ -> toScreenNorm(o) },
                            fromNorm = { n, _ -> fromScreenNorm(n) },
                            onDone = { pts ->
                                lifecycleScope.launch {
                                    val fresh = container.settings.macroConfig.first()
                                    container.settings.saveMacroConfig(fresh.copy(points = fresh.points + pts))
                                }
                                close()
                            },
                            onCancel = close
                        )
                    }
                }
            }
            try {
                wm.addView(view, lp)
                calibrationView = view
            } catch (e: Exception) {
                setMode(PanelMode.EXPANDED)
            }
        }
    }

    private fun screenSize(): Pair<Int, Int> {
        val wm = windowManager
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            val b = wm.maximumWindowMetrics.bounds
            val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val w = b.width(); val h = b.height()
            return if (landscape == (w >= h)) w to h else h to w
        }
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION") wm?.defaultDisplay?.getRealMetrics(m)
        return if (m.widthPixels > 0) m.widthPixels to m.heightPixels else resources.displayMetrics.let { it.widthPixels to it.heightPixels }
    }

    /** Касание в окне калибровки → доли всего экрана (с учётом выреза камеры и системных полос). */
    private fun toScreenNorm(o: androidx.compose.ui.geometry.Offset): com.beenexus.features.macro.domain.NPoint {
        val loc = IntArray(2)
        calibrationView?.getLocationOnScreen(loc)
        val (sw, sh) = screenSize()
        return com.beenexus.features.macro.domain.NPoint(
            ((o.x + loc[0]) / sw).coerceIn(0f, 1f), ((o.y + loc[1]) / sh).coerceIn(0f, 1f)
        )
    }

    private fun fromScreenNorm(n: com.beenexus.features.macro.domain.NPoint): androidx.compose.ui.geometry.Offset {
        val loc = IntArray(2)
        calibrationView?.getLocationOnScreen(loc)
        val (sw, sh) = screenSize()
        return androidx.compose.ui.geometry.Offset(n.x * sw - loc[0], n.y * sh - loc[1])
    }

    // ------------------------------------------------------------------ макрос работает: только кнопка СТОП

    private var stopView: ComposeView? = null

    /** Пока макрос работает, панель убирается (чтобы жесты макроса в неё не попадали), остаётся кнопка СТОП. */
    private fun watchMacro() {
        lifecycleScope.launch {
            MacroRuntime.state.map { it.running }.distinctUntilChanged().collect { running ->
                if (running) {
                    setPanelTouchable(false)
                    showStopButton()
                } else {
                    removeStopButton()
                    setPanelTouchable(true)
                }
            }
        }
    }

    private fun setPanelTouchable(on: Boolean) {
        val view = overlayView ?: return
        val lp = params ?: return
        view.visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE
        lp.flags = if (on) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        runCatching { windowManager?.updateViewLayout(view, lp) }
    }

    private fun showStopButton() {
        if (stopView != null) return
        val wm = windowManager ?: return
        lifecycleScope.launch {
            val points = appContainer.settings.macroConfig.first().points.values
            val (sw, sh) = screenSize()
            // Место подальше от точек, куда жмёт макрос: сверху слева/справа от центра или у боковых краёв.
            // Кнопка не должна стоять там, куда жмёт макрос: иначе его же жест её нажмёт и остановит.
            val candidates = listOf(0.30f to 0.04f, 0.70f to 0.04f, 0.04f to 0.30f, 0.96f to 0.30f, 0.04f to 0.05f, 0.96f to 0.05f)
            val best = candidates.maxBy { (cx, cy) ->
                points.minOfOrNull { p ->
                    val dx = (p.x - cx) * sw; val dy = (p.y - cy) * sh
                    kotlin.math.sqrt(dx * dx + dy * dy)
                } ?: 1f
            }
            val density = resources.displayMetrics.density
            val bw = (112 * density).toInt()
            val bh = (44 * density).toInt()
            val lp = WindowManager.LayoutParams(
                bw, bh,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (best.first * sw - bw / 2f).toInt().coerceIn(0, (sw - bw).coerceAtLeast(0))
                y = (best.second * sh - bh / 2f).toInt().coerceIn(0, (sh - bh).coerceAtLeast(0))
                if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            val view = ComposeView(this@OverlayService).apply {
                setViewTreeLifecycleOwner(this@OverlayService)
                setViewTreeSavedStateRegistryOwner(this@OverlayService)
                setViewTreeViewModelStoreOwner(this@OverlayService)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent { NexusTheme { StopButton { MacroRuntime.stop("кнопка СТОП") } } }
            }
            try {
                wm.addView(view, lp)
                stopView = view
            } catch (_: Exception) {
            }
        }
    }

    private fun removeStopButton() {
        stopView?.let { v -> runCatching { windowManager?.removeView(v) } }
        stopView = null
    }

    private fun moveBy(dx: Float, dy: Float) {
        val view = overlayView ?: return
        val lp = params ?: return
        snapAnimator?.cancel()
        val (sw, sh) = screenSize()
        val (nx, ny) = OverlayGeometry.clamp(lp.x + dx.toInt(), lp.y + dy.toInt(), view.width, view.height, sw, sh)
        lp.x = nx
        lp.y = ny
        runCatching { windowManager?.updateViewLayout(view, lp) }
    }

    /** Плавное перемещение окна к точке (пружинистое замедление). */
    private fun animateTo(targetX: Int, targetY: Int, onEnd: () -> Unit = {}) {
        val view = overlayView ?: return
        val lp = params ?: return
        snapAnimator?.cancel()
        val sx = lp.x
        val sy = lp.y
        if (sx == targetX && sy == targetY) { onEnd(); return }
        // Без анимации: окно сразу встаёт на место.
        lp.x = targetX; lp.y = targetY
        runCatching { windowManager?.updateViewLayout(view, lp) }
        onEnd()
        return
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320
            interpolator = OvershootInterpolator(0.8f)
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                lp.x = (sx + (targetX - sx) * f).toInt()
                lp.y = (sy + (targetY - sy) * f).toInt()
                runCatching { windowManager?.updateViewLayout(view, lp) }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = onEnd()
            })
            start()
        }
    }

    /** После перетаскивания кружок и язычок прилипают к ближайшему краю, панель остаётся на месте. */
    private fun onDragEnd() {
        val view = overlayView ?: return
        val lp = params ?: return
        if (mode.value == PanelMode.EXPANDED) { persistPosition(); return }
        val (sw, _) = screenSize()
        animateTo(OverlayGeometry.snapToEdge(lp.x, view.width, sw), lp.y) { persistPosition() }
    }

    /** Размер содержимого изменился (развернули/свернули/спрятали) — держим окно в пределах экрана. */
    private fun onPanelSize(w: Int, h: Int) {
        val lp = params ?: return
        val (sw, sh) = screenSize()
        val target = when (mode.value) {
            PanelMode.HIDDEN, PanelMode.BUBBLE -> OverlayGeometry.snapToEdge(lp.x, w, sw) to lp.y.coerceIn(0, (sh - h).coerceAtLeast(0))
            PanelMode.EXPANDED -> OverlayGeometry.clamp(lp.x, lp.y, w, h, sw, sh)
        }
        animateTo(target.first, target.second) { persistPosition() }
    }

    private fun setMode(m: PanelMode) {
        mode.value = m
        if (m != PanelMode.HIDDEN) {
            val expanded = m == PanelMode.EXPANDED
            lifecycleScope.launch { appContainer.settings.setOverlayExpanded(expanded) }
        }
    }

    private fun persistPosition() {
        val lp = params ?: return
        val x = lp.x
        val y = lp.y
        lifecycleScope.launch { appContainer.settings.saveOverlayPosition(x, y) }
    }

    private fun openApp() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        )
    }

    override fun onDestroy() {
        removeStopButton()
        calibrationView?.let { v -> runCatching { windowManager?.removeView(v) } }
        calibrationView = null
        snapAnimator?.cancel()
        snapAnimator = null
        appContainer.screenshots.detach("overlay")
        overlayView?.let { v -> runCatching { windowManager?.removeView(v) } }
        overlayView = null
        params = null
        windowManager = null
        viewModelStore.clear()
        _running.value = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "overlay"
        private const val NOTIFICATION_ID = 42
        const val ACTION_STOP = "com.beenexus.overlay.STOP"
        const val ACTION_TOGGLE_HIDE = "com.beenexus.overlay.TOGGLE_HIDE"

        private val _running = MutableStateFlow(false)
        /** Состояние сервиса для экрана настроек (без ссылок на Context — без утечек). */
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
