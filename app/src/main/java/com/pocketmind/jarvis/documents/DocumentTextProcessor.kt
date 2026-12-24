package com.pocketmind.jarvis.documents

object DocumentTextProcessor {
    const val MAX_SOURCE_CHARS = 18_000

    fun normalize(text: String): String =
        text.replace("\u0000", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { it.trimEnd() }
            .filterIndexed { index, line -> line.isNotBlank() || index == 0 }
            .joinToString("\n")
            .trim()
            .take(MAX_SOURCE_CHARS)

    fun summaryPrompt(name: String, text: String): String {
        val safeName = name.replace("\n", " ").take(120)
        return "Сделай краткое саммари документа «" + safeName + "» на русском языке: выдели 3–5 главных тезисов, важные даты и конкретные действия. Не добавляй фактов, которых нет в тексте. Если фрагмент неполный, укажи это.\n\nТекст документа:\n" + normalize(text)
    }
}
