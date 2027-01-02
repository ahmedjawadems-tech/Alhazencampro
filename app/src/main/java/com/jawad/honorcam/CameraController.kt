package com.jawad.honorcam

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.location.Location
import android.location.LocationManager
import android.util.Log
import android.util.Range
import android.util.Size
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Owns the CameraX session: binding per mode, zoom, manual controls, photo and video capture. */
@OptIn(ExperimentalCamera2Interop::class)
class CameraController(
    private val act: AppCompatActivity,
    private val previewView: PreviewView,
    private val prefs: Prefs
) {
    data class Cam(
        val id: String,
        val front: Boolean,
        val info: CameraInfo,
        val equivMm: Float,
        val isoRange: Range<Int>?,
        val expRange: Range<Long>?,
        val apertures: FloatArray?,
        val minFocusDiopter: Float,
        val sceneModes: IntArray?,
        val hFovDeg: Float,
        val fpsRanges: Array<Range<Int>>?
    )

    private var provider: ProcessCameraProvider? = null
    var camera: Camera? = null
        private set
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    val backCams = ArrayList<Cam>()
    val frontCams = ArrayList<Cam>()
    var cam: Cam? = null
        private set

    // ---- user-controlled state --------------------------------------------------------------
    var flash = Tri.OFF
    var hdr = Tri.AUTO
    var night = false
    var manualExposure = false
    var iso = 100
    var shutterNs = 10_000_000L
    var evIndex = 0
    var afMode = 0               // 0 continuous, 1 single, 2 manual
    var focusDiopter = 0f
    var wbIndex = 0              // 0 auto, 1 incandescent, 2 fluorescent, 3 daylight, 4 cloudy
    var aperture: Float? = null
    var mode = Mode.PHOTO
    var latestLocation: Location? = null
    private var vcFront: VideoCapture<Recorder>? = null
    private var recFront: Recording? = null
    private var targetFps = 0

    // ---- live values read from the camera ----------------------------------------------------
    @Volatile var liveIso = 0
    @Volatile var liveExpNs = 0L
    @Volatile var liveAperture = 0f
    @Volatile var liveFocus = 0f

    /** Zoom the sensor can't do is finished by cropping (photo) and scaling (preview). */
    var extraCrop = 1f
        private set
    var zoomTotal = 1f
        private set

    fun captureSize(): Size? = imageCapture?.resolutionInfo?.resolution
    fun hasVideo() = videoCapture != null
    fun isRecording() = recording != null || recFront != null
    fun maxFps(): Int = cam?.fpsRanges?.maxOfOrNull { it.upper } ?: 30

    // =========================================================================================
    fun init(onReady: () -> Unit, onError: (String) -> Unit) {
        val f = ProcessCameraProvider.getInstance(act)
        f.addListener({
            try {
                provider = f.get()
                discover()
                onReady()
            } catch (t: Throwable) {
                onError(t.message ?: "Camera provider failed")
            }
        }, ContextCompat.getMainExecutor(act))
    }

    private fun discover() {
        backCams.clear(); frontCams.clear()
        val p = provider ?: return
        for (info in p.availableCameraInfos) {
            val c2 = Camera2CameraInfo.from(info)
            val focal = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 0f
            val size = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val equiv = if (size != null && focal > 0f) focal * 43.267f / hypot(size.width, size.height) else 0f
            val cam = Cam(
                id = c2.cameraId,
                front = info.lensFacing == CameraSelector.LENS_FACING_FRONT,
                info = info,
                equivMm = equiv,
                isoRange = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE),
                expRange = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE),
                apertures = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES),
                minFocusDiopter = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
                sceneModes = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES),
                fpsRanges = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES),
                hFovDeg = if (size != null && focal > 0f)
                    Math.toDegrees(2.0 * Math.atan((min(size.width, size.height) / (2f * focal)).toDouble())).toFloat()
                else 60f
            )
            if (cam.front) frontCams.add(cam) else if (info.lensFacing == CameraSelector.LENS_FACING_BACK) backCams.add(cam)
        }
        // Camera "0" is the main logical camera on this phone, so it goes first
        backCams.sortBy { it.id.toIntOrNull() ?: 99 }
        frontCams.sortBy { it.id.toIntOrNull() ?: 99 }
    }

    // =========================================================================================
    /** Binds the use cases the mode needs. Returns a note when something had to fall back. */
    fun bind(front: Boolean, m: Mode, aspect: Aspect, camIndex: Int = 0): String? {
        val p = provider ?: return "Camera not ready"
        val list = if (front) frontCams else backCams
        val c = list.getOrNull(camIndex) ?: list.firstOrNull() ?: return "No ${if (front) "front" else "back"} camera"
        cam = c
        mode = m
        stopRecordingQuiet()

        val selector = CameraSelector.Builder()
            .addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == c.id } }
            .build()

        val wide = aspect.use169
        val wantHi = (prefs.maxRes || m == Mode.HIGH_RES) && !m.video
        var note: String? = null

        data class Attempt(val hi: Boolean, val fps: Int?, val stab: Boolean)

        val maxFps = c.fpsRanges?.maxOfOrNull { it.upper } ?: 30
        val want = when {
            m == Mode.SLOW_MO -> maxFps
            m == Mode.MOVIE -> 24
            else -> prefs.videoFps
        }
        val eff = min(want, maxFps)
        if (m.video && m != Mode.SLOW_MO && want > maxFps) {
            note = "$want fps is not offered to apps by this phone. Recording at a steady $eff fps."
        }
        if (m == Mode.SLOW_MO && maxFps <= 30) {
            note = "This phone gives apps only $maxFps fps, so slow-mo is choppy. 2x looks best."
        }
        vcFront = null
        recFront = null

        val attempts = if (m.video) {
            listOf(Attempt(false, eff, true), Attempt(false, eff, false), Attempt(false, null, false))
        } else {
            if (wantHi) listOf(Attempt(true, null, false), Attempt(false, null, false)) else listOf(Attempt(false, null, false))
        }

        for ((i, a) in attempts.withIndex()) {
            try {
                p.unbindAll()
                val preview = buildPreview(wide, a.stab)
                val uses = ArrayList<UseCase>()
                uses.add(preview)
                if (m.video) {
                    videoCapture = buildVideo(a.fps)
                    imageCapture = null
                    uses.add(videoCapture!!)
                } else {
                    imageCapture = buildImage(wide, a.hi)
                    videoCapture = null
                    uses.add(imageCapture!!)
                }
                camera = p.bindToLifecycle(act, selector, *uses.toTypedArray())
                targetFps = a.fps ?: 0
                if (m.video) {
                    if (a.fps == null) note = "Frame rate lock not available, using the phone's default"
                } else if (i > 0) {
                    note = "Maximum resolution not available, using standard"
                }
                previewView.scaleType = PreviewView.ScaleType.FILL_CENTER
                applyFlash(flash)
                applyOptions()
                return note
            } catch (t: Throwable) {
                Log.w(TAG, "bind attempt $i failed", t)
            }
        }
        camera = null
        return "Could not open this camera for ${m.label}"
    }

    private fun buildPreview(wide: Boolean, stab: Boolean = false): Preview {
        val sel = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                if (wide) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            ).build()
        val b = Preview.Builder().setResolutionSelector(sel)
        if (stab) b.setPreviewStabilizationEnabled(true)
        Camera2Interop.Extender(b).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult
            ) {
                result.get(android.hardware.camera2.CaptureResult.SENSOR_SENSITIVITY)?.let { liveIso = it }
                result.get(android.hardware.camera2.CaptureResult.SENSOR_EXPOSURE_TIME)?.let { liveExpNs = it }
                result.get(android.hardware.camera2.CaptureResult.LENS_APERTURE)?.let { liveAperture = it }
                result.get(android.hardware.camera2.CaptureResult.LENS_FOCUS_DISTANCE)?.let { liveFocus = it }
            }
        })
        return b.build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
    }

    private fun buildImage(wide: Boolean, hi: Boolean): ImageCapture {
        val rs = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                if (wide) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            )
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
        if (hi) rs.setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
        return ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(rs.build())
            .setJpegQuality(prefs.jpegQuality)
            .build()
    }

    private fun buildVideo(fps: Int?): VideoCapture<Recorder> {
        val q = when (prefs.videoQuality) {
            "fhd" -> listOf(Quality.FHD, Quality.HD, Quality.SD)
            "hd" -> listOf(Quality.HD, Quality.SD)
            else -> listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
        }
        val bitrate = when (prefs.videoQuality) {
            "fhd" -> 28_000_000
            "hd" -> 14_000_000
            else -> 60_000_000
        }
        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.fromOrderedList(q, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
            )
            .setTargetVideoEncodingBitRate(bitrate)
            .build()
        val b = VideoCapture.Builder(recorder)
        if (fps != null) b.setTargetFrameRate(Range(fps, fps))
        return b.build()
    }

    // =========================================================================================
    fun applyFlash(t: Tri) {
        flash = t
        val c = cam ?: return
        imageCapture?.flashMode = if (c.front) ImageCapture.FLASH_MODE_OFF else when (t) {
            Tri.ON -> ImageCapture.FLASH_MODE_ON
            Tri.AUTO -> ImageCapture.FLASH_MODE_AUTO
            Tri.OFF -> ImageCapture.FLASH_MODE_OFF
        }
        if (mode.video && !c.front) camera?.cameraControl?.enableTorch(t == Tri.ON)
    }

    /** Pushes all manual / scene settings to the camera as extra capture-request options. */
    fun applyOptions() {
        val cam = cam ?: return
        val ctl = camera?.cameraControl ?: return
        val b = CaptureRequestOptions.Builder()

        val sceneOk = { s: Int -> cam.sceneModes?.contains(s) == true }
        if (night && sceneOk(CaptureRequest.CONTROL_SCENE_MODE_NIGHT)) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE)
            b.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_NIGHT)
        } else if (hdr == Tri.ON && sceneOk(CaptureRequest.CONTROL_SCENE_MODE_HDR)) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE)
            b.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_HDR)
        }

        if (manualExposure) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            val isoOk = cam.isoRange?.let { iso.coerceIn(it.lower, it.upper) } ?: iso
            val exp = cam.expRange?.let { shutterNs.coerceIn(it.lower, it.upper) } ?: shutterNs
            b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, isoOk)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exp)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, max(exp, 33_333_333L))
        }

        when (afMode) {
            1 -> b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
            2 -> {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDiopter)
            }
        }

        val awb = when (wbIndex) {
            1 -> CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT
            2 -> CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT
            3 -> CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT
            4 -> CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
            else -> null
        }
        if (awb != null) b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, awb)

        aperture?.let { b.setCaptureRequestOption(CaptureRequest.LENS_APERTURE, it) }

        // steady frame rate: a fixed range stops the phone dropping to 10-15 fps in dim light
        if (mode.video && targetFps > 0 &&
            cam.fpsRanges?.any { it.lower == targetFps && it.upper == targetFps } == true
        ) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(targetFps, targetFps))
        }

        try {
            Camera2CameraControl.from(ctl).setCaptureRequestOptions(b.build())
        } catch (t: Throwable) {
            Log.w(TAG, "options rejected", t)
        }
        try { ctl.setExposureCompensationIndex(evIndex) } catch (_: Throwable) {}
    }

    fun evRange(): Range<Int> = camera?.cameraInfo?.exposureState?.exposureCompensationRange ?: Range(0, 0)
    fun evStep(): Float = camera?.cameraInfo?.exposureState?.exposureCompensationStep?.toFloat() ?: 0f

    // =========================================================================================
    fun zoomMin(): Float = camera?.cameraInfo?.zoomState?.value?.minZoomRatio ?: 1f
    fun zoomMax(): Float = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f

    /** Total zoom: the camera does what it can, the rest is a centre crop. Returns the zoom actually applied. */
    fun setZoom(total: Float): Float {
        val lo = zoomMin()
        val hi = zoomMax()
        val t = max(lo, total)
        val camZ = min(max(t, lo), hi)
        camera?.cameraControl?.setZoomRatio(camZ)
        extraCrop = if (camZ > 0f) max(1f, t / camZ) else 1f
        zoomTotal = camZ * extraCrop
        previewView.scaleX = extraCrop
        previewView.scaleY = extraCrop
        return zoomTotal
    }

    fun focusAt(x: Float, y: Float) {
        if (afMode == 2) return
        val c = camera ?: return
        try {
            val pt = previewView.meteringPointFactory.createPoint(x, y)
            c.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
        } catch (_: Throwable) {}
    }

    // =========================================================================================
    @SuppressLint("MissingPermission")
    private fun lastLocation(): Location? {
        if (!prefs.location) return null
        latestLocation?.let { return it }
        val ok = ContextCompat.checkSelfPermission(act, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(act, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!ok) return null
        return try {
            val lm = act.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        } catch (_: Throwable) { null }
    }

    fun takePhoto(file: File, onOk: () -> Unit, onErr: (String) -> Unit) {
        val ic = imageCapture ?: return onErr("Photo not available in this mode")
        val front = cam?.front == true
        val md = ImageCapture.Metadata().apply {
            isReversedHorizontal = front && prefs.mirror
            location = lastLocation()
        }
        val opts = ImageCapture.OutputFileOptions.Builder(file).setMetadata(md).build()
        ic.takePicture(opts, ContextCompat.getMainExecutor(act), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) = onOk()
            override fun onError(e: ImageCaptureException) = onErr(e.message ?: "Capture failed")
        })
    }

    // =========================================================================================
    fun startRecording(file: File, audio: Boolean, onStart: () -> Unit, onDone: (Boolean, String?) -> Unit): Boolean {
        val vc = videoCapture ?: return false
        var pending = vc.output.prepareRecording(act, FileOutputOptions.Builder(file).build())
        val hasMic = ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (audio && hasMic) pending = pending.withAudioEnabled()
        recording = pending.start(ContextCompat.getMainExecutor(act)) { ev ->
            when (ev) {
                is VideoRecordEvent.Start -> onStart()
                is VideoRecordEvent.Finalize -> {
                    recording = null
                    if (ev.hasError()) onDone(false, "Recording error ${ev.error}") else onDone(true, null)
                }
                else -> {}
            }
        }
        return true
    }

    fun pauseRecording() { recording?.pause(); recFront?.pause() }
    fun resumeRecording() { recording?.resume(); recFront?.resume() }
    fun stopRecording() { recording?.stop(); recFront?.stop() }
    private fun stopRecordingQuiet() {
        try { recording?.stop() } catch (_: Throwable) {}
        try { recFront?.stop() } catch (_: Throwable) {}
        recording = null; recFront = null
    }

    // =========================================================================================
    // Multi-video: front and rear cameras at the same time (only on phones that allow it)
    private fun selectorFor(id: String) = CameraSelector.Builder()
        .addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == id } }
        .build()

    private fun simpleVideo(q: List<Quality>): VideoCapture<Recorder> {
        val rec = Recorder.Builder()
            .setQualitySelector(QualitySelector.fromOrderedList(q, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            .build()
        return VideoCapture.withOutput(rec)
    }

    /** Returns null on success, or a message explaining why it could not start. */
    fun bindMulti(pip: PreviewView): String? {
        val p = provider ?: return "Camera not ready"
        val rear = backCams.firstOrNull() ?: return "No rear camera"
        val fr = frontCams.firstOrNull() ?: return "No front camera"
        cam = rear
        mode = Mode.MULTI_VIDEO
        stopRecordingQuiet()
        val pairOk = p.availableConcurrentCameraInfos.any { set ->
            set.any { Camera2CameraInfo.from(it).cameraId == rear.id } &&
                set.any { Camera2CameraInfo.from(it).cameraId == fr.id }
        }
        if (!pairOk) return "This phone does not run the front and rear cameras together"
        return try {
            p.unbindAll()
            val prR = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val prF = Preview.Builder().build().also { it.setSurfaceProvider(pip.surfaceProvider) }
            val vR = simpleVideo(listOf(Quality.FHD, Quality.HD, Quality.SD))
            val vF = simpleVideo(listOf(Quality.HD, Quality.SD))
            videoCapture = vR
            vcFront = vF
            imageCapture = null
            val gR = UseCaseGroup.Builder().addUseCase(prR).addUseCase(vR).build()
            val gF = UseCaseGroup.Builder().addUseCase(prF).addUseCase(vF).build()
            val cc = p.bindToLifecycle(
                listOf(
                    ConcurrentCamera.SingleCameraConfig(selectorFor(rear.id), gR, act),
                    ConcurrentCamera.SingleCameraConfig(selectorFor(fr.id), gF, act)
                )
            )
            camera = cc.cameras.firstOrNull()
            targetFps = 0
            applyOptions()
            null
        } catch (t: Throwable) {
            Log.w(TAG, "multi bind failed", t)
            camera = null
            "Could not start front and rear cameras together"
        }
    }

    fun startMulti(
        fileRear: File, fileFront: File, audio: Boolean,
        onStart: () -> Unit, onDone: (Boolean, String?) -> Unit
    ): Boolean {
        val vr = videoCapture ?: return false
        val vf = vcFront ?: return false
        val hasMic = ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        var pr = vr.output.prepareRecording(act, FileOutputOptions.Builder(fileRear).build())
        if (audio && hasMic) pr = pr.withAudioEnabled()
        val pf = vf.output.prepareRecording(act, FileOutputOptions.Builder(fileFront).build())
        var remaining = 2
        var allOk = true
        var firstErr: String? = null
        fun fin(good: Boolean, e: String?) {
            if (!good) { allOk = false; if (firstErr == null) firstErr = e }
            remaining--
            if (remaining == 0) onDone(allOk, firstErr)
        }
        val ex = ContextCompat.getMainExecutor(act)
        recording = pr.start(ex) { ev ->
            when (ev) {
                is VideoRecordEvent.Start -> onStart()
                is VideoRecordEvent.Finalize -> { recording = null; fin(!ev.hasError(), "Rear error ${ev.error}") }
                else -> {}
            }
        }
        recFront = pf.start(ex) { ev ->
            if (ev is VideoRecordEvent.Finalize) { recFront = null; fin(!ev.hasError(), "Front error ${ev.error}") }
        }
        return true
    }

    fun release() {
        stopRecordingQuiet()
        try { provider?.unbindAll() } catch (_: Throwable) {}
    }

    companion object { private const val TAG = "AlhazenCam" }
}
