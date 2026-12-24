package com.pocketmind.jarvis.vision

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class LocalVisionResult(
    val labels: List<String>,
    val recognizedText: String
) {
    fun asPromptContext(): String = buildString {
        appendLine("РЕЗУЛЬТАТ ЛОКАЛЬНОГО АНАЛИЗА ИЗОБРАЖЕНИЯ (метки объектов и OCR, не полное понимание сцены):")
        if (labels.isNotEmpty()) appendLine("Возможные объекты/категории: " + labels.joinToString(", "))
        if (recognizedText.isNotBlank()) appendLine("Распознанный текст (латиница и/или кириллица):\n" + recognizedText)
        if (labels.isEmpty() && recognizedText.isBlank()) appendLine("Модели не обнаружили уверенных меток или читаемого текста.")
        append("Не выдумывай детали, которых нет в этих результатах.")
    }
}

/**
 * On-device image labeling, Latin OCR from ML Kit and optional Russian OCR
 * from Tesseract. Image bytes are processed locally and never uploaded.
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
            val latinText = await { callback -> recognizer.process(image)
                .addOnSuccessListener { result -> callback(Result.success(result)) }
                .addOnFailureListener { error -> callback(Result.failure(error)) }
            }.text.take(6000)
            val russianText = withContext(Dispatchers.IO) { recognizeRussian(uri) }.take(6000)
            val text = listOf(latinText, russianText)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("\n")
                .take(8000)
            return LocalVisionResult(labels, text)
        } finally {
            labeler.close()
            recognizer.close()
        }
    }

    private fun recognizeRussian(uri: Uri): String {
        val dataFile = File(appContext.filesDir, "tesseract/tessdata/rus.traineddata")
        if (!dataFile.isFile || dataFile.length() < 1_000_000L) return ""
        val bitmap = appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: return ""
        val tess = TessBaseAPI()
        return try {
            if (!tess.init(File(appContext.filesDir, "tesseract").absolutePath, "rus")) return ""
            tess.setImage(bitmap)
            tess.getUTF8Text().orEmpty()
        } finally {
            tess.recycle()
            bitmap.recycle()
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
