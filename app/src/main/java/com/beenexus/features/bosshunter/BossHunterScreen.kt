package com.beenexus.features.bosshunter

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.ModuleId
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.ButtonStyle
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusColors
import com.beenexus.design.SectionHeader
import com.beenexus.features.automob.MobTimersLayout
import com.beenexus.features.automob.MobViewModel

@Composable
fun BossHunterScreen(onBack: () -> Unit, onOpenModule: (ModuleId) -> Unit) {
    val vm = nexusViewModel { MobViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val kills by vm.kills.collectAsStateWithLifecycle()
    val bossKills = kills.filter { GameCatalog.mob(it.mobId)?.isBoss == true }

    MobTimersLayout(
        title = "BOSS HUNTER",
        subtitle = "Каталог боссов, таймеры, подготовка улья, награды",
        statuses = s.mobStatuses.filter { it.mob.isBoss },
        kills = bossKills,
        vm = vm,
        onBack = onBack,
        header = {
            item {
                GlassCard(accent = NexusColors.Gold) {
                    SectionHeader("Сводка")
                    InfoRow("Готовы к бою (по вашим отметкам)", s.readyBosses.size.toString(), NexusColors.Success)
                    InfoRow("Всего побед над боссами", bossKills.size.toString())
                    val rewards = bossKills.filter { it.reward.isNotBlank() }
                    InfoRow("Записано наград", rewards.size.toString())
                    rewards.take(3).forEach {
                        Text("• ${GameCatalog.mob(it.mobId)?.name}: ${it.reward}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    }
                    Spacer(Modifier.height(8.dp))
                    NexusButton("Атакующие бусты (AUTO ITEMS)", { onOpenModule(ModuleId.AUTO_ITEMS) }, Modifier.fillMaxWidth(),
                        style = ButtonStyle.Secondary, icon = Icons.Rounded.Bolt)
                }
            }
        },
        extra = { st ->
            val prep = vm.engine.prep(st.mob, s.hive)
            Spacer(Modifier.height(6.dp))
            Text("Подготовка улья", style = MaterialTheme.typography.labelMedium, color = if (prep.ready) NexusColors.Success else NexusColors.Warning)
            InfoRow("Пчёл / атакующих", "${prep.beeCount} / ${prep.attackBees}")
            InfoRow("Награды", st.mob.rewards)
            prep.tips.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
        }
    )
}
