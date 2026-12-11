package com.beenexus.features.autoconvert

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.Format
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.DataSource
import com.beenexus.core.models.ModuleId
import com.beenexus.core.models.RouteEdge
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.ButtonStyle
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusProgress
import com.beenexus.design.NexusTextField
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.features.autoconvert.domain.ConvertCalculator
import com.beenexus.features.autoconvert.domain.ConvertInput
import com.beenexus.features.autofly.domain.RouteFinder
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class ConvertViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    val edges: StateFlow<List<RouteEdge>> = c.routes.edges.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(pollen: Long?, capacity: Long?, rate: Double?, convert: Double?) = viewModelScope.launch {
        c.profiles.update { it.copy(pollen = pollen, bagCapacity = capacity, pollenPerSec = rate, convertPerSec = convert, source = DataSource.MANUAL) }
    }

    fun converted() = viewModelScope.launch {
        c.profiles.update { it.copy(pollen = 0, source = DataSource.MANUAL) }
        c.reminders.cancel(REMINDER_KEY)
    }

    fun remind(inSeconds: Double): Boolean =
        c.reminders.schedule(REMINDER_KEY, System.currentTimeMillis() + (inSeconds * 1000).toLong(),
            "Пора к улью", "По вашему расчёту рюкзак почти полон — летите конвертировать.")

    companion object { const val REMINDER_KEY = "convert" }
}

@Composable
fun ConvertScreen(onBack: () -> Unit, onOpenModule: (ModuleId) -> Unit) {
    val vm = nexusViewModel { ConvertViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val edges by vm.edges.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val p = s.profile

    var pollen by rememberSaveable { mutableStateOf("") }
    var capacity by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf("") }
    var convert by rememberSaveable { mutableStateOf("") }
    var travel by rememberSaveable { mutableStateOf("") }
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(s.loaded) {
        if (s.loaded && !initialized) {
            pollen = p.pollen?.toString().orEmpty()
            capacity = p.bagCapacity?.toString().orEmpty()
            rate = p.pollenPerSec?.toString().orEmpty()
            convert = p.convertPerSec?.toString().orEmpty()
            initialized = true
        }
    }

    val field = s.openSession?.fieldId ?: s.topField?.field?.id
    val measuredTravel = field?.let { RouteFinder(edges).shortest(it, GameCatalog.HIVE_NODE)?.seconds }
    val travelSec = Format.parseDouble(travel) ?: measuredTravel
    val cap = Format.parseLong(capacity)
    val plan = if (cap != null && cap > 0) runCatching {
        ConvertCalculator.plan(ConvertInput(Format.parseLong(pollen) ?: 0, cap, Format.parseDouble(rate), Format.parseDouble(convert), travelSec, s.settings.convertThreshold.toDouble()))
    }.getOrNull() else null

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO CONVERT", "Когда возвращаться к улью — по вашим данным", onBack = onBack) }
        item {
            GlassCard {
                SectionHeader("Рюкзак")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexusTextField(pollen, { pollen = it }, "Пыльца", Modifier.weight(1f), numeric = true)
                    NexusTextField(capacity, { capacity = it }, "Вместимость", Modifier.weight(1f), numeric = true)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexusTextField(rate, { rate = it }, "Сбор ед/с", Modifier.weight(1f), decimal = true)
                    NexusTextField(convert, { convert = it }, "Конверт ед/с", Modifier.weight(1f), decimal = true)
                }
                Spacer(Modifier.height(8.dp))
                NexusTextField(travel, { travel = it }, if (measuredTravel != null) "Полёт к улью, с (замер: ${measuredTravel.roundToInt()})" else "Полёт к улью, с", decimal = true)
                if (measuredTravel == null) {
                    Text("Замерьте путь поле → улей в AUTO FLY, и время подставится само.", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                }
                Spacer(Modifier.height(8.dp))
                NexusButton("Сохранить в профиль", {
                    vm.save(Format.parseLong(pollen), cap, Format.parseDouble(rate), Format.parseDouble(convert))
                    Toast.makeText(context, "Сохранено", Toast.LENGTH_SHORT).show()
                }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, icon = Icons.Rounded.Save)
            }
        }
        item {
            GlassCard(accent = if (plan?.convertNow == true) NexusColors.Danger else NexusColors.Blue) {
                SectionHeader("Расчёт")
                if (plan == null) {
                    Text("Укажите вместимость рюкзака больше 0.", color = NexusColors.TextSecondary)
                } else {
                    NexusProgress(plan.fill.toFloat(), color = if (plan.convertNow) NexusColors.Danger else NexusColors.Blue)
                    Spacer(Modifier.height(6.dp))
                    InfoRow("До полного рюкзака", plan.secondsToFull?.let { Format.duration((it * 1000).toLong()) } ?: "—")
                    InfoRow("Конвертация займёт", plan.convertSeconds?.let { Format.duration((it * 1000).toLong()) } ?: "—")
                    InfoRow("Выходить к улью через", plan.leaveInSeconds?.let { Format.duration((it * 1000).toLong()) } ?: "—", NexusColors.Gold)
                    Spacer(Modifier.height(6.dp))
                    plan.explanation.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusButton("Напомнить", {
                    val leave = plan?.leaveInSeconds
                    when {
                        leave == null -> Toast.makeText(context, "Нужна скорость сбора для прогноза", Toast.LENGTH_SHORT).show()
                        !vm.remind(leave) -> Toast.makeText(context, "Разрешите уведомления в Settings", Toast.LENGTH_SHORT).show()
                        else -> Toast.makeText(context, "Напомню через ${Format.duration((leave * 1000).toLong())}", Toast.LENGTH_SHORT).show()
                    }
                }, Modifier.weight(1f), icon = Icons.Rounded.Notifications)
                NexusButton("Конвертировал", {
                    vm.converted(); pollen = "0"
                }, Modifier.weight(1f), style = ButtonStyle.Secondary, icon = Icons.Rounded.Sync)
            }
        }
        item {
            NexusButton("Замерить путь в AUTO FLY", { onOpenModule(ModuleId.AUTO_FLY) }, Modifier.fillMaxWidth(), style = ButtonStyle.Ghost, icon = Icons.Rounded.Flight)
        }
    }
}
