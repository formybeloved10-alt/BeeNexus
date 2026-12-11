package com.beenexus.data

import com.beenexus.core.common.Format
import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.CooldownEngine
import com.beenexus.core.models.CooldownStatus
import com.beenexus.core.models.DataSource
import com.beenexus.core.models.RouteEdge
import com.beenexus.core.models.FarmSession
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.ModuleId
import com.beenexus.core.models.PlayerProfile
import com.beenexus.core.models.Quest
import com.beenexus.core.models.Sticker
import com.beenexus.core.preferences.AppSettings
import com.beenexus.core.preferences.SettingsRepository
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.data.repository.CooldownRepository
import com.beenexus.data.repository.ItemRepository
import com.beenexus.data.repository.MobRepository
import com.beenexus.data.repository.PresetRepository
import com.beenexus.data.repository.ProfileRepository
import com.beenexus.data.repository.QuestRepository
import com.beenexus.data.repository.RouteRepository
import com.beenexus.data.repository.SavedHive
import com.beenexus.data.repository.SessionRepository
import com.beenexus.data.repository.StickerRepository
import com.beenexus.features.bosshunter.domain.MobStatus
import com.beenexus.features.bosshunter.domain.MobTimerEngine
import com.beenexus.features.smartfarm.domain.AdaptiveChange
import com.beenexus.features.smartfarm.domain.AdaptiveChangeTracker
import com.beenexus.features.smartfarm.domain.AdaptiveFarmEngine
import com.beenexus.features.smartfarm.domain.AdaptiveInput
import com.beenexus.features.smartfarm.domain.AdaptivePlan
import com.beenexus.features.smartfarm.domain.AdaptiveSignature
import com.beenexus.features.smartfarm.domain.BossReady
import com.beenexus.features.smartfarm.domain.FieldForecast
import com.beenexus.features.smartfarm.domain.FarmContext
import com.beenexus.features.smartfarm.domain.FieldRecommendation
import com.beenexus.features.smartfarm.domain.PriorityInput
import com.beenexus.features.smartfarm.domain.PriorityTask
import com.beenexus.features.smartfarm.domain.SmartFarmEngine
import com.beenexus.features.smartfarm.domain.SmartPriorityEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/** Сводное состояние для Dashboard, Smart Farm и плавающей панели. */
data class NexusSnapshot(
    val loaded: Boolean = false,
    val profile: PlayerProfile = PlayerProfile(),
    val hive: List<HiveBee> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val fieldRecs: List<FieldRecommendation> = emptyList(),
    val priorities: List<PriorityTask> = emptyList(),
    val activeBoosts: List<ActiveBoost> = emptyList(),
    val mobStatuses: List<MobStatus> = emptyList(),
    val quests: List<Quest> = emptyList(),
    val activePlan: SavedHive? = null,
    val openSession: FarmSession? = null,
    val now: Long = 0L,
    /** Adaptive Smart Farm AI: рейтинг, прогноз мёда/ч, объяснения, недостающие данные. */
    val adaptive: AdaptivePlan? = null,
    /** Последняя смена лучшего поля и её причина. */
    val adaptiveChange: AdaptiveChange? = null,
    /** Инвентарь предметов (для быстрых бустов с панели). */
    val inventory: Map<String, Int> = emptyMap(),
    /** Кулдауны диспенсеров по отметкам игрока. */
    val cooldowns: List<CooldownStatus> = emptyList()
) {
    val readyCooldowns: List<CooldownStatus> get() = cooldowns.filter { it.ready }
    /** Лучшее поле: по Adaptive AI, если он посчитан, иначе по базовому Smart Farm. Единое для всех модулей. */
    val topField: FieldRecommendation?
        get() {
            val adaptiveId = adaptive?.best?.field?.id
            return fieldRecs.firstOrNull { !it.locked && it.field.id == adaptiveId } ?: fieldRecs.firstOrNull { !it.locked }
        }
    val bestForecast: FieldForecast? get() = adaptive?.best
    val avgLevel: Double? get() = if (hive.isEmpty()) null else hive.map { it.level }.average()
    val readyBosses: List<MobStatus> get() = mobStatuses.filter { it.mob.isBoss && it.ready && it.lastKill != null }
}

private data class Core(
    val profile: PlayerProfile, val hive: List<HiveBee>, val settings: AppSettings,
    val quests: List<Quest>, val boosts: List<ActiveBoost>
)

private data class Extra(
    val statuses: List<MobStatus>, val stickers: List<Sticker>, val plan: SavedHive?,
    val session: FarmSession?, val now: Long
)

private data class FarmData(
    val sessions: List<FarmSession>, val edges: List<RouteEdge>, val inventory: Map<String, Int>,
    val cooldownUsed: Map<String, Long>, val cooldownOverrides: Map<String, Int>
)

class NexusStateRepository(
    scope: CoroutineScope,
    profiles: ProfileRepository,
    settingsRepo: SettingsRepository,
    quests: QuestRepository,
    items: ItemRepository,
    mobs: MobRepository,
    stickers: StickerRepository,
    presets: PresetRepository,
    sessions: SessionRepository,
    routes: RouteRepository,
    cooldowns: CooldownRepository,
    private val smartFarm: SmartFarmEngine,
    private val priority: SmartPriorityEngine,
    private val mobEngine: MobTimerEngine,
    private val adaptiveEngine: AdaptiveFarmEngine
) {
    private val changeTracker = AdaptiveChangeTracker()

    /** Тик раз в 15 секунд, чтобы таймеры и «истёк ли буст» пересчитывались без действий пользователя. */
    private val ticker: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(15_000)
        }
    }

    private val core: Flow<Core> = combine(
        profiles.profile, profiles.hive, settingsRepo.settings, quests.quests, items.boosts
    ) { p, h, s, q, b -> Core(p, h, s, q, b) }

    private val mobStatuses: Flow<List<MobStatus>> = combine(mobs.kills, mobs.overrides, ticker) { k, o, now ->
        mobEngine.statuses(GameCatalog.mobs, k, o, now)
    }

    private val extra: Flow<Extra> = combine(
        mobStatuses, stickers.stickers, presets.presets, sessions.open, ticker
    ) { st, stk, pr, open, now -> Extra(st, stk, pr.firstOrNull { it.active }, open, now) }

    private val farmData: Flow<FarmData> = combine(
        sessions.sessions, routes.edges, items.inventory, cooldowns.used, cooldowns.overrides
    ) { s, r, i, u, o -> FarmData(s, r, i, u, o) }

    /** Любое изменение данных (улей, бусты, задания, замеры, настройки) или тик таймера → пересчёт. */
    val snapshot: StateFlow<NexusSnapshot> = combine(core, extra, farmData) { c, e, f -> build(c, e, f) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), NexusSnapshot())

    private fun build(c: Core, e: Extra, f: FarmData): NexusSnapshot {
        val now = e.now
        val active = c.boosts.filter { it.isActive(now) }
        val enabled = c.settings.enabledModules
        val recs = smartFarm.recommend(
            FarmContext(c.hive, c.profile.specialization, c.quests, active, c.settings.unavailableFields, now)
        )
        val adaptive = runCatching {
            adaptiveEngine.plan(
                AdaptiveInput(
                    hive = c.hive, profile = c.profile, quests = c.quests, activeBoosts = active,
                    mobStatuses = e.statuses, stickers = e.stickers, sessions = f.sessions, edges = f.edges,
                    inventory = f.inventory, unavailableFields = c.settings.unavailableFields,
                    goal = c.settings.farmGoal, mode = c.settings.boostMode, now = now
                )
            )
        }.getOrNull()
        adaptive?.let { plan ->
            changeTracker.update(
                AdaptiveSignature(
                    bestFieldId = plan.best?.field?.id,
                    boosts = active.map { it.id }.toSet(),
                    quests = c.quests.hashCode(),
                    readyMobs = e.statuses.filter { it.ready && it.lastKill != null }.map { it.mob.id }.toSet(),
                    goal = c.settings.farmGoal,
                    mode = c.settings.boostMode,
                    measuredSessions = plan.measuredSessions,
                    hive = c.hive.hashCode(),
                    unavailable = c.settings.unavailableFields,
                    profile = c.profile.copy(updatedAt = 0, source = DataSource.NONE).hashCode()
                ),
                now
            ) { id -> GameCatalog.field(id)?.name ?: "—" }
        }
        val cds = CooldownEngine.statuses(GameCatalog.dispensers, f.cooldownUsed, f.cooldownOverrides, now)
        val best = adaptive?.best
        val topRec = recs.firstOrNull { !it.locked && it.field.id == best?.field?.id } ?: recs.firstOrNull { !it.locked }
        val topNote = best?.let { b ->
            val honey = b.honey?.let { "прогноз ${Format.compact(it.low)}–${Format.compact(it.high)} мёда/ч (${it.quality.short.lowercase()})" }
                ?: "прогноз мёда/ч недоступен — нужны замеры"
            "Adaptive AI (${c.settings.farmGoal.title}, ${c.settings.boostMode.title}): $honey. " +
                (adaptive?.explanation?.firstOrNull { it.contains("опережает") } ?: "")
        }
        val bossesReady = e.statuses
            .filter { it.mob.isBoss && it.ready && it.lastKill != null }
            .map { BossReady(it.mob.name, it.respawnMinutes) }
        val tasks = priority.prioritize(
            PriorityInput(
                bagFill = c.profile.bagFill,
                convertThreshold = c.settings.convertThreshold.toDouble(),
                activeBoosts = active,
                quests = c.quests,
                readyBosses = bossesReady,
                wantedStickers = e.stickers.count { it.wanted && it.owned == 0 },
                specialization = c.profile.specialization,
                topField = topRec,
                allFields = recs,
                enabledModules = enabled,
                now = now,
                topFieldNote = topNote,
                readyCooldowns = cds.filter { it.ready }.map { it.dispenser.name }
            )
        )
        return NexusSnapshot(
            loaded = true,
            profile = c.profile,
            hive = c.hive,
            settings = c.settings,
            fieldRecs = recs,
            priorities = tasks,
            activeBoosts = active,
            mobStatuses = e.statuses,
            quests = c.quests,
            activePlan = e.plan,
            openSession = e.session,
            now = now,
            adaptive = adaptive,
            adaptiveChange = changeTracker.lastChange,
            inventory = f.inventory,
            cooldowns = cds
        )
    }

    fun isEnabled(snapshot: NexusSnapshot, id: ModuleId) = id in snapshot.settings.enabledModules
}
