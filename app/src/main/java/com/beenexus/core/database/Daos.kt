package com.beenexus.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile WHERE id = 1")
    fun observe(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE id = 1")
    suspend fun get(): ProfileEntity?

    @Upsert
    suspend fun upsert(entity: ProfileEntity)
}

@Dao
abstract class HiveDao {
    @Query("SELECT * FROM hive_bees ORDER BY slot")
    abstract fun observe(): Flow<List<HiveBeeEntity>>

    @Query("SELECT * FROM hive_bees ORDER BY slot")
    abstract suspend fun getAll(): List<HiveBeeEntity>

    @Insert
    abstract suspend fun insert(entity: HiveBeeEntity): Long

    @Update
    abstract suspend fun update(entity: HiveBeeEntity)

    @Query("DELETE FROM hive_bees WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("DELETE FROM hive_bees")
    abstract suspend fun clear()

    @Transaction
    open suspend fun replaceAll(items: List<HiveBeeEntity>) {
        clear()
        items.forEach { insert(it.copy(id = 0)) }
    }
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY startedAt DESC")
    fun observe(): Flow<List<FarmSessionEntity>>

    @Query("SELECT * FROM sessions WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun observeOpen(): Flow<FarmSessionEntity?>

    @Insert
    suspend fun insert(entity: FarmSessionEntity): Long

    @Update
    suspend fun update(entity: FarmSessionEntity)

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: Long): FarmSessionEntity?

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface QuestDao {
    @Query("SELECT * FROM quests ORDER BY done, priority DESC, createdAt DESC")
    fun observe(): Flow<List<QuestEntity>>

    @Upsert
    suspend fun upsert(entity: QuestEntity): Long

    @Query("DELETE FROM quests WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals ORDER BY createdAt DESC")
    fun observe(): Flow<List<GoalEntity>>

    @Upsert
    suspend fun upsert(entity: GoalEntity): Long

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface MobDao {
    @Query("SELECT * FROM mob_kills ORDER BY killedAt DESC")
    fun observeKills(): Flow<List<MobKillEntity>>

    @Insert
    suspend fun insertKill(entity: MobKillEntity): Long

    @Query("DELETE FROM mob_kills WHERE id = :id")
    suspend fun deleteKill(id: Long)

    @Query("SELECT * FROM mob_overrides")
    fun observeOverrides(): Flow<List<MobOverrideEntity>>

    @Upsert
    suspend fun upsertOverride(entity: MobOverrideEntity)

    @Query("DELETE FROM mob_overrides WHERE mobId = :mobId")
    suspend fun deleteOverride(mobId: String)
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM boosts ORDER BY startedAt DESC")
    fun observeBoosts(): Flow<List<BoostEntity>>

    @Insert
    suspend fun insertBoost(entity: BoostEntity): Long

    @Update
    suspend fun updateBoost(entity: BoostEntity)

    @Query("DELETE FROM boosts WHERE id = :id")
    suspend fun deleteBoost(id: Long)

    @Query("SELECT * FROM inventory")
    fun observeInventory(): Flow<List<InventoryEntity>>

    @Query("SELECT * FROM inventory WHERE itemId = :itemId")
    suspend fun getInventory(itemId: String): InventoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setInventory(entity: InventoryEntity)
}

@Dao
interface StickerDao {
    @Query("SELECT * FROM stickers ORDER BY name")
    fun observe(): Flow<List<StickerEntity>>

    @Upsert
    suspend fun upsert(entity: StickerEntity): Long

    @Query("DELETE FROM stickers WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ToolDao {
    @Query("SELECT * FROM dig_tools ORDER BY name")
    fun observe(): Flow<List<DigToolEntity>>

    @Upsert
    suspend fun upsert(entity: DigToolEntity): Long

    @Query("UPDATE dig_tools SET active = (id = :id)")
    suspend fun setActive(id: Long)

    @Query("DELETE FROM dig_tools WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface RouteDao {
    @Query("SELECT * FROM route_edges ORDER BY fromNode, toNode")
    fun observe(): Flow<List<RouteEdgeEntity>>

    @Query("SELECT * FROM route_edges WHERE (fromNode = :a AND toNode = :b) OR (fromNode = :b AND toNode = :a) LIMIT 1")
    suspend fun find(a: String, b: String): RouteEdgeEntity?

    @Upsert
    suspend fun upsert(entity: RouteEdgeEntity): Long

    @Delete
    suspend fun delete(entity: RouteEdgeEntity)
}

@Dao
abstract class PresetDao {
    @Query("SELECT * FROM hive_presets ORDER BY createdAt DESC")
    abstract fun observe(): Flow<List<HivePresetEntity>>

    @Insert
    abstract suspend fun insert(entity: HivePresetEntity): Long

    @Query("UPDATE hive_presets SET active = 0")
    abstract suspend fun clearActive()

    @Query("DELETE FROM hive_presets WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Transaction
    open suspend fun insertActive(entity: HivePresetEntity): Long {
        clearActive()
        return insert(entity.copy(active = true))
    }
}

@Dao
interface SampleDao {
    @Query("SELECT * FROM screen_samples WHERE takenAt >= :since ORDER BY takenAt")
    suspend fun since(since: Long): List<ScreenSampleEntity>

    @Query("SELECT * FROM screen_samples WHERE takenAt >= :since ORDER BY takenAt")
    fun observeSince(since: Long): Flow<List<ScreenSampleEntity>>

    @Query("SELECT * FROM screen_samples ORDER BY takenAt DESC LIMIT 1")
    fun observeLatest(): Flow<ScreenSampleEntity?>

    /** -1, если этот скриншот уже обработан. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ScreenSampleEntity): Long

    @Query("DELETE FROM screen_samples WHERE takenAt < :before")
    suspend fun deleteOlder(before: Long)
}

@Dao
interface CooldownDao {
    @Query("SELECT * FROM cooldowns")
    fun observe(): Flow<List<CooldownEntity>>

    @Query("SELECT * FROM cooldowns WHERE id = :id")
    suspend fun get(id: String): CooldownEntity?

    @Upsert
    suspend fun upsert(entity: CooldownEntity)
}
