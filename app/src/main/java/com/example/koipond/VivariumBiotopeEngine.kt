package com.example.koipond

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Whimsical Storybook Big-Eyed Vivarium Engine (`v2.23.0`).
 *
 * Designed for potato-phone efficiency from line 1:
 * - ~90% of the terrarium (room wall, LED halo, wood shelf, grow-lamp, rimless glass seams,
 *   layered pebble/charcoal/soil substrate, terraced velvety moss hills, gnarled storybook twig,
 *   plump toadstools / night bioluminescent glowing mushrooms, and glossy trailing peperomia vines)
 *   is pre-baked into ONE compact `RGB_565` bitmap (~0.3ms memcpy per frame!).
 * - Zero per-frame heap/shader allocations (`Path.rewind()`, pre-allocated structs & scratch arrays).
 * - Charming stop-and-go big-eyed storybook bugs: Ladybug, Fuzzy Bumblebee (day) / Fuzzy Luna Moth (night),
 *   Praying Mantis / Iridescent Damselfly (rotating twig hero), Emerald Jewel Beetle, Curly-Shell Snail,
 *   Roly-Poly Pillbug (curls into a ball on tap!), Twilight Glowing Fireflies, and an optional rare
 *   Big-Eyed Green Tree Frog visitor.
 */
class VivariumBiotopeEngine {

    private enum class TwigHeroKind(val displayName: String) {
        PRAYING_MANTIS("praying mantis"),
        DAMSELFLY("damselfly")
    }

    private enum class FrogState { HIDDEN, HOP_IN, PERCHED, HOP_OUT }

    private class Ladybug {
        var xFrac = 0.24f
        var yFrac = 0.60f
        var targetX = 0.24f
        var targetY = 0.60f
        var facing = 1f
        var pauseTimer = 2.4f
        var walkPhase = 0f
        var wingOpen = 0f
        var blinkTimer = 2.2f
        var blinkDur = 0f
        var isFlying = false
        var flyProgress = 0f
        var flyStartX = 0.24f
        var flyStartY = 0.60f
    }

    private class AirPollinator {
        var xFrac = 0.68f
        var yFrac = 0.30f
        var vx = 0.04f
        var vy = 0.01f
        var targetX = 0.66f
        var targetY = 0.30f
        var facing = -1f
        var wingPhase = 0f
        var hoverPhase = 0f
        var stateTimer = 3.2f
        var isPerched = false
        var blinkTimer = 3.0f
        var blinkDur = 0f
    }

    private class TwigHero {
        var twigT = 0.48f
        var headLookX = 0f
        var headLookY = 0f
        var swayPhase = 0f
        var wingFlick = 0f
        var blinkTimer = 2.8f
        var blinkDur = 0f
        var idleTimer = 4.0f
    }

    private class JewelBeetle {
        var xFrac = 0.36f
        var targetX = 0.56f
        var facing = 1f
        var pauseTimer = 2.2f
        var walkPhase = 0f
        var blinkTimer = 3.4f
        var blinkDur = 0f
    }

    private class VivariumSnail {
        var onGlass = true
        var xFrac = 0.89f
        var yFrac = 0.52f
        var dir = -1f
        var phase = 0f
        var retractTimer = 0f
        var blinkTimer = 4.0f
        var blinkDur = 0f
    }

    private class Pillbug {
        var xFrac = 0.62f
        var targetX = 0.44f
        var facing = -1f
        var walkPhase = 0f
        var pauseTimer = 1.8f
        var curlTimer = 0f
        var curlAmt = 0f
        var blinkTimer = 2.6f
        var blinkDur = 0f
    }

    private class Firefly(
        var xFrac: Float,
        var yFrac: Float,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var targetX: Float = xFrac,
        var targetY: Float = yFrac,
        var glowPhase: Float = 0f,
        var wingPhase: Float = 0f,
        var timer: Float = 2.5f,
        var facing: Float = 1f
    )

    private class MistDroplet(
        var xFrac: Float = 0.5f,
        var yFrac: Float = 0.3f,
        var r: Float = 3f,
        var vy: Float = 0.015f,
        var life: Float = 0f,
        var maxLife: Float = 12f,
        var active: Boolean = false
    )

    private class PollenMote(
        var nx: Float = 0.5f,
        var ny: Float = 0.4f,
        var r: Float = 1.5f,
        var phase: Float = 0f,
        var drift: Float = 0.01f
    )

    private data class VivariumPalette(
        var isDaylight: Boolean = true,
        var isNight: Boolean = false,
        var isAmoled: Boolean = false,
        var roomTop: Int = 0,
        var roomBot: Int = 0,
        var lampBody: Int = 0,
        var lampGlow: Int = 0,
        var beamTop: Int = 0,
        var beamBot: Int = 0,
        var shelfTop: Int = 0,
        var shelfFront: Int = 0,
        var shelfGrain: Int = 0,
        var glassBgTop: Int = 0,
        var glassBgBot: Int = 0,
        var glassEdge: Int = 0,
        var glassSheen: Int = 0,
        var ink: Int = 0,
        var pebbleA: Int = 0,
        var pebbleB: Int = 0,
        var charcoal: Int = 0,
        var soil: Int = 0,
        var mossDark: Int = 0,
        var mossMid: Int = 0,
        var mossBright: Int = 0,
        var twigDark: Int = 0,
        var twigMid: Int = 0,
        var twigHi: Int = 0,
        var fernDark: Int = 0,
        var fernBright: Int = 0,
        var vineLeaf: Int = 0,
        var vineHi: Int = 0,
        var mushLeftCap: Int = 0,
        var mushLeftSpot: Int = 0,
        var mushLeftGlow: Int = 0,
        var mushRightCap: Int = 0,
        var mushRightSpot: Int = 0,
        var mushRightGlow: Int = 0,
        var mushStem: Int = 0,
        var mistColor: Int = 0,
        var moteColor: Int = 0
    )

    private val rand = Random(System.nanoTime())
    private var simTime = 0f
    private var initialized = false

    // Enclosure geometry (anchored cleanly — zero backdrop rebuild on tilt!)
    private var tankX = 24f
    private var tankY = 380f
    private var tankW = 600f
    private var tankH = 720f
    private var lampW = 440f
    private var lampY = 210f
    private var soilTopY = 960f
    private var lampPulseTimer = 0f
    private var fernBend = 0f
    private var fernBendVel = 0f
    private var lastTapXFrac = 0.5f
    private var lastTapYFrac = 0.5f
    private var tapFocusTimer = 0f

    // Cast instances (zero per-frame allocations!)
    private val ladybug = Ladybug()
    private val pollinator = AirPollinator()
    private val twigHero = TwigHero()
    private var activeTwigHero = TwigHeroKind.PRAYING_MANTIS
    private val beetle = JewelBeetle()
    private val snail = VivariumSnail()
    private val pillbug = Pillbug()
    private val fireflies = arrayOf(
        Firefly(0.62f, 0.30f, glowPhase = 0.2f),
        Firefly(0.54f, 0.44f, glowPhase = 2.5f),
        Firefly(0.32f, 0.36f, glowPhase = 4.6f)
    )
    private val droplets = Array(18) { MistDroplet() }
    private var nextDropIdx = 0
    private val motes = Array(16) { PollenMote() }

    // Rare Big-Eyed Green Tree Frog Visitor (absent ~86% of the time!)
    private var frogState = FrogState.HIDDEN
    private var frogTimer = 36f
    private var frogProgress = 0f
    private var frogBlinkTimer = 2.4f
    private var frogBlinkDur = 0f
    private var frogThroatPhase = 0f
    private var frogTongueTimer = 0f

    val isHighMotion: Boolean
        get() = lampPulseTimer > 0f || ladybug.isFlying || frogState != FrogState.HIDDEN || droplets.any { it.active }

    val activeCommunitySummary: String
        get() = if (pal.isNight) {
            "luna moth · fireflies · ladybug · " + activeTwigHero.displayName + " · pillbug"
        } else {
            "ladybug · bumblebee · " + activeTwigHero.displayName + " · jewel beetle · snail · pillbug"
        }

    // Reusable Zero-Alloc Paints, Paths & Caches
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destRect = RectF()
    private val shapePath = Path()
    private val detailPath = Path()

    private val pal = VivariumPalette()
    private var cachedBackdropW = 0
    private var cachedBackdropH = 0
    private var cachedBackdropTankY = -1
    private var cachedBackdropClarity = -1
    private var cachedPalHash = 0
    private var fullBackdropBitmap: Bitmap? = null
    private var wallHaloBitmap: Bitmap? = null
    private var cachedHaloCol = 0

    // Twig curve scratch arrays
    private val woodSteps = 12
    private val woodLX = FloatArray(woodSteps + 1)
    private val woodLY = FloatArray(woodSteps + 1)
    private val woodRX = FloatArray(woodSteps + 1)
    private val woodRY = FloatArray(woodSteps + 1)

    // =========================================================================
    // PUBLIC LIFECYCLE & INTERACTION HOOKS
    // =========================================================================

    fun releaseCaches() {
        gradPaint.shader = null
        cachedBackdropW = 0
        cachedBackdropH = 0
        cachedBackdropTankY = -1
        cachedBackdropClarity = -1
        cachedPalHash = 0
        cachedHaloCol = 0
        fullBackdropBitmap?.let { if (!it.isRecycled) it.recycle() }
        fullBackdropBitmap = null
        wallHaloBitmap?.let { if (!it.isRecycled) it.recycle() }
        wallHaloBitmap = null
    }

    fun randomizeMorphs(seed: Long) {
        val r = Random(seed)
        activeTwigHero = if (r.nextBoolean()) TwigHeroKind.PRAYING_MANTIS else TwigHeroKind.DAMSELFLY
        ladybug.pauseTimer = 0.8f
        beetle.pauseTimer = 0.6f
        pillbug.pauseTimer = 0.6f
    }

    fun summonFrogNow(): String {
        if (frogState == FrogState.HIDDEN) {
            frogState = FrogState.HOP_IN
            frogProgress = 0f
            frogTimer = 0f
            frogTongueTimer = 0f
            return "big-eyed tree frog hopped onto the twig!"
        }
        return "tree frog is already peeking inside!"
    }

    fun onTouch(screenX: Float, screenY: Float) {
        if (!initialized) return
        // 1. Tap overhead grow-lamp -> cozy warm pulse!
        val lampX = tankX + (tankW - lampW) * 0.5f
        if (screenX in (lampX - 24f)..(lampX + lampW + 24f) &&
            screenY in (lampY - 36f)..(lampY + 56f)
        ) {
            lampPulseTimer = 1.6f
            return
        }

        if (screenX in tankX..(tankX + tankW) && screenY in tankY..(tankY + tankH)) {
            val fx = ((screenX - tankX) / tankW.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
            val fy = ((screenY - tankY) / tankH.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
            lastTapXFrac = fx
            lastTapYFrac = fy
            tapFocusTimer = 3.2f

            // Pillbug curls into a tight adorable ball if tapped nearby!
            val pbY = mossSurfaceYFrac(pillbug.xFrac) - 0.018f
            if (hypot(fx - pillbug.xFrac, fy - pbY) < 0.16f) {
                pillbug.curlTimer = 3.6f
                return
            }

            // Snail shyly retracts its big eyestalks if tapped!
            if (hypot(fx - snail.xFrac, fy - snail.yFrac) < 0.14f) {
                snail.retractTimer = 3.0f
                return
            }

            // Ladybug flutters happily to a fresh perch if tapped!
            if (hypot(fx - ladybug.xFrac, fy - ladybug.yFrac) < 0.16f && !ladybug.isFlying) {
                startLadybugFlight(if (ladybug.xFrac < 0.5f) 0.64f else 0.24f)
                return
            }

            // Gentle glass tap: sway ferns, flutter pollinator / fireflies, frog blinks!
            fernBendVel += if (fx < 0.5f) 2.2f else -2.2f
            pollinator.isPerched = false
            pollinator.targetX = (0.20f + rand.nextFloat() * 0.60f)
            pollinator.targetY = (0.18f + rand.nextFloat() * 0.30f)
            twigHero.wingFlick = 1.0f
            if (frogState == FrogState.PERCHED) {
                frogTongueTimer = 0.28f
            }
            // Spawn 3 tiny sparkle dew droplets right where tapped
            for (k in 0 until 3) {
                spawnMistDroplet(
                    (fx + (rand.nextFloat() - 0.5f) * 0.10f).coerceIn(0.08f, 0.92f),
                    (fy + (rand.nextFloat() - 0.5f) * 0.08f).coerceIn(0.08f, 0.72f)
                )
            }
        }
    }

    fun onLongPress(screenX: Float, screenY: Float) {
        if (!initialized) return
        // Long-press mists the vivarium glass with sparkling condensation droplets!
        val cx = ((screenX - tankX) / tankW.coerceAtLeast(1f)).coerceIn(0.15f, 0.85f)
        val cy = ((screenY - tankY) / tankH.coerceAtLeast(1f)).coerceIn(0.12f, 0.55f)
        for (k in 0 until 12) {
            val dx = (cx + (rand.nextFloat() - 0.5f) * 0.55f).coerceIn(0.07f, 0.93f)
            val dy = (cy + (rand.nextFloat() - 0.5f) * 0.36f).coerceIn(0.08f, 0.68f)
            spawnMistDroplet(dx, dy)
        }
        lampPulseTimer = 1.1f
        fernBendVel += (rand.nextFloat() - 0.5f) * 3.0f
    }

    fun onDrag(screenX: Float, screenY: Float, deltaX: Float) {
        if (!initialized) return
        if (screenX in tankX..(tankX + tankW) && screenY in tankY..(tankY + tankH)) {
            fernBendVel += (deltaX / tankW.coerceAtLeast(1f)) * 18f
            lastTapXFrac = ((screenX - tankX) / tankW.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
            lastTapYFrac = ((screenY - tankY) / tankH.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
            tapFocusTimer = 1.6f
        }
    }

    private fun spawnMistDroplet(xFrac: Float, yFrac: Float) {
        val d = droplets[nextDropIdx]
        d.xFrac = xFrac
        d.yFrac = yFrac
        d.r = (tankW * (0.0042f + rand.nextFloat() * 0.0048f)).coerceIn(1.6f, 4.8f)
        d.vy = 0.006f + rand.nextFloat() * 0.016f
        d.life = 0f
        d.maxLife = 9f + rand.nextFloat() * 6f
        d.active = true
        nextDropIdx = (nextDropIdx + 1) % droplets.size
    }

    private fun startLadybugFlight(destX: Float) {
        ladybug.isFlying = true
        ladybug.flyProgress = 0f
        ladybug.flyStartX = ladybug.xFrac
        ladybug.flyStartY = ladybug.yFrac
        ladybug.targetX = destX.coerceIn(0.14f, 0.80f)
        ladybug.targetY = mossSurfaceYFrac(ladybug.targetX) - 0.022f
        ladybug.facing = if (ladybug.targetX >= ladybug.xFrac) 1f else -1f
    }

    // =========================================================================
    // MAIN UPDATE & ULTRA-LIGHT RENDER PIPELINE
    // =========================================================================

    fun updateAndRender(
        canvas: Canvas,
        dt: Float,
        config: WallpaperConfig,
        snapshot: TimeOfDayPalette.TimeSnapshot,
        parallaxX: Float,
        parallaxY: Float,
        isBatterySaver: Boolean,
        isWallpaperMode: Boolean,
        isCharging: Boolean
    ) {
        val clampedDt = dt.coerceIn(0.001f, 0.05f)
        simTime += clampedDt
        if (simTime >= 86400f) simTime -= 86400f

        val w = canvas.width.toFloat().coerceAtLeast(240f)
        val h = canvas.height.toFloat().coerceAtLeast(320f)
        updateGeometry(w, h, config.waterlinePercent, isWallpaperMode)
        if (!initialized) {
            initializeEntities()
            initialized = true
        }

        resolvePalette(config, snapshot)
        invalidateStaticBackdropIfNeeded(w.roundToInt(), h.roundToInt(), config.waterClarity)

        // 1. Lightweight Physics & Charming Stop-and-Go Bug AI
        val livelyBugs = config.heroFishCount > 4
        updateSimulation(clampedDt, config.enableCatVisitor, isBatterySaver, parallaxX)

        // 2. Single-Blit Pre-Baked 90% Static Vivarium Backdrop (~0.3ms memcpy!)
        drawBakedBackdropAndLamp(
            canvas, w.roundToInt(), h.roundToInt(),
            config.waterClarity, isBatterySaver, config.enableBatteryLantern, isCharging
        )

        // 3. Dynamic Vivarium Interior (Clipped cleanly to Rimless Glass!)
        canvas.save()
        canvas.clipRect(tankX, tankY, tankX + tankW, tankY + tankH)

        // 3A. Gently Swaying Curled Fiddlehead Ferns (back & midground)
        drawSwayingFiddleheadFerns(canvas, isBatterySaver)

        // 3B. Floating Soft Mist / Golden Pollen Motes
        if (!isBatterySaver) {
            drawPollenMotes(canvas)
        }

        // 3C. Whimsical Big-Eyed Storybook Bugs & Optional Rare Tree Frog!
        drawTwigHero(canvas)
        if (frogState != FrogState.HIDDEN) {
            drawBigEyedTreeFrog(canvas)
        }
        drawLadybug(canvas)
        if (livelyBugs || config.enableBottomFeeders) {
            drawJewelBeetle(canvas)
        }
        if (config.enableBottomFeeders) {
            drawPillbug(canvas)
            drawCurlySnail(canvas)
        }
        if (pal.isNight) {
            drawFuzzyLunaMoth(canvas)
            drawFireflies(canvas, if (livelyBugs) 3 else 2)
        } else {
            drawFuzzyBumblebee(canvas)
        }

        // 3D. Sparkling Mist Droplets sliding down the front glass
        drawMistDroplets(canvas)

        canvas.restore()

        // 4. Crisp Rimless Low-Iron Glass Edge Highlights & Diagonal Glint
        drawGlassFrame(canvas)
    }

    private fun updateGeometry(w: Float, h: Float, waterlinePct: Int, isWallpaperMode: Boolean) {
        val marginX = (w * 0.044f).coerceIn(10f, 36f)
        val topFrac = if (isWallpaperMode) {
            (waterlinePct / 100f).coerceIn(0.32f, 0.50f) + 0.03f
        } else {
            0.25f
        }
        val shelfReserve = h * (if (isWallpaperMode) 0.075f else 0.052f)
        tankW = (w - marginX * 2f).coerceAtLeast(180f)
        tankX = marginX
        tankY = (h * topFrac).coerceIn(h * 0.20f, h * 0.54f)
        tankH = (h - tankY - shelfReserve).coerceIn(h * 0.36f, h * 0.68f)
        soilTopY = tankY + tankH * 0.825f
        lampW = tankW * 0.76f
        lampY = (tankY - tankH * (if (isWallpaperMode) 0.25f else 0.19f)).coerceAtLeast(h * 0.055f)
    }

    private fun initializeEntities() {
        ladybug.xFrac = 0.24f
        ladybug.yFrac = mossSurfaceYFrac(0.24f) - 0.020f
        ladybug.targetX = ladybug.xFrac
        ladybug.targetY = ladybug.yFrac

        pollinator.xFrac = 0.70f
        pollinator.yFrac = 0.26f
        pollinator.targetX = 0.64f
        pollinator.targetY = 0.28f

        beetle.xFrac = 0.34f
        beetle.targetX = 0.52f
        pillbug.xFrac = 0.64f
        pillbug.targetX = 0.48f

        for (m in motes) {
            m.nx = 0.08f + rand.nextFloat() * 0.84f
            m.ny = 0.10f + rand.nextFloat() * 0.62f
            m.r = 1.0f + rand.nextFloat() * 1.5f
            m.phase = rand.nextFloat() * 6.28f
            m.drift = (rand.nextFloat() - 0.5f) * 0.010f
        }
    }

    // =========================================================================
    // TERRAIN & STORYBOOK TWIG CURVES
    // =========================================================================

    /** Smooth terraced moss hill height in normalized tankY fraction (0=top rim, 1=bottom glass). */
    private fun mossSurfaceYFrac(xFrac: Float): Float {
        val x = xFrac.coerceIn(0f, 1f)
        val leftMound = exp(-((x - 0.22f) * (x - 0.22f)) * 18f) * 0.165f
        val rightMound = exp(-((x - 0.82f) * (x - 0.82f)) * 15f) * 0.115f
        val midDip = exp(-((x - 0.52f) * (x - 0.52f)) * 22f) * 0.025f
        return (0.805f - leftMound - rightMound + midDip).coerceIn(0.56f, 0.83f)
    }

    private fun evalTwigX(t: Float): Float {
        val x0 = tankX + tankW * 0.30f
        val cx = tankX + tankW * 0.50f
        val x1 = tankX + tankW * 0.78f
        val u = 1f - t
        return u * u * x0 + 2f * u * t * cx + t * t * x1
    }

    private fun evalTwigY(t: Float): Float {
        val y0 = tankY + tankH * 0.72f
        val cy = tankY + tankH * 0.44f
        val y1 = tankY + tankH * 0.50f
        val u = 1f - t
        return u * u * y0 + 2f * u * t * cy + t * t * y1
    }

    private fun evalTwigAng(t: Float): Float {
        val x0 = tankX + tankW * 0.30f; val cx = tankX + tankW * 0.50f; val x1 = tankX + tankW * 0.78f
        val y0 = tankY + tankH * 0.72f; val cy = tankY + tankH * 0.44f; val y1 = tankY + tankH * 0.50f
        val u = 1f - t
        return atan2(2f * u * (cy - y0) + 2f * t * (y1 - cy), 2f * u * (cx - x0) + 2f * t * (x1 - cx))
    }

    private fun evalTwigForkX(t: Float): Float {
        val x0 = evalTwigX(0.55f)
        val cx = tankX + tankW * 0.60f
        val x1 = tankX + tankW * 0.69f
        val u = 1f - t
        return u * u * x0 + 2f * u * t * cx + t * t * x1
    }

    private fun evalTwigForkY(t: Float): Float {
        val y0 = evalTwigY(0.55f)
        val cy = tankY + tankH * 0.46f
        val y1 = tankY + tankH * 0.38f
        val u = 1f - t
        return u * u * y0 + 2f * u * t * cy + t * t * y1
    }

    // =========================================================================
    // SIMULATION UPDATE (CHARMING STOP-AND-GO BIG-EYED PERSONALITIES!)
    // =========================================================================

    private fun stepBlink(dt: Float, timer: Float, dur: Float, onUpdate: (Float, Float) -> Unit) {
        if (dur > 0f) {
            onUpdate(timer, (dur - dt).coerceAtLeast(0f))
        } else {
            val nextT = timer - dt
            if (nextT <= 0f) {
                onUpdate(2.2f + rand.nextFloat() * 3.2f, 0.14f)
            } else {
                onUpdate(nextT, 0f)
            }
        }
    }

    private fun updateSimulation(dt: Float, enableFrog: Boolean, isBatterySaver: Boolean, parallaxX: Float) {
        if (lampPulseTimer > 0f) lampPulseTimer = (lampPulseTimer - dt).coerceAtLeast(0f)
        if (tapFocusTimer > 0f) tapFocusTimer = (tapFocusTimer - dt).coerceAtLeast(0f)

        // Spring-damped fern sway (responds subtly to tilt, drag & passing bugs!)
        val damp = exp(-3.6f * dt)
        fernBendVel = (fernBendVel + (-14f * fernBend + parallaxX * 1.4f) * dt) * damp
        fernBend = (fernBend + fernBendVel * dt).coerceIn(-1.1f, 1.1f)

        // 1. Plump Spotted Ladybug
        stepBlink(dt, ladybug.blinkTimer, ladybug.blinkDur) { t, d -> ladybug.blinkTimer = t; ladybug.blinkDur = d }
        if (ladybug.isFlying) {
            ladybug.flyProgress += dt * 1.15f
            val u = ladybug.flyProgress.coerceIn(0f, 1f)
            val ease = u * u * (3f - 2f * u)
            ladybug.xFrac = ladybug.flyStartX + (ladybug.targetX - ladybug.flyStartX) * ease
            ladybug.yFrac = ladybug.flyStartY + (ladybug.targetY - ladybug.flyStartY) * ease - sin(u * PI.toFloat()) * 0.18f
            ladybug.wingOpen = sin(u * PI.toFloat()).coerceIn(0f, 1f)
            if (ladybug.flyProgress >= 1f) {
                ladybug.isFlying = false
                ladybug.wingOpen = 0f
                ladybug.pauseTimer = 3.2f + rand.nextFloat() * 3.4f
            }
        } else {
            ladybug.wingOpen *= exp(-10f * dt)
            if (pal.isNight) {
                // At night, cozy up under the glowing right amber mushroom cap (Concept C!)
                val cozyX = 0.72f
                val dx = cozyX - ladybug.xFrac
                if (abs(dx) > 0.015f) {
                    ladybug.facing = if (dx > 0f) 1f else -1f
                    ladybug.xFrac += ladybug.facing * 0.055f * dt
                    ladybug.walkPhase += dt * 10f
                }
                ladybug.yFrac = mossSurfaceYFrac(ladybug.xFrac) - 0.018f
            } else {
                val dx = ladybug.targetX - ladybug.xFrac
                if (abs(dx) > 0.012f) {
                    ladybug.facing = if (dx > 0f) 1f else -1f
                    ladybug.xFrac = (ladybug.xFrac + ladybug.facing * 0.048f * dt).coerceIn(0.12f, 0.84f)
                    ladybug.yFrac = mossSurfaceYFrac(ladybug.xFrac) - 0.020f
                    ladybug.walkPhase += dt * 11f
                } else {
                    ladybug.pauseTimer -= dt
                    if (ladybug.pauseTimer <= 0f) {
                        if (rand.nextFloat() < 0.28f) {
                            startLadybugFlight(0.16f + rand.nextFloat() * 0.64f)
                        } else {
                            ladybug.targetX = (0.14f + rand.nextFloat() * 0.66f)
                            ladybug.pauseTimer = 2.6f + rand.nextFloat() * 3.2f
                        }
                    }
                }
            }
        }

        // 2. Fuzzy Bumblebee (day) / Fuzzy Luna Moth (night)
        stepBlink(dt, pollinator.blinkTimer, pollinator.blinkDur) { t, d -> pollinator.blinkTimer = t; pollinator.blinkDur = d }
        pollinator.hoverPhase = (pollinator.hoverPhase + dt * 3.2f) % 628.3185f
        pollinator.wingPhase = (pollinator.wingPhase + dt * (if (pal.isNight) 12f else 34f)) % 628.3185f
        pollinator.stateTimer -= dt
        if (pal.isNight) {
            // Luna Moth rests serenely on the left fiddlehead fern curl, occasionally fluttering gently!
            val perchX = 0.27f
            val perchY = 0.36f
            if (pollinator.stateTimer <= 0f) {
                pollinator.isPerched = !pollinator.isPerched
                pollinator.stateTimer = if (pollinator.isPerched) (7.5f + rand.nextFloat() * 6.0f) else (2.8f + rand.nextFloat() * 1.8f)
                if (!pollinator.isPerched) {
                    pollinator.targetX = 0.24f + rand.nextFloat() * 0.44f
                    pollinator.targetY = 0.20f + rand.nextFloat() * 0.22f
                }
            }
            val tx = if (pollinator.isPerched) perchX else pollinator.targetX
            val ty = if (pollinator.isPerched) perchY else pollinator.targetY
            val dx = tx - pollinator.xFrac
            val dy = ty - pollinator.yFrac
            pollinator.xFrac += dx * (dt * 1.8f).coerceAtMost(1f)
            pollinator.yFrac += dy * (dt * 1.8f).coerceAtMost(1f)
            if (abs(dx) > 0.01f) pollinator.facing = if (dx >= 0f) 1f else -1f
        } else {
            if (pollinator.stateTimer <= 0f) {
                pollinator.stateTimer = 2.6f + rand.nextFloat() * 2.8f
                pollinator.targetX = 0.18f + rand.nextFloat() * 0.66f
                pollinator.targetY = 0.16f + rand.nextFloat() * 0.30f
            }
            val dx = pollinator.targetX - pollinator.xFrac
            val dy = pollinator.targetY - pollinator.yFrac
            val blend = (dt * 2.2f).coerceAtMost(1f)
            pollinator.vx += (dx * 0.95f - pollinator.vx) * blend
            pollinator.vy += (dy * 0.95f - pollinator.vy) * blend
            pollinator.xFrac = (pollinator.xFrac + pollinator.vx * dt).coerceIn(0.12f, 0.88f)
            pollinator.yFrac = (pollinator.yFrac + pollinator.vy * dt).coerceIn(0.12f, 0.50f)
            if (abs(pollinator.vx) > 0.008f) pollinator.facing = if (pollinator.vx >= 0f) 1f else -1f
        }

        // 3. Twig Hero (Praying Mantis / Goofy-Eyed Damselfly) — tracks pollinator, fireflies, or user taps!
        stepBlink(dt, twigHero.blinkTimer, twigHero.blinkDur) { t, d -> twigHero.blinkTimer = t; twigHero.blinkDur = d }
        twigHero.swayPhase = (twigHero.swayPhase + dt * 1.4f) % 628.3185f
        if (twigHero.wingFlick > 0f) twigHero.wingFlick = (twigHero.wingFlick - dt * 1.8f).coerceAtLeast(0f)
        twigHero.idleTimer -= dt
        if (twigHero.idleTimer <= 0f) {
            twigHero.idleTimer = 5.5f + rand.nextFloat() * 5.0f
            twigHero.wingFlick = 0.85f
        }
        val heroX = (evalTwigX(twigHero.twigT) - tankX) / tankW.coerceAtLeast(1f)
        val heroY = (evalTwigY(twigHero.twigT) - tankY) / tankH.coerceAtLeast(1f)
        val watchX = if (tapFocusTimer > 0f) lastTapXFrac else if (pal.isNight) fireflies[0].xFrac else pollinator.xFrac
        val watchY = if (tapFocusTimer > 0f) lastTapYFrac else if (pal.isNight) fireflies[0].yFrac else pollinator.yFrac
        val tgtLookX = ((watchX - heroX) * 2.5f).coerceIn(-1f, 1f)
        val tgtLookY = ((watchY - heroY) * 2.5f).coerceIn(-1f, 1f)
        twigHero.headLookX += (tgtLookX - twigHero.headLookX) * (dt * 4.5f).coerceAtMost(1f)
        twigHero.headLookY += (tgtLookY - twigHero.headLookY) * (dt * 4.5f).coerceAtMost(1f)

        // 4. Shiny Emerald Jewel Beetle
        stepBlink(dt, beetle.blinkTimer, beetle.blinkDur) { t, d -> beetle.blinkTimer = t; beetle.blinkDur = d }
        val bdx = beetle.targetX - beetle.xFrac
        if (abs(bdx) > 0.012f) {
            beetle.facing = if (bdx > 0f) 1f else -1f
            beetle.xFrac = (beetle.xFrac + beetle.facing * 0.042f * dt).coerceIn(0.16f, 0.84f)
            beetle.walkPhase += dt * 13f
        } else {
            beetle.pauseTimer -= dt
            if (beetle.pauseTimer <= 0f) {
                beetle.targetX = 0.18f + rand.nextFloat() * 0.64f
                beetle.pauseTimer = 3.0f + rand.nextFloat() * 3.8f
            }
        }

        // 5. Roly-Poly Pillbug (curls into a tight little sphere on tap!)
        stepBlink(dt, pillbug.blinkTimer, pillbug.blinkDur) { t, d -> pillbug.blinkTimer = t; pillbug.blinkDur = d }
        if (pillbug.curlTimer > 0f) {
            pillbug.curlTimer = (pillbug.curlTimer - dt).coerceAtLeast(0f)
            pillbug.curlAmt += (1f - pillbug.curlAmt) * (dt * 9.0f).coerceAtMost(1f)
        } else {
            pillbug.curlAmt *= exp(-6.0f * dt)
            if (pillbug.curlAmt < 0.08f) {
                val pdx = pillbug.targetX - pillbug.xFrac
                if (abs(pdx) > 0.010f) {
                    pillbug.facing = if (pdx > 0f) 1f else -1f
                    pillbug.xFrac = (pillbug.xFrac + pillbug.facing * 0.032f * dt).coerceIn(0.22f, 0.78f)
                    pillbug.walkPhase += dt * 14f
                } else {
                    pillbug.pauseTimer -= dt
                    if (pillbug.pauseTimer <= 0f) {
                        pillbug.targetX = 0.24f + rand.nextFloat() * 0.52f
                        pillbug.pauseTimer = 2.4f + rand.nextFloat() * 3.2f
                    }
                }
            }
        }

        // 6. Sleepy Curly-Shell Glass Snail
        stepBlink(dt, snail.blinkTimer, snail.blinkDur) { t, d -> snail.blinkTimer = t; snail.blinkDur = d }
        snail.phase = (snail.phase + dt * 2.8f) % 628.3185f
        if (snail.retractTimer > 0f) {
            snail.retractTimer = (snail.retractTimer - dt).coerceAtLeast(0f)
        } else {
            snail.yFrac += snail.dir * 0.0085f * dt
            if (snail.yFrac < 0.26f) { snail.yFrac = 0.26f; snail.dir = 1f }
            if (snail.yFrac > 0.66f) { snail.yFrac = 0.66f; snail.dir = -1f }
        }

        // 7. Twilight Fireflies
        if (pal.isNight) {
            for (ff in fireflies) {
                ff.glowPhase = (ff.glowPhase + dt * 2.4f) % 628.3185f
                ff.wingPhase = (ff.wingPhase + dt * 28f) % 628.3185f
                ff.timer -= dt
                if (ff.timer <= 0f) {
                    ff.timer = 2.4f + rand.nextFloat() * 2.8f
                    ff.targetX = 0.18f + rand.nextFloat() * 0.64f
                    ff.targetY = 0.16f + rand.nextFloat() * 0.42f
                }
                val fdx = ff.targetX - ff.xFrac
                val fdy = ff.targetY - ff.yFrac
                ff.vx += (fdx * 0.65f - ff.vx) * (dt * 2.0f).coerceAtMost(1f)
                ff.vy += (fdy * 0.65f - ff.vy) * (dt * 2.0f).coerceAtMost(1f)
                ff.xFrac = (ff.xFrac + ff.vx * dt).coerceIn(0.10f, 0.90f)
                ff.yFrac = (ff.yFrac + ff.vy * dt).coerceIn(0.12f, 0.58f)
                if (abs(ff.vx) > 0.006f) ff.facing = if (ff.vx >= 0f) 1f else -1f
            }
        }

        // 8. Rare Big-Eyed Little Green Tree Frog Visitor!
        if (!enableFrog && frogState != FrogState.HIDDEN && frogState != FrogState.HOP_OUT) {
            frogState = FrogState.HOP_OUT
            frogProgress = 0f
        }
        if (frogState != FrogState.HIDDEN) {
            stepBlink(dt, frogBlinkTimer, frogBlinkDur) { t, d -> frogBlinkTimer = t; frogBlinkDur = d }
            frogThroatPhase = (frogThroatPhase + dt * 3.4f) % 628.3185f
            if (frogTongueTimer > 0f) frogTongueTimer = (frogTongueTimer - dt).coerceAtLeast(0f)
        }
        when (frogState) {
            FrogState.HIDDEN -> {
                if (enableFrog) {
                    frogTimer -= dt
                    if (frogTimer <= 0f) {
                        frogState = FrogState.HOP_IN
                        frogProgress = 0f
                    }
                }
            }
            FrogState.HOP_IN -> {
                frogProgress += dt * 1.45f
                if (frogProgress >= 1f) {
                    frogProgress = 1f
                    frogState = FrogState.PERCHED
                    frogTimer = 10f + rand.nextFloat() * 7f
                }
            }
            FrogState.PERCHED -> {
                frogTimer -= dt
                if (rand.nextFloat() < dt * 0.14f && frogTongueTimer <= 0f) {
                    frogTongueTimer = 0.24f
                }
                if (frogTimer <= 0f) {
                    frogState = FrogState.HOP_OUT
                    frogProgress = 0f
                }
            }
            FrogState.HOP_OUT -> {
                frogProgress += dt * 1.55f
                if (frogProgress >= 1f) {
                    frogState = FrogState.HIDDEN
                    frogTimer = 58f + rand.nextFloat() * 48f
                }
            }
        }

        // 9. Sparkling Mist Droplets sliding slowly down the glass
        for (d in droplets) {
            if (!d.active) continue
            d.life += dt
            if (d.life > 1.2f) {
                d.yFrac += d.vy * dt
            }
            if (d.life >= d.maxLife || d.yFrac > 0.84f) {
                d.active = false
            }
        }

        // 10. Floating Pollen / Mist Motes
        if (!isBatterySaver) {
            for (m in motes) {
                m.phase = (m.phase + dt * 1.1f) % 628.3185f
                m.nx += (m.drift + sin(m.phase) * 0.005f + fernBend * 0.015f) * dt
                m.ny += cos(m.phase * 0.8f) * 0.004f * dt
                if (m.nx < 0.06f) m.nx = 0.94f
                if (m.nx > 0.94f) m.nx = 0.06f
                if (m.ny < 0.08f) m.ny = 0.68f
                if (m.ny > 0.70f) m.ny = 0.10f
            }
        }
    }

    // =========================================================================
    // PALETTE RESOLUTION (CONCEPT B DAYTIME <-> CONCEPT C TWILIGHT/NIGHT + OLED!)
    // =========================================================================

    private fun resolvePalette(config: WallpaperConfig, snapshot: TimeOfDayPalette.TimeSnapshot) {
        val isAmoled = (config.paletteFamily == PaletteFamily.AMOLED && !snapshot.isLightSurface)
        val isNight = snapshot.isNight || isAmoled
        val isDay = !isNight && snapshot.isLightSurface
        pal.isDaylight = isDay
        pal.isNight = isNight
        pal.isAmoled = isAmoled

        when {
            isAmoled -> {
                pal.roomTop = 0xFF000000.toInt(); pal.roomBot = 0xFF000000.toInt()
                pal.lampBody = 0xFF1F2A30.toInt(); pal.lampGlow = 0xFF96F2E0.toInt()
                pal.beamTop = 0x366CE8D6; pal.beamBot = 0x00000000
                pal.shelfTop = 0xFF141210.toInt(); pal.shelfFront = 0xFF090807.toInt(); pal.shelfGrain = 0xFF241E1A.toInt()
                pal.glassBgTop = 0xFF030709.toInt(); pal.glassBgBot = 0xFF010304.toInt()
                pal.glassEdge = 0x9080C8C2.toInt(); pal.glassSheen = 0x16B8F2EC
                pal.ink = 0xFF080D0F.toInt()
                pal.pebbleA = 0xFF3E4448.toInt(); pal.pebbleB = 0xFF2B3136.toInt()
                pal.charcoal = 0xFF121518.toInt(); pal.soil = 0xFF2B1E16.toInt()
                pal.mossDark = 0xFF133A2E.toInt(); pal.mossMid = 0xFF1E5C45.toInt(); pal.mossBright = 0xFF358A63.toInt()
                pal.twigDark = 0xFF382419.toInt(); pal.twigMid = 0xFF563926.toInt(); pal.twigHi = 0xFF7D583E.toInt()
                pal.fernDark = 0xFF1D5E44.toInt(); pal.fernBright = 0xFF42A876.toInt()
                pal.vineLeaf = 0xFF246A4B.toInt(); pal.vineHi = 0xFF52B682.toInt()
                pal.mushLeftCap = 0xFF4CF0E2.toInt(); pal.mushLeftSpot = 0xFFE2FFFC.toInt(); pal.mushLeftGlow = 0x5646F5E8
                pal.mushRightCap = 0xFFF5A94C.toInt(); pal.mushRightSpot = 0xFFFFF3D4.toInt(); pal.mushRightGlow = 0x4EFFB854
                pal.mushStem = 0xFFDCCCB4.toInt()
                pal.mistColor = 0x1482DCE0; pal.moteColor = 0x58FFE89E
            }
            isNight -> { // Concept C: Enchanting Twilight / Midnight Bioluminescent Vivarium!
                pal.roomTop = 0xFF162236.toInt(); pal.roomBot = 0xFF22334D.toInt()
                pal.lampBody = 0xFF3A302B.toInt(); pal.lampGlow = 0xFFFFDDA0.toInt()
                pal.beamTop = 0x62FFD486; pal.beamBot = 0x06427C8C
                pal.shelfTop = 0xFF5B3F2E.toInt(); pal.shelfFront = 0xFF3B271C.toInt(); pal.shelfGrain = 0xFF6F4E3A.toInt()
                pal.glassBgTop = 0xFF263B52.toInt(); pal.glassBgBot = 0xFF192B3B.toInt()
                pal.glassEdge = 0xA8C8E4EA.toInt(); pal.glassSheen = 0x1EC8EEF2
                pal.ink = 0xFF172026.toInt()
                pal.pebbleA = 0xFF6F7A82.toInt(); pal.pebbleB = 0xFF4F5961.toInt()
                pal.charcoal = 0xFF242B30.toInt(); pal.soil = 0xFF4A3425.toInt()
                pal.mossDark = 0xFF1A4B3D.toInt(); pal.mossMid = 0xFF286E52.toInt(); pal.mossBright = 0xFF479D72.toInt()
                pal.twigDark = 0xFF4D3423.toInt(); pal.twigMid = 0xFF724E35.toInt(); pal.twigHi = 0xFFA27654.toInt()
                pal.fernDark = 0xFF276A4E.toInt(); pal.fernBright = 0xFF59B37D.toInt()
                pal.vineLeaf = 0xFF2C7554.toInt(); pal.vineHi = 0xFF64C08A.toInt()
                pal.mushLeftCap = 0xFF52EFE2.toInt(); pal.mushLeftSpot = 0xFFE6FFFC.toInt(); pal.mushLeftGlow = 0x5C48F2E4
                pal.mushRightCap = 0xFFF2A44D.toInt(); pal.mushRightSpot = 0xFFFFF4D6.toInt(); pal.mushRightGlow = 0x52FFB654
                pal.mushStem = 0xFFE8D8BE.toInt()
                pal.mistColor = 0x24A8CEDC; pal.moteColor = 0x62FFEB9E
            }
            !isDay -> { // Cozy Warm Golden Dusk / Dawn Storybook Glow
                pal.roomTop = 0xFF464D5E.toInt(); pal.roomBot = 0xFF726468.toInt()
                pal.lampBody = 0xFF3E444D.toInt(); pal.lampGlow = 0xFFFFE5A8.toInt()
                pal.beamTop = 0x68FFD894; pal.beamBot = 0x08B8C8B4
                pal.shelfTop = 0xFF9C724E.toInt(); pal.shelfFront = 0xFF6E4D33.toInt(); pal.shelfGrain = 0xFFB0845E.toInt()
                pal.glassBgTop = 0xFFDCE6DF.toInt(); pal.glassBgBot = 0xFFB5C7BC.toInt()
                pal.glassEdge = 0xB8F5EFE2.toInt(); pal.glassSheen = 0x28FFF8E8
                pal.ink = 0xFF262A28.toInt()
                pal.pebbleA = 0xFFA69882.toInt(); pal.pebbleB = 0xFF7D705F.toInt()
                pal.charcoal = 0xFF3A3532.toInt(); pal.soil = 0xFF5E412D.toInt()
                pal.mossDark = 0xFF3C6A42.toInt(); pal.mossMid = 0xFF5D9254.toInt(); pal.mossBright = 0xFF88BA66.toInt()
                pal.twigDark = 0xFF5B3E2B.toInt(); pal.twigMid = 0xFF845B3E.toInt(); pal.twigHi = 0xFFB2835F.toInt()
                pal.fernDark = 0xFF3F7E4C.toInt(); pal.fernBright = 0xFF76B568.toInt()
                pal.vineLeaf = 0xFF4A8C55.toInt(); pal.vineHi = 0xFF83C276.toInt()
                pal.mushLeftCap = 0xFFE86A4D.toInt(); pal.mushLeftSpot = 0xFFFFF4DE.toInt(); pal.mushLeftGlow = 0x26FF9C66
                pal.mushRightCap = 0xFFF0965C.toInt(); pal.mushRightSpot = 0xFFFFF5E0.toInt(); pal.mushRightGlow = 0x22FFBB70
                pal.mushStem = 0xFFF3E2C6.toInt()
                pal.mistColor = 0x1EFFF4DC; pal.moteColor = 0x56FFF3C4
            }
            else -> { // Concept B: Crisp Sunlit Storybook Gouache Rimless Vivarium!
                pal.roomTop = 0xFFC5DCDA.toInt(); pal.roomBot = 0xFFE3EBE3.toInt()
                pal.lampBody = 0xFF6B777A.toInt(); pal.lampGlow = 0xFFFFFDF0.toInt()
                pal.beamTop = 0x76FFFBE0; pal.beamBot = 0x06D4EAE2
                pal.shelfTop = 0xFFC7945B.toInt(); pal.shelfFront = 0xFF9F6F3C.toInt(); pal.shelfGrain = 0xFFD9A971.toInt()
                pal.glassBgTop = 0xFFF1F7F1.toInt(); pal.glassBgBot = 0xFFD6E6DA.toInt()
                pal.glassEdge = 0xCC688488.toInt(); pal.glassSheen = 0x3AFFFFFF
                pal.ink = 0xFF24302C.toInt()
                pal.pebbleA = 0xFFB6A58C.toInt(); pal.pebbleB = 0xFF8E7E6A.toInt()
                pal.charcoal = 0xFF46423E.toInt(); pal.soil = 0xFF694832.toInt()
                pal.mossDark = 0xFF497D45.toInt(); pal.mossMid = 0xFF72AA56.toInt(); pal.mossBright = 0xFF9ED068.toInt()
                pal.twigDark = 0xFF68452D.toInt(); pal.twigMid = 0xFF936543.toInt(); pal.twigHi = 0xFFC28E66.toInt()
                pal.fernDark = 0xFF448A50.toInt(); pal.fernBright = 0xFF7EC26E.toInt()
                pal.vineLeaf = 0xFF559B5C.toInt(); pal.vineHi = 0xFF8FD07E.toInt()
                pal.mushLeftCap = 0xFFE5684C.toInt(); pal.mushLeftSpot = 0xFFFFF6E4.toInt(); pal.mushLeftGlow = 0x00000000
                pal.mushRightCap = 0xFFEC8A5E.toInt(); pal.mushRightSpot = 0xFFFFF6E4.toInt(); pal.mushRightGlow = 0x00000000
                pal.mushStem = 0xFFF7E7CC.toInt()
                pal.mistColor = 0x1CFFFFFF; pal.moteColor = 0x62FFFCE0
            }
        }

        if (!isAmoled) {
            when (config.paletteFamily) {
                PaletteFamily.EMBER -> {
                    pal.roomTop = TimeOfDayPalette.lerpColor(pal.roomTop, 0xFF8C5B4C.toInt(), 0.24f)
                    pal.roomBot = TimeOfDayPalette.lerpColor(pal.roomBot, 0xFFC9997A.toInt(), 0.22f)
                    pal.glassBgTop = TimeOfDayPalette.lerpColor(pal.glassBgTop, 0xFFE6CBB6.toInt(), 0.22f)
                }
                PaletteFamily.MOSS -> {
                    pal.roomTop = TimeOfDayPalette.lerpColor(pal.roomTop, 0xFF7FA686.toInt(), 0.22f)
                    pal.mossMid = TimeOfDayPalette.lerpColor(pal.mossMid, 0xFF5FA052.toInt(), 0.25f)
                }
                else -> Unit
            }
        }
    }

    private fun computePalHash(): Int {
        var h = pal.roomTop
        h = h * 31 + pal.roomBot
        h = h * 31 + pal.glassBgTop
        h = h * 31 + pal.mossMid
        h = h * 31 + pal.mushLeftCap
        h = h * 31 + if (pal.isNight) 2 else if (pal.isDaylight) 1 else 0
        h = h * 31 + if (pal.isAmoled) 4 else 0
        return h
    }

    private fun invalidateStaticBackdropIfNeeded(w: Int, h: Int, waterClarity: Float) {
        val ty = tankY.roundToInt()
        val clarityKey = (waterClarity * 20f).roundToInt()
        val ph = computePalHash()
        if (cachedBackdropW != w || cachedBackdropH != h || cachedBackdropTankY != ty ||
            cachedBackdropClarity != clarityKey || cachedPalHash != ph
        ) {
            cachedBackdropW = w
            cachedBackdropH = h
            cachedBackdropTankY = ty
            cachedBackdropClarity = clarityKey
            cachedPalHash = ph
            fullBackdropBitmap?.let { if (!it.isRecycled) it.recycle() }
            fullBackdropBitmap = null
        }
    }

    // =========================================================================
    // SINGLE-BLIT PRE-BAKED 90% STATIC VIVARIUM BACKDROP (~0.3ms!)
    // =========================================================================

    private fun drawBakedBackdropAndLamp(
        canvas: Canvas,
        wInt: Int,
        hInt: Int,
        waterClarity: Float,
        isBatterySaver: Boolean,
        enableBatteryIndicator: Boolean,
        isCharging: Boolean
    ) {
        var bBmp = fullBackdropBitmap
        if (bBmp == null || bBmp.isRecycled) {
            val bmp = Bitmap.createBitmap(wInt.coerceAtLeast(240), hInt.coerceAtLeast(320), Bitmap.Config.RGB_565)
            val c = Canvas(bmp)
            bakeStaticVivariumScene(c, wInt.toFloat(), hInt.toFloat(), waterClarity, isBatterySaver)
            fullBackdropBitmap = bmp
            bBmp = bmp
        }
        canvas.drawBitmap(bBmp, 0f, 0f, null)

        val w = wInt.toFloat()
        val lampX = (w - lampW) * 0.5f
        val lampThick = (tankH * 0.021f).coerceIn(7f, 14f)
        if (lampPulseTimer > 0f) {
            val pulseAlpha = (sin((lampPulseTimer / 1.6f) * PI.toFloat()).coerceAtLeast(0f) * 44f).toInt().coerceIn(0, 56)
            if (pulseAlpha > 0) {
                val beamY0 = lampY + lampThick * 0.85f
                val beamY1 = tankY + tankH * 0.72f
                shapePath.rewind()
                shapePath.moveTo(lampX + 6f, beamY0)
                shapePath.lineTo(lampX + lampW - 6f, beamY0)
                shapePath.lineTo(tankX + tankW + tankW * 0.04f, beamY1)
                shapePath.lineTo(tankX - tankW * 0.04f, beamY1)
                shapePath.close()
                fillPaint.color = withAlpha(pal.lampGlow, pulseAlpha)
                canvas.drawPath(shapePath, fillPaint)
            }
        }
        if (enableBatteryIndicator && isCharging) {
            val pulse = 0.5f + 0.5f * sin(simTime * 2.6f)
            fillPaint.color = (0x006CE8B8) or ((120 + (pulse * 125f).toInt()).coerceIn(90, 245) shl 24)
            canvas.drawCircle(lampX + lampW - 14f, lampY + lampThick * 0.36f, (lampThick * 0.24f).coerceAtLeast(2.2f), fillPaint)
        }
    }

    private fun bakeStaticVivariumScene(c: Canvas, w: Float, h: Float, waterClarity: Float, isBatterySaver: Boolean) {
        // 1. Room Wall + Soft Grow-Lamp Ambient Halo
        if (pal.isAmoled) {
            fillPaint.color = 0xFF000000.toInt()
            c.drawRect(0f, 0f, w, h, fillPaint)
        } else {
            gradPaint.shader = LinearGradient(0f, 0f, 0f, h, pal.roomTop, pal.roomBot, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, gradPaint)
            gradPaint.shader = null

            val haloX = w * 0.5f
            val haloY = (lampY + tankY) * 0.54f
            val haloR = (tankW * 0.82f).coerceAtLeast(140f)
            val haloCol = withAlpha(pal.lampGlow, if (pal.isNight) 58 else 52)
            var hBmp = wallHaloBitmap
            if (hBmp == null || hBmp.isRecycled || cachedHaloCol != haloCol) {
                hBmp?.let { if (!it.isRecycled) it.recycle() }
                cachedHaloCol = haloCol
                val sz = 128
                val newBmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val hc = Canvas(newBmp)
                val half = sz * 0.5f
                gradPaint.shader = RadialGradient(half, half, half, haloCol, 0x00000000, Shader.TileMode.CLAMP)
                hc.drawCircle(half, half, half, gradPaint)
                gradPaint.shader = null
                wallHaloBitmap = newBmp
                hBmp = newBmp
            }
            destRect.set(haloX - haloR, haloY - haloR, haloX + haloR, haloY + haloR)
            c.drawBitmap(hBmp, null, destRect, bitmapPaint)
        }

        // 2. Warm Wooden Tabletop Shelf
        val shelfTopY = tankY + tankH - 2f
        val shelfThick = (h * 0.020f).coerceIn(10f, 22f)
        fillPaint.color = pal.shelfTop
        c.drawRect(0f, shelfTopY, w, shelfTopY + shelfThick, fillPaint)
        fillPaint.color = pal.shelfFront
        c.drawRect(0f, shelfTopY + shelfThick, w, h, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = 1.2f
        c.drawLine(0f, shelfTopY, w, shelfTopY, strokePaint)
        if (!pal.isAmoled) {
            strokePaint.color = pal.shelfGrain
            strokePaint.strokeWidth = 1.0f
            c.drawLine(0f, shelfTopY + shelfThick * 0.52f, w, shelfTopY + shelfThick * 0.52f, strokePaint)
            fillPaint.color = 0x36000000
            c.drawRect(tankX + 2f, shelfTopY, tankX + tankW - 2f, shelfTopY + 5f, fillPaint)
        }

        // 3. Suspended Twin-Wire Grow-Lamp + Soft Volumetric Light Cone
        val lampX = (w - lampW) * 0.5f
        val lampThick = (tankH * 0.021f).coerceIn(7f, 14f)
        strokePaint.color = if (pal.isAmoled) 0x555E7A86 else pal.ink
        strokePaint.strokeWidth = (w * 0.0024f).coerceIn(1.1f, 2.2f)
        c.drawLine(lampX + lampW * 0.11f, 0f, lampX + lampW * 0.11f, lampY, strokePaint)
        c.drawLine(lampX + lampW * 0.89f, 0f, lampX + lampW * 0.89f, lampY, strokePaint)
        fillPaint.color = pal.lampBody
        c.drawRect(lampX + lampW * 0.11f - 3f, lampY - 4f, lampX + lampW * 0.11f + 3f, lampY, fillPaint)
        c.drawRect(lampX + lampW * 0.89f - 3f, lampY - 4f, lampX + lampW * 0.89f + 3f, lampY, fillPaint)

        val beamY0 = lampY + lampThick * 0.85f
        val beamY1 = tankY + tankH * 0.72f
        if (waterClarity > 0.40f) {
            gradPaint.shader = LinearGradient(0f, beamY0, 0f, beamY1, pal.beamTop, pal.beamBot, Shader.TileMode.CLAMP)
            shapePath.rewind()
            shapePath.moveTo(lampX + 6f, beamY0)
            shapePath.lineTo(lampX + lampW - 6f, beamY0)
            shapePath.lineTo(tankX + tankW + tankW * 0.04f, beamY1)
            shapePath.lineTo(tankX - tankW * 0.04f, beamY1)
            shapePath.close()
            c.drawPath(shapePath, gradPaint)
            gradPaint.shader = null
        }

        fillPaint.color = pal.lampBody
        c.drawRoundRect(lampX, lampY, lampX + lampW, lampY + lampThick, 3f, 3f, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = 1.1f
        c.drawRoundRect(lampX, lampY, lampX + lampW, lampY + lampThick, 3f, 3f, strokePaint)
        fillPaint.color = pal.lampGlow
        c.drawRect(lampX + 5f, lampY + lampThick * 0.68f, lampX + lampW - 5f, lampY + lampThick - 1f, fillPaint)

        // 4. Rimless Vivarium Interior Backdrop (Clipped cleanly!)
        c.save()
        c.clipRect(tankX, tankY, tankX + tankW, tankY + tankH)

        gradPaint.shader = LinearGradient(0f, tankY, 0f, tankY + tankH, pal.glassBgTop, pal.glassBgBot, Shader.TileMode.CLAMP)
        c.drawRect(tankX, tankY, tankX + tankW, tankY + tankH, gradPaint)
        gradPaint.shader = null

        // Soft swirling mist ribbons inside glass (extra cozy in Twilight/Night!)
        if (!pal.isAmoled && waterClarity > 0.45f) {
            fillPaint.color = pal.mistColor
            c.drawOval(tankX - tankW * 0.06f, tankY + tankH * 0.24f, tankX + tankW * 0.56f, tankY + tankH * 0.52f, fillPaint)
            c.drawOval(tankX + tankW * 0.42f, tankY + tankH * 0.18f, tankX + tankW * 1.06f, tankY + tankH * 0.46f, fillPaint)
        }

        // 3D Back Glass Perspective Seams
        val backInsetX = tankW * 0.055f
        val backTopY = tankY + tankH * 0.040f
        strokePaint.color = withAlpha(pal.glassEdge, if (pal.isAmoled) 68 else 115)
        strokePaint.strokeWidth = 1.2f
        c.drawLine(tankX + backInsetX, backTopY, tankX + tankW - backInsetX, backTopY, strokePaint)
        c.drawLine(tankX, tankY, tankX + backInsetX, backTopY, strokePaint)
        c.drawLine(tankX + tankW, tankY, tankX + tankW - backInsetX, backTopY, strokePaint)
        strokePaint.color = withAlpha(pal.glassEdge, if (pal.isAmoled) 42 else 68)
        c.drawLine(tankX + backInsetX, backTopY, tankX + backInsetX, soilTopY, strokePaint)
        c.drawLine(tankX + tankW - backInsetX, backTopY, tankX + tankW - backInsetX, soilTopY, strokePaint)

        // 5. Layered Substrate Cross-Section (Drainage Pebbles -> Charcoal -> Rich Earth!)
        val botY = tankY + tankH
        val pebbleTopY = tankY + tankH * 0.915f
        val charTopY = tankY + tankH * 0.875f
        fillPaint.color = pal.soil
        c.drawRect(tankX, tankY + tankH * 0.78f, tankX + tankW, charTopY + 4f, fillPaint)
        fillPaint.color = pal.charcoal
        c.drawRect(tankX, charTopY, tankX + tankW, pebbleTopY + 4f, fillPaint)
        fillPaint.color = TimeOfDayPalette.lerpColor(pal.charcoal, pal.pebbleB, 0.35f)
        c.drawRect(tankX, pebbleTopY, tankX + tankW, botY, fillPaint)

        // Hand-inked rounded drainage river pebbles along the bottom glass cross-section!
        val pebbleCount = 13
        val inkW = (tankW * 0.0028f).coerceIn(1.0f, 2.2f)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        for (i in 0 until pebbleCount) {
            val px = tankX + tankW * (0.045f + i * (0.91f / (pebbleCount - 1)))
            val py = pebbleTopY + (botY - pebbleTopY) * (0.48f + ((i * 19) % 3 - 1) * 0.14f)
            val rx = tankW * (0.044f + (i % 3) * 0.009f)
            val ry = (botY - pebbleTopY) * (0.34f + ((i + 1) % 2) * 0.08f)
            fillPaint.color = if (i % 2 == 0) pal.pebbleA else pal.pebbleB
            c.drawOval(px - rx, py - ry, px + rx, py + ry, fillPaint)
            // Soft pebble top highlight
            fillPaint.color = 0x26FFFFFF
            c.drawOval(px - rx * 0.55f, py - ry * 0.68f, px + rx * 0.35f, py - ry * 0.12f, fillPaint)
            c.drawOval(px - rx, py - ry, px + rx, py + ry, strokePaint)
        }
        // Soil organic dots
        fillPaint.color = withAlpha(pal.ink, 72)
        for (k in 0 until 18) {
            val sx = tankX + tankW * (0.05f + ((k * 37) % 90) * 0.01f)
            val sy = tankY + tankH * (0.81f + ((k * 23) % 7) * 0.01f)
            c.drawCircle(sx, sy, (tankW * 0.0034f).coerceIn(1.2f, 2.6f), fillPaint)
        }

        // 6. Terraced Velvety Storybook Moss Hills (Back ridge + Front lush hills!)
        bakeMossHill(c, isBackRidge = true)
        bakeStorybookTwig(c)
        bakeMossHill(c, isBackRidge = false)

        // 7. Plump Storybook Mushrooms (with glowing Turquoise & Amber bioluminescence at Dusk/Night!)
        bakeMushroomCluster(c, tankX + tankW * 0.17f, tankY + tankH * (mossSurfaceYFrac(0.17f) + 0.02f), 1.0f, isLeft = true)
        bakeMushroomCluster(c, tankX + tankW * 0.78f, tankY + tankH * (mossSurfaceYFrac(0.78f) + 0.01f), 0.88f, isLeft = false)

        // 8. Glossy Heart-Shaped Trailing Peperomia / Vine Cluster (right corner!)
        bakeHeartVineCluster(c, tankX + tankW * 0.84f, tankY + tankH * (mossSurfaceYFrac(0.84f) + 0.01f))

        c.restore()
    }

    private fun bakeMossHill(c: Canvas, isBackRidge: Boolean) {
        val steps = 28
        shapePath.rewind()
        val yOffset = if (isBackRidge) -tankH * 0.032f else 0f
        val xPhase = if (isBackRidge) 0.14f else 0f
        val bottomY = tankY + tankH * 0.845f
        shapePath.moveTo(tankX, bottomY)
        for (i in 0..steps) {
            val f = i.toFloat() / steps.toFloat()
            val x = tankX + f * tankW
            val baseY = tankY + tankH * mossSurfaceYFrac((f + xPhase).coerceIn(0f, 1f)) + yOffset
            val tuft = sin(f * 38f + (if (isBackRidge) 1.5f else 0f)) * (tankH * 0.0055f)
            shapePath.lineTo(x, baseY + tuft)
        }
        shapePath.lineTo(tankX + tankW, bottomY)
        shapePath.close()

        fillPaint.color = if (isBackRidge) pal.mossDark else pal.mossMid
        c.drawPath(shapePath, fillPaint)

        // Sunlit lime-emerald top velvet rim along the front moss hill!
        if (!isBackRidge) {
            detailPath.rewind()
            for (i in 0..steps) {
                val f = i.toFloat() / steps.toFloat()
                val x = tankX + f * tankW
                val y = tankY + tankH * mossSurfaceYFrac(f) + sin(f * 38f) * (tankH * 0.0055f)
                if (i == 0) detailPath.moveTo(x, y) else detailPath.lineTo(x, y)
            }
            strokePaint.color = pal.mossBright
            strokePaint.strokeWidth = (tankH * 0.015f).coerceIn(4f, 11f)
            c.drawPath(detailPath, strokePaint)
        }

        // Crisp storybook ink contour!
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = (tankW * 0.0032f).coerceIn(1.2f, 2.4f)
        c.drawPath(shapePath, strokePaint)
    }

    private fun bakeStorybookTwig(c: Canvas) {
        val inkW = (tankW * 0.0032f).coerceIn(1.2f, 2.4f)
        // Main gnarled arch
        bakeTaperedBranch(c, isFork = false, rStart = tankW * 0.032f, rEnd = tankW * 0.007f, inkW = inkW)
        // Upper fork twig
        bakeTaperedBranch(c, isFork = true, rStart = tankW * 0.014f, rEnd = tankW * 0.0045f, inkW = inkW)

        // Cozy velvety moss tufts perched along the twig back
        for (mt in floatArrayOf(0.24f, 0.40f)) {
            val mx = evalTwigX(mt)
            val my = evalTwigY(mt) - tankH * 0.015f
            val mr = tankW * 0.024f
            fillPaint.color = pal.mossBright
            c.drawOval(mx - mr, my - mr * 0.55f, mx + mr, my + mr * 0.45f, fillPaint)
            strokePaint.color = pal.ink
            strokePaint.strokeWidth = inkW * 0.85f
            c.drawOval(mx - mr, my - mr * 0.55f, mx + mr, my + mr * 0.45f, strokePaint)
        }
    }

    private fun bakeTaperedBranch(c: Canvas, isFork: Boolean, rStart: Float, rEnd: Float, inkW: Float) {
        for (i in 0..woodSteps) {
            val t = i.toFloat() / woodSteps.toFloat()
            val px = if (isFork) evalTwigForkX(t) else evalTwigX(t)
            val py = if (isFork) evalTwigForkY(t) else evalTwigY(t)
            val ang = if (isFork) -0.78f else evalTwigAng(t)
            val r = rStart + (rEnd - rStart) * t
            val nx = -sin(ang); val ny = cos(ang)
            woodLX[i] = px + nx * r; woodLY[i] = py + ny * r
            woodRX[i] = px - nx * r; woodRY[i] = py - ny * r
        }
        shapePath.rewind()
        shapePath.moveTo(woodLX[0], woodLY[0])
        for (i in 1..woodSteps) shapePath.lineTo(woodLX[i], woodLY[i])
        for (i in woodSteps downTo 0) shapePath.lineTo(woodRX[i], woodRY[i])
        shapePath.close()

        fillPaint.color = pal.twigMid
        c.drawPath(shapePath, fillPaint)

        // Warm upper sunlit bark highlight + dark belly shading
        detailPath.rewind()
        detailPath.moveTo(woodRX[1], woodRY[1])
        for (i in 2 until woodSteps) detailPath.lineTo(woodRX[i], woodRY[i])
        strokePaint.color = pal.twigHi
        strokePaint.strokeWidth = (rStart * 0.28f).coerceIn(1.5f, 4.5f)
        c.drawPath(detailPath, strokePaint)

        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        c.drawPath(shapePath, strokePaint)
    }

    private fun bakeMushroomCluster(c: Canvas, cx: Float, baseY: Float, scale: Float, isLeft: Boolean) {
        val capCol = if (isLeft) pal.mushLeftCap else pal.mushRightCap
        val spotCol = if (isLeft) pal.mushLeftSpot else pal.mushRightSpot
        val glowCol = if (isLeft) pal.mushLeftGlow else pal.mushRightGlow

        // Night / Twilight Bioluminescent Mushroom Glow Halo (Concept C!)
        if ((glowCol ushr 24) > 0) {
            val gr = tankW * 0.15f * scale
            gradPaint.shader = RadialGradient(cx, baseY - tankH * 0.055f * scale, gr, glowCol, 0x00000000, Shader.TileMode.CLAMP)
            c.drawCircle(cx, baseY - tankH * 0.055f * scale, gr, gradPaint)
            gradPaint.shader = null
        }

        // Draw 3 plump storybook mushrooms (center hero + 2 tiny side caps)
        bakeSingleMushroom(c, cx - tankW * 0.055f * scale, baseY + tankH * 0.008f, tankW * 0.044f * scale, tankH * 0.050f * scale, -10f, capCol, spotCol)
        bakeSingleMushroom(c, cx + tankW * 0.058f * scale, baseY + tankH * 0.012f, tankW * 0.036f * scale, tankH * 0.042f * scale, 12f, capCol, spotCol)
        bakeSingleMushroom(c, cx, baseY, tankW * 0.072f * scale, tankH * 0.078f * scale, 2f, capCol, spotCol)
    }

    private fun bakeSingleMushroom(
        c: Canvas,
        cx: Float,
        baseY: Float,
        capW: Float,
        height: Float,
        tiltDeg: Float,
        capCol: Int,
        spotCol: Int
    ) {
        val inkW = (tankW * 0.0028f).coerceIn(1.1f, 2.2f)
        c.save()
        c.translate(cx, baseY)
        c.rotate(tiltDeg)

        // Plump cream stem
        val stemW = capW * 0.27f
        shapePath.rewind()
        shapePath.moveTo(-stemW * 1.15f, 0f)
        shapePath.quadTo(-stemW * 0.85f, -height * 0.45f, -stemW * 0.72f, -height * 0.72f)
        shapePath.lineTo(stemW * 0.72f, -height * 0.72f)
        shapePath.quadTo(stemW * 0.85f, -height * 0.45f, stemW * 1.15f, 0f)
        shapePath.close()
        fillPaint.color = pal.mushStem
        c.drawPath(shapePath, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        c.drawPath(shapePath, strokePaint)

        // Soft glowing/shaded gill underside
        val capY = -height * 0.68f
        fillPaint.color = if (pal.isNight) spotCol else TimeOfDayPalette.lerpColor(pal.mushStem, pal.ink, 0.18f)
        c.drawOval(-capW * 0.88f, capY - capW * 0.14f, capW * 0.88f, capY + capW * 0.16f, fillPaint)

        // Plump rounded storybook dome cap
        shapePath.rewind()
        shapePath.moveTo(-capW, capY)
        shapePath.cubicTo(-capW * 0.92f, capY - height * 0.62f, capW * 0.92f, capY - height * 0.62f, capW, capY)
        shapePath.quadTo(0f, capY + capW * 0.22f, -capW, capY)
        shapePath.close()
        fillPaint.color = capCol
        c.drawPath(shapePath, fillPaint)

        // Adorable storybook cap spots
        fillPaint.color = spotCol
        c.drawOval(-capW * 0.46f, capY - height * 0.28f, -capW * 0.18f, capY - height * 0.10f, fillPaint)
        c.drawOval(capW * 0.14f, capY - height * 0.34f, capW * 0.46f, capY - height * 0.16f, fillPaint)
        c.drawCircle(-capW * 0.04f, capY - height * 0.40f, capW * 0.09f, fillPaint)

        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        c.drawPath(shapePath, strokePaint)
        c.restore()
    }

    private fun bakeHeartVineCluster(c: Canvas, cx: Float, cy: Float) {
        val inkW = (tankW * 0.0026f).coerceIn(1.0f, 2.0f)
        val leafOffsets = arrayOf(
            floatArrayOf(-0.08f, -0.02f, -35f, 1.0f),
            floatArrayOf(-0.02f, -0.06f, -8f, 1.12f),
            floatArrayOf(0.05f, -0.03f, 26f, 0.96f),
            floatArrayOf(0.02f, 0.03f, 44f, 0.88f),
            floatArrayOf(-0.06f, 0.04f, -52f, 0.84f)
        )
        for (lf in leafOffsets) {
            val lx = cx + lf[0] * tankW
            val ly = cy + lf[1] * tankH
            val sz = tankW * 0.042f * lf[3]
            c.save()
            c.translate(lx, ly)
            c.rotate(lf[2])
            shapePath.rewind()
            shapePath.moveTo(0f, sz * 0.85f)
            shapePath.cubicTo(-sz * 1.15f, sz * 0.20f, -sz * 0.95f, -sz * 0.95f, 0f, -sz * 0.45f)
            shapePath.cubicTo(sz * 0.95f, -sz * 0.95f, sz * 1.15f, sz * 0.20f, 0f, sz * 0.85f)
            shapePath.close()
            fillPaint.color = pal.vineLeaf
            c.drawPath(shapePath, fillPaint)
            strokePaint.color = pal.vineHi
            strokePaint.strokeWidth = inkW * 0.8f
            c.drawLine(0f, sz * 0.65f, 0f, -sz * 0.30f, strokePaint)
            strokePaint.color = pal.ink
            strokePaint.strokeWidth = inkW
            c.drawPath(shapePath, strokePaint)
            c.restore()
        }
    }

    // =========================================================================
    // DYNAMIC SWAYING CURLED FIDDLEHEAD FERNS (ICONIC WHIMSICAL FLORA!)
    // =========================================================================

    private fun drawSwayingFiddleheadFerns(canvas: Canvas, isBatterySaver: Boolean) {
        val swayBase = sin(simTime * 1.05f) * 2.8f + fernBend * 6.5f
        // Left iconic trio of curled fiddlehead ferns
        drawFiddleheadFern(canvas, tankX + tankW * 0.26f, tankY + tankH * (mossSurfaceYFrac(0.26f) + 0.01f), tankH * 0.30f, -6f + swayBase, -1f)
        drawFiddleheadFern(canvas, tankX + tankW * 0.19f, tankY + tankH * (mossSurfaceYFrac(0.19f) + 0.01f), tankH * 0.21f, -22f + swayBase * 0.85f, -1f)
        if (!isBatterySaver) {
            drawFiddleheadFern(canvas, tankX + tankW * 0.33f, tankY + tankH * (mossSurfaceYFrac(0.33f) + 0.01f), tankH * 0.20f, 16f + swayBase * 0.9f, 1f)
        }
        // Right accent curled fiddlehead (extra lush in Concept C!)
        drawFiddleheadFern(canvas, tankX + tankW * 0.74f, tankY + tankH * (mossSurfaceYFrac(0.74f) + 0.01f), tankH * 0.24f, 10f + swayBase * 0.8f, 1f)
    }

    private fun drawFiddleheadFern(canvas: Canvas, baseX: Float, baseY: Float, len: Float, rotDeg: Float, curlDir: Float) {
        val inkW = (tankW * 0.0028f).coerceIn(1.1f, 2.2f)
        val stemW = (tankW * 0.010f).coerceIn(3.0f, 7.5f)
        canvas.save()
        canvas.translate(baseX, baseY)
        canvas.rotate(rotDeg)

        // Paired plump storybook leaflets rising along the stem
        for (i in 1..4) {
            val f = i / 5.4f
            val ly = -len * f
            val lx = curlDir * sin(f * PI.toFloat()) * (len * 0.05f)
            val lSize = (1f - f * 0.42f) * stemW * 1.85f
            fillPaint.color = if (i % 2 == 0) pal.fernBright else pal.fernDark
            strokePaint.color = pal.ink
            strokePaint.strokeWidth = inkW * 0.85f
            // Left leaflet
            canvas.drawOval(lx - lSize * 1.35f, ly - lSize * 0.45f, lx - stemW * 0.2f, ly + lSize * 0.45f, fillPaint)
            canvas.drawOval(lx - lSize * 1.35f, ly - lSize * 0.45f, lx - stemW * 0.2f, ly + lSize * 0.45f, strokePaint)
            // Right leaflet
            canvas.drawOval(lx + stemW * 0.2f, ly - lSize * 0.45f, lx + lSize * 1.35f, ly + lSize * 0.45f, fillPaint)
            canvas.drawOval(lx + stemW * 0.2f, ly - lSize * 0.45f, lx + lSize * 1.35f, ly + lSize * 0.45f, strokePaint)
        }

        // Main stem curving gracefully into the iconic storybook fiddlehead spiral!
        val spiralX = curlDir * len * 0.14f
        val spiralY = -len * 0.86f
        val sr = len * 0.135f
        shapePath.rewind()
        shapePath.moveTo(0f, 0f)
        shapePath.quadTo(-curlDir * len * 0.06f, -len * 0.48f, spiralX - curlDir * sr * 0.85f, spiralY)
        // Spiral coil (1.35 turns!)
        for (s in 0..14) {
            val a = s * 0.42f
            val r = sr * (1f - s / 17.5f)
            val px = spiralX + cos(a * curlDir + PI.toFloat()) * r
            val py = spiralY + sin(a * curlDir + PI.toFloat()) * r
            shapePath.lineTo(px, py)
        }
        // Dark ink outer stroke + lush bright emerald inner stroke!
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = stemW + inkW * 1.8f
        canvas.drawPath(shapePath, strokePaint)
        strokePaint.color = pal.fernBright
        strokePaint.strokeWidth = stemW
        canvas.drawPath(shapePath, strokePaint)

        // Sparkling hanging dewdrop right beneath the spiral tip!
        val dewX = spiralX + curlDir * sr * 0.35f
        val dewY = spiralY + sr * 1.15f
        val dr = (stemW * 0.48f).coerceIn(1.8f, 4.2f)
        fillPaint.color = 0xAAEEF9FF.toInt()
        canvas.drawCircle(dewX, dewY, dr, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW * 0.65f
        canvas.drawCircle(dewX, dewY, dr, strokePaint)

        canvas.restore()
    }

    // =========================================================================
    // SHARED WHIMSICAL BIG-EYED EXPRESSION HELPER (THE SIGNATURE CHARM!)
    // =========================================================================

    private fun drawBigWhimsicalEye(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        lookX: Float,
        lookY: Float,
        isBlinking: Boolean,
        inkW: Float,
        irisCol: Int = 0xFFFFFFFF.toInt()
    ) {
        if (isBlinking) {
            strokePaint.color = pal.ink
            strokePaint.strokeWidth = inkW * 1.15f
            canvas.drawArc(cx - r * 0.85f, cy - r * 0.45f, cx + r * 0.85f, cy + r * 0.55f, 15f, 150f, false, strokePaint)
            return
        }
        // Oversized round sclera
        fillPaint.color = irisCol
        canvas.drawCircle(cx, cy, r, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawCircle(cx, cy, r, strokePaint)

        // Big expressive glossy dark pupil
        val pr = r * 0.62f
        val px = cx + lookX.coerceIn(-1f, 1f) * (r * 0.24f)
        val py = cy + lookY.coerceIn(-1f, 1f) * (r * 0.24f)
        fillPaint.color = 0xFF14181C.toInt()
        canvas.drawCircle(px, py, pr, fillPaint)

        // Two sparkling white storybook catchlights!
        fillPaint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(px - pr * 0.32f, py - pr * 0.34f, pr * 0.34f, fillPaint)
        canvas.drawCircle(px + pr * 0.28f, py + pr * 0.26f, pr * 0.16f, fillPaint)
    }

    // =========================================================================
    // WHIMSICAL BIG-EYED CREATURES (LADYBUG, BEE, LUNA MOTH, MANTIS/DAMSELFLY,
    // JEWEL BEETLE, PILLBUG, CURLY SNAIL, FIREFLIES & RARE TREE FROG!)
    // =========================================================================

    private fun drawLadybug(canvas: Canvas) {
        val cx = tankX + ladybug.xFrac * tankW
        val cy = tankY + ladybug.yFrac * tankH
        val r = (tankW * 0.044f).coerceIn(13f, 34f)
        val inkW = (r * 0.095f).coerceIn(1.1f, 2.4f)
        val blink = ladybug.blinkDur > 0f

        canvas.save()
        canvas.translate(cx, cy)
        if (ladybug.facing < 0f) canvas.scale(-1f, 1f)

        // Soft moss contact shadow when grounded
        if (!ladybug.isFlying) {
            fillPaint.color = 0x34000000
            canvas.drawOval(-r * 1.05f, r * 0.45f, r * 1.10f, r * 0.85f, fillPaint)
        }

        // Dainty spindly animated ink legs
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW * 0.95f
        for (i in 0 until 3) {
            val legX = -r * 0.45f + i * r * 0.44f
            val step = if (ladybug.isFlying) 0.15f else sin(ladybug.walkPhase + i * 2.1f) * 0.25f
            canvas.drawLine(legX, r * 0.32f, legX + step * r, r * 0.72f, strokePaint)
        }

        // Translucent fluttering cartoon wings when hopping!
        if (ladybug.wingOpen > 0.05f) {
            val fl = sin(simTime * 42f) * 14f * ladybug.wingOpen
            fillPaint.color = 0x99EEF8FF.toInt()
            canvas.save()
            canvas.translate(-r * 0.1f, -r * 0.35f)
            canvas.rotate(-28f - fl)
            canvas.drawOval(-r * 0.75f, -r * 0.32f, r * 0.15f, r * 0.22f, fillPaint)
            canvas.drawOval(-r * 0.75f, -r * 0.32f, r * 0.15f, r * 0.22f, strokePaint)
            canvas.restore()
        }

        // Plump domed red ladybug shell
        shapePath.rewind()
        shapePath.moveTo(-r * 1.05f, r * 0.35f)
        shapePath.cubicTo(-r * 1.05f, -r * 0.95f, r * 0.82f, -r * 0.95f, r * 0.88f, r * 0.35f)
        shapePath.close()
        fillPaint.color = 0xFFE34638.toInt()
        canvas.drawPath(shapePath, fillPaint)
        // Glossy top sheen + cute black spots
        fillPaint.color = 0x38FFFFFF
        canvas.drawOval(-r * 0.60f, -r * 0.56f, r * 0.20f, -r * 0.22f, fillPaint)
        fillPaint.color = 0xFF22262B.toInt()
        canvas.drawCircle(-r * 0.54f, -r * 0.08f, r * 0.18f, fillPaint)
        canvas.drawCircle(-r * 0.08f, -r * 0.34f, r * 0.20f, fillPaint)
        canvas.drawCircle(r * 0.26f, -r * 0.02f, r * 0.15f, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawPath(shapePath, strokePaint)

        // Cute rounded charcoal head + curled antennae
        val hx = r * 0.80f; val hy = r * 0.06f
        fillPaint.color = 0xFF2B3138.toInt()
        canvas.drawCircle(hx, hy, r * 0.44f, fillPaint)
        canvas.drawCircle(hx, hy, r * 0.44f, strokePaint)
        // Curled antennae
        val antWag = sin(simTime * 3.8f) * r * 0.08f
        detailPath.rewind()
        detailPath.moveTo(hx + r * 0.12f, hy - r * 0.36f)
        detailPath.quadTo(hx + r * 0.38f, hy - r * 0.82f + antWag, hx + r * 0.56f, hy - r * 0.68f + antWag)
        canvas.drawPath(detailPath, strokePaint)
        canvas.drawCircle(hx + r * 0.56f, hy - r * 0.68f + antWag, inkW * 1.1f, fillPaint)

        // Oversized expressive whimsical eyes!
        val lookX = if (tapFocusTimer > 0f) ((lastTapXFrac - ladybug.xFrac) * 4f * ladybug.facing) else 0.35f
        val lookY = if (tapFocusTimer > 0f) ((lastTapYFrac - ladybug.yFrac) * 4f) else -0.15f
        drawBigWhimsicalEye(canvas, hx + r * 0.02f, hy - r * 0.10f, r * 0.30f, lookX, lookY, blink, inkW)
        drawBigWhimsicalEye(canvas, hx + r * 0.38f, hy - r * 0.06f, r * 0.27f, lookX, lookY, blink, inkW)

        canvas.restore()
    }

    private fun drawFuzzyBumblebee(canvas: Canvas) {
        val bobY = sin(pollinator.hoverPhase) * tankH * 0.010f
        val cx = tankX + pollinator.xFrac * tankW
        val cy = tankY + pollinator.yFrac * tankH + bobY
        val r = (tankW * 0.036f).coerceIn(11f, 28f)
        val inkW = (r * 0.10f).coerceIn(1.0f, 2.2f)
        val wingAng = sin(pollinator.wingPhase) * 26f
        val blink = pollinator.blinkDur > 0f

        canvas.save()
        canvas.translate(cx, cy)
        if (pollinator.facing < 0f) canvas.scale(-1f, 1f)

        // Translucent fluttering bee wings (back & front)
        fillPaint.color = 0xB8EEF9FF.toInt()
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW * 0.85f
        canvas.save()
        canvas.translate(-r * 0.10f, -r * 0.55f)
        canvas.rotate(-25f + wingAng)
        canvas.drawOval(-r * 0.52f, -r * 0.92f, r * 0.38f, r * 0.10f, fillPaint)
        canvas.drawOval(-r * 0.52f, -r * 0.92f, r * 0.38f, r * 0.10f, strokePaint)
        canvas.restore()

        // Cute tiny dangling feet
        for (i in 0 until 3) {
            val lx = -r * 0.35f + i * r * 0.32f
            canvas.drawLine(lx, r * 0.64f, lx - r * 0.12f, r * 0.95f, strokePaint)
        }

        // Plump golden fuzzy round body
        fillPaint.color = 0xFFF7C844.toInt()
        canvas.drawOval(-r * 1.08f, -r * 0.80f, r * 0.96f, r * 0.80f, fillPaint)

        // Bold charcoal bumblebee stripes (clipped cleanly to body oval!)
        canvas.save()
        shapePath.rewind()
        shapePath.addOval(-r * 1.08f, -r * 0.80f, r * 0.96f, r * 0.80f, Path.Direction.CW)
        canvas.clipPath(shapePath)
        fillPaint.color = 0xFF292B30.toInt()
        canvas.drawRect(-r * 0.72f, -r * 0.9f, -r * 0.36f, r * 0.9f, fillPaint)
        canvas.drawRect(-r * 0.08f, -r * 0.9f, r * 0.24f, r * 0.9f, fillPaint)
        canvas.restore()

        // Body ink outline + cute tiny stinger nub
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawOval(-r * 1.08f, -r * 0.80f, r * 0.96f, r * 0.80f, strokePaint)

        // Front fluttering wing
        fillPaint.color = 0xCCFFFFFF.toInt()
        canvas.save()
        canvas.translate(-r * 0.22f, -r * 0.52f)
        canvas.rotate(-48f - wingAng * 0.85f)
        canvas.drawOval(-r * 0.45f, -r * 0.82f, r * 0.35f, r * 0.08f, fillPaint)
        canvas.drawOval(-r * 0.45f, -r * 0.82f, r * 0.35f, r * 0.08f, strokePaint)
        canvas.restore()

        // Curled cute antennae
        detailPath.rewind()
        detailPath.moveTo(r * 0.58f, -r * 0.56f)
        detailPath.quadTo(r * 0.86f, -r * 1.08f, r * 1.05f, -r * 0.88f)
        canvas.drawPath(detailPath, strokePaint)

        // Oversized expressive eyes + rosy cheek!
        drawBigWhimsicalEye(canvas, r * 0.34f, -r * 0.10f, r * 0.35f, 0.25f, 0.05f, blink, inkW)
        drawBigWhimsicalEye(canvas, r * 0.78f, -r * 0.08f, r * 0.31f, 0.25f, 0.05f, blink, inkW)
        fillPaint.color = 0x80F27878.toInt()
        canvas.drawCircle(r * 0.56f, r * 0.34f, r * 0.13f, fillPaint)

        canvas.restore()
    }

    private fun drawFuzzyLunaMoth(canvas: Canvas) {
        val bobY = if (pollinator.isPerched) 0f else sin(pollinator.hoverPhase) * tankH * 0.012f
        val cx = tankX + pollinator.xFrac * tankW
        val cy = tankY + pollinator.yFrac * tankH + bobY
        val r = (tankW * 0.048f).coerceIn(14f, 36f)
        val inkW = (r * 0.075f).coerceIn(1.0f, 2.2f)
        val flap = if (pollinator.isPerched) (0.88f + sin(simTime * 1.8f) * 0.08f) else (0.55f + sin(pollinator.wingPhase) * 0.45f)
        val blink = pollinator.blinkDur > 0f

        canvas.save()
        canvas.translate(cx, cy)
        if (pollinator.facing < 0f) canvas.scale(-1f, 1f)

        // Soft bioluminescent pastel mint halo behind the Luna Moth!
        fillPaint.color = 0x26A8F8D8
        canvas.drawCircle(-r * 0.2f, -r * 0.2f, r * 1.65f, fillPaint)

        // Graceful trailing swallowtail pastel-mint wings
        canvas.save()
        canvas.scale(1f, flap)
        shapePath.rewind()
        shapePath.moveTo(0f, -r * 0.15f)
        shapePath.cubicTo(-r * 0.65f, -r * 1.45f, -r * 1.65f, -r * 1.25f, -r * 1.45f, -r * 0.25f)
        shapePath.cubicTo(-r * 1.35f, r * 0.30f, -r * 1.75f, r * 0.82f, -r * 2.05f, r * 0.96f)
        shapePath.cubicTo(-r * 1.35f, r * 0.95f, -r * 0.65f, r * 0.48f, 0f, r * 0.22f)
        shapePath.close()
        fillPaint.color = 0xFFC5F4CE.toInt()
        canvas.drawPath(shapePath, fillPaint)
        // Wing eyespot + soft golden rim
        fillPaint.color = 0xFF8BD8A8.toInt()
        canvas.drawCircle(-r * 0.88f, -r * 0.56f, r * 0.18f, fillPaint)
        fillPaint.color = 0xFFFFF4C2.toInt()
        canvas.drawCircle(-r * 0.88f, -r * 0.56f, r * 0.08f, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawPath(shapePath, strokePaint)
        canvas.restore()

        // Plump creamy-white fuzzy moth body
        fillPaint.color = 0xFFF7F2DE.toInt()
        canvas.drawOval(-r * 0.62f, -r * 0.42f, r * 0.62f, r * 0.46f, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawOval(-r * 0.62f, -r * 0.42f, r * 0.62f, r * 0.46f, strokePaint)

        // Feathered golden antennae!
        strokePaint.color = 0xFFD9A652.toInt()
        strokePaint.strokeWidth = inkW * 1.5f
        canvas.drawLine(r * 0.24f, -r * 0.36f, r * 0.52f, -r * 0.92f, strokePaint)
        canvas.drawLine(r * 0.48f, -r * 0.32f, r * 0.86f, -r * 0.80f, strokePaint)

        // Huge glossy twilight moth eyes!
        drawBigWhimsicalEye(canvas, r * 0.14f, -r * 0.06f, r * 0.28f, 0.18f, 0.08f, blink, inkW, 0xFFEDE8F5.toInt())
        drawBigWhimsicalEye(canvas, r * 0.50f, -r * 0.04f, r * 0.26f, 0.18f, 0.08f, blink, inkW, 0xFFEDE8F5.toInt())

        canvas.restore()
    }

    private fun drawTwigHero(canvas: Canvas) {
        val px = evalTwigX(twigHero.twigT)
        val py = evalTwigY(twigHero.twigT) - tankW * 0.022f
        if (activeTwigHero == TwigHeroKind.DAMSELFLY) {
            drawGoofyDamselfly(canvas, px, py)
        } else {
            drawWhimsicalMantis(canvas, px, py)
        }
    }

    private fun drawWhimsicalMantis(canvas: Canvas, cx: Float, cy: Float) {
        val r = (tankW * 0.045f).coerceIn(13f, 34f)
        val inkW = (r * 0.085f).coerceIn(1.1f, 2.2f)
        val sway = sin(twigHero.swayPhase) * 3.5f
        val blink = twigHero.blinkDur > 0f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(sway)

        // Spindly walking legs gripping the twig
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW * 1.15f
        canvas.drawLine(-r * 0.25f, -r * 0.15f, -r * 0.55f, r * 0.35f, strokePaint)
        canvas.drawLine(r * 0.10f, -r * 0.15f, r * 0.35f, r * 0.36f, strokePaint)
        canvas.drawLine(-r * 0.65f, -r * 0.05f, -r * 0.92f, r * 0.38f, strokePaint)

        // Leafy green abdomen + upright thorax
        fillPaint.color = 0xFF7EC85A.toInt()
        canvas.save()
        canvas.rotate(-14f)
        canvas.drawOval(-r * 1.15f, -r * 0.36f, r * 0.10f, r * 0.16f, fillPaint)
        canvas.drawOval(-r * 1.15f, -r * 0.36f, r * 0.10f, r * 0.16f, strokePaint)
        canvas.restore()

        // Slender upright neck/thorax
        shapePath.rewind()
        shapePath.moveTo(0f, -r * 0.08f)
        shapePath.quadTo(r * 0.18f, -r * 0.58f, r * 0.28f, -r * 0.96f)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = r * 0.28f + inkW * 1.8f
        canvas.drawPath(shapePath, strokePaint)
        strokePaint.color = 0xFF8CD664.toInt()
        strokePaint.strokeWidth = r * 0.26f
        canvas.drawPath(shapePath, strokePaint)

        // Cute folded praying forearms!
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW * 1.3f
        detailPath.rewind()
        detailPath.moveTo(r * 0.22f, -r * 0.68f)
        detailPath.lineTo(r * 0.68f, -r * 0.52f)
        detailPath.lineTo(r * 0.52f, -r * 0.20f)
        canvas.drawPath(detailPath, strokePaint)

        // Expressive triangular head + huge curious googly eyes tracking bees/taps!
        val hx = r * 0.30f; val hy = -r * 1.04f
        canvas.save()
        canvas.translate(hx, hy)
        canvas.rotate(twigHero.headLookX * 14f)
        // Thin curved antennae
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW * 0.85f
        canvas.drawLine(-r * 0.10f, -r * 0.24f, -r * 0.34f, -r * 0.78f, strokePaint)
        canvas.drawLine(r * 0.10f, -r * 0.24f, r * 0.36f, -r * 0.76f, strokePaint)

        // Heart/triangle head
        shapePath.rewind()
        shapePath.moveTo(-r * 0.42f, -r * 0.22f)
        shapePath.lineTo(r * 0.42f, -r * 0.22f)
        shapePath.quadTo(0f, r * 0.42f, -r * 0.42f, -r * 0.22f)
        shapePath.close()
        fillPaint.color = 0xFF96E06C.toInt()
        canvas.drawPath(shapePath, fillPaint)
        strokePaint.strokeWidth = inkW
        canvas.drawPath(shapePath, strokePaint)

        // Giant expressive eyes!
        drawBigWhimsicalEye(canvas, -r * 0.32f, -r * 0.22f, r * 0.28f, twigHero.headLookX, twigHero.headLookY, blink, inkW)
        drawBigWhimsicalEye(canvas, r * 0.32f, -r * 0.22f, r * 0.28f, twigHero.headLookX, twigHero.headLookY, blink, inkW)
        canvas.restore()

        canvas.restore()
    }

    private fun drawGoofyDamselfly(canvas: Canvas, cx: Float, cy: Float) {
        val r = (tankW * 0.046f).coerceIn(13f, 35f)
        val inkW = (r * 0.082f).coerceIn(1.0f, 2.2f)
        val blink = twigHero.blinkDur > 0f
        val flick = sin(twigHero.wingFlick * PI.toFloat()) * 18f

        canvas.save()
        canvas.translate(cx, cy - r * 0.28f)

        // Spindly little feet gripping the twig
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawLine(-r * 0.18f, r * 0.10f, -r * 0.32f, r * 0.56f, strokePaint)
        canvas.drawLine(r * 0.02f, r * 0.12f, -r * 0.04f, r * 0.56f, strokePaint)
        canvas.drawLine(r * 0.20f, r * 0.10f, r * 0.28f, r * 0.54f, strokePaint)

        // Four shimmering translucent wings swept gracefully back!
        fillPaint.color = 0xA8E4F4FF.toInt()
        for (wIdx in 0 until 2) {
            canvas.save()
            canvas.translate(-r * 0.05f, -r * 0.18f)
            canvas.rotate(-26f - wIdx * 12f - flick)
            canvas.drawOval(-r * 0.05f, -r * 0.34f, r * 1.65f, r * 0.14f, fillPaint)
            canvas.drawOval(-r * 0.05f, -r * 0.34f, r * 1.65f, r * 0.14f, strokePaint)
            canvas.restore()
        }

        // Slender segmented sky-blue tail
        detailPath.rewind()
        detailPath.moveTo(0f, 0f)
        detailPath.quadTo(r * 0.85f, -r * 0.12f, r * 1.55f, -r * 0.36f)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = r * 0.22f + inkW * 1.7f
        canvas.drawPath(detailPath, strokePaint)
        strokePaint.color = 0xFF72BCD4.toInt()
        strokePaint.strokeWidth = r * 0.20f
        canvas.drawPath(detailPath, strokePaint)

        // Plump sky-blue thorax
        fillPaint.color = 0xFF7AC4DC.toInt()
        canvas.drawOval(-r * 0.42f, -r * 0.28f, r * 0.32f, r * 0.22f, fillPaint)
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawOval(-r * 0.42f, -r * 0.28f, r * 0.32f, r * 0.22f, strokePaint)

        // Comically adorable oversized goofy damselfly eyes (Concept B!)
        drawBigWhimsicalEye(canvas, -r * 0.56f, -r * 0.18f, r * 0.30f, twigHero.headLookX, twigHero.headLookY, blink, inkW)
        drawBigWhimsicalEye(canvas, -r * 0.24f, -r * 0.22f, r * 0.32f, twigHero.headLookX, twigHero.headLookY, blink, inkW)

        canvas.restore()
    }

    private fun drawJewelBeetle(canvas: Canvas) {
        val cx = tankX + beetle.xFrac * tankW
        val cy = tankY + tankH * (mossSurfaceYFrac(beetle.xFrac) - 0.015f)
        val r = (tankW * 0.032f).coerceIn(10f, 25f)
        val inkW = (r * 0.10f).coerceIn(1.0f, 2.0f)
        val blink = beetle.blinkDur > 0f

        canvas.save()
        canvas.translate(cx, cy)
        if (beetle.facing < 0f) canvas.scale(-1f, 1f)

        // Soft shadow
        fillPaint.color = 0x30000000
        canvas.drawOval(-r * 1.0f, r * 0.38f, r * 1.0f, r * 0.72f, fillPaint)

        // Spindly quick trotting legs
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        for (i in 0 until 3) {
            val lx = -r * 0.45f + i * r * 0.42f
            val st = sin(beetle.walkPhase + i * 2.0f) * r * 0.22f
            canvas.drawLine(lx, r * 0.25f, lx + st, r * 0.65f, strokePaint)
        }

        // Iridescent teal-emerald rounded carapace
        fillPaint.color = 0xFF2FA88E.toInt()
        canvas.drawOval(-r * 1.05f, -r * 0.58f, r * 0.68f, r * 0.44f, fillPaint)
        fillPaint.color = 0x60A6FFE8
        canvas.drawOval(-r * 0.72f, -r * 0.44f, r * 0.28f, -r * 0.14f, fillPaint)
        canvas.drawOval(-r * 1.05f, -r * 0.58f, r * 0.68f, r * 0.44f, strokePaint)

        // Head + big curious eyes + tiny antennae
        val hx = r * 0.72f; val hy = -r * 0.02f
        fillPaint.color = 0xFF1F6E60.toInt()
        canvas.drawCircle(hx, hy, r * 0.40f, fillPaint)
        canvas.drawCircle(hx, hy, r * 0.40f, strokePaint)
        canvas.drawLine(hx + r * 0.15f, hy - r * 0.35f, hx + r * 0.48f, hy - r * 0.68f, strokePaint)
        drawBigWhimsicalEye(canvas, hx + r * 0.14f, hy - r * 0.08f, r * 0.30f, 0.25f, -0.05f, blink, inkW)

        canvas.restore()
    }

    private fun drawPillbug(canvas: Canvas) {
        val cx = tankX + pillbug.xFrac * tankW
        val cy = tankY + tankH * (mossSurfaceYFrac(pillbug.xFrac) - 0.012f)
        val r = (tankW * 0.032f).coerceIn(10f, 24f)
        val inkW = (r * 0.10f).coerceIn(1.0f, 2.0f)
        val curl = pillbug.curlAmt.coerceIn(0f, 1f)
        val blink = pillbug.blinkDur > 0f

        canvas.save()
        canvas.translate(cx, cy)
        if (pillbug.facing < 0f) canvas.scale(-1f, 1f)

        fillPaint.color = 0x30000000
        canvas.drawOval(-r * 0.95f, r * 0.30f, r * 0.95f, r * 0.64f, fillPaint)

        if (curl > 0.55f) {
            // Adorable curled-up roly-poly armored ball!
            val br = r * 0.72f
            fillPaint.color = 0xFF837C96.toInt()
            canvas.drawCircle(0f, r * 0.05f, br, fillPaint)
            strokePaint.color = pal.ink
            strokePaint.strokeWidth = inkW
            canvas.drawCircle(0f, r * 0.05f, br, strokePaint)
            // Segmented spiral lines on the ball
            canvas.drawArc(-br * 0.72f, -br * 0.65f, br * 0.72f, br * 0.75f, -40f, 210f, false, strokePaint)
            canvas.drawLine(-br * 0.55f, r * 0.05f, br * 0.55f, r * 0.05f, strokePaint)
        } else {
            // Cute segmented dome walking happily!
            strokePaint.color = pal.ink
            strokePaint.strokeWidth = inkW * 0.9f
            for (i in 0 until 4) {
                val lx = -r * 0.62f + i * r * 0.40f
                val st = sin(pillbug.walkPhase + i * 1.6f) * r * 0.16f
                canvas.drawLine(lx, r * 0.22f, lx + st, r * 0.52f, strokePaint)
            }
            shapePath.rewind()
            shapePath.moveTo(-r * 1.02f, r * 0.30f)
            shapePath.cubicTo(-r * 0.98f, -r * 0.74f, r * 0.98f, -r * 0.74f, r * 1.02f, r * 0.30f)
            shapePath.close()
            fillPaint.color = 0xFF8C85A0.toInt()
            canvas.drawPath(shapePath, fillPaint)
            // Segment plates
            strokePaint.strokeWidth = inkW * 0.85f
            canvas.drawLine(-r * 0.42f, -r * 0.42f, -r * 0.42f, r * 0.28f, strokePaint)
            canvas.drawLine(0f, -r * 0.48f, 0f, r * 0.28f, strokePaint)
            canvas.drawLine(r * 0.38f, -r * 0.40f, r * 0.38f, r * 0.28f, strokePaint)
            strokePaint.strokeWidth = inkW
            canvas.drawPath(shapePath, strokePaint)

            // Cute big shy eye + short feeler!
            drawBigWhimsicalEye(canvas, r * 0.66f, -r * 0.04f, r * 0.26f, 0.20f, 0.05f, blink, inkW)
        }
        canvas.restore()
    }

    private fun drawCurlySnail(canvas: Canvas) {
        val cx = tankX + snail.xFrac * tankW
        val cy = tankY + snail.yFrac * tankH
        val r = (tankW * 0.036f).coerceIn(11f, 28f)
        val inkW = (r * 0.095f).coerceIn(1.0f, 2.2f)
        val retracted = snail.retractTimer > 0f
        val blink = snail.blinkDur > 0f

        canvas.save()
        canvas.translate(cx, cy)
        // Climbing vertically along the right glass wall (Concept B!)
        canvas.rotate(if (snail.dir < 0f) -90f else 90f)

        // Cream soft snail body
        fillPaint.color = 0xFFF2D6A8.toInt()
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawOval(-r * 1.05f, r * 0.04f, r * 0.92f, r * 0.56f, fillPaint)
        canvas.drawOval(-r * 1.05f, r * 0.04f, r * 0.92f, r * 0.56f, strokePaint)

        // Cinnamon spiral shell
        fillPaint.color = 0xFFD99A5C.toInt()
        canvas.drawCircle(-r * 0.16f, -r * 0.18f, r * 0.66f, fillPaint)
        canvas.drawCircle(-r * 0.16f, -r * 0.18f, r * 0.66f, strokePaint)
        // Spiral swirl line
        detailPath.rewind()
        for (s in 0..14) {
            val a = s * 0.55f
            val sr = r * 0.44f * (1f - s / 16f)
            val sx = -r * 0.16f + cos(a) * sr
            val sy = -r * 0.18f + sin(a) * sr
            if (s == 0) detailPath.moveTo(sx, sy) else detailPath.lineTo(sx, sy)
        }
        canvas.drawPath(detailPath, strokePaint)

        // Cute big-eyed eyestalks (retract shyly if tapped!)
        if (!retracted) {
            val bob = sin(snail.phase) * r * 0.06f
            canvas.drawLine(r * 0.60f, r * 0.10f, r * 0.78f, -r * 0.42f + bob, strokePaint)
            canvas.drawLine(r * 0.78f, r * 0.14f, r * 1.04f, -r * 0.34f - bob, strokePaint)
            drawBigWhimsicalEye(canvas, r * 0.78f, -r * 0.46f + bob, r * 0.22f, 0.15f, -0.10f, blink, inkW)
            drawBigWhimsicalEye(canvas, r * 1.04f, -r * 0.38f - bob, r * 0.20f, 0.15f, -0.10f, blink, inkW)
        }
        canvas.restore()
    }

    private fun drawFireflies(canvas: Canvas, count: Int) {
        val lim = count.coerceAtMost(fireflies.size)
        for (i in 0 until lim) {
            val ff = fireflies[i]
            val cx = tankX + ff.xFrac * tankW
            val cy = tankY + ff.yFrac * tankH
            val r = (tankW * 0.022f).coerceIn(7f, 17f)
            val inkW = (r * 0.11f).coerceIn(0.9f, 1.8f)
            val pulse = 0.55f + 0.45f * sin(ff.glowPhase)

            canvas.save()
            canvas.translate(cx, cy)
            if (ff.facing < 0f) canvas.scale(-1f, 1f)

            // Soft golden bioluminescent firefly lantern halo
            val glowAlpha = (pulse * 88f).toInt().coerceIn(24, 96)
            fillPaint.color = (0x00FFDF64) or (glowAlpha shl 24)
            canvas.drawCircle(-r * 0.3f, r * 0.1f, r * (2.1f + pulse * 0.6f), fillPaint)

            // Tiny fluttering wings
            val wa = sin(ff.wingPhase) * 22f
            fillPaint.color = 0xAAFFFBE0.toInt()
            strokePaint.color = pal.ink
            strokePaint.strokeWidth = inkW * 0.8f
            canvas.save()
            canvas.translate(0f, -r * 0.45f)
            canvas.rotate(-22f + wa)
            canvas.drawOval(-r * 0.45f, -r * 0.85f, r * 0.35f, r * 0.10f, fillPaint)
            canvas.restore()

            // Plump glowing tail + dark head + big shiny eyes (Concept C!)
            fillPaint.color = 0xFFFFE76B.toInt()
            canvas.drawOval(-r * 0.95f, -r * 0.52f, r * 0.45f, r * 0.56f, fillPaint)
            canvas.drawOval(-r * 0.95f, -r * 0.52f, r * 0.45f, r * 0.56f, strokePaint)
            fillPaint.color = 0xFF282B32.toInt()
            canvas.drawCircle(r * 0.54f, -r * 0.04f, r * 0.44f, fillPaint)
            drawBigWhimsicalEye(canvas, r * 0.58f, -r * 0.08f, r * 0.30f, 0.25f, 0f, false, inkW)

            canvas.restore()
        }
    }

    private fun drawBigEyedTreeFrog(canvas: Canvas) {
        val perchX = evalTwigX(0.76f)
        val perchY = evalTwigY(0.76f) - tankW * 0.025f
        val offX = tankX + tankW * 0.96f
        val offY = tankY + tankH * 0.68f

        val (cx, cy) = when (frogState) {
            FrogState.HOP_IN -> {
                val u = frogProgress.coerceIn(0f, 1f)
                val x = offX + (perchX - offX) * u
                val y = offY + (perchY - offY) * u - sin(u * PI.toFloat()) * tankH * 0.14f
                Pair(x, y)
            }
            FrogState.HOP_OUT -> {
                val u = frogProgress.coerceIn(0f, 1f)
                val x = perchX + (offX - perchX) * u
                val y = perchY + (offY - perchY) * u - sin(u * PI.toFloat()) * tankH * 0.14f
                Pair(x, y)
            }
            else -> Pair(perchX, perchY)
        }

        val r = (tankW * 0.052f).coerceIn(15f, 40f)
        val inkW = (r * 0.08f).coerceIn(1.1f, 2.3f)
        val blink = frogBlinkDur > 0f
        val throat = 1f + sin(frogThroatPhase) * 0.10f

        canvas.save()
        canvas.translate(cx, cy)

        // Cute plump emerald tree frog body
        fillPaint.color = 0xFF64C458.toInt()
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW
        canvas.drawOval(-r * 0.95f, -r * 0.52f, r * 0.85f, r * 0.56f, fillPaint)
        // Soft creamy pulsing throat pouch
        fillPaint.color = 0xFFDCF2B6.toInt()
        canvas.drawOval(-r * 0.72f, -r * 0.04f, r * 0.12f, r * 0.52f * throat, fillPaint)
        canvas.drawOval(-r * 0.95f, -r * 0.52f, r * 0.85f, r * 0.56f, strokePaint)

        // Cute sticky orange-gold toe pads gripping the twig!
        fillPaint.color = 0xFFF29C44.toInt()
        canvas.drawCircle(-r * 0.45f, r * 0.54f, r * 0.14f, fillPaint)
        canvas.drawCircle(r * 0.36f, r * 0.54f, r * 0.14f, fillPaint)

        // Playful pink tongue flick when tapped or spotting a speck!
        if (frogTongueTimer > 0f) {
            val tLen = sin((frogTongueTimer / 0.28f).coerceIn(0f, 1f) * PI.toFloat()) * r * 1.45f
            strokePaint.color = 0xFFEF7A8A.toInt()
            strokePaint.strokeWidth = (r * 0.16f).coerceIn(2.5f, 5.5f)
            canvas.drawLine(-r * 0.65f, r * 0.05f, -r * 0.65f - tLen, -r * 0.15f, strokePaint)
        }

        // Giant expressive golden-amber frog eyes!
        val lookX = if (tapFocusTimer > 0f) ((lastTapXFrac - 0.76f) * 2.5f) else -0.25f
        val lookY = if (tapFocusTimer > 0f) ((lastTapYFrac - 0.46f) * 2.5f) else -0.10f
        drawBigWhimsicalEye(canvas, -r * 0.54f, -r * 0.48f, r * 0.34f, lookX, lookY, blink, inkW, 0xFFFFD864.toInt())
        drawBigWhimsicalEye(canvas, -r * 0.04f, -r * 0.48f, r * 0.32f, lookX, lookY, blink, inkW, 0xFFFFD864.toInt())

        // Cute little smile
        strokePaint.color = pal.ink
        strokePaint.strokeWidth = inkW * 0.9f
        canvas.drawArc(-r * 0.72f, -r * 0.16f, -r * 0.14f, r * 0.22f, 20f, 130f, false, strokePaint)

        canvas.restore()
    }

    private fun drawPollenMotes(canvas: Canvas) {
        fillPaint.color = pal.moteColor
        for (m in motes) {
            canvas.drawCircle(tankX + m.nx * tankW, tankY + m.ny * tankH, m.r, fillPaint)
        }
    }

    private fun drawMistDroplets(canvas: Canvas) {
        for (d in droplets) {
            if (!d.active) continue
            val fade = ((d.maxLife - d.life) / 2.2f).coerceIn(0f, 1f)
            val dx = tankX + d.xFrac * tankW
            val dy = tankY + d.yFrac * tankH
            fillPaint.color = (0x00DDF4FF) or ((fade * 135f).toInt().coerceIn(0, 150) shl 24)
            canvas.drawCircle(dx, dy, d.r, fillPaint)
            fillPaint.color = (0x00FFFFFF) or ((fade * 210f).toInt().coerceIn(0, 220) shl 24)
            canvas.drawCircle(dx - d.r * 0.32f, dy - d.r * 0.32f, d.r * 0.34f, fillPaint)
        }
    }

    private fun drawGlassFrame(canvas: Canvas) {
        // Subtle diagonal glass specular sheen
        if (!pal.isAmoled) {
            fillPaint.color = pal.glassSheen
            shapePath.rewind()
            shapePath.moveTo(tankX + tankW * 0.08f, tankY + tankH * 0.02f)
            shapePath.lineTo(tankX + tankW * 0.16f, tankY + tankH * 0.02f)
            shapePath.lineTo(tankX + tankW * 0.04f, tankY + tankH * 0.34f)
            shapePath.lineTo(tankX + tankW * 0.02f, tankY + tankH * 0.22f)
            shapePath.close()
            canvas.drawPath(shapePath, fillPaint)
        }
        // Crisp rimless low-iron glass frame outline
        strokePaint.color = pal.glassEdge
        strokePaint.strokeWidth = (tankW * 0.0042f).coerceIn(1.5f, 3.2f)
        canvas.drawRect(tankX, tankY, tankX + tankW, tankY + tankH, strokePaint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
}
