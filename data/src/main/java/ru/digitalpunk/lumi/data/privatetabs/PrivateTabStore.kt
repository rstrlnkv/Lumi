package ru.digitalpunk.lumi.data.privatetabs

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.digitalpunk.lumi.data.tabs.BlobFiles

/** A stored session state over this size is dropped and the tab keeps its URL, as for normal tabs. */
internal const val MAX_PRIVATE_STATE_BYTES = 1024 * 1024

sealed interface PrivateLoad {
    data object Empty : PrivateLoad

    data class Loaded(val tabs: List<PrivateStoredTab>) : PrivateLoad

    /** The file could not be opened (wrong or lost key, damage); it and the key are gone. */
    data object Dropped : PrivateLoad

    /** The key could not be used this time; the file and the key stay for the next start. */
    data object Retry : PrivateLoad
}

/**
 * The private tabs, encrypted ([PrivateEnvelope]) in one file `tabs.bin` whose name carries no tab id. Any failure
 * to open the file drops it and the key, unless the key only failed for now ([PrivateLoad.Retry]); a failed save
 * returns false. Nothing throws. Every read and write runs one at a time on [io].
 */
class PrivateTabStore(
    dir: File,
    private val aead: Aead,
    private val io: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
    private val maxFileBytes: Int = MAX_FILE_BYTES,
) {
    private val files = BlobFiles(dir, "bin", maxFileBytes)
    private val mutex = Mutex()

    private suspend fun <T> serial(block: () -> T): T = mutex.withLock { withContext(io) { block() } }

    suspend fun load(): PrivateLoad = serial {
        files.sweep(setOf(KEY))
        val bytes = files.read(KEY)
        if (bytes == null) {
            files.delete(KEY)
            PrivateLoad.Empty
        } else {
            val load = try {
                PrivateEnvelope.open(aead, bytes)?.let(PrivateTabsCodec::decode)?.let(PrivateLoad::Loaded)
            } catch (_: Exception) {
                PrivateLoad.Retry
            }
            load ?: drop()
        }
    }

    /**
     * Saving no tabs deletes the file. A tab whose URL or title the file cannot hold is left out; over the file size,
     * the largest session states go first. False when nothing could be written.
     */
    suspend fun save(tabs: List<PrivateStoredTab>): Boolean = serial {
        if (tabs.isEmpty()) {
            clearSnapshot()
        } else {
            try {
                val plain = encodeWithinLimit(tabs)
                if (plain == null) {
                    // Neither an unreadable replacement nor a snapshot of closed tabs may survive.
                    clearSnapshot()
                    return@serial false
                }
                files.write(KEY, PrivateEnvelope.seal(aead, plain))
            } catch (_: Exception) {
                false
            }
        }
    }

    /** Budget UTF-8 bytes before allocating the payload. Ties keep the original eviction order. */
    private fun encodeWithinLimit(tabs: List<PrivateStoredTab>): ByteArray? {
        val kept = mutableListOf<PrivateStoredTab>()
        val states = mutableListOf<Pair<Int, Int>>()
        var bytes = PrivateTabsCodec.HEADER_BYTES.toLong() + PrivateEnvelope.OVERHEAD
        for (tab in tabs) {
            bytes += PrivateTabsCodec.metadataBytes(tab) ?: continue
            if (kept.size == PrivateTabsCodec.MAX_TABS) return null
            val size = tab.sessionState?.toByteArray()?.size
            if (size != null && size <= MAX_PRIVATE_STATE_BYTES) {
                val cost = Int.SIZE_BYTES + size
                states.add(kept.size to cost)
                bytes += cost
                kept.add(tab)
            } else {
                kept.add(if (size == null) tab else tab.copy(sessionState = null))
            }
        }
        if (bytes > maxFileBytes) {
            for ((index, cost) in states.sortedByDescending { it.second }) {
                kept[index] = kept[index].copy(sessionState = null)
                bytes -= cost
                if (bytes <= maxFileBytes) break
            }
        }
        return if (bytes > maxFileBytes) null else PrivateTabsCodec.encode(kept)
    }

    private fun clearSnapshot(): Boolean {
        val cleared = files.ensureAbsent(KEY)
        // If the filesystem refuses removal, invalidate the old ciphertext and allow another attempt.
        if (!cleared) aead.deleteKey()
        return cleared
    }

    /** Deletes the file and the key; true when a stored file was there. */
    suspend fun wipe(): Boolean = serial {
        val had = files.delete(KEY)
        files.sweep(emptySet())
        aead.deleteKey()
        had
    }

    private fun drop(): PrivateLoad {
        files.delete(KEY)
        aead.deleteKey()
        return PrivateLoad.Dropped
    }

    companion object {
        private const val KEY = "tabs"
        private const val MAX_FILE_BYTES = 8 * 1024 * 1024

        fun create(context: Context) = PrivateTabStore(File(context.filesDir, "private-tabs"), KeystoreAead())
    }
}
