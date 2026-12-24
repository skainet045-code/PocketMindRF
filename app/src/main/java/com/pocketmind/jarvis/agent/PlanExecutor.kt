package com.pocketmind.jarvis.agent

/** Sequential executor for a reviewed plan; Android access stays behind AgentCore. */
data class ExecutedPlanStep(val step: PlannedToolStep, val reply: AgentReply)
data class PlanExecutionResult(
    val completed: Boolean,
    val stoppedReason: String? = null,
    val results: List<ExecutedPlanStep> = emptyList()
)

class PlanExecutor(private val planner: TaskPlanner) {
    fun execute(
        plan: AgentTaskPlan,
        userReviewed: Boolean,
        confirmedStepIds: Set<String>,
        executeCall: (ToolCall, Boolean) -> AgentReply
    ): PlanExecutionResult {
        if (!userReviewed) return PlanExecutionResult(false, "План не подтверждён пользователем.")
        val freshPlan = planner.createPlan(plan.goal, plan.steps.map { it.call }).plan
            ?: return PlanExecutionResult(false, "План больше не проходит проверку.")
        if (freshPlan != plan) {
            return PlanExecutionResult(false, "План изменился после проверки. Создайте его заново.")
        }
        val results = mutableListOf<ExecutedPlanStep>()
        for (step in freshPlan.steps) {
            if (step.requiresConfirmation && step.call.id !in confirmedStepIds) {
                return PlanExecutionResult(false, "Шаг ${step.index + 1} требует отдельного подтверждения.", results)
            }
            val reply = executeCall(step.call, step.requiresConfirmation)
            results += ExecutedPlanStep(step, reply)
            if (!reply.accepted) {
                return PlanExecutionResult(false, "Остановка на шаге ${step.index + 1}: ${reply.message}", results)
            }
        }
        return PlanExecutionResult(true, results = results)
    }
}
