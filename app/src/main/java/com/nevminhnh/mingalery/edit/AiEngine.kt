package com.nevminhnh.mingalery.edit

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * On-device AI. Models ship inside the APK (assets/models) and run with ONNX Runtime
 * (XNNPACK on the CPU cores); person masks come from ML Kit. Nothing leaves the phone.
 * Sessions load on first use and are released when the editor closes.
 */
object AiEngine {
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private val sessions = HashMap<String, OrtSession>()

    private fun session(ctx: Context, name: String): OrtSession = synchronized(sessions) {
        sessions.getOrPut(name) {
            val file = File(ctx.noBackupFilesDir, "models/$name").apply { parentFile?.mkdirs() }
            if (!file.exists() || file.length() == 0L) {
                ctx.assets.open("models/$name").use { i -> file.outputStream().use { i.copyTo(it) } }
            }
            val opts = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(4)
                runCatching { addXnnpack(mapOf("intra_op_num_threads" to "4")) }
            }
            env.createSession(file.absolutePath, opts)
        }
    }

    fun release() = synchronized(sessions) {
        sessions.values.forEach { runCatching { it.close() } }
        sessions.clear()
    }

    // ------------------------------------------------------------ helpers

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    /** Float mask (0..1, w*h) as a grey bitmap, scaled to [w]×[h] with filtering. */
    fun scaleMask(mask: FloatArray, mw: Int, mh: Int, w: Int, h: Int): FloatArray {
        if (mw == w && mh == h) return mask
        val px = IntArray(mw * mh) { val v = (mask[it].coerceIn(0f, 1f) * 255).toInt(); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        val small = Bitmap.createBitmap(px, mw, mh, Bitmap.Config.ARGB_8888)
        val big = Bitmap.createScaledBitmap(small, w, h, true)
        val out = pixels(big)
        return FloatArray(w * h) { (out[it] and 255) / 255f }
    }

    // ------------------------------------------------------------ person mask (ML Kit)

    data class Mask(val data: FloatArray, val w: Int, val h: Int)

    suspend fun personMask(bmp: Bitmap): Mask {
        val client = Segmentation.getClient(
            SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build(),
        )
        try {
            val m = suspendCancellableCoroutine { cont ->
                client.process(InputImage.fromBitmap(bmp, 0))
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            val buf: ByteBuffer = m.buffer
            buf.rewind()
            val fb = buf.order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
            val data = FloatArray(m.width * m.height) { fb.get() }
            return Mask(data, m.width, m.height)
        } finally {
            client.close()
        }
    }

    // ------------------------------------------------------------ depth (Depth Anything V2 Small)

    /** Relative depth, 0 = far, 1 = near, at [bmp]'s size. */
    suspend fun depth(ctx: Context, bmp: Bitmap): FloatArray = withContext(Dispatchers.Default) {
        val s = session(ctx, "depth.onnx")
        val k = 518f / max(bmp.width, bmp.height)
        val iw = max(14, ((bmp.width * k) / 14).roundToInt() * 14)
        val ih = max(14, ((bmp.height * k) / 14).roundToInt() * 14)
        val small = Bitmap.createScaledBitmap(bmp, iw, ih, true)
        val px = pixels(small)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        val input = FloatArray(3 * iw * ih)
        val plane = iw * ih
        for (i in 0 until plane) {
            val c = px[i]
            input[i] = ((c shr 16 and 255) / 255f - mean[0]) / std[0]
            input[plane + i] = ((c shr 8 and 255) / 255f - mean[1]) / std[1]
            input[2 * plane + i] = ((c and 255) / 255f - mean[2]) / std[2]
        }
        val out = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, ih.toLong(), iw.toLong())).use { t ->
            s.run(mapOf("pixel_values" to t)).use { r ->
                val o = r[0] as OnnxTensor
                val fb = o.floatBuffer
                FloatArray(fb.remaining()).also { fb.get(it) }
            }
        }
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (v in out) { lo = min(lo, v); hi = max(hi, v) }
        val range = (hi - lo).takeIf { it > 1e-6f } ?: 1f
        for (i in out.indices) out[i] = (out[i] - lo) / range
        scaleMask(out, iw, ih, bmp.width, bmp.height)
    }

    // ------------------------------------------------------------ object eraser (MI-GAN)

    /** Strokes (normalised) → hole mask at [w]×[h]; true = erase. */
    fun strokeMask(strokes: List<Stroke>, w: Int, h: Int): Bitmap {
        val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(m)
        c.drawColor(0xFF000000.toInt())
        val dim = min(w, h)
        for (s in strokes) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                color = 0xFFFFFFFF.toInt(); strokeWidth = s.width * dim
            }
            val path = Path()
            s.points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h) }
            if (s.points.size == 1) path.lineTo(s.points[0].first * w + 0.5f, s.points[0].second * h)
            c.drawPath(path, p)
        }
        return m
    }

    suspend fun erase(ctx: Context, img: Bitmap, hole: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        val s = session(ctx, "migan.onnx")
        val w = img.width
        val h = img.height
        val px = pixels(img)
        val mk = pixels(hole)
        val plane = w * h
        val image = ByteArray(3 * plane)
        val mask = ByteArray(plane)
        for (i in 0 until plane) {
            val c = px[i]
            image[i] = (c shr 16 and 255).toByte()
            image[plane + i] = (c shr 8 and 255).toByte()
            image[2 * plane + i] = (c and 255).toByte()
            mask[i] = if ((mk[i] and 255) > 127) 0 else 255.toByte() // 255 = keep, 0 = fill
        }
        val shapeI = longArrayOf(1, 3, h.toLong(), w.toLong())
        val shapeM = longArrayOf(1, 1, h.toLong(), w.toLong())
        val result = OnnxTensor.createTensor(env, ByteBuffer.wrap(image), shapeI, ai.onnxruntime.OnnxJavaType.UINT8).use { ti ->
            OnnxTensor.createTensor(env, ByteBuffer.wrap(mask), shapeM, ai.onnxruntime.OnnxJavaType.UINT8).use { tm ->
                s.run(mapOf("image" to ti, "mask" to tm)).use { r ->
                    val bb = (r[0] as OnnxTensor).byteBuffer
                    ByteArray(bb.remaining()).also { bb.get(it) }
                }
            }
        }
        val out = IntArray(plane) { i ->
            (0xFF shl 24) or ((result[i].toInt() and 255) shl 16) or
                ((result[plane + i].toInt() and 255) shl 8) or (result[2 * plane + i].toInt() and 255)
        }
        Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    // ------------------------------------------------------------ upscale (Real-ESRGAN general x4v3)

    /** ×4 super-resolution in overlapping tiles. Large inputs are first reduced to [maxInput]. */
    suspend fun upscale(ctx: Context, src: Bitmap, maxInput: Int = 1280, progress: (Float) -> Unit): Bitmap =
        withContext(Dispatchers.Default) {
            val s = session(ctx, "esrgan.onnx")
            val img = if (max(src.width, src.height) > maxInput) {
                val k = maxInput.toFloat() / max(src.width, src.height)
                Bitmap.createScaledBitmap(src, (src.width * k).roundToInt(), (src.height * k).roundToInt(), true)
            } else src
            val w = img.width
            val h = img.height
            val out = Bitmap.createBitmap(w * 4, h * 4, Bitmap.Config.ARGB_8888)
            val tile = 128
            val pad = 8
            val tiles = ((w + tile - 1) / tile) * ((h + tile - 1) / tile)
            var done = 0
            for (ty in 0 until h step tile) for (tx in 0 until w step tile) {
                val x0 = max(0, tx - pad)
                val y0 = max(0, ty - pad)
                val x1 = min(w, tx + tile + pad)
                val y1 = min(h, ty + tile + pad)
                val tw = x1 - x0
                val th = y1 - y0
                val px = IntArray(tw * th)
                img.getPixels(px, 0, tw, x0, y0, tw, th)
                val plane = tw * th
                val input = FloatArray(3 * plane)
                for (i in 0 until plane) {
                    val c = px[i]
                    input[i] = (c shr 16 and 255) / 255f
                    input[plane + i] = (c shr 8 and 255) / 255f
                    input[2 * plane + i] = (c and 255) / 255f
                }
                val res = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, th.toLong(), tw.toLong())).use { t ->
                    s.run(mapOf("input" to t)).use { r ->
                        val fb = (r[0] as OnnxTensor).floatBuffer
                        FloatArray(fb.remaining()).also { fb.get(it) }
                    }
                }
                val ow = tw * 4
                val oh = th * 4
                val op = ow * oh
                // Copy only the tile's own area (drop the overlap).
                val cx0 = (tx - x0) * 4
                val cy0 = (ty - y0) * 4
                val cw = min(tile, w - tx) * 4
                val ch = min(tile, h - ty) * 4
                val row = IntArray(cw)
                for (yy in 0 until ch) {
                    for (xx in 0 until cw) {
                        val i = (cy0 + yy) * ow + cx0 + xx
                        val r = (res[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        val g = (res[op + i].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        val b = (res[2 * op + i].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        row[xx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    out.setPixels(row, 0, cw, tx * 4, ty * 4 + yy, cw, 1)
                }
                done++
                progress(done.toFloat() / tiles)
            }
            out
        }

    // ------------------------------------------------------------ relight, bokeh, skin

    data class Analysis(val mask: FloatArray, val depth: FloatArray, val w: Int, val h: Int)

    suspend fun analyse(ctx: Context, bmp: Bitmap): Analysis {
        val m = personMask(bmp)
        val mask = scaleMask(m.data, m.w, m.h, bmp.width, bmp.height)
        val d = depth(ctx, bmp)
        return Analysis(mask, d, bmp.width, bmp.height)
    }

    fun Analysis.scaledTo(w: Int, h: Int) =
        if (w == this.w && h == this.h) this else Analysis(scaleMask(mask, this.w, this.h, w, h), scaleMask(depth, this.w, this.h, w, h), w, h)

    data class Light(val x: Float, val y: Float, val intensity: Float, val color: Int, val dim: Float)

    /** Portrait Glow: a virtual light shaped by the face's depth, the background dimmed. */
    suspend fun relight(img: Bitmap, a: Analysis, light: Light): Bitmap = withContext(Dispatchers.Default) {
        val w = img.width
        val h = img.height
        val px = pixels(img)
        val d = a.depth
        val m = a.mask
        val lr = (light.color shr 16 and 255) / 255f
        val lg = (light.color shr 8 and 255) / 255f
        val lb = (light.color and 255) / 255f
        var lx = light.x
        var ly = light.y
        var lz = 0.75f
        val ln = sqrt(lx * lx + ly * ly + lz * lz)
        lx /= ln; ly /= ln; lz /= ln
        val k = 0.012f * max(w, h)
        val I = light.intensity
        val step = max(1, max(w, h) / 400)
        for (y in 0 until h) {
            val y0 = max(0, y - step) * w
            val y1 = min(h - 1, y + step) * w
            for (x in 0 until w) {
                val i = y * w + x
                val c = px[i]
                var r = (c shr 16 and 255) / 255f
                var g = (c shr 8 and 255) / 255f
                var b = (c and 255) / 255f
                val mm = m[i]
                val dx = d[y * w + min(w - 1, x + step)] - d[y * w + max(0, x - step)]
                val dy = d[y1 + x] - d[y0 + x]
                var nx = -dx * k / step
                var ny = -dy * k / step
                val nn = sqrt(nx * nx + ny * ny + 1f)
                nx /= nn; ny /= nn
                val nz = 1f / nn
                val shade = max(0f, nx * lx + ny * ly + nz * lz)
                val keep = 1f - light.dim * (1f - mm) - 0.22f * I * mm
                val add = I * mm * shade * 1.15f
                r = r * keep + r * lr * add + lr * add * 0.06f
                g = g * keep + g * lg * add + lg * add * 0.06f
                b = b * keep + b * lb * add + lb * add * 0.06f
                px[i] = (0xFF shl 24) or ((r.coerceIn(0f, 1f) * 255).toInt() shl 16) or
                    ((g.coerceIn(0f, 1f) * 255).toInt() shl 8) or (b.coerceIn(0f, 1f) * 255).toInt()
            }
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    /** Background blur after the shot: keeps what is as far as the tapped point sharp. */
    suspend fun bokeh(img: Bitmap, a: Analysis, focusX: Float, focusY: Float, strength: Float): Bitmap =
        withContext(Dispatchers.Default) {
            val w = img.width
            val h = img.height
            val fi = (focusY * (h - 1)).roundToInt() * w + (focusX * (w - 1)).roundToInt()
            val onPerson = a.mask.getOrElse(fi) { 0f } > 0.5f
            val df = a.depth.getOrElse(fi) { 1f }
            val factor = (6 + strength * 26).roundToInt().coerceAtLeast(2) * max(1, max(w, h) / 1600)
            val blur = pixels(Renderer.softBlur(img, factor))
            val px = pixels(img)
            for (i in px.indices) {
                val keep = if (onPerson) a.mask[i]
                else 1f - smoothstep(0.04f, 0.22f, kotlin.math.abs(a.depth[i] - df))
                val c = px[i]
                val q = blur[i]
                val r = ((c shr 16 and 255) * keep + (q shr 16 and 255) * (1 - keep)).toInt()
                val g = ((c shr 8 and 255) * keep + (q shr 8 and 255) * (1 - keep)).toInt()
                val b = ((c and 255) * keep + (q and 255) * (1 - keep)).toInt()
                px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        }

    /** Skin smoothing restricted to the person and to skin tones. */
    suspend fun beautify(img: Bitmap, a: Analysis, strength: Float): Bitmap = withContext(Dispatchers.Default) {
        val w = img.width
        val h = img.height
        val blur = pixels(Renderer.softBlur(img, max(4, min(w, h) / 220)))
        val px = pixels(img)
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16 and 255).toFloat()
            val g = (c shr 8 and 255).toFloat()
            val b = (c and 255).toFloat()
            val cb = 128 - 0.168736f * r - 0.331264f * g + 0.5f * b
            val cr = 128 + 0.5f * r - 0.418688f * g - 0.081312f * b
            val skin = smoothstep(70f, 85f, cb) * (1 - smoothstep(125f, 140f, cb)) *
                smoothstep(128f, 140f, cr) * (1 - smoothstep(170f, 182f, cr))
            val t = strength * 0.75f * skin * a.mask[i]
            val q = blur[i]
            val lift = 1f + strength * 0.06f * skin * a.mask[i]
            val nr = ((r * (1 - t) + (q shr 16 and 255) * t) * lift).coerceAtMost(255f).toInt()
            val ng = ((g * (1 - t) + (q shr 8 and 255) * t) * lift).coerceAtMost(255f).toInt()
            val nb = ((b * (1 - t) + (q and 255) * t) * lift).coerceAtMost(255f).toInt()
            px[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** One-tap enhance: picks exposure, contrast, shadows and saturation from the histogram. */
    fun autoAdjust(bmp: Bitmap): Map<String, Float> {
        val k = 256f / max(bmp.width, bmp.height)
        val small = Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * k).toInt()), max(1, (bmp.height * k).toInt()), true)
        val px = pixels(small)
        val hist = IntArray(256)
        var satSum = 0f
        for (c in px) {
            val r = c shr 16 and 255
            val g = c shr 8 and 255
            val b = c and 255
            hist[(0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)]++
            satSum += (max(r, max(g, b)) - min(r, min(g, b))) / 255f
        }
        fun pct(p: Float): Int {
            var acc = 0
            val target = (px.size * p).toInt()
            for (i in 0..255) { acc += hist[i]; if (acc >= target) return i }
            return 255
        }
        val lo = pct(0.02f)
        val mid = pct(0.5f)
        val hi = pct(0.98f)
        val sat = satSum / px.size
        val out = HashMap<String, Float>()
        out[Adj.EXPOSURE] = ((118 - mid) / 255f * 1.4f).coerceIn(-0.4f, 0.5f)
        out[Adj.CONTRAST] = ((200 - (hi - lo)) / 255f * 0.8f).coerceIn(-0.1f, 0.35f)
        out[Adj.SHADOWS] = if (lo < 12) 0.2f else 0f
        out[Adj.HIGHLIGHTS] = if (hi > 246) -0.25f else 0f
        out[Adj.VIBRANCE] = ((0.32f - sat) * 1.5f).coerceIn(0f, 0.35f)
        return out.filterValues { kotlin.math.abs(it) > 0.02f }
    }
}
