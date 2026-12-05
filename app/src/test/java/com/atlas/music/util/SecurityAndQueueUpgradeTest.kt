package com.atlas.music.util

import com.atlas.music.data.db.TrackEntity
import com.atlas.music.dsp.AutoEqParser
import com.atlas.music.dsp.ParametricBand
import com.atlas.music.dsp.ParametricFilterType
import com.atlas.music.dsp.StudioConfigCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class SecurityAndQueueUpgradeTest {

    private fun track(id: Long, title: String, durationMs: Long = 120_000L) = TrackEntity(
        id = id,
        uri = "content://media/external/audio/media/$id",
        filePath = "/sdcard/Music/$id.mp3",
        displayName = "$id.mp3",
        title = title,
        artist = "Artist $id",
        album = "Album $id",
        albumArtist = "Artist $id",
        genre = "Electronic",
        year = 2025,
        trackNumber = id.toInt(),
        discNumber = 1,
        durationMs = durationMs,
        sizeBytes = 2_000_000L,
        dateAddedSec = 1_700_000_000L,
        dateModifiedSec = 1_700_000_000L,
        folder = "music/atlas music",
        albumId = id,
        fingerprint = "$title|Artist $id|$durationMs",
    )

    @Test fun sanitizeFolderSegmentBlocksTraversalAndSpecialChars() {
        assertNull(NetworkSecurity.sanitizeFolderSegment(""))
        assertNull(NetworkSecurity.sanitizeFolderSegment(".."))
        assertNull(NetworkSecurity.sanitizeFolderSegment("."))
        assertNull(NetworkSecurity.sanitizeFolderSegment("../.."))
        assertEquals(
            "etc passwd",
            NetworkSecurity.sanitizeFolderSegment("../../etc/passwd"),
        )
        assertEquals(
            "Synthwave Mix Vol 2",
            NetworkSecurity.sanitizeFolderSegment("..Synthwave: Mix/\\Vol*2? "),
        )
        assertEquals(
            "hidden",
            NetworkSecurity.sanitizeFolderSegment("...hidden"),
        )
    }

    @Test fun safeHttpsUrlAndPublicAddressRejectSsrfTargets() {
        assertTrue(NetworkSecurity.isSafeHttpsUrl("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg"))
        assertFalse(NetworkSecurity.isSafeHttpsUrl("http://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"))
        assertFalse(NetworkSecurity.isSafeHttpsUrl("file:///etc/passwd"))
        assertFalse(NetworkSecurity.isSafeHttpsUrl("https://user:pass@example.com/cover.jpg"))
        assertFalse(NetworkSecurity.isSafeHttpsUrl("https://localhost:8080/secret"))
        assertFalse(NetworkSecurity.isSafeHttpsUrl("https://metadata.local/latest"))

        assertFalse(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))))
        assertFalse(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 5))))
        assertFalse(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(172.toByte(), 16, 0, 1))))
        assertFalse(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 1))))
        assertFalse(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(169.toByte(), 254.toByte(), 169.toByte(), 254.toByte()))))
        assertFalse(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(100, 64, 0, 1))))
        assertFalse(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(ByteArray(16).apply { this[15] = 1 }))) // ::1
        assertFalse(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(ByteArray(16).apply { this[0] = 0xFC.toByte() }))) // ULA
        assertTrue(NetworkSecurity.isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1))))
    }

    @Test fun parametricBandAndCodecRejectNaNAndOversizedAutoEq() {
        val bad = ParametricBand(
            id = "bad",
            enabled = true,
            type = ParametricFilterType.PEAK,
            frequencyHz = Float.NaN,
            gainDb = Float.POSITIVE_INFINITY,
            q = Float.NEGATIVE_INFINITY,
        ).sanitized
        assertTrue(bad.frequencyHz.isFinite() && bad.frequencyHz in 20f..20_000f)
        assertTrue(bad.gainDb.isFinite() && bad.gainDb in -15f..15f)
        assertTrue(bad.q.isFinite() && bad.q in 0.25f..12f)

        val decoded = StudioConfigCodec.decodeConfig(
            "ATLAS_DSP_V1\nname=Test\npreamp=NaN\nbalance=Infinity\nband=b1|true|PEAK|NaN|NaN|NaN",
        )
        assertNotNull(decoded)
        assertTrue(decoded!!.preampDb.isFinite())
        assertTrue(decoded.channelBalance.isFinite())
        assertTrue(decoded.parametricBands.first().frequencyHz.isFinite())

        val oversized = AutoEqParser.parseImport("Filter 1: ON PK Fc 100 Hz Gain 2 dB Q 1.0\n".repeat(7000))
        assertTrue(oversized is AutoEqParser.ImportResult.Invalid)
    }

    @Test fun queueMathPreservesDuplicatesAndComputesRemaining() {
        val t10 = track(10L, "Song A", 100_000L)
        val t20 = track(20L, "Song B", 200_000L)
        val entries = QueueMath.buildQueueEntries(
            queueTrackIds = listOf(10L, 20L, 10L),
            tracksById = mapOf(10L to t10, 20L to t20),
        )
        assertEquals(3, entries.size)
        assertEquals(listOf("10#0", "20#0", "10#1"), entries.map { it.uniqueKey })
        assertEquals(listOf(0, 1, 2), entries.map { it.queueIndex })

        // Playing index 1 (Song B) at 50_000ms -> 150_000ms left in B + 100_000ms in Song A copy = 250_000ms
        assertEquals(250_000L, QueueMath.remainingTotalMs(entries, currentIndex = 1, currentPositionMs = 50_000L))
        assertEquals(100_000L, QueueMath.upNextDurationMs(entries, currentIndex = 1))
    }
}
