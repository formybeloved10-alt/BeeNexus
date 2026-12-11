package com.beenexus.features.besthive.domain

import com.beenexus.core.models.BeeType
import com.beenexus.data.catalog.GameCatalog

data class ParsedBee(val typeId: String, val level: Int, val gifted: Boolean, val count: Int)

data class ParsedHive(val bees: List<ParsedBee>, val unknown: List<String>) {
    val total: Int get() = bees.sumOf { it.count }
}

/**
 * Быстрый ввод улья одной строкой, например:
 *   «cool x5 10, bubble 12 g, rad 3шт ур9, diamond 15 gifted»
 * Запятая, точка с запятой или новая строка разделяют записи.
 * Количество: x5 / 5x / *5 / 5шт. Уровень: число, «ур9», «lvl 9». Gifted: g / gifted / гифт.
 */
object HiveTextParser {

    private val countRegex = Regex("""(?:^|\s)(?:x|х|\*)\s*(\d{1,2})(?=\s|$)|(?:^|\s)(\d{1,2})\s*(?:x|х|шт\.?)(?=\s|$)""")
    private val levelRegex = Regex("""(?:lvl|level|lv|ур\.?|уровень)\s*(\d{1,2})""")
    private val numberRegex = Regex("""(?:^|\s)(\d{1,2})(?=\s|$)""")
    private val giftedRegex = Regex("""(?:^|\s)(g|gifted|гифт|гифтед)(?=\s|$)""")

    /** Русские и короткие названия → id пчелы. */
    private val aliases = mapOf(
        "базовая" to "basic", "обычная" to "basic", "бомбер" to "bomber", "брейв" to "brave", "бамбл" to "bumble",
        "кул" to "cool", "хасти" to "hasty", "лукер" to "looker", "рад" to "rad", "раскал" to "rascal",
        "стаборн" to "stubborn", "бабл" to "bubble", "бакко" to "bucko", "коммандер" to "commander",
        "демо" to "demo", "эксхаустед" to "exhausted", "фаер" to "fire", "фрости" to "frosty", "хани" to "honey",
        "рейдж" to "rage", "райли" to "riley", "шокед" to "shocked", "бейби" to "baby", "карпентер" to "carpenter",
        "демон" to "demon", "даймонд" to "diamond", "алмазная" to "diamond", "лион" to "lion", "лев" to "lion",
        "мьюзик" to "music", "ниндзя" to "ninja", "шай" to "shy", "буянт" to "buoyant", "фаззи" to "fuzzy",
        "прецайз" to "precise", "спайси" to "spicy", "тадпол" to "tadpole", "вектор" to "vector", "беар" to "bear",
        "медведь" to "bear", "кобальт" to "cobalt", "кримсон" to "crimson", "диджитал" to "digital", "фестив" to "festive",
        "гамми" to "gummy", "фотон" to "photon", "паппи" to "puppy", "табби" to "tabby", "вишес" to "vicious", "винди" to "windy"
    )

    fun parse(text: String, defaultLevel: Int = 1, catalog: List<BeeType> = GameCatalog.bees): ParsedHive {
        val bees = mutableListOf<ParsedBee>()
        val unknown = mutableListOf<String>()
        text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { raw ->
            var rest = " " + raw.lowercase() + " "
            var count = 1
            countRegex.find(rest)?.let { m ->
                count = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()?.coerceIn(1, 50) ?: 1
                rest = rest.replaceRange(m.range, " ")
            }
            var level: Int? = null
            levelRegex.find(rest)?.let { m -> level = m.groupValues[1].toIntOrNull(); rest = rest.replaceRange(m.range, " ") }
            val gifted = giftedRegex.containsMatchIn(rest)
            rest = giftedRegex.replace(rest, " ")
            if (level == null) numberRegex.find(rest)?.let { m -> level = m.groupValues[1].toIntOrNull(); rest = rest.replaceRange(m.range, " ") }
            val name = (" $rest ").replace(Regex("""(?<=\s)(bee|пчела|пчёлка)(?=\s)"""), " ").trim().replace(Regex("""\s+"""), " ")
            val type = match(name, catalog)
            if (type == null) unknown += raw
            else bees += ParsedBee(type.id, (level ?: defaultLevel).coerceIn(1, 25), gifted, count)
        }
        return ParsedHive(bees, unknown)
    }

    fun match(name: String, catalog: List<BeeType> = GameCatalog.bees): BeeType? {
        val n = name.lowercase().trim()
        if (n.isEmpty()) return null
        catalog.firstOrNull { it.id == n || it.name.lowercase() == n || it.name.lowercase().removeSuffix(" bee") == n }?.let { return it }
        aliases[n]?.let { id -> catalog.firstOrNull { it.id == id } }?.let { return it }
        if (n.length >= 3) {
            val byPrefix = catalog.filter { it.id.startsWith(n) || it.name.lowercase().startsWith(n) }
            if (byPrefix.size == 1) return byPrefix.first()
            val aliasPrefix = aliases.filterKeys { it.startsWith(n) }.values.distinct()
            if (aliasPrefix.size == 1) return catalog.firstOrNull { it.id == aliasPrefix.first() }
        }
        return null
    }
}
