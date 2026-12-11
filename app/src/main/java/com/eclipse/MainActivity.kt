package com.eclipse

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eclipse.core.prefs.AppSettings
import com.eclipse.design.EclipseTheme
import com.eclipse.design.MotionPrefs
import com.eclipse.ui.EclipseRoot

class MainActivity : ComponentActivity() {
    /** Файл, открытый «через» ECLIPSE из файлового менеджера. */
    private val incoming = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#030303"))
        )
        super.onCreate(savedInstanceState)
        val container = (application as EclipseApp).container
        incoming.value = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
            val motion = MotionPrefs(
                reduced = settings.reducedMotion || systemAnimationsOff(),
                particles = settings.particles,
                parallax = settings.parallax,
                haptics = settings.haptics
            )
            EclipseTheme(motion) {
                EclipseRoot(container, settings, incoming.value) { incoming.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) incoming.value = intent.data
    }

    /** Если в системе отключены анимации — уважаем это так же, как Reduced Motion. */
    private fun systemAnimationsOff(): Boolean = runCatching {
        android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)
}
