package com.beenexus.features.autoimport

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.beenexus.core.common.ScreenshotOcr
import com.beenexus.core.common.ScreenshotParser
import com.beenexus.core.database.SampleDao
import com.beenexus.core.database.ScreenSampleEntity
import com.beenexus.core.models.DataSource
import com.beenexus.core.preferences.SettingsRepository
import com.beenexus.data.repository.ProfileRepository
import com.beenexus.features.autoimport.domain.AutoMetrics
import com.beenexus.features.autoimport.domain.Sample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ImportStatus(
    val lastImportAt: Long? = null,
    val lastMessage: String? = null,
    val imported: Int = 0
)

/**
 * Автоимпорт: новые скриншоты игрока из галереи распознаются на устройстве (ML Kit),
 * значения HUD Bee Swarm Simulator сразу записываются в профиль, а по серии скриншотов
 * считаются скорость сбора и конвертации.
 *
 * Читаются только файлы скриншотов, которые игрок сделал сам; игра не читается и не управляется.
 * Работает, пока открыто приложение или запущена плавающая панель.
 */
class ScreenshotAutoImporter(
    context: Context,
    private val scope: CoroutineScope,
    private val profiles: ProfileRepository,
    private val samples: SampleDao,
    private val settings: SettingsRepository
) {
    private val appContext = context.applicationContext
    private val ocr = ScreenshotOcr(appContext)
    private val mutex = Mutex()
    private var observer: ContentObserver? = null
    private var pending: Job? = null

    private val _status = MutableStateFlow(ImportStatus())
    val status: StateFlow<ImportStatus> = _status.asStateFlow()

    val permission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private val owners = mutableSetOf<String>()

    /** Кто держит наблюдение: «activity» (приложение на экране) и/или «overlay» (панель запущена). */
    @Synchronized
    fun attach(owner: String) {
        owners += owner
        startWatching()
        scope.launch { scanNow() }
    }

    @Synchronized
    fun detach(owner: String) {
        owners -= owner
        if (owners.isEmpty()) stopWatching()
    }

    /** Подписка на новые изображения. */
    fun startWatching() {
        if (observer != null || !hasPermission()) return
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                pending?.cancel()
                // Файл скриншота дописывается не мгновенно — ждём, затем сканируем.
                pending = scope.launch { delay(1_500); scanNow() }
            }
        }
        runCatching {
            appContext.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, obs)
            observer = obs
        }
    }

    fun stopWatching() {
        observer?.let { runCatching { appContext.contentResolver.unregisterContentObserver(it) } }
        observer = null
        pending?.cancel()
    }

    /** Обработать скриншоты, появившиеся после последнего просмотренного. @return сколько применено. */
    suspend fun scanNow(): Int = mutex.withLock {
        if (!settings.settings.first().autoImport || !hasPermission()) return@withLock 0
        val since = settings.lastScreenshotSeen()
        val shots = withContext(Dispatchers.IO) { querySince(since) }
        if (shots.isEmpty()) return@withLock 0
        var applied = 0
        shots.sortedBy { it.takenAt }.forEach { shot ->
            if (processShot(shot)) applied++
            settings.setLastScreenshotSeen(maxOf(settings.lastScreenshotSeen(), shot.addedAt))
        }
        if (applied > 0) updateMetrics()
        applied
    }

    private data class Shot(val uri: Uri, val takenAt: Long, val addedAt: Long)

    private fun querySince(sinceMs: Long): List<Shot> {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH
        )
        val selection = "${MediaStore.Images.Media.DATE_ADDED} > ?"
        val args = arrayOf((sinceMs / 1000).toString())
        val out = mutableListOf<Shot>()
        appContext.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, selection, args,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            while (c.moveToNext() && out.size < MAX_PER_SCAN) {
                val name = c.getString(nameCol).orEmpty()
                val path = c.getString(pathCol).orEmpty()
                val isScreenshot = name.contains("screenshot", true) || path.contains("screenshot", true) ||
                    name.contains("скриншот", true) || path.contains("скриншот", true)
                if (!isScreenshot) continue
                val added = c.getLong(addedCol) * 1000
                val taken = c.getLong(takenCol).takeIf { it > 0 } ?: added
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
                out += Shot(uri, taken, added)
            }
        }
        return out
    }

    private suspend fun processShot(shot: Shot): Boolean {
        val text = runCatching { ocr.recognize(shot.uri) }.getOrNull() ?: return false
        val r = ScreenshotParser.parseBss(text)
        if (!r.reliable) return false   // не скриншот игры (или HUD не виден)
        val previous = profiles.current()
        val honey = r.honey?.takeIf { AutoMetrics.plausibleHoney(previous.honey, it) }
        val id = samples.insert(ScreenSampleEntity(0, shot.takenAt, honey, r.pollen, r.capacity, shot.uri.toString()))
        if (id == -1L) return false     // уже обработан
        profiles.update { p ->
            p.copy(
                honey = honey ?: p.honey,
                pollen = r.pollen ?: p.pollen,
                bagCapacity = r.capacity ?: p.bagCapacity,
                source = DataSource.SCREENSHOT
            )
        }
        val parts = buildList {
            honey?.let { add("мёд") }
            if (r.pollen != null) add("рюкзак")
        }
        _status.value = ImportStatus(System.currentTimeMillis(), "Со скриншота: ${parts.joinToString(" и ")}", _status.value.imported + 1)
        return true
    }

    /** Пересчитать скорость сбора и конвертации по скриншотам за последние 2 часа. */
    private suspend fun updateMetrics() {
        val now = System.currentTimeMillis()
        samples.deleteOlder(now - 14L * 24 * 3_600_000)
        val recent = samples.since(now - 2 * 3_600_000L).map { Sample(it.takenAt, it.honey, it.pollen, it.capacity) }
        val gather = AutoMetrics.pollenRate(recent)
        val convert = AutoMetrics.convertRate(recent)
        if (gather != null || convert != null) {
            profiles.update { p -> p.copy(pollenPerSec = gather ?: p.pollenPerSec, convertPerSec = convert ?: p.convertPerSec) }
            val msg = buildList {
                gather?.let { add("сбор ${it.toInt()}/с") }
                convert?.let { add("конвертация ${it.toInt()}/с") }
            }.joinToString(", ")
            _status.value = _status.value.copy(lastMessage = (_status.value.lastMessage ?: "") + " · замер: $msg")
        }
    }

    companion object {
        private const val MAX_PER_SCAN = 15
    }
}
