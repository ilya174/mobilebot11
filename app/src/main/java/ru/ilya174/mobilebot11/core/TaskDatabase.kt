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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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

@Dao
interface AgentRuntimeDao {
    @Query("SELECT * FROM agent_runtime_steps WHERE stepKey = :stepKey LIMIT 1")
    fun getRuntimeStep(stepKey: String): StoredAgentRuntimeStep?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertRuntimeStep(step: StoredAgentRuntimeStep)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertApproval(approval: StoredAgentApproval)

    @Query("SELECT * FROM agent_approvals WHERE approvalId = :approvalId LIMIT 1")
    fun getApproval(approvalId: String): StoredAgentApproval?

    @Query("UPDATE agent_approvals SET consumedAt = :now WHERE approvalId = :approvalId AND consumedAt IS NULL AND revokedAt IS NULL AND expiresAt > :now")
    fun consumeApproval(approvalId: String, now: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertAudit(event: StoredAgentAuditEvent)

    @Query("SELECT * FROM agent_audit_events WHERE taskId = :taskId ORDER BY timestamp, eventId")
    fun auditForTask(taskId: String): List<StoredAgentAuditEvent>

    @Query("SELECT * FROM agent_runtime_tasks WHERE taskId = :taskId LIMIT 1")
    fun getRuntimeTask(taskId: String): StoredAgentRuntimeTask?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertRuntimeTask(task: StoredAgentRuntimeTask)
}

@Database(
    entities = [StoredTask::class, StoredAgentRuntimeTask::class, StoredAgentRuntimeStep::class, StoredAgentApproval::class, StoredAgentAuditEvent::class],
    version = 2,
    exportSchema = false
)
abstract class TaskDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun agentRuntimeDao(): AgentRuntimeDao

    companion object {
        const val DATABASE_NAME = "mobilebot11_tasks.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS agent_runtime_tasks (taskId TEXT NOT NULL, state TEXT NOT NULL, planHash TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(taskId))"
                )
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS agent_runtime_steps (stepKey TEXT NOT NULL, taskId TEXT NOT NULL, stepId TEXT NOT NULL, state TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(stepKey))"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_agent_runtime_steps_taskId ON agent_runtime_steps(taskId)")
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS agent_approvals (approvalId TEXT NOT NULL, taskId TEXT NOT NULL, stepId TEXT NOT NULL, planHash TEXT NOT NULL, resourceId TEXT NOT NULL, resourceFingerprint TEXT NOT NULL, policyVersion TEXT NOT NULL, expiresAt INTEGER NOT NULL, consumedAt INTEGER, revokedAt INTEGER, PRIMARY KEY(approvalId))"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_agent_approvals_taskId ON agent_approvals(taskId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_agent_approvals_expiresAt ON agent_approvals(expiresAt)")
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS agent_audit_events (eventId TEXT NOT NULL, taskId TEXT NOT NULL, stepId TEXT NOT NULL, toolId TEXT NOT NULL, eventType TEXT NOT NULL, decision TEXT NOT NULL, reason TEXT, planHash TEXT NOT NULL, timestamp INTEGER NOT NULL, PRIMARY KEY(eventId))"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_agent_audit_events_taskId ON agent_audit_events(taskId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_agent_audit_events_timestamp ON agent_audit_events(timestamp)")
            }
        }

        @Volatile
        private var instance: TaskDatabase? = null

        fun getInstance(context: Context): TaskDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TaskDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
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
