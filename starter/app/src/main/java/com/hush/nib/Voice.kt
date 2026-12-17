package com.hush.nib

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Says each step aloud, using the same words as the bubble. Uses the phone's own voice. */
class Voice(context: Context, private val enabled: () -> Boolean) {
    private var ready = false
    private val tts = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
    }

    /** Indian English when the phone is in English, as ALTER does; otherwise the phone's own language. */
    private val locale = Locale.getDefault().let { if (it.language == "en") Locale("en", "IN") else it }

    fun say(text: String) {
        if (!ready || !enabled() || text.isBlank()) return
        if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) tts.language = locale
        tts.setSpeechRate(0.92f) // a little slower than usual is easier to follow
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nib")
    }

    fun hush() { if (ready) tts.stop() }
    fun close() { tts.stop(); tts.shutdown() }
}
