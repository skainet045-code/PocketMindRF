package com.pocketmind.jarvis.llm

import java.io.File
import kotlinx.coroutines.flow.Flow

@Deprecated("Use LlamaBridge")
object LocalLlmEngine {
    suspend fun loadModel(modelFile: File, contextSize: Int = 1024, threads: Int = 4) =
        LlamaBridge.loadModel(modelFile, contextSize, threads)
    fun generate(prompt: String, maxTokens: Int = 256): Flow<GenerationEvent> = LlamaBridge.generate(prompt, maxTokens)
    suspend fun close() = LlamaBridge.close()
    fun isLoaded() = LlamaBridge.isLoaded()
}
