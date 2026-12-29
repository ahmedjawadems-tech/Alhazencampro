package com.jawad.honorcam

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.exp
import kotlin.math.ln

/** Horizontal log-scale dial from 0.5x to 100x. Drag sideways to zoom. */
class ZoomWheelView @JvmOverloads constructor(
    ctx: Context, attrs: AttributeSet? = null
) : View(ctx, attrs) {

    var listener: ((Float) -> Unit)? = null
    var minZoom = 0.5f
    var maxZoom = 100f
    var zoom = 1f
        set(v) { field = v.coerceIn(minZoom, maxZoom); invalidate() }

    private val majors = floatArrayOf(0.5f, 1f, 2f, 3f, 6f, 10f, 20f, 50f, 100f)
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAAFFFFFF.toInt(); strokeWidth = 3f }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textSize = 34f; textAlign = Paint.Align.CENTER
    }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFB300.toInt(); strokeWidth = 5f }
    private var lastX = 0f

    private fun pxPerLn() = width * 0.42f

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val base = ln(zoom)
        for (m in majors) {
            val x = cx + (ln(m) - base) * pxPerLn()
            if (x < -40 || x > width + 40) continue
            c.drawLine(x, 14f, x, 44f, tick)
            c.drawText(if (m < 1f || m % 1f != 0f) "%.1f".format(m) else "${m.toInt()}", x, 82f, text)
        }
        // minor ticks between decades
        var d = 0.5f
        while (d < maxZoom) {
            for (k in 1..9) {
                val v = d * k
                if (v < minZoom || v > maxZoom) continue
                val x = cx + (ln(v) - base) * pxPerLn()
                if (x in 0f..width.toFloat()) c.drawLine(x, 14f, x, 28f, tick)
            }
            d *= 10f
        }
        c.drawLine(cx, 0f, cx, 50f, mark)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - lastX; lastX = e.x
                val nz = exp(ln(zoom) - dx / pxPerLn()).coerceIn(minZoom, maxZoom)
                zoom = nz
                listener?.invoke(nz)
            }
        }
        return true
    }
}
