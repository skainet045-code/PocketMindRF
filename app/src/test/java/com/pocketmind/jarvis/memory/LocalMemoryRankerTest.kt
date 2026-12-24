package com.pocketmind.jarvis.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalMemoryRankerTest {
    @Test fun matchesRussianInflectedForms() {
        val notes = listOf(
            MemoryRecord("домашнее животное", "У пользователя есть собака", 1L),
            MemoryRecord("город", "Лондон", 2L),
            MemoryRecord("напиток", "Чёрный чай", 3L)
        )
        val ranked = LocalMemoryRanker.rank("Расскажи о моей собаке", notes, 5)
        assertEquals("домашнее животное", ranked.first().key)
    }

    @Test fun excludesUnrelatedNotesAndHonorsLimit() {
        val notes = listOf(
            MemoryRecord("город", "Лондон", 1L),
            MemoryRecord("цвет", "Синий", 2L),
            MemoryRecord("кофе", "Без сахара", 3L)
        )
        val ranked = LocalMemoryRanker.rank("Погода в Лондоне", notes, 1)
        assertEquals(1, ranked.size)
        assertEquals("город", ranked.first().key)
    }

    @Test fun emptyOrUninformativeQueryDoesNotReturnEveryNote() {
        val notes = listOf(MemoryRecord("город", "Лондон", 1L))
        assertTrue(LocalMemoryRanker.rank("", notes, 8).isEmpty())
        assertTrue(LocalMemoryRanker.rank("я и он", notes, 8).isEmpty())
    }

    @Test fun exactPhraseGetsPriority() {
        val notes = listOf(
            MemoryRecord("город", "Лондон", 100L),
            MemoryRecord("город проживания", "Я живу в Лондоне", 1L)
        )
        val ranked = LocalMemoryRanker.rank("Я живу в Лондоне", notes, 2)
        assertEquals("город проживания", ranked.first().key)
    }
}
