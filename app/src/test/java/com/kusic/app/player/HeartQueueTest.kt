package com.kusic.app.player

import com.kusic.app.data.recordRecentId
import com.kusic.app.model.ArtistRef
import org.junit.Assert.*
import org.junit.Test
import com.kusic.app.model.Track
import kotlin.random.Random

class HeartQueueTest {
    private fun song(i: Int, artistId: Long = i.toLong()) = Track(
        id = i.toLong(),
        name = "Song $i",
        artists = "Artist $artistId",
        artistRefs = listOf(ArtistRef(artistId, "Artist $artistId")),
    )

    @Test fun noNewSongsPreservesQueue() {
        val old = (1..4).map(::song)
        assertSame(old,extendHeartQueue(old,3,old))
        assertSame(old,extendHeartQueue(old,2,emptyList()))
    }

    @Test fun trimsHistoryButKeepsCursorAndOrder() {
        val old=(1..148).map(::song)
        val result=extendHeartQueue(old,146,(147..500).map(::song))
        assertEquals(old[146],result[32])
        assertEquals(song(148),result[33])
        assertEquals(song(149),result[34])
        assertEquals(300,result.size)
        assertEquals(result.size,result.distinctBy { it.id }.size)
    }

    @Test fun sessionSeenIdsPreventReaddingTrimmedTracks() {
        val old = (1..100).map(::song)
        val seen = (1L..100L).toSet()
        // Even though track 1 is trimmed from history after index 80, seenIds blocks re-adding it.
        val result = extendHeartQueue(old, 80, listOf(song(1), song(2), song(101)), seenIds = seen)
        assertFalse(result.any { it.id == 1L })
        assertTrue(result.any { it.id == 101L })
    }

    @Test fun pickHeartSeedAnchorsCurrentTrackAndRotatesOtherwise() {
        val playlist = (1..6).map(::song)
        val anchored = pickHeartSeed(playlist, currentTrackId = 4L, recentSeedIds = listOf(4L), recentTrackIds = listOf(4L), random = Random(1))
        assertEquals(4L to true, anchored)

        val rotated = pickHeartSeed(playlist, currentTrackId = 999L, recentSeedIds = listOf(1L, 2L), recentTrackIds = listOf(3L, 4L), random = Random(2))
        assertNotNull(rotated)
        assertFalse(rotated!!.second)
        assertTrue(rotated.first in setOf(5L, 6L))
    }

    @Test fun pickFallbackHeartSeedSkipsUsedAndRecent() {
        val picked = pickFallbackHeartSeed(
            playlistSeedIds = listOf(1L, 2L, 3L, 4L),
            usedSeeds = setOf(1L, 2L),
            recentSeedIds = listOf(3L),
            recentTrackIds = emptyList(),
            random = Random(0),
        )
        assertEquals(4L, picked)
        assertNull(pickFallbackHeartSeed(listOf(1L, 2L), setOf(1L, 2L), emptyList(), emptyList()))
    }

    @Test fun rankHeartBatchInterleavesRecommendedSpreadsArtistsAndDemotesCooldown() {
        val candidates = listOf(
            HeartCandidate(song(1, artistId = 10), recommended = false), // anchor
            HeartCandidate(song(2, artistId = 20), recommended = true),
            HeartCandidate(song(3, artistId = 20), recommended = true),
            HeartCandidate(song(4, artistId = 30), recommended = true),
            HeartCandidate(song(5, artistId = 40), recommended = false),
            HeartCandidate(song(6, artistId = 50), recommended = true),  // cooled recently
            HeartCandidate(song(7, artistId = 60), recommended = false), // cooled older
            HeartCandidate(song(8, artistId = 70), recommended = true),  // already seen in session
        )
        val ranked = rankHeartBatch(
            candidates = candidates,
            seenIds = setOf(8L),
            recentTrackIds = listOf(6L, 7L),
            anchorSeedId = 1L,
            limit = 50,
        )
        assertEquals(1L, ranked.first().id)
        assertFalse(ranked.any { it.id == 8L })
        // Fresh tracks come before cooled tracks (7 then 6, oldest cooldown first)
        assertEquals(listOf(7L, 6L), ranked.takeLast(2).map { it.id })
        // Consecutive artists among fresh tracks are spread apart
        val freshSlice = ranked.subList(1, 5)
        for (i in 1 until freshSlice.size) {
            assertNotEquals(freshSlice[i - 1].artistRefs.first().id, freshSlice[i].artistRefs.first().id)
        }
    }

    @Test fun recordRecentIdDeduplicatesAndCapsLimit() {
        val updated = recordRecentId(listOf(3L, 2L, 1L), 2L, limit = 3)
        assertEquals(listOf(2L, 3L, 1L), updated)
        val capped = recordRecentId(updated, 4L, limit = 3)
        assertEquals(listOf(4L, 2L, 3L), capped)
    }
}
