package com.pocketmind.jarvis.models

import android.content.Context
import android.os.StatFs
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.work.workDataOf
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Installs the complete recommended GGUF catalog sequentially.
 * Files become visible to the app only after their SHA-256 has been verified.
 */
class RecommendedModelsInstallWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        val prefs = applicationContext.getSharedPreferences("pocketmind_models", Context.MODE_PRIVATE)
        val unaccepted = RecommendedModelCatalog.all.filter { model ->
            !prefs.getBoolean(licenseAcceptanceKey(model.id), false)
        }
        check(unaccepted.isEmpty()) {
            "Перед установкой нужно принять условия лицензий всех моделей."
        }

        val folder = File(applicationContext.filesDir, "models").apply { mkdirs() }
        val missingBytes = RecommendedModelCatalog.all.sumOf { model ->
            val installed = File(folder, model.fileName)
            if (installed.isFile && installed.length() == model.sizeBytes &&
                sha256(installed) == model.sha256) 0L else model.sizeBytes
        }
        val requiredBytes = missingBytes + SAFETY_MARGIN_BYTES
        val availableBytes = StatFs(folder.absolutePath).availableBytes
        check(availableBytes >= requiredBytes) {
            "Недостаточно места: нужно ещё примерно ${formatGb(requiredBytes)}, доступно ${formatGb(availableBytes)}."
        }

        var completedBytes = 0L
        for ((index, model) in RecommendedModelCatalog.all.withIndex()) {
            currentCoroutineContext().ensureActive()
            val destination = File(folder, model.fileName)
            if (destination.isFile && destination.length() == model.sizeBytes &&
                sha256(destination) == model.sha256) {
                completedBytes += model.sizeBytes
                setProgress(workDataOf(
                    "progress" to ((completedBytes * 100) / TOTAL_BYTES).toInt(),
                    "current_model" to model.title,
                    "completed_models" to (index + 1)
                ))
                continue
            }

            val staging = File(folder, model.fileName + ".verified-pending")
            staging.delete()
            DownloadSupport.download(this, model.url, staging, NOTIFICATION_ID + index, model.title)
            check(staging.length() == model.sizeBytes) {
                "Размер файла ${model.fileName} не совпадает с каталогом; файл отклонён."
            }
            check(sha256(staging) == model.sha256) {
                "SHA-256 не совпал для ${model.fileName}; файл отклонён."
            }
            if (destination.exists()) check(destination.delete()) {
                "Не удалось заменить старую версию ${model.fileName}."
            }
            check(staging.renameTo(destination)) {
                "Не удалось сохранить проверенную модель ${model.fileName}."
            }
            completedBytes += model.sizeBytes
            setProgress(workDataOf(
                "progress" to ((completedBytes * 100) / TOTAL_BYTES).toInt(),
                "current_model" to model.title,
                "completed_models" to (index + 1)
            ))
        }

        prefs.edit()
            .putString("model_selection_mode", "auto")
            .remove("selected_model_path")
            .putBoolean("recommended_bundle_installed", true)
            .apply()
        Result.success(workDataOf("progress" to 100, "installed_models" to RecommendedModelCatalog.all.size))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(workDataOf("message" to (error.message ?: "Не удалось установить комплект моделей.")))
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

    private fun formatGb(bytes: Long): String =
        String.format(java.util.Locale.ROOT, "%.2f ГБ", bytes.toDouble() / (1024.0 * 1024.0 * 1024.0))

    private fun licenseAcceptanceKey(modelId: String) = "bundle_license_accepted_$modelId"

    companion object {
        const val UNIQUE_WORK = "pocketmind-recommended-model-bundle"
        private const val NOTIFICATION_ID = 4200
        private const val SAFETY_MARGIN_BYTES = 256L * 1024L * 1024L
        private val TOTAL_BYTES = RecommendedModelCatalog.all.sumOf { it.sizeBytes }.coerceAtLeast(1L)
    }
}
