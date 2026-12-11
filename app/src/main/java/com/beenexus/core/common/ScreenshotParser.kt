package com.beenexus.core.common

data class DetectedNumbers(
    val all: List<Long>,
    /** Пара «текущее/максимум» — обычно пыльца в рюкзаке. */
    val fraction: Pair<Long, Long>?,
    /** Предположение для мёда: самое крупное число вне дроби. Требует подтверждения. */
    val honeyGuess: Long?
)

/** Чтение HUD Bee Swarm Simulator: «Honey 797,588,557», «Pollen 1,270,994/3,168,750». */
data class BssReading(val honey: Long?, val pollen: Long?, val capacity: Long?, val honeyLabeled: Boolean) {
    /** Достаточно надёжно для автоприменения: найдена подпись Honey или дробь рюкзака. */
    val reliable: Boolean get() = honeyLabeled || (pollen != null && capacity != null)
}

/** Разбор текста, распознанного на скриншоте. Значения только предлагаются пользователю. */
object ScreenshotParser {
    private val fractionRegex = Regex("""(\d[\d,.\s]*\d|\d)\s*/\s*(\d[\d,.\s]*\d|\d)""")
    private val numberRegex = Regex("""\d{1,3}(?:[,.  ]\d{3})+|\d+""")

    fun parse(text: String): DetectedNumbers {
        val fractionMatch = fractionRegex.find(text)
        val fraction = fractionMatch?.let {
            val a = toLong(it.groupValues[1]); val b = toLong(it.groupValues[2])
            if (a != null && b != null && b > 0 && a <= b) a to b else null
        }
        val textWithoutFraction = fractionMatch?.let { text.removeRange(it.range) } ?: text
        val numbers = numberRegex.findAll(textWithoutFraction).mapNotNull { toLong(it.value) }.toList()
        val all = (numbers + listOfNotNull(fraction?.first, fraction?.second)).distinct()
        val honey = numbers.filter { it >= 1000 }.maxOrNull()
        return DetectedNumbers(all.sortedDescending(), fraction, honey)
    }

    private val honeyLabel = Regex("""(?i)honey\D{0,6}(\d{1,3}(?:[,.\u00A0 ]\d{3})+|\d+)""")

    fun parseBss(text: String): BssReading {
        val base = parse(text)
        val labeled = honeyLabel.find(text)?.let { toLong(it.groupValues[1]) }
        return BssReading(
            honey = labeled ?: base.honeyGuess,
            pollen = base.fraction?.first,
            capacity = base.fraction?.second,
            honeyLabeled = labeled != null
        )
    }

    fun toLong(raw: String): Long? = raw.filter { it.isDigit() }.takeIf { it.isNotEmpty() && it.length <= 18 }?.toLongOrNull()
}
