package com.beenexus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.beenexus.app.NexusApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NexusApp() }
    }

    // Автоимпорт скриншотов работает, пока приложение на экране (и пока запущена панель).
    override fun onStart() {
        super.onStart()
        appContainer.screenshots.attach("activity")
    }

    override fun onStop() {
        appContainer.screenshots.detach("activity")
        super.onStop()
    }
}
