package com.pocketmind.jarvis.vision

import org.junit.Assert.assertTrue
import org.junit.Test

class LocalVisionResultTest {
    @Test fun promptContextLabelsLatinOcrAsLimitedEvidence() {
        val context = LocalVisionResult(listOf("Laptop", "Computer"), "HELLO WORLD").asPromptContext()
        assertTrue(context.contains("Laptop, Computer"))
        assertTrue(context.contains("HELLO WORLD"))
        assertTrue(context.contains("не полное понимание сцены"))
        assertTrue(context.contains("Не выдумывай детали"))
    }

    @Test fun emptyAnalysisExplicitlyReportsNoDetection() {
        val context = LocalVisionResult(emptyList(), "").asPromptContext()
        assertTrue(context.contains("не обнаружили уверенных меток"))
    }
}
