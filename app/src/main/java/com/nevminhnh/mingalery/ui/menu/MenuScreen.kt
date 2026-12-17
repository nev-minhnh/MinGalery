package com.nevminhnh.mingalery.ui.menu

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nevminhnh.mingalery.GalleryViewModel
import com.nevminhnh.mingalery.data.MediaItem
import com.nevminhnh.mingalery.ui.components.EmptyState
import com.nevminhnh.mingalery.ui.components.MediaGrid
import com.nevminhnh.mingalery.ui.components.OneUiScreen
import com.nevminhnh.mingalery.ui.components.SelectionBar
import com.nevminhnh.mingalery.ui.photos.SelectionAction

@Composable
private fun MenuRow(icon: ImageVector, title: String, detail: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = detail?.let { { Text(it) } },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun MenuCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) { content() }
}

@Composable
fun MenuScreen(vm: GalleryViewModel, onOpen: (String) -> Unit, bottomBar: @Composable () -> Unit) {
    val media by vm.media.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    }
    OneUiScreen(title = "Menu", bottomBar = bottomBar) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            item {
                MenuCard {
                    MenuRow(Icons.Outlined.Favorite, "Yêu thích", "${media.count { it.favorite }} mục") { onOpen("favorites") }
                    MenuRow(Icons.Outlined.Videocam, "Video", "${media.count { it.isVideo }} video") { onOpen("videos") }
                    MenuRow(Icons.Outlined.Delete, "Thùng rác", "Tự xóa sau 30 ngày") { onOpen("trash") }
                }
            }
            item {
                val idx by com.nevminhnh.mingalery.data.SmartIndex.entries.collectAsStateWithLifecycle()
                val prog by com.nevminhnh.mingalery.data.SmartIndex.progress.collectAsStateWithLifecycle()
                MenuCard {
                    MenuRow(Icons.Outlined.CleaningServices, "Dọn thư viện", "Tìm ảnh trùng và gần giống") { onOpen("cleanup") }
                    MenuRow(
                        Icons.Outlined.AutoAwesome, "Phân tích thư viện",
                        prog?.let { "Đang chạy: ${it.first}/${it.second}" }
                            ?: "Đã phân tích ${idx.size}/${media.size} · tự chạy khi sạc. Chạm để chạy ngay",
                    ) { vm.indexNow() }
                }
            }
            item {
                MenuCard {
                    MenuRow(Icons.Outlined.Info, "MinGalery $version", "Không quảng cáo, không gửi dữ liệu ra ngoài") {}
                }
            }
        }
    }
}

/** Trash: the system MediaStore trash, which the OS empties after 30 days. */
@Composable
fun TrashScreen(vm: GalleryViewModel, onBack: () -> Unit) {
    val items by vm.trash.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf(setOf<Long>()) }
    LaunchedEffect(Unit) { vm.refreshTrash() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        selected = emptySet()
        vm.refreshTrash()
        vm.refresh()
    }
    fun target(): List<MediaItem> = if (selected.isEmpty()) items else items.filter { it.id in selected }
    val now = System.currentTimeMillis() / 1000

    OneUiScreen(
        title = if (selected.isEmpty()) "Thùng rác" else "Đã chọn ${selected.size}",
        subtitle = if (selected.isEmpty()) "${items.size} mục · tự xóa sau 30 ngày" else null,
        navigationIcon = {
            if (selected.isEmpty()) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") }
            } else {
                IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Outlined.Close, "Bỏ chọn") }
            }
        },
        actions = {
            if (items.isNotEmpty() && selected.isEmpty()) {
                TextButton(onClick = {
                    launcher.launch(IntentSenderRequest.Builder(vm.deleteRequest(items.map { it.uri })).build())
                }) { Text("Dọn sạch") }
            }
        },
        bottomBar = {
            if (items.isNotEmpty()) {
                SelectionBar {
                    SelectionAction(if (selected.isEmpty()) "Khôi phục tất cả" else "Khôi phục", Icons.Outlined.Restore) {
                        launcher.launch(IntentSenderRequest.Builder(vm.restoreRequest(target().map { it.uri })).build())
                    }
                    SelectionAction(if (selected.isEmpty()) "Xóa tất cả" else "Xóa vĩnh viễn", Icons.Outlined.DeleteForever) {
                        launcher.launch(IntentSenderRequest.Builder(vm.deleteRequest(target().map { it.uri })).build())
                    }
                }
            }
        },
    ) { padding ->
        if (items.isEmpty()) {
            EmptyState("Thùng rác trống", Modifier.padding(padding))
        } else {
            MediaGrid(
                items = items,
                columns = 4,
                selected = selected,
                grouped = false,
                onOpen = { i -> val m = items[i]; selected = selected + m.id },
                onToggle = { m -> selected = if (m.id in selected) selected - m.id else selected + m.id },
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 8.dp,
                ),
                overlay = { m ->
                    if (m.expiresSec > 0) {
                        val days = ((m.expiresSec - now) / 86400).coerceAtLeast(0)
                        Text(
                            "$days ngày",
                            color = Color.White,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .background(Color(0x66000000), RoundedCornerShape(6.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                },
            )
        }
    }
}
