package com.pocketmind.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceChunkerTest {
    @Test fun emitsCompleteSentencesAcrossTokenBoundaries() {
        val chunker = SentenceChunker()
        assertEquals(emptyList<String>(), chunker.append("Привет"))
        assertEquals(listOf("Привет мир!"), chunker.append(" мир! Следующее"))
        assertEquals("Следующее предложение.", chunker.append(" предложение.").single())
        assertEquals("", chunker.finish())
    }

    @Test fun flushesFinalTextWithoutPunctuation() {
        val chunker = SentenceChunker()
        chunker.append("Финальный ответ")
        assertEquals("Финальный ответ", chunker.finish())
    }
}
