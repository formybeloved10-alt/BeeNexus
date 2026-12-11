package com.beenexus.overlay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat

/** Единая точка запуска/остановки плавающей панели с проверкой разрешения. */
object OverlayController {

    fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** SYSTEM_ALERT_WINDOW выдаётся только через системный экран настроек. */
    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** @return false, если разрешения нет — сервис в этом случае не запускается. */
    fun start(context: Context): Boolean {
        if (!canDraw(context)) return false
        return runCatching {
            ContextCompat.startForegroundService(context, Intent(context, OverlayService::class.java))
        }.isSuccess
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, OverlayService::class.java))
    }
}
