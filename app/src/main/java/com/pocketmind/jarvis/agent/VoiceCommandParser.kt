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
            "прочитай уведомления", "покажи уведомления" -> "read_notifications"
            "открой карты", "запусти карты", "открой навигатор" -> "launch_app"
            "открой настройки", "запусти настройки" -> "launch_app"
            "открой калькулятор", "запусти калькулятор" -> "launch_app"
            else -> null
        }
        if (toolName != null) {
            val args = when (normalized) {
                "открой карты", "запусти карты", "открой навигатор" ->
                    mapOf("package" to "com.google.android.apps.maps")
                "открой настройки", "запусти настройки" ->
                    mapOf("package" to "com.android.settings")
                "открой калькулятор", "запусти калькулятор" ->
                    mapOf("package" to "com.google.android.calculator")
                else -> emptyMap()
            }
            return ToolCall(id = "voice-command-$toolName", name = toolName, arguments = args)
        }

        Regex("^(?:позвони|набери)\\s+([+0-9][0-9 ()-]{4,20})$").matchEntire(normalized)?.let { match ->
            val number = match.groupValues[1].filter { it.isDigit() || it == '+' }
            if (number.count { it.isDigit() } in 5..15) {
                return ToolCall("voice-command-dial", "dial_number", mapOf("number" to number))
            }
        }
        Regex("^(?:поставь|установи) будильник на (\\d{1,2}):(\\d{2})$").matchEntire(normalized)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].toIntOrNull() ?: return null
            if (hour in 0..23 && minute in 0..59) {
                return ToolCall("voice-command-alarm", "set_alarm", mapOf("hour" to hour.toString(), "minute" to minute.toString()))
            }
        }
        Regex("^(?:построй|проложи) маршрут до (.{2,120})$").matchEntire(normalized)?.let { match ->
            return ToolCall("voice-command-navigation", "navigate", mapOf("destination" to match.groupValues[1].trim()))
        }
        return null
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
