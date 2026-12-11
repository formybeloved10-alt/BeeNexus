package com.beenexus.features.besthive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.PlayerProfile
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.repository.SavedHive
import com.beenexus.features.besthive.domain.BestHiveInput
import com.beenexus.features.besthive.domain.BestHiveOutcome
import com.beenexus.features.besthive.domain.BestHiveResult
import com.beenexus.features.besthive.domain.HivePreset
import com.beenexus.features.besthive.domain.ParsedBee
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlanUiState(
    val running: Boolean = false,
    val outcome: BestHiveOutcome? = null,
    val accepted: Set<Int> = emptySet(),
    val editing: Boolean = false,
    val confirmed: Boolean = false
) {
    val result: BestHiveResult? get() = (outcome as? BestHiveOutcome.Success)?.result
    val acceptedCost: Int get() = result?.replace?.filter { it.slot in accepted }?.sumOf { it.cost } ?: 0
}

private const val BEST_MAX_SLOTS = 50

class BestHiveViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    val preset: StateFlow<HivePreset> = c.settings.settings.map { it.hivePreset }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HivePreset.LEVEL)
    val savedHives: StateFlow<List<SavedHive>> = c.presets.presets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _plan = MutableStateFlow(PlanUiState())
    val plan: StateFlow<PlanUiState> = _plan.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }

    fun setPreset(p: HivePreset) = viewModelScope.launch { c.settings.setHivePreset(p) }

    fun saveProfile(p: PlayerProfile) = viewModelScope.launch { c.profiles.save(p) }

    fun addBee(typeId: String, level: Int, gifted: Boolean) = viewModelScope.launch {
        val slots = c.profiles.current().slots
        val slot = c.profiles.nextFreeSlot(slots)
        if (slot == null) {
            _message.value = "Все $slots слотов заняты. Увеличьте число слотов или удалите пчелу."
        } else {
            c.profiles.addBee(HiveBee(slot = slot, typeId = typeId, level = level.coerceIn(1, 25), gifted = gifted))
        }
    }

    /**
     * Быстрый ввод счётчиками: желаемое количество каждого типа.
     * Существующие пчёлы сохраняются вместе с уровнем, gifted и закреплением; лишние убираются
     * (сначала с меньшим уровнем), новые добавляются с уровнем [level].
     */
    fun applyCounts(counts: Map<String, Int>, level: Int) = viewModelScope.launch {
        val current = c.profiles.hive.first()
        val kept = mutableListOf<HiveBee>()
        val toAdd = mutableListOf<String>()
        counts.filterValues { it > 0 }.forEach { (typeId, n) ->
            val have = current.filter { it.typeId == typeId }.sortedWith(compareByDescending<HiveBee> { it.locked }.thenByDescending { it.level })
            kept += have.take(n)
            repeat((n - have.size).coerceAtLeast(0)) { toAdd += typeId }
        }
        val total = (kept.size + toAdd.size).coerceAtMost(BEST_MAX_SLOTS)
        val profile = c.profiles.current()
        val slots = maxOf(profile.slots, total)
        if (slots != profile.slots) c.profiles.save(profile.copy(slots = slots))
        val used = kept.map { it.slot }.toMutableSet()
        val free = (1..slots).filter { it !in used }.iterator()
        val added = toAdd.mapNotNull { id -> if (free.hasNext()) HiveBee(slot = free.next(), typeId = id, level = level.coerceIn(1, 25)) else null }
        c.profiles.replaceHive(kept + added)
        _message.value = "Улей сохранён: ${kept.size + added.size} пчёл" +
            if (kept.size + toAdd.size > added.size + kept.size) " (максимум $BEST_MAX_SLOTS слотов)" else ""
    }

    /** Быстрый ввод строкой: добавить к улью или заменить его целиком. */
    fun applyParsed(entries: List<ParsedBee>, replace: Boolean) = viewModelScope.launch {
        val existing = if (replace) emptyList() else c.profiles.hive.first()
        val expanded = entries.flatMap { e -> List(e.count) { e } }
        val profile = c.profiles.current()
        val slots = maxOf(profile.slots, (existing.size + expanded.size).coerceAtMost(BEST_MAX_SLOTS))
        if (slots != profile.slots) c.profiles.save(profile.copy(slots = slots))
        val used = existing.map { it.slot }.toMutableSet()
        val free = (1..slots).filter { it !in used }.iterator()
        val added = expanded.mapNotNull { e ->
            if (free.hasNext()) HiveBee(slot = free.next(), typeId = e.typeId, level = e.level, gifted = e.gifted) else null
        }
        c.profiles.replaceHive(existing + added)
        val dropped = expanded.size - added.size
        _message.value = "Улей сохранён: ${existing.size + added.size} пчёл" + if (dropped > 0) " (не поместилось: $dropped)" else ""
    }

    fun updateBee(bee: HiveBee) = viewModelScope.launch { c.profiles.updateBee(bee.copy(level = bee.level.coerceIn(1, 25))) }
    fun removeBee(id: Long) = viewModelScope.launch { c.profiles.removeBee(id) }

    /** Шаги 1–10: данные берутся из сохранённого профиля и улья (ручной ввод / импорт). */
    fun analyze() = viewModelScope.launch {
        _plan.value = _plan.value.copy(running = true, confirmed = false, editing = false)
        val profile = c.profiles.current()
        val hive = c.profiles.hive.first()
        val input = BestHiveInput(
            hive = hive,
            slots = profile.slots,
            budgetJelly = profile.budgetJelly,
            amuletBlue = profile.amuletBlue,
            amuletRed = profile.amuletRed,
            amuletWhite = profile.amuletWhite,
            amuletsEntered = profile.amuletsEntered,
            budgetEntered = profile.budgetJelly > 0,
            preset = preset.value
        )
        val outcome = runCatching { withContext(Dispatchers.Default) { c.bestHive.analyze(input) } }
            .getOrElse { BestHiveOutcome.InvalidInput(listOf("Ошибка анализа: ${it.message}")) }
        val accepted = (outcome as? BestHiveOutcome.Success)?.result?.replace?.map { it.slot }?.toSet() ?: emptySet()
        _plan.value = PlanUiState(running = false, outcome = outcome, accepted = accepted)
    }

    fun toggleEdit() { _plan.value = _plan.value.copy(editing = !_plan.value.editing) }

    fun toggleChange(slot: Int) {
        val cur = _plan.value
        _plan.value = cur.copy(accepted = if (slot in cur.accepted) cur.accepted - slot else cur.accepted + slot)
    }

    /** Confirm Plan: сохраняет план как активный и выставляет специализацию. Игру не меняет. */
    fun confirmPlan() = viewModelScope.launch {
        val st = _plan.value
        val r = st.result ?: return@launch
        c.presets.save("План ${r.recommended.title}", r, st.accepted, active = true)
        c.profiles.update { it.copy(specialization = r.recommended) }
        _plan.value = st.copy(confirmed = true, editing = false)
        _message.value = "План подтверждён. Выполните замены в игре сами, затем отметьте «План выполнен»."
    }

    fun cancelPlan() { _plan.value = PlanUiState() }

    fun savePreset(name: String) = viewModelScope.launch {
        val st = _plan.value
        val r = st.result ?: return@launch
        c.presets.save(name.ifBlank { "${r.preset.title} · ${r.recommended.title}" }, r, st.accepted, active = false)
        _message.value = "Пресет сохранён"
    }

    fun deletePreset(id: Long) = viewModelScope.launch { c.presets.delete(id) }

    /** Игрок выполнил замены в игре — обновляем улей в приложении принятыми изменениями. */
    fun markPlanDone() = viewModelScope.launch {
        val st = _plan.value
        val r = st.result ?: return@launch
        val hive = c.profiles.hive.first().toMutableList()
        r.replace.filter { it.slot in st.accepted }.forEach { ch ->
            val idx = hive.indexOfFirst { it.slot == ch.slot }
            val bee = HiveBee(slot = ch.slot, typeId = ch.toTypeId, level = ch.level)
            if (idx >= 0) hive[idx] = hive[idx].copy(typeId = ch.toTypeId, gifted = false) else hive += bee
        }
        c.profiles.replaceHive(hive)
        _plan.value = PlanUiState()
        _message.value = "Улей в приложении обновлён по плану"
    }
}
