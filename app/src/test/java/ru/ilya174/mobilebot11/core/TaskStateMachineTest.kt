package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TaskStateMachineTest {
    private fun task(status: TaskStatus) = AgentTask(
        id = "task-1",
        description = "Create a website",
        status = status,
        createdAt = 1L,
        steps = listOf("Generate", "Save")
    )

    @Test
    fun plannedTaskCanStart() {
        assertEquals(TaskStatus.RUNNING,
            TaskStateMachine.transition(task(TaskStatus.PLANNED), TaskStatus.RUNNING).status)
    }

    @Test
    fun runningTaskCompletesOnlyWithArtifact() {
        assertThrows(IllegalArgumentException::class.java) {
            TaskStateMachine.transition(task(TaskStatus.RUNNING), TaskStatus.COMPLETED)
        }
        val completed = TaskStateMachine.transition(
            task(TaskStatus.RUNNING), TaskStatus.COMPLETED, artifactUri = "content://result.zip"
        )
        assertEquals(TaskStatus.COMPLETED, completed.status)
        assertEquals("content://result.zip", completed.artifactUri)
    }

    @Test
    fun failedTaskRequiresReason() {
        assertThrows(IllegalArgumentException::class.java) {
            TaskStateMachine.transition(task(TaskStatus.RUNNING), TaskStatus.FAILED)
        }
        assertEquals("Model unavailable",
            TaskStateMachine.transition(
                task(TaskStatus.RUNNING), TaskStatus.FAILED, error = "Model unavailable"
            ).error)
    }

    @Test
    fun completedTaskCannotBeReopened() {
        assertThrows(IllegalArgumentException::class.java) {
            TaskStateMachine.transition(
                task(TaskStatus.COMPLETED).copy(artifactUri = "content://result.zip"),
                TaskStatus.RUNNING
            )
        }
    }

    @Test
    fun failedTaskCanBeRetriedThroughPlannedAndRunning() {
        val failed = TaskStateMachine.transition(
            task(TaskStatus.RUNNING),
            TaskStatus.FAILED,
            error = "Process interrupted"
        )
        val planned = TaskStateMachine.transition(failed, TaskStatus.PLANNED)
        val running = TaskStateMachine.transition(planned, TaskStatus.RUNNING)

        assertEquals(TaskStatus.PLANNED, planned.status)
        assertEquals(null, planned.error)
        assertEquals(TaskStatus.RUNNING, running.status)
        assertEquals(null, running.error)
    }

    @Test
    fun failedTaskCannotSkipRetryPlanning() {
        assertThrows(IllegalArgumentException::class.java) {
            TaskStateMachine.transition(
                task(TaskStatus.FAILED),
                TaskStatus.RUNNING
            )
        }
    }
}
