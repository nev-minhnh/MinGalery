package com.nevminhnh.mingalery.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val dateMs: Long,
    val bucketId: Long,
    val bucketName: String,
    val name: String,
    val mime: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val size: Long,
    val favorite: Boolean,
    /** Seconds since epoch when a trashed item is purged; 0 when not trashed. */
    val expiresSec: Long = 0,
)

data class Album(
    val id: Long,
    val name: String,
    val cover: MediaItem,
    val count: Int,
)

class MediaRepository(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    private val collection: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    private val projection = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.IS_FAVORITE,
        MediaStore.MediaColumns.DATE_EXPIRES,
    )

    /** Loads every image and video, newest first. With [trashed], loads only the trash. */
    suspend fun load(trashed: Boolean = false): List<MediaItem> = withContext(Dispatchers.IO) {
        val args = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?,?)",
            )
            putStringArray(
                ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                ),
            )
            if (trashed) putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        val out = ArrayList<MediaItem>()
        resolver.query(collection, projection, args, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(projection[0])
            val iType = c.getColumnIndexOrThrow(projection[1])
            val iTaken = c.getColumnIndexOrThrow(projection[2])
            val iAdded = c.getColumnIndexOrThrow(projection[3])
            val iBucket = c.getColumnIndexOrThrow(projection[4])
            val iBucketName = c.getColumnIndexOrThrow(projection[5])
            val iName = c.getColumnIndexOrThrow(projection[6])
            val iMime = c.getColumnIndexOrThrow(projection[7])
            val iW = c.getColumnIndexOrThrow(projection[8])
            val iH = c.getColumnIndexOrThrow(projection[9])
            val iDur = c.getColumnIndexOrThrow(projection[10])
            val iSize = c.getColumnIndexOrThrow(projection[11])
            val iFav = c.getColumnIndexOrThrow(projection[12])
            val iExp = c.getColumnIndexOrThrow(projection[13])
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val isVideo = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val base = if (isVideo) {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                val taken = if (c.isNull(iTaken)) 0L else c.getLong(iTaken)
                val date = if (taken > 0) taken else c.getLong(iAdded) * 1000L
                out += MediaItem(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    isVideo = isVideo,
                    dateMs = date,
                    bucketId = c.getLong(iBucket),
                    bucketName = c.getString(iBucketName) ?: "Khác",
                    name = c.getString(iName) ?: "",
                    mime = c.getString(iMime) ?: "",
                    width = c.getInt(iW),
                    height = c.getInt(iH),
                    durationMs = c.getLong(iDur),
                    size = c.getLong(iSize),
                    favorite = c.getInt(iFav) == 1,
                    expiresSec = if (c.isNull(iExp)) 0L else c.getLong(iExp),
                )
            }
        }
        out.sortByDescending { it.dateMs }
        out
    }

    companion object {
        private val pinned = listOf("camera", "screenshots", "ảnh chụp màn hình")

        fun albums(items: List<MediaItem>): List<Album> =
            items.groupBy { it.bucketId }
                .map { (id, list) -> Album(id, list.first().bucketName, list.first(), list.size) }
                .sortedWith(
                    compareBy<Album> {
                        val i = pinned.indexOf(it.name.lowercase())
                        if (i < 0) Int.MAX_VALUE else i
                    }.thenByDescending { it.count },
                )
    }
}
