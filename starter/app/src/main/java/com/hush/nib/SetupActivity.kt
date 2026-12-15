package com.hush.nib

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Explains what Nib reads and never does, then sends the person to Android's accessibility settings. */
class SetupActivity : Activity() {
    private lateinit var settings: Settings
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        render()
    }

    override fun onResume() { super.onResume(); if (::status.isInitialized) updateStatus() }

    private fun enabled(): Boolean {
        val list = AndroidSettings.Secure.getString(contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return list.contains("$packageName/")
    }

    private fun updateStatus() { status.text = getString(if (enabled()) R.string.setup_status_on else R.string.setup_status_off) }

    private fun render() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(32)) }
        col.addView(titleText(getString(R.string.setup_title)))
        status = bodyText("", bold = true); col.addView(status); updateStatus()
        col.addView(bodyText(getString(R.string.setup_intro)))

        // Screen 1: what it reads, what it never does, how to turn it off.
        col.addView(card(
            bodyText(getString(R.string.setup_reads_title), bold = true), bodyText(getString(R.string.setup_reads)),
            bodyText(getString(R.string.setup_never_title), bold = true), bodyText(getString(R.string.setup_never)),
            bodyText(getString(R.string.setup_off), grey = true),
        ))
        col.addView(bodyText(getString(R.string.setup_switch_hint), grey = true))
        col.addView(bigButton(getString(R.string.setup_open_settings)) { startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)) })

        // Optional: who to call, and (separately, off by default) whether to text them.
        col.addView(titleText(getString(R.string.setup_who_title)))
        val name = field(getString(R.string.setup_who_name), settings.trustedName)
        val phone = field(getString(R.string.setup_who_phone), settings.trustedPhone).apply { inputType = android.text.InputType.TYPE_CLASS_PHONE }
        val me = field(getString(R.string.setup_your_name), settings.ownerName)
        val cards = field("My cards, for offers (for example HDFC, Axis)", settings.cards.joinToString(", "))
        val sites = field(getString(R.string.home_sites_hint), settings.savedSites.joinToString("\n"), multiline = true)
        val textThem = Switch(this).apply { text = getString(R.string.setup_text_them); textSize = 18f; isChecked = settings.textThem; minHeight = dp(56) }
        val voice = Switch(this).apply { text = getString(R.string.setup_voice); textSize = 18f; isChecked = settings.voice; minHeight = dp(56) }
        val floating = Switch(this).apply { text = getString(R.string.setup_button); textSize = 18f; isChecked = settings.floatingButton; minHeight = dp(56) }
        listOf(name, phone, me).forEach(col::addView)
        col.addView(textThem); col.addView(voice); col.addView(floating)
        col.addView(bodyText(getString(R.string.home_sites), bold = true)); col.addView(sites); col.addView(cards)
        col.addView(bigButton(getString(R.string.setup_save)) {
            settings.trustedName = name.text.toString(); settings.trustedPhone = phone.text.toString(); settings.ownerName = me.text.toString()
            settings.textThem = textThem.isChecked; settings.voice = voice.isChecked; settings.floatingButton = floating.isChecked
            settings.savedSites = sites.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            settings.cards = cards.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            // Texting needs its permission, asked only now that she switched it on.
            if (settings.textThem && checkSelfPermission(android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(android.Manifest.permission.SEND_SMS), 2)
            NibService.instance?.refreshFloating()
            Toast.makeText(this, R.string.setup_saved, Toast.LENGTH_SHORT).show()
        })

        col.addView(titleText(" "))
        col.addView(outlineButton(getString(R.string.home_paper)) { startActivity(Intent(this, PageActivity::class.java)) })
        col.addView(outlineButton(getString(R.string.home_memory)) { startActivity(Intent(this, MemoryActivity::class.java)) })
        col.addView(outlineButton(getString(R.string.home_demos)) { startActivity(Intent(this, DemoActivity::class.java)) })
        setContentView(ScrollView(this).apply { addView(col); setBackgroundColor(android.graphics.Color.WHITE) })
    }
}
