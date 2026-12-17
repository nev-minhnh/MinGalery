package com.nevminhnh.mingalery.edit

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.nevminhnh.mingalery.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Saves edited photos as new files next to the original (the original is never touched)
 * and keeps each one's edit recipe so it can be reopened and changed step by step.
 */
object EditStore {

    private fun dir(ctx: Context) = File(ctx.filesDir, "edits").apply { mkdirs() }
    fun baseDir(ctx: Context) = File(dir(ctx), "base").apply { mkdirs() }
    fun newBaseFile(ctx: Context) = File(baseDir(ctx), "${UUID.randomUUID()}.jpg")

    data class Recipe(val source: Uri, val state: EditState)

    /** The recipe behind an edited photo, if MinGalery made it. */
    fun recipeFor(ctx: Context, item: MediaItem): Recipe? {
        val f = File(dir(ctx), "${item.id}.json")
        if (!f.exists()) return null
        return runCatching {
            val o = JSONObject(f.readText())
            Recipe(Uri.parse(o.getString("source")), EditState.fromJson(o.getJSONObject("state")))
        }.getOrNull()
    }

    /** One-line camera summary for the info frame, from EXIF. */
    fun exifLine(ctx: Context, uri: Uri): String? = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { s ->
            val e = ExifInterface(s)
            val model = listOfNotNull(e.getAttribute(ExifInterface.TAG_MAKE), e.getAttribute(ExifInterface.TAG_MODEL))
                .joinToString(" ").trim()
            val parts = listOfNotNull(
                e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0.0).takeIf { it > 0 }?.let { "${it.toInt()}mm" }
                    ?: e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let { "${"%.1f".format(it)}mm" },
                e.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                e.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let { if (it < 1) "1/${(1 / it).toInt()}s" else "${it}s" },
                e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO$it" },
            )
            listOf(model.ifBlank { "MinGalery" }, parts.joinToString("  ")).joinToString("\n")
        }
    }.getOrNull()

    private val copiedTags = listOf(
        ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    )

    /** Writes [bmp] as a new JPEG in Pictures/MinGalery and records [state]. Returns the new uri. */
    suspend fun save(ctx: Context, bmp: Bitmap, original: MediaItem, source: Uri, state: EditState): Uri =
        withContext(Dispatchers.IO) {
            val resolver = ctx.contentResolver
            val stem = original.name.substringBeforeLast('.').ifBlank { "IMG" }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${stem}_edit_${System.currentTimeMillis() / 1000}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MinGalery")
                put(MediaStore.MediaColumns.DATE_TAKEN, original.dateMs)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: error("Không tạo được file mới")
            try {
                resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                    ?: error("Không ghi được file")
                runCatching {
                    val src = resolver.openInputStream(source)?.use { ExifInterface(it) }
                    resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                        val dst = ExifInterface(pfd.fileDescriptor)
                        copiedTags.forEach { t -> src?.getAttribute(t)?.let { v -> dst.setAttribute(t, v) } }
                        dst.setAttribute(ExifInterface.TAG_SOFTWARE, "MinGalery")
                        dst.saveAttributes()
                    }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            val id = ContentUris.parseId(uri)
            File(dir(ctx), "$id.json").writeText(
                JSONObject().put("source", source.toString()).put("state", state.toJson()).toString(),
            )
            uri
        }
}
