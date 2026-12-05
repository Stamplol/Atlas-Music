@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
package com.atlas.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.atlas.music.data.db.DownloadStatus
import com.atlas.music.data.db.DownloadTaskEntity
import com.atlas.music.data.db.TrackEntity
import com.atlas.music.downloads.PlaylistSearchItem
import com.atlas.music.downloads.SearchResultItem
import com.atlas.music.ui.components.AtlasIconButton
import com.atlas.music.ui.components.EmptyState
import com.atlas.music.ui.components.SectionHeader
import com.atlas.music.ui.components.TrackRow
import com.atlas.music.ui.viewmodel.SearchScope
import com.atlas.music.ui.viewmodel.SearchUiState
import com.atlas.music.util.DownloadStateMachine
import com.atlas.music.util.Format
import com.atlas.music.util.UrlValidator

@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSetScope: (SearchScope) -> Unit,
    onSearchOnline: () -> Unit,
    onAddOnlineSong: (SearchResultItem) -> Unit,
    onAddOnlinePlaylist: (PlaylistSearchItem) -> Unit,
    onPlayCompletedTask: (DownloadTaskEntity) -> Unit,
    onConfirmConsent: () -> Unit,
    onCancelConsent: () -> Unit,
    onOpenDownloads: () -> Unit,
    onClear: () -> Unit,
    onPlay: (TrackEntity, List<TrackEntity>, Int) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onShowInfo: (TrackEntity) -> Unit,
    onEditTags: (TrackEntity) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Search", fontWeight = FontWeight.ExtraBold) },
            actions = {
                TextButton(onClick = onOpenDownloads) { Text("Queue") }
            },
            modifier = Modifier.statusBarsPadding(),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )

        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("Search your library or add from YouTube / SoundCloud…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    AtlasIconButton(text = "Clear search", onClick = onClear) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearchOnline() }),
            shape = RoundedCornerShape(14.dp),
        )

        // Scope strip: All | Library | YouTube | Playlists | SoundCloud
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchScope.entries.forEach { scope ->
                FilterChip(
                    selected = state.scope == scope,
                    onClick = { onSetScope(scope) },
                    label = { Text(scope.label) },
                )
            }
        }

        state.statusBanner?.let { banner ->
            Text(
                banner,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        state.onlineError?.let { err ->
            Text(
                err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        if (state.query.isBlank()) {
            EmptyState(
                title = "Find or add music",
                body = "Local matches appear instantly as you type. Press Search on the keyboard or pick YouTube / Playlists to add new music directly to your library.",
            )
            return
        }

        val showLocal = state.scope == SearchScope.ALL || state.scope == SearchScope.LIBRARY
        val showOnline = state.scope != SearchScope.LIBRARY
        val local = state.results
        val hasLocal = local.tracks.isNotEmpty() || local.albums.isNotEmpty() ||
            local.artists.isNotEmpty() || local.genres.isNotEmpty()
        val hasOnlineSongs = state.onlineSongs.isNotEmpty() && state.scope != SearchScope.PLAYLISTS
        val hasOnlinePlaylists = state.onlinePlaylists.isNotEmpty() && state.scope == SearchScope.PLAYLISTS

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 120.dp),
        ) {
            // Instant trigger banner to search online seamlessly when typing
            if (showOnline) {
                item {
                    OnlineSearchPromptRow(
                        query = state.query,
                        scope = state.scope,
                        searching = state.searchingOnline,
                        onSearch = onSearchOnline,
                    )
                }
            }

            if (hasOnlinePlaylists) {
                item { SectionHeader("YouTube playlists") }
                items(state.onlinePlaylists, key = { "opl-${it.id}" }) { pl ->
                    OnlinePlaylistRow(
                        playlist = pl,
                        onDownloadPlaylist = { onAddOnlinePlaylist(pl) },
                    )
                }
            }

            if (hasOnlineSongs) {
                item {
                    SectionHeader(
                        if (state.scope == SearchScope.SOUNDCLOUD) "SoundCloud tracks" else "YouTube · Tap Add to save to library"
                    )
                }
                items(state.onlineSongs, key = { "os-${it.id}-${it.url}" }) { item ->
                    val key = UrlValidator.parse(item.url)?.stableKey ?: item.id
                    val task = state.tasksByVideoId[key]
                    OnlineSongRow(
                        item = item,
                        task = task,
                        onAdd = { onAddOnlineSong(item) },
                        onPlayCompleted = { if (task != null) onPlayCompletedTask(task) },
                    )
                }
            }

            if (showLocal && hasLocal) {
                if (local.tracks.isNotEmpty()) {
                    item { SectionHeader("Songs in your library") }
                    items(local.tracks, key = { "t-${it.id}" }) { track ->
                        TrackRow(
                            track = track,
                            onPlay = { onPlay(track, local.tracks, local.tracks.indexOf(track)) },
                            onToggleFavorite = onToggleFavorite,
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onAddToPlaylist = onAddToPlaylist,
                            onShowInfo = onShowInfo,
                            onEditTags = onEditTags,
                        )
                    }
                }
                if (local.albums.isNotEmpty()) {
                    item { SectionHeader("Albums") }
                    items(local.albums, key = { "al-$it" }) { album ->
                        SearchResultRow(title = album, subtitle = "Album", onClick = { onOpenAlbum(album) })
                    }
                }
                if (local.artists.isNotEmpty()) {
                    item { SectionHeader("Artists") }
                    items(local.artists, key = { "ar-$it" }) { artist ->
                        SearchResultRow(title = artist, subtitle = "Artist", onClick = { onOpenArtist(artist) })
                    }
                }
                if (local.genres.isNotEmpty()) {
                    item { SectionHeader("Genres") }
                    items(local.genres, key = { "g-$it" }) { genre ->
                        SearchResultRow(title = genre, subtitle = "Genre", onClick = { onOpenGenre(genre) })
                    }
                }
            } else if (!state.searchingLocal && !state.searchingOnline && !hasOnlineSongs && !hasOnlinePlaylists) {
                item {
                    EmptyState(
                        title = "No local matches for “${state.query}”",
                        body = if (showOnline) "Tap Search online above to find and add it straight into your library."
                        else "Try a different spelling or switch scope to All / YouTube.",
                    )
                }
            }
        }
    }

    if (state.pendingConsentAction != null) {
        AlertDialog(
            onDismissRequest = onCancelConsent,
            title = { Text("Authorized download confirmation") },
            text = {
                Text(
                    "Atlas Music saves only tracks you own, created, or are permitted to download (SoundCloud enforces Creative Commons automatically). Confirm once for this device?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(onClick = onConfirmConsent) { Text("Confirm & Add to Library") }
            },
            dismissButton = {
                TextButton(onClick = onCancelConsent) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun OnlineSearchPromptRow(
    query: String,
    scope: SearchScope,
    searching: Boolean,
    onSearch: () -> Unit,
) {
    val label = when (scope) {
        SearchScope.PLAYLISTS -> "Find YouTube playlists for “${query.take(36)}”"
        SearchScope.SOUNDCLOUD -> "Search SoundCloud for “${query.take(36)}”"
        else -> "Search YouTube & add “${query.take(36)}”"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = !searching, onClick = onSearch)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(Icons.Filled.CloudQueue, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (searching) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Text("Go", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun OnlineSongRow(
    item: SearchResultItem,
    task: DownloadTaskEntity?,
    onAdd: () -> Unit,
    onPlayCompleted: () -> Unit,
) {
    val isActive = task != null && DownloadStateMachine.isActive(task.status)
    val isCompleted = task?.status == DownloadStatus.COMPLETED
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            AsyncImage(
                model = item.thumbnailUrl.takeIf { it.isNotBlank() },
                contentDescription = null,
                modifier = Modifier.size(width = 62.dp, height = 44.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    item.uploader + if (item.durationSec > 0) "  ·  ${Format.duration(item.durationSec * 1000L)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                isCompleted -> {
                    FilledTonalButton(onClick = onPlayCompleted, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play")
                    }
                }
                isActive -> {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("${(task!!.progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                else -> {
                    OutlinedButton(onClick = onAdd, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                        Icon(Icons.Filled.AddCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
    }
}

@Composable
private fun OnlinePlaylistRow(
    playlist: PlaylistSearchItem,
    onDownloadPlaylist: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        AsyncImage(
            model = playlist.thumbnailUrl.takeIf { it.isNotBlank() },
            contentDescription = null,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(playlist.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(playlist.uploader)
                    if (playlist.trackCount > 0) append("  ·  ${playlist.trackCount} tracks")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(onClick = onDownloadPlaylist, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Save all")
        }
    }
}

@Composable
private fun SearchResultRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
