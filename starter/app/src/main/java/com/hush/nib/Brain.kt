package com.hush.nib

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The on-device model. One question at a time, always off the main thread. */
class Brain(private val context: Context) {
    private val lock = Mutex()
    private var engine: Engine? = null

    /** Can take around 10 seconds the first time. Call it when Nib is switched on, not when someone asks. */
    suspend fun warmUp() = lock.withLock { withContext(Dispatchers.IO) { ready() } ; Unit }

    suspend fun ask(prompt: String): String = lock.withLock {
        withContext(Dispatchers.IO) {
            val config = ConversationConfig(
                systemInstruction = Contents.of("You are Nib. You point at one next step. You only reply with JSON."),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            )
            ready().createConversation(config).use { chat ->
                chat.sendMessage(prompt).contents.contents
                    .filterIsInstance<Content.Text>()
                    .joinToString("") { it.text }
            }
        }
    }

    private fun ready(): Engine = engine ?: run {
        val model = File(context.getExternalFilesDir(null), "gemma-4-E2B-it.litertlm")
        check(model.exists()) { "Model missing. Push it to ${model.path}" }
        Engine(
            EngineConfig(
                modelPath = model.path,
                backend = Backend.GPU(),
                visionBackend = Backend.GPU(),
                cacheDir = context.cacheDir.path,
            )
        ).also { it.initialize(); engine = it }
    }

    fun close() {
        engine?.close()
        engine = null
    }
}
