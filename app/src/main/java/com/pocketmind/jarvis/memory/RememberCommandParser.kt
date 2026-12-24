package com.pocketmind.jarvis.memory

/** Parses explicit user requests to persist a fact; ordinary chat is never auto-saved as memory. */
object RememberCommandParser {
    private val prefix = Regex("^\\s*запомни(?:,)?\\s+что\\s+(.+?)\\s*[.!?]?\\s*$", RegexOption.IGNORE_CASE)

    fun parse(message: String): String? = prefix.matchEntire(message)
        ?.groupValues?.get(1)?.trim()
        ?.takeIf { it.isNotBlank() && it.length <= 4000 }
}
