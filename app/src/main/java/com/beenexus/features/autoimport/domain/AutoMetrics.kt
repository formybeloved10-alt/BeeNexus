package com.beenexus.features.autoimport.domain

/** Одно чтение HUD со скриншота. */
data class Sample(val t: Long, val honey: Long?, val pollen: Long?, val capacity: Long?)

/**
 * Автозамеры по последовательным скриншотам игрока — реальные данные, а не оценки:
 * - скорость сбора: пыльца выросла, рюкзак тот же, мёд не изменился (идёт фарм);
 * - скорость конвертации: пыльца уменьшилась, а мёд вырос (стоите у улья).
 * Берётся медиана, чтобы случайный кадр (например, после буста) не исказил результат.
 */
object AutoMetrics {

    const val MIN_GAP_MS = 15_000L
    const val MAX_GATHER_GAP_MS = 10 * 60_000L
    const val MAX_CONVERT_GAP_MS = 5 * 60_000L

    fun pollenRate(samples: List<Sample>): Double? {
        val rates = pairs(samples).mapNotNull { (a, b) ->
            val dt = b.t - a.t
            val pa = a.pollen ?: return@mapNotNull null
            val pb = b.pollen ?: return@mapNotNull null
            if (dt !in MIN_GAP_MS..MAX_GATHER_GAP_MS) return@mapNotNull null
            if (a.capacity == null || a.capacity != b.capacity) return@mapNotNull null
            if (a.honey != null && b.honey != null && a.honey != b.honey) return@mapNotNull null
            if (pb <= pa || pb >= a.capacity) return@mapNotNull null   // полный рюкзак искажает скорость
            (pb - pa) * 1000.0 / dt
        }
        return median(rates)
    }

    fun convertRate(samples: List<Sample>): Double? {
        val rates = pairs(samples).mapNotNull { (a, b) ->
            val dt = b.t - a.t
            val pa = a.pollen ?: return@mapNotNull null
            val pb = b.pollen ?: return@mapNotNull null
            val ha = a.honey ?: return@mapNotNull null
            val hb = b.honey ?: return@mapNotNull null
            if (dt !in MIN_GAP_MS..MAX_CONVERT_GAP_MS) return@mapNotNull null
            if (pb >= pa || hb <= ha || pb == 0L) return@mapNotNull null   // 0 — конвертация могла закончиться раньше
            (pa - pb) * 1000.0 / dt
        }
        return median(rates)
    }

    /**
     * Защита от ошибок распознавания: новое значение мёда отбрасывается, если в нём на 2+ цифры меньше
     * или больше, чем в предыдущем (так выглядит потерянная или лишняя цифра OCR).
     */
    fun plausibleHoney(previous: Long?, next: Long): Boolean {
        if (previous == null || previous <= 0) return true
        val d = next.toString().length - previous.toString().length
        return d in -1..1
    }

    private fun pairs(samples: List<Sample>): List<Pair<Sample, Sample>> =
        samples.sortedBy { it.t }.zipWithNext()

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
