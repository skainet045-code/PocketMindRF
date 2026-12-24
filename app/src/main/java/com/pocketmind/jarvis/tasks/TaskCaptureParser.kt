package com.pocketmind.jarvis.tasks

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

data class TaskDraft(
    val title: String,
    val category: String,
    val dueAtMillis: Long?
) {
    fun toEntity(nowMillis: Long = System.currentTimeMillis()) = TaskEntity(
        title = title,
        category = category,
        dueAtMillis = dueAtMillis,
        createdAtMillis = nowMillis
    )
}

object TaskCaptureParser {
    private val commandPrefix = Regex("^(?:запиши|добавь|создай)(?:\\s+задачи?)?\\s*[:,-]?\\s*", RegexOption.IGNORE_CASE)
    private val duePrefix = Regex(
        "^(сегодня|завтра|послезавтра)(?:\\s+в\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(утра|вечера|дня)?)?\\s+",
        RegexOption.IGNORE_CASE
    )
    private val separators = Regex("\\s*(?:,|;|\\s+и\\s+)\\s*", RegexOption.IGNORE_CASE)

    fun parse(
        input: String,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<TaskDraft>? {
        var text = input.trim()
        val prefix = commandPrefix.find(text) ?: return null
        text = text.substring(prefix.range.last + 1).trim()
        if (text.isBlank() || text.length > 1000) return null

        var dueAt: Long? = null
        val due = duePrefix.find(text)
        if (due != null) {
            val day = when (due.groupValues[1].lowercase(Locale.ROOT)) {
                "сегодня" -> now.toLocalDate()
                "завтра" -> now.toLocalDate().plusDays(1)
                "послезавтра" -> now.toLocalDate().plusDays(2)
                else -> return null
            }
            val hourToken = due.groupValues[2]
            val minuteToken = due.groupValues[3]
            val meridiem = due.groupValues[4].lowercase(Locale.ROOT)
            var hour = if (hourToken.isBlank()) 9 else hourToken.toIntOrNull() ?: return null
            val minute = if (minuteToken.isBlank()) 0 else minuteToken.toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return null
            if ((meridiem == "вечера" || meridiem == "дня") && hour in 1..11) hour += 12
            if (meridiem == "утра" && hour == 12) hour = 0
            dueAt = LocalDateTime.of(day, LocalTime.of(hour, minute)).atZone(zoneId).toInstant().toEpochMilli()
            text = text.substring(due.range.last + 1).trim()
        }

        val items = separators.split(text).map { it.trim().trim('.', '!', '?') }.filter { it.isNotBlank() }
        if (items.isEmpty() || items.size > 12 || items.any { it.length > 180 }) return null
        return items.map { title ->
            TaskDraft(
                title = title.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() },
                category = categoryFor(title),
                dueAtMillis = dueAt
            )
        }
    }

    private fun categoryFor(title: String): String {
        val value = title.lowercase(Locale.ROOT)
        return when {
            listOf("купить", "покуп", "магазин", "заказать").any(value::contains) -> "Покупки"
            listOf("напомни", "напомнить", "вспомнить").any(value::contains) -> "Напоминания"
            listOf("идея", "подумать", "обдумать").any(value::contains) -> "Идеи"
            else -> "Дела"
        }
    }
}
