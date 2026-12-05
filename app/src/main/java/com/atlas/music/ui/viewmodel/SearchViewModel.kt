package com.atlas.music.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.music.data.db.DownloadStatus
import com.atlas.music.data.db.DownloadTaskEntity
import com.atlas.music.data.repo.MusicRepository
import com.atlas.music.di.ServiceLocator
import com.atlas.music.downloads.PlaylistSearchItem
import com.atlas.music.downloads.SearchResultItem
import com.atlas.music.util.DownloadStateMachine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchScope(val label: String) {
    ALL("All"),
    LIBRARY("Library"),
    YOUTUBE("YouTube"),
    PLAYLISTS("Playlists"),
    SOUNDCLOUD("SoundCloud"),
}

data class SearchUiState(
    val query: String = "",
    val scope: SearchScope = SearchScope.ALL,
    val searchingLocal: Boolean = false,
    val searchingOnline: Boolean = false,
    val results: MusicRepository.SearchResults = MusicRepository.SearchResults(),
    val onlineSongs: List<SearchResultItem> = emptyList(),
    val onlinePlaylists: List<PlaylistSearchItem> = emptyList(),
    val onlineError: String? = null,
    val tasksByVideoId: Map<String, DownloadTaskEntity> = emptyMap(),
    val authorizedDownloadConfirmed: Boolean = false,
    val pendingConsentAction: (() -> Unit)? = null,
    val statusBanner: String? = null,
)

class SearchViewModel : ViewModel() {
    private val repo = ServiceLocator.musicRepository
    private val downloadManager = ServiceLocator.downloadManager
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var localJob: Job? = null
    private var onlineJob: Job? = null

    init {
        viewModelScope.launch {
            downloadManager.tasks.collect { list ->
                val map = list.associateBy { it.videoId }
                _state.value = _state.value.copy(tasksByVideoId = map)
            }
        }
        viewModelScope.launch {
            ServiceLocator.settings.settings.collect { s ->
                _state.value = _state.value.copy(authorizedDownloadConfirmed = s.authorizedDownloadConfirmed)
            }
        }
    }

    fun applySeedQuery(query: String, triggerOnline: Boolean) {
        val clean = query.trim()
        if (clean.isBlank()) {
            _state.value = _state.value.copy(scope = SearchScope.YOUTUBE)
            return
        }
        _state.value = _state.value.copy(
            query = clean,
            scope = if (triggerOnline) SearchScope.ALL else _state.value.scope,
            onlineSongs = emptyList(),
            onlinePlaylists = emptyList(),
            onlineError = null,
        )
        runLocalSearch(clean)
        if (triggerOnline) searchOnlineNow()
    }

    fun onQueryChange(value: String) {
        _state.value = _state.value.copy(
            query = value,
            searchingLocal = value.isNotBlank(),
            onlineError = null,
            statusBanner = null,
        )
        if (value.isBlank()) {
            localJob?.cancel()
            onlineJob?.cancel()
            _state.value = _state.value.copy(
                searchingLocal = false,
                searchingOnline = false,
                results = MusicRepository.SearchResults(),
                onlineSongs = emptyList(),
                onlinePlaylists = emptyList(),
            )
            return
        }
        runLocalSearch(value)
    }

    private fun runLocalSearch(query: String) {
        localJob?.cancel()
        localJob = viewModelScope.launch {
            delay(160)
            val res = repo.search(query)
            _state.value = _state.value.copy(searchingLocal = false, results = res)
        }
    }

    fun setScope(scope: SearchScope) {
        _state.value = _state.value.copy(scope = scope, onlineError = null)
        if (_state.value.query.isNotBlank() &&
            scope in setOf(SearchScope.YOUTUBE, SearchScope.PLAYLISTS, SearchScope.SOUNDCLOUD)
        ) {
            searchOnlineNow()
        }
    }

    fun searchOnlineNow() {
        val q = _state.value.query.trim()
        if (q.isBlank()) return
        onlineJob?.cancel()
        val scope = _state.value.scope
        _state.value = _state.value.copy(searchingOnline = true, onlineError = null)

        onlineJob = viewModelScope.launch {
            if (scope == SearchScope.PLAYLISTS) {
                val plRes = withContext(Dispatchers.IO) { downloadManager.searchPlaylists(q, limit = 8) }
                _state.value = _state.value.copy(
                    searchingOnline = false,
                    onlinePlaylists = plRes.entries,
                    onlineError = plRes.error,
                )
            } else {
                val provider = if (scope == SearchScope.SOUNDCLOUD) "soundcloud" else "youtube"
                val songRes = withContext(Dispatchers.IO) { downloadManager.search(q, provider, limit = 10) }
                _state.value = _state.value.copy(
                    searchingOnline = false,
                    onlineSongs = songRes.entries,
                    onlineError = songRes.error,
                )
            }
        }
    }

    fun addOnlineSongToLibrary(item: SearchResultItem) {
        executeWithConsent {
            viewModelScope.launch {
                val format = runCatching { ServiceLocator.settings.settings.first().downloadFormat }.getOrDefault("opus")
                runCatching {
                    downloadManager.enqueue(
                        url = item.url,
                        title = item.title,
                        uploader = item.uploader,
                        thumbnailUrl = item.thumbnailUrl,
                        format = format,
                    )
                }.onSuccess {
                    _state.value = _state.value.copy(
                        statusBanner = "Adding “${item.title.take(50)}” to your library…",
                        onlineError = null,
                    )
                }.onFailure { e ->
                    _state.value = _state.value.copy(onlineError = e.message ?: "Download could not start.")
                }
            }
        }
    }

    fun addOnlinePlaylistToLibrary(playlist: PlaylistSearchItem) {
        executeWithConsent {
            viewModelScope.launch {
                val format = runCatching { ServiceLocator.settings.settings.first().downloadFormat }.getOrDefault("opus")
                _state.value = _state.value.copy(statusBanner = "Reading playlist “${playlist.title.take(40)}”…")
                withContext(Dispatchers.IO) {
                    runCatching {
                        downloadManager.enqueuePlaylist(
                            url = playlist.url,
                            format = format,
                            createAtlasPlaylist = true,
                            playlistNameOverride = playlist.title,
                            createDedicatedFolder = true,
                        )
                    }
                }.onSuccess { res ->
                    _state.value = _state.value.copy(
                        statusBanner = "Saving “${playlist.title.take(40)}” (${res.enqueued} tracks) to Library > Playlists.",
                        onlineError = null,
                    )
                }.onFailure { e ->
                    _state.value = _state.value.copy(onlineError = e.message ?: "Could not queue playlist.")
                }
            }
        }
    }

    fun playCompletedTaskIfLocal(task: DownloadTaskEntity, onOpenQueueFallback: () -> Unit) {
        val path = task.outputPath ?: return
        viewModelScope.launch {
            val track = ServiceLocator.database.trackDao().byUri(path)
            if (track != null) {
                ServiceLocator.playbackConnection.playTracks(listOf(track), 0)
            } else {
                onOpenQueueFallback()
            }
        }
    }

    fun taskForItem(item: SearchResultItem): DownloadTaskEntity? {
        val key = com.atlas.music.util.UrlValidator.parse(item.url)?.stableKey ?: item.id
        return _state.value.tasksByVideoId[key]
    }

    fun isTaskActive(task: DownloadTaskEntity?): Boolean =
        task != null && DownloadStateMachine.isActive(task.status)

    fun isTaskDone(task: DownloadTaskEntity?): Boolean =
        task?.status == DownloadStatus.COMPLETED

    private fun executeWithConsent(action: () -> Unit) {
        if (_state.value.authorizedDownloadConfirmed) {
            action()
        } else {
            _state.value = _state.value.copy(pendingConsentAction = action)
        }
    }

    fun confirmConsentAndProceed() {
        val act = _state.value.pendingConsentAction
        _state.value = _state.value.copy(pendingConsentAction = null, authorizedDownloadConfirmed = true)
        viewModelScope.launch {
            ServiceLocator.settings.setAuthorizedDownloadConfirmed(true)
            act?.invoke()
        }
    }

    fun cancelConsentPrompt() {
        _state.value = _state.value.copy(pendingConsentAction = null)
    }

    fun dismissBanner() {
        _state.value = _state.value.copy(statusBanner = null, onlineError = null)
    }

    fun clear() {
        onQueryChange("")
    }
}
