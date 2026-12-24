package com.kusic.app.player

import com.kusic.app.model.PlayMode
import com.kusic.app.model.Track
import kotlin.random.Random

class QueueManager(private val random: Random = Random.Default) {

    private var originalQueue: List<Track> = emptyList()
    private var playOrder: List<Int> = emptyList()
    private var orderCursor: Int = -1
    private var mode: PlayMode = PlayMode.SEQUENTIAL

    fun setQueue(tracks: List<Track>, startTrackId: Long, mode: PlayMode) {
        originalQueue = tracks
        this.mode = mode
        if (tracks.isEmpty()) {
            playOrder = emptyList()
            orderCursor = -1
            return
        }
        val startIndex = tracks.indexOfFirst { it.id == startTrackId }.let {
            if (it < 0) 0 else it
        }
        if (mode == PlayMode.SHUFFLE) {
            playOrder = buildShuffledOrder(startIndex)
            orderCursor = 0
        } else {
            playOrder = tracks.indices.toList()
            orderCursor = startIndex
        }
    }

    fun setPlayMode(mode: PlayMode) {
        if (this.mode == mode) return
        val currentIndex = currentIndex()
        this.mode = mode
        if (originalQueue.isEmpty() || currentIndex !in originalQueue.indices) {
            playOrder = originalQueue.indices.toList()
            orderCursor = if (playOrder.isEmpty()) -1 else 0
            return
        }
        if (mode == PlayMode.SHUFFLE) {
            playOrder = buildShuffledOrder(currentIndex)
            orderCursor = 0
        } else {
            playOrder = originalQueue.indices.toList()
            orderCursor = currentIndex
        }
    }

    fun queue(): List<Track> = originalQueue

    fun currentIndex(): Int = playOrder.getOrNull(orderCursor) ?: -1

    fun currentTrack(): Track? = originalQueue.getOrNull(currentIndex())

    fun peekNextTrack(manual: Boolean): Track? {
        if (playOrder.isEmpty()) return null
        if (!manual && mode == PlayMode.SINGLE_LOOP) return currentTrack()
        val nextOrderIndex = (orderCursor + 1) % playOrder.size
        return originalQueue.getOrNull(playOrder[nextOrderIndex])
    }

    fun peekUpcoming(manual: Boolean, maxCount: Int): List<Track> {
        if (playOrder.isEmpty() || maxCount <= 0) return emptyList()
        if (!manual && mode == PlayMode.SINGLE_LOOP) return listOfNotNull(currentTrack())
        val limit = minOf(maxCount, playOrder.size - 1)
        if (limit <= 0) return emptyList()
        return (1..limit).mapNotNull { offset ->
            originalQueue.getOrNull(playOrder[(orderCursor + offset) % playOrder.size])
        }
    }

    fun moveToNext(manual: Boolean): Track? {
        if (playOrder.isEmpty()) return null
        if (!manual && mode == PlayMode.SINGLE_LOOP) return currentTrack()
        orderCursor = (orderCursor + 1) % playOrder.size
        return currentTrack()
    }

    fun adjacentArtwork(): List<String> {
        if (playOrder.size < 2) return emptyList()
        val previous = originalQueue[playOrder[(orderCursor + playOrder.size - 1) % playOrder.size]]
        return listOfNotNull(peekNextTrack(manual = true), previous)
            .map { it.largeCoverUrl }
            .filter { it.isNotBlank() && it != currentTrack()?.largeCoverUrl }
            .distinct()
    }

    fun moveToPrevious(): Track? {
        if (playOrder.isEmpty()) return null
        orderCursor = (orderCursor - 1 + playOrder.size) % playOrder.size
        return currentTrack()
    }

    fun moveToTrack(trackId: Long): Track? {
        if (playOrder.isEmpty()) return null
        val orderIndex = playOrder.indexOfFirst { originalQueue.getOrNull(it)?.id == trackId }
        if (orderIndex < 0) return null
        orderCursor = orderIndex
        return currentTrack()
    }

    private fun buildShuffledOrder(startIndex: Int): List<Int> {
        val rest = originalQueue.indices
            .filter { it != startIndex }
            .toMutableList()
        for (i in rest.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = rest[i]
            rest[i] = rest[j]
            rest[j] = tmp
        }
        return listOf(startIndex) + rest
    }
}
