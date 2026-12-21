package com.kusic.app.data

import com.kusic.app.core.storage.LocalStorage
import com.kusic.app.model.Track
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun recentFirst(old: List<Track>, song: Track): List<Track> =
    (listOf(song) + old.filterNot { it.id == song.id }).take(30)

/** Local only: never populate history from an unplayed queue. */
class RecentPlays(private val storage: LocalStorage, private val auth: AuthRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()
    private val rows = MutableStateFlow(emptyList<Track>())
    val songs = rows.asStateFlow()
    private fun owner() = auth.user.value?.userId ?: 0L

    init {
        scope.launch {
            auth.user.map { it?.userId ?: 0L }.distinctUntilChanged().collect { uid ->
                rows.value = emptyList()
                mutex.withLock {
                    val saved = storage.loadRecent(uid)
                    if (uid == owner()) rows.value = saved
                }
            }
        }
    }

    fun record(song: Track) = change { recentFirst(it, song) }
    fun clear() = change { emptyList() }
    private fun change(transform: (List<Track>) -> List<Track>) {
        val uid = owner()
        scope.launch {
            mutex.withLock {
                if (owner() != uid) return@withLock
                val updated = transform(rows.value)
                if (updated != rows.value) {
                    rows.value = updated
                    storage.saveRecent(uid,updated)
                }
            }
        }
    }
}
