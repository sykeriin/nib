package com.hush.nib

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** A see-through screen that turns speech into text on the phone, then hands the words to Nib. */
class ListenActivity : Activity() {
    private var recognizer: SpeechRecognizer? = null
    private var handed = false
    private var lastPartial = ""
    private var restarts = 0
    private var restarting = false // our own cancel() makes the recognizer report ERROR_CLIENT: not a real failure
    private var startedAt = android.os.SystemClock.elapsedRealtime()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var intent: Intent
    private val debuggable by lazy { applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    // The recognizer sometimes never calls back at all (seen on the S24 FE): this screen must close anyway,
    // or it stays on top, invisible, and every later hold is handed to it and ignored.
    private val giveUp = Runnable {
        log("gave up waiting")
        if (lastPartial.isNotBlank()) hand(lastPartial) else fail(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        open = this
        // The microphone is asked for the first time someone holds the key, not before.
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
        else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    // Another hold while this screen is still open: start listening again from scratch.
    override fun onNewIntent(newIntent: Intent) {
        super.onNewIntent(newIntent)
        if (handed) return
        val r = recognizer ?: return // still asking for the microphone
        log("held again: restarting")
        handler.removeCallbacksAndMessages(null)
        restarts = 0; lastPartial = ""; startedAt = android.os.SystemClock.elapsedRealtime()
        // Same recognizer, as the quiet-restart path does: destroying and recreating it at once loses the service (error 11).
        handler.postDelayed({ if (!handed) { restarting = true; r.cancel(); r.startListening(intent) } }, 250)
        handler.postDelayed(giveUp, LISTEN_FOR_MS + 1000)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) listen() else fail()
    }

    private fun listen() {
        val onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        if (!onDevice && !SpeechRecognizer.isRecognitionAvailable(this)) return fail()
        recognizer = if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(this) else SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: android.os.Bundle) {
                val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (text.isNullOrBlank()) onError(SpeechRecognizer.ERROR_NO_MATCH) else hand(text)
            }
            override fun onError(error: Int) {
                log("error $error")
                if (restarting && error == SpeechRecognizer.ERROR_CLIENT) { restarting = false; return }
                // The system gives up after a few quiet seconds. Keep listening until our own limit,
                // and use what was heard so far if the phone cut off mid-sentence.
                if (lastPartial.isNotBlank()) return hand(lastPartial)
                val quiet = error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                val left = LISTEN_FOR_MS - (android.os.SystemClock.elapsedRealtime() - startedAt)
                if (quiet && left > 1500 && restarts < 8 && !handed) {
                    restarts++
                    // Samsung's recognizer stays busy for a while after cancel(): retrying every 250 ms just got "busy" eight times.
                    val wait = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1000L else 250L
                    handler.postDelayed({ if (!handed) recognizer?.apply { cancel(); startListening(intent) } }, wait)
                } else fail(error)
            }
            override fun onReadyForSpeech(params: android.os.Bundle?) { restarting = false; log("ready") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { NibService.instance?.onVoiceLevel(rmsdB) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: android.os.Bundle?) {
                val soFar = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!soFar.isNullOrBlank() && !handed) { lastPartial = soFar; NibService.instance?.onPartialSpeech(soFar) }
            }
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !Settings(this@ListenActivity).onlineSpeech) // stays on the phone unless allowed
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Taken from ALTER's voice loop: show partial words, and give people time to finish.
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 10000L)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (Settings(this@ListenActivity).hindi) "hi-IN" else java.util.Locale.getDefault().toLanguageTag())
        }
        recognizer?.startListening(intent)
        log("started (onDevice=$onDevice)")
        handler.postDelayed(giveUp, LISTEN_FOR_MS + 1000)
    }

    private fun log(what: String) { if (debuggable) android.util.Log.d("Nib", "Listen: $what") }

    private fun hand(text: String) {
        if (handed) return
        handed = true
        finish()
        // Wait for this see-through screen to go, or Nib would read it instead of the app underneath.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ NibService.instance?.onQuestion(text) }, 400)
    }

    private fun fail(code: Int = 0) {
        if (!handed) { handed = true; NibService.instance?.onDidntHear(code) }
        finish()
    }

    /** Nib was told to stop (volume-down, or the bubble's X): close without handing anything over. */
    fun stop() { handed = true; finish() }

    override fun onDestroy() { if (open === this) open = null; handler.removeCallbacksAndMessages(null); recognizer?.destroy(); super.onDestroy() }

    companion object {
        private const val LISTEN_FOR_MS = 15_000L
        var open: ListenActivity? = null // the one on screen now, so stopping Nib can close it
    }
}
