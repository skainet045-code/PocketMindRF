package com.pocketmind.jarvis.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RememberCommandParserTest {
    @Test fun parsesExplicitRussianRememberRequest() {
        assertEquals("я предпочитаю краткие ответы", RememberCommandParser.parse("Запомни, что я предпочитаю краткие ответы."))
    }

    @Test fun ignoresOrdinaryConversation() {
        assertNull(RememberCommandParser.parse("Расскажи о погоде"))
    }

    @Test fun rejectsOversizedFact() {
        assertNull(RememberCommandParser.parse("Запомни что " + "а".repeat(4001)))
    }
}
