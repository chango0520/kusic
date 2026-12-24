package com.kusic.app.player

import com.kusic.app.model.PlayMode
import com.kusic.app.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class QueueManagerTest {
    @Test fun artNeighborsFollowManualOrderWithoutMovingCursor() {
        val q = QueueManager(Random(7))
        val list = tracks(1,2,3,4).map { it.copy(coverUrl="https://example.com/${it.id}") }
        for (mode in PlayMode.values()) {
            q.setQueue(list, 1L, mode)
            val covers = q.adjacentArtwork()
            assertEquals(1L, q.currentTrack()?.id)
            assertEquals(q.peekNextTrack(true)?.largeCoverUrl, covers.first())
            assertEquals(q.moveToPrevious()?.largeCoverUrl, covers.last())
        }
        q.setQueue(list.take(2),1L,PlayMode.SEQUENTIAL)
        assertEquals(1,q.adjacentArtwork().size)
        q.setQueue(list.take(1),1L,PlayMode.SEQUENTIAL)
        assertEquals(0,q.adjacentArtwork().size)
    }

    private fun track(id: Long) = Track(id = id, name = "t$id", artists = "a")

    private fun tracks(vararg ids: Long) = ids.map { track(it) }

    @Test
    fun sequentialNextPeekAndPreviousAreConsistent() {
        val queue = QueueManager(Random(1))
        queue.setQueue(tracks(1, 2, 3), startTrackId = 2, mode = PlayMode.SEQUENTIAL)

        assertEquals(2L, queue.currentTrack()?.id)
        assertEquals(3L, queue.peekNextTrack(manual = false)?.id)
        assertEquals(3L, queue.moveToNext(manual = false)?.id)
        assertEquals(1L, queue.peekNextTrack(manual = false)?.id)
        assertEquals(1L, queue.moveToNext(manual = true)?.id)
        assertEquals(3L, queue.moveToPrevious()?.id)
    }

    @Test
    fun sequentialLastTrackWrapsToFirst() {
        val queue = QueueManager(Random(1))
        queue.setQueue(tracks(1, 2, 3), startTrackId = 3, mode = PlayMode.SEQUENTIAL)
        assertEquals(1L, queue.peekNextTrack(manual = false)?.id)
        assertEquals(1L, queue.moveToNext(manual = false)?.id)
    }

    @Test
    fun singleLoopRepeatsCurrentForNaturalAdvanceButManualNextMoves() {
        val queue = QueueManager(Random(1))
        queue.setQueue(tracks(1, 2, 3), startTrackId = 2, mode = PlayMode.SINGLE_LOOP)

        assertEquals(2L, queue.peekNextTrack(manual = false)?.id)
        assertEquals(2L, queue.moveToNext(manual = false)?.id)
        assertEquals(2L, queue.currentTrack()?.id)
        assertEquals(3L, queue.peekNextTrack(manual = true)?.id)
        assertEquals(3L, queue.moveToNext(manual = true)?.id)
    }

    @Test
    fun shuffleKeepsCurrentTrackAndUsesOneStableOrder() {
        val queue = QueueManager(Random(42))
        queue.setQueue(tracks(1, 2, 3, 4, 5), startTrackId = 3, mode = PlayMode.SHUFFLE)

        assertEquals(3L, queue.currentTrack()?.id)

        val visited = mutableListOf<Long?>()
        visited.add(queue.currentTrack()?.id)
        repeat(4) {
            val peeked = queue.peekNextTrack(manual = false)?.id
            val moved = queue.moveToNext(manual = false)?.id
            assertEquals(peeked, moved)
            visited.add(moved)
        }
        assertEquals(5, visited.toSet().size)
        assertEquals(setOf(1L, 2L, 3L, 4L, 5L), visited.filterNotNull().toSet())
        assertEquals(3L, queue.peekNextTrack(manual = false)?.id)
        assertEquals(3L, queue.peekNextTrack(manual = true)?.id)
    }

    @Test
    fun shufflePreviousReturnsToTheTrackJustPlayed() {
        val queue = QueueManager(Random(7))
        queue.setQueue(tracks(1, 2, 3, 4), startTrackId = 1, mode = PlayMode.SHUFFLE)

        val start = queue.currentTrack()?.id
        val second = queue.moveToNext(manual = true)?.id
        assertNotNull(second)
        assertEquals(start, queue.moveToPrevious()?.id)
        assertEquals(second, queue.peekNextTrack(manual = false)?.id)
    }

    @Test
    fun setPlayModeKeepsCurrentTrackAndRebuildsOrder() {
        val queue = QueueManager(Random(3))
        queue.setQueue(tracks(1, 2, 3), startTrackId = 3, mode = PlayMode.SEQUENTIAL)

        queue.setPlayMode(PlayMode.SHUFFLE)
        assertEquals(3L, queue.currentTrack()?.id)
        assertNotEquals(3L, queue.peekNextTrack(manual = true)?.id)

        queue.setPlayMode(PlayMode.SINGLE_LOOP)
        assertEquals(3L, queue.currentTrack()?.id)
        assertEquals(3L, queue.peekNextTrack(manual = false)?.id)
        assertEquals(1L, queue.peekNextTrack(manual = true)?.id)
    }

    @Test
    fun moveToTrackSelectsExistingTrackInCurrentOrder() {
        val queue = QueueManager(Random(1))
        queue.setQueue(tracks(1, 2, 3), startTrackId = 1, mode = PlayMode.SEQUENTIAL)
        assertEquals(3L, queue.moveToTrack(3L)?.id)
        assertEquals(3L, queue.currentTrack()?.id)
        assertEquals(1L, queue.moveToNext(manual = true)?.id)
        assertNull(queue.moveToTrack(99L))
    }

    @Test
    fun emptyQueueReturnsNull() {
        val queue = QueueManager(Random(1))
        assertNull(queue.currentTrack())
        assertNull(queue.peekNextTrack(manual = false))
        assertNull(queue.moveToNext(manual = true))
        assertNull(queue.moveToPrevious())
    }

    @Test
    fun peekUpcomingReturnsBoundedOrderedSuccessorsWithoutMovingCursor() {
        val queue = QueueManager(Random(1))
        queue.setQueue(tracks(1, 2, 3, 4), startTrackId = 2, mode = PlayMode.SEQUENTIAL)
        assertEquals(listOf(3L, 4L, 1L), queue.peekUpcoming(manual = false, maxCount = 3).map { it.id })
        assertEquals(listOf(3L, 4L, 1L), queue.peekUpcoming(manual = false, maxCount = 10).map { it.id })
        assertEquals(2L, queue.currentTrack()?.id)

        queue.setPlayMode(PlayMode.SINGLE_LOOP)
        assertEquals(listOf(2L), queue.peekUpcoming(manual = false, maxCount = 3).map { it.id })
        assertEquals(listOf(3L, 4L), queue.peekUpcoming(manual = true, maxCount = 2).map { it.id })

        queue.setQueue(tracks(1), startTrackId = 1, mode = PlayMode.SEQUENTIAL)
        assertEquals(emptyList<Long>(), queue.peekUpcoming(manual = false, maxCount = 3).map { it.id })
    }
}
