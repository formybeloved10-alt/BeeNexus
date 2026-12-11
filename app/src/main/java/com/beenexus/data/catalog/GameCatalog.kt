package com.beenexus.data.catalog

import com.beenexus.core.models.BeeRole
import com.beenexus.core.models.BeeRole.ATTACK
import com.beenexus.core.models.BeeRole.CONVERT
import com.beenexus.core.models.BeeRole.CORE
import com.beenexus.core.models.BeeRole.SUPPORT
import com.beenexus.core.models.BeeRole.TOKEN
import com.beenexus.core.models.BeeType
import com.beenexus.core.models.Dispenser
import com.beenexus.core.models.Field
import com.beenexus.core.models.Item
import com.beenexus.core.models.ItemKind
import com.beenexus.core.models.ItemRarity
import com.beenexus.core.models.Mob
import com.beenexus.core.models.PollenColor
import com.beenexus.core.models.PollenColor.BLUE
import com.beenexus.core.models.PollenColor.RED
import com.beenexus.core.models.PollenColor.WHITE
import com.beenexus.core.models.Rarity

/**
 * Справочные данные о Bee Swarm Simulator, встроенные в приложение (работают офлайн).
 *
 * ВАЖНО: это справочник для расчётов, а не данные, полученные из игры. Игра обновляется,
 * поэтому доли цветов полей, таймеры и веса предметов — приблизительные. В интерфейсе
 * такие значения помечены как «справочные», а таймеры мобов можно переопределить.
 */
object GameCatalog {

    private fun bee(id: String, name: String, rarity: Rarity, color: PollenColor, vararg roles: BeeRole) =
        BeeType(id, name, rarity, color, roles.toSet())

    val bees: List<BeeType> = listOf(
        bee("basic", "Basic Bee", Rarity.COMMON, WHITE),
        // Rare
        bee("bomber", "Bomber Bee", Rarity.RARE, WHITE, CORE),
        bee("brave", "Brave Bee", Rarity.RARE, WHITE, ATTACK),
        bee("bumble", "Bumble Bee", Rarity.RARE, BLUE, CORE),
        bee("cool", "Cool Bee", Rarity.RARE, BLUE, CORE),
        bee("hasty", "Hasty Bee", Rarity.RARE, WHITE, TOKEN),
        bee("looker", "Looker Bee", Rarity.RARE, WHITE, CORE),
        bee("rad", "Rad Bee", Rarity.RARE, RED, CORE),
        bee("rascal", "Rascal Bee", Rarity.RARE, RED, CORE, ATTACK),
        bee("stubborn", "Stubborn Bee", Rarity.RARE, WHITE, SUPPORT),
        // Epic
        bee("bubble", "Bubble Bee", Rarity.EPIC, BLUE, CORE),
        bee("bucko", "Bucko Bee", Rarity.EPIC, BLUE, CORE, SUPPORT),
        bee("commander", "Commander Bee", Rarity.EPIC, WHITE, ATTACK),
        bee("demo", "Demo Bee", Rarity.EPIC, BLUE, CORE),
        bee("exhausted", "Exhausted Bee", Rarity.EPIC, WHITE, CORE),
        bee("fire", "Fire Bee", Rarity.EPIC, RED, CORE),
        bee("frosty", "Frosty Bee", Rarity.EPIC, BLUE, CORE),
        bee("honey", "Honey Bee", Rarity.EPIC, WHITE, CONVERT),
        bee("rage", "Rage Bee", Rarity.EPIC, RED, CORE, ATTACK),
        bee("riley", "Riley Bee", Rarity.EPIC, RED, CORE, SUPPORT),
        bee("shocked", "Shocked Bee", Rarity.EPIC, WHITE, TOKEN),
        // Legendary
        bee("baby", "Baby Bee", Rarity.LEGENDARY, WHITE, SUPPORT, TOKEN),
        bee("carpenter", "Carpenter Bee", Rarity.LEGENDARY, WHITE, CONVERT),
        bee("demon", "Demon Bee", Rarity.LEGENDARY, RED, CORE, ATTACK),
        bee("diamond", "Diamond Bee", Rarity.LEGENDARY, BLUE, CORE, CONVERT),
        bee("lion", "Lion Bee", Rarity.LEGENDARY, RED, CORE, ATTACK),
        bee("music", "Music Bee", Rarity.LEGENDARY, WHITE, SUPPORT),
        bee("ninja", "Ninja Bee", Rarity.LEGENDARY, BLUE, CORE, ATTACK),
        bee("shy", "Shy Bee", Rarity.LEGENDARY, RED, CORE),
        // Mythic
        bee("buoyant", "Buoyant Bee", Rarity.MYTHIC, BLUE, CORE, SUPPORT),
        bee("fuzzy", "Fuzzy Bee", Rarity.MYTHIC, WHITE, CORE),
        bee("precise", "Precise Bee", Rarity.MYTHIC, RED, CORE, ATTACK),
        bee("spicy", "Spicy Bee", Rarity.MYTHIC, RED, CORE),
        bee("tadpole", "Tadpole Bee", Rarity.MYTHIC, BLUE, CORE, SUPPORT),
        bee("vector", "Vector Bee", Rarity.MYTHIC, WHITE, CORE),
        // Event (не получить через Royal Jelly)
        bee("bear", "Bear Bee", Rarity.EVENT, WHITE, SUPPORT),
        bee("cobalt", "Cobalt Bee", Rarity.EVENT, BLUE, CORE),
        bee("crimson", "Crimson Bee", Rarity.EVENT, RED, CORE),
        bee("digital", "Digital Bee", Rarity.EVENT, WHITE, SUPPORT),
        bee("festive", "Festive Bee", Rarity.EVENT, RED, CORE, TOKEN),
        bee("gummy", "Gummy Bee", Rarity.EVENT, WHITE, CONVERT),
        bee("photon", "Photon Bee", Rarity.EVENT, WHITE, CONVERT),
        bee("puppy", "Puppy Bee", Rarity.EVENT, WHITE, SUPPORT),
        bee("tabby", "Tabby Bee", Rarity.EVENT, WHITE, CORE),
        bee("vicious", "Vicious Bee", Rarity.EVENT, BLUE, CORE, ATTACK),
        bee("windy", "Windy Bee", Rarity.EVENT, WHITE, SUPPORT, TOKEN)
    )

    private val beeIndex = bees.associateBy { it.id }
    fun bee(id: String): BeeType? = beeIndex[id]

    const val HIVE_NODE = "hive"

    val fields: List<Field> = listOf(
        Field("sunflower", "Sunflower Field", 0, 0.85, 0.08, 0.07, 1, true),
        Field("dandelion", "Dandelion Field", 0, 0.90, 0.05, 0.05, 1, false),
        Field("mushroom", "Mushroom Field", 0, 0.10, 0.85, 0.05, 1, true),
        Field("blue_flower", "Blue Flower Field", 0, 0.10, 0.05, 0.85, 1, true),
        Field("clover", "Clover Field", 0, 0.34, 0.33, 0.33, 1, true),
        Field("spider", "Spider Field", 5, 1.00, 0.00, 0.00, 2, true),
        Field("strawberry", "Strawberry Field", 5, 0.10, 0.90, 0.00, 2, true),
        Field("bamboo", "Bamboo Field", 5, 0.10, 0.00, 0.90, 2, true),
        Field("pineapple", "Pineapple Patch", 10, 0.80, 0.10, 0.10, 3, true),
        Field("stump", "Stump Field", 10, 0.30, 0.15, 0.55, 3, true),
        Field("cactus", "Cactus Field", 15, 0.10, 0.45, 0.45, 3, false),
        Field("pumpkin", "Pumpkin Patch", 15, 0.85, 0.10, 0.05, 3, true),
        Field("pine_tree", "Pine Tree Forest", 15, 0.10, 0.05, 0.85, 4, true),
        Field("rose", "Rose Field", 15, 0.10, 0.85, 0.05, 4, true),
        Field("mountain_top", "Mountain Top Field", 25, 0.34, 0.33, 0.33, 4, false),
        Field("coconut", "Coconut Field", 35, 0.70, 0.15, 0.15, 5, true),
        Field("pepper", "Pepper Patch", 35, 0.05, 0.95, 0.00, 5, false)
    )

    private val fieldIndex = fields.associateBy { it.id }
    fun field(id: String?): Field? = id?.let { fieldIndex[it] }

    /** Узлы для Flight Assistant: улей + все поля. */
    val routeNodes: List<Pair<String, String>> =
        listOf(HIVE_NODE to "Улей") + fields.map { it.id to it.name }

    fun nodeName(id: String): String = routeNodes.firstOrNull { it.first == id }?.second ?: id

    val mobs: List<Mob> = listOf(
        Mob("ladybug", "Ladybug", false, 5, "Clover / Mushroom / Strawberry", 0, "Жетоны, иногда предметы", "clover"),
        Mob("rhino_beetle", "Rhino Beetle", false, 5, "Blue Flower / Bamboo / Clover", 0, "Жетоны", "blue_flower"),
        Mob("spider", "Spider", false, 30, "Spider Field", 5, "Мёд, предметы", "spider"),
        Mob("mantis", "Mantis", false, 20, "Pine Tree / Pineapple", 10, "Мёд, предметы", "pine_tree"),
        Mob("scorpion", "Scorpion", false, 20, "Rose Field", 15, "Мёд, предметы", "rose"),
        Mob("werewolf", "Werewolf", false, 60, "Pumpkin / Cactus", 15, "Мёд, предметы", "pumpkin"),
        Mob("king_beetle", "King Beetle", true, 24 * 60, "Логово King Beetle", 20, "Крупная награда, предметы"),
        Mob("tunnel_bear", "Tunnel Bear", true, 48 * 60, "Туннель", 25, "Крупная награда, предметы"),
        Mob("stump_snail", "Stump Snail", true, 96 * 60, "Stump Field", 25, "Крупная награда, предметы", "stump"),
        Mob("coconut_crab", "Coconut Crab", true, 36 * 60, "Coconut Field", 35, "Крупная награда, предметы", "coconut"),
        Mob("commando_chick", "Commando Chick", true, 30, "Ant Challenge area", 30, "Предметы"),
        Mob("mondo_chick", "Mondo Chick", true, 60, "Mountain Top (по часам)", 25, "Предметы для всех участников", "mountain_top")
    )

    private val mobIndex = mobs.associateBy { it.id }
    fun mob(id: String): Mob? = mobIndex[id]

    val items: List<Item> = listOf(
        Item("blue_field_booster", "Blue Field Booster", ItemKind.FIELD_BOOST, ItemRarity.COMMON, 15, BLUE, 50, "Усиливает синие поля. Укажите, какое поле усилено."),
        Item("red_field_booster", "Red Field Booster", ItemKind.FIELD_BOOST, ItemRarity.COMMON, 15, RED, 50, "Усиливает красные поля. Укажите поле."),
        Item("field_booster", "Field Booster", ItemKind.FIELD_BOOST, ItemRarity.COMMON, 15, WHITE, 50, "Усиливает поля центральной зоны. Укажите поле."),
        Item("glitter", "Glitter", ItemKind.FIELD_BOOST, ItemRarity.RARE, 15, null, 30, "Буст выбранного поля. Ценно в сочетании с другими бустами."),
        Item("blue_extract", "Blue Extract", ItemKind.COLOR_BOOST, ItemRarity.UNCOMMON, 10, BLUE, 25, "Усиливает сбор синей пыльцы."),
        Item("red_extract", "Red Extract", ItemKind.COLOR_BOOST, ItemRarity.UNCOMMON, 10, RED, 25, "Усиливает сбор красной пыльцы."),
        Item("glue", "Glue", ItemKind.GENERAL_BOOST, ItemRarity.UNCOMMON, 10, null, 20, "Общий буст сбора."),
        Item("oil", "Oil", ItemKind.GENERAL_BOOST, ItemRarity.UNCOMMON, 10, null, 20, "Ускоряет пчёл."),
        Item("enzymes", "Enzymes", ItemKind.GENERAL_BOOST, ItemRarity.UNCOMMON, 10, null, 20, "Усиливает конвертацию и способности."),
        Item("tropical_drink", "Tropical Drink", ItemKind.GENERAL_BOOST, ItemRarity.RARE, 30, null, 35, "Сильный общий буст."),
        Item("purple_potion", "Purple Potion", ItemKind.GENERAL_BOOST, ItemRarity.VERY_RARE, 15, null, 60, "Очень сильный буст — береги для полного комбо."),
        Item("super_smoothie", "Super Smoothie", ItemKind.GENERAL_BOOST, ItemRarity.VERY_RARE, 20, null, 70, "Максимальный буст — только для лучшей сессии."),
        Item("marshmallow_bee", "Marshmallow Bee", ItemKind.GENERAL_BOOST, ItemRarity.VERY_RARE, 60, null, 40, "Временная пчела-помощник."),
        Item("stinger", "Stinger", ItemKind.GENERAL_BOOST, ItemRarity.UNCOMMON, 1, null, 15, "Кратковременная атака — для боссов."),
        Item("cloud_vial", "Cloud Vial", ItemKind.CONSUMABLE, ItemRarity.RARE, 3, null, 25, "Облако над полем."),
        Item("micro_converter", "Micro-Converter", ItemKind.CONSUMABLE, ItemRarity.UNCOMMON, 0, null, 0, "Мгновенная конвертация рюкзака."),
        Item("coconut", "Coconut", ItemKind.CONSUMABLE, ItemRarity.UNCOMMON, 0, null, 10, "Расходник поля."),
        Item("royal_jelly", "Royal Jelly", ItemKind.CONSUMABLE, ItemRarity.RARE, 0, null, 0, "Меняет тип пчелы. Используйте по плану Best Hive."),
        Item("star_jelly", "Star Jelly", ItemKind.CONSUMABLE, ItemRarity.VERY_RARE, 0, null, 0, "Редчайший расходник — только осознанно."),
        Item("magic_bean", "Magic Bean", ItemKind.CONSUMABLE, ItemRarity.RARE, 0, null, 0, "Редкий расходник.")
    )

    private val itemIndex = items.associateBy { it.id }
    fun item(id: String): Item? = itemIndex[id]

    /** Перезарядки — справочные значения; игрок может указать своё время. */
    val dispensers: List<Dispenser> = listOf(
        Dispenser("wealth_clock", "Wealth Clock", 60, "Мёд и предметы"),
        Dispenser("honey_dispenser", "Honey Dispenser", 60, "Мёд"),
        Dispenser("treat_dispenser", "Treat Dispenser", 60, "Treats"),
        Dispenser("blueberry_dispenser", "Blueberry Dispenser", 240, "Blueberries"),
        Dispenser("strawberry_dispenser", "Strawberry Dispenser", 240, "Strawberries"),
        Dispenser("coconut_dispenser", "Coconut Dispenser", 240, "Coconuts"),
        Dispenser("ant_pass_dispenser", "Ant Pass Dispenser", 120, "Ant Pass"),
        Dispenser("glue_dispenser", "Glue Dispenser", 22 * 60, "Glue"),
        Dispenser("royal_jelly_dispenser", "Royal Jelly Dispenser", 22 * 60, "Royal Jelly")
    )

    fun dispenser(id: String): Dispenser? = dispensers.firstOrNull { it.id == id }
}
