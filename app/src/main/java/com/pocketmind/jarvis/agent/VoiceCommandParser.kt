package com.pocketmind.jarvis.agent

import java.util.Locale

/**
 * Converts only a small set of explicit, unambiguous Russian phrases into
 * allowlisted tool calls. Arbitrary model text is never parsed as a command.
 */
object VoiceCommandParser {
    private const val MAX_PLAN_STEPS = 6
    private val sequenceSeparator = Regex("\\s+(?:и|затем|потом)\\s+", RegexOption.IGNORE_CASE)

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

    /**
     * Parses a short, explicit sequence of supported commands.
     * Every segment must independently match [parse]; unknown or mixed
     * natural-language requests reject the entire sequence.
     */
    fun parsePlan(message: String): List<ToolCall>? {
        val segments = message.trim().split(sequenceSeparator)
        if (segments.isEmpty() || segments.size > MAX_PLAN_STEPS) return null
        if (segments.any { it.isBlank() }) return null

        val calls = segments.mapIndexed { index, segment ->
            val call = parse(segment) ?: return null
            call.copy(id = "voice-plan-$index-${call.name}")
        }
        return calls
    }
}
