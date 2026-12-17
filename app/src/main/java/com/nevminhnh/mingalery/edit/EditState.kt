package com.nevminhnh.mingalery.edit

import org.json.JSONArray
import org.json.JSONObject

/** Colour adjustment keys, all in -1..1 (0 = untouched). */
object Adj {
    const val EXPOSURE = "exposure"
    const val BRIGHTNESS = "brightness"
    const val CONTRAST = "contrast"
    const val HIGHLIGHTS = "highlights"
    const val SHADOWS = "shadows"
    const val SATURATION = "saturation"
    const val VIBRANCE = "vibrance"
    const val WARMTH = "warmth"
    const val TINT = "tint"
    const val FADE = "fade"
    const val VIGNETTE = "vignette"
    const val GRAIN = "grain"
    const val SHARPNESS = "sharpness"

    val all = listOf(
        EXPOSURE to "Phơi sáng", BRIGHTNESS to "Độ sáng", CONTRAST to "Tương phản",
        HIGHLIGHTS to "Vùng sáng", SHADOWS to "Vùng tối", SATURATION to "Bão hòa",
        VIBRANCE to "Sống động", WARMTH to "Nhiệt độ", TINT to "Sắc thái",
        SHARPNESS to "Độ nét", FADE to "Độ phai", VIGNETTE to "Làm tối viền", GRAIN to "Hạt phim",
    )
}

enum class StrokeKind { PEN, MARKER, MOSAIC, BLUR }

/** A brush stroke. Points and width are normalised to the edited image (0..1). */
data class Stroke(val kind: StrokeKind, val color: Int, val width: Float, val points: List<Pair<Float, Float>>)

/** A text label. Position is its centre, size its height, both normalised. */
data class TextItem(val text: String, val x: Float, val y: Float, val size: Float, val color: Int, val background: Boolean)

enum class Frame { NONE, WHITE, BLACK, BLUR, INFO }

/**
 * Everything the editor does to one photo, as data. Rendering = base image →
 * geometry → colour → brush/mosaic → text → frame.
 * AI tools write a new base image file ([basePath]); everything else stays re-editable.
 */
data class EditState(
    val basePath: String? = null,
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val straighten: Float = 0f,
    /** Crop in normalised coordinates of the rotated/straightened image. */
    val crop: FloatArray = floatArrayOf(0f, 0f, 1f, 1f),
    val adjust: Map<String, Float> = emptyMap(),
    val filter: String = "none",
    val filterAmount: Float = 1f,
    val strokes: List<Stroke> = emptyList(),
    val texts: List<TextItem> = emptyList(),
    val frame: Frame = Frame.NONE,
) {
    val hasGeometry get() = rotation != 0 || flipH || straighten != 0f || !crop.contentEquals(floatArrayOf(0f, 0f, 1f, 1f))

    override fun equals(other: Any?): Boolean = other is EditState && toJson().toString() == other.toJson().toString()
    override fun hashCode(): Int = toJson().toString().hashCode()

    fun toJson(): JSONObject = JSONObject().apply {
        put("v", 1)
        basePath?.let { put("base", it) }
        put("rot", rotation); put("flip", flipH); put("straighten", straighten.toDouble())
        put("crop", JSONArray(crop.map { it.toDouble() }))
        put("adjust", JSONObject(adjust.mapValues { it.value.toDouble() }))
        put("filter", filter); put("filterAmount", filterAmount.toDouble())
        put("strokes", JSONArray(strokes.map { s ->
            JSONObject().apply {
                put("k", s.kind.name); put("c", s.color); put("w", s.width.toDouble())
                put("p", JSONArray(s.points.flatMap { listOf(it.first.toDouble(), it.second.toDouble()) }))
            }
        }))
        put("texts", JSONArray(texts.map { t ->
            JSONObject().apply {
                put("t", t.text); put("x", t.x.toDouble()); put("y", t.y.toDouble())
                put("s", t.size.toDouble()); put("c", t.color); put("bg", t.background)
            }
        }))
        put("frame", frame.name)
    }

    companion object {
        fun fromJson(o: JSONObject): EditState {
            val crop = o.optJSONArray("crop")?.let { a -> FloatArray(4) { a.getDouble(it).toFloat() } }
                ?: floatArrayOf(0f, 0f, 1f, 1f)
            val adj = o.optJSONObject("adjust")?.let { a -> a.keys().asSequence().associateWith { a.getDouble(it).toFloat() } } ?: emptyMap()
            val strokes = o.optJSONArray("strokes")?.let { arr ->
                (0 until arr.length()).map { i ->
                    val s = arr.getJSONObject(i)
                    val p = s.getJSONArray("p")
                    Stroke(
                        StrokeKind.valueOf(s.getString("k")), s.getInt("c"), s.getDouble("w").toFloat(),
                        (0 until p.length() / 2).map { j -> p.getDouble(2 * j).toFloat() to p.getDouble(2 * j + 1).toFloat() },
                    )
                }
            } ?: emptyList()
            val texts = o.optJSONArray("texts")?.let { arr ->
                (0 until arr.length()).map { i ->
                    val t = arr.getJSONObject(i)
                    TextItem(
                        t.getString("t"), t.getDouble("x").toFloat(), t.getDouble("y").toFloat(),
                        t.getDouble("s").toFloat(), t.getInt("c"), t.optBoolean("bg"),
                    )
                }
            } ?: emptyList()
            return EditState(
                basePath = if (o.has("base")) o.getString("base") else null,
                rotation = o.optInt("rot"), flipH = o.optBoolean("flip"),
                straighten = o.optDouble("straighten", 0.0).toFloat(),
                crop = crop, adjust = adj,
                filter = o.optString("filter", "none"), filterAmount = o.optDouble("filterAmount", 1.0).toFloat(),
                strokes = strokes, texts = texts,
                frame = runCatching { Frame.valueOf(o.optString("frame", "NONE")) }.getOrDefault(Frame.NONE),
            )
        }
    }
}

/** Filters are presets of the same adjustments, scaled by the intensity slider. */
object Filters {
    data class Filter(val id: String, val name: String, val group: String, val adjust: Map<String, Float>)

    val all = listOf(
        Filter("none", "Gốc", "", emptyMap()),
        Filter("vivid", "Rực rỡ", "Phong cảnh", mapOf(Adj.SATURATION to 0.3f, Adj.VIBRANCE to 0.3f, Adj.CONTRAST to 0.15f)),
        Filter("clear", "Trong trẻo", "Phong cảnh", mapOf(Adj.HIGHLIGHTS to -0.3f, Adj.SHADOWS to 0.3f, Adj.VIBRANCE to 0.25f, Adj.SHARPNESS to 0.3f)),
        Filter("sunset", "Hoàng hôn", "Phong cảnh", mapOf(Adj.WARMTH to 0.45f, Adj.TINT to 0.15f, Adj.SATURATION to 0.15f, Adj.VIGNETTE to 0.25f)),
        Filter("cool", "Mát", "Phong cảnh", mapOf(Adj.WARMTH to -0.35f, Adj.CONTRAST to 0.1f, Adj.VIBRANCE to 0.1f)),
        Filter("warm", "Ấm áp", "Chân dung", mapOf(Adj.WARMTH to 0.25f, Adj.BRIGHTNESS to 0.05f, Adj.SATURATION to -0.05f)),
        Filter("soft", "Dịu", "Chân dung", mapOf(Adj.CONTRAST to -0.2f, Adj.HIGHLIGHTS to -0.2f, Adj.FADE to 0.25f, Adj.WARMTH to 0.1f)),
        Filter("pastel", "Pastel", "Chân dung", mapOf(Adj.SATURATION to -0.25f, Adj.BRIGHTNESS to 0.12f, Adj.FADE to 0.35f, Adj.TINT to 0.08f)),
        Filter("film", "Phim cổ", "Phim", mapOf(Adj.FADE to 0.4f, Adj.WARMTH to 0.2f, Adj.SATURATION to -0.15f, Adj.GRAIN to 0.35f, Adj.VIGNETTE to 0.2f)),
        Filter("filmcool", "Phim mát", "Phim", mapOf(Adj.FADE to 0.3f, Adj.WARMTH to -0.2f, Adj.TINT to -0.12f, Adj.GRAIN to 0.25f, Adj.CONTRAST to 0.1f)),
        Filter("drama", "Kịch tính", "Phim", mapOf(Adj.CONTRAST to 0.4f, Adj.HIGHLIGHTS to -0.3f, Adj.SHADOWS to -0.15f, Adj.SATURATION to -0.2f, Adj.VIGNETTE to 0.45f)),
        Filter("neon", "Đêm neon", "Phim", mapOf(Adj.TINT to 0.35f, Adj.WARMTH to -0.3f, Adj.CONTRAST to 0.25f, Adj.SATURATION to 0.3f)),
        Filter("mono", "Đen trắng", "Đen trắng", mapOf(Adj.SATURATION to -1f, Adj.CONTRAST to 0.15f)),
        Filter("monosoft", "Đen trắng dịu", "Đen trắng", mapOf(Adj.SATURATION to -1f, Adj.FADE to 0.3f, Adj.CONTRAST to -0.1f)),
        Filter("noir", "Noir", "Đen trắng", mapOf(Adj.SATURATION to -1f, Adj.CONTRAST to 0.55f, Adj.VIGNETTE to 0.5f, Adj.GRAIN to 0.3f)),
        Filter("sepia", "Nâu cổ", "Đen trắng", mapOf(Adj.SATURATION to -0.85f, Adj.WARMTH to 0.55f, Adj.FADE to 0.2f)),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all[0]

    /** User adjustments plus the filter's, scaled by its amount. */
    fun combined(s: EditState): Map<String, Float> {
        val f = byId(s.filter).adjust
        val keys = s.adjust.keys + f.keys
        return keys.associateWith { k -> ((s.adjust[k] ?: 0f) + (f[k] ?: 0f) * s.filterAmount).coerceIn(-1f, 1f) }
    }
}
