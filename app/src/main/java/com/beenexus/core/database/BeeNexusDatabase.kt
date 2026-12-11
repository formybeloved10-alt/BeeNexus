package com.beenexus.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class, HiveBeeEntity::class, FarmSessionEntity::class, QuestEntity::class,
        GoalEntity::class, MobKillEntity::class, MobOverrideEntity::class, BoostEntity::class,
        InventoryEntity::class, StickerEntity::class, DigToolEntity::class, RouteEdgeEntity::class,
        HivePresetEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class BeeNexusDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun hiveDao(): HiveDao
    abstract fun sessionDao(): SessionDao
    abstract fun questDao(): QuestDao
    abstract fun goalDao(): GoalDao
    abstract fun mobDao(): MobDao
    abstract fun itemDao(): ItemDao
    abstract fun stickerDao(): StickerDao
    abstract fun toolDao(): ToolDao
    abstract fun routeDao(): RouteDao
    abstract fun presetDao(): PresetDao

    companion object {
        fun build(context: Context): BeeNexusDatabase =
            Room.databaseBuilder(context.applicationContext, BeeNexusDatabase::class.java, "bee_nexus.db")
                .build()
    }
}
