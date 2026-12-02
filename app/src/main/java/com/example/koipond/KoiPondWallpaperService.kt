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
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Ultra-Low-RAM, Zero-Background-CPU Live Wallpaper Service (`minamo`, runs in isolated `:wallpaper` process).
 * - Uses lean CPU software SurfaceHolder canvas (`lockCanvas()` + `RGBX_8888`) to eliminate the
 *   ~300–500 MB HWUI/Vulkan Skia GPU context, swapchain, and dynamic-path tessellation cache bloat.
 * - Immediately suspends all rendering, Choreographer callbacks, and sensors when occluded,
 *   dreaming, or screen-off (`0.0%` background CPU), and trims transient caches 3s after hiding
 *   or on `onTrimMemory()`.
 * - Battery-first adaptive FPS: ECO (15fps), BALANCED (24fps calm / 30fps active),
 *   SMOOTH (30fps calm / 60fps active), auto-throttling to 15fps under Battery Saver / <15% / thermal warm.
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
        private var surfaceWidth = 1080
        private var surfaceHeight = 2400

        @Volatile
        private var isWallpaperVisible = false
        @Volatile
        private var surfaceReady = false
        @Volatile
        private var isDestroyed = false
        @Volatile
        private var pendingUnlockShuffle = false
        private val isRenderArmed = AtomicBoolean(false)

        private var lastFrameTimestampNs = 0L
        private var smoothedDt = 1f / 24f
        private var lastInteractionMs = 0L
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
                            // Defer unlock shuffle if occluded so unlocking directly into an app uses 0.0% CPU!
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

        private fun drawOneFrame(frameTimeNanos: Long) {
            if (!isRenderArmed.get() || !shouldRenderNow()) return

            val rawDt = if (lastFrameTimestampNs == 0L) {
                1f / 24f
            } else {
                ((frameTimeNanos - lastFrameTimestampNs) / 1_000_000_000.0f).coerceIn(0.004f, 0.055f)
            }
            smoothedDt += (rawDt - smoothedDt) * 0.38f
            val dt = smoothedDt
            lastFrameTimestampNs = frameTimeNanos

            val cfg = currentConfig
            val effectiveEco = isEcoActive(cfg)
            val systemDark = this@KoiPondWallpaperService.isSystemNightMode()

            synchronized(surfaceLock) {
                if (!surfaceReady || isDestroyed || !isRenderArmed.get() || !shouldRenderNow()) return
                val holder = surfaceHolder
                // Lean CPU Software Canvas avoids Android HWUI/Vulkan GPU context & Skia path cache bloat (~300-500MB saved!)
                val canvas = try {
                    holder.lockCanvas()
                } catch (_: Throwable) {
                    null
                }

                if (canvas != null) {
                    try {
                        val px = (scrollOffsetX - 0.5f) * 1.2f + tiltSensor.tiltX * 0.65f
                        val py = tiltSensor.tiltY * 0.65f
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
                val nowMs = SystemClock.elapsedRealtime()
                val recentlyInteracted = (nowMs - lastInteractionMs) < 3_500L
                val isActiveScene = simulation.hasHighMotionActivity || recentlyInteracted
                // Battery-first VSync-friendly frame rates: calm 24fps, active 30fps (or 60fps in SMOOTH)
                val effectiveFps = when {
                    effectiveEco -> 15
                    cfg.performanceMode == PerformanceMode.SMOOTH -> if (isActiveScene) 60 else 30
                    else -> if (isActiveScene) 30 else 24
                }
                val targetIntervalMs = 1000L / effectiveFps
                val workDurationMs = (SystemClock.elapsedRealtimeNanos() - frameTimeNanos) / 1_000_000L
                val sleepDelayMs = if (effectiveFps >= 60) {
                    0L
                } else {
                    (targetIntervalMs - workDurationMs - 8L).coerceAtLeast(1L)
                }
                scheduleNextFrame(sleepDelayMs)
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
                lastFrameTimestampNs = SystemClock.elapsedRealtimeNanos()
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
                renderHandler?.postDelayed(trimHiddenCachesRunnable, 3_000L)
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
            lastInteractionMs = SystemClock.elapsedRealtime()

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
            renderHandler?.post {
                if (isDestroyed) return@post
                synchronized(surfaceLock) {
                    val frame = holder.surfaceFrame
                    surfaceWidth = frame.width().coerceAtLeast(320)
                    surfaceHeight = frame.height().coerceAtLeast(480)
                    simulation.configureGrid(
                        surfaceWidth,
                        surfaceHeight,
                        currentConfig.gridDensity,
                        currentConfig.waterlinePercent
                    )
                    surfaceReady = true
                }
                lastFrameTimestampNs = 0L
                if (shouldRenderNow()) {
                    resumeRenderingIfAllowed()
                }
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            renderHandler?.post {
                if (isDestroyed) return@post
                synchronized(surfaceLock) {
                    surfaceWidth = width.coerceAtLeast(320)
                    surfaceHeight = height.coerceAtLeast(480)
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
                    latch.await(120L, TimeUnit.MILLISECONDS)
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
                    lastInteractionMs = SystemClock.elapsedRealtime()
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
            if (abs(scrollOffsetX - xOffset) > 0.004f) {
                lastInteractionMs = SystemClock.elapsedRealtime()
            }
            scrollOffsetX = xOffset
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (!shouldRenderNow()) {
                super.onTouchEvent(event)
                return
            }
            lastInteractionMs = SystemClock.elapsedRealtime()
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
                        val tx = event.x
                        val ty = event.y
                        renderHandler?.post {
                            if (shouldRenderNow()) simulation.onLongPress(tx, ty)
                        }
                    } else if (hasDraggedFar && event.eventTime - lastDragEventMs >= 32L) {
                        lastDragEventMs = event.eventTime
                        val tx = event.x
                        val ty = event.y
                        val dx = tx - lastDragX
                        lastDragX = tx
                        renderHandler?.post {
                            if (shouldRenderNow()) simulation.onDrag(tx, ty, dx)
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!longPressTriggered && !hasDraggedFar && event.eventTime - touchDownTimeMs <= 480L) {
                        val tx = event.x
                        val ty = event.y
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
                    lastInteractionMs = SystemClock.elapsedRealtime()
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
            pauseRenderingImmediately()
            synchronized(surfaceLock) {
                surfaceReady = false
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
            simulation.releaseCaches()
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
