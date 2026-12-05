package com.atlas.music.util

import com.atlas.music.di.AtlasSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverModeAndSeedTest {

    @Test fun coverDisplayModeFromKeyDefaultsAndMatches() {
        assertEquals(CoverDisplayMode.REAL, CoverDisplayMode.fromKey(null))
        assertEquals(CoverDisplayMode.REAL, CoverDisplayMode.fromKey("unknown_value"))
        assertEquals(CoverDisplayMode.REAL, CoverDisplayMode.fromKey("REAL"))
        assertEquals(CoverDisplayMode.PLACEHOLDER, CoverDisplayMode.fromKey("PLACEHOLDER"))
    }

    @Test fun preferPlaceholderInRealModeRespectsOverrides() {
        val trackA = "content://media/external/audio/media/101"
        val trackB = "content://media/external/audio/media/102"
        val settings = AtlasSettings(
            coverDisplayMode = CoverDisplayMode.REAL,
            placeholderOverrideUris = setOf(trackA),
            realOverrideUris = setOf(trackB),
        )

        assertTrue(settings.preferPlaceholderFor(trackA))
        assertFalse(settings.preferPlaceholderFor(trackB))
        assertFalse(settings.preferPlaceholderFor("content://media/external/audio/media/999"))
    }

    @Test fun preferPlaceholderInPlaceholderModeRespectsOverrides() {
        val trackA = "content://media/external/audio/media/101"
        val trackB = "content://media/external/audio/media/102"
        val settings = AtlasSettings(
            coverDisplayMode = CoverDisplayMode.PLACEHOLDER,
            placeholderOverrideUris = setOf(trackA),
            realOverrideUris = setOf(trackB),
        )

        assertTrue(settings.preferPlaceholderFor(trackA))
        assertFalse(settings.preferPlaceholderFor(trackB))
        assertTrue(settings.preferPlaceholderFor("content://media/external/audio/media/999"))
    }

    @Test fun coverArtVariantAndGroundAreDeterministicAndInBounds() {
        val seeds = listOf(Int.MIN_VALUE, -999999, -1, 0, 1, 42, 1234567, Int.MAX_VALUE)
        for (seed in seeds) {
            val variant1 = CoverArtGenerator.variantForSeed(seed)
            val variant2 = CoverArtGenerator.variantForSeed(seed)
            assertEquals(variant1, variant2)
            assertTrue(variant1 in CoverArtGenerator.AUTO_COVERS)

            val ground1 = CoverArtGenerator.groundForSeed(seed)
            val ground2 = CoverArtGenerator.groundForSeed(seed)
            assertEquals(ground1, ground2)
            assertTrue(ground1 in CoverArtGenerator.GROUND_PAIRS)
        }
    }

    @Test fun youtubeThumbnailCandidatesPreferHdFirst() {
        val yt = ArtworkQueryHelper.thumbnailCandidates("http://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg",
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            ),
            yt,
        )

        val itunes = ArtworkQueryHelper.thumbnailCandidates("http://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg")
        assertEquals(
            listOf("https://is1-ssl.mzstatic.com/image/thumb/600x600bb.jpg"),
            itunes,
        )
    }
}
