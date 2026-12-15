package com.hush.nib

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator

/** See-through layer over the whole screen. Draws each stroke as if a pen were moving. */
class InkView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5 * dp
        strokeCap = Paint.Cap.ROUND
    }
    private var paths = emptyList<Pair<Path, Int>>()
    private var progress = 0f
    private var animator: ValueAnimator? = null

    fun show(plan: Plan, targets: List<Target>) {
        val origin = IntArray(2).also { getLocationOnScreen(it) }
        val boxes = targets.associate {
            it.id to RectF(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat())
                .apply { offset(-origin[0].toFloat(), -origin[1].toFloat()) }
        }
        paths = plan.strokes.map { s ->
            val box = boxes.getValue(s.target)
            when (s.ink) {
                Ink.CIRCLE -> Path().apply {
                    addArc(RectF(box).apply { inset(-10 * dp, -10 * dp) }, -100f, 375f)
                } to BLUE
                Ink.STRIKE -> Path().apply {
                    moveTo(box.left, box.bottom)
                    quadTo(box.centerX(), box.centerY(), box.right, box.top)
                } to RED
                Ink.ARROW -> {
                    val from = boxes.getValue(s.from!!)
                    Path().apply {
                        moveTo(from.centerX(), from.centerY())
                        quadTo((from.centerX() + box.centerX()) / 2, minOf(from.top, box.top) - 40 * dp, box.centerX(), box.top)
                    } to BLUE
                }
            }
        }
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            interpolator = DecelerateInterpolator()
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun clear() {
        animator?.cancel()
        paths = emptyList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        for ((path, color) in paths) {
            paint.color = color
            val measure = PathMeasure(path, false)
            val part = Path()
            measure.getSegment(0f, measure.length * progress, part, true)
            canvas.drawPath(part, paint)
        }
    }

    private companion object {
        val BLUE = Color.parseColor("#3D5AFE")
        val RED = Color.parseColor("#E5383B")
    }
}
