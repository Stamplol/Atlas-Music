package com.atlas.music.util

import com.atlas.music.data.db.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkQueryHelperTest {

    private fun track(id: Long, title: String, artist: String, album: String) = TrackEntity(
        id = id,
        uri = "content://media/external/audio/media/$id",
        filePath = "/sdcard/Music/$id.mp3",
        displayName = "$id.mp3",
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        genre = "Electronic",
        year = 2024,
        trackNumber = id.toInt(),
        discNumber = 1,
        durationMs = 180_000L,
        sizeBytes = 3_000_000L,
        dateAddedSec = 1_700_000_000L,
        dateModifiedSec = 1_700_000_000L,
        folder = "music",
        albumId = id,
        fingerprint = "$title|$artist|180",
    )

    @Test fun cleanTitleStripsYoutubeTagsAndExtensions() {
        assertEquals(
            "Hello Summer",
            ArtworkQueryHelper.cleanTitle("Hello Summer (No Copyright Music _ Free Download) [atlas].m4a"),
        )
        assertEquals(
            "One More Time",
            ArtworkQueryHelper.cleanTitle("01_One More Time (Official Video) [HD].mp3"),
        )
        assertEquals("Midnight City", ArtworkQueryHelper.cleanTitle("Midnight_City [Lyrics]"))
    }

    @Test fun shouldFetchOnlineSkipsSyntheticAndUnknownArtistTracks() {
        assertFalse(ArtworkQueryHelper.shouldFetchOnline("atlas_valid", "Unknown artist"))
        assertFalse(ArtworkQueryHelper.shouldFetchOnline("atlas_long", "<unknown>"))
        assertFalse(ArtworkQueryHelper.shouldFetchOnline("ab", "Unknown artist"))
        assertFalse(ArtworkQueryHelper.shouldFetchOnline("Hello Summer [atlas]", "Unknown artist"))
        assertFalse(ArtworkQueryHelper.shouldFetchOnline("Me at the zoo [atlas]", "Unknown artist"))
        assertTrue(ArtworkQueryHelper.shouldFetchOnline("Digital Love", "Daft Punk"))
        assertTrue(ArtworkQueryHelper.shouldFetchOnline("01_One More Time (Official Video).mp3", "Daft Punk"))
    }

    @Test fun metadataCacheKeySharesRealAlbumAcrossTracks() {
        val k1 = ArtworkQueryHelper.metadataCacheKey("Daft Punk", "Discovery", "Voyager")
        val k2 = ArtworkQueryHelper.metadataCacheKey("Daft Punk", "Discovery", "Digital Love")
        assertEquals(k1, k2)
        assertTrue(k1.startsWith("album|daft punk|discovery"))

        val k3 = ArtworkQueryHelper.metadataCacheKey("Unknown artist", "Atlas Music", "Hello Summer [atlas]")
        val k4 = ArtworkQueryHelper.metadataCacheKey("Unknown artist", "Atlas Music", "Me at the zoo [atlas]")
        assertFalse(k3 == k4)
        assertTrue(k3.startsWith("track|"))
    }

    @Test fun pickBestCandidateScoresArtistTitleAndRejectsWrongMatch() {
        val candidates = listOf(
            ArtworkCandidate("Tribute Band", "Digital Love (Karaoke)", "Tribute Hits", "https://example.com/bad.jpg"),
            ArtworkCandidate("Daft Punk", "Digital Love", "Discovery", "https://is1-ssl.mzstatic.com/image/thumb/x/100x100bb.jpg"),
        )
        val picked = ArtworkQueryHelper.pickBestCandidate(candidates, "Daft Punk", "Digital Love", "Discovery")
        assertNotNull(picked)
        assertEquals("Daft Punk", picked!!.artist)
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/x/600x600bb.jpg",
            ArtworkQueryHelper.upgradeArtworkUrl(picked.url),
        )

        val unrelated = listOf(
            ArtworkCandidate("Completely Random", "Other Song", "Other Album", "https://example.com/wrong.jpg"),
        )
        assertNull(ArtworkQueryHelper.pickBestCandidate(unrelated, "Daft Punk", "Digital Love", "Discovery"))
    }

    @Test fun selectDistinctCoverTracksPrioritizesDistinctAlbums() {
        val list = listOf(
            track(1, "Voyager", "Daft Punk", "Discovery"),
            track(2, "Digital Love", "Daft Punk", "Discovery"),
            track(3, "Feather", "Nujabes", "Modal Soul"),
            track(4, "Midnight City", "M83", "Hurry Up"),
        )
        val picked = ArtworkQueryHelper.selectDistinctCoverTracks(list, maxCount = 3)
        assertEquals(listOf(1L, 3L, 4L), picked.map { it.id })
    }
}
