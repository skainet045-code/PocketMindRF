package com.pocketmind.jarvis.llm

enum class ChatTemplateFamily { GEMMA, CHATML, LLAMA_DEFAULT, UNKNOWN }
enum class TemplateDetectionSource { GGUF_METADATA, FILENAME_FALLBACK, UNKNOWN }

data class ChatTemplateInfo(
    val family: ChatTemplateFamily,
    val source: TemplateDetectionSource,
    val template: String?
)

/**
 * Resolves only the template families that PocketMind explicitly supports.
 * Metadata is authoritative: a filename hint is used only when metadata is absent.
 */
object ChatTemplateResolver {
    fun resolve(modelName: String, metadataTemplate: String?): ChatTemplateInfo {
        if (!metadataTemplate.isNullOrBlank()) {
            val normalized = metadataTemplate.lowercase()
            val family = when {
                normalized.contains("<start_of_turn>") && normalized.contains("<end_of_turn>") ->
                    ChatTemplateFamily.GEMMA
                normalized.contains("<|im_start|>") && normalized.contains("<|im_end|>") ->
                    ChatTemplateFamily.CHATML
                else -> ChatTemplateFamily.UNKNOWN
            }
            return ChatTemplateInfo(
                family = family,
                source = if (family == ChatTemplateFamily.UNKNOWN) TemplateDetectionSource.UNKNOWN
                    else TemplateDetectionSource.GGUF_METADATA,
                template = metadataTemplate.takeIf { family != ChatTemplateFamily.UNKNOWN }
            )
        }

        val name = modelName.lowercase()
        val fallback = when {
            listOf("gemma-2", "gemma2", "gemma-3", "gemma3").any { name.contains(it) } ->
                ChatTemplateFamily.GEMMA
            listOf("qwen2.5", "qwen-2.5", "qwen2_5").any { name.contains(it) } ->
                ChatTemplateFamily.CHATML
            else -> ChatTemplateFamily.UNKNOWN
        }
        return ChatTemplateInfo(
            family = fallback,
            source = if (fallback == ChatTemplateFamily.UNKNOWN) TemplateDetectionSource.UNKNOWN
                else TemplateDetectionSource.FILENAME_FALLBACK,
            template = null
        )
    }

    fun ensureChatMl(prompt: String): String {
        val marker = "<|im_start|>"
        val systemPrefix = "<|im_start|>system\\n"
        val defaultSystem = "Ты — Джарвис, полезный ИИ-помощник. Отвечай кратко и по-русски."
        val firstMessage = prompt.indexOf(marker)
        if (firstMessage < 0) {
            return systemPrefix + defaultSystem + "<|im_end|>\\n" +
                "<|im_start|>user\\n$prompt<|im_end|>\\n<|im_start|>assistant\\n"
        }
        val preamble = prompt.substring(0, firstMessage).trim()
        val transcript = prompt.substring(firstMessage)
        if (transcript.startsWith(systemPrefix)) {
            val systemEnd = transcript.indexOf("<|im_end|>", systemPrefix.length)
            if (systemEnd >= 0) {
                val existingSystem = transcript.substring(systemPrefix.length, systemEnd).trim()
                val systemParts = listOf(defaultSystem, preamble, existingSystem)
                    .filter { it.isNotBlank() }
                    .distinct()
                return systemPrefix + systemParts.joinToString("\\n\\n") +
                    transcript.substring(systemEnd)
            }
        }
        val systemText = preamble.ifBlank { defaultSystem }
        return systemPrefix + systemText + "<|im_end|>\\n" + transcript
    }

    /**
     * AgentPlanner currently emits a bounded ChatML transcript. Convert its
     * role-delimited messages to Gemma turns while keeping system instructions
     * as data prepended to the first user turn.
     */
    fun renderGemmaFromChatMl(chatMl: String): String {
        val normalizedChatMl = ensureChatMl(chatMl)
        val messages = Regex("<\\|im_start\\|>(system|user|assistant)\n(.*?)<\\|im_end\\|>", setOf(RegexOption.DOT_MATCHES_ALL))
            .findAll(normalizedChatMl)
            .map { it.groupValues[1] to it.groupValues[2].trimEnd() }
            .toList()
        require(messages.isNotEmpty()) { "ChatML prompt does not contain any supported messages." }
        val system = messages.firstOrNull { it.first == "system" }?.second.orEmpty()
        val turns = messages.filter { it.first != "system" }
        require(turns.isNotEmpty()) { "ChatML prompt does not contain a user turn." }
        return buildString {
            turns.forEachIndexed { index, (role, body) ->
                val gemmaRole = if (role == "assistant") "model" else "user"
                append("<start_of_turn>").append(gemmaRole).append("\n")
                if (role == "user" && index == 0 && system.isNotBlank()) {
                    append(system).append("\n\n")
                }
                append(body).append("<end_of_turn>\n")
            }
            append("<start_of_turn>model\n")
        }
    }
}
