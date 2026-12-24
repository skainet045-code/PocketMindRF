package com.pocketmind.jarvis.agent

/**
 * Typed boundary between the language model/planner and Android capabilities.
 * Never deserialize arbitrary model output directly into Android intents or shell commands.
 */
enum class RiskLevel {
    LOW,
    ELEVATED,
    HIGH
}

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: Map<String, String> = emptyMap()
)

data class ToolDefinition(
    val name: String,
    val description: String,
    val risk: RiskLevel,
    val requiresConfirmation: Boolean,
    val allowedArguments: Set<String>
)

data class AgentReply(
    val accepted: Boolean,
    val message: String,
    val confirmationRequired: Boolean = false,
    val toolCallId: String? = null,
    val data: Map<String, String> = emptyMap()
)
