package com.pocketmind.jarvis.agent

import org.junit.Assert.*
import org.junit.Test

class TaskPlannerTest {
    private val planner = TaskPlanner(ToolRegistry())

    @Test fun acceptsOnlyAllowlistedStepsAndMarksReviewRequired() {
        val result = planner.createPlan(
            "Включи фонарик и проверь батарею",
            listOf(ToolCall("step-1", "torch_on"), ToolCall("step-2", "battery_status"))
        )
        assertTrue(result.accepted)
        assertEquals(2, result.plan?.steps?.size)
        assertTrue(result.plan?.requiresUserReview == true)
        assertFalse(result.plan?.steps?.any { it.requiresConfirmation } == true)
    }

    @Test fun flagsStepsThatRequireExplicitConfirmation() {
        val result = planner.createPlan("Выключи звук", listOf(ToolCall("mute", "volume_mute")))
        assertTrue(result.accepted)
        assertTrue(result.plan!!.steps.single().requiresConfirmation)
    }

    @Test fun rejectsWholePlanWhenAnyStepIsNotAllowlisted() {
        val result = planner.createPlan(
            "Сделай несколько действий",
            listOf(ToolCall("safe", "battery_status"), ToolCall("bad", "shell"))
        )
        assertFalse(result.accepted)
        assertNull(result.plan)
    }

    @Test fun rejectsDuplicateIdsAndOversizedPlans() {
        assertFalse(planner.createPlan(
            "Цель",
            listOf(ToolCall("same", "torch_on"), ToolCall("same", "torch_off"))
        ).accepted)
        val tooMany = (1..7).map { ToolCall("id-$it", "battery_status") }
        assertFalse(planner.createPlan("Цель", tooMany).accepted)
    }

    @Test fun rejectsBlankAndOversizedGoals() {
        assertFalse(planner.createPlan("  ", listOf(ToolCall("one", "torch_on"))).accepted)
        assertFalse(planner.createPlan("x".repeat(501), listOf(ToolCall("one", "torch_on"))).accepted)
    }
}
