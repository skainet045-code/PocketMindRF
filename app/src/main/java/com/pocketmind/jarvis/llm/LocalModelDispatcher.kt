package com.pocketmind.jarvis.llm

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class ModelTask { GENERAL, TRANSLATION, CODING, MEMORY, VISION }

data class ModelDispatch(
    val task: ModelTask,
    val modelFile: File?,
    val prompt: String,
    val note: String,
    val supported: Boolean
)

/**
 * Offline specialist router. Specialist GGUFs are optional files in filesDir/models;
 * exactly one model is resident because the JNI bridge owns a single native context.
 */
class LocalModelDispatcher(context: Context) {
    private val appContext = context.applicationContext
    private val switchLock = Mutex()

    fun prepare(userText: String, basePrompt: String): ModelDispatch {
        val task = ModelTaskRouter.classify(userText)
        if (task == ModelTask.VISION) {
            return ModelDispatch(
                task, null, basePrompt,
                "Vision пока недоступен: текущий JNI-мост принимает текст, а не изображение. Нужен отдельный мультимодальный адаптер.",
                false
            )
        }

        val folder = File(appContext.filesDir, "models")
        val installed = folder.listFiles()?.filter { it.isFile && it.extension.equals("gguf", true) }.orEmpty()
        val preferred = when (task) {
            ModelTask.CODING -> installed.firstOrNull { it.name.containsAny("coder", "code", "starcoder", "deepseek") }
            ModelTask.TRANSLATION -> installed.firstOrNull { it.name.containsAny("translate", "translation", "nllb", "madlad") }
            else -> null
        }
        val selected = appContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
            .getString("selected_model_path", null)?.let(::File)?.takeIf { it.isFile }
        val model = preferred ?: selected ?: installed.firstOrNull()
        val note = when {
            preferred != null -> "Выбран специализированный локальный файл: ${preferred.name}."
            model == null -> "Локальная GGUF-модель не найдена. Откройте экран «Модели» и импортируйте файл."
            task == ModelTask.CODING || task == ModelTask.TRANSLATION ->
                "Специализированная GGUF не установлена; задача будет обработана основной моделью ${model.name} с профильной инструкцией."
            else -> "Используется локальная модель ${model.name}."
        }
        return ModelDispatch(task, model, specialize(basePrompt, task), note, model != null)
    }

    fun generate(dispatch: ModelDispatch, maxTokens: Int = 256): Flow<String> = flow {
        require(dispatch.supported) { dispatch.note }
        val file = requireNotNull(dispatch.modelFile)
        switchLock.withLock {
            if (!LlamaBridge.isLoaded() || loadedPath != file.absolutePath) {
                if (LlamaBridge.isLoaded()) LlamaBridge.close()
                LlamaBridge.loadModel(file, contextSize = 4096, threads = 4)
                loadedPath = file.absolutePath
            }
            emitAll(LlamaBridge.generate(dispatch.prompt, maxTokens))
        }
    }

    private fun specialize(prompt: String, task: ModelTask): String {
        val instruction = when (task) {
            ModelTask.TRANSLATION -> "ПРОФИЛЬ ПЕРЕВОДА: переведи запрошенный текст, сохрани смысл, тон, имена и форматирование. Не добавляй комментарии, если их не просили."
            ModelTask.CODING -> "ПРОФИЛЬ РАЗРАБОТЧИКА: предложи корректное решение, учитывай контекст проекта, указывай файлы и тесты. Не утверждай, что код запускался, если это не подтверждено."
            ModelTask.MEMORY -> "ПРОФИЛЬ ПАМЯТИ: используй только явно переданные записи локальной памяти. Если данных нет, прямо скажи об этом и не выдумывай воспоминания."
            else -> "ПРОФИЛЬ ОБЩЕГО ПОМОЩНИКА: отвечай точно и отделяй факты от предположений."
        }
        return "$instruction\n\n$prompt"
    }

    private fun String.containsAny(vararg needles: String) = needles.any { lowercase().contains(it) }

    companion object {
        @Volatile private var loadedPath: String? = null

        fun clearLoadedPath() { loadedPath = null }
    }
}

object ModelTaskRouter {
    fun classify(text: String): ModelTask {
        val value = text.lowercase()
        return when {
            listOf("на фото", "на картинке", "что изображено", "посмотри изображение", "распознай картинку").any { value.contains(it) } -> ModelTask.VISION
            listOf("переведи", "перевод", "translate", "translation").any { value.contains(it) } -> ModelTask.TRANSLATION
            listOf("напиши код", "программ", "код на ", "исправь код", "debug", "рефактор").any { value.contains(it) } -> ModelTask.CODING
            listOf("вспомни", "что ты помнишь", "моя память", "из памяти").any { value.contains(it) } -> ModelTask.MEMORY
            else -> ModelTask.GENERAL
        }
    }
}
