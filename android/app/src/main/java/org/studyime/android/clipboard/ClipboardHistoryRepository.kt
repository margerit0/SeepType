// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.clipboard

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class ClipboardHistoryState(
    val history: ClipboardHistory = ClipboardHistory(),
    val loaded: Boolean = false,
    val storageError: Boolean = false,
)

/** One app-wide queue orders loading, recording, deletion and settings changes. No disk I/O on keys. */
class ClipboardHistoryRepository internal constructor(file: File) {
    private class Change(
        val apply: (ClipboardHistory) -> ClipboardHistory,
        val afterCommit: (() -> Unit)?,
    )

    private val changes = Channel<Change>(Channel.UNLIMITED)
    private val mutable = MutableStateFlow(ClipboardHistoryState())
    val state: StateFlow<ClipboardHistoryState> = mutable

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val storage = ClipboardHistoryFile(file)
            var history = try { storage.read() } catch (_: Exception) {
                // Never log clipboard data. Corrupt/unsupported data fails closed.
                mutable.value = ClipboardHistoryState(storageError = true)
                ClipboardHistory()
            }
            mutable.value = mutable.value.copy(history = history, loaded = true)
            for (change in changes) {
                val next = change.apply(history)
                val changed = next != history
                if (!changed && !mutable.value.storageError) continue
                try {
                    storage.write(next)
                    history = next
                    mutable.value = ClipboardHistoryState(history, loaded = true)
                } catch (_: Exception) {
                    // Do not claim that deletion/disable succeeded when it was not persisted.
                    mutable.value = mutable.value.copy(storageError = true)
                    continue
                }
                if (changed) change.afterCommit?.invoke()
            }
        }
    }

    fun setEnabled(enabled: Boolean) = enqueue { it.setEnabled(enabled) }
    fun record(text: String, timestamp: Long, afterCommit: (() -> Unit)? = null) =
        enqueue(afterCommit) { it.record(text, timestamp) }
    fun receive(text: String) = enqueue { it.receive(text) }
    fun ignore(timestamp: Long) = enqueue { it.ignore(timestamp) }
    fun remove(id: String) = enqueue { it.remove(id) }
    fun togglePin(id: String) = enqueue { it.togglePin(id) }
    fun clear() = enqueue { it.clear() }

    private fun enqueue(afterCommit: (() -> Unit)? = null, apply: (ClipboardHistory) -> ClipboardHistory) {
        changes.trySend(Change(apply, afterCommit))
    }

    companion object {
        @Volatile private var instance: ClipboardHistoryRepository? = null
        fun get(context: Context): ClipboardHistoryRepository = instance ?: synchronized(this) {
            instance ?: ClipboardHistoryRepository(File(context.noBackupFilesDir, "clipboard/history-v1.json")).also { instance = it }
        }
    }
}
