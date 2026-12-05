package com.atlas.music.util

import com.atlas.music.data.db.TrackEntity
import java.util.Locale

enum class ArtworkQueryEntity { SONG, ALBUM }

data class ArtworkSearchQuery(
    val term: String,
    val entity: ArtworkQueryEntity,
)

data class ArtworkCandidate(
    val artist: String,
    val title: String,
    val album: String,
    val url: String,
)

/**
 * Pure-Kotlin artwork query builder, title sanitizer, candidate relevance scorer,
 * and playlist/album cover deduplicator — zero Android dependencies so JVM tests
 * exercise the exact same selection logic used at runtime.
 */
object ArtworkQueryHelper {

    private val GENERIC_ARTISTS = setOf("", "<unknown>", "unknown", "unknown artist", "various artists")
    private val GENERIC_ALBUMS = setOf(
        "", "<unknown>", "unknown", "unknown album", "samples", "atlas music",
        "local", "music", "download", "downloads", "recordings", "audio",
    )
    private val SYNTHETIC_TITLES = Regex("""^(?:atlas[ _-].*|test[ _-]?tone.*|sample[ _-]?\d*|track[ _-]?\d+)$""", RegexOption.IGNORE_CASE)
    private val BRACKET_JUNK = Regex(
        """\s*(?:\[(?:atlas|official\s*(?:music\s*)?(?:video|audio|lyric\s*video)?|lyrics?|hd|4k|hq|visualizer|ncs[^]]*)]|\((?:official\s*(?:music\s*)?(?:video|audio|lyric\s*video)?|lyrics?|no\s*copyright\s*music[^)]*|free\s*download[^)]*|audio|visualizer|hd)\))""",
        RegexOption.IGNORE_CASE,
    )
    private val FILE_EXT = Regex("""\.(?:mp3|flac|m4a|opus|ogg|wav|mka|aac|webm)$""", RegexOption.IGNORE_CASE)
    private val TRACK_NUM_PREFIX = Regex("""^\d{1,3}[\s._-]+(?=[A-Za-z])""")

    fun cleanArtist(raw: String): String {
        val t = raw.trim()
        return if (t.lowercase(Locale.ROOT) in GENERIC_ARTISTS) "" else t
    }

    fun cleanAlbum(raw: String): String {
        val t = raw.trim()
        return if (t.lowercase(Locale.ROOT) in GENERIC_ALBUMS) "" else t
    }

    fun cleanTitle(raw: String): String {
        var s = raw.trim()
        s = FILE_EXT.replace(s, "")
        repeat(3) {
            s = BRACKET_JUNK.replace(s, "")
        }
        s = s.replace('_', ' ').replace(Regex("""\s{2,}"""), " ").trim()
        s = TRACK_NUM_PREFIX.replace(s, "").trim()
        return s
    }

    fun shouldFetchOnline(title: String, artist: String): Boolean {
        if (SYNTHETIC_TITLES.matches(title.trim())) return false
        val t = cleanTitle(title)
        if (t.length < 2 || SYNTHETIC_TITLES.matches(t)) return false
        // Only query external music catalogs when a real artist name is known;
        // otherwise rely on local embedded art / DownloadTask thumbnail URLs to avoid mismatches.
        return cleanArtist(artist).isNotBlank()
    }

    fun metadataCacheKey(artist: String, album: String, title: String): String {
        val ca = cleanArtist(artist).lowercase(Locale.ROOT)
        val calb = cleanAlbum(album).lowercase(Locale.ROOT)
        val ct = cleanTitle(title).lowercase(Locale.ROOT)
        return if (ca.isNotBlank() && calb.isNotBlank()) {
            "album|$ca|$calb"
        } else {
            "track|$ca|$ct"
        }
    }

    fun buildQueries(artist: String, album: String, title: String): List<ArtworkSearchQuery> {
        val ca = cleanArtist(artist)
        val calb = cleanAlbum(album)
        val ct = cleanTitle(title)
        val queries = mutableListOf<ArtworkSearchQuery>()

        if (ca.isNotBlank() && ct.isNotBlank()) {
            queries += ArtworkSearchQuery("$ca $ct", ArtworkQueryEntity.SONG)
        }
        if (ca.isNotBlank() && calb.isNotBlank()) {
            queries += ArtworkSearchQuery("$ca $calb", ArtworkQueryEntity.ALBUM)
        }
        if (ct.isNotBlank() && (ca.isBlank() || queries.isEmpty())) {
            queries += ArtworkSearchQuery(ct, ArtworkQueryEntity.SONG)
        }
        return queries.distinctBy { "${it.entity}:${it.term.lowercase(Locale.ROOT)}" }
    }

    fun pickBestCandidate(
        candidates: List<ArtworkCandidate>,
        targetArtist: String,
        targetTitle: String,
        targetAlbum: String,
    ): ArtworkCandidate? {
        if (candidates.isEmpty()) return null
        val tArtist = normalizeTokens(cleanArtist(targetArtist))
        val tTitle = normalizeTokens(cleanTitle(targetTitle))
        val tAlbum = normalizeTokens(cleanAlbum(targetAlbum))

        var best: ArtworkCandidate? = null
        var bestScore = Int.MIN_VALUE

        for (c in candidates) {
            if (c.url.isBlank()) continue
            val cArtist = normalizeTokens(c.artist)
            val cTitle = normalizeTokens(cleanTitle(c.title))
            val cAlbum = normalizeTokens(c.album)

            var score = 0
            if (tArtist.isNotEmpty()) {
                val overlap = tArtist.count { it in cArtist || cArtist.any { ca -> ca.contains(it) || it.contains(ca) } }
                score += if (overlap == tArtist.size) 50 else if (overlap > 0) overlap * 18 else -35
            }
            if (tTitle.isNotEmpty()) {
                val overlap = tTitle.count { it in cTitle || cTitle.any { ct -> ct.contains(it) || it.contains(ct) } }
                score += if (overlap == tTitle.size) 45 else if (overlap > 0) overlap * 16 else 0
            }
            if (tAlbum.isNotEmpty()) {
                val overlap = tAlbum.count { it in cAlbum || cAlbum.any { ca -> ca.contains(it) || it.contains(ca) } }
                score += if (overlap == tAlbum.size) 30 else if (overlap > 0) overlap * 10 else 0
            }
            // Reject tribute / karaoke / unrelated noise unless user actually asked for it
            val titleLower = c.title.lowercase(Locale.ROOT)
            val targetLower = targetTitle.lowercase(Locale.ROOT)
            if ((titleLower.contains("karaoke") || titleLower.contains("tribute")) &&
                !targetLower.contains("karaoke") && !targetLower.contains("tribute")
            ) {
                score -= 40
            }
            if (score > bestScore) {
                bestScore = score
                best = c
            }
        }
        val minRequired = if (tArtist.isNotEmpty()) 45 else 28
        return if (bestScore >= minRequired) best else null
    }

    fun upgradeArtworkUrl(url: String): String {
        return url
            .replace(Regex("""/\d{2,3}x\d{2,3}bb\."""), "/600x600bb.")
            .replace("http://", "https://")
    }

    /**
     * Ordered candidate URLs when fetching a known track/download thumbnail.
     * Upgrades YouTube i.ytimg.com `hqdefault`/`mqdefault` links to `maxresdefault`/`sddefault` first
     * so downloaded tracks get crisp uncropped 16:9/square art whenever available.
     */
    fun thumbnailCandidates(rawUrl: String): List<String> {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return emptyList()
        val ytMatch = Regex(
            """^(https?://i\d?\.ytimg\.com/vi/[^/]+/)(?:hqdefault|mqdefault|sddefault)(\.\w+(?:\?.*)?)$""",
            RegexOption.IGNORE_CASE,
        ).matchEntire(clean)
        if (ytMatch != null) {
            val prefix = ytMatch.groupValues[1].replace("http://", "https://")
            val suffix = ytMatch.groupValues[2]
            return listOf(
                "${prefix}maxresdefault$suffix",
                "${prefix}sddefault$suffix",
                upgradeArtworkUrl(clean),
            ).distinct()
        }
        return listOf(upgradeArtworkUrl(clean))
    }

    /**
     * Pick up to [maxCount] tracks maximizing distinct (artist, album) pairs first so multi-tile
     * playlist mosaics display varied album covers rather than repeating one album.
     */
    fun selectDistinctCoverTracks(tracks: List<TrackEntity>, maxCount: Int = 3): List<TrackEntity> {
        if (tracks.size <= maxCount) return tracks
        val chosen = mutableListOf<TrackEntity>()
        val seenKeys = HashSet<String>()
        for (t in tracks) {
            val key = "${cleanArtist(t.artist).lowercase(Locale.ROOT)}|${cleanAlbum(t.album).ifBlank { cleanTitle(t.title) }.lowercase(Locale.ROOT)}"
            if (seenKeys.add(key)) {
                chosen += t
                if (chosen.size >= maxCount) return chosen
            }
        }
        for (t in tracks) {
            if (t !in chosen) {
                chosen += t
                if (chosen.size >= maxCount) break
            }
        }
        return chosen
    }

    private fun normalizeTokens(raw: String): List<String> =
        raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
}
