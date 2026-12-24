package com.pocketmind.jarvis.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.withContext
import android.os.SystemClock
import java.util.Locale
import java.io.File

fun interface TokenCallback { fun onToken(bytes: ByteArray) }

sealed interface GenerationEvent {
    data class Token(val text: String) : GenerationEvent
    data class Status(val message: String) : GenerationEvent
}

/** JNI-backed llama.cpp bridge; loading and inference never run on the UI thread. */
object LlamaBridge {
    @Volatile private var loaded = false
    @Volatile private var embeddingMode = false
    @Volatile private var nativeLoadError: String? = null
    @Volatile private var nativeLibraryLoaded = false

    init {
        try {
            System.loadLibrary("pocketmind_llama")
            nativeLibraryLoaded = true
        } catch (error: UnsatisfiedLinkError) {
            nativeLoadError = error.message ?: "UnsatisfiedLinkError"
        } catch (error: SecurityException) {
            nativeLoadError = error.message ?: "SecurityException"
        }
    }

    private fun requireNativeLibrary() {
        check(nativeLibraryLoaded) {
            "Не удалось загрузить libpocketmind_llama.so: ${nativeLoadError ?: "библиотека недоступна для ABI устройства"}"
        }
    }

    private external fun nativeLoadModel(path: String, contextSize: Int, threads: Int, batchThreads: Int, batchTokens: Int, ubatchTokens: Int, embeddingMode: Boolean): String?
    private external fun nativeEmbed(text: String): FloatArray?
    private external fun nativeGenerate(prompt: String, maxTokens: Int, generationId: Long, callback: TokenCallback): String?
    private external fun nativeBeginGeneration(): Long
    private external fun nativeCancel(generationId: Long)
    private external fun nativeClose()\n    private external fun nativeChatTemplate(): ByteArray?

    suspend fun loadModel(file: File, contextSize: Int = 1024, threads: Int = 4, embeddingMode: Boolean = false, batchThreads: Int = threads, batchTokens: Int = 256, ubatchTokens: Int = 256) {
        requireNativeLibrary()
        require(file.isFile && file.extension.equals("gguf", true)) { "Выберите существующий файл GGUF." }
        withContext(Dispatchers.IO) {
            loaded = false
            val error = nativeLoadModel(file.absolutePath, contextSize.coerceIn(512, 8192), threads.coerceIn(1, 8), batchThreads.coerceIn(1, 8), batchTokens.coerceIn(64, 1024), ubatchTokens.coerceIn(64, 512), embeddingMode)
            check(error == null) { error ?: "Не удалось загрузить модель." }
            loaded = true
            this@LlamaBridge.embeddingMode = embeddingMode
        }
    }

    fun generate(prompt: String, maxTokens: Int = 256): Flow<GenerationEvent> = callbackFlow {
        requireNativeLibrary()
        check(loaded && !embeddingMode) { "Сначала загрузите языковую GGUF-модель." }
        require(prompt.isNotBlank()) { "Запрос пуст." }
        // Reset cancellation before the worker starts, so an immediate Stop cannot be lost.
        val generationId = nativeBeginGeneration()
        trySend(GenerationEvent.Status("Обработка запроса... (0 ток/с)"))
        val worker = Thread({
            val startedAt = SystemClock.elapsedRealtime()
            var lastRateAt = startedAt
            var tokensSinceRate = 0
            val error = runCatching {
                nativeGenerate(prompt, maxTokens.coerceIn(1, 512), generationId, TokenCallback { bytes ->
                    trySend(GenerationEvent.Token(String(bytes, Charsets.UTF_8)))
                    tokensSinceRate++
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastRateAt >= 1000L) {
                        val elapsed = (now - lastRateAt).coerceAtLeast(1L) / 1000.0
                        val rate = tokensSinceRate / elapsed
                        trySend(GenerationEvent.Status(String.format(Locale.US, "%.1f ток/с", rate)))
                        tokensSinceRate = 0
                        lastRateAt = now
                    }
                })
            }.getOrElse { it.message ?: "Ошибка генерации." }
            if (error != null) close(IllegalStateException(error))
            else close()
        }, "PocketMindInference").apply {
            isDaemon = true
            start()
        }
        awaitClose {
            // JNI runs synchronously on its own thread; cancellation must cross the JNI boundary.
            nativeCancel(generationId)
            worker.interrupt()
        }
    }.buffer(Channel.UNLIMITED)

    suspend fun embed(text: String): FloatArray = withContext(Dispatchers.IO) {
        requireNativeLibrary()
        check(loaded && embeddingMode) { "Сначала загрузите embedding GGUF-модель." }
        require(text.isNotBlank()) { "Текст для векторизации пуст." }
        require(text.length <= 4000) { "Текст для векторизации слишком длинный." }
        requireNotNull(nativeEmbed(text)) { "Локальная модель не смогла построить embedding." }
    }

    suspend fun chatTemplateMetadata(): String? = withContext(Dispatchers.IO) {\n        if (!loaded || embeddingMode) null else nativeChatTemplate()?.toString(Charsets.UTF_8)\n    }\n\n    /** True only when System.loadLibrary completed successfully for this process. */
    fun isNativeLibraryAvailable() = nativeLibraryLoaded
    fun nativeLibraryLoadError(): String? = nativeLoadError
    fun isLoaded() = loaded
    fun isEmbeddingModelLoaded() = loaded && embeddingMode
    suspend fun close() = withContext(Dispatchers.IO) {
        if (loaded) nativeClose()
        loaded = false
        embeddingMode = false
    }
}
