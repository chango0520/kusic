package com.kusic.app.data

import com.kusic.app.core.storage.LocalStorage
import com.kusic.app.model.HeartMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun recordRecentId(old: List<Long>, id: Long, limit: Int): List<Long> {
    if (id <= 0L) return old
    return (listOf(id) + old.filterNot { it == id }).take(limit)
}

/** Local per-account cooldown memory for Heart Mode tracks and seeds. */
class HeartHistory(private val storage: LocalStorage, private val auth: AuthRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()

    @Volatile
    private var memory = HeartMemory()

    private fun owner() = auth.user.value?.userId ?: 0L

    init {
        scope.launch {
            auth.user.map { it?.userId ?: 0L }.distinctUntilChanged().collect { uid ->
                memory = HeartMemory()
                mutex.withLock {
                    val saved = storage.loadHeartMemory(uid)
                    if (uid == owner()) memory = saved
                }
            }
        }
    }

    fun snapshot(): HeartMemory = memory

    fun recordTrack(trackId: Long) = update {
        it.copy(recentTrackIds = recordRecentId(it.recentTrackIds, trackId, MAX_RECENT_TRACKS))
    }

    fun recordSeed(seedId: Long) = update {
        it.copy(recentSeedIds = recordRecentId(it.recentSeedIds, seedId, MAX_RECENT_SEEDS))
    }

    private fun update(transform: (HeartMemory) -> HeartMemory) {
        val uid = owner()
        scope.launch {
            mutex.withLock {
                if (owner() != uid) return@withLock
                val updated = transform(memory)
                if (updated != memory) {
                    memory = updated
                    storage.saveHeartMemory(uid, updated)
                }
            }
        }
    }

    companion object {
        const val MAX_RECENT_TRACKS = 200
        const val MAX_RECENT_SEEDS = 30
    }
}
