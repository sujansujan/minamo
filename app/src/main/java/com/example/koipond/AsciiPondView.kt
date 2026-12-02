package com.example.koipond

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.Choreographer
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

class AsciiPondView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    val simulation = PondSimulation().apply {
        loadBundledFont(context)
    }
    var config: WallpaperConfig = WallpaperConfig()
        set(value) {
            field = value
            TimeOfDayPalette.invalidateCache()
            if (width > 0 && height > 0) {
                simulation.configureGrid(width, height, value.gridDensity, value.waterlinePercent)
            }
            if (isRunning) {
                syncSensorRegistration()
            }
        }

    private val tiltSensor = TiltParallaxSensor(context)

    private var lastVsyncNs = 0L
    private var lastDrawVsyncNs = 0L
    private var pendingDt = 1f / 60f
    private var smoothedDt = 1f / 60f
    private var lastDragX = 0f
    private var lastDragEventMs = 0L
    private var desiredRunning = false
    private var isRunning = false
    var previewHourOverride: Float? = null
    var onSpeciesRandomized: ((String, String) -> Unit)? = null
    var onWaferDroppedListener: (() -> Unit)? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning) return
            val targetFps = when (config.performanceMode) {
                PerformanceMode.ECO -> 20
                PerformanceMode.SMOOTH -> 60
                PerformanceMode.BALANCED -> 60
            }
            val minIntervalNs = 1_000_000_000L / targetFps
            if (lastDrawVsyncNs == 0L || frameTimeNanos - lastDrawVsyncNs >= minIntervalNs - 2_500_000L) {
                val rawDt = if (lastDrawVsyncNs == 0L) {
                    1f / targetFps.toFloat()
                } else {
                    ((frameTimeNanos - lastDrawVsyncNs) / 1_000_000_000.0f).coerceIn(0.004f, 0.055f)
                }
                smoothedDt += (rawDt - smoothedDt) * 0.35f
                pendingDt = smoothedDt
                lastDrawVsyncNs = frameTimeNanos
                lastVsyncNs = frameTimeNanos
                invalidate()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                simulation.onTouch(e.x, e.y)
                performClick()
                invalidate()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                simulation.onLongPress(e.x, e.y)
                onWaferDroppedListener?.invoke()
                invalidate()
            }
        }
    )

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            simulation.configureGrid(w, h, config.gridDensity, config.waterlinePercent)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val dt = pendingDt.coerceIn(0.004f, 0.05f)
        pendingDt = 0.001f // Avoid double-stepping if UI triggers an extra redraw between VSync ticks!

        val ecoActive = config.performanceMode == PerformanceMode.ECO
        val px = if (config.enableGyro && !ecoActive) tiltSensor.tiltX * 0.7f else 0f
        val py = if (config.enableGyro && !ecoActive) tiltSensor.tiltY * 0.7f else 0f

        simulation.updateAndRender(
            canvas = canvas,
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
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastDragX = event.x
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.eventTime - lastDragEventMs >= 28L) {
                    lastDragEventMs = event.eventTime
                    val dx = event.x - lastDragX
                    lastDragX = event.x
                    simulation.onDrag(event.x, event.y, dx)
                    invalidate()
                }
            }
        }
        return gestureDetector.onTouchEvent(event) || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    fun shuffleEcosystem(): String {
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
        if (config.sceneBiome == SceneBiome.VIVARIUM) {
            val msg = simulation.summonVivariumFrogNow()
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
        lastVsyncNs = 0L
        lastDrawVsyncNs = 0L
        smoothedDt = 1f / 60f
        pendingDt = 1f / 60f
        syncSensorRegistration()
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun pauseLoop() {
        if (isRunning) {
            isRunning = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
        tiltSensor.unregister()
    }

    fun releaseCaches() {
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
