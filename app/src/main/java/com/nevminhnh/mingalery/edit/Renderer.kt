package com.nevminhnh.mingalery.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

object Renderer {

    /** Decodes [uri] (EXIF rotation applied) as a mutable ARGB bitmap no larger than [maxDim]. */
    fun decode(ctx: Context, uri: Uri, maxDim: Int = Int.MAX_VALUE): Bitmap {
        val source = ImageDecoder.createSource(ctx.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.isMutableRequired = true
            val w = info.size.width
            val h = info.size.height
            val longest = max(w, h)
            if (longest > maxDim) {
                val s = maxDim.toFloat() / longest
                d.setTargetSize((w * s).roundToInt().coerceAtLeast(1), (h * s).roundToInt().coerceAtLeast(1))
            }
        }.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, true) }
    }

    fun decodeFile(path: String, maxDim: Int = Int.MAX_VALUE): Bitmap {
        val source = ImageDecoder.createSource(File(path))
        return ImageDecoder.decodeBitmap(source) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.isMutableRequired = true
            val longest = max(info.size.width, info.size.height)
            if (longest > maxDim) {
                val s = maxDim.toFloat() / longest
                d.setTargetSize((info.size.width * s).roundToInt(), (info.size.height * s).roundToInt())
            }
        }
    }

    // ------------------------------------------------------------ geometry

    /** Rotation, flip and straighten; crops too when [applyCrop]. */
    fun geometry(src: Bitmap, s: EditState, applyCrop: Boolean = true): Bitmap {
        if (!s.hasGeometry) return src
        val quarter = ((s.rotation % 360) + 360) % 360
        val w = if (quarter % 180 == 0) src.width else src.height
        val h = if (quarter % 180 == 0) src.height else src.width
        val rad = Math.toRadians(s.straighten.toDouble())
        // Zoom in just enough that straightening leaves no empty corners.
        val cover = (abs(cos(rad)) + abs(sin(rad)) * max(w.toDouble() / h, h.toDouble() / w)).toFloat()
        val m = Matrix().apply {
            postTranslate(-src.width / 2f, -src.height / 2f)
            if (s.flipH) postScale(-1f, 1f)
            postRotate(quarter + s.straighten)
            postScale(cover, cover)
            postTranslate(w / 2f, h / 2f)
        }
        val rotated = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(rotated).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        if (!applyCrop) return rotated
        val c = s.crop
        val x0 = (c[0] * w).roundToInt().coerceIn(0, w - 1)
        val y0 = (c[1] * h).roundToInt().coerceIn(0, h - 1)
        val x1 = (c[2] * w).roundToInt().coerceIn(x0 + 1, w)
        val y1 = (c[3] * h).roundToInt().coerceIn(y0 + 1, h)
        if (x0 == 0 && y0 == 0 && x1 == w && y1 == h) return rotated
        return Bitmap.createBitmap(rotated, x0, y0, x1 - x0, y1 - y0).let {
            if (it.isMutable) it else it.copy(Bitmap.Config.ARGB_8888, true)
        }
    }

    // ------------------------------------------------------------ colour

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** Blur by shrinking and enlarging: cheap, and good enough for masks and backgrounds. */
    fun softBlur(src: Bitmap, factor: Int): Bitmap {
        val small = Bitmap.createScaledBitmap(src, max(1, src.width / factor), max(1, src.height / factor), true)
        val smaller = Bitmap.createScaledBitmap(small, max(1, small.width / 2), max(1, small.height / 2), true)
        val back = Bitmap.createScaledBitmap(smaller, small.width, small.height, true)
        return Bitmap.createScaledBitmap(back, src.width, src.height, true)
    }

    /** Applies [adj] in place, in horizontal bands spread over the CPU cores. */
    suspend fun color(bmp: Bitmap, adj: Map<String, Float>) = withContext(Dispatchers.Default) {
        fun a(k: String) = adj[k] ?: 0f
        val exp = 2f.pow(a(Adj.EXPOSURE) * 1.5f)
        val bri = a(Adj.BRIGHTNESS) * 0.2f
        val con = 1f + a(Adj.CONTRAST) * 0.8f
        val hl = a(Adj.HIGHLIGHTS) * 0.35f
        val sh = a(Adj.SHADOWS) * 0.35f
        val sat = 1f + a(Adj.SATURATION)
        val vib = a(Adj.VIBRANCE)
        val warm = a(Adj.WARMTH) * 0.08f
        val tint = a(Adj.TINT) * 0.06f
        val fade = max(0f, a(Adj.FADE))
        val vig = a(Adj.VIGNETTE) * 0.6f
        val grain = max(0f, a(Adj.GRAIN)) * 0.12f
        val sharp = a(Adj.SHARPNESS) * 1.2f
        if (adj.values.all { it == 0f }) return@withContext

        val w = bmp.width
        val h = bmp.height
        val blurred = if (sharp != 0f) softBlur(bmp, 2) else null
        val cx = w / 2f
        val cy = h / 2f
        val band = 128
        coroutineScope {
            (0 until h step band).map { y0 ->
                async {
                    val rows = min(band, h - y0)
                    val px = IntArray(w * rows)
                    bmp.getPixels(px, 0, w, 0, y0, w, rows)
                    val bl = blurred?.let { IntArray(w * rows).also { b -> it.getPixels(b, 0, w, 0, y0, w, rows) } }
                    for (i in px.indices) {
                        val c = px[i]
                        var r = (c shr 16 and 255) / 255f
                        var g = (c shr 8 and 255) / 255f
                        var b = (c and 255) / 255f
                        if (bl != null) {
                            val d = bl[i]
                            r += sharp * (r - (d shr 16 and 255) / 255f)
                            g += sharp * (g - (d shr 8 and 255) / 255f)
                            b += sharp * (b - (d and 255) / 255f)
                        }
                        r *= exp; g *= exp; b *= exp
                        r += bri; g += bri; b += bri
                        r = (r - 0.5f) * con + 0.5f
                        g = (g - 0.5f) * con + 0.5f
                        b = (b - 0.5f) * con + 0.5f
                        var l = 0.299f * r + 0.587f * g + 0.114f * b
                        if (sh != 0f || hl != 0f) {
                            val d = sh * (1f - smooth(0f, 0.6f, l)) + hl * smooth(0.4f, 1f, l)
                            r += d; g += d; b += d
                        }
                        r += warm + tint * 0.3f; g -= tint; b += -warm + tint * 0.3f
                        l = 0.299f * r + 0.587f * g + 0.114f * b
                        var k = sat
                        if (vib != 0f) {
                            val chroma = max(r, max(g, b)) - min(r, min(g, b))
                            k *= 1f + vib * (1f - chroma.coerceIn(0f, 1f))
                        }
                        r = l + (r - l) * k; g = l + (g - l) * k; b = l + (b - l) * k
                        if (fade > 0f) {
                            r = r * (1f - 0.25f * fade) + 0.12f * fade
                            g = g * (1f - 0.25f * fade) + 0.12f * fade
                            b = b * (1f - 0.25f * fade) + 0.12f * fade
                        }
                        if (vig != 0f || grain > 0f) {
                            val x = i % w
                            val y = y0 + i / w
                            if (vig != 0f) {
                                val dx = (x - cx) / cx
                                val dy = (y - cy) / cy
                                val m = 1f - vig * smooth(0.35f, 1.4f, dx * dx + dy * dy)
                                r *= m; g *= m; b *= m
                            }
                            if (grain > 0f) {
                                var hsh = x * 374761393 + y * 668265263
                                hsh = (hsh xor (hsh ushr 13)) * 1274126177
                                val n = ((hsh ushr 16 and 255) / 255f - 0.5f) * grain
                                r += n; g += n; b += n
                            }
                        }
                        px[i] = (c and -0x1000000) or
                            ((r.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 16) or
                            ((g.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 8) or
                            (b.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    }
                    synchronized(bmp) { bmp.setPixels(px, 0, w, 0, y0, w, rows) }
                }
            }.awaitAll()
        }
    }

    // ------------------------------------------------------------ strokes, text, frame

    private fun path(points: List<Pair<Float, Float>>, w: Int, h: Int) = Path().apply {
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * w, y * h) else lineTo(x * w, y * h) }
        if (points.size == 1) lineTo(points[0].first * w + 0.1f, points[0].second * h)
    }

    fun strokes(bmp: Bitmap, strokes: List<Stroke>) {
        if (strokes.isEmpty()) return
        val w = bmp.width
        val h = bmp.height
        val dim = min(w, h)
        val canvas = Canvas(bmp)
        var mosaic: Bitmap? = null
        var blur: Bitmap? = null
        for (s in strokes) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = s.width * dim
            }
            when (s.kind) {
                StrokeKind.PEN -> p.color = s.color
                StrokeKind.MARKER -> { p.color = s.color; p.alpha = 110; p.strokeCap = Paint.Cap.SQUARE }
                StrokeKind.MOSAIC -> {
                    val m = mosaic ?: run {
                        val block = max(6, dim / 55)
                        val small = Bitmap.createScaledBitmap(bmp, max(1, w / block), max(1, h / block), false)
                        Bitmap.createScaledBitmap(small, w, h, false)
                    }.also { mosaic = it }
                    p.shader = BitmapShader(m, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
                StrokeKind.BLUR -> {
                    val b = blur ?: softBlur(bmp, 24).also { blur = it }
                    p.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
            }
            canvas.drawPath(path(s.points, w, h), p)
        }
    }

    fun texts(bmp: Bitmap, texts: List<TextItem>) {
        if (texts.isEmpty()) return
        val canvas = Canvas(bmp)
        for (t in texts) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = t.color
                textSize = t.size * bmp.height
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            val x = t.x * bmp.width
            val y = t.y * bmp.height - (p.descent() + p.ascent()) / 2
            if (t.background) {
                val tw = p.measureText(t.text)
                val pad = p.textSize * 0.3f
                val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (luma(t.color) > 0.5f) 0xCC000000.toInt() else 0xE6FFFFFF.toInt()
                }
                canvas.drawRoundRect(
                    RectF(x - tw / 2 - pad, t.y * bmp.height - p.textSize * 0.6f - pad / 2, x + tw / 2 + pad, t.y * bmp.height + p.textSize * 0.6f + pad / 2),
                    pad, pad, bg,
                )
            }
            canvas.drawText(t.text, x, y, p)
        }
    }

    private fun luma(c: Int) = (0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)) / 255f

    fun frame(bmp: Bitmap, frame: Frame, info: String?): Bitmap {
        if (frame == Frame.NONE) return bmp
        val dim = min(bmp.width, bmp.height)
        val pad = (dim * 0.04f).roundToInt()
        return when (frame) {
            Frame.WHITE, Frame.BLACK -> {
                val out = Bitmap.createBitmap(bmp.width + 2 * pad, bmp.height + 2 * pad, Bitmap.Config.ARGB_8888)
                Canvas(out).apply {
                    drawColor(if (frame == Frame.WHITE) 0xFFFFFFFF.toInt() else 0xFF000000.toInt())
                    drawBitmap(bmp, pad.toFloat(), pad.toFloat(), null)
                }
                out
            }
            Frame.BLUR -> {
                val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                val bg = softBlur(bmp, 32)
                Canvas(out).apply {
                    drawBitmap(bg, 0f, 0f, null)
                    drawColor(0x33000000)
                    val inset = RectF(bmp.width * 0.07f, bmp.height * 0.07f, bmp.width * 0.93f, bmp.height * 0.93f)
                    drawBitmap(bmp, null, inset, Paint(Paint.FILTER_BITMAP_FLAG))
                }
                out
            }
            Frame.INFO -> {
                val strip = (dim * 0.11f).roundToInt()
                val side = (dim * 0.025f).roundToInt()
                val out = Bitmap.createBitmap(bmp.width + 2 * side, bmp.height + side + strip, Bitmap.Config.ARGB_8888)
                Canvas(out).apply {
                    drawColor(0xFFFFFFFF.toInt())
                    drawBitmap(bmp, side.toFloat(), side.toFloat(), null)
                    val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF111111.toInt(); textSize = strip * 0.3f; isFakeBoldText = true }
                    val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF777777.toInt(); textSize = strip * 0.22f }
                    val lines = (info ?: "MinGalery").split("\n")
                    val baseY = bmp.height + side + strip * 0.45f
                    drawText(lines[0], side * 1.5f, baseY, big)
                    if (lines.size > 1) drawText(lines[1], side * 1.5f, baseY + strip * 0.32f, small)
                    small.textAlign = Paint.Align.RIGHT
                    drawText("MinGalery", out.width - side * 1.5f, baseY, small)
                }
                out
            }
            Frame.NONE -> bmp
        }
    }

    /** Full pipeline. [base] is not modified. */
    suspend fun render(base: Bitmap, s: EditState, info: String?): Bitmap = withContext(Dispatchers.Default) {
        var bmp = geometry(base, s)
        if (bmp === base) bmp = base.copy(Bitmap.Config.ARGB_8888, true)
        color(bmp, Filters.combined(s))
        strokes(bmp, s.strokes)
        texts(bmp, s.texts)
        frame(bmp, s.frame, info)
    }
}
