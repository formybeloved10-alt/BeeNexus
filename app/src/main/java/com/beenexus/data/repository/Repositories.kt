package com.beenexus.data.repository

import com.beenexus.core.database.BeeNexusDatabase
import com.beenexus.core.database.BoostEntity
import com.beenexus.core.database.CooldownEntity
import com.beenexus.core.database.DigToolEntity
import com.beenexus.core.database.FarmSessionEntity
import com.beenexus.core.database.GoalEntity
import com.beenexus.core.database.HiveBeeEntity
import com.beenexus.core.database.HivePresetEntity
import com.beenexus.core.database.InventoryEntity
import com.beenexus.core.database.MobKillEntity
import com.beenexus.core.database.MobOverrideEntity
import com.beenexus.core.database.ProfileEntity
import com.beenexus.core.database.QuestEntity
import com.beenexus.core.database.RouteEdgeEntity
import com.beenexus.core.database.StickerEntity
import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.CollectGoal
import com.beenexus.core.models.DataSource
import com.beenexus.core.models.DigTool
import com.beenexus.core.models.FarmSession
import com.beenexus.core.models.GoalCategory
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.HiveSpec
import com.beenexus.core.models.MobKill
import com.beenexus.core.models.PlayerProfile
import com.beenexus.core.models.PollenColor
import com.beenexus.core.models.Quest
import com.beenexus.core.models.RouteEdge
import com.beenexus.core.models.Sticker
import com.beenexus.core.models.StickerRarity
import com.beenexus.features.autofly.domain.RouteFinder
import com.beenexus.features.besthive.domain.BestHiveResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// ---------- Маппинг сущностей Room ↔ доменные модели ----------

private fun ProfileEntity.toDomain() = PlayerProfile(
    honey, pollen, bagCapacity, pollenPerSec, convertPerSec, slots, budgetJelly, tickets,
    HiveSpec.fromName(specialization), amuletBlue, amuletRed, amuletWhite, amuletsEntered,
    DataSource.entries.firstOrNull { it.name == source } ?: DataSource.NONE, updatedAt
)

private fun PlayerProfile.toEntity() = ProfileEntity(
    1, honey, pollen, bagCapacity, pollenPerSec, convertPerSec, slots, budgetJelly, tickets,
    specialization?.name, amuletBlue, amuletRed, amuletWhite, amuletsEntered, source.name, updatedAt
)

private fun HiveBeeEntity.toDomain() = HiveBee(id, slot, typeId, level, gifted, locked)
private fun HiveBee.toEntity() = HiveBeeEntity(id, slot, typeId, level, gifted, locked)

private fun FarmSessionEntity.toDomain() =
    FarmSession(id, startedAt, endedAt, fieldId, honeyStart, honeyEnd, pollenCollected, toolId, notes)

private fun FarmSession.toEntity() =
    FarmSessionEntity(id, startedAt, endedAt, fieldId, honeyStart, honeyEnd, pollenCollected, toolId, notes)

private fun color(name: String?) = PollenColor.entries.firstOrNull { it.name == name }

private fun QuestEntity.toDomain() =
    Quest(id, title, giver, color(colorRequirement), fieldId, target, progress, priority, done)

private fun GoalEntity.toDomain() =
    CollectGoal(id, resource, GoalCategory.entries.firstOrNull { it.name == category } ?: GoalCategory.RESOURCE, target, current)

private fun BoostEntity.toDomain() = ActiveBoost(id, itemId, startedAt, durationMs, fieldId)

private fun StickerEntity.toDomain() = Sticker(
    id, name, StickerRarity.entries.firstOrNull { it.name == rarity } ?: StickerRarity.COMMON,
    owned, wanted, location, routeNode
)

private fun DigToolEntity.toDomain() = DigTool(id, name, pollenPerSwing, swingsPerSecond, color(color), active)
private fun RouteEdgeEntity.toDomain() = RouteEdge(id, fromNode, toNode, seconds, samples)

// ---------- Репозитории ----------

class ProfileRepository(private val db: BeeNexusDatabase) {
    val profile: Flow<PlayerProfile> = db.profileDao().observe().map { it?.toDomain() ?: PlayerProfile() }
    val hive: Flow<List<HiveBee>> = db.hiveDao().observe().map { list -> list.map { it.toDomain() } }

    suspend fun current(): PlayerProfile = db.profileDao().get()?.toDomain() ?: PlayerProfile()

    suspend fun save(profile: PlayerProfile) =
        db.profileDao().upsert(profile.copy(updatedAt = System.currentTimeMillis()).toEntity())

    suspend fun update(transform: (PlayerProfile) -> PlayerProfile) = save(transform(current()))

    suspend fun addBee(bee: HiveBee): Long = db.hiveDao().insert(bee.toEntity().copy(id = 0))
    suspend fun updateBee(bee: HiveBee) = db.hiveDao().update(bee.toEntity())
    suspend fun removeBee(id: Long) = db.hiveDao().delete(id)
    suspend fun replaceHive(bees: List<HiveBee>) = db.hiveDao().replaceAll(bees.map { it.toEntity() })

    /** Первый свободный номер слота. */
    suspend fun nextFreeSlot(maxSlots: Int): Int? {
        val used = db.hiveDao().getAll().map { it.slot }.toSet()
        return (1..maxSlots).firstOrNull { it !in used }
    }
}

class SessionRepository(private val db: BeeNexusDatabase) {
    val sessions: Flow<List<FarmSession>> = db.sessionDao().observe().map { l -> l.map { it.toDomain() } }
    val open: Flow<FarmSession?> = db.sessionDao().observeOpen().map { it?.toDomain() }

    suspend fun start(fieldId: String?, honeyStart: Long?, toolId: Long?): Long =
        db.sessionDao().insert(
            FarmSession(startedAt = System.currentTimeMillis(), fieldId = fieldId, honeyStart = honeyStart, toolId = toolId).toEntity()
        )

    suspend fun stop(id: Long, honeyEnd: Long?, pollen: Long?, notes: String) {
        val s = db.sessionDao().get(id) ?: return
        db.sessionDao().update(s.copy(endedAt = System.currentTimeMillis(), honeyEnd = honeyEnd, pollenCollected = pollen, notes = notes))
    }

    suspend fun delete(id: Long) = db.sessionDao().delete(id)
}

class QuestRepository(private val db: BeeNexusDatabase) {
    val quests: Flow<List<Quest>> = db.questDao().observe().map { l -> l.map { it.toDomain() } }
    suspend fun save(q: Quest) = db.questDao().upsert(
        QuestEntity(q.id, q.title, q.giver, q.colorRequirement?.name, q.fieldId, q.target,
            q.progress.coerceIn(0, q.target), q.priority.coerceIn(1, 3), q.done || q.progress >= q.target, System.currentTimeMillis())
    )
    suspend fun delete(id: Long) = db.questDao().delete(id)
}

class GoalRepository(private val db: BeeNexusDatabase) {
    val goals: Flow<List<CollectGoal>> = db.goalDao().observe().map { l -> l.map { it.toDomain() } }
    suspend fun save(g: CollectGoal) =
        db.goalDao().upsert(GoalEntity(g.id, g.resource, g.category.name, g.target, g.current.coerceAtLeast(0), System.currentTimeMillis()))
    suspend fun delete(id: Long) = db.goalDao().delete(id)
}

class MobRepository(private val db: BeeNexusDatabase) {
    val kills: Flow<List<MobKill>> = db.mobDao().observeKills().map { l -> l.map { MobKill(it.id, it.mobId, it.killedAt, it.reward) } }
    val overrides: Flow<Map<String, Int>> = db.mobDao().observeOverrides().map { l -> l.associate { it.mobId to it.respawnMinutes } }
    suspend fun recordKill(mobId: String, reward: String, at: Long = System.currentTimeMillis()) =
        db.mobDao().insertKill(MobKillEntity(0, mobId, at, reward))
    suspend fun deleteKill(id: Long) = db.mobDao().deleteKill(id)
    suspend fun setOverride(mobId: String, minutes: Int?) =
        if (minutes == null) db.mobDao().deleteOverride(mobId) else db.mobDao().upsertOverride(MobOverrideEntity(mobId, minutes.coerceIn(1, 60 * 24 * 14)))
}

class ItemRepository(private val db: BeeNexusDatabase) {
    val boosts: Flow<List<ActiveBoost>> = db.itemDao().observeBoosts().map { l -> l.map { it.toDomain() } }
    val inventory: Flow<Map<String, Int>> = db.itemDao().observeInventory().map { l -> l.associate { it.itemId to it.count } }

    suspend fun setCount(itemId: String, count: Int) = db.itemDao().setInventory(InventoryEntity(itemId, count.coerceAtLeast(0)))

    /** Запуск буста: списывает 1 предмет, если он учтён в инвентаре. */
    suspend fun startBoost(itemId: String, minutes: Int, fieldId: String?): Long {
        db.itemDao().getInventory(itemId)?.let { db.itemDao().setInventory(it.copy(count = (it.count - 1).coerceAtLeast(0))) }
        return db.itemDao().insertBoost(BoostEntity(0, itemId, System.currentTimeMillis(), minutes * 60_000L, fieldId))
    }

    suspend fun stopBoost(boost: ActiveBoost) = db.itemDao().updateBoost(
        BoostEntity(boost.id, boost.itemId, boost.startedAt, (System.currentTimeMillis() - boost.startedAt).coerceAtLeast(0), boost.fieldId)
    )

    suspend fun deleteBoost(id: Long) = db.itemDao().deleteBoost(id)
}

class StickerRepository(private val db: BeeNexusDatabase) {
    val stickers: Flow<List<Sticker>> = db.stickerDao().observe().map { l -> l.map { it.toDomain() } }
    suspend fun save(s: Sticker) = db.stickerDao().upsert(
        StickerEntity(s.id, s.name, s.rarity.name, s.owned.coerceAtLeast(0), s.wanted, s.location, s.routeNode)
    )
    suspend fun delete(id: Long) = db.stickerDao().delete(id)
}

class ToolRepository(private val db: BeeNexusDatabase) {
    val tools: Flow<List<DigTool>> = db.toolDao().observe().map { l -> l.map { it.toDomain() } }
    suspend fun save(t: DigTool) = db.toolDao().upsert(
        DigToolEntity(t.id, t.name, t.pollenPerSwing.coerceAtLeast(0.0), t.swingsPerSecond.coerceAtLeast(0.0), t.color?.name, t.active)
    )
    suspend fun setActive(id: Long) = db.toolDao().setActive(id)
    suspend fun delete(id: Long) = db.toolDao().delete(id)
}

class RouteRepository(private val db: BeeNexusDatabase) {
    val edges: Flow<List<RouteEdge>> = db.routeDao().observe().map { l -> l.map { it.toDomain() } }

    /** Новый замер; повторный замер того же отрезка усредняется. */
    suspend fun addMeasurement(from: String, to: String, seconds: Double) {
        if (from == to || seconds <= 0) return
        val existing = db.routeDao().find(from, to)
        if (existing == null) {
            db.routeDao().upsert(RouteEdgeEntity(0, from, to, seconds, 1))
        } else {
            val merged = RouteFinder.mergeSample(existing.toDomain(), seconds)
            db.routeDao().upsert(existing.copy(seconds = merged.seconds, samples = merged.samples))
        }
    }

    suspend fun delete(edge: RouteEdge) =
        db.routeDao().delete(RouteEdgeEntity(edge.id, edge.from, edge.to, edge.seconds, edge.samples))
}

data class SavedHive(
    val id: Long,
    val name: String,
    val preset: String,
    val spec: HiveSpec,
    val confidence: Int,
    val cost: Int,
    val score: Double,
    val composition: List<HiveBee>,
    val steps: List<String>,
    val createdAt: Long,
    val active: Boolean
)

class PresetRepository(private val db: BeeNexusDatabase) {
    val presets: Flow<List<SavedHive>> = db.presetDao().observe().map { l -> l.map { it.toDomain() } }

    suspend fun save(name: String, result: BestHiveResult, acceptedSlots: Set<Int>?, active: Boolean): Long {
        val best = result.best
        val changes = best.changes.filter { acceptedSlots == null || it.slot in acceptedSlots }
        val entity = HivePresetEntity(
            name = name,
            preset = result.preset.title,
            spec = best.spec.name,
            confidence = result.confidence,
            cost = changes.sumOf { it.cost },
            score = best.projectedScore,
            composition = best.composition.joinToString(";") { "${it.slot}:${it.typeId}:${it.level}" },
            steps = changes.joinToString("\n") { it.reason },
            createdAt = System.currentTimeMillis(),
            active = false
        )
        return if (active) db.presetDao().insertActive(entity) else db.presetDao().insert(entity)
    }

    suspend fun delete(id: Long) = db.presetDao().delete(id)

    private fun HivePresetEntity.toDomain() = SavedHive(
        id, name, preset, HiveSpec.fromName(spec) ?: HiveSpec.BLUE, confidence, cost, score,
        composition.split(";").mapNotNull { part ->
            val p = part.split(":")
            if (p.size == 3) HiveBee(slot = p[0].toIntOrNull() ?: return@mapNotNull null, typeId = p[1], level = p[2].toIntOrNull() ?: 1) else null
        },
        steps.split("\n").filter { it.isNotBlank() }, createdAt, active
    )
}

class CooldownRepository(private val db: BeeNexusDatabase) {
    val used: Flow<Map<String, Long>> = db.cooldownDao().observe().map { l -> l.filter { it.lastUsed > 0 }.associate { it.id to it.lastUsed } }
    val overrides: Flow<Map<String, Int>> = db.cooldownDao().observe().map { l -> l.mapNotNull { e -> e.overrideMinutes?.let { e.id to it } }.toMap() }

    suspend fun markUsed(id: String, at: Long = System.currentTimeMillis()) {
        val cur = db.cooldownDao().get(id)
        db.cooldownDao().upsert(CooldownEntity(id, at, cur?.overrideMinutes))
    }

    suspend fun reset(id: String) {
        val cur = db.cooldownDao().get(id) ?: return
        db.cooldownDao().upsert(cur.copy(lastUsed = 0))
    }

    suspend fun setOverride(id: String, minutes: Int?) {
        val cur = db.cooldownDao().get(id)
        db.cooldownDao().upsert(CooldownEntity(id, cur?.lastUsed ?: 0, minutes?.coerceIn(1, 60 * 24 * 7)))
    }
}
