package com.beenexus.core.common

import java.util.Locale
import kotlin.math.abs

object Format {
    /** 1 234 → «1.2K», 3 400 000 → «3.4M». null → «—» (нет данных, не выдумываем). */
    fun compact(value: Long?): String {
        if (value == null) return "—"
        val a = abs(value.toDouble())
        val sign = if (value < 0) "-" else ""
        return when {
            a >= 1e12 -> sign + trim(a / 1e12) + "T"
            a >= 1e9 -> sign + trim(a / 1e9) + "B"
            a >= 1e6 -> sign + trim(a / 1e6) + "M"
            a >= 1e3 -> sign + trim(a / 1e3) + "K"
            else -> value.toString()
        }
    }

    fun compact(value: Double?): String = if (value == null) "—" else compact(value.toLong())

    private fun trim(v: Double): String {
        val s = String.format(Locale.US, if (v >= 100) "%.0f" else "%.1f", v)
        return s.removeSuffix(".0")
    }

    fun duration(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return when {
            h > 0 -> String.format(Locale.US, "%d:%02d:%02d", h, m, s)
            else -> String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun minutesHuman(ms: Long): String {
        val mins = ms / 60_000
        return when {
            mins >= 24 * 60 -> "${mins / (24 * 60)} д ${(mins % (24 * 60)) / 60} ч"
            mins >= 60 -> "${mins / 60} ч ${mins % 60} мин"
            mins > 0 -> "$mins мин"
            else -> "${(ms / 1000).coerceAtLeast(0)} с"
        }
    }

    fun percent(ratio: Double?): String = if (ratio == null) "—" else "${(ratio * 100).toInt()}%"

    fun parseLong(text: String): Long? = text.filter { it.isDigit() }.takeIf { it.isNotEmpty() && it.length <= 18 }?.toLongOrNull()

    fun parseDouble(text: String): Double? = text.replace(',', '.').trim().toDoubleOrNull()
}
