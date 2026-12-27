package ru.ilya174.mobilebot11.core

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ru.ilya174.mobilebot11.agent.AgentLifecycle
import ru.ilya174.mobilebot11.agent.AgentLifecycleStore
import ru.ilya174.mobilebot11.agent.AgentTaskState
import ru.ilya174.mobilebot11.agent.AgentStepState
import ru.ilya174.mobilebot11.agent.ApprovalRecord
import ru.ilya174.mobilebot11.agent.ApprovalStore
import ru.ilya174.mobilebot11.agent.AuditEvent
import ru.ilya174.mobilebot11.agent.AuditSink

@Entity(tableName = "agent_runtime_tasks")
data class StoredAgentRuntimeTask(
    @PrimaryKey val taskId: String,
    val state: String,
    val planHash: String,
    val updatedAt: Long
)

@Entity(tableName = "agent_runtime_steps", indices = [Index("taskId")])
data class StoredAgentRuntimeStep(
    @PrimaryKey val stepKey: String,
    val taskId: String,
    val stepId: String,
    val state: String,
    val updatedAt: Long
)

@Entity(tableName = "agent_approvals", indices = [Index("taskId"), Index("expiresAt")])
data class StoredAgentApproval(
    @PrimaryKey val approvalId: String,
    val taskId: String,
    val stepId: String,
    val planHash: String,
    val resourceId: String,
    val resourceFingerprint: String,
    val policyVersion: String,
    val expiresAt: Long,
    val consumedAt: Long?,
    val revokedAt: Long?
)

@Entity(tableName = "agent_audit_events", indices = [Index("taskId"), Index("timestamp")])
data class StoredAgentAuditEvent(
    @PrimaryKey val eventId: String,
    val taskId: String,
    val stepId: String,
    val toolId: String,
    val eventType: String,
    val decision: String,
    val reason: String?,
    val planHash: String,
    val timestamp: Long
)

/** Room-backed, durable approval and append-only audit storage. */
class RoomAgentRuntimeStore(context: Context) : AgentLifecycleStore {
    private val database = TaskDatabase.getInstance(context)
    private val dao = database.agentRuntimeDao()

    override fun issue(record: ApprovalRecord) {
        dao.insertApproval(record.toStored())
    }

    override fun consumeIfValid(
        approvalId: String,
        taskId: String,
        stepId: String,
        planHash: String,
        resourceId: String,
        resourceFingerprint: String,
        policyVersion: String,
        now: Long
    ): Boolean {
        var consumed = false
        database.runInTransaction {
            val current = dao.getApproval(approvalId) ?: return@runInTransaction
            if (current.taskId != taskId || current.stepId != stepId ||
                current.planHash != planHash || current.resourceId != resourceId || current.resourceFingerprint != resourceFingerprint ||
                current.policyVersion != policyVersion || current.expiresAt <= now ||
                current.consumedAt != null || current.revokedAt != null
            ) return@runInTransaction
            consumed = dao.consumeApproval(approvalId, now) == 1
        }
        return consumed
    }

    override fun append(event: AuditEvent) {
        // No update/delete API is exposed for audit rows.
        dao.insertAudit(event.toStored())
    }

    override fun transitionTask(taskId: String, target: AgentTaskState, planHash: String, now: Long) {
        database.runInTransaction {
            val current = dao.getRuntimeTask(taskId)
            val next = if (current == null) {
                require(target == AgentTaskState.DRAFT) { "Новая задача должна начинаться с DRAFT" }
                target
            } else {
                AgentLifecycle.transitionTask(AgentTaskState.valueOf(current.state), target)
            }
            dao.upsertRuntimeTask(StoredAgentRuntimeTask(taskId, next.name, planHash, now))
        }
    }

    override fun taskState(taskId: String): AgentTaskState? =
        dao.getRuntimeTask(taskId)?.let { AgentTaskState.valueOf(it.state) }

    override fun transitionStep(taskId: String, stepId: String, target: AgentStepState, now: Long) {
        val key = "$taskId::$stepId"
        database.runInTransaction {
            val current = dao.getRuntimeStep(key)
            val next = if (current == null) {
                require(target == AgentStepState.PENDING) { "Новый шаг должен начинаться с PENDING" }
                target
            } else {
                AgentLifecycle.transitionStep(AgentStepState.valueOf(current.state), target)
            }
            dao.upsertRuntimeStep(StoredAgentRuntimeStep(key, taskId, stepId, next.name, now))
        }
    }

    override fun stepState(taskId: String, stepId: String): AgentStepState? =
        dao.getRuntimeStep("$taskId::$stepId")?.let { AgentStepState.valueOf(it.state) }

    fun auditEvents(taskId: String): List<AuditEvent> =
        dao.auditForTask(taskId).map {
            AuditEvent(it.eventId, it.taskId, it.stepId, it.toolId, it.eventType,
                it.decision, it.reason, it.planHash, it.timestamp)
        }

    private fun ApprovalRecord.toStored() = StoredAgentApproval(
        approvalId, taskId, stepId, planHash, resourceId, resourceFingerprint,
        policyVersion, expiresAt, consumedAt, revokedAt
    )

    private fun AuditEvent.toStored() = StoredAgentAuditEvent(
        eventId, taskId, stepId, toolId, eventType, decision, reason, planHash, timestamp
    )
}
