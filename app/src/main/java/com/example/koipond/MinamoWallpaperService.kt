package com.example.koipond

import android.app.WallpaperColors
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RenderNode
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
import android.view.Surface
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
 * Ultra-Low-RAM, Ultra-Low-CPU Hybrid Live Wallpaper Service (`minamo`, isolated `:wallpaper` process).
 * - Renders scene into a compact reusable RGB_565 offscreen Bitmap (640p standard, 480p in ECO/Battery Saver),
 *   paired with pre-baked static backdrops across ALL biomes -> ~1.5–3ms per frame!
 * - Blits ONLY that single bitmap quad onto the display via API 29+ HardwareRenderer + RenderNode:
 *   ZERO dynamic GPU path tessellation, tiny flat GL mtrack, and full destroy() 1.2s after hiding
 *   (0.0 MB GL mtrack and 0.0% CPU in background).
 * - Exact VSync-divisor pacing with 120Hz half-frame sleep skip: ECO = 20fps, BALANCED = 30fps, SMOOTH = 60fps.
 */
open class MinamoWallpaperService : WallpaperService() {

    private val activeEngines = CopyOnWriteArraySet<MinamoWallpaperEngine>()

    override fun onCreateEngine(): Engine = MinamoWallpaperEngine(ENGINE_ID_GEN.incrementAndGet())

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

    inner class MinamoWallpaperEngine(private val engineId: Int) : Engine(),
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

        // Native OpenGL ES 2.0 GPU Engine (Both Betta Aquarium & Ocean Window — zero HWUI/RenderThread bloat!)
        private val glesHost = MinamoGlesHost()
        private val aquariumGlesRenderer = AquariumGlesRenderer()
        private val oceanGlesRenderer = OceanGlesRenderer()
        private var lastGlesBiome: SceneBiome? = null
        private var lastHintedFps = -1

        // Hybrid GPU-blit renderer (used for Ocean scene until GLES Ocean migration + fallback)
        private var hwRenderer: HardwareRenderer? = null
        private var hwRootNode: RenderNode? = null
        private var hwSurfaceAttached = false
        private var frameBitmap: Bitmap? = null
        private var frameCanvas: Canvas? = null
        private val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val dstRect = Rect()

        private val simulation = MinamoSimulation()
        private var surfaceWidth = 1080
        private var surfaceHeight = 2400
        private var renderWidth = 640
        private var renderHeight = 1420
        private var lastRenderEco = false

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
                synchronized(surfaceLock) {
                    destroyGlesLocked()
                    destroyHardwareRendererLocked()
                    releaseFrameBufferLocked()
                }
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

        private fun computeRenderDimensions(w: Int, h: Int, eco: Boolean = isEcoActive(currentConfig)) {
            lastRenderEco = eco
            val maxW = if (eco) 512 else 720
            if (w > maxW) {
                val scale = maxW.toFloat() / w.toFloat()
                renderWidth = ((w * scale).toInt() and 1.inv()).coerceAtLeast(320)
                renderHeight = ((h * scale).toInt() and 1.inv()).coerceAtLeast(480)
            } else {
                renderWidth = w.coerceAtLeast(320)
                renderHeight = h.coerceAtLeast(480)
            }
        }

        private fun ensureFrameBufferLocked(): Canvas? {
            val rw = renderWidth.coerceAtLeast(320)
            val rh = renderHeight.coerceAtLeast(480)
            val existing = frameBitmap
            if (existing == null || existing.isRecycled || existing.width != rw || existing.height != rh) {
                existing?.let { if (!it.isRecycled) it.recycle() }
                val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.RGB_565)
                frameBitmap = bmp
                frameCanvas = Canvas(bmp)
            }
            return frameCanvas
        }

        private fun releaseFrameBufferLocked() {
            frameCanvas = null
            frameBitmap?.let { if (!it.isRecycled) it.recycle() }
            frameBitmap = null
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun ensureHardwareRendererLocked(holder: SurfaceHolder): Boolean {
            val surf = holder.surface
            if (surf == null || !surf.isValid) return false
            if (hwRenderer == null) {
                try {
                    val renderer = HardwareRenderer()
                    val node = RenderNode("MinamoBlitRoot")
                    renderer.setContentRoot(node)
                    renderer.setOpaque(true)
                    renderer.setSurface(surf)
                    hwRenderer = renderer
                    hwRootNode = node
                    hwSurfaceAttached = true
                } catch (e: Throwable) {
                    Log.w("MinamoWallpaper", "HardwareRenderer init failed", e)
                    destroyHardwareRendererLocked()
                    return false
                }
            } else if (!hwSurfaceAttached) {
                try {
                    hwRenderer?.setSurface(surf)
                    hwSurfaceAttached = true
                } catch (_: Throwable) {
                    destroyHardwareRendererLocked()
                    return false
                }
            }
            return true
        }

        private fun detachHardwareSurfaceLocked() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val r = hwRenderer ?: return
                try {
                    r.stop()
                    if (hwSurfaceAttached) {
                        r.setSurface(null)
                        hwSurfaceAttached = false
                    }
                    r.clearContent()
                } catch (_: Throwable) {}
            }
        }

        private fun detachGlesSurfaceLocked() {
            glesHost.detachSurfaceOnly()
        }

        private fun destroyGlesLocked() {
            glesHost.destroy {
                aquariumGlesRenderer.releaseGlResources()
                oceanGlesRenderer.releaseGlResources()
            }
            aquariumGlesRenderer.releaseGlResources()
            oceanGlesRenderer.releaseGlResources()
            lastGlesBiome = null
        }

        private fun applySurfaceFrameRateHintLocked(holder: SurfaceHolder, targetFps: Int) {
            if (targetFps == lastHintedFps) return
            val surf = holder.surface ?: return
            if (!surf.isValid) return
            lastHintedFps = targetFps
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    surf.setFrameRate(
                        targetFps.toFloat(),
                        Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                        Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    surf.setFrameRate(
                        targetFps.toFloat(),
                        Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
                    )
                }
            } catch (_: Throwable) {}
        }

        private fun destroyHardwareRendererLocked() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val r = hwRenderer
                hwRenderer = null
                hwRootNode = null
                hwSurfaceAttached = false
                if (r != null) {
                    try {
                        r.stop()
                        r.setSurface(null)
                        r.clearContent()
                        r.destroy()
                    } catch (_: Throwable) {}
                }
            }
        }

        fun requestTrimCaches() {
            if (isDestroyed) return
            renderHandler?.post {
                if (!isDestroyed && !shouldRenderNow()) {
                    synchronized(surfaceLock) {
                        destroyGlesLocked()
                        destroyHardwareRendererLocked()
                        releaseFrameBufferLocked()
                    }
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

        private fun mapTouchX(rawX: Float): Float =
            if (currentConfig.sceneBiome == SceneBiome.AQUARIUM && glesHost.isReady) rawX
            else rawX * (renderWidth.toFloat() / surfaceWidth.coerceAtLeast(1).toFloat())

        private fun mapTouchY(rawY: Float): Float =
            if (currentConfig.sceneBiome == SceneBiome.AQUARIUM && glesHost.isReady) rawY
            else rawY * (renderHeight.toFloat() / surfaceHeight.coerceAtLeast(1).toFloat())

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

            val systemDark = this@MinamoWallpaperService.isSystemNightMode()
            val px = (scrollOffsetX - 0.5f) * 1.2f + tiltSensor.tiltX * 0.65f
            val py = tiltSensor.tiltY * 0.65f

            synchronized(surfaceLock) {
                if (!surfaceReady || isDestroyed || !isRenderArmed.get() || !shouldRenderNow()) return
                val holder = surfaceHolder
                val sw = surfaceWidth.coerceAtLeast(320)
                val sh = surfaceHeight.coerceAtLeast(480)
                applySurfaceFrameRateHintLocked(holder, targetFps)

                var renderedViaGles = false
                // Disconnect HardwareRenderer before attaching EGL to the same ANativeWindow!
                if (hwRenderer != null || frameBitmap != null) {
                    destroyHardwareRendererLocked()
                    releaseFrameBufferLocked()
                }
                if (glesHost.ensureReady(holder.surface)) {
                    if (cfg.sceneBiome == SceneBiome.AQUARIUM) {
                        if (lastGlesBiome == SceneBiome.OCEAN) {
                            oceanGlesRenderer.releaseGlResources()
                        }
                        lastGlesBiome = SceneBiome.AQUARIUM
                        val aq = simulation.stepAquariumForGpu(
                            w = sw.toFloat(),
                            h = sh.toFloat(),
                            dt = dt,
                            config = cfg,
                            parallaxX = px,
                            parallaxY = py,
                            isBatterySaver = effectiveEco,
                            isWallpaperMode = true,
                            isSystemDark = systemDark
                        )
                        aquariumGlesRenderer.drawFrame(aq, sw, sh, cfg, effectiveEco, isDeviceCharging)
                    } else {
                        if (lastGlesBiome == SceneBiome.AQUARIUM) {
                            aquariumGlesRenderer.releaseGlResources()
                        }
                        lastGlesBiome = SceneBiome.OCEAN
                        if (effectiveEco != lastRenderEco) {
                            computeRenderDimensions(sw, sh, effectiveEco)
                            simulation.configureGrid(renderWidth, renderHeight, cfg.gridDensity, cfg.waterlinePercent)
                        }
                        oceanGlesRenderer.drawFrame(
                            simulation = simulation,
                            screenW = sw,
                            screenH = sh,
                            renderW = renderWidth,
                            renderH = renderHeight,
                            dt = dt,
                            config = cfg,
                            parallaxX = px,
                            parallaxY = py,
                            isBatterySaver = effectiveEco,
                            batteryPercent = currentBatteryPct,
                            isSystemDark = systemDark,
                            isCharging = isDeviceCharging
                        )
                    }
                    if (glesHost.swapBuffers()) {
                        renderedViaGles = true
                    } else {
                        destroyGlesLocked()
                    }
                } else if (glesHost.isReady) {
                    destroyGlesLocked()
                }

                if (!renderedViaGles) {
                    if (effectiveEco != lastRenderEco) {
                        computeRenderDimensions(sw, sh, effectiveEco)
                        simulation.configureGrid(renderWidth, renderHeight, cfg.gridDensity, cfg.waterlinePercent)
                    }

                    val offCanvas = ensureFrameBufferLocked()
                    val bmp = frameBitmap
                    if (offCanvas != null && bmp != null && !bmp.isRecycled) {
                        simulation.updateAndRender(
                            canvas = offCanvas,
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

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            if (ensureHardwareRendererLocked(holder)) {
                                val renderer = hwRenderer
                                val node = hwRootNode
                                if (renderer != null && node != null) {
                                    node.setPosition(0, 0, sw, sh)
                                    dstRect.set(0, 0, sw, sh)
                                    val recCanvas = node.beginRecording(sw, sh)
                                    try {
                                        recCanvas.drawBitmap(bmp, null, dstRect, blitPaint)
                                    } finally {
                                        node.endRecording()
                                    }
                                    try {
                                        renderer.createRenderRequest()
                                            .setVsyncTime(frameTimeNanos)
                                            .syncAndDraw()
                                    } catch (_: Throwable) {
                                        detachHardwareSurfaceLocked()
                                    }
                                }
                            }
                        } else {
                            val canvas = try {
                                holder.lockCanvas()
                            } catch (_: Throwable) {
                                null
                            }
                            if (canvas != null) {
                                try {
                                    dstRect.set(0, 0, canvas.width, canvas.height)
                                    canvas.drawBitmap(bmp, null, dstRect, blitPaint)
                                } finally {
                                    try {
                                        holder.unlockCanvasAndPost(canvas)
                                    } catch (_: Throwable) {}
                                }
                            }
                        }
                    }
                }
            }

            maybeNotifyWallpaperColors()
            flushTelemetryIfNeeded(force = false)

            if (isRenderArmed.get() && shouldRenderNow()) {
                val workDurationMs = (SystemClock.elapsedRealtimeNanos() - frameTimeNanos) / 1_000_000L
                val sleepDelayMs = when {
                    targetFps >= 60 -> (10L - workDurationMs).coerceAtLeast(0L) // skips wasted 8.3ms half-frame wakeups on 120Hz panels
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
                isSystemDark = this@MinamoWallpaperService.isSystemNightMode()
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
                    synchronized(surfaceLock) {
                        detachGlesSurfaceLocked()
                        detachHardwareSurfaceLocked()
                    }
                }
                renderHandler?.postDelayed(trimHiddenCachesRunnable, 1_200L)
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

            simulation.attachContext(this@MinamoWallpaperService.applicationContext)
            settingsRepo = WallpaperSettingsRepository(this@MinamoWallpaperService)
            tiltSensor = TiltParallaxSensor(this@MinamoWallpaperService)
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
                    this@MinamoWallpaperService,
                    systemEventReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                isReceiverRegistered = true
            } catch (e: Exception) {
                Log.w("MinamoWallpaper", "Could not register system receiver", e)
            }

            try {
                val cfgFilter = IntentFilter(WallpaperSettingsRepository.ACTION_CONFIG_CHANGED)
                ContextCompat.registerReceiver(
                    this@MinamoWallpaperService,
                    configUpdateReceiver,
                    cfgFilter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                isConfigReceiverRegistered = true
            } catch (e: Exception) {
                Log.w("MinamoWallpaper", "Could not register config IPC receiver", e)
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
                    computeRenderDimensions(surfaceWidth, surfaceHeight)
                    simulation.configureGrid(
                        renderWidth,
                        renderHeight,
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
            renderHandler?.post {
                if (isDestroyed) return@post
                synchronized(surfaceLock) {
                    surfaceWidth = width.coerceAtLeast(320)
                    surfaceHeight = height.coerceAtLeast(480)
                    computeRenderDimensions(surfaceWidth, surfaceHeight)
                    simulation.configureGrid(
                        renderWidth,
                        renderHeight,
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
                synchronized(surfaceLock) {
                    destroyGlesLocked()
                    destroyHardwareRendererLocked()
                    releaseFrameBufferLocked()
                    lastHintedFps = -1
                }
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
                            renderWidth,
                            renderHeight,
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
                            simulation.onLongPress(renderWidth * 0.5f, renderHeight * 0.6f)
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
                synchronized(surfaceLock) {
                    destroyGlesLocked()
                    destroyHardwareRendererLocked()
                    releaseFrameBufferLocked()
                }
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

/** Manifest component bridge preserving active live wallpapers across in-place upgrades. */
class KoiPondWallpaperService : MinamoWallpaperService()
