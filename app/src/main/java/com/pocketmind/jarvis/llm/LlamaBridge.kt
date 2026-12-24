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
    init { System.loadLibrary("pocketmind_llama") }

    private external fun nativeLoadModel(path: String, contextSize: Int, threads: Int): String?
    private external fun nativeGenerate(prompt: String, maxTokens: Int, callback: TokenCallback): String?
    private external fun nativeBeginGeneration()
    private external fun nativeCancel()
    private external fun nativeClose()

    suspend fun loadModel(file: File, contextSize: Int = 4096, threads: Int = 4) {
        require(file.isFile && file.extension.equals("gguf", true)) { "Выберите существующий файл GGUF." }
        withContext(Dispatchers.IO) {
            loaded = false
            val error = nativeLoadModel(file.absolutePath, contextSize.coerceIn(512, 4096), threads.coerceIn(1, 4))
            check(error == null) { error ?: "Не удалось загрузить модель." }
            loaded = true
        }
    }

    fun generate(prompt: String, maxTokens: Int = 256): Flow<String> = callbackFlow {
        check(loaded) { "Сначала загрузите GGUF-модель." }
        require(prompt.isNotBlank()) { "Запрос пуст." }
        // Reset cancellation before the worker starts, so an immediate Stop cannot be lost.\n        nativeBeginGeneration()\n        val worker = Thread({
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

    fun isLoaded() = loaded
    suspend fun close() = withContext(Dispatchers.IO) {
        if (loaded) nativeClose()
        loaded = false
    }
}
