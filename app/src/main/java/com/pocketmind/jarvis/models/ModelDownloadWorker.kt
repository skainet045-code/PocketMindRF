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
        val modelId = inputData.getString(INPUT_MODEL_ID) ?: DEFAULT_MODEL_ID
        val spec = requireNotNull(RecommendedModelCatalog.find(modelId)) { "Unknown recommended model: $modelId" }
        if (spec.license.startsWith("Gemma")) {
            val accepted = applicationContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
                .getBoolean("gemma_terms_accepted_${spec.id}", false)
            check(accepted) { "Gemma Terms of Use must be accepted before downloading this model." }
        }
        val folder = File(applicationContext.filesDir, "models")
        val model = File(folder, spec.fileName)
        val staging = File(folder, spec.fileName + ".verified-pending")
        staging.delete()
        DownloadSupport.download(this, spec.url, staging, 4101, spec.title)
        check(sha256(staging) == spec.sha256) { "GGUF checksum mismatch; the downloaded file was rejected." }
        if (model.exists()) check(model.delete()) { "Could not replace the previous model file." }
        check(staging.renameTo(model)) { "Could not finalize the verified model file." }
        applicationContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
            .edit()
            .putString("selected_model_path", model.absolutePath)
            .putString("license_${spec.id}", spec.license)
            .apply()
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
        const val INPUT_MODEL_ID = "model_id"
        const val DEFAULT_MODEL_ID = "qwen25-3b-q4_k_m"

        const val UNIQUE_WORK = "pocketmind-qwen-3b-download"
        const val MODEL_FILE = "qwen2.5-3b-instruct-q4_k_m.gguf"
        const val MODEL_URL = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/7dabda4d13d513e3e842b20f0d435c732f172cbe/qwen2.5-3b-instruct-q4_k_m.gguf?download=true"
        const val EXPECTED_SHA256 = "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d"
    }
}
