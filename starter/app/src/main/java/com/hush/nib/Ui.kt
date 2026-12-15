package com.hush.nib

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Colours from the design doc. Red is only ever used for a scam stop. */
object Palette {
    val BLUE = Color.parseColor("#3D5AFE")
    val RED = Color.parseColor("#E5383B")
    val GREEN = Color.parseColor("#12B886")
    val YELLOW = Color.parseColor("#FFC53D")
    val BLACK = Color.parseColor("#14161C")
    val GREY_TEXT = Color.parseColor("#5E6778")
    val PALE_GREY = Color.parseColor("#EEF1F6")
    val PALE_BLUE = Color.parseColor("#B9C4FF")
}

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()

fun Context.rounded(fill: Int, radiusDp: Int = 16, strokeColor: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(dp(2), strokeColor)
    }

/** Titles: a serif, bold, 26 sp. */
fun Context.titleText(text: CharSequence) = TextView(this).apply {
    this.text = text; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); setTextColor(Palette.BLACK)
    setPadding(0, dp(8), 0, dp(8))
}

/** Body text is 18 sp or more, and follows the phone's text size because it is in sp. */
fun Context.bodyText(text: CharSequence, grey: Boolean = false, bold: Boolean = false) = TextView(this).apply {
    this.text = text; setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
    setTextColor(if (grey) Palette.GREY_TEXT else Palette.BLACK)
    if (bold) typeface = Typeface.DEFAULT_BOLD
    setPadding(0, dp(6), 0, dp(6))
}

/** Buttons are at least 56 dp tall. */
fun Context.bigButton(text: CharSequence, fill: Int = Palette.BLUE, textColor: Int = Color.WHITE, heightDp: Int = 56, onClick: () -> Unit) =
    Button(this).apply {
        this.text = text; isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); setTextColor(textColor)
        background = rounded(fill, 16)
        minimumHeight = dp(heightDp); minHeight = dp(heightDp)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }
        setOnClickListener { onClick() }
    }

fun Context.outlineButton(text: CharSequence, onClick: () -> Unit) =
    bigButton(text, Color.WHITE, Palette.BLACK, 56, onClick).apply { background = rounded(Color.WHITE, 16, Palette.PALE_BLUE) }

fun Context.field(hint: String, value: String = "", multiline: Boolean = false) = EditText(this).apply {
    this.hint = hint; setText(value); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
    setTextColor(Palette.BLACK); setHintTextColor(Palette.PALE_BLUE)
    background = rounded(Color.WHITE, 12, Palette.PALE_BLUE)
    setPadding(dp(14), dp(12), dp(14), dp(12))
    minHeight = dp(56)
    if (multiline) { isSingleLine = false; gravity = Gravity.TOP; minLines = 3 }
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
}

fun Context.card(vararg children: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(Palette.PALE_GREY, 16)
    setPadding(dp(16), dp(12), dp(16), dp(12))
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) }
    children.forEach { addView(it) }
}
