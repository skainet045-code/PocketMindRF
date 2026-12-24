package com.pocketmind.jarvis.llm

import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

@Deprecated("Use LocalModelDispatcher")
object LocalLlmEngine {
    @Volatile private var loadedModelName: String = ""

    suspend fun loadModel(
        modelFile: File,
        contextSize: Int = 1024,
        threads: Int = 4,
        embeddingMode: Boolean = false,
        batchThreads: Int = threads,
        batchTokens: Int = 256,
        ubatchTokens: Int = 256
    ) {
        LlamaBridge.loadModel(modelFile, contextSize, threads, embeddingMode, batchThreads, batchTokens, ubatchTokens)
        loadedModelName = if (embeddingMode) "" else modelFile.name
    }

    fun generate(prompt: String, maxTokens: Int = 256): Flow<GenerationEvent> = flow {
        val metadata = LlamaBridge.chatTemplateMetadata()
        val template = ChatTemplateResolver.resolve(loadedModelName, metadata)
        val chatMlPrompt = ChatTemplateResolver.ensureChatMl(prompt)
        val formattedPrompt = when (template.family) {
            ChatTemplateFamily.GEMMA -> ChatTemplateResolver.renderGemmaFromChatMl(chatMlPrompt)
            ChatTemplateFamily.CHATML -> chatMlPrompt
            ChatTemplateFamily.LLAMA_DEFAULT, ChatTemplateFamily.UNKNOWN -> prompt
        }
        emitAll(LlamaBridge.generate(formattedPrompt, maxTokens))
    }

    suspend fun close() {
        loadedModelName = ""
        LlamaBridge.close()
    }

    fun isLoaded() = LlamaBridge.isLoaded()
}
