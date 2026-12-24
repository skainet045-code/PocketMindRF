package com.pocketmind.jarvis.models

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.io.File

class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val folder = File(applicationContext.getExternalFilesDir(null) ?: applicationContext.filesDir, "models")
        val model = File(folder, MODEL_FILE)
        DownloadSupport.download(this, MODEL_URL, model, 4101, "Qwen2.5 3B Instruct Q4_K_M")
        applicationContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
            .edit().putString("selected_model_path", model.absolutePath).apply()
        Result.success()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    companion object {
        const val UNIQUE_WORK = "pocketmind-qwen-3b-download"
        const val MODEL_FILE = "qwen2.5-3b-instruct-q4_k_m.gguf"
        const val MODEL_URL = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf?download=true"
    }
}
