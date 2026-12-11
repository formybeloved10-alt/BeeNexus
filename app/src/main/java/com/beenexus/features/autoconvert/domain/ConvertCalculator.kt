package com.beenexus.features.autoconvert.domain

import kotlin.math.ceil
import kotlin.math.roundToInt

data class ConvertInput(
    val pollen: Long,
    val capacity: Long,
    /** Скорость сбора пыльцы, ед./сек (замер пользователя). */
    val pollenPerSec: Double?,
    /** Скорость конвертации у улья, ед./сек (замер пользователя). */
    val convertPerSec: Double?,
    /** Время полёта от поля до улья, сек (из Flight Assistant или вручную). */
    val travelSeconds: Double?,
    val threshold: Double = 0.95
)

data class ConvertPlan(
    val fill: Double,
    val secondsToFull: Double?,
    val secondsToThreshold: Double?,
    val convertSeconds: Double?,
    /** Через сколько секунд выходить к улью, чтобы прилететь к заполнению рюкзака. */
    val leaveInSeconds: Double?,
    val convertNow: Boolean,
    val explanation: List<String>
)

/** AUTO CONVERT: рассчитывает момент конвертации только по введённым игроком данным. */
object ConvertCalculator {

    fun plan(input: ConvertInput): ConvertPlan {
        require(input.capacity > 0) { "Вместимость рюкзака должна быть больше 0" }
        val pollen = input.pollen.coerceIn(0, input.capacity)
        val fill = pollen.toDouble() / input.capacity
        val notes = mutableListOf<String>()
        notes += "Рюкзак: ${(fill * 100).roundToInt()}% ($pollen / ${input.capacity})."

        val rate = input.pollenPerSec?.takeIf { it > 0 }
        val toFull = rate?.let { (input.capacity - pollen) / it }
        val toThreshold = rate?.let { ((input.capacity * input.threshold) - pollen).coerceAtLeast(0.0) / it }
        val convert = input.convertPerSec?.takeIf { it > 0 }?.let { pollen / it }
        val travel = input.travelSeconds?.takeIf { it >= 0 }

        if (rate == null) notes += "Укажите скорость сбора, чтобы получить прогноз заполнения."
        else notes += "До заполнения ~${ceil(toFull ?: 0.0).toInt()} с при ${rate.roundToInt()} ед./с."
        convert?.let { notes += "Конвертация текущей пыльцы займёт ~${ceil(it).toInt()} с." }

        val leaveIn = if (toThreshold != null) {
            val t = (toThreshold - (travel ?: 0.0)).coerceAtLeast(0.0)
            if (travel != null) notes += "С учётом полёта к улью (${travel.roundToInt()} с) выходите через ${t.roundToInt()} с."
            t
        } else null

        val convertNow = fill >= input.threshold || (leaveIn != null && leaveIn <= 0.0 && fill > 0.5)
        if (convertNow) notes += "Рекомендация: конвертировать сейчас."
        return ConvertPlan(fill, toFull, toThreshold, convert, leaveIn, convertNow, notes)
    }
}
