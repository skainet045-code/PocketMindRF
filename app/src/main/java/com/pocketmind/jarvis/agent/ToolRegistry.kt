package com.pocketmind.jarvis.agent

/**
 * Static allowlist. Adding a tool here does not implement it: the executor must
 * separately implement the same capability and enforce Android permissions.
 */
class ToolRegistry {
    private val definitions = listOf(
        ToolDefinition(
            name = "battery_status",
            description = "Read current battery percentage",
            risk = RiskLevel.LOW,
            requiresConfirmation = false,
            allowedArguments = emptySet()
        ),
        ToolDefinition(
            name = "torch_on",
            description = "Turn the device flashlight on",
            risk = RiskLevel.ELEVATED,
            requiresConfirmation = false,
            allowedArguments = emptySet()
        ),
        ToolDefinition(
            name = "torch_off",
            description = "Turn the device flashlight off",
            risk = RiskLevel.LOW,
            requiresConfirmation = false,
            allowedArguments = emptySet()
        ),
        ToolDefinition(
            name = "launch_app",
            description = "Launch an installed app by package name",
            risk = RiskLevel.ELEVATED,
            requiresConfirmation = false,
            allowedArguments = setOf("package")
        ),
        ToolDefinition(
            name = "volume_up",
            description = "Increase media volume",
            risk = RiskLevel.LOW,
            requiresConfirmation = false,
            allowedArguments = emptySet()
        ),
        ToolDefinition(
            name = "volume_down",
            description = "Decrease media volume",
            risk = RiskLevel.LOW,
            requiresConfirmation = false,
            allowedArguments = emptySet()
        ),
        ToolDefinition(
            name = "volume_mute",
            description = "Mute media volume",
            risk = RiskLevel.ELEVATED,
            requiresConfirmation = true,
            allowedArguments = emptySet()
        )
    )

    fun find(name: String): ToolDefinition? = definitions.firstOrNull { it.name == name }

    fun all(): List<ToolDefinition> = definitions.toList()

    fun validate(call: ToolCall): String? {
        if (call.id.isBlank() || call.id.length > 80) return "Invalid tool-call id."
        val definition = find(call.name) ?: return "Tool is not allowlisted."
        if (call.arguments.keys.any { it !in definition.allowedArguments }) {
            return "Unexpected argument supplied."
        }
        if (call.arguments.values.any { it.length > 256 }) {
            return "Argument is too long."
        }
        if (call.name == "launch_app") {
            val packageName = call.arguments["package"].orEmpty()
            if (!PACKAGE_NAME.matches(packageName)) return "Invalid package name."
        }
        return null
    }

    private companion object {
        val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    }
}
