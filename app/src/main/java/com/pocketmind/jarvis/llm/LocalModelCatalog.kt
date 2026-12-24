package com.pocketmind.jarvis.llm

import java.io.File

enum class ModelFamily { GENERAL, CODING, TRANSLATION }

data class LocalModelChoice(
    val file: File?,
    val family: ModelFamily,
    val isSpecialist: Boolean,
    val explanation: String
)

/**
 * Resolves optional local GGUF files without downloading weights or assuming their license.
 * One native llama.cpp context is used by the app, so callers load only the returned file.
 */
object LocalModelCatalog {
    fun installed(files: List<File>): List<File> = files
        .filter { it.isFile && it.extension.equals("gguf", ignoreCase = true) }
        .filterNot { it.name.equals(LocalModelDispatcher.EMBEDDING_MODEL_FILE, ignoreCase = true) }
        .distinctBy { it.absoluteFile.normalize().path }
        .sortedBy { it.name.lowercase() }

    /** Finds user-downloaded GGUF files in the app's private storage locations. */
    fun installedIn(vararg directories: File): List<File> =
        installed(directories.flatMap { directory -> directory.listFiles()?.toList().orEmpty() })

    fun resolve(task: ModelTask, files: List<File>, selectedPath: String?): LocalModelChoice {
        val available = installed(files)
        if (task == ModelTask.VISION) {
            return LocalModelChoice(null, ModelFamily.GENERAL, false,
                "Vision требует отдельного мультимодального адаптера; текстовая GGUF не считается анализатором изображений.")
        }

        val family = when (task) {
            ModelTask.CODING -> ModelFamily.CODING
            ModelTask.TRANSLATION -> ModelFamily.TRANSLATION
            else -> ModelFamily.GENERAL
        }
        val specialist = when (family) {
            ModelFamily.CODING -> available.firstOrNull { matches(it, CODING_HINTS) }
            ModelFamily.TRANSLATION -> available.firstOrNull { matches(it, TRANSLATION_HINTS) }
            ModelFamily.GENERAL -> null
        }
        if (specialist != null) {
            return LocalModelChoice(specialist, family, true,
                "Выбрана локальная специализированная модель по имени файла: ${specialist.name}.")
        }

        val selected = selectedPath?.let(::File)?.takeIf { candidate ->
            candidate.isFile && candidate.extension.equals("gguf", true) &&
                available.any { it.absoluteFile.normalize() == candidate.absoluteFile.normalize() }
        }
        val fallback = selected ?: available.firstOrNull()
        val explanation = when {
            fallback == null -> "Локальная GGUF-модель не найдена. Импортируйте модель на экране «Модели»."
            family == ModelFamily.GENERAL -> "Используется локальная модель ${fallback.name}."
            else -> "Специалист не установлен; используется основная модель ${fallback.name} с профильной инструкцией."
        }
        return LocalModelChoice(fallback, family, false, explanation)
    }

    private fun matches(file: File, hints: List<String>) =
        hints.any { file.name.lowercase().contains(it) }

    private val CODING_HINTS = listOf("coder", "code", "starcoder", "deepseek")
    private val TRANSLATION_HINTS = listOf("translate", "translation", "nllb", "madlad")
}
