package com.pocketmind.jarvis.vision

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class LocalVisionResult(
    val labels: List<String>,
    val recognizedText: String
) {
    fun asPromptContext(): String = buildString {
        appendLine("РЕЗУЛЬТАТ ЛОКАЛЬНОГО АНАЛИЗА ИЗОБРАЖЕНИЯ (эвристические метки и OCR, не полное понимание сцены):")
        if (labels.isNotEmpty()) appendLine("Возможные объекты/категории: " + labels.joinToString(", "))
        if (recognizedText.isNotBlank()) appendLine("Распознанный печатный текст (латиница):\n" + recognizedText)
        if (labels.isEmpty() && recognizedText.isBlank()) appendLine("Модели не обнаружили уверенных меток или читаемого латинского текста.")
        append("Не выдумывай детали, которых нет в этих результатах.")
    }
}

/**
 * On-device image labeling and Latin-script OCR using bundled ML Kit models.
 * Image bytes are processed locally; no image or prompt is uploaded.
 */
class LocalVisionAnalyzer(context: Context) {
    private val appContext = context.applicationContext

    suspend fun analyze(uri: Uri): LocalVisionResult {
        val image = InputImage.fromFilePath(appContext, uri)
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val labels = await { callback -> labeler.process(image)
                .addOnSuccessListener { result -> callback(Result.success(result)) }
                .addOnFailureListener { error -> callback(Result.failure(error)) }
            }.mapNotNull { label ->
                if (label.confidence >= 0.45f) label.text else null
            }.distinct().take(12)
            val text = await { callback -> recognizer.process(image)
                .addOnSuccessListener { result -> callback(Result.success(result)) }
                .addOnFailureListener { error -> callback(Result.failure(error)) }
            }.text.take(6000)
            return LocalVisionResult(labels, text)
        } finally {
            labeler.close()
            recognizer.close()
        }
    }

    private suspend fun <T> await(register: ((Result<T>) -> Unit) -> Unit): T =
        suspendCancellableCoroutine { continuation ->
            register { result ->
                if (continuation.isActive) result.fold(
                    onSuccess = { continuation.resume(it) },
                    onFailure = { continuation.resumeWithException(it) }
                )
            }
        }
}
