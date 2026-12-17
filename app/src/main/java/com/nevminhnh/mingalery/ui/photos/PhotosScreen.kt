package com.nevminhnh.mingalery.ui.photos

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nevminhnh.mingalery.GalleryViewModel
import com.nevminhnh.mingalery.data.MediaItem
import com.nevminhnh.mingalery.ui.components.EmptyState
import com.nevminhnh.mingalery.ui.components.MediaGrid
import com.nevminhnh.mingalery.ui.components.OneUiScreen
import com.nevminhnh.mingalery.ui.components.SelectionBar

fun shareItems(ctx: Context, items: List<MediaItem>) {
    if (items.isEmpty()) return
    val intent = if (items.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = items[0].mime.ifEmpty { "*/*" }
            putExtra(Intent.EXTRA_STREAM, items[0].uri)
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (items.all { it.isVideo }) "video/*" else if (items.none { it.isVideo }) "image/*" else "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(items.map { it.uri }))
        }
    }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(intent, null))
}

@Composable
fun SelectionAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * A grid screen with One UI header and selection actions.
 * Used by the Photos tab, an album, Favourites and Videos.
 */
@Composable
fun GridScreen(
    vm: GalleryViewModel,
    title: String,
    items: List<MediaItem>,
    onOpenViewer: (List<MediaItem>, Int) -> Unit,
    onBack: (() -> Unit)? = null,
    banner: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    extraActions: @Composable () -> Unit = {},
) {
    val ctx = LocalContext.current
    val columns by vm.columns.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf(setOf<Long>()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        selected = emptySet()
    }
    val chosen = { items.filter { it.id in selected } }
    val photos = items.count { !it.isVideo }
    val videos = items.size - photos
    val subtitle = buildString {
        append("$photos ảnh")
        if (videos > 0) append(", $videos video")
    }

    OneUiScreen(
        title = if (selected.isEmpty()) title else "Đã chọn ${selected.size}",
        subtitle = if (selected.isEmpty()) subtitle else null,
        navigationIcon = {
            when {
                selected.isNotEmpty() -> IconButton(onClick = { selected = emptySet() }) {
                    Icon(Icons.Outlined.Close, "Bỏ chọn")
                }
                onBack != null -> IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại")
                }
            }
        },
        actions = {
            if (selected.isEmpty()) extraActions()
            if (selected.isNotEmpty()) {
                TextButton(onClick = {
                    selected = if (selected.size == items.size) emptySet() else items.map { it.id }.toSet()
                }) { Text(if (selected.size == items.size) "Bỏ chọn" else "Tất cả") }
            }
        },
        bottomBar = {
            if (selected.isNotEmpty()) {
                SelectionBar {
                    SelectionAction("Chia sẻ", Icons.Outlined.Share) { shareItems(ctx, chosen()) }
                    SelectionAction("Yêu thích", Icons.Outlined.FavoriteBorder) {
                        val list = chosen()
                        val fav = !list.all { it.favorite }
                        launcher.launch(IntentSenderRequest.Builder(vm.favoriteRequest(list.map { it.uri }, fav)).build())
                    }
                    SelectionAction("Xóa", Icons.Outlined.Delete) {
                        launcher.launch(IntentSenderRequest.Builder(vm.trashRequest(chosen().map { it.uri })).build())
                    }
                }
            } else {
                bottomBar()
            }
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding())) {
            banner?.invoke()
            if (items.isEmpty()) {
                EmptyState("Không có ảnh hoặc video")
            } else {
                MediaGrid(
                    items = items,
                    columns = columns,
                    selected = selected,
                    onOpen = { i -> onOpenViewer(items, i) },
                    onToggle = { m -> selected = if (m.id in selected) selected - m.id else selected + m.id },
                    contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 8.dp),
                    onZoomIn = vm::zoomIn,
                    onZoomOut = vm::zoomOut,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
