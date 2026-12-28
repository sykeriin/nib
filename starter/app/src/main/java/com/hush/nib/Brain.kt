package com.hush.nib

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One question at a time, always off the main thread. The model only chooses; plain code checks the answer. */
interface Brain {
    suspend fun warmUp() {}
    suspend fun ask(prompt: String): String
    /** A longer answer, a few sentences, for the camera tutorials. */
    suspend fun tell(prompt: String): String = ask(prompt)
    /** One small decision, answered as JSON in the shape of [schema]. */
    suspend fun decide(prompt: String, schema: String): String = throw UnsupportedOperationException()
    fun close() {}
}

private const val SYSTEM = "You are Nib, a helper on a phone. You reply in exactly the format asked for, nothing else."

/** Gemma marks turns with <|turn> and <turn|>: text copied off the screen must not be able to close ours and start its own. */
fun safePrompt(user: String): String = user.replace("<|", "< |").replace("|>", "| >")

fun stripThinking(reply: String): String = reply.replace(Regex("(?s)<think>.*?</think>"), "").trim()

/** Gemma 4 on the phone (see [phoneModel]), run by Google's LiteRT-LM on the graphics chip, or the processor if that fails. Nothing leaves the device. */
class LocalBrain(private val context: Context) : Brain {
    private val lock = Mutex()
    private var engine: Engine? = null

    val isLoaded get() = engine != null

    /** Can take a while the first time. Call it when Nib is switched on, not when someone asks. */
    override suspend fun warmUp() = lock.withLock { withContext(Dispatchers.IO) { ready() }; Unit }

    override suspend fun ask(prompt: String): String = run(prompt, 12) // one number, or "none"
    override suspend fun tell(prompt: String): String = run(prompt, 260)
    override suspend fun decide(prompt: String, schema: String): String = run(prompt, 160, schema)

    private suspend fun run(prompt: String, maxTokens: Int, schema: String? = null): String = lock.withLock {
        withContext(Dispatchers.IO) {
            val start = SystemClock.elapsedRealtime()
            // A new conversation each time: no question sees the one before it.
            val config = ConversationConfig(
                systemInstruction = if (schema == null) Contents.of(SYSTEM) else null,
                enableResponseFormat = schema != null,
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                thinkingConfig = ThinkingConfig(false),
            )
            ready().createConversation(config).use { it.sendMessage(safePrompt(prompt), maxOutputToken = maxTokens, responseFormat = schema?.let(ResponseFormat::json)) }
                .contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }.trim()
                .also { Log.i("Nib", "Phone model answered in ${SystemClock.elapsedRealtime() - start} ms") }
        }
    }

    private fun ready(): Engine = engine ?: run {
        val model = File(context.getExternalFilesDir(null), phoneModel(context).file)
        check(model.canRead()) { "Model missing. Push it to ${model.path}" }
        val marker = Diagnostics.loadingMarker(context)
        // Nib died while loading last time, maybe in the graphics driver: use the processor this once.
        val backends = if (marker.exists()) listOf(Backend.CPU()) else listOf(Backend.GPU(), Backend.CPU())
        marker.writeText("loading") // a native crash leaves this behind
        var failed: Throwable? = null
        for (b in backends) {
            val start = SystemClock.elapsedRealtime()
            // Gemma's small helper guesses the next words and Gemma checks them: the same answer, sooner. Adaptive: only while it really is faster.
            val e = Engine(EngineConfig(modelPath = model.path, backend = b, maxNumTokens = 4096, cacheDir = context.cacheDir.path,
                speculativeDecodingConfig = SpeculativeDecodingConfig(SpeculativeDecodingMode.ADAPTIVE)))
            runCatching { e.initialize() }.onSuccess {
                marker.delete()
                Log.i("Nib", "Phone model loaded on ${b.name} in ${SystemClock.elapsedRealtime() - start} ms")
                engine = e
                return e
            }.onFailure { failed = it; Log.w("Nib", "Phone model can't use ${b.name}: ${it.message}"); runCatching { e.close() } }
        }
        marker.delete()
        throw IllegalStateException("The model did not load", failed)
    }

    override fun close() {
        runCatching { engine?.close() }
        engine = null
    }

    /** Frees the model's memory once no question is using it. */
    suspend fun unload() = lock.withLock { close() }
}

/** A PC on the home network that runs the AI (tools/pc/nib_server.py), for phones too small for the model. Debug builds only. */
class PcBrain(private val url: String, private val key: String) : Brain {
    override suspend fun ask(prompt: String): String = send(prompt, 12)
    override suspend fun tell(prompt: String): String = send(prompt, 260)
    override suspend fun decide(prompt: String, schema: String): String = send(prompt, 160, schema)

    private suspend fun send(prompt: String, maxTokens: Int, schema: String? = null): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("max_tokens", maxTokens).put("messages", JSONArray().apply {
            if (schema == null) put(JSONObject().put("role", "system").put("content", SYSTEM))
            put(JSONObject().put("role", "user").put("content", safePrompt(prompt)))
        })
        if (schema != null) body.put("response_format", JSONObject().put("type", "json_schema").put("json_schema", JSONObject().put("name", "answer").put("schema", JSONObject(schema))))
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.instanceFollowRedirects = false
            c.connectTimeout = 2_000; c.readTimeout = 20_000
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer $key")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            check(c.responseCode == 200) { "The PC said ${c.responseCode}" }
            cloudReply(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }
}

/** True for http to an address inside the home (10.x, 172.16-31.x, 192.168.x), written as numbers. */
fun isHomePc(url: String): Boolean = runCatching {
    val u = java.net.URI(url.trim())
    val n = u.host.split(".").map { it.toInt() }
    u.scheme == "http" && u.rawUserInfo == null && n.size == 4 && n.all { it in 0..255 } &&
        (n[0] == 10 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168))
}.getOrDefault(false)

/** An https address only: the question and the key are never sent in the clear. */
/** https anywhere, or plain http only to this phone itself (a laptop reached over the USB cable). */
/** True when the "cloud" address is this phone itself, i.e. a laptop reached over the USB cable. */
fun isLaptopUrl(url: String): Boolean = runCatching { java.net.URI(url.trim()).host?.lowercase() in setOf("localhost", "127.0.0.1") }.getOrDefault(false)

fun isSafeCloudUrl(url: String): Boolean = runCatching {
    val u = java.net.URI(url.trim())
    val host = u.host?.lowercase()
    val here = host == "localhost" || host == "127.0.0.1"
    (u.scheme.equals("https", true) || (u.scheme.equals("http", true) && here)) && !host.isNullOrBlank() && u.rawUserInfo == null
}.getOrDefault(false)

/** A key goes only over https. Plain http (localhost) never carries one. */
fun mayCarryKey(url: String): Boolean = runCatching { java.net.URI(url.trim()).scheme.equals("https", true) }.getOrDefault(false)

const val LAPTOP_URL = "http://localhost:11434/v1/chat/completions"
const val LAPTOP_MODEL = "smollm3"

fun cloudRequest(model: String, prompt: String, maxTokens: Int = 600): String = JSONObject()
    // 600, not 120: models that think first (Claude Haiku 5.5) count thinking here, and ran out before answering.
    .put("model", model).put("temperature", 0).put("max_tokens", maxTokens)
    .put("messages", JSONArray()
        .put(JSONObject().put("role", "system").put("content", "$SYSTEM /no_think"))
        .put(JSONObject().put("role", "user").put("content", prompt)))
    .toString()

/** The same request with a photo beside the words, for models that can see. */
fun cloudImageRequest(model: String, prompt: String, jpegBase64: String): String = JSONObject()
    .put("model", model).put("temperature", 0).put("max_tokens", 900)
    .put("messages", JSONArray()
        .put(JSONObject().put("role", "system").put("content", "$SYSTEM /no_think"))
        .put(JSONObject().put("role", "user").put("content", JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$jpegBase64"))))))
    .toString()

fun cloudReply(body: String): String {
    val message = JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
    // getString turns a JSON null into the text "null"; an empty answer is a failure, not a reply.
    check(!message.isNull("content")) { "Cloud model sent no answer" }
    return stripThinking(message.getString("content"))
}

class LowCredit : IllegalStateException("Cloud model said 402")
class Offline : IllegalStateException("No network")

/** Tried in order after the chosen model fails. OpenRouter-style names; the last two cost nothing. */
val CLOUD_FALLBACKS = listOf("google/gemma-4-26b-a4b-it", "deepseek/deepseek-v4-flash", "nvidia/nemotron-3.5-lightning:free", "openrouter/free")

/** A model file for this phone. Pinned to one commit: "main" could change under us, and the size check would then throw the file away. */
enum class PhoneModel(val file: String, val size: Long, val url: String) {
    SMALL("gemma-4-E2B-it.litertlm", 2_481_831_936L, "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm"),
    // The better judge of when to speak up (docs/PLAN.md): 56 of 58 test screens against 50. For phones with 12 GB or more, like the iQOO 16.
    BIG("gemma-4-E4B-it.litertlm", 3_486_040_064L, "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/b36a48015f01c40eb6f973fc4dd3b7e67d1f734e/gemma-4-E4B-it.litertlm"),
}

/** Android reports a bit less than what is on the box: a 12 GB phone says about 11.5. */
fun phoneModelFor(totalBytes: Long): PhoneModel = if (totalBytes >= 10_500_000_000L) PhoneModel.BIG else PhoneModel.SMALL

fun phoneModel(c: Context): PhoneModel =
    phoneModelFor(android.app.ActivityManager.MemoryInfo().also { c.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }.totalMem)

/** Room to load the phone's model on top of everything else that is running. */
fun roomForPhoneModel(availBytes: Long, lowMemory: Boolean, model: PhoneModel = PhoneModel.SMALL): Boolean = !lowMemory && availBytes >= model.size + 500_000_000L

fun isFreeModel(model: String) = model.endsWith(":free") || model == "openrouter/free"

fun cloudModels(chosen: String): List<String> = (listOf(chosen.trim()) + CLOUD_FALLBACKS).filter { it.isNotEmpty() }.distinct()

/** A key is printable ASCII with no spaces, or empty. */
fun isValidKey(key: String): Boolean = key.all { it.code in 33..126 }

/**
 * Off unless switched on. Sends the question and the names of the buttons on screen to an
 * OpenAI-style service you choose. Password boxes are never read, and the scam check stays on the phone.
 */
class CloudBrain(private val settings: Settings) : Brain {
    override suspend fun ask(prompt: String): String = send(prompt, 600)
    override suspend fun tell(prompt: String): String = send(prompt, 900)

    /** The model that gave the last answer, and how the ones before it failed: for the debug log. */
    var lastModel = ""; private set
    var trail = ""; private set

    suspend fun see(prompt: String, jpegBase64: String): String = post(cloudImageRequest(settings.cloudModel, redact(prompt), jpegBase64))

    // The chosen model first, then the fallbacks. A shared credit pool that runs low answers 402 to a big
    // token allowance but still takes a smaller one, so each model gets a second try at half.
    private suspend fun send(prompt: String, maxTokens: Int): String {
        lastModel = ""; trail = ""
        var last: Exception = IllegalStateException("No cloud model")
        for (model in cloudModels(settings.cloudModel)) {
            // Free models think before they answer and cost nothing: room to think, or the answer comes back empty.
            val free = isFreeModel(model)
            val budget = if (free) maxOf(maxTokens, 2000) else maxTokens
            for (tokens in listOf(budget, budget / 2)) {
                // Low effort: a free model thinking at full length took 20 s and more; thinking off picked wrong buttons.
                val body = cloudRequest(model, redact(prompt), tokens).let { if (free) JSONObject(it).put("reasoning", JSONObject().put("effort", "low")).toString() else it }
                try { return post(body).also { lastModel = model } }
                catch (e: Offline) { trail += "offline"; throw e } // no network: no other cloud model will do better
                catch (e: LowCredit) { last = e; trail += "${model.substringAfter('/')}:402 " } // same model, fewer tokens
                catch (e: IllegalStateException) { last = e; trail += "${model.substringAfter('/')}:${e.message} "; break } // the next one
            }
        }
        throw last
    }

    private suspend fun post(body: String): String = withContext(Dispatchers.IO) {
        val url = settings.cloudUrl
        check(isSafeCloudUrl(url)) { "The cloud address must start with https (or be localhost)" }
        check(isValidKey(settings.cloudKey)) { "The API key has spaces or odd characters in it" }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.instanceFollowRedirects = false // the key must not follow a redirect elsewhere
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            c.setRequestProperty("Content-Type", "application/json")
            if (settings.cloudKey.isNotBlank() && mayCarryKey(url)) c.setRequestProperty("Authorization", "Bearer ${settings.cloudKey}")
            c.outputStream.use { it.write(body.toByteArray()) }
            if (c.responseCode == 402) throw LowCredit()
            check(c.responseCode in 200..299) { "Cloud model said ${c.responseCode}" }
            cloudReply(c.inputStream.bufferedReader().use { it.readText() })
        } catch (e: IllegalStateException) {
            throw e // our own checks: a status code or "no answer", nothing secret
        } catch (e: java.net.UnknownHostException) { throw Offline()
        } catch (e: java.net.ConnectException) { throw Offline()
        } catch (e: java.net.NoRouteToHostException) { throw Offline()
        } catch (e: Exception) {
            // Network and parser errors can quote headers or the reply, so pass on only their kind.
            throw IllegalStateException("Cloud request failed (${e.javaClass.simpleName})")
        } finally { c.disconnect() }
    }
}

private val stopWords = setOf("how", "do", "i", "to", "the", "a", "an", "this", "that", "it", "my", "me", "can", "you", "please", "want", "on", "in", "of", "and", "is", "with", "for", "what", "where", "show", "help")
internal val synonyms = mapOf(
    "send" to setOf("share", "send", "post", "forward"), "share" to setOf("share", "send", "post"),
    "photo" to setOf("photo", "photos", "picture", "image", "gallery"), "picture" to setOf("photo", "picture", "image"),
    "message" to setOf("message", "messages", "chat", "sms"), "call" to setOf("call", "phone", "dial"),
    "back" to setOf("back", "return"), "search" to setOf("search", "find"), "settings" to setOf("settings", "setting", "gear"),
    "save" to setOf("save", "download"), "delete" to setOf("delete", "remove", "trash", "bin"),
    // Where phone settings live: Wi-Fi sits under "Internet" / "Network & internet".
    "wifi" to setOf("wifi", "internet", "wireless", "wlan", "connections"), // "Connections" on Samsung
    // Other things people ask for, and the Settings page they live on.
    "dark" to setOf("dark", "display", "theme", "appearance", "brightness"), "theme" to setOf("theme", "display", "appearance", "wallpaper"),
    "text" to setOf("text", "font", "display"), "bigger" to setOf("bigger", "display", "font"), "larger" to setOf("larger", "display", "font"),
    "brightness" to setOf("brightness", "display"), "font" to setOf("font", "text", "display"),
    "wallpaper" to setOf("wallpaper", "personalisation", "personalization"),
    "volume" to setOf("volume", "sound"), "ringtone" to setOf("ringtone", "sound"),
    "language" to setOf("language", "languages", "region"), "storage" to setOf("storage", "memory"),
    "hotspot" to setOf("hotspot", "tethering"), "alarm" to setOf("alarm", "clock"), "wake" to setOf("alarm", "clock"), "timer" to setOf("timer", "clock"),
    "numbers" to setOf("numbers", "calculator"), "calculate" to setOf("calculate", "calculator"),
    "software" to setOf("software", "about"), "version" to setOf("version", "about"), "cache" to setOf("cache", "apps"),
    "fingerprint" to setOf("fingerprint", "password", "security", "lock"), "password" to setOf("password", "security", "lock"),
)

/** The words of the question, with the little ones dropped. */
fun questionWords(question: String): Set<String> =
    question.lowercase().split(Regex("[^a-z]+")).filter { it.length > 1 && it !in stopWords }.toSet()

/** The words of the question, with the little ones dropped and similar words added. */
fun wantedWords(question: String): Set<String> =
    questionWords(question).flatMap { w -> listOf(w) + (synonyms[w] ?: emptySet()) }.toSet()

/** Reads the prompt askPrompt() wrote, picks the button whose name shares the most words with the question, and answers as JSON. */
fun basicAnswer(prompt: String): String {
    val question = Regex("The person asked: \"(.*)\"").find(prompt)?.groupValues?.get(1).orEmpty()
    val tapped = Regex("already tapped: (.*)\\. Do not").find(prompt)?.groupValues?.get(1).orEmpty().lowercase()
    val wanted = wantedWords(question)
    val rows = Regex("(?m)^(\\d+): \"(.*)\"$").findAll(prompt).map { it.groupValues[1].toInt() to it.groupValues[2] }.toList()
    val scored = rows.filter { (_, label) -> !tapped.contains("\"${label.lowercase()}\"") }
        .map { (id, label) -> Triple(id, label, label.lowercase().split(Regex("[^a-z]+")).count { it in wanted }) }
        .filter { it.third > 0 }
    val best = scored.maxByOrNull { it.third }
    return when {
        best != null -> JSONObject().put("say", "Tap ${best.second.split(" ").take(5).joinToString(" ")}")
            .put("strokes", JSONArray().put(JSONObject().put("ink", "circle").put("target", best.first))).toString()
        tapped.isNotBlank() -> """{"say":"You did it!","strokes":[],"done":true}"""
        else -> """{"say":"I can't see it on this screen","strokes":[]}"""
    }
}

/**
 * Basic mode: no AI, no model file. It matches your words to the names of buttons on screen.
 * It is the same shape as the real thing, so the bubble, circles, voice and memory all work.
 * It only knows a few word pairs (send and share, photo and gallery), so it is much less clever.
 */
class BasicBrain : Brain {
    override suspend fun ask(prompt: String): String = basicAnswer(prompt)
}
