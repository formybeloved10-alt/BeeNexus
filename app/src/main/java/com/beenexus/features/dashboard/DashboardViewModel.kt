package com.beenexus.features.dashboard

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.DetectedNumbers
import com.beenexus.core.common.ScreenshotOcr
import com.beenexus.core.common.ScreenshotParser
import com.beenexus.core.models.DataSource
import com.beenexus.core.models.PlayerProfile
import com.beenexus.data.NexusSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState
    data object Processing : ImportState
    data class Ready(val numbers: DetectedNumbers) : ImportState
    data class Failed(val message: String) : ImportState
}

class DashboardViewModel(private val c: AppContainer, appContext: Context) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    private val ocr = ScreenshotOcr(appContext.applicationContext)

    private val _import = MutableStateFlow<ImportState>(ImportState.Idle)
    val import: StateFlow<ImportState> = _import.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun consumeMessage() = _message.update { null }

    fun saveProfile(profile: PlayerProfile) = viewModelScope.launch {
        runCatching { c.profiles.save(profile.copy(source = DataSource.MANUAL)) }
            .onSuccess { _message.value = "Данные сохранены" }
            .onFailure { _message.value = "Не удалось сохранить: ${it.message}" }
    }

    fun importScreenshot(uri: Uri) = viewModelScope.launch {
        _import.value = ImportState.Processing
        _import.value = runCatching { ocr.recognize(uri) }
            .fold(
                onSuccess = { text ->
                    val parsed = ScreenshotParser.parse(text)
                    if (parsed.all.isEmpty()) ImportState.Failed("На скриншоте не найдено чисел. Попробуйте кадр с мёдом и рюкзаком.")
                    else ImportState.Ready(parsed)
                },
                onFailure = { ImportState.Failed("Ошибка распознавания: ${it.message ?: "неизвестно"}") }
            )
    }

    fun applyImport(honey: Long?, pollen: Long?, capacity: Long?) = viewModelScope.launch {
        c.profiles.update { p ->
            p.copy(
                honey = honey ?: p.honey,
                pollen = pollen ?: p.pollen,
                bagCapacity = capacity ?: p.bagCapacity,
                source = DataSource.SCREENSHOT
            )
        }
        _import.value = ImportState.Idle
        _message.value = "Данные со скриншота сохранены"
    }

    fun cancelImport() { _import.value = ImportState.Idle }

    fun startSession(fieldId: String?, honey: Long?) = viewModelScope.launch {
        // Активный инструмент из AUTO DIG попадает в сессию для статистики использования.
        val tool = c.tools.tools.first().firstOrNull { it.active }?.id
        c.sessions.start(fieldId, honey, tool)
        if (honey != null) c.profiles.update { it.copy(honey = honey, source = DataSource.MANUAL) }
    }

    fun stopSession(id: Long, honeyEnd: Long?, pollen: Long?, notes: String) = viewModelScope.launch {
        c.sessions.stop(id, honeyEnd, pollen, notes)
        if (honeyEnd != null) c.profiles.update { it.copy(honey = honeyEnd, source = DataSource.MANUAL) }
        _message.value = "Сессия сохранена в статистику"
    }
}
