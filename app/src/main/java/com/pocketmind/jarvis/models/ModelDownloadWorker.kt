package com.pocketmind.jarvis.models

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.io.FileInputStream
import java.security.MessageDigest
import java.io.File

class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val folder = File(applicationContext.getExternalFilesDir(null) ?: applicationContext.filesDir, "models")
        val model = File(folder, MODEL_FILE)
        DownloadSupport.download(this, MODEL_URL, model, 4101, "Qwen2.5 3B Instruct Q4_K_M")
        check(sha256(model) == EXPECTED_SHA256) { "Qwen GGUF checksum mismatch; the downloaded file was rejected." }
        applicationContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
            .edit().putString("selected_model_path", model.absolutePath).apply()
        Result.success()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val UNIQUE_WORK = "pocketmind-qwen-3b-download"
        const val MODEL_FILE = "qwen2.5-3b-instruct-q4_k_m.gguf"
        const val MODEL_URL = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/7dabda4d13d513e3e842b20f0d435c732f172cbe/qwen2.5-3b-instruct-q4_k_m.gguf?download=true"
        const val EXPECTED_SHA256 = "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d"
    }
}
