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
    fun parsesOnlySequencesOfExplicitCommands() {
        val plan = VoiceCommandParser.parsePlan("Включи фонарик и выключи фонарик потом включи вспышку")
        assertEquals(listOf("torch_on", "torch_off", "torch_on"), plan?.map { it.name })
        assertEquals(3, plan?.map { it.id }?.toSet()?.size)
    }

    @Test
    fun rejectsWholePlanWhenAnySegmentIsUnknown() {
        assertNull(VoiceCommandParser.parsePlan("Включи фонарик и открой камеру"))
        assertNull(VoiceCommandParser.parsePlan("Включи фонарик и"))
        assertNull(VoiceCommandParser.parsePlan("Сделай что-нибудь полезное"))
    }

    @Test
    fun boundsPlanLength() {
        assertNull(VoiceCommandParser.parsePlan(
            "включи фонарик и выключи фонарик и включи фонарик и выключи фонарик и включи фонарик и выключи фонарик и включи фонарик"
        ))
    }

    @Test
    fun parsesLocalPhoneAndNavigationCommands() {
        assertEquals("dial_number", VoiceCommandParser.parse("Позвони +79991234567")?.name)
        assertEquals("set_alarm", VoiceCommandParser.parse("Поставь будильник на 07:30")?.name)
        assertEquals(mapOf("hour" to "7", "minute" to "0"), VoiceCommandParser.parse("Поставь будильник на семь")?.arguments)
        assertEquals("navigate", VoiceCommandParser.parse("Построй маршрут до Красной площади")?.name)
        assertEquals("read_notifications", VoiceCommandParser.parse("Прочитай уведомления")?.name)
        assertEquals("launch_app", VoiceCommandParser.parse("Открой карты")?.name)
        assertEquals("WhatsApp", VoiceCommandParser.parse("Открой приложение WhatsApp")?.arguments?.get("app_name"))
    }

    @Test
    fun doesNotInterpretAmbiguousOrEmbeddedTextAsCommand() {
        assertNull(VoiceCommandParser.parse("Можешь включить фонарик?"))
        assertNull(VoiceCommandParser.parse("Когда включи фонарик будет полезно"))
        assertNull(VoiceCommandParser.parse("включи фонарик и открой камеру"))
        assertNull(VoiceCommandParser.parse(""))
    }
}
