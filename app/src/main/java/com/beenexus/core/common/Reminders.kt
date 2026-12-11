package com.beenexus.core.common

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.beenexus.MainActivity
import com.beenexus.R

/**
 * Локальные напоминания через AlarmManager (без сервера). Используются AUTO CONVERT,
 * таймерами бустов и мобов. Неточные будильники не требуют спец-разрешения.
 */
class ReminderScheduler(private val context: Context) {

    fun canNotify(): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    /** @return false, если уведомления запрещены — UI покажет подсказку. */
    fun schedule(key: String, atMillis: Long, title: String, text: String): Boolean {
        if (!canNotify()) return false
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        val trigger = atMillis.coerceAtLeast(System.currentTimeMillis() + 1_000)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending(key, title, text))
        return true
    }

    fun cancel(key: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pending(key, "", ""))
    }

    private fun pending(key: String, title: String, text: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_REMIND + key
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_TEXT, text)
        }
        return PendingIntent.getBroadcast(
            context, key.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ID = "reminders"
        private const val ACTION_REMIND = "com.beenexus.REMIND."
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission") // разрешение проверяется явно выше
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.ensureChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_overlay)
            .setContentTitle(intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "BEE NEXUS")
            .setContentText(intent.getStringExtra(ReminderScheduler.EXTRA_TEXT) ?: "")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(intent.action.hashCode(), notification)
        } catch (_: SecurityException) {
            // Разрешение отозвано между проверкой и показом — просто пропускаем.
        }
    }
}
