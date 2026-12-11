package com.eclipse.core.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "scripts", indices = [Index(value = ["name"], unique = true)])
data class ScriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val content: String,
    val category: String = "Другое",
    val favorite: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "last_run_status") val lastRunStatus: Int? = null,
    @ColumnInfo(name = "last_run_at") val lastRunAt: Long? = null,
    @ColumnInfo(name = "source") val source: String = "Создан в ECLIPSE"
)

/** Строка консоли. level: 0 — инфо, 1 — предупреждение, 2 — ошибка, 3 — система. */
@Entity(tableName = "logs", indices = [Index("time")])
data class LogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long = System.currentTimeMillis(),
    val level: Int,
    val message: String,
    val source: String = ""
)

@Dao
interface ScriptDao {
    @Query("SELECT * FROM scripts ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<ScriptEntity>>

    @Query("SELECT * FROM scripts WHERE id = :id")
    fun observe(id: Long): Flow<ScriptEntity?>

    @Query("SELECT * FROM scripts WHERE id = :id")
    suspend fun get(id: Long): ScriptEntity?

    @Query("SELECT name FROM scripts")
    suspend fun names(): List<String>

    @Insert
    suspend fun insert(script: ScriptEntity): Long

    @Update
    suspend fun update(script: ScriptEntity)

    @Delete
    suspend fun delete(script: ScriptEntity)

    @Query("UPDATE scripts SET content = :content, updated_at = :time WHERE id = :id")
    suspend fun saveContent(id: Long, content: String, time: Long)

    @Query("UPDATE scripts SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE scripts SET last_run_status = :status, last_run_at = :time WHERE id = :id")
    suspend fun setRun(id: Long, status: Int, time: Long)

    @Query("SELECT COUNT(*) FROM scripts")
    suspend fun count(): Int
}

@Dao
interface LogDao {
    @Query("SELECT * FROM logs ORDER BY id DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<LogEntity>>

    @Insert
    suspend fun insertAll(logs: List<LogEntity>)

    @Query("DELETE FROM logs")
    suspend fun clear()

    @Query("DELETE FROM logs WHERE id <= (SELECT MAX(id) FROM logs) - :keep")
    suspend fun trim(keep: Int)
}

@Database(entities = [ScriptEntity::class, LogEntity::class], version = 1, exportSchema = false)
abstract class EclipseDatabase : RoomDatabase() {
    abstract fun scripts(): ScriptDao
    abstract fun logs(): LogDao

    companion object {
        fun create(context: Context): EclipseDatabase =
            Room.databaseBuilder(context, EclipseDatabase::class.java, "eclipse.db").build()
    }
}
