package com.jawad.honorcam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import kotlin.math.abs

/**
 * Gyroscope-guided strip stitching. Every time the phone has turned by one strip's worth of angle,
 * a centre strip of the live preview is stored; the strips are joined side by side. No blending or AI.
 */
class PanoramaSession(
    private val ctx: Context,
    private val hFovDeg: Float,
    private val grab: () -> Bitmap?,
    private val onProgress: (Int) -> Unit,
    private val onAutoFinish: () -> Unit
) : SensorEventListener {

    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val strips = ArrayList<Bitmap>()
    private val stripFrac = 0.15f
    private val maxStrips = 45
    private var yaw = 0f
    private var lastCap = 0f
    private var lastT = 0L
    private var first = true
    var running = false
        private set

    fun start(): Boolean {
        val g = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) ?: return false
        strips.clear(); yaw = 0f; lastCap = 0f; lastT = 0L; first = true
        running = true
        sm.registerListener(this, g, SensorManager.SENSOR_DELAY_GAME, Handler(Looper.getMainLooper()))
        return true
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (!running) return
        if (lastT != 0L) {
            val dt = (e.timestamp - lastT) / 1e9f
            yaw += Math.toDegrees((e.values[1] * dt).toDouble()).toFloat()
        }
        lastT = e.timestamp
        val step = hFovDeg * stripFrac
        if (first || abs(yaw - lastCap) >= step) {
            first = false
            lastCap = yaw
            val b = grab() ?: return
            val sw = (b.width * stripFrac).toInt().coerceAtLeast(2)
            val x = (b.width - sw) / 2
            strips.add(Bitmap.createBitmap(b, x, 0, sw, b.height))
            onProgress(strips.size)
            if (strips.size >= maxStrips) onAutoFinish()
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    fun cancel() {
        running = false
        sm.unregisterListener(this)
        strips.forEach { it.recycle() }
        strips.clear()
    }

    /** Stops capturing and returns the stitched image, or null if too little was captured. */
    fun finish(): Bitmap? {
        running = false
        sm.unregisterListener(this)
        if (strips.size < 3) { strips.forEach { it.recycle() }; strips.clear(); return null }
        val panRight = yaw < 0f // turning right gives negative rotation about the device's vertical axis
        val list = if (panRight) strips else strips.reversed()
        val sw = list[0].width
        val out = Bitmap.createBitmap(sw * list.size, list[0].height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        list.forEachIndexed { i, s -> c.drawBitmap(s, (i * sw).toFloat(), 0f, null) }
        strips.forEach { it.recycle() }
        strips.clear()
        return out
    }
}
