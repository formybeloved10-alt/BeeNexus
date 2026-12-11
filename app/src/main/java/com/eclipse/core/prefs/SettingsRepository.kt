package com.eclipse.core.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("eclipse_settings")

data class AppSettings(
    // Внешний вид и анимации
    val reducedMotion: Boolean = false,
    val particles: Boolean = true,
    val parallax: Boolean = true,
    val haptics: Boolean = true,
    // Редактор
    val editorFontSize: Int = 14,
    val lineNumbers: Boolean = true,
    val autosave: Boolean = true,
    val tabSize: Int = 4,
    val autoIndent: Boolean = true,
    // Рантайм
    val timeLimitSec: Int = 10,
    val memoryLimitMb: Int = 64,
    val allowOs: Boolean = true,
    val allowDebug: Boolean = false,
    val allowWait: Boolean = true,
    val clearConsoleOnRun: Boolean = false,
    // Профиль (локальный, без регистрации)
    val nickname: String = "",
    val lastScriptId: Long = 0L
) {
    val tab: String get() = " ".repeat(tabSize)
}

class SettingsRepository(private val context: Context) {
    private object K {
        val reducedMotion = booleanPreferencesKey("reduced_motion")
        val particles = booleanPreferencesKey("particles")
        val parallax = booleanPreferencesKey("parallax")
        val haptics = booleanPreferencesKey("haptics")
        val fontSize = intPreferencesKey("editor_font_size")
        val lineNumbers = booleanPreferencesKey("line_numbers")
        val autosave = booleanPreferencesKey("autosave")
        val tabSize = intPreferencesKey("tab_size")
        val autoIndent = booleanPreferencesKey("auto_indent")
        val timeLimit = intPreferencesKey("time_limit_sec")
        val memoryLimit = intPreferencesKey("memory_limit_mb")
        val allowOs = booleanPreferencesKey("allow_os")
        val allowDebug = booleanPreferencesKey("allow_debug")
        val allowWait = booleanPreferencesKey("allow_wait")
        val clearOnRun = booleanPreferencesKey("clear_console_on_run")
        val nickname = stringPreferencesKey("nickname")
        val lastScript = longPreferencesKey("last_script_id")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p -> p.toSettings() }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            reducedMotion = this[K.reducedMotion] ?: d.reducedMotion,
            particles = this[K.particles] ?: d.particles,
            parallax = this[K.parallax] ?: d.parallax,
            haptics = this[K.haptics] ?: d.haptics,
            editorFontSize = (this[K.fontSize] ?: d.editorFontSize).coerceIn(10, 24),
            lineNumbers = this[K.lineNumbers] ?: d.lineNumbers,
            autosave = this[K.autosave] ?: d.autosave,
            tabSize = (this[K.tabSize] ?: d.tabSize).coerceIn(2, 8),
            autoIndent = this[K.autoIndent] ?: d.autoIndent,
            timeLimitSec = (this[K.timeLimit] ?: d.timeLimitSec).coerceIn(1, 120),
            memoryLimitMb = (this[K.memoryLimit] ?: d.memoryLimitMb).coerceIn(4, 512),
            allowOs = this[K.allowOs] ?: d.allowOs,
            allowDebug = this[K.allowDebug] ?: d.allowDebug,
            allowWait = this[K.allowWait] ?: d.allowWait,
            clearConsoleOnRun = this[K.clearOnRun] ?: d.clearConsoleOnRun,
            nickname = this[K.nickname] ?: d.nickname,
            lastScriptId = this[K.lastScript] ?: d.lastScriptId
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val n = transform(p.toSettings())
            p[K.reducedMotion] = n.reducedMotion
            p[K.particles] = n.particles
            p[K.parallax] = n.parallax
            p[K.haptics] = n.haptics
            p[K.fontSize] = n.editorFontSize
            p[K.lineNumbers] = n.lineNumbers
            p[K.autosave] = n.autosave
            p[K.tabSize] = n.tabSize
            p[K.autoIndent] = n.autoIndent
            p[K.timeLimit] = n.timeLimitSec
            p[K.memoryLimit] = n.memoryLimitMb
            p[K.allowOs] = n.allowOs
            p[K.allowDebug] = n.allowDebug
            p[K.allowWait] = n.allowWait
            p[K.clearOnRun] = n.clearConsoleOnRun
            p[K.nickname] = n.nickname
            p[K.lastScript] = n.lastScriptId
        }
    }
}
