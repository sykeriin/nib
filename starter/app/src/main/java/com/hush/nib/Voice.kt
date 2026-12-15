package com.hush.nib

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Says each step aloud, using the same words as the bubble. Uses the phone's own voice. */
class Voice(context: Context, private val enabled: () -> Boolean) {
    private var ready = false
    private val tts = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
    }.also { it.language = Locale.getDefault() }

    fun say(text: String) {
        if (!ready || !enabled() || text.isBlank()) return
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nib")
    }

    fun hush() { if (ready) tts.stop() }
    fun close() { tts.stop(); tts.shutdown() }
}
