package com.nevminhnh.mingalery

import android.app.Application
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nevminhnh.mingalery.data.Album
import com.nevminhnh.mingalery.data.MediaItem
import com.nevminhnh.mingalery.data.MediaRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GalleryViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = MediaRepository(app)

    val media = MutableStateFlow<List<MediaItem>>(emptyList())
    val trash = MutableStateFlow<List<MediaItem>>(emptyList())
    val loading = MutableStateFlow(true)

    /** Photos per row in the Photos tab; levels follow the spec (1·3·4·6·9·12). */
    val columns = MutableStateFlow(4)

    val albums: StateFlow<List<Album>> = media
        .map { MediaRepository.albums(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The list the viewer pages through; set right before opening it. */
    var viewerItems: List<MediaItem> = emptyList()

    /** The photo the editor opens. */
    var editorItem: MediaItem? = null

    private var observing = false
    private var loadJob: Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(debounce = true)
    }

    /** The story the slideshow plays. */
    var currentStory: com.nevminhnh.mingalery.ui.smart.Story? = null

    fun indexNow() {
        viewModelScope.launch { com.nevminhnh.mingalery.data.SmartIndex.run(getApplication(), media.value) }
    }

    fun start() {
        com.nevminhnh.mingalery.data.SmartIndex.load(getApplication())
        com.nevminhnh.mingalery.data.SmartIndex.schedule(getApplication())
        if (!observing) {
            getApplication<Application>().contentResolver.registerContentObserver(
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true, observer,
            )
            observing = true
        }
        refresh()
    }

    fun refresh(debounce: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (debounce) delay(400)
            media.value = repo.load()
            loading.value = false
            if (trash.value.isNotEmpty()) trash.value = repo.load(trashed = true)
        }
    }

    fun refreshTrash() {
        viewModelScope.launch { trash.value = repo.load(trashed = true) }
    }

    fun zoomIn() {
        val i = LEVELS.indexOf(columns.value)
        if (i > 0) columns.value = LEVELS[i - 1]
    }

    fun zoomOut() {
        val i = LEVELS.indexOf(columns.value)
        if (i in 0 until LEVELS.lastIndex) columns.value = LEVELS[i + 1]
    }

    // --- system requests: each returns an IntentSender the UI launches for user consent ---

    private val resolver get() = getApplication<Application>().contentResolver

    fun trashRequest(uris: List<Uri>): IntentSender =
        MediaStore.createTrashRequest(resolver, uris, true).intentSender

    fun restoreRequest(uris: List<Uri>): IntentSender =
        MediaStore.createTrashRequest(resolver, uris, false).intentSender

    fun deleteRequest(uris: List<Uri>): IntentSender =
        MediaStore.createDeleteRequest(resolver, uris).intentSender

    fun favoriteRequest(uris: List<Uri>, favorite: Boolean): IntentSender =
        MediaStore.createFavoriteRequest(resolver, uris, favorite).intentSender

    override fun onCleared() {
        if (observing) getApplication<Application>().contentResolver.unregisterContentObserver(observer)
    }

    companion object {
        val LEVELS = listOf(1, 3, 4, 6, 9, 12)
    }
}
