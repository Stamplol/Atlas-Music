package com.atlas.music.util

/**
 * Parses pasted Spotify / CSV / plain-text tracklists into structured search queries
 * so users can rebuild existing playlists locally on-device in one tap.
 */
object TracklistParser {

    data class TrackQuery(
        val artist: String,
        val title: String,
        val searchQuery: String,
    )

    private val LEADING_INDEX = Regex("""^\s*(?:\d+[.):\-\]]\s+|[-•*]\s+)""")
    private val PAREN_DURATION = Regex("""\s+\[?\d{1,2}:\d{2}]?\s*$""")

    fun parse(raw: String, maxTracks: Int = 80): List<TrackQuery> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) return emptyList()

        // Check if Exportify / Spotify CSV header is present
        val firstLower = lines.first().lowercase()
        val startIdx = if (firstLower.contains("track name") || firstLower.contains("artist name")) 1 else 0
        val out = mutableListOf<TrackQuery>()
        val seen = HashSet<String>()

        for (i in startIdx until lines.size) {
            if (out.size >= maxTracks) break
            val line = lines[i]
            val parsed = parseLine(line) ?: continue
            val key = parsed.searchQuery.lowercase()
            if (seen.add(key)) out += parsed
        }
        return out
    }

    private fun parseLine(rawLine: String): TrackQuery? {
        var clean = LEADING_INDEX.replace(rawLine, "").trim()
        clean = PAREN_DURATION.replace(clean, "").trim()
        if (clean.length < 2 || clean.startsWith("http://") || clean.startsWith("https://")) return null

        // CSV style: "Track Name","Artist Name(s)" or Track,Artist
        if (clean.contains(',') && (clean.startsWith("\"") || clean.count { it == ',' } >= 1)) {
            val cols = parseCsvRow(clean)
            if (cols.size >= 2) {
                val track = cols.getOrNull(0)?.trim().orEmpty()
                val artist = cols.getOrNull(1)?.trim().orEmpty()
                val looksSpotifyCsv = cols.size >= 4 && cols.getOrNull(0)?.startsWith("spotify:track:", ignoreCase = true) == true
                val realTrack = if (looksSpotifyCsv) cols.getOrNull(1)?.trim().orEmpty() else track
                val realArtist = if (looksSpotifyCsv) cols.getOrNull(3)?.trim().orEmpty() else artist
                if (realTrack.isNotBlank() && realArtist.isNotBlank()) {
                    return TrackQuery(realArtist.take(80), realTrack.take(100), "$realArtist - $realTrack".take(140))
                }
            }
        }

        // Dash separator: "Artist - Title" or "Artist — Title" or "Artist – Title"
        val dashSep = listOf(" — ", " – ", " - ").firstOrNull { clean.contains(it) }
        if (dashSep != null) {
            val idx = clean.indexOf(dashSep)
            val left = clean.substring(0, idx).trim()
            val right = clean.substring(idx + dashSep.length).trim()
            if (left.isNotBlank() && right.isNotBlank()) {
                return TrackQuery(left.take(80), right.take(100), "$left - $right".take(140))
            }
        }

        // "Title by Artist"
        val byMatch = Regex("""^(.+?)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE).matchEntire(clean)
        if (byMatch != null) {
            val title = byMatch.groupValues[1].trim()
            val artist = byMatch.groupValues[2].trim()
            if (title.isNotBlank() && artist.isNotBlank()) {
                return TrackQuery(artist.take(80), title.take(100), "$artist - $title".take(140))
            }
        }

        // Fallback: raw query treated as title/search
        return TrackQuery("", clean.take(100), clean.take(140))
    }

    private fun parseCsvRow(line: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result += cur.toString()
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
        }
        result += cur.toString()
        return result
    }
}
