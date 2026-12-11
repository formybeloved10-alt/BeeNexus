package com.beenexus.features.bosshunter.domain

import com.beenexus.core.models.BeeRole
import com.beenexus.core.models.BeeType
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.Mob
import com.beenexus.core.models.MobKill
import com.beenexus.data.catalog.GameCatalog

data class MobStatus(
    val mob: Mob,
    val respawnMinutes: Int,
    val lastKill: MobKill?,
    val availableAt: Long?,
    val ready: Boolean,
    val remainingMs: Long
)

data class HivePrep(
    val ready: Boolean,
    val beeCount: Int,
    val attackBees: Int,
    val tips: List<String>
)

/** Таймеры мобов/боссов по журналу побед игрока и подготовка улья. */
class MobTimerEngine(private val beeLookup: (String) -> BeeType? = GameCatalog::bee) {

    fun statuses(mobs: List<Mob>, kills: List<MobKill>, overrides: Map<String, Int>, now: Long): List<MobStatus> {
        val lastByMob = kills.groupBy { it.mobId }.mapValues { (_, v) -> v.maxBy { it.killedAt } }
        return mobs.map { mob ->
            val respawn = overrides[mob.id] ?: mob.respawnMinutes
            val last = lastByMob[mob.id]
            val at = last?.let { it.killedAt + respawn * 60_000L }
            val remaining = at?.let { (it - now).coerceAtLeast(0) } ?: 0L
            // Нет записи о победе — статус «готов (не отслеживался)».
            MobStatus(mob, respawn, last, at, remaining == 0L, remaining)
        }
    }

    fun prep(mob: Mob, hive: List<HiveBee>): HivePrep {
        val count = hive.size
        val attack = hive.count { beeLookup(it.typeId)?.roles?.contains(BeeRole.ATTACK) == true }
        val avg = if (hive.isEmpty()) 0.0 else hive.map { it.level }.average()
        val tips = mutableListOf<String>()
        if (count < mob.recommendedBees) tips += "Рекомендуется от ${mob.recommendedBees} пчёл (сейчас $count)."
        if (attack < 3 && mob.isBoss) tips += "Мало атакующих пчёл ($attack). Пресет Best Quest Hive подберёт состав."
        if (mob.isBoss && avg < 8) tips += "Средний уровень пчёл ${"%.1f".format(avg)} — бой может затянуться."
        if (mob.isBoss) tips += "Перед боем используйте атакующие бусты (Stinger) — проверьте AUTO ITEMS."
        if (tips.isEmpty()) tips += "Улей готов к бою."
        return HivePrep(count >= mob.recommendedBees, count, attack, tips)
    }
}
