package com.pocketmind.jarvis.agent

/**
 * Confidence here describes detected warning signals, not factual correctness.
 * A clean deterministic check cannot establish that a generated answer is true.
 */
enum class ConfidenceLevel { UNASSESSED, MODERATE, LOW }

enum class ReflectionFlag {
    EMPTY_RESPONSE,
    EXPLICIT_UNCERTAINTY,
    UNVERIFIED_ACTION_CLAIM,
    TIME_SENSITIVE_WITHOUT_SOURCES,
    POSSIBLE_MEMORY_CONFLICT
}

data class ResponseReflection(
    val level: ConfidenceLevel,
    val flags: Set<ReflectionFlag>,
    val guidance: String
)

/**
 * Deterministic post-response checks. This does not prove an answer is true;
 * it only identifies observable warning signs and avoids inventing confidence.
 */
class ResponseReflector {
    fun reflect(
        userMessage: String,
        answer: String,
        actionConfirmed: Boolean = false,
        hasFreshSources: Boolean = false,
        memoryConflict: Boolean = false
    ): ResponseReflection {
        val flags = linkedSetOf<ReflectionFlag>()
        val normalized = answer.lowercase()
        if (answer.isBlank()) flags += ReflectionFlag.EMPTY_RESPONSE
        if (UNCERTAINTY.any { it in normalized }) flags += ReflectionFlag.EXPLICIT_UNCERTAINTY
        if (!actionConfirmed && ACTION_CLAIMS.any { it in normalized }) {
            flags += ReflectionFlag.UNVERIFIED_ACTION_CLAIM
        }
        if (!hasFreshSources && TIME_SENSITIVE.any { it in userMessage.lowercase() }) {
            flags += ReflectionFlag.TIME_SENSITIVE_WITHOUT_SOURCES
        }
        if (memoryConflict) flags += ReflectionFlag.POSSIBLE_MEMORY_CONFLICT

        val critical = flags.any {
            it == ReflectionFlag.EMPTY_RESPONSE ||
                it == ReflectionFlag.UNVERIFIED_ACTION_CLAIM ||
                it == ReflectionFlag.POSSIBLE_MEMORY_CONFLICT
        }
        val level = when {
            critical -> ConfidenceLevel.LOW
            flags.isNotEmpty() -> ConfidenceLevel.MODERATE
            else -> ConfidenceLevel.UNASSESSED
        }
        val guidance = when {
            ReflectionFlag.EMPTY_RESPONSE in flags -> "Ответ пустой: повтори запрос или сообщи об ошибке."
            ReflectionFlag.UNVERIFIED_ACTION_CLAIM in flags -> "Не подтверждай выполнение: проверь результат через приложение."
            ReflectionFlag.POSSIBLE_MEMORY_CONFLICT in flags -> "В памяти есть возможное противоречие: уточни актуальные данные."
            ReflectionFlag.TIME_SENSITIVE_WITHOUT_SOURCES in flags -> "Информация может устареть: нужны свежие источники."
            ReflectionFlag.EXPLICIT_UNCERTAINTY in flags -> "Неопределённость обозначена; при необходимости задай уточняющий вопрос."
            else -> "Явных сигналов риска не обнаружено; достоверность ответа не оценивалась."
        }
        return ResponseReflection(level, flags, guidance)
    }

    private companion object {
        val UNCERTAINTY = listOf("не уверен", "не знаю", "недостаточно данных", "возможно", "не могу подтвердить")
        val ACTION_CLAIMS = listOf("я включил", "я выключил", "я отправил", "я удалил", "я изменил", "выполнено успешно")
        val TIME_SENSITIVE = listOf("сегодня", "сейчас", "текущий", "последний", "свеж", "курс валют", "погода")
    }
}
