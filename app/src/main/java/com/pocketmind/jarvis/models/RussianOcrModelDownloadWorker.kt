package com.pocketmind.jarvis.models

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.CancellationException
import java.io.File

class RussianOcrModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val folder = File(applicationContext.filesDir, "tesseract/tessdata").apply { mkdirs() }
        val model = File(folder, MODEL_FILE)
        DownloadSupport.download(this, MODEL_URL, model, 4103, "Tesseract Russian OCR model")
        check(model.isFile && model.length() in MIN_BYTES..MAX_BYTES) {
            "Downloaded Russian OCR data has an unexpected size."
        }
        val tesseract = TessBaseAPI()
        try {
            check(tesseract.init(File(applicationContext.filesDir, "tesseract").absolutePath, "rus")) {
                "Tesseract could not initialize rus.traineddata."
            }
        } finally {
            tesseract.recycle()
        }
        Result.success()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    companion object {
        const val UNIQUE_WORK = "pocketmind-russian-ocr-download"
        const val MODEL_FILE = "rus.traineddata"
        const val MODEL_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/923915d4ced2a7235221788285785a29c4a42d4a/rus.traineddata"
        const val MIN_BYTES = 1_000_000L
        const val MAX_BYTES = 10_000_000L
    }
}
