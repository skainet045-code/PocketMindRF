package com.pocketmind.jarvis.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class AssistantTts(context: Context) : TextToSpeech.OnInitListener {
    private var engine: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    @Volatile private var ready = false
    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) engine?.setLanguage(Locale("ru", "RU"))
    }
    fun speak(text: String) {
        if (ready && text.isNotBlank()) engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pocketmind-response")
    }
    fun shutdown() {
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
    }
}
