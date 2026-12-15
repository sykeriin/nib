package com.hush.nib

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The red stop. A dim layer that takes touches (so a code can't be typed underneath by accident),
 * a red strike over the code boxes, the reason, and three choices. Back and Home are never blocked:
 * they are system keys, and the service closes this panel when either one is used.
 */
class StopPanel(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private val handler = Handler(Looper.getMainLooper())
    val isShowing get() = root != null

    class Actions(
        val onCall: () -> Unit, val onLeave: () -> Unit, val onContinue: () -> Unit,
        val onRealBank: () -> Unit,
    )

    fun show(reason: String, trustedLabel: String, hasTrusted: Boolean, hasFingerprint: Boolean, strikes: List<Target>, a: Actions) {
        hide()
        val ink = InkView(context)
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = context.rounded(Color.WHITE, 24, Palette.RED)
            setPadding(context.dp(20), context.dp(16), context.dp(20), context.dp(16))
            elevation = context.dp(10).toFloat()

            // "Stop" is a word, not only a colour.
            addView(TextView(context).apply {
                text = context.getString(R.string.stop_title); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f); background = context.rounded(Palette.RED, 12)
                setPadding(context.dp(14), context.dp(10), context.dp(14), context.dp(10))
            })
            addView(context.bodyText(reason))
            addView(context.bodyText(context.getString(R.string.stop_nib_can_miss), grey = true))
            // Biggest button first: 72 dp, green, near-black text.
            addView(context.bigButton(
                if (hasTrusted) context.getString(R.string.stop_call_leo, trustedLabel) else context.getString(R.string.stop_call_someone),
                Palette.GREEN, Palette.BLACK, 72
            ) { a.onCall() })
            addView(context.outlineButton(context.getString(R.string.stop_leave)) { a.onLeave() })
            addView(continueView(hasFingerprint, a.onContinue))
            addView(TextView(context).apply {
                text = context.getString(R.string.stop_real_bank); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(Palette.GREY_TEXT); gravity = Gravity.CENTER; minHeight = context.dp(56)
                setOnClickListener { a.onRealBank() }
            })
        }
        val frame = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#66000000"))
            isClickable = true
            addView(ink, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(context.dp(10), 0, context.dp(10), context.dp(10))
            })
        }
        val lp = overlayParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, touchable = true)
        wm.addView(frame, lp)
        root = frame
        frame.post {
            // One rising slash through each code box, or through the middle of the page if none were found.
            val boxes = strikes.ifEmpty {
                val m = context.resources.displayMetrics
                listOf(Target(1, "page", m.widthPixels / 5, m.heightPixels / 4, m.widthPixels * 4 / 5, m.heightPixels / 3))
            }
            ink.show(Plan("", boxes.map { Stroke(Ink.STRIKE, it.id) }), boxes)
        }
    }

    /** With a fingerprint set up: plain text. Without: hold for 5 seconds. */
    private fun continueView(hasFingerprint: Boolean, onContinue: () -> Unit): View = TextView(context).apply {
        text = context.getString(if (hasFingerprint) R.string.stop_continue_finger else R.string.stop_continue_hold)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); setTextColor(Palette.GREY_TEXT)
        gravity = Gravity.CENTER; minHeight = context.dp(56)
        if (hasFingerprint) setOnClickListener { onContinue() }
        else {
            val fire = Runnable { onContinue() }
            setOnTouchListener { _, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> handler.postDelayed(fire, 5000)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(fire)
                }
                true
            }
        }
    }

    fun hide() {
        root?.let { runCatching { wm.removeView(it) } }
        root = null
    }
}
