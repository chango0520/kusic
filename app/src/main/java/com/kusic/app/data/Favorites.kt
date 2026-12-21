package com.kusic.app.data

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Main-thread state. A worker drains the latest desired value for each track. */
class Favorites(private val auth: AuthRepository, private val music: MusicRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow(emptySet<Long>())
    val ids = mutable.asStateFlow()
    // Only explicit removals hide playlist rows. A failed or partial sync never empties a list.
    private val removals = MutableStateFlow(emptySet<Long>())
    val hidden = removals.asStateFlow()
    private val count = MutableStateFlow<Int?>(null)
    val total = count.asStateFlow()
    private val saving = Mutex()
    private var owner: Long? = null
    private var revision = 0L
    private var confirmed = emptySet<Long>()
    private val pending = mutableMapOf<Long, Job>()

    fun bind(uid: Long?, initial: Set<Long>) {
        if (owner == uid) return
        removals.value = emptySet()
        count.value = null
        pending.values.toList().forEach { it.cancel() }
        pending.clear()
        owner = uid
        revision++
        confirmed = if (uid == null) emptySet() else initial
        mutable.value = confirmed
    }

    suspend fun refresh(uid: Long) {
        val version = revision
        val fresh = music.getLikedSongIds(uid)
        if (owner == uid && revision == version && pending.isEmpty() && fresh.isNotEmpty()) {
            removals.value = removals.value - fresh
            count.value = fresh.size
            confirmed = fresh
            mutable.value = fresh
        }
    }

    fun snapshot() = confirmed

    fun toggle(id: Long, error: (String) -> Unit) {
        val uid = auth.user.value?.userId ?: return error("登录后才能收藏歌曲")
        bind(uid, emptySet())
        revision++
        mutable.value = if (id in mutable.value) mutable.value - id else mutable.value + id
        count.value = mutable.value.size
        if (id in mutable.value) removals.value = removals.value - id
        else scope.launch {
            delay(180)
            if (owner == uid && id !in mutable.value) removals.value = removals.value + id
        }
        if (id in pending) return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                while ((id in confirmed) != (id in mutable.value)) {
                    val desired = id in mutable.value
                    val ok = try { music.toggleLikeSong(id, desired) } catch (e: Exception) { false }
                    ensureActive()
                    if (uid != auth.user.value?.userId) return@launch
                    if (!ok) {
                        mutable.value = if (id in confirmed) mutable.value + id else mutable.value - id
                        count.value = mutable.value.size
                        removals.value = if (id in confirmed) removals.value - id else removals.value + id
                        error("操作失败，已恢复")
                        break
                    }
                    confirmed = if (desired) confirmed + id else confirmed - id
                    saving.withLock {
                        val cache = music.loadStartupCache()
                        if (cache.user?.userId == uid) music.saveStartupCache(cache.copy(likedSongIds = confirmed))
                    }
                }
            } finally {
                if (pending[id] === coroutineContext[Job]) pending.remove(id)
            }
        }
        pending[id] = job
        job.start()
    }
}
