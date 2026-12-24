package com.pocketmind.jarvis.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.Instant

class TaskCaptureParserTest {
    private val now = LocalDateTime.of(2026, 12, 24, 15, 30)
    private val zone = ZoneId.of("UTC")

    @Test fun splitsVoiceCaptureIntoSeparateCategorizedTasks() {
        val tasks = TaskCaptureParser.parse("Запиши: завтра в 9 утра заехать на сервис, купить масло и позвонить поставщику", now, zone)!!
        assertEquals(3, tasks.size)
        assertEquals(listOf("Заехать на сервис", "Купить масло", "Позвонить поставщику"), tasks.map { it.title })
        assertEquals(listOf("Дела", "Покупки", "Дела"), tasks.map { it.category })
        assertEquals(tasks.first().dueAtMillis, tasks.last().dueAtMillis)
        val due = Instant.ofEpochMilli(tasks.first().dueAtMillis!!).atZone(zone)
        assertEquals(25, due.dayOfMonth)
        assertEquals(9, due.hour)
    }

    @Test fun supportsEveningTimeAndExplicitMinutes() {
        val task = TaskCaptureParser.parse("Добавь: послезавтра в 7:45 вечера позвонить", now, zone)!!.single()
        val due = Instant.ofEpochMilli(task.dueAtMillis!!).atZone(zone)
        assertEquals(19, due.hour)
        assertEquals(45, due.minute)
    }

    @Test fun rejectsNonTaskAndInvalidTime() {
        assertNull(TaskCaptureParser.parse("завтра купить молоко", now, zone))
        assertNull(TaskCaptureParser.parse("Запиши: ", now, zone))
        assertNull(TaskCaptureParser.parse("Запиши: завтра в 29:99 купить молоко", now, zone))
    }

    @Test fun acceptsSimpleTaskWithoutReminder() {
        val task = TaskCaptureParser.parse("Создай задачу: проверить почту", now, zone)!!.single()
        assertEquals("Дела", task.category)
        assertNull(task.dueAtMillis)
    }
}
