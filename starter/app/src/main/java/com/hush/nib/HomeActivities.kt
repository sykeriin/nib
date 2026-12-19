package com.hush.nib

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

private fun Context.nibEnabled(): Boolean =
    AndroidSettings.Secure.getString(contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().contains("$packageName/")

/** The drop with a pen loop drawn round it: what Nib does, in one picture. The loop draws itself once. */
class HeroView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var drawnSoFar = 1f
    private val loop = Path().apply {
        moveTo(39f, 9f); cubicTo(62f, 2f, 91f, 18f, 94f, 46f); cubicTo(97f, 74f, 76f, 95f, 49f, 95f)
        cubicTo(22f, 95f, 5f, 76f, 6f, 48f); cubicTo(7f, 20f, 26f, 7f, 60f, 8f)
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!ValueAnimator.areAnimatorsEnabled()) return
        ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 200; duration = 800
            addUpdateListener { drawnSoFar = it.animatedValue as Float; invalidate() }
            drawnSoFar = 0f
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        canvas.translate((width - size) / 2, (height - size) / 2)
        canvas.concat(Matrix().apply { setScale(size / 100f, size / 100f) })
        drawDrop(canvas, paint, Palette.BLUE, 0f)
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 4f; paint.color = Palette.BLUE
        val part = Path()
        PathMeasure(loop, false).let { it.getSegment(0f, it.length * drawnSoFar, part, true) }
        canvas.drawPath(part, paint)
    }
}

private fun Context.modeText(): Int {
    val s = Settings(this)
    return when {
        s.useCloud -> R.string.mode_cloud
        java.io.File(getExternalFilesDir(null), LocalBrain.MODEL_FILE).exists() -> R.string.mode_local
        else -> R.string.mode_basic
    }
}

/** The app's front door: is Nib on, how to ask, and the things you can do inside the app itself. */
class HomeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Settings(this).welcomed) startActivity(Intent(this, OnboardingActivity::class.java))
    }

    // Rebuilt on every return, so the on/off card is right after a trip to Android's settings.
    override fun onResume() {
        super.onResume(); render()
        // The first time Nib is on, show how it behaves.
        if (nibEnabled() && !Settings(this).guideSeen) startActivity(Intent(this, GuideActivity::class.java))
    }

    private fun render() {
        val on = nibEnabled()
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply { text = getString(R.string.app_name); style(28f, 900, Palette.BLUE, head = true) },
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(context).apply {
                text = getString(R.string.home_settings); style(17f, 650, Palette.INK)
                gravity = Gravity.CENTER; minHeight = dp(48); setPadding(dp(18), 0, dp(18), 0)
                background = rounded(Color.WHITE, 100)
                setOnClickListener { startActivity(Intent(context, SettingsActivity::class.java)) }
            })
        }
        val status = card(
            TextView(this).apply {
                text = getString(if (on) R.string.home_on_title else R.string.home_off_title)
                style(20f, 700, if (on) Palette.INK else Color.WHITE, head = true)
            },
            TextView(this).apply {
                text = getString(if (on) R.string.home_on_body else R.string.home_off_body)
                style(16f, 400, if (on) Palette.INK else Color.WHITE)
            },
        ).apply {
            background = rounded(if (on) Palette.GREEN else Palette.INK, 24)
            if (!on) addView(bigButton(getString(R.string.home_turn_on), Palette.SUN, Palette.INK) { openNibSwitch() })
        }
        val home = column(
            top,
            HeroView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(18) } },
            titleText(getString(R.string.home_headline)).apply { style(34f, 800, head = true); gravity = Gravity.CENTER },
            bodyText(getString(R.string.home_sub), grey = true).apply { gravity = Gravity.CENTER },
            status,
            bodyText(getString(modeText()), grey = true).apply { gravity = Gravity.CENTER },
            choice(getString(R.string.home_guide), getString(R.string.home_guide_sub)) { startActivity(Intent(this, GuideActivity::class.java)) },
            choice(getString(R.string.home_paper), getString(R.string.home_paper_sub)) { startActivity(Intent(this, PageActivity::class.java)) },
            choice(getString(R.string.home_memory), getString(R.string.home_memory_sub)) { startActivity(Intent(this, MemoryActivity::class.java)) },
            choice(getString(R.string.home_demos), getString(R.string.home_demos_sub)) { startActivity(Intent(this, DemoActivity::class.java)) },
        )
        if (Diagnostics.hasProblem(this)) home.addView(card(
            TextView(this).apply { text = getString(R.string.crash_title); style(20f, 700, head = true) },
            bodyText(getString(R.string.crash_body), grey = true),
            bigButton(getString(R.string.crash_send)) { Diagnostics.share(this) },
            outlineButton(getString(R.string.crash_clear)) {
                Diagnostics.crashFile(this).delete(); Diagnostics.loadingMarker(this).delete()
                Settings(this).crashSeenAt = System.currentTimeMillis(); render()
            },
        ), 1) // near the top, where it will be seen
        setContentView(screen(home))
    }
}

/** Three short pages shown once: what Nib does, what it reads and never does, and switching it on. */
class OnboardingActivity : Activity() {
    private var step = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        step = savedInstanceState?.getInt("step") ?: 0
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putInt("step", step) }

    private fun finishWelcome() { Settings(this).welcomed = true; finish() }

    private fun render() {
        val body = when (step) {
            0 -> listOf(
                HeroView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(240)) },
                titleText(getString(R.string.setup_title)), bodyText(getString(R.string.setup_intro)),
            )
            1 -> listOf(
                titleText(getString(R.string.setup_reads_title)), bodyText(getString(R.string.setup_reads)),
                headText(getString(R.string.setup_never_title)), bodyText(getString(R.string.setup_never)),
                bodyText(getString(R.string.setup_off), grey = true),
            )
            else -> listOf(
                titleText(getString(R.string.setup_turn_title)), bodyText(getString(R.string.setup_switch_hint)),
                bigButton(getString(R.string.setup_open_settings)) { openNibSwitch() },
                outlineButton(getString(R.string.setup_open_info)) { openAppInfo() },
            )
        }
        val col = column(*body.toTypedArray())
        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f)) // pushes the button to the thumb
        col.addView(
            if (step < 2) bigButton(getString(R.string.setup_next)) { step++; render() }
            else outlineButton(getString(R.string.setup_done)) { finishWelcome() }
        )
        setContentView(screen(col))
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (step > 0) { step--; render() } else finishWelcome() }
}

/** Who to call, how Nib helps, cards for offers and saved sites. */
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val s = Settings(this)
        val name = field(getString(R.string.setup_who_name), s.trustedName)
        val phone = field(getString(R.string.setup_who_phone), s.trustedPhone).apply { inputType = InputType.TYPE_CLASS_PHONE }
        val me = field(getString(R.string.setup_your_name), s.ownerName)
        val textThem = toggle(getString(R.string.setup_text_them), s.textThem) // off unless switched on
        val voice = toggle(getString(R.string.setup_voice), s.voice)
        fun voiceText() = getString(R.string.settings_voice_button, s.voiceLabel.ifBlank { getString(R.string.settings_voice_default) })
        val voicePick = outlineButton(voiceText()) {}
        voicePick.setOnClickListener { pickVoice(this, s) { voicePick.text = voiceText() } }
        val floating = toggle(getString(R.string.setup_button), s.floatingButton)
        val online = toggle(getString(R.string.setup_online_speech), s.onlineSpeech) // off unless switched on
        val cards = field(getString(R.string.settings_cards_hint), s.cards.joinToString(", "))
        val sites = field(getString(R.string.home_sites_hint), s.savedSites.joinToString("\n"), multiline = true)

        val useCloud = toggle(getString(R.string.settings_use_cloud), s.useCloud) // off unless switched on
        val cloudUrl = field(getString(R.string.settings_cloud_url), s.cloudUrl).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
        val cloudModel = field(getString(R.string.settings_cloud_model), s.cloudModel)
        val cloudKey = field(getString(R.string.settings_cloud_key), s.cloudKey).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val laptop = outlineButton(getString(R.string.settings_use_laptop)) {
            useCloud.isChecked = true; cloudUrl.setText(LAPTOP_URL); cloudModel.setText(LAPTOP_MODEL); cloudKey.setText("")
            Toast.makeText(this, R.string.settings_laptop_set, Toast.LENGTH_LONG).show()
        }
        val cloudFields = listOf(cloudUrl, cloudModel, cloudKey)
        fun showCloud(on: Boolean) = cloudFields.forEach { it.visibility = if (on) View.VISIBLE else View.GONE }
        showCloud(s.useCloud)
        useCloud.setOnCheckedChangeListener { _, on -> showCloud(on) }

        val save = bigButton(getString(R.string.setup_save)) {
            if (useCloud.isChecked && !isSafeCloudUrl(cloudUrl.text.toString())) {
                Toast.makeText(this, R.string.settings_cloud_https, Toast.LENGTH_LONG).show()
                return@bigButton
            }
            if (useCloud.isChecked && !isValidKey(cloudKey.text.toString().trim())) {
                Toast.makeText(this, R.string.settings_cloud_bad_key, Toast.LENGTH_LONG).show()
                return@bigButton
            }
            if (!mayCarryKey(cloudUrl.text.toString())) cloudKey.setText("") // never saved for plain http
            s.useCloud = useCloud.isChecked; s.cloudUrl = cloudUrl.text.toString()
            s.cloudModel = cloudModel.text.toString(); s.cloudKey = cloudKey.text.toString()
            s.trustedName = name.text.toString(); s.trustedPhone = phone.text.toString(); s.ownerName = me.text.toString()
            s.textThem = textThem.isChecked; s.voice = voice.isChecked; s.floatingButton = floating.isChecked; s.onlineSpeech = online.isChecked
            s.savedSites = sites.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            s.cards = cards.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            // Texting needs its permission, asked only now that it was switched on.
            if (s.textThem && checkSelfPermission(android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(android.Manifest.permission.SEND_SMS), 2)
            NibService.instance?.refreshFloating()
            NibService.instance?.warmUp()
            Toast.makeText(this, R.string.setup_saved, Toast.LENGTH_SHORT).show()
        }
        setContentView(screen(column(
            titleText(getString(R.string.settings_title)),
            headText(getString(R.string.setup_who_title)), name, phone, me, textThem,
            headText(getString(R.string.settings_help)), voice, voicePick, floating, online,
            headText(getString(R.string.settings_model)), bodyText(getString(R.string.settings_model_note), grey = true),
            laptop, useCloud, cloudUrl, cloudModel, cloudKey,
            headText(getString(R.string.settings_cards)), cards,
            headText(getString(R.string.home_sites)), sites,
            FrameLayout(this).apply { minimumHeight = dp(16) },
            save,
        )))
    }
}
