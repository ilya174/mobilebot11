package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentTaskJsonCodecTest {
    @Test
    fun taskCodecPreservesAgentPlanCheckpointAcrossRestore() {
        val task = AgentTask(
            id = "task-1",
            description = "Создай DOCX",
            status = TaskStatus.RUNNING,
            createdAt = 100L,
            steps = listOf("Agent Core"),
            agentPlanJson = "{\"schemaVersion\":1}",
            agentPlanHash = "a".repeat(64),
            agentPlanVersion = 1
        )

        val restored = requireNotNull(AgentTaskJsonCodec.decode(AgentTaskJsonCodec.encode(task)))

        assertEquals(task.agentPlanJson, restored.agentPlanJson)
        assertEquals(task.agentPlanHash, restored.agentPlanHash)
        assertEquals(task.agentPlanVersion, restored.agentPlanVersion)
    }

    @Test
    fun legacyTaskPayloadWithoutAgentPlanRemainsReadable() {
        val legacy = """{"id":"legacy-1","description":"old task","status":"PLANNED","createdAt":10,"steps":[]}"""
        val restored = requireNotNull(AgentTaskJsonCodec.decode(legacy))

        assertNull(restored.agentPlanJson)
        assertNull(restored.agentPlanHash)
        assertNull(restored.agentPlanVersion)
    }
}
