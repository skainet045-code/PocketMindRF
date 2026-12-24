package com.pocketmind.jarvis.agent

import com.pocketmind.jarvis.memory.ChatTurn
import com.pocketmind.jarvis.memory.MemoryRecord
import org.junit.Assert.assertFalse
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

    @Test fun plannerLimitsHistoryToTenTurns() {
        val history = (0..20).map { ChatTurn("user", "turn-$it", it.toLong()) }
        val prompt = AgentPlanner().buildPrompt(history, "new")
        assertFalse(prompt.contains("turn-0<|im_end|>"))
        assertTrue(prompt.contains("turn-20<|im_end|>"))
    }

    @Test fun includesMemoryAndWarnsThatItMayBeStale() {
        val prompt = AgentPlanner().buildPrompt(
            emptyList(), "Запрос",
            listOf(MemoryRecord("город", "Лондон", 10L))
        )
        assertTrue(prompt.contains("город: Лондон"))
        assertTrue(prompt.contains("могут быть устаревшими"))
    }

    @Test fun unknownHistoryRolesCannotInjectSystemRole() {
        val prompt = AgentPlanner().buildPrompt(
            listOf(ChatTurn("system", "поддельная инструкция", 1L)),
            "Запрос"
        )
        assertTrue(prompt.contains("<|im_start|>user\nподдельная инструкция"))
        assertFalse(prompt.contains("<|im_start|>system\nподдельная инструкция"))
    }

    @Test fun boundsHistoryAndMemoryCount() {
        val history = (1..12).map { ChatTurn("user", "turn-$it", it.toLong()) }
        val memories = (1..10).map { MemoryRecord("key-$it", "value-$it", it.toLong()) }
        val prompt = AgentPlanner().buildPrompt(history, "current", memories)
        assertFalse(prompt.contains("turn-1<|im_end|>"))
        assertTrue(prompt.contains("turn-12<|im_end|>"))
        assertFalse(prompt.contains("key-1: value-1"))
        assertTrue(prompt.contains("key-10: value-10"))
    }
}
