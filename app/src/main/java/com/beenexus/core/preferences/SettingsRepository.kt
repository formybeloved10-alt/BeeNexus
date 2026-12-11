package com.beenexus.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.beenexus.core.models.ModuleId
import com.beenexus.features.autoitems.domain.BoostMode
import com.beenexus.features.besthive.domain.HivePreset
import com.beenexus.features.macro.domain.MacroConfig
import com.beenexus.features.smartfarm.domain.FarmGoal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "bee_nexus_settings")

data class AppSettings(
    val enabledModules: Set<ModuleId> = ModuleId.entries.toSet(),
    val convertThreshold: Float = 0.95f,
    val boostMode: BoostMode = BoostMode.BALANCED,
    val hivePreset: HivePreset = HivePreset.LEVEL,
    val reduceMotion: Boolean = false,
    val notifications: Boolean = true,
    val unavailableFields: Set<String> = emptySet(),
    val overlayOpacity: Float = 0.94f,
    /** Цель Adaptive Smart Farm. Режим ECO/BALANCED/MAX FARM общий с AUTO ITEMS ([boostMode]). */
    val farmGoal: FarmGoal = FarmGoal.AUTO,
    /** Автоимпорт скриншотов игры (мёд, пыльца, рюкзак, автозамеры). */
    val autoImport: Boolean = false
)

data class OverlayPosition(val x: Int, val y: Int, val expanded: Boolean)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val modules = stringSetPreferencesKey("enabled_modules")
        val threshold = floatPreferencesKey("convert_threshold")
        val boostMode = stringPreferencesKey("boost_mode")
        val hivePreset = stringPreferencesKey("hive_preset")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val notifications = booleanPreferencesKey("notifications")
        val unavailableFields = stringSetPreferencesKey("unavailable_fields")
        val overlayOpacity = floatPreferencesKey("overlay_opacity")
        val overlayX = intPreferencesKey("overlay_x")
        val overlayY = intPreferencesKey("overlay_y")
        val overlayExpanded = booleanPreferencesKey("overlay_expanded")
        val farmGoal = stringPreferencesKey("farm_goal")
        val autoImport = booleanPreferencesKey("auto_import")
        val lastShot = longPreferencesKey("last_screenshot_seen")
        val macro = stringPreferencesKey("macro_config")
    }

    private val data: Flow<Preferences> = context.dataStore.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val settings: Flow<AppSettings> = data.map { p ->
        AppSettings(
            enabledModules = p[Keys.modules]?.mapNotNull { ModuleId.fromName(it) }?.toSet() ?: ModuleId.entries.toSet(),
            convertThreshold = p[Keys.threshold] ?: 0.95f,
            boostMode = BoostMode.fromName(p[Keys.boostMode]),
            hivePreset = HivePreset.fromName(p[Keys.hivePreset]),
            reduceMotion = p[Keys.reduceMotion] ?: false,
            notifications = p[Keys.notifications] ?: true,
            unavailableFields = p[Keys.unavailableFields] ?: emptySet(),
            overlayOpacity = p[Keys.overlayOpacity] ?: 0.94f,
            farmGoal = FarmGoal.fromName(p[Keys.farmGoal]),
            autoImport = p[Keys.autoImport] ?: false
        )
    }

    val overlayPosition: Flow<OverlayPosition> = data.map { p ->
        OverlayPosition(p[Keys.overlayX] ?: 24, p[Keys.overlayY] ?: 240, p[Keys.overlayExpanded] ?: true)
    }

    suspend fun setModuleEnabled(id: ModuleId, enabled: Boolean) = context.dataStore.edit { p ->
        val current = p[Keys.modules] ?: ModuleId.entries.map { it.name }.toSet()
        p[Keys.modules] = if (enabled) current + id.name else current - id.name
    }

    suspend fun setConvertThreshold(v: Float) = context.dataStore.edit { it[Keys.threshold] = v.coerceIn(0.5f, 1f) }
    suspend fun setBoostMode(m: BoostMode) = context.dataStore.edit { it[Keys.boostMode] = m.name }
    suspend fun setHivePreset(p: HivePreset) = context.dataStore.edit { it[Keys.hivePreset] = p.name }
    /** Включение автоимпорта: старые скриншоты не трогаем — отсчёт с текущего момента. */
    suspend fun setAutoImport(enabled: Boolean) = context.dataStore.edit {
        it[Keys.autoImport] = enabled
        if (enabled) it[Keys.lastShot] = System.currentTimeMillis()
    }

    suspend fun lastScreenshotSeen(): Long = data.first()[Keys.lastShot] ?: System.currentTimeMillis()
    suspend fun setLastScreenshotSeen(t: Long) = context.dataStore.edit { it[Keys.lastShot] = t }

    /** Настройки макроса (калибровка, узор, маршруты). */
    val macroConfig: Flow<MacroConfig> = data.map { MacroConfig.decode(it[Keys.macro]) }
    suspend fun saveMacroConfig(cfg: MacroConfig) = context.dataStore.edit { it[Keys.macro] = cfg.encode() }

    suspend fun setFarmGoal(g: FarmGoal) = context.dataStore.edit { it[Keys.farmGoal] = g.name }
    suspend fun setReduceMotion(v: Boolean) = context.dataStore.edit { it[Keys.reduceMotion] = v }
    suspend fun setNotifications(v: Boolean) = context.dataStore.edit { it[Keys.notifications] = v }
    suspend fun setOverlayOpacity(v: Float) = context.dataStore.edit { it[Keys.overlayOpacity] = v.coerceIn(0.5f, 1f) }

    suspend fun setFieldUnavailable(fieldId: String, unavailable: Boolean) = context.dataStore.edit { p ->
        val cur = p[Keys.unavailableFields] ?: emptySet()
        p[Keys.unavailableFields] = if (unavailable) cur + fieldId else cur - fieldId
    }

    suspend fun saveOverlayPosition(x: Int, y: Int) = context.dataStore.edit {
        it[Keys.overlayX] = x
        it[Keys.overlayY] = y
    }

    suspend fun setOverlayExpanded(expanded: Boolean) = context.dataStore.edit { it[Keys.overlayExpanded] = expanded }

    suspend fun clear() = context.dataStore.edit { it.clear() }
}
