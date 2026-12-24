package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TaskExecutionProgressTest {
    @Test
    fun requiresSequentialExecution() {
        val initial = TaskExecutionProgress.initial()
        assertThrows(IllegalArgumentException::class.java) {
            TaskExecutionProgress.start(initial, 1, 10L)
        }
    }

    @Test
    fun recordsCreateAndVerificationCheckpoints() {
        val started = TaskExecutionProgress.start(TaskExecutionProgress.initial(), 0, 10L)
        val created = TaskExecutionProgress.complete(started, 0, 20L)
        val verifying = TaskExecutionProgress.start(created, 1, 30L)
        val completed = TaskExecutionProgress.complete(verifying, 1, 40L)

        assertEquals(ExecutionStepStatus.COMPLETED, completed[0].status)
        assertEquals(ExecutionStepStatus.COMPLETED, completed[1].status)
        assertEquals(20L, completed[0].updatedAt)
        assertEquals(40L, completed[1].updatedAt)
    }

    @Test
    fun onlyRunningStepCanComplete() {
        assertThrows(IllegalArgumentException::class.java) {
            TaskExecutionProgress.complete(TaskExecutionProgress.initial(), 0, 10L)
        }
    }

    @Test
    fun failedStepKeepsReason() {
        val started = TaskExecutionProgress.start(TaskExecutionProgress.initial(), 0, 10L)
        val failed = TaskExecutionProgress.fail(started, 0, "Disk is full", 20L)
        assertEquals(ExecutionStepStatus.FAILED, failed[0].status)
        assertEquals("Disk is full", failed[0].error)
    }

    @Test
    fun interruptedRunningStepBecomesRetryableFailure() {
        val started = TaskExecutionProgress.start(TaskExecutionProgress.initial(), 0, 10L)
        val recovered = TaskExecutionProgress.recover(started, 50L)
        assertEquals(ExecutionStepStatus.FAILED, recovered[0].status)
        assertEquals(ExecutionStepStatus.PENDING, recovered[1].status)
        assertEquals(50L, recovered[0].updatedAt)
    }

    @Test
    fun retryResetsAllCheckpoints() {
        val started = TaskExecutionProgress.start(TaskExecutionProgress.initial(), 0, 10L)
        val failed = TaskExecutionProgress.fail(started, 0, "Interrupted", 20L)
        val reset = TaskExecutionProgress.resetForRetry(failed, 30L)
        assertEquals(listOf(ExecutionStepStatus.PENDING, ExecutionStepStatus.PENDING), reset.map { it.status })
        assertEquals(null, reset[0].error)
    }

    @Test
    fun rejectsBlankFailureReason() {
        val started = TaskExecutionProgress.start(TaskExecutionProgress.initial(), 0, 10L)
        assertThrows(IllegalArgumentException::class.java) {
            TaskExecutionProgress.fail(started, 0, " ", 20L)
        }
    }
}
