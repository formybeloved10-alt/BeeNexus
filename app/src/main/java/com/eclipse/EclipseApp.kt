package com.eclipse

import android.app.Application
import com.eclipse.core.db.EclipseDatabase
import com.eclipse.core.prefs.SettingsRepository
import com.eclipse.core.repo.ConsoleRepository
import com.eclipse.core.repo.ScriptRepository
import com.eclipse.core.repo.ScriptRunner
import com.eclipse.core.repo.Templates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Ручное внедрение зависимостей: один контейнер на приложение. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = EclipseDatabase.create(app)
    val settings = SettingsRepository(app)
    val scripts = ScriptRepository(db.scripts())
    val console = ConsoleRepository(db.logs(), scope)
    val runner = ScriptRunner(scripts, console, settings, scope)
}

class EclipseApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Первый запуск: пример скрипта, чтобы было с чего начать.
        container.scope.launch {
            if (container.scripts.count() == 0) {
                container.scripts.create("hello.luau", Templates.HELLO, "Тесты", "Пример")
                container.scripts.create("timer.luau", Templates.TIMER, "Утилиты", "Пример")
            }
        }
    }
}
