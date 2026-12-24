package com.pocketmind.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CognitiveEngineTest {
    @Test fun classifiesPlanningRequestsAndAddsPlanningGuidance() {
        val turn = CognitiveEngine().prepareTurn(emptyList(), "Спланируй поездку на выходные")
        assertEquals(CognitiveIntent.PLANNING, turn.intent)
        assertTrue(turn.prompt.contains("зависимости и критерии завершения"))
    }

    @Test fun classifiesComparisons() {
        val turn = CognitiveEngine().prepareTurn(emptyList(), "Сравни два варианта")
        assertEquals(CognitiveIntent.COMPARISON, turn.intent)
    }

    @Test fun classifiesQuestions() {
        val turn = CognitiveEngine().prepareTurn(emptyList(), "Почему не запускается приложение?")
        assertEquals(CognitiveIntent.QUESTION, turn.intent)
    }

    @Test fun classifiesCreativeRequests() {
        val turn = CognitiveEngine().prepareTurn(emptyList(), "Напиши короткое письмо")
        assertEquals(CognitiveIntent.CREATIVE, turn.intent)
    }

    @Test fun normalizesWhitespaceAndBoundsInput() {
        val turn = CognitiveEngine().prepareTurn(emptyList(), "  Привет\n\n   мир  ")
        assertEquals("Привет мир", turn.normalizedRequest)
        assertTrue(turn.prompt.contains("Привет мир"))
    }

    @Test fun keepsReasoningPrivateAndRequestsConciseJustification() {
        val turn = CognitiveEngine().prepareTurn(emptyList(), "Объясни задачу")
        assertTrue(turn.prompt.contains("Не раскрывай внутренние пошаговые рассуждения"))
        assertTrue(turn.prompt.contains("краткое проверяемое обоснование"))
    }
}
