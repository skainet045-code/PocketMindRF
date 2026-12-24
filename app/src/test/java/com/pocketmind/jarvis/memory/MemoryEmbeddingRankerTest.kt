package com.pocketmind.jarvis.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryEmbeddingRankerTest {
    private fun vector(x: Float, y: Float): List<Float> =
        listOf(x, y) + List(382) { 0f }

    @Test fun ranksBySemanticVectorSimilarityRatherThanWordOverlap() {
        val memories = listOf(
            MemoryRecord("транспорт", "автомобиль", 1L, vector(0.98f, 0.10f)),
            MemoryRecord("питомец", "кошка", 2L, vector(0.05f, 0.99f))
        )
        val query = FloatArray(384).apply { this[0] = 1f }
        val ranked = MemoryEmbeddingRanker.rank(query, memories, 2)
        assertEquals("транспорт", ranked.first().key)
    }

    @Test fun ignoresMissingOrMalformedVectors() {
        val memories = listOf(
            MemoryRecord("без вектора", "старое воспоминание", 3L),
            MemoryRecord("неверная размерность", "битая запись", 2L, listOf(1f, 0f)),
            MemoryRecord("корректно", "заметка", 1L, vector(1f, 0f))
        )
        val ranked = MemoryEmbeddingRanker.rank(FloatArray(384).apply { this[0] = 1f }, memories, 5)
        assertEquals(1, ranked.size)
        assertEquals("корректно", ranked.first().key)
    }

    @Test fun rejectsNonFiniteQueryAndHonorsLimit() {
        val memories = listOf(
            MemoryRecord("one", "one", 1L, vector(1f, 0f)),
            MemoryRecord("two", "two", 2L, vector(0.9f, 0.1f))
        )
        assertTrue(MemoryEmbeddingRanker.rank(floatArrayOf(Float.NaN), memories, 5).isEmpty())
        assertEquals(1, MemoryEmbeddingRanker.rank(FloatArray(384).apply { this[0] = 1f }, memories, 1).size)
    }
}
