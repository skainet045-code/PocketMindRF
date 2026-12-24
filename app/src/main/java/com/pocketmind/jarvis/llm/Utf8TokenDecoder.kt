package com.pocketmind.jarvis.llm

/** Converts native llama.cpp UTF-8 byte fragments into Kotlin text. */
internal object Utf8TokenDecoder {
    fun decode(bytes: ByteArray): String = String(bytes, Charsets.UTF_8)
}
