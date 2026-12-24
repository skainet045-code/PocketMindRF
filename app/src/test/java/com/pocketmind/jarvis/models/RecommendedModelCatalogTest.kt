package com.pocketmind.jarvis.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendedModelCatalogTest {
    @Test fun exposesVerifiedQwenAndGemmaModelEntries() {
        val entries = RecommendedModelCatalog.all
        assertTrue(entries.any { it.id == "qwen25-15b-q4_0" && it.sha256.length == 64 })
        assertTrue(entries.any { it.id == "gemma3-4b-q4_k_m" && it.license.contains("Gemma") })
        assertTrue(entries.any { it.id == "gemma2-2b-q4_k_m" && it.license.contains("Gemma") })
    }

    @Test fun everyDownloadUsesPinnedRevisionAndHttps() {
        RecommendedModelCatalog.all.forEach { model ->
            assertTrue(model.url.startsWith("https://"))
            assertFalse(model.url.contains("/resolve/main/"))
            assertEquals(64, model.sha256.length)
            assertTrue(model.fileName.endsWith(".gguf"))
        }
    }

    @Test fun helioG99RecommendationsDistinguishLightAndHeavyModels() {
        val qwen = RecommendedModelCatalog.all.first { it.id == "qwen25-15b-q4_0" }
        val gemma = RecommendedModelCatalog.all.first { it.id == "gemma3-4b-q4_k_m" }
        assertTrue(qwen.deviceGuidance.contains("Helio G99"))
        assertTrue(gemma.deviceGuidance.contains("медлен"))
    }
}
