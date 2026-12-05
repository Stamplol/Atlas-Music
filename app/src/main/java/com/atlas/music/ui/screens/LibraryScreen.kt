package com.atlas.music.ui.screens

import com.atlas.music.ui.components.AtlasIconButton
import com.atlas.music.ui.components.TrackCoverArt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlas.music.data.db.PlaylistEntity
import com.atlas.music.data.db.SmartPlaylist
import com.atlas.music.data.db.TrackEntity
import com.atlas.music.ui.components.AlbumArt
import com.atlas.music.ui.components.TrackListContent
import com.atlas.music.ui.viewmodel.LibraryViewModel
import com.atlas.music.util.SortOption
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    tracks: List<com.atlas.music.data.db.TrackEntity>,
    sort: SortOption,
    onSetSort: (SortOption) -> Unit,
    onPlay: (com.atlas.music.data.db.TrackEntity, List<com.atlas.music.data.db.TrackEntity>, Int) -> Unit,
    onToggleFavorite: (com.atlas.music.data.db.TrackEntity) -> Unit,
    onPlayNext: (com.atlas.music.data.db.TrackEntity) -> Unit,
    onAddToQueue: (com.atlas.music.data.db.TrackEntity) -> Unit,
    onAddToPlaylist: (com.atlas.music.data.db.TrackEntity) -> Unit,
    onShowInfo: (com.atlas.music.data.db.TrackEntity) -> Unit,
    onEditTags: (com.atlas.music.data.db.TrackEntity) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmart: (SmartPlaylist) -> Unit,
    onOpenDuplicates: () -> Unit,
    initialTab: Int = 0,
    modifier: Modifier = Modifier,
) {
    var tab by remember(initialTab) { mutableStateOf(initialTab.coerceIn(0, 5)) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var showRebuildDialog by remember { mutableStateOf(false) }
    val state by viewModel.state.collectAsState()

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Library", fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold) },
            modifier = Modifier.statusBarsPadding(),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            actions = {
                if (tab == 0) {
                    Box {
                        AtlasIconButton(text = "Sort tracks", onClick = { sortMenuOpen = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort library")
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            SortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label, color = if (option == sort) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                                    onClick = { sortMenuOpen = false; onSetSort(option) },
                                )
                            }
                        }
                    }
                }
            },
        )
        val tabs = listOf("Songs", "Albums", "Artists", "Genres", "Folders", "Playlists")
        ScrollableTabRow(
            selectedTabIndex = tab,
            containerColor = MaterialTheme.colorScheme.surface,
            edgePadding = 12.dp,
        ) {
            tabs.forEachIndexed { index, label ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 12.sp,
                        )
                    },
                )
            }
        }

        val albumCoverTracks = remember(tracks) {
            tracks.groupBy { it.album }.mapValues { (_, albumTracks) ->
                albumTracks.firstOrNull { it.albumId != 0L } ?: albumTracks.firstOrNull()
            }
        }

        when (tab) {
            0 -> Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (tracks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${tracks.size} ${if (tracks.size == 1) "song" else "songs"} · ${sort.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = {
                                val shuffled = tracks.shuffled()
                                onPlay(shuffled.first(), shuffled, 0)
                            },
                        ) {
                            Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle all")
                        }
                    }
                }
                TrackListContent(
                    tracks = tracks,
                    onPlay = { track, _ -> onPlay(track, tracks, tracks.indexOf(track)) },
                    onToggleFavorite = onToggleFavorite,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                    onShowInfo = onShowInfo,
                    onEditTags = onEditTags,
                )
            }
            1 -> CountList(
                items = state.albumCounts.map { it.name to it.count },
                emptyTitle = "No albums found",
                emptyBody = "Albums appear here after you scan your library.",
                onClick = onOpenAlbum,
                rowKey = { "album-$it" },
                coverTrackForName = { name -> albumCoverTracks[name] },
            )
            2 -> CountList(
                items = state.artistCounts.map { it.name to it.count },
                emptyTitle = "No artists found",
                emptyBody = "Artists appear here after you scan your library.",
                onClick = onOpenArtist,
                rowKey = { "artist-$it" },
            )
            3 -> CountList(
                items = state.genreCounts.map { it.name to it.count },
                emptyTitle = "No genres found",
                emptyBody = "Genres appear here after you scan your library.",
                onClick = onOpenGenre,
                rowKey = { "genre-$it" },
            )
            4 -> FoldersList(
                folders = state.folders,
                onOpenFolder = onOpenFolder,
            )
            5 -> PlaylistsList(
                playlists = state.playlists,
                importMessage = state.playlistImportMessage,
                onDismissImportMessage = viewModel::dismissImportMessage,
                onCreate = { showCreatePlaylist = true },
                onImport = { showRebuildDialog = true },
                onOpenPlaylist = onOpenPlaylist,
                onOpenSmart = onOpenSmart,
                onOpenDuplicates = onOpenDuplicates,
            )
        }
    }

    if (showCreatePlaylist) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylist = false },
            onCreate = { name ->
                showCreatePlaylist = false
                viewModel.createPlaylist(name) { id -> onOpenPlaylist(id) }
            },
        )
    }

    if (showRebuildDialog) {
        com.atlas.music.ui.components.RebuildPlaylistDialog(
            initialConfirmed = state.authorizedDownloadConfirmed,
            busy = state.rebuildingPlaylist,
            onDismiss = { showRebuildDialog = false },
            onSubmit = { name, rawInput, confirmed, createFolder ->
                showRebuildDialog = false
                viewModel.rebuildPlaylist(name, rawInput, confirmed, createFolder)
            },
        )
    }
}

@Composable
private fun CountList(
    items: List<Pair<String, Int>>,
    emptyTitle: String,
    emptyBody: String,
    onClick: (String) -> Unit,
    rowKey: (String) -> String,
    coverTrackForName: ((String) -> TrackEntity?)? = null,
) {
    if (items.isEmpty()) {
        com.atlas.music.ui.components.EmptyState(emptyTitle, emptyBody)
        return
    }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 110.dp)) {
        items(items, key = { rowKey(it.first) }) { (name, count) ->
            CollectionRow(
                title = name,
                subtitle = "$count ${if (count == 1) "track" else "tracks"}",
                coverTrack = coverTrackForName?.invoke(name),
            ) { onClick(name) }
        }
    }
}

@Composable
private fun FoldersList(
    folders: List<com.atlas.music.data.db.FolderCount>,
    onOpenFolder: (String) -> Unit,
) {
    if (folders.isEmpty()) {
        com.atlas.music.ui.components.EmptyState("No folders indexed", "Folders appear when your audio files carry a folder path.")
        return
    }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 110.dp)) {
        items(folders, key = { "folder-${it.folder}" }) { folder ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onOpenFolder(folder.folder) }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(folder.folder, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${folder.count} ${if (folder.count == 1) "track" else "tracks"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PlaylistsList(
    playlists: List<PlaylistEntity>,
    importMessage: String?,
    onDismissImportMessage: () -> Unit,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmart: (SmartPlaylist) -> Unit,
    onOpenDuplicates: () -> Unit,
) {
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 110.dp)) {
        if (!importMessage.isNullOrBlank()) {
            item {
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable(onClick = onDismissImportMessage),
                ) {
                    Text(
                        importMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Auto mixes", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onImport) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import")
                    }
                    FilledTonalButton(onClick = onCreate) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New")
                    }
                }
            }
        }
        items(SmartPlaylist.entries, key = { "smart-${it.name}" }) { smart ->
            CollectionRow(title = smart.label, subtitle = "Updates automatically", icon = Icons.AutoMirrored.Filled.QueueMusic) { onOpenSmart(smart) }
        }
        item {
            Text(
                "Your playlists",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        items(playlists, key = { "playlist-${it.id}" }) { playlist ->
            CollectionRow(title = playlist.name, subtitle = playlist.description.ifBlank { "Playlist" }, icon = Icons.AutoMirrored.Filled.QueueMusic) { onOpenPlaylist(playlist.id) }
        }
        item {
            CollectionRow(
                title = "Duplicates",
                subtitle = "Find the same song saved twice",
                icon = Icons.Filled.ContentCopy,
                onClick = onOpenDuplicates,
            )
        }
    }
}

@Composable
private fun CollectionRow(
    title: String,
    subtitle: String,
    icon: ImageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
    coverTrack: TrackEntity? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (coverTrack != null) {
            TrackCoverArt(
                track = coverTrack,
                size = 44.dp,
                cornerRadius = 8.dp,
                showStrip = false,
            )
        } else {
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CreatePlaylistDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

