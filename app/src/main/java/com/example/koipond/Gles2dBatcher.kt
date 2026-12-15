package com.example.koipond

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.EGL14
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure OpenGL ES 2.0 Indexed Streaming VBO/EBO Vector, Analytic-AA & Textured-Quad Batch Renderer (`minamo` v4.2+).
 *
 * Architecture:
 * - **24-byte packed vertex** (`6 ints`: `x, y, u, v, mode, packedPremulRgba` -> `GL_UNSIGNED_BYTE` normalized `aColor`):
 *   -33% vertex size vs 9-float layout & ZERO float RGB divisions per shape!
 * - **Dynamic Index Buffer (EBO) + 2-slot ping-pong streaming VBO/EBO (`GL_STREAM_DRAW`)**:
 *   - Quads (SDF circles/ovals/rings, glyphs, rects): 4 verts + 6 indices (vs 6 verts)
 *   - Ribbon strips (fish bodies, kelp, aurora, ridges): `2N` verts (vs `6(N-1)` — 3x fewer!)
 *   - Connected mitered stroke ribbons: `2N` verts (vs `6(N-1)` — 3x fewer + seamless joints!)
 *   - Convex fans & ear-clipped polygons: `N` verts (vs `3(N-2)` — 3x fewer!)
 *   - Zero client-side vertex array shadow copies inside the Mali GPU driver!
 */
internal class Gles2dBatcher {

    // 2 Dedicated Mali-Optimal Shaders:
    // - PROG_TEX: ZERO-branch, ZERO-discard textured shader (full Early-Z/FPK on 3.55M px backdrop & sprites!)
    // - PROG_VEC: Unified solid + Gouraud + analytic-SDF vector shader (ZERO flushes between quads, lines & circles!)
    private var progVec = 0
    private var progTex = 0
    private var uScreenVecLoc = -1
    private var uScreenTexLoc = -1
    private var uTexLoc = -1
    private var activeProg = -1 // 0=vec, 1=tex
    private var currentBoundProg = -1

    // Fixed vertex attribute locations shared identically across both shaders
    private val attrPos = 0
    private val attrUv = 1
    private val attrMode = 2
    private val attrColor = 3

    // 16 compact rotating VBO/EBO slots (16 × 120KB = 1.9MB total VRAM!)
    // Each flush targets a fresh unreferenced VBO with glBufferData orphaning -> ZERO Mali CoW ghosting stalls!
    private val slotCount = 16
    private val vboIds = IntArray(slotCount)
    private val eboIds = IntArray(slotCount)
    private var slotCursor = 0

    private var screenW = 1080f
    private var screenH = 2400f
    private var screenWInt = 1080
    private var screenHInt = 2400

    // Packed 24-byte vertex (6 ints: x, y, u, v, mode, premulRgba) + 16-bit indices (zero per-frame GC!)
    private val maxVerts = 4_096
    private val maxIndices = 12_288
    private val strideInts = 6
    private val strideBytes = strideInts * 4
    private val vertArray = IntArray(maxVerts * strideInts)
    private val vertBuf: IntBuffer = ByteBuffer
        .allocateDirect(maxVerts * strideBytes)
        .order(ByteOrder.nativeOrder())
        .asIntBuffer()
    private val idxArray = ShortArray(maxIndices)
    private val idxBuf: ShortBuffer = ByteBuffer
        .allocateDirect(maxIndices * 2)
        .order(ByteOrder.nativeOrder())
        .asShortBuffer()
    private var vertCount = 0
    private var idxCount = 0
    private var boundTexId = 0

    // 2D Affine Transform Stack (16 levels deep, zero allocations!)
    private val maxStack = 16
    private val mat00 = FloatArray(maxStack)
    private val mat01 = FloatArray(maxStack)
    private val mat02 = FloatArray(maxStack)
    private val mat10 = FloatArray(maxStack)
    private val mat11 = FloatArray(maxStack)
    private val mat12 = FloatArray(maxStack)
    private var stackTop = 0

    // Active transform cache
    private var m00 = 1f
    private var m01 = 0f
    private var m02 = 0f
    private var m10 = 0f
    private var m11 = 1f
    private var m12 = 0f
    private var scaleApproxCache = 1f
    private var scaleDirty = false

    // Pre-allocated Path Flattening & Concave Ear-Clipping Scratch Buffers (zero GC!)
    private val maxPathPts = 256
    private val pathX = FloatArray(maxPathPts)
    private val pathY = FloatArray(maxPathPts)
    private val subStart = IntArray(32)
    private val subLen = IntArray(32)
    private val subClosed = BooleanArray(32)
    private var pathCount = 0
    private var subCount = 0
    private var curSubStart = 0
    private var curX = 0f
    private var curY = 0f
    private var earIdx = IntArray(maxPathPts)

    // Tiny pre-baked JetBrains Mono Glyph Atlas (includes '◉' eye glyph + all ASCII marine glyphs!)
    private var glyphAtlasTex = 0
    private var glyphAtlasTypeface: Typeface? = null
    private val glyphChars = " .·,:;-~=+*°oO/\\|()[]{}<>#%&@`'^\"_?!0123456789◉"
    private val glyphEyeIdx = glyphChars.indexOf('◉')
    private val glyphAsciiLut = IntArray(256) { -1 }.apply {
        for (i in glyphChars.indices) {
            val code = glyphChars[i].code
            if (code in 0 until 256) this[code] = i
        }
    }
    private val glyphCols = 16
    private val glyphRows = 4
    private val glyphCellW = 32
    private val glyphCellH = 48
    private val invGlyphCols = 1f / glyphCols.toFloat()
    private val invGlyphRows = 1f / glyphRows.toFloat()

    private fun f2i(v: Float): Int = java.lang.Float.floatToRawIntBits(v)

    private fun packPremulRgba(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        if (a == 255) {
            // Little-endian RGBA byte order in memory: R=bits 0..7, G=8..15, B=16..23, A=24..31
            return (0xFF shl 24) or (b shl 16) or (g shl 8) or r
        }
        val pr = (r * a + 128) ushr 8
        val pg = (g * a + 128) ushr 8
        val pb = (b * a + 128) ushr 8
        return (a shl 24) or (pb shl 16) or (pg shl 8) or pr
    }

    private fun linkBatchProgram(vsSrc: String, fsSrc: String): Int {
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
        GLES20.glBindAttribLocation(prog, attrPos, "aPos")
        GLES20.glBindAttribLocation(prog, attrUv, "aUv")
        GLES20.glBindAttribLocation(prog, attrMode, "aMode")
        GLES20.glBindAttribLocation(prog, attrColor, "aColor")
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    fun ensureGlInitialized(): Boolean {
        if (progVec != 0) return true
        val pv = linkBatchProgram(VS_VEC, FS_VEC)
        val pt = linkBatchProgram(VS_TEX, FS_TEX)
        if (pv == 0 || pt == 0) {
            if (pv != 0) GLES20.glDeleteProgram(pv)
            if (pt != 0) GLES20.glDeleteProgram(pt)
            return false
        }
        progVec = pv
        progTex = pt
        uScreenVecLoc = GLES20.glGetUniformLocation(pv, "uScreenSize")
        uScreenTexLoc = GLES20.glGetUniformLocation(pt, "uScreenSize")
        uTexLoc = GLES20.glGetUniformLocation(pt, "uTex")

        GLES20.glGenBuffers(slotCount, vboIds, 0)
        GLES20.glGenBuffers(slotCount, eboIds, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        slotCursor = 0
        return true
    }

    fun releaseGlResources() {
        val hasCtx = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        if (hasCtx) {
            if (glyphAtlasTex != 0) {
                val arr = intArrayOf(glyphAtlasTex)
                GLES20.glDeleteTextures(1, arr, 0)
            }
            if (vboIds[0] != 0) GLES20.glDeleteBuffers(slotCount, vboIds, 0)
            if (eboIds[0] != 0) GLES20.glDeleteBuffers(slotCount, eboIds, 0)
            if (progVec != 0) GLES20.glDeleteProgram(progVec)
            if (progTex != 0) GLES20.glDeleteProgram(progTex)
        }
        for (i in 0 until slotCount) { vboIds[i] = 0; eboIds[i] = 0 }
        glyphAtlasTex = 0
        glyphAtlasTypeface = null
        progVec = 0; progTex = 0
        activeProg = -1; currentBoundProg = -1
        vertCount = 0; idxCount = 0
        slotCursor = 0
        boundTexId = 0
    }

    fun beginFrame(w: Int, h: Int, clearColorArgb: Int = 0xFF000000.toInt(), clearDepth: Boolean = true) {
        screenWInt = w.coerceAtLeast(1)
        screenHInt = h.coerceAtLeast(1)
        screenW = screenWInt.toFloat()
        screenH = screenHInt.toFloat()

        resetTransform()
        vertCount = 0
        idxCount = 0
        boundTexId = 0
        activeProg = -1
        currentBoundProg = -1

        GLES20.glViewport(0, 0, screenWInt, screenHInt)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val r = ((clearColorArgb shr 16) and 0xFF) / 255f
        val g = ((clearColorArgb shr 8) and 0xFF) / 255f
        val b = (clearColorArgb and 0xFF) / 255f
        GLES20.glClearColor(r, g, b, 1f)
        if (clearDepth) {
            GLES20.glClearDepthf(1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        } else {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        }

        // Upload screen size uniform once per frame to each shader
        GLES20.glUseProgram(progTex)
        GLES20.glUniform2f(uScreenTexLoc, screenW, screenH)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(uTexLoc, 0)

        GLES20.glUseProgram(progVec)
        GLES20.glUniform2f(uScreenVecLoc, screenW, screenH)
        currentBoundProg = PROG_VEC

        GLES20.glEnableVertexAttribArray(attrPos)
        GLES20.glEnableVertexAttribArray(attrUv)
        GLES20.glEnableVertexAttribArray(attrMode)
        GLES20.glEnableVertexAttribArray(attrColor)
    }

    /** Flush pending 2D primitives cleanly before an external 3D GPU shader draws at this Z-plane. */
    fun pauseForExternalGl() {
        flush()
        currentBoundProg = -1
        // Attribs 0 & 1 stay enabled continuously (shared with Gles3dRenderer -> saves 4 JNI calls/switch!)
        GLES20.glDisableVertexAttribArray(attrMode)
        GLES20.glDisableVertexAttribArray(attrColor)
    }

    /** Restore 2D batcher state after an external 3D GPU shader finishes. */
    fun resumeAfterExternalGl() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glEnableVertexAttribArray(attrMode)
        GLES20.glEnableVertexAttribArray(attrColor)
        currentBoundProg = -1
    }

    fun endFrame() {
        flush()
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES20.glDisableVertexAttribArray(attrPos)
        GLES20.glDisableVertexAttribArray(attrUv)
        GLES20.glDisableVertexAttribArray(attrMode)
        GLES20.glDisableVertexAttribArray(attrColor)
    }

    private fun selectProg(progId: Int) {
        if (activeProg != progId) {
            if (idxCount > 0) flush()
            activeProg = progId
        }
    }

    // =========================================================================
    // CLIP & TRANSFORM STACK (Zero-Allocation)
    // =========================================================================

    fun setClipRect(left: Float, top: Float, right: Float, bottom: Float) {
        flush()
        val x0 = left.roundToInt().coerceIn(0, screenWInt)
        val x1 = right.roundToInt().coerceIn(x0, screenWInt)
        val y0 = top.roundToInt().coerceIn(0, screenHInt)
        val y1 = bottom.roundToInt().coerceIn(y0, screenHInt)
        val glY = (screenHInt - y1).coerceAtLeast(0)
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        GLES20.glScissor(x0, glY, (x1 - x0).coerceAtLeast(0), (y1 - y0).coerceAtLeast(0))
    }

    fun clearClipRect() {
        flush()
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
    }

    fun resetTransform() {
        stackTop = 0
        m00 = 1f; m01 = 0f; m02 = 0f
        m10 = 0f; m11 = 1f; m12 = 0f
        scaleApproxCache = 1f
        scaleDirty = false
    }

    fun save() {
        if (stackTop >= maxStack) return
        mat00[stackTop] = m00; mat01[stackTop] = m01; mat02[stackTop] = m02
        mat10[stackTop] = m10; mat11[stackTop] = m11; mat12[stackTop] = m12
        stackTop++
    }

    fun restore() {
        if (stackTop <= 0) return
        stackTop--
        m00 = mat00[stackTop]; m01 = mat01[stackTop]; m02 = mat02[stackTop]
        m10 = mat10[stackTop]; m11 = mat11[stackTop]; m12 = mat12[stackTop]
        scaleDirty = true
    }

    fun translate(tx: Float, ty: Float) {
        m02 += m00 * tx + m01 * ty
        m12 += m10 * tx + m11 * ty
    }

    fun scale(sx: Float, sy: Float) {
        m00 *= sx; m10 *= sx
        m01 *= sy; m11 *= sy
        scaleDirty = true
    }

    fun rotate(deg: Float) {
        val rad = deg * (PI.toFloat() / 180f)
        val c = cos(rad)
        val s = sin(rad)
        val n00 = m00 * c + m01 * s
        val n01 = -m00 * s + m01 * c
        val n10 = m10 * c + m11 * s
        val n11 = -m10 * s + m11 * c
        m00 = n00; m01 = n01
        m10 = n10; m11 = n11
    }

    private fun tx(x: Float, y: Float): Float = m00 * x + m01 * y + m02
    private fun ty(x: Float, y: Float): Float = m10 * x + m11 * y + m12

    private fun currentScaleApprox(): Float {
        if (scaleDirty) {
            val sx = sqrt(m00 * m00 + m10 * m10)
            val sy = sqrt(m01 * m01 + m11 * m11)
            scaleApproxCache = (sx + sy) * 0.5f
            scaleDirty = false
        }
        return scaleApproxCache
    }

    // =========================================================================
    // TEXTURED QUADS & GLYPH ATLAS
    // =========================================================================

    fun uploadTexture(existingTex: Int, bmp: Bitmap, recycleAfter: Boolean): Int {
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
        if (recycleAfter && !bmp.isRecycled) bmp.recycle()
        return texId
    }

    fun deleteTexture(texId: Int) {
        if (texId != 0 && EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT) {
            if (boundTexId == texId) {
                flush()
                boundTexId = 0
            }
            val arr = intArrayOf(texId)
            GLES20.glDeleteTextures(1, arr, 0)
        }
    }

    fun drawTexturedQuad(
        texId: Int,
        x0: Float, y0: Float, x1: Float, y1: Float,
        u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f,
        tintArgb: Int = 0xFFFFFFFF.toInt(),
        opaqueFastPath: Boolean = false
    ) {
        if (texId == 0) return
        if (opaqueFastPath && idxCount == 0 && tintArgb == 0xFFFFFFFF.toInt()) {
            // Zero-blend, zero-discard, zero-branch opaque tile overwrite (3.55M Mali Early-Z fast path!)
            activeProg = PROG_TEX
            boundTexId = texId
            val ax = tx(x0, y0); val ay = ty(x0, y0)
            val bx = tx(x0, y1); val by = ty(x0, y1)
            val cx = tx(x1, y0); val cy = ty(x1, y0)
            val dx = tx(x1, y1); val dy = ty(x1, y1)
            emitQuad(ax, ay, u0, v0, bx, by, u0, v1, cx, cy, u1, v0, dx, dy, u1, v1, MODE_TEX_BITS, 0xFFFFFFFF.toInt())
            GLES20.glDisable(GLES20.GL_BLEND)
            flush()
            GLES20.glEnable(GLES20.GL_BLEND)
            return
        }
        selectProg(PROG_TEX)
        if (boundTexId != texId && idxCount > 0) flush()
        boundTexId = texId
        ensureCapacity(4, 6)

        val col = packPremulRgba(tintArgb)
        val ax = tx(x0, y0); val ay = ty(x0, y0)
        val bx = tx(x0, y1); val by = ty(x0, y1)
        val cx = tx(x1, y0); val cy = ty(x1, y0)
        val dx = tx(x1, y1); val dy = ty(x1, y1)

        emitQuad(ax, ay, u0, v0, bx, by, u0, v1, cx, cy, u1, v0, dx, dy, u1, v1, MODE_TEX_BITS, col)
    }

    fun ensureGlyphAtlas(typeface: Typeface) {
        if (glyphAtlasTex != 0 && glyphAtlasTypeface === typeface) return
        val atlasW = glyphCols * glyphCellW // 512
        val atlasH = glyphRows * glyphCellH // 192
        val bmp = Bitmap.createBitmap(atlasW, atlasH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = glyphCellH * 0.72f
            color = 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            fontFeatureSettings = "liga 0, calt 0"
        }
        val fm = p.fontMetrics
        val baselineOff = (glyphCellH - (fm.descent - fm.ascent)) * 0.5f - fm.ascent
        val buf = CharArray(1)
        for (i in glyphChars.indices) {
            val col = i % glyphCols
            val row = i / glyphCols
            buf[0] = glyphChars[i]
            c.drawText(buf, 0, 1, col * glyphCellW + glyphCellW * 0.5f, row * glyphCellH + baselineOff, p)
        }
        glyphAtlasTex = uploadTexture(glyphAtlasTex, bmp, recycleAfter = true)
        glyphAtlasTypeface = typeface
    }

    fun drawAsciiGlyph(ch: Char, x: Float, baselineY: Float, textSizePx: Float, colorArgb: Int, typeface: Typeface) {
        if (ch == ' ') return
        ensureGlyphAtlas(typeface)
        val code = ch.code
        val idx = when {
            code in 0 until 256 -> glyphAsciiLut[code]
            ch == '◉' -> glyphEyeIdx
            else -> glyphChars.indexOf(ch)
        }
        if (idx < 0) return
        val col = idx and 15
        val row = idx ushr 4
        val u0 = col * invGlyphCols
        val v0 = row * invGlyphRows
        val u1 = (col + 1) * invGlyphCols
        val v1 = (row + 1) * invGlyphRows
        val cellH = textSizePx * (1f / 0.72f)
        val cellW = cellH * (glyphCellW.toFloat() / glyphCellH.toFloat())
        val top = baselineY - cellH * 0.78f
        val left = x - cellW * 0.16f
        drawTexturedQuad(glyphAtlasTex, left, top, left + cellW, top + cellH, u0, v0, u1, v1, colorArgb)
    }

    // =========================================================================
    // ANALYTIC ANTI-ALIASED PRIMITIVES (Indexed 4-vert Quads & 2N Ribbons!)
    // =========================================================================

    fun fillCircle(cx: Float, cy: Float, r: Float, colorArgb: Int) {
        fillOval(cx - r, cy - r, cx + r, cy + r, colorArgb)
    }

    fun fillOval(left: Float, top: Float, right: Float, bottom: Float, colorArgb: Int) {
        if ((colorArgb ushr 24) == 0) return
        selectProg(PROG_VEC)
        ensureCapacity(4, 6)

        val col = packPremulRgba(colorArgb)
        val pad = 0.75f / currentScaleApprox().coerceAtLeast(0.25f)
        val x0 = left - pad; val y0 = top - pad
        val x1 = right + pad; val y1 = bottom + pad

        val ax = tx(x0, y0); val ay = ty(x0, y0)
        val bx = tx(x0, y1); val by = ty(x0, y1)
        val cx = tx(x1, y0); val cy = ty(x1, y0)
        val dx = tx(x1, y1); val dy = ty(x1, y1)

        emitQuad(ax, ay, -1f, -1f, bx, by, -1f, 1f, cx, cy, 1f, -1f, dx, dy, 1f, 1f, MODE_OVAL_BITS, col)
    }

    /**
     * Indexed 2N-vertex GPU ribbon strip (3x fewer vertices than unindexed triangles, ZERO ear-clipping!).
     */
    fun fillRibbonStrip(
        ux: FloatArray, uy: FloatArray,
        lx: FloatArray, ly: FloatArray,
        count: Int,
        colorArgb: Int
    ) {
        if (count < 2 || (colorArgb ushr 24) == 0) return
        selectProg(PROG_VEC)
        val nVerts = count * 2
        val nIndices = (count - 1) * 6
        ensureCapacity(nVerts, nIndices)
        val col = packPremulRgba(colorArgb)

        val base = vertCount
        val va = vertArray
        var o = base * strideInts
        for (i in 0 until count) {
            val uxw = tx(ux[i], uy[i]); val uyw = ty(ux[i], uy[i])
            val lxw = tx(lx[i], ly[i]); val lyw = ty(lx[i], ly[i])
            va[o] = f2i(uxw); va[o + 1] = f2i(uyw); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col; o += 6
            va[o] = f2i(lxw); va[o + 1] = f2i(lyw); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col; o += 6
        }
        vertCount = base + nVerts

        val ia = idxArray
        var io = idxCount
        for (i in 0 until count - 1) {
            val v0 = (base + i * 2).toShort()
            val v1 = (v0 + 1).toShort()
            val v2 = (v0 + 2).toShort()
            val v3 = (v0 + 3).toShort()
            ia[io] = v0; ia[io + 1] = v1; ia[io + 2] = v2
            ia[io + 3] = v2; ia[io + 4] = v1; ia[io + 5] = v3
            io += 6
        }
        idxCount = io
    }

    fun fillTriangle(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, colorArgb: Int) {
        if ((colorArgb ushr 24) == 0) return
        selectProg(PROG_VEC)
        ensureCapacity(3, 3)
        val col = packPremulRgba(colorArgb)
        val base = vertCount
        val va = vertArray
        var o = base * strideInts
        va[o] = f2i(tx(x0, y0)); va[o + 1] = f2i(ty(x0, y0)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col; o += 6
        va[o] = f2i(tx(x1, y1)); va[o + 1] = f2i(ty(x1, y1)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col; o += 6
        va[o] = f2i(tx(x2, y2)); va[o + 1] = f2i(ty(x2, y2)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col
        vertCount = base + 3
        val ia = idxArray
        val io = idxCount
        ia[io] = base.toShort()
        ia[io + 1] = (base + 1).toShort()
        ia[io + 2] = (base + 2).toShort()
        idxCount = io + 3
    }

    /** Zero-overhead indexed 4-vert convex quad (clockwise or CCW: p0 -> p1 -> p2 -> p3). */
    fun fillQuad(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, colorArgb: Int) {
        if ((colorArgb ushr 24) == 0) return
        selectProg(PROG_VEC)
        ensureCapacity(4, 6)
        val col = packPremulRgba(colorArgb)
        val base = vertCount
        val va = vertArray
        var o = base * strideInts
        va[o] = f2i(tx(x0, y0)); va[o + 1] = f2i(ty(x0, y0)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col; o += 6
        va[o] = f2i(tx(x1, y1)); va[o + 1] = f2i(ty(x1, y1)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col; o += 6
        va[o] = f2i(tx(x2, y2)); va[o + 1] = f2i(ty(x2, y2)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col; o += 6
        va[o] = f2i(tx(x3, y3)); va[o + 1] = f2i(ty(x3, y3)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col
        vertCount = base + 4
        val ia = idxArray
        val io = idxCount
        val v0 = base.toShort()
        val v1 = (base + 1).toShort()
        val v2 = (base + 2).toShort()
        val v3 = (base + 3).toShort()
        ia[io] = v0; ia[io + 1] = v1; ia[io + 2] = v2
        ia[io + 3] = v0; ia[io + 4] = v2; ia[io + 5] = v3
        idxCount = io + 6
    }

    /** GPU Gouraud per-vertex shaded 4-vert quad (0 extra draw calls for cylindrical 3D lighting!). */
    fun fillQuadGrad(
        x0: Float, y0: Float, c0: Int,
        x1: Float, y1: Float, c1: Int,
        x2: Float, y2: Float, c2: Int,
        x3: Float, y3: Float, c3: Int
    ) {
        if (((c0 or c1 or c2 or c3) ushr 24) == 0) return
        selectProg(PROG_VEC)
        ensureCapacity(4, 6)
        val base = vertCount
        val va = vertArray
        var o = base * strideInts
        va[o] = f2i(tx(x0, y0)); va[o + 1] = f2i(ty(x0, y0)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = packPremulRgba(c0); o += 6
        va[o] = f2i(tx(x1, y1)); va[o + 1] = f2i(ty(x1, y1)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = packPremulRgba(c1); o += 6
        va[o] = f2i(tx(x2, y2)); va[o + 1] = f2i(ty(x2, y2)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = packPremulRgba(c2); o += 6
        va[o] = f2i(tx(x3, y3)); va[o + 1] = f2i(ty(x3, y3)); va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = packPremulRgba(c3)
        vertCount = base + 4
        val ia = idxArray
        val io = idxCount
        val v0 = base.toShort()
        val v1 = (base + 1).toShort()
        val v2 = (base + 2).toShort()
        val v3 = (base + 3).toShort()
        ia[io] = v0; ia[io + 1] = v1; ia[io + 2] = v2
        ia[io + 3] = v0; ia[io + 4] = v2; ia[io + 5] = v3
        idxCount = io + 6
    }

    fun strokeOval(left: Float, top: Float, right: Float, bottom: Float, strokeW: Float, colorArgb: Int, segs: Int = 14) {
        if ((colorArgb ushr 24) == 0) return
        val cx = (left + right) * 0.5f
        val cy = (top + bottom) * 0.5f
        val rx = abs(right - left) * 0.5f
        val ry = abs(bottom - top) * 0.5f
        if (rx < 0.2f || ry < 0.2f) return
        val sc = currentScaleApprox().coerceAtLeast(0.25f)
        val halfRingPx = max(strokeW * sc * 0.5f, 0.65f)
        val minR = min(rx, ry) * sc
        if (minR > 3f && abs(rx - ry) <= max(rx, ry) * 0.68f) {
            selectProg(PROG_VEC)
            ensureCapacity(4, 6)
            val col = packPremulRgba(colorArgb)
            val pad = (halfRingPx + 1.0f) / sc
            val x0 = left - pad; val y0 = top - pad
            val x1 = right + pad; val y1 = bottom + pad
            val innerFrac = (1f - (halfRingPx * 2.2f) / (minR + halfRingPx + 1f)).coerceIn(0.15f, 0.94f)
            val modeBits = f2i(4.0f + innerFrac * 0.95f)
            val ax = tx(x0, y0); val ay = ty(x0, y0)
            val bx = tx(x0, y1); val by = ty(x0, y1)
            val cx2 = tx(x1, y0); val cy2 = ty(x1, y0)
            val dx = tx(x1, y1); val dy = ty(x1, y1)
            emitQuad(ax, ay, -1f, -1f, bx, by, -1f, 1f, cx2, cy2, 1f, -1f, dx, dy, 1f, 1f, modeBits, col)
            return
        }
        beginPath()
        val invSegs = (2.0 * PI).toFloat() / segs.toFloat()
        for (i in 0 until segs) {
            val ang = i * invSegs
            val px = cx + cos(ang) * rx
            val py = cy + sin(ang) * ry
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        closePath()
        strokePath(strokeW, colorArgb)
    }

    fun fillRect(left: Float, top: Float, right: Float, bottom: Float, colorArgb: Int) {
        if ((colorArgb ushr 24) == 0) return
        selectProg(PROG_VEC)
        ensureCapacity(4, 6)
        val col = packPremulRgba(colorArgb)
        val ax = tx(left, top); val ay = ty(left, top)
        val bx = tx(left, bottom); val by = ty(left, bottom)
        val cx = tx(right, top); val cy = ty(right, top)
        val dx = tx(right, bottom); val dy = ty(right, bottom)
        emitQuad(ax, ay, 0f, 0f, bx, by, 0f, 0f, cx, cy, 0f, 0f, dx, dy, 0f, 0f, 0, col)
    }

    fun strokeRect(left: Float, top: Float, right: Float, bottom: Float, strokeW: Float, colorArgb: Int) {
        beginPath()
        moveTo(left, top)
        lineTo(right, top)
        lineTo(right, bottom)
        lineTo(left, bottom)
        closePath()
        strokePath(strokeW, colorArgb)
    }

    fun fillRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, colorArgb: Int) {
        val crx = rx.coerceIn(0f, abs(right - left) * 0.5f)
        val cry = ry.coerceIn(0f, abs(bottom - top) * 0.5f)
        if (crx < 0.8f || cry < 0.8f) {
            fillRect(left, top, right, bottom, colorArgb)
            return
        }
        beginPath()
        moveTo(left + crx, top)
        lineTo(right - crx, top)
        quadTo(right, top, right, top + cry, steps = 3)
        lineTo(right, bottom - cry)
        quadTo(right, bottom, right - crx, bottom, steps = 3)
        lineTo(left + crx, bottom)
        quadTo(left, bottom, left, bottom - cry, steps = 3)
        lineTo(left, top + cry)
        quadTo(left, top, left + crx, top, steps = 3)
        closePath()
        fillPath(colorArgb)
    }

    fun strokeLine(x0: Float, y0: Float, x1: Float, y1: Float, strokeW: Float, colorArgb: Int) {
        if ((colorArgb ushr 24) == 0) return
        val sx0 = tx(x0, y0); val sy0 = ty(x0, y0)
        val sx1 = tx(x1, y1); val sy1 = ty(x1, y1)
        val dx = sx1 - sx0; val dy = sy1 - sy0
        val lenSq = dx * dx + dy * dy
        if (lenSq < 0.0025f) return
        val invLen = 1f / sqrt(lenSq)

        val sc = currentScaleApprox()
        val hw = max(strokeW * sc * 0.5f, 0.55f) + 0.65f
        val nx = (-dy * invLen) * hw
        val ny = (dx * invLen) * hw
        val ex = (dx * invLen) * (hw * 0.45f)
        val ey = (dy * invLen) * (hw * 0.45f)

        selectProg(PROG_VEC)
        ensureCapacity(4, 6)
        val col = packPremulRgba(colorArgb)
        val p0x = sx0 - ex; val p0y = sy0 - ey
        val p1x = sx1 + ex; val p1y = sy1 + ey
        emitQuad(
            p0x + nx, p0y + ny, 0f, 1f,
            p0x - nx, p0y - ny, 0f, -1f,
            p1x + nx, p1y + ny, 0f, 1f,
            p1x - nx, p1y - ny, 0f, -1f,
            MODE_STROKE_BITS, col
        )
    }

    // =========================================================================
    // ZERO-ALLOCATION PATH BUILDER (Indexed Fill + Continuous Mitered Stroke!)
    // =========================================================================

    fun beginPath() {
        pathCount = 0
        subCount = 0
        curSubStart = 0
    }

    private fun finishCurrentSubpath(closed: Boolean) {
        val len = pathCount - curSubStart
        if (len >= 2 && subCount < subStart.size) {
            subStart[subCount] = curSubStart
            subLen[subCount] = len
            subClosed[subCount] = closed
            subCount++
        }
        curSubStart = pathCount
    }

    fun moveTo(x: Float, y: Float) {
        if (pathCount > curSubStart) finishCurrentSubpath(closed = false)
        curSubStart = pathCount
        addPathPt(x, y)
    }

    fun lineTo(x: Float, y: Float) {
        if (pathCount == curSubStart) {
            moveTo(x, y)
            return
        }
        addPathPt(x, y)
    }

    fun quadTo(cx: Float, cy: Float, x: Float, y: Float, steps: Int = 3) {
        val x0 = curX; val y0 = curY
        val invSteps = 1f / steps.toFloat()
        for (i in 1..steps) {
            val t = i * invSteps
            val u = 1f - t
            val px = u * u * x0 + 2f * u * t * cx + t * t * x
            val py = u * u * y0 + 2f * u * t * cy + t * t * y
            addPathPt(px, py)
        }
    }

    fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float, steps: Int = 4) {
        val x0 = curX; val y0 = curY
        val invSteps = 1f / steps.toFloat()
        for (i in 1..steps) {
            val t = i * invSteps
            val u = 1f - t
            val u2 = u * u; val t2 = t * t
            val px = u2 * u * x0 + 3f * u2 * t * c1x + 3f * u * t2 * c2x + t2 * t * x
            val py = u2 * u * y0 + 3f * u2 * t * c1y + 3f * u * t2 * c2y + t2 * t * y
            addPathPt(px, py)
        }
    }

    fun closePath() {
        finishCurrentSubpath(closed = true)
    }

    private fun addPathPt(x: Float, y: Float) {
        curX = x; curY = y
        val sx = tx(x, y); val sy = ty(x, y)
        if (pathCount > curSubStart) {
            val dx = sx - pathX[pathCount - 1]
            val dy = sy - pathY[pathCount - 1]
            if (dx * dx + dy * dy < 1.8f) return
        }
        if (pathCount < maxPathPts) {
            pathX[pathCount] = sx
            pathY[pathCount] = sy
            pathCount++
        }
    }

    fun fillPath(colorArgb: Int) {
        if ((colorArgb ushr 24) == 0) return
        selectProg(PROG_VEC)
        if (pathCount > curSubStart) finishCurrentSubpath(closed = true)
        val col = packPremulRgba(colorArgb)

        for (s in 0 until subCount) {
            val start = subStart[s]
            var n = subLen[s]
            if (n > 2) {
                val dx = pathX[start + n - 1] - pathX[start]
                val dy = pathY[start + n - 1] - pathY[start]
                if (dx * dx + dy * dy < 0.09f) n--
            }
            if (n < 3) continue

            if (n <= 4) {
                emitIndexedConvexFan(start, n, col)
            } else {
                triangulateAndEmit(start, n, col)
            }
        }
    }

    /**
     * Connected mitered analytic-AA ribbon stroke: emits 2*N vertices instead of 6*(N-1) (3x fewer verts!)
     * with seamless joints (zero overlap dark spots on translucent foam/fin outlines!).
     */
    fun strokePath(strokeW: Float, colorArgb: Int) {
        if ((colorArgb ushr 24) == 0) return
        selectProg(PROG_VEC)
        if (pathCount > curSubStart) finishCurrentSubpath(closed = false)

        val sc = currentScaleApprox()
        val hw = max(strokeW * sc * 0.5f, 0.55f) + 0.65f
        val col = packPremulRgba(colorArgb)
        val va = vertArray
        val ia = idxArray

        for (s in 0 until subCount) {
            val start = subStart[s]
            var n = subLen[s]
            val closed = subClosed[s]
            if (closed && n > 2) {
                val dx = pathX[start + n - 1] - pathX[start]
                val dy = pathY[start + n - 1] - pathY[start]
                if (dx * dx + dy * dy < 0.09f) n--
            }
            if (n < 2) continue

            val segCount = if (closed) n else (n - 1)
            val neededVerts = n * 2
            val neededIdx = segCount * 6
            ensureCapacity(neededVerts, neededIdx)

            val base = vertCount
            var o = base * strideInts

            for (i in 0 until n) {
                val px = pathX[start + i]
                val py = pathY[start + i]

                // Incoming segment tangent (t0x, t0y)
                var hasPrev = false
                var t0x = 0f; var t0y = 0f
                if (i > 0 || closed) {
                    val pi = start + if (i > 0) (i - 1) else (n - 1)
                    val dx = px - pathX[pi]; val dy = py - pathY[pi]
                    val lsq = dx * dx + dy * dy
                    if (lsq > 0.001f) {
                        val inv = 1f / sqrt(lsq)
                        t0x = dx * inv; t0y = dy * inv
                        hasPrev = true
                    }
                }

                // Outgoing segment tangent (t1x, t1y)
                var hasNext = false
                var t1x = 0f; var t1y = 0f
                if (i < n - 1 || closed) {
                    val ni = start + if (i < n - 1) (i + 1) else 0
                    val dx = pathX[ni] - px; val dy = pathY[ni] - py
                    val lsq = dx * dx + dy * dy
                    if (lsq > 0.001f) {
                        val inv = 1f / sqrt(lsq)
                        t1x = dx * inv; t1y = dy * inv
                        hasNext = true
                    }
                }

                // Compute smooth clamped miter normal (zero spikes at sharp hairpins!)
                val nx: Float
                val ny: Float
                if (hasPrev && hasNext) {
                    val n0x = -t0y; val n0y = t0x
                    val n1x = -t1y; val n1y = t1x
                    val bx = n0x + n1x; val by = n0y + n1y
                    val blsq = bx * bx + by * by
                    if (blsq > 0.04f) {
                        val invB = 1f / sqrt(blsq)
                        val mx = bx * invB; val my = by * invB
                        val dot = (mx * n0x + my * n0y).coerceAtLeast(0.55f)
                        val mLen = hw / dot
                        nx = mx * mLen; ny = my * mLen
                    } else {
                        nx = n1x * hw; ny = n1y * hw
                    }
                } else if (hasNext) {
                    nx = -t1y * hw; ny = t1x * hw
                } else if (hasPrev) {
                    nx = -t0y * hw; ny = t0x * hw
                } else {
                    nx = 0f; ny = hw
                }

                va[o] = f2i(px + nx); va[o + 1] = f2i(py + ny); va[o + 2] = 0; va[o + 3] = FLOAT_ONE_BITS; va[o + 4] = MODE_STROKE_BITS; va[o + 5] = col; o += 6
                va[o] = f2i(px - nx); va[o + 1] = f2i(py - ny); va[o + 2] = 0; va[o + 3] = FLOAT_NEG_ONE_BITS; va[o + 4] = MODE_STROKE_BITS; va[o + 5] = col; o += 6
            }
            vertCount = base + neededVerts

            var io = idxCount
            for (i in 0 until segCount) {
                val i0 = base + i * 2
                val i1 = base + (if (i + 1 < n) (i + 1) * 2 else 0)
                val v0 = i0.toShort()
                val v1 = (i0 + 1).toShort()
                val v2 = i1.toShort()
                val v3 = (i1 + 1).toShort()
                ia[io] = v0; ia[io + 1] = v1; ia[io + 2] = v2
                ia[io + 3] = v2; ia[io + 4] = v1; ia[io + 5] = v3
                io += 6
            }
            idxCount = io
        }
    }

    private fun emitIndexedConvexFan(start: Int, n: Int, col: Int) {
        ensureCapacity(n, (n - 2) * 3)
        val base = vertCount
        val va = vertArray
        var o = base * strideInts
        for (i in 0 until n) {
            va[o] = f2i(pathX[start + i])
            va[o + 1] = f2i(pathY[start + i])
            va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col
            o += 6
        }
        vertCount = base + n

        val ia = idxArray
        var io = idxCount
        val v0 = base.toShort()
        for (i in 1 until n - 1) {
            ia[io] = v0
            ia[io + 1] = (base + i).toShort()
            ia[io + 2] = (base + i + 1).toShort()
            io += 3
        }
        idxCount = io
    }

    private fun triangulateAndEmit(start: Int, n: Int, col: Int) {
        var hasPos = false
        var hasNeg = false
        var area2 = 0f
        for (i in 0 until n) {
            val i0 = start + i
            val i1 = start + (if (i + 1 < n) i + 1 else 0)
            val i2 = start + (if (i + 2 < n) i + 2 else (i + 2 - n))
            area2 += pathX[i0] * pathY[i1] - pathX[i1] * pathY[i0]
            val cross = (pathX[i1] - pathX[i0]) * (pathY[i2] - pathY[i1]) -
                (pathY[i1] - pathY[i0]) * (pathX[i2] - pathX[i1])
            if (cross > 0.05f) hasPos = true
            else if (cross < -0.05f) hasNeg = true
        }
        if (!(hasPos && hasNeg)) {
            emitIndexedConvexFan(start, n, col)
            return
        }

        // Concave polygon: indexed AABB-pruned ear-clipping (emits ONLY N vertices!)
        ensureCapacity(n, (n - 2) * 3)
        val base = vertCount
        val va = vertArray
        var o = base * strideInts
        for (i in 0 until n) {
            va[o] = f2i(pathX[start + i])
            va[o + 1] = f2i(pathY[start + i])
            va[o + 2] = 0; va[o + 3] = 0; va[o + 4] = 0; va[o + 5] = col
            o += 6
        }
        vertCount = base + n

        val ccw = area2 >= 0f
        for (i in 0 until n) {
            earIdx[i] = if (ccw) i else (n - 1 - i)
        }
        var rem = n
        val ia = idxArray
        var io = idxCount
        var guard = rem * 3
        var curr = 0
        while (rem > 2 && guard-- > 0) {
            val prev = if (curr > 0) curr - 1 else rem - 1
            val next = if (curr + 1 < rem) curr + 1 else 0
            val la = earIdx[prev]; val lb = earIdx[curr]; val lc = earIdx[next]
            val ax = pathX[start + la]; val ay = pathY[start + la]
            val bx = pathX[start + lb]; val by = pathY[start + lb]
            val cx = pathX[start + lc]; val cy = pathY[start + lc]

            val cross = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
            if (cross > 0.001f) {
                val minX = min(ax, min(bx, cx))
                val maxX = max(ax, max(bx, cx))
                val minY = min(ay, min(by, cy))
                val maxY = max(ay, max(by, cy))
                var hasInside = false
                for (k in 0 until rem) {
                    val lk = earIdx[k]
                    if (lk == la || lk == lb || lk == lc) continue
                    val px = pathX[start + lk]; val py = pathY[start + lk]
                    if (px < minX || px > maxX || py < minY || py > maxY) continue
                    if (pointInTri(px, py, ax, ay, bx, by, cx, cy)) {
                        hasInside = true
                        break
                    }
                }
                if (!hasInside) {
                    ia[io] = (base + la).toShort()
                    ia[io + 1] = (base + lb).toShort()
                    ia[io + 2] = (base + lc).toShort()
                    io += 3
                    for (m in curr until rem - 1) earIdx[m] = earIdx[m + 1]
                    rem--
                    if (curr >= rem) curr = 0
                    continue
                }
            }
            curr = if (curr + 1 < rem) curr + 1 else 0
        }
        if (rem > 2) {
            val la = earIdx[0]
            for (k in 1 until rem - 1) {
                ia[io] = (base + la).toShort()
                ia[io + 1] = (base + earIdx[k]).toShort()
                ia[io + 2] = (base + earIdx[k + 1]).toShort()
                io += 3
            }
        }
        idxCount = io
    }

    private fun pointInTri(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float): Boolean {
        val c1 = (bx - ax) * (py - ay) - (by - ay) * (px - ax)
        val c2 = (cx - bx) * (py - by) - (cy - by) * (px - bx)
        val c3 = (ax - cx) * (py - cy) - (ay - cy) * (px - cx)
        return c1 >= 0f && c2 >= 0f && c3 >= 0f
    }

    // =========================================================================
    // LOW-LEVEL INDEXED QUAD PUSH & STREAMING VBO/EBO FLUSH
    // =========================================================================

    private fun ensureCapacity(extraVerts: Int, extraIdx: Int) {
        if (vertCount + extraVerts > maxVerts || idxCount + extraIdx > maxIndices) {
            flush()
        }
    }

    private fun emitQuad(
        ax: Float, ay: Float, au: Float, av: Float,
        bx: Float, by: Float, bu: Float, bv: Float,
        cx: Float, cy: Float, cu: Float, cv: Float,
        dx: Float, dy: Float, du: Float, dv: Float,
        modeBits: Int,
        packedCol: Int
    ) {
        val base = vertCount
        val va = vertArray
        var o = base * strideInts
        va[o] = f2i(ax); va[o + 1] = f2i(ay); va[o + 2] = f2i(au); va[o + 3] = f2i(av); va[o + 4] = modeBits; va[o + 5] = packedCol; o += 6
        va[o] = f2i(bx); va[o + 1] = f2i(by); va[o + 2] = f2i(bu); va[o + 3] = f2i(bv); va[o + 4] = modeBits; va[o + 5] = packedCol; o += 6
        va[o] = f2i(cx); va[o + 1] = f2i(cy); va[o + 2] = f2i(cu); va[o + 3] = f2i(cv); va[o + 4] = modeBits; va[o + 5] = packedCol; o += 6
        va[o] = f2i(dx); va[o + 1] = f2i(dy); va[o + 2] = f2i(du); va[o + 3] = f2i(dv); va[o + 4] = modeBits; va[o + 5] = packedCol
        vertCount = base + 4

        val ia = idxArray
        val io = idxCount
        val v0 = base.toShort()
        val v1 = (base + 1).toShort()
        val v2 = (base + 2).toShort()
        val v3 = (base + 3).toShort()
        ia[io] = v0; ia[io + 1] = v1; ia[io + 2] = v2
        ia[io + 3] = v2; ia[io + 4] = v1; ia[io + 5] = v3
        idxCount = io + 6
    }

    fun flush() {
        if (idxCount <= 0 || vertCount <= 0 || progVec == 0) {
            vertCount = 0
            idxCount = 0
            return
        }
        val targetProg = if (activeProg < 0) PROG_VEC else activeProg
        if (currentBoundProg != targetProg) {
            GLES20.glUseProgram(if (targetProg == PROG_TEX) progTex else progVec)
            currentBoundProg = targetProg
        }

        // Rotate across 16 compact VBO/EBO slots & upload exact tight byte size via glBufferData!
        // On ARM Mali TBDR, exact-size glBufferData on rotating slots NEVER triggers full-VBO CoW ghosting!
        val slot = slotCursor
        slotCursor = (slot + 1) and (slotCount - 1)
        val vbo = vboIds[slot]
        val ebo = eboIds[slot]
        val vBytes = vertCount * strideBytes
        val iBytes = idxCount * 2

        vertBuf.clear()
        vertBuf.put(vertArray, 0, vertCount * strideInts)
        vertBuf.position(0)

        idxBuf.clear()
        idxBuf.put(idxArray, 0, idxCount)
        idxBuf.position(0)

        if (targetProg == PROG_TEX && boundTexId != 0) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, boundTexId)
        }

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vBytes, vertBuf, GLES20.GL_STREAM_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ebo)
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, iBytes, idxBuf, GLES20.GL_STREAM_DRAW)

        GLES20.glVertexAttribPointer(attrPos, 2, GLES20.GL_FLOAT, false, strideBytes, 0)
        GLES20.glVertexAttribPointer(attrUv, 2, GLES20.GL_FLOAT, false, strideBytes, 8)
        GLES20.glVertexAttribPointer(attrMode, 1, GLES20.GL_FLOAT, false, strideBytes, 16)
        GLES20.glVertexAttribPointer(attrColor, 4, GLES20.GL_UNSIGNED_BYTE, true, strideBytes, 20)

        GLES20.glDrawElements(GLES20.GL_TRIANGLES, idxCount, GLES20.GL_UNSIGNED_SHORT, 0)

        vertCount = 0
        idxCount = 0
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
        private const val TAG = "Gles2dBatcher"
        private const val PROG_VEC = 0
        private const val PROG_TEX = 1
        private val FLOAT_ONE_BITS = java.lang.Float.floatToRawIntBits(1f)
        private val FLOAT_NEG_ONE_BITS = java.lang.Float.floatToRawIntBits(-1f)
        private val MODE_OVAL_BITS = java.lang.Float.floatToRawIntBits(1f)
        private val MODE_STROKE_BITS = java.lang.Float.floatToRawIntBits(2f)
        private val MODE_TEX_BITS = java.lang.Float.floatToRawIntBits(3f)

        // 1. ZERO-BRANCH, ZERO-DISCARD Textured Shader (peak Mali Early-Z/FPK for 3.55M px backdrops & sprites!)
        private const val VS_TEX = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            attribute vec4 aColor;
            uniform vec2 uScreenSize;
            varying vec2 vUv;
            varying vec4 vColor;
            void main() {
                vec2 ndc = (aPos / uScreenSize) * 2.0 - 1.0;
                gl_Position = vec4(ndc.x, -ndc.y, 0.0, 1.0);
                vUv = aUv;
                vColor = aColor;
            }
        """
        private const val FS_TEX = """
            precision mediump float;
            varying vec2 vUv;
            varying vec4 vColor;
            uniform sampler2D uTex;
            void main() {
                gl_FragColor = texture2D(uTex, vUv) * vColor;
            }
        """

        // 2. Unified Vector & Analytic-SDF Shader (ZERO flushes between Gouraud quads, lines, ovals & rings!)
        private const val VS_VEC = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            attribute float aMode;
            attribute vec4 aColor;
            uniform vec2 uScreenSize;
            varying vec2 vUv;
            varying vec4 vColor;
            varying float vMode;
            void main() {
                vec2 ndc = (aPos / uScreenSize) * 2.0 - 1.0;
                gl_Position = vec4(ndc.x, -ndc.y, 0.0, 1.0);
                vUv = aUv;
                vColor = aColor;
                vMode = aMode;
            }
        """
        private const val FS_VEC = """
            precision mediump float;
            varying vec2 vUv;
            varying vec4 vColor;
            varying float vMode;
            void main() {
                if (vMode < 0.5) {
                    gl_FragColor = vColor;
                } else if (vMode > 3.5) {
                    float innerR = (vMode - 4.0) / 0.95;
                    float r = length(vUv);
                    if (r > 1.0 || r < innerR - 0.14) discard;
                    float outerA = 1.0 - smoothstep(0.86, 1.0, r);
                    float innerA = smoothstep(innerR - 0.14, innerR, r);
                    gl_FragColor = vColor * (outerA * innerA);
                } else if (vMode > 1.5) {
                    float edge = 1.0 - smoothstep(0.50, 1.0, abs(vUv.y));
                    gl_FragColor = vColor * edge;
                } else {
                    float d = dot(vUv, vUv);
                    if (d > 1.0) discard;
                    float edge = 1.0 - smoothstep(0.76, 1.0, d);
                    gl_FragColor = vColor * edge;
                }
            }
        """
    }
}
