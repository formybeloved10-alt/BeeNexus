package com.beenexus.features.macro

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class MacroPhase(val title: String) {
    IDLE("Остановлен"),
    WAITING_ROBLOX("Жду Roblox на экране"),
    TRAVEL("Иду на поле"),
    GATHER("Сбор"),
    RETURN("Иду к улью"),
    CONVERT("Конвертация"),
    TEST("Тест маршрута")
}

sealed interface MacroRequest {
    /** Полный цикл или только сбор (по настройке). [startAtHive] — персонаж сейчас у улья. */
    data class Run(val startAtHive: Boolean) : MacroRequest
    /** Проверка маршрута: [back] — с поля к улью. */
    data class TestRoute(val fieldId: String, val back: Boolean) : MacroRequest
    /** Проверка кнопки прыжка. */
    data object TestJump : MacroRequest
}

data class MacroState(
    val serviceConnected: Boolean = false,
    val running: Boolean = false,
    val phase: MacroPhase = MacroPhase.IDLE,
    val fieldId: String? = null,
    val fill: Double? = null,
    val honey: Long? = null,
    val cycles: Int = 0,
    val startedAt: Long? = null,
    val log: List<String> = emptyList()
)

/** Общее состояние макроса для экрана, панели и сервиса. Без ссылок на Activity — без утечек. */
object MacroRuntime {
    private val _state = MutableStateFlow(MacroState())
    val state: StateFlow<MacroState> = _state.asStateFlow()
    private var service: WeakReference<MacroAccessibilityService>? = null
    private val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    internal fun attach(s: MacroAccessibilityService) {
        service = WeakReference(s)
        _state.update { it.copy(serviceConnected = true) }
        log("Служба макроса подключена")
    }

    internal fun detach() {
        service = null
        _state.update { it.copy(serviceConnected = false, running = false, phase = MacroPhase.IDLE) }
    }

    /** @return false, если служба «Спец. возможностей» не включена. */
    fun start(request: MacroRequest): Boolean {
        val s = service?.get() ?: return false
        s.startMacro(request)
        return true
    }

    fun stop(reason: String = "остановлен вручную") {
        service?.get()?.stopMacro(reason) ?: _state.update { it.copy(running = false, phase = MacroPhase.IDLE) }
    }

    internal fun update(transform: (MacroState) -> MacroState) = _state.update(transform)

    fun log(text: String) {
        val line = "${time.format(Date())}  $text"
        _state.update { it.copy(log = (listOf(line) + it.log).take(80)) }
    }
}
