package com.pocketmind.jarvis.agent

/** A bounded plan for model-proposed actions. Plans are never executed here. */
data class PlannedToolStep(
    val index: Int,
    val call: ToolCall,
    val description: String,
    val requiresConfirmation: Boolean
)

data class AgentTaskPlan(
    val goal: String,
    val steps: List<PlannedToolStep>,
    val requiresUserReview: Boolean = true
)

data class TaskPlanResult(
    val plan: AgentTaskPlan? = null,
    val error: String? = null
) {
    val accepted: Boolean get() = plan != null && error == null
}

/**
 * Validates model-proposed steps against the static allowlist. This component
 * has no executor and cannot invoke Android APIs. The UI must review the plan
 * and route approved calls through AgentCore.
 */
class TaskPlanner(
    private val registry: ToolRegistry,
    private val maxSteps: Int = DEFAULT_MAX_STEPS
) {
    init {
        require(maxSteps in 1..DEFAULT_MAX_STEPS)
    }

    /** One invalid step rejects the whole proposal; partial plans are not returned. */
    fun createPlan(goal: String, proposedCalls: List<ToolCall>): TaskPlanResult {
        val normalizedGoal = goal.trim()
        if (normalizedGoal.isEmpty()) return TaskPlanResult(error = "Опишите цель задачи.")
        if (normalizedGoal.length > MAX_GOAL_CHARS) {
            return TaskPlanResult(error = "Описание задачи слишком длинное.")
        }
        if (proposedCalls.isEmpty()) return TaskPlanResult(error = "В плане нет действий.")
        if (proposedCalls.size > maxSteps) {
            return TaskPlanResult(error = "Слишком много шагов: максимум $maxSteps.")
        }
        if (proposedCalls.map { it.id }.toSet().size != proposedCalls.size) {
            return TaskPlanResult(error = "Идентификаторы шагов должны быть уникальными.")
        }

        val steps = proposedCalls.mapIndexed { index, call ->
            val error = registry.validate(call)
            if (error != null) return TaskPlanResult(error = "Шаг ${index + 1}: $error")
            val definition = registry.find(call.name)
                ?: return TaskPlanResult(error = "Шаг ${index + 1}: инструмент не разрешён.")
            PlannedToolStep(index, call, definition.description, definition.requiresConfirmation)
        }
        return TaskPlanResult(
            plan = AgentTaskPlan(normalizedGoal, steps, requiresUserReview = true)
        )
    }

    companion object {
        const val DEFAULT_MAX_STEPS = 6
        const val MAX_GOAL_CHARS = 500
    }
}
