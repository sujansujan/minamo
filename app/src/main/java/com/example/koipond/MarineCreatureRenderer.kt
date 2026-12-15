package com.example.koipond

import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class BodyPlan {
    BAITFISH,      // Tiny sleek schooling darts (sardines, chromis, anthias)
    REEF_OVAL,     // Plump rounded reef fish (clownfish, tang, mandarin, koi)
    REEF_TALL,     // Tall diamond/banner reef fish (moorish idol, emperor angel)
    PUFFER,        // Round chubby blowfish
    LIONFISH,      // Radiating feathery fin spines
    PELAGIC_FAST,  // Generic fast pelagic swimmer
    TUNA,          // Plump hydrodynamic yellowfin tuna with golden sickle fins & finlets
    MAHI_MAHI,     // Steep blunt forehead crest + full-length iridescent ribbon dorsal
    BARRACUDA,     // Razor-slim ambush pike with jutting underbite jaw, chevron bars & rear dorsals
    TURTLE,        // Teardrop domed 3D scute carapace + sculpted head/beak + sweeping hydrofoil flippers
    RAY,           // Graceful curved multi-segment 3D wings + manta cephalic horns / eagle-ray snout & spots
    DOLPHIN,       // Sculpted protruding beak, bulbous melon, falcate dorsal, notched crescent flukes
    WHALE,         // Colossal humpback whale (tubercled rostrum, pleated throat, scalloped wings, butterfly flukes)
    ORCA,          // Glossy black-and-white killer whale (blunt melon, towering blade dorsal, oval eye patch, paddle flippers)
    SHARK,         // Pointed overhanging snout, ventral jaw, 5 gill slits, blacktip dual dorsals, heterocercal tail
    WHALE_SHARK,   // Wide flat blunt filter-feeder head, dorsal ridges, checkerboard white spots, semi-lunate tail
    SWORDFISH,     // Tapered 3D spear bill, towering billowing cobalt sail dorsal, razor crescent tail
    COELACANTH,    // Armored prehistoric lobe-finned fish with pedunculate limb-fins & 3-lobed tail
    EEL,           // Sinuous multi-wave 3D moray eel (gaping jaw + full dorsal ridge) / regal oarfish (crimson crown)
    SQUID,         // Elongated torpedo mantle, heart-shaped rear fins, tapered arms + clubbed hunting tentacles
    JELLYFISH,     // Translucent pulsing domed 3D bell + trailing sculpted ribbon tentacles
    CRAB,          // Scurrying reef crab with domed carapace, jointed legs & raised pincers
    SHRIMP,        // Arched cleaner shrimp with long sweeping antennae & fan tail
    GOBY,          // Flat-bellied sand goby / bottom catfish with whisker barbels
    CONCH          // Coiled spiral sea conch with gliding foot & eye-stalks
}

enum class MarkingStyle {
    NONE,
    CLOWN_BANDS,   // 3 bold vertical light bars with crisp dark rim seams
    IDOL_BANDS,    // Bold black/gold vertical bands + long trailing dorsal pennant
    ANGEL_STRIPES, // Clean horizontal dorsal-to-flank stripes
    KOI_PATCHES,   // Organic sculpted saddle patches
    SPOTS,         // Constellation of subtle luminous flank spots
    TANG_MASK,     // Deep cobalt upper saddle + bright golden caudal tail
    TURTLE_SCUTES, // Mosaic domed carapace plates
    MANDARIN_SWIRL // Wavy tropical reef bands
}

/**
 * Zero-Allocation True 360° Stylized Volumetric 3D Ocean Fauna Engine (`minamo` v4.3+).
 *
 * - Renders swimming fish, sharks, whales, dolphins, orcas, manta rays, sea turtles, squid & jellyfish
 *   from true 3D `(X, Y, Z)` spines + elliptical cross-sections `(halfW x halfH)` with real perspective,
 *   backface culling, and Painter's back-to-front depth sorting — seamless across ALL 360° yaw & pitch
 *   angles (Head-On, 3/4 Diagonal Turn, Broadside, Diving, and Tail-Away) with ZERO cardboard squash!
 * - Stylized Minamo Editorial Look (ZERO ASCII glyphs): 3-step soft botanical lighting blended with
 *   local water tone + **true 3D silhouette edge detection** (draws crisp Minamo ink ONLY on outer 3D
 *   boundary edges where front faces meet back faces) + pure `#000000` interior occlusion on AMOLED.
 */
class MarineCreatureRenderer {

    private val shapePath = MinamoPath()
    private val fillPaint = MinamoPaint(Paint.Style.FILL)
    private val strokePaint = MinamoPaint(Paint.Style.STROKE, Paint.Cap.ROUND, Paint.Join.ROUND)

    // Pre-allocated 3D Spine & Cross-Section Scratch Buffers (MAX_N = 14, MAX_RING = 8 -> ZERO GC!)
    private val maxN = 14
    private var curN = 12
    private val maxRing = 8
    private val nodeS = FloatArray(maxN)
    private val nodePx = FloatArray(maxN)
    private val nodePy = FloatArray(maxN)
    private val nodePz = FloatArray(maxN)
    private val nodeTopH = FloatArray(maxN)
    private val nodeBotH = FloatArray(maxN)
    private val nodeHalfW = FloatArray(maxN)
    private val nodeTx = FloatArray(maxN); private val nodeTy = FloatArray(maxN); private val nodeTz = FloatArray(maxN)
    private val nodeLx = FloatArray(maxN); private val nodeLy = FloatArray(maxN); private val nodeLz = FloatArray(maxN)
    private val nodeUx = FloatArray(maxN); private val nodeUy = FloatArray(maxN); private val nodeUz = FloatArray(maxN)

    // Projected 3D ring vertices (maxN * maxRing = 96 entries)
    private val ringSx = FloatArray(maxN * maxRing)
    private val ringSy = FloatArray(maxN * maxRing)
    private val ringZ = FloatArray(maxN * maxRing)
    private val ringNy = FloatArray(maxN * maxRing)
    private val ringNz = FloatArray(maxN * maxRing)
    private val ringCa = FloatArray(maxN * maxRing)
    private val faceVis = BooleanArray(maxN * maxRing)

    // Precomputed unit circle cos/sin tables for RING=8 and RING=6
    private val cos8 = FloatArray(8) { k -> cos(k * (2.0 * PI / 8.0)).toFloat() }
    private val sin8 = FloatArray(8) { k -> sin(k * (2.0 * PI / 8.0)).toFloat() }
    private val cos6 = FloatArray(6) { k -> cos(k * (2.0 * PI / 6.0)).toFloat() }
    private val sin6 = FloatArray(6) { k -> sin(k * (2.0 * PI / 6.0)).toFloat() }

    // Zero-Allocation 3D Primitive Painter's Sort Pool (flat arrays, index-only insertion sort!)
    private val maxPrims = 340
    private var primCount = 0
    private val pKind = ByteArray(maxPrims)
    private val pZ = FloatArray(maxPrims)
    private val pX0 = FloatArray(maxPrims); private val pY0 = FloatArray(maxPrims)
    private val pX1 = FloatArray(maxPrims); private val pY1 = FloatArray(maxPrims)
    private val pX2 = FloatArray(maxPrims); private val pY2 = FloatArray(maxPrims)
    private val pX3 = FloatArray(maxPrims); private val pY3 = FloatArray(maxPrims)
    private val pCol0 = IntArray(maxPrims)
    private val pCol1 = IntArray(maxPrims)
    private val pW = FloatArray(maxPrims)
    private val pFlags = IntArray(maxPrims)
    private val pOrder = IntArray(maxPrims)

    // Scratch arrays for Turtle 3D shell rings & Marlin sail (zero per-frame alloc!)
    private val tRimX = FloatArray(8); private val tRimY = FloatArray(8); private val tRimZ = FloatArray(8)
    private val tTopX = FloatArray(8); private val tTopY = FloatArray(8); private val tTopZ = FloatArray(8)
    private val marlinSailH = floatArrayOf(0.10f, 1.88f, 1.52f, 0.95f, 0.12f)
    private val marlinSailIdx = IntArray(5)

    // Reusable 3D projection output slots (avoids Pair/FloatArray allocation)
    private var projOutX = 0f
    private var projOutY = 0f
    private var projOutZ = 0f
    private var projOutPs = 1f

    // Reusable 3D basis vectors
    private var bFx = 1f; private var bFy = 0f; private var bFz = 0f
    private var bRx = 0f; private var bRy = 0f; private var bRz = 1f
    private var bUx = 0f; private var bUy = -1f; private var bUz = 0f

    // Reusable profile output slots
    private var profTopH = 0f
    private var profBotH = 0f
    private var profHalfW = 0f

    fun drawCreature(
        canvas: MinamoCanvas,
        @Suppress("UNUSED_PARAMETER") textPaint: MinamoPaint,
        @Suppress("UNUSED_PARAMETER") baseTextSizePx: Float,
        centerX: Float,
        centerY: Float,
        lengthPx: Float,
        aspectRatio: Float,
        plan: BodyPlan,
        marking: MarkingStyle,
        bodyColor: Int,
        accentColor: Int,
        eyeColor: Int,
        localWaterBg: Int,
        fogFactor: Float,
        inSunbeam: Boolean,
        sunbeamHighlight: Int,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean,
        isBatterySaver: Boolean,
        facingRight: Boolean,
        cosYaw: Float,
        sinYaw: Float,
        pitchDeg: Float,
        animPhase: Float,
        isChomping: Boolean = false,
        waterSurfacePx: Float = -1f,
        allowAboveWater: Boolean = false,
        turnCurve: Float = 0f
    ) {
        val halfL = lengthPx * 0.5f
        val halfH = (lengthPx * aspectRatio * 0.5f).coerceAtLeast(3f)

        // Early frustum cull (zero work when off-screen!)
        val margin = halfL * 1.45f + 16f
        if (centerX + margin < 0f || centerX - margin > canvas.width) return
        if (centerY + halfH * 2.8f < 0f || centerY - halfH * 2.8f > canvas.height) return
        if (waterSurfacePx > 0f && !allowAboveWater && centerY + halfH * 2.4f < waterSurfacePx) return

        val litBody = if (inSunbeam) {
            TimeOfDayPalette.lerpColor(bodyColor, sunbeamHighlight, if (isLightSurface) 0.24f else 0.34f)
        } else {
            bodyColor
        }
        val litAccent = if (inSunbeam) {
            TimeOfDayPalette.lerpColor(accentColor, sunbeamHighlight, if (isLightSurface) 0.28f else 0.42f)
        } else {
            accentColor
        }
        val foggedBody = TimeOfDayPalette.lerpColor(litBody, localWaterBg, fogFactor)
        val foggedAccent = TimeOfDayPalette.lerpColor(litAccent, localWaterBg, fogFactor)
        val foggedEye = TimeOfDayPalette.lerpColor(eyeColor, localWaterBg, fogFactor * 0.55f)
        val dorsalLitCol = when (plan) {
            BodyPlan.ORCA -> TimeOfDayPalette.lerpColor(foggedBody, 0xFF4F667A.toInt(), 0.28f)
            BodyPlan.WHALE, BodyPlan.WHALE_SHARK -> TimeOfDayPalette.lerpColor(foggedBody, 0xFF7CA4C2.toInt(), 0.34f)
            BodyPlan.SHARK -> TimeOfDayPalette.lerpColor(foggedBody, 0xFFCFE0EC.toInt(), 0.32f)
            BodyPlan.MAHI_MAHI -> TimeOfDayPalette.lerpColor(foggedBody, 0xFF78FFE0.toInt(), 0.38f)
            else -> TimeOfDayPalette.lerpColor(foggedBody, 0xFFF4FDFF.toInt(), if (isLightSurface) 0.36f else 0.42f)
        }
        val bellyTarget = when (plan) {
            BodyPlan.ORCA -> 0xFFF4F8FC.toInt()
            BodyPlan.SHARK, BodyPlan.WHALE_SHARK, BodyPlan.TUNA, BodyPlan.SWORDFISH, BodyPlan.BARRACUDA -> 0xFFE6F0F6.toInt()
            BodyPlan.DOLPHIN, BodyPlan.WHALE -> 0xFFDCE8F0.toInt()
            BodyPlan.MAHI_MAHI -> 0xFFF5D458.toInt()
            else -> foggedEye
        }
        val bellyFogged = TimeOfDayPalette.lerpColor(bellyTarget, localWaterBg, fogFactor * 0.85f)
        val bellyCol = when (plan) {
            BodyPlan.ORCA -> bellyFogged
            BodyPlan.SHARK, BodyPlan.WHALE_SHARK, BodyPlan.DOLPHIN, BodyPlan.TUNA, BodyPlan.SWORDFISH, BodyPlan.BARRACUDA ->
                TimeOfDayPalette.lerpColor(foggedBody, bellyFogged, 0.78f)
            BodyPlan.WHALE, BodyPlan.MAHI_MAHI ->
                TimeOfDayPalette.lerpColor(foggedBody, bellyFogged, 0.72f)
            else -> TimeOfDayPalette.lerpColor(foggedBody, foggedEye, 0.28f)
        }
        val darkInkBase = if (isLightSurface) {
            TimeOfDayPalette.lerpColor(foggedBody, 0xFF0B1C28.toInt(), 0.74f)
        } else {
            TimeOfDayPalette.lerpColor(foggedBody, 0xFFEAFBFF.toInt(), if (plan == BodyPlan.ORCA || plan == BodyPlan.WHALE || plan == BodyPlan.RAY) 0.40f else 0.26f)
        }
        val outlineAlpha = ((222f * (1f - fogFactor * 0.38f)).toInt()).coerceIn(90, 240)
        val inkColor = (darkInkBase and 0x00FFFFFF) or (outlineAlpha shl 24)
        val finInkColor = (TimeOfDayPalette.lerpColor(darkInkBase, foggedAccent, 0.28f) and 0x00FFFFFF) or (outlineAlpha shl 24)
        val inkW = (lengthPx * 0.0115f).coerceIn(1.05f, 2.25f)

        val needWaterClip = waterSurfacePx > 0f && !allowAboveWater && (centerY - halfH * 2.4f) < waterSurfacePx
        if (needWaterClip) {
            canvas.save()
            canvas.clipRect(0f, waterSurfacePx, canvas.width.toFloat(), canvas.height.toFloat())
        }

        // Convert simulation yaw/pitch/turn to true 3D camera-space heading
        // Simulation convention: cosYaw = +X right / -X left; sinYaw = +deep / -toward glass!
        val pitchRad = (pitchDeg * (PI.toFloat() / 180f)) * (if (cosYaw >= 0f) 1f else -1f)
        val rollRad = (-turnCurve * 0.22f).coerceIn(-0.26f, 0.26f)

        when (plan) {
            BodyPlan.RAY -> drawVolumetric3DRay(
                canvas, centerX, centerY, lengthPx, halfH, marking,
                cosYaw, sinYaw, pitchRad, rollRad, animPhase,
                dorsalLitCol, foggedBody, bellyCol, foggedAccent, inkColor, inkW,
                localWaterBg, isLightSurface, isTrueBlackOled
            )
            BodyPlan.TURTLE -> drawVolumetric3DTurtle(
                canvas, centerX, centerY, lengthPx, halfH,
                cosYaw, sinYaw, pitchRad, rollRad, animPhase,
                dorsalLitCol, foggedBody, bellyCol, foggedAccent, foggedEye, inkColor, inkW,
                localWaterBg, isLightSurface, isTrueBlackOled
            )
            BodyPlan.SQUID -> drawVolumetric3DSquid(
                canvas, centerX, centerY, lengthPx, halfH,
                cosYaw, sinYaw, pitchRad, rollRad, animPhase,
                dorsalLitCol, foggedBody, foggedAccent, foggedEye, inkColor, inkW,
                localWaterBg, isLightSurface, isTrueBlackOled, isBatterySaver
            )
            BodyPlan.JELLYFISH -> drawSculpted3DJellyfish(
                canvas, centerX, centerY, halfL, halfH,
                dorsalLitCol, foggedBody, foggedAccent, foggedEye, inkColor, inkW,
                animPhase, fogFactor, isLightSurface, isTrueBlackOled, isBatterySaver
            )
            BodyPlan.CRAB -> drawSculptedCrab(
                canvas, centerX, centerY, lengthPx, halfH,
                dorsalLitCol, foggedBody, foggedAccent, foggedEye, inkColor, inkW,
                localWaterBg, animPhase, isChomping, isLightSurface, isTrueBlackOled
            )
            BodyPlan.SHRIMP -> drawSculptedShrimp(
                canvas, centerX, centerY, lengthPx, halfH, facingRight,
                dorsalLitCol, foggedBody, foggedAccent, foggedEye, inkColor, inkW,
                localWaterBg, animPhase, isLightSurface, isTrueBlackOled
            )
            BodyPlan.CONCH -> drawSculptedConch(
                canvas, centerX, centerY, lengthPx, halfH, facingRight,
                dorsalLitCol, foggedBody, foggedAccent, foggedEye, inkColor, inkW,
                localWaterBg, animPhase, isLightSurface, isTrueBlackOled
            )
            else -> drawVolumetric3DFish(
                canvas, centerX, centerY, lengthPx, halfH, plan, marking,
                cosYaw, sinYaw, pitchRad, rollRad, animPhase, turnCurve,
                dorsalLitCol, foggedBody, bellyCol, foggedAccent, foggedEye,
                inkColor, finInkColor, inkW, localWaterBg,
                isLightSurface, isTrueBlackOled, isBatterySaver, isChomping
            )
        }

        if (needWaterClip) {
            canvas.restore()
        }
    }

    // =========================================================================
    // 1. TRUE 360° VOLUMETRIC STYLIZED 3D FISH, SHARK, WHALE, DOLPHIN & ORCA
    // =========================================================================

    private fun drawVolumetric3DFish(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        lengthPx: Float,
        halfH: Float,
        plan: BodyPlan,
        marking: MarkingStyle,
        cosYaw: Float,
        sinYaw: Float,
        pitchRad: Float,
        rollRad: Float,
        animPhase: Float,
        turnCurve: Float,
        dorsalLitCol: Int,
        bodyCol: Int,
        bellyCol: Int,
        accentCol: Int,
        eyeCol: Int,
        inkCol: Int,
        finInkCol: Int,
        inkW: Float,
        localWaterBg: Int,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean,
        isBatterySaver: Boolean,
        isChomping: Boolean
    ) {
        val isBait = (plan == BodyPlan.BAITFISH)
        val isMammal = (plan == BodyPlan.WHALE || plan == BodyPlan.ORCA || plan == BodyPlan.DOLPHIN)
        val isShark = (plan == BodyPlan.SHARK)
        val isEel = (plan == BodyPlan.EEL)

        // Ultra-fast single-batch 3D Gouraud dart for tiny schooling BAITFISH (0 GL program switches, 0 VBO flushes!)
        if (isBait && canvas.isGlesBackend) {
            build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)
            val bodyLen = lengthPx * 0.78f
            val clampedC = turnCurve.coerceIn(-0.85f, 0.85f)
            val tailAlong = (0.48f - 1.38f) * bodyLen
            val tailBend = (clampedC * 0.25f * 1.15f + sin(animPhase - 4.2f) * 0.14f * 1.8f) * bodyLen
            val pedAlong = (0.48f - 0.96f) * bodyLen
            val pedBend = (clampedC * 0.25f * 0.44f + sin(animPhase - 2.9f) * 0.14f * 1.1f) * bodyLen
            val noseAlong = 0.46f * bodyLen
            val midAlong = 0.06f * bodyLen
            val midBend = (clampedC * 0.05f + sin(animPhase - 1.2f) * 0.04f) * bodyLen

            val nx = cx + bFx * noseAlong; val ny = cy + bFy * noseAlong
            val mx = cx + bFx * midAlong + bRx * midBend; val my = cy + bFy * midAlong + bRy * midBend
            val pedX = cx + bFx * pedAlong + bRx * pedBend; val pedY = cy + bFy * pedAlong + bRy * pedBend
            val tipX = cx + bFx * tailAlong + bRx * tailBend; val tipY = cy + bFy * tailAlong + bRy * tailBend
            val topX = mx + bUx * halfH; val topY = my + bUy * halfH
            val botX = mx - bUx * (halfH * 0.88f); val botY = my - bUy * (halfH * 0.88f)
            val tailSpan = halfH * 0.92f
            val fillTop = if (isTrueBlackOled) 0xFF000000.toInt() else (dorsalLitCol or (0xFF shl 24))
            val fillBot = if (isTrueBlackOled) 0xFF000000.toInt() else (bellyCol or (0xFF shl 24))
            val fillMid = if (isTrueBlackOled) 0xFF000000.toInt() else (bodyCol or (0xFF shl 24))
            val finCol = if (isTrueBlackOled) 0xFF000000.toInt() else ((TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.35f) and 0x00FFFFFF) or (185 shl 24))

            canvas.drawTriangleColor(pedX, pedY, tipX + bUx * tailSpan, tipY + bUy * tailSpan, tipX - bUx * tailSpan, tipY - bUy * tailSpan, finCol)
            canvas.drawQuadGrad(nx, ny, fillMid, topX, topY, fillTop, pedX, pedY, fillMid, mx, my, fillMid)
            canvas.drawQuadGrad(nx, ny, fillMid, mx, my, fillMid, pedX, pedY, fillMid, botX, botY, fillBot)
            canvas.drawLineColor(nx, ny, topX, topY, inkW * 0.82f, inkCol)
            canvas.drawLineColor(topX, topY, pedX, pedY, inkW * 0.82f, inkCol)
            canvas.drawLineColor(nx, ny, botX, botY, inkW * 0.78f, inkCol)
            canvas.drawLineColor(botX, botY, pedX, pedY, inkW * 0.78f, inkCol)
            return
        }

        // GPU-Native Fast Path for Reef Hero Fish (REEF_OVAL, REEF_TALL, PUFFER, LIONFISH):
        // Hardware 16-bit depth-buffered static 3D GPU mesh -> 0 CPU 96-vertex loops, 0 CPU backface masks, 0 CPU Painter's sorts!
        val isGpuReef = plan == BodyPlan.REEF_OVAL || plan == BodyPlan.REEF_TALL || plan == BodyPlan.PUFFER || plan == BodyPlan.LIONFISH
        val g3d = canvas.gles3d
        val gBatch = canvas.glesBatcher
        if (isGpuReef && g3d != null && gBatch != null && g3d.isReady) {
            build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)
            val bodyLen = lengthPx * (if (isBait) 0.78f else 0.76f)
            val clampedC = turnCurve.coerceIn(-0.85f, 0.85f)
            val wagAmp = when (plan) {
                BodyPlan.PUFFER -> 0.07f
                BodyPlan.REEF_TALL -> 0.11f
                else -> 0.14f
            }
            val widthRatio = when (plan) {
                BodyPlan.PUFFER -> 0.94f
                BodyPlan.REEF_TALL -> 0.40f
                BodyPlan.BAITFISH -> 0.46f
                else -> 0.58f
            }
            val darkCol = TimeOfDayPalette.lerpColor(bodyCol, 0xFF0A1C28.toInt(), 0.52f) or (0xFF shl 24)
            val goldCol = TimeOfDayPalette.lerpColor(accentCol, 0xFFFFD648.toInt(), 0.48f) or (0xFF shl 24)
            val bandLight = TimeOfDayPalette.lerpColor(eyeCol, 0xFFFFFFFF.toInt(), 0.55f) or (0xFF shl 24)
            val spId = when {
                isTrueBlackOled -> 13
                isBait -> 7
                marking == MarkingStyle.CLOWN_BANDS -> 8
                marking == MarkingStyle.IDOL_BANDS -> 9
                marking == MarkingStyle.TANG_MASK -> 10
                marking == MarkingStyle.ANGEL_STRIPES -> 11
                marking == MarkingStyle.KOI_PATCHES || marking == MarkingStyle.SPOTS || marking == MarkingStyle.MANDARIN_SWIRL -> 12
                else -> 7
            }
            val gpuAccent = when (spId) {
                8 -> bandLight
                9, 10 -> goldCol
                11, 12 -> accentCol or (0xFF shl 24)
                else -> bellyCol or (0xFF shl 24)
            }

            // Compute tail & fin depth ordering (0 allocations!)
            val tailAlong = (0.48f - 1.38f) * bodyLen
            val tailBend = (clampedC * 0.25f * 1.15f + sin(animPhase - 4.2f) * wagAmp * 1.8f) * bodyLen
            val pedAlong = (0.48f - 0.96f) * bodyLen
            val pedBend = (clampedC * 0.25f * 0.44f + sin(animPhase - 2.9f) * wagAmp * 1.1f) * bodyLen
            val pedX = cx + bFx * pedAlong + bRx * pedBend
            val pedY = cy + bFy * pedAlong + bRy * pedBend
            val tipX = cx + bFx * tailAlong + bRx * tailBend
            val tipY = cy + bFy * tailAlong + bRy * tailBend
            val tipZ = bFz * tailAlong + bRz * tailBend
            val headZ = bFz * (0.42f * bodyLen)
            val tailInFront = tipZ < headZ
            val tailSpan = halfH * (if (plan == BodyPlan.PUFFER) 0.58f else if (plan == BodyPlan.REEF_TALL) 0.85f else 0.92f)
            val finCol = if (isTrueBlackOled) 0xFF000000.toInt() else {
                val baseFin = if (marking == MarkingStyle.TANG_MASK || marking == MarkingStyle.IDOL_BANDS) goldCol else TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.52f)
                (baseFin and 0x00FFFFFF) or (205 shl 24)
            }

            if (!tailInFront) {
                emitGpuReefTail(canvas, plan == BodyPlan.REEF_TALL && !isBait, !isBait, pedX, pedY, tipX, tipY, tailSpan, finCol, finInkCol, inkW)
            }
            if (!isBait) {
                val dS = (0.48f - 0.24f) * bodyLen
                val dP = (0.48f - 0.46f) * bodyLen
                val dE = (0.48f - 0.72f) * bodyLen
                val dH = halfH * when {
                    marking == MarkingStyle.IDOL_BANDS -> 1.58f
                    plan == BodyPlan.LIONFISH -> 1.18f
                    plan == BodyPlan.REEF_TALL -> 0.88f
                    else -> 0.60f
                }
                val sweep = if (marking == MarkingStyle.IDOL_BANDS) lengthPx * 0.44f else lengthPx * 0.06f
                val dsX = cx + bFx * dS + bUx * (halfH * 0.76f)
                val dsY = cy + bFy * dS + bUy * (halfH * 0.76f)
                val daX = cx + bFx * (dP - sweep) + bUx * (halfH * 0.82f + dH)
                val daY = cy + bFy * (dP - sweep) + bUy * (halfH * 0.82f + dH)
                val deX = cx + bFx * dE + bUx * (halfH * 0.62f)
                val deY = cy + bFy * dE + bUy * (halfH * 0.62f)
                canvas.drawTriangleColor(dsX, dsY, daX, daY, deX, deY, finCol)
                canvas.drawLineColor(dsX, dsY, daX, daY, inkW * 0.88f, finInkCol)
                canvas.drawLineColor(daX, daY, deX, deY, inkW * 0.88f, finInkCol)
                if (plan == BodyPlan.LIONFISH) {
                    for (spIdx in 0..4) {
                        val frac = 0.20f + spIdx * 0.14f
                        val a0 = (0.48f - frac) * bodyLen
                        val spH = halfH * (1.28f - abs(spIdx - 2) * 0.16f)
                        val bx = cx + bFx * a0 + bUx * (halfH * 0.72f)
                        val by = cy + bFy * a0 + bUy * (halfH * 0.72f)
                        val tx = cx + bFx * (a0 - lengthPx * 0.07f) + bUx * (halfH * 0.72f + spH)
                        val ty = cy + bFy * (a0 - lengthPx * 0.07f) + bUy * (halfH * 0.72f + spH)
                        canvas.drawLineColor(bx, by, tx, ty, inkW * 0.95f, finInkCol)
                    }
                }
            }
            // Far pectoral behind GPU torso
            val farSide = if (bRz >= 0f) -1f else 1f
            if (!isBait) {
                emitGpuReefPectoral(canvas, cx, cy, bodyLen, lengthPx, halfH, widthRatio, plan == BodyPlan.LIONFISH, animPhase, farSide, false, finCol, finInkCol, localWaterBg, inkW, isTrueBlackOled)
            }

            g3d.drawMateTorsoGpu(
                batcher = gBatch,
                cx = cx, cy = cy,
                bodyLen = bodyLen,
                heightMul = (halfH / (bodyLen * 0.23f).coerceAtLeast(1f)).coerceIn(0.45f, 2.35f),
                widthMul = (halfH * widthRatio / (bodyLen * 0.13f).coerceAtLeast(1f)).coerceIn(0.32f, 1.95f),
                fx = bFx, fy = bFy, fz = bFz,
                ux = bUx, uy = bUy, uz = bUz,
                rx = bRx, ry = bRy, rz = bRz,
                turnCurve = clampedC, swimPhase = animPhase, wagAmp = wagAmp, flatBelly = 1.0f,
                speciesId = spId, alpha = 1.0f, outlinePx = inkW * (if (isBait) 0.85f else 1.05f),
                primaryCol = bodyCol or (0xFF shl 24),
                hiCol = dorsalLitCol or (0xFF shl 24),
                darkCol = darkCol,
                accentCol = gpuAccent,
                contourCol = inkCol
            )

            // Near pectoral + paired 3D cheek eyes + front tail over GPU torso!
            if (!isBait) {
                emitGpuReefPectoral(canvas, cx, cy, bodyLen, lengthPx, halfH, widthRatio, plan == BodyPlan.LIONFISH, animPhase, -farSide, true, finCol, finInkCol, localWaterBg, inkW, isTrueBlackOled)
                val eyeAlong = (0.48f - 0.14f) * bodyLen
                val eyeR = (halfH * 0.155f).coerceIn(1.8f, 5.2f)
                for (sIdx in 0..1) {
                    val side = if (sIdx == 0) -1f else 1f
                    if (bRz * side * 0.85f + bFz * 0.45f < -0.14f) continue
                    val ex = cx + bFx * eyeAlong + bRx * (side * halfH * widthRatio * 0.78f) + bUx * (halfH * 0.18f)
                    val ey = cy + bFy * eyeAlong + bRy * (side * halfH * widthRatio * 0.78f) + bUy * (halfH * 0.18f)
                    canvas.drawCircleColor(ex, ey, eyeR * 1.18f, inkCol)
                    canvas.drawCircleColor(ex, ey, eyeR, eyeCol)
                    canvas.drawCircleColor(ex, ey, eyeR * 0.56f, 0xFF07141F.toInt())
                    canvas.drawCircleColor(ex - eyeR * 0.25f, ey - eyeR * 0.25f, (eyeR * 0.28f).coerceAtLeast(0.75f), 0xFFFFFFFF.toInt())
                }
            }
            if (tailInFront) {
                emitGpuReefTail(canvas, plan == BodyPlan.REEF_TALL && !isBait, !isBait, pedX, pedY, tipX, tipY, tailSpan, finCol, finInkCol, inkW)
            }
            return
        }

        val isWhaleShark = (plan == BodyPlan.WHALE_SHARK)
        val isSharkLike = (plan == BodyPlan.SHARK || isWhaleShark)
        val isCoelacanth = (plan == BodyPlan.COELACANTH)
        val isBarracuda = (plan == BodyPlan.BARRACUDA)
        val isTuna = (plan == BodyPlan.TUNA)
        val isMahi = (plan == BodyPlan.MAHI_MAHI)
        val isMarlin = (plan == BodyPlan.SWORDFISH)
        val isBigHeroOrPred = isMammal || isSharkLike || isMarlin || isBarracuda || isTuna || isMahi || isCoelacanth || isEel

        val n = when {
            isBait -> 7
            isBatterySaver -> if (isBigHeroOrPred) 11 else 9
            isBigHeroOrPred -> 14
            else -> 12
        }
        curN = n
        val ring = if (isBait) 6 else 8
        val cosT = if (ring == 6) cos6 else cos8
        val sinT = if (ring == 6) sin6 else sin8
        val fov = (lengthPx * 2.85f).coerceAtLeast(220f)

        val maxW = halfH * when (plan) {
            BodyPlan.WHALE -> 1.18f
            BodyPlan.WHALE_SHARK -> 1.12f
            BodyPlan.ORCA -> 0.90f
            BodyPlan.DOLPHIN -> 0.80f
            BodyPlan.SHARK -> 0.82f
            BodyPlan.TUNA -> 0.78f
            BodyPlan.MAHI_MAHI -> 0.50f
            BodyPlan.BARRACUDA -> 0.54f
            BodyPlan.COELACANTH -> 0.80f
            BodyPlan.PUFFER -> 0.94f
            BodyPlan.REEF_TALL -> 0.38f
            BodyPlan.PELAGIC_FAST, BodyPlan.SWORDFISH -> 0.62f
            BodyPlan.EEL -> 0.72f
            BodyPlan.GOBY -> 0.72f
            BodyPlan.BAITFISH -> 0.46f
            else -> 0.58f
        }
        val tailStart = when (plan) {
            BodyPlan.EEL -> 0.95f
            BodyPlan.WHALE, BodyPlan.ORCA, BodyPlan.DOLPHIN -> 0.83f
            BodyPlan.SHARK, BodyPlan.WHALE_SHARK -> 0.76f
            BodyPlan.SWORDFISH, BodyPlan.TUNA, BodyPlan.BARRACUDA, BodyPlan.MAHI_MAHI -> 0.79f
            BodyPlan.COELACANTH -> 0.77f
            BodyPlan.PUFFER -> 0.78f
            else -> 0.73f
        }
        val waveFreq = when (plan) {
            BodyPlan.EEL -> 8.2f
            BodyPlan.WHALE -> 2.6f
            BodyPlan.ORCA -> 3.2f
            BodyPlan.DOLPHIN -> 3.6f
            BodyPlan.WHALE_SHARK -> 3.0f
            BodyPlan.SHARK, BodyPlan.BARRACUDA -> 4.1f
            BodyPlan.TUNA, BodyPlan.SWORDFISH -> 4.6f
            BodyPlan.PUFFER, BodyPlan.GOBY, BodyPlan.COELACANTH -> 2.8f
            else -> 4.3f
        }
        val waveAmp = when (plan) {
            BodyPlan.EEL -> lengthPx * 0.145f
            BodyPlan.PUFFER -> lengthPx * 0.055f
            BodyPlan.WHALE -> lengthPx * 0.085f
            BodyPlan.ORCA -> lengthPx * 0.095f
            BodyPlan.DOLPHIN -> lengthPx * 0.115f
            BodyPlan.WHALE_SHARK -> lengthPx * 0.085f
            BodyPlan.BARRACUDA -> lengthPx * 0.11f
            else -> lengthPx * 0.125f
        }

        // Build 3D camera-space basis (F = heading, R = right, U = dorsal up toward screen-top -Y)
        build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)

        // 1. Evaluate true 3D undulating & turning vertebrate spine
        val invNm1 = 1f / (n - 1).toFloat()
        val clampedCurve = turnCurve.coerceIn(-0.85f, 0.85f)
        for (i in 0 until n) {
            val s = i * invNm1
            nodeS[i] = s
            val along = (0.45f - s) * lengthPx
            val flexW = if (isEel) (0.18f + 0.82f * s) else (s * s)
            val flex = sin(animPhase - s * waveFreq) * flexW * waveAmp
            val bend = clampedCurve * (s * s) * lengthPx * 0.22f
            val latOff = if (isMammal) bend else (flex + bend)
            val vertOff = if (isMammal) flex else 0f

            nodePx[i] = bFx * along + bRx * latOff + bUx * vertOff
            nodePy[i] = bFy * along + bRy * latOff + bUy * vertOff
            nodePz[i] = bFz * along + bRz * latOff + bUz * vertOff

            evalFishProfile(plan, s, tailStart, halfH, maxW)
            nodeTopH[i] = profTopH
            nodeBotH[i] = profBotH
            nodeHalfW[i] = profHalfW
        }

        // Compute orthonormal local frames along the curved 3D spine
        for (i in 0 until n) {
            val iPrev = if (i > 0) i - 1 else 0
            val iNext = if (i < n - 1) i + 1 else n - 1
            var tx = nodePx[iPrev] - nodePx[iNext]
            var ty = nodePy[iPrev] - nodePy[iNext]
            var tz = nodePz[iPrev] - nodePz[iNext]
            val tl = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(0.001f)
            tx /= tl; ty /= tl; tz /= tl
            nodeTx[i] = tx; nodeTy[i] = ty; nodeTz[i] = tz

            // Local right L = T x U
            var lx = ty * bUz - tz * bUy
            var ly = tz * bUx - tx * bUz
            var lz = tx * bUy - ty * bUx
            val ll = sqrt(lx * lx + ly * ly + lz * lz).coerceAtLeast(0.001f)
            lx /= ll; ly /= ll; lz /= ll
            nodeLx[i] = lx; nodeLy[i] = ly; nodeLz[i] = lz

            // Local dorsal up U = L x T
            var ux = ly * tz - lz * ty
            var uy = lz * tx - lx * tz
            var uz = lx * ty - ly * tx
            val ul = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(0.001f)
            nodeUx[i] = ux / ul; nodeUy[i] = uy / ul; nodeUz[i] = uz / ul
        }

        // 2. Project all 3D elliptical cross-section rings
        for (i in 0 until n) {
            val baseOff = i * ring
            val px = nodePx[i]; val py = nodePy[i]; val pz = nodePz[i]
            val tH = nodeTopH[i]; val bH = nodeBotH[i]; val hW = nodeHalfW[i]
            val ux = nodeUx[i]; val uy = nodeUy[i]; val uz = nodeUz[i]
            val lx = nodeLx[i]; val ly = nodeLy[i]; val lz = nodeLz[i]
            for (k in 0 until ring) {
                val ca = cosT[k]
                val sa = sinT[k]
                val hRad = if (ca >= 0f) tH else bH
                val wx = px + ux * (ca * hRad) + lx * (sa * hW)
                val wy = py + uy * (ca * hRad) + ly * (sa * hW)
                val wz = pz + uz * (ca * hRad) + lz * (sa * hW)
                val ps = fov / (fov - wz).coerceAtLeast(40f)
                val idx = baseOff + k
                ringSx[idx] = cx + wx * ps
                ringSy[idx] = cy + wy * ps
                ringZ[idx] = wz
                ringNy[idx] = uy * ca + ly * sa
                ringNz[idx] = uz * ca + lz * sa
                ringCa[idx] = ca
            }
        }

        // 3. Backface culling mask (used for TRUE 3D silhouette ink edge detection!)
        for (i in 0 until n - 1) {
            val row0 = i * ring
            val row1 = (i + 1) * ring
            for (k in 0 until ring) {
                val kn = if (k + 1 < ring) k + 1 else 0
                val avgNz = (ringNz[row0 + k] + ringNz[row0 + kn] + ringNz[row1 + kn] + ringNz[row1 + k]) * 0.25f
                faceVis[row0 + k] = (avgNz >= -0.02f)
            }
        }

        primCount = 0

        // 4. Emit front-facing 3D skin quads with stylized botanical 3-step shading + crisp silhouette edges
        val hasHorizontalFlukes = isMammal
        val hasForkedTail = !isMammal && !isEel && !isCoelacanth && plan != BodyPlan.PUFFER && plan != BodyPlan.REEF_OVAL && plan != BodyPlan.GOBY
        val bodySegEnd = if (hasForkedTail || hasHorizontalFlukes || isCoelacanth) (n - 2) else (n - 1)
        val bandLightCol = TimeOfDayPalette.lerpColor(eyeCol, 0xFFFFFFFF.toInt(), 0.55f)
        val bandDarkCol = TimeOfDayPalette.lerpColor(bodyCol, 0xFF14202C.toInt(), 0.78f)
        val goldTailCol = TimeOfDayPalette.lerpColor(accentCol, 0xFFFFD648.toInt(), 0.45f)
        val orcaIvory = TimeOfDayPalette.lerpColor(0xFFF4F8FC.toInt(), localWaterBg, if (isLightSurface) 0.08f else 0.14f)

        for (i in 0 until bodySegEnd) {
            val row0 = i * ring
            val row1 = (i + 1) * ring
            val sMid = (nodeS[i] + nodeS[i + 1]) * 0.5f
            for (k in 0 until ring) {
                if (!faceVis[row0 + k]) continue
                val kn = if (k + 1 < ring) k + 1 else 0
                val kp = if (k > 0) k - 1 else ring - 1
                val i00 = row0 + k; val i01 = row0 + kn
                val i11 = row1 + kn; val i10 = row1 + k
                val avgZ = (ringZ[i00] + ringZ[i01] + ringZ[i11] + ringZ[i10]) * 0.25f
                val avgNy = (ringNy[i00] + ringNy[i01] + ringNy[i11] + ringNy[i10]) * 0.25f
                val avgNz = (ringNz[i00] + ringNz[i01] + ringNz[i11] + ringNz[i10]) * 0.25f
                val avgCa = (ringCa[i00] + ringCa[i01] + ringCa[i11] + ringCa[i10]) * 0.25f

                // Species-specific 3D surface markings (wraps around the cylindrical body seamlessly!)
                var segBase = bodyCol
                var segDorsal = dorsalLitCol
                var segBelly = bellyCol
                var isBandEdge = false

                when {
                    plan == BodyPlan.ORCA -> {
                        // Crisp high-contrast killer whale livery: jet black back + snow-white chin/belly & rising rear flank lobe + misty grey saddle!
                        if (avgCa < -0.22f && sMid < 0.74f) {
                            segBase = orcaIvory; segDorsal = orcaIvory; segBelly = orcaIvory
                        } else if (sMid in 0.52f..0.72f && avgCa in -0.25f..0.22f) {
                            // Sweeping white flank patch curving up toward the peduncle!
                            segBase = orcaIvory; segDorsal = orcaIvory; segBelly = orcaIvory
                        } else if (sMid in 0.44f..0.56f && avgCa > 0.25f) {
                            // Soft misty-grey Orca saddle patch right behind the towering dorsal fin!
                            segBase = TimeOfDayPalette.lerpColor(bodyCol, orcaIvory, 0.36f)
                            segDorsal = TimeOfDayPalette.lerpColor(bodyCol, orcaIvory, 0.46f)
                        } else {
                            // Keep upper flanks glossy deep obsidian (don't wash into belly color!)
                            segBelly = bodyCol
                        }
                    }
                    plan == BodyPlan.MAHI_MAHI -> {
                        // Vibrant emerald-turquoise upper back transitioning cleanly into sunlit golden-yellow flanks!
                        if (avgCa < 0.12f) {
                            segBase = accentCol
                            segDorsal = TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.55f)
                            segBelly = bellyCol
                        }
                    }
                    plan == BodyPlan.TUNA -> {
                        // Deep metallic navy-steel dorsal cape + gleaming chrome-silver flanks & belly!
                        if (avgCa < 0.15f) {
                            segBase = bellyCol
                            segDorsal = TimeOfDayPalette.lerpColor(bodyCol, bellyCol, 0.55f)
                        }
                    }
                    plan == BodyPlan.BARRACUDA -> {
                        // Gleaming gunmetal-silver pike body with crisp dark dorsal cap & bright silver lower flanks!
                        if (avgCa < -0.05f) {
                            segBase = bellyCol
                        }
                    }
                    plan == BodyPlan.WHALE -> {
                        // Deep slate-indigo upper body + pale pleated ventral throat pouch!
                        if (avgCa < -0.24f && sMid < 0.54f) {
                            segBase = accentCol; segBelly = bellyCol
                        }
                    }
                    marking == MarkingStyle.CLOWN_BANDS -> {
                        if ((sMid in 0.20f..0.31f) || (sMid in 0.46f..0.57f) || (sMid in 0.70f..0.78f)) {
                            segBase = bandLightCol; segDorsal = bandLightCol; segBelly = TimeOfDayPalette.lerpColor(bandLightCol, localWaterBg, 0.28f)
                            isBandEdge = true
                        }
                    }
                    marking == MarkingStyle.IDOL_BANDS -> {
                        when {
                            sMid in 0.14f..0.34f || sMid in 0.55f..0.72f -> {
                                segBase = bandDarkCol; segDorsal = bandDarkCol; segBelly = bandDarkCol
                            }
                            sMid in 0.34f..0.55f -> {
                                segBase = goldTailCol; segDorsal = TimeOfDayPalette.lerpColor(goldTailCol, 0xFFFFFFFF.toInt(), 0.25f); segBelly = accentCol
                            }
                        }
                    }
                    marking == MarkingStyle.TANG_MASK -> {
                        if (sMid > 0.72f) {
                            segBase = goldTailCol; segDorsal = TimeOfDayPalette.lerpColor(goldTailCol, 0xFFFFFFFF.toInt(), 0.25f); segBelly = accentCol
                        } else if (sMid in 0.28f..0.64f && avgCa > -0.10f) {
                            segBase = bandDarkCol; segDorsal = bandDarkCol; segBelly = bodyCol
                        }
                    }
                    marking == MarkingStyle.ANGEL_STRIPES -> {
                        if (k % 2 == 0 && sMid in 0.18f..0.72f) {
                            segBase = TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.55f)
                        }
                    }
                    marking == MarkingStyle.KOI_PATCHES -> {
                        if (((sMid in 0.16f..0.38f && avgCa > 0.05f) || (sMid in 0.52f..0.68f && avgCa > 0.15f))) {
                            segBase = accentCol; segDorsal = TimeOfDayPalette.lerpColor(accentCol, 0xFFFFFFFF.toInt(), 0.28f)
                        }
                    }
                    marking == MarkingStyle.MANDARIN_SWIRL -> {
                        if ((i + k) % 3 == 0 && sMid in 0.16f..0.74f) {
                            segBase = accentCol
                        }
                    }
                    marking == MarkingStyle.SPOTS && !isWhaleShark && !isCoelacanth && !isEel -> {
                        if (avgCa > 0.15f && (i * 3 + k) % 5 == 0 && sMid in 0.18f..0.70f) {
                            segBase = TimeOfDayPalette.lerpColor(bodyCol, eyeCol, 0.45f)
                        }
                    }
                }

                val fill = computeStylizedFill(
                    segBase, segDorsal, segBelly, avgCa, avgNy, avgNz, avgZ, lengthPx,
                    localWaterBg, isLightSurface, isTrueBlackOled
                )

                var flags = 0
                if (!faceVis[row0 + kp]) flags = flags or FLAG_SIL_LEFT
                if (!faceVis[row0 + kn]) flags = flags or FLAG_SIL_RIGHT
                if (i == bodySegEnd - 1 && !hasForkedTail && !hasHorizontalFlukes && !isCoelacanth) flags = flags or FLAG_SIL_TAIL
                if (i == 0 && nodeTz[0] < 0.20f) flags = flags or FLAG_SIL_NOSE
                if (!isTrueBlackOled && k == 0 && i in 1..(bodySegEnd - 2) && avgNy < -0.45f && !isBait && plan != BodyPlan.ORCA) {
                    flags = flags or FLAG_DORSAL_GLINT
                }
                if (isBandEdge && !isTrueBlackOled && !isBait) {
                    flags = flags or FLAG_BAND_RIM
                }

                pushQuad(
                    avgZ,
                    ringSx[i00], ringSy[i00],
                    ringSx[i01], ringSy[i01],
                    ringSx[i11], ringSy[i11],
                    ringSx[i10], ringSy[i10],
                    fill, inkCol, inkW, flags
                )
            }
        }

        // 5A. TRUE SCULPTED 3D HORIZONTAL TAIL FLUKES (Humpback Whale, Orca, Bottlenose Dolphin!)
        if (hasHorizontalFlukes) {
            val iBase = n - 2
            val iTip = n - 1
            val flukeSpan = lengthPx * when (plan) {
                BodyPlan.WHALE -> 0.28f
                BodyPlan.ORCA -> 0.22f
                else -> 0.185f
            }
            val flukeSweep = lengthPx * when (plan) {
                BodyPlan.WHALE -> 0.085f
                BodyPlan.ORCA -> 0.075f
                else -> 0.068f
            }
            val notchFwd = lengthPx * 0.028f
            val flukeFill = computeStylizedFill(
                if (plan == BodyPlan.ORCA) bodyCol else TimeOfDayPalette.lerpColor(bodyCol, dorsalLitCol, 0.16f),
                dorsalLitCol, bellyCol, 0.20f, -0.35f, 0.72f, nodePz[iTip], lengthPx,
                localWaterBg, isLightSurface, isTrueBlackOled
            )
            project3D(cx, cy, fov, nodePx[iBase], nodePy[iBase], nodePz[iBase])
            val pbX = projOutX; val pbY = projOutY; val pbZ = projOutZ
            // Central crisp V-notch at trailing midpoint
            project3D(cx, cy, fov,
                nodePx[iTip] + nodeTx[iTip] * notchFwd,
                nodePy[iTip] + nodeTy[iTip] * notchFwd,
                nodePz[iTip] + nodeTz[iTip] * notchFwd
            )
            val ntX = projOutX; val ntY = projOutY; val ntZ = projOutZ

            for (sIdx in 0..1) {
                val side = if (sIdx == 0) -1f else 1f
                // Leading shoulder curve
                project3D(cx, cy, fov,
                    nodePx[iBase] + nodeLx[iBase] * (side * flukeSpan * 0.56f) - nodeTx[iBase] * (flukeSweep * 0.32f),
                    nodePy[iBase] + nodeLy[iBase] * (side * flukeSpan * 0.56f) - nodeTy[iBase] * (flukeSweep * 0.32f),
                    nodePz[iBase] + nodeLz[iBase] * (side * flukeSpan * 0.56f) - nodeTz[iBase] * (flukeSweep * 0.32f)
                )
                val shX = projOutX; val shY = projOutY; val shZ = projOutZ
                // Swept wingtip of the fluke
                project3D(cx, cy, fov,
                    nodePx[iTip] + nodeLx[iTip] * (side * flukeSpan) - nodeTx[iTip] * flukeSweep,
                    nodePy[iTip] + nodeLy[iTip] * (side * flukeSpan) - nodeTy[iTip] * flukeSweep,
                    nodePz[iTip] + nodeLz[iTip] * (side * flukeSpan) - nodeTz[iTip] * flukeSweep
                )
                val tpX = projOutX; val tpY = projOutY; val tpZ = projOutZ
                // Trailing inner lobe curve
                project3D(cx, cy, fov,
                    nodePx[iTip] + nodeLx[iTip] * (side * flukeSpan * 0.44f) - nodeTx[iTip] * (flukeSweep * 0.30f),
                    nodePy[iTip] + nodeLy[iTip] * (side * flukeSpan * 0.44f) - nodeTy[iTip] * (flukeSweep * 0.30f),
                    nodePz[iTip] + nodeLz[iTip] * (side * flukeSpan * 0.44f) - nodeTz[iTip] * (flukeSweep * 0.30f)
                )
                val trX = projOutX; val trY = projOutY; val trZ = projOutZ

                val zIn = (pbZ + shZ + trZ + ntZ) * 0.25f
                pushQuad(zIn, pbX, pbY, shX, shY, trX, trY, ntX, ntY, flukeFill, inkCol, inkW * 0.92f, FLAG_SIL_NOSE or FLAG_SIL_TAIL)
                pushTri((shZ + tpZ + trZ) / 3f, shX, shY, tpX, tpY, trX, trY, flukeFill, inkCol, inkW * 0.92f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
            }
        }

        // 5B. PREHISTORIC 3-LOBED (TRILOBED) COELACANTH TAIL!
        if (isCoelacanth) {
            val iBase = n - 2
            val iTip = n - 1
            val tFill = computeStylizedFill(bodyCol, dorsalLitCol, bellyCol, 0.1f, -0.3f, 0.7f, nodePz[iTip], lengthPx, localWaterBg, isLightSurface, isTrueBlackOled)
            project3D(cx, cy, fov, nodePx[iBase] + nodeUx[iBase] * nodeTopH[iBase] * 1.1f, nodePy[iBase] + nodeUy[iBase] * nodeTopH[iBase] * 1.1f, nodePz[iBase] + nodeUz[iBase] * nodeTopH[iBase] * 1.1f)
            val btX = projOutX; val btY = projOutY; val btZ = projOutZ
            project3D(cx, cy, fov, nodePx[iBase] - nodeUx[iBase] * nodeBotH[iBase] * 1.1f, nodePy[iBase] - nodeUy[iBase] * nodeBotH[iBase] * 1.1f, nodePz[iBase] - nodeUz[iBase] * nodeBotH[iBase] * 1.1f)
            val bbX = projOutX; val bbY = projOutY; val bbZ = projOutZ
            project3D(cx, cy, fov, nodePx[iTip] + nodeUx[iTip] * (halfH * 0.92f), nodePy[iTip] + nodeUy[iTip] * (halfH * 0.92f), nodePz[iTip] + nodeUz[iTip] * (halfH * 0.92f))
            val utX = projOutX; val utY = projOutY; val utZ = projOutZ
            project3D(cx, cy, fov, nodePx[iTip] - nodeUx[iTip] * (halfH * 0.92f), nodePy[iTip] - nodeUy[iTip] * (halfH * 0.92f), nodePz[iTip] - nodeUz[iTip] * (halfH * 0.92f))
            val ltX = projOutX; val ltY = projOutY; val ltZ = projOutZ
            project3D(cx, cy, fov, nodePx[iTip] - nodeTx[iTip] * (lengthPx * 0.085f), nodePy[iTip] - nodeTy[iTip] * (lengthPx * 0.085f), nodePz[iTip] - nodeTz[iTip] * (lengthPx * 0.085f))
            val midTipX = projOutX; val midTipY = projOutY; val midTipZ = projOutZ
            project3D(cx, cy, fov, nodePx[iTip] + nodeUx[iTip] * (halfH * 0.24f), nodePy[iTip] + nodeUy[iTip] * (halfH * 0.24f), nodePz[iTip] + nodeUz[iTip] * (halfH * 0.24f))
            val mTopX = projOutX; val mTopY = projOutY
            project3D(cx, cy, fov, nodePx[iTip] - nodeUx[iTip] * (halfH * 0.24f), nodePy[iTip] - nodeUy[iTip] * (halfH * 0.24f), nodePz[iTip] - nodeUz[iTip] * (halfH * 0.24f))
            val mBotX = projOutX; val mBotY = projOutY

            pushQuad((btZ + utZ + ltZ + bbZ) * 0.25f, btX, btY, utX, utY, ltX, ltY, bbX, bbY, tFill, inkCol, inkW * 0.92f, FLAG_SIL_NOSE or FLAG_SIL_RIGHT or FLAG_SIL_TAIL)
            // Iconic central third epicaudal tuft lobe!
            pushTri(midTipZ + 0.5f, mTopX, mTopY, midTipX, midTipY, mBotX, mBotY, tFill, inkCol, inkW * 0.88f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
        }

        // 5C. CRISP 3D FORKED / HETEROCERCAL SHARK / CRESCENT SICKLE CAUDAL TAIL!
        if (hasForkedTail) {
            val iBase = n - 2
            val iTip = n - 1
            val notchDepth = when (plan) {
                BodyPlan.SWORDFISH, BodyPlan.TUNA -> lengthPx * 0.115f
                BodyPlan.BARRACUDA, BodyPlan.MAHI_MAHI, BodyPlan.PELAGIC_FAST -> lengthPx * 0.105f
                BodyPlan.SHARK, BodyPlan.WHALE_SHARK -> lengthPx * 0.095f
                else -> lengthPx * 0.055f
            }
            val upperSweepBack = when (plan) {
                BodyPlan.SHARK -> lengthPx * 0.095f
                BodyPlan.WHALE_SHARK -> lengthPx * 0.070f
                BodyPlan.SWORDFISH, BodyPlan.TUNA, BodyPlan.MAHI_MAHI -> lengthPx * 0.065f
                else -> 0f
            }
            val lowerSweepBack = when (plan) {
                BodyPlan.SWORDFISH, BodyPlan.TUNA, BodyPlan.MAHI_MAHI -> lengthPx * 0.055f
                else -> 0f
            }
            val tailBaseCol = when {
                marking == MarkingStyle.TANG_MASK -> goldTailCol
                isShark || isWhaleShark || isMarlin -> bodyCol
                isTuna -> TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.32f)
                else -> accentCol
            }
            val tailFill = computeStylizedFill(
                tailBaseCol, dorsalLitCol, bellyCol, 0.12f, -0.32f, 0.72f, nodePz[iTip], lengthPx,
                localWaterBg, isLightSurface, isTrueBlackOled
            )
            project3D(cx, cy, fov, nodePx[iBase] + nodeUx[iBase] * nodeTopH[iBase], nodePy[iBase] + nodeUy[iBase] * nodeTopH[iBase], nodePz[iBase] + nodeUz[iBase] * nodeTopH[iBase])
            val btX = projOutX; val btY = projOutY; val btZ = projOutZ
            project3D(cx, cy, fov, nodePx[iBase] - nodeUx[iBase] * nodeBotH[iBase], nodePy[iBase] - nodeUy[iBase] * nodeBotH[iBase], nodePz[iBase] - nodeUz[iBase] * nodeBotH[iBase])
            val bbX = projOutX; val bbY = projOutY; val bbZ = projOutZ
            project3D(cx, cy, fov, nodePx[iTip] + nodeTx[iTip] * notchDepth, nodePy[iTip] + nodeTy[iTip] * notchDepth, nodePz[iTip] + nodeTz[iTip] * notchDepth)
            val ntX = projOutX; val ntY = projOutY; val ntZ = projOutZ
            project3D(cx, cy, fov,
                nodePx[iTip] + nodeUx[iTip] * nodeTopH[iTip] - nodeTx[iTip] * upperSweepBack,
                nodePy[iTip] + nodeUy[iTip] * nodeTopH[iTip] - nodeTy[iTip] * upperSweepBack,
                nodePz[iTip] + nodeUz[iTip] * nodeTopH[iTip] - nodeTz[iTip] * upperSweepBack
            )
            val utX = projOutX; val utY = projOutY; val utZ = projOutZ
            project3D(cx, cy, fov,
                nodePx[iTip] - nodeUx[iTip] * nodeBotH[iTip] - nodeTx[iTip] * lowerSweepBack,
                nodePy[iTip] - nodeUy[iTip] * nodeBotH[iTip] - nodeTy[iTip] * lowerSweepBack,
                nodePz[iTip] - nodeUz[iTip] * nodeBotH[iTip] - nodeTz[iTip] * lowerSweepBack
            )
            val ltX = projOutX; val ltY = projOutY; val ltZ = projOutZ

            val zUp = (btZ + utZ + ntZ) / 3f
            val zMid = (btZ + bbZ + ntZ) / 3f
            val zLo = (bbZ + ltZ + ntZ) / 3f
            pushTri(zUp, btX, btY, utX, utY, ntX, ntY, tailFill, finInkCol, inkW * 0.92f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
            pushTri(zMid, btX, btY, ntX, ntY, bbX, bbY, tailFill, 0, 0f, 0)
            pushTri(zLo, bbX, bbY, ntX, ntY, ltX, ltY, tailFill, finInkCol, inkW * 0.92f, FLAG_TRI_EDGE12 or FLAG_TRI_EDGE20)

            // Crisp Blacktip Reef Shark dark upper tail tip accent!
            if (isShark && !isTrueBlackOled) {
                val tipFill = TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.16f) or (0xFF shl 24)
                val uMidX = btX + (utX - btX) * 0.68f; val uMidY = btY + (utY - btY) * 0.68f
                val tMidX = ntX + (utX - ntX) * 0.64f; val tMidY = ntY + (utY - ntY) * 0.64f
                pushTri(zUp + 0.6f, uMidX, uMidY, utX, utY, tMidX, tMidY, tipFill, finInkCol, inkW * 0.72f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
            }
        }

        // 6. Snout Cap (species-true nose geometry: blunt rounded for Orca/Whale/WhaleShark/Mahi, sleek pointed for Shark/Dolphin/Marlin/Barracuda!)
        if (nodeTz[0] > -0.15f) {
            val noseFill = computeStylizedFill(
                bodyCol, dorsalLitCol, bellyCol, 0.25f, -0.35f, 0.92f, nodePz[0], lengthPx,
                localWaterBg, isLightSurface, isTrueBlackOled
            )
            val noseExt = lengthPx * when (plan) {
                BodyPlan.ORCA, BodyPlan.WHALE_SHARK, BodyPlan.MAHI_MAHI -> 0.022f
                BodyPlan.WHALE -> 0.032f
                BodyPlan.BARRACUDA, BodyPlan.SHARK -> 0.068f
                BodyPlan.DOLPHIN -> 0.052f
                else -> 0.045f
            }
            project3D(cx, cy, fov, nodePx[0] + nodeTx[0] * noseExt, nodePy[0] + nodeTy[0] * noseExt, nodePz[0] + nodeTz[0] * noseExt)
            val nx = projOutX; val ny = projOutY; val nz = projOutZ
            for (k in 0 until ring) {
                val kn = if (k + 1 < ring) k + 1 else 0
                pushTri(nz + 0.5f, nx, ny, ringSx[k], ringSy[k], ringSx[kn], ringSy[kn], noseFill, inkCol, inkW * 0.85f, FLAG_TRI_EDGE12)
            }
        }

        // 7. SCULPTED 3D MARLIN / SWORDFISH SPEAR BILL + LOWER JAW!
        if (isMarlin) {
            val billLen = lengthPx * 0.34f
            val baseUp = nodeTopH[0] * 0.55f
            val baseDn = nodeBotH[0] * 0.32f
            val billFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(dorsalLitCol, 0xFFBFDDF2.toInt(), 0.45f) or (0xFF shl 24))
            project3D(cx, cy, fov, nodePx[0] + nodeUx[0] * baseUp, nodePy[0] + nodeUy[0] * baseUp, nodePz[0] + nodeUz[0] * baseUp)
            val buX = projOutX; val buY = projOutY; val buZ = projOutZ
            project3D(cx, cy, fov, nodePx[0] - nodeUx[0] * baseDn, nodePy[0] - nodeUy[0] * baseDn, nodePz[0] - nodeUz[0] * baseDn)
            val bdX = projOutX; val bdY = projOutY; val bdZ = projOutZ
            project3D(cx, cy, fov,
                nodePx[0] + nodeTx[0] * billLen + nodeUx[0] * (baseUp * 0.18f),
                nodePy[0] + nodeTy[0] * billLen + nodeUy[0] * (baseUp * 0.18f),
                nodePz[0] + nodeTz[0] * billLen + nodeUz[0] * (baseUp * 0.18f)
            )
            val tipX = projOutX; val tipY = projOutY; val tipZ = projOutZ
            pushTri((buZ + bdZ + tipZ) / 3f + 2f, buX, buY, tipX, tipY, bdX, bdY, billFill, inkCol, inkW * 0.95f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
            // Shorter pointed lower marlin jaw!
            val ljLen = lengthPx * 0.10f
            val jawDrop = if (isChomping) halfH * 0.28f else halfH * 0.08f
            project3D(cx, cy, fov,
                nodePx[0] + nodeTx[0] * ljLen - nodeUx[0] * (baseDn + jawDrop),
                nodePy[0] + nodeTy[0] * ljLen - nodeUy[0] * (baseDn + jawDrop),
                nodePz[0] + nodeTz[0] * ljLen - nodeUz[0] * (baseDn + jawDrop)
            )
            pushLine((bdZ + projOutZ) * 0.5f + 2.2f, bdX, bdY, projOutX, projOutY, inkCol, inkW * 1.05f)
        }

        // 7B. PREDATOR JAWS (Barracuda jutting underbite, Shark ventral crescent jaw, Moray Eel gaping reptilian jaw!)
        val sideSign = if (bRz >= 0f) 1f else -1f
        if (isBarracuda || isShark || (isEel && marking == MarkingStyle.SPOTS)) {
            val jawOpen = if (isChomping) 1.0f else 0.18f
            val mouthCol = if (isChomping && !isTrueBlackOled) 0xFF7D222B.toInt() else (0xFF0E1B26.toInt())
            if (isBarracuda) {
                // Iconic jutting lower pike jaw extending slightly past upper snout!
                val jBaseI = 1
                project3D(cx, cy, fov, nodePx[jBaseI] - nodeUx[jBaseI] * nodeBotH[jBaseI] * 0.65f, nodePy[jBaseI] - nodeUy[jBaseI] * nodeBotH[jBaseI] * 0.65f, nodePz[jBaseI] - nodeUz[jBaseI] * nodeBotH[jBaseI] * 0.65f)
                val j0x = projOutX; val j0y = projOutY; val j0z = projOutZ
                project3D(cx, cy, fov,
                    nodePx[0] + nodeTx[0] * (lengthPx * 0.095f) - nodeUx[0] * (halfH * (0.14f + 0.48f * jawOpen)),
                    nodePy[0] + nodeTy[0] * (lengthPx * 0.095f) - nodeUy[0] * (halfH * (0.14f + 0.48f * jawOpen)),
                    nodePz[0] + nodeTz[0] * (lengthPx * 0.095f) - nodeUz[0] * (halfH * (0.14f + 0.48f * jawOpen))
                )
                val j1x = projOutX; val j1y = projOutY; val j1z = projOutZ
                if (isChomping) {
                    project3D(cx, cy, fov, nodePx[0] + nodeTx[0] * (lengthPx * 0.068f), nodePy[0] + nodeTy[0] * (lengthPx * 0.068f), nodePz[0] + nodeTz[0] * (lengthPx * 0.068f))
                    pushTri((j0z + j1z + projOutZ) / 3f + 2.5f, j0x, j0y, projOutX, projOutY, j1x, j1y, mouthCol, inkCol, inkW * 0.8f, FLAG_TRI_EDGE12 or FLAG_TRI_EDGE20)
                } else {
                    pushLine((j0z + j1z) * 0.5f + 3f, j0x, j0y, j1x, j1y, inkCol, inkW * 1.15f)
                }
            } else if (isShark && abs(bRz) > 0.22f) {
                // Underslung ventral crescent shark jaw set back beneath overhanging snout!
                val mI = 1
                val mx = nodePx[mI] + nodeLx[mI] * (sideSign * nodeHalfW[mI] * 0.90f)
                val my = nodePy[mI] + nodeLy[mI] * (sideSign * nodeHalfW[mI] * 0.90f)
                val mz = nodePz[mI] + nodeLz[mI] * (sideSign * nodeHalfW[mI] * 0.90f)
                project3D(cx, cy, fov, mx + nodeTx[mI] * (lengthPx * 0.032f) - nodeUx[mI] * (nodeBotH[mI] * 0.38f), my + nodeTy[mI] * (lengthPx * 0.032f) - nodeUy[mI] * (nodeBotH[mI] * 0.38f), mz + nodeTz[mI] * (lengthPx * 0.032f) - nodeUz[mI] * (nodeBotH[mI] * 0.38f))
                val m0x = projOutX; val m0y = projOutY; val m0z = projOutZ
                project3D(cx, cy, fov, mx - nodeTx[mI] * (lengthPx * 0.038f) - nodeUx[mI] * (nodeBotH[mI] * (0.48f + 0.36f * jawOpen)), my - nodeTy[mI] * (lengthPx * 0.038f) - nodeUy[mI] * (nodeBotH[mI] * (0.48f + 0.36f * jawOpen)), mz - nodeTz[mI] * (lengthPx * 0.038f) - nodeUz[mI] * (nodeBotH[mI] * (0.48f + 0.36f * jawOpen)))
                val m1x = projOutX; val m1y = projOutY; val m1z = projOutZ
                if (isChomping) {
                    project3D(cx, cy, fov, mx - nodeTx[mI] * (lengthPx * 0.024f) - nodeUx[mI] * (nodeBotH[mI] * 0.96f), my - nodeTy[mI] * (lengthPx * 0.024f) - nodeUy[mI] * (nodeBotH[mI] * 0.96f), mz - nodeTz[mI] * (lengthPx * 0.024f) - nodeUz[mI] * (nodeBotH[mI] * 0.96f))
                    pushTri((m0z + m1z + projOutZ) / 3f + 4f, m0x, m0y, m1x, m1y, projOutX, projOutY, mouthCol, inkCol, inkW * 0.85f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE20)
                } else {
                    pushLine((m0z + m1z) * 0.5f + 4f, m0x, m0y, m1x, m1y, inkCol, inkW * 0.95f)
                }
            } else if (isEel) {
                // Moray Eel gaping reptilian lower jaw!
                val mDrop = halfH * (0.55f + 0.80f * jawOpen)
                project3D(cx, cy, fov, nodePx[1] - nodeUx[1] * nodeBotH[1] * 0.5f, nodePy[1] - nodeUy[1] * nodeBotH[1] * 0.5f, nodePz[1] - nodeUz[1] * nodeBotH[1] * 0.5f)
                val e0x = projOutX; val e0y = projOutY; val e0z = projOutZ
                project3D(cx, cy, fov, nodePx[0] + nodeTx[0] * (lengthPx * 0.055f), nodePy[0] + nodeTy[0] * (lengthPx * 0.055f), nodePz[0] + nodeTz[0] * (lengthPx * 0.055f))
                val euX = projOutX; val euY = projOutY; val euZ = projOutZ
                project3D(cx, cy, fov,
                    nodePx[0] + nodeTx[0] * (lengthPx * 0.050f) - nodeUx[0] * mDrop,
                    nodePy[0] + nodeTy[0] * (lengthPx * 0.050f) - nodeUy[0] * mDrop,
                    nodePz[0] + nodeTz[0] * (lengthPx * 0.050f) - nodeUz[0] * mDrop
                )
                val elX = projOutX; val elY = projOutY; val elZ = projOutZ
                pushTri((e0z + euZ + elZ) / 3f + 3f, e0x, e0y, euX, euY, elX, elY, mouthCol, inkCol, inkW * 0.90f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE20)
            }
        }

        // 8. CLEAN ANATOMICAL SURFACE DETAILS & ICONIC 3D SPECIES MARKINGS (ZERO ASCII!)
        val detailCol = if (isTrueBlackOled) inkCol else ((if (isLightSurface) 0xFF0E2230.toInt() else 0xFF091924.toInt()) and 0x00FFFFFF) or (128 shl 24)

        // 8A. ORCA ICONIC CRISP SLANTED WHITE OVAL CHEEK EYE-PATCH (sculpted 3D oval overlay, zero jagged grid blocks!)
        if (plan == BodyPlan.ORCA && !isTrueBlackOled) {
            val epI = 2
            val epFill = orcaIvory or (0xFF shl 24)
            for (sIdx in 0..1) {
                val side = if (sIdx == 0) -1f else 1f
                if (nodeLz[epI] * side * 0.85f + nodeTz[epI] * 0.30f < -0.10f) continue
                val cx3 = nodePx[epI] + nodeLx[epI] * (side * nodeHalfW[epI] * 1.03f) + nodeUx[epI] * (nodeTopH[epI] * 0.14f) - nodeTx[epI] * (lengthPx * 0.015f)
                val cy3 = nodePy[epI] + nodeLy[epI] * (side * nodeHalfW[epI] * 1.03f) + nodeUy[epI] * (nodeTopH[epI] * 0.14f) - nodeTy[epI] * (lengthPx * 0.015f)
                val cz3 = nodePz[epI] + nodeLz[epI] * (side * nodeHalfW[epI] * 1.03f) + nodeUz[epI] * (nodeTopH[epI] * 0.14f) - nodeTz[epI] * (lengthPx * 0.015f)
                val rxL = lengthPx * 0.062f
                val ryH = halfH * 0.18f
                project3D(cx, cy, fov, cx3 + nodeTx[epI] * rxL - nodeUx[epI] * (ryH * 0.25f), cy3 + nodeTy[epI] * rxL - nodeUy[epI] * (ryH * 0.25f), cz3 + nodeTz[epI] * rxL - nodeUz[epI] * (ryH * 0.25f))
                val p0x = projOutX; val p0y = projOutY; val p0z = projOutZ
                project3D(cx, cy, fov, cx3 + nodeUx[epI] * ryH, cy3 + nodeUy[epI] * ryH, cz3 + nodeUz[epI] * ryH)
                val p1x = projOutX; val p1y = projOutY; val p1z = projOutZ
                project3D(cx, cy, fov, cx3 - nodeTx[epI] * rxL + nodeUx[epI] * (ryH * 0.30f), cy3 - nodeTy[epI] * rxL + nodeUy[epI] * (ryH * 0.30f), cz3 - nodeTz[epI] * rxL + nodeUz[epI] * (ryH * 0.30f))
                val p2x = projOutX; val p2y = projOutY; val p2z = projOutZ
                project3D(cx, cy, fov, cx3 - nodeUx[epI] * ryH, cy3 - nodeUy[epI] * ryH, cz3 - nodeUz[epI] * ryH)
                val p3x = projOutX; val p3y = projOutY; val p3z = projOutZ
                pushQuad((p0z + p1z + p2z + p3z) * 0.25f + 4.5f, p0x, p0y, p1x, p1y, p2x, p2y, p3x, p3y, epFill, 0, 0f, 0)
            }
        }

        // 8B. WHALE SHARK LUMINOUS CHECKERBOARD SPOTS & DORSAL RIDGES!
        if (isWhaleShark && !isTrueBlackOled) {
            val spotCol = (TimeOfDayPalette.lerpColor(accentCol, 0xFFFFFFFF.toInt(), 0.28f) and 0x00FFFFFF) or (195 shl 24)
            val barCol = (TimeOfDayPalette.lerpColor(accentCol, bodyCol, 0.45f) and 0x00FFFFFF) or (115 shl 24)
            val spotEnd = (n - 3).coerceAtLeast(3)
            for (si in 1..spotEnd) {
                // Two rows of luminous cream-white spots along each visible upper flank + dorsal crown
                for (rIdx in 0..2) {
                    val latFrac = when (rIdx) {
                        0 -> 0.0f
                        1 -> sideSign * 0.56f
                        else -> sideSign * 0.88f
                    }
                    val upFrac = when (rIdx) {
                        0 -> 1.02f
                        1 -> 0.78f
                        else -> 0.34f
                    }
                    val visCheck = if (rIdx == 0) (nodeUz[si] > -0.35f) else (nodeLz[si] * sideSign > 0.12f)
                    if (!visCheck) continue
                    project3D(cx, cy, fov,
                        nodePx[si] + nodeLx[si] * (latFrac * nodeHalfW[si]) + nodeUx[si] * (upFrac * nodeTopH[si]),
                        nodePy[si] + nodeLy[si] * (latFrac * nodeHalfW[si]) + nodeUy[si] * (upFrac * nodeTopH[si]),
                        nodePz[si] + nodeLz[si] * (latFrac * nodeHalfW[si]) + nodeUz[si] * (upFrac * nodeTopH[si])
                    )
                    val sr = (halfH * (if (rIdx == 0) 0.095f else 0.082f) * projOutPs).coerceIn(1.3f, 4.2f)
                    pushSpot(projOutZ + 4.2f, projOutX, projOutY, sr, spotCol)
                }
                // Delicate pale transverse vertical Whale Shark checkerboard bars on alternate segments
                if (si in 2..(spotEnd - 1) && si % 2 == 0 && abs(bRz) > 0.25f) {
                    project3D(cx, cy, fov,
                        nodePx[si] + nodeLx[si] * (sideSign * nodeHalfW[si] * 0.70f) + nodeUx[si] * (nodeTopH[si] * 0.84f),
                        nodePy[si] + nodeLy[si] * (sideSign * nodeHalfW[si] * 0.70f) + nodeUy[si] * (nodeTopH[si] * 0.84f),
                        nodePz[si] + nodeLz[si] * (sideSign * nodeHalfW[si] * 0.70f) + nodeUz[si] * (nodeTopH[si] * 0.84f)
                    )
                    val bx0 = projOutX; val by0 = projOutY; val bz0 = projOutZ
                    project3D(cx, cy, fov,
                        nodePx[si] + nodeLx[si] * (sideSign * nodeHalfW[si] * 1.02f) + nodeUx[si] * (nodeTopH[si] * 0.05f),
                        nodePy[si] + nodeLy[si] * (sideSign * nodeHalfW[si] * 1.02f) + nodeUy[si] * (nodeTopH[si] * 0.05f),
                        nodePz[si] + nodeLz[si] * (sideSign * nodeHalfW[si] * 1.02f) + nodeUz[si] * (nodeTopH[si] * 0.05f)
                    )
                    pushLine((bz0 + projOutZ) * 0.5f + 3.8f, bx0, by0, projOutX, projOutY, barCol, inkW * 0.65f)
                }
            }
        }

        // 8C. BARRACUDA VERTICAL CHEVRON TIGER BARS & BLUE MARLIN ELECTRIC-BLUE FLANK STRIPES!
        if ((isBarracuda || isMarlin) && abs(bRz) > 0.26f && !isTrueBlackOled) {
            val stripeCol = if (isBarracuda) {
                (accentCol and 0x00FFFFFF) or (155 shl 24)
            } else {
                (TimeOfDayPalette.lerpColor(accentCol, 0xFF6CD2FF.toInt(), 0.45f) and 0x00FFFFFF) or (125 shl 24)
            }
            val startI = 2
            val endI = (n - 3).coerceAtLeast(4)
            for (bi in startI..endI) {
                val fracX = sideSign * nodeHalfW[bi] * 1.02f
                project3D(cx, cy, fov,
                    nodePx[bi] + nodeLx[bi] * (fracX * 0.72f) + nodeUx[bi] * (nodeTopH[bi] * 0.86f),
                    nodePy[bi] + nodeLy[bi] * (fracX * 0.72f) + nodeUy[bi] * (nodeTopH[bi] * 0.86f),
                    nodePz[bi] + nodeLz[bi] * (fracX * 0.72f) + nodeUz[bi] * (nodeTopH[bi] * 0.86f)
                )
                val sx0 = projOutX; val sy0 = projOutY; val sz0 = projOutZ
                project3D(cx, cy, fov,
                    nodePx[bi] + nodeLx[bi] * fracX - nodeTx[bi] * (lengthPx * 0.015f) + nodeUx[bi] * (nodeTopH[bi] * 0.06f),
                    nodePy[bi] + nodeLy[bi] * fracX - nodeTy[bi] * (lengthPx * 0.015f) + nodeUy[bi] * (nodeTopH[bi] * 0.06f),
                    nodePz[bi] + nodeLz[bi] * fracX - nodeTz[bi] * (lengthPx * 0.015f) + nodeUz[bi] * (nodeTopH[bi] * 0.06f)
                )
                pushLine((sz0 + projOutZ) * 0.5f + 4.0f, sx0, sy0, projOutX, projOutY, stripeCol, inkW * (if (isBarracuda) 1.05f else 0.85f))
            }
        }

        // 8D. COELACANTH & MORAY EEL ORGANIC SURFACE BLOTCHES!
        if ((isCoelacanth || (isEel && marking == MarkingStyle.SPOTS)) && !isTrueBlackOled && abs(bRz) > 0.24f) {
            val spotCol = if (isCoelacanth) {
                (accentCol and 0x00FFFFFF) or (175 shl 24)
            } else {
                (TimeOfDayPalette.lerpColor(bodyCol, 0xFF142416.toInt(), 0.55f) and 0x00FFFFFF) or (145 shl 24)
            }
            for (si in 1..(n - 3)) {
                val upOff = if (si % 2 == 0) 0.45f else -0.05f
                project3D(cx, cy, fov,
                    nodePx[si] + nodeLx[si] * (sideSign * nodeHalfW[si] * 1.01f) + nodeUx[si] * (nodeTopH[si] * upOff),
                    nodePy[si] + nodeLy[si] * (sideSign * nodeHalfW[si] * 1.01f) + nodeUy[si] * (nodeTopH[si] * upOff),
                    nodePz[si] + nodeLz[si] * (sideSign * nodeHalfW[si] * 1.01f) + nodeUz[si] * (nodeTopH[si] * upOff)
                )
                pushSpot(projOutZ + 4.0f, projOutX, projOutY, (halfH * 0.14f * projOutPs).coerceIn(1.6f, 4.5f), spotCol)
            }
        }

        // 8E. GILL SLITS (5 on Sharks!), WHALE VENTRAL PLEATS + SNOUT TUBERCLES, DOLPHIN SMILE, BONY OPERCULUM!
        if (!isBait && abs(bRz) > 0.24f) {
            val gIdx = (n * 0.24f).toInt().coerceIn(1, n - 4)
            if (isSharkLike) {
                // Iconic 5 vertical gill slits ahead of pectoral fin!
                for (g in 0..4) {
                    val off = -g * lengthPx * 0.017f
                    val gx = nodePx[gIdx] + nodeTx[gIdx] * off + nodeLx[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                    val gy = nodePy[gIdx] + nodeTy[gIdx] * off + nodeLy[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                    val gz = nodePz[gIdx] + nodeTz[gIdx] * off + nodeLz[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                    val gillH = if (isWhaleShark) 0.34f else 0.28f
                    project3D(cx, cy, fov, gx + nodeUx[gIdx] * nodeTopH[gIdx] * gillH, gy + nodeUy[gIdx] * nodeTopH[gIdx] * gillH, gz + nodeUz[gIdx] * nodeTopH[gIdx] * gillH)
                    val x0 = projOutX; val y0 = projOutY; val z0 = projOutZ
                    project3D(cx, cy, fov, gx - nodeUx[gIdx] * nodeBotH[gIdx] * gillH, gy - nodeUy[gIdx] * nodeBotH[gIdx] * gillH, gz - nodeUz[gIdx] * nodeBotH[gIdx] * gillH)
                    pushLine((z0 + projOutZ) * 0.5f + 4.2f, x0, y0, projOutX, projOutY, detailCol, inkW * 0.72f)
                }
            } else if (plan == BodyPlan.WHALE) {
                // 5 crisp curved Humpback Whale ventral throat pleats!
                val iA = 1; val iB = (n * 0.48f).toInt().coerceIn(3, n - 4)
                for (p in 0..4) {
                    val frac = -0.26f - p * 0.14f
                    project3D(cx, cy, fov,
                        nodePx[iA] + nodeLx[iA] * (sideSign * nodeHalfW[iA] * 0.92f) + nodeUx[iA] * (nodeBotH[iA] * frac),
                        nodePy[iA] + nodeLy[iA] * (sideSign * nodeHalfW[iA] * 0.92f) + nodeUy[iA] * (nodeBotH[iA] * frac),
                        nodePz[iA] + nodeLz[iA] * (sideSign * nodeHalfW[iA] * 0.92f) + nodeUz[iA] * (nodeBotH[iA] * frac)
                    )
                    val x0 = projOutX; val y0 = projOutY; val z0 = projOutZ
                    project3D(cx, cy, fov,
                        nodePx[iB] + nodeLx[iB] * (sideSign * nodeHalfW[iB] * 0.88f) + nodeUx[iB] * (nodeBotH[iB] * frac),
                        nodePy[iB] + nodeLy[iB] * (sideSign * nodeHalfW[iB] * 0.88f) + nodeUy[iB] * (nodeBotH[iB] * frac),
                        nodePz[iB] + nodeLz[iB] * (sideSign * nodeHalfW[iB] * 0.88f) + nodeUz[iB] * (nodeBotH[iB] * frac)
                    )
                    pushLine((z0 + projOutZ) * 0.5f + 4.2f, x0, y0, projOutX, projOutY, detailCol, inkW * 0.62f)
                }
                // Iconic Humpback rostrum tubercles (knobby bumps along top of snout!)
                for (tb in 0..2) {
                    val fracT = 0.25f + tb * 0.30f
                    val tx = nodePx[0] + (nodePx[2] - nodePx[0]) * fracT + nodeUx[1] * (nodeTopH[1] * 1.02f)
                    val ty = nodePy[0] + (nodePy[2] - nodePy[0]) * fracT + nodeUy[1] * (nodeTopH[1] * 1.02f)
                    val tz = nodePz[0] + (nodePz[2] - nodePz[0]) * fracT + nodeUz[1] * (nodeTopH[1] * 1.02f)
                    project3D(cx, cy, fov, tx, ty, tz)
                    pushSpot(projOutZ + 4.5f, projOutX, projOutY, (inkW * 1.15f).coerceIn(1.5f, 3.0f), inkCol)
                }
            } else if (plan == BodyPlan.DOLPHIN) {
                // Sleek curved dolphin smile mouthline along the rostrum!
                project3D(cx, cy, fov, nodePx[0] + nodeTx[0] * (lengthPx * 0.04f), nodePy[0] + nodeTy[0] * (lengthPx * 0.04f), nodePz[0] + nodeTz[0] * (lengthPx * 0.04f))
                val s0x = projOutX; val s0y = projOutY; val s0z = projOutZ
                project3D(cx, cy, fov,
                    nodePx[1] + nodeLx[1] * (sideSign * nodeHalfW[1] * 0.96f) - nodeUx[1] * (nodeBotH[1] * 0.12f),
                    nodePy[1] + nodeLy[1] * (sideSign * nodeHalfW[1] * 0.96f) - nodeUy[1] * (nodeBotH[1] * 0.12f),
                    nodePz[1] + nodeLz[1] * (sideSign * nodeHalfW[1] * 0.96f) - nodeUz[1] * (nodeBotH[1] * 0.12f)
                )
                pushLine((s0z + projOutZ) * 0.5f + 4.2f, s0x, s0y, projOutX, projOutY, detailCol, inkW * 0.72f)
            } else if (!isMammal && !isEel) {
                // Crisp curved bony-fish gill plate (operculum)
                val gx = nodePx[gIdx] + nodeLx[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                val gy = nodePy[gIdx] + nodeLy[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                val gz = nodePz[gIdx] + nodeLz[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                project3D(cx, cy, fov, gx + nodeUx[gIdx] * nodeTopH[gIdx] * 0.42f, gy + nodeUy[gIdx] * nodeTopH[gIdx] * 0.42f, gz + nodeUz[gIdx] * nodeTopH[gIdx] * 0.42f)
                val gtX = projOutX; val gtY = projOutY
                project3D(cx, cy, fov, gx - nodeTx[gIdx] * lengthPx * 0.032f, gy - nodeTy[gIdx] * lengthPx * 0.032f, gz - nodeTz[gIdx] * lengthPx * 0.032f)
                val gmX = projOutX; val gmY = projOutY; val gmZ = projOutZ
                project3D(cx, cy, fov, gx - nodeUx[gIdx] * nodeBotH[gIdx] * 0.42f, gy - nodeUy[gIdx] * nodeBotH[gIdx] * 0.42f, gz - nodeUz[gIdx] * nodeBotH[gIdx] * 0.42f)
                val gbX = projOutX; val gbY = projOutY
                pushLine(gmZ + 4f, gtX, gtY, gmX, gmY, detailCol, inkW * 0.78f)
                pushLine(gmZ + 4f, gmX, gmY, gbX, gbY, detailCol, inkW * 0.78f)
            }
        }

        // 9. SPECIES-DISTINCT 3D DORSAL, SAIL, SECONDARY DORSAL, PELVIC, ANAL & FINLET ANATOMY!
        if (isEel) {
            // Continuous 3D undulating dorsal crest ribbon along the entire serpentine spine!
            val isOarfish = (marking != MarkingStyle.SPOTS)
            val crestFill = if (isTrueBlackOled) 0xFF000000.toInt() else {
                val baseC = if (isOarfish) accentCol else TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.72f)
                (TimeOfDayPalette.lerpColor(baseC, localWaterBg, 0.14f) and 0x00FFFFFF) or (228 shl 24)
            }
            val crestH = halfH * (if (isOarfish) 0.92f else 0.56f)
            for (i in 1 until n - 1) {
                val h0 = crestH * (if (i == 1) 0.55f else 1.0f - (i.toFloat() / n) * 0.25f)
                val h1 = crestH * (1.0f - ((i + 1).toFloat() / n) * 0.28f)
                project3D(cx, cy, fov, nodePx[i] + nodeUx[i] * (nodeTopH[i] * 0.85f), nodePy[i] + nodeUy[i] * (nodeTopH[i] * 0.85f), nodePz[i] + nodeUz[i] * (nodeTopH[i] * 0.85f))
                val b0x = projOutX; val b0y = projOutY; val b0z = projOutZ
                project3D(cx, cy, fov, nodePx[i] + nodeUx[i] * (nodeTopH[i] + h0), nodePy[i] + nodeUy[i] * (nodeTopH[i] + h0), nodePz[i] + nodeUz[i] * (nodeTopH[i] + h0))
                val t0x = projOutX; val t0y = projOutY; val t0z = projOutZ
                project3D(cx, cy, fov, nodePx[i + 1] + nodeUx[i + 1] * (nodeTopH[i + 1] + h1), nodePy[i + 1] + nodeUy[i + 1] * (nodeTopH[i + 1] + h1), nodePz[i + 1] + nodeUz[i + 1] * (nodeTopH[i + 1] + h1))
                val t1x = projOutX; val t1y = projOutY; val t1z = projOutZ
                project3D(cx, cy, fov, nodePx[i + 1] + nodeUx[i + 1] * (nodeTopH[i + 1] * 0.85f), nodePy[i + 1] + nodeUy[i + 1] * (nodeTopH[i + 1] * 0.85f), nodePz[i + 1] + nodeUz[i + 1] * (nodeTopH[i + 1] * 0.85f))
                val b1x = projOutX; val b1y = projOutY; val b1z = projOutZ
                pushQuad((b0z + t0z + t1z + b1z) * 0.25f, b0x, b0y, t0x, t0y, t1x, t1y, b1x, b1y, crestFill, finInkCol, inkW * 0.72f, FLAG_SIL_RIGHT)
            }
            // Regal Oarfish dramatic crimson forehead crown plumes!
            if (isOarfish) {
                val plumeCol = (accentCol and 0x00FFFFFF) or (235 shl 24)
                for (p in 0..2) {
                    val fwd = (0.04f - p * 0.045f) * lengthPx
                    val upH = halfH * (2.25f - p * 0.34f)
                    project3D(cx, cy, fov, nodePx[1] + nodeUx[1] * nodeTopH[1] * 0.9f, nodePy[1] + nodeUy[1] * nodeTopH[1] * 0.9f, nodePz[1] + nodeUz[1] * nodeTopH[1] * 0.9f)
                    val x0 = projOutX; val y0 = projOutY; val z0 = projOutZ
                    project3D(cx, cy, fov,
                        nodePx[1] + nodeUx[1] * (nodeTopH[1] + upH) + nodeTx[1] * fwd,
                        nodePy[1] + nodeUy[1] * (nodeTopH[1] + upH) + nodeTy[1] * fwd,
                        nodePz[1] + nodeUz[1] * (nodeTopH[1] + upH) + nodeTz[1] * fwd
                    )
                    pushLine((z0 + projOutZ) * 0.5f + 1.5f, x0, y0, projOutX, projOutY, plumeCol, inkW * 1.45f)
                }
            }
        } else if (!isBait) {
            val finFillBase = if (isTrueBlackOled) 0xFF000000.toInt() else {
                val baseFin = when {
                    plan == BodyPlan.ORCA -> bodyCol
                    plan == BodyPlan.WHALE || plan == BodyPlan.DOLPHIN || isShark || isWhaleShark || isCoelacanth ->
                        TimeOfDayPalette.lerpColor(bodyCol, dorsalLitCol, 0.14f)
                    isMarlin || isTuna || isMahi || isBarracuda -> accentCol
                    marking == MarkingStyle.IDOL_BANDS || marking == MarkingStyle.TANG_MASK -> goldTailCol
                    else -> accentCol
                }
                (TimeOfDayPalette.lerpColor(baseFin, localWaterBg, if (plan == BodyPlan.ORCA) 0.08f else 0.18f) and 0x00FFFFFF) or (238 shl 24)
            }

            when {
                // 1. BLUE MARLIN / SAILFISH: Towering billowing 4-panel curved sail dorsal with radiating rays + rear 2nd dorsal & anal!
                isMarlin -> {
                    marlinSailIdx[0] = 2; marlinSailIdx[1] = 4; marlinSailIdx[2] = 6; marlinSailIdx[3] = 8; marlinSailIdx[4] = 10.coerceAtMost(n - 3)
                    val rayCol = (TimeOfDayPalette.lerpColor(accentCol, 0xFF8BE2FF.toInt(), 0.45f) and 0x00FFFFFF) or (140 shl 24)
                    for (seg in 0..3) {
                        val ia = marlinSailIdx[seg]; val ib = marlinSailIdx[seg + 1]
                        val ha = halfH * marlinSailH[seg]; val hb = halfH * marlinSailH[seg + 1]
                        project3D(cx, cy, fov, nodePx[ia] + nodeUx[ia] * nodeTopH[ia] * 0.9f, nodePy[ia] + nodeUy[ia] * nodeTopH[ia] * 0.9f, nodePz[ia] + nodeUz[ia] * nodeTopH[ia] * 0.9f)
                        val b0x = projOutX; val b0y = projOutY; val b0z = projOutZ
                        project3D(cx, cy, fov, nodePx[ia] + nodeUx[ia] * (nodeTopH[ia] + ha) - nodeTx[ia] * (lengthPx * 0.04f), nodePy[ia] + nodeUy[ia] * (nodeTopH[ia] + ha) - nodeTy[ia] * (lengthPx * 0.04f), nodePz[ia] + nodeUz[ia] * (nodeTopH[ia] + ha) - nodeTz[ia] * (lengthPx * 0.04f))
                        val t0x = projOutX; val t0y = projOutY; val t0z = projOutZ
                        project3D(cx, cy, fov, nodePx[ib] + nodeUx[ib] * (nodeTopH[ib] + hb) - nodeTx[ib] * (lengthPx * 0.05f), nodePy[ib] + nodeUy[ib] * (nodeTopH[ib] + hb) - nodeTy[ib] * (lengthPx * 0.05f), nodePz[ib] + nodeUz[ib] * (nodeTopH[ib] + hb) - nodeTz[ib] * (lengthPx * 0.05f))
                        val t1x = projOutX; val t1y = projOutY; val t1z = projOutZ
                        project3D(cx, cy, fov, nodePx[ib] + nodeUx[ib] * nodeTopH[ib] * 0.9f, nodePy[ib] + nodeUy[ib] * nodeTopH[ib] * 0.9f, nodePz[ib] + nodeUz[ib] * nodeTopH[ib] * 0.9f)
                        val b1x = projOutX; val b1y = projOutY; val b1z = projOutZ
                        val qZ = (b0z + t0z + t1z + b1z) * 0.25f
                        pushQuad(qZ, b0x, b0y, t0x, t0y, t1x, t1y, b1x, b1y, finFillBase, finInkCol, inkW * 0.88f, FLAG_SIL_RIGHT or (if (seg == 0) FLAG_SIL_NOSE else 0))
                        if (!isTrueBlackOled && seg in 1..2) {
                            pushLine(qZ + 0.5f, b0x, b0y, t0x, t0y, rayCol, inkW * 0.65f)
                        }
                    }
                    // Rear ventral anal fin on Marlin
                    emitSculptedVentralFin(cx, cy, fov, (n * 0.62f).toInt(), (n * 0.75f).toInt(), halfH * 0.72f, lengthPx * 0.06f, finFillBase, finInkCol, inkW * 0.82f)
                }

                // 2. MAHI-MAHI (GOLDEN DORADO): Continuous full-length iridescent ribbon dorsal from forehead to tail + long anal fin!
                isMahi -> {
                    val ribFill = if (isTrueBlackOled) 0xFF000000.toInt() else ((TimeOfDayPalette.lerpColor(bodyCol, 0xFF1F6EE0.toInt(), 0.45f) and 0x00FFFFFF) or (230 shl 24))
                    val ribEnd = (n - 3).coerceAtLeast(4)
                    for (i in 1 until ribEnd) {
                        val t0 = (i - 1).toFloat() / (ribEnd - 1).toFloat()
                        val t1 = i.toFloat() / (ribEnd - 1).toFloat()
                        val h0 = halfH * (0.78f - 0.32f * t0)
                        val h1 = halfH * (0.78f - 0.32f * t1)
                        project3D(cx, cy, fov, nodePx[i] + nodeUx[i] * nodeTopH[i] * 0.9f, nodePy[i] + nodeUy[i] * nodeTopH[i] * 0.9f, nodePz[i] + nodeUz[i] * nodeTopH[i] * 0.9f)
                        val b0x = projOutX; val b0y = projOutY; val b0z = projOutZ
                        project3D(cx, cy, fov, nodePx[i] + nodeUx[i] * (nodeTopH[i] + h0), nodePy[i] + nodeUy[i] * (nodeTopH[i] + h0), nodePz[i] + nodeUz[i] * (nodeTopH[i] + h0))
                        val t0x = projOutX; val t0y = projOutY; val t0z = projOutZ
                        project3D(cx, cy, fov, nodePx[i + 1] + nodeUx[i + 1] * (nodeTopH[i + 1] + h1), nodePy[i + 1] + nodeUy[i + 1] * (nodeTopH[i + 1] + h1), nodePz[i + 1] + nodeUz[i + 1] * (nodeTopH[i + 1] + h1))
                        val t1x = projOutX; val t1y = projOutY; val t1z = projOutZ
                        project3D(cx, cy, fov, nodePx[i + 1] + nodeUx[i + 1] * nodeTopH[i + 1] * 0.9f, nodePy[i + 1] + nodeUy[i + 1] * nodeTopH[i + 1] * 0.9f, nodePz[i + 1] + nodeUz[i + 1] * nodeTopH[i + 1] * 0.9f)
                        val b1x = projOutX; val b1y = projOutY; val b1z = projOutZ
                        pushQuad((b0z + t0z + t1z + b1z) * 0.25f, b0x, b0y, t0x, t0y, t1x, t1y, b1x, b1y, ribFill, finInkCol, inkW * 0.78f, FLAG_SIL_RIGHT or (if (i == 1) FLAG_SIL_NOSE else 0))
                    }
                    emitSculptedVentralFin(cx, cy, fov, (n * 0.45f).toInt(), (n * 0.74f).toInt(), halfH * 0.58f, lengthPx * 0.05f, finFillBase, finInkCol, inkW * 0.80f)
                }

                // 3. YELLOWFIN TUNA: Low sleek 1st dorsal + tall bright GOLDEN sickle 2nd dorsal & matching anal fin + 4 golden finlets!
                isTuna -> {
                    // Front low sleek spiny dorsal
                    val d1Fill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, localWaterBg, 0.18f) or (0xFF shl 24))
                    emitFalcateDorsalFin(cx, cy, fov, 3, 5, halfH * 0.62f, lengthPx * 0.07f, d1Fill, finInkCol, inkW * 0.82f, false, 0)
                    // Iconic bright golden-yellow sweeping sickle 2nd dorsal & matching sickle anal fin!
                    val s2Start = (n * 0.50f).toInt().coerceIn(5, n - 5)
                    val s2End = (s2Start + 2).coerceAtMost(n - 3)
                    emitFalcateDorsalFin(cx, cy, fov, s2Start, s2End, halfH * 1.18f, lengthPx * 0.11f, finFillBase, finInkCol, inkW * 0.88f, false, 0)
                    emitSculptedVentralFin(cx, cy, fov, s2Start, s2End, halfH * 1.14f, lengthPx * 0.11f, finFillBase, finInkCol, inkW * 0.88f)
                    // Row of tiny golden tuna finlets along top & bottom of narrow tail stem!
                    if (!isTrueBlackOled) {
                        val fStart = (n * 0.64f).toInt().coerceIn(6, n - 3)
                        for (fi in fStart until (n - 2)) {
                            project3D(cx, cy, fov, nodePx[fi] + nodeUx[fi] * (nodeTopH[fi] + halfH * 0.22f), nodePy[fi] + nodeUy[fi] * (nodeTopH[fi] + halfH * 0.22f), nodePz[fi] + nodeUz[fi] * (nodeTopH[fi] + halfH * 0.22f))
                            pushSpot(projOutZ + 1f, projOutX, projOutY, (halfH * 0.10f * projOutPs).coerceIn(1.4f, 3.2f), finFillBase)
                            project3D(cx, cy, fov, nodePx[fi] - nodeUx[fi] * (nodeBotH[fi] + halfH * 0.22f), nodePy[fi] - nodeUy[fi] * (nodeBotH[fi] + halfH * 0.22f), nodePz[fi] - nodeUz[fi] * (nodeBotH[fi] + halfH * 0.22f))
                            pushSpot(projOutZ + 1f, projOutX, projOutY, (halfH * 0.10f * projOutPs).coerceIn(1.4f, 3.2f), finFillBase)
                        }
                    }
                }

                // 4. GREAT BARRACUDA: Two widely separated rear dorsal fins + mirrored rear anal fin (hallmark pike silhouette!)
                isBarracuda -> {
                    emitFalcateDorsalFin(cx, cy, fov, (n * 0.36f).toInt().coerceIn(3, n - 6), (n * 0.48f).toInt().coerceIn(5, n - 5), halfH * 0.72f, lengthPx * 0.05f, finFillBase, finInkCol, inkW * 0.85f, false, 0)
                    val rStart = (n * 0.62f).toInt().coerceIn(6, n - 4)
                    val rEnd = (rStart + 2).coerceAtMost(n - 2)
                    emitFalcateDorsalFin(cx, cy, fov, rStart, rEnd, halfH * 0.94f, lengthPx * 0.06f, finFillBase, finInkCol, inkW * 0.88f, false, 0)
                    emitSculptedVentralFin(cx, cy, fov, rStart, rEnd, halfH * 0.90f, lengthPx * 0.06f, finFillBase, finInkCol, inkW * 0.88f)
                }

                // 5. ORCA / DOLPHIN / HUMPBACK WHALE / SHARK / WHALE SHARK / COELACANTH: Sculpted curved multi-panel dorsal(s) + ventral fins!
                plan == BodyPlan.ORCA -> {
                    // Iconic towering tall slightly-swept Orca blade dorsal fin!
                    emitFalcateDorsalFin(cx, cy, fov, (n * 0.30f).toInt(), (n * 0.50f).toInt(), halfH * 1.88f, lengthPx * 0.085f, finFillBase, inkCol, inkW * 0.95f, false, 0)
                }
                plan == BodyPlan.DOLPHIN -> {
                    // Graceful curved sickle falcate dolphin dorsal fin!
                    emitFalcateDorsalFin(cx, cy, fov, (n * 0.34f).toInt(), (n * 0.54f).toInt(), halfH * 0.88f, lengthPx * 0.095f, finFillBase, inkCol, inkW * 0.90f, false, 0)
                }
                plan == BodyPlan.WHALE -> {
                    // Fleshy rounded humpback dorsal ridge + small stubby curved fin set far back!
                    emitFalcateDorsalFin(cx, cy, fov, (n * 0.56f).toInt(), (n * 0.70f).toInt(), halfH * 0.34f, lengthPx * 0.055f, finFillBase, inkCol, inkW * 0.88f, false, 0)
                }
                isSharkLike -> {
                    // Tall swept curved 1st shark dorsal (with blacktip on Reef Shark!) + smaller 2nd dorsal + pelvic & anal fins!
                    val tipCol = if (isShark && !isTrueBlackOled) (TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.14f) or (0xFF shl 24)) else 0
                    val d1H = if (isWhaleShark) halfH * 1.18f else halfH * 1.38f
                    emitFalcateDorsalFin(cx, cy, fov, (n * 0.28f).toInt(), (n * 0.48f).toInt(), d1H, lengthPx * 0.095f, finFillBase, finInkCol, inkW * 0.92f, isShark && !isTrueBlackOled, tipCol)
                    val d2S = (n * 0.62f).toInt().coerceIn(6, n - 4)
                    val d2E = (d2S + 2).coerceAtMost(n - 2)
                    emitFalcateDorsalFin(cx, cy, fov, d2S, d2E, halfH * 0.52f, lengthPx * 0.045f, finFillBase, finInkCol, inkW * 0.82f, false, 0)
                    // Pelvic + Anal ventral fins!
                    emitSculptedVentralFin(cx, cy, fov, (n * 0.46f).toInt(), (n * 0.56f).toInt(), halfH * 0.50f, lengthPx * 0.05f, finFillBase, finInkCol, inkW * 0.78f)
                    emitSculptedVentralFin(cx, cy, fov, d2S, d2E, halfH * 0.42f, lengthPx * 0.04f, finFillBase, finInkCol, inkW * 0.75f)
                }
                isCoelacanth -> {
                    // Prehistoric spiny 1st dorsal + fleshy lobed 2nd dorsal + lobed pelvic & anal fins!
                    emitFalcateDorsalFin(cx, cy, fov, (n * 0.28f).toInt(), (n * 0.44f).toInt(), halfH * 0.88f, lengthPx * 0.06f, finFillBase, finInkCol, inkW * 0.88f, false, 0)
                    emitFalcateDorsalFin(cx, cy, fov, (n * 0.56f).toInt(), (n * 0.70f).toInt(), halfH * 0.72f, lengthPx * 0.07f, finFillBase, finInkCol, inkW * 0.86f, false, 0)
                    emitSculptedVentralFin(cx, cy, fov, (n * 0.44f).toInt(), (n * 0.56f).toInt(), halfH * 0.68f, lengthPx * 0.065f, finFillBase, finInkCol, inkW * 0.84f)
                    emitSculptedVentralFin(cx, cy, fov, (n * 0.60f).toInt(), (n * 0.72f).toInt(), halfH * 0.68f, lengthPx * 0.065f, finFillBase, finInkCol, inkW * 0.84f)
                }
                else -> {
                    // Reef fish (Moorish Idol pennant, Clownfish, Regal Tang, Angel, Lionfish, etc.)
                    val dStart = (n * 0.25f).toInt().coerceIn(2, n - 4)
                    val dPeak = (n * 0.44f).toInt().coerceIn(dStart + 1, n - 3)
                    val dEnd = (n * 0.68f).toInt().coerceIn(dPeak + 1, n - 2)
                    val dorsalScale = when {
                        marking == MarkingStyle.IDOL_BANDS -> 1.52f
                        plan == BodyPlan.LIONFISH -> 1.15f
                        else -> 0.62f
                    }
                    val sweepBack = if (marking == MarkingStyle.IDOL_BANDS) lengthPx * 0.44f else lengthPx * 0.06f
                    project3D(cx, cy, fov, nodePx[dStart] + nodeUx[dStart] * nodeTopH[dStart] * 0.90f, nodePy[dStart] + nodeUy[dStart] * nodeTopH[dStart] * 0.90f, nodePz[dStart] + nodeUz[dStart] * nodeTopH[dStart] * 0.90f)
                    val dsX = projOutX; val dsY = projOutY; val dsZ = projOutZ
                    project3D(cx, cy, fov,
                        nodePx[dPeak] + nodeUx[dPeak] * (nodeTopH[dPeak] + halfH * dorsalScale) - nodeTx[dPeak] * sweepBack,
                        nodePy[dPeak] + nodeUy[dPeak] * (nodeTopH[dPeak] + halfH * dorsalScale) - nodeTy[dPeak] * sweepBack,
                        nodePz[dPeak] + nodeUz[dPeak] * (nodeTopH[dPeak] + halfH * dorsalScale) - nodeTz[dPeak] * sweepBack
                    )
                    val daX = projOutX; val daY = projOutY; val daZ = projOutZ
                    project3D(cx, cy, fov, nodePx[dEnd] + nodeUx[dEnd] * nodeTopH[dEnd] * 0.90f, nodePy[dEnd] + nodeUy[dEnd] * nodeTopH[dEnd] * 0.90f, nodePz[dEnd] + nodeUz[dEnd] * nodeTopH[dEnd] * 0.90f)
                    val deX = projOutX; val deY = projOutY; val deZ = projOutZ
                    pushTri((dsZ + daZ + deZ) / 3f, dsX, dsY, daX, daY, deX, deY, finFillBase, finInkCol, inkW * 0.92f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)

                    if (plan == BodyPlan.LIONFISH) {
                        for (spIdx in 2..6) {
                            val ni = (spIdx * (n - 2)) / 8
                            val spH = halfH * (1.28f - abs(spIdx - 4) * 0.14f)
                            project3D(cx, cy, fov, nodePx[ni] + nodeUx[ni] * nodeTopH[ni] * 0.85f, nodePy[ni] + nodeUy[ni] * nodeTopH[ni] * 0.85f, nodePz[ni] + nodeUz[ni] * nodeTopH[ni] * 0.85f)
                            val x0 = projOutX; val y0 = projOutY; val z0 = projOutZ
                            project3D(cx, cy, fov,
                                nodePx[ni] + nodeUx[ni] * (nodeTopH[ni] + spH) - nodeTx[ni] * lengthPx * 0.06f,
                                nodePy[ni] + nodeUy[ni] * (nodeTopH[ni] + spH) - nodeTy[ni] * lengthPx * 0.06f,
                                nodePz[ni] + nodeUz[ni] * (nodeTopH[ni] + spH) - nodeTz[ni] * lengthPx * 0.06f
                            )
                            pushLine((z0 + projOutZ) * 0.5f, x0, y0, projOutX, projOutY, finInkCol, inkW * 0.95f)
                        }
                    }
                }
            }
        }

        // 10. SPECIES-TRUE PAIRED 3D LEFT & RIGHT PECTORAL WINGS (Humpback scalloped wings, Orca paddles, Shark hydrofoils, Marlin blades!)
        if (!isBait && !isEel) {
            val pecI = when (plan) {
                BodyPlan.WHALE -> (n * 0.30f).toInt().coerceIn(2, n - 5)
                BodyPlan.ORCA, BodyPlan.DOLPHIN -> (n * 0.25f).toInt().coerceIn(2, n - 5)
                BodyPlan.SHARK, BodyPlan.WHALE_SHARK -> (n * 0.28f).toInt().coerceIn(2, n - 5)
                else -> (n * 0.28f).toInt().coerceIn(2, n - 4)
            }
            val pecSpan = when (plan) {
                BodyPlan.WHALE -> 2.15f        // Iconic long sweeping Humpback pectoral wings!
                BodyPlan.WHALE_SHARK -> 1.55f
                BodyPlan.SHARK -> 1.48f        // Swept hydrofoil shark wings!
                BodyPlan.SWORDFISH -> 1.38f    // Long slender marlin pectoral blades!
                BodyPlan.ORCA -> 1.18f         // Broad rounded paddle flippers!
                BodyPlan.DOLPHIN, BodyPlan.LIONFISH -> 1.05f
                BodyPlan.TUNA -> 1.12f
                else -> 0.82f
            }
            val pecBeat = sin(animPhase * 1.25f)
            val wOut = maxW * (1.22f * pecSpan)
            val wBack = lengthPx * when (plan) {
                BodyPlan.WHALE -> 0.34f
                BodyPlan.SHARK, BodyPlan.WHALE_SHARK, BodyPlan.SWORDFISH -> 0.22f
                BodyPlan.ORCA -> 0.16f
                else -> 0.15f
            }
            val pNodeZ = nodePz[pecI]

            for (sIdx in 0..1) {
                val side = if (sIdx == 0) -1f else 1f
                val rx = nodePx[pecI] + nodeLx[pecI] * (side * nodeHalfW[pecI] * 0.86f) - nodeUx[pecI] * (nodeBotH[pecI] * 0.30f)
                val ry = nodePy[pecI] + nodeLy[pecI] * (side * nodeHalfW[pecI] * 0.86f) - nodeUy[pecI] * (nodeBotH[pecI] * 0.30f)
                val rz = nodePz[pecI] + nodeLz[pecI] * (side * nodeHalfW[pecI] * 0.86f) - nodeUz[pecI] * (nodeBotH[pecI] * 0.30f)
                val wDrop = halfH * (if (plan == BodyPlan.WHALE) 0.72f else if (isSharkLike || plan == BodyPlan.ORCA) 0.56f else 0.42f) + halfH * (0.12f * pecBeat * side)

                project3D(cx, cy, fov, rx, ry, rz)
                val pRx = projOutX; val pRy = projOutY; val pRz = projOutZ
                val leadFwd = if (plan == BodyPlan.ORCA) -wBack * 0.18f else -wBack * 0.26f
                val leadOut = if (plan == BodyPlan.ORCA) wOut * 0.82f else wOut * 0.62f
                project3D(cx, cy, fov,
                    rx + nodeLx[pecI] * (side * leadOut) + nodeTx[pecI] * leadFwd - nodeUx[pecI] * (wDrop * 0.42f),
                    ry + nodeLy[pecI] * (side * leadOut) + nodeTy[pecI] * leadFwd - nodeUy[pecI] * (wDrop * 0.42f),
                    rz + nodeLz[pecI] * (side * leadOut) + nodeTz[pecI] * leadFwd - nodeUz[pecI] * (wDrop * 0.42f)
                )
                val pLx = projOutX; val pLy = projOutY
                project3D(cx, cy, fov,
                    rx + nodeLx[pecI] * (side * wOut) - nodeTx[pecI] * wBack - nodeUx[pecI] * wDrop,
                    ry + nodeLy[pecI] * (side * wOut) - nodeTy[pecI] * wBack - nodeUy[pecI] * wDrop,
                    rz + nodeLz[pecI] * (side * wOut) - nodeTz[pecI] * wBack - nodeUz[pecI] * wDrop
                )
                val pTx = projOutX; val pTy = projOutY; val pTz = projOutZ
                val rearShift = if (plan == BodyPlan.ORCA) lengthPx * 0.13f else lengthPx * 0.095f
                project3D(cx, cy, fov, rx - nodeTx[pecI] * rearShift, ry - nodeTy[pecI] * rearShift, rz - nodeTz[pecI] * rearShift)
                val pBx = projOutX; val pBy = projOutY

                val avgWingZ = (pRz + pTz) * 0.5f
                val isNear = avgWingZ >= pNodeZ
                val wingBaseCol = when {
                    plan == BodyPlan.WHALE -> TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.58f) // Pale white-mottled humpback wings!
                    plan == BodyPlan.ORCA -> bodyCol
                    isShark || isWhaleShark || plan == BodyPlan.DOLPHIN -> bodyCol
                    marking == MarkingStyle.TANG_MASK || marking == MarkingStyle.IDOL_BANDS -> goldTailCol
                    else -> accentCol
                }
                val wingFill = if (isTrueBlackOled) {
                    0xFF000000.toInt()
                } else if (isNear) {
                    (TimeOfDayPalette.lerpColor(wingBaseCol, 0xFFFFFFFF.toInt(), if (plan == BodyPlan.ORCA) 0.08f else 0.16f) and 0x00FFFFFF) or (234 shl 24)
                } else {
                    (TimeOfDayPalette.lerpColor(wingBaseCol, localWaterBg, 0.48f) and 0x00FFFFFF) or (220 shl 24)
                }
                val zWing = avgWingZ + (if (isNear) 3.2f else -3.2f)
                pushQuad(
                    zWing,
                    pRx, pRy, pLx, pLy, pTx, pTy, pBx, pBy,
                    wingFill, finInkCol, if (isNear) inkW * 0.88f else inkW * 0.65f,
                    FLAG_SIL_LEFT or FLAG_SIL_RIGHT or FLAG_SIL_TAIL or FLAG_SIL_NOSE
                )
                // Blacktip Reef Shark dark pectoral fin tip!
                if (isShark && isNear && !isTrueBlackOled) {
                    val tipCol = TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.16f) or (0xFF shl 24)
                    val mx1 = pLx + (pTx - pLx) * 0.55f; val my1 = pLy + (pTy - pLy) * 0.55f
                    val mx2 = pBx + (pTx - pBx) * 0.60f; val my2 = pBy + (pTy - pBy) * 0.60f
                    pushTri(zWing + 0.4f, mx1, my1, pTx, pTy, mx2, my2, tipCol, finInkCol, inkW * 0.72f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
                }
            }
        }

        // 11. Paired 3D Left & Right Eyes seated cleanly on species-true cheek sockets!
        val eyeI = when (plan) {
            BodyPlan.SWORDFISH, BodyPlan.DOLPHIN, BodyPlan.WHALE -> 2
            BodyPlan.WHALE_SHARK -> 1
            else -> 1
        }
        val eyeUpFrac = when (plan) {
            BodyPlan.WHALE, BodyPlan.WHALE_SHARK -> 0.02f
            BodyPlan.ORCA -> 0.04f
            BodyPlan.DOLPHIN -> 0.08f
            else -> 0.24f
        }
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            val eyeVis = nodeLz[eyeI] * side * 0.85f + nodeTz[eyeI] * 0.45f
            if (eyeVis < -0.14f) continue
            project3D(cx, cy, fov,
                nodePx[eyeI] + nodeLx[eyeI] * (side * nodeHalfW[eyeI] * 0.96f) + nodeUx[eyeI] * (nodeTopH[eyeI] * eyeUpFrac),
                nodePy[eyeI] + nodeLy[eyeI] * (side * nodeHalfW[eyeI] * 0.96f) + nodeUy[eyeI] * (nodeTopH[eyeI] * eyeUpFrac),
                nodePz[eyeI] + nodeLz[eyeI] * (side * nodeHalfW[eyeI] * 0.96f) + nodeUz[eyeI] * (nodeTopH[eyeI] * eyeUpFrac)
            )
            val eyeScale = when {
                isBait -> 0.24f
                plan == BodyPlan.WHALE || isWhaleShark -> 0.075f  // Realistically small wise eyes on ocean titans!
                plan == BodyPlan.ORCA -> 0.085f
                plan == BodyPlan.DOLPHIN -> 0.11f
                isShark -> 0.125f
                isChomping -> 0.18f
                else -> 0.155f
            }
            val er = (halfH * eyeScale * projOutPs).coerceIn(1.7f, 5.6f)
            pushEye(projOutZ + 6f, projOutX, projOutY, er, eyeCol, inkCol)
        }

        // 12. Painter's back-to-front flush directly to MinamoCanvas (0 allocations!)
        flushSortedPrims(canvas)
    }

    /** Sculpted 2-panel curved falcate (sickle) dorsal fin — eliminates stiff flat triangles! */
    private fun emitFalcateDorsalFin(
        cx: Float, cy: Float, fov: Float,
        iStart: Int, iEnd: Int,
        finH: Float, sweepBack: Float,
        fillCol: Int, inkCol: Int, inkW: Float,
        hasDarkTip: Boolean, tipCol: Int
    ) {
        val s0 = iStart.coerceIn(1, curN - 3)
        val s1 = iEnd.coerceIn(s0 + 1, curN - 2)
        val sMid = ((s0 + s1) / 2).coerceIn(s0, s1)
        // Base front, curved leading mid-edge, swept apex tip, concave trailing mid-edge, base rear
        project3D(cx, cy, fov, nodePx[s0] + nodeUx[s0] * nodeTopH[s0] * 0.88f, nodePy[s0] + nodeUy[s0] * nodeTopH[s0] * 0.88f, nodePz[s0] + nodeUz[s0] * nodeTopH[s0] * 0.88f)
        val bfX = projOutX; val bfY = projOutY; val bfZ = projOutZ
        project3D(cx, cy, fov,
            nodePx[sMid] + nodeUx[sMid] * (nodeTopH[sMid] + finH * 0.56f) + nodeTx[sMid] * (sweepBack * 0.14f),
            nodePy[sMid] + nodeUy[sMid] * (nodeTopH[sMid] + finH * 0.56f) + nodeTy[sMid] * (sweepBack * 0.14f),
            nodePz[sMid] + nodeUz[sMid] * (nodeTopH[sMid] + finH * 0.56f) + nodeTz[sMid] * (sweepBack * 0.14f)
        )
        val lfX = projOutX; val lfY = projOutY; val lfZ = projOutZ
        project3D(cx, cy, fov,
            nodePx[sMid] + nodeUx[sMid] * (nodeTopH[sMid] + finH) - nodeTx[sMid] * sweepBack,
            nodePy[sMid] + nodeUy[sMid] * (nodeTopH[sMid] + finH) - nodeTy[sMid] * sweepBack,
            nodePz[sMid] + nodeUz[sMid] * (nodeTopH[sMid] + finH) - nodeTz[sMid] * sweepBack
        )
        val tipX = projOutX; val tipY = projOutY; val tipZ = projOutZ
        project3D(cx, cy, fov,
            nodePx[s1] + nodeUx[s1] * (nodeTopH[s1] + finH * 0.36f) + nodeTx[s1] * (sweepBack * 0.18f),
            nodePy[s1] + nodeUy[s1] * (nodeTopH[s1] + finH * 0.36f) + nodeTy[s1] * (sweepBack * 0.18f),
            nodePz[s1] + nodeUz[s1] * (nodeTopH[s1] + finH * 0.36f) + nodeTz[s1] * (sweepBack * 0.18f)
        )
        val trX = projOutX; val trY = projOutY; val trZ = projOutZ
        project3D(cx, cy, fov, nodePx[s1] + nodeUx[s1] * nodeTopH[s1] * 0.88f, nodePy[s1] + nodeUy[s1] * nodeTopH[s1] * 0.88f, nodePz[s1] + nodeUz[s1] * nodeTopH[s1] * 0.88f)
        val brX = projOutX; val brY = projOutY; val brZ = projOutZ

        val zBase = (bfZ + lfZ + trZ + brZ) * 0.25f
        val zTip = (lfZ + tipZ + trZ) / 3f
        pushQuad(zBase, bfX, bfY, lfX, lfY, trX, trY, brX, brY, fillCol, inkCol, inkW, FLAG_SIL_NOSE or FLAG_SIL_TAIL)
        pushTri(zTip, lfX, lfY, tipX, tipY, trX, trY, if (hasDarkTip) tipCol else fillCol, inkCol, inkW, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
    }

    /** Sculpted 3D ventral pelvic/anal fin riding along the lower spine curve! */
    private fun emitSculptedVentralFin(
        cx: Float, cy: Float, fov: Float,
        iStart: Int, iEnd: Int,
        finH: Float, sweepBack: Float,
        fillCol: Int, inkCol: Int, inkW: Float
    ) {
        val s0 = iStart.coerceIn(1, curN - 3)
        val s1 = iEnd.coerceIn(s0 + 1, curN - 2)
        val sMid = ((s0 + s1) / 2).coerceIn(s0, s1)
        project3D(cx, cy, fov, nodePx[s0] - nodeUx[s0] * nodeBotH[s0] * 0.88f, nodePy[s0] - nodeUy[s0] * nodeBotH[s0] * 0.88f, nodePz[s0] - nodeUz[s0] * nodeBotH[s0] * 0.88f)
        val bfX = projOutX; val bfY = projOutY; val bfZ = projOutZ
        project3D(cx, cy, fov,
            nodePx[sMid] - nodeUx[sMid] * (nodeBotH[sMid] + finH) - nodeTx[sMid] * sweepBack,
            nodePy[sMid] - nodeUy[sMid] * (nodeBotH[sMid] + finH) - nodeTy[sMid] * sweepBack,
            nodePz[sMid] - nodeUz[sMid] * (nodeBotH[sMid] + finH) - nodeTz[sMid] * sweepBack
        )
        val tipX = projOutX; val tipY = projOutY; val tipZ = projOutZ
        project3D(cx, cy, fov, nodePx[s1] - nodeUx[s1] * nodeBotH[s1] * 0.88f, nodePy[s1] - nodeUy[s1] * nodeBotH[s1] * 0.88f, nodePz[s1] - nodeUz[s1] * nodeBotH[s1] * 0.88f)
        val brX = projOutX; val brY = projOutY; val brZ = projOutZ
        pushTri((bfZ + tipZ + brZ) / 3f, bfX, bfY, tipX, tipY, brX, brY, fillCol, inkCol, inkW, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
    }

    private fun emitGpuReefTail(
        canvas: MinamoCanvas,
        forked: Boolean,
        stroked: Boolean,
        pedX: Float, pedY: Float,
        tipX: Float, tipY: Float,
        tailSpan: Float,
        finCol: Int, finInkCol: Int, inkW: Float
    ) {
        val uxS = bUx * tailSpan
        val uyS = bUy * tailSpan
        if (forked) {
            val midX = pedX + (tipX - pedX) * 0.62f
            val midY = pedY + (tipY - pedY) * 0.62f
            canvas.drawTriangleColor(pedX, pedY, tipX + uxS, tipY + uyS, midX, midY, finCol)
            canvas.drawTriangleColor(pedX, pedY, midX, midY, tipX - uxS, tipY - uyS, finCol)
        } else {
            canvas.drawTriangleColor(pedX, pedY, tipX + uxS, tipY + uyS, tipX - uxS, tipY - uyS, finCol)
        }
        if (stroked) {
            canvas.drawLineColor(pedX, pedY, tipX + uxS, tipY + uyS, inkW * 0.82f, finInkCol)
            canvas.drawLineColor(pedX, pedY, tipX - uxS, tipY - uyS, inkW * 0.82f, finInkCol)
        }
    }

    private fun emitGpuReefPectoral(
        canvas: MinamoCanvas,
        cx: Float, cy: Float,
        bodyLen: Float, lengthPx: Float, halfH: Float, widthRatio: Float,
        isLionfish: Boolean, animPhase: Float,
        side: Float, near: Boolean,
        finCol: Int, finInkCol: Int, localWaterBg: Int, inkW: Float, isTrueBlackOled: Boolean
    ) {
        val pAlong = (0.48f - 0.32f) * bodyLen
        val wOut = halfH * widthRatio * (if (isLionfish) 1.38f else 0.96f)
        val wBack = lengthPx * 0.14f
        val wDrop = halfH * (0.38f + 0.14f * sin(animPhase * 1.25f) * side)
        val rx = cx + bFx * pAlong + bRx * (side * halfH * widthRatio * 0.75f) - bUx * (halfH * 0.16f)
        val ry = cy + bFy * pAlong + bRy * (side * halfH * widthRatio * 0.75f) - bUy * (halfH * 0.16f)
        val tx = rx + bRx * (side * wOut) - bFx * wBack - bUx * wDrop
        val ty = ry + bRy * (side * wOut) - bFy * wBack - bUy * wDrop
        val bx = rx - bFx * (lengthPx * 0.09f)
        val by = ry - bFy * (lengthPx * 0.09f)
        val pCol = if (isTrueBlackOled) 0xFF000000.toInt() else if (near) finCol else ((TimeOfDayPalette.lerpColor(finCol, localWaterBg, 0.45f) and 0x00FFFFFF) or (195 shl 24))
        canvas.drawTriangleColor(rx, ry, tx, ty, bx, by, pCol)
        canvas.drawLineColor(rx, ry, tx, ty, inkW * 0.78f, finInkCol)
        canvas.drawLineColor(tx, ty, bx, by, inkW * 0.78f, finInkCol)
    }

    // =========================================================================
    // 2. TRUE 360° VOLUMETRIC 3D MANTA & EAGLE RAY (Multi-Segment Sweeping Wings)
    // =========================================================================

    private fun drawVolumetric3DRay(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        lengthPx: Float,
        halfH: Float,
        marking: MarkingStyle,
        cosYaw: Float,
        sinYaw: Float,
        pitchRad: Float,
        rollRad: Float,
        animPhase: Float,
        dorsalLitCol: Int,
        bodyCol: Int,
        bellyCol: Int,
        accentCol: Int,
        inkCol: Int,
        inkW: Float,
        localWaterBg: Int,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean
    ) {
        val isEagle = (marking == MarkingStyle.SPOTS)
        val fov = (lengthPx * 2.85f).coerceAtLeast(240f)
        val span = (lengthPx * (if (isEagle) 0.54f else 0.64f)).coerceAtLeast(halfH * 2.3f)
        build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)
        primCount = 0

        // Traveling fluid wave undulation from inner shoulder -> mid-wing -> graceful swept wingtip!
        val flap0 = sin(animPhase) * lengthPx * 0.08f
        val flap1 = sin(animPhase - 0.62f) * lengthPx * 0.16f
        val flapTip = sin(animPhase - 1.25f) * lengthPx * 0.25f

        val noseAlong = if (isEagle) lengthPx * 0.46f else lengthPx * 0.34f
        projectLocal3D(cx, cy, fov, noseAlong, 0f, if (isEagle) -halfH * 0.04f else 0f)
        val noseX = projOutX; val noseY = projOutY; val noseZ = projOutZ
        projectLocal3D(cx, cy, fov, lengthPx * 0.06f, 0f, halfH * 0.22f)
        val ridgeX = projOutX; val ridgeY = projOutY; val ridgeZ = projOutZ
        projectLocal3D(cx, cy, fov, -lengthPx * 0.26f, 0f, 0f)
        val backX = projOutX; val backY = projOutY; val backZ = projOutZ

        // Graceful 3-segment undulating 3D whip tail + tiny dorsal base finlet!
        val tailLen = if (isEagle) 1.05f else 0.86f
        projectLocal3D(cx, cy, fov, -lengthPx * (0.26f + tailLen * 0.30f), sin(animPhase * 0.8f) * lengthPx * 0.06f, -halfH * 0.16f)
        val t1x = projOutX; val t1y = projOutY; val t1z = projOutZ
        projectLocal3D(cx, cy, fov, -lengthPx * (0.26f + tailLen * 0.65f), sin(animPhase * 0.8f - 0.9f) * lengthPx * 0.12f, -halfH * 0.28f)
        val t2x = projOutX; val t2y = projOutY; val t2z = projOutZ
        projectLocal3D(cx, cy, fov, -lengthPx * (0.26f + tailLen), sin(animPhase * 0.8f - 1.8f) * lengthPx * 0.17f, -halfH * 0.38f)
        val t3x = projOutX; val t3y = projOutY; val t3z = projOutZ
        pushLine((backZ + t1z) * 0.5f, backX, backY, t1x, t1y, inkCol, inkW * 1.15f)
        pushLine((t1z + t2z) * 0.5f, t1x, t1y, t2x, t2y, inkCol, inkW * 0.88f)
        pushLine((t2z + t3z) * 0.5f, t2x, t2y, t3x, t3y, inkCol, inkW * 0.62f)

        val dorsalVis = bUz >= -0.05f
        val fillCore = if (isTrueBlackOled) 0xFF000000.toInt() else {
            val base = if (dorsalVis) TimeOfDayPalette.lerpColor(bodyCol, dorsalLitCol, 0.45f) else bellyCol
            TimeOfDayPalette.lerpColor(base, localWaterBg, if (isLightSurface) 0.18f else 0.24f) or (0xFF shl 24)
        }
        val fillMid = if (isTrueBlackOled) 0xFF000000.toInt() else {
            val base = if (dorsalVis) bodyCol else TimeOfDayPalette.lerpColor(bellyCol, localWaterBg, 0.12f)
            TimeOfDayPalette.lerpColor(base, localWaterBg, if (isLightSurface) 0.22f else 0.28f) or (0xFF shl 24)
        }
        val fillTip = if (isTrueBlackOled) 0xFF000000.toInt() else {
            val base = if (dorsalVis) TimeOfDayPalette.lerpColor(bodyCol, 0xFF0E1B28.toInt(), 0.24f) else TimeOfDayPalette.lerpColor(bellyCol, localWaterBg, 0.22f)
            TimeOfDayPalette.lerpColor(base, localWaterBg, if (isLightSurface) 0.24f else 0.30f) or (0xFF shl 24)
        }
        val chevCol = (TimeOfDayPalette.lerpColor(accentCol, 0xFFFFFFFF.toInt(), 0.22f) and 0x00FFFFFF) or (155 shl 24)
        val spotCol = (TimeOfDayPalette.lerpColor(accentCol, 0xFFFFFFFF.toInt(), 0.35f) and 0x00FFFFFF) or (205 shl 24)

        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            // Leading edge curve: shoulder -> outer curve -> graceful swept pointed wingtip
            projectLocal3D(cx, cy, fov, lengthPx * 0.28f, side * span * 0.32f, flap0)
            val l1x = projOutX; val l1y = projOutY; val l1z = projOutZ
            projectLocal3D(cx, cy, fov, lengthPx * 0.14f, side * span * 0.68f, flap1)
            val l2x = projOutX; val l2y = projOutY; val l2z = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.08f, side * span * 1.06f, flapTip)
            val tipX = projOutX; val tipY = projOutY; val tipZ = projOutZ
            // Scalloped concave trailing edge: rear wing lobe -> mid trailing -> inner pelvic lobe
            projectLocal3D(cx, cy, fov, -lengthPx * 0.14f, side * span * 0.58f, flap1 * 0.85f)
            val r2x = projOutX; val r2y = projOutY; val r2z = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.22f, side * span * 0.26f, flap0 * 0.72f)
            val r1x = projOutX; val r1y = projOutY; val r1z = projOutZ

            // 3 smooth panels per wing (inner body core + mid curved hydrofoil + swept outer wingtip!)
            val z0 = (noseZ + l1z + r1z + backZ) * 0.25f
            val z1 = (l1z + l2z + r2z + r1z) * 0.25f
            val z2 = (l2z + tipZ + r2z) / 3f
            pushQuad(z0, noseX, noseY, l1x, l1y, r1x, r1y, backX, backY, fillCore, inkCol, inkW * 0.85f, FLAG_SIL_NOSE or FLAG_SIL_TAIL)
            pushQuad(z1, l1x, l1y, l2x, l2y, r2x, r2y, r1x, r1y, fillMid, inkCol, inkW * 0.90f, FLAG_SIL_NOSE or FLAG_SIL_TAIL)
            pushTri(z2, l2x, l2y, tipX, tipY, r2x, r2y, fillTip, inkCol, inkW * 0.95f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)

            if (!isEagle) {
                // Giant Oceanic Manta: Sculpted twin curved cephalic feeding horns + crisp pale shoulder chevrons!
                projectLocal3D(cx, cy, fov, lengthPx * 0.34f, side * span * 0.12f, -halfH * 0.04f)
                val hBaseX = projOutX; val hBaseY = projOutY; val hBaseZ = projOutZ
                projectLocal3D(cx, cy, fov, lengthPx * 0.50f, side * span * 0.16f, -halfH * 0.12f)
                val hTipX = projOutX; val hTipY = projOutY; val hTipZ = projOutZ
                projectLocal3D(cx, cy, fov, lengthPx * 0.36f, side * span * 0.20f, -halfH * 0.06f)
                pushTri((hBaseZ + hTipZ + projOutZ) / 3f + 1.5f, hBaseX, hBaseY, hTipX, hTipY, projOutX, projOutY, fillTip, inkCol, inkW * 0.82f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)

                if (dorsalVis && !isTrueBlackOled) {
                    projectLocal3D(cx, cy, fov, lengthPx * 0.24f, side * span * 0.12f, flap0 * 0.35f + 2f)
                    val c0x = projOutX; val c0y = projOutY
                    projectLocal3D(cx, cy, fov, lengthPx * 0.12f, side * span * 0.42f, flap0 * 0.85f + 2f)
                    val c1x = projOutX; val c1y = projOutY
                    projectLocal3D(cx, cy, fov, lengthPx * 0.01f, side * span * 0.16f, flap0 * 0.45f + 2f)
                    pushTri(z0 + 2f, c0x, c0y, c1x, c1y, projOutX, projOutY, chevCol, 0, 0f, 0)
                }
            } else if (dorsalVis && !isTrueBlackOled) {
                // Spotted Eagle Ray: Crisp 3D constellation of pale ivory dorsal spots across each wing!
                for (sp in 0..4) {
                    val alongF = when (sp) {
                        0 -> 0.16f; 1 -> 0.04f; 2 -> -0.08f; 3 -> 0.06f; else -> -0.05f
                    }
                    val latF = when (sp) {
                        0 -> 0.20f; 1 -> 0.34f; 2 -> 0.22f; 3 -> 0.56f; else -> 0.48f
                    }
                    val lift = if (latF > 0.42f) flap1 * 0.82f else flap0 * 0.72f
                    projectLocal3D(cx, cy, fov, lengthPx * alongF, side * span * latF, lift + 2.2f)
                    val sr = (halfH * (if (sp < 3) 0.085f else 0.068f) * projOutPs).coerceIn(1.5f, 3.8f)
                    pushSpot(projOutZ + 2.5f, projOutX, projOutY, sr, spotCol)
                }
            }
        }
        // Subtle sunlit central dorsal spine ridge
        if (dorsalVis && !isTrueBlackOled) {
            pushLine(ridgeZ + 2.5f, noseX, noseY, ridgeX, ridgeY, (dorsalLitCol and 0x00FFFFFF) or (110 shl 24), inkW * 0.85f)
            pushLine(ridgeZ + 2.5f, ridgeX, ridgeY, backX, backY, (dorsalLitCol and 0x00FFFFFF) or (95 shl 24), inkW * 0.75f)
        }
        flushSortedPrims(canvas)
    }

    // =========================================================================
    // 3. TRUE 360° VOLUMETRIC 3D SEA TURTLE (Teardrop Scute Carapace + Sculpted Head + Hydrofoil Flippers)
    // =========================================================================

    private fun drawVolumetric3DTurtle(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        lengthPx: Float,
        halfH: Float,
        cosYaw: Float,
        sinYaw: Float,
        pitchRad: Float,
        rollRad: Float,
        animPhase: Float,
        dorsalLitCol: Int,
        bodyCol: Int,
        bellyCol: Int,
        accentCol: Int,
        eyeCol: Int,
        inkCol: Int,
        inkW: Float,
        localWaterBg: Int,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean
    ) {
        val fov = (lengthPx * 2.85f).coerceAtLeast(220f)
        val len = lengthPx * 0.35f
        val wShell = lengthPx * 0.27f
        val hShell = (halfH * 0.82f).coerceAtLeast(6f)
        build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)
        primCount = 0

        val strokeLead = sin(animPhase)
        val strokeTip = sin(animPhase - 0.65f)
        val skinFill = if (isTrueBlackOled) 0xFF000000.toInt() else {
            TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.18f) or (0xFF shl 24)
        }
        val skinLit = if (isTrueBlackOled) 0xFF000000.toInt() else {
            TimeOfDayPalette.lerpColor(accentCol, 0xFFD9E6B8.toInt(), 0.24f) or (0xFF shl 24)
        }
        val hindFill = if (isTrueBlackOled) 0xFF000000.toInt() else {
            TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.34f) or (0xFF shl 24)
        }

        // 4 Sweeping 2-Segment Hydrofoil Paddling 3D Flippers!
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            // Front flipper shoulder -> arched elbow -> tapered hydrofoil wingtip
            projectLocal3D(cx, cy, fov, len * 0.56f, side * wShell * 0.72f, -hShell * 0.12f)
            val f0x = projOutX; val f0y = projOutY; val f0z = projOutZ
            projectLocal3D(cx, cy, fov, len * 0.66f, side * wShell * 1.44f, strokeLead * hShell * 0.72f)
            val f1x = projOutX; val f1y = projOutY; val f1z = projOutZ
            projectLocal3D(cx, cy, fov, len * 0.30f, side * wShell * 1.32f, strokeLead * hShell * 0.52f - hShell * 0.10f)
            val fMidRx = projOutX; val fMidRy = projOutY; val fMidRz = projOutZ
            projectLocal3D(cx, cy, fov, -len * 0.04f, side * wShell * 2.08f, strokeTip * hShell * 1.08f - hShell * 0.22f)
            val fTipX = projOutX; val fTipY = projOutY; val fTipZ = projOutZ
            projectLocal3D(cx, cy, fov, len * 0.16f, side * wShell * 0.84f, -hShell * 0.14f)
            val f3x = projOutX; val f3y = projOutY; val f3z = projOutZ
            pushQuad((f0z + f1z + fMidRz + f3z) * 0.25f, f0x, f0y, f1x, f1y, fMidRx, fMidRy, f3x, f3y, skinFill, inkCol, inkW * 0.88f, FLAG_SIL_NOSE or FLAG_SIL_TAIL)
            pushTri((f1z + fTipZ + fMidRz) / 3f, f1x, f1y, fTipX, fTipY, fMidRx, fMidRy, skinLit, inkCol, inkW * 0.92f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)

            // Rear paddling rudder flipper
            projectLocal3D(cx, cy, fov, -len * 0.64f, side * wShell * 0.52f, -hShell * 0.14f)
            val h0x = projOutX; val h0y = projOutY; val h0z = projOutZ
            projectLocal3D(cx, cy, fov, -len * 1.18f, side * wShell * 0.86f, -strokeLead * hShell * 0.32f)
            val h1x = projOutX; val h1y = projOutY; val h1z = projOutZ
            projectLocal3D(cx, cy, fov, -len * 0.94f, side * wShell * 0.24f, -hShell * 0.16f)
            pushTri((h0z + h1z + projOutZ) / 3f, h0x, h0y, h1x, h1y, projOutX, projOutY, hindFill, inkCol, inkW * 0.82f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
        }

        // Sculpted Tapered Reptilian Neck, Head & Turtle Beak (replaces lollipop sphere-on-stick!)
        projectLocal3D(cx, cy, fov, len * 0.72f, 0f, hShell * 0.18f)
        val ntX = projOutX; val ntY = projOutY; val ntZ = projOutZ
        projectLocal3D(cx, cy, fov, len * 0.72f, 0f, -hShell * 0.18f)
        val nbX = projOutX; val nbY = projOutY; val nbZ = projOutZ
        projectLocal3D(cx, cy, fov, len * 1.12f, 0f, hShell * 0.34f)
        val htX = projOutX; val htY = projOutY; val htZ = projOutZ
        projectLocal3D(cx, cy, fov, len * 1.12f, 0f, -hShell * 0.16f)
        val hbX = projOutX; val hbY = projOutY; val hbZ = projOutZ
        projectLocal3D(cx, cy, fov, len * 1.38f, 0f, hShell * 0.06f)
        val bkX = projOutX; val bkY = projOutY; val bkZ = projOutZ
        // Neck & head side cheeks
        pushQuad((ntZ + htZ + hbZ + nbZ) * 0.25f, ntX, ntY, htX, htY, hbX, hbY, nbX, nbY, skinFill, inkCol, inkW * 0.85f, FLAG_SIL_NOSE or FLAG_SIL_TAIL)
        pushTri((htZ + bkZ + hbZ) / 3f + 0.5f, htX, htY, bkX, bkY, hbX, hbY, skinLit, inkCol, inkW * 0.88f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)

        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            if (bRz * side + bFz * 0.5f < -0.2f) continue
            projectLocal3D(cx, cy, fov, len * 1.18f, side * wShell * 0.20f, hShell * 0.16f)
            pushEye(projOutZ + 3f, projOutX, projOutY, (hShell * 0.15f * projOutPs).coerceIn(1.6f, 3.6f), eyeCol, inkCol)
        }

        // Teardrop Domed 3D Carapace Shell (broader shoulders, gently tapered rear + warm amber-olive scutes!)
        for (k in 0 until 8) {
            val c = cos8[k]
            val s = sin8[k]
            val rearTaper = if (c < 0f) (1f + c * 0.26f) else (1f + c * 0.06f)
            projectLocal3D(cx, cy, fov, c * len * 0.96f, s * wShell * rearTaper, -hShell * 0.12f)
            tRimX[k] = projOutX; tRimY[k] = projOutY; tRimZ[k] = projOutZ
            projectLocal3D(cx, cy, fov, c * len * 0.58f, s * wShell * 0.58f * rearTaper, hShell * 0.82f)
            tTopX[k] = projOutX; tTopY[k] = projOutY; tTopZ[k] = projOutZ
        }
        projectLocal3D(cx, cy, fov, len * 0.06f, 0f, hShell * 1.02f)
        val apX = projOutX; val apY = projOutY; val apZ = projOutZ
        projectLocal3D(cx, cy, fov, 0f, 0f, -hShell * 0.20f)
        val plX = projOutX; val plY = projOutY; val plZ = projOutZ

        val plastronFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bellyCol, 0xFFE6DCAA.toInt(), 0.35f) or (0xFF shl 24))
        val scuteEven = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, 0xFF9C864E.toInt(), 0.38f) or (0xFF shl 24))
        val scuteOdd = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, localWaterBg, 0.14f) or (0xFF shl 24))
        val crownFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(dorsalLitCol, 0xFFBFA866.toInt(), 0.28f) or (0xFF shl 24))

        for (k in 0 until 8) {
            val kn = (k + 1) and 7
            pushTri(plZ, plX, plY, tRimX[k], tRimY[k], tRimX[kn], tRimY[kn], plastronFill, inkCol, inkW * 0.85f, FLAG_TRI_EDGE12)
            val sZ = (tRimZ[k] + tRimZ[kn] + tTopZ[kn] + tTopZ[k]) * 0.25f
            pushQuad(sZ, tRimX[k], tRimY[k], tRimX[kn], tRimY[kn], tTopX[kn], tTopY[kn], tTopX[k], tTopY[k], if (k % 2 == 0) scuteEven else scuteOdd, inkCol, inkW * 0.80f, FLAG_SIL_NOSE or FLAG_SIL_LEFT or FLAG_SIL_TAIL)
            pushTri(apZ + 0.5f, apX, apY, tTopX[k], tTopY[k], tTopX[kn], tTopY[kn], crownFill, inkCol, inkW * 0.76f, FLAG_TRI_EDGE12)
        }
        flushSortedPrims(canvas)
    }

    // =========================================================================
    // 4. TRUE 360° VOLUMETRIC 3D GIANT SQUID (Heart Mantle Fins + Tapered Arms + Clubbed Tentacles)
    // =========================================================================

    private fun drawVolumetric3DSquid(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        lengthPx: Float,
        halfH: Float,
        cosYaw: Float,
        sinYaw: Float,
        pitchRad: Float,
        rollRad: Float,
        animPhase: Float,
        dorsalLitCol: Int,
        bodyCol: Int,
        accentCol: Int,
        eyeCol: Int,
        inkCol: Int,
        inkW: Float,
        localWaterBg: Int,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean,
        isBatterySaver: Boolean
    ) {
        val fov = (lengthPx * 2.85f).coerceAtLeast(220f)
        build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)
        primCount = 0

        val pulse = 1f + 0.08f * sin(animPhase * 1.4f)
        val rad = halfH * 0.68f * pulse
        val mantleFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, localWaterBg, 0.20f) or (0xFF shl 24))
        val mantleLit = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(dorsalLitCol, localWaterBg, 0.14f) or (0xFF shl 24))
        val finFill = if (isTrueBlackOled) 0xFF000000.toInt() else ((TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.42f) and 0x00FFFFFF) or (228 shl 24))
        val clubCol = if (isTrueBlackOled) inkCol else ((accentCol and 0x00FFFFFF) or (215 shl 24))

        // 1. Six tapering undulating 3D squid arms behind head collar
        val armCount = if (isBatterySaver) 4 else 6
        val armCol = if (isTrueBlackOled) inkCol else (TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.28f) or (0xFF shl 24))
        for (t in 0 until armCount) {
            val ang = (t.toFloat() / armCount.toFloat()) * (2f * PI.toFloat())
            val offY = cos(ang) * rad * 0.44f
            val offZ = sin(ang) * rad * 0.44f
            val wave1 = sin(animPhase * 1.5f + t * 0.9f) * rad * 0.48f
            val wave2 = sin(animPhase * 1.5f + t * 0.9f - 1.3f) * rad * 0.82f
            projectLocal3D(cx, cy, fov, -lengthPx * 0.06f, offZ, offY)
            val x0 = projOutX; val y0 = projOutY; val z0 = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.26f, offZ + wave1 * 0.6f, offY + wave1 * 0.4f)
            val x1 = projOutX; val y1 = projOutY; val z1 = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.46f, offZ + wave2 * 0.6f, offY + wave2 * 0.4f)
            pushLine((z0 + z1) * 0.5f, x0, y0, x1, y1, armCol, (inkW * 1.75f).coerceIn(1.8f, 3.8f))
            pushLine((z1 + projOutZ) * 0.5f, x1, y1, projOutX, projOutY, inkCol, (inkW * 0.95f).coerceIn(1.1f, 2.2f))
        }

        // 2. Two EXTRA-LONG sweeping hunting tentacles ending in luminous broadened diamond clubs!
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            val w1 = sin(animPhase * 1.3f + side * 0.8f) * rad * 0.72f
            val w2 = sin(animPhase * 1.3f + side * 0.8f - 1.4f) * rad * 1.10f
            val w3 = sin(animPhase * 1.3f + side * 0.8f - 2.6f) * rad * 1.25f
            projectLocal3D(cx, cy, fov, -lengthPx * 0.06f, side * rad * 0.36f, -rad * 0.14f)
            val hx0 = projOutX; val hy0 = projOutY; val hz0 = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.32f, side * rad * 0.62f + w1 * 0.5f, w1 * 0.45f)
            val hx1 = projOutX; val hy1 = projOutY; val hz1 = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.58f, side * rad * 0.72f + w2 * 0.5f, w2 * 0.45f)
            val hx2 = projOutX; val hy2 = projOutY; val hz2 = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.72f, side * rad * 0.68f + w3 * 0.5f, w3 * 0.45f)
            val cTipX = projOutX; val cTipY = projOutY; val cTipZ = projOutZ
            pushLine((hz0 + hz1) * 0.5f, hx0, hy0, hx1, hy1, armCol, inkW * 1.15f)
            pushLine((hz1 + hz2) * 0.5f, hx1, hy1, hx2, hy2, armCol, inkW * 0.95f)
            // Broadened bioluminescent tentacle club!
            projectLocal3D(cx, cy, fov, -lengthPx * 0.64f, side * rad * 0.68f + w2 * 0.5f + rad * 0.24f, w2 * 0.45f + rad * 0.18f)
            val clLx = projOutX; val clLy = projOutY
            projectLocal3D(cx, cy, fov, -lengthPx * 0.64f, side * rad * 0.68f + w2 * 0.5f - rad * 0.24f, w2 * 0.45f - rad * 0.18f)
            pushQuad((hz2 + cTipZ) * 0.5f + 0.5f, hx2, hy2, clLx, clLy, cTipX, cTipY, projOutX, projOutY, clubCol, inkCol, inkW * 0.75f, FLAG_SIL_NOSE or FLAG_SIL_RIGHT or FLAG_SIL_TAIL or FLAG_SIL_LEFT)
        }

        // 3. Sleek Elongated 8-Sided Torpedo Mantle + Sculpted Head Collar!
        projectLocal3D(cx, cy, fov, lengthPx * 0.54f, 0f, 0f)
        val tipX = projOutX; val tipY = projOutY; val tipZ = projOutZ
        for (k in 0 until 8) {
            projectLocal3D(cx, cy, fov, lengthPx * 0.24f, sin8[k] * rad, cos8[k] * rad)
            tTopX[k] = projOutX; tTopY[k] = projOutY; tTopZ[k] = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.08f, sin8[k] * rad * 0.68f, cos8[k] * rad * 0.68f)
            tRimX[k] = projOutX; tRimY[k] = projOutY; tRimZ[k] = projOutZ
        }
        for (k in 0 until 8) {
            val kn = (k + 1) and 7
            val col = if (cos8[k] > 0.15f) mantleLit else mantleFill
            pushTri((tipZ + tTopZ[k] + tTopZ[kn]) / 3f, tipX, tipY, tTopX[k], tTopY[k], tTopX[kn], tTopY[kn], col, inkCol, inkW * 0.85f, FLAG_TRI_EDGE01)
            pushQuad((tTopZ[k] + tTopZ[kn] + tRimZ[k] + tRimZ[kn]) * 0.25f, tTopX[k], tTopY[k], tTopX[kn], tTopY[kn], tRimX[kn], tRimY[kn], tRimX[k], tRimY[k], col, inkCol, inkW * 0.85f, FLAG_SIL_TAIL)
        }
        // Subtle glowing abyssal chromatophore dots along mantle
        if (!isTrueBlackOled) {
            for (d in 0..2) {
                projectLocal3D(cx, cy, fov, lengthPx * (0.04f + d * 0.14f), 0f, rad * (0.86f - d * 0.12f))
                pushSpot(projOutZ + 2.5f, projOutX, projOutY, (rad * 0.16f * projOutPs).coerceIn(1.5f, 3.6f), clubCol)
            }
        }

        // 4. Wide Sculpted Heart/Spade-Shaped Undulating Rear Mantle Fins!
        val finWave = sin(animPhase * 1.4f) * rad * 0.36f
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            projectLocal3D(cx, cy, fov, lengthPx * 0.40f, side * rad * 1.85f, finWave)
            val f1x = projOutX; val f1y = projOutY; val f1z = projOutZ
            projectLocal3D(cx, cy, fov, lengthPx * 0.24f, side * rad * 1.65f, finWave * 0.7f)
            val f2x = projOutX; val f2y = projOutY; val f2z = projOutZ
            projectLocal3D(cx, cy, fov, lengthPx * 0.20f, side * rad * 0.72f, 0f)
            pushQuad((tipZ + f1z + f2z + projOutZ) * 0.25f, tipX, tipY, f1x, f1y, f2x, f2y, projOutX, projOutY, finFill, inkCol, inkW * 0.90f, FLAG_SIL_NOSE or FLAG_SIL_RIGHT or FLAG_SIL_TAIL)
        }

        // 5. Large Luminous Abyssal Eyes near head collar!
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            if (bRz * side + bFz * 0.3f < -0.25f) continue
            projectLocal3D(cx, cy, fov, -lengthPx * 0.05f, side * rad * 0.74f, rad * 0.10f)
            pushEye(projOutZ + 3.5f, projOutX, projOutY, (rad * 0.34f * projOutPs).coerceIn(2.4f, 5.4f), eyeCol, inkCol)
        }
        flushSortedPrims(canvas)
    }

    private fun drawSculpted3DJellyfish(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        halfL: Float,
        halfH: Float,
        dorsalLitCol: Int,
        bodyCol: Int,
        accentCol: Int,
        eyeCol: Int,
        inkCol: Int,
        inkW: Float,
        animPhase: Float,
        fogFactor: Float,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean,
        isBatterySaver: Boolean
    ) {
        val pulse = 0.88f + 0.14f * sin(animPhase)
        val bellRx = halfL * 0.90f * pulse
        val bellRy = halfH * 0.80f / pulse

        // Graceful trailing ribbon tentacles (zero ASCII!)
        val tentCount = if (isBatterySaver) 4 else 6
        strokePaint.strokeWidth = inkW * 0.85f
        for (t in 0 until tentCount) {
            val frac = (t / (tentCount - 1f)) - 0.5f
            val baseX = cx + frac * bellRx * 1.32f
            val lenT = bellRy * (2.15f + (1f - abs(frac) * 1.4f) * 0.9f)
            val sway1 = sin(animPhase - 0.7f + t * 0.85f) * bellRx * 0.24f
            val sway2 = sin(animPhase - 1.6f + t * 0.85f) * bellRx * 0.36f
            strokePaint.color = ((if (t % 2 == 0) accentCol else bodyCol) and 0x00FFFFFF) or (165 shl 24)
            shapePath.rewind()
            shapePath.moveTo(baseX, cy + bellRy * 0.08f)
            shapePath.quadTo(baseX + sway1, cy + lenT * 0.48f, baseX + sway2, cy + lenT)
            canvas.drawPath(shapePath, strokePaint)
        }

        // Translucent 3D Domed Bell + Inner Rim Perspective Oval
        shapePath.rewind()
        shapePath.moveTo(cx - bellRx, cy + bellRy * 0.05f)
        shapePath.cubicTo(cx - bellRx * 0.98f, cy - bellRy * 1.24f, cx + bellRx * 0.98f, cy - bellRy * 1.24f, cx + bellRx, cy + bellRy * 0.05f)
        shapePath.quadTo(cx, cy + bellRy * 0.34f, cx - bellRx, cy + bellRy * 0.05f)
        shapePath.close()

        if (!isTrueBlackOled) {
            val bellAlpha = ((if (isLightSurface) 108f else 94f) * (1f - fogFactor * 0.4f)).toInt().coerceIn(40, 118)
            fillPaint.color = (bodyCol and 0x00FFFFFF) or (bellAlpha shl 24)
            canvas.drawPath(shapePath, fillPaint)
            // Luminous sunlit upper dome highlight crescent
            fillPaint.color = (dorsalLitCol and 0x00FFFFFF) or ((bellAlpha * 0.65f).toInt() shl 24)
            canvas.drawOval(cx - bellRx * 0.62f, cy - bellRy * 0.82f, cx + bellRx * 0.62f, cy - bellRy * 0.28f, fillPaint)
            // 3D translucent underside aperture rim
            fillPaint.color = (accentCol and 0x00FFFFFF) or ((bellAlpha * 0.55f).toInt() shl 24)
            canvas.drawOval(cx - bellRx * 0.90f, cy - bellRy * 0.10f, cx + bellRx * 0.90f, cy + bellRy * 0.24f, fillPaint)
        }
        strokePaint.color = inkCol
        strokePaint.strokeWidth = inkW
        canvas.drawPath(shapePath, strokePaint)
        // Subtle glowing inner radial dome ribs
        strokePaint.color = (eyeCol and 0x00FFFFFF) or (110 shl 24)
        strokePaint.strokeWidth = inkW * 0.65f
        canvas.drawLine(cx, cy - bellRy * 0.88f, cx - bellRx * 0.36f, cy + bellRy * 0.02f, strokePaint)
        canvas.drawLine(cx, cy - bellRy * 0.88f, cx + bellRx * 0.36f, cy + bellRy * 0.02f, strokePaint)
    }

    // =========================================================================
    // 5. CLEAN NON-ASCII SCULPTED SEABED FAUNA (CRAB, SHRIMP, CONCH)
    // =========================================================================

    private fun drawSculptedCrab(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        lengthPx: Float,
        halfH: Float,
        dorsalLitCol: Int,
        bodyCol: Int,
        accentCol: Int,
        eyeCol: Int,
        inkCol: Int,
        inkW: Float,
        localWaterBg: Int,
        animPhase: Float,
        isChomping: Boolean,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean
    ) {
        val halfL = lengthPx * 0.5f
        val bodyFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, localWaterBg, if (isLightSurface) 0.25f else 0.32f) or (0xFF shl 24))
        val clawFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.24f) or (0xFF shl 24))

        // 3 pairs of jointed scurrying legs
        strokePaint.color = inkCol
        strokePaint.strokeWidth = inkW * 0.95f
        for (side in -1..1 step 2) {
            for (leg in 0..2) {
                val stride = sin(animPhase * 2.2f + leg * 1.4f + side) * halfH * 0.22f
                val bx = cx + side * halfL * (0.42f + leg * 0.12f)
                val by = cy + halfH * (0.05f + leg * 0.14f)
                val kx = bx + side * halfL * 0.26f
                val ky = by - halfH * 0.18f + stride * 0.5f
                val fx = kx + side * halfL * 0.18f
                val fy = cy + halfH * 0.68f + stride
                canvas.drawLine(bx, by, kx, ky, strokePaint)
                canvas.drawLine(kx, ky, fx, fy, strokePaint)
            }
            // Raised articulated pincer claw
            val snap = if (isChomping) sin(animPhase * 6f) * halfH * 0.25f else sin(animPhase) * halfH * 0.08f
            val armX = cx + side * halfL * 0.68f
            val armY = cy - halfH * 0.55f + snap
            canvas.drawLine(cx + side * halfL * 0.44f, cy - halfH * 0.10f, armX, armY, strokePaint)
            fillPaint.color = clawFill
            canvas.drawOval(armX - halfL * 0.18f, armY - halfH * 0.28f, armX + halfL * 0.18f, armY + halfH * 0.18f, fillPaint)
            canvas.drawOval(armX - halfL * 0.18f, armY - halfH * 0.28f, armX + halfL * 0.18f, armY + halfH * 0.18f, strokePaint)
        }

        // Domed 3D carapace + sunlit upper highlight + twin eye stalks
        fillPaint.color = bodyFill
        canvas.drawOval(cx - halfL * 0.62f, cy - halfH * 0.45f, cx + halfL * 0.62f, cy + halfH * 0.42f, fillPaint)
        if (!isTrueBlackOled) {
            fillPaint.color = (dorsalLitCol and 0x00FFFFFF) or (90 shl 24)
            canvas.drawOval(cx - halfL * 0.42f, cy - halfH * 0.38f, cx + halfL * 0.42f, cy - halfH * 0.06f, fillPaint)
        }
        canvas.drawOval(cx - halfL * 0.62f, cy - halfH * 0.45f, cx + halfL * 0.62f, cy + halfH * 0.42f, strokePaint)

        for (side in -1..1 step 2) {
            val ex = cx + side * halfL * 0.22f
            val ey = cy - halfH * 0.62f
            canvas.drawLine(ex, cy - halfH * 0.36f, ex, ey, strokePaint)
            canvas.drawCircleColor(ex, ey, (halfH * 0.15f).coerceIn(1.8f, 3.6f), eyeCol)
        }
    }

    private fun drawSculptedShrimp(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        lengthPx: Float,
        halfH: Float,
        facingRight: Boolean,
        dorsalLitCol: Int,
        bodyCol: Int,
        accentCol: Int,
        eyeCol: Int,
        inkCol: Int,
        inkW: Float,
        localWaterBg: Int,
        animPhase: Float,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean
    ) {
        val dir = if (facingRight) 1f else -1f
        val halfL = lengthPx * 0.5f
        val bodyFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, localWaterBg, if (isLightSurface) 0.22f else 0.30f) or (0xFF shl 24))
        val wag = sin(animPhase * 1.8f) * halfH * 0.18f

        // Long sweeping curved shrimp antennae
        strokePaint.color = (accentCol and 0x00FFFFFF) or (175 shl 24)
        strokePaint.strokeWidth = inkW * 0.68f
        shapePath.rewind()
        shapePath.moveTo(cx + dir * halfL * 0.58f, cy - halfH * 0.08f)
        shapePath.quadTo(cx + dir * halfL * 1.12f, cy - halfH * 0.72f + wag, cx + dir * halfL * 1.38f, cy - halfH * 0.28f + wag)
        canvas.drawPath(shapePath, strokePaint)

        // Arched segmented shrimp torso
        shapePath.rewind()
        shapePath.moveTo(cx + dir * halfL * 0.68f, cy + halfH * 0.06f)
        shapePath.quadTo(cx + dir * halfL * 0.10f, cy - halfH * 0.76f, cx - dir * halfL * 0.72f, cy + halfH * 0.12f + wag)
        shapePath.lineTo(cx - dir * halfL * 0.94f, cy + halfH * 0.42f + wag)
        shapePath.quadTo(cx - dir * halfL * 0.15f, cy + halfH * 0.10f, cx + dir * halfL * 0.68f, cy + halfH * 0.06f)
        shapePath.close()
        fillPaint.color = bodyFill
        canvas.drawPath(shapePath, fillPaint)
        strokePaint.color = inkCol
        strokePaint.strokeWidth = inkW * 0.92f
        canvas.drawPath(shapePath, strokePaint)

        // Subtle dorsal segment highlight + crisp eye dot
        if (!isTrueBlackOled) {
            strokePaint.color = (dorsalLitCol and 0x00FFFFFF) or (130 shl 24)
            strokePaint.strokeWidth = inkW * 0.65f
            canvas.drawLine(cx + dir * halfL * 0.18f, cy - halfH * 0.30f, cx - dir * halfL * 0.25f, cy - halfH * 0.22f, strokePaint)
        }
        canvas.drawCircleColor(cx + dir * halfL * 0.52f, cy - halfH * 0.10f, (halfH * 0.15f).coerceIn(1.6f, 3.2f), eyeCol)
    }

    private fun drawSculptedConch(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        lengthPx: Float,
        halfH: Float,
        facingRight: Boolean,
        dorsalLitCol: Int,
        bodyCol: Int,
        accentCol: Int,
        eyeCol: Int,
        inkCol: Int,
        inkW: Float,
        localWaterBg: Int,
        animPhase: Float,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean
    ) {
        val dir = if (facingRight) 1f else -1f
        val halfL = lengthPx * 0.5f
        val shellFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, localWaterBg, if (isLightSurface) 0.24f else 0.30f) or (0xFF shl 24))
        val footFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.32f) or (0xFF shl 24))
        val feelerSway = sin(animPhase * 1.4f) * halfH * 0.12f

        // Gliding muscular foot + feeler stalk
        fillPaint.color = footFill
        canvas.drawOval(cx - halfL * 0.58f, cy + halfH * 0.12f, cx + halfL * 0.80f, cy + halfH * 0.56f, fillPaint)
        strokePaint.color = inkCol
        strokePaint.strokeWidth = inkW * 0.85f
        canvas.drawLine(cx + dir * halfL * 0.62f, cy + halfH * 0.18f, cx + dir * halfL * 0.88f, cy - halfH * 0.22f + feelerSway, strokePaint)
        canvas.drawCircleColor(cx + dir * halfL * 0.88f, cy - halfH * 0.22f + feelerSway, (halfH * 0.12f).coerceIn(1.4f, 2.8f), eyeCol)

        // Coiled conical 3D sea shell + curved whorl ribs (zero '@' ASCII!)
        shapePath.rewind()
        shapePath.moveTo(cx - dir * halfL * 0.86f, cy + halfH * 0.14f)
        shapePath.quadTo(cx - dir * halfL * 0.20f, cy - halfH * 0.92f, cx + dir * halfL * 0.52f, cy - halfH * 0.16f)
        shapePath.quadTo(cx + dir * halfL * 0.66f, cy + halfH * 0.30f, cx + dir * halfL * 0.18f, cy + halfH * 0.36f)
        shapePath.lineTo(cx - dir * halfL * 0.86f, cy + halfH * 0.14f)
        shapePath.close()
        fillPaint.color = shellFill
        canvas.drawPath(shapePath, fillPaint)
        if (!isTrueBlackOled) {
            fillPaint.color = (dorsalLitCol and 0x00FFFFFF) or (85 shl 24)
            canvas.drawOval(cx - halfL * 0.28f, cy - halfH * 0.52f, cx + halfL * 0.34f, cy - halfH * 0.08f, fillPaint)
        }
        strokePaint.color = inkCol
        strokePaint.strokeWidth = inkW
        canvas.drawPath(shapePath, strokePaint)
        // Curved shell whorl suture lines
        strokePaint.strokeWidth = inkW * 0.72f
        canvas.drawLine(cx - dir * halfL * 0.10f, cy - halfH * 0.44f, cx - dir * halfL * 0.24f, cy + halfH * 0.24f, strokePaint)
        canvas.drawLine(cx - dir * halfL * 0.42f, cy - halfH * 0.20f, cx - dir * halfL * 0.50f, cy + halfH * 0.18f, strokePaint)
    }

    // =========================================================================
    // 3D MATH, STYLIZED LIGHTING & ZERO-ALLOCATION PAINTER'S SORT FLUSH
    // =========================================================================

    private fun build3DBasis(cosYaw: Float, sinYaw: Float, pitchRad: Float, rollRad: Float) {
        val cp = cos(pitchRad)
        val sp = sin(pitchRad)
        // Forward F: +X right, +Y down, +Z toward viewer (-sinYaw!)
        val fx = cosYaw * cp
        val fy = sp
        val fz = -sinYaw * cp

        // Initial right R perpendicular to F in XZ plane
        var rx = sinYaw
        var ry = 0f
        var rz = cosYaw
        val rl0 = sqrt(rx * rx + rz * rz).coerceAtLeast(0.001f)
        rx /= rl0; rz /= rl0

        // Dorsal Up U = R x F (force uy <= 0 so dorsal ridge always faces upward toward screen top!)
        var ux = ry * fz - rz * fy
        var uy = rz * fx - rx * fz
        var uz = rx * fy - ry * fx
        val ul = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(0.001f)
        ux /= ul; uy /= ul; uz /= ul
        if (uy > 0f) {
            ux = -ux; uy = -uy; uz = -uz
        }

        // Re-orthogonalize R = F x U
        rx = fy * uz - fz * uy
        ry = fz * ux - fx * uz
        rz = fx * uy - fy * ux
        val rl = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.001f)
        rx /= rl; ry /= rl; rz /= rl

        // Apply banking roll around forward axis F
        val cr = cos(rollRad)
        val sr = sin(rollRad)
        bFx = fx; bFy = fy; bFz = fz
        bRx = rx * cr + ux * sr; bRy = ry * cr + uy * sr; bRz = rz * cr + uz * sr
        bUx = ux * cr - rx * sr; bUy = uy * cr - ry * sr; bUz = uz * cr - rz * sr
    }

    private fun project3D(cx: Float, cy: Float, fov: Float, x: Float, y: Float, z: Float) {
        val ps = fov / (fov - z).coerceAtLeast(40f)
        projOutX = cx + x * ps
        projOutY = cy + y * ps
        projOutZ = z
        projOutPs = ps
    }

    private fun projectLocal3D(cx: Float, cy: Float, fov: Float, along: Float, lat: Float, vert: Float) {
        val x = bFx * along + bRx * lat + bUx * vert
        val y = bFy * along + bRy * lat + bUy * vert
        val z = bFz * along + bRz * lat + bUz * vert
        project3D(cx, cy, fov, x, y, z)
    }

    private fun evalFishProfile(plan: BodyPlan, s: Float, tailStart: Float, halfH: Float, maxW: Float) {
        if (plan == BodyPlan.EEL) {
            // Muscular reptilian moray / sinuous oarfish body with slightly broadened head!
            val headBulk = if (s < 0.20f) (1.0f + 0.22f * sin((s / 0.20f) * PI.toFloat())) else 1.0f
            val taper = (1f - s * 0.62f) * sin((s * 0.93f + 0.07f) * PI.toFloat()).coerceAtLeast(0.16f) * headBulk
            profTopH = halfH * taper
            profBotH = halfH * taper * 0.92f
            profHalfW = maxW * taper
            return
        }
        if (s > tailStart) {
            val t = ((s - tailStart) / (1f - tailStart)).coerceIn(0f, 1f)
            if (plan == BodyPlan.WHALE || plan == BodyPlan.ORCA || plan == BodyPlan.DOLPHIN) {
                // Sleek muscular caudal peduncle tapering cleanly into sculpted 3D horizontal flukes!
                profTopH = halfH * (0.20f - 0.08f * t)
                profBotH = halfH * (0.18f - 0.07f * t)
                profHalfW = maxW * (0.20f - 0.05f * t)
                return
            }
            if (plan == BodyPlan.COELACANTH) {
                profTopH = halfH * (0.34f + 0.42f * t)
                profBotH = halfH * (0.34f + 0.42f * t)
                profHalfW = maxW * (0.26f * (1f - t * 0.55f))
                return
            }
            val flare = when (plan) {
                BodyPlan.SWORDFISH, BodyPlan.TUNA -> 0.15f + 1.32f * t.pow(0.82f)
                BodyPlan.MAHI_MAHI, BodyPlan.BARRACUDA, BodyPlan.PELAGIC_FAST -> 0.18f + 1.12f * t.pow(0.84f)
                BodyPlan.SHARK -> 0.17f + 1.08f * t.pow(0.82f)
                BodyPlan.WHALE_SHARK -> 0.20f + 1.18f * t.pow(0.84f)
                BodyPlan.PUFFER -> 0.24f + 0.40f * t
                else -> 0.22f + 0.68f * t.pow(0.90f)
            }
            profTopH = halfH * flare * when (plan) {
                BodyPlan.SHARK -> 1.44f       // Dramatic heterocercal upper shark caudal lobe!
                BodyPlan.WHALE_SHARK -> 1.28f
                else -> 1.0f
            }
            profBotH = halfH * flare * when (plan) {
                BodyPlan.SHARK -> 0.72f       // Shorter sharp lower shark lobe!
                BodyPlan.WHALE_SHARK -> 0.90f
                else -> 1.0f
            }
            profHalfW = maxW * max(0.06f, 0.16f * (1f - t * 0.75f))
            return
        }

        val u = (s / tailStart).coerceIn(0f, 1f)
        val girth = sin(u.pow(0.68f) * PI.toFloat()).coerceAtLeast(0f)
        profHalfW = maxW * (0.16f + 0.84f * girth)

        when (plan) {
            BodyPlan.WHALE -> {
                // Humpback Whale: Long flat-topped broad rostrum + massive curved pleated throat pouch + slim tail stock!
                val snoutWide = if (u < 0.32f) (0.38f + 0.62f * (u / 0.32f).pow(0.55f)) else sin(u.pow(0.70f) * PI.toFloat()).coerceAtLeast(0.16f)
                profHalfW = maxW * snoutWide.coerceIn(0.18f, 1.0f)
                profTopH = halfH * when {
                    u < 0.24f -> 0.22f + 0.34f * (u / 0.24f).pow(0.75f)
                    else -> 0.18f + 0.76f * sin(u.pow(0.82f) * PI.toFloat()).coerceAtLeast(0f)
                }
                // Iconic deep curved ventral pleated throat bulge!
                val pouch = sin((u * 1.35f).coerceIn(0f, 1f) * PI.toFloat()).coerceAtLeast(0f)
                profBotH = halfH * (0.16f + 0.62f * sin(u.pow(0.76f) * PI.toFloat()).coerceAtLeast(0f) + 0.38f * pouch)
            }
            BodyPlan.ORCA -> {
                // Killer Whale: Smooth blunt rounded melon head (no pointy snout!) + muscular hydrodynamic barrel!
                val bluntHead = sin(u.pow(0.56f) * PI.toFloat()).coerceAtLeast(0f)
                profTopH = halfH * (0.18f + 0.90f * bluntHead)
                profBotH = halfH * (0.16f + 0.74f * bluntHead)
                profHalfW = maxW * (0.24f + 0.76f * bluntHead)
            }
            BodyPlan.DOLPHIN -> {
                // Bottlenose Dolphin: Distinct slender protruding beak -> bulbous rounded melon forehead -> sleek arch!
                if (u < 0.15f) {
                    val t0 = u / 0.15f
                    profTopH = halfH * (0.11f + 0.14f * t0)
                    profBotH = halfH * (0.09f + 0.15f * t0)
                    profHalfW = maxW * (0.14f + 0.18f * t0)
                } else if (u < 0.30f) {
                    val t1 = (u - 0.15f) / 0.15f
                    val melon = t1.pow(0.60f)
                    profTopH = halfH * (0.25f + 0.68f * melon)
                    profBotH = halfH * (0.24f + 0.48f * melon)
                    profHalfW = maxW * (0.32f + 0.62f * melon)
                } else {
                    val arch = sin(u.pow(0.78f) * PI.toFloat()).coerceAtLeast(0f)
                    profTopH = halfH * (0.14f + 0.84f * arch)
                    profBotH = halfH * (0.13f + 0.66f * arch)
                }
            }
            BodyPlan.WHALE_SHARK -> {
                // Whale Shark: Wide, broad, flat-fronted filter-feeding head tapering smoothly back!
                val wideHead = sin((u * 0.88f + 0.12f).pow(0.62f) * PI.toFloat()).coerceAtLeast(0.16f)
                profHalfW = maxW * wideHead
                profTopH = halfH * (0.22f + 0.68f * sin(u.pow(0.68f) * PI.toFloat()).coerceAtLeast(0f))
                profBotH = halfH * (0.20f + 0.66f * sin(u.pow(0.72f) * PI.toFloat()).coerceAtLeast(0f))
            }
            BodyPlan.SHARK -> {
                // Reef Shark: Sleek pointed hydrofoil snout overhanging ventral jaw + muscular dorsal arch!
                val arch = sin(u.pow(0.72f) * PI.toFloat()).coerceAtLeast(0f)
                val jawIndent = if (u in 0.08f..0.22f) 0.16f * sin(((u - 0.08f) / 0.14f) * PI.toFloat()) else 0f
                profTopH = halfH * (0.14f + 0.88f * arch)
                profBotH = halfH * (0.12f + 0.62f * arch - jawIndent).coerceAtLeast(0.10f)
            }
            BodyPlan.SWORDFISH -> {
                // Blue Marlin / Swordfish: High muscular shoulders behind head tapering smoothly into razor-slim peduncle!
                val shoulder = sin(u.pow(0.62f) * PI.toFloat()).coerceAtLeast(0f)
                profTopH = halfH * (0.14f + 0.90f * shoulder)
                profBotH = halfH * (0.13f + 0.72f * shoulder)
            }
            BodyPlan.TUNA -> {
                // Yellowfin Tuna: Plump muscular bullet-teardrop peaking mid-front, pinching to ultra-thin peduncle!
                val bullet = sin(u.pow(0.68f) * PI.toFloat()).coerceAtLeast(0f).pow(0.92f)
                profTopH = halfH * (0.12f + 0.98f * bullet)
                profBotH = halfH * (0.12f + 0.94f * bullet)
                profHalfW = maxW * (0.14f + 0.86f * bullet)
            }
            BodyPlan.MAHI_MAHI -> {
                // Mahi-Mahi (Golden Dorado): Iconic steep near-vertical blunt forehead crest tapering smoothly to tail!
                val crest = if (u < 0.16f) (0.30f + 0.76f * (u / 0.16f).pow(0.38f)) else (1.06f * (1f - ((u - 0.16f) / 0.84f).pow(0.88f))).coerceAtLeast(0.15f)
                profTopH = halfH * crest
                profBotH = halfH * (0.16f + 0.74f * sin(u.pow(0.62f) * PI.toFloat()).coerceAtLeast(0f))
            }
            BodyPlan.BARRACUDA -> {
                // Great Barracuda: Razor-straight elongated pike torpedo (long flat back & belly)!
                val pike = sin(u.pow(0.65f) * PI.toFloat()).coerceAtLeast(0f).pow(0.42f)
                profTopH = halfH * (0.16f + 0.74f * pike)
                profBotH = halfH * (0.14f + 0.70f * pike)
            }
            BodyPlan.COELACANTH -> {
                // Ancient Coelacanth: Thick stocky armored prehistoric body with broad muscular tail base!
                val stocky = sin(u.pow(0.76f) * PI.toFloat()).coerceAtLeast(0f).pow(0.65f)
                profTopH = halfH * (0.28f + 0.76f * stocky)
                profBotH = halfH * (0.26f + 0.74f * stocky)
            }
            BodyPlan.PUFFER -> {
                val round = sin(u.pow(0.86f) * PI.toFloat()).coerceAtLeast(0f)
                profTopH = halfH * (0.18f + 0.84f * round)
                profBotH = halfH * (0.20f + 0.92f * round)
            }
            BodyPlan.REEF_TALL -> {
                val diamond = sin(u.pow(0.82f) * PI.toFloat()).coerceAtLeast(0f).pow(0.80f)
                profTopH = halfH * (0.16f + 0.96f * diamond)
                profBotH = halfH * (0.16f + 0.88f * diamond)
            }
            BodyPlan.GOBY -> {
                val arch = sin(u.pow(0.70f) * PI.toFloat()).coerceAtLeast(0f)
                profTopH = halfH * (0.20f + 0.92f * arch)
                profBotH = halfH * (0.22f + 0.28f * arch)
            }
            else -> {
                val oval = sin(u.pow(0.78f) * PI.toFloat()).coerceAtLeast(0f)
                profTopH = halfH * (0.17f + 0.84f * oval)
                profBotH = halfH * (0.17f + 0.82f * oval)
            }
        }
    }

    /**
     * Soft 3-step botanical/editorial lighting blended gently with local water tone
     * (keeps Minamo's refined aesthetic + pure #FF000000 occlusion on AMOLED!).
     */
    private fun computeStylizedFill(
        baseCol: Int,
        dorsalCol: Int,
        bellyCol: Int,
        avgCa: Float,
        avgNy: Float,
        avgNz: Float,
        avgZ: Float,
        len: Float,
        localWaterBg: Int,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean
    ): Int {
        if (isTrueBlackOled) return 0xFF000000.toInt()
        val rawSun = (-avgNy * 0.76f + avgNz * 0.28f + 0.44f).coerceIn(0f, 1f)
        val cel = when {
            rawSun > 0.66f -> 1.0f
            rawSun > 0.34f -> 0.58f
            else -> 0.20f
        }
        val surfaceTone = when {
            avgCa > 0.15f -> TimeOfDayPalette.lerpColor(baseCol, dorsalCol, avgCa.coerceAtMost(1f))
            avgCa < -0.15f -> TimeOfDayPalette.lerpColor(baseCol, bellyCol, (-avgCa).coerceAtMost(1f))
            else -> baseCol
        }
        val litMul = 0.70f + 0.42f * cel
        val r = (((surfaceTone shr 16) and 0xFF) * litMul).toInt().coerceIn(0, 255)
        val g = (((surfaceTone shr 8) and 0xFF) * litMul).toInt().coerceIn(0, 255)
        val b = ((surfaceTone and 0xFF) * (0.72f + 0.40f * cel)).toInt().coerceIn(0, 255)
        val litCol = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

        val richness = if (isLightSurface) 0.72f else 0.66f
        val depthFog = ((-avgZ / (len * 1.4f)) * 0.26f).coerceIn(0f, 0.30f)
        val waterMix = (1f - richness * (1f - depthFog)).coerceIn(0.10f, 0.65f)
        return TimeOfDayPalette.lerpColor(litCol, localWaterBg, waterMix) or (0xFF shl 24)
    }

    private fun pushQuad(
        z: Float,
        x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float,
        fillCol: Int, inkCol: Int, inkW: Float, flags: Int
    ) {
        val idx = primCount
        if (idx >= maxPrims) return
        primCount = idx + 1
        pKind[idx] = KIND_QUAD
        pZ[idx] = z
        pX0[idx] = x0; pY0[idx] = y0
        pX1[idx] = x1; pY1[idx] = y1
        pX2[idx] = x2; pY2[idx] = y2
        pX3[idx] = x3; pY3[idx] = y3
        pCol0[idx] = fillCol
        pCol1[idx] = inkCol
        pW[idx] = inkW
        pFlags[idx] = flags
        pOrder[idx] = idx
    }

    private fun pushTri(
        z: Float,
        x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float,
        fillCol: Int, inkCol: Int, inkW: Float, flags: Int
    ) {
        val idx = primCount
        if (idx >= maxPrims) return
        primCount = idx + 1
        pKind[idx] = KIND_TRI
        pZ[idx] = z
        pX0[idx] = x0; pY0[idx] = y0
        pX1[idx] = x1; pY1[idx] = y1
        pX2[idx] = x2; pY2[idx] = y2
        pCol0[idx] = fillCol
        pCol1[idx] = inkCol
        pW[idx] = inkW
        pFlags[idx] = flags
        pOrder[idx] = idx
    }

    private fun pushLine(z: Float, x0: Float, y0: Float, x1: Float, y1: Float, col: Int, width: Float) {
        val idx = primCount
        if (idx >= maxPrims) return
        primCount = idx + 1
        pKind[idx] = KIND_LINE
        pZ[idx] = z
        pX0[idx] = x0; pY0[idx] = y0
        pX1[idx] = x1; pY1[idx] = y1
        pCol0[idx] = col
        pW[idx] = width
        pOrder[idx] = idx
    }

    private fun pushEye(z: Float, x: Float, y: Float, radius: Float, irisCol: Int, inkCol: Int, isHeadDome: Boolean = false) {
        val idx = primCount
        if (idx >= maxPrims) return
        primCount = idx + 1
        pKind[idx] = if (isHeadDome) KIND_DOME else KIND_EYE
        pZ[idx] = z
        pX0[idx] = x; pY0[idx] = y
        pW[idx] = radius
        pCol0[idx] = irisCol
        pCol1[idx] = inkCol
        pOrder[idx] = idx
    }

    private fun pushSpot(z: Float, x: Float, y: Float, radius: Float, col: Int) {
        val idx = primCount
        if (idx >= maxPrims) return
        primCount = idx + 1
        pKind[idx] = KIND_SPOT
        pZ[idx] = z
        pX0[idx] = x; pY0[idx] = y
        pW[idx] = radius
        pCol0[idx] = col
        pOrder[idx] = idx
    }

    private fun flushSortedPrims(canvas: MinamoCanvas) {
        val count = primCount
        if (count <= 0) return

        // Zero-allocation insertion sort ascending by Z (lowest Z farthest -> highest Z closest last!)
        for (i in 1 until count) {
            val kIdx = pOrder[i]
            val kZ = pZ[kIdx]
            var j = i - 1
            while (j >= 0 && pZ[pOrder[j]] > kZ) {
                pOrder[j + 1] = pOrder[j]
                j--
            }
            pOrder[j + 1] = kIdx
        }

        for (i in 0 until count) {
            val id = pOrder[i]
            when (pKind[id]) {
                KIND_QUAD -> {
                    val x0 = pX0[id]; val y0 = pY0[id]
                    val x1 = pX1[id]; val y1 = pY1[id]
                    val x2 = pX2[id]; val y2 = pY2[id]
                    val x3 = pX3[id]; val y3 = pY3[id]
                    canvas.drawQuadColor(x0, y0, x1, y1, x2, y2, x3, y3, pCol0[id])
                    val fl = pFlags[id]
                    if (fl != 0) {
                        val ink = pCol1[id]
                        val w = pW[id]
                        if ((fl and FLAG_DORSAL_GLINT) != 0) {
                            canvas.drawLineColor(x0, y0, x3, y3, w * 0.82f, 0x56FFFFFF)
                        }
                        if ((fl and FLAG_BAND_RIM) != 0) {
                            canvas.drawLineColor(x0, y0, x1, y1, w * 0.58f, 0x5A16100E)
                        }
                        if ((fl and FLAG_SIL_LEFT) != 0) canvas.drawLineColor(x0, y0, x3, y3, w, ink)
                        if ((fl and FLAG_SIL_RIGHT) != 0) canvas.drawLineColor(x1, y1, x2, y2, w, ink)
                        if ((fl and FLAG_SIL_TAIL) != 0) canvas.drawLineColor(x3, y3, x2, y2, w, ink)
                        if ((fl and FLAG_SIL_NOSE) != 0) canvas.drawLineColor(x0, y0, x1, y1, w, ink)
                    }
                }
                KIND_TRI -> {
                    val x0 = pX0[id]; val y0 = pY0[id]
                    val x1 = pX1[id]; val y1 = pY1[id]
                    val x2 = pX2[id]; val y2 = pY2[id]
                    canvas.drawTriangleColor(x0, y0, x1, y1, x2, y2, pCol0[id])
                    val fl = pFlags[id]
                    if (fl != 0) {
                        val ink = pCol1[id]
                        val w = pW[id]
                        if ((fl and FLAG_TRI_EDGE01) != 0) canvas.drawLineColor(x0, y0, x1, y1, w, ink)
                        if ((fl and FLAG_TRI_EDGE12) != 0) canvas.drawLineColor(x1, y1, x2, y2, w, ink)
                        if ((fl and FLAG_TRI_EDGE20) != 0) canvas.drawLineColor(x2, y2, x0, y0, w, ink)
                    }
                }
                KIND_LINE -> {
                    canvas.drawLineColor(pX0[id], pY0[id], pX1[id], pY1[id], pW[id], pCol0[id])
                }
                KIND_EYE -> {
                    val ex = pX0[id]; val ey = pY0[id]; val r = pW[id]
                    canvas.drawCircleColor(ex, ey, r * 1.18f, pCol1[id])
                    canvas.drawCircleColor(ex, ey, r, pCol0[id])
                    canvas.drawCircleColor(ex, ey, r * 0.56f, 0xFF07141F.toInt())
                    canvas.drawCircleColor(ex - r * 0.26f, ey - r * 0.26f, (r * 0.28f).coerceAtLeast(0.75f), 0xFFFFFFFF.toInt())
                }
                KIND_DOME -> {
                    val hx = pX0[id]; val hy = pY0[id]; val r = pW[id]
                    canvas.drawCircleColor(hx, hy, r * 1.10f, pCol1[id])
                    canvas.drawCircleColor(hx, hy, r, pCol0[id])
                }
                KIND_SPOT -> {
                    canvas.drawCircleColor(pX0[id], pY0[id], pW[id], pCol0[id])
                }
            }
        }
    }

    companion object {
        private const val KIND_QUAD: Byte = 0
        private const val KIND_TRI: Byte = 1
        private const val KIND_LINE: Byte = 2
        private const val KIND_EYE: Byte = 3
        private const val KIND_DOME: Byte = 4
        private const val KIND_SPOT: Byte = 5

        private const val FLAG_SIL_LEFT = 1
        private const val FLAG_SIL_RIGHT = 2
        private const val FLAG_SIL_TAIL = 4
        private const val FLAG_SIL_NOSE = 8
        private const val FLAG_DORSAL_GLINT = 16
        private const val FLAG_BAND_RIM = 32

        private const val FLAG_TRI_EDGE01 = 1
        private const val FLAG_TRI_EDGE12 = 2
        private const val FLAG_TRI_EDGE20 = 4
    }
}
