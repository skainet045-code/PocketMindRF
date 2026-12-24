package com.pocketmind.jarvis.memory

/**
 * Ranks stored E5 vectors by cosine similarity.
 * E5 vectors are L2-normalized at inference time, so cosine is a dot product.
 */
object MemoryEmbeddingRanker {
    fun rank(query: FloatArray, memories: List<MemoryRecord>, limit: Int): List<MemoryRecord> {
        if (query.isEmpty() || query.any { !it.isFinite() } || limit <= 0) return emptyList()
        return memories.mapNotNull { memory ->
            val vector = memory.embedding ?: return@mapNotNull null
            if (vector.size != query.size || vector.any { !it.isFinite() }) return@mapNotNull null
            var similarity = 0.0
            for (index in query.indices) similarity += query[index].toDouble() * vector[index]
            memory to similarity
        }.sortedWith(compareByDescending<Pair<MemoryRecord, Double>> { it.second }
            .thenByDescending { it.first.timestamp })
            .take(limit)
            .map { it.first }
    }
}
