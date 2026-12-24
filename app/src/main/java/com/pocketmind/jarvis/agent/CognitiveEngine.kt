package com.pocketmind.jarvis.agent

import com.pocketmind.jarvis.memory.ChatTurn
import com.pocketmind.jarvis.memory.MemoryRecord

enum class CognitiveIntent {
    QUESTION,
    PLANNING,
    COMPARISON,
    CREATIVE,
    GENERAL
}

data class CognitiveTurn(
    val normalizedRequest: String,
    val intent: CognitiveIntent,
    val candidateMemoryCount: Int,
    val prompt: String
)

/**
 * Deterministic orchestration layer for one conversational turn.
 *
 * It classifies the request shape and adds task-specific guidance to the
 * existing local prompt planner. It does not claim to be conscious, does not
 * execute tools, and never exposes private chain-of-thought.
 */
class CognitiveEngine(
    private val planner: AgentPlanner = AgentPlanner()
) {
    fun prepareTurn(
        history: List<ChatTurn>,
        userMessage: String,
        memories: List<MemoryRecord> = emptyList()
    ): CognitiveTurn {
        val request = userMessage.trim().replace(Regex("\\s+"), " ").take(MAX_REQUEST_CHARS)
        val intent = classify(request)
        val basePrompt = planner.buildPrompt(history, request, memories)
        val directive = buildString {
            append("\nТип задачи: ").append(intent.name).append(". ")
            append(intent.guidance)
            append(" Сначала определи, что именно требуется; отделяй факты от предположений; ")
            append("проверяй, хватает ли данных; если критически важного параметра нет — задай один точный вопрос. ")
            append("Не раскрывай внутренние пошаговые рассуждения: дай вывод и краткое проверяемое обоснование.")
        }
        val systemEnd = "<|im_end|>"
        val insertionPoint = basePrompt.indexOf(systemEnd)
        val prompt = if (insertionPoint >= 0) {
            basePrompt.substring(0, insertionPoint) + directive + basePrompt.substring(insertionPoint)
        } else {
            basePrompt
        }
        return CognitiveTurn(request, intent, memories.size, prompt)
    }

    private fun classify(request: String): CognitiveIntent {
        val text = request.lowercase()
        return when {
            listOf("спланируй", "составь план", "распиши шаги", "организуй", "как подготовиться").any { text.contains(it) } ->
                CognitiveIntent.PLANNING
            listOf("сравни", "сравнение", "чем отличается", "разница между", "что лучше").any { text.contains(it) } ->
                CognitiveIntent.COMPARISON
            listOf("напиши", "придумай", "сочини", "составь письмо", "создай текст").any { text.contains(it) } ->
                CognitiveIntent.CREATIVE
            text.endsWith("?") || listOf("почему", "зачем", "когда", "где", "кто", "сколько", "как ").any { text.startsWith(it) } ->
                CognitiveIntent.QUESTION
            else -> CognitiveIntent.GENERAL
        }
    }

    private companion object {
        const val MAX_REQUEST_CHARS = 4000
    }
}

private val CognitiveIntent.guidance: String
    get() = when (this) {
        CognitiveIntent.QUESTION -> "Ответь прямо на вопрос и укажи ограничения достоверности."
        CognitiveIntent.PLANNING -> "Разбей цель на выполнимые шаги, зависимости и критерии завершения."
        CognitiveIntent.COMPARISON -> "Сравни по одинаковым критериям и сформулируй условный вывод."
        CognitiveIntent.CREATIVE -> "Создай результат в запрошенном формате и проверь соответствие ограничениям."
        CognitiveIntent.GENERAL -> "Уточни цель из контекста и выбери наиболее полезный формат ответа."
    }
