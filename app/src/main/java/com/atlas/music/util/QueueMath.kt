package com.atlas.music.util

import com.atlas.music.data.db.TrackEntity

data class QueueEntry(
    val queueIndex: Int,
    val uniqueKey: String,
    val track: TrackEntity,
)

/**
 * Pure-Kotlin queue entry mapping and remaining-duration calculations.
 * Preserves duplicate track occurrences accurately in exact player index order.
 */
object QueueMath {

    fun buildQueueEntries(
        queueTrackIds: List<Long>,
        tracksById: Map<Long, TrackEntity>,
    ): List<QueueEntry> {
        if (queueTrackIds.isEmpty()) return emptyList()
        val seenCounts = HashMap<Long, Int>(queueTrackIds.size)
        val out = ArrayList<QueueEntry>(queueTrackIds.size)
        queueTrackIds.forEachIndexed { idx, id ->
            val track = tracksById[id] ?: return@forEachIndexed
            val occurrence = seenCounts[id] ?: 0
            seenCounts[id] = occurrence + 1
            out += QueueEntry(
                queueIndex = idx,
                uniqueKey = "${track.id}#$occurrence",
                track = track,
            )
        }
        return out
    }

    /** Remaining duration from current playback position through the end of the queue. */
    fun remainingTotalMs(
        entries: List<QueueEntry>,
        currentIndex: Int,
        currentPositionMs: Long,
    ): Long {
        if (entries.isEmpty()) return 0L
        val safeIdx = currentIndex.coerceIn(0, entries.lastIndex)
        val currentRemaining = (entries[safeIdx].track.durationMs - currentPositionMs.coerceAtLeast(0L))
            .coerceAtLeast(0L)
        var upcomingSum = 0L
        for (i in (safeIdx + 1) until entries.size) {
            upcomingSum += entries[i].track.durationMs.coerceAtLeast(0L)
        }
        return currentRemaining + upcomingSum
    }

    /** Total duration of tracks strictly after [currentIndex] ("Up next"). */
    fun upNextDurationMs(
        entries: List<QueueEntry>,
        currentIndex: Int,
    ): Long {
        if (entries.isEmpty()) return 0L
        val start = (currentIndex + 1).coerceAtLeast(0)
        var sum = 0L
        for (i in start until entries.size) {
            sum += entries[i].track.durationMs.coerceAtLeast(0L)
        }
        return sum
    }
}
