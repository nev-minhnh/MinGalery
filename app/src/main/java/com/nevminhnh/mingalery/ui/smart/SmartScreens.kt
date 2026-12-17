package com.nevminhnh.mingalery.ui.smart

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.nevminhnh.mingalery.GalleryViewModel
import com.nevminhnh.mingalery.data.MediaItem
import com.nevminhnh.mingalery.data.SmartIndex
import com.nevminhnh.mingalery.ui.components.EmptyState
import com.nevminhnh.mingalery.ui.components.MediaGrid
import com.nevminhnh.mingalery.ui.components.OneUiScreen
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

// ------------------------------------------------------------------ search

private val suggestions = listOf("Giấy tờ", "Đồ ăn", "Thú cưng", "Bầu trời", "Biển", "Hoa", "Ảnh chụp màn hình", "Video", "Yêu thích")

@Composable
fun SearchScreen(vm: GalleryViewModel, onOpenViewer: (List<MediaItem>, Int) -> Unit, onBack: () -> Unit) {
    val media by vm.media.collectAsStateWithLifecycle()
    val index by SmartIndex.entries.collectAsStateWithLifecycle()
    val progress by SmartIndex.progress.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    LaunchedEffect(q, media, index) {
        delay(200)
        results = if (q.isBlank()) emptyList() else media.filter { SmartIndex.matches(it, index[it.id], q) }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") }
            OutlinedTextField(
                q, { q = it }, Modifier.weight(1f),
                placeholder = { Text("Tìm ảnh: chó, hóa đơn, biển, 2025…") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Outlined.Close, "Xóa") } },
                singleLine = true, shape = RoundedCornerShape(24.dp),
            )
        }
        progress?.let { (done, total) ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Đang tìm hiểu thư viện: $done/$total ảnh", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
        }
        if (q.isBlank()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(suggestions) { s -> FilterChip(false, { q = s }, { Text(s) }) }
            }
            if (index.size < media.size / 2) {
                Text(
                    "Đã phân tích ${index.size}/${media.size} ảnh. Kết quả tìm theo nội dung sẽ đầy đủ hơn khi phân tích xong (chạy khi sạc, hoặc bấm trong Menu).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else if (results.isEmpty()) {
            EmptyState("Không tìm thấy")
        } else {
            Text("${results.size} kết quả", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp, 8.dp))
            MediaGrid(
                items = results, columns = 4, selected = emptySet(), grouped = false,
                onOpen = { i -> onOpenViewer(results, i) }, onToggle = {},
                contentPadding = PaddingValues(bottom = 24.dp),
            )
        }
    }
}

// ------------------------------------------------------------------ stories

data class Story(val key: String, val title: String, val subtitle: String, val items: List<MediaItem>)

private val dayFmt = DateTimeFormatter.ofPattern("d 'thg' M, yyyy")
private val monthFmt = DateTimeFormatter.ofPattern("'Tháng' M, yyyy")

fun buildStories(media: List<MediaItem>): List<Story> {
    val photos = media.filter { !it.isVideo }
    if (photos.isEmpty()) return emptyList()
    val today = LocalDate.now()
    val out = ArrayList<Story>()
    val onThisDay = photos.filter { val d = day(it.dateMs); d.monthValue == today.monthValue && d.dayOfMonth == today.dayOfMonth && d.year < today.year }
    if (onThisDay.isNotEmpty()) {
        val years = onThisDay.map { day(it.dateMs).year }.distinct().sortedDescending()
        out += Story("otd", "Ngày này năm xưa", years.joinToString(", "), onThisDay)
    }
    // Busy days = events.
    photos.groupBy { day(it.dateMs) }
        .filter { it.value.size >= 15 && it.key.isAfter(today.minusYears(3)) }
        .toSortedMap(compareByDescending { it })
        .entries.take(12)
        .forEach { (d, list) ->
            val weekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
            val bucket = list.groupingBy { it.bucketName }.eachCount().maxByOrNull { it.value }?.key ?: ""
            out += Story("d$d", if (weekend) "Cuối tuần ${d.format(dayFmt)}" else d.format(dayFmt), "${list.size} ảnh · $bucket", list.reversed())
        }
    // Monthly recaps of the last 12 months: an even spread of up to 40 photos.
    photos.groupBy { day(it.dateMs).withDayOfMonth(1) }
        .filter { it.key.isAfter(today.minusMonths(13)) && it.value.size >= 8 }
        .toSortedMap(compareByDescending { it })
        .forEach { (m, list) ->
            val step = maxOf(1, list.size / 40)
            out += Story("m$m", m.format(monthFmt), "${list.size} ảnh", list.reversed().filterIndexed { i, _ -> i % step == 0 }.take(40))
        }
    return out
}

@Composable
fun StoriesScreen(vm: GalleryViewModel, onOpen: (Story) -> Unit, bottomBar: @Composable () -> Unit) {
    val media by vm.media.collectAsStateWithLifecycle()
    val stories = remember(media) { buildStories(media) }
    val ctx = LocalContext.current
    OneUiScreen(title = "Câu chuyện", subtitle = "${stories.size} câu chuyện", bottomBar = bottomBar) { padding ->
        if (stories.isEmpty()) { EmptyState("Chưa đủ ảnh để kể chuyện", Modifier.padding(padding)); return@OneUiScreen }
        LazyColumn(
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(stories, key = { it.key }) { s ->
                Box(Modifier.fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(26.dp)).clickable { onOpen(s) }) {
                    AsyncImage(
                        ImageRequest.Builder(ctx).data(s.items.first().uri).size(1080).build(), s.title,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                    )
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                        Text(s.title, color = Color.White, fontSize = 22.sp, style = MaterialTheme.typography.titleLarge)
                        Text(s.subtitle, color = Color(0xDDFFFFFF), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Plays a story: one photo every 3.5 s, slow zoom, cross-fade. Tap to pause. */
@Composable
fun SlideshowScreen(story: Story, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var i by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    BackHandler { onClose() }
    LaunchedEffect(paused, i) {
        if (paused) return@LaunchedEffect
        delay(3500)
        i = (i + 1) % story.items.size
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { paused = !paused }) {
        Crossfade(targetState = i, animationSpec = tween(900), label = "slide") { idx ->
            val zoom = remember(idx) { androidx.compose.animation.core.Animatable(1f) }
            LaunchedEffect(idx) { zoom.animateTo(1.12f, tween(4400, easing = LinearEasing)) }
            AsyncImage(
                ImageRequest.Builder(ctx).data(story.items[idx].uri).size(1600).build(), null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.value; scaleY = zoom.value },
            )
        }
        Column(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                val n = minOf(story.items.size, 40)
                repeat(n) { k ->
                    Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (k <= i % n) Color.White else Color(0x55FFFFFF)))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(story.title, color = Color.White, fontSize = 22.sp)
                    Text(if (paused) "Tạm dừng" else story.subtitle, color = Color(0xCCFFFFFF), fontSize = 13.sp)
                }
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Đóng", tint = Color.White) }
            }
        }
    }
}

// ------------------------------------------------------------------ cleanup

@Composable
fun CleanupScreen(vm: GalleryViewModel, onBack: () -> Unit) {
    val media by vm.media.collectAsStateWithLifecycle()
    val index by SmartIndex.entries.collectAsStateWithLifecycle()
    val groups = remember(media, index) { SmartIndex.duplicates(media) }
    var chosen by remember(groups) {
        // Keep the largest file of each group; propose the rest.
        mutableStateOf(groups.flatMap { g -> g.sortedByDescending { it.size }.drop(1) }.map { it.id }.toSet())
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    val ctx = LocalContext.current
    OneUiScreen(
        title = "Dọn thư viện",
        subtitle = "${groups.size} nhóm ảnh gần giống nhau",
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
        bottomBar = {
            if (chosen.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).navigationBarsPadding().padding(12.dp)) {
                    Button(onClick = {
                        val uris = media.filter { it.id in chosen }.map { it.uri }
                        launcher.launch(IntentSenderRequest.Builder(vm.trashRequest(uris)).build())
                    }, modifier = Modifier.fillMaxWidth()) { Text("Chuyển ${chosen.size} ảnh vào thùng rác") }
                }
            }
        },
    ) { padding ->
        if (groups.isEmpty()) {
            EmptyState(
                if (index.size < media.size / 2) "Đang phân tích thư viện (${index.size}/${media.size}). Quay lại sau nhé." else "Không có ảnh trùng",
                Modifier.padding(padding),
            )
            return@OneUiScreen
        }
        LazyColumn(contentPadding = PaddingValues(12.dp, padding.calculateTopPadding(), 12.dp, padding.calculateBottomPadding() + 12.dp)) {
            items(groups, key = { it.first().id }) { g ->
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text("${g.size} ảnh · ${day(g.first().dateMs).format(dayFmt)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(g, key = { it.id }) { m ->
                            val sel = m.id in chosen
                            Box(Modifier.size(110.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                chosen = if (sel) chosen - m.id else chosen + m.id
                            }) {
                                AsyncImage(
                                    ImageRequest.Builder(ctx).data(m.uri).size(300).build(), null,
                                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                                )
                                Icon(
                                    if (sel) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null,
                                    tint = if (sel) Color(0xFFFF3B30) else Color.White,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(if (sel) Color.White else Color.Transparent, RoundedCornerShape(50)),
                                )
                                if (!sel) Text(
                                    "Giữ", color = Color.White, fontSize = 11.sp,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
