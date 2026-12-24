package com.kusic.app.player

import com.kusic.app.model.Track
import kotlin.random.Random

data class HeartCandidate(
    val track: Track,
    val recommended: Boolean = false,
)

/**
 * Pick a seed track from the user's favorite playlist.
 * - If the currently playing track is in the playlist, keep it as anchor seed (returns id to true).
 * - Otherwise pick randomly avoiding recently used seeds and recently played heart tracks.
 */
internal fun pickHeartSeed(
    playlistTracks: List<Track>,
    currentTrackId: Long?,
    recentSeedIds: List<Long>,
    recentTrackIds: List<Long>,
    random: Random = Random.Default,
): Pair<Long, Boolean>? {
    if (playlistTracks.isEmpty()) return null
    if (currentTrackId != null && playlistTracks.any { it.id == currentTrackId }) {
        return currentTrackId to true
    }
    val recentSeeds = recentSeedIds.toHashSet()
    val recentTracks = recentTrackIds.toHashSet()
    val tier1 = playlistTracks.filter { it.id !in recentSeeds && it.id !in recentTracks }
    val tier2 = if (tier1.isEmpty()) playlistTracks.filter { it.id !in recentSeeds } else emptyList()
    val pool = when {
        tier1.isNotEmpty() -> tier1
        tier2.isNotEmpty() -> tier2
        else -> {
            val rank = recentSeedIds.withIndex().associate { (i, id) -> id to i }
            val maxRank = playlistTracks.maxOf { rank[it.id] ?: Int.MAX_VALUE }
            playlistTracks.filter { (rank[it.id] ?: Int.MAX_VALUE) >= (maxRank - 3).coerceAtLeast(0) }
                .ifEmpty { playlistTracks }
        }
    }
    return pool[random.nextInt(pool.size)].id to false
}

/** Pick an alternative seed for Heart refill when the tail seed returns too few fresh tracks. */
internal fun pickFallbackHeartSeed(
    playlistSeedIds: List<Long>,
    usedSeeds: Set<Long>,
    recentSeedIds: List<Long>,
    recentTrackIds: List<Long>,
    random: Random = Random.Default,
): Long? {
    val unused = playlistSeedIds.filter { it > 0L && it !in usedSeeds }
    if (unused.isEmpty()) return null
    val recentSeeds = recentSeedIds.toHashSet()
    val recentTracks = recentTrackIds.toHashSet()
    val pool = unused.filter { it !in recentSeeds && it !in recentTracks }
        .ifEmpty { unused.filter { it !in recentSeeds } }
        .ifEmpty { unused }
    return pool[random.nextInt(pool.size)]
}

/**
 * Re-rank a Heart Mode batch:
 * 1. Exclude invalid IDs, duplicates, and anything already seen in this session.
 * 2. Keep the anchor seed track first if requested and present.
 * 3. Put fresh tracks (not in cross-session cooldown) before cooled tracks.
 *    - Within fresh: interleave recommended new songs & favorites (2:1) when both exist,
 *      then spread consecutive artists.
 *    - Within cooled: sort least-recently-played first (higher index in recentTrackIds = older),
 *      then spread consecutive artists.
 */
internal fun rankHeartBatch(
    candidates: List<HeartCandidate>,
    seenIds: Set<Long>,
    recentTrackIds: List<Long>,
    anchorSeedId: Long? = null,
    limit: Int = 300,
): List<Track> {
    if (candidates.isEmpty() || limit <= 0) return emptyList()
    val deduped = LinkedHashMap<Long, HeartCandidate>()
    for (c in candidates) {
        val id = c.track.id
        if (id > 0L && id !in seenIds && id !in deduped) {
            deduped[id] = c
        }
    }
    if (deduped.isEmpty()) return emptyList()

    val result = ArrayList<Track>(minOf(deduped.size, limit))
    val anchor = anchorSeedId?.let { deduped.remove(it) }
    if (anchor != null) result.add(anchor.track)

    val cooldownRank = recentTrackIds.withIndex().associate { (i, id) -> id to i }
    val fresh = ArrayList<HeartCandidate>()
    val cooled = ArrayList<HeartCandidate>()
    for (c in deduped.values) {
        if (c.track.id in cooldownRank) cooled.add(c) else fresh.add(c)
    }

    val orderedFresh = interleaveRecommended(fresh)
    val orderedCooled = cooled.sortedByDescending { cooldownRank[it.track.id] ?: Int.MAX_VALUE }
        .map { it.track }

    val spreadFresh = spreadByArtist(orderedFresh, lastArtistKey = result.lastOrNull()?.primaryArtistKey())
    result.addAll(spreadFresh)
    val spreadCooled = spreadByArtist(orderedCooled, lastArtistKey = result.lastOrNull()?.primaryArtistKey())
    result.addAll(spreadCooled)

    return result.take(limit)
}

private fun interleaveRecommended(fresh: List<HeartCandidate>): List<Track> {
    val rec = fresh.filter { it.recommended }.map { it.track }
    val fav = fresh.filterNot { it.recommended }.map { it.track }
    if (rec.isEmpty() || fav.isEmpty()) return fresh.map { it.track }
    val merged = ArrayList<Track>(fresh.size)
    var r = 0
    var f = 0
    while (r < rec.size || f < fav.size) {
        repeat(2) {
            if (r < rec.size) merged.add(rec[r++])
        }
        if (f < fav.size) merged.add(fav[f++])
    }
    return merged
}

internal fun spreadByArtist(tracks: List<Track>, lastArtistKey: String? = null): List<Track> {
    if (tracks.size <= 1) return tracks
    val remaining = tracks.toMutableList()
    val out = ArrayList<Track>(tracks.size)
    var prevKey = lastArtistKey
    while (remaining.isNotEmpty()) {
        val pickIdx = if (prevKey.isNullOrBlank()) {
            0
        } else {
            val found = remaining.indexOfFirst { it.primaryArtistKey() != prevKey }
            if (found >= 0) found else 0
        }
        val chosen = remaining.removeAt(pickIdx)
        out.add(chosen)
        prevKey = chosen.primaryArtistKey()
    }
    return out
}

private fun Track.primaryArtistKey(): String {
    val firstRef = artistRefs.firstOrNull()?.id
    if (firstRef != null && firstRef > 0L) return "id:$firstRef"
    return artists.substringBefore('/').trim().lowercase()
}

/** Keep the ranked order. Limit both retained history and total queue size while respecting session seen IDs. */
internal fun extendHeartQueue(
    old: List<Track>,
    index: Int,
    batch: List<Track>,
    seenIds: Set<Long> = emptySet(),
): List<Track> {
    if (index !in old.indices) return old
    val ids = old.mapTo(hashSetOf()) { it.id }
    ids.addAll(seenIds)
    val added = batch.filter { it.id > 0 && ids.add(it.id) }
    if (added.isEmpty()) return old
    return (old.drop((index - 32).coerceAtLeast(0)) + added).take(300)
}
