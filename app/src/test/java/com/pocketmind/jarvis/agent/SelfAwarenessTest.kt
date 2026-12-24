package com.pocketmind.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfAwarenessTest {
    private val awareness = SelfAwareness(ToolRegistry())

    @Test fun unknownRuntimeFactsStayUnknown() {
        val snapshot = awareness.assess(RuntimeReadiness())
        assertTrue(snapshot.capabilities.all { it.readiness == Readiness.UNKNOWN })
        assertTrue(snapshot.describe().contains("не буду делать предположений"))
    }

    @Test fun reportsOnlyExplicitlySuppliedReadiness() {
        val snapshot = awareness.assess(RuntimeReadiness(
            localModel = Readiness.READY,
            nativeInference = Readiness.UNAVAILABLE
        ))
        assertEquals(Readiness.READY, snapshot.capabilities[0].readiness)
        assertEquals(Readiness.UNAVAILABLE, snapshot.capabilities[1].readiness)
        assertEquals(Readiness.UNKNOWN, snapshot.capabilities[2].readiness)
    }

    @Test fun distinguishesRegisteredToolsFromRuntimeAvailability() {
        val snapshot = awareness.assess(RuntimeReadiness())
        assertTrue(snapshot.registeredTools.contains("battery_status"))
        assertTrue(snapshot.describe().contains("не гарантирует"))
    }

    @Test fun flagsConfirmationWithoutClaimingExecution() {
        val result = awareness.assessTool(ToolCall("mute-1", "volume_mute"))
        assertTrue(result.allowed)
        assertTrue(result.requiresConfirmation)
        assertTrue(result.explanation.contains("подтверждение"))
    }

    @Test fun rejectsUnknownTools() {
        val result = awareness.assessTool(ToolCall("bad-1", "shell"))
        assertFalse(result.allowed)
        assertFalse(result.requiresConfirmation)
    }


    @Test fun distinguishesInstalledSpeechModelFromActiveListening() {
        val installed = awareness.assess(RuntimeReadiness(speechRecognition = Readiness.READY))
        val listening = awareness.assess(RuntimeReadiness(
            speechRecognition = Readiness.READY,
            speechListening = true
        ))
        assertTrue(installed.describe().contains("ожидание запуска микрофона"))
        assertTrue(listening.describe().contains("микрофон сейчас активен"))
    }

    @Test fun recordsOnlyApplicationReportedActionOutcome() {
        val pending = awareness.assess(
            RuntimeReadiness(),
            AgentReply(true, "Подтвердите действие", confirmationRequired = true, toolCallId = "mute-1")
        )
        assertEquals(false, pending.lastAction?.completed)

        val completed = awareness.assess(
            RuntimeReadiness(),
            AgentReply(true, "Фонарик включён", toolCallId = "torch-1")
        )
        assertEquals(true, completed.lastAction?.completed)
        assertTrue(completed.describe().contains("приложение сообщило об успехе"))
    }
}
