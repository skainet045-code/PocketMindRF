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
            requiresConfirmation = true,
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
            allowedArguments = setOf("package", "app_name")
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
            name = "dial_number",
            description = "Open the dialer with the requested phone number; the user places the call",
            risk = RiskLevel.ELEVATED,
            requiresConfirmation = false,
            allowedArguments = setOf("number")
        ),
        ToolDefinition(
            name = "set_alarm",
            description = "Open the clock app with the requested alarm time",
            risk = RiskLevel.LOW,
            requiresConfirmation = false,
            allowedArguments = setOf("hour", "minute")
        ),
        ToolDefinition(
            name = "navigate",
            description = "Open a map route for the requested destination",
            risk = RiskLevel.LOW,
            requiresConfirmation = false,
            allowedArguments = setOf("destination")
        ),
        ToolDefinition(
            name = "read_notifications",
            description = "Read recent notifications from this device",
            risk = RiskLevel.HIGH,
            requiresConfirmation = true,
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
            val appName = call.arguments["app_name"].orEmpty()
            if (packageName.isNotBlank() && !PACKAGE_NAME.matches(packageName)) return "Invalid package name."
            if (packageName.isBlank() && appName.length !in 2..60) return "Invalid application name."
        }
        if (call.name == "dial_number") {
            val number = call.arguments["number"].orEmpty()
            if (!PHONE_NUMBER.matches(number) || number.count { it.isDigit() } !in 5..15) return "Invalid phone number."
        }
        if (call.name == "set_alarm") {
            val hour = call.arguments["hour"]?.toIntOrNull() ?: return "Invalid alarm hour."
            val minute = call.arguments["minute"]?.toIntOrNull() ?: return "Invalid alarm minute."
            if (hour !in 0..23 || minute !in 0..59) return "Invalid alarm time."
        }
        if (call.name == "navigate" && call.arguments["destination"].orEmpty().isBlank()) {
            return "Navigation destination is required."
        }
        return null
    }

    private companion object {
        val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        val PHONE_NUMBER = Regex("^\\+?[0-9]{5,15}$")
    }
}
