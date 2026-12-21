package com.kusic.app.data

import com.kusic.app.core.storage.LocalStorage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun recordQuery(old: List<String>, raw: String): List<String> {
    val word = raw.trim()
    if (word.isEmpty()) return old
    return (listOf(word) + old.filterNot { it.equals(word, ignoreCase = true) }).take(20)
}

// Created lazily on the first search screen. Writes survive navigation.
class SearchHistory(private val storage: LocalStorage) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    private val entries = MutableStateFlow(emptyList<String>())
    val words = entries.asStateFlow()
    init { scope.launch { lock.withLock { entries.value = storage.loadHistory() } } }

    private fun change(transform: (List<String>) -> List<String>) {
        scope.launch {
            lock.withLock {
                entries.value = transform(entries.value)
                storage.saveHistory(entries.value)
            }
        }
    }
    fun submit(word: String) = change { recordQuery(it, word) }
    fun remove(word: String) = change { it - word }
    fun clear() = change { emptyList() }
}
