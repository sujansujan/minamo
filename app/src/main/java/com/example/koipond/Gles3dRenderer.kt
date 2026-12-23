package com.example.koipond

import android.opengl.EGL14
import android.opengl.GLES20
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure GPU-Native OpenGL ES 2.0 3D Mesh Skinning, Hardware Z-Buffer & Procedural Plant-Sway Engine.
 *
 * Eliminates per-frame CPU 3D mesh generation, CPU lighting, CPU backface culling, CPU O(n^2) Painter's
 * sorting, CPU silhouette edge loops, and CPU Bezier plant ear-clipping:
 * - Static 3D fish meshes (`GL_STATIC_DRAW`) uploaded ONCE at GL init.
 * - Hardware 16-bit tile depth buffer + `GL_CULL_FACE` + inverted-hull 3D silhouette ink (0 mid-frame depth clears!).
 * - GPU vertex-shader spine skinning for Betta torsos (8-joint live 3D spine) and all small/Ocean 3D fish.
 * - GPU vertex-shader swaying aquatic flora (Vallisneria, Java Fern, Cryptocoryne, Hairgrass) in 1 draw call per depth plane.
 */
internal class Gles3dRenderer {

    // -------------------------------------------------------------------------
    // Program 1: GPU 8-Joint Spine-Skinned Volumetric Betta Torso
    // -------------------------------------------------------------------------
    val diorama = GlesDioramaRenderer()

    private var progBetta = 0
    // Packed uniform array locations (1 JNI glUniform4fv call instead of 10-16 separate JNI calls/fish!)
    private var bBlockLoc = -1       // vec4 uBlock[7]: [0]=screen/depth, [1]=params, [2..6]=colors
    private var mBlockLoc = -1       // vec4 uBlock[11]: [0]=screen/depth, [1]=origin/sizeXY, [2]=sizeZ/fwd, [3]=up, [4]=right, [5]=anim, [6..10]=colors
    private val bBlock28 = FloatArray(28)
    private val mBlock44 = FloatArray(44)

    private var bSpinePosLoc = -1
    private var bSpineScaleLoc = -1
    private var bFlagsLoc = -1
    private var bettaVbo = 0
    private var bettaEbo = 0
    private var bettaIdxCount = 0

    private var progMate = 0
    private var mFlagsLoc = -1
    private var mateVbo = 0
    private var mateEbo = 0
    private var mateIdxCount = 0

    // -------------------------------------------------------------------------
    // Program 3: GPU Vertex-Shader Swaying Aquatic Plants (3 Static Depth Planes!)
    // -------------------------------------------------------------------------
    private var progPlant = 0
    private var pScreenLoc = -1
    private var pMotionLoc = -1      // (simTime, parallaxX, leftBend, rightBend)
    private val plantVbo = IntArray(3)
    private val plantEbo = IntArray(3)
    private val plantIdxCount = IntArray(3)
    private var cachedPlantKey = 0

    // Per-frame depth-slice allocator (maps back-to-front creatures into non-overlapping [0.02..0.98] Z slices -> 0 mid-frame clears!)
    private var frameW = 1080f
    private var frameH = 2400f
    private var depthCursor = 0.96f
    private val depthSliceStep = 0.030f
    private val depthHalfBand = 0.013f
    private var hasDepthBuf = true

    // Zero-alloc scratch buffers for uniform uploads & one-time plant baking
    private val spinePos24 = FloatArray(24)
    private val spineScale8 = FloatArray(8)
    private val plantVertsScratch = FloatArray(16_384)
    private val plantIdxScratch = ShortArray(24_576)

    val isReady: Boolean
        get() = progBetta != 0 && progMate != 0 && progPlant != 0

    fun ensureGlInitialized(): Boolean {
        if (progBetta != 0) return true

        val pb = linkProgram(VS_BETTA, FS_LIT, arrayOf("aSpine", "aRadii"))
        val pm = linkProgram(VS_MATE, FS_LIT, arrayOf("aParam", "aShape"))
        val pp = linkProgram(VS_PLANT, FS_PLANT, arrayOf("aPosSway", "aPhaseBend", "aColor"))
        if (pb == 0 || pm == 0 || pp == 0) {
            if (pb != 0) GLES20.glDeleteProgram(pb)
            if (pm != 0) GLES20.glDeleteProgram(pm)
            if (pp != 0) GLES20.glDeleteProgram(pp)
            return false
        }

        progBetta = pb
        bBlockLoc = GLES20.glGetUniformLocation(pb, "uB")
        bSpinePosLoc = GLES20.glGetUniformLocation(pb, "uSpinePos")
        bSpineScaleLoc = GLES20.glGetUniformLocation(pb, "uSpineScale")
        bFlagsLoc = GLES20.glGetUniformLocation(pb, "uFlags")

        progMate = pm
        mBlockLoc = GLES20.glGetUniformLocation(pm, "uM")
        mFlagsLoc = GLES20.glGetUniformLocation(pm, "uFlags")

        progPlant = pp
        pScreenLoc = GLES20.glGetUniformLocation(pp, "uScreenSize")
        pMotionLoc = GLES20.glGetUniformLocation(pp, "uMotion")

        buildStaticBettaMesh()
        buildStaticMateMesh()
        GLES20.glGenBuffers(3, plantVbo, 0)
        GLES20.glGenBuffers(3, plantEbo, 0)
        cachedPlantKey = 0
        return true
    }

    fun releaseGlResources() {
        val hasCtx = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        if (hasCtx) {
            if (bettaVbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(bettaVbo), 0)
            if (bettaEbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(bettaEbo), 0)
            if (mateVbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(mateVbo), 0)
            if (mateEbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(mateEbo), 0)
            if (plantVbo[0] != 0) GLES20.glDeleteBuffers(3, plantVbo, 0)
            if (plantEbo[0] != 0) GLES20.glDeleteBuffers(3, plantEbo, 0)
            if (progBetta != 0) GLES20.glDeleteProgram(progBetta)
            if (progMate != 0) GLES20.glDeleteProgram(progMate)
            if (progPlant != 0) GLES20.glDeleteProgram(progPlant)
        }
        diorama.release(hasCtx)
        bettaVbo = 0; bettaEbo = 0; bettaIdxCount = 0
        mateVbo = 0; mateEbo = 0; mateIdxCount = 0
        for (i in 0 until 3) { plantVbo[i] = 0; plantEbo[i] = 0; plantIdxCount[i] = 0 }
        progBetta = 0; progMate = 0; progPlant = 0
        cachedPlantKey = 0
    }

    fun beginFrame(w: Float, h: Float, hasDepthBuffer: Boolean) {
        frameW = w.coerceAtLeast(1f)
        frameH = h.coerceAtLeast(1f)
        depthCursor = 0.96f
        hasDepthBuf = hasDepthBuffer
    }

    private fun nextDepthCenter(): Float {
        val c = depthCursor
        depthCursor = (depthCursor - depthSliceStep).coerceAtLeast(0.05f)
        return c
    }

    // =========================================================================
    // 1. STATIC GPU MESH BUILDERS (Uploaded ONCE at GL Init!)
    // =========================================================================

    private fun buildStaticBettaMesh() {
        // 9 rings (0 = rounded snout tip ahead of joint 0, 1..8 = joints 0..7) × 12 sectors = 108 verts!
        val rings = 9
        val sectors = 12
        val radii = floatArrayOf(0.014f, 0.056f, 0.124f, 0.158f, 0.148f, 0.114f, 0.076f, 0.046f, 0.025f)
        val widthMul = floatArrayOf(0.90f, 1.18f, 1.06f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f)
        val slopes = floatArrayOf(0.85f, 0.48f, 0.22f, 0.04f, -0.10f, -0.14f, -0.14f, -0.16f, -0.18f)

        val vFloats = FloatArray(rings * sectors * 6)
        var vo = 0
        for (r in 0 until rings) {
            val spineIdx = if (r == 0) -1f else (r - 1).toFloat()
            val radH = radii[r]
            val radW = radH * widthMul[r]
            val slp = slopes[r]
            for (k in 0 until sectors) {
                val ang = k * (2.0 * PI / sectors.toDouble())
                val ca = cos(ang).toFloat()
                val sa = sin(ang).toFloat()
                vFloats[vo++] = spineIdx
                vFloats[vo++] = ca
                vFloats[vo++] = sa
                vFloats[vo++] = slp
                vFloats[vo++] = radH
                vFloats[vo++] = radW
            }
        }

        // Strict CCW front-facing tube indices: (i0, i3, i2) & (i0, i2, i1)
        val idxCount = (rings - 1) * sectors * 6
        val indices = ShortArray(idxCount)
        var io = 0
        for (s in 0 until rings - 1) {
            val r0 = s * sectors
            val r1 = (s + 1) * sectors
            for (k in 0 until sectors) {
                val kn = if (k + 1 == sectors) 0 else k + 1
                val i0 = (r0 + k).toShort()
                val i1 = (r1 + k).toShort()
                val i2 = (r1 + kn).toShort()
                val i3 = (r0 + kn).toShort()
                indices[io++] = i0; indices[io++] = i3; indices[io++] = i2
                indices[io++] = i0; indices[io++] = i2; indices[io++] = i1
            }
        }
        bettaIdxCount = idxCount

        val bufs = IntArray(2)
        GLES20.glGenBuffers(2, bufs, 0)
        bettaVbo = bufs[0]
        bettaEbo = bufs[1]

        val vb = ByteBuffer.allocateDirect(vFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(vFloats).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, bettaVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vFloats.size * 4, vb, GLES20.GL_STATIC_DRAW)

        val ib = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(indices).position(0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, bettaEbo)
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, ib, GLES20.GL_STATIC_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun buildStaticMateMesh() {
        // 8 rings (u = 0..1 snout -> peduncle) × 10 sectors = 80 verts, 140 tris (smooth 3D torpedo!)
        val rings = 8
        val sectors = 10
        val uVals = floatArrayOf(0.00f, 0.12f, 0.28f, 0.44f, 0.62f, 0.78f, 0.90f, 1.00f)
        val ryProf = floatArrayOf(0.025f, 0.138f, 0.215f, 0.232f, 0.190f, 0.125f, 0.072f, 0.045f)
        val rxProf = floatArrayOf(0.025f, 0.095f, 0.130f, 0.128f, 0.100f, 0.068f, 0.042f, 0.026f)
        val slopes = floatArrayOf(0.82f, 0.45f, 0.18f, 0.00f, -0.14f, -0.20f, -0.22f, -0.24f)

        val vFloats = FloatArray(rings * sectors * 6)
        var vo = 0
        for (r in 0 until rings) {
            val u = uVals[r]
            val ry = ryProf[r]
            val rx = rxProf[r]
            val slp = slopes[r]
            for (k in 0 until sectors) {
                val ang = k * (2.0 * PI / sectors.toDouble())
                vFloats[vo++] = u
                vFloats[vo++] = cos(ang).toFloat()
                vFloats[vo++] = sin(ang).toFloat()
                vFloats[vo++] = slp
                vFloats[vo++] = ry
                vFloats[vo++] = rx
            }
        }

        val idxCount = (rings - 1) * sectors * 6
        val indices = ShortArray(idxCount)
        var io = 0
        for (s in 0 until rings - 1) {
            val r0 = s * sectors
            val r1 = (s + 1) * sectors
            for (k in 0 until sectors) {
                val kn = if (k + 1 == sectors) 0 else k + 1
                val i0 = (r0 + k).toShort()
                val i1 = (r1 + k).toShort()
                val i2 = (r1 + kn).toShort()
                val i3 = (r0 + kn).toShort()
                indices[io++] = i0; indices[io++] = i3; indices[io++] = i2
                indices[io++] = i0; indices[io++] = i2; indices[io++] = i1
            }
        }
        mateIdxCount = idxCount

        val bufs = IntArray(2)
        GLES20.glGenBuffers(2, bufs, 0)
        mateVbo = bufs[0]
        mateEbo = bufs[1]

        val vb = ByteBuffer.allocateDirect(vFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(vFloats).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, mateVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vFloats.size * 4, vb, GLES20.GL_STATIC_DRAW)

        val ib = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(indices).position(0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, mateEbo)
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, ib, GLES20.GL_STATIC_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    // =========================================================================
    // 2. GPU BETTA TORSO DRAW (2 Static VBO Draws: Inverted-Hull Ink + Lit 3D!)
    // =========================================================================

    private fun packColor4(dst: FloatArray, off: Int, argb: Int) {
        dst[off] = ((argb ushr 16) and 0xFF) * (1f / 255f)
        dst[off + 1] = ((argb ushr 8) and 0xFF) * (1f / 255f)
        dst[off + 2] = (argb and 0xFF) * (1f / 255f)
        dst[off + 3] = ((argb ushr 24) and 0xFF) * (1f / 255f)
    }

    fun drawBettaTorsoGpu(
        batcher: Gles2dBatcher,
        projX: FloatArray,
        projY: FloatArray,
        nz: FloatArray,
        projS: FloatArray,
        zScalePx: Float,
        unitLen: Float,
        chub: Float,
        widthRatio: Float,
        flare: Float,
        isPlakat: Boolean,
        outlinePx: Float,
        bodyCol: Int,
        bodyHiCol: Int,
        bodyDarkCol: Int,
        spotCol: Int,
        contourCol: Int
    ) {
        if (progBetta == 0 || bettaIdxCount <= 0) return

        val refZ = nz[2] * zScalePx
        for (i in 0..7) {
            val o = i * 3
            spinePos24[o] = projX[i]
            spinePos24[o + 1] = projY[i]
            spinePos24[o + 2] = nz[i] * zScalePx - refZ
            spineScale8[i] = projS[i]
        }

        val zCenter = nextDepthCenter()
        val zNormScale = depthHalfBand / (unitLen * 1.6f).coerceAtLeast(12f)

        // Pack 7 vec4 uniforms into 1 single glUniform4fv JNI call!
        bBlock28[0] = frameW; bBlock28[1] = frameH; bBlock28[2] = zCenter; bBlock28[3] = zNormScale
        bBlock28[4] = unitLen; bBlock28[5] = chub; bBlock28[6] = widthRatio; bBlock28[7] = flare
        packColor4(bBlock28, 8, bodyCol)
        packColor4(bBlock28, 12, bodyHiCol)
        packColor4(bBlock28, 16, bodyDarkCol)
        packColor4(bBlock28, 20, spotCol)
        packColor4(bBlock28, 24, contourCol)

        batcher.pauseForExternalGl()

        GLES20.glUseProgram(progBetta)
        GLES20.glUniform4fv(bBlockLoc, 7, bBlock28, 0)
        GLES20.glUniform3fv(bSpinePosLoc, 8, spinePos24, 0)
        GLES20.glUniform1fv(bSpineScaleLoc, 8, spineScale8, 0)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, bettaVbo)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, bettaEbo)
        GLES20.glVertexAttribPointer(0, 4, GLES20.GL_FLOAT, false, 24, 0)
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, 24, 16)

        if (hasDepthBuf) GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)

        val plakatF = if (isPlakat) 1f else 0f
        GLES20.glCullFace(GLES20.GL_FRONT)
        GLES20.glUniform4f(bFlagsLoc, plakatF, outlinePx, 0f, 0f)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, bettaIdxCount, GLES20.GL_UNSIGNED_SHORT, 0)

        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glUniform4f(bFlagsLoc, plakatF, 0f, 0f, 0f)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, bettaIdxCount, GLES20.GL_UNSIGNED_SHORT, 0)

        batcher.resumeAfterExternalGl()
    }

    // =========================================================================
    // 3. GPU 3D VOLUMETRIC SMALL FISH / TANK MATE / OCEAN TORPEDO DRAW
    // =========================================================================

    fun drawMateTorsoGpu(
        batcher: Gles2dBatcher,
        cx: Float,
        cy: Float,
        bodyLen: Float,
        heightMul: Float,
        widthMul: Float,
        fx: Float, fy: Float, fz: Float,
        ux: Float, uy: Float, uz: Float,
        rx: Float, ry: Float, rz: Float,
        turnCurve: Float,
        swimPhase: Float,
        wagAmp: Float,
        flatBelly: Float,
        speciesId: Int,
        alpha: Float,
        outlinePx: Float,
        primaryCol: Int,
        hiCol: Int,
        darkCol: Int,
        accentCol: Int,
        contourCol: Int
    ) {
        if (progMate == 0 || mateIdxCount <= 0) return

        val zCenter = nextDepthCenter()
        val zNormScale = depthHalfBand / (bodyLen * 0.9f).coerceAtLeast(8f)

        // Pack ALL 11 vec4 uniforms into 1 single glUniform4fv JNI call (saves 12 JNI calls per fish!)
        mBlock44[0] = frameW; mBlock44[1] = frameH; mBlock44[2] = zCenter; mBlock44[3] = zNormScale
        mBlock44[4] = cx; mBlock44[5] = cy; mBlock44[6] = bodyLen; mBlock44[7] = heightMul
        mBlock44[8] = fx; mBlock44[9] = fy; mBlock44[10] = fz; mBlock44[11] = widthMul
        mBlock44[12] = ux; mBlock44[13] = uy; mBlock44[14] = uz; mBlock44[15] = 0f
        mBlock44[16] = rx; mBlock44[17] = ry; mBlock44[18] = rz; mBlock44[19] = 0f
        mBlock44[20] = turnCurve; mBlock44[21] = swimPhase; mBlock44[22] = wagAmp; mBlock44[23] = flatBelly
        packColor4(mBlock44, 24, primaryCol)
        packColor4(mBlock44, 28, hiCol)
        packColor4(mBlock44, 32, darkCol)
        packColor4(mBlock44, 36, accentCol)
        packColor4(mBlock44, 40, contourCol)

        batcher.pauseForExternalGl()

        GLES20.glUseProgram(progMate)
        GLES20.glUniform4fv(mBlockLoc, 11, mBlock44, 0)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, mateVbo)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, mateEbo)
        GLES20.glVertexAttribPointer(0, 4, GLES20.GL_FLOAT, false, 24, 0)
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, 24, 16)

        if (hasDepthBuf) {
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            if (alpha <= 0.92f) GLES20.glDepthMask(false)
        }
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        if (alpha > 0.95f) GLES20.glDisable(GLES20.GL_BLEND)

        val spF = speciesId.toFloat()
        if (outlinePx > 0.05f) {
            GLES20.glCullFace(GLES20.GL_FRONT)
            GLES20.glUniform4f(mFlagsLoc, spF, alpha, outlinePx, 0f)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, mateIdxCount, GLES20.GL_UNSIGNED_SHORT, 0)
        }

        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glUniform4f(mFlagsLoc, spF, alpha, 0f, 0f)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, mateIdxCount, GLES20.GL_UNSIGNED_SHORT, 0)

        if (alpha <= 0.92f) GLES20.glDepthMask(true)
        batcher.resumeAfterExternalGl()
    }

    // =========================================================================
    // 4. GPU VERTEX-SHADER SWAYING AQUATIC PLANTS (Baked ONCE -> 1 Draw/Plane!)
    // =========================================================================

    fun ensureAquariumPlantsBaked(
        key: Int,
        tankX: Float, tankY: Float, tankW: Float, tankH: Float, sandY: Float,
        fernDark: Int, fernHi: Int,
        cryptBronze: Int, cryptOlive: Int,
        mossCol: Int, plantFront: Int,
        contourCol: Int
    ) {
        if (progPlant == 0 || cachedPlantKey == key) return
        cachedPlantKey = key

        // Plane 0 (z = 0.54 Midground): Java Fern lance fronds (2 clusters × 5 blades)
        beginPlantBake()
        appendLeafCluster(tankX + tankW * 0.72f, sandY - tankH * 0.14f, tankH * 0.24f, tankH * 0.022f, floatArrayOf(-52f, -26f, -4f, 20f, 44f), fernDark, fernHi, contourCol, 0f, 1.0f)
        appendLeafCluster(tankX + tankW * 0.54f, sandY - tankH * 0.18f, tankH * 0.17f, tankH * 0.018f, floatArrayOf(-52f, -26f, -4f, 20f, 44f), fernDark, fernHi, contourCol, 0f, 0.85f)
        uploadPlantPlane(0)

        // Plane 1 (z = 0.25 Foreground): Cryptocoryne rosettes + Dwarf Hairgrass tufts
        beginPlantBake()
        val scA = tankW * 0.0018f
        val scB = tankW * 0.0019f
        appendLeafCluster(tankX + tankW * 0.30f, sandY + tankH * 0.004f, 34f * scA, 6.2f * scA, floatArrayOf(-64f, -34f, -6f, 26f, 58f), cryptBronze, cryptOlive, contourCol, 0f, 0.55f)
        appendLeafCluster(tankX + tankW * 0.72f, sandY + tankH * 0.006f, 34f * scB, 6.2f * scB, floatArrayOf(-64f, -34f, -6f, 26f, 58f), cryptBronze, cryptOlive, contourCol, 0f, 0.55f)
        appendHairgrassTuft(tankX + tankW * 0.16f, sandY + tankH * 0.010f, tankH * 0.072f, mossCol, plantFront)
        appendHairgrassTuft(tankX + tankW * 0.56f, sandY + tankH * 0.004f, tankH * 0.062f, mossCol, plantFront)
        appendHairgrassTuft(tankX + tankW * 0.80f, sandY + tankH * 0.010f, tankH * 0.068f, mossCol, plantFront)
        uploadPlantPlane(1)

        // Plane 2 (z = 0.11 Front Framing): Reactive Vallisneria left & right groups (bendGroup = -1 left, +1 right!)
        beginPlantBake()
        appendVallisneriaGroup(tankX + tankW * 0.068f, sandY, tankW, tankH * 0.50f, 4, plantFront, contourCol, bendGroup = -1f)
        appendVallisneriaGroup(tankX + tankW * 0.932f, sandY, tankW, tankH * 0.47f, 4, plantFront, contourCol, bendGroup = 1f)
        uploadPlantPlane(2)
    }

    fun drawPlantPlaneGpu(
        batcher: Gles2dBatcher,
        planeIdx: Int,
        simTime: Float,
        parallaxX: Float,
        leftBendPx: Float,
        rightBendPx: Float
    ) {
        if (progPlant == 0 || planeIdx !in 0..2) return
        val count = plantIdxCount[planeIdx]
        if (count <= 0) return

        batcher.pauseForExternalGl()

        GLES20.glUseProgram(progPlant)
        GLES20.glUniform2f(pScreenLoc, frameW, frameH)
        GLES20.glUniform4f(pMotionLoc, simTime, parallaxX, leftBendPx, rightBendPx)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, plantVbo[planeIdx])
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, plantEbo[planeIdx])
        GLES20.glEnableVertexAttribArray(2)
        // Stride = 8 floats (32 bytes): aPosSway(vec3: x, y, swayAmp), aPhaseBend(vec2: phase, bendGroup), aColor(vec3: r, g, b)
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, 32, 12)
        GLES20.glVertexAttribPointer(2, 3, GLES20.GL_FLOAT, false, 32, 20)

        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, count, GLES20.GL_UNSIGNED_SHORT, 0)

        batcher.resumeAfterExternalGl()
    }

    private var pVertCount = 0
    private var pIdxCount = 0

    private fun beginPlantBake() {
        pVertCount = 0
        pIdxCount = 0
    }

    private fun pushPlantVert(x: Float, y: Float, swayAmp: Float, phase: Float, bendGroup: Float, rgb: Int): Int {
        val idx = pVertCount
        val o = idx * 8
        if (o + 8 > plantVertsScratch.size) return idx - 1
        plantVertsScratch[o] = x
        plantVertsScratch[o + 1] = y
        plantVertsScratch[o + 2] = swayAmp
        plantVertsScratch[o + 3] = phase
        plantVertsScratch[o + 4] = bendGroup
        plantVertsScratch[o + 5] = ((rgb ushr 16) and 0xFF) * (1f / 255f)
        plantVertsScratch[o + 6] = ((rgb ushr 8) and 0xFF) * (1f / 255f)
        plantVertsScratch[o + 7] = (rgb and 0xFF) * (1f / 255f)
        pVertCount = idx + 1
        return idx
    }

    private fun pushPlantTri(a: Int, b: Int, c: Int) {
        if (pIdxCount + 3 > plantIdxScratch.size) return
        plantIdxScratch[pIdxCount++] = a.toShort()
        plantIdxScratch[pIdxCount++] = b.toShort()
        plantIdxScratch[pIdxCount++] = c.toShort()
    }

    private fun appendLeafCluster(
        cx: Float, cy: Float,
        maxLen: Float, halfW: Float,
        anglesDeg: FloatArray,
        colA: Int, colB: Int, contourCol: Int,
        bendGroup: Float, swayMul: Float
    ) {
        val segs = 5
        for (i in anglesDeg.indices) {
            val rad = (anglesDeg[i] - 90f) * (PI.toFloat() / 180f)
            val dx = cos(rad); val dy = sin(rad)
            val nx = -dy; val ny = dx
            val len = maxLen * (0.72f + (i % 3) * 0.14f)
            val baseCol = if (i % 2 == 0) colA else colB
            val tipCol = TimeOfDayPalette.lerpColor(baseCol, colB, 0.45f)
            val phase = cx * 0.015f + i * 0.92f
            val baseIdx = pVertCount
            for (s in 0..segs) {
                val u = s.toFloat() / segs.toFloat()
                val w = halfW * sin(u * PI.toFloat()).coerceAtLeast(0.06f) * (1.15f - u * 0.25f)
                val px = cx + dx * (len * u)
                val py = cy + dy * (len * u)
                val sw = len * 0.048f * swayMul * u * u
                val cL = TimeOfDayPalette.lerpColor(contourCol, baseCol, 0.65f + u * 0.25f)
                val cR = TimeOfDayPalette.lerpColor(baseCol, tipCol, u)
                pushPlantVert(px - nx * w, py - ny * w, sw, phase, bendGroup, cL)
                pushPlantVert(px + nx * w, py + ny * w, sw, phase, bendGroup, cR)
            }
            for (s in 0 until segs) {
                val v0 = baseIdx + s * 2
                pushPlantTri(v0, v0 + 1, v0 + 2)
                pushPlantTri(v0 + 2, v0 + 1, v0 + 3)
            }
        }
    }

    private fun appendHairgrassTuft(cx: Float, cy: Float, heightPx: Float, darkCol: Int, hiCol: Int) {
        val blades = 9
        val segs = 3
        for (b in 0 until blades) {
            val f = (b - 4) / 4f
            val bx = cx + f * heightPx * 0.34f
            val h = heightPx * (0.64f + (1f - abs(f)) * 0.36f)
            val lean = f * heightPx * 0.30f
            val phase = cx * 0.02f + b * 0.6f
            val baseIdx = pVertCount
            for (s in 0..segs) {
                val u = s.toFloat() / segs.toFloat()
                val px = bx + lean * u * u
                val py = cy - h * u
                val hw = (1.15f - u * 0.72f).coerceAtLeast(0.35f)
                val sw = heightPx * 0.08f * u * u
                val col = TimeOfDayPalette.lerpColor(darkCol, hiCol, u * 0.65f)
                pushPlantVert(px - hw, py, sw, phase, 0f, col)
                pushPlantVert(px + hw, py, sw, phase, 0f, col)
            }
            for (s in 0 until segs) {
                val v0 = baseIdx + s * 2
                pushPlantTri(v0, v0 + 1, v0 + 2)
                pushPlantTri(v0 + 2, v0 + 1, v0 + 3)
            }
        }
    }

    private fun appendVallisneriaGroup(
        baseX: Float, sandY: Float, tankW: Float, maxH: Float,
        blades: Int, baseCol: Int, contourCol: Int, bendGroup: Float
    ) {
        val segs = 6
        val hiCol = TimeOfDayPalette.lerpColor(baseCol, 0xFF9BE6A8.toInt(), 0.28f)
        for (b in 0 until blades) {
            val f = (b - (blades - 1) * 0.5f) / blades.coerceAtLeast(1).toFloat()
            val bx = baseX + f * tankW * 0.068f
            val h = maxH * (0.74f + (b % 3) * 0.13f)
            val hwBase = (tankW * 0.0115f).coerceIn(2.6f, 6.4f)
            val lean = f * tankW * 0.032f
            val phase = bx * 0.012f + b * 1.15f
            val baseIdx = pVertCount
            for (s in 0..segs) {
                val u = s.toFloat() / segs.toFloat()
                val px = bx + lean * u
                val py = sandY + tankW * 0.01f - h * u
                val hw = hwBase * (1.0f - u * 0.68f)
                val sw = tankW * 0.018f * u * u
                val cL = TimeOfDayPalette.lerpColor(contourCol, baseCol, 0.72f)
                val cR = TimeOfDayPalette.lerpColor(baseCol, hiCol, u * 0.65f)
                pushPlantVert(px - hw, py, sw, phase, bendGroup, cL)
                pushPlantVert(px + hw, py, sw, phase, bendGroup, cR)
            }
            for (s in 0 until segs) {
                val v0 = baseIdx + s * 2
                pushPlantTri(v0, v0 + 1, v0 + 2)
                pushPlantTri(v0 + 2, v0 + 1, v0 + 3)
            }
        }
    }

    private fun uploadPlantPlane(planeIdx: Int) {
        plantIdxCount[planeIdx] = pIdxCount
        if (pVertCount <= 0 || pIdxCount <= 0) return

        val vLen = pVertCount * 8
        val vb = ByteBuffer.allocateDirect(vLen * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(plantVertsScratch, 0, vLen).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, plantVbo[planeIdx])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vLen * 4, vb, GLES20.GL_STATIC_DRAW)

        val ib = ByteBuffer.allocateDirect(pIdxCount * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(plantIdxScratch, 0, pIdxCount).position(0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, plantEbo[planeIdx])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, pIdxCount * 2, ib, GLES20.GL_STATIC_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun linkProgram(vsSrc: String, fsSrc: String, attribs: Array<String>): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        for (i in attribs.indices) {
            GLES20.glBindAttribLocation(prog, i, attribs[i])
        }
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "3D program link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            Log.e(TAG, "3D shader compile failed: ${GLES20.glGetShaderInfoLog(s)}")
            GLES20.glDeleteShader(s)
            return 0
        }
        return s
    }

    companion object {
        private const val TAG = "Gles3dRenderer"

        // ZERO-BRANCH, ZERO-DISCARD Fragment Shader shared by ALL 3D GPU fish!
        private const val FS_LIT = """
            precision mediump float;
            varying vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """

        // GPU 8-Joint Spine-Skinned Volumetric Betta Vertex Shader (Packed uB[7] -> 1 JNI upload!)
        private const val VS_BETTA = """
            attribute vec4 aSpine;
            attribute vec2 aRadii;
            uniform vec4 uB[7]; // [0]=screen/depth, [1]=params, [2]=body, [3]=hi, [4]=dark, [5]=spot, [6]=contour
            uniform vec3 uSpinePos[8];
            uniform float uSpineScale[8];
            uniform vec4 uFlags;
            varying vec4 vColor;

            vec3 getSpine(int idx) {
                if (idx <= 0) return uSpinePos[0];
                if (idx == 1) return uSpinePos[1];
                if (idx == 2) return uSpinePos[2];
                if (idx == 3) return uSpinePos[3];
                if (idx == 4) return uSpinePos[4];
                if (idx == 5) return uSpinePos[5];
                if (idx == 6) return uSpinePos[6];
                return uSpinePos[7];
            }
            float getScale(int idx) {
                if (idx <= 0) return uSpineScale[0];
                if (idx == 1) return uSpineScale[1];
                if (idx == 2) return uSpineScale[2];
                if (idx == 3) return uSpineScale[3];
                if (idx == 4) return uSpineScale[4];
                if (idx == 5) return uSpineScale[5];
                if (idx == 6) return uSpineScale[6];
                return uSpineScale[7];
            }

            void main() {
                float rawIdx = aSpine.x;
                float ca = aSpine.y;
                float sa = aSpine.z;
                float fSlope = aSpine.w;
                float unitLen = uB[1].x;
                float chub = uB[1].y;
                float widthRatio = uB[1].z;
                float flare = uB[1].w;

                int j = (rawIdx < 0.0) ? 0 : int(rawIdx + 0.5);
                int jp = (j > 0) ? (j - 1) : 0;
                int jn = (j < 7) ? (j + 1) : 7;
                vec3 pCur = getSpine(j);
                vec3 d3 = getSpine(jp) - getSpine(jn);
                vec3 F = d3 / max(length(d3), 0.001);

                vec3 uRaw = vec3(F.y * F.x, -(1.0 - F.y * F.y), F.y * F.z);
                vec3 U = uRaw / max(length(uRaw), 0.001);
                vec3 R = normalize(cross(F, U));

                float sc = getScale(j);
                vec3 center = (rawIdx < 0.0) ? (pCur + F * (unitLen * 0.095 * sc)) : pCur;
                float hR = unitLen * aRadii.x * chub * sc;
                float gillFlare = (j == 1 && flare > 0.22) ? (1.0 + flare * 0.28) : 1.0;
                float wR = unitLen * aRadii.y * chub * widthRatio * gillFlare * sc;
                float flareDrop = (j == 1 && sa < -0.35 && flare > 0.22) ? (1.0 + flare * 0.34) : 1.0;

                vec3 N = normalize(R * (ca * 1.45) + U * sa + F * fSlope);
                vec3 pos3 = center + R * (ca * wR) + U * (sa * hR * flareDrop);

                float outlinePx = uFlags.y;
                if (outlinePx > 0.01) {
                    pos3.xy += N.xy * outlinePx;
                    pos3.z += 0.35;
                }

                vec2 ndcXY = (pos3.xy / uB[0].xy) * 2.0 - 1.0;
                float ndcZ = clamp(uB[0].z + pos3.z * uB[0].w, 0.001, 0.999);
                gl_Position = vec4(ndcXY.x, -ndcXY.y, ndcZ, 1.0);

                if (outlinePx > 0.01) {
                    vColor = vec4(uB[6].rgb, 1.0);
                    return;
                }

                vec3 L = vec3(0.10, -0.90, -0.42);
                float ndl = dot(N, L);
                float rim = clamp(1.0 - abs(N.z), 0.0, 1.0);
                float dorsalSpec = max(sa, 0.0) * max(ndl, 0.0) * 0.45;
                float tone = clamp(ndl * 0.78 + dorsalSpec + rim * rim * 0.22 - 0.08, -0.92, 1.0);

                bool isKoi = (uFlags.x > 0.5) && (
                    ((j == 2 || j == 3) && ca > -0.2 && sa > -0.1) ||
                    ((j == 4 || j == 5) && sa < -0.25)
                );
                bool isBeard = (flare > 0.25) && (j == 1) && (sa < -0.45);
                vec3 baseC = (isKoi || isBeard) ? uB[5].rgb : uB[2].rgb;
                vec3 hiC = (isKoi || isBeard) ? mix(uB[5].rgb, uB[3].rgb, 0.38) : uB[3].rgb;
                vec3 darkC = (isKoi || isBeard) ? uB[6].rgb : uB[4].rgb;
                vec3 shaded = (tone >= 0.0) ? mix(baseC, hiC, tone) : mix(baseC, darkC, -tone);
                vColor = vec4(shaded, 1.0);
            }
        """

        // GPU Analytic-Spine 3D Volumetric Tank Mates & Ocean Torpedo Vertex Shader (Packed uM[11] -> 1 JNI upload!)
        private const val VS_MATE = """
            attribute vec4 aParam;
            attribute vec2 aShape;
            uniform vec4 uM[11]; // [0]=screen/depth, [1]=origin/len/hMul, [2]=fwd/wMul, [3]=up, [4]=right, [5]=anim, [6..10]=colors
            uniform vec4 uFlags;
            varying vec4 vColor;

            void main() {
                float u = aParam.x;
                float ca = aParam.y;
                float sa = aParam.z;
                float fSlope = aParam.w;
                float bodyLen = uM[1].z;

                vec3 uFwd = uM[2].xyz;
                vec3 uUp = uM[3].xyz;
                vec3 uRight = uM[4].xyz;
                vec4 uAnim = uM[5];

                float along = (0.48 - u) * bodyLen;
                float du = u - 0.30;
                float bend = (uAnim.x * 0.25 * du * du + sin(uAnim.y - u * 3.1) * uAnim.z * u * u) * bodyLen;
                vec3 spine = vec3(uM[1].xy, 0.0) + uFwd * along + uRight * bend;

                float saShape = (sa < 0.0) ? (sa * uAnim.w) : sa;
                float hR = aShape.x * bodyLen * uM[1].w;
                float wR = aShape.y * bodyLen * uM[2].w;

                vec3 N = normalize(uRight * (ca * 1.38) + uUp * sa + uFwd * fSlope);
                vec3 pos3 = spine + uRight * (ca * wR) + uUp * (saShape * hR);

                float outlinePx = uFlags.z;
                if (outlinePx > 0.01) {
                    pos3.xy += N.xy * outlinePx;
                    pos3.z += 0.35;
                }

                vec2 ndcXY = (pos3.xy / uM[0].xy) * 2.0 - 1.0;
                float ndcZ = clamp(uM[0].z + pos3.z * uM[0].w, 0.001, 0.999);
                gl_Position = vec4(ndcXY.x, -ndcXY.y, ndcZ, 1.0);

                float baseAlpha = uFlags.y;
                if (outlinePx > 0.01) {
                    float oa = uM[10].a;
                    vColor = vec4(uM[10].rgb * oa, oa);
                    return;
                }

                vec3 L = vec3(0.10, -0.90, -0.42);
                float ndl = dot(N, L);
                float rim = clamp(1.0 - abs(N.z), 0.0, 1.0);
                float tone = clamp(ndl * 0.78 + rim * rim * 0.24 - 0.06, -0.88, 1.0);

                int sp = int(uFlags.x + 0.5);
                vec3 cBase = uM[6].rgb;
                vec3 cHi = uM[7].rgb;
                vec3 cDark = uM[8].rgb;
                vec3 cAcc = uM[9].rgb;
                vec3 cCont = uM[10].rgb;
                float outA = baseAlpha;

                if (sp == 0) {
                    if (u >= 0.52 && abs(sa) < 0.85) {
                        cBase = cAcc;
                        cHi = vec3(0.30, 0.33, 0.42);
                        cDark = cCont;
                        tone *= 0.60;
                    }
                } else if (sp == 1) {
                    if (u >= 0.12 && sa > -0.15 && sa < 0.72) {
                        cBase = cAcc;
                        cHi = vec3(0.90, 1.0, 1.0);
                        cDark = uM[6].rgb;
                        tone = clamp(tone + 0.35, -0.2, 0.9);
                    } else if (sa <= -0.15) {
                        cBase = uM[8].rgb;
                        cHi = vec3(1.0, 0.48, 0.51);
                        cDark = cCont;
                        tone *= 0.75;
                    }
                } else if (sp == 2) {
                    if (u >= 0.12 && u <= 0.48 && sa < -0.25) {
                        cBase = cAcc;
                        cHi = vec3(1.0, 0.70, 0.58);
                    }
                } else if (sp == 3) {
                    if (u <= 0.24) {
                        cBase = cAcc;
                        cHi = vec3(1.0, 0.55, 0.52);
                        outA = 1.0;
                    }
                } else if (sp == 4) {
                    if (sa > 0.78 && u >= 0.15 && u <= 0.82) {
                        cHi = cAcc;
                        tone = clamp(tone + 0.45, 0.0, 0.9);
                    }
                } else if (sp == 5) {
                    outA = clamp(baseAlpha + rim * rim * 0.36, 0.12, 0.68);
                    tone = clamp(tone * 0.8 + rim * 0.35, -0.6, 1.0);
                } else if (sp == 6) {
                    if ((u >= 0.10 && u <= 0.28 && sa > -0.65) || u >= 0.76) {
                        cBase = cAcc;
                        cHi = vec3(0.30, 0.27, 0.24);
                        cDark = cCont;
                        tone *= 0.55;
                    }
                } else if (sp == 7) {
                    if (sa < -0.20) {
                        cBase = mix(uM[6].rgb, cAcc, clamp((-sa - 0.20) * 1.4, 0.0, 1.0));
                    }
                } else if (sp == 8) {
                    // Clownfish: 3 bold vertical light bars with subtle dark seams
                    if ((u >= 0.18 && u <= 0.30) || (u >= 0.46 && u <= 0.58) || (u >= 0.72 && u <= 0.82)) {
                        cBase = cAcc;
                        cHi = vec3(1.0, 1.0, 1.0);
                    }
                } else if (sp == 9) {
                    // Moorish Idol: Bold obsidian-black head/rear bands + bright golden mid-band
                    if ((u >= 0.10 && u <= 0.34) || (u >= 0.58 && u <= 0.76)) {
                        cBase = cDark;
                        cHi = cCont;
                        tone *= 0.45;
                    } else if (u > 0.34 && u < 0.58) {
                        cBase = cAcc;
                        cHi = vec3(1.0, 0.94, 0.58);
                    }
                } else if (sp == 10) {
                    // Regal Blue Tang: Deep dark upper saddle + bright golden tail stem
                    if (u >= 0.72) {
                        cBase = cAcc;
                        cHi = vec3(1.0, 0.92, 0.45);
                    } else if (u >= 0.26 && u <= 0.66 && sa > -0.15) {
                        cBase = cDark;
                        cHi = uM[6].rgb;
                        tone *= 0.65;
                    }
                } else if (sp == 11) {
                    // Emperor Angel: Clean horizontal accent stripes along flanks
                    if (u >= 0.16 && u <= 0.78 && sin(sa * 12.0) > 0.25) {
                        cBase = mix(uM[6].rgb, cAcc, 0.68);
                    }
                } else if (sp == 12) {
                    // Koi / Mandarin / Puffer: Organic sculpted dorsal saddle patches / spots
                    if (((u >= 0.16 && u <= 0.38 && sa > 0.05) || (u >= 0.52 && u <= 0.70 && sa > 0.15)) || (sin(u * 20.0 + sa * 6.0) > 0.72)) {
                        cBase = cAcc;
                        cHi = mix(cAcc, vec3(1.0, 1.0, 1.0), 0.25);
                    }
                } else if (sp == 13) {
                    // True-Black AMOLED interior occlusion with crisp glowing contour hull
                    cBase = vec3(0.0);
                    cHi = vec3(0.0);
                    cDark = vec3(0.0);
                }

                vec3 shaded = (tone >= 0.0) ? mix(cBase, cHi, tone) : mix(cBase, cDark, -tone);
                vColor = vec4(shaded * outA, outA);
            }
        """

        // GPU Procedural Swaying Plant Vertex & Fragment Shaders (ZERO CPU Bezier/Ear-Clipping!)
        private const val VS_PLANT = """
            attribute vec3 aPosSway;   // (baseX, baseY, swayAmp)
            attribute vec2 aPhaseBend; // (phase, bendGroup: -1=left, 0=none, +1=right)
            attribute vec3 aColor;
            uniform vec2 uScreenSize;
            uniform vec4 uMotion;      // (simTime, parallaxX, leftBendPx, rightBendPx)
            varying vec3 vColor;
            void main() {
                float sway = sin(uMotion.x * 1.25 + aPhaseBend.x) * aPosSway.z;
                float groupBend = (aPhaseBend.y < -0.5) ? uMotion.z : ((aPhaseBend.y > 0.5) ? uMotion.w : 0.0);
                float bendFactor = clamp(aPosSway.z * 0.08, 0.0, 1.0);
                vec2 pos = vec2(aPosSway.x + uMotion.y + sway + groupBend * bendFactor, aPosSway.y);
                vec2 ndc = (pos / uScreenSize) * 2.0 - 1.0;
                gl_Position = vec4(ndc.x, -ndc.y, 0.0, 1.0);
                vColor = aColor;
            }
        """
        private const val FS_PLANT = """
            precision mediump float;
            varying vec3 vColor;
            void main() {
                gl_FragColor = vec4(vColor, 1.0);
            }
        """
    }
}
