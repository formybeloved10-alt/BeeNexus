package com.beenexus.core.common

data class DetectedNumbers(
    val all: List<Long>,
    /** Пара «текущее/максимум» — обычно пыльца в рюкзаке. */
    val fraction: Pair<Long, Long>?,
    /** Предположение для мёда: самое крупное число вне дроби. Требует подтверждения. */
    val honeyGuess: Long?
)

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

    fun toLong(raw: String): Long? = raw.filter { it.isDigit() }.takeIf { it.isNotEmpty() && it.length <= 18 }?.toLongOrNull()
}
