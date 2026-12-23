package com.example.koipond

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Choreographer
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * Interactive live preview canvas for `minamo` SettingsActivity.
 * Renders into a compact reusable RGB_565 offscreen bitmap (<=540px wide, <=420px in ECO) and blits
 * a single quad onto the View canvas — keeping main-app GL mtrack tiny and matching wallpaper FPS pacing.
 */
class MinamoPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    val simulation = MinamoSimulation().apply {
        attachContext(context.applicationContext)
    }
    var config: WallpaperConfig = WallpaperConfig()
        set(value) {
            val prevEco = field.performanceMode == PerformanceMode.ECO
            field = value
            val newEco = value.performanceMode == PerformanceMode.ECO
            TimeOfDayPalette.invalidateCache()
            if (width > 0 && height > 0) {
                if (prevEco != newEco) {
                    computeRenderDimensions(width, height, newEco)
                }
                simulation.configureGrid(renderWidth, renderHeight, value.gridDensity, value.waterlinePercent)
            }
            if (isRunning) {
                syncSensorRegistration()
            }
        }

    private val tiltSensor = TiltParallaxSensor(context)

    private var offscreenBitmap: Bitmap? = null
    private var offscreenCanvas: Canvas? = null
    private val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dstRect = Rect()
    private var renderWidth = 480
    private var renderHeight = 800

    private var lastDrawVsyncNs = 0L
    private var pendingDt = 1f / 30f
    private var smoothedDt = 1f / 30f
    private var lastDragX = 0f
    private var lastDragEventMs = 0L
    private var desiredRunning = false
    private var isRunning = false
    var previewHourOverride: Float? = null
    var onSpeciesRandomized: ((String, String) -> Unit)? = null
    var onWaferDroppedListener: (() -> Unit)? = null

    private val vsyncArmRunnable: Runnable = Runnable {
        if (!isRunning) return@Runnable
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private val frameCallback: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning) return
            val targetFps = when (config.performanceMode) {
                PerformanceMode.ECO -> 20
                PerformanceMode.SMOOTH -> 60
                PerformanceMode.BALANCED -> 30
            }
            val minIntervalNs = when {
                targetFps >= 60 -> 14_000_000L
                targetFps >= 30 -> 30_500_000L
                else -> 47_000_000L
            }
            if (lastDrawVsyncNs == 0L || frameTimeNanos - lastDrawVsyncNs >= minIntervalNs) {
                val rawDt = if (lastDrawVsyncNs == 0L) {
                    1f / targetFps.toFloat()
                } else {
                    ((frameTimeNanos - lastDrawVsyncNs) / 1_000_000_000.0f).coerceIn(0.004f, 0.055f)
                }
                smoothedDt += (rawDt - smoothedDt) * 0.35f
                pendingDt = smoothedDt
                lastDrawVsyncNs = frameTimeNanos
                invalidate()

                // Sleep cleanly before next VSync arm to avoid waking the UI thread at 120Hz on 20/30/60fps caps
                val workMs = (SystemClock.elapsedRealtimeNanos() - frameTimeNanos) / 1_000_000L
                val sleepMs = when {
                    targetFps >= 60 -> (10L - workMs).coerceAtLeast(0L)
                    targetFps >= 30 -> (24L - workMs).coerceAtLeast(0L)
                    else -> (40L - workMs).coerceAtLeast(0L)
                }
                if (sleepMs <= 0L) {
                    Choreographer.getInstance().postFrameCallback(this)
                } else {
                    removeCallbacks(vsyncArmRunnable)
                    postDelayed(vsyncArmRunnable, sleepMs)
                }
            } else {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    private fun computeRenderDimensions(w: Int, h: Int, eco: Boolean) {
        val maxW = if (eco) 420 else 540
        if (w > maxW) {
            val scale = maxW.toFloat() / w.toFloat()
            renderWidth = ((w * scale).toInt() and 1.inv()).coerceAtLeast(240)
            renderHeight = ((h * scale).toInt() and 1.inv()).coerceAtLeast(320)
        } else {
            renderWidth = w.coerceAtLeast(240)
            renderHeight = h.coerceAtLeast(320)
        }
    }

    private fun ensureOffscreenBuffer(): Canvas? {
        val rw = renderWidth.coerceAtLeast(240)
        val rh = renderHeight.coerceAtLeast(320)
        val existing = offscreenBitmap
        if (existing == null || existing.isRecycled || existing.width != rw || existing.height != rh) {
            existing?.let { if (!it.isRecycled) it.recycle() }
            val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.RGB_565)
            offscreenBitmap = bmp
            offscreenCanvas = Canvas(bmp)
        }
        return offscreenCanvas
    }

    private fun releaseOffscreenBuffer() {
        offscreenCanvas = null
        offscreenBitmap?.let { if (!it.isRecycled) it.recycle() }
        offscreenBitmap = null
    }

    private fun mapTouchX(rawX: Float): Float =
        rawX * (renderWidth.toFloat() / width.coerceAtLeast(1).toFloat())

    private fun mapTouchY(rawY: Float): Float =
        rawY * (renderHeight.toFloat() / height.coerceAtLeast(1).toFloat())

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                simulation.onTouch(mapTouchX(e.x), mapTouchY(e.y))
                performClick()
                invalidate()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                simulation.onLongPress(mapTouchX(e.x), mapTouchY(e.y))
                onWaferDroppedListener?.invoke()
                invalidate()
            }
        }
    )

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            computeRenderDimensions(w, h, config.performanceMode == PerformanceMode.ECO)
            simulation.configureGrid(renderWidth, renderHeight, config.gridDensity, config.waterlinePercent)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val dt = pendingDt.coerceIn(0.004f, 0.05f)
        pendingDt = 0.001f // Avoid double-stepping if UI triggers an extra redraw between VSync ticks

        val ecoActive = config.performanceMode == PerformanceMode.ECO
        val px = if (config.enableGyro && !ecoActive) tiltSensor.tiltX * 0.7f else 0f
        val py = if (config.enableGyro && !ecoActive) tiltSensor.tiltY * 0.7f else 0f

        val offCanvas = ensureOffscreenBuffer()
        val bmp = offscreenBitmap
        if (offCanvas != null && bmp != null && !bmp.isRecycled) {
            simulation.updateAndRender(
                canvas = offCanvas,
                dt = dt,
                config = config,
                parallaxX = px,
                parallaxY = py,
                isBatterySaver = ecoActive,
                isWallpaperMode = false,
                batteryPercent = 85,
                isSystemDark = context.isSystemNightMode(),
                previewHourOverride = previewHourOverride
            )
            dstRect.set(0, 0, width, height)
            canvas.drawBitmap(bmp, null, dstRect, blitPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastDragX = event.x
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.eventTime - lastDragEventMs >= 28L) {
                    lastDragEventMs = event.eventTime
                    val dx = mapTouchX(event.x) - mapTouchX(lastDragX)
                    lastDragX = event.x
                    simulation.onDrag(mapTouchX(event.x), mapTouchY(event.y), dx)
                    invalidate()
                }
            }
        }
        return gestureDetector.onTouchEvent(event) || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    fun shuffleEcosystem(): String {
        if (config.sceneBiome == SceneBiome.HIMALAYAN_HOME) {
            val msg = simulation.triggerHomeShowcaseNow()
            invalidate()
            return msg
        }
        val now = System.nanoTime()
        simulation.randomizeEcosystemOnUnlock(now, preserveElderCrown = false)
        val snap = TimeOfDayPalette.resolve(
            mode = config.timeCycleMode,
            family = config.paletteFamily,
            themeMode = config.themeMode,
            isSystemDark = context.isSystemNightMode(),
            overrideHour = previewHourOverride
        )
        val visitorName = simulation.triggerOceanVisitor(now + 17L, snap.isNight)
        onSpeciesRandomized?.invoke(simulation.activeSpeciesSummary, snap.timeLabel)
        invalidate()
        return visitorName
    }

    fun summonPredatorNow(): String {
        if (config.sceneBiome == SceneBiome.AQUARIUM) {
            val msg = simulation.summonAquariumCatNow()
            invalidate()
            return msg
        }
        if (config.sceneBiome == SceneBiome.HIMALAYAN_HOME) {
            val msg = simulation.homeDiorama.onTouch(renderWidth * 0.58f, renderHeight * 0.58f, renderWidth.toFloat(), renderHeight.toFloat())
            invalidate()
            return msg
        }
        val chance = if (config.huntMode == HuntMode.HARMLESS) 0f else config.huntMode.catchChance.coerceAtLeast(0.65f)
        simulation.triggerPredatorVisit(System.nanoTime(), chance)
        invalidate()
        return simulation.predator.species.displayName
    }

    fun startAnimation() {
        desiredRunning = true
        maybeStartLoop()
    }

    fun stopAnimation() {
        desiredRunning = false
        pauseLoop()
    }

    private fun maybeStartLoop() {
        if (!desiredRunning || isRunning) return
        if (!isAttachedToWindow || windowVisibility != VISIBLE) return
        isRunning = true
        lastDrawVsyncNs = 0L
        smoothedDt = 1f / 30f
        pendingDt = 1f / 30f
        syncSensorRegistration()
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun pauseLoop() {
        if (isRunning) {
            isRunning = false
            removeCallbacks(vsyncArmRunnable)
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
        tiltSensor.unregister()
    }

    fun releaseCaches() {
        releaseOffscreenBuffer()
        simulation.releaseCaches()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        maybeStartLoop()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) {
            maybeStartLoop()
        } else {
            pauseLoop()
            releaseCaches()
        }
    }

    override fun onDetachedFromWindow() {
        pauseLoop()
        releaseCaches()
        super.onDetachedFromWindow()
    }

    private fun syncSensorRegistration() {
        val ecoActive = config.performanceMode == PerformanceMode.ECO
        tiltSensor.setActive(isRunning && config.enableGyro && !ecoActive)
    }
}
