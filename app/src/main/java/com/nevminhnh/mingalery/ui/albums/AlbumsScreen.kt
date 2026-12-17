package com.nevminhnh.mingalery.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.nevminhnh.mingalery.GalleryViewModel
import com.nevminhnh.mingalery.ui.components.EmptyState
import com.nevminhnh.mingalery.ui.components.OneUiScreen

@Composable
fun AlbumsScreen(vm: GalleryViewModel, onOpenAlbum: (Long) -> Unit, onOpenSmart: (String) -> Unit, bottomBar: @Composable () -> Unit) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val media by vm.media.collectAsStateWithLifecycle()
    val index by com.nevminhnh.mingalery.data.SmartIndex.entries.collectAsStateWithLifecycle()
    val smart = remember(media, index) {
        com.nevminhnh.mingalery.data.SmartIndex.smart.mapNotNull { sm ->
            val list = media.filter { com.nevminhnh.mingalery.data.SmartIndex.inSmart(sm, index[it.id]) }
            if (list.isEmpty()) null else Triple(sm, list.first(), list.size)
        }
    }
    val ctx = LocalContext.current
    OneUiScreen(title = "Album", subtitle = "${albums.size} album", bottomBar = bottomBar) { padding ->
        if (albums.isEmpty()) {
            EmptyState("Chưa có album", Modifier.padding(padding))
            return@OneUiScreen
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (smart.isNotEmpty()) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text("Album thông minh", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(smart.size) { i ->
                                val (sm, cover, count) = smart[i]
                                Column(Modifier.width(110.dp).clickable { onOpenSmart(sm.id) }) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(ctx).data(cover.uri).size(300).build(),
                                        contentDescription = sm.name, contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)),
                                    )
                                    Text(sm.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                                    Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Text("Thư mục", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 18.dp))
                    }
                }
            }
            items(albums, key = { it.id }) { a ->
                Column(Modifier.clickable { onOpenAlbum(a.id) }) {
                    AsyncImage(
                        model = remember(a.cover.uri) {
                            ImageRequest.Builder(ctx).data(a.cover.uri).size(512).build()
                        },
                        contentDescription = a.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                    Text(
                        a.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                    )
                    Text(
                        "${a.count}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}
