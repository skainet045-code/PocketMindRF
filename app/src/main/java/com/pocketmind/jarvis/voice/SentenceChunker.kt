package com.pocketmind.jarvis.voice

/** Buffers streamed text until sentence boundaries so TTS can start before generation ends. */
class SentenceChunker {
    private val pending = StringBuilder()

    fun append(fragment: String): List<String> {
        pending.append(fragment)
        val result = mutableListOf<String>()
        while (true) {
            val boundary = (0 until pending.length).firstOrNull { index ->
                pending[index] in ".!?" && (index + 1 == pending.length || pending[index + 1].isWhitespace())
            } ?: break
            val sentence = pending.substring(0, boundary + 1).trim()
            if (sentence.isNotEmpty()) result += sentence
            pending.delete(0, boundary + 1)
        }
        return result
    }

    fun finish(): String = pending.toString().trim().also { pending.clear() }
}
