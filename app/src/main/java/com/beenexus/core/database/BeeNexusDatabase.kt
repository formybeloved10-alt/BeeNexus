package com.beenexus.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProfileEntity::class, HiveBeeEntity::class, FarmSessionEntity::class, QuestEntity::class,
        GoalEntity::class, MobKillEntity::class, MobOverrideEntity::class, BoostEntity::class,
        InventoryEntity::class, StickerEntity::class, DigToolEntity::class, RouteEdgeEntity::class,
        HivePresetEntity::class, ScreenSampleEntity::class, CooldownEntity::class
    ],
    version = 3,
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
    abstract fun sampleDao(): SampleDao
    abstract fun cooldownDao(): CooldownDao

    companion object {
        fun build(context: Context): BeeNexusDatabase =
            Room.databaseBuilder(context.applicationContext, BeeNexusDatabase::class.java, "bee_nexus.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()

        /** v1.4: кулдауны диспенсеров. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cooldowns` (`id` TEXT NOT NULL, `lastUsed` INTEGER NOT NULL, " +
                        "`overrideMinutes` INTEGER, PRIMARY KEY(`id`))"
                )
            }
        }

        /** v1.3: таблица автоимпорта скриншотов. Данные пользователя сохраняются. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `screen_samples` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`takenAt` INTEGER NOT NULL, `honey` INTEGER, `pollen` INTEGER, `capacity` INTEGER, `uri` TEXT NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_screen_samples_uri` ON `screen_samples` (`uri`)")
            }
        }
    }
}
