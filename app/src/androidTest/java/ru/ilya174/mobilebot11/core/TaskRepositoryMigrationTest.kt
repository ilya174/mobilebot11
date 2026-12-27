package ru.ilya174.mobilebot11.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TaskRepositoryMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferences by lazy {
        context.getSharedPreferences("mobilebot11", Context.MODE_PRIVATE)
    }

    @Before
    fun prepareLegacyStore() {
        TaskDatabase.closeForTests()
        context.deleteDatabase(TaskDatabase.DATABASE_NAME)
        preferences.edit().clear().commit()
        preferences.edit().putString(
            "tasks",
            """[
                {
                  "id":"legacy-task-1",
                  "description":"Старая задача",
                  "status":"FAILED",
                  "createdAt":100,
                  "steps":["Создать","Проверить"],
                  "error":"Сбой до миграции",
                  "attemptCount":2,
                  "updatedAt":200
                }
            ]"""
        ).commit()
    }

    @After
    fun closeDatabase() {
        TaskDatabase.closeForTests()
    }

    @Test
    fun importsLegacyJsonAndKeepsRecoveryBackup() {
        val original = preferences.getString("tasks", null)

        val repository = TaskRepository(context)
        val imported = repository.get("legacy-task-1")

        assertNotNull(imported)
        assertEquals("Старая задача", imported?.description)
        assertEquals(TaskStatus.FAILED, imported?.status)
        assertEquals(2, imported?.attemptCount)
        assertEquals(2, imported?.executionSteps?.size)
        assertEquals(original, preferences.getString("legacy_tasks_backup", null))
        assertTrue(preferences.getBoolean("room_task_migration_v1_complete", false))
        assertNull(preferences.getString("tasks", null))
    }

    @Test
    fun repeatedInitializationDoesNotDuplicateImportedTasks() {
        TaskRepository(context)
        val secondRepository = TaskRepository(context)

        assertEquals(1, secondRepository.getAll().size)
        assertEquals("legacy-task-1", secondRepository.getAll().single().id)
    }

    @Test
    fun roomTaskRecordRestoresAgentPlanCheckpointAfterDatabaseReopen() {
        val repository = TaskRepository(context)
        val created = repository.create("Создай DOCX", listOf("Agent Core"))
        val savedPlan = """{"schemaVersion":1,"taskId":"${created.id}","createdAt":1000,"steps":[]}"""
        val savedHash = "b".repeat(64)

        repository.update(created.copy(
            agentPlanJson = savedPlan,
            agentPlanHash = savedHash,
            agentPlanVersion = 1
        ))
        TaskDatabase.closeForTests()

        val restored = requireNotNull(TaskRepository(context).get(created.id))
        assertEquals(savedPlan, restored.agentPlanJson)
        assertEquals(savedHash, restored.agentPlanHash)
        assertEquals(1, restored.agentPlanVersion)
    }

    @Test
    fun malformedLegacyPayloadIsPreservedForRecovery() {
        preferences.edit().putString("tasks", "{not-json").commit()

        val repository = TaskRepository(context)

        assertTrue(repository.getAll().isEmpty())
        assertEquals("{not-json", preferences.getString("legacy_tasks_backup", null))
        assertTrue(preferences.getBoolean("room_task_migration_v1_complete", false))
    }
}
