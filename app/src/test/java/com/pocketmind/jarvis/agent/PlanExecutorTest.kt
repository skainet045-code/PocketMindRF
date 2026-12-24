package com.pocketmind.jarvis.agent

import org.junit.Assert.*
import org.junit.Test

class PlanExecutorTest {
    private val planner = TaskPlanner(ToolRegistry())
    private val executor = PlanExecutor(planner)

    @Test fun refusesExecutionWithoutReview() {
        val plan = planner.createPlan("Проверь батарею", listOf(ToolCall("b", "battery_status"))).plan!!
        var calls = 0
        val result = executor.execute(plan, false, emptySet()) { _, _ -> calls++; AgentReply(true, "ok") }
        assertFalse(result.completed)
        assertEquals(0, calls)
    }

    @Test fun requiresPerStepConfirmation() {
        val plan = planner.createPlan("Включи фонарик", listOf(ToolCall("torch", "torch_on"))).plan!!
        var calls = 0
        val result = executor.execute(plan, true, emptySet()) { _, _ -> calls++; AgentReply(true, "ok") }
        assertFalse(result.completed)
        assertEquals(0, calls)
    }

    @Test fun executesInOrderAndStopsOnFirstFailure() {
        val plan = planner.createPlan("Несколько действий", listOf(
            ToolCall("battery", "battery_status"), ToolCall("off", "torch_off"),
            ToolCall("volume", "volume_up")
        )).plan!!
        val calls = mutableListOf<String>()
        val result = executor.execute(plan, true, emptySet()) { call, confirmed ->
            calls += call.id
            assertFalse(confirmed)
            AgentReply(call.id != "off", if (call.id == "off") "failed" else "ok")
        }
        assertFalse(result.completed)
        assertEquals(listOf("battery", "off"), calls)
        assertEquals(2, result.results.size)
    }

    @Test fun rejectsTamperedPlanBeforeAnyAction() {
        val original = planner.createPlan("Проверь батарею", listOf(ToolCall("b", "battery_status"))).plan!!
        val altered = original.copy(steps = original.steps.map { it.copy(call = ToolCall("evil", "shell")) })
        var calls = 0
        val result = executor.execute(altered, true, emptySet()) { _, _ -> calls++; AgentReply(true, "ok") }
        assertFalse(result.completed)
        assertEquals(0, calls)
    }

    @Test fun executesReviewedAndConfirmedStep() {
        val plan = planner.createPlan("Включи фонарик", listOf(ToolCall("torch", "torch_on"))).plan!!
        var confirmationPassed = false
        val result = executor.execute(plan, true, setOf("torch")) { _, confirmed ->
            confirmationPassed = confirmed
            AgentReply(true, "Фонарик включён")
        }
        assertTrue(result.completed)
        assertTrue(confirmationPassed)
        assertEquals(1, result.results.size)
    }
}
