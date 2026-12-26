package ru.ilya174.mobilebot11.core

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Durable Room row. The versioned table stores the complete task payload so legacy
 * task fields can be preserved while the domain model evolves independently.
 */
@Entity(tableName = "tasks")
data class StoredTask(
    @PrimaryKey val id: String,
    @ColumnInfo(index = true) val createdAt: Long,
    val payload: String
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    fun getAll(): List<StoredTask>

    @Query("SELECT * FROM tasks WHERE id = :taskId LIMIT 1")
    fun get(taskId: String): StoredTask?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(task: StoredTask)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAll(tasks: List<StoredTask>)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    fun delete(taskId: String)

    @Query("SELECT COUNT(*) FROM tasks")
    fun count(): Int
}

@Database(
    entities = [StoredTask::class],
    version = 1,
    exportSchema = false
)
abstract class TaskDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    companion object {
        const val DATABASE_NAME = "mobilebot11_tasks.db"

        @Volatile
        private var instance: TaskDatabase? = null

        fun getInstance(context: Context): TaskDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TaskDatabase::class.java,
                    DATABASE_NAME
                )
                    // Transitional compatibility: the existing UI/recovery API is synchronous.
                    // The next application-layer refactor will move repository calls off the UI thread.
                    .allowMainThreadQueries()
                    .build()
                    .also { instance = it }
            }

        @Synchronized
        internal fun closeForTests() {
            instance?.close()
            instance = null
        }
    }
}
