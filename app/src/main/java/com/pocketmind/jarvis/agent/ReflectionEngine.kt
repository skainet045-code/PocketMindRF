package com.pocketmind.jarvis.agent

import com.pocketmind.jarvis.memory.MemoryStore

data class ReflectionReport(
    val totalExperiences: Int,
    val successfulExperiences: Int,
    val successRate: Double,
    val observations: List<String>
)

/** Offline, rule-based reflection over recorded outcomes; this is not consciousness. */
class ReflectionEngine(private val memory: MemoryStore) {
    fun reflect(): ReflectionReport {
        val experiences = memory.recentExperiences()
        val successful = experiences.count { it.success }
        val observations = buildList {
            add(memory.introspect())
            if (experiences.isEmpty()) {
                add("Пока недостаточно опыта для поиска повторяющихся закономерностей.")
            } else {
                experiences.groupBy { it.action }.forEach { (action, records) ->
                    if (records.size >= 2) {
                        val rate = records.count { it.success }.toDouble() / records.size
                        when {
                            rate >= 0.8 -> add("Действие '$action' часто завершается успешно.")
                            rate <= 0.2 -> add("Действие '$action' часто завершается с ошибкой; требуется проверка.")
                        }
                    }
                }
            }
        }
        return ReflectionReport(
            totalExperiences = experiences.size,
            successfulExperiences = successful,
            successRate = if (experiences.isEmpty()) 0.0 else successful.toDouble() / experiences.size,
            observations = observations
        )
    }
}
