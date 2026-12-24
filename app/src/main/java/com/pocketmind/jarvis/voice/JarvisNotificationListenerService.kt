package com.pocketmind.jarvis.voice

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.ArrayDeque

/** Ephemeral in-memory cache; notification content is never persisted or uploaded. */
object LocalNotificationCache {
    private val entries = ArrayDeque<String>()

    @Synchronized
    fun append(entry: String) {
        val clean = entry.replace(Regex("\\s+"), " ").trim().take(500)
        if (clean.isBlank()) return
        entries.remove(clean)
        entries.addFirst(clean)
        while (entries.size > MAX_ITEMS) entries.removeLast()
    }

    @Synchronized
    fun latest(): List<String> = entries.toList()

    private const val MAX_ITEMS = 30
}

/** Keeps only the most recent notification text in process memory for explicit reads. */
class JarvisNotificationListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        LocalNotificationCache.append("${sbn.packageName}: ${title.take(120)} — ${text.take(320)}")
    }
}
