package com.pocketmind.jarvis.memory

import kotlin.math.sqrt

/**
 * Offline, deterministic lexical-vector retrieval.
 *
 * This is NOT a neural semantic embedding model: it combines hashed token and
 * character n-gram vectors with lightweight Russian suffix normalization.
 * It improves matching across inflected word forms without network access or
 * another resident model, but cannot reliably retrieve true synonyms.
 */
object LocalMemoryRanker {
    private const val DIMENSIONS = 384
    private const val MIN_SCORE = 0.08f

    fun rank(query: String, memories: List<MemoryRecord>, limit: Int): List<MemoryRecord> {
        if (memories.isEmpty() || limit <= 0) return emptyList()
        val queryTerms = terms(query)
        // A query made only of pronouns, conjunctions, or other stop words
        // carries no useful retrieval signal. Never return an arbitrary note.
        if (queryTerms.isEmpty()) return emptyList()
        val queryVector = vector(queryTerms)
        return memories.mapIndexed { index, memory ->
            val memoryTerms = terms("${memory.key} ${memory.value}")
            val querySet = queryTerms.toSet()
            val memorySet = memoryTerms.toSet()
            val exactOverlap = querySet.intersect(memorySet).size
            // Russian case endings can survive the lightweight stemmer. Count
            // a single unambiguous 4+ character prefix match as lexical evidence
            // so "Лондоне" still retrieves a note containing "Лондон".
            val prefixOverlap = querySet.count { queryTerm ->
                queryTerm.length >= 4 && memorySet.any { memoryTerm ->
                    memoryTerm.length >= 4 && (queryTerm.startsWith(memoryTerm) || memoryTerm.startsWith(queryTerm))
                }
            }
            val overlap = (exactOverlap + prefixOverlap).toFloat()
            val similarity = cosine(queryVector, vector(memoryTerms))
            val exactPhrase = if (query.isNotBlank() &&
                "${memory.key} ${memory.value}".contains(query.trim(), ignoreCase = true)) 0.8f else 0f
            // Shared normalized words dominate approximate n-gram similarity:
            // hash collisions must not outrank an actual lexical match.
            val score = overlap + similarity * 0.15f + exactPhrase
            Triple(memory, score, index)
        }.filter { it.second >= MIN_SCORE }
            .sortedWith(compareByDescending<Triple<MemoryRecord, Float, Int>> { it.second }
                .thenByDescending { it.first.timestamp }
                .thenBy { it.third })
            .take(limit)
            .map { it.first }
    }

    private fun terms(text: String): List<String> =
        Regex("[\\p{L}\\p{N}]{2,}").findAll(text.lowercase())
            .map { stem(it.value) }
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .toList()

    private fun stem(word: String): String {
        if (word.length < 5) return word
        val suffix = RUSSIAN_SUFFIXES.firstOrNull { word.endsWith(it) && word.length - it.length >= 3 }
        return if (suffix == null) word else word.dropLast(suffix.length)
    }

    private fun vector(tokens: List<String>): FloatArray {
        val result = FloatArray(DIMENSIONS)
        tokens.forEach { token ->
            addFeature(result, "w:$token", 1.0f)
            val padded = "^$token$"
            if (padded.length >= 3) {
                for (index in 0 until padded.length - 2) {
                    addFeature(result, "c:${padded.substring(index, index + 3)}", 0.28f)
                }
            }
        }
        return result
    }

    private fun addFeature(vector: FloatArray, feature: String, weight: Float) {
        val hash = feature.hashCode()
        val index = (hash and Int.MAX_VALUE) % DIMENSIONS
        vector[index] += if ((hash and 0x40000000) == 0) weight else -weight
    }

    private fun cosine(left: FloatArray, right: FloatArray): Float {
        var dot = 0f
        var leftNorm = 0f
        var rightNorm = 0f
        for (index in left.indices) {
            dot += left[index] * right[index]
            leftNorm += left[index] * left[index]
            rightNorm += right[index] * right[index]
        }
        if (leftNorm == 0f || rightNorm == 0f) return 0f
        return (dot / (sqrt(leftNorm) * sqrt(rightNorm))).coerceIn(0f, 1f)
    }

    private val STOP_WORDS = setOf(
        "я", "мы", "ты", "вы", "он", "она", "оно", "они", "мне", "меня", "мой", "моя",
        "мои", "твой", "его", "ее", "их", "наш", "ваш", "это", "эта", "эти", "тот",
        "та", "те", "как", "что", "где", "когда", "или", "и", "а", "но", "в", "на",
        "по", "из", "за", "для", "к", "с", "у", "о", "об", "от", "до", "не", "ни",
        "бы", "же", "ли", "да", "нет", "есть", "быть", "был", "была", "были"
    )

    private val RUSSIAN_SUFFIXES = listOf(
        "иями", "ями", "ами", "его", "ого", "ему", "ому", "ыми", "ими",
        "аться", "яться", "ение", "ения", "ений", "остью", "ости",
        "ать", "ять", "ить", "ыть", "иях", "ах", "ях", "ов", "ев", "ей",
        "ам", "ям", "ом", "ем", "ой", "ий", "ый", "ая", "яя", "ое", "ее",
        "ые", "ие", "ую", "юю", "а", "я", "ы", "и", "е", "у", "ю"
    ).distinct().sortedByDescending { it.length }
}
