package com.hush.nib

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.provider.Settings
import android.view.View
import android.view.animation.DecelerateInterpolator

/** See-through layer over the whole screen. Draws each stroke as if a pen were moving. */
class InkView(context: Context) : View(context) {
    private class Drawn(val path: Path, val color: Int, val widthDp: Float)

    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var drawn = emptyList<Drawn>()
    private var progress = 0f
    private var animator: ValueAnimator? = null

    fun show(plan: Plan, targets: List<Target>) {
        val origin = IntArray(2).also { getLocationOnScreen(it) }
        val boxes = targets.associate {
            it.id to RectF(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat())
                .apply { offset(-origin[0].toFloat(), -origin[1].toFloat()) }
        }
        drawn = plan.strokes.mapNotNull { s ->
            val box = boxes[s.target] ?: return@mapNotNull null
            when (s.ink) {
                // Slightly more than a full loop, 10 dp outside the target, ends not quite meeting.
                // Two arcs: Android takes a single arc's sweep mod 360, so 375° alone drew only 15°.
                // Kept on screen, so a full-width row still gets a visible loop.
                Ink.CIRCLE -> Drawn(Path().apply {
                    val r = RectF(box).apply {
                        inset(-10 * dp, -10 * dp)
                        val m = 6 * dp
                        val w = this@InkView.width; val h = this@InkView.height
                        if (w > 0) { left = maxOf(left, m); right = minOf(right, w - m) }
                        if (h > 0) { top = maxOf(top, m); bottom = minOf(bottom, h - m) }
                    }
                    addArc(r, -100f, 270f)
                    arcTo(r, 170f, 105f, false)
                }, Palette.BLUE, 5f)
                Ink.STRIKE -> Drawn(Path().apply {
                    moveTo(box.left, box.bottom)
                    quadTo(box.centerX(), box.centerY(), box.right, box.top)
                }, Palette.RED, 10f)
                Ink.ARROW -> {
                    val from = boxes[s.from ?: return@mapNotNull null] ?: return@mapNotNull null
                    val endX = box.centerX(); val endY = box.top - 6 * dp
                    Drawn(Path().apply {
                        moveTo(from.centerX(), from.centerY())
                        quadTo((from.centerX() + endX) / 2, minOf(from.top, box.top) - 40 * dp, endX, endY)
                        moveTo(endX, endY); lineTo(endX - 12 * dp, endY - 14 * dp)
                        moveTo(endX, endY); lineTo(endX + 12 * dp, endY - 14 * dp)
                    }, Palette.BLUE, 5f)
                }
                Ink.TICK -> Drawn(Path().apply {
                    val h = minOf(box.height(), 60 * dp)
                    val x = box.right + 14 * dp; val y = box.centerY()
                    moveTo(x, y); lineTo(x + h * 0.25f, y + h * 0.3f); lineTo(x + h * 0.8f, y - h * 0.35f)
                }, Palette.GREEN, 5f)
            }
        }
        val ms = when (plan.strokes.firstOrNull()?.ink) { Ink.STRIKE -> 200L; Ink.TICK -> 250L; else -> 450L }
        animator?.cancel()
        // If the phone is set to remove animations, ink appears at once.
        val animationsOff = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        if (animationsOff) { progress = 1f; invalidate(); return }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = DecelerateInterpolator()
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun clear() {
        animator?.cancel()
        drawn = emptyList()
        invalidate()
    }

    val isShowing get() = drawn.isNotEmpty()

    override fun onDraw(canvas: Canvas) {
        for (d in drawn) {
            val measure = PathMeasure(d.path, false)
            val part = Path()
            // Paths with several pieces (arrow heads) are drawn whole once they finish.
            if (progress >= 1f) part.set(d.path) else measure.getSegment(0f, measure.length * progress, part, true)
            // Thin white outline so ink stays visible on a busy background.
            paint.color = Color.WHITE; paint.strokeWidth = (d.widthDp + 3) * dp
            canvas.drawPath(part, paint)
            paint.color = d.color; paint.strokeWidth = d.widthDp * dp
            canvas.drawPath(part, paint)
        }
    }
}
