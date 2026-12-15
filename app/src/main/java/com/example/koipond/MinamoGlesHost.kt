package com.example.koipond

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.util.Log
import android.view.Surface

/**
 * Lightweight, leak-free EGL14 / OpenGL ES 2.0 surface host for `minamo` live wallpaper.
 * - On-chip 16-bit tile depth buffer (0 DRAM bandwidth on Mali TBDR when cleared per frame) for
 *   hardware Z-buffered 3D GPU fish skinning & inverted-hull silhouettes.
 * - Full `destroy()` releases every EGL & GL resource cleanly (0.0 MB Graphics RAM when hidden).
 */
internal class MinamoGlesHost {

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var eglConfig: EGLConfig? = null
    private var attachedSurface: Surface? = null

    var hasDepthBuffer: Boolean = false
        private set

    val isReady: Boolean
        get() = eglDisplay != EGL14.EGL_NO_DISPLAY &&
            eglContext != EGL14.EGL_NO_CONTEXT &&
            eglSurface != EGL14.EGL_NO_SURFACE

    fun ensureReady(surface: Surface?): Boolean {
        if (surface == null || !surface.isValid) return false

        if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
            val disp = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (disp == EGL14.EGL_NO_DISPLAY) {
                Log.w(TAG, "eglGetDisplay failed")
                return false
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(disp, version, 0, version, 1)) {
                Log.w(TAG, "eglInitialize failed")
                return false
            }

            // Prefer opaque RGBX_8888 + 16-bit tile depth buffer (0 DRAM cost on Mali TBDR!)
            val opaqueDepthAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 0,
                EGL14.EGL_DEPTH_SIZE, 16,
                EGL14.EGL_STENCIL_SIZE, 0,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE
            )
            val rgbaDepthAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16,
                EGL14.EGL_STENCIL_SIZE, 0,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE
            )
            val fallbackNoDepthAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 0,
                EGL14.EGL_STENCIL_SIZE, 0,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            hasDepthBuffer = true
            val okCfg = (EGL14.eglChooseConfig(disp, opaqueDepthAttribs, 0, configs, 0, 1, numConfigs, 0) &&
                numConfigs[0] > 0 && configs[0] != null) ||
                (EGL14.eglChooseConfig(disp, rgbaDepthAttribs, 0, configs, 0, 1, numConfigs, 0) &&
                    numConfigs[0] > 0 && configs[0] != null)
            if (!okCfg) {
                hasDepthBuffer = false
                if (!EGL14.eglChooseConfig(disp, fallbackNoDepthAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                    numConfigs[0] <= 0 || configs[0] == null
                ) {
                    Log.w(TAG, "eglChooseConfig failed")
                    EGL14.eglTerminate(disp)
                    return false
                }
            }
            val ctxAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            val ctx = EGL14.eglCreateContext(disp, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) {
                Log.w(TAG, "eglCreateContext failed")
                EGL14.eglTerminate(disp)
                return false
            }
            eglDisplay = disp
            eglConfig = configs[0]
            eglContext = ctx
        }

        if (eglSurface == EGL14.EGL_NO_SURFACE || attachedSurface !== surface) {
            detachSurfaceOnly()
            val cfg = eglConfig ?: return false
            val surfAttribs = intArrayOf(EGL14.EGL_NONE)
            val eSurf = try {
                EGL14.eglCreateWindowSurface(eglDisplay, cfg, surface, surfAttribs, 0)
            } catch (t: Throwable) {
                Log.w(TAG, "eglCreateWindowSurface threw", t)
                EGL14.EGL_NO_SURFACE
            }
            if (eSurf == null || eSurf == EGL14.EGL_NO_SURFACE) {
                Log.w(TAG, "eglCreateWindowSurface failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
                return false
            }
            eglSurface = eSurf
            attachedSurface = surface
            if (!makeCurrent()) {
                detachSurfaceOnly()
                return false
            }
            EGL14.eglSwapInterval(eglDisplay, 0)
        } else {
            if (!makeCurrent()) return false
        }
        return true
    }

    fun makeCurrent(): Boolean {
        if (!isReady) return false
        if (EGL14.eglGetCurrentContext() == eglContext &&
            EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW) == eglSurface
        ) {
            return true
        }
        return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
    }

    @Suppress("UNUSED_PARAMETER")
    fun swapBuffers(dmgX: Int = 0, dmgY: Int = 0, dmgW: Int = 0, dmgH: Int = 0): Boolean {
        if (!isReady) return false
        val ok = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        if (!ok) {
            val err = EGL14.eglGetError()
            if (err == EGL14.EGL_BAD_SURFACE || err == EGL14.EGL_CONTEXT_LOST) {
                Log.w(TAG, "eglSwapBuffers lost surface/context: 0x${Integer.toHexString(err)}")
            }
        }
        return ok
    }

    fun detachSurfaceOnly() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            try {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
            } catch (_: Throwable) {}
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                try {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                } catch (_: Throwable) {}
            }
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        attachedSurface = null
    }

    fun destroy(onBeforeContextDestroy: (() -> Unit)? = null) {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            if (isReady && onBeforeContextDestroy != null) {
                if (makeCurrent()) {
                    try {
                        onBeforeContextDestroy()
                    } catch (_: Throwable) {}
                }
            }
            try {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
            } catch (_: Throwable) {}
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                try {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                } catch (_: Throwable) {}
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                try {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                } catch (_: Throwable) {}
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            try {
                EGL14.eglTerminate(eglDisplay)
            } catch (_: Throwable) {}
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglConfig = null
        attachedSurface = null
        GLES20.glGetError()
    }

    companion object {
        private const val TAG = "MinamoGlesHost"
    }
}
