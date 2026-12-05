package com.atlas.music.downloads

import android.content.Context
import com.atlas.music.data.db.AtlasDatabase
import com.atlas.music.data.db.DownloadStatus
import com.atlas.music.data.db.DownloadTaskEntity
import com.atlas.music.data.repo.MusicRepository
import com.atlas.music.di.SettingsRepository
import com.atlas.music.util.DownloadStateMachine
import com.atlas.music.util.NetworkSecurity
import com.atlas.music.util.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class YoutubePreview(
    val ok: Boolean,
    val title: String = "",
    val uploader: String = "",
    val durationSec: Int = 0,
    val thumbnailUrl: String = "",
    val playlistCount: Int? = null,
    val formats: List<FormatOption> = emptyList(),
    val error: String? = null,
    /** True when the link points at a playlist (possibly a watch URL with a list= param). */
    val isPlaylist: Boolean = false,
    /** True when the link is a bare /playlist?list= URL — there is no single video to fall back to. */
    val playlistOnly: Boolean = false,
    val playlistTitle: String = "",
    val playlistEntries: List<PlaylistEntryPreview> = emptyList(),
    /** "youtube" | "soundcloud" — drives provider UI and the license gate. */
    val provider: String = "youtube",
    /** SoundCloud reuse grant (cc-by, all-rights-reserved…). Null for YouTube / sets / unknown. */
    val license: String? = null,
)

data class PlaylistEntryPreview(
    val url: String,
    val title: String,
    val durationSec: Int = 0,
    val thumbnailUrl: String = "",
)

data class PlaylistEnqueueResult(
    val enqueued: Int,
    val duplicates: Int,
    val failed: Int,
    val playlistName: String = "",
    val folderName: String? = null,
)

data class SearchResultItem(
    val id: String,
    val title: String,
    val uploader: String,
    val durationSec: Int,
    val thumbnailUrl: String,
    val url: String,
)

data class SearchResult(
    val ok: Boolean,
    val provider: String = "",
    val query: String = "",
    val entries: List<SearchResultItem> = emptyList(),
    val error: String? = null,
)

data class PlaylistSearchItem(
    val id: String,
    val title: String,
    val uploader: String,
    val trackCount: Int,
    val thumbnailUrl: String,
    val url: String,
)

data class PlaylistSearchResult(
    val ok: Boolean,
    val query: String = "",
    val entries: List<PlaylistSearchItem> = emptyList(),
    val error: String? = null,
)

data class TracklistRebuildResult(
    val playlistId: Long?,
    val playlistName: String,
    val matched: Int,
    val skipped: Int,
)

data class FormatOption(
    val formatId: String,
    val ext: String,
    val codec: String,
    val abr: Double?,
    val note: String?,
)

class DownloadManager(
    private val context: Context,
    private val db: AtlasDatabase,
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
) {
    private val dao = db.downloadDao()
    private val pythonBridge = PythonBridge(context)
    private val processing = Mutex()
    private val claimMutex = Mutex()
    private val safWriteMutex = Mutex()
    private val scanImportMutex = Mutex()
    private val progressScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val lastProgressDbWriteByTask = ConcurrentHashMap<Long, Long>()
    private val cancelRequested = ConcurrentHashMap.newKeySet<Long>()

    val tasks: Flow<List<DownloadTaskEntity>> = dao.observeAll()
    val completedCount: Flow<Int> = dao.observeCompletedCount()

    fun isDownloaderAvailable(): Boolean = pythonBridge.isAvailable()

    /** True when this text is a complete http(s) link, false for a bare query. */
    fun isCompleteUrl(raw: String): Boolean = raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)

    fun installedYtdlpVersion(): String {
        val json = pythonBridge.ytdlpVersion()
        return if (json.optBoolean("ok")) json.optString("version", "unknown") else "unavailable"
    }

    /** Validate + preview before any bytes move. Never downloads media. */
    fun preview(url: String): YoutubePreview {
        val canonical = UrlValidator.canonicalUrl(url)
            ?: return YoutubePreview(false, error = "Enter a valid https://www.youtube.com or youtu.be link.")
        val link = UrlValidator.parse(canonical)
        val playlistJson = link?.playlistId?.let {
            UrlValidator.canonicalPlaylistUrl(canonical)?.let { pl -> pythonBridge.listPlaylistEntries(pl) }
        }
        val playlistEntries = playlistJson?.takeIf { it.optBoolean("ok") }?.let { json ->
            buildList {
                val arr = json.optJSONArray("entries") ?: return@buildList
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    val entryUrl = e.optString("url")
                    if (entryUrl.isNotBlank()) {
                        add(
                            PlaylistEntryPreview(
                                url = entryUrl,
                                title = e.optString("title").ifBlank { "Untitled video" },
                                durationSec = e.optInt("duration", 0),
                                thumbnailUrl = e.optString("thumbnail"),
                            )
                        )
                    }
                }
            }
        } ?: emptyList()
        val playlistOk = playlistJson?.optBoolean("ok") == true && playlistEntries.isNotEmpty()
        val playlistCount = playlistEntries.size.takeIf { it > 0 }

        // Playlist-only link: nothing to show for a single video, playlist metadata IS the preview.
        if (link != null && link.isPlaylist) {
            if (!playlistOk) {
                return YoutubePreview(false, error = playlistJson?.optString("error", "Couldn't read this playlist — it may be private or empty.")?.takeIf { it.isNotBlank() } ?: "Couldn't read this playlist.")
            }
            return YoutubePreview(
                ok = true,
                title = playlistJson.optString("title").ifBlank { if (link.provider == "soundcloud") "SoundCloud set" else "YouTube playlist" },
                uploader = playlistJson.optString("uploader").ifBlank { "Unknown uploader" },
                thumbnailUrl = playlistEntries.firstOrNull()?.thumbnailUrl.orEmpty(),
                playlistCount = playlistCount,
                isPlaylist = true,
                playlistOnly = true,
                playlistTitle = playlistJson.optString("title"),
                playlistEntries = playlistEntries,
                provider = link.provider,
            )
        }

        val json = pythonBridge.fetchInfo(canonical)
        if (!json.optBoolean("ok")) {
            return YoutubePreview(false, error = json.optString("error", "Couldn't read this link."))
        }
        val formats = json.optJSONArray("formats")
        val options = buildList {
            if (formats != null) {
                for (i in 0 until formats.length()) {
                    val f = formats.getJSONObject(i)
                    add(
                        FormatOption(
                            formatId = f.optString("format_id"),
                            ext = f.optString("ext"),
                            codec = f.optString("acodec"),
                            abr = f.opt("abr")?.toString()?.toDoubleOrNull(),
                            note = f.optString("note").ifBlank { null },
                        )
                    )
                }
            }
        }
        val previewProvider = link?.provider ?: "youtube"
        return YoutubePreview(
            ok = true,
            title = json.optString("title").ifBlank { "Untitled video" },
            uploader = json.optString("uploader").ifBlank { "Unknown uploader" },
            durationSec = json.optInt("duration", 0),
            thumbnailUrl = json.optString("thumbnail"),
            playlistCount = json.opt("playlist_count")?.toString()?.toIntOrNull() ?: playlistCount,
            formats = options,
            isPlaylist = playlistOk,
            playlistTitle = playlistJson?.optString("title").orEmpty(),
            playlistEntries = playlistEntries,
            provider = previewProvider,
            license = json.optString("license").takeIf { it.isNotBlank() },
        )
    }

    /**
     * In-app search across YouTube / SoundCloud. Results are flat entries — tapping
     * one converts it into an enqueue through the normal pipeline (duplicate detection,
     * consent, per-track license gate for SoundCloud, history, retry).
     */
    fun search(query: String, provider: String, limit: Int = 8): SearchResult {
        val clean = query.trim().takeIf { it.isNotBlank() }
            ?: return SearchResult(false, error = "Type something to search.")
        if (provider != "youtube" && provider != "soundcloud") {
            return SearchResult(false, error = "Choose YouTube or SoundCloud first.")
        }
        val json = pythonBridge.search(clean, provider, limit)
        if (!json.optBoolean("ok")) {
            return SearchResult(false, provider = provider, query = clean, error = json.optString("error", "Search failed — check your connection.").takeIf { it.isNotBlank() })
        }
        val entries = buildList {
            val arr = json.optJSONArray("entries") ?: return@buildList
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                val url = e.optString("url")
                if (url.isBlank()) continue
                add(
                    SearchResultItem(
                        id = e.optString("id").ifBlank { url },
                        title = e.optString("title").ifBlank { "Unknown" },
                        uploader = e.optString("uploader").ifBlank { "Unknown artist" },
                        durationSec = e.optInt("duration", 0),
                        thumbnailUrl = e.optString("thumbnail"),
                        url = url,
                    )
                )
            }
        }
        return SearchResult(ok = true, provider = provider, query = clean, entries = entries)
    }

    /** Search YouTube specifically for collections/playlists (e.g. "lofi beats", "Linkin Park playlist"). */
    fun searchPlaylists(query: String, limit: Int = 6): PlaylistSearchResult {
        val clean = query.trim().takeIf { it.isNotBlank() }
            ?: return PlaylistSearchResult(false, error = "Type a playlist, artist, or mood to search.")
        val json = pythonBridge.searchPlaylists(clean, limit)
        if (!json.optBoolean("ok")) {
            return PlaylistSearchResult(
                ok = false,
                query = clean,
                error = json.optString("error", "Playlist search failed.").takeIf { it.isNotBlank() },
            )
        }
        val entries = buildList {
            val arr = json.optJSONArray("entries") ?: return@buildList
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val url = e.optString("url")
                if (url.isBlank()) continue
                add(
                    PlaylistSearchItem(
                        id = e.optString("id").ifBlank { url },
                        title = e.optString("title").ifBlank { "Untitled playlist" },
                        uploader = e.optString("uploader").ifBlank { "YouTube" },
                        trackCount = e.optInt("count", 0),
                        thumbnailUrl = e.optString("thumbnail"),
                        url = url,
                    )
                )
            }
        }
        return PlaylistSearchResult(ok = true, query = clean, entries = entries)
    }

    /** Enqueue a validated link. Returns the task id, or throws with a user-readable message. */
    suspend fun enqueue(
        url: String,
        title: String,
        uploader: String,
        thumbnailUrl: String,
        format: String,
        targetPlaylistId: Long? = null,
        targetPlaylistPosition: Int = 0,
        targetFolderName: String? = null,
    ): Long {
        val canonical = UrlValidator.canonicalUrl(url)
            ?: throw IllegalArgumentException("Enter a valid YouTube link.")
        val link = UrlValidator.parse(canonical) ?: throw IllegalArgumentException("Enter a valid YouTube link.")
        val formatChoice = when (format) {
            "opus", "m4a", "best" -> format
            else -> "opus"
        }
        // Duplicate detection: same video already queued/completed?
        val key = link.stableKey
        check(!dao.hasActiveOrDone(key)) { "This link is already in your downloads." }
        val id = dao.insert(
            DownloadTaskEntity(
                url = canonical,
                videoId = key,
                title = title.ifBlank { "Untitled video" },
                uploader = uploader.ifBlank { "Unknown uploader" },
                thumbnailUrl = thumbnailUrl,
                format = formatChoice,
                status = DownloadStatus.QUEUED,
                targetPlaylistId = targetPlaylistId,
                targetPlaylistPosition = targetPlaylistPosition,
                targetFolderName = NetworkSecurity.sanitizeFolderSegment(targetFolderName),
            )
        )
        DownloadForegroundService.start(context)
        return id
    }

    /**
     * Batch-enqueue every playable entry of the playlist or artist channel behind [url].
     * When [createAtlasPlaylist] is true, creates a local Atlas Playlist and automatically populates
     * it in order as each downloaded track lands in the library. When [createDedicatedFolder] is
     * true, saves files into a sanitized playlist subfolder under Music/Atlas Music (or SAF tree).
     */
    suspend fun enqueuePlaylist(
        url: String,
        format: String,
        createAtlasPlaylist: Boolean = true,
        playlistNameOverride: String? = null,
        createDedicatedFolder: Boolean = false,
        folderNameOverride: String? = null,
    ): PlaylistEnqueueResult {
        val playlistUrl = UrlValidator.canonicalPlaylistUrl(url)
            ?: UrlValidator.canonicalUrl(url)
            ?: throw IllegalArgumentException("Enter a valid YouTube playlist or artist link.")
        val json = pythonBridge.listPlaylistEntries(playlistUrl, limit = 60)
        if (!json.optBoolean("ok")) {
            throw IllegalStateException(json.optString("error", "Couldn't read this playlist."))
        }
        val arr = json.optJSONArray("entries")
            ?: throw IllegalStateException("This playlist is empty.")
        if (arr.length() == 0) {
            throw IllegalStateException("This playlist has no playable videos.")
        }
        val formatChoice = when (format) {
            "opus", "m4a", "best" -> format
            else -> "opus"
        }
        val uploader = json.optString("uploader").ifBlank { "Unknown uploader" }
        val collectionTitle = playlistNameOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: json.optString("title").trim().takeIf { it.isNotBlank() }
            ?: uploader
        val safeFolder = if (createDedicatedFolder) {
            NetworkSecurity.sanitizeFolderSegment(
                folderNameOverride?.trim()?.takeIf { it.isNotBlank() } ?: collectionTitle
            )
        } else {
            null
        }

        val createdPlaylistId = if (createAtlasPlaylist) {
            runCatching {
                db.playlistDao().insert(
                    com.atlas.music.data.db.PlaylistEntity(
                        name = collectionTitle.take(80),
                        description = "Saved from $uploader",
                    )
                )
            }.getOrNull()
        } else null

        var enqueued = 0
        var duplicates = 0
        var failed = 0
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i)
            if (e == null) { failed++; continue }
            val entryUrl = e.optString("url")
            if (entryUrl.isBlank()) { failed++; continue }
            val key = UrlValidator.parse(entryUrl)?.stableKey
            if (key.isNullOrBlank()) { failed++; continue }
            if (dao.hasActiveOrDone(key)) { duplicates++; continue }
            try {
                dao.insert(
                    DownloadTaskEntity(
                        url = entryUrl,
                        videoId = key,
                        title = e.optString("title").ifBlank { "Untitled video" },
                        uploader = uploader,
                        thumbnailUrl = e.optString("thumbnail"),
                        format = formatChoice,
                        status = DownloadStatus.QUEUED,
                        targetPlaylistId = createdPlaylistId,
                        targetPlaylistPosition = i,
                        targetFolderName = safeFolder,
                    ),
                )
                enqueued++
            } catch (ex: Exception) {
                failed++
            }
        }
        if (enqueued > 0) DownloadForegroundService.start(context)
        return PlaylistEnqueueResult(
            enqueued = enqueued,
            duplicates = duplicates,
            failed = failed,
            playlistName = collectionTitle.take(80),
            folderName = safeFolder,
        )
    }

    /**
     * Resolve pasted Spotify/CSV/plain-text track queries against YouTube, create an offline playlist,
     * and queue top matches into it automatically.
     */
    suspend fun rebuildPlaylistFromQueries(
        playlistName: String,
        queries: List<com.atlas.music.util.TracklistParser.TrackQuery>,
        format: String,
        createDedicatedFolder: Boolean = false,
        folderNameOverride: String? = null,
    ): TracklistRebuildResult {
        val cleanName = playlistName.trim().ifBlank { "Imported Playlist" }.take(80)
        if (queries.isEmpty()) {
            return TracklistRebuildResult(null, cleanName, 0, 0)
        }
        val safeFolder = if (createDedicatedFolder) {
            NetworkSecurity.sanitizeFolderSegment(folderNameOverride?.takeIf { it.isNotBlank() } ?: cleanName)
        } else null
        val playlistId = db.playlistDao().insert(
            com.atlas.music.data.db.PlaylistEntity(
                name = cleanName,
                description = "Rebuilt from ${queries.size}-track list",
            )
        )
        val formatChoice = when (format) {
            "opus", "m4a", "best" -> format
            else -> "opus"
        }
        var matched = 0
        var skipped = 0
        queries.forEachIndexed { idx, q ->
            val res = search(q.searchQuery, "youtube", limit = 1)
            val top = res.entries.firstOrNull()
            val canonical = top?.url?.let(UrlValidator::canonicalUrl)
            val key = canonical?.let { UrlValidator.parse(it)?.stableKey }
            if (top != null && canonical != null && !key.isNullOrBlank() && !dao.hasActiveOrDone(key)) {
                dao.insert(
                    DownloadTaskEntity(
                        url = canonical,
                        videoId = key,
                        title = q.title.ifBlank { top.title },
                        uploader = q.artist.ifBlank { top.uploader },
                        thumbnailUrl = top.thumbnailUrl,
                        format = formatChoice,
                        status = DownloadStatus.QUEUED,
                        targetPlaylistId = playlistId,
                        targetPlaylistPosition = idx,
                        targetFolderName = safeFolder,
                    )
                )
                matched++
            } else {
                skipped++
            }
        }
        if (matched > 0) DownloadForegroundService.start(context)
        return TracklistRebuildResult(playlistId, cleanName, matched, skipped)
    }

    /**
     * Unified entry point for rebuilding an offline playlist from either a YouTube playlist/artist URL
     * or pasted "Artist - Song" / Exportify CSV tracklists. Returns a user-facing summary message.
     */
    suspend fun rebuildFromRawInput(
        playlistName: String,
        rawInput: String,
        format: String,
        createDedicatedFolder: Boolean = false,
        folderNameOverride: String? = null,
    ): String {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return "Paste a YouTube link or tracklist first."
        if (isCompleteUrl(trimmed)) {
            return runCatching {
                val res = enqueuePlaylist(
                    url = trimmed,
                    format = format,
                    createAtlasPlaylist = true,
                    playlistNameOverride = playlistName.takeIf { it.isNotBlank() },
                    createDedicatedFolder = createDedicatedFolder,
                    folderNameOverride = folderNameOverride,
                )
                val folderHint = res.folderName?.let { " in folder “$it”" }.orEmpty()
                "Queued ${res.enqueued} track${if (res.enqueued == 1) "" else "s"} into “${res.playlistName}”$folderHint."
            }.getOrElse { e -> e.message ?: "Could not load playlist or artist link." }
        }
        val queries = com.atlas.music.util.TracklistParser.parse(trimmed)
        if (queries.isEmpty()) {
            return "No track names found — use \"Artist - Song\" per line."
        }
        val res = rebuildPlaylistFromQueries(
            playlistName = playlistName.ifBlank { "Rebuilt Playlist" },
            queries = queries,
            format = format,
            createDedicatedFolder = createDedicatedFolder,
            folderNameOverride = folderNameOverride,
        )
        return "Created \"${res.playlistName}\" — queued ${res.matched} track${if (res.matched == 1) "" else "s"} (${res.skipped} already saved or unmatched)."
    }

    suspend fun retry(taskId: Long) {
        val task = dao.byId(taskId) ?: return
        val next = DownloadStateMachine.retry(task.status) ?: return
        dao.update(
            task.copy(
                status = next,
                progress = 0f,
                bytesDownloaded = 0,
                bytesTotal = 0,
                error = null,
                completedAtMs = null,
            )
        )
        DownloadForegroundService.start(context)
    }

    suspend fun cancel(taskId: Long) {
        cancelRequested.add(taskId)
        // Hard-stop active row immediately so UI responds; the worker also checks this set.
        dao.byId(taskId)?.let { task ->
            if (DownloadStateMachine.isActive(task.status)) {
                dao.setStatus(taskId, DownloadStatus.CANCELLED, "Cancelled by you.", System.currentTimeMillis())
            }
        }
    }

    suspend fun deleteTask(taskId: Long) {
        cancelRequested.add(taskId) // stop if running
        dao.delete(taskId)
    }

    suspend fun clearCompleted() = dao.clearCompleted()
    suspend fun clearHistory() = dao.clearHistory()

    fun isCancellationRequested(taskId: Long) = taskId in cancelRequested
    fun consumeCancellation(taskId: Long) = cancelRequested.remove(taskId)

    /** Mark any tasks left active from an abrupt process kill as retryable failures, and resume queued work. */
    suspend fun recoverInterrupted() {
        val acquired = processing.tryLock()
        if (!acquired) return
        val hasQueued = try {
            val count = dao.markInterruptedFailed("Interrupted. Tap retry to try again.", System.currentTimeMillis())
            if (count > 0) {
                android.util.Log.w("DownloadManager", "Recovered $count interrupted download task(s)")
            }
            dao.hasQueued()
        } finally {
            processing.unlock()
        }
        if (hasQueued) {
            DownloadForegroundService.start(context)
        }
    }

    /** Process the download queue in parallel (1..4 concurrent workers). Called only from DownloadForegroundService. */
    suspend fun processQueue(onProgress: (DownloadTaskEntity) -> Unit) {
        processing.withLock {
            dao.markInterruptedFailed("Interrupted. Tap retry to try again.", System.currentTimeMillis())

            while (dao.hasQueued()) {
                val configured = runCatching { settingsRepository.settings.first().downloadConcurrency }.getOrDefault(3)
                val workerCount = configured.coerceIn(1, 4)
                coroutineScope {
                    repeat(workerCount) {
                        launch(Dispatchers.IO) {
                            while (true) {
                                val claimed = claimNextQueuedTask() ?: break
                                runCatching {
                                    runTask(claimed, onProgress)
                                }.onFailure { err ->
                                    if (isCancellationRequested(claimed.id)) {
                                        dao.setStatus(claimed.id, DownloadStatus.CANCELLED, "Cancelled by you.", System.currentTimeMillis())
                                        dao.byId(claimed.id)?.let(onProgress)
                                    } else {
                                        failTask(claimed.id, err.message?.take(300) ?: "Download failed.", onProgress)
                                    }
                                    consumeCancellation(claimed.id)
                                    lastProgressDbWriteByTask.remove(claimed.id)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun claimNextQueuedTask(): DownloadTaskEntity? = claimMutex.withLock {
        val next = dao.nextQueued() ?: return null
        if (isCancellationRequested(next.id)) {
            dao.setStatus(next.id, DownloadStatus.CANCELLED, "Cancelled by you.", System.currentTimeMillis())
            consumeCancellation(next.id)
            return null
        }
        updateStatus(next.id, DownloadStatus.FETCHING_INFO, null)
    }

    private suspend fun runTask(initial: DownloadTaskEntity, onProgress: (DownloadTaskEntity) -> Unit) {
        val taskId = initial.id
        onProgress(initial)

        if (isCancellationRequested(taskId)) {
            val cancelledRow = updateStatus(taskId, DownloadStatus.CANCELLED, "Cancelled by you.")
            onProgress(cancelledRow)
            consumeCancellation(taskId)
            return
        }

        // 1) Fetch metadata (metadata only, no media yet).
        val previewResult = pythonBridge.fetchInfo(initial.url)
        if (isCancellationRequested(taskId)) {
            val cancelledRow = updateStatus(taskId, DownloadStatus.CANCELLED, "Cancelled by you.")
            onProgress(cancelledRow)
            consumeCancellation(taskId)
            return
        }
        if (!previewResult.optBoolean("ok")) {
            failTask(taskId, previewResult.optString("error", "Couldn't read this link."), onProgress)
            consumeCancellation(taskId)
            return
        }

        // SoundCloud is not YouTube: enrolled license or nothing, decided before any bytes move.
        if (UrlValidator.providerOf(initial.url) == "soundcloud") {
            val license = previewResult.optString("license").takeIf { it.isNotBlank() }
            if (!com.atlas.music.util.SoundCloudGate.licenseAllowsDownload(license)) {
                failTask(
                    taskId,
                    com.atlas.music.util.SoundCloudGate.BLOCKED_REASON + " (license: ${license ?: "absent"})",
                    onProgress,
                )
                consumeCancellation(taskId)
                return
            }
        }

        // 2) Download to a per-task temp dir first; interrupted downloads never appear as tracks.
        val cacheDir = java.io.File(context.cacheDir, "downloads").apply { mkdirs() }
        val taskDir = java.io.File(cacheDir, "task-$taskId").apply { deleteRecursively(); mkdirs() }

        updateStatus(taskId, DownloadStatus.DOWNLOADING, null)
        val downloadResult = pythonBridge.download(
            url = initial.url,
            outputDir = taskDir.absolutePath,
            format = initial.format,
            progress = { _, downloaded, total, speed, eta ->
                // Never block the Python callback thread — fire async and coalesce per-task DB writes.
                progressScope.launch {
                    val now = System.currentTimeMillis()
                    val prev = lastProgressDbWriteByTask[taskId] ?: 0L
                    if (now - prev < 220 && total > 0) return@launch
                    lastProgressDbWriteByTask[taskId] = now
                    val fraction = if (total > 0) downloaded.toFloat() / total.toFloat() else 0f
                    dao.setProgress(taskId, fraction.coerceIn(0f, 1f), downloaded, total, speed, eta)
                    dao.byId(taskId)?.let(onProgress)
                }
            },
            shouldCancel = { isCancellationRequested(taskId) },
        )
        lastProgressDbWriteByTask.remove(taskId)

        if (!downloadResult.optBoolean("ok") || isCancellationRequested(taskId)) {
            val cancelled = downloadResult.optBoolean("cancelled") || isCancellationRequested(taskId)
            val message = downloadResult.optString("error", "Download failed.")
            if (cancelled) {
                val cancelledRow = updateStatus(taskId, DownloadStatus.CANCELLED, "Cancelled by you.")
                taskDir.deleteRecursively()
                onProgress(cancelledRow)
            } else {
                failTask(taskId, message, onProgress)
                taskDir.deleteRecursively()
            }
            consumeCancellation(taskId)
            return
        }

        // 3) Embed real metadata + artwork, then move into the library (or playlist subfolder).
        val tempPath = downloadResult.optString("path")
        val meta = downloadResult.optJSONObject("meta")
        val downloadTitle = meta?.optString("title")?.takeIf { it.isNotBlank() } ?: initial.title
        // Artist/uploader from the download metadata, else from the task — never "Unknown".
        val downloadArtist = meta?.optString("uploader")?.takeIf { it.isNotBlank() } ?: initial.uploader
        val downloadGenres = meta?.optJSONArray("genres")
        val downloadGenre = downloadGenres?.optString(0)?.takeIf { it.isNotBlank() } ?: ""
        // Cover art: preview thumbnail URL (passed through the task), else what yt-dlp fetched.
        val thumbArr = meta?.optJSONArray("thumbnails")
        val lastThumbUrl = if (thumbArr != null && thumbArr.length() > 0) {
            thumbArr.optJSONObject(thumbArr.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
        } else null
        val coverUrl = meta?.optString("thumbnail")?.takeIf { it.isNotBlank() }
            ?: initial.thumbnailUrl.takeIf { it.isNotBlank() }
            ?: lastThumbUrl
        // Year from upload_date (yyyyMMdd) when present, plus duration fallback in ms.
        val uploadDate = meta?.optString("upload_date")?.takeIf { it.length >= 4 }
        val downloadYear = uploadDate?.take(4)?.toIntOrNull() ?: 0
        val downloadDurationMs = meta?.optDouble("duration", 0.0)
            ?.takeIf { !it.isNaN() && it > 0.0 }
            ?.let { (it * 1000.0).toLong() } ?: 0L
        // Write tags first, then embed artwork. Both are best-effort and log their own outcome.
        val tagResult = runCatching { pythonBridge.writeTags(tempPath, downloadTitle, downloadArtist, "", downloadGenre, downloadYear, 0, 0) }
        tagResult.onSuccess { r -> android.util.Log.i("AtlasTags", "write_tags -> ok=${r.optBoolean("ok")} err=${r.optString("error")} artist=$downloadArtist genre=$downloadGenre year=$downloadYear") }
            .onFailure { e -> android.util.Log.w("AtlasTags", "write_tags threw: ${e.message}") }
        if (!coverUrl.isNullOrBlank()) {
            val coverResult = runCatching { pythonBridge.embedCover(tempPath, coverUrl) }
            coverResult.onSuccess { r -> android.util.Log.i("AtlasTags", "embed_cover -> ok=${r.optBoolean("ok")} err=${r.optString("error")}") }
                .onFailure { e -> android.util.Log.w("AtlasTags", "embed_cover threw: ${e.message}") }
        } else {
            android.util.Log.i("AtlasTags", "no cover url to embed (downloadTitle=$downloadTitle, initial thumb=${initial.thumbnailUrl.take(60)}, meta thumb=${meta?.optString("thumbnail")?.take(60)})")
        }
        val finalPath = moveIntoLibrary(
            taskDir = taskDir,
            tempPath = tempPath,
            title = downloadTitle,
            artist = downloadArtist,
            genre = downloadGenre,
            year = downloadYear,
            durationMs = downloadDurationMs,
            targetFolderName = initial.targetFolderName,
        )
        if (finalPath == null) {
            failTask(taskId, "Couldn't save the downloaded file into your music folder.", onProgress)
            taskDir.deleteRecursively()
            consumeCancellation(taskId)
            return
        }
        taskDir.deleteRecursively()
        consumeCancellation(taskId)

        dao.setStatus(taskId, DownloadStatus.COMPLETED, null, System.currentTimeMillis())
        dao.byId(taskId)?.let {
            dao.update(it.copy(progress = 1f, outputPath = finalPath, completedAtMs = System.currentTimeMillis()))
            onProgress(it)
        }

        // 4) Serialize post-download scan + Room metadata/playlist linking so parallel completions stay consistent.
        val autoImport = settingsRepository.settings.first().autoImportDownloads || initial.targetPlaylistId != null
        if (autoImport) {
            scanImportMutex.withLock {
                val st = settingsRepository.settings.first()
                runCatching {
                    musicRepository.scan(
                        st.excludedFolders,
                        includeUnsupported = true,
                        customFolderUri = st.musicFolderUri.takeIf { it.isNotBlank() },
                        customFolderOnly = st.musicFolderOnly,
                    )
                    musicRepository.applyDownloadMetadata(
                        uri = finalPath,
                        title = downloadTitle,
                        artist = downloadArtist,
                        genre = downloadGenre,
                        year = downloadYear,
                        durationMs = downloadDurationMs,
                    )
                    initial.targetPlaylistId?.let { plId ->
                        db.trackDao().byUri(finalPath)?.let { importedTrack ->
                            db.playlistDao().addTrack(
                                com.atlas.music.data.db.PlaylistTrackEntity(
                                    playlistId = plId,
                                    trackId = importedTrack.id,
                                    position = initial.targetPlaylistPosition,
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun updateStatus(id: Long, status: DownloadStatus, error: String?): DownloadTaskEntity {
        dao.setStatus(id, status, error, if (DownloadStateMachine.isTerminal(status)) System.currentTimeMillis() else null)
        return dao.byId(id) ?: throw IllegalStateException("Download $id not found")
    }

    private suspend fun failTask(id: Long, message: String, onProgress: (DownloadTaskEntity) -> Unit) {
        dao.setStatus(id, DownloadStatus.FAILED, message, System.currentTimeMillis())
        dao.byId(id)?.let(onProgress)
    }

    /** Copy the finished temp file to Music/Atlas Music[/Subfolder] (MediaStore) or the user's SAF folder. */
    private suspend fun moveIntoLibrary(
        taskDir: java.io.File,
        tempPath: String,
        title: String,
        artist: String,
        genre: String,
        year: Int,
        durationMs: Long,
        targetFolderName: String? = null,
    ): String? {
        val source = java.io.File(tempPath).takeIf { it.isFile }
            ?: taskDir.listFiles()?.maxByOrNull { it.lastModified() }?.takeIf { it.isFile }
            ?: return null
        val destUri = settingsRepository.settings.first().downloadDestinationUri
        val safeSubfolder = NetworkSecurity.sanitizeFolderSegment(targetFolderName)
        return if (destUri.isBlank()) {
            moveToMediaStore(source, title, artist, genre, year, durationMs, safeSubfolder)
        } else {
            moveToSafTree(source, destUri, title, safeSubfolder)
        }
    }

    private fun readHeaderBytes(source: java.io.File): ByteArray? = runCatching {
        source.inputStream().use { stream ->
            val buf = ByteArray(16)
            val n = stream.read(buf)
            if (n > 0) buf.copyOf(n) else null
        }
    }.getOrNull()

    private fun moveToMediaStore(
        source: java.io.File,
        title: String,
        artist: String,
        genre: String,
        year: Int,
        durationMs: Long,
        safeSubfolder: String? = null,
    ): String? {
        val ext = com.atlas.music.util.MediaFormatHelper.normalizeDownloadExtension(
            sourceExtension = source.extension,
            headerBytes = readHeaderBytes(source),
        )
        val mime = com.atlas.music.util.MediaFormatHelper.mediaStoreMimeForExtension(ext)
        val safeTitle = title.replace(Regex("[/\\\\:*?\"<>|]"), "_").take(80)
        val displayName = "$safeTitle [atlas].$ext"
        val relativePath = if (safeSubfolder != null) "Music/Atlas Music/$safeSubfolder" else "Music/Atlas Music"
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(android.provider.MediaStore.Audio.Media.MIME_TYPE, mime)
            put(android.provider.MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
            put(android.provider.MediaStore.Audio.Media.IS_PENDING, 1)
            put(android.provider.MediaStore.Audio.Media.IS_MUSIC, 1)
            put(android.provider.MediaStore.Audio.Media.TITLE, title)
            artist.trim().takeIf { it.isNotBlank() && it != "Unknown uploader" }?.let {
                put(android.provider.MediaStore.Audio.Media.ARTIST, it)
            }
            genre.trim().takeIf { it.isNotBlank() }?.let {
                put(android.provider.MediaStore.Audio.Media.GENRE, it)
            }
            if (year in 1900..2100) {
                put(android.provider.MediaStore.Audio.Media.YEAR, year)
            }
            if (durationMs > 0L) {
                put(android.provider.MediaStore.Audio.Media.DURATION, durationMs)
            }
        }
        var uri: android.net.Uri? = null
        return try {
            uri = resolver.insert(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException("Unable to open destination stream")
            val done = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Audio.Media.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            uri.toString()
        } catch (e: Exception) {
            android.util.Log.e("DownloadManager", "moveToMediaStore failed for $displayName ($mime)", e)
            uri?.let { runCatching { resolver.delete(it, null, null) } }
            null
        }
    }

    private suspend fun moveToSafTree(
        source: java.io.File,
        treeUri: String,
        title: String,
        safeSubfolder: String? = null,
    ): String? = safWriteMutex.withLock {
        val tree = android.net.Uri.parse(treeUri)
        val resolver = context.contentResolver
        val root = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, tree) ?: return@withLock null
        val targetDir = if (safeSubfolder != null) {
            root.findFile(safeSubfolder)?.takeIf { it.isDirectory }
                ?: root.createDirectory(safeSubfolder)
                ?: return@withLock null
        } else {
            root
        }
        val ext = com.atlas.music.util.MediaFormatHelper.normalizeDownloadExtension(
            sourceExtension = source.extension,
            headerBytes = readHeaderBytes(source),
        )
        val mime = com.atlas.music.util.MediaFormatHelper.mediaStoreMimeForExtension(ext)
        val safeTitle = title.replace(Regex("[/\\\\:*?\"<>|]"), "_").take(80)
        return@withLock try {
            val doc = targetDir.createFile(mime, "$safeTitle [atlas].$ext") ?: return@withLock null
            try {
                resolver.openOutputStream(doc.uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                    ?: run {
                        runCatching { doc.delete() }
                        return@withLock null
                    }
                doc.uri.toString()
            } catch (e: Exception) {
                runCatching { doc.delete() }
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("DownloadManager", "moveToSafTree failed", e)
            null
        }
    }
}
