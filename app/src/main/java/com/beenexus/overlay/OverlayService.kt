package com.beenexus.overlay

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
            val view = ComposeView(this@OverlayService).apply {
                setViewTreeLifecycleOwner(this@OverlayService)
                setViewTreeSavedStateRegistryOwner(this@OverlayService)
                setViewTreeViewModelStoreOwner(this@OverlayService)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    NexusTheme {
                        OverlayPanel(
                            state = container.state.snapshot,
                            initiallyExpanded = pos.expanded,
                            onDrag = this@OverlayService::moveBy,
                            onDragEnd = this@OverlayService::persistPosition,
                            onExpandedChange = { expanded ->
                                lifecycleScope.launch { container.settings.setOverlayExpanded(expanded) }
                            },
                            onOpenApp = this@OverlayService::openApp,
                            actions = OverlayActions(container, container.appScope),
                            onClose = { stopSelf() }
                        )
                    }
                }
            }
            try {
                wm.addView(view, lp)
                overlayView = view
            } catch (e: Exception) {
                // BadTokenException / SecurityException: разрешение пропало между проверкой и показом.
                stopSelf()
            }
        }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val view = overlayView ?: return
        val lp = params ?: return
        val metrics = resources.displayMetrics
        val (nx, ny) = OverlayGeometry.clamp(
            lp.x + dx.toInt(), lp.y + dy.toInt(), view.width, view.height, metrics.widthPixels, metrics.heightPixels
        )
        lp.x = nx
        lp.y = ny
        runCatching { windowManager?.updateViewLayout(view, lp) }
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

        private val _running = MutableStateFlow(false)
        /** Состояние сервиса для экрана настроек (без ссылок на Context — без утечек). */
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
