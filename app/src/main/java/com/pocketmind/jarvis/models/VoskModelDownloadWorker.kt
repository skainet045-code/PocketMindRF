package com.pocketmind.jarvis.models

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class VoskModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val root = applicationContext.filesDir
        val archive = File(root, "vosk-model-small-ru-0.22.zip")
        DownloadSupport.download(this, MODEL_URL, archive, 4102, "Vosk Russian offline model")
        check(sha256(archive) == EXPECTED_SHA256) { "Vosk archive checksum mismatch." }
        unzipSafely(archive, root)
        archive.delete()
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

    private fun unzipSafely(zipFile: File, destination: File) {
        val root = destination.canonicalFile
        ZipInputStream(FileInputStream(zipFile).buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val output = File(root, entry.name).canonicalFile
                check(output.path.startsWith(root.path + File.separator)) { "Unsafe archive entry." }
                if (entry.isDirectory) output.mkdirs()
                else {
                    output.parentFile?.mkdirs()
                    output.outputStream().buffered().use { target -> zip.copyTo(target) }
                }
                zip.closeEntry()
            }
        }
    }

    companion object {
        const val UNIQUE_WORK = "pocketmind-vosk-ru-download"
        const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
        const val EXPECTED_SHA256 = "961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4"
    }
}
