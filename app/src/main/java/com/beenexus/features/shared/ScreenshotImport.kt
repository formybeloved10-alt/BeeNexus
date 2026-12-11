package com.beenexus.features.shared

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.ScreenshotOcr
import com.beenexus.core.common.ScreenshotParser
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.DataSource
import com.beenexus.design.ButtonStyle
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.features.dashboard.ImportConfirmDialog
import com.beenexus.features.dashboard.ImportState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Импорт скриншота из любого экрана: OCR на устройстве → числа показываются на подтверждение →
 * сохраняются в профиль (мёд, пыльца, рюкзак). Adaptive Smart Farm сразу пересчитывается.
 */
class ScreenshotImportViewModel(private val c: AppContainer, appContext: Context) : ViewModel() {
    private val ocr = ScreenshotOcr(appContext.applicationContext)
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved.asStateFlow()

    fun recognize(uri: Uri) = viewModelScope.launch {
        _state.value = ImportState.Processing
        _state.value = runCatching { ocr.recognize(uri) }.fold(
            onSuccess = { text ->
                val parsed = ScreenshotParser.parse(text)
                if (parsed.all.isEmpty()) ImportState.Failed("На скриншоте не найдено чисел. Нужен кадр с мёдом и рюкзаком.")
                else ImportState.Ready(parsed)
            },
            onFailure = { ImportState.Failed("Ошибка распознавания: ${it.message ?: "неизвестно"}") }
        )
    }

    fun apply(honey: Long?, pollen: Long?, capacity: Long?) = viewModelScope.launch {
        c.profiles.update { p ->
            p.copy(
                honey = honey ?: p.honey,
                pollen = pollen ?: p.pollen,
                bagCapacity = capacity ?: p.bagCapacity,
                source = DataSource.SCREENSHOT
            )
        }
        _state.value = ImportState.Idle
        _saved.value = true
    }

    fun consumeSaved() { _saved.value = false }
    fun cancel() { _state.value = ImportState.Idle }
}

@Composable
fun ScreenshotImportButton(modifier: Modifier = Modifier, text: String = "Скриншот") {
    val context = LocalContext.current
    val vm = nexusViewModel { ScreenshotImportViewModel(it, context) }
    val state by vm.state.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) vm.recognize(uri)
    }
    LaunchedEffect(saved) {
        if (saved) {
            Toast.makeText(context, "Данные со скриншота сохранены — рекомендации пересчитаны", Toast.LENGTH_SHORT).show()
            vm.consumeSaved()
        }
    }
    NexusButton(text, {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }, modifier, style = ButtonStyle.Secondary, icon = Icons.Rounded.Image)

    when (val st = state) {
        ImportState.Idle -> Unit
        ImportState.Processing -> NexusDialog("Распознавание…", { vm.cancel() }, "Ок", onConfirm = { vm.cancel() }, confirmEnabled = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = NexusColors.Violet)
                Spacer(Modifier.padding(8.dp))
                Text("Текст читается прямо на устройстве.")
            }
        }
        is ImportState.Failed -> NexusDialog("Импорт не удался", { vm.cancel() }, "Понятно", onConfirm = { vm.cancel() }) { Text(st.message) }
        is ImportState.Ready -> ImportConfirmDialog(st, onDismiss = { vm.cancel() }, onApply = vm::apply)
    }
}
