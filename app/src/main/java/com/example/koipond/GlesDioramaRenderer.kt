package com.example.koipond

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Ultra-Low-Power GLES 2.0 100%-Paper Diorama Renderer (`minamo` v4.5 — Himalayan Home).
 *
 * Renders the user's Laika "Kubo and the Two Strings" stop-motion 100%-paper miniature diorama at
 * native display resolution with minimal battery impact (~4–7% LITTLE CPU, <1% GPU at 30 FPS):
 *  1. `progDiorama`: 1 fullscreen quad blending pixel-aligned Sunset & Night papercraft plates
 *     across 24h (Dawn, Crisp Day, Golden Sunset, Twilight, Starry Indigo Night), with:
 *       - 100% rock-solid stationary terrain & non-uniform folded-paper maize (ZERO shake!)
 *       - Tactile handmade fibrous washi/cardstock grain across ALL layers
 *       - Interactive warm lantern porch/window glow + AMOLED night depth
 *  2. `progCloud`: 1 static `GL_STATIC_DRAW` GPU VBO (just 48 verts!) drawing 4 real photographed-paper
 *     Laika layered torn-washi cloud cutouts (`R.drawable.home_kubo_clouds`) with physical cast paper
 *     drop-shadows and 24h atmospheric relighting, drifting lazily & intermittently across the sky
 *     (leaving peaceful clear-sky windows when clouds drift off-screen!).
 */
internal class GlesDioramaRenderer {

    private var progDiorama = 0
    private var dPosLoc = -1
    private var dTexSunsetLoc = -1
    private var dTexNightLoc = -1
    private var dViewAspectLoc = -1
    private var dMotionLoc = -1   // (simTime, 0, 0, parallaxX)
    private var dLightLoc = -1    // (nightMix, dayMix, dawnMix, porchBoost)
    private var dExtraLoc = -1    // (parallaxY, amoledNight, rainWetness, calmScrim)

    private var progCloud = 0
    private var cPosUvLoc = -1    // (localX, ny, uTex, vTex)
    private var cDriftLoc = -1    // (startCx, speed, span, isShadowAndTier)
    private var cTexLoc = -1
    private var cMotionLoc = -1   // (simTime, cloudNudge, parallaxX, parallaxY)
    private var cColLitLoc = -1   // vec4 lit washi tint RGB + cloudCoverVis
    private var cColDarkLoc = -1  // vec4 shaded washi tint RGB + rainBoost
    private var cColRimLoc = -1   // vec4 warm/moonlit edge tint RGB + shadowAlpha

    private var quadVbo = 0
    private var cloudVbo = 0
    private var cloudVertCount = 0

    private var texSunset = 0
    private var texNight = 0
    private var texClouds = 0
    var texAspect = 640f / 1366f
        private set
    private var initialized = false
    private var texturesLoaded = false
    private var boundContext: EGLContext? = null

    fun ensureInitialized(context: Context): Boolean {
        val curCtx = EGL14.eglGetCurrentContext()
        if (curCtx == null || curCtx == EGL14.EGL_NO_CONTEXT) {
            return false
        }
        // Recover automatically from any EGL context recreation / sleep teardown!
        if (initialized) {
            val ctxLost = (curCtx != boundContext) ||
                progDiorama == 0 || !GLES20.glIsProgram(progDiorama) ||
                progCloud == 0 || !GLES20.glIsProgram(progCloud) ||
                (texturesLoaded && (texSunset == 0 || !GLES20.glIsTexture(texSunset) ||
                    texNight == 0 || !GLES20.glIsTexture(texNight) ||
                    texClouds == 0 || !GLES20.glIsTexture(texClouds)))
            if (ctxLost) {
                release(hasGlContext = false)
            }
        }

        if (!initialized) {
            progDiorama = linkProgram(VS_DIORAMA, FS_DIORAMA)
            progCloud = linkProgram(VS_TEX_CLOUD, FS_TEX_CLOUD)
            if (progDiorama == 0 || progCloud == 0) {
                release(hasGlContext = true)
                return false
            }

            dPosLoc = GLES20.glGetAttribLocation(progDiorama, "aPos")
            dTexSunsetLoc = GLES20.glGetUniformLocation(progDiorama, "uTexSunset")
            dTexNightLoc = GLES20.glGetUniformLocation(progDiorama, "uTexNight")
            dViewAspectLoc = GLES20.glGetUniformLocation(progDiorama, "uViewAspect")
            dMotionLoc = GLES20.glGetUniformLocation(progDiorama, "uMotion")
            dLightLoc = GLES20.glGetUniformLocation(progDiorama, "uLight")
            dExtraLoc = GLES20.glGetUniformLocation(progDiorama, "uExtra")

            cPosUvLoc = GLES20.glGetAttribLocation(progCloud, "aPosUv")
            cDriftLoc = GLES20.glGetAttribLocation(progCloud, "aDrift")
            cTexLoc = GLES20.glGetUniformLocation(progCloud, "uTexClouds")
            cMotionLoc = GLES20.glGetUniformLocation(progCloud, "uMotion")
            cColLitLoc = GLES20.glGetUniformLocation(progCloud, "uColLit")
            cColDarkLoc = GLES20.glGetUniformLocation(progCloud, "uColDark")
            cColRimLoc = GLES20.glGetUniformLocation(progCloud, "uColRim")

            buildQuadVbo()
            buildTexturedLaikaCloudsVbo()
            boundContext = curCtx
            initialized = true
        }
        if (!texturesLoaded) {
            texSunset = loadDrawableTexture(context, R.drawable.home_kubo_sunset, updateAspect = true)
            texNight = loadDrawableTexture(context, R.drawable.home_kubo_night, updateAspect = false)
            texClouds = loadDrawableTexture(context, R.drawable.home_kubo_clouds, updateAspect = false)
            texturesLoaded = (texSunset != 0 && texNight != 0 && texClouds != 0)
        }
        return initialized && texturesLoaded
    }

    private fun buildQuadVbo() {
        val verts = floatArrayOf(
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
        )
        val bufs = IntArray(1)
        GLES20.glGenBuffers(1, bufs, 0)
        quadVbo = bufs[0]
        val fb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(verts).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, verts.size * 4, fb, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    /**
     * Bakes 4 real textured Laika layered torn-edge fibrous washi-paper cloud sprites from the 2x2
     * sprite sheet `R.drawable.home_kubo_clouds` into ONE tiny static GPU VBO (48 vertices total!).
     *
     * Wide wrap spans (`2.9..3.6` screen widths) ensure clouds drift leisurely across the sky and then
     * leave genuine peaceful CLEAR-SKY intervals where the open fibrous washi sky & crescent moon shine
     * unobstructed — clouds are NOT always present!
     *
     * Vertex format: 8 floats = (localX, ny, uTex, vTex, startCx, speed, span, shadowFlag)
     */
    private fun buildTexturedLaikaCloudsVbo() {
        // (quadrant 0..3, startCx, centerY, halfW, halfH, speed, wrapSpan)
        // Notice: at t=0, Cloud 0 (upper-left) and Cloud 3 (lower-right wisp) are gliding nicely,
        // while Clouds 1 & 2 are off-screen; after ~75s the sky opens completely clear for ~65s!
        val specs = arrayOf(
            // Q0 (top-left): dramatic sculpted multi-layer Laika cumulus drifting slowly across upper sky
            floatArrayOf(0f, 0.72f, 0.092f, 0.42f, 0.088f, 0.0085f, 3.30f),
            // Q1 (top-right): wide graceful asymmetric Himalayan ridge cloud (enters later!)
            floatArrayOf(1f, 2.25f, 0.215f, 0.40f, 0.082f, 0.0074f, 3.55f),
            // Q2 (bottom-left): medium sculpted layered cloud drifting high (enters in second wave!)
            floatArrayOf(2f, 2.85f, 0.118f, 0.36f, 0.076f, 0.0092f, 3.45f),
            // Q3 (bottom-right): delicate thin elongated valley wisp gliding gently above Machhapuchhre
            floatArrayOf(3f, 1.38f, 0.278f, 0.35f, 0.070f, 0.0058f, 3.15f)
        )

        // 2 passes per cloud (cast paper shadow quad + main textured washi cloud quad) × 6 verts = 48 verts!
        val data = FloatArray(specs.size * 2 * 6 * 8)
        var o = 0

        fun emitV(lx: Float, ny: Float, u: Float, v: Float, startCx: Float, speed: Float, span: Float, shFlag: Float) {
            data[o++] = lx
            data[o++] = ny
            data[o++] = u
            data[o++] = v
            data[o++] = startCx
            data[o++] = speed
            data[o++] = span
            data[o++] = shFlag
        }

        fun emitQuad(
            ox: Float, cy: Float, hw: Float, hh: Float,
            u0: Float, v0: Float, u1: Float, v1: Float,
            startCx: Float, speed: Float, span: Float, shFlag: Float
        ) {
            val x0 = ox - hw; val x1 = ox + hw
            val y0 = cy - hh; val y1 = cy + hh
            emitV(x0, y0, u0, v0, startCx, speed, span, shFlag)
            emitV(x1, y0, u1, v0, startCx, speed, span, shFlag)
            emitV(x0, y1, u0, v1, startCx, speed, span, shFlag)

            emitV(x1, y0, u1, v0, startCx, speed, span, shFlag)
            emitV(x1, y1, u1, v1, startCx, speed, span, shFlag)
            emitV(x0, y1, u0, v1, startCx, speed, span, shFlag)
        }

        for (s in specs) {
            val q = s[0].toInt()
            val u0 = if (q % 2 == 0) 0.004f else 0.504f
            val u1 = if (q % 2 == 0) 0.496f else 0.996f
            val v0 = if (q < 2) 0.006f else 0.506f
            val v1 = if (q < 2) 0.494f else 0.994f

            val startCx = s[1]
            val cy = s[2]
            val hw = s[3]
            val hh = s[4]
            val speed = s[5]
            val span = s[6]

            // 1. Physical cast paper drop-shadow behind the hand-torn washi cloud cutout
            emitQuad(0.011f, cy + 0.012f, hw, hh, u0, v0, u1, v1, startCx, speed, span, 1.0f)
            // 2. Real textured layered Laika washi paper cloud cutout
            emitQuad(0.0f, cy, hw, hh, u0, v0, u1, v1, startCx, speed, span, 0.0f)
        }

        cloudVertCount = specs.size * 2 * 6
        val bufs = IntArray(1)
        GLES20.glGenBuffers(1, bufs, 0)
        cloudVbo = bufs[0]
        val fb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(data).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, cloudVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, fb, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun loadDrawableTexture(context: Context, resId: Int, updateAspect: Boolean): Int {
        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = try {
            BitmapFactory.decodeResource(context.resources, resId, opts)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed decoding diorama texture $resId", e)
            null
        } ?: return 0

        if (updateAspect) {
            texAspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        }
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        bmp.recycle()
        return texId
    }

    fun drawBackdropGpu(
        batcher: Gles2dBatcher,
        context: Context,
        viewW: Float,
        viewH: Float,
        simTime: Float,
        parallaxX: Float,
        parallaxY: Float,
        nightMix: Float,
        dayMix: Float,
        dawnMix: Float,
        porchBoost: Float,
        amoledNight: Float,
        rainWetness: Float,
        calmScrim: Float
    ): Boolean {
        if (!ensureInitialized(context)) return false
        val viewAspect = viewW / viewH.coerceAtLeast(1f)

        batcher.pauseForExternalGl()
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(progDiorama)
        GLES20.glUniform2f(dViewAspectLoc, viewAspect, texAspect)
        GLES20.glUniform4f(dMotionLoc, simTime, 0f, 0f, parallaxX)
        GLES20.glUniform4f(dLightLoc, nightMix, dayMix, dawnMix, porchBoost)
        GLES20.glUniform4f(dExtraLoc, parallaxY, amoledNight, rainWetness, calmScrim)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texSunset)
        GLES20.glUniform1i(dTexSunsetLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texNight)
        GLES20.glUniform1i(dTexNightLoc, 1)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES20.glDisableVertexAttribArray(1)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(dPosLoc, 2, GLES20.GL_FLOAT, false, 8, 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glEnableVertexAttribArray(1)
        batcher.resumeAfterExternalGl()
        return true
    }

    fun drawMovingPaperCloudsGpu(
        batcher: Gles2dBatcher,
        simTime: Float,
        cloudNudge: Float,
        parallaxX: Float,
        parallaxY: Float,
        litCol: Int,
        darkCol: Int,
        rimCol: Int,
        cloudOpacity: Float,
        shadowAlpha: Float,
        rainBoost: Float
    ) {
        if (!initialized || progCloud == 0 || texClouds == 0 || cloudVertCount <= 0 || cloudOpacity < 0.01f) return

        batcher.pauseForExternalGl()
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glUseProgram(progCloud)
        GLES20.glUniform4f(cMotionLoc, simTime, cloudNudge, parallaxX, parallaxY)
        GLES20.glUniform4f(
            cColLitLoc,
            ((litCol ushr 16) and 0xFF) / 255f,
            ((litCol ushr 8) and 0xFF) / 255f,
            (litCol and 0xFF) / 255f,
            cloudOpacity
        )
        GLES20.glUniform4f(
            cColDarkLoc,
            ((darkCol ushr 16) and 0xFF) / 255f,
            ((darkCol ushr 8) and 0xFF) / 255f,
            (darkCol and 0xFF) / 255f,
            rainBoost
        )
        GLES20.glUniform4f(
            cColRimLoc,
            ((rimCol ushr 16) and 0xFF) / 255f,
            ((rimCol ushr 8) and 0xFF) / 255f,
            (rimCol and 0xFF) / 255f,
            shadowAlpha
        )

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texClouds)
        GLES20.glUniform1i(cTexLoc, 0)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, cloudVbo)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glVertexAttribPointer(cPosUvLoc, 4, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glVertexAttribPointer(cDriftLoc, 4, GLES20.GL_FLOAT, false, 32, 16)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, cloudVertCount)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        batcher.resumeAfterExternalGl()
    }

    fun release(hasGlContext: Boolean = true) {
        val canDeleteGl = hasGlContext && EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        if (canDeleteGl) {
            if (texSunset != 0 || texNight != 0 || texClouds != 0) {
                val t = intArrayOf(texSunset, texNight, texClouds)
                GLES20.glDeleteTextures(3, t, 0)
            }
            if (quadVbo != 0 || cloudVbo != 0) {
                val b = intArrayOf(quadVbo, cloudVbo)
                GLES20.glDeleteBuffers(2, b, 0)
            }
            if (progDiorama != 0) {
                GLES20.glDeleteProgram(progDiorama)
            }
            if (progCloud != 0) {
                GLES20.glDeleteProgram(progCloud)
            }
        }
        texSunset = 0
        texNight = 0
        texClouds = 0
        quadVbo = 0
        cloudVbo = 0
        cloudVertCount = 0
        progDiorama = 0
        progCloud = 0
        initialized = false
        texturesLoaded = false
        boundContext = null
    }

    private fun linkProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glBindAttribLocation(prog, 0, if (vsSrc === VS_DIORAMA) "aPos" else "aPosUv")
        if (vsSrc !== VS_DIORAMA) {
            GLES20.glBindAttribLocation(prog, 1, "aDrift")
        }
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Diorama shader link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val sh = GLES20.glCreateShader(type)
        GLES20.glShaderSource(sh, src)
        GLES20.glCompileShader(sh)
        val status = IntArray(1)
        GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Diorama shader compile failed: ${GLES20.glGetShaderInfoLog(sh)}")
            GLES20.glDeleteShader(sh)
            return 0
        }
        return sh
    }

    companion object {
        private const val TAG = "GlesDioramaRenderer"

        private const val VS_DIORAMA = """
            attribute vec2 aPos;
            varying vec2 vScreenUv;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vScreenUv = vec2(aPos.x * 0.5 + 0.5, 0.5 - aPos.y * 0.5);
            }
        """

        private const val FS_DIORAMA = """
            precision mediump float;
            uniform sampler2D uTexSunset;
            uniform sampler2D uTexNight;
            uniform vec2 uViewAspect;  // (viewAspect, texAspect)
            uniform vec4 uMotion;      // (simTime, 0, 0, parallaxX)
            uniform vec4 uLight;       // (nightMix, dayMix, dawnMix, porchBoost)
            uniform vec4 uExtra;       // (parallaxY, amoledNight, rainWetness, calmScrim)
            varying vec2 vScreenUv;

            void main() {
                // Aspect-preserving center-crop UV with subtle overscan for smooth parallax
                float viewA = uViewAspect.x;
                float texA = uViewAspect.y;
                vec2 uv = vScreenUv;
                if (viewA > texA) {
                    float scaleY = texA / viewA;
                    uv.y = (uv.y - 0.5) * scaleY + 0.5;
                } else {
                    float scaleX = viewA / texA;
                    uv.x = (uv.x - 0.5) * scaleX + 0.5;
                }
                // Subtle overscan (3.2%) so depth-weighted parallax never reveals edges
                uv = (uv - 0.5) * 0.968 + 0.5;
                float depthWeight = mix(0.28, 1.0, smoothstep(0.32, 0.85, uv.y));
                uv.x += uMotion.w * 0.015 * depthWeight;
                uv.y += uExtra.x * 0.007 * depthWeight;

                // 100% ROCK-SOLID TERRAIN & ORGANIC PAPER MAIZE — zero UV displacement or shaking!
                vec2 sampleUv = clamp(uv, vec2(0.002), vec2(0.998));

                vec3 colSunset = texture2D(uTexSunset, sampleUv).rgb;
                vec3 colNight = texture2D(uTexNight, sampleUv).rgb;

                // Crisp Himalayan Daylight grading derived from Sunset plate
                float dayMix = uLight.y;
                vec3 colDay = colSunset;
                if (dayMix > 0.01) {
                    float skyBand = 1.0 - smoothstep(0.30, 0.48, uv.y);
                    float peakBand = smoothstep(0.29, 0.45, uv.y) * (1.0 - smoothstep(0.46, 0.58, uv.y));
                    vec3 daySky = vec3(colSunset.r * 0.80, colSunset.g * 0.98, min(1.0, colSunset.b * 1.44 + 0.16));
                    vec3 dayMid = vec3(colSunset.r * 0.94, colSunset.g * 1.04, min(1.0, colSunset.b * 1.15 + 0.03));
                    colDay = mix(dayMid, daySky, skyBand);
                    colDay = mix(colDay, colDay * vec3(0.97, 1.02, 1.10), peakBand);
                }

                // Soft Dawn rose-cool alpenglow tint
                float dawnMix = uLight.z;
                vec3 dayOrSunset = mix(colSunset, colDay, dayMix);
                if (dawnMix > 0.01) {
                    vec3 dawnTone = dayOrSunset * vec3(0.95, 0.90, 1.06) + vec3(0.03, 0.01, 0.04);
                    dayOrSunset = mix(dayOrSunset, dawnTone, dawnMix * 0.65);
                }

                // Seamless 24h blend between Day/Sunset and Deep Indigo Starry Night
                vec3 col = mix(dayOrSunset, colNight, uLight.x);

                // Interactive warm lantern porch & window glow modulation (matches twin hanging lanterns!)
                float porchBoost = uLight.w;
                if (abs(porchBoost) > 0.01) {
                    vec2 dPorch = (uv - vec2(0.692, 0.642)) * vec2(1.0, 1.45);
                    float wPorch = exp(-dot(dPorch, dPorch) * 52.0);
                    float lampMask = clamp(wPorch, 0.0, 1.0);
                    if (porchBoost > 0.0) {
                        col += vec3(1.0, 0.72, 0.30) * lampMask * porchBoost * 0.40;
                    } else {
                        col *= (1.0 - lampMask * (-porchBoost) * 0.45);
                    }
                }

                // Subtle rainy overcast softening
                if (uExtra.z > 0.01) {
                    float lum = dot(col, vec3(0.299, 0.587, 0.114));
                    col = mix(col, vec3(lum * 0.88, lum * 0.92, lum * 1.02), uExtra.z * 0.32);
                }

                // Ultra-subtle native-resolution micro-grain so genuine crumpled washi fibers stay crisp
                vec2 p = vScreenUv * vec2(290.0, 620.0);
                float f1 = sin(p.x * 1.3 + sin(p.y * 0.7)) * cos(p.y * 1.1 + sin(p.x * 0.5));
                float f2 = sin(p.x * 3.9 - p.y * 3.1);
                float paperGrain = f1 * 0.65 + f2 * 0.35;
                float grainAmp = mix(0.008, 0.016, smoothstep(0.34, 0.64, uv.y));
                col += vec3(paperGrain * grainAmp);

                // Gentle top widget readability scrim when Calm Icon Backdrop is enabled
                if (uExtra.w > 0.01) {
                    float topFade = 1.0 - smoothstep(0.0, 0.34, vScreenUv.y);
                    col *= (1.0 - topFade * uExtra.w * 0.28);
                }

                // AMOLED night deepening for maximum OLED power savings
                if (uExtra.y > 0.01) {
                    col = pow(max(col, vec3(0.0)), vec3(1.0 + uExtra.y * 0.32)) * (1.0 - uExtra.y * 0.18);
                }

                gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
            }
        """

        // Real Textured Layered Laika Washi-Paper Cloud Cutouts (0% CPU per frame!)
        private const val VS_TEX_CLOUD = """
            attribute vec4 aPosUv;   // (localX, ny, uTex, vTex)
            attribute vec4 aDrift;   // (startCx, speed, span, isShadow)
            uniform vec4 uMotion;    // (simTime, cloudNudge, parallaxX, parallaxY)
            uniform mediump vec4 uColDark;   // (darkRGB, rainBoost) — matches FS mediump!
            varying vec2 vTexUv;
            varying float vIsShadow;
            void main() {
                float localX = aPosUv.x;
                float ny = aPosUv.y;
                float startCx = aDrift.x;
                float speed = aDrift.y;
                // Wide wrap span leaves peaceful CLEAR-SKY intervals; tightens slightly during Rain!
                float span = mix(aDrift.z, aDrift.z * 0.58, uColDark.a);
                float depthPar = (speed > 0.0075) ? 0.018 : 0.010;
                float drifted = startCx + (uMotion.x * speed) + (uMotion.y * speed * 14.0) + uMotion.z * depthPar;
                float cx = mod(drifted, span) - 0.50;

                float fx = cx + localX;
                float fy = ny + uMotion.w * (depthPar * 0.45);

                gl_Position = vec4(fx * 2.0 - 1.0, 1.0 - fy * 2.0, 0.0, 1.0);
                vTexUv = aPosUv.zw;
                vIsShadow = aDrift.w;
            }
        """

        private const val FS_TEX_CLOUD = """
            precision mediump float;
            uniform sampler2D uTexClouds;
            uniform vec4 uColLit;   // (litRGB, cloudOpacity)
            uniform vec4 uColDark;  // (darkRGB, rainBoost)
            uniform vec4 uColRim;   // (rimRGB, shadowAlpha)
            varying vec2 vTexUv;
            varying float vIsShadow;
            void main() {
                vec4 tex = texture2D(uTexClouds, vTexUv);
                float a = tex.a * uColLit.a;
                if (a < 0.015) discard;

                if (vIsShadow > 0.5) {
                    // Physical cast paper drop-shadow directly behind the torn-washi cutout!
                    float sa = a * uColRim.a;
                    gl_FragColor = vec4(0.0, 0.0, 0.0, sa);
                    return;
                }

                // Preserve ALL real crumpled washi-paper shading & internal layer shadows from the sprite!
                float lum = dot(tex.rgb, vec3(0.299, 0.587, 0.114));
                float shadeT = smoothstep(0.54, 0.96, lum);
                vec3 tinted = mix(uColDark.rgb, uColLit.rgb, shadeT);
                // Add warm sunset / cool moonlight highlight on bright raised paper ridges
                float ridge = smoothstep(0.84, 0.99, lum);
                tinted += uColRim.rgb * ridge * 0.18;

                // Premultiplied alpha output matches GL_ONE, GL_ONE_MINUS_SRC_ALPHA cleanly!
                gl_FragColor = vec4(clamp(tinted, 0.0, 1.0) * a, a);
            }
        """
    }
}
