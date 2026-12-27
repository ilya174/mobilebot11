package ru.ilya174.mobilebot11.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.ilya174.mobilebot11.agent.*

@RunWith(AndroidJUnit4::class)
class AgentRuntimePersistenceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun prepareV1Database() {
        TaskDatabase.closeForTests()
        context.deleteDatabase(TaskDatabase.DATABASE_NAME)
        val legacy = context.openOrCreateDatabase(TaskDatabase.DATABASE_NAME, Context.MODE_PRIVATE, null)
        legacy.execSQL("CREATE TABLE tasks (id TEXT NOT NULL, createdAt INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(id))")
        legacy.execSQL("CREATE INDEX index_tasks_createdAt ON tasks(createdAt)")
        legacy.execSQL("INSERT INTO tasks (id, createdAt, payload) VALUES ('old-task', 10, '{}')")
        legacy.version = 1
        legacy.close()
    }

    @After fun closeDatabase() {
        TaskDatabase.closeForTests()
        context.deleteDatabase(TaskDatabase.DATABASE_NAME)
    }

    @Test fun migrationPreservesTasksAndPersistsStatesApprovalsAndAudit() {
        val database = TaskDatabase.getInstance(context)
        assertEquals(1, database.taskDao().count())
        val store = RoomAgentRuntimeStore(context)

        store.transitionTask("agent-task", AgentTaskState.DRAFT, "plan-hash", 100L)
        store.transitionTask("agent-task", AgentTaskState.PLANNED, "plan-hash", 101L)
        store.transitionTask("agent-task", AgentTaskState.AWAITING_APPROVAL, "plan-hash", 102L)
        store.transitionStep("agent-task", "step-1", AgentStepState.PENDING, 100L)
        store.transitionStep("agent-task", "step-1", AgentStepState.AWAITING_APPROVAL, 102L)
        store.transitionStep("agent-task", "step-1", AgentStepState.READY, 103L)

        assertEquals(AgentTaskState.AWAITING_APPROVAL, store.taskState("agent-task"))
        assertEquals(AgentStepState.READY, store.stepState("agent-task", "step-1"))
        assertThrows(IllegalArgumentException::class.java) {
            store.transitionTask("agent-task", AgentTaskState.COMPLETED, "plan-hash", 104L)
        }

        val approval = ApprovalRecord(
            approvalId = "approval-1", taskId = "agent-task", stepId = "step-1",
            planHash = "plan-hash", resourceId = "branch:agent/task",
            resourceFingerprint = "sha256:head", policyVersion = AGENT_POLICY_VERSION,
            expiresAt = 10_000L
        )
        store.issue(approval)
        assertTrue(store.consumeIfValid("approval-1", "agent-task", "step-1", "plan-hash",
            "branch:agent/task", "sha256:head", AGENT_POLICY_VERSION, 200L))
        assertFalse(store.consumeIfValid("approval-1", "agent-task", "step-1", "plan-hash",
            "branch:agent/task", "sha256:head", AGENT_POLICY_VERSION, 201L))

        store.append(AuditEvent(
            taskId = "agent-task", stepId = "step-1", toolId = "github.publish",
            eventType = "POLICY_DENIED", decision = "DENY", reason = "approval missing",
            planHash = "plan-hash", timestamp = 202L
        ))
        assertEquals(1, store.auditEvents("agent-task").size)
        assertEquals("POLICY_DENIED", store.auditEvents("agent-task").single().eventType)
    }
}
