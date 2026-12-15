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
    PELAGIC_FAST,  // Torpedo swimmers with sickle forked tail (tuna, dorado, barracuda)
    TURTLE,        // Domed 3D carapace + neck/head + sweeping paddling 3D flippers
    RAY,           // Sweeping undulating 3D diamond wings + cephalic horns + whip tail
    DOLPHIN,       // Sculpted rostrum, curved melon forehead, swept dorsal, horizontal 3D flukes
    WHALE,         // Colossal humpback whale (broad 3D pectoral wings, pleated throat, horizontal flukes)
    ORCA,          // Sleek whale + tall curved dorsal fin + crisp white eye/saddle patches
    SHARK,         // Pointed snout, dual dorsals, asymmetric heterocercal tail, 3D gill slits
    SWORDFISH,     // Sleek billfish with long 3D rostrum sword + tall sail dorsal
    EEL,           // Sinuous multi-wave slithering 3D moray eel / oarfish
    SQUID,         // Tubular 3D mantle + paired stabilizer fins + trailing 3D tentacles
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

    // Pre-allocated 3D Spine & Cross-Section Scratch Buffers (MAX_N = 12, MAX_RING = 8 -> ZERO GC!)
    private val maxN = 12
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
    private val maxPrims = 220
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

    // Scratch arrays for Turtle 3D shell rings (8 vertices)
    private val tRimX = FloatArray(8); private val tRimY = FloatArray(8); private val tRimZ = FloatArray(8)
    private val tTopX = FloatArray(8); private val tTopY = FloatArray(8); private val tTopZ = FloatArray(8)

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
        val dorsalLitCol = TimeOfDayPalette.lerpColor(foggedBody, 0xFFF4FDFF.toInt(), if (isLightSurface) 0.36f else 0.42f)
        val bellyCol = TimeOfDayPalette.lerpColor(foggedBody, foggedEye, if (plan == BodyPlan.SHARK || plan == BodyPlan.ORCA || plan == BodyPlan.WHALE || plan == BodyPlan.DOLPHIN) 0.52f else 0.26f)
        val darkInkBase = if (isLightSurface) {
            TimeOfDayPalette.lerpColor(foggedBody, 0xFF0E2230.toInt(), 0.72f)
        } else {
            TimeOfDayPalette.lerpColor(foggedBody, 0xFFE8FAFF.toInt(), 0.24f)
        }
        val outlineAlpha = ((218f * (1f - fogFactor * 0.40f)).toInt()).coerceIn(85, 238)
        val inkColor = (darkInkBase and 0x00FFFFFF) or (outlineAlpha shl 24)
        val finInkColor = (TimeOfDayPalette.lerpColor(darkInkBase, foggedAccent, 0.35f) and 0x00FFFFFF) or (outlineAlpha shl 24)
        val inkW = (lengthPx * 0.0125f).coerceIn(1.05f, 2.25f)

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
                canvas, centerX, centerY, lengthPx, halfH,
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

        val n = when {
            isBait -> 7
            isBatterySaver -> 9
            else -> 12
        }
        val ring = if (isBait) 6 else 8
        val cosT = if (ring == 6) cos6 else cos8
        val sinT = if (ring == 6) sin6 else sin8
        val fov = (lengthPx * 2.85f).coerceAtLeast(220f)

        val maxW = halfH * when (plan) {
            BodyPlan.WHALE -> 1.06f
            BodyPlan.ORCA, BodyPlan.DOLPHIN -> 0.84f
            BodyPlan.SHARK -> 0.88f
            BodyPlan.PUFFER -> 0.94f
            BodyPlan.REEF_TALL -> 0.38f
            BodyPlan.PELAGIC_FAST, BodyPlan.SWORDFISH -> 0.64f
            BodyPlan.EEL -> 0.86f
            BodyPlan.GOBY -> 0.72f
            BodyPlan.BAITFISH -> 0.46f
            else -> 0.58f
        }
        val tailStart = when (plan) {
            BodyPlan.EEL -> 0.94f
            BodyPlan.WHALE, BodyPlan.ORCA -> 0.78f
            BodyPlan.PUFFER -> 0.78f
            else -> 0.73f
        }
        val waveFreq = when (plan) {
            BodyPlan.EEL -> 7.6f
            BodyPlan.WHALE -> 2.9f
            BodyPlan.ORCA, BodyPlan.DOLPHIN -> 3.5f
            BodyPlan.PUFFER, BodyPlan.GOBY -> 2.8f
            else -> 4.3f
        }
        val waveAmp = when (plan) {
            BodyPlan.EEL -> lengthPx * 0.16f
            BodyPlan.PUFFER -> lengthPx * 0.055f
            BodyPlan.WHALE -> lengthPx * 0.10f
            BodyPlan.DOLPHIN, BodyPlan.ORCA -> lengthPx * 0.12f
            else -> lengthPx * 0.13f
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
        val hasForkedTail = !isMammal && !isEel && plan != BodyPlan.PUFFER && plan != BodyPlan.REEF_OVAL && plan != BodyPlan.GOBY
        val bodySegEnd = if (hasForkedTail) (n - 2) else (n - 1)
        val bandLightCol = TimeOfDayPalette.lerpColor(eyeCol, 0xFFFFFFFF.toInt(), 0.55f)
        val bandDarkCol = TimeOfDayPalette.lerpColor(bodyCol, 0xFF14202C.toInt(), 0.78f)
        val goldTailCol = TimeOfDayPalette.lerpColor(accentCol, 0xFFFFD648.toInt(), 0.45f)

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

                when (marking) {
                    MarkingStyle.CLOWN_BANDS -> {
                        if ((sMid in 0.20f..0.31f) || (sMid in 0.46f..0.57f) || (sMid in 0.70f..0.78f)) {
                            segBase = bandLightCol; segDorsal = bandLightCol; segBelly = TimeOfDayPalette.lerpColor(bandLightCol, localWaterBg, 0.28f)
                            isBandEdge = true
                        }
                    }
                    MarkingStyle.IDOL_BANDS -> {
                        when {
                            sMid in 0.14f..0.34f || sMid in 0.55f..0.72f -> {
                                segBase = bandDarkCol; segDorsal = bandDarkCol; segBelly = bandDarkCol
                            }
                            sMid in 0.34f..0.55f -> {
                                segBase = goldTailCol; segDorsal = TimeOfDayPalette.lerpColor(goldTailCol, 0xFFFFFFFF.toInt(), 0.25f); segBelly = accentCol
                            }
                        }
                    }
                    MarkingStyle.TANG_MASK -> {
                        if (sMid > 0.72f) {
                            segBase = goldTailCol; segDorsal = TimeOfDayPalette.lerpColor(goldTailCol, 0xFFFFFFFF.toInt(), 0.25f); segBelly = accentCol
                        } else if (sMid in 0.28f..0.64f && avgCa > -0.10f) {
                            segBase = bandDarkCol; segDorsal = bandDarkCol; segBelly = bodyCol
                        }
                    }
                    MarkingStyle.ANGEL_STRIPES -> {
                        if (k % 2 == 0 && sMid in 0.18f..0.72f) {
                            segBase = TimeOfDayPalette.lerpColor(bodyCol, accentCol, 0.55f)
                        }
                    }
                    MarkingStyle.KOI_PATCHES -> {
                        if (((sMid in 0.16f..0.38f && avgCa > 0.05f) || (sMid in 0.52f..0.68f && avgCa > 0.15f))) {
                            segBase = accentCol; segDorsal = TimeOfDayPalette.lerpColor(accentCol, 0xFFFFFFFF.toInt(), 0.28f)
                        }
                    }
                    MarkingStyle.MANDARIN_SWIRL -> {
                        if ((i + k) % 3 == 0 && sMid in 0.16f..0.74f) {
                            segBase = accentCol
                        }
                    }
                    MarkingStyle.SPOTS -> {
                        if (avgCa > 0.15f && (i * 3 + k) % 5 == 0 && sMid in 0.18f..0.70f) {
                            segBase = TimeOfDayPalette.lerpColor(bodyCol, eyeCol, 0.45f)
                        }
                    }
                    else -> {
                        if (plan == BodyPlan.ORCA) {
                            if (avgCa < -0.25f && sMid < 0.76f) {
                                segBase = bandLightCol; segBelly = bandLightCol
                            } else if (sMid in 0.15f..0.28f && avgCa in -0.05f..0.45f) {
                                // Iconic white Orca cheek eye-patch!
                                segBase = bandLightCol; segDorsal = bandLightCol
                            } else if (sMid in 0.44f..0.58f && avgCa > 0.35f) {
                                // Soft grey Orca saddle patch behind dorsal!
                                segBase = TimeOfDayPalette.lerpColor(bodyCol, bandLightCol, 0.40f)
                            }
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
                if (i == bodySegEnd - 1 && !hasForkedTail) flags = flags or FLAG_SIL_TAIL
                if (i == 0 && nodeTz[0] < 0.20f) flags = flags or FLAG_SIL_NOSE
                if (!isTrueBlackOled && k == 0 && i in 1..(bodySegEnd - 2) && avgNy < -0.45f && !isBait) {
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

        // 5. Crisp 3D Forked V-Notch Caudal Tail (for Tuna, Shark, Swordfish, Reef Tall & Baitfish!)
        if (hasForkedTail) {
            val iBase = n - 2
            val iTip = n - 1
            val notchDepth = when (plan) {
                BodyPlan.PELAGIC_FAST, BodyPlan.SWORDFISH -> lengthPx * 0.105f
                BodyPlan.SHARK -> lengthPx * 0.095f
                else -> lengthPx * 0.055f
            }
            val tailFillCol = if (marking == MarkingStyle.TANG_MASK) goldTailCol else accentCol
            val tailFill = computeStylizedFill(
                tailFillCol, dorsalLitCol, bellyCol, 0.1f, -0.3f, 0.7f, nodePz[iTip], lengthPx,
                localWaterBg, isLightSurface, isTrueBlackOled
            )
            // Base top, base bottom, notch center, upper tip, lower tip projected in true 3D!
            project3D(cx, cy, fov, nodePx[iBase] + nodeUx[iBase] * nodeTopH[iBase], nodePy[iBase] + nodeUy[iBase] * nodeTopH[iBase], nodePz[iBase] + nodeUz[iBase] * nodeTopH[iBase])
            val btX = projOutX; val btY = projOutY; val btZ = projOutZ
            project3D(cx, cy, fov, nodePx[iBase] - nodeUx[iBase] * nodeBotH[iBase], nodePy[iBase] - nodeUy[iBase] * nodeBotH[iBase], nodePz[iBase] - nodeUz[iBase] * nodeBotH[iBase])
            val bbX = projOutX; val bbY = projOutY; val bbZ = projOutZ
            project3D(cx, cy, fov, nodePx[iTip] + nodeTx[iTip] * notchDepth, nodePy[iTip] + nodeTy[iTip] * notchDepth, nodePz[iTip] + nodeTz[iTip] * notchDepth)
            val ntX = projOutX; val ntY = projOutY; val ntZ = projOutZ
            project3D(cx, cy, fov, nodePx[iTip] + nodeUx[iTip] * nodeTopH[iTip], nodePy[iTip] + nodeUy[iTip] * nodeTopH[iTip], nodePz[iTip] + nodeUz[iTip] * nodeTopH[iTip])
            val utX = projOutX; val utY = projOutY; val utZ = projOutZ
            project3D(cx, cy, fov, nodePx[iTip] - nodeUx[iTip] * nodeBotH[iTip], nodePy[iTip] - nodeUy[iTip] * nodeBotH[iTip], nodePz[iTip] - nodeUz[iTip] * nodeBotH[iTip])
            val ltX = projOutX; val ltY = projOutY; val ltZ = projOutZ

            val zUp = (btZ + utZ + ntZ) / 3f
            val zMid = (btZ + bbZ + ntZ) / 3f
            val zLo = (bbZ + ltZ + ntZ) / 3f
            pushTri(zUp, btX, btY, utX, utY, ntX, ntY, tailFill, finInkCol, inkW * 0.92f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
            pushTri(zMid, btX, btY, ntX, ntY, bbX, bbY, tailFill, 0, 0f, 0)
            pushTri(zLo, bbX, bbY, ntX, ntY, ltX, ltY, tailFill, finInkCol, inkW * 0.92f, FLAG_TRI_EDGE12 or FLAG_TRI_EDGE20)
        }

        // 6. Snout Cap (so straight Head-On view has a smooth rounded nose, never an open hole!)
        if (nodeTz[0] > -0.15f) {
            val noseFill = computeStylizedFill(
                bodyCol, dorsalLitCol, bellyCol, 0.25f, -0.35f, 0.92f, nodePz[0], lengthPx,
                localWaterBg, isLightSurface, isTrueBlackOled
            )
            project3D(cx, cy, fov, nodePx[0] + nodeTx[0] * lengthPx * 0.045f, nodePy[0] + nodeTy[0] * lengthPx * 0.045f, nodePz[0] + nodeTz[0] * lengthPx * 0.045f)
            val nx = projOutX; val ny = projOutY; val nz = projOutZ
            for (k in 0 until ring) {
                val kn = if (k + 1 < ring) k + 1 else 0
                pushTri(nz + 0.5f, nx, ny, ringSx[k], ringSy[k], ringSx[kn], ringSy[kn], noseFill, inkCol, inkW * 0.85f, FLAG_TRI_EDGE12)
            }
        }

        // 7. Swordfish 3D Rostrum Sword
        if (plan == BodyPlan.SWORDFISH) {
            project3D(cx, cy, fov, nodePx[0], nodePy[0], nodePz[0])
            val sx0 = projOutX; val sy0 = projOutY; val sz0 = projOutZ
            project3D(cx, cy, fov, nodePx[0] + nodeTx[0] * lengthPx * 0.30f, nodePy[0] + nodeTy[0] * lengthPx * 0.30f, nodePz[0] + nodeTz[0] * lengthPx * 0.30f)
            pushLine((sz0 + projOutZ) * 0.5f + 2f, sx0, sy0, projOutX, projOutY, inkCol, (inkW * 1.4f).coerceIn(1.5f, 3.0f))
        }

        // 8. Clean Anatomical Surface Details (Gill Arch / Shark Gill Slits / Whale Pleats — ZERO ASCII!)
        val sideSign = if (bRz >= 0f) 1f else -1f
        if (!isBait && abs(bRz) > 0.24f) {
            val gIdx = (n * 0.26f).toInt().coerceIn(1, n - 3)
            val detailCol = if (isTrueBlackOled) inkCol else ((if (isLightSurface) 0xFF0E2230.toInt() else 0xFF0A1C28.toInt()) and 0x00FFFFFF) or (115 shl 24)
            if (isShark) {
                for (g in 0..2) {
                    val off = -g * lengthPx * 0.024f
                    val gx = nodePx[gIdx] + nodeTx[gIdx] * off + nodeLx[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                    val gy = nodePy[gIdx] + nodeTy[gIdx] * off + nodeLy[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                    val gz = nodePz[gIdx] + nodeTz[gIdx] * off + nodeLz[gIdx] * (sideSign * nodeHalfW[gIdx] * 1.03f)
                    project3D(cx, cy, fov, gx + nodeUx[gIdx] * nodeTopH[gIdx] * 0.26f, gy + nodeUy[gIdx] * nodeTopH[gIdx] * 0.26f, gz + nodeUz[gIdx] * nodeTopH[gIdx] * 0.26f)
                    val x0 = projOutX; val y0 = projOutY; val z0 = projOutZ
                    project3D(cx, cy, fov, gx - nodeUx[gIdx] * nodeBotH[gIdx] * 0.26f, gy - nodeUy[gIdx] * nodeBotH[gIdx] * 0.26f, gz - nodeUz[gIdx] * nodeBotH[gIdx] * 0.26f)
                    pushLine((z0 + projOutZ) * 0.5f + 4f, x0, y0, projOutX, projOutY, detailCol, inkW * 0.78f)
                }
            } else if (plan == BodyPlan.WHALE) {
                val iA = 1; val iB = (n * 0.45f).toInt().coerceIn(2, n - 3)
                for (p in 0..2) {
                    val frac = -0.35f - p * 0.16f
                    project3D(cx, cy, fov,
                        nodePx[iA] + nodeLx[iA] * (sideSign * nodeHalfW[iA] * 0.86f) + nodeUx[iA] * (nodeBotH[iA] * frac),
                        nodePy[iA] + nodeLy[iA] * (sideSign * nodeHalfW[iA] * 0.86f) + nodeUy[iA] * (nodeBotH[iA] * frac),
                        nodePz[iA] + nodeLz[iA] * (sideSign * nodeHalfW[iA] * 0.86f) + nodeUz[iA] * (nodeBotH[iA] * frac)
                    )
                    val x0 = projOutX; val y0 = projOutY; val z0 = projOutZ
                    project3D(cx, cy, fov,
                        nodePx[iB] + nodeLx[iB] * (sideSign * nodeHalfW[iB] * 0.84f) + nodeUx[iB] * (nodeBotH[iB] * frac),
                        nodePy[iB] + nodeLy[iB] * (sideSign * nodeHalfW[iB] * 0.84f) + nodeUy[iB] * (nodeBotH[iB] * frac),
                        nodePz[iB] + nodeLz[iB] * (sideSign * nodeHalfW[iB] * 0.84f) + nodeUz[iB] * (nodeBotH[iB] * frac)
                    )
                    pushLine((z0 + projOutZ) * 0.5f + 4f, x0, y0, projOutX, projOutY, detailCol, inkW * 0.65f)
                }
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

        // 9. 3D Dorsal Fin (riding along the exact 3D top spine curve!)
        if (!isBait && !isEel) {
            val dStart = (n * 0.25f).toInt().coerceIn(2, n - 4)
            val dPeak = (n * 0.44f).toInt().coerceIn(dStart + 1, n - 3)
            val dEnd = (n * 0.68f).toInt().coerceIn(dPeak + 1, n - 2)
            val dorsalScale = when {
                marking == MarkingStyle.IDOL_BANDS -> 1.52f
                plan == BodyPlan.ORCA -> 1.55f
                plan == BodyPlan.SHARK -> 1.28f
                plan == BodyPlan.SWORDFISH -> 1.38f
                plan == BodyPlan.DOLPHIN -> 0.82f
                plan == BodyPlan.WHALE -> 0.26f
                plan == BodyPlan.LIONFISH -> 1.15f
                else -> 0.62f
            }
            val sweepBack = when {
                marking == MarkingStyle.IDOL_BANDS -> lengthPx * 0.44f
                plan == BodyPlan.ORCA || plan == BodyPlan.SHARK || plan == BodyPlan.DOLPHIN -> lengthPx * 0.11f
                else -> lengthPx * 0.06f
            }
            val finFill = if (isTrueBlackOled) 0xFF000000.toInt() else {
                val baseFin = if (marking == MarkingStyle.IDOL_BANDS || marking == MarkingStyle.TANG_MASK) goldTailCol else accentCol
                (TimeOfDayPalette.lerpColor(baseFin, localWaterBg, 0.22f) and 0x00FFFFFF) or (232 shl 24)
            }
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

            pushTri((dsZ + daZ + deZ) / 3f, dsX, dsY, daX, daY, deX, deY, finFill, finInkCol, inkW * 0.92f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)

            // Lionfish radiating decorative 3D fin spines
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

        // 10. Paired 3D Left & Right Pectoral Wings (independently sorted by true 3D depth!)
        if (!isBait && !isEel) {
            val pecI = (n * 0.30f).toInt().coerceIn(2, n - 4)
            val pecSpan = when (plan) {
                BodyPlan.WHALE -> 1.62f
                BodyPlan.SHARK, BodyPlan.ORCA -> 1.24f
                BodyPlan.DOLPHIN, BodyPlan.LIONFISH -> 1.05f
                else -> 0.82f
            }
            val pecBeat = sin(animPhase * 1.25f)
            val wOut = maxW * (1.28f * pecSpan)
            val wBack = lengthPx * (if (plan == BodyPlan.WHALE) 0.28f else 0.16f)
            val pNodeZ = nodePz[pecI]

            for (sIdx in 0..1) {
                val side = if (sIdx == 0) -1f else 1f
                val rx = nodePx[pecI] + nodeLx[pecI] * (side * nodeHalfW[pecI] * 0.88f) - nodeUx[pecI] * (nodeBotH[pecI] * 0.22f)
                val ry = nodePy[pecI] + nodeLy[pecI] * (side * nodeHalfW[pecI] * 0.88f) - nodeUy[pecI] * (nodeBotH[pecI] * 0.22f)
                val rz = nodePz[pecI] + nodeLz[pecI] * (side * nodeHalfW[pecI] * 0.88f) - nodeUz[pecI] * (nodeBotH[pecI] * 0.22f)
                val wDrop = halfH * (0.42f + 0.14f * pecBeat * side)

                project3D(cx, cy, fov, rx, ry, rz)
                val pRx = projOutX; val pRy = projOutY; val pRz = projOutZ
                project3D(cx, cy, fov,
                    rx + nodeLx[pecI] * (side * wOut * 0.65f) - nodeTx[pecI] * (wBack * 0.25f) - nodeUx[pecI] * (wDrop * 0.40f),
                    ry + nodeLy[pecI] * (side * wOut * 0.65f) - nodeTy[pecI] * (wBack * 0.25f) - nodeUy[pecI] * (wDrop * 0.40f),
                    rz + nodeLz[pecI] * (side * wOut * 0.65f) - nodeTz[pecI] * (wBack * 0.25f) - nodeUz[pecI] * (wDrop * 0.40f)
                )
                val pLx = projOutX; val pLy = projOutY
                project3D(cx, cy, fov,
                    rx + nodeLx[pecI] * (side * wOut) - nodeTx[pecI] * wBack - nodeUx[pecI] * wDrop,
                    ry + nodeLy[pecI] * (side * wOut) - nodeTy[pecI] * wBack - nodeUy[pecI] * wDrop,
                    rz + nodeLz[pecI] * (side * wOut) - nodeTz[pecI] * wBack - nodeUz[pecI] * wDrop
                )
                val pTx = projOutX; val pTy = projOutY; val pTz = projOutZ
                project3D(cx, cy, fov, rx - nodeTx[pecI] * lengthPx * 0.10f, ry - nodeTy[pecI] * lengthPx * 0.10f, rz - nodeTz[pecI] * lengthPx * 0.10f)
                val pBx = projOutX; val pBy = projOutY

                val avgWingZ = (pRz + pTz) * 0.5f
                val isNear = avgWingZ >= pNodeZ
                val wingBaseCol = if (marking == MarkingStyle.TANG_MASK || marking == MarkingStyle.IDOL_BANDS) goldTailCol else accentCol
                val wingFill = if (isTrueBlackOled) {
                    0xFF000000.toInt()
                } else if (isNear) {
                    (TimeOfDayPalette.lerpColor(wingBaseCol, 0xFFFFFFFF.toInt(), 0.16f) and 0x00FFFFFF) or (228 shl 24)
                } else {
                    (TimeOfDayPalette.lerpColor(wingBaseCol, localWaterBg, 0.50f) and 0x00FFFFFF) or (218 shl 24)
                }
                pushQuad(
                    avgWingZ + (if (isNear) 3f else -3f),
                    pRx, pRy, pLx, pLy, pTx, pTy, pBx, pBy,
                    wingFill, finInkCol, if (isNear) inkW * 0.88f else inkW * 0.65f,
                    FLAG_SIL_LEFT or FLAG_SIL_RIGHT or FLAG_SIL_TAIL or FLAG_SIL_NOSE
                )
            }
        }

        // 11. Paired 3D Left & Right Eyes seated on the curved 3D cheek sockets!
        val eyeI = if (plan == BodyPlan.SWORDFISH) 2 else 1
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            val eyeVis = nodeLz[eyeI] * side * 0.85f + nodeTz[eyeI] * 0.45f
            if (eyeVis < -0.14f) continue
            project3D(cx, cy, fov,
                nodePx[eyeI] + nodeLx[eyeI] * (side * nodeHalfW[eyeI] * 0.94f) + nodeUx[eyeI] * (nodeTopH[eyeI] * 0.24f),
                nodePy[eyeI] + nodeLy[eyeI] * (side * nodeHalfW[eyeI] * 0.94f) + nodeUy[eyeI] * (nodeTopH[eyeI] * 0.24f),
                nodePz[eyeI] + nodeLz[eyeI] * (side * nodeHalfW[eyeI] * 0.94f) + nodeUz[eyeI] * (nodeTopH[eyeI] * 0.24f)
            )
            val er = (halfH * (if (isBait) 0.24f else if (isChomping) 0.19f else 0.155f) * projOutPs).coerceIn(1.7f, 6.2f)
            pushEye(projOutZ + 6f, projOutX, projOutY, er, eyeCol, inkCol)
        }

        // 12. Painter's back-to-front flush directly to MinamoCanvas (0 allocations!)
        flushSortedPrims(canvas)
    }

    // =========================================================================
    // 2. TRUE 360° VOLUMETRIC 3D MANTA RAY (Undulating 3D Wings + Shoulder Chevrons)
    // =========================================================================

    private fun drawVolumetric3DRay(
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
        inkCol: Int,
        inkW: Float,
        localWaterBg: Int,
        isLightSurface: Boolean,
        isTrueBlackOled: Boolean
    ) {
        val fov = (lengthPx * 2.8f).coerceAtLeast(240f)
        val span = (lengthPx * 0.56f).coerceAtLeast(halfH * 2.2f)
        build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)
        primCount = 0

        val flapInner = sin(animPhase) * lengthPx * 0.16f
        val flapTip = sin(animPhase - 0.85f) * lengthPx * 0.24f

        projectLocal3D(cx, cy, fov, lengthPx * 0.36f, 0f, 0f)
        val noseX = projOutX; val noseY = projOutY; val noseZ = projOutZ
        projectLocal3D(cx, cy, fov, -lengthPx * 0.28f, 0f, 0f)
        val backX = projOutX; val backY = projOutY; val backZ = projOutZ
        projectLocal3D(cx, cy, fov, -lengthPx * 0.56f, sin(animPhase * 0.8f) * lengthPx * 0.08f, -halfH * 0.22f)
        val tmX = projOutX; val tmY = projOutY; val tmZ = projOutZ
        projectLocal3D(cx, cy, fov, -lengthPx * 0.88f, sin(animPhase * 0.8f - 1.1f) * lengthPx * 0.14f, -halfH * 0.35f)
        val ttX = projOutX; val ttY = projOutY; val ttZ = projOutZ

        pushLine((backZ + tmZ) * 0.5f, backX, backY, tmX, tmY, inkCol, inkW * 1.1f)
        pushLine((tmZ + ttZ) * 0.5f, tmX, tmY, ttX, ttY, inkCol, inkW * 0.85f)

        val dorsalVis = bUz >= -0.05f
        val fillInner = if (isTrueBlackOled) 0xFF000000.toInt() else {
            val base = if (dorsalVis) TimeOfDayPalette.lerpColor(bodyCol, dorsalLitCol, 0.52f) else bellyCol
            TimeOfDayPalette.lerpColor(base, localWaterBg, if (isLightSurface) 0.22f else 0.28f) or (0xFF shl 24)
        }
        val fillOuter = if (isTrueBlackOled) 0xFF000000.toInt() else {
            val base = if (dorsalVis) bodyCol else TimeOfDayPalette.lerpColor(bellyCol, localWaterBg, 0.16f)
            TimeOfDayPalette.lerpColor(base, localWaterBg, if (isLightSurface) 0.28f else 0.34f) or (0xFF shl 24)
        }
        val chevCol = (TimeOfDayPalette.lerpColor(dorsalLitCol, accentCol, 0.35f) and 0x00FFFFFF) or (78 shl 24)

        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            projectLocal3D(cx, cy, fov, lengthPx * 0.26f, side * span * 0.42f, flapInner * 0.38f)
            val leadX = projOutX; val leadY = projOutY; val leadZ = projOutZ
            projectLocal3D(cx, cy, fov, lengthPx * 0.04f, side * span * 0.52f, flapInner * 0.58f)
            val midX = projOutX; val midY = projOutY; val midZ = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.06f, side * span * 1.05f, flapTip)
            val tipX = projOutX; val tipY = projOutY; val tipZ = projOutZ
            projectLocal3D(cx, cy, fov, lengthPx * 0.47f, side * span * 0.15f, -halfH * 0.15f)
            val hornX = projOutX; val hornY = projOutY; val hornZ = projOutZ

            val innerZ = (noseZ + midZ + backZ) / 3f
            pushQuad(innerZ, noseX, noseY, leadX, leadY, midX, midY, backX, backY, fillInner, inkCol, inkW * 0.85f, FLAG_SIL_NOSE or FLAG_SIL_TAIL)
            pushTri((leadZ + tipZ + midZ) / 3f, leadX, leadY, tipX, tipY, midX, midY, fillOuter, inkCol, inkW, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
            pushLine((noseZ + hornZ) * 0.5f + 1f, noseX, noseY, hornX, hornY, inkCol, inkW * 0.9f)

            if (dorsalVis && !isTrueBlackOled) {
                projectLocal3D(cx, cy, fov, lengthPx * 0.22f, side * span * 0.14f, flapInner * 0.14f + 2f)
                val c0x = projOutX; val c0y = projOutY
                projectLocal3D(cx, cy, fov, lengthPx * 0.08f, side * span * 0.34f, flapInner * 0.36f + 2f)
                val c1x = projOutX; val c1y = projOutY
                projectLocal3D(cx, cy, fov, lengthPx * 0.02f, side * span * 0.16f, flapInner * 0.16f + 2f)
                pushTri(innerZ + 1.5f, c0x, c0y, c1x, c1y, projOutX, projOutY, chevCol, 0, 0f, 0)
            }
        }
        flushSortedPrims(canvas)
    }

    // =========================================================================
    // 3. TRUE 360° VOLUMETRIC 3D SEA TURTLE (Domed Scute Carapace + 4 3D Flippers)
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
        val fov = (lengthPx * 2.8f).coerceAtLeast(220f)
        val len = lengthPx * 0.34f
        val wShell = lengthPx * 0.26f
        val hShell = (halfH * 0.85f).coerceAtLeast(6f)
        build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)
        primCount = 0

        val strokeBeat = sin(animPhase)
        val skinFill = if (isTrueBlackOled) 0xFF000000.toInt() else {
            TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.22f) or (0xFF shl 24)
        }
        val hindFill = if (isTrueBlackOled) 0xFF000000.toInt() else {
            TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.36f) or (0xFF shl 24)
        }

        // 4 Paddling 3D Flippers
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            projectLocal3D(cx, cy, fov, len * 0.52f, side * wShell * 0.78f, -hShell * 0.14f)
            val f0x = projOutX; val f0y = projOutY; val f0z = projOutZ
            projectLocal3D(cx, cy, fov, len * 0.62f, side * wShell * 1.48f, strokeBeat * hShell * 0.75f)
            val f1x = projOutX; val f1y = projOutY
            projectLocal3D(cx, cy, fov, len * 0.08f, side * wShell * 1.92f, strokeBeat * hShell * 1.05f - hShell * 0.25f)
            val f2x = projOutX; val f2y = projOutY; val f2z = projOutZ
            projectLocal3D(cx, cy, fov, len * 0.14f, side * wShell * 0.84f, -hShell * 0.14f)
            pushQuad((f0z + f2z) * 0.5f, f0x, f0y, f1x, f1y, f2x, f2y, projOutX, projOutY, skinFill, inkCol, inkW * 0.9f, FLAG_SIL_NOSE or FLAG_SIL_RIGHT or FLAG_SIL_TAIL)

            projectLocal3D(cx, cy, fov, -len * 0.66f, side * wShell * 0.55f, -hShell * 0.14f)
            val h0x = projOutX; val h0y = projOutY; val h0z = projOutZ
            projectLocal3D(cx, cy, fov, -len * 1.16f, side * wShell * 0.88f, -strokeBeat * hShell * 0.35f)
            val h1x = projOutX; val h1y = projOutY; val h1z = projOutZ
            projectLocal3D(cx, cy, fov, -len * 0.88f, side * wShell * 0.22f, -hShell * 0.16f)
            pushTri((h0z + h1z) * 0.5f, h0x, h0y, h1x, h1y, projOutX, projOutY, hindFill, inkCol, inkW * 0.8f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
        }

        // Protruding 3D Head + Twin 3D Eyes
        projectLocal3D(cx, cy, fov, len * 0.72f, 0f, 0f)
        val nX = projOutX; val nY = projOutY; val nZ = projOutZ
        projectLocal3D(cx, cy, fov, len * 1.20f, 0f, hShell * 0.08f)
        val hdX = projOutX; val hdY = projOutY; val hdZ = projOutZ; val hdPs = projOutPs
        pushLine((nZ + hdZ) * 0.5f, nX, nY, hdX, hdY, if (isTrueBlackOled) inkCol else skinFill, (hShell * 0.65f).coerceIn(3.5f, 11f))
        pushEye(hdZ + 0.5f, hdX, hdY, (hShell * 0.44f * hdPs).coerceIn(3.2f, 9.5f), skinFill, inkCol, isHeadDome = true)

        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            if (bRz * side + bFz * 0.5f < -0.2f) continue
            projectLocal3D(cx, cy, fov, len * 1.26f, side * wShell * 0.24f, hShell * 0.18f)
            pushEye(projOutZ + 3f, projOutX, projOutY, (hShell * 0.16f * projOutPs).coerceIn(1.6f, 3.6f), eyeCol, inkCol)
        }

        // Domed 3D Carapace Shell (8-sided rim + crown scute dome)
        for (k in 0 until 8) {
            projectLocal3D(cx, cy, fov, cos8[k] * len * 0.94f, sin8[k] * wShell, -hShell * 0.14f)
            tRimX[k] = projOutX; tRimY[k] = projOutY; tRimZ[k] = projOutZ
            projectLocal3D(cx, cy, fov, cos8[k] * len * 0.54f, sin8[k] * wShell * 0.56f, hShell * 0.84f)
            tTopX[k] = projOutX; tTopY[k] = projOutY; tTopZ[k] = projOutZ
        }
        projectLocal3D(cx, cy, fov, 0f, 0f, hShell * 1.04f)
        val apX = projOutX; val apY = projOutY; val apZ = projOutZ
        projectLocal3D(cx, cy, fov, 0f, 0f, -hShell * 0.22f)
        val plX = projOutX; val plY = projOutY; val plZ = projOutZ

        val plastronFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bellyCol, localWaterBg, 0.20f) or (0xFF shl 24))
        val scuteEven = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, dorsalLitCol, 0.45f) or (0xFF shl 24))
        val scuteOdd = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, localWaterBg, 0.18f) or (0xFF shl 24))
        val crownFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(dorsalLitCol, 0xFFFFFFFF.toInt(), if (isLightSurface) 0.16f else 0.10f) or (0xFF shl 24))

        for (k in 0 until 8) {
            val kn = (k + 1) and 7
            pushTri(plZ, plX, plY, tRimX[k], tRimY[k], tRimX[kn], tRimY[kn], plastronFill, inkCol, inkW * 0.85f, FLAG_TRI_EDGE12)
            val sZ = (tRimZ[k] + tRimZ[kn] + tTopZ[kn] + tTopZ[k]) * 0.25f
            pushQuad(sZ, tRimX[k], tRimY[k], tRimX[kn], tRimY[kn], tTopX[kn], tTopY[kn], tTopX[k], tTopY[k], if (k % 2 == 0) scuteEven else scuteOdd, inkCol, inkW * 0.82f, FLAG_SIL_NOSE or FLAG_SIL_LEFT or FLAG_SIL_TAIL)
            pushTri(apZ + 0.5f, apX, apY, tTopX[k], tTopY[k], tTopX[kn], tTopY[kn], crownFill, inkCol, inkW * 0.78f, FLAG_TRI_EDGE12)
        }
        flushSortedPrims(canvas)
    }

    // =========================================================================
    // 4. TRUE 360° VOLUMETRIC 3D SQUID & SCULPTED 3D JELLYFISH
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
        val fov = (lengthPx * 2.8f).coerceAtLeast(220f)
        build3DBasis(cosYaw, sinYaw, pitchRad, rollRad)
        primCount = 0

        val pulse = 1f + 0.08f * sin(animPhase * 1.4f)
        val rad = halfH * 0.78f * pulse
        val mantleFill = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(bodyCol, localWaterBg, 0.24f) or (0xFF shl 24))
        val mantleLit = if (isTrueBlackOled) 0xFF000000.toInt() else (TimeOfDayPalette.lerpColor(dorsalLitCol, localWaterBg, 0.18f) or (0xFF shl 24))
        val finFill = if (isTrueBlackOled) 0xFF000000.toInt() else ((TimeOfDayPalette.lerpColor(accentCol, localWaterBg, 0.28f) and 0x00FFFFFF) or (220 shl 24))

        // Trailing 3D undulating tentacles behind head
        val tentCount = if (isBatterySaver) 4 else 6
        for (t in 0 until tentCount) {
            val ang = (t.toFloat() / tentCount.toFloat()) * (2f * PI.toFloat())
            val offY = cos(ang) * rad * 0.45f
            val offZ = sin(ang) * rad * 0.45f
            val wave1 = sin(animPhase * 1.5f + t * 0.9f) * rad * 0.55f
            val wave2 = sin(animPhase * 1.5f + t * 0.9f - 1.3f) * rad * 0.85f
            projectLocal3D(cx, cy, fov, -lengthPx * 0.02f, offZ, offY)
            val x0 = projOutX; val y0 = projOutY; val z0 = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.28f, offZ + wave1 * 0.6f, offY + wave1 * 0.4f)
            val x1 = projOutX; val y1 = projOutY; val z1 = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.52f, offZ + wave2 * 0.6f, offY + wave2 * 0.4f)
            pushLine((z0 + z1) * 0.5f, x0, y0, x1, y1, inkCol, inkW * 0.95f)
            pushLine((z1 + projOutZ) * 0.5f, x1, y1, projOutX, projOutY, inkCol, inkW * 0.72f)
        }

        // Tubular 3D Torpedo Mantle (tip -> mid -> collar)
        projectLocal3D(cx, cy, fov, lengthPx * 0.48f, 0f, 0f)
        val tipX = projOutX; val tipY = projOutY; val tipZ = projOutZ
        for (k in 0 until 6) {
            projectLocal3D(cx, cy, fov, lengthPx * 0.22f, sin6[k] * rad, cos6[k] * rad)
            tTopX[k] = projOutX; tTopY[k] = projOutY; tTopZ[k] = projOutZ
            projectLocal3D(cx, cy, fov, -lengthPx * 0.04f, sin6[k] * rad * 0.72f, cos6[k] * rad * 0.72f)
            tRimX[k] = projOutX; tRimY[k] = projOutY; tRimZ[k] = projOutZ
        }
        for (k in 0 until 6) {
            val kn = (k + 1) % 6
            val col = if (cos6[k] > 0.2f) mantleLit else mantleFill
            pushTri((tipZ + tTopZ[k] + tTopZ[kn]) / 3f, tipX, tipY, tTopX[k], tTopY[k], tTopX[kn], tTopY[kn], col, inkCol, inkW * 0.85f, FLAG_TRI_EDGE01)
            pushQuad((tTopZ[k] + tTopZ[kn] + tRimZ[k] + tRimZ[kn]) * 0.25f, tTopX[k], tTopY[k], tTopX[kn], tTopY[kn], tRimX[kn], tRimY[kn], tRimX[k], tRimY[k], col, inkCol, inkW * 0.85f, FLAG_SIL_TAIL)
        }

        // Paired 3D Diamond Stabilizer Fins at apex
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            projectLocal3D(cx, cy, fov, lengthPx * 0.30f, side * rad * 1.75f, sin(animPhase * 1.4f) * rad * 0.28f)
            val fx = projOutX; val fy = projOutY; val fz = projOutZ
            projectLocal3D(cx, cy, fov, lengthPx * 0.22f, side * rad * 0.7f, 0f)
            pushTri((tipZ + fz + projOutZ) / 3f, tipX, tipY, fx, fy, projOutX, projOutY, finFill, inkCol, inkW * 0.88f, FLAG_TRI_EDGE01 or FLAG_TRI_EDGE12)
        }

        // Twin 3D Eyes near head collar
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            if (bRz * side + bFz * 0.3f < -0.25f) continue
            projectLocal3D(cx, cy, fov, -lengthPx * 0.02f, side * rad * 0.72f, rad * 0.12f)
            pushEye(projOutZ + 3f, projOutX, projOutY, (rad * 0.26f * projOutPs).coerceIn(2.0f, 4.5f), eyeCol, inkCol)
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
            val taper = (1f - s * 0.65f) * sin((s * 0.92f + 0.08f) * PI.toFloat()).coerceAtLeast(0.18f)
            profTopH = halfH * taper
            profBotH = halfH * taper
            profHalfW = maxW * taper
            return
        }
        if (s > tailStart) {
            val t = ((s - tailStart) / (1f - tailStart)).coerceIn(0f, 1f)
            if (plan == BodyPlan.WHALE || plan == BodyPlan.ORCA || plan == BodyPlan.DOLPHIN) {
                // Horizontal mammalian tail flukes!
                profTopH = halfH * 0.16f * (1f - t * 0.45f)
                profBotH = halfH * 0.15f * (1f - t * 0.45f)
                profHalfW = maxW * (0.18f + 1.06f * t.pow(0.85f))
                return
            }
            val flare = when (plan) {
                BodyPlan.PELAGIC_FAST, BodyPlan.SWORDFISH -> 0.20f + 0.96f * t.pow(0.85f)
                BodyPlan.SHARK -> 0.18f + 0.94f * t.pow(0.85f)
                BodyPlan.PUFFER -> 0.24f + 0.40f * t
                else -> 0.22f + 0.68f * t.pow(0.90f)
            }
            profTopH = halfH * flare * (if (plan == BodyPlan.SHARK) 1.25f else 1.0f)
            profBotH = halfH * flare * (if (plan == BodyPlan.SHARK) 0.76f else 1.0f)
            profHalfW = maxW * max(0.06f, 0.17f * (1f - t * 0.75f))
            return
        }

        val u = (s / tailStart).coerceIn(0f, 1f)
        val girth = sin(u.pow(0.68f) * PI.toFloat()).coerceAtLeast(0f)
        profHalfW = maxW * (0.16f + 0.84f * girth)

        when (plan) {
            BodyPlan.DOLPHIN -> {
                if (u < 0.16f) {
                    val t0 = u / 0.16f
                    profTopH = halfH * (0.16f + 0.42f * t0.pow(1.4f))
                    profBotH = halfH * (0.12f + 0.28f * t0)
                    profHalfW = maxW * (0.18f + 0.45f * t0)
                } else {
                    val arch = sin(u.pow(0.75f) * PI.toFloat()).coerceAtLeast(0f)
                    profTopH = halfH * (0.16f + 0.86f * arch)
                    profBotH = halfH * (0.14f + 0.68f * arch)
                }
            }
            BodyPlan.SHARK, BodyPlan.ORCA, BodyPlan.WHALE -> {
                val arch = sin(u.pow(0.74f) * PI.toFloat()).coerceAtLeast(0f)
                profTopH = halfH * (0.16f + 0.88f * arch)
                profBotH = halfH * (0.14f + 0.68f * arch)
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
            }
        }
    }

    companion object {
        private const val KIND_QUAD: Byte = 0
        private const val KIND_TRI: Byte = 1
        private const val KIND_LINE: Byte = 2
        private const val KIND_EYE: Byte = 3
        private const val KIND_DOME: Byte = 4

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
