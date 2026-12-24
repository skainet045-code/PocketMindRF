package com.pocketmind.jarvis.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelRuntimeSettingsTest {
    private val automatic = ModelRuntimeProfile(
        contextTokens = 4096,
        decodeThreads = 4,
        batchThreads = 6,
        batchTokens = 512,
        ubatchTokens = 256
    )

    @Test fun clampsContextToAutomaticSafeLimit() {
        val result = ModelRuntimeSettings.resolveValues(automatic, 6, 8192, 8)
        assertEquals(4096, result.contextTokens)
        assertEquals(6, result.decodeThreads)
        assertEquals(6, result.batchThreads)
    }

    @Test fun clampsThreadCountToAvailableCores() {
        val result = ModelRuntimeSettings.resolveValues(automatic, 8, 2048, 4)
        assertEquals(4, result.decodeThreads)
        assertEquals(4, result.batchThreads)
        assertEquals(2048, result.contextTokens)
    }

    @Test fun clampsInputsToSupportedRanges() {
        val result = ModelRuntimeSettings.resolveValues(automatic, 1, 256, 8)
        assertEquals(2, result.decodeThreads)
        assertEquals(2, result.batchThreads)
        assertEquals(1024, result.contextTokens)
    }
}
