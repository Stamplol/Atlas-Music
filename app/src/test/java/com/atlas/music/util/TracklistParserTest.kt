package com.atlas.music.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TracklistParserTest {

    @Test fun handlesDashNumberedByAndCsvFormats() {
        val raw = """
            "Spotify URI","Track Name","Artist Name(s)","Album Name"
            "spotify:track:111","One More Time","Album","Daft Punk"
            1. Nujabes - Feather [02:55]
            2) Justice — Genesis
            - Midnight City by M83
            https://open.spotify.com/track/ignored_url
            1. Nujabes - Feather
        """.trimIndent()

        val parsed = TracklistParser.parse(raw)
        assertEquals(4, parsed.size)
        assertEquals("Daft Punk - One More Time", parsed[0].searchQuery)
        assertEquals("Nujabes", parsed[1].artist)
        assertEquals("Feather", parsed[1].title)
        assertEquals("Justice - Genesis", parsed[2].searchQuery)
        assertEquals("M83 - Midnight City", parsed[3].searchQuery)
    }
}
