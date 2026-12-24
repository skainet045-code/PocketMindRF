package com.pocketmind.jarvis.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.withContext
import java.io.File

fun interface TokenCallback { fun onToken(token: String) }

/** JNI-backed llama.cpp bridge; loading and inference never run on the UI thread. */
object LlamaBridge {
    @Volatile private var loaded = false
    @Volatile private var embeddingMode = false
    init { System.loadLibrary("pocketmind_llama") }

    private external fun nativeLoadModel(path: String, contextSize: Int, threads: Int, embeddingMode: Boolean): String?
    private external fun nativeEmbed(text: String): FloatArray?
    private external fun nativeGenerate(prompt: String, maxTokens: Int, callback: TokenCallback): String?
    private external fun nativeBeginGeneration()
    private external fun nativeCancel()
    private external fun nativeClose()

    suspend fun loadModel(file: File, contextSize: Int = 4096, threads: Int = 4, embeddingMode: Boolean = false) {
        require(file.isFile && file.extension.equals("gguf", true)) { "Выберите существующий файл GGUF." }
        withContext(Dispatchers.IO) {
            loaded = false
            val error = nativeLoadModel(file.absolutePath, contextSize.coerceIn(512, 4096), threads.coerceIn(1, 4), embeddingMode)
            check(error == null) { error ?: "Не удалось загрузить модель." }
            loaded = true
            this@LlamaBridge.embeddingMode = embeddingMode
        }
    }

    fun generate(prompt: String, maxTokens: Int = 256): Flow<String> = callbackFlow {
        check(loaded && !embeddingMode) { "Сначала загрузите языковую GGUF-модель." }
        require(prompt.isNotBlank()) { "Запрос пуст." }
        // Reset cancellation before the worker starts, so an immediate Stop cannot be lost.
        nativeBeginGeneration()
        val worker = Thread({
            val error = runCatching {
                nativeGenerate(prompt, maxTokens.coerceIn(1, 512), TokenCallback { trySend(it) })
            }.getOrElse { it.message ?: "Ошибка генерации." }
            if (error != null) close(IllegalStateException(error))
            else close()
        }, "PocketMindInference").apply {
            isDaemon = true
            start()
        }
        awaitClose {
            // JNI runs synchronously on its own thread; cancellation must cross the JNI boundary.
            nativeCancel()
            worker.interrupt()
        }
    }.buffer(Channel.UNLIMITED)

    suspend fun embed(text: String): FloatArray = withContext(Dispatchers.IO) {
        check(loaded && embeddingMode) { "Сначала загрузите embedding GGUF-модель." }
        require(text.isNotBlank()) { "Текст для векторизации пуст." }
        require(text.length <= 4000) { "Текст для векторизации слишком длинный." }
        requireNotNull(nativeEmbed(text)) { "Локальная модель не смогла построить embedding." }
    }

    /** True only after the JNI shared library's static load completed successfully. */
    fun isNativeLibraryAvailable() = true
    fun isLoaded() = loaded
    fun isEmbeddingModelLoaded() = loaded && embeddingMode
    suspend fun close() = withContext(Dispatchers.IO) {
        if (loaded) nativeClose()
        loaded = false
        embeddingMode = false
    }
}
