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
 * Offline specialist router. Optional GGUFs live in filesDir/models.
 * The JNI bridge owns one native context, so model switches are serialized and
 * the previous model is closed before another is loaded.
 */
class LocalModelDispatcher(context: Context) {
    private val appContext = context.applicationContext
    // The JNI bridge owns one process-wide native context. Every dispatcher
    // instance must therefore share the same lock, not just its own instance.
    private val switchLock: Mutex
        get() = nativeContextLock

    fun prepare(userText: String, basePrompt: String, visionContext: String? = null): ModelDispatch {
        val classifiedTask = ModelTaskRouter.classify(userText)
        val hasVisionContext = !visionContext.isNullOrBlank()
        val task = if (hasVisionContext && classifiedTask == ModelTask.GENERAL) ModelTask.VISION else classifiedTask
        val folder = File(appContext.filesDir, "models")
        val files = LocalModelCatalog.installed(folder.listFiles()?.toList().orEmpty())
        val selectedPath = appContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
            .getString("selected_model_path", null)
        val modelTask = if (task == ModelTask.VISION) ModelTask.GENERAL else task
        val choice = LocalModelCatalog.resolve(modelTask, files, selectedPath)
        val supported = choice.file != null
        val prompt = specialize(basePrompt, if (task == ModelTask.VISION) ModelTask.GENERAL else task) +
            if (hasVisionContext) "\n\n" + visionContext +
                "\n\nОтветь на вопрос пользователя, опираясь только на эти результаты локального анализа." else ""
        val note = if (hasVisionContext) {
            "Изображение обработано локально: метки объектов и ML Kit OCR латиницы; при установленной rus.traineddata также выполняется Tesseract OCR кириллицы; " + choice.explanation
        } else choice.explanation
        return ModelDispatch(
            task = task,
            modelFile = choice.file,
            prompt = prompt,
            note = note,
            supported = supported
        )
    }

    /** Loads the selected user-facing GGUF into the single native context. */
    suspend fun activateModel(file: File) = switchLock.withLock {
        require(file.isFile && file.extension.equals("gguf", true)) {
            "Выберите существующий файл GGUF."
        }
        check(LlamaBridge.isNativeLibraryAvailable()) {
            LlamaBridge.nativeLibraryLoadError() ?: "Нативная библиотека llama.cpp недоступна."
        }
        if (!LlamaBridge.isLoaded() || LlamaBridge.isEmbeddingModelLoaded() ||
            loadedPath != file.absolutePath) {
            if (LlamaBridge.isLoaded()) LlamaBridge.close()
            loadedPath = null
            LocalLlmEngine.loadModel(file, contextSize = 1024, threads = 4)
            loadedPath = file.absolutePath
        }
    }

    suspend fun embedText(text: String, prefix: String): FloatArray? = switchLock.withLock {
        val file = File(appContext.filesDir, "models/" + EMBEDDING_MODEL_FILE)
        val verifiedHash = appContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
            .getString("embedding_model_sha256", null)
        if (!file.isFile || file.length() < MIN_EMBEDDING_MODEL_BYTES ||
            verifiedHash != EMBEDDING_MODEL_SHA256) return@withLock null
        if (!LlamaBridge.isEmbeddingModelLoaded() || loadedPath != file.absolutePath) {
            if (LlamaBridge.isLoaded()) LlamaBridge.close()
            loadedPath = null
            LocalLlmEngine.loadModel(file, contextSize = 512, threads = 2, embeddingMode = true)
            loadedPath = file.absolutePath
        }
        val vector = LlamaBridge.embed(prefix + text.take(3500))
        check(vector.size == EMBEDDING_DIMENSIONS && vector.all { it.isFinite() }) {
            "E5 returned an invalid vector; expected $EMBEDDING_DIMENSIONS finite values."
        }
        vector
    }

    fun generate(dispatch: ModelDispatch, maxTokens: Int = 256): Flow<GenerationEvent> = flow {
        require(dispatch.supported) { dispatch.note }
        val file = requireNotNull(dispatch.modelFile)
        switchLock.withLock {
            require(file.isFile && file.extension.equals("gguf", true)) {
                "Локальная модель исчезла или имеет неверный формат. Откройте «Модели» и проверьте файлы."
            }
            if (!LlamaBridge.isLoaded() || loadedPath != file.absolutePath) {
                if (LlamaBridge.isLoaded()) LlamaBridge.close()
                loadedPath = null
                LocalLlmEngine.loadModel(file, contextSize = 1024, threads = 4)
                loadedPath = file.absolutePath
            }
            emitAll(LocalLlmEngine.generate(dispatch.prompt, maxTokens))
        }
    }

    private fun specialize(prompt: String, task: ModelTask): String {
        val instruction = when (task) {
            ModelTask.TRANSLATION -> "ПРОФИЛЬ ПЕРЕВОДА: переведи запрошенный текст, сохрани смысл, тон, имена и форматирование. Не добавляй комментарии, если их не просили."
            ModelTask.CODING -> "ПРОФИЛЬ РАЗРАБОТЧИКА: предложи корректное решение, учитывай контекст проекта, указывай файлы и тесты. Не утверждай, что код запускался, если это не подтверждено."
            ModelTask.MEMORY -> "ПРОФИЛЬ ПАМЯТИ: используй только явно переданные записи локальной памяти. Если данных нет, прямо скажи об этом и не выдумывай воспоминания."
            ModelTask.VISION -> "ПРОФИЛЬ ЗРЕНИЯ: не утверждай, что изображение проанализировано без мультимодального входа."
            else -> "ПРОФИЛЬ ОБЩЕГО ПОМОЩНИКА: отвечай точно и отделяй факты от предположений."
        }
        return "$instruction\n\n$prompt"
    }

    companion object {
        private val nativeContextLock = Mutex()
        @Volatile private var loadedPath: String? = null

        const val EMBEDDING_MODEL_FILE = "multilingual-e5-small-q8_0.gguf"
        const val MIN_EMBEDDING_MODEL_BYTES = 100L * 1024L * 1024L
        const val EMBEDDING_MODEL_SHA256 = "0c8121ff78e59b264eff9e4744898d1f870e10387acbacc68a2ba0124a220635"
        const val EMBEDDING_DIMENSIONS = 384
        fun clearLoadedPath() { loadedPath = null }
    }
}

object ModelTaskRouter {
    fun classify(text: String): ModelTask {
        val value = text.trim().lowercase()
        return when {
            listOf("переведи", "перевод", "translate", "translation", "на английский", "на русский")
                .any { value.contains(it) } -> ModelTask.TRANSLATION
            listOf("на фото", "на картинке", "что изображено", "посмотри изображение", "распознай картинку", "что на изображении")
                .any { value.contains(it) } -> ModelTask.VISION
            listOf("напиши код", "программ", "код на ", "исправь код", "debug", "рефактор", "функцию на kotlin")
                .any { value.contains(it) } -> ModelTask.CODING
            listOf("вспомни", "что ты помнишь", "моя память", "из памяти", "что я говорил")
                .any { value.contains(it) } -> ModelTask.MEMORY
            else -> ModelTask.GENERAL
        }
    }
}
