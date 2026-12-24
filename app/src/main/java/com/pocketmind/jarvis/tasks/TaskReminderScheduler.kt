package com.pocketmind.jarvis.tasks

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object TaskReminderScheduler {
    fun schedule(context: Context, id: Long, title: String, dueAtMillis: Long?) {
        if (dueAtMillis == null) return
        val delay = dueAtMillis - System.currentTimeMillis()
        if (delay <= 0L) return
        val data = Data.Builder()
            .putLong(TaskReminderWorker.KEY_TASK_ID, id)
            .putString(TaskReminderWorker.KEY_TITLE, title)
            .build()
        val request = OneTimeWorkRequestBuilder<TaskReminderWorker>()
            .setInputData(data)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("task-reminder-$id", ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context, id: Long) {
        WorkManager.getInstance(context).cancelUniqueWork("task-reminder-$id")
    }
}
