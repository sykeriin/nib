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
    fontVariationSettings = null // otherwise the same value is skipped after the typeface is replaced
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
