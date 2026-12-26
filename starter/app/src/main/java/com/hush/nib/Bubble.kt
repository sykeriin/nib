package com.hush.nib

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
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
        val size = minOf(width, height).toFloat()
        val grow = if (mood == Mood.LISTENING) 1f + 0.1f * phase else 1f
        val hop = if (mood == Mood.DONE) -8f * phase else if (mood == Mood.THINKING) -4f * phase else 0f
        c.save()
        c.translate((width - size) / 2, (height - size) / 2)
        // The logo is drawn on a 100 unit square; the drop sits between x 28..72 and y 17..81.
        c.scale(size / 66f, size / 66f); c.translate(-17f, -16f + hop)
        c.scale(grow, grow, 50f, 50f)
        drawDrop(c, p, colour(), if (mood == Mood.THINKING) -3f else 0f)
        c.restore()
    }
}

/** The logo's drop and eyes, on a 100 by 100 canvas. */
fun drawDrop(c: Canvas, p: Paint, colour: Int, look: Float) {
    p.style = Paint.Style.FILL; p.color = colour
    c.drawPath(android.graphics.Path().apply {
        moveTo(50f, 17f); cubicTo(57f, 31f, 72f, 42f, 72f, 59f)
        arcTo(28f, 37f, 72f, 81f, 0f, 180f, false)
        cubicTo(28f, 42f, 43f, 31f, 50f, 17f); close()
    }, p)
    p.color = Color.WHITE
    c.drawOval(38.9f, 54.6f + look, 46.1f, 65.4f + look, p); c.drawOval(53.9f, 54.6f + look, 61.1f, 65.4f + look, p)
}

/** The drop, the words and the X, in their own small window. Never covers the target. */
/** [settings] adds a mute button that flips the same "say each step out loud" setting; [hush] stops speech already playing. */
class Bubble(private val context: Context, private val settings: Settings? = null, private val hush: () -> Unit = {}) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: View? = null

    val isShowing get() = view != null

    fun show(say: String, near: Target?, mood: Mood, actionLabel: String? = null, onAction: (() -> Unit)? = null, onClose: () -> Unit, high: Boolean = false) {
        hide()
        val screenH = context.resources.displayMetrics.heightPixels
        val bg = if (mood == Mood.NOT_SURE) Palette.INK else Color.WHITE
        val fg = if (mood == Mood.NOT_SURE) Color.WHITE else Palette.INK
        val drop = DropView(context).apply { this.mood = mood; layoutParams = LinearLayout.LayoutParams(context.dp(if (high) 36 else 48), context.dp(if (high) 42 else 56)) }
        val text = TextView(context).apply {
            this.text = say; style(if (high) 17f else 20f, 700, fg, head = true); setPadding(context.dp(10), 0, context.dp(6), 0)
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text)
            if (actionLabel != null && onAction != null) addView(Button(context).apply {
                this.text = actionLabel; isAllCaps = false; style(if (high) 17f else 20f, 700, Color.WHITE, head = true)
                background = context.rounded(Palette.BLUE, 100); minimumHeight = context.dp(if (high) 48 else 56); minHeight = context.dp(if (high) 48 else 56)
                if (high) layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(context.dp(10), context.dp(6), 0, 0) }
                if (high) setPadding(context.dp(20), 0, context.dp(20), 0)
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
            background = context.rounded(bg, 28, Palette.PALE)
            setPadding(context.dp(10), context.dp(6), context.dp(2), context.dp(6))
            addView(drop)
            addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            settings?.let { s ->
                val mute = TextView(context)
                fun label() { mute.text = if (s.voice) "🔊" else "🔇"; mute.contentDescription = context.getString(if (s.voice) R.string.bubble_mute else R.string.bubble_unmute) }
                label(); mute.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f); mute.gravity = Gravity.CENTER; mute.minWidth = context.dp(56); mute.minimumHeight = context.dp(56)
                mute.setOnClickListener { s.voice = !s.voice; if (!s.voice) hush(); label() }
                addView(mute)
            }
            addView(close)
            elevation = context.dp(6).toFloat()
        }
        val frame = android.widget.FrameLayout(context).apply {
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
            addView(row)
        }
        // Sit below the target if it is high on the screen, above it if it is low, so it never covers it.
        val lp = overlayParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, touchable = true)
        if (high) { // clear of the keyboard and the box they may be typing in
            lp.gravity = Gravity.TOP; lp.y = context.dp(88)
        } else if (near != null && near.top < screenH / 2) {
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
            background = context.rounded(Color.WHITE, 32, Palette.PALE)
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
