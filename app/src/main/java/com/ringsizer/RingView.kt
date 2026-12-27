package com.ringsizer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.min

/**
 * Draws the measuring circle at true physical size.
 * Pinch with two fingers to grow / shrink it.
 */
class RingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Inner diameter being measured, in millimetres. */
    var diameterMm: Double = 17.3
        set(value) {
            field = value.coerceIn(MIN_MM, MAX_MM)
            invalidate()
        }

    /** Screen pixels per millimetre (from calibration or display density). */
    var pxPerMm: Float = 16f
        set(value) {
            field = value
            invalidate()
        }

    var onDiameterChanged: ((Double) -> Unit)? = null

    /**
     * Locked measurement (received by link/code, or shown from saved):
     * pinch and any touch must never change the diameter, so an
     * accidental touch while matching a ring cannot spoil the size.
     */
    var locked: Boolean = false

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.rgb(184, 134, 11) // dark goldenrod
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = Color.rgb(200, 180, 140)
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f, 8f), 0f)
    }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(184, 134, 11)
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (locked) return true // swallow the pinch, change nothing
                diameterMm *= detector.scaleFactor.toDouble()
                onDiameterChanged?.invoke(diameterMm)
                return true
            }
        }
    )

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Never let a parent scroll while measuring / pinching.
        parent?.requestDisallowInterceptTouchEvent(true)
        scaleDetector.onTouchEvent(event)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radiusPx = (diameterMm * pxPerMm / 2.0).toFloat()
        val maxR = min(width, height) / 2f - 8f
        val r = min(radiusPx, maxR)

        // dashed cross guides through the centre
        canvas.drawLine(cx - maxR, cy, cx + maxR, cy, guidePaint)
        canvas.drawLine(cx, cy - maxR, cx, cy + maxR, guidePaint)

        // the measuring circle: its line centre = the ring's inner edge
        canvas.drawCircle(cx, cy, r, circlePaint)
        canvas.drawCircle(cx, cy, 4f, centerPaint)
    }

    companion object {
        const val MIN_MM = 12.0
        const val MAX_MM = 24.0
    }
}
