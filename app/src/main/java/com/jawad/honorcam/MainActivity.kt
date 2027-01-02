package com.jawad.honorcam

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaActionSound
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    // ---- views -------------------------------------------------------------------------------
    private lateinit var root: FrameLayout
    private lateinit var previewFrame: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var pipView: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var countdown: TextView
    private lateinit var recBadge: TextView
    private lateinit var ringLight: View
    private lateinit var topBar: LinearLayout
    private lateinit var flashBtn: TextView
    private lateinit var hdrBtn: TextView
    private lateinit var timerBtn: TextView
    private lateinit var filterBtn: TextView
    private lateinit var moreBtn: TextView
    private lateinit var quickPanel: LinearLayout
    private lateinit var gridBtn: TextView
    private lateinit var levelBtn: TextView
    private lateinit var aspectBtn: TextView
    private lateinit var bottomPanel: LinearLayout
    private lateinit var hudText: TextView
    private lateinit var suggestionChip: TextView
    private lateinit var extraPanel: LinearLayout
    private lateinit var chipRow: LinearLayout
    private lateinit var zoomWheel: ZoomWheelView
    private lateinit var modeRow: LinearLayout
    private lateinit var modeScroll: HorizontalScrollView
    private lateinit var thumbView: ImageView
    private lateinit var pageBadge: TextView
    private lateinit var shutterBtn: View
    private lateinit var flipBtn: ImageView
    private lateinit var filterScroll: HorizontalScrollView
    private lateinit var standbyView: TextView

    // ---- helpers / state ---------------------------------------------------------------------
    private lateinit var prefs: Prefs
    private lateinit var ctrl: CameraController
    private val advisor by lazy { SceneAdvisor() }
    private val ui = Handler(Looper.getMainLooper())
    private val bg = Executors.newSingleThreadExecutor()
    private val sound = MediaActionSound()

    private var mode = Mode.PHOTO
    private var front = false
    private var camIndex = 0
    private var filter = PhotoFilter.all[0]
    private var timerSec = 0
    private var beauty = 0.5f
    private var slowFactor = 4f
    private var tlIntervalMs = 1000L
    private var paintNs = 250_000_000L
    private var docBw = false
    private var proTab = 0
    private var lastUri: Uri? = null
    private var lastIsVideo = false
    private var capturing = false
    private var firstResume = true
    private var cameraStarted = false
    private var chipViews = listOf<TextView>()
    private val chipValues = floatArrayOf(0.5f, 1f, 2f, 3f, 6f)
    private var suggestion: SceneAdvisor.Suggestion? = null
    private var suggestionIgnoreUntil = 0L
    private var warnedMinZoom = false
    private val docPages = ArrayList<File>()

    // scene presets applied from a suggestion
    private var presetActive = false
    private var presetKey: String? = null
    private var presetPrevHdr = Tri.AUTO
    private var presetMisses = 0

    // screen insets (status bar / notch / navigation bar)
    private var topInset = 0
    private var bottomInset = 0

    // standby after inactivity
    private var lastTouch = System.currentTimeMillis()
    private var standby = false
    private val standbyAfterMs = 90_000L

    // location
    private var locListener: LocationListener? = null
    private var askedLocation = false

    // video / time-lapse / panorama runtime
    private var recStart = 0L
    private var paused = false
    private var tlEncoder: TimeLapseEncoder? = null
    private var tlFile: File? = null
    private var pano: PanoramaSession? = null
    private var bursting = false
    private var burstCount = 0

    private val REQ = 10
    private val REQ_LOC = 11
    private val YELLOW = 0xFFFFB300.toInt()
    private val WHITE = 0xFFFFFFFF.toInt()

    // =========================================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = Prefs(this)

        root = findViewById(R.id.root)
        previewFrame = findViewById(R.id.previewFrame)
        previewView = findViewById(R.id.previewView)
        overlay = findViewById(R.id.overlay)
        countdown = findViewById(R.id.countdown)
        recBadge = findViewById(R.id.recBadge)
        ringLight = findViewById(R.id.ringLight)
        topBar = findViewById(R.id.topBar)
        flashBtn = findViewById(R.id.flashBtn)
        hdrBtn = findViewById(R.id.hdrBtn)
        timerBtn = findViewById(R.id.timerBtn)
        filterBtn = findViewById(R.id.filterBtn)
        moreBtn = findViewById(R.id.moreBtn)
        quickPanel = findViewById(R.id.quickPanel)
        gridBtn = findViewById(R.id.gridBtn)
        levelBtn = findViewById(R.id.levelBtn)
        aspectBtn = findViewById(R.id.aspectBtn)
        bottomPanel = findViewById(R.id.bottomPanel)
        hudText = findViewById(R.id.hudText)
        suggestionChip = findViewById(R.id.suggestionChip)
        extraPanel = findViewById(R.id.extraPanel)
        chipRow = findViewById(R.id.chipRow)
        zoomWheel = findViewById(R.id.zoomWheel)
        modeRow = findViewById(R.id.modeRow)
        modeScroll = findViewById(R.id.modeScroll)
        thumbView = findViewById(R.id.thumbView)
        pageBadge = findViewById(R.id.pageBadge)
        shutterBtn = findViewById(R.id.shutterBtn)
        flipBtn = findViewById(R.id.flipBtn)

        // small front-camera window used by Multi-video
        pipView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            visibility = View.GONE
        }
        previewFrame.addView(
            pipView,
            FrameLayout.LayoutParams(dp(110), dp(160)).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, dp(8), dp(8), 0)
            }
        )

        // standby cover
        standbyView = TextView(this).apply {
            text = "Camera paused to save battery.\nTouch the screen to resume."
            gravity = Gravity.CENTER
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 16f
            setBackgroundColor(0xF2000000.toInt())
            visibility = View.GONE
            isClickable = true
            setOnClickListener { exitStandby() }
        }
        root.addView(standbyView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        setupFullScreen()

        ctrl = CameraController(this, previewView, prefs)

        if (prefs.remember) {
            mode = prefs.savedMode()
            filter = PhotoFilter.byId(prefs.savedFilter())
            ctrl.flash = prefs.savedFlash()
            ctrl.hdr = prefs.savedHdr()
            timerSec = prefs.savedTimer()
        }

        buildFilterRow()
        buildChips()
        wireTopBar()
        wireGestures()
        wireShutter()
        overlay.showGrid = prefs.grid
        overlay.showLevel = prefs.level
        refreshTopLabels()

        zoomWheel.listener = { z -> setZoomUi(z, fromWheel = true) }

        flipBtn.setOnClickListener { flip() }
        flipBtn.setOnLongClickListener {
            val n = (if (front) ctrl.frontCams else ctrl.backCams).size
            if (n > 1) { camIndex = (camIndex + 1) % n; rebind(); toast("Camera ${ctrl.cam?.id}") }
            true
        }
        thumbView.setOnClickListener {
            lastUri?.let {
                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW).setDataAndType(it, if (lastIsVideo) "video/*" else "image/*")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    )
                } catch (_: Throwable) {}
            }
        }
        suggestionChip.setOnClickListener { applySuggestion() }
        recBadge.setOnClickListener {
            if (ctrl.isRecording()) {
                paused = !paused
                if (paused) ctrl.pauseRecording() else ctrl.resumeRecording()
            }
        }

        if (hasPerm(Manifest.permission.CAMERA)) {
            startCamera()
        } else {
            // first launch: ask for camera, microphone and location together
            askedLocation = true
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                REQ
            )
        }
    }

    private fun hasPerm(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun hasLocation() = hasPerm(Manifest.permission.ACCESS_FINE_LOCATION) || hasPerm(Manifest.permission.ACCESS_COARSE_LOCATION)

    override fun onRequestPermissionsResult(rc: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(rc, perms, res)
        if (rc == REQ) {
            if (!hasPerm(Manifest.permission.CAMERA)) { toast("Camera permission is required"); finish(); return }
            startCamera()
            startLocation()
        } else if (rc == REQ_LOC) {
            startLocation()
        }
    }

    // =========================================================================================
    // Full screen, notch and navigation bar
    private fun setupFullScreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        hideSystemBars()
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val cut = ins.getInsets(WindowInsetsCompat.Type.displayCutout()).top
            val status = ins.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top
            topInset = max(cut, status)
            bottomInset = ins.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom
            applyInsets()
            ins
        }
    }

    private fun hideSystemBars() {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun applyInsets() {
        (topBar.layoutParams as FrameLayout.LayoutParams).topMargin = topInset
        topBar.requestLayout()
        (quickPanel.layoutParams as FrameLayout.LayoutParams).topMargin = topInset + dp(48)
        quickPanel.requestLayout()
        bottomPanel.setPadding(0, 0, 0, dp(10) + bottomInset)
        layoutPreview(effAspect(mode))
    }

    // =========================================================================================
    // Camera start, lifecycle, standby
    private fun startCamera() {
        if (cameraStarted) return
        cameraStarted = true
        ctrl.init({
            if (ctrl.backCams.isEmpty()) { toast("No back camera found"); return@init }
            if (mode !in Mode.rear) mode = Mode.PHOTO
            buildModeRow()
            selectMode(mode)
            ui.post(hudTick)
            ui.post(sceneTick)
            ui.post(idleTick)
        }, { toast("Camera error: $it") })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        lastTouch = System.currentTimeMillis()
        return super.dispatchTouchEvent(ev)
    }

    private val idleTick = object : Runnable {
        override fun run() {
            val busy = ctrl.isRecording() || tlEncoder != null || pano != null || capturing || bursting
            if (!standby && !busy && System.currentTimeMillis() - lastTouch > standbyAfterMs) enterStandby()
            ui.postDelayed(this, 5000)
        }
    }

    private fun enterStandby() {
        standby = true
        ctrl.release()
        standbyView.visibility = View.VISIBLE
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun exitStandby() {
        if (!standby) return
        standby = false
        standbyView.visibility = View.GONE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lastTouch = System.currentTimeMillis()
        rebind()
    }

    override fun onResume() {
        super.onResume()
        overlay.showGrid = prefs.grid
        overlay.showLevel = prefs.level
        if (standby) { standby = false; standbyView.visibility = View.GONE }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lastTouch = System.currentTimeMillis()
        if (prefs.location && !hasLocation() && !askedLocation && hasPerm(Manifest.permission.CAMERA)) {
            askedLocation = true
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOC
            )
        }
        startLocation()
        if (!firstResume && ctrl.backCams.isNotEmpty()) rebind()
        firstResume = false
    }

    override fun onPause() {
        if (prefs.remember) prefs.saveState(mode, filter.id, ctrl.flash, ctrl.hdr, timerSec)
        stopEverything()
        stopLocation()
        super.onPause()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        ctrl.release()
        try { advisor.close() } catch (_: Throwable) {}
        bg.shutdown()
        super.onDestroy()
    }

    private fun stopEverything() {
        bursting = false
        pano?.cancel(); pano = null
        if (ctrl.isRecording()) ctrl.stopRecording()
        if (tlEncoder != null) finishTimeLapse()
        recBadge.visibility = View.GONE
    }

    // =========================================================================================
    // Location tagging
    @SuppressLint("MissingPermission")
    private fun startLocation() {
        if (!prefs.location || locListener != null || !hasLocation()) return
        try {
            val lm = getSystemService(LOCATION_SERVICE) as LocationManager
            val l = object : LocationListener {
                override fun onLocationChanged(loc: Location) { ctrl.latestLocation = loc }
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
                @Suppress("OVERRIDE_DEPRECATION")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            for (p in lm.getProviders(true)) {
                if (p == LocationManager.GPS_PROVIDER || p == LocationManager.NETWORK_PROVIDER) {
                    lm.requestLocationUpdates(p, 4000L, 0f, l)
                }
            }
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
                ?.let { ctrl.latestLocation = it }
            locListener = l
        } catch (_: Throwable) {}
    }

    private fun stopLocation() {
        val l = locListener ?: return
        try { (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(l) } catch (_: Throwable) {}
        locListener = null
    }

    // =========================================================================================
    // Modes
    private fun buildModeRow() {
        modeRow.removeAllViews()
        val list = if (front) Mode.frontMain else Mode.rearMain
        for (m in list) {
            modeRow.addView(modeChip(m.label, m) { selectMode(m) }, modeLp())
        }
        modeRow.addView(modeChip("MORE", "more") { showMore() }, modeLp())
        highlightMode()
    }

    private fun modeLp() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT)

    private fun modeChip(label: String, tag: Any, click: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(WHITE)
        setShadowLayer(4f, 0f, 0f, 0xCC000000.toInt())
        setPadding(dp(12), 0, dp(12), 0)
        this.tag = tag
        setOnClickListener { click() }
    }

    private fun showMore() {
        val list = if (front) Mode.frontMore else Mode.rearMore
        AlertDialog.Builder(this)
            .setTitle("More modes")
            .setItems(list.map { it.label }.toTypedArray()) { _, i -> selectMode(list[i]) }
            .show()
    }

    private fun highlightMode() {
        val inMore = mode in (if (front) Mode.frontMore else Mode.rearMore)
        for (i in 0 until modeRow.childCount) {
            val v = modeRow.getChildAt(i) as TextView
            val isMore = v.tag == "more"
            val on = if (isMore) inMore else v.tag == mode
            if (isMore) v.text = if (inMore) mode.label else "MORE"
            v.setTextColor(if (on) YELLOW else WHITE)
            if (on) modeScroll.post {
                modeScroll.smoothScrollTo(v.left + v.width / 2 - modeScroll.width / 2, 0)
            }
        }
    }

    private fun effAspect(m: Mode): Aspect = when {
        m.video || m == Mode.TIME_LAPSE -> Aspect.R16_9
        m == Mode.PANORAMA || m == Mode.SCAN_DOCUMENT -> Aspect.R4_3
        else -> prefs.aspect
    }

    private fun layoutPreview(a: Aspect) {
        val w = resources.displayMetrics.widthPixels
        previewFrame.layoutParams = (previewFrame.layoutParams as FrameLayout.LayoutParams).apply {
            height = (w * a.hOverW).roundToInt()
            topMargin = topInset + dp(48)
        }
        aspectBtn.text = "RATIO ${prefs.aspect.label}"
    }

    private fun revertPreset() {
        if (!presetActive) return
        presetActive = false; presetKey = null; presetMisses = 0
        ctrl.evIndex = 0; ctrl.wbIndex = 0; ctrl.afMode = 0
        ctrl.hdr = presetPrevHdr
        ctrl.applyOptions(); refreshTopLabels()
    }

    private fun selectMode(m: Mode) {
        revertPreset()
        stopEverything()
        mode = m
        suggestion = null
        suggestionChip.visibility = View.GONE
        ctrl.night = m == Mode.NIGHT
        ctrl.manualExposure = false
        ctrl.aperture = null
        ctrl.afMode = 0
        ctrl.wbIndex = 0
        ctrl.evIndex = 0
        highlightMode()
        rebind()
        if (m == Mode.STAGE) {
            applyPreset("stage", SceneAdvisor.Preset(ev = -1f, hdr = Tri.OFF, af = 0, note = "Stage: 3x, EV -1 protects spotlights, continuous focus."))
        }
        buildExtraPanel()
        shutterBtn.setBackgroundResource(if (m.video) R.drawable.shutter_video else R.drawable.shutter_photo)
        updatePageBadge()
    }

    private fun rebind() {
        var a = effAspect(mode)
        layoutPreview(a)
        pipView.visibility = View.GONE
        var note: String?
        if (mode == Mode.MULTI_VIDEO && !front) {
            note = ctrl.bindMulti(pipView)
            if (note == null) {
                pipView.visibility = View.VISIBLE
            } else {
                toast(note)
                mode = Mode.VIDEO
                a = effAspect(mode)
                layoutPreview(a)
                highlightMode()
                note = ctrl.bind(front, mode, a, camIndex)
                buildExtraPanel()
                note?.let { toast(it) }
                note = null
            }
        } else {
            note = ctrl.bind(front, mode, a, camIndex)
        }
        if (note != null) toast(note)
        zoomWheel.minZoom = ctrl.zoomMin().coerceAtMost(1f)
        setZoomUi(mode.defaultZoom(front))
        applyPreviewFilter()
    }

    private fun flip() {
        if (ctrl.isRecording() || tlEncoder != null) return
        val to = !front
        if ((if (to) ctrl.frontCams else ctrl.backCams).isEmpty()) { toast("No ${if (to) "front" else "rear"} camera"); return }
        front = to
        camIndex = 0
        if (mode !in (if (front) Mode.front else Mode.rear)) mode = Mode.PHOTO
        buildModeRow()
        buildChips()
        selectMode(mode)
    }

    // =========================================================================================
    // Top bar and quick panel
    private fun wireTopBar() {
        flashBtn.setOnClickListener { ctrl.applyFlash(ctrl.flash.next()); refreshTopLabels() }
        hdrBtn.setOnClickListener {
            ctrl.hdr = ctrl.hdr.next()
            ctrl.applyOptions()
            refreshTopLabels()
            toast(
                when (ctrl.hdr) {
                    Tri.ON -> "HDR ON: three shots (-2, 0, +2 EV) are merged. Hold still."
                    Tri.AUTO -> "HDR AUTO: the phone decides."
                    Tri.OFF -> "HDR OFF: one normal exposure."
                }
            )
        }
        timerBtn.setOnClickListener {
            timerSec = when (timerSec) { 0 -> 2; 2 -> 5; 5 -> 10; else -> 0 }; refreshTopLabels()
        }
        filterBtn.setOnClickListener {
            filterScroll.visibility = if (filterScroll.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            refreshTopLabels()
        }
        moreBtn.setOnClickListener {
            quickPanel.visibility = if (quickPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            refreshTopLabels()
        }
        findViewById<TextView>(R.id.settingsBtn).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        gridBtn.setOnClickListener {
            prefs.sp.edit().putBoolean("pref_grid", !prefs.grid).apply(); overlay.showGrid = prefs.grid; refreshTopLabels()
        }
        levelBtn.setOnClickListener {
            prefs.sp.edit().putBoolean("pref_level", !prefs.level).apply(); overlay.showLevel = prefs.level; refreshTopLabels()
        }
        aspectBtn.setOnClickListener {
            prefs.sp.edit().putString("pref_aspect", prefs.aspect.next().key).apply(); refreshTopLabels(); rebind()
        }
        findViewById<TextView>(R.id.resetBtn).setOnClickListener {
            filter = PhotoFilter.all[0]; timerSec = 0
            ctrl.hdr = Tri.AUTO; ctrl.applyFlash(Tri.OFF)
            highlightFilters(); selectMode(mode); refreshTopLabels(); toast("Camera settings reset")
        }
    }

    private fun tint(v: TextView, on: Boolean) = v.setTextColor(if (on) YELLOW else WHITE)

    private fun refreshTopLabels() {
        flashBtn.text = "FLASH ${ctrl.flash.label.uppercase()}"
        hdrBtn.text = "HDR ${ctrl.hdr.label.uppercase()}"
        timerBtn.text = if (timerSec == 0) "TIMER OFF" else "TIMER ${timerSec}s"
        gridBtn.text = "GRID ${if (prefs.grid) "ON" else "OFF"}"
        levelBtn.text = "LEVEL ${if (prefs.level) "ON" else "OFF"}"
        aspectBtn.text = "RATIO ${prefs.aspect.label}"
        tint(flashBtn, ctrl.flash != Tri.OFF)
        tint(hdrBtn, ctrl.hdr != Tri.OFF)
        tint(timerBtn, timerSec != 0)
        tint(filterBtn, !filter.isDefault || filterScroll.visibility == View.VISIBLE)
        tint(moreBtn, quickPanel.visibility == View.VISIBLE)
        tint(gridBtn, prefs.grid)
        tint(levelBtn, prefs.level)
    }

    // =========================================================================================
    // Zoom
    private fun buildChips() {
        chipRow.removeAllViews()
        val views = ArrayList<TextView>()
        for (z in chipValues) {
            val t = TextView(this).apply {
                text = if (z == z.toInt().toFloat()) "${z.toInt()}.0" else "$z"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(WHITE)
                setShadowLayer(4f, 0f, 0f, 0xCC000000.toInt())
                setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener { setZoomUi(z) }
            }
            views.add(t)
            chipRow.addView(t, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        }
        chipRow.addView(TextView(this).apply {
            text = "WHEEL"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(WHITE)
            setShadowLayer(4f, 0f, 0f, 0xCC000000.toInt())
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener {
                zoomWheel.visibility = if (zoomWheel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        chipViews = views
    }

    private fun setZoomUi(z: Float, fromWheel: Boolean = false) {
        val applied = ctrl.setZoom(z.coerceIn(0.5f, 100f))
        if (z < ctrl.zoomMin() - 0.01f && !warnedMinZoom) {
            warnedMinZoom = true
            toast("This camera does not expose ${"%.1f".format(z)}x to apps (min ${"%.1f".format(ctrl.zoomMin())}x)")
        }
        if (!fromWheel) zoomWheel.zoom = applied
        chipViews.forEachIndexed { i, t ->
            val sel = kotlin.math.abs(chipValues[i] - applied) < 0.06f
            t.setTextColor(if (sel) YELLOW else WHITE)
        }
        updateHud()
    }

    // =========================================================================================
    // Gestures
    private fun wireGestures() {
        val scale = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                setZoomUi(ctrl.zoomTotal * d.scaleFactor); return true
            }
        })
        val tap = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                ctrl.focusAt(e.x, e.y); overlay.showFocus(e.x, e.y); return true
            }
        })
        previewFrame.setOnTouchListener { _, e ->
            scale.onTouchEvent(e)
            if (!scale.isInProgress) tap.onTouchEvent(e)
            true
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            when (prefs.volumeKey) {
                "shutter" -> { if (event.repeatCount == 0) onShutter(); return true }
                "zoom" -> {
                    val f = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) 1.1f else 1f / 1.1f
                    setZoomUi(ctrl.zoomTotal * f); return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    // =========================================================================================
    // Filters
    private fun buildFilterRow() {
        filterScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE }
        val row = LinearLayout(this)
        for (f in PhotoFilter.all) {
            row.addView(TextView(this).apply {
                text = f.label
                tag = f.id
                textSize = 13f
                gravity = Gravity.CENTER
                setShadowLayer(4f, 0f, 0f, 0xCC000000.toInt())
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener {
                    filter = f; highlightFilters(); applyPreviewFilter(); refreshTopLabels()
                    toast(f.desc)
                }
            })
        }
        filterScroll.addView(row)
        bottomPanel.addView(filterScroll, bottomPanel.indexOfChild(extraPanel))
        highlightFilters()
    }

    private fun highlightFilters() {
        val row = filterScroll.getChildAt(0) as LinearLayout
        for (i in 0 until row.childCount) {
            val v = row.getChildAt(i) as TextView
            v.setTextColor(if (v.tag == filter.id) YELLOW else WHITE)
        }
    }

    private fun applyPreviewFilter() {
        if (filter.isDefault || mode == Mode.SCAN_DOCUMENT) previewView.setLayerType(View.LAYER_TYPE_NONE, null)
        else previewView.setLayerType(
            View.LAYER_TYPE_HARDWARE,
            Paint().apply { colorFilter = ColorMatrixColorFilter(filter.colorMatrix()) }
        )
    }

    // =========================================================================================
    // Per-mode controls
    private fun hint(t: String) {
        extraPanel.addView(TextView(this).apply {
            text = t; textSize = 12f; gravity = Gravity.CENTER
            setTextColor(0xEEFFFFFF.toInt()); setShadowLayer(4f, 0f, 0f, 0xCC000000.toInt())
            setPadding(0, dp(4), 0, dp(4))
        })
    }

    private fun chips(opts: List<String>, sel: Int, pick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val views = ArrayList<TextView>()
        opts.forEachIndexed { i, s ->
            val t = TextView(this).apply {
                text = s; textSize = 13f; gravity = Gravity.CENTER
                setShadowLayer(4f, 0f, 0f, 0xCC000000.toInt())
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setTextColor(if (i == sel) YELLOW else WHITE)
            }
            t.setOnClickListener {
                views.forEachIndexed { j, v -> v.setTextColor(if (j == i) YELLOW else WHITE) }
                pick(i)
            }
            views.add(t); row.addView(t)
        }
        return row
    }

    private fun slider(label: String, max: Int, start: Int, fmt: (Int) -> String, change: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply { text = label; setTextColor(WHITE); textSize = 12f },
            LinearLayout.LayoutParams(dp(56), LinearLayout.LayoutParams.WRAP_CONTENT))
        val v = TextView(this).apply { setTextColor(YELLOW); textSize = 12f; gravity = Gravity.END }
        val sb = SeekBar(this).apply {
            this.max = max; progress = start
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { v.text = fmt(p); if (user) change(p) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        v.text = fmt(start)
        row.addView(sb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(v, LinearLayout.LayoutParams(dp(84), LinearLayout.LayoutParams.WRAP_CONTENT))
        return row
    }

    private fun buildExtraPanel() {
        extraPanel.removeAllViews()
        when (mode) {
            Mode.PRO -> buildPro()
            Mode.APERTURE -> {
                val ap = ctrl.cam?.apertures
                if (ap != null && ap.size > 1) {
                    val names = listOf("AUTO") + ap.map { "f/%.1f".format(Locale.US, it) }
                    extraPanel.addView(chips(names, 0) { i ->
                        ctrl.aperture = if (i == 0) null else ap[i - 1]; ctrl.applyOptions()
                    })
                    hint("Manual aperture. If the phone ignores it, the HUD f-number will not change.")
                } else hint("This phone does not expose a variable aperture to apps. The lens chooses f/1.4 to f/2.0 itself.")
            }
            Mode.SUPER_MACRO -> buildMacroPanel()
            Mode.VIDEO, Mode.MOVIE -> {
                val q = listOf("uhd", "fhd", "hd")
                extraPanel.addView(chips(listOf("4K", "FHD", "HD"), q.indexOf(prefs.videoQuality).coerceAtLeast(0)) { i ->
                    prefs.sp.edit().putString("pref_video_quality", q[i]).apply(); rebind()
                })
                if (mode == Mode.VIDEO) {
                    val f = listOf(24, 30, 60).filter { it <= ctrl.maxFps() }
                    val shown = if (f.isEmpty()) listOf(30) else f
                    extraPanel.addView(chips(shown.map { "${it}fps" }, shown.indexOf(prefs.videoFps).coerceAtLeast(0)) { i ->
                        prefs.sp.edit().putString("pref_video_fps", shown[i].toString()).apply(); rebind()
                    })
                    if (ctrl.maxFps() < 60) hint("This phone offers ${ctrl.maxFps()} fps to apps. Video is locked to a steady rate for smooth motion.")
                } else hint("Cinema look: steady 24 fps. No filters or AI. Tap REC to pause.")
            }
            Mode.SLOW_MO -> {
                extraPanel.addView(chips(listOf("2x", "4x", "8x"), 1) { i -> slowFactor = floatArrayOf(2f, 4f, 8f)[i] })
                hint("Slows the recording down. This phone gives apps only ${ctrl.maxFps()} fps, so 2x looks smoothest.")
            }
            Mode.TIME_LAPSE -> {
                val iv = longArrayOf(500, 1000, 2000, 5000, 10000)
                extraPanel.addView(chips(listOf("0.5s", "1s", "2s", "5s", "10s"), 1) { i -> tlIntervalMs = iv[i] })
                hint("One frame per interval, played at 30 fps. Keep the phone still.")
            }
            Mode.LIGHT_PAINTING -> {
                val maxNs = (ctrl.cam?.expRange?.upper ?: 390_000_000L).coerceAtMost(8_000_000_000L)
                val opts = longArrayOf(100_000_000L, 250_000_000L, maxNs)
                extraPanel.addView(chips(listOf("0.1s", "0.25s", "MAX ${fmtShutter(maxNs)}"), 1) { i -> paintNs = opts[i].coerceAtMost(maxNs) })
                hint("Use a tripod. This phone's longest exposure is ${fmtShutter(maxNs)}.")
            }
            Mode.BEAUTY -> extraPanel.addView(slider("Soften", 100, (beauty * 100).toInt(), { "${it}%" }) { beauty = it / 100f })
            Mode.SCAN_DOCUMENT -> {
                extraPanel.addView(LinearLayout(this).apply {
                    gravity = Gravity.CENTER
                    addView(chips(listOf("COLOUR", "B&W"), if (docBw) 1 else 0) { i -> docBw = i == 1 })
                    addView(TextView(this@MainActivity).apply {
                        text = "EXPORT PDF"; setTextColor(YELLOW); textSize = 13f
                        setPadding(dp(14), dp(6), dp(14), dp(6)); setOnClickListener { exportPdf() }
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = "CLEAR"; setTextColor(WHITE); textSize = 13f
                        setPadding(dp(14), dp(6), dp(14), dp(6))
                        setOnClickListener { docPages.forEach { it.delete() }; docPages.clear(); updatePageBadge() }
                    })
                })
                hint("Flat levels and contrast only. Add pages, then export one PDF.")
            }
            Mode.PANORAMA -> hint("Tap the shutter, pan slowly in one direction, tap again to finish.")
            Mode.NIGHT -> hint("Hold still. Uses the phone's own night exposure, no AI merging.")
            Mode.PORTRAIT -> hint(if (front) "Front camera portrait (no software blur)." else "2x lens portrait. No AI background blur.")
            Mode.HIGH_RES -> hint("Largest capture size the phone gives apps. Check the MP on the HUD.")
            Mode.MULTI_VIDEO -> hint("Rear and front cameras record together. Two videos are saved.")
            Mode.STORY -> hint("Short vertical clip. Recording stops by itself after 15 seconds.")
            Mode.STAGE -> hint("Concert settings: 3x, EV -1 for bright spotlights, continuous focus.")
            else -> {}
        }
    }

    private fun buildMacroPanel() {
        extraPanel.removeAllViews()
        extraPanel.addView(chips(listOf("AF", "MANUAL"), if (ctrl.afMode == 2) 1 else 0) { i ->
            ctrl.afMode = if (i == 0) 0 else 2; ctrl.applyOptions(); buildMacroPanel()
        })
        if (ctrl.afMode == 2) extraPanel.addView(focusSlider())
        else hint("Move 2 to 5 cm from the subject. Tap the screen to focus.")
    }

    private fun focusSlider(): View {
        val mf = ctrl.cam?.minFocusDiopter ?: 10f
        return slider("Focus", 100, (ctrl.focusDiopter / mf.coerceAtLeast(0.1f) * 100).toInt().coerceIn(0, 100), {
            val d = mf * it / 100f; if (d < 0.05f) "inf" else "%.0f cm".format(Locale.US, 100f / d)
        }) { p -> ctrl.focusDiopter = mf * p / 100f; ctrl.applyOptions() }
    }

    private fun buildPro() {
        extraPanel.removeAllViews()
        val tabs = listOf("ISO", "S", "EV", "AF", "WB", "AUTO")
        extraPanel.addView(chips(tabs, proTab.coerceAtMost(4)) { i ->
            if (i == 5) {
                ctrl.manualExposure = false; ctrl.evIndex = 0; ctrl.afMode = 0; ctrl.wbIndex = 0
                ctrl.applyOptions(); buildPro()
            } else { proTab = i; buildProBody() }
        })
        buildProBody()
    }

    private fun buildProBody() {
        while (extraPanel.childCount > 1) extraPanel.removeViewAt(1)
        val cam = ctrl.cam ?: return
        fun syncManual() {
            if (!ctrl.manualExposure) {
                if (ctrl.liveIso > 0) ctrl.iso = ctrl.liveIso
                if (ctrl.liveExpNs > 0) ctrl.shutterNs = ctrl.liveExpNs
            }
        }
        when (proTab) {
            0 -> {
                val lo = (cam.isoRange?.lower ?: 100).coerceAtLeast(50).toFloat()
                val hi = (cam.isoRange?.upper ?: 3200).coerceAtMost(6400).toFloat()
                syncManual()
                val start = (ln(ctrl.iso.coerceIn(lo.toInt(), hi.toInt()) / lo) / ln(hi / lo) * 100).toInt().coerceIn(0, 100)
                extraPanel.addView(slider("ISO", 100, start, { "ISO ${(lo * (hi / lo).pow(it / 100f)).roundToInt()}" }) { p ->
                    ctrl.manualExposure = true; ctrl.iso = (lo * (hi / lo).pow(p / 100f)).roundToInt(); ctrl.applyOptions()
                })
            }
            1 -> {
                val lo = (cam.expRange?.lower ?: 100_000L).coerceAtLeast(125_000L).toFloat()
                val hi = (cam.expRange?.upper ?: 1_000_000_000L).coerceAtMost(4_000_000_000L).toFloat()
                syncManual()
                val start = (ln(ctrl.shutterNs.coerceIn(lo.toLong(), hi.toLong()) / lo) / ln(hi / lo) * 100).toInt().coerceIn(0, 100)
                fun ns(p: Int) = (lo * (hi / lo).pow(p / 100f)).toLong()
                extraPanel.addView(slider("Shutter", 100, start, { fmtShutter(ns(it)) }) { p ->
                    ctrl.manualExposure = true; ctrl.shutterNs = ns(p); ctrl.applyOptions()
                })
            }
            2 -> {
                val r = ctrl.evRange(); val step = ctrl.evStep()
                extraPanel.addView(slider("EV", r.upper - r.lower, ctrl.evIndex - r.lower,
                    { "%+.1f".format(Locale.US, (r.lower + it) * step) }) { p -> ctrl.evIndex = r.lower + p; ctrl.applyOptions() })
            }
            3 -> {
                extraPanel.addView(chips(listOf("AF-C", "AF-S", "MF"), ctrl.afMode) { i ->
                    ctrl.afMode = i; ctrl.applyOptions(); buildProBody()
                })
                if (ctrl.afMode == 2) extraPanel.addView(focusSlider())
            }
            4 -> extraPanel.addView(chips(listOf("AUTO", "INC", "FLUO", "DAY", "CLOUD"), ctrl.wbIndex) { i ->
                ctrl.wbIndex = i; ctrl.applyOptions()
            })
        }
    }

    private fun fmtShutter(ns: Long): String =
        if (ns >= 500_000_000L) "%.1fs".format(Locale.US, ns / 1e9) else "1/${(1e9 / ns).roundToInt()}"

    // =========================================================================================
    // Shutter
    private fun wireShutter() {
        var down = 0L
        val longPress = Runnable {
            if (mode.isStill && mode != Mode.LIGHT_PAINTING && mode != Mode.SCAN_DOCUMENT) startBurst()
        }
        shutterBtn.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { down = System.currentTimeMillis(); ui.postDelayed(longPress, 600) }
                MotionEvent.ACTION_UP -> {
                    ui.removeCallbacks(longPress)
                    if (bursting) bursting = false
                    else if (System.currentTimeMillis() - down < 600) onShutter()
                }
                MotionEvent.ACTION_CANCEL -> { ui.removeCallbacks(longPress); bursting = false }
            }
            true
        }
    }

    private fun onShutter() {
        when {
            mode.video -> toggleVideo()
            mode == Mode.TIME_LAPSE -> if (tlEncoder == null) startTimeLapse() else finishTimeLapse()
            mode == Mode.PANORAMA -> if (pano == null) startPano() else finishPano()
            else -> timedCapture()
        }
    }

    private fun timedCapture() {
        if (capturing) return
        if (timerSec == 0) { doCapture {}; return }
        capturing = true
        var left = timerSec
        countdown.visibility = View.VISIBLE
        val tick = object : Runnable {
            override fun run() {
                if (left > 0) {
                    countdown.text = left.toString(); left--
                    ui.postDelayed(this, 1000)
                } else {
                    countdown.visibility = View.GONE
                    capturing = false
                    doCapture {}
                }
            }
        }
        tick.run()
    }

    private fun startBurst() {
        bursting = true; burstCount = 0
        fun step() {
            if (!bursting || burstCount >= 30) { bursting = false; return }
            burstCount++
            doCapture { ui.postDelayed({ step() }, 80) }
        }
        step()
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(System.currentTimeMillis())

    private val hdrModes = setOf(Mode.PHOTO, Mode.HIGH_RES, Mode.PORTRAIT, Mode.SUPER_MACRO, Mode.APERTURE, Mode.BEAUTY)

    private fun doCapture(next: () -> Unit) {
        if (capturing && !bursting) { next(); return }
        capturing = true
        val ring = front && (ctrl.flash == Tri.ON || (ctrl.flash == Tri.AUTO && ctrl.liveExpNs > 25_000_000L))
        val delay = if (ring) 300L else 0L
        if (ring) ringLight.visibility = View.VISIBLE
        if (mode == Mode.LIGHT_PAINTING) {
            ctrl.manualExposure = true; ctrl.iso = 100; ctrl.shutterNs = paintNs
            ctrl.applyOptions()
        }
        val m = mode
        val crop = ctrl.extraCrop
        val flt = filter
        val bw = docBw
        val beautyNow = if (m == Mode.BEAUTY) beauty else 0f
        val hdrOn = ctrl.hdr == Tri.ON && !bursting && !ctrl.manualExposure && m in hdrModes
        ui.postDelayed({
            if (!prefs.mute) sound.play(MediaActionSound.SHUTTER_CLICK)
            if (hdrOn) shootBracket(m, crop, flt, beautyNow, bw, next)
            else shootSingle(m, crop, flt, beautyNow, bw, next)
        }, delay)
    }

    private fun shootSingle(m: Mode, crop: Float, flt: PhotoFilter, beautyNow: Float, bw: Boolean, next: () -> Unit) {
        val tmp = File(cacheDir, "cap_${stamp()}.jpg")
        ctrl.takePhoto(tmp, {
            ringLight.visibility = View.GONE
            if (m == Mode.LIGHT_PAINTING) { ctrl.manualExposure = false; ctrl.applyOptions() }
            capturing = false
            bg.execute { finishPhoto(tmp, m, crop, flt, beautyNow, bw) }
            next()
        }, { err ->
            ringLight.visibility = View.GONE
            capturing = false; bursting = false
            if (m == Mode.LIGHT_PAINTING) { ctrl.manualExposure = false; ctrl.applyOptions() }
            toast("Capture failed: $err")
        })
    }

    /** HDR: three exposures (-2, 0, +2 EV) merged by exposure fusion. */
    private fun shootBracket(m: Mode, crop: Float, flt: PhotoFilter, beautyNow: Float, bw: Boolean, next: () -> Unit) {
        val evs = ctrl.evStep()
        val r = ctrl.evRange()
        if (evs <= 0f) { shootSingle(m, crop, flt, beautyNow, bw, next); return }
        val base = ctrl.evIndex
        val idx = listOf(-2f, 0f, 2f).map { (base + (it / evs).roundToInt()).coerceIn(r.lower, r.upper) }.distinct()
        if (idx.size < 2) { shootSingle(m, crop, flt, beautyNow, bw, next); return }
        hudText.text = "HDR: hold still..."
        val files = ArrayList<File>()
        fun restore() { ctrl.evIndex = base; ctrl.applyOptions() }
        fun shot(i: Int) {
            if (i >= idx.size) {
                restore()
                ringLight.visibility = View.GONE
                capturing = false
                val ref = idx.indexOf(base).let { if (it < 0) idx.size / 2 else it }
                bg.execute { finishHdr(files, ref, m, crop, flt, beautyNow, bw) }
                next()
                return
            }
            ctrl.evIndex = idx[i]
            ctrl.applyOptions()
            ui.postDelayed({
                val f = File(cacheDir, "hdr_${stamp()}_$i.jpg")
                ctrl.takePhoto(f, { files.add(f); shot(i + 1) }, { err ->
                    restore()
                    ringLight.visibility = View.GONE
                    capturing = false
                    files.forEach { it.delete() }
                    toast("HDR capture failed: $err")
                })
            }, 450)
        }
        shot(0)
    }

    private fun finishHdr(files: List<File>, ref: Int, m: Mode, crop: Float, flt: PhotoFilter, beautyNow: Float, bw: Boolean) {
        val fused = File(cacheDir, "fused_${stamp()}.jpg")
        val ok = PhotoPipeline.hdrFuse(files, fused, ref, 97)
        val src: File
        if (ok) {
            src = fused
            files.forEach { it.delete() }
        } else {
            src = files[ref.coerceIn(0, files.size - 1)]
            files.forEach { if (it !== src) it.delete() }
            ui.post { toast("HDR merge failed, saved a single exposure") }
        }
        finishPhoto(src, m, crop, flt, beautyNow, bw)
    }

    private fun finishPhoto(tmp: File, m: Mode, crop: Float, flt: PhotoFilter, beautyV: Float, bw: Boolean) {
        val job = PhotoPipeline.Job(
            src = tmp,
            zoomCrop = crop,
            square = effAspect(m) == Aspect.R1_1,
            filter = if (m == Mode.SCAN_DOCUMENT) PhotoFilter.all[0] else flt,
            beauty = beautyV,
            watermark = if (prefs.watermark) prefs.watermarkText else null,
            quality = prefs.jpegQuality,
            doc = m == Mode.SCAN_DOCUMENT,
            bw = bw
        )
        var out = tmp
        if (PhotoPipeline.needsWork(job)) {
            val o = File(cacheDir, "proc_${stamp()}.jpg")
            if (PhotoPipeline.process(job, o)) out = o
            else ui.post { toast("Processing failed, saved the original") }
        }
        if (m == Mode.SCAN_DOCUMENT && out !== tmp) {
            val dir = File(cacheDir, "pages").apply { mkdirs() }
            val page = File(dir, "page_${stamp()}.jpg")
            out.copyTo(page, true)
            out.delete()
            tmp.delete()
            ui.post { docPages.add(page); updatePageBadge(); toast("Page ${docPages.size} added") }
            return
        }
        val uri = MediaOut.savePhoto(this, out, "ALHAZEN_${stamp()}.jpg")
        if (out !== tmp) out.delete()
        tmp.delete()
        ui.post {
            if (uri == null) toast("Could not save photo") else {
                lastUri = uri; lastIsVideo = false; showThumb(uri, false)
            }
        }
    }

    private fun showThumb(uri: Uri, video: Boolean) {
        bg.execute {
            val b = MediaOut.loadThumbnail(this, uri, video)
            ui.post { if (b != null) thumbView.setImageBitmap(b) }
        }
    }

    private fun updatePageBadge() {
        pageBadge.text = "${docPages.size} p"
        pageBadge.visibility = if (docPages.isEmpty() || mode != Mode.SCAN_DOCUMENT) View.GONE else View.VISIBLE
    }

    private fun exportPdf() {
        if (docPages.isEmpty()) { toast("No pages yet"); return }
        val pages = ArrayList(docPages)
        toast("Building PDF...")
        bg.execute {
            val tmp = File(cacheDir, "scan_${stamp()}.pdf")
            try {
                PhotoPipeline.exportPdf(pages, tmp)
                val uri = MediaOut.savePdf(this, tmp, "ALHAZEN_SCAN_${stamp()}.pdf")
                tmp.delete()
                ui.post {
                    if (uri != null) {
                        pages.forEach { it.delete() }; docPages.clear(); updatePageBadge()
                        toast("PDF saved to Documents/AlhazenCam")
                    } else toast("Could not save PDF")
                }
            } catch (t: Throwable) {
                ui.post { toast("PDF failed: ${t.message}") }
            }
        }
    }

    // =========================================================================================
    // Video
    private fun toggleVideo() {
        if (ctrl.isRecording()) { ctrl.stopRecording(); return }
        if (!ctrl.hasVideo()) { toast("Video not available"); return }
        val m = mode
        val factor = slowFactor
        val audio = prefs.audio && m != Mode.SLOW_MO

        val onStart = {
            if (!prefs.mute) sound.play(MediaActionSound.START_VIDEO_RECORDING)
            shutterBtn.setBackgroundResource(R.drawable.shutter_stop)
            recStart = System.currentTimeMillis(); paused = false
            recBadge.visibility = View.VISIBLE
            ui.post(recTick)
            if (m == Mode.STORY) ui.postDelayed({ if (ctrl.isRecording()) ctrl.stopRecording() }, 15_000)
        }

        if (m == Mode.MULTI_VIDEO) {
            val fr = File(cacheDir, "vidR_${stamp()}.mp4")
            val ff = File(cacheDir, "vidF_${stamp()}.mp4")
            val ok = ctrl.startMulti(fr, ff, audio, { onStart() }, { good, err ->
                shutterBtn.setBackgroundResource(R.drawable.shutter_video)
                recBadge.visibility = View.GONE
                if (!good) { toast(err ?: "Recording failed"); fr.delete(); ff.delete() }
                else bg.execute {
                    val s = stamp()
                    val u1 = MediaOut.saveVideo(this, fr, "ALHAZEN_MULTI_REAR_$s.mp4")
                    val u2 = MediaOut.saveVideo(this, ff, "ALHAZEN_MULTI_FRONT_$s.mp4")
                    fr.delete(); ff.delete()
                    ui.post {
                        val u = u1 ?: u2
                        if (u == null) toast("Could not save videos") else {
                            lastUri = u; lastIsVideo = true; showThumb(u, true); toast("Rear and front videos saved")
                        }
                    }
                }
            })
            if (!ok) toast("Could not start recording")
            return
        }

        val f = File(cacheDir, "vid_${stamp()}.mp4")
        val ok = ctrl.startRecording(f, audio, { onStart() }, { good, err ->
            shutterBtn.setBackgroundResource(R.drawable.shutter_video)
            recBadge.visibility = View.GONE
            if (!good) { toast(err ?: "Recording failed"); f.delete() }
            else bg.execute { saveVideoFile(f, m, factor) }
        })
        if (!ok) toast("Could not start recording")
    }

    private val recTick = object : Runnable {
        override fun run() {
            if (!ctrl.isRecording()) return
            val s = (System.currentTimeMillis() - recStart) / 1000
            recBadge.text = (if (paused) "PAUSED " else "REC ") + "%02d:%02d".format(s / 60, s % 60)
            ui.postDelayed(this, 500)
        }
    }

    private fun saveVideoFile(f: File, m: Mode, factor: Float) {
        var out = f
        if (m == Mode.SLOW_MO) {
            val o = File(cacheDir, "slow_${stamp()}.mp4")
            if (SlowMo.remux(f, o, factor)) out = o else ui.post { toast("Slow-mo failed, saved normal speed") }
        }
        val uri = MediaOut.saveVideo(this, out, "ALHAZEN_${stamp()}.mp4")
        if (out !== f) out.delete()
        f.delete()
        ui.post {
            if (uri == null) toast("Could not save video") else {
                lastUri = uri; lastIsVideo = true; showThumb(uri, true); toast("Video saved")
            }
        }
    }

    // =========================================================================================
    // Time-lapse
    private val tlTick = object : Runnable {
        override fun run() {
            val enc = tlEncoder ?: return
            val b = previewView.bitmap
            if (b != null) {
                bg.execute { try { enc.addFrame(b) } catch (_: Throwable) {}; b.recycle() }
                recBadge.text = "TL ${enc.frames + 1} frames"
            }
            ui.postDelayed(this, tlIntervalMs)
        }
    }

    private fun startTimeLapse() {
        val b = previewView.bitmap ?: return toast("Preview not ready")
        val f = File(cacheDir, "tl_${stamp()}.mp4")
        try {
            tlEncoder = TimeLapseEncoder(f, b.width, b.height, 30)
        } catch (t: Throwable) { toast("Encoder failed: ${t.message}"); return }
        b.recycle()
        tlFile = f
        shutterBtn.setBackgroundResource(R.drawable.shutter_stop)
        recBadge.visibility = View.VISIBLE
        ui.post(tlTick)
    }

    private fun finishTimeLapse() {
        val enc = tlEncoder ?: return
        val f = tlFile ?: return
        tlEncoder = null
        ui.removeCallbacks(tlTick)
        recBadge.visibility = View.GONE
        shutterBtn.setBackgroundResource(R.drawable.shutter_photo)
        bg.execute {
            enc.finish()
            val ok = enc.frames >= 2
            val uri = if (ok) MediaOut.saveVideo(this, f, "ALHAZEN_TL_${stamp()}.mp4") else null
            f.delete()
            ui.post {
                if (uri != null) { lastUri = uri; lastIsVideo = true; showThumb(uri, true); toast("Time-lapse saved") }
                else toast("Time-lapse too short")
            }
        }
    }

    // =========================================================================================
    // Panorama
    private fun startPano() {
        val cam = ctrl.cam
        val hfov = (cam?.hFovDeg ?: 60f) / ctrl.zoomTotal.coerceAtLeast(0.5f)
        val s = PanoramaSession(this, hfov, { previewView.bitmap }, { n ->
            recBadge.text = "PANO $n"
        }, { finishPano() })
        if (!s.start()) { toast("No gyroscope on this phone"); return }
        pano = s
        shutterBtn.setBackgroundResource(R.drawable.shutter_stop)
        recBadge.text = "PANO 0"; recBadge.visibility = View.VISIBLE
    }

    private fun finishPano() {
        val s = pano ?: return
        pano = null
        recBadge.visibility = View.GONE
        shutterBtn.setBackgroundResource(R.drawable.shutter_photo)
        val bmp = s.finish() ?: return toast("Pan further and try again")
        bg.execute {
            val f = File(cacheDir, "pano_${stamp()}.jpg")
            java.io.FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            bmp.recycle()
            val uri = MediaOut.savePhoto(this, f, "ALHAZEN_PANO_${stamp()}.jpg")
            f.delete()
            ui.post {
                if (uri != null) { lastUri = uri; lastIsVideo = false; showThumb(uri, false); toast("Panorama saved") }
                else toast("Could not save panorama")
            }
        }
    }

    // =========================================================================================
    // HUD and scene suggestions
    private val hudTick = object : Runnable {
        override fun run() { updateHud(); ui.postDelayed(this, 500) }
    }

    private fun updateHud() {
        val z = ctrl.zoomTotal
        val parts = ArrayList<String>()
        parts.add("%.1fx".format(Locale.US, z))
        if (!mode.video) ctrl.captureSize()?.let {
            val mp = it.width.toLong() * it.height / 1e6 / (ctrl.extraCrop * ctrl.extraCrop)
            parts.add("${mp.roundToInt()}MP")
        }
        ctrl.cam?.equivMm?.takeIf { it > 0f }?.let { parts.add("${(it * z).roundToInt()}mm") }
        if (ctrl.liveIso > 0) parts.add("ISO ${ctrl.liveIso}")
        if (ctrl.liveExpNs > 0) parts.add(fmtShutter(ctrl.liveExpNs))
        if (ctrl.liveAperture > 0f) parts.add("f/%.1f".format(Locale.US, ctrl.liveAperture))
        hudText.text = parts.joinToString("  ·  ")
    }

    private val sceneTick = object : Runnable {
        override fun run() {
            if (sceneEligible()) analyseScene()
            ui.postDelayed(this, 1500)
        }
    }

    private fun sceneEligible() =
        prefs.sceneTips && !front && !standby && mode == Mode.PHOTO && !ctrl.isRecording() && !capturing &&
            System.currentTimeMillis() > suggestionIgnoreUntil

    private fun analyseScene() {
        val bmp = previewView.bitmap ?: return
        val small = Bitmap.createScaledBitmap(bmp, 480, (480f * bmp.height / bmp.width).toInt().coerceAtLeast(1), true)
        bmp.recycle()
        advisor.analyse(small) { s ->
            small.recycle()
            val sug = s ?: when {
                ctrl.liveExpNs > 100_000_000L || ctrl.liveIso > 3200 ->
                    SceneAdvisor.Suggestion(
                        "lowlight", "\uD83C\uDF19", "Low light", Mode.NIGHT, null, null,
                        SceneAdvisor.Preset(hdr = Tri.AUTO, note = "Night exposure. Hold still until the shot finishes.")
                    )
                ctrl.liveFocus > 10f ->
                    SceneAdvisor.Suggestion(
                        "closeup", "\uD83D\uDD0E", "Close subject", Mode.SUPER_MACRO, null, 0.5f,
                        SceneAdvisor.Preset(af = 1, note = "Super Macro, single AF. Stay 2 to 5 cm away and tap to focus.")
                    )
                else -> null
            }
            suggestion = sug
            if (presetActive && sug?.key != presetKey) { if (++presetMisses >= 3) revertPreset() } else presetMisses = 0
            if (sug != null && mode == Mode.PHOTO) {
                suggestionChip.text = "${sug.icon}  ${sug.title}" +
                    (sug.preset?.let { "\n" + it.note } ?: "") + "\n(tap to apply)"
                suggestionChip.gravity = Gravity.CENTER
                suggestionChip.visibility = View.VISIBLE
                ui.removeCallbacks(hideChip); ui.postDelayed(hideChip, 6000)
            } else suggestionChip.visibility = View.GONE
        }
    }

    private val hideChip = Runnable { suggestionChip.visibility = View.GONE }

    private fun applyPreset(key: String, p: SceneAdvisor.Preset) {
        presetPrevHdr = ctrl.hdr
        presetActive = true; presetKey = key; presetMisses = 0
        p.hdr?.let { ctrl.hdr = it }
        p.ev?.let {
            val st = ctrl.evStep(); val r = ctrl.evRange()
            if (st > 0f) ctrl.evIndex = (it / st).roundToInt().coerceIn(r.lower, r.upper)
        }
        p.wb?.let { ctrl.wbIndex = it }
        p.af?.let {
            ctrl.afMode = it
            if (it == 2) ctrl.focusDiopter = 0f
        }
        ctrl.applyOptions(); refreshTopLabels()
    }

    private fun applySuggestion() {
        val s = suggestion ?: return
        suggestionChip.visibility = View.GONE
        suggestionIgnoreUntil = System.currentTimeMillis() + 15_000
        if (s.mode != mode) selectMode(s.mode)
        s.filterId?.let { filter = PhotoFilter.byId(it); highlightFilters(); applyPreviewFilter(); refreshTopLabels() }
        s.zoom?.let { setZoomUi(it) }
        s.preset?.let { applyPreset(s.key, it); toast(it.note) }
    }

    // =========================================================================================
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
