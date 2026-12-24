package com.pocketmind.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponseReflectorTest {
    private val reflector = ResponseReflector()

    @Test fun emptyAnswerGetsLowConfidence() {
        val result = reflector.reflect("Привет", "")
        assertEquals(ConfidenceLevel.LOW, result.level)
        assertTrue(ReflectionFlag.EMPTY_RESPONSE in result.flags)
    }

    @Test fun explicitUncertaintyIsNotTreatedAsFailure() {
        val result = reflector.reflect("Сколько лет?", "Не знаю точного ответа.")
        assertEquals(ConfidenceLevel.MODERATE, result.level)
        assertTrue(ReflectionFlag.EXPLICIT_UNCERTAINTY in result.flags)
    }

    @Test fun unconfirmedActionClaimIsFlagged() {
        val result = reflector.reflect("Включи фонарик", "Я включил фонарик.")
        assertEquals(ConfidenceLevel.LOW, result.level)
        assertTrue(ReflectionFlag.UNVERIFIED_ACTION_CLAIM in result.flags)
        val confirmed = reflector.reflect("Включи фонарик", "Я включил фонарик.", actionConfirmed = true)
        assertTrue(ReflectionFlag.UNVERIFIED_ACTION_CLAIM !in confirmed.flags)
    }

    @Test fun timeSensitiveQuestionNeedsFreshSources() {
        val stale = reflector.reflect("Какая погода сегодня?", "Будет дождь.")
        assertTrue(ReflectionFlag.TIME_SENSITIVE_WITHOUT_SOURCES in stale.flags)
        val sourced = reflector.reflect("Какая погода сегодня?", "Будет дождь.", hasFreshSources = true)
        assertTrue(ReflectionFlag.TIME_SENSITIVE_WITHOUT_SOURCES !in sourced.flags)
    }

    @Test fun memoryConflictRequiresClarification() {
        val result = reflector.reflect("Где я живу?", "В Лондоне.", memoryConflict = true)
        assertEquals(ConfidenceLevel.LOW, result.level)
        assertTrue(result.guidance.contains("уточни"))
    }

    @Test fun cleanAnswerIsUnassessedRatherThanMarkedCertain() {
        val result = reflector.reflect("Что такое Kotlin?", "Kotlin — язык программирования.")
        assertEquals(ConfidenceLevel.UNASSESSED, result.level)
        assertTrue(result.guidance.contains("достоверность ответа не оценивалась"))
    }
}
