package com.atlas.music.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import com.atlas.music.data.db.AtlasDatabase
import com.atlas.music.data.db.TrackEntity
import com.atlas.music.di.SettingsRepository
import com.atlas.music.downloads.PythonBridge
import com.atlas.music.util.ArtworkCandidate
import com.atlas.music.util.ArtworkQueryEntity
import com.atlas.music.util.ArtworkQueryHelper
import com.atlas.music.util.NetworkSecurity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Resolves real album/song cover art with a 3-tier pipeline and persistent disk cache:
 * 1) Local embedded artwork (MediaMetadataRetriever, Android ContentResolver.loadThumbnail, sidecar image files)
 * 2) Recorded YouTube/SoundCloud DownloadTask thumbnail URLs
 * 3) Online official album/single artwork via iTunes Search & Deezer Search APIs (+ optional YouTube fallback for untagged YouTube tracks)
 */
class ArtworkRepository(
    private val context: Context,
    private val db: AtlasDatabase,
    private val settingsRepository: SettingsRepository,
) {
    private val cacheDir = File(context.cacheDir, "real_artwork").apply { mkdirs() }
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val networkSemaphore = Semaphore(3)
    private val pythonMutex = Mutex()
    private val pythonBridge by lazy { PythonBridge(context) }

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .dns(NetworkSecurity.safePublicDns)
        .addNetworkInterceptor(NetworkSecurity.httpsOnlyInterceptor)
        .build()

    /** Cached positive matches keyed by stable file key or metadata key. */
    private val memCache = ConcurrentHashMap<String, File>()
    private val negativeMiss = ConcurrentHashMap<String, Long>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<File?>>()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun cachedTrackCover(track: TrackEntity): File? {
        val fKey = fileKey(track)
        memCache[fKey]?.takeIf { it.isFile && it.length() > 512L }?.let { return it }
        val fileCached = cacheFileFor(fKey)
        if (fileCached.isFile && fileCached.length() > 512L) {
            memCache[fKey] = fileCached
            return fileCached
        }
        if (ArtworkQueryHelper.shouldFetchOnline(track.title, track.artist)) {
            val mKey = metadataKey(track)
            memCache[mKey]?.takeIf { it.isFile && it.length() > 512L }?.let { return it }
            val metaCached = cacheFileFor(mKey)
            if (metaCached.isFile && metaCached.length() > 512L) {
                memCache[mKey] = metaCached
                return metaCached
            }
        }
        return null
    }

    suspend fun resolveTrackCover(track: TrackEntity): File? {
        cachedTrackCover(track)?.let { return it }

        val fetchOnline = runCatching { settingsRepository.settings.first().fetchOnlineArtwork }.getOrDefault(true)
        val coalesceKey = "${fileKey(track)}|${metadataKey(track)}|$fetchOnline"

        inFlight[coalesceKey]?.let { existing ->
            return existing.await()
        }

        val deferred = CompletableDeferred<File?>()
        val raced = inFlight.putIfAbsent(coalesceKey, deferred)
        if (raced != null) return raced.await()

        repoScope.launch {
            val result = runCatching { resolveInternal(track, fetchOnline) }.getOrNull()
            deferred.complete(result)
            inFlight.remove(coalesceKey, deferred)
            if (result != null) {
                _revision.value = _revision.value + 1
            }
        }
        return deferred.await()
    }

    fun prefetch(tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        repoScope.launch {
            for (track in tracks.take(24)) {
                if (cachedTrackCover(track) != null) continue
                resolveTrackCover(track)
            }
        }
    }

    fun clearOnlineCache() = wipeCache(prefixFilter = "meta_")

    fun clearAllCache() = wipeCache(prefixFilter = null)

    suspend fun forceRefreshTrackCover(track: TrackEntity): File? {
        val fKey = fileKey(track)
        val mKey = metadataKey(track)
        memCache.remove(fKey)
        memCache.remove(mKey)
        negativeMiss.remove(mKey)
        runCatching { cacheFileFor(fKey).delete() }
        runCatching { cacheFileFor(mKey).delete() }
        _revision.value = _revision.value + 1
        return resolveTrackCover(track)
    }

    private fun wipeCache(prefixFilter: String?) {
        repoScope.launch {
            memCache.clear()
            negativeMiss.clear()
            cacheDir.listFiles()?.forEach { f ->
                if (prefixFilter == null || f.name.startsWith(prefixFilter)) {
                    f.delete()
                }
            }
            _revision.value = _revision.value + 1
        }
    }

    private suspend fun resolveInternal(track: TrackEntity, fetchOnline: Boolean): File? {
        val fKey = fileKey(track)
        val mKey = metadataKey(track)

        // Tier 1: Local embedded picture / MediaStore thumbnail / sidecar image
        extractLocalArtworkBytes(track)?.let { bytes ->
            saveValidatedImage(fKey, bytes)?.let { return it }
        }

        // Tier 2: Known thumbnail URL from Downloads database (preferring HD YouTube variants)
        if (fetchOnline && track.filePath.isNotBlank()) {
            val thumbUrl = runCatching { db.downloadDao().findThumbnailByOutputPath(track.filePath) }.getOrNull()
            if (!thumbUrl.isNullOrBlank()) {
                for (candidateUrl in ArtworkQueryHelper.thumbnailCandidates(thumbUrl)) {
                    val imgBytes = networkSemaphore.withPermit { downloadBytes(candidateUrl) }
                    if (imgBytes != null) {
                        saveValidatedImage(fKey, imgBytes)?.let { return it }
                    }
                }
            }
        }

        if (!fetchOnline || !ArtworkQueryHelper.shouldFetchOnline(track.title, track.artist)) {
            return null
        }

        // Another concurrent task may have populated metadata cache for the same album while Tier 1 ran
        val existingMeta = cacheFileFor(mKey)
        if (existingMeta.isFile && existingMeta.length() > 512L) {
            memCache[mKey] = existingMeta
            return existingMeta
        }

        val missUntil = negativeMiss[mKey]
        if (missUntil != null && System.currentTimeMillis() < missUntil) {
            return null
        }

        return networkSemaphore.withPermit {
            cacheFileFor(mKey).takeIf { it.isFile && it.length() > 512L }?.let {
                memCache[mKey] = it
                return@withPermit it
            }

            val lookup = lookupOnlineCoverUrl(track)
            if (lookup.url != null) {
                val imgBytes = downloadBytes(lookup.url)
                if (imgBytes != null) {
                    saveValidatedImage(mKey, imgBytes)?.let { saved ->
                        negativeMiss.remove(mKey)
                        return@withPermit saved
                    }
                }
            }
            // Retry network/transient issues soon; keep confirmed catalog misses quiet longer
            val backoffMs = if (lookup.hadNetworkError) 60_000L else 6L * 3_600_000L
            negativeMiss[mKey] = System.currentTimeMillis() + backoffMs
            null
        }
    }

    private fun extractLocalArtworkBytes(track: TrackEntity): ByteArray? {
        // 1a. MediaMetadataRetriever embedded picture (works even on SAF URIs & albumId == 0)
        val mmr = MediaMetadataRetriever()
        val pic = runCatching {
            if (track.uri.startsWith("content://")) {
                mmr.setDataSource(context, Uri.parse(track.uri))
            } else if (track.filePath.isNotBlank() && File(track.filePath).isFile) {
                mmr.setDataSource(track.filePath)
            }
            mmr.embeddedPicture
        }.getOrNull()
        runCatching { mmr.release() }
        if (pic != null && pic.size > 512) return pic

        // 1b. Android Q+ ContentResolver.loadThumbnail directly on track URI
        if (track.uri.startsWith("content://")) {
            val bmp = runCatching {
                context.contentResolver.loadThumbnail(Uri.parse(track.uri), Size(512, 512), null)
            }.getOrNull()
            if (bmp != null) {
                val out = ByteArrayOutputStream()
                if (bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                    bmp.recycle()
                    val bytes = out.toByteArray()
                    if (bytes.size > 512) return bytes
                } else {
                    bmp.recycle()
                }
            }
        }

        // 1c. Sidecar cover art next to local audio file
        if (track.filePath.isNotBlank()) {
            val audioFile = File(track.filePath)
            val dir = audioFile.parentFile
            if (dir != null && dir.isDirectory) {
                val stem = audioFile.nameWithoutExtension
                val candidates = listOf(
                    File(dir, "$stem.jpg"),
                    File(dir, "$stem.png"),
                    File(dir, "cover.jpg"),
                    File(dir, "cover.png"),
                    File(dir, "folder.jpg"),
                    File(dir, "folder.png"),
                    File(dir, "artwork.jpg"),
                )
                for (img in candidates) {
                    if (img.isFile && img.length() in 1024L..8_000_000L) {
                        val bytes = runCatching { img.readBytes() }.getOrNull()
                        if (bytes != null) return bytes
                    }
                }
            }
        }
        return null
    }

    private data class LookupOutcome(
        val url: String?,
        val hadNetworkError: Boolean,
    )

    private suspend fun lookupOnlineCoverUrl(track: TrackEntity): LookupOutcome {
        var networkError = false
        val queries = ArtworkQueryHelper.buildQueries(track.artist, track.album, track.title)
        val cleanArtist = ArtworkQueryHelper.cleanArtist(track.artist)
        val cleanTitle = ArtworkQueryHelper.cleanTitle(track.title)

        // 1. iTunes Search API (official album/single art up to 600x600px, zero API key)
        for (q in queries) {
            val entityParam = if (q.entity == ArtworkQueryEntity.ALBUM) "album" else "song"
            val enc = URLEncoder.encode(q.term, "UTF-8")
            val apiUrl = "https://itunes.apple.com/search?term=$enc&media=music&entity=$entityParam&limit=6"
            val body = fetchText(apiUrl)
            if (body == null) {
                networkError = true
                continue
            }
            val candidates = parseItunesCandidates(body)
            val best = ArtworkQueryHelper.pickBestCandidate(candidates, track.artist, track.title, track.album)
            if (best != null) {
                return LookupOutcome(ArtworkQueryHelper.upgradeArtworkUrl(best.url), false)
            }
        }

        // 2. Deezer Search API fallback
        val dzTerm = if (cleanArtist.isNotBlank()) "artist:\"$cleanArtist\" track:\"$cleanTitle\"" else cleanTitle
        val dzUrl = "https://api.deezer.com/search?q=${URLEncoder.encode(dzTerm, "UTF-8")}&limit=5"
        val dzBody = fetchText(dzUrl)
        if (dzBody == null) {
            networkError = true
        } else {
            val dzCandidates = parseDeezerCandidates(dzBody)
            val best = ArtworkQueryHelper.pickBestCandidate(dzCandidates, track.artist, track.title, track.album)
            if (best != null) {
                return LookupOutcome(best.url, false)
            }
        }

        // 3. YouTube thumbnail fallback for untagged / Atlas Music downloaded items
        val looksYoutubeOrigin = cleanArtist.isBlank() || track.folder.contains("atlas music", ignoreCase = true)
        if (looksYoutubeOrigin && cleanTitle.length >= 4 && pythonBridge.isAvailable()) {
            val ytUrl = pythonMutex.withLock {
                runCatching {
                    val q = if (cleanArtist.isNotBlank()) "$cleanArtist - $cleanTitle" else cleanTitle
                    val json = pythonBridge.search(q, "youtube", limit = 1)
                    if (json.optBoolean("ok")) {
                        json.optJSONArray("entries")?.optJSONObject(0)?.optString("thumbnail")
                            ?.takeIf { it.startsWith("https://") }
                    } else null
                }.getOrNull()
            }
            if (ytUrl != null) return LookupOutcome(ytUrl, false)
        }

        return LookupOutcome(null, networkError)
    }

    private fun parseItunesCandidates(body: String): List<ArtworkCandidate> = runCatching {
        val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("artworkUrl100").ifBlank { obj.optString("artworkUrl60") }
                if (url.isBlank()) continue
                add(
                    ArtworkCandidate(
                        artist = obj.optString("artistName"),
                        title = obj.optString("trackName"),
                        album = obj.optString("collectionName"),
                        url = url,
                    )
                )
            }
        }
    }.getOrElse { emptyList() }

    private fun parseDeezerCandidates(body: String): List<ArtworkCandidate> = runCatching {
        val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val albumObj = obj.optJSONObject("album")
                val url = albumObj?.optString("cover_xl")?.takeIf { it.isNotBlank() }
                    ?: albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() }
                    ?: albumObj?.optString("cover_medium")
                    ?: ""
                if (url.isBlank()) continue
                add(
                    ArtworkCandidate(
                        artist = obj.optJSONObject("artist")?.optString("name").orEmpty(),
                        title = obj.optString("title"),
                        album = albumObj?.optString("title").orEmpty(),
                        url = url,
                    )
                )
            }
        }
    }.getOrElse { emptyList() }

    private fun fetchText(url: String): String? = runCatching {
        if (!NetworkSecurity.isSafeHttpsUrl(url)) return null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "AtlasMusic/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body ?: return null
            val len = body.contentLength()
            if (len > 2_000_000L) return null
            body.source().let { src ->
                val limited = okio.Buffer()
                var total = 0L
                val buf = okio.Buffer()
                while (!src.exhausted()) {
                    val read = src.read(buf, 8192L)
                    if (read <= 0L) break
                    total += read
                    if (total > 2_000_000L) return null
                    limited.write(buf, read)
                }
                limited.readUtf8()
            }
        }
    }.getOrNull()

    private fun downloadBytes(url: String): ByteArray? = runCatching {
        if (!NetworkSecurity.isSafeHttpsUrl(url)) return null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "AtlasMusic/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val bytes = resp.body?.bytes() ?: return null
            if (bytes.size in 1024..6_000_000) bytes else null
        }
    }.getOrNull()

    private fun saveValidatedImage(key: String, bytes: ByteArray): File? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth !in 32..4096 || opts.outHeight !in 32..4096) return null

        val target = cacheFileFor(key)
        val tmp = File(cacheDir, "${target.name}.tmp")
        return runCatching {
            FileOutputStream(tmp).use { it.write(bytes) }
            if (tmp.renameTo(target)) {
                memCache[key] = target
                target
            } else {
                tmp.delete()
                null
            }
        }.getOrElse {
            tmp.delete()
            null
        }
    }

    private fun fileKey(track: TrackEntity): String =
        "file_${sha256(track.uri.ifBlank { "${track.id}|${track.filePath}" })}"

    private fun metadataKey(track: TrackEntity): String {
        val rawKey = ArtworkQueryHelper.metadataCacheKey(track.artist, track.album, track.title)
        return "meta_${sha256(rawKey.lowercase(Locale.ROOT))}"
    }

    private fun cacheFileFor(key: String): File = File(cacheDir, "$key.jpg")

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(24) {
            for (i in 0 until 12) {
                append("%02x".format(digest[i]))
            }
        }
    }
}
