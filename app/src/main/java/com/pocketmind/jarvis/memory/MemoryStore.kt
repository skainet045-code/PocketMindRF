package com.pocketmind.jarvis.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ChatTurn(val role: String, val content: String, val timestamp: Long)

class MemoryStore(context: Context) {
    private val preferences = context.getSharedPreferences("pocketmind_memory", Context.MODE_PRIVATE)

    @Synchronized fun append(role: String, content: String) {
        if (role !in setOf("user", "assistant")) return
        val turns = readJson()
        turns.put(JSONObject().apply {
            put("role", role)
            put("content", content.take(12000))
            put("timestamp", System.currentTimeMillis())
        })
        while (turns.length() > MAX_TURNS) turns.remove(0)
        preferences.edit().putString(KEY_TURNS, turns.toString()).apply()
    }

    @Synchronized fun recent(limit: Int = 12): List<ChatTurn> {
        val source = readJson()
        val start = (source.length() - limit.coerceIn(1, MAX_TURNS)).coerceAtLeast(0)
        return (start until source.length()).mapNotNull { index ->
            runCatching {
                val item = source.getJSONObject(index)
                ChatTurn(item.optString("role"), item.optString("content"), item.optLong("timestamp"))
            }.getOrNull()
        }
    }

    @Synchronized fun clear() { preferences.edit().remove(KEY_TURNS).apply() }
    private fun readJson() = runCatching {
        JSONArray(preferences.getString(KEY_TURNS, "[]"))
    }.getOrDefault(JSONArray())

    private companion object {
        const val KEY_TURNS = "turns_json"
        const val MAX_TURNS = 40
    }
}
