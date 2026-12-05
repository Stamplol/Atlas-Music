package com.atlas.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.atlas.music.data.db.TrackEntity
import com.atlas.music.di.ServiceLocator
import com.atlas.music.playback.MediaItemFactory
import com.atlas.music.util.CoverArtGenerator
import com.atlas.music.util.CoverDisplayMode
import com.atlas.music.util.ProceduralCoverArt
import com.atlas.music.util.TrackProceduralCover
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private fun artworkUri(albumId: Long) = MediaItemFactory.albumArtUri(albumId)

/** Album art with checksum-seeded procedural fallback (me-when-music covers). */
@Composable
fun AlbumArt(
    albumId: Long,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp? = null,
    cornerRadius: Dp = 10.dp,
    showStrip: Boolean = false,
) {
    val sized = if (size != null) modifier.size(size) else modifier
    val shape = RoundedCornerShape(cornerRadius)
    val globalCoverMode by remember {
        ServiceLocator.settings.settings.map { it.coverDisplayMode }.distinctUntilChanged()
    }.collectAsState(initial = CoverDisplayMode.REAL)
    // Album-level seed (fallback when we don't have a track). Still uniquely per album.
    val seed = remember(albumId) { CoverArtGenerator.hashStr("album:$albumId") }
    var error by remember(albumId, globalCoverMode) { mutableStateOf(false) }

    val outlineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val showProceduralOnly = globalCoverMode == CoverDisplayMode.PLACEHOLDER

    Box(
        modifier = sized
            .clip(shape)
            .border(0.75.dp, outlineColor, shape),
    ) {
        if (!showProceduralOnly && albumId != 0L && !error) {
            AsyncImage(
                model = artworkUri(albumId),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { error = true },
            )
        }
        if (showProceduralOnly || error || albumId == 0L) {
            ProceduralCoverArt(
                seed = seed,
                title = contentDescription ?: "—",
                ext = "mp3",
                sizeBytes = 0L,
                modifier = Modifier.fillMaxSize(),
                showStrip = showStrip,
            )
        }
    }
}

/**
 * Per-track cover — switches cleanly between real resolved art (Tier 1 embedded/MediaStore,
 * Tier 2 download thumbnail, Tier 3 online catalog) and checksum-seeded procedural cover art
 * based on global settings and per-track overrides.
 */
@Composable
fun TrackCoverArt(
    track: TrackEntity,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    size: Dp? = null,
    cornerRadius: Dp = 10.dp,
    showStrip: Boolean = true,
) {
    val context = LocalContext.current
    val sized = if (size != null) modifier.size(size) else modifier
    val shape = RoundedCornerShape(cornerRadius)
    val fetchOnline by remember {
        ServiceLocator.settings.settings.map { it.fetchOnlineArtwork }.distinctUntilChanged()
    }.collectAsState(initial = true)
    val preferPlaceholder by remember(track.uri) {
        ServiceLocator.settings.settings.map { it.preferPlaceholderFor(track.uri) }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val repoRevision by ServiceLocator.artworkRepository.revision.collectAsState()

    var resolvedFile by remember(track.uri, track.albumId, track.title, track.artist, repoRevision) {
        mutableStateOf(ServiceLocator.artworkRepository.cachedTrackCover(track))
    }
    var mediaStoreFailed by remember(track.uri, track.albumId, repoRevision) { mutableStateOf(false) }
    var fileFailed by remember(resolvedFile, repoRevision) { mutableStateOf(false) }
    var imagePainted by remember(track.uri, resolvedFile, preferPlaceholder) { mutableStateOf(false) }

    LaunchedEffect(track.uri, track.albumId, track.title, track.artist, fetchOnline, preferPlaceholder, repoRevision) {
        if (!preferPlaceholder && resolvedFile == null) {
            val found = ServiceLocator.artworkRepository.resolveTrackCover(track)
            if (found != null) {
                resolvedFile = found
                fileFailed = false
            }
        }
    }

    val modelData: Any? = if (preferPlaceholder) null else when {
        resolvedFile != null && !fileFailed -> resolvedFile
        track.albumId != 0L && !mediaStoreFailed -> artworkUri(track.albumId)
        else -> null
    }

    val outlineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    Box(
        modifier = sized
            .clip(shape)
            .border(0.75.dp, outlineColor, shape),
    ) {
        if (preferPlaceholder || !imagePainted || modelData == null) {
            TrackProceduralCover(
                track = track,
                modifier = Modifier.fillMaxSize(),
                showStrip = showStrip,
            )
        }
        if (modelData != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(modelData)
                    .crossfade(220)
                    .build(),
                contentDescription = contentDescription ?: track.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { imagePainted = true },
                onError = {
                    imagePainted = false
                    if (modelData == resolvedFile) fileFailed = true else mediaStoreFailed = true
                },
            )
        }
    }
}
