package com.nevminhnh.mingalery.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What MinGalery learned about one photo, on the phone. */
data class Entry(val labels: List<String>, val text: String, val hash: Long)

/**
 * Smart index: ML Kit labels, text in the photo (OCR) and a perceptual hash for duplicates.
 * Stored as one JSON file in app storage; never uploaded.
 */
object SmartIndex {
    val entries = MutableStateFlow<Map<Long, Entry>>(emptyMap())
    private val store = HashMap<Long, Entry>()
    private val running = java.util.concurrent.atomic.AtomicBoolean(false)
    val progress = MutableStateFlow<Pair<Int, Int>?>(null)
    private var loaded = false

    private fun file(ctx: Context) = File(ctx.filesDir, "index.json")

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = file(ctx)
        if (!f.exists()) return
        runCatching {
            val o = JSONObject(f.readText())
            val map = HashMap<Long, Entry>()
            for (k in o.keys()) {
                val e = o.getJSONObject(k)
                val l = e.getJSONArray("l")
                map[k.toLong()] = Entry((0 until l.length()).map { l.getString(it) }, e.optString("t"), e.optLong("h"))
            }
            store.putAll(map)
            entries.value = HashMap(store)
        }
    }

    @Synchronized
    private fun save(ctx: Context) {
        val o = JSONObject()
        HashMap(store).forEach { (id, e) ->
            o.put(id.toString(), JSONObject().put("l", JSONArray(e.labels)).put("t", e.text).put("h", e.hash))
        }
        val tmp = File(ctx.filesDir, "index.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file(ctx))
    }

    private suspend fun <T> com.google.android.gms.tasks.Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
    }

    /** 64-bit difference hash: similar photos differ in few bits. */
    fun dHash(b: Bitmap): Long {
        val s = Bitmap.createScaledBitmap(b, 9, 8, true)
        var h = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            val l = s.getPixel(x, y)
            val r = s.getPixel(x + 1, y)
            val a = (l shr 16 and 255) * 3 + (l shr 8 and 255) * 6 + (l and 255)
            val c = (r shr 16 and 255) * 3 + (r shr 8 and 255) * 6 + (r and 255)
            h = (h shl 1) or (if (a > c) 1L else 0L)
        }
        return h
    }

    /** Indexes every photo not yet indexed. Safe to call repeatedly; saves as it goes. */
    suspend fun run(ctx: Context, items: List<MediaItem>) = withContext(Dispatchers.Default) {
        if (!running.compareAndSet(false, true)) return@withContext
        try { runLocked(ctx, items) } finally { running.set(false) }
    }

    private suspend fun runLocked(ctx: Context, items: List<MediaItem>) {
        load(ctx)
        val todo = items.filter { it.id !in store }
        if (todo.isEmpty()) return
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.6f).build())
        val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            todo.forEachIndexed { i, m ->
                progress.value = i to todo.size
                val thumb = runCatching { ctx.contentResolver.loadThumbnail(m.uri, Size(640, 640), null) }.getOrNull()
                val entry = if (thumb == null) {
                    Entry(emptyList(), "", 0L)
                } else {
                    val img = InputImage.fromBitmap(thumb, 0)
                    val labels = if (m.isVideo) emptyList() else runCatching { labeler.process(img).await().map { it.text } }.getOrDefault(emptyList())
                    val text = if (m.isVideo) "" else runCatching { ocr.process(img).await().text }.getOrDefault("")
                    Entry(labels, text.take(2000), dHash(thumb))
                }
                synchronized(this@SmartIndex) { store[m.id] = entry }
                if (i % 40 == 39) { entries.value = HashMap(store); save(ctx) }
            }
            entries.value = HashMap(store)
            save(ctx)
        } finally {
            labeler.close(); ocr.close()
            progress.value = null
        }
    }

    // ------------------------------------------------------------ search

    fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace('đ', 'd')

    /** Vietnamese words → ML Kit labels. */
    private val vi = mapOf(
        "cho" to listOf("Dog"), "meo" to listOf("Cat"), "thu cung" to listOf("Dog", "Cat", "Pet"),
        "do an" to listOf("Food", "Cuisine", "Dish", "Fast food", "Dessert", "Bread", "Cake"), "mon an" to listOf("Food", "Dish"),
        "banh" to listOf("Cake", "Bread", "Dessert"), "ca phe" to listOf("Coffee", "Cup"), "tra" to listOf("Tea", "Cup"),
        "bien" to listOf("Beach", "Sea", "Waterfront", "Lake"), "nui" to listOf("Mountain", "Hill"),
        "troi" to listOf("Sky", "Cloud"), "bau troi" to listOf("Sky", "Cloud"), "may" to listOf("Cloud"),
        "hoang hon" to listOf("Sunset"), "cay" to listOf("Plant", "Tree", "Flower"), "hoa" to listOf("Flower", "Petal"),
        "xe" to listOf("Car", "Vehicle", "Bicycle", "Motorcycle"), "xe may" to listOf("Motorcycle"), "o to" to listOf("Car"),
        "nguoi" to listOf("Person", "Selfie", "Smile"), "tu suong" to listOf("Selfie"), "cuoi" to listOf("Smile"),
        "giay to" to listOf("Paper", "Poster", "Receipt"), "hoa don" to listOf("Receipt", "Paper"), "tai lieu" to listOf("Paper"),
        "nha" to listOf("Building", "House"), "pho" to listOf("Building", "Road", "Skyscraper"), "duong" to listOf("Road"),
        "dem" to listOf("Night"), "tiec" to listOf("Party", "Event"), "dam cuoi" to listOf("Wedding"),
        "be" to listOf("Baby", "Child"), "tre em" to listOf("Child", "Baby"), "do choi" to listOf("Toy"),
        "man hinh" to listOf("Screenshot", "Monitor"), "dien thoai" to listOf("Mobile phone"), "may tinh" to listOf("Computer", "Laptop"),
        "sach" to listOf("Book"), "quan ao" to listOf("Clothing"), "giay" to listOf("Shoe"), "kinh" to listOf("Glasses", "Sunglasses"),
        "ho boi" to listOf("Swimming pool"), "thien nhien" to listOf("Plant", "Tree", "Mountain", "Sky", "Lake", "Waterfall", "Forest"),
    )

    fun matches(m: MediaItem, e: Entry?, query: String): Boolean {
        val q = fold(query).trim()
        if (q.isEmpty()) return false
        val date = Instant.ofEpochMilli(m.dateMs).atZone(ZoneId.systemDefault()).toLocalDate()
        val hay = buildString {
            append(fold(m.name)).append(' ').append(fold(m.bucketName)).append(' ')
            append("${date.year} thang ${date.monthValue} ${date.dayOfMonth}/${date.monthValue} ")
            if (m.isVideo) append("video ")
            if (m.favorite) append("yeu thich ")
            e?.let { en ->
                en.labels.forEach { append(fold(it)).append(' ') }
                append(fold(en.text))
            }
        }
        if (hay.contains(q)) return true
        // Every word must match something, directly or through the Vietnamese label list.
        val labelSet = e?.labels?.map { fold(it) }?.toSet().orEmpty()
        val mapped = vi.filterKeys { q.contains(it) }
        if (mapped.isNotEmpty() && mapped.values.any { ls -> ls.any { fold(it) in labelSet } }) return true
        return q.split(' ').filter { it.isNotBlank() }.all { w -> hay.contains(w) }
    }

    // ------------------------------------------------------------ smart albums

    data class Smart(val id: String, val name: String, val labels: Set<String>, val minText: Int = 0)

    val smart = listOf(
        Smart("docs", "Giấy tờ", setOf("Paper", "Receipt", "Poster", "Menu"), minText = 60),
        Smart("food", "Đồ ăn", setOf("Food", "Cuisine", "Dish", "Fast food", "Dessert", "Bread", "Cake", "Pizza", "Sushi", "Noodle")),
        Smart("pets", "Thú cưng", setOf("Dog", "Cat", "Pet", "Bird")),
        Smart("nature", "Thiên nhiên", setOf("Sky", "Mountain", "Beach", "Lake", "Waterfall", "Forest", "Flower", "Sunset", "Tree", "Plant")),
        Smart("people", "Con người", setOf("Selfie", "Smile", "Person", "Crowd")),
    )

    fun inSmart(s: Smart, e: Entry?): Boolean =
        e != null && (e.labels.any { it in s.labels } || (s.minText > 0 && e.text.length >= s.minText))

    // ------------------------------------------------------------ duplicates

    /** Groups of near-identical photos (neighbours in time with close hashes). */
    fun duplicates(items: List<MediaItem>): List<List<MediaItem>> {
        val map = entries.value
        val photos = items.filter { !it.isVideo && (map[it.id]?.hash ?: 0L) != 0L }
        val used = HashSet<Long>()
        val groups = ArrayList<List<MediaItem>>()
        for (i in photos.indices) {
            val a = photos[i]
            if (a.id in used) continue
            val ha = map[a.id]!!.hash
            val g = mutableListOf(a)
            for (j in i + 1 until minOf(photos.size, i + 40)) {
                val b = photos[j]
                if (b.id in used) continue
                if (kotlin.math.abs(a.dateMs - b.dateMs) > 6 * 3600_000L) break
                if (java.lang.Long.bitCount(ha xor map[b.id]!!.hash) <= 5) g += b
            }
            if (g.size > 1) { g.forEach { used += it.id }; groups += g }
        }
        return groups
    }

    // ------------------------------------------------------------ background work

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<IndexWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("smart-index", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

/** Indexes new photos while the phone charges. */
class IndexWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val items = runCatching { MediaRepository(applicationContext).load() }.getOrElse { return Result.retry() }
        SmartIndex.run(applicationContext, items)
        return Result.success()
    }
}
