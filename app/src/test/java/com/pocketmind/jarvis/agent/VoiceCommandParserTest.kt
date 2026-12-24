package com.pocketmind.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCommandParserTest {
    @Test
    fun parsesExplicitFlashlightOnPhrases() {
        assertEquals("torch_on", VoiceCommandParser.parse("Включи фонарик")?.name)
        assertEquals("torch_on", VoiceCommandParser.parse("Зажги фонарик!")?.name)
        assertEquals("torch_on", VoiceCommandParser.parse("включи вспышку.")?.name)
    }

    @Test
    fun parsesExplicitFlashlightOffPhrases() {
        assertEquals("torch_off", VoiceCommandParser.parse("Выключи фонарик")?.name)
        assertEquals("torch_off", VoiceCommandParser.parse("Погаси фонарик")?.name)
    }

    @Test
    fun doesNotInterpretAmbiguousOrEmbeddedTextAsCommand() {
        assertNull(VoiceCommandParser.parse("Можешь включить фонарик?"))
        assertNull(VoiceCommandParser.parse("Когда включи фонарик будет полезно"))
        assertNull(VoiceCommandParser.parse("включи фонарик и открой камеру"))
        assertNull(VoiceCommandParser.parse(""))
    }
}
