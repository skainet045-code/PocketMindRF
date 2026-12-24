package com.pocketmind.jarvis.agent

/**
 * Explicit, inspectable model of the assistant's operational state.
 *
 * This is not a claim of consciousness: it reports only facts supplied by the
 * app runtime and the static tool allowlist. Unknown runtime facts stay unknown.
 */
enum class Readiness { READY, UNAVAILABLE, UNKNOWN }

data class RuntimeReadiness(
    val localModel: Readiness = Readiness.UNKNOWN,
    val nativeInference: Readiness = Readiness.UNKNOWN,
    val speechRecognition: Readiness = Readiness.UNKNOWN,
    val speechListening: Boolean = false,
    val speechOutput: Readiness = Readiness.UNKNOWN,
    val cameraOcr: Readiness = Readiness.UNKNOWN,
    val localModelDetail: String? = null,
    val nativeInferenceDetail: String? = null,
    val speechRecognitionDetail: String? = null
)

data class CapabilityAssessment(
    val name: String,
    val readiness: Readiness,
    val detail: String
)

data class ToolAssessment(
    val callId: String,
    val toolName: String,
    val allowed: Boolean,
    val requiresConfirmation: Boolean,
    val explanation: String
)

data class ActionAssessment(
    val callId: String?,
    val completed: Boolean,
    val message: String
)

data class SelfAwarenessSnapshot(
    val capabilities: List<CapabilityAssessment>,
    val registeredTools: List<String>,
    val lastAction: ActionAssessment?
) {
    /** Human-readable status grounded only in the supplied runtime facts. */
    fun describe(): String = buildString {
        appendLine("Состояние PocketMind (по данным приложения):")
        capabilities.forEach {
            val status = when (it.readiness) {
                Readiness.READY -> "готово"
                Readiness.UNAVAILABLE -> "недоступно"
                Readiness.UNKNOWN -> "неизвестно"
            }
            appendLine("- ${it.name}: $status — ${it.detail}")
        }
        appendLine("Инструменты в списке разрешённых: ${registeredTools.joinToString().ifBlank { "нет" }}.")
        appendLine("Наличие инструмента в списке не гарантирует его фактическую работоспособность.")
        lastAction?.let {
            appendLine(if (it.completed) "Последнее действие: приложение сообщило об успехе." else "Последнее действие: успех не подтверждён.")
            appendLine(it.message)
        }
    }.trim()
}

class SelfAwareness(private val registry: ToolRegistry) {
    fun assess(
        runtime: RuntimeReadiness,
        lastAction: AgentReply? = null
    ): SelfAwarenessSnapshot = SelfAwarenessSnapshot(
        capabilities = listOf(
            CapabilityAssessment("Локальная языковая модель", runtime.localModel, runtime.localModelDetail ?: readinessDetail(runtime.localModel)),
            CapabilityAssessment("Нативный движок вывода", runtime.nativeInference, runtime.nativeInferenceDetail ?: readinessDetail(runtime.nativeInference)),
            CapabilityAssessment("Офлайн-распознавание речи", runtime.speechRecognition, runtime.speechRecognitionDetail ?: speechDetail(runtime)),
            CapabilityAssessment("Синтез речи", runtime.speechOutput, readinessDetail(runtime.speechOutput)),
            CapabilityAssessment("Распознавание через камеру", runtime.cameraOcr, readinessDetail(runtime.cameraOcr))
        ),
        registeredTools = registry.all().map { it.name },
        lastAction = lastAction?.let {
            ActionAssessment(
                callId = it.toolCallId,
                completed = it.accepted && !it.confirmationRequired,
                message = it.message
            )
        }
    )

    fun assessTool(call: ToolCall): ToolAssessment {
        val error = registry.validate(call)
        if (error != null) return ToolAssessment(
            callId = call.id,
            toolName = call.name,
            allowed = false,
            requiresConfirmation = false,
            explanation = error
        )
        val definition = registry.find(call.name)
            ?: return ToolAssessment(call.id, call.name, false, false, "Инструмент не разрешён.")
        return ToolAssessment(
            callId = call.id,
            toolName = call.name,
            allowed = true,
            requiresConfirmation = definition.requiresConfirmation,
            explanation = if (definition.requiresConfirmation) {
                "Инструмент разрешён, но перед выполнением требуется подтверждение."
            } else {
                "Инструмент разрешён реестром; фактический результат появится только после выполнения."
            }
        )
    }

    private fun speechDetail(runtime: RuntimeReadiness): String = when (runtime.speechRecognition) {
        Readiness.READY -> if (runtime.speechListening) "модель доступна; микрофон сейчас активен" else "модель доступна; ожидание запуска микрофона"
        Readiness.UNAVAILABLE -> readinessDetail(runtime.speechRecognition)
        Readiness.UNKNOWN -> readinessDetail(runtime.speechRecognition)
    }

    private fun readinessDetail(readiness: Readiness): String = when (readiness) {
        Readiness.READY -> "приложение подтвердило готовность"
        Readiness.UNAVAILABLE -> "приложение сообщило о недоступности"
        Readiness.UNKNOWN -> "нет подтверждённых данных; не буду делать предположений"
    }
}
