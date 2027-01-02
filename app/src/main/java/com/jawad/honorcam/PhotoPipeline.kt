package com.jawad.honorcam

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.BlendMode
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.pdf.PdfDocument
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.util.Random
import kotlin.math.max
import kotlin.math.min

/**
 * Deterministic, non-AI post-processing of a saved JPEG:
 * centre crop (1:1 and extra digital zoom), fixed colour-matrix filters, film grain,
 * a plain global soften for Beauty, a text watermark and document levelling.
 */
object PhotoPipeline {

    class Job(
        val src: File,
        val zoomCrop: Float = 1f,
        val square: Boolean = false,
        val filter: PhotoFilter = PhotoFilter.all[0],
        val beauty: Float = 0f,
        val watermark: String? = null,
        val quality: Int = 95,
        val doc: Boolean = false,
        val bw: Boolean = false
    )

    fun needsWork(j: Job) =
        j.zoomCrop > 1.01f || j.square || !j.filter.isDefault || j.beauty > 0.01f ||
            j.watermark != null || j.doc

    /** Returns true when [out] was written. On out-of-memory it retries at half and quarter size. */
    fun process(j: Job, out: File): Boolean {
        var sample = if (j.doc) 2 else 1
        for (attempt in 0 until 3) {
            try {
                render(j, out, sample)
                return true
            } catch (e: OutOfMemoryError) {
                sample *= 2
            } catch (t: Throwable) {
                return false
            }
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun render(j: Job, out: File, sample: Int) {
        val path = j.src.absolutePath
        val exif0 = ExifInterface(path)
        val ori = exif0.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val rot = ori == ExifInterface.ORIENTATION_ROTATE_90 || ori == ExifInterface.ORIENTATION_ROTATE_270 ||
            ori == ExifInterface.ORIENTATION_TRANSPOSE || ori == ExifInterface.ORIENTATION_TRANSVERSE

        val bo = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bo)
        val rw = bo.outWidth
        val rh = bo.outHeight
        val dw = if (rot) rh else rw
        val dh = if (rot) rw else rh

        var cw = dw
        var ch = dh
        if (j.square) { val s = min(dw, dh); cw = s; ch = s }
        cw = ((cw / max(1f, j.zoomCrop)).toInt()) and 1.inv()
        ch = ((ch / max(1f, j.zoomCrop)).toInt()) and 1.inv()
        val rcw = if (rot) ch else cw
        val rch = if (rot) cw else ch
        val left = (rw - rcw) / 2
        val top = (rh - rch) / 2
        val outW = max(1, rcw / sample)
        val outH = max(1, rch / sample)

        val matrix = if (j.doc) docMatrix(path, j.bw) else j.filter.colorMatrix()
        if (j.beauty > 0.01f) {
            val b = 1f + 0.06f * j.beauty
            matrix.postConcat(ColorMatrix().apply { setScale(b, b, b, 1f) })
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix) }
        val soft = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (j.beauty * 0.55f * 255f).toInt() }

        var dest = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(dest)
        val dec = BitmapRegionDecoder.newInstance(path, false)
        try {
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bandRows = 512 * sample
            var y = 0
            while (y < rch) {
                val h = min(bandRows, rch - y)
                val band = dec.decodeRegion(Rect(left, top + y, left + rcw, top + y + h), opts)
                if (band != null) {
                    val dy = y / sample
                    canvas.drawBitmap(band, 0f, dy.toFloat(), paint)
                    if (j.beauty > 0.01f) {
                        val small = Bitmap.createScaledBitmap(
                            band, max(1, band.width / 6), max(1, band.height / 6), true
                        )
                        canvas.drawBitmap(
                            small, null, Rect(0, dy, band.width, dy + band.height), soft
                        )
                        small.recycle()
                    }
                    band.recycle()
                }
                y += bandRows
            }
        } finally {
            dec.recycle()
        }

        if (j.filter.grain > 0f && !j.doc) addGrain(canvas, outW, outH, j.filter.grain)

        var newOri = ori
        if ((j.watermark != null || j.doc) && ori != ExifInterface.ORIENTATION_NORMAL) {
            val deg = exif0.rotationDegrees.toFloat()
            val flipped = exif0.isFlipped
            if (deg != 0f || flipped) {
                val m = Matrix()
                if (flipped) m.postScale(-1f, 1f)
                m.postRotate(deg)
                val r = Bitmap.createBitmap(dest, 0, 0, dest.width, dest.height, m, true)
                dest.recycle()
                dest = r
                newOri = ExifInterface.ORIENTATION_NORMAL
            }
        }
        if (j.watermark != null) {
            val c2 = Canvas(dest)
            val ts = min(dest.width, dest.height) * 0.03f
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA000000.toInt(); textSize = ts }
            val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = ts }
            val x = ts
            val yy = dest.height - ts
            c2.drawText(j.watermark, x + 2f, yy + 2f, shadow)
            c2.drawText(j.watermark, x, yy, txt)
        }

        FileOutputStream(out).use { dest.compress(Bitmap.CompressFormat.JPEG, j.quality, it) }
        val w = dest.width
        val h = dest.height
        dest.recycle()

        copyExif(exif0, out, newOri, w, h)
    }

    private val EXIF_TAGS = arrayOf(
        "DateTime", "DateTimeOriginal", "DateTimeDigitized", "Make", "Model", "ExposureTime", "FNumber",
        "ISOSpeedRatings", "PhotographicSensitivity", "FocalLength", "FocalLengthIn35mmFilm",
        "WhiteBalance", "Flash", "ExposureBiasValue", "GPSLatitude", "GPSLatitudeRef", "GPSLongitude",
        "GPSLongitudeRef", "GPSAltitude", "GPSAltitudeRef", "GPSTimeStamp", "GPSDateStamp"
    )

    private fun copyExif(from: ExifInterface, out: File, ori: Int, w: Int, h: Int) {
        try {
            val to = ExifInterface(out.absolutePath)
            for (t in EXIF_TAGS) from.getAttribute(t)?.let { to.setAttribute(t, it) }
            to.setAttribute(ExifInterface.TAG_ORIENTATION, ori.toString())
            to.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, w.toString())
            to.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, h.toString())
            to.saveAttributes()
        } catch (_: Throwable) {
        }
    }

    private fun addGrain(c: Canvas, w: Int, h: Int, amount: Float) {
        val n = 256
        val px = IntArray(n * n)
        val rnd = Random(7)
        for (i in px.indices) {
            val v = 128 + (rnd.nextGaussian() * 40).toInt().coerceIn(-127, 127)
            px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val tile = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        val shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val s = max(1f, min(w, h) / 1500f)
        shader.setLocalMatrix(Matrix().apply { setScale(s, s) })
        val p = Paint().apply {
            this.shader = shader
            blendMode = BlendMode.SOFT_LIGHT
            alpha = (amount * 255f).toInt().coerceIn(0, 255)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        tile.recycle()
    }

    /** Document look: stretch levels so paper goes white and ink goes dark. Optional black & white. */
    private fun docMatrix(path: String, bw: Boolean): ColorMatrix {
        val o = BitmapFactory.Options().apply { inSampleSize = 16 }
        val small = BitmapFactory.decodeFile(path, o)
        var lo = 0
        var hi = 255
        if (small != null) {
            val hist = IntArray(256)
            val px = IntArray(small.width * small.height)
            small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
            for (p in px) {
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                hist[(r * 30 + g * 59 + b * 11) / 100]++
            }
            val total = px.size
            var acc = 0
            for (i in 0..255) { acc += hist[i]; if (acc >= total * 0.02) { lo = i; break } }
            acc = 0
            for (i in 255 downTo 0) { acc += hist[i]; if (acc >= total * 0.25) { hi = i; break } }
            small.recycle()
        }
        if (hi - lo < 40) { lo = 0; hi = 255 }
        val scale = 255f / (hi - lo)
        val off = -lo * scale
        val m = ColorMatrix()
        if (bw) m.setSaturation(0f)
        m.postConcat(ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, off,
            0f, scale, 0f, 0f, off,
            0f, 0f, scale, 0f, off,
            0f, 0f, 0f, 1f, 0f
        )))
        return m
    }

    // =========================================================================================
    // HDR: classic exposure fusion of a -2 / 0 / +2 EV bracket. Pixels are weighted by how well
    // exposed they are (mid-tones win, clipped shadows and highlights lose), with smoothed weights.
    // No AI, no scene guessing.

    fun hdrFuse(files: List<File>, out: File, ref: Int, quality: Int): Boolean {
        var sample = 1
        for (attempt in 0 until 3) {
            try {
                fuseRender(files, out, ref.coerceIn(0, files.size - 1), quality, sample)
                return true
            } catch (e: OutOfMemoryError) {
                sample *= 2
            } catch (t: Throwable) {
                return false
            }
        }
        return false
    }

    private fun boxBlur(a: FloatArray, w: Int, h: Int, r: Int) {
        if (r < 1) return
        val tmp = FloatArray(max(w, h))
        // horizontal
        for (y in 0 until h) {
            val o = y * w
            var sum = 0f
            for (x in -r..r) sum += a[o + x.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[x] = sum / (2 * r + 1)
                sum += a[o + (x + r + 1).coerceIn(0, w - 1)] - a[o + (x - r).coerceIn(0, w - 1)]
            }
            for (x in 0 until w) a[o + x] = tmp[x]
        }
        // vertical
        for (x in 0 until w) {
            var sum = 0f
            for (y in -r..r) sum += a[y.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                tmp[y] = sum / (2 * r + 1)
                sum += a[(y + r + 1).coerceIn(0, h - 1) * w + x] - a[(y - r).coerceIn(0, h - 1) * w + x]
            }
            for (y in 0 until h) a[y * w + x] = tmp[y]
        }
    }

    @Suppress("DEPRECATION")
    private fun fuseRender(files: List<File>, out: File, ref: Int, quality: Int, sample: Int) {
        val n = files.size
        val bo = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(files[0].absolutePath, bo)
        val rw = bo.outWidth
        val rh = bo.outHeight
        val ow = max(1, rw / sample)
        val oh = max(1, rh / sample)

        // 1. weight maps at low resolution
        val lowS = 4 * sample
        val lw = max(2, rw / lowS)
        val lh = max(2, rh / lowS)
        val wts = Array(n) { FloatArray(lw * lh) }
        for (i in 0 until n) {
            val raw = BitmapFactory.decodeFile(files[i].absolutePath, BitmapFactory.Options().apply { inSampleSize = lowS })
            val bm = if (raw.width != lw || raw.height != lh) Bitmap.createScaledBitmap(raw, lw, lh, true) else raw
            val px = IntArray(lw * lh)
            bm.getPixels(px, 0, lw, 0, 0, lw, lh)
            for (k in px.indices) {
                val p = px[k]
                val r = ((p shr 16) and 0xFF) / 255f
                val g = ((p shr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                val l = 0.299f * r + 0.587f * g + 0.114f * b
                val d = l - 0.5f
                val expo = Math.exp((-(d * d) / 0.08f).toDouble()).toFloat()
                val sat = max(r, max(g, b)) - min(r, min(g, b))
                wts[i][k] = expo * (0.2f + sat) + 1e-4f
            }
            if (bm !== raw) bm.recycle()
            raw.recycle()
            val rad = max(2, lw / 48)
            boxBlur(wts[i], lw, lh, rad)
            boxBlur(wts[i], lw, lh, rad)
        }
        for (k in 0 until lw * lh) {
            var sum = 0f
            for (i in 0 until n) sum += wts[i][k]
            for (i in 0 until n) wts[i][k] = wts[i][k] / sum
        }

        // 2. blend in bands at full resolution
        val dest = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        val decs = files.map { BitmapRegionDecoder.newInstance(it.absolutePath, false) }
        try {
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bandH = 256
            val x1 = IntArray(ow); val x2 = IntArray(ow); val tx = FloatArray(ow)
            for (x in 0 until ow) {
                val fx = if (ow > 1) x * (lw - 1f) / (ow - 1) else 0f
                x1[x] = fx.toInt().coerceIn(0, lw - 1)
                x2[x] = min(x1[x] + 1, lw - 1)
                tx[x] = fx - x1[x]
            }
            var y0 = 0
            while (y0 < oh) {
                val h = min(bandH, oh - y0)
                val bands = decs.map { it.decodeRegion(Rect(0, y0 * sample, rw, (y0 + h) * sample), opts) }
                val bw = bands.minOf { it.width }
                val bh = bands.minOf { it.height }
                val pix = Array(n) { IntArray(bw * bh).also { a -> bands[it].getPixels(a, 0, bw, 0, 0, bw, bh) } }
                val res = IntArray(bw * bh)
                for (yy in 0 until bh) {
                    val fy = if (oh > 1) (y0 + yy) * (lh - 1f) / (oh - 1) else 0f
                    val ya = fy.toInt().coerceIn(0, lh - 1)
                    val yb = min(ya + 1, lh - 1)
                    val ty = fy - ya
                    for (xx in 0 until bw) {
                        val xa = x1[xx]; val xb = x2[xx]; val fxr = tx[xx]
                        var r = 0f; var g = 0f; var b = 0f
                        for (i in 0 until n) {
                            val wi = wts[i]
                            val top = wi[ya * lw + xa] * (1 - fxr) + wi[ya * lw + xb] * fxr
                            val bot = wi[yb * lw + xa] * (1 - fxr) + wi[yb * lw + xb] * fxr
                            val wv = top * (1 - ty) + bot * ty
                            val p = pix[i][yy * bw + xx]
                            r += wv * ((p shr 16) and 0xFF)
                            g += wv * ((p shr 8) and 0xFF)
                            b += wv * (p and 0xFF)
                        }
                        res[yy * bw + xx] = (0xFF shl 24) or (r.toInt().coerceIn(0, 255) shl 16) or
                            (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)
                    }
                }
                dest.setPixels(res, 0, bw, 0, y0, bw, bh)
                bands.forEach { it.recycle() }
                y0 += bandH
            }
        } finally {
            decs.forEach { it.recycle() }
        }

        FileOutputStream(out).use { dest.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        dest.recycle()
        val exif = ExifInterface(files[ref].absolutePath)
        val ori = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        copyExif(exif, out, ori, ow, oh)
    }

    /** Joins processed page JPEGs into one A4-width PDF. */
    fun exportPdf(pages: List<File>, out: File) {
        val pdf = PdfDocument()
        try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            pages.forEachIndexed { i, f ->
                val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return@forEachIndexed
                val w = 595
                val h = (w * bmp.height.toFloat() / bmp.width).toInt()
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                page.canvas.drawBitmap(bmp, null, Rect(0, 0, w, h), paint)
                pdf.finishPage(page)
                bmp.recycle()
            }
            FileOutputStream(out).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    }
}
