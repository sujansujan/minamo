package com.example.koipond

import android.graphics.Bitmap
import android.graphics.Canvas
import android.opengl.EGL14
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Ultra-Clean, Low-RAM 2-Layer OpenGL ES 2.0 Hybrid Renderer for the Betta Aquarium:
 * - Layer 1 (`texRoomBackdrop`): Exact Mali power-of-two `1024x2048` dithered `RGB_565` static room,
 *   overhead LED bar & warm oak shelf (4.0 MB GPU, 0 ms CPU & 0 MB/s upload per frame!).
 * - Layer 2 (`texTankLive`): Crisp `800px`-wide (`560px` in ECO) `RGB_565` live tank-interior-ONLY
 *   texture (~1.4 MB, skips the static upper 43% of the screen completely!) rendering 100% REAL LIVE
 *   articulated painters for EVERY Betta, community fish, critter & swaying plant on top of pre-baked
 *   static water/hardscape layers — zero wooden sprites, zero HWUI/RenderThread bloat, tiny RAM!
 * - Layer 3 (`texCatOverlay`, lazy): Allocated ONLY during the ~12% rare cat visit and freed immediately!
 */
internal class AquariumGlesRenderer {

    private var program = 0
    private var aPosLoc = -1
    private var aUvLoc = -1
    private var aColorLoc = -1
    private var uScreenSizeLoc = -1
    private var uTexLoc = -1

    private var texRoomBackdrop = 0
    private val texTankLive = IntArray(2)
    private var tankTexSlot = 0
    private var texWhite = 0
    private var texCatOverlay = 0

    private var cachedRoomKey = 0
    private var tankLiveBmp: Bitmap? = null
    private var tankLiveCanvas: Canvas? = null
    private var tankTexW = 0
    private var tankTexH = 0

    private var catScratchBitmap: Bitmap? = null
    private var lastCatUploadTime = -1f

    // Tiny zero-allocation quad batch buffer: 8 floats/vertex (x, y, u, v, r, g, b, a)
    private val maxVerts = 64
    private val strideFloats = 8
    private val strideBytes = strideFloats * 4
    private val vertArray = FloatArray(maxVerts * strideFloats)
    private val vertBuf: FloatBuffer = ByteBuffer
        .allocateDirect(maxVerts * strideBytes)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    private var vertCount = 0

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
        uScreenSizeLoc = GLES20.glGetUniformLocation(prog, "uScreenSize")
        uTexLoc = GLES20.glGetUniformLocation(prog, "uTex")

        // Tiny 2x2 pure-white texture for lamp pulse & charging indicator quads
        val wBmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        wBmp.eraseColor(0xFFFFFFFF.toInt())
        texWhite = uploadBitmapToTexture(0, wBmp, recycleAfter = true)
        return true
    }

    fun releaseGlResources() {
        val hasCtx = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        if (hasCtx) {
            val ids = intArrayOf(texRoomBackdrop, texTankLive[0], texTankLive[1], texWhite, texCatOverlay)
            for (i in ids.indices) {
                if (ids[i] != 0) GLES20.glDeleteTextures(1, ids, i)
            }
            if (program != 0) GLES20.glDeleteProgram(program)
        }
        texRoomBackdrop = 0
        texTankLive[0] = 0
        texTankLive[1] = 0
        tankTexSlot = 0
        texWhite = 0
        texCatOverlay = 0
        program = 0
        cachedRoomKey = 0
        tankTexW = 0
        tankTexH = 0
        tankLiveCanvas = null
        tankLiveBmp?.let { if (!it.isRecycled) it.recycle() }
        tankLiveBmp = null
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

        // 1. Upload static 1024x2048 dithered RGB_565 room/lamp/shelf backdrop ONLY on resize/theme change!
        val roomKey = aq.getGpuStaticKey(w, h, config.waterClarity)
        if (roomKey != cachedRoomKey || texRoomBackdrop == 0) {
            cachedRoomKey = roomKey
            val roomBmp = aq.bakeGpuRoomBackdropBitmap(w, h)
            texRoomBackdrop = uploadBitmapToTexture(texRoomBackdrop, roomBmp, recycleAfter = true)
        }

        // 2. Render ONLY the live tank interior into a crisp 800px-wide (560px in ECO) RGB_565 buffer
        val tankX = aq.gpuTankX; val tankY = aq.gpuTankY
        val tankW = aq.gpuTankW; val tankH = aq.gpuTankH
        val targetTankW = (if (isBatterySaver) 560 else 800).coerceAtMost(tankW.roundToInt().coerceAtLeast(320))
        val targetTankH = ((targetTankW * (tankH / tankW.coerceAtLeast(1f))).roundToInt() and 1.inv()).coerceAtLeast(240)

        var tBmp = tankLiveBmp
        var tCanvas = tankLiveCanvas
        val sizeChanged = (tBmp == null || tBmp.isRecycled || tCanvas == null || tankTexW != targetTankW || tankTexH != targetTankH || texTankLive[0] == 0)
        if (sizeChanged) {
            tBmp?.let { if (!it.isRecycled) it.recycle() }
            tBmp = Bitmap.createBitmap(targetTankW, targetTankH, Bitmap.Config.RGB_565)
            tCanvas = Canvas(tBmp)
            tankLiveBmp = tBmp
            tankLiveCanvas = tCanvas
            tankTexW = targetTankW
            tankTexH = targetTankH
            texTankLive[0] = uploadBitmapToTexture(texTankLive[0], tBmp, recycleAfter = false)
            texTankLive[1] = uploadBitmapToTexture(texTankLive[1], tBmp, recycleAfter = false)
            tankTexSlot = 0
        }

        aq.renderLiveTankRegion(tBmp!!, tCanvas!!, config, isBatterySaver)
        val activeTankTex = texTankLive[tankTexSlot]
        tankTexSlot = (tankTexSlot + 1) and 1
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, activeTankTex)
        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, tBmp)

        // 3. Composite onto native 1280x2772 display in 2–4 tiny GL draw calls!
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
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(uTexLoc, 0)

        // Pass 1: Static native room, lamp & shelf backdrop (1 quad!)
        vertCount = 0
        pushQuad(0f, 0f, wf, hf, 1f, 1f, 1f, 1f)
        flushBatch(texRoomBackdrop)

        // Pass 2: Dynamic overhead lamp pulse or green charging LED dot
        val lampW = aq.gpuLampW
        val lampY = aq.gpuLampY
        val lampX = (wf - lampW) * 0.5f
        val lampThick = (tankH * 0.020f).coerceIn(7f, 14f)
        val simTime = aq.gpuSimTime
        if (aq.gpuLampPulseTimer > 0f || (config.enableBatteryLantern && isCharging)) {
            if (aq.gpuLampPulseTimer > 0f) {
                val pulseA = (sin((aq.gpuLampPulseTimer / 1.8f) * PI.toFloat()).coerceAtLeast(0f) * 0.16f)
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
                        r, g, b, pulseA
                    )
                }
            }
            if (config.enableBatteryLantern && isCharging) {
                val pulse = 0.5f + 0.5f * sin(simTime * 2.6f)
                val ledR = (lampThick * 0.28f).coerceAtLeast(3f)
                val cx = lampX + lampW - 14f
                val cy = lampY + lampThick * 0.36f
                pushQuad(cx - ledR, cy - ledR, cx + ledR, cy + ledR, 0.42f, 0.91f, 0.72f, 0.48f + pulse * 0.48f)
            }
            flushBatch(texWhite)
        }

        // Pass 3: Crisp live tank interior quad (1 quad!)
        pushQuad(tankX, tankY, tankX + tankW, tankY + tankH, 1f, 1f, 1f, 1f)
        flushBatch(activeTankTex)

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
            if (lastCatUploadTime < 0f || abs(simTime - lastCatUploadTime) >= 0.036f) {
                lastCatUploadTime = simTime
                aq.renderGpuCatOverlay(cBmp, wf, hf)
                texCatOverlay = uploadBitmapToTexture(texCatOverlay, cBmp, recycleAfter = false)
            }
            if (texCatOverlay != 0) {
                pushQuad(0f, 0f, wf, hf, 1f, 1f, 1f, 1f)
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

    private fun pushQuad(x0: Float, y0: Float, x1: Float, y1: Float, r: Float, g: Float, b: Float, a: Float) {
        pushVert(x0, y0, 0f, 0f, r, g, b, a)
        pushVert(x0, y1, 0f, 1f, r, g, b, a)
        pushVert(x1, y0, 1f, 0f, r, g, b, a)
        pushVert(x1, y0, 1f, 0f, r, g, b, a)
        pushVert(x0, y1, 0f, 1f, r, g, b, a)
        pushVert(x1, y1, 1f, 1f, r, g, b, a)
    }

    private fun pushTrapezoid(
        topLeft: Float, topRight: Float, topY: Float,
        botLeft: Float, botRight: Float, botY: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        pushVert(topLeft, topY, 0f, 0f, r, g, b, a)
        pushVert(botLeft, botY, 0f, 1f, r, g, b, a)
        pushVert(topRight, topY, 1f, 0f, r, g, b, a)
        pushVert(topRight, topY, 1f, 0f, r, g, b, a)
        pushVert(botLeft, botY, 0f, 1f, r, g, b, a)
        pushVert(botRight, botY, 1f, 1f, r, g, b, a)
    }

    private fun pushVert(x: Float, y: Float, u: Float, v: Float, r: Float, g: Float, b: Float, a: Float) {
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

        vertBuf.position(0)
        GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, strideBytes, vertBuf)
        vertBuf.position(2)
        GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, strideBytes, vertBuf)
        vertBuf.position(4)
        GLES20.glVertexAttribPointer(aColorLoc, 4, GLES20.GL_FLOAT, false, strideBytes, vertBuf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertCount)

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aUvLoc)
        GLES20.glDisableVertexAttribArray(aColorLoc)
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
        if (recycleAfter && !bmp.isRecycled) bmp.recycle()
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

        private const val VERTEX_SHADER = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            attribute vec4 aColor;
            uniform vec2 uScreenSize;
            varying vec2 vUv;
            varying vec4 vColor;
            void main() {
                vec2 ndc = vec2(
                    (aPos.x / uScreenSize.x) * 2.0 - 1.0,
                    1.0 - (aPos.y / uScreenSize.y) * 2.0
                );
                gl_Position = vec4(ndc, 0.0, 1.0);
                vUv = aUv;
                vColor = aColor;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTex;
            varying vec2 vUv;
            varying vec4 vColor;
            void main() {
                vec4 c = texture2D(uTex, vUv);
                gl_FragColor = vec4(c.rgb * vColor.rgb, c.a) * vColor.a;
            }
        """
    }
}
