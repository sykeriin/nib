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
    var voice: Boolean
        get() = p.getBoolean("voice", true)
        set(v) { p.edit().putBoolean("voice", v).apply() }
    var floatingButton: Boolean
        get() = p.getBoolean("floating", false)
        set(v) { p.edit().putBoolean("floating", v).apply() }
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
