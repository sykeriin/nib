package com.hush.nib

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** The same colours as the website. Red is only ever used for a scam stop. */
object Palette {
    val BLUE = Color.parseColor("#3D5AFE")
    val INK = Color.parseColor("#161C3D")
    val SOFT = Color.parseColor("#465079")
    val WATER = Color.parseColor("#EDF1FE")
    val TINT = Color.parseColor("#E5EBFF")
    val PALE = Color.parseColor("#B9C4FF")
    val RED = Color.parseColor("#D6272C")
    val GREEN = Color.parseColor("#12B886")
    val SUN = Color.parseColor("#FFC02E")
}

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()

fun Context.rounded(fill: Int, radiusDp: Int = 20, strokeColor: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(dp(2), strokeColor)
    }

private fun Context.pressable(fill: Int, radiusDp: Int, stroke: Int? = null) =
    RippleDrawable(ColorStateList.valueOf(0x33808CC0), rounded(fill, radiusDp, stroke), null)

/** Gabarito for headings, Onest for everything else. Both are variable fonts, so weight is set on the axis. */
fun TextView.style(sp: Float, weight: Int = 400, color: Int = Palette.INK, head: Boolean = false) {
    typeface = context.resources.getFont(if (head) R.font.gabarito else R.font.onest)
    // A throwaway value first: the same value is skipped after the typeface is replaced, and null crashed on Android 16 (API 36.1).
    fontVariationSettings = "'wght' ${weight + 1}"
    fontVariationSettings = "'wght' $weight"
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    setTextColor(color)
}

fun Context.titleText(text: CharSequence) = TextView(this).apply {
    this.text = text; style(30f, 800, head = true); setLineSpacing(0f, 0.98f)
    setPadding(0, dp(4), 0, dp(8))
}

fun Context.headText(text: CharSequence) = TextView(this).apply {
    this.text = text; style(21f, 700, head = true); setPadding(0, dp(24), 0, dp(4))
}

/** Body text is 18 sp or more, and follows the phone's text size because it is in sp. */
fun Context.bodyText(text: CharSequence, grey: Boolean = false, bold: Boolean = false) = TextView(this).apply {
    this.text = text; style(18f, if (bold) 650 else 400, if (grey) Palette.SOFT else Palette.INK)
    setLineSpacing(0f, 1.15f)
    setPadding(0, dp(5), 0, dp(5))
}

fun Context.fullWidth(top: Int = 12) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top) }

/** Pill buttons, at least 56 dp tall. */
fun Context.bigButton(text: CharSequence, fill: Int = Palette.BLUE, textColor: Int = Color.WHITE, heightDp: Int = 56, onClick: () -> Unit) =
    Button(this).apply {
        this.text = text; isAllCaps = false; style(19f, 700, textColor, head = true)
        background = pressable(fill, 100); stateListAnimator = null
        minimumHeight = dp(heightDp); minHeight = dp(heightDp)
        setPadding(dp(20), dp(8), dp(20), dp(8))
        layoutParams = fullWidth()
        setOnClickListener { onClick() }
    }

fun Context.outlineButton(text: CharSequence, onClick: () -> Unit) =
    bigButton(text, Color.WHITE, Palette.INK, 56, onClick).apply { background = pressable(Color.WHITE, 100, Palette.PALE) }

fun Context.field(hint: String, value: String = "", multiline: Boolean = false) = EditText(this).apply {
    this.hint = hint; setText(value); style(18f); setHintTextColor(Palette.SOFT)
    background = rounded(Color.WHITE, 16, Palette.PALE)
    setPadding(dp(16), dp(14), dp(16), dp(14))
    minHeight = dp(56)
    if (multiline) {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        gravity = Gravity.TOP; minLines = 3
    }
    layoutParams = fullWidth(10)
}

fun Context.toggle(label: CharSequence, on: Boolean) = Switch(this).apply {
    text = label; style(18f); isChecked = on; minHeight = dp(60)
    thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Palette.BLUE, Color.WHITE))
    trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Palette.PALE, Palette.SOFT))
    layoutParams = fullWidth(4)
}

/** A white panel on the water background. */
fun Context.card(vararg children: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(Color.WHITE, 24)
    setPadding(dp(20), dp(16), dp(20), dp(18))
    layoutParams = fullWidth()
    children.forEach { addView(it) }
}

/** A tappable card with a title and one line of explanation. */
fun Context.choice(title: CharSequence, sub: CharSequence, onClick: () -> Unit) = card(
    TextView(this).apply { text = title; style(20f, 700, head = true) },
    TextView(this).apply { text = sub; style(16f, 400, Palette.SOFT); setPadding(0, dp(2), 0, 0) },
).apply {
    background = pressable(Color.WHITE, 24)
    isClickable = true; isFocusable = true
    setOnClickListener { onClick() }
}

fun Context.column(vararg children: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(22), dp(20), dp(22), dp(32))
    children.forEach { addView(it) }
}

/** Android draws apps behind the status and navigation bars now, so every screen pads itself clear of them. */
fun View.clearOfSystemBars() = apply {
    // Android 10 does not draw apps behind the bars, so there is nothing to clear there.
    if (android.os.Build.VERSION.SDK_INT >= 30) setOnApplyWindowInsetsListener { v, insets ->
        val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
        v.setPadding(i.left, i.top, i.right, i.bottom)
        insets
    }
}

fun Context.screen(content: View): View = ScrollView(this).apply {
    setBackgroundColor(Palette.WATER); isFillViewport = true; clipToPadding = false
    addView(content)
    clearOfSystemBars()
}

// ---- Navigation: a bottom bar for the four main places, a back arrow for everything else ----

enum class Tab(val label: Int, val screen: Class<out android.app.Activity>) {
    HOME(R.string.nav_home, HomeActivity::class.java),
    CAMERA(R.string.nav_camera, CameraActivity::class.java),
    MEMORY(R.string.nav_memory, MemoryActivity::class.java),
    SETTINGS(R.string.nav_settings, SettingsActivity::class.java),
}

/** Moves to another main place. Home stays underneath, so Back from any tab lands on Home. */
fun android.app.Activity.goTab(tab: Tab) {
    if (tab.screen == this::class.java) return
    val go = android.content.Intent(this, tab.screen).addFlags(android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION)
    if (tab == Tab.HOME) go.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
    startActivity(go)
    if (this !is HomeActivity && tab != Tab.HOME) finish()
    @Suppress("DEPRECATION") overridePendingTransition(0, 0)
}

/** A small line drawing for each tab, so the bar needs no image files. */
internal class TabIcon(context: Context, private val tab: Tab) : View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    var tint = Palette.SOFT
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(c: android.graphics.Canvas) {
        val s = minOf(width, height) / 24f
        c.translate((width - 24 * s) / 2, (height - 24 * s) / 2); c.scale(s, s)
        paint.color = tint; paint.strokeWidth = 2f
        val p = android.graphics.Path()
        when (tab) {
            Tab.HOME -> { p.moveTo(3f, 11f); p.lineTo(12f, 3f); p.lineTo(21f, 11f); p.moveTo(5f, 9.5f); p.lineTo(5f, 21f); p.lineTo(19f, 21f); p.lineTo(19f, 9.5f)
                p.moveTo(10f, 21f); p.lineTo(10f, 14f); p.lineTo(14f, 14f); p.lineTo(14f, 21f) }
            Tab.CAMERA -> { c.drawRoundRect(2.5f, 6.5f, 21.5f, 20f, 3f, 3f, paint); c.drawCircle(12f, 13f, 4f, paint)
                p.moveTo(8f, 6.5f); p.lineTo(9.5f, 4f); p.lineTo(14.5f, 4f); p.lineTo(16f, 6.5f) }
            Tab.MEMORY -> { p.moveTo(5f, 4f); p.lineTo(19f, 4f); p.moveTo(5f, 10f); p.lineTo(19f, 10f); p.moveTo(5f, 16f); p.lineTo(13f, 16f)
                p.moveTo(5f, 21f); p.lineTo(10f, 21f); c.drawCircle(18f, 18.5f, 3f, paint) }
            Tab.SETTINGS -> { p.moveTo(4f, 7f); p.lineTo(20f, 7f); p.moveTo(4f, 17f); p.lineTo(20f, 17f)
                c.drawCircle(9f, 7f, 2.6f, android.graphics.Paint(paint).apply { style = android.graphics.Paint.Style.FILL; color = Palette.WATER })
                c.drawCircle(9f, 7f, 2.6f, paint)
                c.drawCircle(15f, 17f, 2.6f, android.graphics.Paint(paint).apply { style = android.graphics.Paint.Style.FILL; color = Palette.WATER })
                c.drawCircle(15f, 17f, 2.6f, paint) }
        }
        c.drawPath(p, paint)
    }
}

private fun android.app.Activity.navBar(current: Tab): View = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    setBackgroundColor(Color.WHITE); elevation = dp(8).toFloat()
    Tab.values().forEach { tab ->
        val on = tab == current
        val colour = if (on) Palette.BLUE else Palette.SOFT
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8)); minimumHeight = dp(64)
            contentDescription = getString(tab.label); isClickable = true; isFocusable = true
            if (on) isSelected = true
            addView(TabIcon(context, tab).apply { tint = colour }, LinearLayout.LayoutParams(dp(28), dp(28)))
            addView(TextView(context).apply { text = getString(tab.label); style(13f, if (on) 800 else 550, colour); gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0) })
            setOnClickListener { goTab(tab) }
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
    }
}

/** A main screen: scrolling content with the bottom bar under it, both kept clear of the system bars. */
fun android.app.Activity.navScreen(content: View, current: Tab, background: android.graphics.drawable.Drawable? = null): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    if (background != null) this.background = background else setBackgroundColor(Palette.WATER)
    addView(ScrollView(context).apply { isFillViewport = true; addView(capWidth(content)) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
    addView(navBar(current), LinearLayout.LayoutParams(MATCH, WRAP))
    clearOfSystemBars()
}

/** A left-pointing arrow, 48 dp square, for going back. */
private class ArrowBack(context: Context) : View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
        color = Palette.INK
    }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(c: android.graphics.Canvas) {
        val s = minOf(width, height) / 24f
        c.translate((width - 24 * s) / 2, (height - 24 * s) / 2); c.scale(s, s)
        paint.strokeWidth = 2.4f
        val p = android.graphics.Path().apply { moveTo(19f, 12f); lineTo(5f, 12f); moveTo(11f, 5.5f); lineTo(4.5f, 12f); lineTo(11f, 18.5f) }
        c.drawPath(p, paint)
    }
}

/** The row at the top of a second-level screen: a back arrow and a title. */
fun android.app.Activity.backBar(title: CharSequence = "", onBack: () -> Unit = { finish() }): View = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(8), dp(6), dp(16), dp(6))
    addView(FrameLayout(context).apply {
        contentDescription = getString(R.string.nav_back); isClickable = true; isFocusable = true
        background = RippleDrawable(ColorStateList.valueOf(0x33808CC0), null, rounded(Color.WHITE, 100))
        addView(ArrowBack(context), FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
        setOnClickListener { onBack() }
    }, LinearLayout.LayoutParams(dp(48), dp(48)))
    addView(TextView(context).apply { text = title; style(20f, 700, head = true); setPadding(dp(8), 0, 0, 0) }, LinearLayout.LayoutParams(0, WRAP, 1f))
}

/** A second-level screen: back bar on top, scrolling content under it. */
fun android.app.Activity.backScreen(content: View, title: CharSequence = "", onBack: () -> Unit = { finish() }): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; setBackgroundColor(Palette.WATER)
    addView(backBar(title, onBack), LinearLayout.LayoutParams(MATCH, WRAP))
    addView(ScrollView(context).apply { isFillViewport = true; addView(capWidth(content)) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
    clearOfSystemBars()
}

/** A tab's line drawing in a chosen colour, for tiles. */
fun TabBadge(context: Context, tab: Tab, colour: Int): View = TabIcon(context, tab).also { it.tint = colour }

/** On a tablet, content stays a phone-ish column in the middle instead of stretching across the screen. */
private fun Context.capWidth(content: View): View =
    if (resources.configuration.screenWidthDp <= 760) content
    else FrameLayout(this).apply { addView(content, FrameLayout.LayoutParams(dp(700), WRAP, Gravity.CENTER_HORIZONTAL)) }
