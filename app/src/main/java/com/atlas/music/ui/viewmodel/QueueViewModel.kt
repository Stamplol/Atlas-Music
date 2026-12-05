package com.atlas.music.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.music.data.db.TrackEntity
import com.atlas.music.di.ServiceLocator
import com.atlas.music.util.QueueEntry
import com.atlas.music.util.QueueMath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class QueueViewModel : ViewModel() {
    private val _entries = MutableStateFlow<List<QueueEntry>>(emptyList())
    val entries: StateFlow<List<QueueEntry>> = _entries.asStateFlow()

    val tracks: StateFlow<List<TrackEntity>> = MutableStateFlow<List<TrackEntity>>(emptyList()).also { mirror ->
        viewModelScope.launch {
            _entries.collect { list -> mirror.value = list.map { it.track } }
        }
    }

    init {
        viewModelScope.launch {
            ServiceLocator.playbackConnection.queueVersion.collect {
                refresh()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val connection = ServiceLocator.playbackConnection
            val ids = connection.queueTrackIds()
            _entries.value = if (ids.isEmpty()) {
                emptyList()
            } else {
                val byId = ServiceLocator.musicRepository.getTracks(ids.distinct()).associateBy { it.id }
                QueueMath.buildQueueEntries(ids, byId)
            }
        }
    }

    fun playAt(index: Int) {
        ServiceLocator.playbackConnection.jumpToQueueIndex(index)
    }

    fun removeItem(index: Int) {
        val current = _entries.value
        if (index in current.indices) {
            val next = current.toMutableList().apply { removeAt(index) }
                .mapIndexed { idx, e -> e.copy(queueIndex = idx) }
            _entries.value = next
        }
        ServiceLocator.playbackConnection.removeQueueItem(index)
    }

    fun moveItem(from: Int, to: Int) {
        val current = _entries.value
        if (from !in current.indices || to !in current.indices || from == to) return
        val mutable = current.toMutableList()
        val moved = mutable.removeAt(from)
        mutable.add(to, moved)
        _entries.value = mutable.mapIndexed { idx, e -> e.copy(queueIndex = idx) }
        ServiceLocator.playbackConnection.moveQueueItem(from, to)
    }

    fun moveToPlayNext(index: Int) {
        val currentIdx = ServiceLocator.playbackConnection.state.value.currentQueueIndex
        val list = _entries.value
        if (index !in list.indices || index == currentIdx) return
        val target = if (index < currentIdx) currentIdx else (currentIdx + 1).coerceAtMost(list.lastIndex)
        if (target != index) moveItem(index, target)
    }

    fun shuffleUpNext() {
        ServiceLocator.playbackConnection.shuffleUpNext()
        refresh()
    }

    fun clearUpNext() {
        ServiceLocator.playbackConnection.clearUpNext()
        refresh()
    }

    fun clear() {
        _entries.value = emptyList()
        ServiceLocator.playbackConnection.clearQueue()
    }

    /** Saves the ordered queue as a new playlist. Returns the created playlist name, or null when empty. */
    suspend fun saveAsPlaylist(name: String): String? {
        val current = _entries.value
        if (current.isEmpty()) return null
        val trimmed = name.trim().ifBlank { null } ?: return null
        val playlistId = ServiceLocator.playlistRepository.create(trimmed)
        for (entry in current) {
            ServiceLocator.playlistRepository.addTrack(playlistId, entry.track.id)
        }
        return trimmed
    }
}
