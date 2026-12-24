package com.pocketmind.jarvis.documents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentTextProcessorTest {
    @Test fun normalizesLineEndingsAndRemovesNullCharacters() {
        assertEquals("Первая строка\nВторая строка", DocumentTextProcessor.normalize("Первая строка\r\nВторая\u0000 строка"))
    }

    @Test fun capsExtractedTextToSafeContextSize() {
        val text = "я".repeat(DocumentTextProcessor.MAX_SOURCE_CHARS + 500)
        assertEquals(DocumentTextProcessor.MAX_SOURCE_CHARS, DocumentTextProcessor.normalize(text).length)
    }

    @Test fun summaryPromptIsGroundedAndIncludesDocumentText() {
        val prompt = DocumentTextProcessor.summaryPrompt("report\n2026.pdf", "Итог: проект готов.")
        assertTrue(prompt.contains("3–5 главных тезисов"))
        assertTrue(prompt.contains("report 2026.pdf"))
        assertTrue(prompt.contains("Итог: проект готов."))
        assertTrue(prompt.contains("Не добавляй фактов"))
    }
}
