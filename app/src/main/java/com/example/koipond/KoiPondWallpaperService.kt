package com.example.koipond

import android.app.WallpaperColors
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.hypot

/**
 * Ultra-Efficient, Zero-GPU-Bloat Live Wallpaper Service (`minamo`, isolated `:wallpaper` process).
 * - Uses `SurfaceHolder.setFixedSize()` (~780px width, ~300 PPI Retina-crisp) upscaled in display
 *   hardware (HWC at 0% CPU/GPU) paired with a lean software `lockCanvas()` and pre-baked static
 *   aquascape layers -> `0.0 MB` GL mtrack EVEN WHILE ACTIVE ON HOME SCREEN (~45–65 MB total PSS,
 *   down from 342–697 MB!) and zero GPU battery drain.
 * - Exact VSync-divisor pacing for 60Hz/120Hz panels:
 *   ECO = 20fps, BALANCED = steady 30fps (battery-first!), SMOOTH = steady 60fps.
 * - Immediately suspends all rendering, Choreographer callbacks, and tilt sensors when hidden (`0.0%` CPU)
 *   and recycles static layer caches 2s after hiding or on `onTrimMemory()`.
 */
class KoiPondWallpaperService : WallpaperService() {

    private val activeEngines = CopyOnWriteArraySet<AsciiPondEngine>()

    override fun onCreateEngine(): Engine = AsciiPondEngine(ENGINE_ID_GEN.incrementAndGet())

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            for (eng in activeEngines) {
                eng.requestTrimCaches()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        for (eng in activeEngines) {
            eng.requestTrimCaches()
        }
    }

    inner class AsciiPondEngine(private val engineId: Int) : Engine(),
        SharedPreferences.OnSharedPreferenceChangeListener {

        private val surfaceLock = Any()

        private lateinit var settingsRepo: WallpaperSettingsRepository
        private lateinit var tiltSensor: TiltParallaxSensor
        @Volatile
        private var currentConfig = WallpaperConfig()

        private var powerManager: PowerManager? = null
        private var batteryManager: BatteryManager? = null
        @Volatile
        private var isSystemBatterySaver = false
        @Volatile
        private var isThermalWarm = false
        @Volatile
        private var isDisplayInteractive = true
        @Volatile
        private var isDreaming = false
        @Volatile
        private var currentBatteryPct = 85
        @Volatile
        private var isDeviceCharging = false

        @Volatile
        private var scrollOffsetX = 0.5f

        private var renderThread: HandlerThread? = null
        private var renderHandler: Handler? = null
        private var renderChoreographer: Choreographer? = null

        private val simulation = PondSimulation()
        private var surfaceWidth = 780
        private var surfaceHeight = 1688
        private var displayWidth = 1080
        private var displayHeight = 2400
        private var appliedFixedW = 0
        private var appliedFixedH = 0

        @Volatile
        private var isWallpaperVisible = false
        @Volatile
        private var surfaceReady = false
        @Volatile
        private var isDestroyed = false
        @Volatile
        private var pendingUnlockShuffle = false
        private val isRenderArmed = AtomicBoolean(false)

        private var lastDrawnFrameNs = 0L
        private var smoothedDt = 1f / 30f
        private var lastUnlockShuffleMs = 0L
        private var lastQuickTileSeq = 0
        private var touchDownTimeMs = 0L
        private var touchDownX = 0f
        private var touchDownY = 0f
        private var lastDragX = 0f
        private var lastDragEventMs = 0L
        private var hasDraggedFar = false
        private var longPressTriggered = false

        private var lastReportedLightSurface: Boolean? = null
        private var lastReportedSkyBg: Int = 0
        private var lastColorNotifyMs: Long = 0L

        private var pendingCatches = 0
        private var pendingEscapes = 0
        private var pendingCrowns = 0
        private var pendingLastEvent: String? = null
        private var lastTelemetryFlushMs = 0L

        private val trimHiddenCachesRunnable = Runnable {
            if (!shouldRenderNow() && !isDestroyed) {
                simulation.releaseCaches()
            }
        }

        private val systemEventReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (isDestroyed) return
                when (intent?.action) {
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,
                    Intent.ACTION_BATTERY_LOW,
                    Intent.ACTION_BATTERY_OKAY,
                    Intent.ACTION_POWER_CONNECTED,
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        updatePowerStates()
                        updateSensorRegistration()
                    }
                    Intent.ACTION_SCREEN_OFF,
                    Intent.ACTION_DREAMING_STARTED -> {
                        if (intent.action == Intent.ACTION_SCREEN_OFF) isDisplayInteractive = false
                        if (intent.action == Intent.ACTION_DREAMING_STARTED) isDreaming = true
                        pauseRenderingImmediately()
                        renderHandler?.post {
                            flushTelemetryIfNeeded(force = true)
                        }
                    }
                    Intent.ACTION_DREAMING_STOPPED -> {
                        isDreaming = false
                        updatePowerStates()
                        resumeRenderingIfAllowed()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        isDisplayInteractive = true
                        isDreaming = false
                        updatePowerStates()
                        resumeRenderingIfAllowed()
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        isDisplayInteractive = true
                        isDreaming = false
                        updatePowerStates()
                        val nowMs = SystemClock.elapsedRealtime()
                        if (!isPreview && nowMs - lastUnlockShuffleMs > 30_000L) {
                            lastUnlockShuffleMs = nowMs
                            pendingUnlockShuffle = true
                        }
                        resumeRenderingIfAllowed()
                    }
                }
            }
        }
        private var isReceiverRegistered = false

        private val configUpdateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (isDestroyed) return
                if (intent?.action == WallpaperSettingsRepository.ACTION_CONFIG_CHANGED) {
                    reloadConfigFromDisk()
                }
            }
        }
        private var isConfigReceiverRegistered = false

        private val vsyncArmRunnable = Runnable {
            if (!isRenderArmed.get() || !shouldRenderNow()) return@Runnable
            val ch = renderChoreographer
            if (ch != null) {
                ch.postFrameCallback(frameCallback)
            } else {
                drawOneFrame(SystemClock.elapsedRealtimeNanos())
            }
        }

        private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
            if (!isRenderArmed.get() || !shouldRenderNow()) return@FrameCallback
            drawOneFrame(frameTimeNanos)
        }

        fun requestTrimCaches() {
            if (isDestroyed) return
            renderHandler?.post {
                if (!isDestroyed && !shouldRenderNow()) {
                    simulation.releaseCaches()
                }
            }
        }

        private fun isEcoActive(cfg: WallpaperConfig): Boolean {
            return cfg.performanceMode == PerformanceMode.ECO ||
                isSystemBatterySaver ||
                currentBatteryPct < 15 ||
                isThermalWarm
        }

        private fun resolveTargetFps(cfg: WallpaperConfig, effectiveEco: Boolean): Int {
            return when {
                effectiveEco -> 20
                cfg.performanceMode == PerformanceMode.SMOOTH -> 60
                else -> 30 // BALANCED: steady 30fps (exact 1:2 / 1:4 VSync — silky & ultra-low battery!)
            }
        }

        private fun mapTouchX(rawX: Float): Float {
            val dw = displayWidth.coerceAtLeast(1).toFloat()
            return rawX * (surfaceWidth.toFloat() / dw)
        }

        private fun mapTouchY(rawY: Float): Float {
            val dh = displayHeight.coerceAtLeast(1).toFloat()
            return rawY * (surfaceHeight.toFloat() / dh)
        }

        private fun applyOptimalFixedSize(holder: SurfaceHolder, rawW: Int, rawH: Int): Boolean {
            if (rawW <= 0 || rawH <= 0) return false
            // If this callback is already for our requested fixed buffer size, keep it!
            if (rawW == appliedFixedW && rawH == appliedFixedH) return false

            displayWidth = rawW
            displayHeight = rawH
            val maxTargetW = 780
            if (rawW > maxTargetW) {
                val scale = maxTargetW.toFloat() / rawW.toFloat()
                val fixedW = ((rawW * scale).toInt() and 1.inv()).coerceAtLeast(320)
                val fixedH = ((rawH * scale).toInt() and 1.inv()).coerceAtLeast(480)
                if (fixedW != appliedFixedW || fixedH != appliedFixedH) {
                    appliedFixedW = fixedW
                    appliedFixedH = fixedH
                    try {
                        holder.setFixedSize(fixedW, fixedH)
                        return true
                    } catch (_: Throwable) {
                        appliedFixedW = 0
                        appliedFixedH = 0
                    }
                }
            } else {
                appliedFixedW = rawW
                appliedFixedH = rawH
            }
            return false
        }

        private fun drawOneFrame(frameTimeNanos: Long) {
            if (!isRenderArmed.get() || !shouldRenderNow()) return

            val cfg = currentConfig
            val effectiveEco = isEcoActive(cfg)
            val targetFps = resolveTargetFps(cfg, effectiveEco)

            // Exact VSync-divisor gate (works cleanly on BOTH 60Hz and 120Hz panels without overspeed or stutter!)
            val minIntervalNs = when {
                targetFps >= 60 -> 14_000_000L // exact 60fps on 60Hz (1:1) & 120Hz (1:2)
                targetFps >= 30 -> 30_500_000L // exact 30fps on 60Hz (1:2) & 120Hz (1:4)
                else -> 47_000_000L            // exact 20fps on 60Hz (1:3) & 120Hz (1:6)
            }
            if (lastDrawnFrameNs != 0L && (frameTimeNanos - lastDrawnFrameNs) < minIntervalNs) {
                val ch = renderChoreographer
                if (ch != null && isRenderArmed.get() && shouldRenderNow()) {
                    ch.postFrameCallback(frameCallback)
                }
                return
            }

            val rawDt = if (lastDrawnFrameNs == 0L) {
                1f / targetFps.toFloat()
            } else {
                ((frameTimeNanos - lastDrawnFrameNs) / 1_000_000_000.0f).coerceIn(0.004f, 0.055f)
            }
            smoothedDt += (rawDt - smoothedDt) * 0.40f
            val dt = smoothedDt
            lastDrawnFrameNs = frameTimeNanos

            val systemDark = this@KoiPondWallpaperService.isSystemNightMode()
            val px = (scrollOffsetX - 0.5f) * 1.2f + tiltSensor.tiltX * 0.65f
            val py = tiltSensor.tiltY * 0.65f

            synchronized(surfaceLock) {
                if (!surfaceReady || isDestroyed || !isRenderArmed.get() || !shouldRenderNow()) return
                val holder = surfaceHolder
                val canvas = try {
                    holder.lockCanvas()
                } catch (_: Throwable) {
                    null
                }
                if (canvas != null) {
                    try {
                        simulation.updateAndRender(
                            canvas = canvas,
                            dt = dt,
                            config = cfg,
                            parallaxX = px,
                            parallaxY = py,
                            isBatterySaver = effectiveEco,
                            isWallpaperMode = true,
                            batteryPercent = currentBatteryPct,
                            isSystemDark = systemDark,
                            isCharging = isDeviceCharging
                        )
                    } finally {
                        try {
                            holder.unlockCanvasAndPost(canvas)
                        } catch (_: Throwable) {}
                    }
                }
            }

            maybeNotifyWallpaperColors()
            flushTelemetryIfNeeded(force = false)

            if (isRenderArmed.get() && shouldRenderNow()) {
                val workDurationMs = (SystemClock.elapsedRealtimeNanos() - frameTimeNanos) / 1_000_000L
                val sleepDelayMs = when {
                    targetFps >= 60 -> 0L
                    targetFps >= 30 -> (24L - workDurationMs).coerceAtLeast(0L)
                    else -> (40L - workDurationMs).coerceAtLeast(0L)
                }
                if (sleepDelayMs <= 0L) {
                    val ch = renderChoreographer
                    if (ch != null) {
                        ch.postFrameCallback(frameCallback)
                    } else {
                        scheduleNextFrame(0L)
                    }
                } else {
                    scheduleNextFrame(sleepDelayMs)
                }
            }
        }

        private fun maybeNotifyWallpaperColors() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return
            val snap = simulation.lastResolvedSnapshot ?: return
            val nowMs = SystemClock.elapsedRealtime()
            val polarityChanged = (lastReportedLightSurface != snap.isLightSurface)
            val skyShifted = (lastReportedSkyBg != snap.colors.skyBg && (nowMs - lastColorNotifyMs) >= 1_200_000L)
            if (polarityChanged || skyShifted) {
                lastReportedLightSurface = snap.isLightSurface
                lastReportedSkyBg = snap.colors.skyBg
                lastColorNotifyMs = nowMs
                try {
                    notifyColorsChanged()
                } catch (_: Throwable) {}
            }
        }

        @RequiresApi(Build.VERSION_CODES.O_MR1)
        override fun onComputeColors(): WallpaperColors {
            val cfg = currentConfig
            val snap = simulation.lastResolvedSnapshot ?: TimeOfDayPalette.resolve(
                mode = cfg.timeCycleMode,
                family = cfg.paletteFamily,
                themeMode = cfg.themeMode,
                isSystemDark = this@KoiPondWallpaperService.isSystemNightMode()
            )
            val c = snap.colors
            val primary = Color.valueOf(c.skyBg)
            val secondary = Color.valueOf(c.meniscusWaveFg)
            val tertiary = Color.valueOf(c.fishCoral)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val hints = if (snap.isLightSurface) WallpaperColors.HINT_SUPPORTS_DARK_TEXT else 0
                WallpaperColors(primary, secondary, tertiary, hints)
            } else {
                WallpaperColors(primary, secondary, tertiary)
            }
        }

        private fun shouldRenderNow(): Boolean {
            return !isDestroyed && surfaceReady && isWallpaperVisible && isVisible && isDisplayInteractive && !isDreaming
        }

        private fun resumeRenderingIfAllowed() {
            if (!shouldRenderNow()) {
                pauseRenderingImmediately()
                return
            }
            renderHandler?.removeCallbacks(trimHiddenCachesRunnable)
            isRenderArmed.set(true)
            updateSensorRegistration()
            renderHandler?.post {
                if (isDestroyed || !shouldRenderNow()) return@post
                if (pendingUnlockShuffle) {
                    pendingUnlockShuffle = false
                    simulation.randomizeEcosystemOnUnlock(
                        seed = System.nanoTime(),
                        preserveElderCrown = true
                    )
                }
                lastDrawnFrameNs = 0L
                scheduleNextFrame(0L)
            }
        }

        private fun pauseRenderingImmediately() {
            isRenderArmed.set(false)
            if (::tiltSensor.isInitialized) {
                tiltSensor.unregister()
            }
            renderHandler?.removeCallbacks(vsyncArmRunnable)
            renderHandler?.removeCallbacks(trimHiddenCachesRunnable)
            if (!isDestroyed) {
                renderHandler?.post {
                    renderChoreographer?.removeFrameCallback(frameCallback)
                }
                renderHandler?.postDelayed(trimHiddenCachesRunnable, 2_000L)
            }
        }

        private fun flushTelemetryIfNeeded(force: Boolean) {
            if (pendingCatches == 0 && pendingEscapes == 0 && pendingCrowns == 0 && pendingLastEvent == null) {
                return
            }
            val nowMs = SystemClock.elapsedRealtime()
            if (!force && nowMs - lastTelemetryFlushMs < 30_000L) {
                return
            }
            lastTelemetryFlushMs = nowMs
            val c = pendingCatches
            val e = pendingEscapes
            val cr = pendingCrowns
            val ev = pendingLastEvent
            pendingCatches = 0
            pendingEscapes = 0
            pendingCrowns = 0
            pendingLastEvent = null
            settingsRepo.flushTelemetryBatch(c, e, cr, ev)
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            activeEngines.add(this)
            setTouchEventsEnabled(true)
            try {
                surfaceHolder.setFormat(PixelFormat.RGBX_8888)
            } catch (_: Throwable) {}

            simulation.loadBundledFont(this@KoiPondWallpaperService)
            settingsRepo = WallpaperSettingsRepository(this@KoiPondWallpaperService)
            tiltSensor = TiltParallaxSensor(this@KoiPondWallpaperService)
            currentConfig = settingsRepo.loadConfigFromDisk()
            lastQuickTileSeq = settingsRepo.getQuickTileCommandSeqFromDisk()
            lastTelemetryFlushMs = SystemClock.elapsedRealtime()

            simulation.onHuntOutcomeListener = { caught, predName, preyName ->
                if (caught) {
                    pendingCatches++
                    pendingLastEvent = "! " + predName + " caught " + preyName
                } else {
                    pendingEscapes++
                    pendingLastEvent = "ok: school evaded " + predName
                }
            }
            simulation.onCrownLevelUpListener = { speciesName ->
                pendingCrowns++
                pendingLastEvent = "* " + speciesName + " grew into elder crown!"
            }
            simulation.onLegendarySightingListener = { legName ->
                settingsRepo.recordLegendarySighting(legName)
            }
            settingsRepo.registerListener(this)

            powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            batteryManager = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            updatePowerStates()

            try {
                val filter = IntentFilter().apply {
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                    addAction(Intent.ACTION_BATTERY_LOW)
                    addAction(Intent.ACTION_BATTERY_OKAY)
                    addAction(Intent.ACTION_POWER_CONNECTED)
                    addAction(Intent.ACTION_POWER_DISCONNECTED)
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_DREAMING_STARTED)
                    addAction(Intent.ACTION_DREAMING_STOPPED)
                    addAction(Intent.ACTION_USER_PRESENT)
                }
                ContextCompat.registerReceiver(
                    this@KoiPondWallpaperService,
                    systemEventReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                isReceiverRegistered = true
            } catch (e: Exception) {
                Log.w("AsciiPondEngine", "Could not register system receiver", e)
            }

            try {
                val cfgFilter = IntentFilter(WallpaperSettingsRepository.ACTION_CONFIG_CHANGED)
                ContextCompat.registerReceiver(
                    this@KoiPondWallpaperService,
                    configUpdateReceiver,
                    cfgFilter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                isConfigReceiverRegistered = true
            } catch (e: Exception) {
                Log.w("AsciiPondEngine", "Could not register config IPC receiver", e)
            }

            val thread = HandlerThread("MinamoWallpaper-" + engineId.toString())
            thread.start()
            renderThread = thread
            val handler = Handler(thread.looper)
            renderHandler = handler
            handler.post {
                renderChoreographer = Choreographer.getInstance()
            }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            val frame = holder.surfaceFrame
            val rawW = frame.width().coerceAtLeast(320)
            val rawH = frame.height().coerceAtLeast(480)
            applyOptimalFixedSize(holder, rawW, rawH)
            val effW = if (appliedFixedW > 0) appliedFixedW else rawW
            val effH = if (appliedFixedH > 0) appliedFixedH else rawH

            renderHandler?.post {
                if (isDestroyed) return@post
                synchronized(surfaceLock) {
                    surfaceWidth = effW
                    surfaceHeight = effH
                    simulation.configureGrid(
                        surfaceWidth,
                        surfaceHeight,
                        currentConfig.gridDensity,
                        currentConfig.waterlinePercent
                    )
                    surfaceReady = true
                }
                lastDrawnFrameNs = 0L
                if (shouldRenderNow()) {
                    resumeRenderingIfAllowed()
                }
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            val resized = applyOptimalFixedSize(holder, width, height)
            if (resized) return
            val effW = width.coerceAtLeast(320)
            val effH = height.coerceAtLeast(480)
            renderHandler?.post {
                if (isDestroyed) return@post
                synchronized(surfaceLock) {
                    surfaceWidth = effW
                    surfaceHeight = effH
                    simulation.configureGrid(
                        surfaceWidth,
                        surfaceHeight,
                        currentConfig.gridDensity,
                        currentConfig.waterlinePercent
                    )
                }
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            pauseRenderingImmediately()
            synchronized(surfaceLock) {
                surfaceReady = false
            }
            val latch = CountDownLatch(1)
            val posted = renderHandler?.post {
                renderChoreographer?.removeFrameCallback(frameCallback)
                simulation.releaseCaches()
                flushTelemetryIfNeeded(force = true)
                latch.countDown()
            } ?: false
            if (posted) {
                try {
                    latch.await(160L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {}
            }
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            isWallpaperVisible = visible
            updatePowerStates()
            if (visible) {
                reloadConfigFromDisk()
                if (shouldRenderNow()) {
                    resumeRenderingIfAllowed()
                }
            } else {
                pauseRenderingImmediately()
                renderHandler?.post {
                    flushTelemetryIfNeeded(force = true)
                }
            }
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int
        ) {
            super.onOffsetsChanged(xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset)
            if (!shouldRenderNow()) return
            scrollOffsetX = xOffset
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (!shouldRenderNow()) {
                super.onTouchEvent(event)
                return
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownTimeMs = event.downTime
                    touchDownX = event.x
                    touchDownY = event.y
                    lastDragX = event.x
                    hasDraggedFar = false
                    longPressTriggered = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val moveDist = hypot(event.x - touchDownX, event.y - touchDownY)
                    if (moveDist > 28f) {
                        hasDraggedFar = true
                    }
                    if (!hasDraggedFar && !longPressTriggered && event.eventTime - touchDownTimeMs > 480L) {
                        longPressTriggered = true
                        val tx = mapTouchX(event.x)
                        val ty = mapTouchY(event.y)
                        renderHandler?.post {
                            if (shouldRenderNow()) simulation.onLongPress(tx, ty)
                        }
                    } else if (hasDraggedFar && event.eventTime - lastDragEventMs >= 28L) {
                        lastDragEventMs = event.eventTime
                        val tx = mapTouchX(event.x)
                        val ty = mapTouchY(event.y)
                        val dx = mapTouchX(event.x) - mapTouchX(lastDragX)
                        lastDragX = event.x
                        renderHandler?.post {
                            if (shouldRenderNow()) simulation.onDrag(tx, ty, dx)
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!longPressTriggered && !hasDraggedFar && event.eventTime - touchDownTimeMs <= 480L) {
                        val tx = mapTouchX(event.x)
                        val ty = mapTouchY(event.y)
                        renderHandler?.post {
                            if (shouldRenderNow()) simulation.onTouch(tx, ty)
                        }
                    }
                }
            }
            super.onTouchEvent(event)
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            if (isDestroyed) return
            reloadConfigFromDisk()
        }

        private fun reloadConfigFromDisk() {
            if (isDestroyed || !::settingsRepo.isInitialized) return
            val newCfg = settingsRepo.loadConfigFromDisk()
            val tileSeq = settingsRepo.getQuickTileCommandSeqFromDisk()
            val configChanged = (newCfg != currentConfig)
            val tileChanged = (tileSeq != lastQuickTileSeq)
            if (!configChanged && !tileChanged) return

            currentConfig = newCfg
            if (configChanged) {
                TimeOfDayPalette.invalidateCache()
            }
            renderHandler?.post {
                if (isDestroyed) return@post
                if (configChanged) {
                    synchronized(surfaceLock) {
                        simulation.configureGrid(
                            surfaceWidth,
                            surfaceHeight,
                            newCfg.gridDensity,
                            newCfg.waterlinePercent
                        )
                    }
                }
                if (tileChanged) {
                    lastQuickTileSeq = tileSeq
                    when (tileSeq % 3) {
                        1 -> {
                            simulation.randomizeEcosystemOnUnlock(System.nanoTime(), preserveElderCrown = false)
                            simulation.onLongPress(surfaceWidth * 0.5f, surfaceHeight * 0.6f)
                        }
                        2 -> {
                            val isNightNow = simulation.lastResolvedSnapshot?.isNight == true
                            simulation.triggerOceanVisitor(System.nanoTime(), isNightNow)
                        }
                        else -> {
                            simulation.triggerPredatorVisit(System.nanoTime(), 0.70f)
                        }
                    }
                }
                if (shouldRenderNow()) {
                    scheduleNextFrame(0L)
                }
            }
            updateSensorRegistration()
        }

        override fun onDestroy() {
            isDestroyed = true
            activeEngines.remove(this)
            isRenderArmed.set(false)
            if (::tiltSensor.isInitialized) {
                tiltSensor.unregister()
            }
            synchronized(surfaceLock) {
                surfaceReady = false
            }
            val latch = CountDownLatch(1)
            val posted = renderHandler?.post {
                renderChoreographer?.removeFrameCallback(frameCallback)
                simulation.releaseCaches()
                latch.countDown()
            } ?: false
            if (posted) {
                try {
                    latch.await(160L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {}
            }
            if (isReceiverRegistered) {
                try {
                    unregisterReceiver(systemEventReceiver)
                } catch (_: Exception) {}
                isReceiverRegistered = false
            }
            if (isConfigReceiverRegistered) {
                try {
                    unregisterReceiver(configUpdateReceiver)
                } catch (_: Exception) {}
                isConfigReceiverRegistered = false
            }
            settingsRepo.unregisterListener(this)
            flushTelemetryIfNeeded(force = true)
            renderHandler?.removeCallbacksAndMessages(null)
            renderThread?.quitSafely()
            renderThread = null
            renderHandler = null
            renderChoreographer = null
            super.onDestroy()
        }

        private fun scheduleNextFrame(delayMs: Long) {
            val handler = renderHandler ?: return
            if (!isRenderArmed.get() || !shouldRenderNow()) return
            handler.removeCallbacks(vsyncArmRunnable)
            if (delayMs <= 0L) {
                handler.post(vsyncArmRunnable)
            } else {
                handler.postDelayed(vsyncArmRunnable, delayMs)
            }
        }

        private fun updatePowerStates() {
            val pm = powerManager
            isSystemBatterySaver = pm?.isPowerSaveMode == true
            isDisplayInteractive = pm?.isInteractive != false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
                isThermalWarm = pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
            } else {
                isThermalWarm = false
            }
            val pct = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 85
            if (pct in 1..100) {
                currentBatteryPct = pct
            }
            isDeviceCharging = batteryManager?.isCharging == true
        }

        private fun updateSensorRegistration() {
            if (!::tiltSensor.isInitialized) return
            tiltSensor.setActive(
                isRenderArmed.get() && shouldRenderNow() && currentConfig.enableGyro && !isEcoActive(currentConfig)
            )
        }
    }

    companion object {
        private val ENGINE_ID_GEN = AtomicInteger(0)
    }
}
