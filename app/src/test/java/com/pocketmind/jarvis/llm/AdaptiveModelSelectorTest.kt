package com.pocketmind.jarvis.llm

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AdaptiveModelSelectorTest {
    @get:Rule val folder = TemporaryFolder()

    private fun model(name: String, bytes: Long): File =
        folder.newFile(name).also { RandomAccessFile(it, "rw").use { file -> file.setLength(bytes) } }

    @Test fun lowMemoryDeviceChoosesSmallerModel() {
        val small = model("qwen-1.5b-q4.gguf", 1_100_000_000)
        val large = model("qwen-3b-q4.gguf", 2_100_000_000)
        val profile = DeviceCapabilityProfile(8_000_000_000, 2_500_000_000, 8192, 8, "arm64-v8a", null, false)
        val result = AdaptiveModelSelector.select(profile, listOf(small, large), large)
        assertEquals(small, result.file)
        assertTrue(result.explanation.contains("памят"))
    }

    @Test fun entryLevelFourGbDeviceCanFitCompactQwenModelWithTwoGbFree() {
        val compact = model("qwen2.5-1.5b-q4_0.gguf", 1_100_000_000)
        val profile = DeviceCapabilityProfile(
            4L * 1024 * 1024 * 1024,
            2L * 1024 * 1024 * 1024,
            4096,
            8,
            "arm64-v8a",
            null,
            false
        )
        val result = AdaptiveModelSelector.select(profile, listOf(compact))
        assertEquals(compact, result.file)
        assertEquals(1024, result.runtimeProfile.contextTokens)
    }

    @Test fun highMemoryDeviceCanSelectLargerModel() {
        val small = model("qwen-1.5b-q4.gguf", 1_100_000_000)
        val large = model("gemma-4b-q4.gguf", 2_500_000_000)
        val profile = DeviceCapabilityProfile(24_000_000_000, 18_000_000_000, 24576, 12, "arm64-v8a", null, false)
        val result = AdaptiveModelSelector.select(profile, listOf(small, large))
        assertEquals(large, result.file)
        assertTrue(result.runtimeProfile.decodeThreads >= 4)
    }

    @Test fun thermalOrPowerSavingReducesRuntimeProfile() {
        val model = model("qwen-1.5b-q4.gguf", 1_100_000_000)
        val normal = DeviceCapabilityProfile(8_000_000_000, 3_000_000_000, 8192, 8, "arm64-v8a", 0, false)
        val constrained = normal.copy(thermalStatus = 4, batterySaver = true)
        val normalProfile = AdaptiveModelSelector.select(normal, listOf(model)).runtimeProfile
        val reducedProfile = AdaptiveModelSelector.select(constrained, listOf(model)).runtimeProfile
        assertTrue(reducedProfile.contextTokens <= normalProfile.contextTokens)
        assertTrue(reducedProfile.decodeThreads <= normalProfile.decodeThreads)
    }

    @Test fun returnsNoModelWhenNoCandidateFitsBudget() {
        val large = model("qwen-7b-q4.gguf", 5_000_000_000)
        val profile = DeviceCapabilityProfile(4_000_000_000, 700_000_000, 4096, 4, "arm64-v8a", null, false)
        val result = AdaptiveModelSelector.select(profile, listOf(large))
        assertNull(result.file)
        assertNotNull(result.explanation)
    }
    @Test fun eightGbDeviceUsesBalancedProfileEvenWhenFreeRamIsTemporarilyLower() {
        val profile = DeviceCapabilityProfile(
            8L * 1024 * 1024 * 1024,
            5L * 1024 * 1024 * 1024,
            8192,
            8,
            "arm64-v8a",
            0,
            false
        )
        val runtime = AdaptiveModelSelector.runtimeFor(profile)
        assertEquals(1536, runtime.contextTokens)
        assertEquals(4, runtime.decodeThreads)
        assertEquals(6, runtime.batchThreads)
        assertEquals(256, runtime.batchTokens)
    }

    @Test fun flagshipTierUsesEightKContextAndSeparateBatchThreads() {
        val profile = DeviceCapabilityProfile(
            16L * 1024 * 1024 * 1024,
            10L * 1024 * 1024 * 1024,
            16384,
            8,
            "arm64-v8a",
            0,
            false
        )
        val runtime = AdaptiveModelSelector.runtimeFor(profile)
        assertEquals(8192, runtime.contextTokens)
        assertEquals(6, runtime.decodeThreads)
        assertEquals(8, runtime.batchThreads)
    }

    @Test fun thermalLimitStillOverridesHardwareTier() {
        val profile = DeviceCapabilityProfile(
            16L * 1024 * 1024 * 1024,
            10L * 1024 * 1024 * 1024,
            16384,
            8,
            "arm64-v8a",
            4,
            false
        )
        val runtime = AdaptiveModelSelector.runtimeFor(profile)
        assertEquals(1024, runtime.contextTokens)
        assertEquals(2, runtime.decodeThreads)
        assertEquals(2, runtime.batchThreads)
    }

}
