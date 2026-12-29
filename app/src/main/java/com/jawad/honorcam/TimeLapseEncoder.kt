package com.jawad.honorcam

import android.graphics.Bitmap
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.io.File

/** Turns a stream of bitmaps into an H.264 MP4 playing at [fps]; timestamps are synthetic. */
class TimeLapseEncoder(out: File, width: Int, height: Int, private val fps: Int = 30) {
    val w = (width / 16) * 16
    val h = (height / 16) * 16
    private val codec: MediaCodec = MediaCodec.createEncoderByType("video/avc")
    private val surface: Surface
    private val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private var track = -1
    private var started = false
    private var outFrames = 0L
    var frames = 0
        private set
    private val info = MediaCodec.BufferInfo()

    init {
        val f = MediaFormat.createVideoFormat("video/avc", w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 5).coerceAtMost(40_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        surface = codec.createInputSurface()
        codec.start()
    }

    fun addFrame(b: Bitmap) {
        val c = surface.lockHardwareCanvas()
        try {
            c.drawBitmap(b, null, Rect(0, 0, w, h), null)
        } finally {
            surface.unlockCanvasAndPost(c)
        }
        frames++
        drain(false)
    }

    private fun drain(end: Boolean) {
        if (end) codec.signalEndOfInputStream()
        while (true) {
            val i = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                i == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                }
                i >= 0 -> {
                    val buf = codec.getOutputBuffer(i)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && started && buf != null) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        info.presentationTimeUs = outFrames * 1_000_000L / fps
                        outFrames++
                        muxer.writeSampleData(track, buf, info)
                    }
                    codec.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    fun finish() {
        try {
            drain(true)
        } catch (_: Throwable) {
        }
        try { codec.stop() } catch (_: Throwable) {}
        codec.release()
        surface.release()
        try { if (started) muxer.stop() } catch (_: Throwable) {}
        muxer.release()
    }
}
