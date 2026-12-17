package com.nevminhnh.mingalery.ui.viewer

import android.net.Uri
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.nevminhnh.mingalery.GalleryViewModel
import com.nevminhnh.mingalery.data.MediaItem
import com.nevminhnh.mingalery.ui.photos.shareItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pinch, pan and double-tap zoom. Reports whether it is zoomed so the pager can lock. */
@Composable
fun Zoomable(
    modifier: Modifier = Modifier,
    onZoomedChange: (Boolean) -> Unit = {},
    onTap: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset, s: Float): Offset {
        val maxX = size.width * (s - 1f) / 2f
        val maxY = size.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        if (scale > 1f) {
                            scale = 1f; offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            val center = Offset(size.width / 2f, size.height / 2f)
                            offset = clamp((center - tap) * 1.5f, scale)
                        }
                        onZoomedChange(scale > 1f)
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || scale > 1f) {
                            val z = event.calculateZoom()
                            val p = event.calculatePan()
                            scale = (scale * z).coerceIn(1f, 8f)
                            offset = if (scale <= 1f) Offset.Zero else clamp(offset + p, scale)
                            onZoomedChange(scale > 1f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                translationX = offset.x; translationY = offset.y
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(uri: Uri, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(androidx.media3.common.MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { c ->
            PlayerView(c).apply {
                this.player = player
                setShowNextButton(false)
                setShowPreviousButton(false)
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
private fun Page(item: MediaItem, playing: Boolean, onPlay: () -> Unit, onZoomed: (Boolean) -> Unit, onTap: () -> Unit) {
    val ctx = LocalContext.current
    if (item.isVideo && playing) {
        VideoPlayer(item.uri)
        return
    }
    Zoomable(onZoomedChange = onZoomed, onTap = onTap) {
        AsyncImage(
            model = remember(item.uri) { ImageRequest.Builder(ctx).data(item.uri).build() },
            contentDescription = item.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
    if (item.isVideo) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(72.dp)
                    .background(Color(0x80000000), CircleShape)
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PlayArrow, "Phát", tint = Color.White, modifier = Modifier.size(40.dp)) }
        }
    }
}

@Composable
private fun BarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, label, tint = tint) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(vm: GalleryViewModel, startIndex: Int, onBack: () -> Unit, onEdit: (MediaItem) -> Unit = {}) {
    val ctx = LocalContext.current
    val items = remember { vm.viewerItems }
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, items.lastIndex)) { items.size }
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var playingId by remember { mutableStateOf<Long?>(null) }
    var showInfo by remember { mutableStateOf(false) }
    var favOverride by remember { mutableStateOf(mapOf<Long, Boolean>()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK && pendingDelete) onBack()
        pendingDelete = false
    }
    LaunchedEffect(pager.currentPage) { playingId = null; zoomed = false }
    BackHandler(enabled = playingId != null) { playingId = null }

    val current = items[pager.currentPage]
    val isFav = favOverride[current.id] ?: current.favorite

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            key = { items[it].id },
        ) { page ->
            val item = items[page]
            Page(
                item = item,
                playing = playingId == item.id,
                onPlay = { playingId = item.id },
                onZoomed = { zoomed = it },
                onTap = { chrome = !chrome },
            )
        }

        AnimatedVisibility(visible = chrome && playingId == null, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0x66000000))
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarButton(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại", onClick = onBack)
                    Column(Modifier.weight(1f)) {
                        Text(
                            SimpleDateFormat("d 'thg' M, yyyy · HH:mm", Locale.getDefault()).format(Date(current.dateMs)),
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(current.bucketName, color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodySmall)
                    }
                    BarButton(Icons.Outlined.Info, "Thông tin") { showInfo = true }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0x66000000))
                        .navigationBarsPadding()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    BarButton(
                        if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        "Yêu thích",
                        tint = if (isFav) Color(0xFFFF5A6E) else Color.White,
                    ) {
                        favOverride = favOverride + (current.id to !isFav)
                        launcher.launch(IntentSenderRequest.Builder(vm.favoriteRequest(listOf(current.uri), !isFav)).build())
                    }
                    BarButton(Icons.Outlined.Edit, "Sửa", tint = if (current.isVideo) Color(0x66FFFFFF) else Color.White) {
                        if (!current.isVideo) onEdit(current)
                    }
                    BarButton(Icons.Outlined.Share, "Chia sẻ") { shareItems(ctx, listOf(current)) }
                    BarButton(Icons.Outlined.Delete, "Xóa") {
                        pendingDelete = true
                        launcher.launch(IntentSenderRequest.Builder(vm.trashRequest(listOf(current.uri))).build())
                    }
                }
            }
        }
    }

    if (showInfo) {
        ModalBottomSheet(onDismissRequest = { showInfo = false }) { InfoSheet(current) }
    }
}

private var pendingDelete = false

private data class Exif(val rows: List<Pair<String, String>>)

@Composable
fun InfoSheet(item: MediaItem) {
    val ctx = LocalContext.current
    val exif by produceState(Exif(emptyList()), item.uri) {
        value = withContext(Dispatchers.IO) {
            if (item.isVideo) return@withContext Exif(emptyList())
            runCatching {
                val uri = runCatching { MediaStore.setRequireOriginal(item.uri) }.getOrDefault(item.uri)
                ctx.contentResolver.openInputStream(uri)?.use { s ->
                    val e = ExifInterface(s)
                    val rows = mutableListOf<Pair<String, String>>()
                    val camera = listOfNotNull(e.getAttribute(ExifInterface.TAG_MAKE), e.getAttribute(ExifInterface.TAG_MODEL))
                        .joinToString(" ")
                    if (camera.isNotBlank()) rows += "Máy ảnh" to camera
                    val parts = listOfNotNull(
                        e.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                        e.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let {
                            if (it < 1) "1/${(1 / it).toInt()}s" else "${it}s"
                        },
                        e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" },
                        e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let { "${"%.1f".format(it)} mm" },
                    )
                    if (parts.isNotEmpty()) rows += "Thông số" to parts.joinToString(" · ")
                    e.latLong?.let { rows += "Vị trí" to "%.5f, %.5f".format(it[0], it[1]) }
                    Exif(rows)
                } ?: Exif(emptyList())
            }.getOrDefault(Exif(emptyList()))
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text(
            SimpleDateFormat("EEEE, d 'thg' M, yyyy · HH:mm", Locale.getDefault()).format(Date(item.dateMs)),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.size(12.dp))
        InfoRow("Tên", item.name)
        InfoRow("Album", item.bucketName)
        InfoRow("Kích thước", "${item.width} × ${item.height} · ${Formatter.formatShortFileSize(ctx, item.size)}")
        if (item.isVideo) InfoRow("Thời lượng", com.nevminhnh.mingalery.ui.components.formatDuration(item.durationMs))
        exif.rows.forEach { (k, v) -> InfoRow(k, v) }
        if (!item.isVideo) OcrSection(item)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.35f))
        Text(value, modifier = Modifier.weight(0.65f))
    }
}

/** Opened from another app (ACTION_VIEW): one image or video, no library around it. */
@Composable
fun StandaloneViewer(uri: Uri, isVideo: Boolean) {
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (isVideo) {
            VideoPlayer(uri)
        } else {
            Zoomable {
                AsyncImage(
                    model = remember(uri) { ImageRequest.Builder(ctx).data(uri).build() },
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Text found in the photo, from the smart index or recognised on demand; copyable. */
@Composable
private fun OcrSection(item: MediaItem) {
    val ctx = LocalContext.current
    val indexed = com.nevminhnh.mingalery.data.SmartIndex.entries.value[item.id]?.text
    var text by remember(item.id) { mutableStateOf(indexed) }
    var running by remember { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Spacer(Modifier.size(12.dp))
    Text("Văn bản trong ảnh", style = MaterialTheme.typography.titleSmall)
    when {
        text == null -> androidx.compose.material3.TextButton(enabled = !running, onClick = {
            running = true
            scope.launch {
                text = runCatching {
                    val bmp = withContext(Dispatchers.IO) { com.nevminhnh.mingalery.edit.Renderer.decode(ctx, item.uri, 2400) }
                    val client = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
                    kotlinx.coroutines.suspendCancellableCoroutine<String> { c ->
                        client.process(com.google.mlkit.vision.common.InputImage.fromBitmap(bmp, 0))
                            .addOnSuccessListener { c.resumeWith(Result.success(it.text)) }
                            .addOnFailureListener { c.resumeWith(Result.success("")) }
                    }.also { client.close() }
                }.getOrDefault("")
                running = false
            }
        }) { Text(if (running) "Đang nhận chữ…" else "Nhận chữ") }
        text!!.isBlank() -> Text("Không thấy chữ", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> {
            androidx.compose.foundation.text.selection.SelectionContainer { Text(text!!, style = MaterialTheme.typography.bodySmall) }
            androidx.compose.material3.TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(text!!)) }) { Text("Sao chép") }
        }
    }
}
