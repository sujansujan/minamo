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

/**
 * Pure OpenGL ES 2.0 Renderer for Ocean Window (zero HardwareRenderer / RenderThread overhead!).
 * - Renders Ocean Window at crisp adaptive resolution (720px Smooth/Balanced, 512px Eco) in compact RGB_565
 *   with dithered sky/water gradients and 100% live articulated marine life, kelp, waves & ASCII detail.
 * - Uses a 2-slot ping-pong GL texture ring so Mali GPUs never stall or clone ghost textures during
 *   GLUtils.texSubImage2D uploads.
 * - Shares [MinamoGlesHost] seamlessly with [AquariumGlesRenderer] and frees all GPU/heap buffers on switch/hide.
 */
internal class OceanGlesRenderer {

    private var program = 0
    private var aPosLoc = -1
    private var aUvLoc = -1
    private var uTexLoc = -1

    private val texOcean = IntArray(2)
    private var texSlot = 0
    private var oceanLiveBmp: Bitmap? = null
    private var oceanLiveCanvas: Canvas? = null
    private var oceanTexW = 0
    private var oceanTexH = 0

    // Full-screen NDC quad: (x, y, u, v) x 4 (GL_TRIANGLE_STRIP)
    private val quadBuf: FloatBuffer = ByteBuffer
        .allocateDirect(4 * 4 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(
                floatArrayOf(
                    -1f,  1f, 0f, 0f,
                    -1f, -1f, 0f, 1f,
                     1f,  1f, 1f, 0f,
                     1f, -1f, 1f, 1f
                )
            )
            position(0)
        }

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
        uTexLoc = GLES20.glGetUniformLocation(prog, "uTex")
        return true
    }

    fun releaseGlResources() {
        val hasCtx = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        if (hasCtx) {
            for (i in texOcean.indices) {
                if (texOcean[i] != 0) GLES20.glDeleteTextures(1, texOcean, i)
            }
            if (program != 0) GLES20.glDeleteProgram(program)
        }
        texOcean[0] = 0
        texOcean[1] = 0
        texSlot = 0
        program = 0
        oceanTexW = 0
        oceanTexH = 0
        oceanLiveCanvas = null
        oceanLiveBmp?.let { if (!it.isRecycled) it.recycle() }
        oceanLiveBmp = null
    }

    fun drawFrame(
        simulation: MinamoSimulation,
        screenW: Int,
        screenH: Int,
        renderW: Int,
        renderH: Int,
        dt: Float,
        config: WallpaperConfig,
        parallaxX: Float,
        parallaxY: Float,
        isBatterySaver: Boolean,
        batteryPercent: Int,
        isSystemDark: Boolean,
        isCharging: Boolean
    ) {
        if (!ensureGlInitialized()) return

        val tw = renderW.coerceAtLeast(320)
        val th = renderH.coerceAtLeast(480)
        var bmp = oceanLiveBmp
        var canvas = oceanLiveCanvas
        if (bmp == null || bmp.isRecycled || canvas == null || oceanTexW != tw || oceanTexH != th || texOcean[0] == 0) {
            bmp?.let { if (!it.isRecycled) it.recycle() }
            bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.RGB_565)
            canvas = Canvas(bmp)
            oceanLiveBmp = bmp
            oceanLiveCanvas = canvas
            oceanTexW = tw
            oceanTexH = th
            texOcean[0] = initTexture(texOcean[0], bmp)
            texOcean[1] = initTexture(texOcean[1], bmp)
            texSlot = 0
        }

        simulation.updateAndRender(
            canvas = canvas,
            dt = dt,
            config = config,
            parallaxX = parallaxX,
            parallaxY = parallaxY,
            isBatterySaver = isBatterySaver,
            isWallpaperMode = true,
            batteryPercent = batteryPercent,
            isSystemDark = isSystemDark,
            isCharging = isCharging
        )

        // Upload into the idle ping-pong slot so Mali never stalls or allocates ghost texture copies!
        val activeTex = texOcean[texSlot]
        texSlot = (texSlot + 1) and 1

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, activeTex)
        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp)

        GLES20.glViewport(0, 0, screenW, screenH)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, activeTex)
        GLES20.glUniform1i(uTexLoc, 0)

        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glEnableVertexAttribArray(aUvLoc)
        quadBuf.position(0)
        GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        quadBuf.position(2)
        GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aUvLoc)
    }

    private fun initTexture(existingTex: Int, bmp: Bitmap): Int {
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
        private const val TAG = "OceanGlesRenderer"

        private const val VERTEX_SHADER = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vUv = aUv;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vUv;
            uniform sampler2D uTex;
            void main() {
                gl_FragColor = texture2D(uTex, vUv);
            }
        """
    }
}
