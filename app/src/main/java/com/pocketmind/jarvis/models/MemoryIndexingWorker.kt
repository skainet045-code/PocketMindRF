package com.pocketmind.jarvis.models

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.pocketmind.jarvis.llm.LocalModelDispatcher
import com.pocketmind.jarvis.memory.MemoryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Explicit, user-started migration of older local memories to E5 vectors.
 * Existing records are updated in place; this worker never creates new memories.
 */
class MemoryIndexingWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        withContext(Dispatchers.Default) {
            val store = MemoryStore(applicationContext)
            val dispatcher = LocalModelDispatcher(applicationContext)
            val initial = store.memoryIndexStats()
            val pending = store.unembeddedMemories(MAX_RECORDS)
            if (pending.isEmpty()) {
                setProgress(workDataOf("progress" to 100, "indexed" to 0, "total" to 0))
                return@withContext Result.success(
                    workDataOf("indexed" to 0, "total" to 0, "message" to "All memories already indexed")
                )
            }

            var indexed = 0
            setProgress(workDataOf(
                "progress" to 0,
                "indexed" to 0,
                "total" to pending.size,
                "remaining" to initial.pending
            ))

            for ((index, record) in pending.withIndex()) {
                if (isStopped) return@withContext Result.failure(
                    workDataOf("indexed" to indexed, "total" to pending.size, "message" to "Stopped")
                )

                val vector = dispatcher.embedText(record.value, "passage: ")
                    ?: return@withContext Result.failure(
                        workDataOf(
                            "indexed" to indexed,
                            "total" to pending.size,
                            "message" to "Verified E5 model is unavailable"
                        )
                    )

                if (store.updateMemoryEmbedding(record.key, record.value, record.timestamp, vector)) {
                    indexed++
                }
                setProgress(workDataOf(
                    "progress" to (((index + 1) * 100) / pending.size),
                    "indexed" to indexed,
                    "total" to pending.size,
                    "remaining" to store.memoryIndexStats().pending
                ))
            }

            Result.success(
                workDataOf(
                    "indexed" to indexed,
                    "total" to pending.size,
                    "remaining" to store.memoryIndexStats().pending
                )
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(workDataOf("message" to (error.message ?: "Memory indexing failed")))
    }

    companion object {
        const val UNIQUE_WORK = "pocketmind-memory-indexing"
        const val MAX_RECORDS = 200
    }
}
