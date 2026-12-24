package com.pocketmind.jarvis.voice

import android.annotation.SuppressLint
import android.content.Context
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File

class VoskSpeechController(context: Context) {
    private val appContext = context.applicationContext
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speechService: SpeechService? = null
    val isListening: Boolean get() = speechService != null

    /** True only when the expected offline model directory is present on disk. */
    val isModelAvailable: Boolean
        get() {
            val modelDir = File(appContext.filesDir, "vosk-ru")
            return File(modelDir, "conf").isDirectory || File(modelDir, "am").isDirectory
        }

    /** Loads and closes the installed model once to validate the extracted archive. */
    fun validateInstalledModel() {
        check(isModelAvailable) { "Русская модель Vosk не найдена в filesDir/vosk-ru." }
        val validationModel = Model(File(appContext.filesDir, "vosk-ru").absolutePath)
        validationModel.close()
    }

    @SuppressLint("MissingPermission")
    fun start(onText: (String, Boolean) -> Unit, onError: (String) -> Unit) {
        stop()
        val modelDir = File(appContext.filesDir, "vosk-ru")
        check(isModelAvailable) {
            "Сначала скачайте русскую модель Vosk на экране моделей."
        }
        val loadedModel = Model(modelDir.absolutePath)
        val loadedRecognizer = Recognizer(loadedModel, 16000.0f)
        val service = SpeechService(loadedRecognizer, 16000.0f)
        try {
            service.startListening(object : RecognitionListener {
            override fun onPartialResult(hypothesis: String) { parseText(hypothesis)?.let { onText(it, true) } }
            override fun onResult(hypothesis: String) { parseText(hypothesis)?.let { onText(it, false) } }
            override fun onFinalResult(hypothesis: String) { parseText(hypothesis)?.let { onText(it, false) } }
            override fun onError(exception: Exception) { onError(exception.message ?: "Ошибка распознавания Vosk.") }
            override fun onTimeout() = Unit
            })
            model = loadedModel
            recognizer = loadedRecognizer
            speechService = service
        } catch (error: Exception) {
            service.shutdown()
            loadedRecognizer.close()
            loadedModel.close()
            throw error
        }
    }

    fun stop() {
        speechService?.stop()
        speechService?.shutdown()
        speechService = null
        recognizer?.close()
        recognizer = null
        model?.close()
        model = null
    }

    private fun parseText(json: String): String? =
        runCatching { JSONObject(json).optString("text").takeIf { it.isNotBlank() } }.getOrNull()
}
