package com.pocketmind.jarvis.llm

import java.io.File

/**
 * Minimal JNI bridge to the pinned llama.cpp build.
 *
 * Run loadModel() and generate() on a worker thread: native inference is synchronous
 * and can take substantial CPU time and memory. The model file remains in app-private
 * storage and is never bundled into the APK.
 */
internal object LlamaNative {
    init {
        System.loadLibrary("pocketmind_llama")
    }

    external fun nativeLoadModel(
        modelPath: String,
        contextSize: Int,
        threads: Int
    ): String?

    external fun nativeGenerate(prompt: String, maxTokens: Int): String

    external fun nativeClose()
}

object LocalLlmEngine {
    @Volatile
    private var loaded = false

    @Synchronized
    fun loadModel(
        modelFile: File,
        contextSize: Int = 2048,
        threads: Int = 3
    ) {
        require(modelFile.isFile) { "Файл GGUF не найден." }
        require(modelFile.extension.equals("gguf", ignoreCase = true)) {
            "Ожидается файл модели с расширением .gguf."
        }
        require(modelFile.canRead()) { "Нет доступа к файлу GGUF." }

        loaded = false
        val error = LlamaNative.nativeLoadModel(
            modelFile.absolutePath,
            contextSize.coerceIn(512, 4096),
            threads.coerceIn(2, 4)
        )
        check(error == null) { error ?: "Неизвестная ошибка загрузки модели." }
        loaded = true
    }

    @Synchronized
    fun generate(prompt: String, maxTokens: Int = 192): String {
        check(loaded) { "Сначала загрузите GGUF-модель." }
        require(prompt.isNotBlank()) { "Запрос не должен быть пустым." }
        return LlamaNative.nativeGenerate(prompt, maxTokens.coerceIn(1, 512))
    }

    @Synchronized
    fun close() {
        if (loaded) LlamaNative.nativeClose()
        loaded = false
    }

    fun isLoaded(): Boolean = loaded
}
