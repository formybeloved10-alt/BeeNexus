package com.beenexus.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = 1,
    val honey: Long?,
    val pollen: Long?,
    val bagCapacity: Long?,
    val pollenPerSec: Double?,
    val convertPerSec: Double?,
    val slots: Int,
    val budgetJelly: Int,
    val tickets: Int,
    val specialization: String?,
    val amuletBlue: Double,
    val amuletRed: Double,
    val amuletWhite: Double,
    val amuletsEntered: Boolean,
    val source: String,
    val updatedAt: Long
)

@Entity(tableName = "hive_bees")
data class HiveBeeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slot: Int,
    val typeId: String,
    val level: Int,
    val gifted: Boolean,
    val locked: Boolean
)

@Entity(tableName = "sessions")
data class FarmSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long?,
    val fieldId: String?,
    val honeyStart: Long?,
    val honeyEnd: Long?,
    val pollenCollected: Long?,
    val toolId: Long?,
    val notes: String
)

@Entity(tableName = "quests")
data class QuestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val giver: String,
    val colorRequirement: String?,
    val fieldId: String?,
    val target: Long,
    val progress: Long,
    val priority: Int,
    val done: Boolean,
    val createdAt: Long
)

@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val resource: String,
    val category: String,
    val target: Long,
    val current: Long,
    val createdAt: Long
)

@Entity(tableName = "mob_kills")
data class MobKillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mobId: String,
    val killedAt: Long,
    val reward: String
)

@Entity(tableName = "mob_overrides")
data class MobOverrideEntity(
    @PrimaryKey val mobId: String,
    val respawnMinutes: Int
)

/** Строки остаются после окончания буста — это история использования для статистики. */
@Entity(tableName = "boosts")
data class BoostEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: String,
    val startedAt: Long,
    val durationMs: Long,
    val fieldId: String?
)

@Entity(tableName = "inventory")
data class InventoryEntity(
    @PrimaryKey val itemId: String,
    val count: Int
)

@Entity(tableName = "stickers")
data class StickerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val rarity: String,
    val owned: Int,
    val wanted: Boolean,
    val location: String,
    val routeNode: String?
)

@Entity(tableName = "dig_tools")
data class DigToolEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pollenPerSwing: Double,
    val swingsPerSecond: Double,
    val color: String?,
    val active: Boolean
)

@Entity(tableName = "route_edges")
data class RouteEdgeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromNode: String,
    val toNode: String,
    val seconds: Double,
    val samples: Int
)

@Entity(tableName = "hive_presets")
data class HivePresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val preset: String,
    val spec: String,
    val confidence: Int,
    val cost: Int,
    val score: Double,
    /** Состав «slot:typeId:level;…» */
    val composition: String,
    /** Шаги плана, по одному на строку. */
    val steps: String,
    val createdAt: Long,
    val active: Boolean
)

/** Значения, прочитанные со скриншота игры (автоимпорт). Источник для автозамеров. */
@Entity(tableName = "screen_samples", indices = [Index(value = ["uri"], unique = true)])
data class ScreenSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val takenAt: Long,
    val honey: Long?,
    val pollen: Long?,
    val capacity: Long?,
    val uri: String
)

@Entity(tableName = "cooldowns")
data class CooldownEntity(
    @PrimaryKey val id: String,
    /** 0 — ещё не собирали (есть только своё время перезарядки). */
    val lastUsed: Long,
    val overrideMinutes: Int?
)
