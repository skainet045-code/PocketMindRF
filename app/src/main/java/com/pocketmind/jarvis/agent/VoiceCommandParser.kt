package com.pocketmind.jarvis.agent

import java.util.Locale

/**
 * Converts only a small set of explicit, unambiguous Russian phrases into
 * allowlisted tool calls. Arbitrary model text is never parsed as a command.
 */
object VoiceCommandParser {
    fun parse(message: String): ToolCall? {
        val normalized = message.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[.!?,;:]+$"), "")
            .trim()
        val toolName = when (normalized) {
            "включи фонарик", "включи вспышку", "зажги фонарик" -> "torch_on"
            "выключи фонарик", "выключи вспышку", "погаси фонарик" -> "torch_off"
            else -> return null
        }
        return ToolCall(id = "voice-command-$toolName", name = toolName)
    }
}
