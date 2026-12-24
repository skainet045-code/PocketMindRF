package com.pocketmind.jarvis.voice

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

object LocalNotificationCache {
    private const val PREFS = "pocketmind_notifications"
    private const val KEY_LATEST = "latest"

    fun append(context: Context, entry: String) {
        val clean = entry.replace(Regex("\\s+"), " ").trim().take(500)
        if (clean.isBlank()) return
        synchronized(this) {
            val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val previous = preferences.getString(KEY_LATEST, "").orEmpty()
                .split('\n').filter { it.isNotBlank() }
            val latest = (listOf(clean) + previous).distinct().take(MAX_ITEMS)
            preferences.edit().putString(KEY_LATEST, latest.joinToString("\n")).apply()
        }
    }

    fun latest(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LATEST, "").orEmpty()
            .split('\n').filter { it.isNotBlank() }
            .take(MAX_ITEMS)

    private const val MAX_ITEMS = 30
}

/** Stores only short notification text locally; no notification content is uploaded. */
class JarvisNotificationListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        LocalNotificationCache.append(this, "${sbn.packageName}: ${title.take(120)} — ${text.take(320)}")
    }
}
