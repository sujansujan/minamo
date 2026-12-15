package com.example.koipond

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface

/**
 * Pure-Kotlin zero-JNI Paint facade (`MinamoPaint`).
 * Stores color, style, strokeWidth, textSize, and typeface in plain JVM fields so GLES frames
 * perform ZERO `libhwui.so` JNI calls (`nSetColor`/`nGetColor`/`nGetStyle`/`nGetStrokeWidth`),
 * while lazily syncing to an underlying `android.graphics.Paint` only for software Canvas fallback!
 */
class MinamoPaint(
    var style: Paint.Style = Paint.Style.FILL,
    var strokeCap: Paint.Cap = Paint.Cap.BUTT,
    var strokeJoin: Paint.Join = Paint.Join.MITER
) {
    var color: Int = 0xFF000000.toInt()
    var strokeWidth: Float = 1f
    var textSize: Float = 16f
    var typeface: Typeface? = null
    var isDither: Boolean = false

    val fontMetrics: Paint.FontMetrics
        get() = toNativePaint().fontMetrics

    fun measureText(text: String): Float = toNativePaint().measureText(text)

    var alpha: Int
        get() = (color ushr 24) and 0xFF
        set(value) {
            color = (color and 0x00FFFFFF) or ((value and 0xFF) shl 24)
        }

    private var nativePaint: Paint? = null

    internal fun toNativePaint(): Paint {
        var p = nativePaint
        if (p == null) {
            p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.fontFeatureSettings = "liga 0, calt 0"
            nativePaint = p
        }
        p.style = style
        p.color = color
        p.strokeWidth = strokeWidth
        p.strokeCap = strokeCap
        p.strokeJoin = strokeJoin
        p.textSize = textSize
        p.isDither = isDither
        if (p.typeface !== typeface) p.typeface = typeface
        return p
    }
}

/**
 * Zero-allocation dual-backend vector path (`MinamoPath`).
 * - Records `moveTo/lineTo/quadTo/cubicTo/close` into tiny flat primitive arrays (zero JNI during GLES frames!).
 * - Replays directly into [Gles2dBatcher] on the pure OpenGL ES 2.0 wallpaper path, or lazily into
 *   `android.graphics.Path` when baking static bitmaps or rendering software [MinamoPreviewView].
 */
class MinamoPath {
    private var opCap = 96
    private var coordCap = 384
    private var ops = ByteArray(opCap)
    private var coords = FloatArray(coordCap)
    private var opCount = 0
    private var coordCount = 0

    private var nativePath: Path? = null
    private var nativeDirty = false
    internal var version: Int = 0
        private set

    fun rewind() {
        opCount = 0
        coordCount = 0
        nativeDirty = true
        version++
    }

    fun reset() = rewind()

    private fun ensureOp(extraCoords: Int) {
        if (opCount >= opCap) {
            opCap *= 2
            ops = ops.copyOf(opCap)
        }
        if (coordCount + extraCoords > coordCap) {
            coordCap = (coordCap + extraCoords) * 2
            coords = coords.copyOf(coordCap)
        }
        nativeDirty = true
    }

    fun moveTo(x: Float, y: Float) {
        ensureOp(2)
        ops[opCount++] = OP_MOVE
        coords[coordCount++] = x
        coords[coordCount++] = y
    }

    fun lineTo(x: Float, y: Float) {
        ensureOp(2)
        ops[opCount++] = OP_LINE
        coords[coordCount++] = x
        coords[coordCount++] = y
    }

    fun quadTo(cx: Float, cy: Float, x: Float, y: Float) {
        ensureOp(4)
        ops[opCount++] = OP_QUAD
        coords[coordCount++] = cx
        coords[coordCount++] = cy
        coords[coordCount++] = x
        coords[coordCount++] = y
    }

    fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float) {
        ensureOp(6)
        ops[opCount++] = OP_CUBIC
        coords[coordCount++] = c1x
        coords[coordCount++] = c1y
        coords[coordCount++] = c2x
        coords[coordCount++] = c2y
        coords[coordCount++] = x
        coords[coordCount++] = y
    }

    fun close() {
        ensureOp(0)
        ops[opCount++] = OP_CLOSE
    }

    internal fun replayToGles(batcher: Gles2dBatcher) {
        batcher.beginPath()
        var ci = 0
        for (i in 0 until opCount) {
            when (ops[i]) {
                OP_MOVE -> {
                    batcher.moveTo(coords[ci], coords[ci + 1])
                    ci += 2
                }
                OP_LINE -> {
                    batcher.lineTo(coords[ci], coords[ci + 1])
                    ci += 2
                }
                OP_QUAD -> {
                    batcher.quadTo(coords[ci], coords[ci + 1], coords[ci + 2], coords[ci + 3])
                    ci += 4
                }
                OP_CUBIC -> {
                    batcher.cubicTo(
                        coords[ci], coords[ci + 1],
                        coords[ci + 2], coords[ci + 3],
                        coords[ci + 4], coords[ci + 5]
                    )
                    ci += 6
                }
                OP_CLOSE -> batcher.closePath()
            }
        }
    }

    internal fun toNativePath(): Path {
        var p = nativePath
        if (p == null) {
            p = Path()
            nativePath = p
            nativeDirty = true
        }
        if (nativeDirty) {
            p.rewind()
            var ci = 0
            for (i in 0 until opCount) {
                when (ops[i]) {
                    OP_MOVE -> { p.moveTo(coords[ci], coords[ci + 1]); ci += 2 }
                    OP_LINE -> { p.lineTo(coords[ci], coords[ci + 1]); ci += 2 }
                    OP_QUAD -> { p.quadTo(coords[ci], coords[ci + 1], coords[ci + 2], coords[ci + 3]); ci += 4 }
                    OP_CUBIC -> {
                        p.cubicTo(
                            coords[ci], coords[ci + 1],
                            coords[ci + 2], coords[ci + 3],
                            coords[ci + 4], coords[ci + 5]
                        )
                        ci += 6
                    }
                    OP_CLOSE -> p.close()
                }
            }
            nativeDirty = false
        }
        return p
    }

    companion object {
        private const val OP_MOVE: Byte = 1
        private const val OP_LINE: Byte = 2
        private const val OP_QUAD: Byte = 3
        private const val OP_CUBIC: Byte = 4
        private const val OP_CLOSE: Byte = 5
    }
}

/**
 * Dual-backend Canvas facade (`MinamoCanvas`):
 * - In **GLES mode** (`bindGles(batcher, w, h)`): Routes every draw call directly into [Gles2dBatcher]
 *   (pure OpenGL ES 2.0 native-resolution GPU triangles + analytic SDF AA + cached static textures — ZERO
 *   CPU software rasterization, ZERO `texSubImage2D` uploads, ZERO `HardwareRenderer`/`RenderThread`!).
 * - In **Software Canvas mode** (`bindCanvas(canvas)`): Forwards directly to `android.graphics.Canvas`
 *   (used for one-time static backdrop baking & interactive [MinamoPreviewView]).
 */
class MinamoCanvas {

    private var swCanvas: Canvas? = null
    private var gles: Gles2dBatcher? = null
    private var gles3dRef: Gles3dRenderer? = null
    private var glesW = 1080
    private var glesH = 2400

    // Static Bitmap -> GL Texture cache (8 slots, zero allocations; uploads static backdrops ONCE!)
    private val maxTexCache = 8
    private val cacheBmp = arrayOfNulls<Bitmap>(maxTexCache)
    private val cacheGenId = IntArray(maxTexCache)
    private val cacheTexId = IntArray(maxTexCache)
    private var cacheClipDepth = 0
    private val clipStackActive = BooleanArray(16)
    private var saveDepth = 0
    private var lastReplayedPath: MinamoPath? = null
    private var lastReplayedVer = -1
    private var transformVer = 0

    val width: Int
        get() = gles?.let { glesW } ?: (swCanvas?.width ?: 0)

    val height: Int
        get() = gles?.let { glesH } ?: (swCanvas?.height ?: 0)

    val isGlesBackend: Boolean
        get() = gles != null

    internal val glesBatcher: Gles2dBatcher?
        get() = gles

    internal val gles3d: Gles3dRenderer?
        get() = gles3dRef

    val isHardwareAccelerated: Boolean
        get() = if (gles != null) false else (swCanvas?.isHardwareAccelerated == true)

    fun bindCanvas(canvas: Canvas) {
        swCanvas = canvas
        gles = null
        gles3dRef = null
    }

    internal fun bindGles(batcher: Gles2dBatcher, renderer3d: Gles3dRenderer? = null, w: Int, h: Int) {
        gles = batcher
        gles3dRef = renderer3d
        swCanvas = null
        glesW = w.coerceAtLeast(1)
        glesH = h.coerceAtLeast(1)
        saveDepth = 0
        cacheClipDepth = 0
        lastReplayedPath = null
        lastReplayedVer = -1
        transformVer++
    }

    internal fun releaseGlTextures(batcher: Gles2dBatcher) {
        for (i in 0 until maxTexCache) {
            if (cacheTexId[i] != 0) {
                batcher.deleteTexture(cacheTexId[i])
                cacheTexId[i] = 0
            }
            cacheBmp[i] = null
            cacheGenId[i] = 0
        }
    }

    private fun resolveStaticTex(batcher: Gles2dBatcher, bmp: Bitmap): Int {
        if (bmp.isRecycled) return 0
        val gen = bmp.generationId
        var emptySlot = -1
        for (i in 0 until maxTexCache) {
            val cb = cacheBmp[i]
            if (cb === bmp) {
                if (cacheGenId[i] != gen || cacheTexId[i] == 0) {
                    cacheTexId[i] = batcher.uploadTexture(cacheTexId[i], bmp, recycleAfter = false)
                    cacheGenId[i] = gen
                }
                return cacheTexId[i]
            }
            if (cb == null || cb.isRecycled) {
                if (emptySlot < 0) emptySlot = i
            }
        }
        val slot = if (emptySlot >= 0) emptySlot else 0
        cacheBmp[slot] = bmp
        cacheGenId[slot] = gen
        cacheTexId[slot] = batcher.uploadTexture(cacheTexId[slot], bmp, recycleAfter = false)
        return cacheTexId[slot]
    }

    fun save() {
        val g = gles
        if (g != null) {
            g.save()
            if (saveDepth < clipStackActive.size) clipStackActive[saveDepth] = false
            saveDepth++
        } else {
            swCanvas?.save()
        }
    }

    fun restore() {
        val g = gles
        if (g != null) {
            if (saveDepth > 0) {
                saveDepth--
                if (saveDepth < clipStackActive.size && clipStackActive[saveDepth]) {
                    g.clearClipRect()
                    clipStackActive[saveDepth] = false
                }
            }
            g.restore()
            transformVer++
            lastReplayedPath = null
        } else {
            swCanvas?.restore()
        }
    }

    fun clipRect(left: Float, top: Float, right: Float, bottom: Float) {
        val g = gles
        if (g != null) {
            g.setClipRect(left, top, right, bottom)
            if (saveDepth > 0 && saveDepth - 1 < clipStackActive.size) {
                clipStackActive[saveDepth - 1] = true
            }
        } else {
            swCanvas?.clipRect(left, top, right, bottom)
        }
    }

    fun translate(dx: Float, dy: Float) {
        val g = gles
        if (g != null) { g.translate(dx, dy); transformVer++; lastReplayedPath = null } else swCanvas?.translate(dx, dy)
    }

    fun rotate(degrees: Float) {
        val g = gles
        if (g != null) { g.rotate(degrees); transformVer++; lastReplayedPath = null } else swCanvas?.rotate(degrees)
    }

    fun scale(sx: Float, sy: Float) {
        val g = gles
        if (g != null) { g.scale(sx, sy); transformVer++; lastReplayedPath = null } else swCanvas?.scale(sx, sy)
    }

    fun drawColor(color: Int) {
        val g = gles
        if (g != null) {
            g.fillRect(0f, 0f, glesW.toFloat(), glesH.toFloat(), color)
        } else {
            swCanvas?.drawColor(color)
        }
    }

    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        val g = gles
        if (g != null) {
            if (paint.style == Paint.Style.STROKE) {
                lastReplayedPath = null
                g.strokeRect(left, top, right, bottom, paint.strokeWidth, paint.color)
            } else {
                g.fillRect(left, top, right, bottom, paint.color)
            }
        } else {
            swCanvas?.drawRect(left, top, right, bottom, paint)
        }
    }

    fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, paint: Paint) {
        val g = gles
        if (g != null) {
            lastReplayedPath = null
            if (paint.style == Paint.Style.STROKE) {
                g.strokeRect(left, top, right, bottom, paint.strokeWidth, paint.color)
            } else {
                g.fillRoundRect(left, top, right, bottom, rx, ry, paint.color)
            }
        } else {
            swCanvas?.drawRoundRect(left, top, right, bottom, rx, ry, paint)
        }
    }

    fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) {
        val g = gles
        if (g != null) {
            if (paint.style == Paint.Style.STROKE) {
                lastReplayedPath = null
                g.strokeOval(cx - radius, cy - radius, cx + radius, cy + radius, paint.strokeWidth, paint.color)
            } else {
                g.fillCircle(cx, cy, radius, paint.color)
            }
        } else {
            swCanvas?.drawCircle(cx, cy, radius, paint)
        }
    }

    fun drawOval(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        val g = gles
        if (g != null) {
            if (paint.style == Paint.Style.STROKE) {
                lastReplayedPath = null
                g.strokeOval(left, top, right, bottom, paint.strokeWidth, paint.color)
            } else {
                g.fillOval(left, top, right, bottom, paint.color)
            }
        } else {
            swCanvas?.drawOval(left, top, right, bottom, paint)
        }
    }

    fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
        val g = gles
        if (g != null) {
            g.strokeLine(startX, startY, stopX, stopY, paint.strokeWidth, paint.color)
        } else {
            swCanvas?.drawLine(startX, startY, stopX, stopY, paint)
        }
    }

    fun drawRibbonStrip(ux: FloatArray, uy: FloatArray, lx: FloatArray, ly: FloatArray, count: Int, paint: Paint) {
        val g = gles
        if (g != null) {
            g.fillRibbonStrip(ux, uy, lx, ly, count, paint.color)
        }
    }

    fun drawRibbonStrip(ux: FloatArray, uy: FloatArray, lx: FloatArray, ly: FloatArray, count: Int, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            g.fillRibbonStrip(ux, uy, lx, ly, count, paint.color)
        }
    }

    fun drawTriangle(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            g.fillTriangle(x0, y0, x1, y1, x2, y2, paint.color)
        } else {
            val sc = swCanvas ?: return
            scratchTriPath.rewind()
            scratchTriPath.moveTo(x0, y0)
            scratchTriPath.lineTo(x1, y1)
            scratchTriPath.lineTo(x2, y2)
            scratchTriPath.close()
            sc.drawPath(scratchTriPath, paint.toNativePaint())
        }
    }

    fun drawTriangleColor(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, colorArgb: Int) {
        val g = gles
        if (g != null) {
            g.fillTriangle(x0, y0, x1, y1, x2, y2, colorArgb)
        } else {
            val sc = swCanvas ?: return
            scratchSwFill.color = colorArgb
            scratchTriPath.rewind()
            scratchTriPath.moveTo(x0, y0)
            scratchTriPath.lineTo(x1, y1)
            scratchTriPath.lineTo(x2, y2)
            scratchTriPath.close()
            sc.drawPath(scratchTriPath, scratchSwFill)
        }
    }

    fun drawQuadColor(
        x0: Float, y0: Float,
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        x3: Float, y3: Float,
        colorArgb: Int
    ) {
        val g = gles
        if (g != null) {
            g.fillQuad(x0, y0, x1, y1, x2, y2, x3, y3, colorArgb)
        } else {
            val sc = swCanvas ?: return
            scratchSwFill.color = colorArgb
            scratchTriPath.rewind()
            scratchTriPath.moveTo(x0, y0)
            scratchTriPath.lineTo(x1, y1)
            scratchTriPath.lineTo(x2, y2)
            scratchTriPath.lineTo(x3, y3)
            scratchTriPath.close()
            sc.drawPath(scratchTriPath, scratchSwFill)
        }
    }

    fun drawQuadGrad(
        x0: Float, y0: Float, c0: Int,
        x1: Float, y1: Float, c1: Int,
        x2: Float, y2: Float, c2: Int,
        x3: Float, y3: Float, c3: Int
    ) {
        val g = gles
        if (g != null) {
            g.fillQuadGrad(x0, y0, c0, x1, y1, c1, x2, y2, c2, x3, y3, c3)
        } else {
            val sc = swCanvas ?: return
            scratchSwFill.color = TimeOfDayPalette.lerpColor(
                TimeOfDayPalette.lerpColor(c0, c1, 0.5f),
                TimeOfDayPalette.lerpColor(c2, c3, 0.5f),
                0.5f
            )
            scratchTriPath.rewind()
            scratchTriPath.moveTo(x0, y0)
            scratchTriPath.lineTo(x1, y1)
            scratchTriPath.lineTo(x2, y2)
            scratchTriPath.lineTo(x3, y3)
            scratchTriPath.close()
            sc.drawPath(scratchTriPath, scratchSwFill)
        }
    }

    fun drawLineColor(x0: Float, y0: Float, x1: Float, y1: Float, strokeW: Float, colorArgb: Int) {
        val g = gles
        if (g != null) {
            g.strokeLine(x0, y0, x1, y1, strokeW, colorArgb)
        } else {
            val sc = swCanvas ?: return
            scratchSwStroke.color = colorArgb
            scratchSwStroke.strokeWidth = strokeW
            sc.drawLine(x0, y0, x1, y1, scratchSwStroke)
        }
    }

    fun drawCircleColor(cx: Float, cy: Float, radius: Float, colorArgb: Int) {
        val g = gles
        if (g != null) {
            g.fillCircle(cx, cy, radius, colorArgb)
        } else {
            val sc = swCanvas ?: return
            scratchSwFill.color = colorArgb
            sc.drawCircle(cx, cy, radius, scratchSwFill)
        }
    }

    private val scratchTriPath = Path()
    private val scratchSwFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val scratchSwStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    // Zero-JNI MinamoPaint overloads (0 libhwui.so transitions per draw call!)
    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            if (paint.style == Paint.Style.STROKE) {
                lastReplayedPath = null
                g.strokeRect(left, top, right, bottom, paint.strokeWidth, paint.color)
            } else {
                g.fillRect(left, top, right, bottom, paint.color)
            }
        } else {
            swCanvas?.drawRect(left, top, right, bottom, paint.toNativePaint())
        }
    }

    fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            lastReplayedPath = null
            if (paint.style == Paint.Style.STROKE) {
                g.strokeRect(left, top, right, bottom, paint.strokeWidth, paint.color)
            } else {
                g.fillRoundRect(left, top, right, bottom, rx, ry, paint.color)
            }
        } else {
            swCanvas?.drawRoundRect(left, top, right, bottom, rx, ry, paint.toNativePaint())
        }
    }

    fun drawCircle(cx: Float, cy: Float, radius: Float, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            if (paint.style == Paint.Style.STROKE) {
                lastReplayedPath = null
                g.strokeOval(cx - radius, cy - radius, cx + radius, cy + radius, paint.strokeWidth, paint.color)
            } else {
                g.fillCircle(cx, cy, radius, paint.color)
            }
        } else {
            swCanvas?.drawCircle(cx, cy, radius, paint.toNativePaint())
        }
    }

    fun drawOval(left: Float, top: Float, right: Float, bottom: Float, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            if (paint.style == Paint.Style.STROKE) {
                lastReplayedPath = null
                g.strokeOval(left, top, right, bottom, paint.strokeWidth, paint.color)
            } else {
                g.fillOval(left, top, right, bottom, paint.color)
            }
        } else {
            swCanvas?.drawOval(left, top, right, bottom, paint.toNativePaint())
        }
    }

    fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            g.strokeLine(startX, startY, stopX, stopY, paint.strokeWidth, paint.color)
        } else {
            swCanvas?.drawLine(startX, startY, stopX, stopY, paint.toNativePaint())
        }
    }

    fun drawPath(path: MinamoPath, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            if (lastReplayedPath !== path || lastReplayedVer != path.version) {
                path.replayToGles(g)
                lastReplayedPath = path
                lastReplayedVer = path.version
            }
            if (paint.style == Paint.Style.STROKE) {
                g.strokePath(paint.strokeWidth, paint.color)
            } else {
                g.fillPath(paint.color)
            }
        } else {
            swCanvas?.drawPath(path.toNativePath(), paint.toNativePaint())
        }
    }

    fun drawText(text: CharArray, index: Int, count: Int, x: Float, y: Float, paint: MinamoPaint) {
        val g = gles
        if (g != null) {
            if (count > 0 && index in text.indices) {
                g.drawAsciiGlyph(text[index], x, y, paint.textSize, paint.color, paint.typeface ?: Typeface.MONOSPACE)
            }
        } else {
            swCanvas?.drawText(text, index, count, x, y, paint.toNativePaint())
        }
    }

    fun drawGlyph(ch: Char, x: Float, y: Float, textSizePx: Float, colorArgb: Int, typeface: Typeface?, fallbackPaint: Paint? = null) {
        val g = gles
        if (g != null) {
            g.drawAsciiGlyph(ch, x, y, textSizePx, colorArgb, typeface ?: Typeface.MONOSPACE)
        } else if (fallbackPaint != null) {
            fallbackPaint.color = colorArgb
            fallbackPaint.textSize = textSizePx
            singleGlyphBuf[0] = ch
            swCanvas?.drawText(singleGlyphBuf, 0, 1, x, y, fallbackPaint)
        }
    }

    private val singleGlyphBuf = CharArray(1)

    fun drawPath(path: MinamoPath, paint: Paint) {
        val g = gles
        if (g != null) {
            // Skip redundant Bezier flattening when fillPaint + strokePaint draw the exact same path back-to-back!
            if (lastReplayedPath !== path || lastReplayedVer != path.version) {
                path.replayToGles(g)
                lastReplayedPath = path
                lastReplayedVer = path.version
            }
            if (paint.style == Paint.Style.STROKE) {
                g.strokePath(paint.strokeWidth, paint.color)
            } else {
                g.fillPath(paint.color)
            }
        } else {
            swCanvas?.drawPath(path.toNativePath(), paint)
        }
    }

    fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?) {
        val g = gles
        if (g != null) {
            val texId = resolveStaticTex(g, bitmap)
            if (texId != 0) {
                g.drawTexturedQuad(texId, left, top, left + bitmap.width.toFloat(), top + bitmap.height.toFloat())
            }
        } else {
            swCanvas?.drawBitmap(bitmap, left, top, paint)
        }
    }

    fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
        val g = gles
        if (g != null) {
            val texId = resolveStaticTex(g, bitmap)
            if (texId != 0) {
                val isOpaqueFull = (bitmap.config == Bitmap.Config.RGB_565 && !bitmap.hasAlpha())
                if (src != null && bitmap.width > 0 && bitmap.height > 0) {
                    val invW = 1f / bitmap.width.toFloat()
                    val invH = 1f / bitmap.height.toFloat()
                    g.drawTexturedQuad(
                        texId, dst.left, dst.top, dst.right, dst.bottom,
                        src.left * invW, src.top * invH, src.right * invW, src.bottom * invH,
                        opaqueFastPath = isOpaqueFull
                    )
                } else {
                    g.drawTexturedQuad(texId, dst.left, dst.top, dst.right, dst.bottom, opaqueFastPath = isOpaqueFull)
                }
            }
        } else {
            swCanvas?.drawBitmap(bitmap, src, dst, paint)
        }
    }

    fun drawText(text: CharArray, index: Int, count: Int, x: Float, y: Float, paint: Paint) {
        val g = gles
        if (g != null) {
            if (count > 0 && index in text.indices) {
                g.drawAsciiGlyph(text[index], x, y, paint.textSize, paint.color, paint.typeface ?: Typeface.MONOSPACE)
            }
        } else {
            swCanvas?.drawText(text, index, count, x, y, paint)
        }
    }
}
