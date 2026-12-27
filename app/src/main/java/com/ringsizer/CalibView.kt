package com.ringsizer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * Calibration shape: a rectangle (match a bank card's short side,
 * 53.98 mm) or a circle (match a coin). Pinch or use the slider
 * until the shape is exactly the size of the real object on screen.
 */
class CalibView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Mode { CARD, COIN }

    var mode: Mode = Mode.CARD
        set(value) {
            field = value
            invalidate()
        }

    /** Width (card) or diameter (coin) of the shape, in pixels. */
    var sizePx: Float = 800f
        set(value) {
            field = value.coerceIn(200f, 4000f)
            invalidate()
        }

    var onSizeChanged: ((Float) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.rgb(46, 125, 159)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(40, 46, 125, 159)
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                sizePx *= detector.scaleFactor
                onSizeChanged?.invoke(sizePx)
                return true
            }
        }
    )

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        when (mode) {
            Mode.CARD -> {
                // rectangle whose width = card short side (53.98 mm);
                // height keeps the card's 85.60 : 53.98 proportion
                val w = sizePx
                val h = sizePx * (85.60f / 53.98f)
                canvas.drawRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, fillPaint)
                canvas.drawRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, paint)
            }
            Mode.COIN -> {
                val r = sizePx / 2f
                canvas.drawCircle(cx, cy, r, fillPaint)
                canvas.drawCircle(cx, cy, r, paint)
            }
        }
    }
}
