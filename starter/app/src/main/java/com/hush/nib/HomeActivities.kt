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

/** The drop with a pen loop drawn round it, soft cheeks and a gentle bob. The loop draws itself once. */
class HeroView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var drawnSoFar = 1f
    private var bob = 0f // 0..1, drives the float and the twinkle
    private val loop = Path().apply {
        moveTo(39f, 9f); cubicTo(62f, 2f, 91f, 18f, 94f, 46f); cubicTo(97f, 74f, 76f, 95f, 49f, 95f)
        cubicTo(22f, 95f, 5f, 76f, 6f, 48f); cubicTo(7f, 20f, 26f, 7f, 60f, 8f)
    }
    private var bobber: ValueAnimator? = null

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
        bobber = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { bob = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { bobber?.cancel(); super.onDetachedFromWindow() }

    private fun sparkle(c: Canvas, x: Float, y: Float, r: Float, colour: Int) {
        paint.style = Paint.Style.FILL; paint.color = colour
        c.drawPath(Path().apply {
            moveTo(x, y - r); quadTo(x, y, x + r, y); quadTo(x, y, x, y + r); quadTo(x, y, x - r, y); quadTo(x, y, x, y - r); close()
        }, paint)
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        canvas.translate((width - size) / 2, (height - size) / 2)
        canvas.concat(Matrix().apply { setScale(size / 100f, size / 100f) })
        // soft glow behind the drop
        paint.style = Paint.Style.FILL; paint.color = Palette.TINT
        canvas.drawCircle(50f, 52f, 46f, paint)
        sparkle(canvas, 14f, 24f, 4f + 2.5f * bob, Palette.SUN)
        sparkle(canvas, 88f, 30f, 6.5f - 2.5f * bob, Palette.PALE)
        sparkle(canvas, 84f, 80f, 3.5f + 2f * bob, Palette.PALE)
        canvas.save(); canvas.translate(0f, -2.5f * bob)
        drawDrop(canvas, paint, Palette.BLUE, 0f)
        // soft cheeks
        paint.style = Paint.Style.FILL; paint.color = 0x99B9C4FF.toInt()
        canvas.drawOval(32.5f, 66f, 40.5f, 72f, paint); canvas.drawOval(59.5f, 66f, 67.5f, 72f, paint)
        canvas.restore()
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 4f; paint.color = Palette.BLUE
        val part = Path()
        PathMeasure(loop, false).let { it.getSegment(0f, it.length * drawnSoFar, part, true) }
        canvas.drawPath(part, paint)
    }
}

/** A pastel tile with a round white badge, the way the home screen offers things to do. */
private fun Context.tile(fill: Int, badge: View, title: Int, sub: Int, onClick: () -> Unit) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    minimumHeight = dp(150)
    setPadding(dp(18), dp(16), dp(18), dp(16))
    background = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x33808CC0), rounded(fill, 28), rounded(Color.WHITE, 28))
    isClickable = true; isFocusable = true
    addView(FrameLayout(context).apply {
        background = rounded(Palette.TINT, 100)
        addView(badge, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
    }, LinearLayout.LayoutParams(dp(46), dp(46)))
    addView(View(context), LinearLayout.LayoutParams(1, dp(28))) // fixed: a weighted spacer stretched the tiles down the whole tablet
    addView(TextView(context).apply { text = getString(title); style(19f, 750, head = true); setPadding(0, dp(10), 0, 0) })
    addView(TextView(context).apply { text = getString(sub); style(14.5f, 400, Palette.SOFT); setPadding(0, dp(2), 0, 0) })
    setOnClickListener { onClick() }
}

private fun Context.glyph(text: String, colour: Int) = TextView(this).apply {
    this.text = text; style(22f, 900, colour, head = true); gravity = Gravity.CENTER; includeFontPadding = false
}

private fun Context.modeText(): Int {
    val s = Settings(this)
    return when {
        isHomePc(BuildConfig.PC_URL) -> R.string.mode_pc
        s.useCloud -> R.string.mode_cloud
        ModelDownload.installed(this) -> R.string.mode_local
        else -> R.string.mode_basic
    }
}

/** The app's front door: is Nib on, how to ask, and the things you can do inside the app itself. */
class HomeActivity : Activity() {
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper()) // not "handler": inside a View.apply that is the view's own, null until attached
    private var progress: TextView? = null
    // While the model downloads, update its percentage every 2 s; redraw the screen once it is done or stops.
    private val tick = object : Runnable {
        override fun run() {
            val s = ModelDownload.state(this@HomeActivity)
            if (s is ModelDownload.Running || s == ModelDownload.Finishing) { progress?.text = progressText(s); ticker.postDelayed(this, 2000) }
            else render()
        }
    }

    private fun progressText(s: ModelDownload.State) = when (s) {
        is ModelDownload.Running -> getString(R.string.model_dl_running, s.percent)
        ModelDownload.Finishing -> getString(R.string.model_dl_finishing)
        ModelDownload.Failed -> getString(R.string.model_dl_failed, phoneModel(this).size * 2 / 1e9)
        else -> getString(R.string.model_dl_body, phoneModel(this).size / 1e9)
    }

    override fun onPause() { super.onPause(); ticker.removeCallbacks(tick) }

    /** Offers the phone's model when it is missing: Nib is in Basic mode (or has no fallback for the cloud) until it arrives. */
    private fun brainCard(state: ModelDownload.State): View {
        progress = null
        val running = state is ModelDownload.Running || state == ModelDownload.Finishing
        return card(
            TextView(this).apply { text = getString(R.string.model_dl_title); style(20f, 700, head = true) },
            bodyText(progressText(state), grey = true).also { if (running) progress = it },
        ).apply {
            if (running) ticker.postDelayed(tick, 2000)
            else addView(bigButton(if (state == ModelDownload.Failed) getString(R.string.model_dl_retry) else getString(R.string.model_dl_start, phoneModel(this@HomeActivity).size / 1e9)) {
                ModelDownload.start(this@HomeActivity); render()
            })
        }
    }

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
        ticker.removeCallbacks(tick)
        val on = nibEnabled()
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply { text = getString(R.string.app_name); style(30f, 900, Palette.BLUE, head = true) },
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(context).apply {
                text = getString(if (on) R.string.home_chip_on else R.string.home_chip_off); style(15f, 700, Palette.INK)
                gravity = Gravity.CENTER; minHeight = dp(40); setPadding(dp(16), 0, dp(16), 0)
                background = rounded(if (on) Palette.GREEN else Palette.SUN, 100)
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
            background = rounded(if (on) Palette.GREEN else Palette.INK, 28)
            if (!on) addView(bigButton(getString(R.string.home_turn_on), Palette.SUN, Palette.INK) { openNibSwitch() })
        }

        val tiles = listOf(
            tile(Color.WHITE, TabBadge(this, Tab.CAMERA, Palette.BLUE), R.string.home_look, R.string.home_look_sub_short) { goTab(Tab.CAMERA) },
            tile(Color.WHITE, glyph("\u00d7", Palette.BLUE), R.string.home_paper_short, R.string.home_paper_sub_short) { startActivity(Intent(this, PageActivity::class.java)) },
            tile(Color.WHITE, TabBadge(this, Tab.MEMORY, Palette.BLUE), R.string.home_memory_short, R.string.home_memory_sub_short) { goTab(Tab.MEMORY) },
            tile(Color.WHITE, glyph("?", Palette.BLUE), R.string.home_guide_short, R.string.home_guide_sub_short) { startActivity(Intent(this, GuideActivity::class.java)) },
        )
        fun row(a: View, b: View) = LinearLayout(this).apply {
            addView(a, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
            addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
            layoutParams = fullWidth(12)
        }
        val demos = TextView(this).apply {
            text = getString(R.string.home_demos); style(16f, 650, Palette.BLUE); gravity = Gravity.CENTER
            minHeight = dp(52); setOnClickListener { startActivity(Intent(context, DemoActivity::class.java)) }
        }
        val home = column(
            top,
            HeroView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(200)).apply { topMargin = dp(8) } },
            titleText(getString(R.string.home_hi)).apply { style(32f, 850, head = true); gravity = Gravity.CENTER },
            bodyText(getString(R.string.home_sub), grey = true).apply { gravity = Gravity.CENTER },
            status,
            bodyText(getString(modeText()), grey = true).apply { gravity = Gravity.CENTER },
            row(tiles[0], tiles[1]), row(tiles[2], tiles[3]),
            demos,
        )
        ModelDownload.state(this).let { if (it != ModelDownload.Installed) home.addView(brainCard(it), 6) } // under the mode line
        if (Diagnostics.hasProblem(this)) home.addView(card(
            TextView(this).apply { text = getString(R.string.crash_title); style(20f, 700, head = true) },
            bodyText(getString(R.string.crash_body), grey = true),
            bigButton(getString(R.string.crash_send)) { Diagnostics.share(this) },
            outlineButton(getString(R.string.crash_clear)) {
                Diagnostics.crashFile(this).delete(); Diagnostics.loadingMarker(this).delete()
                Settings(this).crashSeenAt = System.currentTimeMillis(); render()
            },
        ), 1) // near the top, where it will be seen
        setContentView(navScreen(home, Tab.HOME))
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
        val offerHelp = toggle(getString(R.string.setup_offer_help), s.offerHelp)
        val online = toggle(getString(R.string.setup_online_speech), s.onlineSpeech) // off unless switched on
        val hindi = toggle(getString(R.string.setup_hindi), s.hindi)
        val sendPhoto = toggle(getString(R.string.setup_send_photo), s.sendPhoto) // off unless switched on
        val cards = field(getString(R.string.settings_cards_hint), s.cards.joinToString(", "))
        val sites = field(getString(R.string.home_sites_hint), s.savedSites.joinToString("\n"), multiline = true)

        val useCloud = toggle(getString(R.string.settings_use_cloud), s.useCloud) // on by default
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
            s.textThem = textThem.isChecked; s.voice = voice.isChecked; s.floatingButton = floating.isChecked; s.offerHelp = offerHelp.isChecked; s.onlineSpeech = online.isChecked
            s.hindi = hindi.isChecked; s.sendPhoto = sendPhoto.isChecked
            s.savedSites = sites.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            s.cards = cards.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            // Texting needs its permission, asked only now that it was switched on.
            if (s.textThem && checkSelfPermission(android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(android.Manifest.permission.SEND_SMS), 2)
            NibService.instance?.refreshFloating()
            NibService.instance?.warmUp()
            Toast.makeText(this, R.string.setup_saved, Toast.LENGTH_SHORT).show()
        }
        setContentView(navScreen(column(
            titleText(getString(R.string.settings_title)),
            headText(getString(R.string.setup_who_title)), name, phone, me, textThem,
            headText(getString(R.string.settings_help)), voice, voicePick, hindi, floating, offerHelp, online,
            headText(getString(R.string.settings_model)), bodyText(getString(R.string.settings_model_note), grey = true),
            laptop, useCloud, cloudUrl, cloudModel, cloudKey, sendPhoto,
            headText(getString(R.string.settings_cards)), cards,
            headText(getString(R.string.home_sites)), sites,
            FrameLayout(this).apply { minimumHeight = dp(16) },
            save,
        ), Tab.SETTINGS))
    }
}
