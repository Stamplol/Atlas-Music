package com.atlas.music.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.atlas.music.playback.PlayerUiState
import com.atlas.music.ui.components.AtlasIconButton
import com.atlas.music.ui.components.TrackCoverArt
import com.atlas.music.ui.theme.JetBrainsMono
import com.atlas.music.ui.viewmodel.QueueViewModel
import com.atlas.music.util.Format
import com.atlas.music.util.QueueEntry
import com.atlas.music.util.QueueMath
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun QueueScreen(
    viewModel: QueueViewModel,
    playerState: PlayerUiState,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    onPlayAt: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries by viewModel.entries.collectAsState()
    var showSaveDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var draggedKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val fallbackStepPx = with(density) { 68.dp.toPx() }

    LaunchedEffect(Unit) { viewModel.refresh() }

    val currentIdx = if (entries.isEmpty()) -1 else playerState.currentQueueIndex.coerceIn(0, entries.lastIndex)
    val upNextCount = if (currentIdx >= 0) (entries.size - 1 - currentIdx).coerceAtLeast(0) else 0
    val remainingMs = QueueMath.remainingTotalMs(entries, currentIdx.coerceAtLeast(0), playerState.positionMs)
    val upNextMs = QueueMath.upNextDurationMs(entries, currentIdx)

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Text(
                        "Queue · ${entries.size} ${if (entries.size == 1) "track" else "tracks"}",
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier.statusBarsPadding(),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    AtlasIconButton(text = "Close queue", onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = "Close queue")
                    }
                },
                actions = {
                    if (entries.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                playlistName = "Queue · ${entries.size} ${if (entries.size == 1) "track" else "tracks"}"
                                showSaveDialog = true
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save")
                        }
                        TextButton(onClick = viewModel::clear) {
                            Icon(Icons.Filled.ClearAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear")
                        }
                    }
                },
            )

            if (entries.isEmpty()) {
                com.atlas.music.ui.components.EmptyState(
                    title = "Queue is empty",
                    body = "Play something and it will show up here.",
                )
            } else {
                // Live summary + 1-tap queue management chips
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(
                        "Track #${currentIdx + 1} of ${entries.size}  ·  ${Format.totalDuration(remainingMs)} left",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AssistChip(
                            onClick = {
                                scope.launch {
                                    // Scroll cleanly to "NOW PLAYING" header above active card
                                    val targetItem = if (currentIdx > 0) currentIdx + 1 else 0
                                    listState.animateScrollToItem(targetItem.coerceAtLeast(0))
                                }
                            },
                            leadingIcon = { Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Current", maxLines = 1) },
                        )
                        if (upNextCount > 1) {
                            AssistChip(
                                onClick = {
                                    viewModel.shuffleUpNext()
                                    scope.launch { snackbarHostState.showSnackbar("Shuffled $upNextCount upcoming tracks") }
                                },
                                leadingIcon = { Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Shuffle next", maxLines = 1) },
                            )
                        }
                        if (upNextCount > 0) {
                            AssistChip(
                                onClick = {
                                    viewModel.clearUpNext()
                                    scope.launch { snackbarHostState.showSnackbar("Cleared $upNextCount upcoming tracks") }
                                },
                                leadingIcon = { Icon(Icons.Filled.ClearAll, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Clear next", maxLines = 1) },
                            )
                        }
                    }
                }

                val previousEntries = remember(entries, currentIdx) {
                    if (currentIdx > 0) entries.subList(0, currentIdx) else emptyList()
                }
                val currentEntry = entries.getOrNull(currentIdx)
                val upNextEntries = remember(entries, currentIdx) {
                    if (currentIdx in 0 until entries.lastIndex) entries.subList(currentIdx + 1, entries.size) else emptyList()
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
                ) {
                    if (previousEntries.isNotEmpty()) {
                        item(key = "hdr-prev") {
                            QueueSectionHeader("Previous · ${previousEntries.size}")
                        }
                        items(previousEntries, key = { it.uniqueKey }) { entry ->
                            QueueTrackRow(
                                entry = entry,
                                currentIdx = currentIdx,
                                totalCount = entries.size,
                                isDragged = draggedKey == entry.uniqueKey,
                                dragOffsetY = if (draggedKey == entry.uniqueKey) dragOffsetY else 0f,
                                muted = true,
                                modifier = if (draggedKey == entry.uniqueKey) Modifier else Modifier.animateItem(),
                                onPlayAt = { onPlayAt(entry.queueIndex) },
                                onPlayNext = { viewModel.moveToPlayNext(entry.queueIndex) },
                                onMoveUp = { viewModel.moveItem(entry.queueIndex, (entry.queueIndex - 1).coerceAtLeast(0)) },
                                onMoveDown = { viewModel.moveItem(entry.queueIndex, (entry.queueIndex + 1).coerceAtMost(entries.lastIndex)) },
                                onRemove = { viewModel.removeItem(entry.queueIndex) },
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    draggedKey = entry.uniqueKey
                                    dragOffsetY = 0f
                                },
                                onDragDelta = { dy ->
                                    dragOffsetY += dy
                                    val liveIdx = entries.indexOfFirst { it.uniqueKey == entry.uniqueKey }
                                    if (liveIdx < 0) return@QueueTrackRow
                                    val step = (listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry.uniqueKey }?.size?.toFloat()) ?: fallbackStepPx
                                    if (dragOffsetY > step * 0.55f && liveIdx < entries.lastIndex) {
                                        viewModel.moveItem(liveIdx, liveIdx + 1)
                                        dragOffsetY -= step
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (dragOffsetY < -step * 0.55f && liveIdx > 0) {
                                        viewModel.moveItem(liveIdx, liveIdx - 1)
                                        dragOffsetY += step
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDragEnd = {
                                    draggedKey = null
                                    dragOffsetY = 0f
                                },
                            )
                        }
                    }

                    if (currentEntry != null) {
                        item(key = "hdr-now") {
                            QueueSectionHeader("Now playing")
                        }
                        item(key = currentEntry.uniqueKey) {
                            CurrentQueueCard(
                                entry = currentEntry,
                                playerState = playerState,
                                onTogglePlayPause = onTogglePlayPause,
                                onRemove = { viewModel.removeItem(currentEntry.queueIndex) },
                            )
                        }
                    }

                    if (upNextEntries.isNotEmpty()) {
                        item(key = "hdr-next") {
                            QueueSectionHeader("Up next · ${upNextEntries.size} ${if (upNextEntries.size == 1) "track" else "tracks"} · ${Format.totalDuration(upNextMs)}")
                        }
                        items(upNextEntries, key = { it.uniqueKey }) { entry ->
                            QueueTrackRow(
                                entry = entry,
                                currentIdx = currentIdx,
                                totalCount = entries.size,
                                isDragged = draggedKey == entry.uniqueKey,
                                dragOffsetY = if (draggedKey == entry.uniqueKey) dragOffsetY else 0f,
                                muted = false,
                                modifier = if (draggedKey == entry.uniqueKey) Modifier else Modifier.animateItem(),
                                onPlayAt = { onPlayAt(entry.queueIndex) },
                                onPlayNext = { viewModel.moveToPlayNext(entry.queueIndex) },
                                onMoveUp = { viewModel.moveItem(entry.queueIndex, (entry.queueIndex - 1).coerceAtLeast(0)) },
                                onMoveDown = { viewModel.moveItem(entry.queueIndex, (entry.queueIndex + 1).coerceAtMost(entries.lastIndex)) },
                                onRemove = { viewModel.removeItem(entry.queueIndex) },
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    draggedKey = entry.uniqueKey
                                    dragOffsetY = 0f
                                },
                                onDragDelta = { dy ->
                                    dragOffsetY += dy
                                    val liveIdx = entries.indexOfFirst { it.uniqueKey == entry.uniqueKey }
                                    if (liveIdx < 0) return@QueueTrackRow
                                    val step = (listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry.uniqueKey }?.size?.toFloat()) ?: fallbackStepPx
                                    if (dragOffsetY > step * 0.55f && liveIdx < entries.lastIndex) {
                                        viewModel.moveItem(liveIdx, liveIdx + 1)
                                        dragOffsetY -= step
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (dragOffsetY < -step * 0.55f && liveIdx > 0) {
                                        viewModel.moveItem(liveIdx, liveIdx - 1)
                                        dragOffsetY += step
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDragEnd = {
                                    draggedKey = null
                                    dragOffsetY = 0f
                                },
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )

        if (showSaveDialog) {
            AlertDialog(
                onDismissRequest = { showSaveDialog = false },
                title = { Text("Save queue as playlist") },
                text = {
                    Column {
                        Text(
                            "Every track in the current order becomes a playlist you can edit and play anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = playlistName,
                            onValueChange = { playlistName = it },
                            label = { Text("Playlist name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showSaveDialog = false
                            scope.launch {
                                val saved = viewModel.saveAsPlaylist(playlistName)
                                snackbarHostState.showSnackbar(
                                    if (saved != null) "Saved as “$saved” playlist"
                                    else "Couldn't save the playlist — empty name or empty queue.",
                                )
                            }
                        },
                    ) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun QueueSectionHeader(title: String) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun CurrentQueueCard(
    entry: QueueEntry,
    playerState: PlayerUiState,
    onTogglePlayPause: () -> Unit,
    onRemove: () -> Unit,
) {
    val track = entry.track
    val progress = if (playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onTogglePlayPause)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackCoverArt(track = track, size = 50.dp, cornerRadius = 10.dp, showStrip = false)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${track.artist}  ·  ${Format.duration(playerState.positionMs)} / ${Format.duration(track.durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                AtlasIconButton(text = "Remove from queue", onClick = onRemove, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove from queue", modifier = Modifier.size(18.dp))
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun QueueTrackRow(
    entry: QueueEntry,
    currentIdx: Int,
    totalCount: Int,
    isDragged: Boolean,
    dragOffsetY: Float,
    muted: Boolean,
    modifier: Modifier = Modifier,
    onPlayAt: () -> Unit,
    onPlayNext: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val track = entry.track
    val index = entry.queueIndex
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isDragged) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background,
        tonalElevation = if (isDragged) 6.dp else 0.dp,
        shadowElevation = if (isDragged) 8.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (isDragged) 2f else 0f)
            .graphicsLayer {
                translationY = if (isDragged) dragOffsetY else 0f
                alpha = if (muted && !isDragged) 0.72f else 1f
            }
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onPlayAt)
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .pointerInput(entry.uniqueKey) {
                        detectVerticalDragGestures(
                            onDragStart = { onDragStart() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.DragHandle,
                    contentDescription = "Drag to reorder",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                "%02d".format(index + 1),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetBrainsMono,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(28.dp),
            )
            TrackCoverArt(track = track, contentDescription = null, size = 44.dp, cornerRadius = 8.dp, showStrip = false)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    "${track.artist}  ·  ${Format.duration(track.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (index > currentIdx + 1) {
                AtlasIconButton(text = "Play next", onClick = onPlayNext, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.VerticalAlignTop, contentDescription = "Move to play next", modifier = Modifier.size(18.dp))
                }
            }
            Box {
                AtlasIconButton(text = "Queue options", onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Queue options", modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Play next") },
                        leadingIcon = { Icon(Icons.Filled.VerticalAlignTop, contentDescription = null) },
                        onClick = { menuOpen = false; onPlayNext() },
                    )
                    DropdownMenuItem(
                        text = { Text("Move up") },
                        enabled = index > 0,
                        leadingIcon = { Icon(Icons.Filled.ArrowUpward, contentDescription = null) },
                        onClick = { menuOpen = false; onMoveUp() },
                    )
                    DropdownMenuItem(
                        text = { Text("Move down") },
                        enabled = index < totalCount - 1,
                        leadingIcon = { Icon(Icons.Filled.ArrowDownward, contentDescription = null) },
                        onClick = { menuOpen = false; onMoveDown() },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove from queue") },
                        leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                        onClick = { menuOpen = false; onRemove() },
                    )
                }
            }
        }
    }
}
