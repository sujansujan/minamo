package com.example.koipond

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Zero-Allocation 100%-Paper Himalayan Diorama Engine (`minamo` v4.5 — 3rd Scene: Himalayan Home).
 *
 * Brings the user's real Pokhara / Annapurna home (rendered as a physical Laika "Kubo and the Two Strings"
 * 100% handcrafted paper & cardstock miniature set) to life at ultra-low battery consumption:
 *  - Pixel-aligned Sunset & Starry Night 100%-papercraft plates (cardstock house, corrugated blue paper
 *    roof, origami peaks, die-cut hills, organic non-uniform folded-paper maize — ZERO ground/maize shake!)
 *  - Real textured layered hand-torn Laika washi-paper cloud cutouts (`home_kubo_clouds.png`) drifting
 *    lazily & intermittently across the open sky (leaving peaceful clear-sky windows between clouds!)
 *  - Everyday modern Nepali paper-cutout Father & Mother stepping just outside the doorway onto the porch
 *    to wave (sometimes solo, sometimes together) in scene-harmonized muted cardstock tones
 *  - Visiting Nepali neighbours (Auntie & Uncle) strolling strictly along the diagonal grey cardstock
 *    footpath (NEVER stepping in the maize!) where Mother greets them on the porch, steps inside to bring
 *    out steaming cups of Nepali chiya, shares tea, and waves goodbye as they walk back down the path!
 */
class HomeDioramaEngine {

    private var appContext: Context? = null
    private var simTime = 0f
    private var cloudNudge = 0f
    private var cloudNudgeVel = 0f
    private var manualPorchOverride: Boolean? = null
    private var lastNightMix = 0f
    private var lastTouchEventText: String = "tap house for family · path for tea visit"

    // Software preview fallback bitmaps (ONLY decoded when rendering on non-GLES MinamoPreviewView!)
    private var swSunsetBmp: Bitmap? = null
    private var swNightBmp: Bitmap? = null
    private val swSrcRect = Rect()
    private val swDstRect = RectF()
    private val swPaint = MinamoPaint(Paint.Style.FILL)
    private val swBmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    // Pre-allocated zero-GC ambient actor tables
    private val starCount = 22
    private val starX = FloatArray(starCount)
    private val starY = FloatArray(starCount)
    private val starR = FloatArray(starCount)
    private val starPh = FloatArray(starCount)

    // Exact torn-washi flat-roofed Nepali neighbour house window coordinates (right hillside + far-left!)
    private val villageCount = 10
    private val vilX = floatArrayOf(0.772f, 0.805f, 0.848f, 0.916f, 0.858f, 0.798f, 0.964f, 0.882f, 0.048f, 0.246f)
    private val vilY = floatArrayOf(0.472f, 0.476f, 0.484f, 0.512f, 0.520f, 0.524f, 0.548f, 0.556f, 0.566f, 0.562f)
    private val vilPh = FloatArray(villageCount)
    private val vilSize = FloatArray(villageCount)

    private val fireflyCount = 12
    private val ffBx = FloatArray(fireflyCount)
    private val ffBy = FloatArray(fireflyCount)
    private val ffPh = FloatArray(fireflyCount)
    private val ffSpd = FloatArray(fireflyCount)

    private val birdCount = 4
    private val birdX = FloatArray(birdCount)
    private val birdY = FloatArray(birdCount)
    private val birdSpd = FloatArray(birdCount)
    private val birdPh = FloatArray(birdCount)
    private val birdScale = FloatArray(birdCount)

    private val rainCount = 26
    private val rainX = FloatArray(rainCount)
    private val rainY = FloatArray(rainCount)
    private val rainSpd = FloatArray(rainCount)
    private val rainLen = FloatArray(rainCount)

    // Shooting star state
    private var shootActive = false
    private var shootX = 0f
    private var shootY = 0f
    private var shootVx = 0.42f
    private var shootVy = 0.15f
    private var shootLife = 0f
    private var shootCooldown = 14f

    // =========================================================================
    // PAPER-CUTOUT CHARACTER SYSTEM:
    //   0 = Father (Buwa), 1 = Mother (Aama), 2 = Neighbour Auntie, 3 = Neighbour Uncle
    // =========================================================================
    private class PaperPerson(var role: Int) {
        var active = false
        var delayTimer = 0f
        var u = DOOR_U
        var v = DOOR_V
        var facing = 1f
        var walkPhase = 0f
        var speed = 0.032f
        var holdingTea = false
        var holdingTray = false
        var willWave = false
        var waveStart = 1.4f
        var waveEnd = 4.2f
        var pauseDuration = 8.5f
        var pauseTimer = 0f
        var returning = false
        var wpCount = 0
        var wpIndex = 0
        val wpU = FloatArray(6)
        val wpV = FloatArray(6)
        var gazeFacing = 1f
        // For external footpath actors (neighbours don't fade at DOOR; they fade gently at right screen edge)
        var isFootpathVisitor = false
        // Direct-drive flag used during coordinated neighbour-tea choreography
        var manualDriven = false
        var manualWaveAmt = 0f

        fun reset() {
            active = false
            delayTimer = 0f
            u = if (isFootpathVisitor) PATH_ENTRY_U else DOOR_U
            v = if (isFootpathVisitor) PATH_ENTRY_V else DOOR_V
            walkPhase = 0f
            pauseTimer = 0f
            returning = false
            wpCount = 0
            wpIndex = 0
            holdingTea = false
            holdingTray = false
            willWave = false
            manualDriven = false
            manualWaveAmt = 0f
        }

        fun setPorchRoute(
            delay: Float,
            pauseSec: Float,
            gazeDir: Float,
            tea: Boolean,
            wave: Boolean,
            waveDelay: Float,
            pts: FloatArray
        ) {
            isFootpathVisitor = false
            reset()
            active = true
            delayTimer = delay
            pauseDuration = pauseSec
            gazeFacing = gazeDir
            holdingTea = tea
            willWave = wave
            waveStart = waveDelay
            waveEnd = waveDelay + 2.8f
            wpCount = (pts.size / 2).coerceAtMost(6)
            for (i in 0 until wpCount) {
                wpU[i] = pts[i * 2]
                wpV[i] = pts[i * 2 + 1]
            }
            u = wpU[0]
            v = wpV[0]
            wpIndex = 1
        }

        fun moveToward(tx: Float, ty: Float, dt: Float, moveSpeed: Float): Boolean {
            val dx = tx - u
            val dy = ty - v
            val dist = hypot(dx, dy)
            val step = moveSpeed * dt
            return if (dist <= step) {
                u = tx
                v = ty
                walkPhase *= (1f - (dt * 8f).coerceAtMost(1f))
                true
            } else {
                u += (dx / dist) * step
                v += (dy / dist) * step
                if (abs(dx) > 0.0015f) facing = if (dx > 0f) 1f else -1f
                walkPhase = (walkPhase + dt * 5.6f) % 62.831855f
                false
            }
        }

        fun waveAmount(): Float {
            if (manualDriven) return manualWaveAmt.coerceIn(0f, 1f)
            if (!willWave || returning || wpIndex < wpCount) return 0f
            if (pauseTimer < waveStart || pauseTimer > waveEnd) return 0f
            val local = pauseTimer - waveStart
            val dur = (waveEnd - waveStart).coerceAtLeast(0.5f)
            val envIn = (local / 0.45f).coerceIn(0f, 1f)
            val envOut = ((dur - local) / 0.45f).coerceIn(0f, 1f)
            return (envIn * envOut).coerceIn(0f, 1f)
        }
    }

    private val father = PaperPerson(role = ROLE_FATHER)
    private val mother = PaperPerson(role = ROLE_MOTHER)
    private val neighbour = PaperPerson(role = ROLE_NEIGHBOUR_AUNTIE).apply { isFootpathVisitor = true }

    // =========================================================================
    // YOU & YOUR WIFE SUNBATHING OUTSIDE (Strictly sunny/clear daytime!)
    // =========================================================================
    private var sunState = SUN_INDOORS
    private var sunTimer = 1.6f   // Step out soon during sunny daytime!
    private var sunHoldDuration = 44f
    private var sunWaveTimer = 0f
    private val husband = PaperPerson(role = ROLE_HUSBAND)
    private val wife = PaperPerson(role = ROLE_WIFE)

    // Coordinated Neighbour Tea Visit state machine (STRICTLY daytime + diagonal grey footpath!)
    private var visitPhase = VISIT_NONE
    private var visitTimer = 0f
    private var visitPathIdx = 0
    private var visitFatherJoins = false
    private var visitToggleRole = 0

    // Exact diagonal torn-washi grey footpath waypoints (measured pixel-accurate on 640x1374 plate!)
    // ZERO pixels ever touch the maize field!
    private val pathInU = floatArrayOf(PATH_ENTRY_U, 0.880f, 0.730f, 0.580f, 0.495f, 0.548f)
    private val pathInV = floatArrayOf(PATH_ENTRY_V, 0.848f, 0.810f, 0.768f, 0.742f, 0.722f)

    private var eventCooldown = 3.2f  // First outing starts quickly so user sees family life!
    private var eventSequence = 0

    // Zero-alloc depth-sorted draw buffer for up to 5 active figures
    private val drawList = arrayOf(father, mother, neighbour, husband, wife)

    var activeSummary: String = "paper diorama · machhapuchhre & home"
        private set

    val isHighMotion: Boolean
        get() = shootActive || father.active || mother.active || neighbour.active ||
            (sunState == SUN_WALK_OUT || sunState == SUN_WALK_IN || sunWaveTimer > 0f) ||
            abs(cloudNudgeVel) > 0.05f

    init {
        fun h(n: Int): Float {
            val s = sin(n * 127.1 + 311.7) * 43758.5453
            return (s - floor(s)).toFloat()
        }

        for (i in 0 until starCount) {
            starX[i] = 0.05f + h(i * 3 + 1) * 0.90f
            starY[i] = 0.03f + h(i * 5 + 7) * 0.30f
            starR[i] = 0.85f + h(i * 9 + 11) * 1.25f
            starPh[i] = h(i * 13 + 3) * 6.283185f
        }

        for (i in 0 until villageCount) {
            vilPh[i] = h(i * 17 + 5) * 6.283185f
            vilSize[i] = 1.4f + h(i * 19 + 3) * 0.9f
        }

        for (i in 0 until fireflyCount) {
            ffBx[i] = 0.08f + h(i * 19 + 41) * 0.84f
            ffBy[i] = 0.69f + h(i * 23 + 53) * 0.27f
            ffPh[i] = h(i * 31 + 17) * 6.283185f
            ffSpd[i] = 0.50f + h(i * 37 + 29) * 0.58f
        }

        for (i in 0 until birdCount) {
            birdX[i] = h(i * 47 + 11) * 1.2f - 0.1f
            birdY[i] = 0.18f + h(i * 53 + 19) * 0.14f
            birdSpd[i] = 0.030f + h(i * 59 + 7) * 0.020f
            birdPh[i] = h(i * 61 + 3) * 6.283185f
            birdScale[i] = 0.72f + h(i * 67 + 5) * 0.40f
        }

        for (i in 0 until rainCount) {
            rainX[i] = h(i * 71 + 3)
            rainY[i] = h(i * 73 + 9)
            rainSpd[i] = 0.55f + h(i * 79 + 13) * 0.35f
            rainLen[i] = 0.018f + h(i * 83 + 17) * 0.018f
        }
    }

    fun attachContext(context: Context) {
        appContext = context.applicationContext
    }

    fun releaseCaches() {
        swSunsetBmp?.let { if (!it.isRecycled) it.recycle() }
        swSunsetBmp = null
        swNightBmp?.let { if (!it.isRecycled) it.recycle() }
        swNightBmp = null
    }

    fun onTouch(xPx: Float, yPx: Float, viewW: Float, viewH: Float): String {
        val nx = (xPx / viewW.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val ny = (yPx / viewH.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return when {
            ny < 0.42f -> {
                cloudNudgeVel = (cloudNudgeVel + 0.65f).coerceAtMost(1.4f)
                shootActive = true
                shootX = nx.coerceIn(0.10f, 0.72f)
                shootY = ny.coerceIn(0.06f, 0.30f)
                shootVx = 0.46f
                shootVy = 0.15f
                shootLife = 1.0f
                birdX[0] = (nx - 0.18f).coerceIn(-0.08f, 0.85f)
                birdY[0] = ny.coerceIn(0.14f, 0.34f)
                lastTouchEventText = "washi paper clouds drifting over peaks"
                lastTouchEventText
            }
            ny in 0.48f..0.72f -> {
                // House / veranda tap:
                // - Right side of porch while sunbathing: wave warmly from the sun mat!
                // - Otherwise invite family out if indoors, or make them wave back!
                if (nx > 0.72f && sunState == SUN_SITTING) {
                    sunWaveTimer = 2.6f
                    lastTouchEventText = "waving warmly from the sunny porch"
                } else if (visitPhase == VISIT_NONE && !father.active && !mother.active) {
                    launchNextEvent(isNight = lastNightMix >= 0.42f)
                    lastTouchEventText = describeActiveEvent()
                } else if (visitPhase == VISIT_NONE) {
                    var waved = false
                    if (father.active && !father.returning && father.wpIndex >= father.wpCount) {
                        father.willWave = true
                        father.waveStart = father.pauseTimer
                        father.waveEnd = father.pauseTimer + 2.8f
                        father.pauseDuration = father.pauseDuration.coerceAtLeast(father.waveEnd + 1.5f)
                        waved = true
                    }
                    if (mother.active && !mother.returning && mother.wpIndex >= mother.wpCount) {
                        mother.willWave = true
                        mother.waveStart = mother.pauseTimer + 0.25f
                        mother.waveEnd = mother.pauseTimer + 3.05f
                        mother.pauseDuration = mother.pauseDuration.coerceAtLeast(mother.waveEnd + 1.5f)
                        waved = true
                    }
                    if (waved) {
                        lastTouchEventText = "waving warmly from the porch"
                    } else {
                        val next = !(manualPorchOverride ?: false)
                        manualPorchOverride = next
                        lastTouchEventText = if (next) "warm lantern porch lights ON" else "porch lights dimmed"
                    }
                } else {
                    val next = !(manualPorchOverride ?: false)
                    manualPorchOverride = next
                    lastTouchEventText = if (next) "warm lantern lit for tea visit" else "porch lights dimmed"
                }
                lastTouchEventText
            }
            ny in 0.72f..0.90f && nx > 0.42f -> {
                // Diagonal footpath tap: invite a neighbour up the path for tea ONLY during daytime!
                if (lastNightMix >= 0.42f) {
                    lastTouchEventText = "quiet night · neighbours visit by day"
                } else if (visitPhase == VISIT_NONE && !father.active && !mother.active) {
                    startNeighbourTeaVisit()
                    lastTouchEventText = "neighbour visiting along the path for tea"
                } else {
                    lastTouchEventText = describeActiveEvent()
                }
                lastTouchEventText
            }
            else -> {
                cloudNudgeVel = (cloudNudgeVel + 0.35f).coerceAtMost(1.0f)
                lastTouchEventText = "calm himalayan paper home"
                lastTouchEventText
            }
        }
    }

    fun onDrag(xPx: Float, yPx: Float, dxPx: Float, viewW: Float, viewH: Float) {
        val ny = (yPx / viewH.coerceAtLeast(1f)).coerceIn(0f, 1f)
        if (ny < 0.40f && abs(dxPx) > 4f) {
            cloudNudgeVel = (cloudNudgeVel + (dxPx / viewW.coerceAtLeast(1f)) * 2.2f).coerceIn(-1.4f, 1.4f)
        }
    }

    fun triggerShowcaseEvent(): String {
        cloudNudgeVel = 0.70f
        if (lastNightMix < 0.42f && visitPhase == VISIT_NONE && !father.active && !mother.active) {
            startNeighbourTeaVisit()
            return "neighbour visiting · mother offering tea"
        }
        manualPorchOverride = !(manualPorchOverride ?: false)
        return "porch lantern & drifting paper clouds"
    }

    private fun launchNextEvent(isNight: Boolean) {
        // STRICT RULE: During night, NO neighbours come to visit!
        // Daytime cycles across family porch moments AND footpath neighbour tea visits.
        if (isNight) {
            val nightStep = eventSequence % 3
            eventSequence++
            when (nightStep) {
                0 -> {
                    father.setPorchRoute(
                        delay = 0.0f, pauseSec = 7.2f, gazeDir = 1f,
                        tea = false, wave = true, waveDelay = 1.4f,
                        pts = floatArrayOf(DOOR_U, DOOR_V, 0.630f, 0.698f)
                    )
                    mother.setPorchRoute(
                        delay = 0.90f, pauseSec = 6.6f, gazeDir = -1f,
                        tea = false, wave = true, waveDelay = 1.9f,
                        pts = floatArrayOf(DOOR_U, DOOR_V, 0.678f, 0.696f)
                    )
                }
                1 -> {
                    mother.setPorchRoute(
                        delay = 0.0f, pauseSec = 6.5f, gazeDir = -1f,
                        tea = false, wave = true, waveDelay = 1.4f,
                        pts = floatArrayOf(DOOR_U, DOOR_V, 0.646f, 0.697f)
                    )
                }
                else -> {
                    father.setPorchRoute(
                        delay = 0.0f, pauseSec = 6.5f, gazeDir = 1f,
                        tea = false, wave = true, waveDelay = 1.4f,
                        pts = floatArrayOf(DOOR_U, DOOR_V, 0.638f, 0.697f)
                    )
                }
            }
            return
        }

        val step = eventSequence % 5
        eventSequence++
        when (step) {
            0 -> {
                // BOTH TOGETHER RIGHT OUTSIDE DOOR (left-center veranda, clear of sunbathing couple on right!)
                father.setPorchRoute(
                    delay = 0.0f, pauseSec = 9.0f, gazeDir = 1f,
                    tea = false, wave = true, waveDelay = 1.3f,
                    pts = floatArrayOf(DOOR_U, DOOR_V, 0.628f, 0.698f)
                )
                mother.setPorchRoute(
                    delay = 0.90f, pauseSec = 8.4f, gazeDir = -1f,
                    tea = false, wave = true, waveDelay = 1.8f,
                    pts = floatArrayOf(DOOR_U, DOOR_V, 0.676f, 0.696f)
                )
            }
            1 -> startNeighbourTeaVisit(fatherJoins = false)
            2 -> {
                mother.setPorchRoute(
                    delay = 0.0f, pauseSec = 7.8f, gazeDir = -1f,
                    tea = false, wave = true, waveDelay = 1.5f,
                    pts = floatArrayOf(DOOR_U, DOOR_V, 0.644f, 0.697f)
                )
            }
            3 -> {
                val fx = if (sunState == SUN_INDOORS) 0.735f else 0.638f
                father.setPorchRoute(
                    delay = 0.0f, pauseSec = 7.8f, gazeDir = 1f,
                    tea = false, wave = true, waveDelay = 1.4f,
                    pts = floatArrayOf(DOOR_U, DOOR_V, fx, 0.696f)
                )
            }
            else -> startNeighbourTeaVisit(fatherJoins = true)
        }
    }

    private fun startNeighbourTeaVisit(fatherJoins: Boolean = (visitToggleRole % 3 == 2)) {
        father.reset()
        mother.reset()
        neighbour.isFootpathVisitor = true
        neighbour.role = if (visitToggleRole % 2 == 0) ROLE_NEIGHBOUR_AUNTIE else ROLE_NEIGHBOUR_UNCLE
        visitToggleRole++
        neighbour.reset()
        neighbour.active = true
        neighbour.manualDriven = true
        neighbour.u = pathInU[0]
        neighbour.v = pathInV[0]
        neighbour.facing = -1f

        visitPhase = VISIT_APPROACHING
        visitTimer = 0f
        visitPathIdx = 1
        visitFatherJoins = fatherJoins
    }

    private fun describeActiveEvent(): String = when {
        visitPhase != VISIT_NONE -> "neighbour visiting · mother offering tea"
        father.active && mother.active -> "father & mother waving outside"
        mother.active -> "mother waving on the porch"
        father.active -> "father waving on the porch"
        else -> "quiet himalayan paper home"
    }

    private fun updatePeople(dt: Float, isNight: Boolean, isSunnyDay: Boolean) {
        updateSunbathingCouple(dt, isSunnyDay)

        if (visitPhase != VISIT_NONE) {
            // If user switched into night mid-visit, wrap up politely right away so nobody stays at night!
            if (isNight && visitPhase < VISIT_FAREWELL) {
                neighbour.holdingTea = false
                mother.holdingTea = false
                mother.holdingTray = false
                visitPhase = VISIT_DEPARTING
                visitPathIdx = (visitPathIdx - 1).coerceIn(0, pathInU.size - 1)
                visitTimer = 0f
            }
            updateNeighbourVisit(dt)
            return
        }

        if (!father.active && !mother.active) {
            eventCooldown -= dt
            if (eventCooldown <= 0f) {
                launchNextEvent(isNight)
                // Quieter, sparser porch visits at night; lively warm daytime rhythm
                val baseWait = if (isNight) 26f else 14f
                eventCooldown = baseWait + ((sin(simTime * 0.73f) * 0.5f + 0.5f) * 12f)
            }
        }
        updatePorchActor(father, dt)
        updatePorchActor(mother, dt)
    }

    /**
     * You & Your Wife sitting outside sunbathing on a cozy woven straw mat (sukul) with Pokhara
     * tangerines (suntala) on the sunny right-side veranda! Strictly during clear sunny daytime.
     */
    private fun updateSunbathingCouple(dt: Float, isSunnyDay: Boolean) {
        if (sunWaveTimer > 0f) {
            sunWaveTimer = (sunWaveTimer - dt).coerceAtLeast(0f)
        }

        when (sunState) {
            SUN_INDOORS -> {
                husband.active = false
                wife.active = false
                if (isSunnyDay) {
                    sunTimer -= dt
                    if (sunTimer <= 0f) {
                        husband.reset()
                        husband.active = true
                        husband.manualDriven = true
                        husband.u = DOOR_U
                        husband.v = DOOR_V
                        husband.facing = 1f

                        wife.reset()
                        wife.active = true
                        wife.manualDriven = true
                        wife.delayTimer = 0.85f
                        wife.u = DOOR_U
                        wife.v = DOOR_V
                        wife.facing = 1f

                        sunState = SUN_WALK_OUT
                        sunTimer = 0f
                    }
                }
            }

            SUN_WALK_OUT -> {
                if (!isSunnyDay) {
                    sunState = SUN_WALK_IN
                    return
                }
                val hReached = husband.moveToward(SUN_HUSBAND_U, SUN_HUSBAND_V, dt, 0.032f)
                var wReached = false
                if (wife.delayTimer > 0f) {
                    wife.delayTimer -= dt
                } else {
                    wReached = wife.moveToward(SUN_WIFE_U, SUN_WIFE_V, dt, 0.032f)
                }
                if (hReached) husband.facing = 1f
                if (wReached) wife.facing = -1f
                if (hReached && wReached) {
                    sunState = SUN_SITTING
                    sunTimer = 0f
                    sunHoldDuration = 42f + ((sin(simTime * 0.41f) * 0.5f + 0.5f) * 16f)
                }
            }

            SUN_SITTING -> {
                husband.facing = 1f
                wife.facing = -1f
                husband.walkPhase = 0f
                wife.walkPhase = 0f
                sunTimer += dt
                if (!isSunnyDay || sunTimer >= sunHoldDuration) {
                    sunState = SUN_WALK_IN
                    sunTimer = 0f
                }
            }

            SUN_WALK_IN -> {
                val hIn = !husband.active || husband.moveToward(DOOR_U, DOOR_V, dt, 0.032f)
                val wIn = !wife.active || wife.moveToward(DOOR_U, DOOR_V, dt, 0.032f)
                if (hIn) husband.reset()
                if (wIn) wife.reset()
                if (hIn && wIn) {
                    sunState = SUN_INDOORS
                    // Rest indoors for 16..24s before coming back out to sunbathe
                    sunTimer = 16f + ((sin(simTime * 0.57f) * 0.5f + 0.5f) * 8f)
                }
            }
        }
    }

    /**
     * Coordinated Neighbour Tea Visit state machine:
     * Neighbour walks STRICTLY along the grey cardstock diagonal footpath (`pathInU/V`) up to the
     * front concrete apron -> Mother steps out on veranda to greet -> Mother ducks inside briefly to
     * bring steaming cups of Nepali chiya -> hands cup to neighbour -> cozy tea chat -> warm goodbye wave
     * -> neighbour strolls STRICTLY back down the footpath while Mother goes inside!
     */
    private fun updateNeighbourVisit(dt: Float) {
        visitTimer += dt
        when (visitPhase) {
            VISIT_APPROACHING -> {
                val tx = pathInU[visitPathIdx]
                val ty = pathInV[visitPathIdx]
                val reached = neighbour.moveToward(tx, ty, dt, 0.044f)
                if (reached) {
                    visitPathIdx++
                    if (visitPathIdx >= pathInU.size) {
                        // Arrived on front concrete apron right beside the veranda!
                        neighbour.facing = 1f
                        visitPhase = VISIT_GREETING
                        visitTimer = 0f
                        // Mother comes right out of the front doorway to greet!
                        mother.reset()
                        mother.active = true
                        mother.manualDriven = true
                        mother.u = DOOR_U
                        mother.v = DOOR_V
                        mother.facing = -1f
                    }
                }
            }

            VISIT_GREETING -> {
                // Neighbour waves warmly while Mother steps out to left veranda edge & waves back!
                val mArrived = mother.moveToward(0.602f, 0.702f, dt, 0.036f)
                neighbour.facing = 1f
                neighbour.manualWaveAmt = waveEnvelope(visitTimer, 0.1f, 2.2f)
                if (mArrived) {
                    mother.facing = -1f
                    mother.manualWaveAmt = waveEnvelope(visitTimer, 0.8f, 2.7f)
                }
                if (mArrived && visitTimer >= 2.9f) {
                    neighbour.manualWaveAmt = 0f
                    mother.manualWaveAmt = 0f
                    visitPhase = VISIT_FETCHING_TEA
                    visitTimer = 0f
                }
            }

            VISIT_FETCHING_TEA -> {
                // Mother steps inside the doorway to fetch hot Nepali tea, then returns carrying tray + 2 steaming cups!
                if (!mother.holdingTray) {
                    val backAtDoor = mother.moveToward(DOOR_U, DOOR_V, dt, 0.038f)
                    if (backAtDoor) {
                        if (visitTimer >= 2.8f) {
                            mother.holdingTray = true
                            mother.holdingTea = true
                            if (visitFatherJoins) {
                                father.reset()
                                father.active = true
                                father.manualDriven = true
                                father.u = DOOR_U
                                father.v = DOOR_V
                                father.facing = -1f
                            }
                        }
                    }
                } else {
                    val backOnPorch = mother.moveToward(0.596f, 0.704f, dt, 0.034f)
                    if (visitFatherJoins && father.active) {
                        father.moveToward(0.654f, 0.696f, dt, 0.030f)
                        father.facing = -1f
                    }
                    if (backOnPorch) {
                        mother.facing = -1f
                        neighbour.holdingTea = true
                        mother.holdingTray = false
                        mother.holdingTea = true
                        visitPhase = VISIT_TEA_CHAT
                        visitTimer = 0f
                    }
                }
            }

            VISIT_TEA_CHAT -> {
                mother.facing = -1f
                neighbour.facing = 1f
                if (visitFatherJoins && father.active) {
                    father.moveToward(0.654f, 0.696f, dt, 0.030f)
                    father.facing = -1f
                }
                if (visitTimer >= 8.2f) {
                    neighbour.holdingTea = false
                    mother.holdingTea = false
                    visitPhase = VISIT_FAREWELL
                    visitTimer = 0f
                }
            }

            VISIT_FAREWELL -> {
                // Warm goodbye wave from Mother, Neighbour (and Father if present!)
                mother.facing = -1f
                neighbour.facing = 1f
                mother.manualWaveAmt = waveEnvelope(visitTimer, 0.1f, 2.2f)
                neighbour.manualWaveAmt = waveEnvelope(visitTimer, 0.3f, 2.3f)
                if (visitFatherJoins && father.active) {
                    father.manualWaveAmt = waveEnvelope(visitTimer, 0.2f, 2.1f)
                }
                if (visitTimer >= 2.5f) {
                    mother.manualWaveAmt = 0f
                    neighbour.manualWaveAmt = 0f
                    father.manualWaveAmt = 0f
                    visitPhase = VISIT_DEPARTING
                    visitPathIdx = pathInU.size - 2
                    visitTimer = 0f
                }
            }

            VISIT_DEPARTING -> {
                // Mother (& Father) step back inside doorway; Neighbour walks STRICTLY back down the footpath!
                if (mother.active && mother.moveToward(DOOR_U, DOOR_V, dt, 0.034f)) {
                    mother.reset()
                }
                if (father.active && father.moveToward(DOOR_U, DOOR_V, dt, 0.032f)) {
                    father.reset()
                }
                if (neighbour.active) {
                    val tx = pathInU[visitPathIdx]
                    val ty = pathInV[visitPathIdx]
                    val reached = neighbour.moveToward(tx, ty, dt, 0.044f)
                    if (reached) {
                        if (visitPathIdx == 0) {
                            neighbour.reset()
                        } else {
                            visitPathIdx--
                        }
                    }
                }
                if (!neighbour.active && !mother.active && !father.active) {
                    visitPhase = VISIT_NONE
                    eventCooldown = 14f + ((sin(simTime * 0.61f) * 0.5f + 0.5f) * 10f)
                }
            }
        }
    }

    private fun waveEnvelope(t: Float, start: Float, end: Float): Float {
        if (t < start || t > end) return 0f
        val local = t - start
        val dur = (end - start).coerceAtLeast(0.4f)
        val envIn = (local / 0.38f).coerceIn(0f, 1f)
        val envOut = ((dur - local) / 0.38f).coerceIn(0f, 1f)
        return (envIn * envOut).coerceIn(0f, 1f)
    }

    private fun updatePorchActor(a: PaperPerson, dt: Float) {
        if (!a.active || a.manualDriven) return
        if (a.delayTimer > 0f) {
            a.delayTimer -= dt
            return
        }

        if (!a.returning) {
            if (a.wpIndex < a.wpCount) {
                val reached = a.moveToward(a.wpU[a.wpIndex], a.wpV[a.wpIndex], dt, a.speed)
                if (reached) a.wpIndex++
            } else {
                a.facing = a.gazeFacing
                a.walkPhase *= (1f - (dt * 6f).coerceAtMost(1f))
                a.pauseTimer += dt
                if (a.pauseTimer >= a.pauseDuration) {
                    a.returning = true
                    a.wpIndex = (a.wpCount - 2).coerceAtLeast(0)
                }
            }
        } else {
            val reached = a.moveToward(a.wpU[a.wpIndex], a.wpV[a.wpIndex], dt, a.speed * 0.96f)
            if (reached) {
                if (a.wpIndex == 0) {
                    a.reset()
                } else {
                    a.wpIndex--
                }
            }
        }
    }

    fun updateAndRender(
        canvas: MinamoCanvas,
        dt: Float,
        config: WallpaperConfig,
        snapshot: TimeOfDayPalette.TimeSnapshot,
        parallaxX: Float,
        parallaxY: Float,
        isBatterySaver: Boolean,
        isWallpaperMode: Boolean
    ) {
        val w = canvas.width.toFloat().coerceAtLeast(1f)
        val h = canvas.height.toFloat().coerceAtLeast(1f)
        simTime += dt
        if (simTime >= 86400f) simTime -= 86400f

        if (abs(cloudNudgeVel) > 0.001f) {
            cloudNudge += cloudNudgeVel * dt
            cloudNudgeVel *= (1f - (dt * 1.8f).coerceAtMost(0.95f))
        }

        // Compute smooth 24-hour Himalayan lighting weights first so night/weather rules apply immediately!
        val hr = snapshot.hourFloat
        val nightMix = computeNightMix(hr, snapshot.isNight, config.timeCycleMode)
        val dayMix = computeDayMix(hr, config.timeCycleMode)
        val dawnMix = computeDawnMix(hr, config.timeCycleMode)
        val amoledNight = if (config.paletteFamily == PaletteFamily.AMOLED) (0.45f + 0.55f * nightMix) else 0f
        lastNightMix = nightMix

        val effectiveWeather = when (config.weatherMode) {
            WeatherMode.AUTO -> when {
                snapshot.autoWeatherSlot == 2 -> WeatherMode.RAIN
                else -> WeatherMode.CLEAR
            }
            else -> config.weatherMode
        }
        val isRaining = (effectiveWeather == WeatherMode.RAIN)
        val isSnowing = (effectiveWeather == WeatherMode.SNOW)
        val rainWetness = if (isRaining) 0.85f else if (isSnowing) 0.45f else 0f

        // Update family porch moments, daytime-only neighbour tea visits & sunny-day sunbathing couple!
        val isNight = (nightMix >= 0.42f)
        val isSunnyDay = (nightMix < 0.30f && !isRaining && !isSnowing)
        updatePeople(dt, isNight, isSunnyDay)

        // Warm porch lantern brightens subtly when family or a neighbour is at the porch at dusk/night!
        val anyoneAtPorch = (father.active && father.delayTimer <= 0f) ||
            (mother.active && mother.delayTimer <= 0f) ||
            (visitPhase in VISIT_GREETING..VISIT_FAREWELL)
        val familyOutBoost = if (anyoneAtPorch) 0.32f * (0.35f + 0.65f * nightMix) else 0f
        val porchBoost = when (manualPorchOverride) {
            true -> 1.0f - nightMix * 0.40f
            false -> -nightMix * 0.85f
            null -> (0.18f * (1f - abs(nightMix - 0.45f) * 2f).coerceIn(0f, 1f) +
                0.10f * sin(simTime * 2.1f) * nightMix + familyOutBoost).coerceAtMost(1.0f)
        }

        val calmScrim = if (config.calmIconMode && isWallpaperMode) 1.0f else 0.0f
        val px = parallaxX.coerceIn(-1f, 1f)
        val py = parallaxY.coerceIn(-1f, 1f)

        // Update shooting star
        if (shootActive) {
            shootX += shootVx * dt
            shootY += shootVy * dt
            shootLife -= dt * 1.15f
            if (shootLife <= 0f || shootX > 1.05f || shootY > 0.44f) {
                shootActive = false
                shootCooldown = 16f + (sin(simTime * 1.3f) * 0.5f + 0.5f) * 18f
            }
        } else if (nightMix > 0.55f) {
            shootCooldown -= dt
            if (shootCooldown <= 0f) {
                shootActive = true
                shootX = 0.14f + (sin(simTime * 0.7f) * 0.5f + 0.5f) * 0.35f
                shootY = 0.06f + (cos(simTime * 0.5f) * 0.5f + 0.5f) * 0.14f
                shootVx = 0.44f
                shootVy = 0.15f
                shootLife = 1.0f
            }
        }

        // Update daytime valley birds
        if (nightMix < 0.55f) {
            val activeBirds = if (isBatterySaver) 2 else birdCount
            for (i in 0 until activeBirds) {
                birdX[i] += birdSpd[i] * dt
                birdPh[i] = (birdPh[i] + dt * 4.4f) % 62.831855f
                if (birdX[i] > 1.15f) {
                    birdX[i] = -0.12f - (i * 0.08f)
                    birdY[i] = 0.18f + (sin(simTime + i * 2.1f) * 0.5f + 0.5f) * 0.15f
                }
            }
        }

        // Update weather particles
        if (isRaining || isSnowing) {
            val count = if (isBatterySaver) 14 else rainCount
            for (i in 0 until count) {
                val spd = if (isSnowing) rainSpd[i] * 0.16f else rainSpd[i]
                rainY[i] += spd * dt
                rainX[i] += (if (isSnowing) sin(simTime * 1.5f + i) * 0.04f else -spd * 0.18f) * dt
                if (rainY[i] > 1.04f) {
                    rainY[i] = -0.04f
                    rainX[i] = (rainX[i] + 0.37f) % 1.0f
                }
                if (rainX[i] < -0.05f) rainX[i] += 1.10f
            }
        }

        // =====================================================================
        // 1. RENDER 100%-PAPER DIORAMA BACKDROP (Zero maize/ground shake!)
        // =====================================================================
        val g3d = canvas.gles3d
        val gBatch = canvas.glesBatcher
        val ctx = appContext
        val drewGpuBackdrop = if (g3d != null && gBatch != null && ctx != null) {
            g3d.diorama.drawBackdropGpu(
                batcher = gBatch,
                context = ctx,
                viewW = w,
                viewH = h,
                simTime = simTime,
                parallaxX = px,
                parallaxY = py,
                nightMix = nightMix,
                dayMix = dayMix,
                dawnMix = dawnMix,
                porchBoost = porchBoost,
                amoledNight = amoledNight,
                rainWetness = rainWetness,
                calmScrim = calmScrim
            )
        } else {
            false
        }

        if (!drewGpuBackdrop) {
            drawSoftwareBackdrop(canvas, w, h, nightMix, dayMix, porchBoost)
        }

        // =====================================================================
        // 2. UPPER-SKY TWINKLING STARS & SHOOTING STAR (Behind Drifting Clouds!)
        // =====================================================================
        if (nightMix > 0.30f) {
            val sVis = ((nightMix - 0.30f) / 0.55f).coerceIn(0f, 1f)
            val sLimit = if (isBatterySaver) 12 else starCount
            for (i in 0 until sLimit) {
                val tw = 0.45f + 0.55f * sin(simTime * 1.85f + starPh[i])
                val a = (sVis * tw * 175f).toInt().coerceIn(0, 200)
                if (a > 12) {
                    val sx = (starX[i] + px * 0.005f) * w
                    val sy = starY[i] * h
                    canvas.drawCircleColor(sx, sy, starR[i] * (w / 420f).coerceIn(0.8f, 2.0f), 0x00EEF5FF or (a shl 24))
                }
            }
            if (shootActive) {
                val a = (shootLife.coerceIn(0f, 1f) * sVis * 230f).toInt().coerceIn(0, 240)
                if (a > 10) {
                    val x1 = shootX * w; val y1 = shootY * h
                    val x0 = (shootX - shootVx * 0.14f) * w; val y0 = (shootY - shootVy * 0.14f) * h
                    canvas.drawLineColor(x0, y0, x1, y1, (w * 0.0024f).coerceIn(1.5f, 3.2f), 0x00FFF6DC or (a shl 24))
                    canvas.drawCircleColor(x1, y1, (w * 0.0032f).coerceIn(1.8f, 3.8f), 0x00FFFFFF or (a shl 24))
                }
            }
        }

        // =====================================================================
        // 3. INTERMITTENT REAL LAIKA HAND-TORN WASHI PAPER CLOUDS (Not always present!)
        // =====================================================================
        val cloudLit = computeCloudLitColor(nightMix, dayMix, dawnMix, amoledNight)
        val cloudDark = computeCloudDarkColor(nightMix, dayMix, dawnMix, amoledNight)
        val cloudRim = computeCloudRimColor(nightMix, dayMix, dawnMix)
        val baseOpacity = (0.94f - nightMix * 0.08f - amoledNight * 0.12f).coerceIn(0.72f, 0.96f)
        val shadowAlpha = (0.28f + nightMix * 0.14f).coerceIn(0.20f, 0.44f)

        if (drewGpuBackdrop && g3d != null && gBatch != null) {
            g3d.diorama.drawMovingPaperCloudsGpu(
                batcher = gBatch,
                simTime = simTime,
                cloudNudge = cloudNudge,
                parallaxX = px,
                parallaxY = py,
                litCol = cloudLit,
                darkCol = cloudDark,
                rimCol = cloudRim,
                cloudOpacity = baseOpacity,
                shadowAlpha = shadowAlpha,
                rainBoost = rainWetness
            )
        }

        // =====================================================================
        // 4. VALLEY MIST, DISTANT BIRDS, HILLSIDE VILLAGE & PORCH LANTERN GLOW
        // =====================================================================
        val texAspect = g3d?.diorama?.texAspect ?: (640f / 1366f)

        val mistStrength = (0.11f + nightMix * 0.13f + dawnMix * 0.15f + rainWetness * 0.12f) * (1f - amoledNight * 0.45f)
        if (mistStrength > 0.05f) {
            val mistRgb = when {
                nightMix > 0.55f -> 0x009BB4D8
                dawnMix > 0.35f -> 0x00F6D4D0
                dayMix > 0.45f -> 0x00DCEAF6
                else -> 0x00F8D6BA
            }
            val mistCount = if (isBatterySaver) 2 else 3
            for (m in 0 until mistCount) {
                val drift = ((m * 0.38f + simTime * (0.006f + m * 0.0025f)) % 1.45f) - 0.22f
                val mx = (drift + px * 0.010f) * w
                val my = plateToScreenY(0.455f + m * 0.016f, w, h, py, texAspect, drewGpuBackdrop)
                val rx = w * (0.28f + m * 0.06f)
                val ry = h * (0.014f + m * 0.004f)
                val a = (mistStrength * (if (m == 1) 40f else 28f)).toInt().coerceIn(6, 50)
                swPaint.color = mistRgb or (a shl 24)
                canvas.drawOval(mx - rx, my - ry, mx + rx, my + ry, swPaint)
            }
        }

        if (nightMix < 0.52f) {
            val bVis = ((0.52f - nightMix) / 0.38f).coerceIn(0f, 1f)
            val bCol = (if (dayMix > 0.4f) 0x001E2B3A else 0x002B2022) or ((bVis * 175f).toInt().coerceIn(0, 195) shl 24)
            val bW = (w * 0.0022f).coerceIn(1.2f, 2.4f)
            val activeBirds = if (isBatterySaver) 2 else birdCount
            for (i in 0 until activeBirds) {
                val bx = birdX[i] * w
                if (bx < -30f || bx > w + 30f) continue
                val by = birdY[i] * h + sin(birdPh[i] * 0.35f) * (h * 0.005f)
                val span = w * 0.015f * birdScale[i]
                val lift = sin(birdPh[i]) * (span * 0.42f)
                canvas.drawLineColor(bx - span, by - lift, bx - span * 0.42f, by - span * 0.22f, bW, bCol)
                canvas.drawLineColor(bx - span * 0.42f, by - span * 0.22f, bx, by, bW, bCol)
                canvas.drawLineColor(bx, by, bx + span * 0.42f, by - span * 0.22f, bW, bCol)
                canvas.drawLineColor(bx + span * 0.42f, by - span * 0.22f, bx + span, by - lift, bW, bCol)
            }
        }

        val villageVis = ((nightMix - 0.15f) / 0.55f).coerceIn(0f, 1f)
        if (villageVis > 0.04f) {
            val vCount = if (isBatterySaver) 5 else villageCount
            for (i in 0 until vCount) {
                val tw = 0.65f + 0.35f * sin(simTime * 1.9f + vilPh[i])
                val vx = plateToScreenX(vilX[i], vilY[i], w, h, px, texAspect, drewGpuBackdrop)
                val vy = plateToScreenY(vilY[i], w, h, py, texAspect, drewGpuBackdrop)
                val vr = vilSize[i] * (w / 520f).coerceIn(0.8f, 1.9f)
                val coreA = (villageVis * tw * 175f).toInt().coerceIn(0, 195)
                val haloA = (villageVis * tw * 44f).toInt().coerceIn(0, 58)
                canvas.drawCircleColor(vx, vy, vr * 2.6f, 0x00FFBA5A or (haloA shl 24))
                canvas.drawCircleColor(vx, vy, vr, 0x00FFE8B0 or (coreA shl 24))
            }
        }

        val lanternVis = when (manualPorchOverride) {
            true -> 0.85f
            false -> 0f
            null -> (villageVis * 0.65f + familyOutBoost * 0.75f).coerceIn(0f, 0.90f)
        }
        if (lanternVis > 0.05f) {
            val breath = 0.88f + 0.12f * sin(simTime * 2.4f)
            val lx = plateToScreenX(0.692f, 0.642f, w, h, px, texAspect, drewGpuBackdrop)
            val ly = plateToScreenY(0.642f, w, h, py, texAspect, drewGpuBackdrop)
            val lr = w * 0.090f
            val a = (lanternVis * breath * 44f).toInt().coerceIn(0, 62)
            canvas.drawCircleColor(lx, ly, lr, 0x00FFB852 or (a shl 24))
            canvas.drawCircleColor(lx, ly, lr * 0.40f, 0x00FFE3A0 or ((a * 1.35f).toInt().coerceAtMost(92) shl 24))
        }

        // =====================================================================
        // 5. NEPALI PAPER-CUTOUT FAMILY, SUNBATHING COUPLE & FOOTPATH NEIGHBOUR VISITORS
        // =====================================================================
        // Draw woven straw sukul mat & Pokhara winter suntala (tangerines) under the sunbathing couple!
        if (sunState == SUN_SITTING) {
            drawSunbathingMat(canvas, w, h, px, py, texAspect, drewGpuBackdrop, nightMix, dayMix, dawnMix)
        }

        // 5-element zero-alloc insertion sort by plate Y (v) so nearer figure draws cleanly in front
        drawList[0] = father; drawList[1] = mother; drawList[2] = neighbour
        drawList[3] = husband; drawList[4] = wife
        for (i in 1 until 5) {
            val key = drawList[i]
            var j = i - 1
            while (j >= 0 && drawList[j].v > key.v) {
                drawList[j + 1] = drawList[j]
                j--
            }
            drawList[j + 1] = key
        }

        for (i in 0 until 5) {
            val person = drawList[i]
            if (person.active && person.delayTimer <= 0f) {
                val isSeated = (sunState == SUN_SITTING) && (person.role == ROLE_HUSBAND || person.role == ROLE_WIFE)
                if (isSeated) {
                    drawSeatedSunbather(
                        canvas, person, w, h, px, py, texAspect, drewGpuBackdrop,
                        nightMix, dayMix, dawnMix, lanternVis
                    )
                } else {
                    drawNepaliPaperPerson(
                        canvas, person, w, h, px, py, texAspect, drewGpuBackdrop,
                        nightMix, dayMix, dawnMix, lanternVis
                    )
                }
            }
        }

        // =====================================================================
        // 6. SOFT GOLDEN FIREFLIES OVER THE PAPER MAIZE FIELD (Dusk/Night)
        // =====================================================================
        val ffVis = ((nightMix - 0.12f) / 0.55f).coerceIn(0f, 1f)
        if (ffVis > 0.04f) {
            val fLimit = if (isBatterySaver) 7 else fireflyCount
            for (i in 0 until fLimit) {
                val fx = (ffBx[i] + sin(simTime * ffSpd[i] + ffPh[i]) * 0.034f + px * 0.020f) * w
                val fy = (ffBy[i] + cos(simTime * ffSpd[i] * 0.82f + ffPh[i] * 1.3f) * 0.014f) * h
                val rawP = 0.5f + 0.5f * sin(simTime * 2.3f + ffPh[i] * 2.1f)
                val pulse = rawP * rawP
                val coreA = (ffVis * (0.25f + 0.75f * pulse) * 225f).toInt().coerceIn(0, 235)
                val haloA = (ffVis * pulse * 62f).toInt().coerceIn(0, 78)
                val rBase = (w * 0.0028f).coerceIn(1.4f, 3.4f)
                canvas.drawCircleColor(fx, fy, rBase * 3.5f, 0x00F6DC6E or (haloA shl 24))
                canvas.drawCircleColor(fx, fy, rBase, 0x00FFF8BE or (coreA shl 24))
            }
        }

        // =====================================================================
        // 7. OPTIONAL HIMALAYAN MONSOON DRIZZLE / WINTER SNOW
        // =====================================================================
        if (isRaining || isSnowing) {
            val count = if (isBatterySaver) 14 else rainCount
            if (isRaining) {
                val rCol = 0x00CFE6FA or ((if (nightMix > 0.5f) 76 else 105) shl 24)
                val rW = (w * 0.0018f).coerceIn(1.1f, 2.0f)
                for (i in 0 until count) {
                    val x0 = rainX[i] * w; val y0 = rainY[i] * h
                    val dy = rainLen[i] * h
                    canvas.drawLineColor(x0, y0, x0 - dy * 0.18f, y0 + dy, rW, rCol)
                }
            } else {
                val sCol = 0x00F2F7FF or 0xA8000000.toInt()
                val sR = (w * 0.0028f).coerceIn(1.5f, 3.2f)
                for (i in 0 until count) {
                    canvas.drawCircleColor(rainX[i] * w, rainY[i] * h, sR, sCol)
                }
            }
        }

        activeSummary = when {
            isRaining -> "paper diorama · monsoon drizzle · " + lastTouchEventText
            nightMix > 0.65f -> "paper diorama · starry night · " + lastTouchEventText
            dayMix > 0.55f -> "paper diorama · himalayan day · " + lastTouchEventText
            dawnMix > 0.45f -> "paper diorama · dawn alpenglow · " + lastTouchEventText
            else -> "paper diorama · golden sunset · " + lastTouchEventText
        }
    }

    // =========================================================================
    // EXACT INVERSE OF FS_DIORAMA UV MAPPING (Locks People to Porch & Footpath!)
    // =========================================================================
    private fun plateToScreenX(
        u: Float, v: Float, w: Float, h: Float,
        px: Float, texAspect: Float, hasOverscan: Boolean
    ): Float {
        val depthW = 0.28f + 0.72f * smoothstep((v - 0.32f) / 0.53f)
        val uNoPar = if (hasOverscan) (u - px * 0.015f * depthW) else u
        val u1 = if (hasOverscan) ((uNoPar - 0.5f) / 0.968f + 0.5f) else uNoPar
        val viewA = w / h.coerceAtLeast(1f)
        val screenU = if (viewA > texAspect) u1 else ((u1 - 0.5f) * (texAspect / viewA) + 0.5f)
        return screenU * w
    }

    private fun plateToScreenY(
        v: Float, w: Float, h: Float,
        py: Float, texAspect: Float, hasOverscan: Boolean
    ): Float {
        val depthW = 0.28f + 0.72f * smoothstep((v - 0.32f) / 0.53f)
        val vNoPar = if (hasOverscan) (v - py * 0.007f * depthW) else v
        val v1 = if (hasOverscan) ((vNoPar - 0.5f) / 0.968f + 0.5f) else vNoPar
        val viewA = w / h.coerceAtLeast(1f)
        val screenV = if (viewA > texAspect) ((v1 - 0.5f) * (viewA / texAspect) + 0.5f) else v1
        return screenV * h
    }

    // =========================================================================
    // HAND-CUT LAYERED EVERYDAY MODERN NEPALI PAPER-PUPPET RENDERER
    // Supports: Father, Mother, Neighbour Auntie, Neighbour Uncle (scene-matched palette!)
    // =========================================================================
    private fun drawNepaliPaperPerson(
        canvas: MinamoCanvas,
        a: PaperPerson,
        w: Float,
        h: Float,
        px: Float,
        py: Float,
        texAspect: Float,
        hasOverscan: Boolean,
        nightMix: Float,
        dayMix: Float,
        dawnMix: Float,
        lanternVis: Float
    ) {
        val entryAlpha = if (a.isFootpathVisitor) {
            // Smooth entry/exit at right screen edge of the diagonal footpath
            ((1.035f - a.u) / 0.045f).coerceIn(0f, 1f)
        } else {
            // Smooth emergence out of / into the front wooden doorway
            val doorDist = hypot(a.u - DOOR_U, a.v - DOOR_V)
            (doorDist / 0.009f).coerceIn(0f, 1f)
        }
        if (entryAlpha < 0.03f) return

        val footX = plateToScreenX(a.u, a.v, w, h, px, texAspect, hasOverscan)
        val footY = plateToScreenY(a.v, w, h, py, texAspect, hasOverscan)

        val isFemale = (a.role == ROLE_MOTHER || a.role == ROLE_NEIGHBOUR_AUNTIE || a.role == ROLE_WIFE)
        // Subtle architectural perspective as neighbours walk forward along the diagonal footpath
        val perspective = 1.0f + ((a.v - DOOR_V) * 2.2f).coerceIn(0f, 0.28f)
        val baseH = h * (if (isFemale) 0.041f else 0.045f) * perspective
        val dir = a.facing

        val isWalking = abs(a.walkPhase) > 0.04f
        val stride = if (isWalking) sin(a.walkPhase) else 0f
        val bob = if (isWalking) abs(sin(a.walkPhase)) * baseH * 0.032f else sin(simTime * 1.9f + a.role * 1.3f) * baseH * 0.010f
        val y0 = footY - bob

        val waveEnv = a.waveAmount()
        val waveOsc = if (waveEnv > 0.01f) sin(simTime * 6.4f + a.role) * waveEnv else 0f

        // Full scene-harmonized matte cardstock relighting (matches house walls & paper palette across 24h!)
        val porchDist = hypot(a.u - DOOR_U, a.v - DOOR_V)
        val porchGlow = (1f - (porchDist / 0.16f).coerceIn(0f, 1f)) * lanternVis * (0.35f + 0.65f * nightMix)
        val aInt = (entryAlpha * 255f).toInt().coerceIn(0, 255)

        fun shadePaper(baseRgb: Int): Int {
            var c = baseRgb
            val sunsetTint = 0xFFDF9E6B.toInt()
            val nightTint = 0xFF33446A.toInt()
            val lanternTint = 0xFFE8AD62.toInt()
            val sunsetWeight = (1f - nightMix) * (1f - dayMix) * 0.44f
            c = multiplyBlend(c, sunsetTint, sunsetWeight)
            if (dawnMix > 0.05f) c = multiplyBlend(c, 0xFFD9B6C8.toInt(), dawnMix * 0.30f)
            c = multiplyBlend(c, nightTint, nightMix * (0.80f - porchGlow * 0.38f).coerceIn(0.30f, 0.82f))
            if (porchGlow > 0.04f) {
                c = TimeOfDayPalette.lerpColor(c, lanternTint, (porchGlow * 0.36f).coerceIn(0f, 0.40f))
            }
            return (c and 0x00FFFFFF) or (aInt shl 24)
        }

        val rimRgb = when {
            porchGlow > 0.22f -> 0x00E8B872
            nightMix > 0.55f -> 0x006C84AD
            dayMix > 0.45f -> 0x00EAE4D8
            else -> 0x00E5B482
        }
        val rimCol = rimRgb or ((entryAlpha * 115f).toInt().coerceIn(0, 130) shl 24)

        // 1. Cast paper ground shadow directly under feet on porch / concrete footpath
        val shA = ((0.40f + nightMix * 0.14f) * entryAlpha * 255f).toInt().coerceIn(0, 150)
        swPaint.color = shA shl 24
        val shRx = baseH * 0.24f
        val shRy = baseH * 0.058f
        canvas.drawOval(footX - shRx + baseH * 0.04f, footY - shRy * 0.7f, footX + shRx + baseH * 0.05f, footY + shRy * 0.8f, swPaint)

        fun drawSteamingTea(hx: Float, hy: Float, hasTray: Boolean) {
            val cupCol = shadePaper(0xFFC29B62.toInt())
            val trayCol = shadePaper(0xFF6B5444.toInt())
            if (hasTray) {
                canvas.drawLineColor(
                    hx - dir * baseH * 0.02f, hy + baseH * 0.012f,
                    hx + dir * baseH * 0.12f, hy + baseH * 0.012f,
                    (baseH * 0.020f).coerceAtLeast(1.3f), trayCol
                )
                canvas.drawCircleColor(hx + dir * baseH * 0.03f, hy - baseH * 0.014f, baseH * 0.022f, cupCol)
                canvas.drawCircleColor(hx + dir * baseH * 0.09f, hy - baseH * 0.014f, baseH * 0.022f, cupCol)
            } else {
                canvas.drawCircleColor(hx + dir * baseH * 0.022f, hy - baseH * 0.012f, baseH * 0.024f, cupCol)
            }
            val steamA = (entryAlpha * 82f * (0.55f + 0.45f * sin(simTime * 2.5f + a.role))).toInt().coerceIn(0, 105)
            val sx = hx + dir * (if (hasTray) baseH * 0.06f else baseH * 0.022f) + sin(simTime * 2.2f + a.role) * baseH * 0.015f
            canvas.drawCircleColor(sx, hy - baseH * 0.062f, baseH * 0.016f, 0x00F5E6CE or (steamA shl 24))
            canvas.drawCircleColor(sx - dir * baseH * 0.008f, hy - baseH * 0.095f, baseH * 0.012f, 0x00F5E6CE or ((steamA * 6 / 10) shl 24))
        }

        if (!isFemale) {
            // =================================================================
            // MALE PAPER FIGURE: Father (muted olive-slate cardigan) OR Neighbour Uncle (warm taupe-brown shirt)
            // =================================================================
            val isUncle = (a.role == ROLE_NEIGHBOUR_UNCLE)
            val isHusband = (a.role == ROLE_HUSBAND)
            val skin = shadePaper(0xFFBE9272.toInt())
            val skinShade = shadePaper(0xFF9C7254.toInt())
            val hairCol = shadePaper(0xFF282426.toInt())
            val shirt = shadePaper(if (isHusband) 0xFFD8CCB8.toInt() else if (isUncle) 0xFF9E8A74.toInt() else 0xFFCBBBA4.toInt())
            val jacketLit = shadePaper(if (isHusband) 0xFF4F627A.toInt() else if (isUncle) 0xFF7B6352.toInt() else 0xFF525A52.toInt())
            val jacketFold = shadePaper(if (isHusband) 0xFF38475B.toInt() else if (isUncle) 0xFF5A473A.toInt() else 0xFF39403B.toInt())
            val pants = shadePaper(if (isHusband) 0xFF393A40.toInt() else if (isUncle) 0xFF383D47.toInt() else 0xFF423E3B.toInt())
            val pantsBack = shadePaper(if (isUncle) 0xFF262A32.toInt() else 0xFF2E2B29.toInt())
            val shoeCol = shadePaper(0xFF241E1C.toInt())
            val shawlCol = shadePaper(0xFF7D5844.toInt())

            val legSwing = stride * baseH * 0.12f
            val hipY = y0 - baseH * 0.43f
            val shY = y0 - baseH * 0.74f
            val headY = y0 - baseH * 0.855f
            val headR = baseH * 0.094f
            val legW = baseH * 0.068f

            val bFootX = footX - legSwing
            canvas.drawLineColor(footX - dir * baseH * 0.022f, hipY, bFootX, footY - baseH * 0.02f, legW, pantsBack)
            canvas.drawCircleColor(bFootX + dir * baseH * 0.024f, footY - baseH * 0.015f, baseH * 0.030f, shoeCol)

            val fFootX = footX + legSwing
            canvas.drawLineColor(footX + dir * baseH * 0.022f, hipY, fFootX, footY - baseH * 0.02f, legW * 1.03f, pants)
            canvas.drawCircleColor(fFootX + dir * baseH * 0.026f, footY - baseH * 0.015f, baseH * 0.032f, shoeCol)

            val armSwing = -stride * baseH * 0.09f
            canvas.drawLineColor(
                footX - dir * baseH * 0.085f, shY + baseH * 0.04f,
                footX - dir * baseH * 0.095f + armSwing, hipY + baseH * 0.02f,
                baseH * 0.052f, jacketFold
            )

            val shW = baseH * 0.132f
            val waistW = baseH * 0.116f
            canvas.drawTriangleColor(footX - shW, shY, footX - waistW, hipY + baseH * 0.03f, footX, hipY + baseH * 0.03f, jacketLit)
            canvas.drawTriangleColor(footX - shW, shY, footX, shY, footX, hipY + baseH * 0.03f, jacketLit)
            canvas.drawTriangleColor(footX, shY, footX, hipY + baseH * 0.03f, footX + waistW, hipY + baseH * 0.03f, jacketFold)
            canvas.drawTriangleColor(footX, shY, footX + shW, shY, footX + waistW, hipY + baseH * 0.03f, jacketFold)

            canvas.drawTriangleColor(
                footX - baseH * 0.042f, shY,
                footX + baseH * 0.042f, shY,
                footX + dir * baseH * 0.008f, shY + baseH * 0.13f,
                shirt
            )
            if (nightMix > 0.30f || dawnMix > 0.30f) {
                canvas.drawLineColor(
                    footX - baseH * 0.072f, shY + baseH * 0.015f,
                    footX + baseH * 0.072f, shY + baseH * 0.030f,
                    baseH * 0.036f, shawlCol
                )
            }
            canvas.drawLineColor(footX - shW, shY, footX - waistW, hipY + baseH * 0.02f, (baseH * 0.012f).coerceAtLeast(1.0f), rimCol)

            val shAnchorX = footX + dir * baseH * 0.080f
            val shAnchorY = shY + baseH * 0.045f
            if (waveEnv > 0.02f) {
                val restX = footX + dir * baseH * 0.085f
                val restY = hipY + baseH * 0.01f
                val elbowX = shAnchorX + dir * baseH * 0.095f * waveEnv
                val elbowY = shAnchorY + baseH * 0.03f - baseH * 0.06f * waveEnv
                val waveHandX = elbowX + dir * baseH * 0.045f + waveOsc * baseH * 0.085f
                val waveHandY = headY - baseH * 0.02f - waveEnv * baseH * 0.04f
                val hx = restX + (waveHandX - restX) * waveEnv
                val hy = restY + (waveHandY - restY) * waveEnv
                canvas.drawLineColor(shAnchorX, shAnchorY, elbowX, elbowY, baseH * 0.050f, jacketLit)
                canvas.drawLineColor(elbowX, elbowY, hx, hy, baseH * 0.044f, jacketLit)
                canvas.drawCircleColor(hx, hy, baseH * 0.028f, skin)
            } else {
                val hold = a.holdingTea || a.holdingTray
                val handX = if (hold) footX + dir * baseH * 0.140f else footX + dir * baseH * 0.078f - armSwing
                val handY = if (hold) shY + baseH * 0.175f else hipY + baseH * 0.01f
                canvas.drawLineColor(shAnchorX, shAnchorY, handX, handY, baseH * 0.050f, jacketLit)
                canvas.drawCircleColor(handX, handY, baseH * 0.026f, skin)
                if (hold) drawSteamingTea(handX, handY, a.holdingTray)
            }

            canvas.drawLineColor(footX, shY, footX, headY + headR * 0.6f, baseH * 0.054f, skinShade)
            canvas.drawCircleColor(footX + dir * baseH * 0.008f, headY, headR, skin)
            canvas.drawCircleColor(footX - dir * headR * 0.14f, headY - headR * 0.30f, headR * 0.92f, hairCol)
            canvas.drawCircleColor(footX + dir * headR * 0.16f, headY + headR * 0.08f, headR * 0.80f, skin)
            canvas.drawLineColor(
                footX - headR * 0.65f, headY - headR * 0.92f,
                footX + headR * 0.45f, headY - headR * 0.96f,
                (baseH * 0.012f).coerceAtLeast(1.0f), rimCol
            )
        } else {
            // =================================================================
            // FEMALE PAPER FIGURE: Mother (terracotta Kurta + ochre shawl) OR Neighbour Auntie (muted sage-teal Kurta + cream shawl)
            // =================================================================
            val isAuntie = (a.role == ROLE_NEIGHBOUR_AUNTIE)
            val isWife = (a.role == ROLE_WIFE)
            val skin = shadePaper(0xFFC49876.toInt())
            val skinShade = shadePaper(0xFFA2785A.toInt())
            val hairCol = shadePaper(0xFF231D20.toInt())
            val kurtaLit = shadePaper(if (isWife) 0xFFB88856.toInt() else if (isAuntie) 0xFF4D6C6E.toInt() else 0xFF8F4B43.toInt())
            val kurtaFold = shadePaper(if (isWife) 0xFF8E653C.toInt() else if (isAuntie) 0xFF354E52.toInt() else 0xFF66332F.toInt())
            val suruwal = shadePaper(if (isWife) 0xFF474246.toInt() else if (isAuntie) 0xFFAFA494.toInt() else 0xFFB5A48E.toInt())
            val suruwalBack = shadePaper(if (isWife) 0xFF322F33.toInt() else 0xFF867A69.toInt())
            val shawlLit = shadePaper(if (isWife) 0xFFD4BA9E.toInt() else if (isAuntie) 0xFFC8BCA4.toInt() else 0xFFC4A072.toInt())
            val shawlEdge = shadePaper(if (isWife) 0xFFA68D74.toInt() else if (isAuntie) 0xFF9C907A.toInt() else 0xFF9C7B50.toInt())
            val shoeCol = shadePaper(0xFF332420.toInt())

            val legSwing = stride * baseH * 0.09f
            val kneeY = y0 - baseH * 0.25f
            val waistY = y0 - baseH * 0.50f
            val shY = y0 - baseH * 0.74f
            val headY = y0 - baseH * 0.855f
            val headR = baseH * 0.091f

            canvas.drawLineColor(footX - dir * baseH * 0.02f, kneeY, footX - legSwing, footY - baseH * 0.02f, baseH * 0.056f, suruwalBack)
            canvas.drawLineColor(footX + dir * baseH * 0.02f, kneeY, footX + legSwing, footY - baseH * 0.02f, baseH * 0.058f, suruwal)
            canvas.drawCircleColor(footX + legSwing + dir * baseH * 0.02f, footY - baseH * 0.015f, baseH * 0.026f, shoeCol)

            val hemSway = stride * baseH * 0.04f + sin(simTime * 1.4f + a.role) * baseH * 0.009f
            val waistW = baseH * 0.096f
            val hemL = footX - baseH * 0.145f + hemSway
            val hemR = footX + baseH * 0.145f + hemSway
            val hemMid = footX + hemSway * 0.65f
            canvas.drawTriangleColor(footX - waistW, waistY, hemL, kneeY, hemMid, kneeY, kurtaLit)
            canvas.drawTriangleColor(footX - waistW, waistY, footX, waistY, hemMid, kneeY, kurtaLit)
            canvas.drawTriangleColor(footX, waistY, hemMid, kneeY, hemR, kneeY, kurtaFold)
            canvas.drawTriangleColor(footX, waistY, footX + waistW, waistY, hemR, kneeY, kurtaFold)
            canvas.drawLineColor(hemL, kneeY - baseH * 0.010f, hemR, kneeY - baseH * 0.010f, (baseH * 0.020f).coerceAtLeast(1.2f), shawlEdge)

            val shW = baseH * 0.115f
            canvas.drawTriangleColor(footX - shW, shY, footX - waistW, waistY, footX + waistW, waistY, kurtaLit)
            canvas.drawTriangleColor(footX - shW, shY, footX + shW, shY, footX + waistW, waistY, kurtaFold)

            // Softly draped Nepali Shawl / Dupatta across chest & shoulder
            val shTopX = footX - dir * shW * 0.80f
            canvas.drawTriangleColor(
                footX + dir * waistW * 0.90f, waistY + baseH * 0.04f,
                shTopX, shY - baseH * 0.01f,
                footX - dir * waistW * 0.85f, waistY + baseH * 0.05f,
                shawlLit
            )
            val trailX = footX - dir * (baseH * 0.165f) + hemSway * 0.5f
            val trailY = waistY + baseH * 0.15f
            canvas.drawTriangleColor(
                shTopX, shY + baseH * 0.01f,
                trailX, trailY,
                footX - dir * waistW * 0.65f, waistY + baseH * 0.09f,
                shawlLit
            )
            canvas.drawLineColor(shTopX, shY, trailX, trailY, (baseH * 0.014f).coerceAtLeast(1.0f), shawlEdge)

            // Front arm: waves warmly, carries tea tray / steaming chiya cup, or swings gently!
            val shAnchorX = footX + dir * baseH * 0.075f
            val shAnchorY = shY + baseH * 0.04f
            if (waveEnv > 0.02f) {
                val restX = footX + dir * baseH * 0.088f
                val restY = waistY + baseH * 0.03f
                val elbowX = shAnchorX + dir * baseH * 0.090f * waveEnv
                val elbowY = shAnchorY + baseH * 0.02f - baseH * 0.055f * waveEnv
                val waveHandX = elbowX + dir * baseH * 0.040f + waveOsc * baseH * 0.080f
                val waveHandY = headY - baseH * 0.015f - waveEnv * baseH * 0.038f
                val hx = restX + (waveHandX - restX) * waveEnv
                val hy = restY + (waveHandY - restY) * waveEnv
                canvas.drawLineColor(shAnchorX, shAnchorY, elbowX, elbowY, baseH * 0.042f, kurtaLit)
                canvas.drawLineColor(elbowX, elbowY, hx, hy, baseH * 0.038f, kurtaLit)
                canvas.drawCircleColor(hx, hy, baseH * 0.025f, skin)
            } else {
                val hold = a.holdingTea || a.holdingTray
                val armSw = -stride * baseH * 0.070f
                val handX = if (hold) footX + dir * baseH * 0.145f else footX + dir * baseH * 0.088f + armSw
                val handY = if (hold) waistY - baseH * 0.035f else waistY + baseH * 0.03f
                canvas.drawLineColor(shAnchorX, shAnchorY, handX, handY, baseH * 0.042f, kurtaLit)
                canvas.drawCircleColor(handX, handY, baseH * 0.024f, skin)
                if (hold) drawSteamingTea(handX, handY, a.holdingTray)
            }

            canvas.drawLineColor(footX - waistW, waistY, hemL, kneeY, (baseH * 0.012f).coerceAtLeast(1.0f), rimCol)

            canvas.drawLineColor(footX, shY, footX, headY + headR * 0.55f, baseH * 0.046f, skinShade)
            if (isWife) {
                // Young modern Nepali wife: flowing dark hair down past shoulders (distinct from Mother's low bun!)
                canvas.drawTriangleColor(
                    footX - dir * headR * 0.85f, headY - headR * 0.2f,
                    footX - dir * headR * 1.15f, shY + baseH * 0.07f,
                    footX + dir * headR * 0.25f, shY + baseH * 0.04f,
                    hairCol
                )
            } else {
                val bunX = footX - dir * headR * 1.05f
                val bunY = headY + headR * 0.16f
                canvas.drawCircleColor(bunX, bunY, headR * 0.60f, hairCol)
            }
            canvas.drawCircleColor(footX + dir * baseH * 0.008f, headY, headR, skin)
            canvas.drawCircleColor(footX - dir * headR * 0.24f, headY - headR * 0.22f, headR * 0.90f, hairCol)
            canvas.drawCircleColor(footX + dir * headR * 0.18f, headY + headR * 0.04f, headR * 0.78f, skin)
            canvas.drawCircleColor(
                footX + dir * headR * 0.64f,
                headY - headR * 0.22f,
                (headR * 0.14f).coerceAtLeast(1.1f),
                shadePaper(0xFFA83430.toInt())
            )
            canvas.drawLineColor(
                footX - headR * 0.65f, headY - headR * 0.85f,
                footX + headR * 0.40f, headY - headR * 0.90f,
                (baseH * 0.011f).coerceAtLeast(1.0f), rimCol
            )
        }
    }

    /**
     * Cozy hand-cut woven straw mat (sukul/gundri) aligned strictly in 3D perspective to the
     * terracotta pidi (veranda) floor, with Pokhara winter tangerines (suntala) between you two!
     */
    private fun drawSunbathingMat(
        canvas: MinamoCanvas,
        w: Float, h: Float, px: Float, py: Float,
        texAspect: Float, hasOverscan: Boolean,
        nightMix: Float, dayMix: Float, dawnMix: Float
    ) {
        // 4 corners in exact plate UV matching the pidi's upward-right perspective slope (NEVER hangs off the pidi!)
        val blX = plateToScreenX(0.730f, 0.685f, w, h, px, texAspect, hasOverscan)
        val blY = plateToScreenY(0.685f, w, h, py, texAspect, hasOverscan)
        val brX = plateToScreenX(0.848f, 0.679f, w, h, px, texAspect, hasOverscan)
        val brY = plateToScreenY(0.679f, w, h, py, texAspect, hasOverscan)
        val flX = plateToScreenX(0.718f, 0.695f, w, h, px, texAspect, hasOverscan)
        val flY = plateToScreenY(0.695f, w, h, py, texAspect, hasOverscan)
        val frX = plateToScreenX(0.838f, 0.688f, w, h, px, texAspect, hasOverscan)
        val frY = plateToScreenY(0.688f, w, h, py, texAspect, hasOverscan)

        val baseH = h * 0.044f
        val sunsetW = (1f - nightMix) * (1f - dayMix) * 0.42f
        fun shadeMat(rgb: Int): Int {
            var c = multiplyBlend(rgb, 0xFFDF9E6B.toInt(), sunsetW)
            if (dawnMix > 0.05f) c = multiplyBlend(c, 0xFFD9B6C8.toInt(), dawnMix * 0.28f)
            return (c and 0x00FFFFFF) or 0xF5000000.toInt()
        }

        // Crisp paper-thickness cast shadow offset 2px down-right directly onto the terracotta pidi
        val shCol = 0x52000000
        canvas.drawTriangleColor(blX + 2f, blY + 2f, flX + 2f, flY + 2.5f, frX + 2.5f, frY + 2.5f, shCol)
        canvas.drawTriangleColor(blX + 2f, blY + 2f, brX + 2.5f, brY + 2f, frX + 2.5f, frY + 2.5f, shCol)

        // Perspective-aligned woven straw paper mat (sukul) quad
        val matLit = shadeMat(0xFFC6AA7C.toInt())
        val matMid = shadeMat(0xFFB39668.toInt())
        val matEdge = shadeMat(0xFF7F6542.toInt())
        canvas.drawTriangleColor(blX, blY, flX, flY, frX, frY, matLit)
        canvas.drawTriangleColor(blX, blY, brX, brY, frX, frY, matMid)

        // Subtle woven straw parallel lines & clean hem border matching the pidi perspective
        val edgeW = (baseH * 0.018f).coerceAtLeast(1.1f)
        canvas.drawLineColor(flX, flY, frX, frY, edgeW, matEdge)
        canvas.drawLineColor(blX, blY, brX, brY, edgeW * 0.8f, matEdge)
        canvas.drawLineColor(blX, blY, flX, flY, edgeW * 0.8f, matEdge)
        canvas.drawLineColor(brX, brY, frX, frY, edgeW * 0.8f, matEdge)
        val midLX = (blX + flX) * 0.5f; val midLY = (blY + flY) * 0.5f
        val midRX = (brX + frX) * 0.5f; val midRY = (brY + frY) * 0.5f
        canvas.drawLineColor(midLX, midLY, midRX, midRY, edgeW * 0.65f, (matEdge and 0x00FFFFFF) or 0x66000000)

        // Tiny Pokhara winter sunbathing detail: bowl of muted warm tangerines (suntala) between you two!
        val mx = plateToScreenX(0.780f, 0.690f, w, h, px, texAspect, hasOverscan)
        val my = plateToScreenY(0.690f, w, h, py, texAspect, hasOverscan)
        val bowlCol = shadeMat(0xFF6B5444.toInt())
        val orangeCol = shadeMat(0xFFD67832.toInt())
        canvas.drawOval(mx - baseH * 0.095f, my - baseH * 0.028f, mx + baseH * 0.095f, my + baseH * 0.045f, swPaint.apply { color = bowlCol })
        canvas.drawCircleColor(mx - baseH * 0.032f, my - baseH * 0.024f, baseH * 0.028f, orangeCol)
        canvas.drawCircleColor(mx + baseH * 0.030f, my - baseH * 0.026f, baseH * 0.026f, orangeCol)
        canvas.drawCircleColor(mx, my - baseH * 0.048f, baseH * 0.024f, shadeMat(0xFFE08C3E.toInt()))
    }

    /**
     * Renders You (Husband) & Your Wife sitting comfortably side-by-side sunbathing in warm Pokhara
     * sunshine on the veranda mat — relaxed posture, gentle breathing, occasional cozy head turn & wave!
     */
    private fun drawSeatedSunbather(
        canvas: MinamoCanvas,
        a: PaperPerson,
        w: Float, h: Float, px: Float, py: Float,
        texAspect: Float, hasOverscan: Boolean,
        nightMix: Float, dayMix: Float, dawnMix: Float, lanternVis: Float
    ) {
        val sx = plateToScreenX(a.u, a.v, w, h, px, texAspect, hasOverscan)
        val sy = plateToScreenY(a.v, w, h, py, texAspect, hasOverscan)
        val isWife = (a.role == ROLE_WIFE)
        val baseH = h * (if (isWife) 0.041f else 0.044f)
        val dir = a.facing  // husband (+1) faces right toward wife; wife (-1) faces left toward husband!

        val breath = sin(simTime * 1.6f + if (isWife) 1.5f else 0f) * baseH * 0.010f
        val y0 = sy - breath

        val sunsetW = (1f - nightMix) * (1f - dayMix) * 0.44f
        fun shadePaper(baseRgb: Int): Int {
            var c = multiplyBlend(baseRgb, 0xFFDF9E6B.toInt(), sunsetW)
            if (dawnMix > 0.05f) c = multiplyBlend(c, 0xFFD9B6C8.toInt(), dawnMix * 0.30f)
            c = multiplyBlend(c, 0xFF33446A.toInt(), nightMix * 0.65f)
            return (c and 0x00FFFFFF) or 0xFF000000.toInt()
        }
        val rimCol = (if (dayMix > 0.45f) 0x00F4EFE4 else 0x00F0C28C) or (135 shl 24)

        // Subtle seated shadow directly on the straw mat
        swPaint.color = 0x52000000
        canvas.drawOval(sx - baseH * 0.22f, sy - baseH * 0.04f, sx + baseH * 0.26f, sy + baseH * 0.06f, swPaint)

        val waveEnv = if (sunWaveTimer > 0f) waveEnvelope(2.6f - sunWaveTimer, 0.0f, 2.5f) else 0f
        val waveOsc = if (waveEnv > 0.01f) sin(simTime * 6.2f + if (isWife) 1.2f else 0f) * waveEnv else 0f

        val hipY = y0 - baseH * 0.09f
        val shY = y0 - baseH * 0.43f
        val headY = y0 - baseH * 0.55f
        val headR = baseH * (if (isWife) 0.092f else 0.096f)

        if (!isWife) {
            // YOU (Seated Relaxed Husband — muted indigo-slate sweater/hoodie, charcoal relaxed trousers, leaning casually in the sun!)
            val skin = shadePaper(0xFFBE9272.toInt())
            val skinShade = shadePaper(0xFF9C7254.toInt())
            val hairCol = shadePaper(0xFF282426.toInt())
            val topLit = shadePaper(0xFF4F627A.toInt())
            val topFold = shadePaper(0xFF38475B.toInt())
            val pants = shadePaper(0xFF393A40.toInt())
            val pantsFold = shadePaper(0xFF27282D.toInt())
            val shoeCol = shadePaper(0xFF241E1C.toInt())

            // Seated bent legs resting casually forward on the mat
            val kneeX = sx + dir * baseH * 0.14f
            val kneeY = hipY - baseH * 0.07f
            val footX = sx + dir * baseH * 0.22f
            canvas.drawLineColor(sx - dir * baseH * 0.03f, hipY, kneeX, kneeY, baseH * 0.078f, pantsFold)
            canvas.drawLineColor(kneeX, kneeY, footX, sy - baseH * 0.02f, baseH * 0.068f, pants)
            canvas.drawCircleColor(footX + dir * baseH * 0.02f, sy - baseH * 0.015f, baseH * 0.030f, shoeCol)

            // Back hand propping comfortably behind on the sunny mat!
            val backHandX = sx - dir * baseH * 0.16f
            canvas.drawLineColor(sx - dir * baseH * 0.08f, shY + baseH * 0.04f, backHandX, sy - baseH * 0.02f, baseH * 0.048f, topFold)
            canvas.drawCircleColor(backHandX, sy - baseH * 0.015f, baseH * 0.024f, skinShade)

            // Slightly reclined sun-soaking torso (folded cardstock facets)
            val lean = -dir * baseH * 0.055f
            val shW = baseH * 0.128f
            val waistW = baseH * 0.112f
            canvas.drawTriangleColor(sx + lean - shW, shY, sx - waistW, hipY + baseH * 0.02f, sx + lean * 0.4f, hipY + baseH * 0.02f, topLit)
            canvas.drawTriangleColor(sx + lean - shW, shY, sx + lean, shY, sx + lean * 0.4f, hipY + baseH * 0.02f, topLit)
            canvas.drawTriangleColor(sx + lean, shY, sx + lean * 0.4f, hipY + baseH * 0.02f, sx + waistW, hipY + baseH * 0.02f, topFold)
            canvas.drawTriangleColor(sx + lean, shY, sx + lean + shW, shY, sx + waistW, hipY + baseH * 0.02f, topFold)
            canvas.drawLineColor(sx + lean - shW, shY, sx - waistW, hipY, (baseH * 0.013f).coerceAtLeast(1.0f), rimCol)

            // Front arm resting on bent knee — or waving warmly if tapped!
            val shAx = sx + lean + dir * baseH * 0.07f
            val shAy = shY + baseH * 0.04f
            if (waveEnv > 0.02f) {
                val wx = shAx + dir * baseH * 0.11f + waveOsc * baseH * 0.08f
                val wy = headY - baseH * 0.04f
                canvas.drawLineColor(shAx, shAy, wx, wy, baseH * 0.046f, topLit)
                canvas.drawCircleColor(wx, wy, baseH * 0.027f, skin)
            } else {
                canvas.drawLineColor(shAx, shAy, kneeX, kneeY - baseH * 0.02f, baseH * 0.048f, topLit)
                canvas.drawCircleColor(kneeX + dir * baseH * 0.015f, kneeY - baseH * 0.02f, baseH * 0.025f, skin)
            }

            // Head tilted very slightly up enjoying the warm Pokhara sun!
            val hx = sx + lean * 1.15f
            canvas.drawLineColor(hx, shY, hx, headY + headR * 0.55f, baseH * 0.052f, skinShade)
            canvas.drawCircleColor(hx + dir * baseH * 0.008f, headY, headR, skin)
            canvas.drawCircleColor(hx - dir * headR * 0.16f, headY - headR * 0.30f, headR * 0.92f, hairCol)
            canvas.drawCircleColor(hx + dir * headR * 0.16f, headY + headR * 0.08f, headR * 0.80f, skin)
            canvas.drawLineColor(hx - headR * 0.65f, headY - headR * 0.92f, hx + headR * 0.45f, headY - headR * 0.96f, (baseH * 0.012f).coerceAtLeast(1.0f), rimCol)
        } else {
            // YOUR WIFE (Seated beside you on the sunny mat — warm muted mustard-ochre cozy sweater/kurta, soft cream shawl, flowing dark hair!)
            val skin = shadePaper(0xFFC49876.toInt())
            val skinShade = shadePaper(0xFFA2785A.toInt())
            val hairCol = shadePaper(0xFF231D20.toInt())
            val topLit = shadePaper(0xFFB88856.toInt())
            val topFold = shadePaper(0xFF8E653C.toInt())
            val shawlLit = shadePaper(0xFFD4BA9E.toInt())
            val pants = shadePaper(0xFF474246.toInt())
            val shoeCol = shadePaper(0xFF332420.toInt())

            // Seated tucked legs comfortably on the straw mat
            val kneeX = sx + dir * baseH * 0.13f
            val kneeY = hipY - baseH * 0.05f
            canvas.drawLineColor(sx, hipY, kneeX, kneeY, baseH * 0.072f, pants)
            canvas.drawLineColor(kneeX, kneeY, sx + dir * baseH * 0.06f, sy - baseH * 0.02f, baseH * 0.062f, pants)
            canvas.drawCircleColor(sx + dir * baseH * 0.05f, sy - baseH * 0.015f, baseH * 0.025f, shoeCol)

            // Cozy seated torso leaning gently in the sunshine
            val lean = -dir * baseH * 0.038f
            val shW = baseH * 0.116f
            val waistW = baseH * 0.105f
            canvas.drawTriangleColor(sx + lean - shW, shY, sx - waistW, hipY + baseH * 0.02f, sx + lean * 0.4f, hipY + baseH * 0.02f, topLit)
            canvas.drawTriangleColor(sx + lean - shW, shY, sx + lean, shY, sx + lean * 0.4f, hipY + baseH * 0.02f, topLit)
            canvas.drawTriangleColor(sx + lean, shY, sx + lean * 0.4f, hipY + baseH * 0.02f, sx + waistW, hipY + baseH * 0.02f, topFold)
            canvas.drawTriangleColor(sx + lean, shY, sx + lean + shW, shY, sx + waistW, hipY + baseH * 0.02f, topFold)

            // Softly draped warm cream shawl across shoulders
            canvas.drawTriangleColor(
                sx + lean - shW * 0.95f, shY + baseH * 0.01f,
                sx + lean + shW * 0.85f, shY + baseH * 0.02f,
                sx + lean - dir * baseH * 0.03f, shY + baseH * 0.16f,
                shawlLit
            )
            canvas.drawLineColor(sx + lean - shW, shY, sx - waistW, hipY, (baseH * 0.012f).coerceAtLeast(1.0f), rimCol)

            // Arm resting comfortably or waving warmly if tapped!
            val shAx = sx + lean + dir * baseH * 0.065f
            val shAy = shY + baseH * 0.04f
            if (waveEnv > 0.02f) {
                val wx = shAx + dir * baseH * 0.105f + waveOsc * baseH * 0.075f
                val wy = headY - baseH * 0.03f
                canvas.drawLineColor(shAx, shAy, wx, wy, baseH * 0.042f, topLit)
                canvas.drawCircleColor(wx, wy, baseH * 0.025f, skin)
            } else {
                canvas.drawLineColor(shAx, shAy, kneeX, kneeY, baseH * 0.042f, topLit)
                canvas.drawCircleColor(kneeX, kneeY, baseH * 0.024f, skin)
            }

            // Head & flowing dark hair down past shoulders (distinct from Mother's jura bun!)
            val hx = sx + lean * 1.12f
            canvas.drawLineColor(hx, shY, hx, headY + headR * 0.55f, baseH * 0.046f, skinShade)
            canvas.drawTriangleColor(
                hx - dir * headR * 0.82f, headY - headR * 0.20f,
                hx - dir * headR * 1.25f, shY + baseH * 0.12f,
                hx + dir * headR * 0.20f, shY + baseH * 0.08f,
                hairCol
            )
            canvas.drawCircleColor(hx + dir * baseH * 0.008f, headY, headR, skin)
            canvas.drawCircleColor(hx - dir * headR * 0.22f, headY - headR * 0.24f, headR * 0.90f, hairCol)
            canvas.drawCircleColor(hx + dir * headR * 0.18f, headY + headR * 0.04f, headR * 0.78f, skin)
            canvas.drawCircleColor(hx + dir * headR * 0.62f, headY - headR * 0.22f, (headR * 0.13f).coerceAtLeast(1.1f), shadePaper(0xFFA83430.toInt()))
            canvas.drawLineColor(hx - headR * 0.65f, headY - headR * 0.85f, hx + headR * 0.40f, headY - headR * 0.90f, (baseH * 0.011f).coerceAtLeast(1.0f), rimCol)
        }
    }

    private fun multiplyBlend(baseArgb: Int, tintArgb: Int, weight: Float): Int {
        val w = weight.coerceIn(0f, 1f)
        if (w <= 0.001f) return baseArgb
        val br = (baseArgb ushr 16) and 0xFF
        val bg = (baseArgb ushr 8) and 0xFF
        val bb = baseArgb and 0xFF
        val tr = (tintArgb ushr 16) and 0xFF
        val tg = (tintArgb ushr 8) and 0xFF
        val tb = tintArgb and 0xFF
        val mr = (br * tr) / 255
        val mg = (bg * tg) / 255
        val mb = (bb * tb) / 255
        val r = (br + (mr - br) * w).toInt().coerceIn(0, 255)
        val g = (bg + (mg - bg) * w).toInt().coerceIn(0, 255)
        val b = (bb + (mb - bb) * w).toInt().coerceIn(0, 255)
        return (baseArgb and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
    }

    private fun computeNightMix(hr: Float, isNightSnap: Boolean, mode: TimeCycleMode): Float {
        return when (mode) {
            TimeCycleMode.NIGHT -> 1.0f
            TimeCycleMode.NOON -> 0.0f
            TimeCycleMode.DAWN -> 0.22f
            TimeCycleMode.DUSK -> 0.14f
            TimeCycleMode.AUTO_REALTIME -> when {
                hr < 4.8f || hr >= 20.0f -> 1.0f
                hr < 6.6f -> 1.0f - smoothstep((hr - 4.8f) / 1.8f)
                hr < 17.8f -> 0.0f
                else -> smoothstep((hr - 17.8f) / 2.2f)
            }
        }.let { if (isNightSnap && mode == TimeCycleMode.AUTO_REALTIME && it < 0.7f) it.coerceAtLeast(0.75f) else it }
    }

    private fun computeDayMix(hr: Float, mode: TimeCycleMode): Float {
        return when (mode) {
            TimeCycleMode.NOON -> 0.88f
            TimeCycleMode.DAWN, TimeCycleMode.DUSK, TimeCycleMode.NIGHT -> 0.0f
            TimeCycleMode.AUTO_REALTIME -> when {
                hr < 7.0f || hr > 16.8f -> 0.0f
                hr < 9.2f -> smoothstep((hr - 7.0f) / 2.2f) * 0.88f
                hr <= 15.0f -> 0.88f
                else -> (1.0f - smoothstep((hr - 15.0f) / 1.8f)) * 0.88f
            }
        }
    }

    private fun computeDawnMix(hr: Float, mode: TimeCycleMode): Float {
        return when (mode) {
            TimeCycleMode.DAWN -> 0.85f
            TimeCycleMode.NOON, TimeCycleMode.DUSK, TimeCycleMode.NIGHT -> 0.0f
            TimeCycleMode.AUTO_REALTIME -> when {
                hr < 5.0f || hr > 7.8f -> 0.0f
                hr < 6.3f -> smoothstep((hr - 5.0f) / 1.3f)
                else -> 1.0f - smoothstep((hr - 6.3f) / 1.5f)
            }
        }
    }

    private fun smoothstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun computeCloudLitColor(nightMix: Float, dayMix: Float, dawnMix: Float, amoledNight: Float): Int {
        val sunsetLit = 0xFFF4D5B8.toInt()
        val dayLit = 0xFFF8FAFD.toInt()
        val dawnLit = 0xFFF4D8DC.toInt()
        val nightLit = if (amoledNight > 0.3f) 0xFF283A5A.toInt() else 0xFF3E5680.toInt()
        var c = TimeOfDayPalette.lerpColor(sunsetLit, dayLit, dayMix)
        c = TimeOfDayPalette.lerpColor(c, dawnLit, dawnMix * 0.65f)
        return TimeOfDayPalette.lerpColor(c, nightLit, nightMix)
    }

    private fun computeCloudDarkColor(nightMix: Float, dayMix: Float, dawnMix: Float, amoledNight: Float): Int {
        val sunsetDark = 0xFFB87F6E.toInt()
        val dayDark = 0xFFBCCEE2.toInt()
        val dawnDark = 0xFF9E7F97.toInt()
        val nightDark = if (amoledNight > 0.3f) 0xFF10192D.toInt() else 0xFF1B2945.toInt()
        var c = TimeOfDayPalette.lerpColor(sunsetDark, dayDark, dayMix)
        c = TimeOfDayPalette.lerpColor(c, dawnDark, dawnMix * 0.65f)
        return TimeOfDayPalette.lerpColor(c, nightDark, nightMix)
    }

    private fun computeCloudRimColor(nightMix: Float, dayMix: Float, dawnMix: Float): Int {
        val sunsetRim = 0xFFFFC580.toInt()
        val dayRim = 0xFFFFFFFF.toInt()
        val dawnRim = 0xFFFFB8A6.toInt()
        val nightRim = 0xFF9ABCEB.toInt()
        var c = TimeOfDayPalette.lerpColor(sunsetRim, dayRim, dayMix)
        c = TimeOfDayPalette.lerpColor(c, dawnRim, dawnMix * 0.65f)
        return TimeOfDayPalette.lerpColor(c, nightRim, nightMix)
    }

    private fun ensureSoftwareBitmaps() {
        val ctx = appContext ?: return
        if (swSunsetBmp == null || swSunsetBmp?.isRecycled == true) {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2; inPreferredConfig = Bitmap.Config.RGB_565 }
            swSunsetBmp = try { BitmapFactory.decodeResource(ctx.resources, R.drawable.home_kubo_sunset, opts) } catch (_: Throwable) { null }
        }
        if (swNightBmp == null || swNightBmp?.isRecycled == true) {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2; inPreferredConfig = Bitmap.Config.RGB_565 }
            swNightBmp = try { BitmapFactory.decodeResource(ctx.resources, R.drawable.home_kubo_night, opts) } catch (_: Throwable) { null }
        }
    }

    private fun drawSoftwareBackdrop(canvas: MinamoCanvas, w: Float, h: Float, nightMix: Float, dayMix: Float, porchBoost: Float) {
        ensureSoftwareBitmaps()
        val sunB = swSunsetBmp
        val ngtB = swNightBmp
        swDstRect.set(0f, 0f, w, h)
        if (sunB != null && !sunB.isRecycled) {
            computeCropRect(sunB.width, sunB.height, w, h, swSrcRect)
            swBmpPaint.alpha = 255
            canvas.drawBitmap(sunB, swSrcRect, swDstRect, swBmpPaint)
        }
        if (dayMix > 0.05f && nightMix < 0.9f) {
            val tintA = (dayMix * (1f - nightMix) * 44f).toInt().coerceIn(0, 56)
            swPaint.color = 0x00A8D8FF or (tintA shl 24)
            canvas.drawRect(0f, 0f, w, h * 0.56f, swPaint)
        }
        if (ngtB != null && !ngtB.isRecycled && nightMix > 0.02f) {
            computeCropRect(ngtB.width, ngtB.height, w, h, swSrcRect)
            swBmpPaint.alpha = (nightMix * 255f).toInt().coerceIn(0, 255)
            canvas.drawBitmap(ngtB, swSrcRect, swDstRect, swBmpPaint)
        }
        if (porchBoost > 0.15f) {
            val a = (porchBoost * 72f).toInt().coerceIn(0, 88)
            canvas.drawCircleColor(w * 0.692f, h * 0.642f, w * 0.11f, 0x00FFB648 or (a shl 24))
        }
    }

    private fun computeCropRect(bw: Int, bh: Int, vw: Float, vh: Float, out: Rect) {
        val vA = vw / vh.coerceAtLeast(1f)
        val bA = bw.toFloat() / bh.coerceAtLeast(1).toFloat()
        if (vA > bA) {
            val ch = (bw / vA).toInt().coerceIn(1, bh)
            val top = (bh - ch) / 2
            out.set(0, top, bw, top + ch)
        } else {
            val cw = (bh * vA).toInt().coerceIn(1, bw)
            val left = (bw - cw) / 2
            out.set(left, 0, left + cw, bh)
        }
    }

    companion object {
        // Exact normalized doorway & diagonal torn-washi footpath entry coordinates on 640x1374 plate
        private const val DOOR_U = 0.688f
        private const val DOOR_V = 0.688f
        private const val PATH_ENTRY_U = 1.035f
        private const val PATH_ENTRY_V = 0.888f

        private const val ROLE_FATHER = 0
        private const val ROLE_MOTHER = 1
        private const val ROLE_NEIGHBOUR_AUNTIE = 2
        private const val ROLE_NEIGHBOUR_UNCLE = 3
        private const val ROLE_HUSBAND = 4
        private const val ROLE_WIFE = 5

        // Sunny right-side pidi sunbathing coordinates aligned to the pidi upward-right perspective slope!
        private const val SUN_HUSBAND_U = 0.752f
        private const val SUN_HUSBAND_V = 0.691f
        private const val SUN_WIFE_U = 0.808f
        private const val SUN_WIFE_V = 0.687f

        private const val SUN_INDOORS = 0
        private const val SUN_WALK_OUT = 1
        private const val SUN_SITTING = 2
        private const val SUN_WALK_IN = 3

        private const val VISIT_NONE = 0
        private const val VISIT_APPROACHING = 1
        private const val VISIT_GREETING = 2
        private const val VISIT_FETCHING_TEA = 3
        private const val VISIT_TEA_CHAT = 4
        private const val VISIT_FAREWELL = 5
        private const val VISIT_DEPARTING = 6
    }
}
