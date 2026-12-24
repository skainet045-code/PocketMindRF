package com.pocketmind.jarvis.agent

import com.pocketmind.jarvis.memory.MemoryStore

data class ReflectionReport(
    val totalExperiences: Int,
    val successfulExperiences: Int,
    val successRate: Double,
    val observations: List<String>
)

/** Offline, rule-based reflection. It summarizes stored outcomes; it is not consciousness. */
class ReflectionEngine(private val memory: MemoryStore) {
    fun reflect(): ReflectionReport {
        val summary = memory.introspect()
        val match = Regex("(\\d+) успешных из (\\d+) опытов").find(summary)
        val successes = match?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val total = match?.groupValues?.get(2)?.toIntOrNull() ?: 0
        val observations = buildList {
            add(summary)
            if (total == 0) add("Пока недостаточно опыта для поиска повторяющихся закономерностей.")
            else if (successes * 2 >= total) add("Успешные исходы составляют не менее половины записанного опыта.")
            else add("Неуспешных исходов больше; стоит проверить причины.")
        }
        return ReflectionReport(total, successes, if (total == 0) 0.0 else successes.toDouble() / total, observations)
    }
}
