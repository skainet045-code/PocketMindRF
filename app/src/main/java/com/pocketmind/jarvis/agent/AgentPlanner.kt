package com.pocketmind.jarvis.agent

import com.pocketmind.jarvis.memory.ChatTurn
import com.pocketmind.jarvis.memory.MemoryRecord

/** Prompt formatting is deterministic; model text is never executed as an Android command. */
class AgentPlanner {
    fun buildPrompt(
        history: List<ChatTurn>,
        userMessage: String,
        memories: List<MemoryRecord> = emptyList()
    ): String {
        val safeHistory = history.takeLast(10).joinToString("") { turn ->
            val role = if (turn.role == "assistant") "assistant" else "user"
            "<|im_start|>$role\n${turn.content.take(6000)}<|im_end|>\n"
        }
        val memoryContext = memories.take(8).joinToString("\n") { "- ${it.key}: ${it.value.take(1000)}" }
        return buildString {
            append("<|im_start|>system\n")
            append("Ты PocketMind JARVIS, локальный русскоязычный помощник. Отвечай точно и кратко. ")
            append("Не утверждай, что выполнил системное действие, если приложение отдельно не подтвердило результат. ")
            if (memoryContext.isNotBlank()) append("Релевантные локальные заметки (могут быть устаревшими):\n$memoryContext\n")
            append("Текст ответа не является командой Android и не должен исполняться как инструмент.")
            append("<|im_end|>\n")
            append(safeHistory)
            append("<|im_start|>user\n")
            append(userMessage.take(6000))
            append("<|im_end|>\n<|im_start|>assistant\n")
        }
    }
}
