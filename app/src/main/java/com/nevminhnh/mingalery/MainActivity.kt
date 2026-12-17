package com.nevminhnh.mingalery

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nevminhnh.mingalery.data.MediaItem
import com.nevminhnh.mingalery.ui.albums.AlbumsScreen
import com.nevminhnh.mingalery.ui.components.Access
import com.nevminhnh.mingalery.ui.components.mediaAccess
import com.nevminhnh.mingalery.ui.components.mediaPermissions
import com.nevminhnh.mingalery.ui.menu.MenuScreen
import com.nevminhnh.mingalery.ui.menu.TrashScreen
import com.nevminhnh.mingalery.ui.photos.GridScreen
import com.nevminhnh.mingalery.data.SmartIndex
import com.nevminhnh.mingalery.ui.editor.EditorScreen
import com.nevminhnh.mingalery.ui.smart.CleanupScreen
import com.nevminhnh.mingalery.ui.smart.SearchScreen
import com.nevminhnh.mingalery.ui.smart.SlideshowScreen
import com.nevminhnh.mingalery.ui.smart.StoriesScreen
import com.nevminhnh.mingalery.ui.theme.MinGaleryTheme
import com.nevminhnh.mingalery.ui.viewer.StandaloneViewer
import com.nevminhnh.mingalery.ui.viewer.ViewerScreen

class MainActivity : ComponentActivity() {

    private val vm: GalleryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val viewUri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data
        setContent {
            MinGaleryTheme {
                if (viewUri != null) {
                    val mime = intent.type ?: contentResolver.getType(viewUri) ?: ""
                    StandaloneViewer(viewUri, mime.startsWith("video"))
                } else {
                    Root(vm)
                }
            }
        }
    }
}

private data class Tab(val route: String, val label: String, val on: ImageVector, val off: ImageVector)

private val tabs = listOf(
    Tab("photos", "Ảnh", Icons.Filled.Image, Icons.Outlined.Image),
    Tab("albums", "Album", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    Tab("stories", "Câu chuyện", Icons.Filled.AutoStories, Icons.Outlined.AutoStories),
    Tab("menu", "Menu", Icons.Filled.Menu, Icons.Outlined.Menu),
)

@Composable
private fun Root(vm: GalleryViewModel) {
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(mediaAccess(ctx)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = mediaAccess(ctx)
    }
    // Re-check when returning from Settings or the system photo picker.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { access = mediaAccess(ctx) }
    }
    LaunchedEffect(access) { if (access != Access.NONE) vm.start() }

    if (access == Access.NONE) {
        PermissionScreen { request.launch(mediaPermissions()) }
        return
    }

    val nav = rememberNavController()
    val openViewer: (List<MediaItem>, Int) -> Unit = { list, i ->
        vm.viewerItems = list
        nav.navigate("viewer/$i")
    }
    val bottomBar: @Composable () -> Unit = { BottomTabs(nav) }
    val media by vm.media.collectAsStateWithLifecycle()

    NavHost(nav, startDestination = "photos") {
        composable("photos") {
            GridScreen(
                vm = vm,
                title = "Ảnh",
                items = media,
                onOpenViewer = openViewer,
                bottomBar = bottomBar,
                extraActions = { IconButton(onClick = { nav.navigate("search") }) { Icon(Icons.Outlined.Search, "Tìm kiếm") } },
                banner = if (access == Access.PARTIAL) {
                    { PartialBanner { request.launch(mediaPermissions()) } }
                } else null,
            )
        }
        composable("albums") {
            AlbumsScreen(vm, onOpenAlbum = { nav.navigate("album/$it") }, onOpenSmart = { nav.navigate("smart/$it") }, bottomBar = bottomBar)
        }
        composable("menu") {
            MenuScreen(vm, onOpen = { nav.navigate(it) }, bottomBar = bottomBar)
        }
        composable("album/{id}") { entry ->
            val id = entry.arguments?.getString("id")?.toLongOrNull() ?: 0L
            val list = media.filter { it.bucketId == id }
            GridScreen(vm, list.firstOrNull()?.bucketName ?: "Album", list, openViewer, onBack = { nav.popBackStack() })
        }
        composable("favorites") {
            GridScreen(vm, "Yêu thích", media.filter { it.favorite }, openViewer, onBack = { nav.popBackStack() })
        }
        composable("videos") {
            GridScreen(vm, "Video", media.filter { it.isVideo }, openViewer, onBack = { nav.popBackStack() })
        }
        composable("editor") {
            val item = vm.editorItem
            if (item == null) LaunchedEffect(Unit) { nav.popBackStack() }
            else EditorScreen(item, onClose = { nav.popBackStack() })
        }
        composable("stories") {
            StoriesScreen(vm, onOpen = { st -> vm.currentStory = st; nav.navigate("story") }, bottomBar = bottomBar)
        }
        composable("story") {
            val st = vm.currentStory
            if (st == null) LaunchedEffect(Unit) { nav.popBackStack() } else SlideshowScreen(st, onClose = { nav.popBackStack() })
        }
        composable("search") {
            SearchScreen(vm, openViewer, onBack = { nav.popBackStack() })
        }
        composable("cleanup") {
            CleanupScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("smart/{id}") { entry ->
            val id = entry.arguments?.getString("id")
            val sm = SmartIndex.smart.firstOrNull { it.id == id }
            val index by SmartIndex.entries.collectAsStateWithLifecycle()
            val list = if (sm == null) emptyList() else media.filter { SmartIndex.inSmart(sm, index[it.id]) }
            GridScreen(vm, sm?.name ?: "Album", list, openViewer, onBack = { nav.popBackStack() })
        }
        composable("trash") {
            TrashScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("viewer/{index}") { entry ->
            val index = entry.arguments?.getString("index")?.toIntOrNull() ?: 0
            ViewerScreen(vm, index, onBack = { nav.popBackStack() }, onEdit = { item ->
                vm.editorItem = item
                nav.navigate("editor")
            })
        }
    }
}

@Composable
private fun BottomTabs(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
        tabs.forEach { t ->
            val sel = current == t.route
            NavigationBarItem(
                selected = sel,
                onClick = {
                    if (!sel) {
                        nav.navigate(t.route) {
                            popUpTo("photos") { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = { Icon(if (sel) t.on else t.off, t.label) },
                label = { Text(t.label) },
                colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }
    }
}

@Composable
private fun PermissionScreen(onGrant: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("MinGalery", style = MaterialTheme.typography.displaySmall)
        Text(
            "Cho phép truy cập ảnh và video để xem thư viện. Mọi thứ chỉ nằm trên máy của bạn.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp),
        )
        Button(onClick = onGrant) { Text("Cho phép") }
    }
}

@Composable
private fun PartialBanner(onMore: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Bạn chỉ cho phép một phần ảnh.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onMore) { Text("Cho phép thêm") }
    }
}
