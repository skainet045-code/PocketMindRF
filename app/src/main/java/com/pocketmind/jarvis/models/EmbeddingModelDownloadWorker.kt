package com.pocketmind.jarvis.models

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

class EmbeddingModelDownloadWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val folder = File(applicationContext.filesDir, "models")
        val model = File(folder, MODEL_FILE)
        DownloadSupport.download(this, MODEL_URL, model, 4103, "Multilingual E5 small · memory embeddings")
        check(sha256(model) == EXPECTED_SHA256) {
            model.delete()
            applicationContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
                .edit().remove("embedding_model_sha256").apply()
            "Embedding model SHA-256 mismatch; the downloaded file was rejected."
        }
        applicationContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
            .edit().putString("embedding_model_sha256", EXPECTED_SHA256).apply()
        Result.success()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        val candidate = File(applicationContext.filesDir, "models/$MODEL_FILE")
        if (candidate.isFile && runCatching { sha256(candidate) }.getOrNull() != EXPECTED_SHA256) {
            candidate.delete()
            applicationContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
                .edit().remove("embedding_model_sha256").apply()
        }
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
        const val UNIQUE_WORK = "pocketmind-e5-small-download"
        const val MODEL_FILE = "multilingual-e5-small-q8_0.gguf"
        const val MODEL_URL = "https://huggingface.co/chris-cr/multilingual-e5-gguf/resolve/19c01d958e835bc2acb2f71a3670c2a568337a5d/multilingual-e5-small-q8_0.gguf?download=true"
        const val EXPECTED_SHA256 = "0c8121ff78e59b264eff9e4744898d1f870e10387acbacc68a2ba0124a220635"
    }
}
