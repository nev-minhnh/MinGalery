package com.nevminhnh.mingalery.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.nevminhnh.mingalery.data.MediaItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------------------------------------------------------------- header

/** One UI screen: a tall header that collapses into a small bar as the content scrolls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OneUiScreen(
    title: String,
    subtitle: String? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val bg = MaterialTheme.colorScheme.background
    Scaffold(
        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
        containerColor = bg,
        topBar = {
            LargeTopAppBar(
                title = {
                    val expanded = behavior.state.collapsedFraction < 0.5f
                    Column {
                        Text(
                            title,
                            fontSize = if (expanded) 34.sp else 20.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (expanded && subtitle != null) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = navigationIcon,
                actions = actions,
                expandedHeight = 220.dp,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = bg,
                    scrolledContainerColor = bg,
                ),
                scrollBehavior = behavior,
            )
        },
        bottomBar = bottomBar,
        content = content,
    )
}

// ---------------------------------------------------------------- grid

private sealed interface Row2 {
    data class Header(val key: String, val label: String) : Row2
    data class Cell(val item: MediaItem, val index: Int) : Row2
}

private val dayFmt = DateTimeFormatter.ofPattern("EEE, d 'thg' M, yyyy")
private val monthFmt = DateTimeFormatter.ofPattern("'Tháng' M, yyyy")

private fun localDate(ms: Long): LocalDate =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayLabel(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> "Hôm nay"
        today.minusDays(1) -> "Hôm qua"
        else -> d.format(dayFmt)
    }
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    else "%d:%02d".format(s / 60, s % 60)
}

/**
 * Photo grid grouped by day (by month at 9+ per row). Pinch to change density;
 * long-press to start selecting.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGrid(
    items: List<MediaItem>,
    columns: Int,
    selected: Set<Long>,
    onOpen: (Int) -> Unit,
    onToggle: (MediaItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    grouped: Boolean = true,
    state: LazyGridState = rememberLazyGridState(),
    onZoomIn: (() -> Unit)? = null,
    onZoomOut: (() -> Unit)? = null,
    overlay: (@Composable BoxScope.(MediaItem) -> Unit)? = null,
) {
    val byMonth = columns >= 9
    val rows = remember(items, byMonth, grouped) {
        val out = ArrayList<Row2>(items.size + 64)
        var last: LocalDate? = null
        items.forEachIndexed { i, m ->
            if (grouped) {
                val d = localDate(m.dateMs).let { if (byMonth) it.withDayOfMonth(1) else it }
                if (d != last) {
                    out += Row2.Header("h$d", if (byMonth) d.format(monthFmt) else dayLabel(d))
                    last = d
                }
            }
            out += Row2.Cell(m, i)
        }
        out
    }
    val zoomIn by rememberUpdatedState(onZoomIn)
    val zoomOut by rememberUpdatedState(onZoomOut)
    val selecting = selected.isNotEmpty()
    val gap = if (columns >= 6) 1.dp else 2.dp
    val corner = if (columns >= 6) 0.dp else 4.dp
    val thumbSize = if (columns <= 3) 640 else if (columns <= 6) 320 else 192
    val ctx = LocalContext.current

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Pinch on the Initial pass so the grid does not scroll while zooming.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var acc = 1f
                    var done = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            acc *= event.calculateZoom()
                            if (!done && acc > 1.25f) { zoomIn?.invoke(); done = true }
                            if (!done && acc < 0.8f) { zoomOut?.invoke(); done = true }
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        items(
            rows,
            key = { r -> if (r is Row2.Header) r.key else (r as Row2.Cell).item.id },
            span = { r -> GridItemSpan(if (r is Row2.Header) maxLineSpan else 1) },
            contentType = { r -> if (r is Row2.Header) 0 else 1 },
        ) { r ->
            when (r) {
                is Row2.Header -> Text(
                    r.label,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp),
                )
                is Row2.Cell -> {
                    val m = r.item
                    val isSel = m.id in selected
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(corner))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .combinedClickable(
                                onClick = { if (selecting) onToggle(m) else onOpen(r.index) },
                                onLongClick = { onToggle(m) },
                            ),
                    ) {
                        AsyncImage(
                            model = remember(m.uri, thumbSize) {
                                ImageRequest.Builder(ctx).data(m.uri).size(thumbSize).build()
                            },
                            contentDescription = m.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(if (isSel) 8.dp else 0.dp)
                                .clip(RoundedCornerShape(if (isSel) 8.dp else 0.dp)),
                        )
                        if (m.isVideo && columns <= 6) {
                            Text(
                                formatDuration(m.durationMs),
                                color = Color.White,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .background(Color(0x66000000), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                        if (m.favorite && columns <= 6) {
                            Icon(
                                Icons.Filled.Favorite, null,
                                tint = Color.White,
                                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(14.dp),
                            )
                        }
                        overlay?.invoke(this, m)
                        if (selecting) {
                            Icon(
                                if (isSel) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                                null,
                                tint = if (isSel) MaterialTheme.colorScheme.primary else Color.White,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .size(20.dp)
                                    .background(if (isSel) Color.White else Color.Transparent, CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- permissions

enum class Access { NONE, PARTIAL, FULL }

fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    else -> arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
}

fun mediaAccess(ctx: Context): Access {
    fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 33 &&
            has(Manifest.permission.READ_MEDIA_IMAGES) && has(Manifest.permission.READ_MEDIA_VIDEO) -> Access.FULL
        Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.PARTIAL
        Build.VERSION.SDK_INT < 33 && has(Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.FULL
        else -> Access.NONE
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SelectionBar(actions: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        content = actions,
    )
}
