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
    private val saving = Mutex()
    private var owner: Long? = null
    private var revision = 0L
    private var confirmed = emptySet<Long>()
    private val pending = mutableMapOf<Long, Job>()

    fun bind(uid: Long?, initial: Set<Long>) {
        if (owner == uid) return
        pending.values.forEach { it.cancel() }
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
