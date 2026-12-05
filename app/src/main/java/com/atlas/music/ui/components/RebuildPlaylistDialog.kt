package com.atlas.music.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.atlas.music.util.TracklistParser

@Composable
fun RebuildPlaylistDialog(
    initialConfirmed: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (playlistName: String, rawInput: String, confirmAuthorized: Boolean, createDedicatedFolder: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var rawInput by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(initialConfirmed) }
    var createFolder by remember { mutableStateOf(true) }

    val isUrl = rawInput.trim().startsWith("https://", ignoreCase = true) ||
        rawInput.trim().startsWith("http://", ignoreCase = true)
    val parsedQueries = remember(rawInput, isUrl) {
        if (isUrl) emptyList() else TracklistParser.parse(rawInput)
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Import Playlist or Artist") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "Paste a YouTube playlist or artist channel link (@handle), or paste \"Artist - Song\" lines copied from any app. Atlas downloads them into an offline playlist automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name (optional for links)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    label = { Text("YouTube link or Artist - Song tracklist") },
                    placeholder = { Text("https://youtube.com/playlist?list=...\nor:\nDaft Punk - One More Time") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isUrl && parsedQueries.isNotEmpty()) {
                    Text(
                        "${parsedQueries.size} track${if (parsedQueries.size == 1) "" else "s"} ready to match on YouTube.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { createFolder = !createFolder }
                        .padding(vertical = 2.dp),
                ) {
                    Checkbox(checked = createFolder, onCheckedChange = { createFolder = it })
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Save tracks in a new folder (Music/Atlas Music/${name.trim().ifBlank { "Playlist" }}).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { confirmed = !confirmed }
                        .padding(vertical = 2.dp),
                ) {
                    Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "I confirm I'm authorized to save this content.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(name, rawInput, confirmed, createFolder) },
                enabled = !busy && confirmed && rawInput.isNotBlank(),
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Queuing…")
                } else {
                    Text("Download to playlist")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        },
    )
}
