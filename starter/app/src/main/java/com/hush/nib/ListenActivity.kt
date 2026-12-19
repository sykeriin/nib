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
    private val startedAt = android.os.SystemClock.elapsedRealtime()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var intent: Intent

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The microphone is asked for the first time someone holds the key, not before.
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
        else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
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
                // The system gives up after a few quiet seconds. Keep listening until our own limit,
                // and use what was heard so far if the phone cut off mid-sentence.
                if (lastPartial.isNotBlank()) return hand(lastPartial)
                val quiet = error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                val left = LISTEN_FOR_MS - (android.os.SystemClock.elapsedRealtime() - startedAt)
                if (quiet && left > 1500 && restarts < 8 && !handed) {
                    restarts++
                    handler.postDelayed({ if (!handed) recognizer?.apply { cancel(); startListening(intent) } }, 250)
                } else fail(error)
            }
            override fun onReadyForSpeech(params: android.os.Bundle?) {}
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
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault().toLanguageTag())
        }
        recognizer?.startListening(intent)
    }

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

    override fun onDestroy() { handler.removeCallbacksAndMessages(null); recognizer?.destroy(); super.onDestroy() }

    private companion object { const val LISTEN_FOR_MS = 15_000L }
}
