package com.hush.nib

import android.content.Context
import android.speech.tts.TextToSpeech
import android.app.Activity
import android.app.AlertDialog
import java.util.Locale

/** Says each step aloud, using the same words as the bubble. Uses the phone's own voice. */
class Voice(context: Context, private val enabled: () -> Boolean, private val voiceName: () -> String = { "" }, private val hindi: () -> Boolean = { false }) {
    private var ready = false
    private val tts = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
    }

    /** Indian English when the phone is in English, as ALTER does; otherwise the phone's own language. */
    private val locale = Locale.getDefault().let { if (it.language == "en") Locale("en", "IN") else it }

    fun say(text: String) {
        if (!ready || !enabled() || text.isBlank()) return
        val chosen = voiceName().takeIf { it.isNotBlank() }?.let { n -> runCatching { tts.voices.orEmpty().firstOrNull { it.name == n } }.getOrNull() }
        if (hindi()) tts.language = Locale("hi", "IN") // the chosen voices are English ones
        else if (chosen != null) tts.voice = chosen
        else if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) tts.language = locale
        tts.setSpeechRate(0.92f) // a little slower than usual is easier to follow
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nib")
    }

    fun hush() { if (ready) tts.stop() }
    fun close() { tts.stop(); tts.shutdown() }
}

class VoiceChoice(val name: String, val label: String)

/** The phone's English voices, offline ones first, Indian English before the rest. */
fun listVoices(tts: TextToSpeech): List<VoiceChoice> {
    val all = runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
    val mine = Locale.getDefault().language
    val counts = mutableMapOf<String, Int>()
    return all.filter { it.locale.language == "en" || it.locale.language == mine }
        .sortedWith(compareBy<android.speech.tts.Voice>({ it.isNetworkConnectionRequired }, { it.locale.country != "IN" }, { it.locale.toString() }, { -it.quality }, { it.name }))
        .map { v ->
            val n = counts.merge(v.locale.displayName, 1, Int::plus)!!
            VoiceChoice(v.name, "${v.locale.displayName} $n" + if (v.isNetworkConnectionRequired) " (online)" else "")
        }
}

/** Tap a voice to hear it, then press "Use this voice". */
fun pickVoice(activity: Activity, settings: Settings, onPicked: () -> Unit) {
    var tts: TextToSpeech? = null
    tts = TextToSpeech(activity.applicationContext) { status ->
        val engine = tts ?: return@TextToSpeech
        val voices = if (status == TextToSpeech.SUCCESS) listVoices(engine) else emptyList()
        activity.runOnUiThread {
            if (voices.isEmpty()) {
                android.widget.Toast.makeText(activity, R.string.settings_voice_none, android.widget.Toast.LENGTH_LONG).show()
                engine.shutdown(); return@runOnUiThread
            }
            var picked = voices.indexOfFirst { it.name == settings.voiceName }.coerceAtLeast(0)
            AlertDialog.Builder(activity)
                .setTitle(R.string.settings_voice_title)
                .setSingleChoiceItems(voices.map { it.label }.toTypedArray(), picked) { _, i ->
                    picked = i
                    runCatching { engine.voices.firstOrNull { it.name == voices[i].name }?.let { engine.voice = it } }
                    engine.speak(activity.getString(R.string.settings_voice_sample), TextToSpeech.QUEUE_FLUSH, null, "sample")
                }
                .setPositiveButton(R.string.settings_voice_use) { _, _ ->
                    settings.voiceName = voices[picked].name; settings.voiceLabel = voices[picked].label; onPicked()
                }
                .setNeutralButton(R.string.settings_voice_default) { _, _ -> settings.voiceName = ""; settings.voiceLabel = ""; onPicked() }
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener { engine.stop(); engine.shutdown() }
                .show()
        }
    }
}
