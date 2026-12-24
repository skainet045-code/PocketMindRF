package com.pocketmind.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolRegistryTest {
    private val registry = ToolRegistry()

    @Test
    fun rejectsUnknownTool() {
        assertEquals("Tool is not allowlisted.", registry.validate(ToolCall("1", "shell", mapOf("cmd" to "id"))))
    }

    @Test
    fun rejectsUnexpectedArguments() {
        assertEquals(
            "Unexpected argument supplied.",
            registry.validate(ToolCall("2", "battery_status", mapOf("path" to "/")))
        )
    }

    @Test
    fun rejectsMalformedPackageName() {
        assertEquals(
            "Invalid package name.",
            registry.validate(ToolCall("3", "launch_app", mapOf("package" to "com.example; rm -rf /"))
        )
    }

    @Test
    fun acceptsKnownSafeCall() {
        assertNull(registry.validate(ToolCall("4", "battery_status")))
    }

    @Test
    fun marksMuteAsConfirmationRequired() {
        val reply = AgentCore(
            registry,
            FakeExecutor()
        ).inspect(ToolCall("5", "volume_mute"))
        assertEquals(true, reply.confirmationRequired)
    }

    private class FakeExecutor : com.pocketmind.jarvis.AndroidToolExecutor(
        android.test.mock.MockContext()
    )
}
