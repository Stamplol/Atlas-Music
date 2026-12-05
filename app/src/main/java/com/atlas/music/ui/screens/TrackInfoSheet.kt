package com.atlas.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atlas.music.data.db.TrackEntity
import com.atlas.music.di.ServiceLocator
import com.atlas.music.ui.components.TrackCoverArt
import com.atlas.music.util.Format
import com.atlas.music.util.MediaFormatHelper
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bottom sheet inspector — real metadata, honestly labeled. No private file paths shown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackInfoSheet(
    track: TrackEntity,
    sheetState: SheetState,
    onDismiss: () -> Unit,
    onEditTags: ((TrackEntity) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val preferPlaceholder by remember(track.uri) {
        ServiceLocator.settings.settings
            .map { it.preferPlaceholderFor(track.uri) }
            .distinctUntilChanged()
    }.collectAsState(initial = false)
    var refreshingCover by remember(track.uri) { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackCoverArt(
                    track = track,
                    size = 72.dp,
                    cornerRadius = 12.dp,
                    showStrip = false,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (onEditTags != null) {
                        TextButton(
                            onClick = { onEditTags(track) },
                            modifier = Modifier.padding(top = 2.dp),
                        ) { Text("Edit tags\u2026") }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "TRACK COVER",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                    SegmentedButton(
                        selected = !preferPlaceholder,
                        onClick = {
                            scope.launch {
                                ServiceLocator.settings.setTrackPreferPlaceholder(track.uri, preferPlaceholder = false)
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) { Text("Real cover", maxLines = 1) }
                    SegmentedButton(
                        selected = preferPlaceholder,
                        onClick = {
                            scope.launch {
                                ServiceLocator.settings.setTrackPreferPlaceholder(track.uri, preferPlaceholder = true)
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) { Text("Generated", maxLines = 1) }
                }
                if (!preferPlaceholder) {
                    TextButton(
                        enabled = !refreshingCover,
                        onClick = {
                            scope.launch {
                                refreshingCover = true
                                runCatching { ServiceLocator.artworkRepository.forceRefreshTrackCover(track) }
                                refreshingCover = false
                            }
                        },
                    ) {
                        Text(if (refreshingCover) "Updating…" else "Refresh", maxLines = 1)
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
            InfoRow("Album", track.album)
            InfoRow("Genre", track.genre)
            InfoRow("Year", track.year.takeIf { it > 0 }?.toString() ?: "Unknown")
            InfoRow("Track", listOfNotNull(track.discNumber.takeIf { it > 1 }?.let { "Disc $it" }, track.trackNumber.takeIf { it > 0 }?.let { "Track $it" }).joinToString(" · ").ifBlank { "—" })
            InfoRow("Duration", Format.duration(track.durationMs))
            InfoRow("Format", MediaFormatHelper.displayAudioFormatLabel(track.mimeType, track.displayName))
            InfoRow("Size", Format.bytes(track.sizeBytes))
            InfoRow("Folder", track.folder)
            InfoRow("Added", SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(track.dateAddedSec * 1000)))
            InfoRow("Favorite", if (track.isFavorite) "Yes" else "No")
            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
            Text(
                "Stored on this device only. Atlas Music never uploads your music or history.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 32.dp),
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.38f),
        )
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.62f))
    }
}
