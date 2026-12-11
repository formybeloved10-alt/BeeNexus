package com.beenexus.features.automob

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.Format
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.MobKill
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusProgress
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.features.bosshunter.domain.MobStatus
import com.beenexus.features.shared.rememberNow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Общая логика AUTO MOB и BOSS HUNTER. */
class MobViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    val kills: StateFlow<List<MobKill>> = c.mobs.kills.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val engine = c.mobEngine

    fun recordKill(status: MobStatus, reward: String, remind: Boolean): Boolean {
        viewModelScope.launch { c.mobs.recordKill(status.mob.id, reward.trim()) }
        if (!remind) return true
        return c.reminders.schedule(
            "mob_${status.mob.id}", System.currentTimeMillis() + status.respawnMinutes * 60_000L,
            "${status.mob.name} снова доступен", "Таймер возрождения по вашей отметке истёк."
        )
    }

    fun deleteKill(id: Long) = viewModelScope.launch { c.mobs.deleteKill(id) }
    fun setOverride(mobId: String, minutes: Int?) = viewModelScope.launch { c.mobs.setOverride(mobId, minutes) }
}

@Composable
fun MobScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { MobViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val kills by vm.kills.collectAsStateWithLifecycle()
    MobTimersLayout(
        title = "AUTO MOB",
        subtitle = "Таймеры мобов по вашим отметкам побед",
        statuses = s.mobStatuses.filter { !it.mob.isBoss },
        kills = kills.filter { GameCatalog.mob(it.mobId)?.isBoss == false },
        vm = vm,
        onBack = onBack
    )
}

@Composable
fun MobTimersLayout(
    title: String,
    subtitle: String,
    statuses: List<MobStatus>,
    kills: List<MobKill>,
    vm: MobViewModel,
    onBack: () -> Unit,
    header: LazyListScope.() -> Unit = {},
    extra: @Composable (MobStatus) -> Unit = {}
) {
    val now = rememberNow()
    val context = LocalContext.current
    var killing by rememberSaveable { mutableStateOf<String?>(null) }
    var overriding by rememberSaveable { mutableStateOf<String?>(null) }
    val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader(title, subtitle, onBack = onBack) }
        header()
        item {
            Text("Время возрождения — справочное; нажмите на таймер, чтобы указать своё значение.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        }
        items(statuses, key = { it.mob.id }) { st ->
            val remaining = st.availableAt?.let { (it - now).coerceAtLeast(0) } ?: 0L
            val ready = remaining == 0L
            GlassCard(accent = if (ready) NexusColors.Success else NexusColors.Danger) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(st.mob.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                        Text(st.mob.location, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    }
                    when {
                        st.lastKill == null -> Pill("НЕ ОТСЛЕЖИВАЕТСЯ", NexusColors.TextMuted)
                        ready -> Pill("ДОСТУПЕН", NexusColors.Success)
                        else -> Text(Format.duration(remaining), style = MaterialTheme.typography.titleMedium, color = NexusColors.Gold)
                    }
                }
                if (st.lastKill != null && !ready) {
                    NexusProgress(1f - remaining.toFloat() / (st.respawnMinutes * 60_000f), color = NexusColors.Danger, height = 4.dp)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    NexusChip("Победил", false, { killing = st.mob.id }, accent = NexusColors.Success)
                    NexusChip("Таймер: ${Format.minutesHuman(st.respawnMinutes * 60_000L)}", false, { overriding = st.mob.id })
                }
                extra(st)
            }
        }
        item { SectionHeader("История побед", "${kills.size}") }
        items(kills.take(30), key = { it.id }) { k ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(GameCatalog.mob(k.mobId)?.name ?: k.mobId, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                        Text(fmt.format(Date(k.killedAt)) + if (k.reward.isNotBlank()) " · ${k.reward}" else "",
                            style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    }
                    IconButton(onClick = { vm.deleteKill(k.id) }) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    killing?.let { id ->
        val st = statuses.firstOrNull { it.mob.id == id }
        if (st != null) {
            var reward by rememberSaveable { mutableStateOf("") }
            var remind by rememberSaveable { mutableStateOf(true) }
            NexusDialog("Победа: ${st.mob.name}", { killing = null }, "Записать", onConfirm = {
                val ok = vm.recordKill(st, reward, remind)
                if (remind && !ok) Toast.makeText(context, "Напоминание не создано: разрешите уведомления", Toast.LENGTH_SHORT).show()
                killing = null
            }) {
                NexusTextField(reward, { reward = it }, "Награда (необязательно)")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Notifications, null, tint = NexusColors.Gold)
                    Spacer(Modifier.width(8.dp))
                    Text("Напомнить о возрождении", modifier = Modifier.weight(1f))
                    com.beenexus.design.NexusSwitch(remind, { remind = it })
                }
            }
        }
    }
    overriding?.let { id ->
        val st = statuses.firstOrNull { it.mob.id == id }
        if (st != null) {
            var minutes by rememberSaveable { mutableStateOf(st.respawnMinutes.toString()) }
            NexusDialog("Таймер: ${st.mob.name}", { overriding = null }, "Сохранить", onConfirm = {
                vm.setOverride(st.mob.id, minutes.toIntOrNull()?.takeIf { it > 0 })
                overriding = null
            }) {
                InfoRow("Справочное значение", "${st.mob.respawnMinutes} мин")
                NexusTextField(minutes, { minutes = it }, "Минут до возрождения", numeric = true)
                Text("Оставьте пустым, чтобы вернуть справочное.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

