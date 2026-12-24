package com.pocketmind.jarvis.models

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.workDataOf
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

internal object DownloadSupport {
    private const val CHANNEL_ID = "pocketmind_model_downloads"
    private val client = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS).followRedirects(true).build()

    suspend fun download(worker: CoroutineWorker, url: String, destination: File, id: Int, title: String) {
        createChannel(worker.applicationContext)
        val notification = NotificationCompat.Builder(worker.applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title).setContentText("Подготовка загрузки")
            .setOngoing(true).setOnlyAlertOnce(true).build()
        val foreground = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(id, notification)
        worker.setForeground(foreground)

        val workerContext = currentCoroutineContext()
        destination.parentFile?.mkdirs()
        val temporary = File(destination.parentFile, destination.name + ".part")
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity").build()
        val call = client.newCall(request)
        workerContext.job.invokeOnCompletion { cause -> if (cause != null) call.cancel() }
        call.execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} while downloading model.")
            val body = response.body ?: error("Empty download response.")
            val total = body.contentLength()
            var received = 0L
            val startedAt = System.nanoTime()
            body.byteStream().use { input ->
                FileOutputStream(temporary).buffered().use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    while (true) {
                        workerContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        val elapsedSeconds = ((System.nanoTime() - startedAt) / 1_000_000_000.0).coerceAtLeast(0.001)
                        val bytesPerSecond = (received / elapsedSeconds).toLong()
                        worker.setProgress(workDataOf(
                            "progress" to if (total > 0) (received * 100 / total).toInt() else 0,
                            "speed" to "${bytesPerSecond / (1024 * 1024)} MB/s"
                        ))
                    }
                    output.flush()
                }
            }
            if (total > 0 && received != total) error("Download ended before all bytes arrived.")
        }
        if (destination.exists()) destination.delete()
        check(temporary.renameTo(destination)) { "Could not finalize downloaded file." }
        worker.setProgress(workDataOf("progress" to 100))
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Загрузка моделей", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }
}
