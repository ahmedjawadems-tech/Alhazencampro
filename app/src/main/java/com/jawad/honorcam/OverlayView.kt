package com.jawad.honorcam

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Grid lines, spirit-level and tap-to-focus ring drawn over the preview. */
class OverlayView @JvmOverloads constructor(
    ctx: Context, attrs: AttributeSet? = null
) : View(ctx, attrs), SensorEventListener {

    var showGrid = true
        set(v) { field = v; invalidate() }
    var showLevel = true
        set(v) { field = v; invalidate() }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x88FFFFFF.toInt(); strokeWidth = 2f; style = Paint.Style.STROKE
    }
    private val levelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 4f; style = Paint.Style.STROKE
    }
    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFD54F.toInt(); strokeWidth = 4f; style = Paint.Style.STROKE
    }

    private var roll = 0f      // degrees, 0 = phone upright
    private var flat = false   // phone lying flat on a table
    private var fx = -1f
    private var fy = -1f
    private var focusUntil = 0L
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onDetachedFromWindow() {
        sm.unregisterListener(this)
        super.onDetachedFromWindow()
    }

    fun showFocus(x: Float, y: Float) {
        fx = x; fy = y
        focusUntil = System.currentTimeMillis() + 1200
        invalidate()
    }

    override fun onSensorChanged(e: SensorEvent) {
        val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
        flat = abs(z) > 8.5f
        roll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
        if (showLevel) invalidate()
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (showGrid) {
            for (i in 1..2) {
                c.drawLine(w * i / 3f, 0f, w * i / 3f, h, line)
                c.drawLine(0f, h * i / 3f, w, h * i / 3f, line)
            }
        }
        if (showLevel) {
            if (flat) {
                // flat-lay: a crosshair that moves with tilt
                val cx = w / 2f; val cy = h / 2f
                levelPaint.color = 0xFFFFFFFF.toInt()
                c.drawLine(cx - 30f, cy, cx + 30f, cy, levelPaint)
                c.drawLine(cx, cy - 30f, cx, cy + 30f, levelPaint)
            } else {
                val ok = abs(roll) < 1f || abs(abs(roll) - 90f) < 1f
                levelPaint.color = if (ok) 0xFF4CAF50.toInt() else 0xFFFFFFFF.toInt()
                c.save()
                c.rotate(-roll, w / 2f, h / 2f)
                c.drawLine(w / 2f - 70f, h / 2f, w / 2f + 70f, h / 2f, levelPaint)
                c.restore()
            }
        }
        val now = System.currentTimeMillis()
        if (now < focusUntil && fx >= 0f) {
            focusPaint.alpha = (255 * ((focusUntil - now) / 1200f)).toInt().coerceIn(0, 255)
            c.drawCircle(fx, fy, 70f, focusPaint)
            postInvalidateOnAnimation()
        }
    }

    @Suppress("unused")
    private fun dist(a: Float, b: Float) = hypot(a, b)
}
