package com.pocketmind.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolRegistryTest {
    private val registry = ToolRegistry()

    @Test
    fun rejectsUnknownTool() {
        assertEquals(
            "Tool is not allowlisted.",
            registry.validate(ToolCall("1", "shell", mapOf("cmd" to "id")))
        )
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
            registry.validate(
                ToolCall("3", "launch_app", mapOf("package" to "com.example; rm -rf /"))
            )
        )
    }

    @Test
    fun acceptsKnownSafeCall() {
        assertNull(registry.validate(ToolCall("4", "battery_status")))
    }

    @Test
    fun requiresConfirmationForTorchOn() {
        assertEquals(true, registry.find("torch_on")?.requiresConfirmation)
        assertEquals(false, registry.find("torch_off")?.requiresConfirmation)
    }

    @Test
    fun validatesAlarmAndDialerArguments() {
        assertNull(registry.validate(ToolCall("alarm", "set_alarm", mapOf("hour" to "7", "minute" to "30"))))
        assertEquals("Invalid alarm time.", registry.validate(ToolCall("bad-alarm", "set_alarm", mapOf("hour" to "25", "minute" to "30"))))
        assertNull(registry.validate(ToolCall("dial", "dial_number", mapOf("number" to "+79991234567"))))
    }

    @Test
    fun notificationReadingRequiresConfirmation() {
        assertEquals(true, registry.find("read_notifications")?.requiresConfirmation)
        assertNull(registry.validate(ToolCall("notifications", "read_notifications")))
    }

    @Test
    fun requiresConfirmationForMute() {
        val mute = registry.find("volume_mute")
        assertEquals(true, mute?.requiresConfirmation)
    }
}
