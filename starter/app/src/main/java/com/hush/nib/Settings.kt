package com.hush.nib

import android.content.Context

/** The few choices Nib keeps. Nothing about pages, codes or voice is ever stored here. */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("nib", Context.MODE_PRIVATE)

    var trustedName: String
        get() = p.getString("trustedName", "") ?: ""
        set(v) { p.edit().putString("trustedName", v.trim()).apply() }
    var trustedPhone: String
        get() = p.getString("trustedPhone", "") ?: ""
        set(v) { p.edit().putString("trustedPhone", v.filter { it.isDigit() || it == '+' }).apply() }
    var ownerName: String
        get() = p.getString("ownerName", "") ?: ""
        set(v) { p.edit().putString("ownerName", v.trim()).apply() }
    var textThem: Boolean
        get() = p.getBoolean("textThem", false)
        set(v) { p.edit().putBoolean("textThem", v).apply() }
    var welcomed: Boolean
        get() = p.getBoolean("welcomed", false)
        set(v) { p.edit().putBoolean("welcomed", v).apply() }
    /** Android's id for the model download in progress, 0 when there is none. */
    var modelDownload: Long
        get() = p.getLong("modelDownload", 0)
        set(v) { p.edit().putLong("modelDownload", v).apply() }

    var crashSeenAt: Long
        get() = p.getLong("crashSeenAt", 0)
        set(v) { p.edit().putLong("crashSeenAt", v).apply() }
    var guideSeen: Boolean
        get() = p.getBoolean("guideSeen", false)
        set(v) { p.edit().putBoolean("guideSeen", v).apply() }
    var useCloud: Boolean
        get() = p.getBoolean("useCloud", true) // cloud by default: the phone model needs more free memory than many phones have
        set(v) { p.edit().putBoolean("useCloud", v).apply() }
    var cloudUrl: String
        get() = p.getString("cloudUrl", null) ?: "https://creditclaim.reskilll.com/llm/v1/chat/completions"
        set(v) { p.edit().putString("cloudUrl", v.trim()).apply() }
    var cloudModel: String
        get() = p.getString("cloudModel", null) ?: "anthropic/claude-haiku-5.5"
        set(v) { p.edit().putString("cloudModel", v.trim()).apply() }
    /** Kept in the app's private storage, which is not backed up. Never logged. */
    var cloudKey: String
        get() = p.getString("cloudKey", null) ?: builtInKey
        // The built-in key is never written out in plain text: saving it just keeps using the built-in one.
        set(v) { p.edit().apply { if (v.trim() == builtInKey) remove("cloudKey") else putString("cloudKey", v.trim()) }.apply() }
    /** Which of the phone's voices says the steps. Empty means the default one. */
    var voiceName: String
        get() = p.getString("voiceName", "") ?: ""
        set(v) { p.edit().putString("voiceName", v).apply() }
    var voiceLabel: String
        get() = p.getString("voiceLabel", "") ?: ""
        set(v) { p.edit().putString("voiceLabel", v).apply() }
    var voice: Boolean
        get() = p.getBoolean("voice", true)
        set(v) { p.edit().putBoolean("voice", v).apply() }
    /** Off by default: speech stays on the phone. Some phones have no offline speech pack and need this on. */
    var onlineSpeech: Boolean
        get() = p.getBoolean("onlineSpeech", false)
        set(v) { p.edit().putBoolean("onlineSpeech", v).apply() }
    var hindi: Boolean
        get() = p.getBoolean("hindi", false)
        set(v) { p.edit().putBoolean("hindi", v).apply() }
    var sendPhoto: Boolean
        get() = p.getBoolean("sendPhoto", false)
        set(v) { p.edit().putBoolean("sendPhoto", v).apply() }
    var floatingButton: Boolean
        get() = p.getBoolean("floating", false)
        set(v) { p.edit().putBoolean("floating", v).apply() }
    var offerHelp: Boolean
        get() = p.getBoolean("offerHelp", true)
        set(v) { p.edit().putBoolean("offerHelp", v).apply() }
    /** Days and times already offered (never what they were for), so an old chat isn't offered again tomorrow. */
    var datesOffered: List<String>
        get() = (p.getString("datesOffered", "") ?: "").split(",").filter { it.isNotEmpty() }
        set(v) { p.edit().putString("datesOffered", v.takeLast(50).joinToString(",")).apply() }
    var savedSites: Set<String>
        get() = (p.getString("sites", "") ?: "").lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        set(v) { p.edit().putString("sites", v.joinToString("\n")).apply() }
    var cards: Set<String>
        get() = (p.getString("cards", "") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        set(v) { p.edit().putString("cards", v.joinToString(",")).apply() }

    val hasTrusted get() = trustedPhone.isNotBlank()
    /** Who the red panel and the "going in circles" line point to. */
    val trustedLabel get() = trustedName.ifBlank { "someone you trust" }
}

/** The cloud key built in from local.properties (empty if none), decrypted from its one-time pad. */
val builtInKey: String by lazy {
    val a = BuildConfig.CLOUD_KEY_A; val b = BuildConfig.CLOUD_KEY_B
    String(ByteArray(a.size) { (a[it].toInt() xor b[it].toInt()).toByte() })
}
