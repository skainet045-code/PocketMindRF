package com.pocketmind.jarvis.agent

import com.pocketmind.jarvis.AndroidToolExecutor

/**
 * Deterministic safety gate around Android tools.
 * A model may propose ToolCall values, but cannot invoke Android APIs directly.
 */
class AgentCore(
    private val registry: ToolRegistry,
    private val executor: AndroidToolExecutor
) {
    fun inspect(call: ToolCall): AgentReply {
        val validationError = registry.validate(call)
        if (validationError != null) return AgentReply(false, validationError)

        val definition = registry.find(call.name)
            ?: return AgentReply(false, "Tool is not allowlisted.")

        return if (definition.requiresConfirmation) {
            AgentReply(
                accepted = true,
                message = "Подтвердите действие: ${definition.description}.",
                confirmationRequired = true,
                toolCallId = call.id
            )
        } else {
            AgentReply(
                accepted = true,
                message = "Команда проверена и готова к выполнению.",
                toolCallId = call.id
            )
        }
    }

    /**
     * Call only from an explicit user interaction. The UI must pass the same
     * ToolCall instance/value that was inspected and presented for confirmation.
     */
    fun executeFromUserAction(call: ToolCall, userConfirmed: Boolean = false): AgentReply {
        val validationError = registry.validate(call)
        if (validationError != null) return AgentReply(false, validationError)

        val definition = registry.find(call.name)
            ?: return AgentReply(false, "Tool is not allowlisted.")

        if (definition.requiresConfirmation && !userConfirmed) {
            return AgentReply(
                accepted = false,
                message = "Действие не выполнено: требуется подтверждение.",
                confirmationRequired = true,
                toolCallId = call.id
            )
        }

        val result = executor.execute(
            command = call.name,
            args = call.arguments,
            confirmed = userConfirmed
        )
        return AgentReply(
            accepted = result.success,
            message = result.message,
            toolCallId = call.id,
            data = result.data
        )
    }
}
