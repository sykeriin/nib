package com.hush.nib

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

enum class Mood { LISTENING, THINKING, DRAWING, WAITING, DONE, DANGER, NOT_SURE }

/** The ink drop with two eyes. It never bounces in danger or when it is unsure. */
class DropView(context: Context) : View(context) {
    var mood = Mood.WAITING
        set(v) { field = v; updateMotion(); invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var animator: ValueAnimator? = null

    private fun colour() = when (mood) {
        Mood.DONE -> Palette.GREEN
        Mood.DANGER -> Palette.RED
        Mood.NOT_SURE -> Color.GRAY
        else -> Palette.BLUE
    }

    private fun updateMotion() {
        animator?.cancel(); phase = 0f
        val moves = mood == Mood.LISTENING || mood == Mood.THINKING || mood == Mood.DONE
        val off = android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        if (!moves || off) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (mood == Mood.DONE) 400 else 900
            repeatCount = if (mood == Mood.DONE) 0 else ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { animator?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val grow = if (mood == Mood.LISTENING) 1f + 0.12f * phase else 1f
        val lift = if (mood == Mood.DONE) -6f * phase * resources.displayMetrics.density else if (mood == Mood.THINKING) -3f * phase * resources.displayMetrics.density else 0f
        c.save(); c.translate(0f, lift); c.scale(grow, grow, w / 2, h / 2)
        p.color = colour(); p.style = Paint.Style.FILL
        // A round drop with a small point at the top.
        c.drawCircle(w / 2, h * 0.58f, w * 0.38f, p)
        val tip = android.graphics.Path().apply {
            moveTo(w / 2, h * 0.04f); lineTo(w * 0.28f, h * 0.38f); lineTo(w * 0.72f, h * 0.38f); close()
        }
        c.drawPath(tip, p)
        p.color = Color.WHITE
        val eyeY = h * 0.58f - if (mood == Mood.THINKING) h * 0.05f else 0f
        val r = if (mood == Mood.DANGER) w * 0.10f else w * 0.07f
        c.drawCircle(w * 0.38f, eyeY, r, p); c.drawCircle(w * 0.62f, eyeY, r, p)
        p.color = Palette.BLACK
        val look = if (mood == Mood.WAITING) w * 0.025f else 0f
        c.drawCircle(w * 0.38f + look, eyeY, r * 0.5f, p); c.drawCircle(w * 0.62f + look, eyeY, r * 0.5f, p)
        c.restore()
    }
}

/** The drop, the words and the X, in their own small window. Never covers the target. */
class Bubble(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: View? = null

    val isShowing get() = view != null

    fun show(say: String, near: Target?, mood: Mood, actionLabel: String? = null, onAction: (() -> Unit)? = null, onClose: () -> Unit) {
        hide()
        val screenH = context.resources.displayMetrics.heightPixels
        val bg = if (mood == Mood.NOT_SURE) Palette.BLACK else Color.WHITE
        val fg = if (mood == Mood.NOT_SURE) Color.WHITE else Palette.BLACK
        val drop = DropView(context).apply { this.mood = mood; layoutParams = LinearLayout.LayoutParams(context.dp(48), context.dp(56)) }
        val text = TextView(context).apply {
            this.text = say; setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); typeface = Typeface.DEFAULT_BOLD
            setTextColor(fg); setPadding(context.dp(10), 0, context.dp(6), 0)
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text)
            if (actionLabel != null && onAction != null) addView(Button(context).apply {
                this.text = actionLabel; isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); setTextColor(Color.WHITE)
                background = context.rounded(Palette.BLUE, 14); minimumHeight = context.dp(56); minHeight = context.dp(56)
                setOnClickListener { onAction() }
            })
        }
        val close = TextView(context).apply {
            this.text = "✕"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f); setTextColor(fg)
            gravity = Gravity.CENTER; minWidth = context.dp(56); minimumHeight = context.dp(56)
            contentDescription = "Stop"
            setOnClickListener { onClose() }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = context.rounded(bg, 20, Palette.PALE_BLUE)
            setPadding(context.dp(10), context.dp(6), context.dp(2), context.dp(6))
            addView(drop)
            addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(close)
            elevation = context.dp(6).toFloat()
        }
        val frame = android.widget.FrameLayout(context).apply {
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
            addView(row)
        }
        // Sit below the target if it is high on the screen, above it if it is low, so it never covers it.
        val lp = overlayParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, touchable = true)
        if (near != null && near.top < screenH / 2) {
            lp.gravity = Gravity.TOP; lp.y = near.bottom + context.dp(28)
        } else if (near != null) {
            lp.gravity = Gravity.BOTTOM; lp.y = screenH - near.top + context.dp(28)
        } else {
            lp.gravity = Gravity.BOTTOM; lp.y = context.dp(96)
        }
        wm.addView(frame, lp)
        view = frame
    }

    /** A bigger card that slides up from the bottom, for the price answer. */
    fun showSheet(title: String, lines: List<String>, mood: Mood, buttonLabel: String, onButton: () -> Unit) {
        hide()
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = context.rounded(Color.WHITE, 24, Palette.PALE_BLUE)
            setPadding(context.dp(20), context.dp(16), context.dp(20), context.dp(20))
            elevation = context.dp(8).toFloat()
            val head = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(DropView(context).apply { this.mood = mood; layoutParams = LinearLayout.LayoutParams(context.dp(48), context.dp(56)) })
                addView(context.titleText(title).apply { setPadding(context.dp(10), 0, 0, 0) })
            }
            addView(head)
            lines.filter { it.isNotBlank() }.forEach { addView(context.bodyText(it)) }
            addView(context.bigButton(buttonLabel) { onButton() })
        }
        val frame = android.widget.FrameLayout(context).apply { setPadding(context.dp(10), 0, context.dp(10), context.dp(10)); addView(col) }
        val lp = overlayParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, touchable = true)
        lp.gravity = Gravity.BOTTOM
        wm.addView(frame, lp)
        view = frame
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }
}

/** Windows drawn over other apps by the accessibility service. */
fun overlayParams(w: Int, h: Int, touchable: Boolean): WindowManager.LayoutParams {
    var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    if (touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    return WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT)
}
