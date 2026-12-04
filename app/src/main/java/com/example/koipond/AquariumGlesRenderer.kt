package com.example.koipond

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Native-Resolution OpenGL ES 2.0 GPU Sprite-Mesh Renderer for the Betta Aquarium.
 * - Renders at FULL NATIVE display resolution (e.g. 1280x2772, 32-bit RGBA_8888) with zero upscaling blur.
 * - Uploads static backdrop, midground hardscape, foreground botanicals & packed 2048x1024 creature/plant
 *   sprite atlas ONCE (immediately recycling CPU bitmaps -> tiny CPU Native Heap & 0 MB/s per-frame upload!).
 * - Draws all living fish (including 16-column spline-deformed Betta ribbons & 10-joint serpentine Kuhli),
 *   swaying plants, floating pads, caustics, bubbles, shadows & glass frame in ~6–8 batched GL draw calls!
 * - Uses premultiplied alpha blending (GL_ONE, GL_ONE_MINUS_SRC_ALPHA) + Beer-Lambert fragment fog for
 *   razor-sharp, halo-free edges.
 */
internal class AquariumGlesRenderer {

    private var program = 0
    private var aPosLoc = -1
    private var aUvLoc = -1
    private var aColorLoc = -1
    private var aFogLoc = -1
    private var uScreenSizeLoc = -1
    private var uFogColorLoc = -1
    private var uTexLoc = -1

    private var texBackdrop = 0
    private var texMidHardscape = 0
    private var texForeBotanicals = 0
    private var texAtlas = 0
    private var texCatOverlay = 0

    private var cachedStaticKey = 0
    private var cachedAtlasKey = 0
    private var catScratchBitmap: Bitmap? = null
    private var lastCatUploadTime = -1f

    // Reusable zero-allocation vertex batch buffer: 9 floats/vertex (x, y, u, v, r, g, b, a, fog)
    private val maxVerts = 4096
    private val strideFloats = 9
    private val strideBytes = strideFloats * 4
    private val vertArray = FloatArray(maxVerts * strideFloats)
    private val vertBuf: FloatBuffer = ByteBuffer
        .allocateDirect(maxVerts * strideBytes)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    private var vertCount = 0

    // Reusable smooth spline scratch buffers (zero allocations)
    private val ribX = FloatArray(20)
    private val ribY = FloatArray(20)
    private val ribUpX = FloatArray(20)
    private val ribUpY = FloatArray(20)
    private val ribScale = FloatArray(20)
    private val ribU = FloatArray(20)

    fun ensureGlInitialized(): Boolean {
        if (program != 0) return true
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        if (vs == 0 || fs == 0) return false

        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return false
        }

        program = prog
        aPosLoc = GLES20.glGetAttribLocation(prog, "aPos")
        aUvLoc = GLES20.glGetAttribLocation(prog, "aUv")
        aColorLoc = GLES20.glGetAttribLocation(prog, "aColor")
        aFogLoc = GLES20.glGetAttribLocation(prog, "aFog")
        uScreenSizeLoc = GLES20.glGetUniformLocation(prog, "uScreenSize")
        uFogColorLoc = GLES20.glGetUniformLocation(prog, "uFogColor")
        uTexLoc = GLES20.glGetUniformLocation(prog, "uTex")
        return true
    }

    fun releaseGlResources() {
        val hasCtx = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        if (hasCtx) {
            val ids = intArrayOf(texBackdrop, texMidHardscape, texForeBotanicals, texAtlas, texCatOverlay)
            for (i in ids.indices) {
                if (ids[i] != 0) {
                    GLES20.glDeleteTextures(1, ids, i)
                }
            }
            if (program != 0) {
                GLES20.glDeleteProgram(program)
            }
        }
        texBackdrop = 0
        texMidHardscape = 0
        texForeBotanicals = 0
        texAtlas = 0
        texCatOverlay = 0
        program = 0
        cachedStaticKey = 0
        cachedAtlasKey = 0
        catScratchBitmap?.let { if (!it.isRecycled) it.recycle() }
        catScratchBitmap = null
        lastCatUploadTime = -1f
    }

    fun drawFrame(
        aq: AquariumBiotopeEngine,
        w: Int,
        h: Int,
        config: WallpaperConfig,
        isBatterySaver: Boolean,
        isCharging: Boolean
    ) {
        if (!ensureGlInitialized()) return

        // 1. Rebuild & upload static native-res GPU textures ONLY when resize / theme / clarity changes!
        val staticKey = aq.getGpuStaticKey(w, h, config.waterClarity)
        if (staticKey != cachedStaticKey || texBackdrop == 0 || texMidHardscape == 0 || texForeBotanicals == 0) {
            cachedStaticKey = staticKey
            val bgBmp = aq.bakeGpuBackdropBitmap(w, h, config.waterClarity, isBatterySaver)
            texBackdrop = uploadBitmapToTexture(texBackdrop, bgBmp, recycleAfter = true)

            val midBmp = aq.bakeGpuMidHardscapeBitmap()
            texMidHardscape = uploadBitmapToTexture(texMidHardscape, midBmp, recycleAfter = true)

            val foreBmp = aq.bakeGpuForeBotanicalsBitmap()
            texForeBotanicals = uploadBitmapToTexture(texForeBotanicals, foreBmp, recycleAfter = true)
        }

        // 2. Rebuild & upload packed 2048x1024 native-res creature/plant sprite atlas ONLY on theme/morph change!
        val atlasKey = aq.getGpuAtlasKey()
        if (atlasKey != cachedAtlasKey || texAtlas == 0) {
            cachedAtlasKey = atlasKey
            val atlasBmp = aq.bakeGpuSpriteAtlasBitmap()
            texAtlas = uploadBitmapToTexture(texAtlas, atlasBmp, recycleAfter = true)
        }

        // 3. Configure GL viewport, premultiplied alpha blending & uniforms
        val wf = w.toFloat()
        val hf = h.toFloat()
        GLES20.glViewport(0, 0, w, h)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glUseProgram(program)
        GLES20.glUniform2f(uScreenSizeLoc, wf, hf)
        val fogCol = aq.gpuFogColor
        GLES20.glUniform3f(
            uFogColorLoc,
            ((fogCol shr 16) and 0xFF) / 255f,
            ((fogCol shr 8) and 0xFF) / 255f,
            (fogCol and 0xFF) / 255f
        )
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(uTexLoc, 0)

        // Pass 1: Full-screen native 1280x2772 static backdrop (1 single quad!)
        vertCount = 0
        pushQuad(0f, 0f, wf, hf, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 0f)
        flushBatch(texBackdrop)

        // Lamp pulse & charging green LED indicator above tank
        val tankX = aq.gpuTankX; val tankY = aq.gpuTankY
        val tankW = aq.gpuTankW; val tankH = aq.gpuTankH
        val waterY = aq.gpuWaterY; val sandY = aq.gpuSandY
        val lampY = aq.gpuLampY; val lampW = aq.gpuLampW
        val lampX = (wf - lampW) * 0.5f
        val lampThick = (tankH * 0.020f).coerceIn(7f, 14f)
        val simTime = aq.gpuSimTime

        if (aq.gpuLampPulseTimer > 0f || (config.enableBatteryLantern && isCharging)) {
            if (aq.gpuLampPulseTimer > 0f) {
                val pulseA = (sin((aq.gpuLampPulseTimer / 1.8f) * PI.toFloat()).coerceAtLeast(0f) * 0.18f)
                if (pulseA > 0.005f) {
                    val lg = aq.gpuLampGlowColor
                    val r = ((lg shr 16) and 0xFF) / 255f
                    val g = ((lg shr 8) and 0xFF) / 255f
                    val b = (lg and 0xFF) / 255f
                    val y0 = lampY + lampThick * 0.85f
                    val y1 = tankY + tankH * 0.72f
                    pushTrapezoid(
                        lampX + 6f, lampX + lampW - 6f, y0,
                        tankX - tankW * 0.045f, tankX + tankW + tankW * 0.045f, y1,
                        U_WHITE, V_WHITE, r, g, b, pulseA, 0f
                    )
                }
            }
            if (config.enableBatteryLantern && isCharging) {
                val pulse = 0.5f + 0.5f * sin(simTime * 2.6f)
                val ledR = (lampThick * 0.34f).coerceAtLeast(3.0f)
                val cx = lampX + lampW - 14f
                val cy = lampY + lampThick * 0.36f
                pushCenteredSprite(
                    cx, cy, ledR * 2.4f, ledR * 2.4f, 0f, false,
                    U0_DISC, V0_DISC, U1_DISC, V1_DISC,
                    0.42f, 0.91f, 0.72f, 0.48f + pulse * 0.48f, 0f
                )
            }
            flushBatch(texAtlas)
        }

        // Pass 2: Tank Interior clipped cleanly with GPU Scissor Test!
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        val scX = tankX.roundToInt().coerceIn(0, w)
        val scW = tankW.roundToInt().coerceIn(1, w - scX)
        val scTop = tankY.roundToInt().coerceIn(0, h)
        val scBot = (tankY + tankH).roundToInt().coerceIn(scTop + 1, h)
        // OpenGL scissor origin is bottom-left!
        GLES20.glScissor(scX, (h - scBot).coerceAtLeast(0), scW, (scBot - scTop).coerceAtLeast(1))

        val activeBettaCount = if (config.heroFishCount <= 4) 2 else 3
        // 2A. Floating water motes, underside meniscus reflections, dancing sand caustics & fish shadows
        emitWaterMotes(aq, isBatterySaver)
        emitMeniscusReflections(aq, activeBettaCount)
        emitSandCaustics(aq, isBatterySaver)
        emitCreatureSandShadows(aq, activeBettaCount, config.enableBottomFeeders)

        // 2B. Unified Painter's Algorithm Depth-Sorted Entities + Midground Hardscape + Foreground Botanicals
        val qCount = aq.gpuQCount
        val refScale = tankW / 1100f
        for (q in 0 until qCount) {
            val kind = aq.gpuDrawKindAt(q)
            val idx = aq.gpuDrawIdxAt(q)
            when (kind) {
                6 -> {
                    // Flush everything behind Midground Hardscape, then blit native Midground Hardscape!
                    flushBatch(texAtlas)
                    val midTopY = tankY + tankH * 0.25f
                    val midH = tankH * 0.75f
                    pushQuad(tankX, midTopY, tankX + tankW, midTopY + midH, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 0f)
                    flushBatch(texMidHardscape)
                    // Swaying Java Fern clusters right on the Spiderwood nexus!
                    val fernH1 = tankH * 0.28f
                    emitSwayingPlant(
                        tankX + tankW * 0.72f, sandY - tankH * 0.135f,
                        fernH1 * 1.9f, fernH1,
                        sin(simTime * 0.95f) * tankW * 0.016f,
                        U0_FERN, V0_FERN, U1_FERN, V1_FERN, aq.depthFog(0.54f)
                    )
                    val fernH2 = tankH * 0.20f
                    emitSwayingPlant(
                        tankX + tankW * 0.54f, sandY - tankH * 0.175f,
                        fernH2 * 1.9f, fernH2,
                        sin(simTime * 0.95f + 1.4f) * tankW * 0.013f,
                        U0_FERN, V0_FERN, U1_FERN, V1_FERN, aq.depthFog(0.54f)
                    )
                }
                7 -> {
                    // Flush midground fish, then blit native Foreground Botanicals!
                    flushBatch(texAtlas)
                    val foreTopY = tankY + tankH * 0.76f
                    val foreH = tankH * 0.24f
                    pushQuad(tankX, foreTopY, tankX + tankW, foreTopY + foreH, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 0f)
                    flushBatch(texForeBotanicals)
                    // Swaying Cryptocoryne rosettes & Dwarf Hairgrass tufts!
                    val crH1 = tankH * 0.095f
                    emitSwayingPlant(
                        tankX + tankW * 0.30f, sandY + tankH * 0.008f,
                        crH1 * 2.0f, crH1,
                        sin(simTime * 0.85f) * tankW * 0.009f,
                        U0_CRYPTO, V0_CRYPTO, U1_CRYPTO, V1_CRYPTO, aq.depthFog(0.25f)
                    )
                    emitSwayingPlant(
                        tankX + tankW * 0.72f, sandY + tankH * 0.010f,
                        crH1 * 2.1f, crH1 * 1.05f,
                        sin(simTime * 0.85f + 1.6f) * tankW * 0.009f,
                        U0_CRYPTO, V0_CRYPTO, U1_CRYPTO, V1_CRYPTO, aq.depthFog(0.25f)
                    )
                    val hgH = tankH * 0.088f
                    emitSwayingPlant(
                        tankX + tankW * 0.16f, sandY + tankH * 0.014f,
                        hgH * 1.85f, hgH,
                        sin(simTime * 1.3f) * tankW * 0.012f,
                        U0_HAIR, V0_HAIR, U1_HAIR, V1_HAIR, aq.depthFog(0.24f)
                    )
                    emitSwayingPlant(
                        tankX + tankW * 0.56f, sandY + tankH * 0.008f,
                        hgH * 1.65f, hgH * 0.88f,
                        sin(simTime * 1.3f + 1.1f) * tankW * 0.010f,
                        U0_HAIR, V0_HAIR, U1_HAIR, V1_HAIR, aq.depthFog(0.24f)
                    )
                    emitSwayingPlant(
                        tankX + tankW * 0.80f, sandY + tankH * 0.014f,
                        hgH * 1.75f, hgH * 0.94f,
                        sin(simTime * 1.3f + 2.3f) * tankW * 0.012f,
                        U0_HAIR, V0_HAIR, U1_HAIR, V1_HAIR, aq.depthFog(0.24f)
                    )
                }
                8 -> {
                    // Foreground Framing Vallisneria (physically parts when Bettas swim past!)
                    val valHLeft = tankH * 0.54f
                    val valHRight = tankH * 0.50f
                    val leftSway = sin(simTime * 1.02f) * tankW * 0.026f + aq.gpuLeftPlantBend * tankW * 0.052f
                    val rightSway = sin(simTime * 1.02f + 1.8f) * tankW * 0.024f + aq.gpuRightPlantBend * tankW * 0.052f
                    emitSwayingPlant(
                        tankX + tankW * 0.068f, sandY + tankH * 0.03f,
                        tankW * 0.24f, valHLeft, leftSway,
                        U0_VAL, V0_VAL, U1_VAL, V1_VAL, aq.depthFog(0.11f)
                    )
                    emitSwayingPlant(
                        tankX + tankW * 0.932f, sandY + tankH * 0.03f,
                        tankW * 0.23f, valHRight, rightSway,
                        U0_VAL, V0_VAL, U1_VAL, V1_VAL, aq.depthFog(0.11f)
                    )
                }
                0 -> emitBettaRibbon(aq, idx)
                9 -> emitRasbora(aq, idx, refScale)
                10 -> emitGlassCat(aq, idx, refScale)
                11 -> emitKuhliRibbon(aq)
                1 -> emitOto(aq, idx, refScale)
                2 -> emitPleco(aq, refScale)
                3 -> emitCory(aq, idx, refScale)
                4 -> emitShrimp(aq, idx, refScale)
                5 -> emitSnail(aq, refScale)
            }
        }

        // 2C. Sand Puffs, Floating Frogbit/Salvinia Canopy + Bubble Nest, Diffuser Bubbles, Pellets & Meniscus
        emitSandPuffs(aq)
        emitFloatingCanopyAndBubbleNest(aq, refScale)
        emitBubblesAndPellets(aq)
        emitMeniscusHighlight(aq)
        flushBatch(texAtlas)

        // Pass 3: Unclipped Low-Iron Rimless Glass Frame & Diagonal Sheen
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        emitGlassFrame(aq)
        flushBatch(texAtlas)

        // Pass 4: Rare Cat Visitor Overlay (allocated ONLY during the ~12% rare visit, freed immediately when hidden!)
        if (aq.gpuCatActive) {
            val catW = (w / 2).coerceIn(320, 640)
            val catH = (h / 2).coerceIn(480, 1400)
            var cBmp = catScratchBitmap
            if (cBmp == null || cBmp.isRecycled || cBmp.width != catW || cBmp.height != catH) {
                cBmp?.let { if (!it.isRecycled) it.recycle() }
                cBmp = Bitmap.createBitmap(catW, catH, Bitmap.Config.ARGB_8888)
                catScratchBitmap = cBmp
                lastCatUploadTime = -1f
            }
            // Refresh cat overlay at ~24fps (buttery smooth blinking/ears/paw while minimal CPU!)
            if (lastCatUploadTime < 0f || abs(simTime - lastCatUploadTime) >= 0.040f) {
                lastCatUploadTime = simTime
                aq.renderGpuCatOverlay(cBmp, wf, hf)
                texCatOverlay = uploadBitmapToTexture(texCatOverlay, cBmp, recycleAfter = false)
            }
            if (texCatOverlay != 0) {
                pushQuad(0f, 0f, wf, hf, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 0f)
                flushBatch(texCatOverlay)
            }
        } else if (texCatOverlay != 0 || catScratchBitmap != null) {
            if (texCatOverlay != 0) {
                val arr = intArrayOf(texCatOverlay)
                GLES20.glDeleteTextures(1, arr, 0)
                texCatOverlay = 0
            }
            catScratchBitmap?.let { if (!it.isRecycled) it.recycle() }
            catScratchBitmap = null
            lastCatUploadTime = -1f
        }
    }

    // =========================================================================
    // FOLD-PROOF CURVED SILK BETTA MESH & SMOOTHED SERPENTINE KUHLI RIBBON
    // =========================================================================

    private fun emitBettaRibbon(aq: AquariumBiotopeEngine, idx: Int) {
        val nx = aq.gpuBettaSpineX(idx)
        val ny = aq.gpuBettaSpineY(idx)
        val nz = aq.gpuBettaSpineZ(idx)
        val smoothFacing = aq.gpuBettaSmoothFacing(idx).coerceIn(-1f, 1f)
        val swimPhase = aq.gpuBettaSwimPhase(idx)
        val speed = aq.gpuBettaSpeed(idx)
        val flare = aq.gpuBettaFlare(idx)
        val tankW = aq.gpuTankW
        val unitLen = (tankW * 0.074f).coerceIn(24f, 76f)
        val persp = aq.perspScale(nz[2])
        val scale = (unitLen / 76f) * persp * (1f + flare * 0.06f)
        val spdNorm = (speed / tankW.coerceAtLeast(1f)).coerceIn(0f, 0.35f)
        val fog = aq.depthFog(nz[2])
        val inShaft = aq.isInLightShaft(nx[2])
        val brightness = if (inShaft) (if (aq.gpuIsNight) 1.07f else 1.13f) else 1.0f

        // Anchor smoothly at torso center (nx[3], ny[3])
        val cx = nx[3]
        val cy = ny[3]
        val facingSign = if (smoothFacing >= 0f) 1f else -1f
        // Smooth 3D yaw foreshortening as Betta glides through a turn (never snaps or folds!)
        val yawForeshorten = (0.42f + 0.58f * abs(smoothFacing)).coerceIn(0.42f, 1.0f)

        // Smooth pitch angle derived from head-to-mid torso vector, gently clamped to +/- 28 deg
        val hdx = (nx[0] - nx[5]) * facingSign
        val hdy = ny[0] - ny[5]
        val rawPitchRad = atan2(hdy, abs(hdx).coerceAtLeast(14f))
        val pitchRad = rawPitchRad.coerceIn(-0.48f, 0.48f) * facingSign
        val cR = cos(pitchRad)
        val sR = sin(pitchRad)

        // Organic C-curve turn bend from live head-vs-tail vertical deflection (strictly bounded -> zero folds!)
        val tailDy = ((ny[11] - ny[3]) - (ny[0] - ny[3]) * -1.4f).coerceIn(-unitLen * 0.65f, unitLen * 0.65f)
        val turnBend = tailDy * 0.32f

        // Baked Betta slot `idx` spans [ox..ox+512, 0..256]; fish occupies [ox+136 .. ox+396] (width = 260px, head at ox+340)
        val ox = idx * 512f
        val uTail = (ox + 132f) / ATLAS_W
        val uHead = (ox + 402f) / ATLAS_W
        val vTop = 4f / ATLAS_H
        val vBot = 252f / ATLAS_H

        // 10 smooth columns from head tip (s=0) to flowing caudal veil tip (s=1)
        val cols = 10
        val totalLen = 270f * scale * yawForeshorten
        val halfH = 124f * scale
        val headOffset = 78f * scale * yawForeshorten // places nx[3] right on the Betta's torso center

        ensureCapacity((cols - 1) * 6)
        for (i in 0 until cols) {
            val s = i.toFloat() / (cols - 1).toFloat() // 0 = nose, 1 = caudal veil tip
            val lx = (headOffset - s * totalLen) * facingSign
            // Traveling wet-silk S-wave increases smoothly from 0 at head to lush billow at caudal veil!
            val flexEnv = s * s
            val waveAmp = unitLen * (0.095f + spdNorm * 0.24f) * persp * flexEnv
            val lyCenter = sin(swimPhase - s * 3.1f) * waveAmp + turnBend * flexEnv

            val lyTop = lyCenter - halfH
            val lyBot = lyCenter + halfH

            val xT = cx + lx * cR - lyTop * sR
            val yT = cy + lx * sR + lyTop * cR
            val xB = cx + lx * cR - lyBot * sR
            val yB = cy + lx * sR + lyBot * cR

            ribX[i] = xT; ribY[i] = yT
            ribUpX[i] = xB; ribUpY[i] = yB
            ribU[i] = uHead + (uTail - uHead) * s
        }

        for (i in 0 until cols - 1) {
            val u0 = ribU[i]; val u1 = ribU[i + 1]
            pushVert(ribX[i], ribY[i], u0, vTop, brightness, brightness, brightness, 1f, fog)
            pushVert(ribUpX[i], ribUpY[i], u0, vBot, brightness, brightness, brightness, 1f, fog)
            pushVert(ribX[i + 1], ribY[i + 1], u1, vTop, brightness, brightness, brightness, 1f, fog)
            pushVert(ribX[i + 1], ribY[i + 1], u1, vTop, brightness, brightness, brightness, 1f, fog)
            pushVert(ribUpX[i], ribUpY[i], u0, vBot, brightness, brightness, brightness, 1f, fog)
            pushVert(ribUpX[i + 1], ribUpY[i + 1], u1, vBot, brightness, brightness, brightness, 1f, fog)
        }
    }

    private fun emitKuhliRibbon(aq: AquariumBiotopeEngine) {
        val kx = aq.gpuKuhliX
        val ky = aq.gpuKuhliY
        val sc = aq.perspScale(aq.gpuKuhliZ)
        val fog = aq.depthFog(aq.gpuKuhliZ)
        val refScale = aq.gpuTankW / 1100f
        // Tight eel half-height matching baked Kuhli strip (+/-18px in atlas -> zero boxy overlap!)
        val halfH = 19f * refScale * sc
        val n = AquariumBiotopeEngine.KUHLI_N

        // Chaikin midpoint subdivision: 10 joints -> 19 silky smooth curved points (zero jagged kinks!)
        val smoothCount = n * 2 - 1 // 19
        ribX[0] = kx[0]; ribY[0] = ky[0]
        for (i in 1 until n - 1) {
            val prevX = kx[i - 1]; val prevY = ky[i - 1]
            val curX = kx[i]; val curY = ky[i]
            val nextX = kx[i + 1]; val nextY = ky[i + 1]
            ribX[i * 2 - 1] = prevX * 0.25f + curX * 0.75f
            ribY[i * 2 - 1] = prevY * 0.25f + curY * 0.75f
            ribX[i * 2] = curX * 0.75f + nextX * 0.25f
            ribY[i * 2] = curY * 0.75f + nextY * 0.25f
        }
        ribX[smoothCount - 2] = kx[n - 2] * 0.5f + kx[n - 1] * 0.5f
        ribY[smoothCount - 2] = ky[n - 2] * 0.5f + ky[n - 1] * 0.5f
        ribX[smoothCount - 1] = kx[n - 1]; ribY[smoothCount - 1] = ky[n - 1]

        // Parallel-transport normal continuity so ribbon NEVER bowtie-twists on sharp bends!
        var prevNx = 0f
        var prevNy = -1f
        for (i in 0 until smoothCount) {
            val pIdx = if (i == 0) 0 else i - 1
            val nIdx = if (i == smoothCount - 1) smoothCount - 1 else i + 1
            var dx = ribX[pIdx] - ribX[nIdx]
            var dy = ribY[pIdx] - ribY[nIdx]
            val len = hypot(dx, dy)
            var nx: Float
            var ny: Float
            if (len < 0.05f) {
                nx = prevNx; ny = prevNy
            } else {
                dx /= len; dy /= len
                nx = -dy; ny = dx
                if (i > 0 && (nx * prevNx + ny * prevNy) < 0f) {
                    nx = -nx; ny = -ny
                }
            }
            prevNx = nx; prevNy = ny
            ribUpX[i] = nx
            ribUpY[i] = ny
            ribScale[i] = 1f
            val s = i.toFloat() / (smoothCount - 1).toFloat()
            ribU[i] = (744f - s * 214f).coerceIn(520f, 756f) / ATLAS_W
        }

        val vTop = (384f - 20f) / ATLAS_H
        val vBot = (384f + 20f) / ATLAS_H
        emitRibbonStrip(smoothCount, halfH, vTop, vBot, 1f, 1f, 1f, 1f, fog)
    }

    private fun emitRibbonStrip(
        cols: Int,
        halfHBase: Float,
        vTop: Float,
        vBot: Float,
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        fog: Float
    ) {
        ensureCapacity((cols - 1) * 6)
        for (i in 0 until cols - 1) {
            val hh0 = halfHBase * ribScale[i]
            val hh1 = halfHBase * ribScale[i + 1]
            val x0t = ribX[i] + ribUpX[i] * hh0
            val y0t = ribY[i] + ribUpY[i] * hh0
            val x0b = ribX[i] - ribUpX[i] * hh0
            val y0b = ribY[i] - ribUpY[i] * hh0

            val x1t = ribX[i + 1] + ribUpX[i + 1] * hh1
            val y1t = ribY[i + 1] + ribUpY[i + 1] * hh1
            val x1b = ribX[i + 1] - ribUpX[i + 1] * hh1
            val y1b = ribY[i + 1] - ribUpY[i + 1] * hh1

            val u0 = ribU[i]
            val u1 = ribU[i + 1]

            pushVert(x0t, y0t, u0, vTop, r, g, b, a, fog)
            pushVert(x0b, y0b, u0, vBot, r, g, b, a, fog)
            pushVert(x1t, y1t, u1, vTop, r, g, b, a, fog)
            pushVert(x1t, y1t, u1, vTop, r, g, b, a, fog)
            pushVert(x0b, y0b, u0, vBot, r, g, b, a, fog)
            pushVert(x1b, y1b, u1, vBot, r, g, b, a, fog)
        }
    }

    // =========================================================================
    // SWAYING COMMUNITY FISH, CLEANERS & BOTANICALS
    // =========================================================================

    private fun emitWigglingFish(
        cx: Float,
        cy: Float,
        sizePx: Float,
        facingRight: Boolean,
        pitchDeg: Float,
        phase: Float,
        wagAmpPx: Float,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        brightness: Float,
        fog: Float
    ) {
        // 4-column horizontal segmented quad so tail visibly flicks smoothly on the GPU!
        val segs = 4
        ensureCapacity(segs * 6)
        val rad = pitchDeg * (PI.toFloat() / 180f)
        val cR = cos(rad)
        val sR = sin(rad)
        val dir = if (facingRight) 1f else -1f
        val halfW = sizePx * 0.5f
        val halfH = sizePx * 0.5f

        for (i in 0 until segs) {
            val f0 = i.toFloat() / segs
            val f1 = (i + 1).toFloat() / segs
            // f=0 is tail (left in baked sprite), f=1 is head (right in baked sprite)
            val tailFactor0 = (1f - f0) * (1f - f0)
            val tailFactor1 = (1f - f1) * (1f - f1)
            val wag0 = sin(phase - (1f - f0) * 2.2f) * wagAmpPx * tailFactor0
            val wag1 = sin(phase - (1f - f1) * 2.2f) * wagAmpPx * tailFactor1

            val lx0 = (-halfW + sizePx * f0) * dir
            val lx1 = (-halfW + sizePx * f1) * dir

            val ly0t = -halfH + wag0
            val ly0b = halfH + wag0
            val ly1t = -halfH + wag1
            val ly1b = halfH + wag1

            val x0t = cx + lx0 * cR - ly0t * sR
            val y0t = cy + lx0 * sR + ly0t * cR
            val x0b = cx + lx0 * cR - ly0b * sR
            val y0b = cy + lx0 * sR + ly0b * cR
            val x1t = cx + lx1 * cR - ly1t * sR
            val y1t = cy + lx1 * sR + ly1t * cR
            val x1b = cx + lx1 * cR - ly1b * sR
            val y1b = cy + lx1 * sR + ly1b * cR

            val uu0 = u0 + (u1 - u0) * f0
            val uu1 = u0 + (u1 - u0) * f1

            pushVert(x0t, y0t, uu0, v0, brightness, brightness, brightness, 1f, fog)
            pushVert(x0b, y0b, uu0, v1, brightness, brightness, brightness, 1f, fog)
            pushVert(x1t, y1t, uu1, v0, brightness, brightness, brightness, 1f, fog)
            pushVert(x1t, y1t, uu1, v0, brightness, brightness, brightness, 1f, fog)
            pushVert(x0b, y0b, uu0, v1, brightness, brightness, brightness, 1f, fog)
            pushVert(x1b, y1b, uu1, v1, brightness, brightness, brightness, 1f, fog)
        }
    }

    private fun emitRasbora(aq: AquariumBiotopeEngine, idx: Int, refScale: Float) {
        val x = aq.gpuRasboraX(idx); val y = aq.gpuRasboraY(idx); val z = aq.gpuRasboraZ(idx)
        val sc = refScale * aq.perspScale(z)
        val fog = aq.depthFog(z)
        val bright = if (aq.isInLightShaft(x)) 1.12f else 1.0f
        emitWigglingFish(
            x, y, 252f * sc, aq.gpuRasboraFacing(idx) >= 0f, aq.gpuRasboraPitch(idx),
            aq.gpuRasboraPhase(idx), 5.5f * sc,
            U0_SHOAL, V0_ROW1, U1_SHOAL, V1_ROW1, bright, fog
        )
    }

    private fun emitGlassCat(aq: AquariumBiotopeEngine, idx: Int, refScale: Float) {
        val x = aq.gpuGlassCatX(idx); val y = aq.gpuGlassCatY(idx); val z = aq.gpuGlassCatZ(idx)
        val sc = refScale * aq.perspScale(z)
        val fog = aq.depthFog(z)
        val bright = if (aq.isInLightShaft(x)) 1.08f else 1.0f
        emitWigglingFish(
            x, y, 252f * sc, aq.gpuGlassCatFacing(idx) >= 0f, aq.gpuGlassCatPitch(idx),
            aq.gpuGlassCatPhase(idx), 6.0f * sc,
            U0_PAIR, V0_ROW1, U1_PAIR, V1_ROW1, bright, fog
        )
    }

    private fun emitOto(aq: AquariumBiotopeEngine, idx: Int, refScale: Float) {
        val x = aq.gpuOtoX(idx); val y = aq.gpuOtoY(idx); val z = aq.gpuOtoZ(idx)
        val sc = refScale * aq.perspScale(z)
        val fog = aq.depthFog(z)
        val deg = aq.gpuOtoAngleRad(idx) * (180f / PI.toFloat())
        when (aq.gpuOtoPlaneKind(idx)) {
            0 -> pushCenteredSprite(x, y, 252f * sc, 252f * sc, deg + 90f, false, U0_OTO_F, V0_ROW3, U1_OTO_F, V1_ROW3, 1f, 1f, 1f, 1f, fog)
            1 -> pushCenteredSprite(x, y, 252f * sc, 252f * sc, deg + 90f, false, U0_OTO_B, V0_ROW3, U1_OTO_B, V1_ROW3, 1f, 1f, 1f, 1f, fog)
            2 -> {
                // LEFT_GLASS: vertical hugging left inner glass wall (belly facing left wall!)
                val vertDeg = if (sin(aq.gpuOtoAngleRad(idx)) >= 0f) 90f else -90f
                val insetX = (aq.gpuTankX + aq.gpuTankW * 0.020f).coerceAtLeast(x)
                pushCenteredSprite(insetX, y, 252f * sc, 252f * sc, vertDeg, false, U0_OTO_S, V0_ROW1, U1_OTO_S, V1_ROW1, 1f, 1f, 1f, 1f, fog, flipY = vertDeg < 0f)
            }
            3 -> {
                // RIGHT_GLASS: vertical hugging right inner glass wall (belly facing right wall, never clipped!)
                val vertDeg = if (sin(aq.gpuOtoAngleRad(idx)) >= 0f) 90f else -90f
                val insetX = (aq.gpuTankX + aq.gpuTankW * 0.980f).coerceAtMost(x)
                pushCenteredSprite(insetX, y, 252f * sc, 252f * sc, vertDeg, false, U0_OTO_S, V0_ROW1, U1_OTO_S, V1_ROW1, 1f, 1f, 1f, 1f, fog, flipY = vertDeg >= 0f)
            }
            else -> {
                // TRANSIT: smooth mid-water swimming along exact flight path!
                val trDeg = aq.gpuOtoTransitAngleRad(idx) * (180f / PI.toFloat())
                pushCenteredSprite(x, y, 252f * sc, 252f * sc, trDeg, false, U0_OTO_S, V0_ROW1, U1_OTO_S, V1_ROW1, 1f, 1f, 1f, 1f, fog, flipY = !aq.gpuOtoTransitFacingRight(idx))
            }
        }
    }

    private fun emitPleco(aq: AquariumBiotopeEngine, refScale: Float) {
        val x = aq.gpuPlecoX(); val y = aq.gpuPlecoY(); val z = aq.gpuPlecoZ()
        val sc = refScale * aq.perspScale(z)
        val fog = aq.depthFog(z)
        val deg = aq.gpuPlecoAngleRad() * (180f / PI.toFloat())
        when (aq.gpuPlecoPlaneKind()) {
            0 -> pushCenteredSprite(x, y, 252f * sc, 252f * sc, deg + 90f, false, U0_PLECO_F, V0_ROW3, U1_PLECO_F, V1_ROW3, 1f, 1f, 1f, 1f, fog)
            1 -> pushCenteredSprite(x, y, 252f * sc, 252f * sc, deg + 90f, false, U0_PLECO_B, V0_ROW3, U1_PLECO_B, V1_ROW3, 1f, 1f, 1f, 1f, fog)
            2 -> {
                // WOOD: flush on top of curved Spiderwood branch, aligned with branch tangent!
                pushCenteredSprite(x, y, 252f * sc, 252f * sc, deg, aq.gpuPlecoDir() < 0f, U0_PLECO_S, V0_ROW1, U1_PLECO_S, V1_ROW1, 1f, 1f, 1f, 1f, fog)
            }
            else -> {
                // TRANSIT: swimming along exact flight vector!
                pushCenteredSprite(x, y, 252f * sc, 252f * sc, deg, false, U0_PLECO_S, V0_ROW1, U1_PLECO_S, V1_ROW1, 1f, 1f, 1f, 1f, fog, flipY = aq.gpuPlecoDir() < 0f)
            }
        }
    }

    private fun emitCory(aq: AquariumBiotopeEngine, idx: Int, refScale: Float) {
        val x = aq.gpuCoryX(idx); val y = aq.gpuCoryY(idx); val z = aq.gpuCoryZ(idx)
        val sc = refScale * aq.perspScale(z)
        val fog = aq.depthFog(z)
        emitWigglingFish(
            x, y, 252f * sc, aq.gpuCoryDir(idx) >= 0f, aq.gpuCoryPitch(idx),
            aq.gpuCoryPhase(idx), 4.8f * sc,
            U0_CORY, V0_ROW1, U1_CORY, V1_ROW1, 1f, fog
        )
    }

    private fun emitShrimp(aq: AquariumBiotopeEngine, idx: Int, refScale: Float) {
        val x = aq.gpuShrimpX(idx); val y = aq.gpuShrimpY(idx); val z = aq.gpuShrimpZ(idx)
        val sc = refScale * aq.perspScale(z)
        val fog = aq.depthFog(z)
        pushCenteredSprite(
            x, y, 252f * sc, 252f * sc, aq.gpuShrimpAngleDeg(idx), aq.gpuShrimpDir(idx) < 0f,
            U0_SHRIMP, V0_ROW1, U1_SHRIMP, V1_ROW1, 1f, 1f, 1f, 1f, fog
        )
    }

    private fun emitSnail(aq: AquariumBiotopeEngine, refScale: Float) {
        val x = aq.gpuSnailX(); val y = aq.gpuSnailY(); val z = aq.gpuSnailZ()
        val sc = refScale * aq.perspScale(z)
        val fog = aq.depthFog(z)
        if (aq.gpuSnailIsFrontGlass()) {
            val deg = aq.gpuSnailAngleRad() * (180f / PI.toFloat()) + 90f
            pushCenteredSprite(x, y, 252f * sc, 252f * sc, deg, false, U0_SNAIL_F, V0_ROW3, U1_SNAIL_F, V1_ROW3, 1f, 1f, 1f, 1f, fog)
        } else {
            pushCenteredSprite(x, y, 252f * sc, 252f * sc, 0f, aq.gpuSnailDir() < 0f, U0_SNAIL_S, V0_ROW1, U1_SNAIL_S, V1_ROW1, 1f, 1f, 1f, 1f, fog)
        }
    }

    private fun emitSwayingPlant(
        baseX: Float,
        baseY: Float,
        widthPx: Float,
        heightPx: Float,
        tipBendPx: Float,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        fog: Float
    ) {
        // 6-row vertical triangle strip: root pinned at baseY (t=0), quadratic fluid bend toward tip (t=1)
        val rows = 6
        ensureCapacity(rows * 6)
        val hw = widthPx * 0.5f
        for (i in 0 until rows) {
            val t0 = i.toFloat() / rows
            val t1 = (i + 1).toFloat() / rows
            val bx0 = baseX + tipBendPx * t0 * t0
            val bx1 = baseX + tipBendPx * t1 * t1
            val y0 = baseY - heightPx * t0
            val y1 = baseY - heightPx * t1
            // v1 is bottom (root), v0 is top (tip)
            val vv0 = v1 - (v1 - v0) * t0
            val vv1 = v1 - (v1 - v0) * t1

            pushVert(bx0 - hw, y0, u0, vv0, 1f, 1f, 1f, 1f, fog)
            pushVert(bx0 + hw, y0, u1, vv0, 1f, 1f, 1f, 1f, fog)
            pushVert(bx1 - hw, y1, u0, vv1, 1f, 1f, 1f, 1f, fog)
            pushVert(bx1 - hw, y1, u0, vv1, 1f, 1f, 1f, 1f, fog)
            pushVert(bx0 + hw, y0, u1, vv0, 1f, 1f, 1f, 1f, fog)
            pushVert(bx1 + hw, y1, u1, vv1, 1f, 1f, 1f, 1f, fog)
        }
    }

    // =========================================================================
    // ATMOSPHERIC EFFECTS, CAUSTICS, SHADOWS, CANOPY, BUBBLES & GLASS FRAME
    // =========================================================================

    private fun emitWaterMotes(aq: AquariumBiotopeEngine, isBatterySaver: Boolean) {
        val count = if (isBatterySaver) 10 else aq.gpuMoteCount
        val mc = aq.gpuMoteColor
        val r = ((mc shr 16) and 0xFF) / 255f
        val g = ((mc shr 8) and 0xFF) / 255f
        val b = (mc and 0xFF) / 255f
        val a = ((mc ushr 24) and 0xFF) / 255f
        for (i in 0 until count) {
            val mr = aq.gpuMoteR(i) * 2.4f
            pushCenteredSprite(aq.gpuMoteX(i), aq.gpuMoteY(i), mr * 2f, mr * 2f, 0f, false, U0_DISC, V0_DISC, U1_DISC, V1_DISC, r, g, b, a, 0f)
        }
    }

    private fun emitMeniscusReflections(aq: AquariumBiotopeEngine, activeBettaCount: Int) {
        if (aq.gpuIsAmoled) return
        val waterY = aq.gpuWaterY; val tankH = aq.gpuTankH; val tankW = aq.gpuTankW
        for (i in 0 until activeBettaCount) {
            val bx = aq.gpuBettaSpineX(i)[1]
            val by = aq.gpuBettaSpineY(i)[1]
            val bz = aq.gpuBettaSpineZ(i)[1]
            val dist = by - waterY
            if (dist in 2f..(tankH * 0.28f)) {
                val frac = 1f - dist / (tankH * 0.28f)
                val col = aq.gpuBettaBodyCol(i)
                val r = ((col shr 16) and 0xFF) / 255f
                val g = ((col shr 8) and 0xFF) / 255f
                val b = (col and 0xFF) / 255f
                val alpha = frac * (1f - bz * 0.4f) * 0.24f
                val rx = tankW * 0.068f * aq.perspScale(bz)
                val ry = rx * 0.24f
                pushCenteredSprite(bx, waterY + dist * 0.14f, rx * 2f, ry * 2f, 0f, false, U0_DISC, V0_DISC, U1_DISC, V1_DISC, r, g, b, alpha, 0f)
            }
        }
    }

    private fun emitSandCaustics(aq: AquariumBiotopeEngine, isBatterySaver: Boolean) {
        if (aq.gpuIsAmoled) return
        val cc = aq.gpuCausticColor
        val aBase = ((cc ushr 24) and 0xFF) / 255f
        if (aBase <= 0.01f) return
        val r = ((cc shr 16) and 0xFF) / 255f
        val g = ((cc shr 8) and 0xFF) / 255f
        val b = (cc and 0xFF) / 255f
        val count = if (isBatterySaver) 4 else 7
        val tankX = aq.gpuTankX; val tankW = aq.gpuTankW; val sandY = aq.gpuSandY; val tankH = aq.gpuTankH
        val simTime = aq.gpuSimTime
        for (i in 0 until count) {
            val u = ((i + 0.5f) / count.toFloat() + sin(simTime * 0.55f + i * 1.3f) * 0.045f).coerceIn(0.06f, 0.94f)
            val cx = tankX + u * tankW
            val cy = sandY + tankH * (0.012f + (i % 2) * 0.024f)
            val cw = tankW * (0.11f + (i % 3) * 0.028f)
            val ch = tankH * 0.026f
            val pulse = 0.65f + 0.35f * sin(simTime * 1.4f + i * 1.7f)
            pushCenteredSprite(cx, cy, cw, ch, 0f, false, U0_CAUSTIC, V0_CAUSTIC, U1_CAUSTIC, V1_CAUSTIC, r, g, b, aBase * pulse, 0f)
        }
    }

    private fun emitCreatureSandShadows(aq: AquariumBiotopeEngine, activeBettaCount: Int, enableCleaners: Boolean) {
        if (aq.gpuIsAmoled) return
        val tankW = aq.gpuTankW; val tankH = aq.gpuTankH
        for (i in 0 until activeBettaCount) {
            val bx = aq.gpuBettaSpineX(i)[3]
            val by = aq.gpuBettaSpineY(i)[3]
            val bz = aq.gpuBettaSpineZ(i)[3]
            val floorY = aq.gpuSandFloorYAtZ(bz)
            val hAbove = (floorY - by).coerceAtLeast(0f)
            val fade = (1f - hAbove / (tankH * 0.72f)).coerceIn(0.18f, 0.90f)
            val rx = tankW * 0.058f * aq.perspScale(bz) * (0.72f + fade * 0.32f)
            val ry = rx * 0.24f
            pushCenteredSprite(bx, floorY + 2f, rx * 2f, ry * 2f, 0f, false, U0_DISC, V0_DISC, U1_DISC, V1_DISC, 0.04f, 0.06f, 0.05f, fade * 0.30f, 0f)
        }
        if (enableCleaners) {
            for (i in 0 until 2) {
                val cx = aq.gpuCoryX(i); val cz = aq.gpuCoryZ(i)
                val floorY = aq.gpuSandFloorYAtZ(cz)
                val rx = tankW * 0.026f * aq.perspScale(cz)
                pushCenteredSprite(cx, floorY + 1f, rx * 2f, rx * 0.45f, 0f, false, U0_DISC, V0_DISC, U1_DISC, V1_DISC, 0.04f, 0.06f, 0.05f, 0.24f, 0f)
            }
        }
    }

    private fun emitFloatingCanopyAndBubbleNest(aq: AquariumBiotopeEngine, refScale: Float) {
        val fracs = aq.gpuFloaterFracs
        val waveH = aq.gpuWaveH
        val tankX = aq.gpuTankX; val tankW = aq.gpuTankW; val waterY = aq.gpuWaterY
        val simTime = aq.gpuSimTime
        val tileW = 165f * refScale
        val tileH = 148f * refScale

        // 6 bobbing Frogbit/Salvinia pads with delicate GPU-swayed hanging roots
        for (i in fracs.indices) {
            val f = fracs[i]
            val fx = tankX + f * tankW
            val wIdx = (f * (waveH.size - 1)).roundToInt().coerceIn(0, waveH.size - 1)
            val fy = waterY + waveH[wIdx]
            val padScale = 0.85f + (i % 2) * 0.22f
            val wPx = tileW * padScale
            val hPx = tileH * padScale
            // Anchor pad top right on meniscus (fcy=44 in 256px tile), sway trailing roots gently below!
            val topY = fy - hPx * (44f / 256f)
            val sway = sin(simTime * 1.1f + i * 1.25f) * tankW * 0.014f
            val rows = 4
            ensureCapacity(rows * 6)
            val hw = wPx * 0.5f
            for (r in 0 until rows) {
                val t0 = r.toFloat() / rows
                val t1 = (r + 1).toFloat() / rows
                val bx0 = fx + sway * t0 * t0
                val bx1 = fx + sway * t1 * t1
                val y0 = topY + hPx * t0
                val y1 = topY + hPx * t1
                val vv0 = V0_FLOATER + (V1_FLOATER - V0_FLOATER) * t0
                val vv1 = V0_FLOATER + (V1_FLOATER - V0_FLOATER) * t1
                pushVert(bx0 - hw, y0, U0_FLOATER, vv0, 1f, 1f, 1f, 1f, 0f)
                pushVert(bx0 + hw, y0, U1_FLOATER, vv0, 1f, 1f, 1f, 1f, 0f)
                pushVert(bx1 - hw, y1, U0_FLOATER, vv1, 1f, 1f, 1f, 1f, 0f)
                pushVert(bx1 - hw, y1, U0_FLOATER, vv1, 1f, 1f, 1f, 1f, 0f)
                pushVert(bx0 + hw, y0, U1_FLOATER, vv0, 1f, 1f, 1f, 1f, 0f)
                pushVert(bx1 + hw, y1, U1_FLOATER, vv1, 1f, 1f, 1f, 1f, 0f)
            }
        }

        // Living Betta Surface Bubble Nest tucked under the left floating pads!
        val nestX = tankX + tankW * 0.24f
        val nestN = aq.gpuBubbleNestCount.coerceIn(4, 18)
        for (i in 0 until nestN) {
            val bx = nestX + (i - nestN * 0.5f) * (tankW * 0.0085f)
            val by = waterY + 2f + (i % 3) * 2.2f
            val br = (tankW * (0.0050f + (i % 2) * 0.0020f)).coerceIn(3f, 8f)
            pushCenteredSprite(bx, by, br * 2f, br * 2f, 0f, false, U0_BUBBLE, V0_BUBBLE, U1_BUBBLE, V1_BUBBLE, 0.90f, 0.97f, 1f, 0.65f, 0f)
        }
    }

    private fun emitSandPuffs(aq: AquariumBiotopeEngine) {
        val count = aq.gpuSandPuffCount
        for (i in 0 until count) {
            if (!aq.gpuSandPuffActive(i)) continue
            val a = aq.gpuSandPuffAlpha(i) * 0.42f
            val sz = aq.gpuTankW * 0.018f * (1.3f - a)
            pushCenteredSprite(aq.gpuSandPuffX(i), aq.gpuSandPuffY(i), sz, sz, 0f, false, U0_DISC, V0_DISC, U1_DISC, V1_DISC, 0.85f, 0.78f, 0.64f, a, 0f)
        }
    }

    private fun emitBubblesAndPellets(aq: AquariumBiotopeEngine) {
        val bc = aq.gpuBubbleColor
        val br = ((bc shr 16) and 0xFF) / 255f
        val bg = ((bc shr 8) and 0xFF) / 255f
        val bb = (bc and 0xFF) / 255f
        val ba = (((bc ushr 24) and 0xFF) / 255f).coerceIn(0.45f, 0.92f)
        val bCount = aq.gpuBubbleCount
        for (i in 0 until bCount) {
            if (!aq.gpuBubbleActive(i)) continue
            val r = aq.gpuBubbleR(i).coerceAtLeast(2.2f)
            pushCenteredSprite(aq.gpuBubbleX(i), aq.gpuBubbleY(i), r * 2.2f, r * 2.2f, 0f, false, U0_BUBBLE, V0_BUBBLE, U1_BUBBLE, V1_BUBBLE, br, bg, bb, ba, 0f)
        }

        val tankW = aq.gpuTankW
        val pCount = aq.gpuPelletCount
        for (i in 0 until pCount) {
            if (!aq.gpuPelletActive(i)) continue
            val ps = aq.perspScale(aq.gpuPelletZ(i))
            if (aq.gpuPelletIsWafer(i)) {
                val rx = (tankW * 0.012f * ps).coerceIn(4f, 11f)
                pushCenteredSprite(aq.gpuPelletX(i), aq.gpuPelletY(i), rx * 2f, rx * 0.96f, 0f, false, U0_PELLET, V0_PELLET, U1_PELLET, V1_PELLET, 0.35f, 0.54f, 0.31f, 1f, 0f)
            } else {
                val rad = (tankW * 0.0058f * ps).coerceIn(2.6f, 6.2f)
                pushCenteredSprite(aq.gpuPelletX(i), aq.gpuPelletY(i), rad * 2f, rad * 2f, 0f, false, U0_PELLET, V0_PELLET, U1_PELLET, V1_PELLET, 0.85f, 0.59f, 0.26f, 1f, 0f)
            }
        }
    }

    private fun emitMeniscusHighlight(aq: AquariumBiotopeEngine) {
        val waveH = aq.gpuWaveH
        val n = waveH.size
        val tankX = aq.gpuTankX; val tankW = aq.gpuTankW; val tankH = aq.gpuTankH; val waterY = aq.gpuWaterY
        val simTime = aq.gpuSimTime
        val ge = aq.gpuGlassEdgeColor
        val r = ((ge shr 16) and 0xFF) / 255f
        val g = ((ge shr 8) and 0xFF) / 255f
        val b = (ge and 0xFF) / 255f
        val a = ((ge ushr 24) and 0xFF) / 255f
        val halfThick = (tankW * 0.0019f).coerceIn(1.1f, 2.2f)

        ensureCapacity((n - 1) * 6)
        var prevX = tankX
        var prevY = waterY + waveH[0] + sin(simTime * 1.35f) * (tankH * 0.0018f)
        for (i in 1 until n) {
            val wx = tankX + (i.toFloat() / (n - 1).toFloat()) * tankW
            val wy = waterY + waveH[i] + sin(simTime * 1.35f + i * 0.24f) * (tankH * 0.0018f)
            pushVert(prevX, prevY - halfThick, U_WHITE, V_WHITE, r, g, b, a, 0f)
            pushVert(prevX, prevY + halfThick, U_WHITE, V_WHITE, r, g, b, a, 0f)
            pushVert(wx, wy - halfThick, U_WHITE, V_WHITE, r, g, b, a, 0f)
            pushVert(wx, wy - halfThick, U_WHITE, V_WHITE, r, g, b, a, 0f)
            pushVert(prevX, prevY + halfThick, U_WHITE, V_WHITE, r, g, b, a, 0f)
            pushVert(wx, wy + halfThick, U_WHITE, V_WHITE, r, g, b, a, 0f)
            prevX = wx; prevY = wy
        }
    }

    private fun emitGlassFrame(aq: AquariumBiotopeEngine) {
        val tankX = aq.gpuTankX; val tankY = aq.gpuTankY; val tankW = aq.gpuTankW; val tankH = aq.gpuTankH
        val wallThick = (tankW * 0.014f).coerceIn(4f, 10f)
        val gt = aq.gpuGlassTintColor
        val tr = ((gt shr 16) and 0xFF) / 255f
        val tg = ((gt shr 8) and 0xFF) / 255f
        val tb = (gt and 0xFF) / 255f
        val ta = ((gt ushr 24) and 0xFF) / 255f

        pushQuad(tankX, tankY, tankX + wallThick, tankY + tankH, U_WHITE, V_WHITE, U_WHITE, V_WHITE, tr, tg, tb, ta, 0f)
        pushQuad(tankX + tankW - wallThick, tankY, tankX + tankW, tankY + tankH, U_WHITE, V_WHITE, U_WHITE, V_WHITE, tr, tg, tb, ta, 0f)
        pushQuad(tankX, tankY + tankH - wallThick, tankX + tankW, tankY + tankH, U_WHITE, V_WHITE, U_WHITE, V_WHITE, tr, tg, tb, ta, 0f)

        // Subtle diagonal low-iron glass reflection sheen
        if (!aq.gpuIsAmoled) {
            ensureCapacity(6)
            val a = 0.055f
            val x0 = tankX + tankW * 0.08f; val x1 = tankX + tankW * 0.17f
            val yTop = tankY + 2f
            val xL = tankX + 2f
            val yB1 = tankY + tankH * 0.18f; val yB2 = tankY + tankH * 0.34f
            pushVert(x0, yTop, U_WHITE, V_WHITE, 1f, 1f, 1f, a, 0f)
            pushVert(x1, yTop, U_WHITE, V_WHITE, 1f, 1f, 1f, a, 0f)
            pushVert(xL, yB1, U_WHITE, V_WHITE, 1f, 1f, 1f, a, 0f)
            pushVert(x1, yTop, U_WHITE, V_WHITE, 1f, 1f, 1f, a, 0f)
            pushVert(xL, yB2, U_WHITE, V_WHITE, 1f, 1f, 1f, a, 0f)
            pushVert(xL, yB1, U_WHITE, V_WHITE, 1f, 1f, 1f, a, 0f)
        }

        // Crisp 1.8..3.6px rimless outer glass edge border (4 thin quads)
        val ge = aq.gpuGlassEdgeColor
        val er = ((ge shr 16) and 0xFF) / 255f
        val eg = ((ge shr 8) and 0xFF) / 255f
        val eb = (ge and 0xFF) / 255f
        val ea = ((ge ushr 24) and 0xFF) / 255f
        val bw = (tankW * 0.0032f).coerceIn(1.8f, 3.6f)
        pushQuad(tankX, tankY, tankX + tankW, tankY + bw, U_WHITE, V_WHITE, U_WHITE, V_WHITE, er, eg, eb, ea, 0f)
        pushQuad(tankX, tankY + tankH - bw, tankX + tankW, tankY + tankH, U_WHITE, V_WHITE, U_WHITE, V_WHITE, er, eg, eb, ea, 0f)
        pushQuad(tankX, tankY, tankX + bw, tankY + tankH, U_WHITE, V_WHITE, U_WHITE, V_WHITE, er, eg, eb, ea, 0f)
        pushQuad(tankX + tankW - bw, tankY, tankX + tankW, tankY + tankH, U_WHITE, V_WHITE, U_WHITE, V_WHITE, er, eg, eb, ea, 0f)
    }

    // =========================================================================
    // LOW-LEVEL ZERO-ALLOCATION VERTEX BATCHER & TEXTURE UPLOAD
    // =========================================================================

    private fun pushCenteredSprite(
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        rotDeg: Float,
        flipX: Boolean,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        fog: Float,
        flipY: Boolean = false
    ) {
        ensureCapacity(6)
        val hw = w * 0.5f
        val hh = h * 0.5f
        val uu0 = if (flipX) u1 else u0
        val uu1 = if (flipX) u0 else u1
        val vv0 = if (flipY) v1 else v0
        val vv1 = if (flipY) v0 else v1

        if (abs(rotDeg) < 0.05f) {
            pushVert(cx - hw, cy - hh, uu0, vv0, r, g, b, a, fog)
            pushVert(cx - hw, cy + hh, uu0, vv1, r, g, b, a, fog)
            pushVert(cx + hw, cy - hh, uu1, vv0, r, g, b, a, fog)
            pushVert(cx + hw, cy - hh, uu1, vv0, r, g, b, a, fog)
            pushVert(cx - hw, cy + hh, uu0, vv1, r, g, b, a, fog)
            pushVert(cx + hw, cy + hh, uu1, vv1, r, g, b, a, fog)
        } else {
            val rad = rotDeg * (PI.toFloat() / 180f)
            val cR = cos(rad)
            val sR = sin(rad)
            val x0 = cx - hw * cR + hh * sR; val y0 = cy - hw * sR - hh * cR
            val x1 = cx - hw * cR - hh * sR; val y1 = cy - hw * sR + hh * cR
            val x2 = cx + hw * cR + hh * sR; val y2 = cy + hw * sR - hh * cR
            val x3 = cx + hw * cR - hh * sR; val y3 = cy + hw * sR + hh * cR
            pushVert(x0, y0, uu0, vv0, r, g, b, a, fog)
            pushVert(x1, y1, uu0, vv1, r, g, b, a, fog)
            pushVert(x2, y2, uu1, vv0, r, g, b, a, fog)
            pushVert(x2, y2, uu1, vv0, r, g, b, a, fog)
            pushVert(x1, y1, uu0, vv1, r, g, b, a, fog)
            pushVert(x3, y3, uu1, vv1, r, g, b, a, fog)
        }
    }

    private fun pushQuad(
        x0: Float, y0: Float, x1: Float, y1: Float,
        u0: Float, v0: Float, u1: Float, v1: Float,
        r: Float, g: Float, b: Float, a: Float, fog: Float
    ) {
        ensureCapacity(6)
        pushVert(x0, y0, u0, v0, r, g, b, a, fog)
        pushVert(x0, y1, u0, v1, r, g, b, a, fog)
        pushVert(x1, y0, u1, v0, r, g, b, a, fog)
        pushVert(x1, y0, u1, v0, r, g, b, a, fog)
        pushVert(x0, y1, u0, v1, r, g, b, a, fog)
        pushVert(x1, y1, u1, v1, r, g, b, a, fog)
    }

    private fun pushTrapezoid(
        topLeft: Float, topRight: Float, topY: Float,
        botLeft: Float, botRight: Float, botY: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float, a: Float, fog: Float
    ) {
        ensureCapacity(6)
        pushVert(topLeft, topY, u, v, r, g, b, a, fog)
        pushVert(botLeft, botY, u, v, r, g, b, a, fog)
        pushVert(topRight, topY, u, v, r, g, b, a, fog)
        pushVert(topRight, topY, u, v, r, g, b, a, fog)
        pushVert(botLeft, botY, u, v, r, g, b, a, fog)
        pushVert(botRight, botY, u, v, r, g, b, a, fog)
    }

    private fun ensureCapacity(extraVerts: Int) {
        if (vertCount + extraVerts > maxVerts) {
            flushBatch(texAtlas)
        }
    }

    private fun pushVert(x: Float, y: Float, u: Float, v: Float, r: Float, g: Float, b: Float, a: Float, fog: Float) {
        if (vertCount >= maxVerts) return
        val o = vertCount * strideFloats
        vertArray[o] = x
        vertArray[o + 1] = y
        vertArray[o + 2] = u
        vertArray[o + 3] = v
        vertArray[o + 4] = r
        vertArray[o + 5] = g
        vertArray[o + 6] = b
        vertArray[o + 7] = a
        vertArray[o + 8] = fog
        vertCount++
    }

    private fun flushBatch(textureId: Int) {
        if (vertCount <= 0 || textureId == 0) {
            vertCount = 0
            return
        }
        vertBuf.clear()
        vertBuf.put(vertArray, 0, vertCount * strideFloats)
        vertBuf.position(0)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)

        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glEnableVertexAttribArray(aUvLoc)
        GLES20.glEnableVertexAttribArray(aColorLoc)
        GLES20.glEnableVertexAttribArray(aFogLoc)

        vertBuf.position(0)
        GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, strideBytes, vertBuf)
        vertBuf.position(2)
        GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, strideBytes, vertBuf)
        vertBuf.position(4)
        GLES20.glVertexAttribPointer(aColorLoc, 4, GLES20.GL_FLOAT, false, strideBytes, vertBuf)
        vertBuf.position(8)
        GLES20.glVertexAttribPointer(aFogLoc, 1, GLES20.GL_FLOAT, false, strideBytes, vertBuf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertCount)

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aUvLoc)
        GLES20.glDisableVertexAttribArray(aColorLoc)
        GLES20.glDisableVertexAttribArray(aFogLoc)
        vertCount = 0
    }

    private fun uploadBitmapToTexture(existingTex: Int, bmp: Bitmap, recycleAfter: Boolean): Int {
        val texId = if (existingTex != 0) {
            existingTex
        } else {
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            ids[0]
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        if (recycleAfter && !bmp.isRecycled) {
            bmp.recycle()
        }
        return texId
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            Log.e(TAG, "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val TAG = "AquariumGlesRenderer"
        private const val ATLAS_W = 2048f
        private const val ATLAS_H = 1024f

        // Packed 2048x1024 Atlas UV Coordinates (with 2px inset padding to prevent bilinear bleed!)
        private const val U0_FLOATER = 1538f / ATLAS_W; private const val U1_FLOATER = 1790f / ATLAS_W
        private const val V0_FLOATER = 2f / ATLAS_H; private const val V1_FLOATER = 254f / ATLAS_H

        private const val U0_DISC = 1794f / ATLAS_W; private const val U1_DISC = 1918f / ATLAS_W
        private const val V0_DISC = 2f / ATLAS_H; private const val V1_DISC = 126f / ATLAS_H

        private const val U0_BUBBLE = 1922f / ATLAS_W; private const val U1_BUBBLE = 2046f / ATLAS_W
        private const val V0_BUBBLE = 2f / ATLAS_H; private const val V1_BUBBLE = 126f / ATLAS_H

        private const val U0_CAUSTIC = 1794f / ATLAS_W; private const val U1_CAUSTIC = 1918f / ATLAS_W
        private const val V0_CAUSTIC = 130f / ATLAS_H; private const val V1_CAUSTIC = 254f / ATLAS_H

        private const val U0_PELLET = 1922f / ATLAS_W; private const val U1_PELLET = 2046f / ATLAS_W
        private const val V0_PELLET = 130f / ATLAS_H; private const val V1_PELLET = 254f / ATLAS_H

        private const val V0_ROW1 = 258f / ATLAS_H; private const val V1_ROW1 = 510f / ATLAS_H
        private const val U0_SHOAL = 2f / ATLAS_W; private const val U1_SHOAL = 254f / ATLAS_W
        private const val U0_PAIR = 258f / ATLAS_W; private const val U1_PAIR = 510f / ATLAS_W
        private const val U0_OTO_S = 770f / ATLAS_W; private const val U1_OTO_S = 1022f / ATLAS_W
        private const val U0_PLECO_S = 1026f / ATLAS_W; private const val U1_PLECO_S = 1278f / ATLAS_W
        private const val U0_CORY = 1282f / ATLAS_W; private const val U1_CORY = 1534f / ATLAS_W
        private const val U0_SHRIMP = 1538f / ATLAS_W; private const val U1_SHRIMP = 1790f / ATLAS_W
        private const val U0_SNAIL_S = 1794f / ATLAS_W; private const val U1_SNAIL_S = 2046f / ATLAS_W

        private const val V0_FERN = 514f / ATLAS_H; private const val V1_FERN = 766f / ATLAS_H
        private const val U0_FERN = 2f / ATLAS_W; private const val U1_FERN = 510f / ATLAS_W
        private const val V0_CRYPTO = 514f / ATLAS_H; private const val V1_CRYPTO = 766f / ATLAS_H
        private const val U0_CRYPTO = 514f / ATLAS_W; private const val U1_CRYPTO = 1022f / ATLAS_W
        private const val V0_HAIR = 514f / ATLAS_H; private const val V1_HAIR = 766f / ATLAS_H
        private const val U0_HAIR = 1026f / ATLAS_W; private const val U1_HAIR = 1534f / ATLAS_W
        private const val V0_VAL = 514f / ATLAS_H; private const val V1_VAL = 766f / ATLAS_H
        private const val U0_VAL = 1538f / ATLAS_W; private const val U1_VAL = 2046f / ATLAS_W

        private const val V0_ROW3 = 770f / ATLAS_H; private const val V1_ROW3 = 1022f / ATLAS_H
        private const val U0_OTO_F = 2f / ATLAS_W; private const val U1_OTO_F = 254f / ATLAS_W
        private const val U0_OTO_B = 258f / ATLAS_W; private const val U1_OTO_B = 510f / ATLAS_W
        private const val U0_PLECO_F = 514f / ATLAS_W; private const val U1_PLECO_F = 766f / ATLAS_W
        private const val U0_PLECO_B = 770f / ATLAS_W; private const val U1_PLECO_B = 1022f / ATLAS_W
        private const val U0_SNAIL_F = 1026f / ATLAS_W; private const val U1_SNAIL_F = 1278f / ATLAS_W

        private const val U_WHITE = 1408f / ATLAS_W
        private const val V_WHITE = 896f / ATLAS_H

        private const val VERTEX_SHADER = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            attribute vec4 aColor;
            attribute float aFog;
            uniform vec2 uScreenSize;
            varying vec2 vUv;
            varying vec4 vColor;
            varying float vFog;
            void main() {
                vec2 ndc = vec2(
                    (aPos.x / uScreenSize.x) * 2.0 - 1.0,
                    1.0 - (aPos.y / uScreenSize.y) * 2.0
                );
                gl_Position = vec4(ndc, 0.0, 1.0);
                vUv = aUv;
                vColor = aColor;
                vFog = aFog;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uFogColor;
            varying vec2 vUv;
            varying vec4 vColor;
            varying float vFog;
            void main() {
                vec4 c = texture2D(uTex, vUv);
                vec3 tinted = c.rgb * vColor.rgb;
                vec3 fogged = mix(tinted, uFogColor * c.a, vFog);
                gl_FragColor = vec4(fogged, c.a) * vColor.a;
            }
        """
    }
}
