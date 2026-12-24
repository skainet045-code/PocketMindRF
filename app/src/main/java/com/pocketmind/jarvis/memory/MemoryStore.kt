package com.pocketmind.jarvis.memory

import android.content.Context
import android.util.Base64
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject

data class ChatTurn(val role: String, val content: String, val timestamp: Long)
data class MemoryRecord(val key: String, val value: String, val timestamp: Long, val embedding: List<Float>? = null)
data class ExperienceRecord(val action: String, val result: String, val success: Boolean, val timestamp: Long)
data class MemoryIndexStats(val total: Int, val embedded: Int, val pending: Int)

class MemoryStore(context: Context) {
    private val preferences = context.getSharedPreferences("pocketmind_memory", Context.MODE_PRIVATE)

    @Synchronized fun append(role: String, content: String) {
        if (role !in setOf("user", "assistant")) return
        val turns = readArray(KEY_TURNS)
        turns.put(JSONObject().apply {
            put("role", role)
            put("content", content.take(12000))
            put("timestamp", System.currentTimeMillis())
        })
        trim(turns, MAX_TURNS)
        writeArray(KEY_TURNS, turns)
    }

    @Synchronized fun recent(limit: Int = 12): List<ChatTurn> {
        val source = readArray(KEY_TURNS)
        val start = (source.length() - limit.coerceIn(1, MAX_TURNS)).coerceAtLeast(0)
        return (start until source.length()).mapNotNull { index ->
            runCatching {
                val item = source.getJSONObject(index)
                ChatTurn(item.optString("role"), item.optString("content"), item.optLong("timestamp"))
            }.getOrNull()
        }
    }

    @Synchronized fun remember(key: String, value: String) {
        saveMemory(key, value, null)
    }

    @Synchronized fun rememberWithEmbedding(key: String, value: String, embedding: FloatArray) {
        if (embedding.size != EMBEDDING_DIMENSIONS || embedding.any { !it.isFinite() }) {
            saveMemory(key, value, null)
            return
        }
        saveMemory(key, value, embedding)
    }

    private fun saveMemory(key: String, value: String, embedding: FloatArray?) {
        if (key.isBlank() || value.isBlank()) return
        val items = readArray(KEY_MEMORIES)
        items.put(JSONObject().apply {
            put("key", key.take(160))
            put("value", value.take(4000))
            put("timestamp", System.currentTimeMillis())
            if (embedding != null) {
                val bytes = ByteBuffer.allocate(embedding.size * Float.SIZE_BYTES)
                    .order(ByteOrder.LITTLE_ENDIAN)
                embedding.forEach { bytes.putFloat(it) }
                put("embedding_b64", Base64.encodeToString(bytes.array(), Base64.NO_WRAP))
            }
        })
        trim(items, MAX_MEMORIES)
        writeArray(KEY_MEMORIES, items)
    }

    @Synchronized fun hasSemanticMemories(): Boolean = readMemories().any { it.embedding != null }

    /** Returns older records without vectors, in their original storage order. */
    @Synchronized fun unembeddedMemories(limit: Int = MAX_MEMORIES): List<MemoryRecord> =
        readMemories().asSequence()
            .filter { it.embedding == null }
            .take(limit.coerceIn(1, MAX_MEMORIES))
            .toList()

    @Synchronized fun memoryIndexStats(): MemoryIndexStats {
        val records = readMemories()
        val embedded = records.count { it.embedding != null }
        return MemoryIndexStats(records.size, embedded, records.size - embedded)
    }

    /**
     * Updates existing matching records in place. The key/value/timestamp triple is the
     * stable identity; no new memory entry is ever appended by this migration operation.
     */
    @Synchronized fun updateMemoryEmbedding(
        key: String,
        value: String,
        timestamp: Long,
        embedding: FloatArray
    ): Boolean {
        if (key.isBlank() || value.isBlank() ||
            embedding.size != EMBEDDING_DIMENSIONS || embedding.any { !it.isFinite() }) return false

        val items = readArray(KEY_MEMORIES)
        val bytes = ByteBuffer.allocate(embedding.size * Float.SIZE_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
        embedding.forEach { bytes.putFloat(it) }
        val encoded = Base64.encodeToString(bytes.array(), Base64.NO_WRAP)
        var updated = false
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            if (item.optString("key") != key ||
                item.optString("value") != value ||
                item.optLong("timestamp") != timestamp) continue
            if (item.optString("embedding_b64").isNotBlank() ||
                item.optJSONArray("embedding")?.length() == EMBEDDING_DIMENSIONS) continue
            item.put("embedding_b64", encoded)
            item.remove("embedding")
            updated = true
        }
        if (updated) writeArray(KEY_MEMORIES, items)
        return updated
    }

    @Synchronized fun recall(query: String, limit: Int = 8): List<MemoryRecord> =
        LocalMemoryRanker.rank(query, readMemories(), limit.coerceIn(1, 20))

    @Synchronized fun recallSemantic(query: String, queryEmbedding: FloatArray, limit: Int = 8): List<MemoryRecord> {
        if (queryEmbedding.size != EMBEDDING_DIMENSIONS || queryEmbedding.any { !it.isFinite() }) {
            return recall(query, limit)
        }
        val records = readMemories()
        val semantic = MemoryEmbeddingRanker.rank(queryEmbedding, records, limit)
        val lexical = LocalMemoryRanker.rank(query, records.filter { it.embedding == null }, limit)
        return (semantic + lexical).distinctBy { it.key to it.value }.take(limit.coerceIn(1, 20))
    }

    private fun readMemories(): List<MemoryRecord> {
        val items = readArray(KEY_MEMORIES)
        return (0 until items.length()).mapNotNull { index ->
            runCatching {
                val item = items.getJSONObject(index)
                val encodedVector = item.optString("embedding_b64", "")
                val vector = if (encodedVector.isNotBlank()) {
                    val bytes = Base64.decode(encodedVector, Base64.NO_WRAP)
                    if (bytes.size != EMBEDDING_DIMENSIONS * Float.SIZE_BYTES) null
                    else {
                        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                        List(EMBEDDING_DIMENSIONS) { buffer.float }
                    }
                } else item.optJSONArray("embedding")?.let { array ->
                    if (array.length() != EMBEDDING_DIMENSIONS) null
                    else (0 until array.length()).map { array.optDouble(it).toFloat() }
                }
                MemoryRecord(item.optString("key"), item.optString("value"), item.optLong("timestamp"), vector)
            }.getOrNull()
        }
    }


    @Synchronized fun learnFromResult(action: String, result: String, success: Boolean) {
        val items = readArray(KEY_EXPERIENCES)
        items.put(JSONObject().apply {
            put("action", action.take(160))
            put("result", result.take(2000))
            put("success", success)
            put("timestamp", System.currentTimeMillis())
        })
        trim(items, MAX_EXPERIENCES)
        writeArray(KEY_EXPERIENCES, items)
    }

    @Synchronized fun recentExperiences(limit: Int = 200): List<ExperienceRecord> {
        val items = readArray(KEY_EXPERIENCES)
        val start = (items.length() - limit.coerceIn(1, MAX_EXPERIENCES)).coerceAtLeast(0)
        return (start until items.length()).mapNotNull { index ->
            runCatching {
                val item = items.getJSONObject(index)
                ExperienceRecord(
                    item.optString("action"),
                    item.optString("result"),
                    item.optBoolean("success"),
                    item.optLong("timestamp")
                )
            }.getOrNull()
        }
    }

    @Synchronized fun createGoal(description: String) {
        if (description.isBlank()) return
        val items = readArray(KEY_GOALS)
        items.put(JSONObject().apply {
            put("description", description.take(1000))
            put("created_at", System.currentTimeMillis())
            put("completed", false)
        })
        trim(items, MAX_GOALS)
        writeArray(KEY_GOALS, items)
    }

    @Synchronized fun introspect(): String {
        val turns = readArray(KEY_TURNS).length()
        val memories = readArray(KEY_MEMORIES).length()
        val experiences = readArray(KEY_EXPERIENCES)
        val successes = (0 until experiences.length()).count { experiences.optJSONObject(it)?.optBoolean("success") == true }
        val goals = readArray(KEY_GOALS).length()
        return "Локальное состояние: $turns сообщений, $memories записей памяти, " +
            "$successes успешных из ${experiences.length()} опытов, $goals целей."
    }

    @Synchronized fun clear() {
        preferences.edit().remove(KEY_TURNS).remove(KEY_MEMORIES)
            .remove(KEY_EXPERIENCES).remove(KEY_GOALS).apply()
    }

    private fun readArray(key: String) = runCatching {
        JSONArray(preferences.getString(key, "[]"))
    }.getOrDefault(JSONArray())

    private fun writeArray(key: String, array: JSONArray) {
        preferences.edit().putString(key, array.toString()).apply()
    }

    private fun trim(array: JSONArray, max: Int) {
        while (array.length() > max) array.remove(0)
    }

    private companion object {
        const val KEY_TURNS = "turns_json"
        const val KEY_MEMORIES = "memories_json"
        const val KEY_EXPERIENCES = "experiences_json"
        const val KEY_GOALS = "goals_json"
        const val EMBEDDING_DIMENSIONS = 384
        const val MAX_TURNS = 40
        const val MAX_MEMORIES = 200
        const val MAX_EXPERIENCES = 500
        const val MAX_GOALS = 100
    }
}
