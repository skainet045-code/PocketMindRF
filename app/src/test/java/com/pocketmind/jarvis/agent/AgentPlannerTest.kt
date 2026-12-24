package com.pocketmind.jarvis.agent

import com.pocketmind.jarvis.memory.ChatTurn
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPlannerTest {
    @Test fun promptUsesQwenChatMarkersAndRussianSystemMessage() {
        val prompt = AgentPlanner().buildPrompt(
            listOf(ChatTurn("user", "Привет", 1L), ChatTurn("assistant", "Здравствуйте", 2L)),
            "Как дела?"
        )
        assertTrue(prompt.startsWith("<|im_start|>system"))
        assertTrue(prompt.contains("русскоязычный помощник"))
        assertTrue(prompt.contains("<|im_start|>user\nПривет<|im_end|>"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n"))
    }

    @Test fun plannerLimitsHistory() {
        val history = (0..20).map { ChatTurn("user", "turn-$it", it.toLong()) }
        val prompt = AgentPlanner().buildPrompt(history, "new")
        assertTrue(!prompt.contains("turn-0"))
        assertTrue(prompt.contains("turn-20"))
    }
}
