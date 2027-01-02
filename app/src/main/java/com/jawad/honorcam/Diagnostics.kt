package com.jawad.honorcam

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import kotlin.math.hypot

/** Plain-text dump of every camera the phone exposes to apps. Used to tune the lens mapping. */
object Diagnostics {
    fun dump(ctx: Context): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val sb = StringBuilder()
        sb.append("Alhazen Cam Pro diagnostics\n")
        sb.append("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n\n")
        try {
            sb.append("Camera ids: ${cm.cameraIdList.joinToString()}\n")
            if (Build.VERSION.SDK_INT >= 30) sb.append("Concurrent sets: ${cm.concurrentCameraIds}\n")
            sb.append("\n")
            for (id in cm.cameraIdList) {
                val c = cm.getCameraCharacteristics(id)
                val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_BACK -> "BACK"
                    CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
                    else -> "EXTERNAL"
                }
                val sz = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val focals = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val equiv = if (sz != null && focals != null && focals.isNotEmpty())
                    focals[0] * 43.267f / hypot(sz.width, sz.height) else 0f
                val pix = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                val maxOut = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    ?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height }
                sb.append("Camera $id  $facing\n")
                sb.append("  sensor array: ${pix?.width}x${pix?.height}  ")
                sb.append("(${"%.1f".format((pix?.width ?: 0) * (pix?.height ?: 0) / 1e6)} MP)\n")
                sb.append("  largest JPEG: ${maxOut?.width}x${maxOut?.height}\n")
                sb.append("  focal: ${focals?.joinToString { "%.2f".format(it) }} mm  (about ${"%.0f".format(equiv)} mm equivalent)\n")
                sb.append("  apertures: ${c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.joinToString()}\n")
                sb.append("  min focus distance: ${c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)} diopters\n")
                if (Build.VERSION.SDK_INT >= 30) {
                    val r = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                    sb.append("  zoom ratio range: ${r?.lower} to ${r?.upper}\n")
                }
                val ranges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                sb.append("  fps ranges: ${ranges?.joinToString { "${it.lower}-${it.upper}" }}\n")
                sb.append("  ISO range: ${c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)}\n")
                sb.append("  exposure range ns: ${c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)}\n")
                sb.append("  physical ids: ${c.physicalCameraIds.joinToString()}\n")
                sb.append(extra(c, "  "))
                for (pid in c.physicalCameraIds) {
                    sb.append("  -- physical camera $pid\n")
                    try {
                        val pc = cm.getCameraCharacteristics(pid)
                        val ps = pc.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                        val pf = pc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                        val pz = pc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                        val peq = if (pz != null && pf != null && pf.isNotEmpty()) pf[0] * 43.267f / hypot(pz.width, pz.height) else 0f
                        sb.append("    sensor array: ${ps?.width}x${ps?.height}, focal ${pf?.joinToString()} mm (about ${"%.0f".format(peq)} mm equiv)\n")
                        sb.append(extra(pc, "    "))
                    } catch (t: Throwable) {
                        sb.append("    not readable by apps (${t.javaClass.simpleName})\n")
                    }
                }
                sb.append("\n")
            }
        } catch (t: Throwable) {
            sb.append("Error: ${t.message}\n")
        }
        return sb.toString()
    }

    /** Largest JPEG, ultra-high-resolution capability and the maximum-resolution stream sizes, if any. */
    @android.annotation.SuppressLint("NewApi")
    private fun extra(c: CameraCharacteristics, ind: String): String {
        val sb = StringBuilder()
        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        sb.append("$ind" + "capabilities: ${caps?.joinToString()}  (16 = ultra-high-resolution sensor)\n")
        val std = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.JPEG)
            ?.maxByOrNull { it.width.toLong() * it.height }
        sb.append("$ind" + "largest standard JPEG: ${std?.width}x${std?.height}\n")
        if (Build.VERSION.SDK_INT >= 31) {
            val mr = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)
            val big = mr?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height }
            val raw = mr?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width.toLong() * it.height }
            val act = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE_MAXIMUM_RESOLUTION)
            sb.append("$ind" + "max-resolution mode: JPEG ${big?.width}x${big?.height}, RAW ${raw?.width}x${raw?.height}, active array ${act?.width()}x${act?.height()}\n")
        }
        return sb.toString()
    }
}
