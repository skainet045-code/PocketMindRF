package com.pocketmind.jarvis.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class AssistantTts(
    context: Context,
    private val onReadinessChanged: (Boolean) -> Unit = {}
) : TextToSpeech.OnInitListener {
    private var engine: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    @Volatile private var ready = false
    val isReady: Boolean get() = ready && engine != null

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            val languageResult = engine?.setLanguage(Locale("ru", "RU"))
            ready = languageResult != TextToSpeech.LANG_MISSING_DATA &&
                languageResult != TextToSpeech.LANG_NOT_SUPPORTED
        }
        onReadinessChanged(isReady)
    }

    fun speak(text: String) {
        if (isReady && text.isNotBlank()) engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pocketmind-response")
    }

    /** Queues a completed sentence while the LLM is still generating later sentences. */
    fun speakQueued(sentence: String) {
        if (isReady && sentence.isNotBlank()) engine?.speak(sentence, TextToSpeech.QUEUE_ADD, null, "pocketmind-${System.nanoTime()}")
    }

    fun shutdown() {
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
        onReadinessChanged(false)
    }
}
