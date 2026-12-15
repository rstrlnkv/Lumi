package ru.digitalpunk.lumi.data.downloads

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.digitalpunk.lumi.data.tabs.TabDatabase

/** Normal downloads in `tabs.db`. Private entries are refused: they live in [PrivateDownloads]. */
class DownloadRepository(private val dao: DownloadDao) {
    // Acquire before dispatching to IO so a new transfer cannot enter the startup snapshot.
    private val recovery = Mutex()

    /** Newest first. A broken read ends the flow instead of crashing the observer. */
    fun observe(): Flow<List<DownloadItem>> =
        dao.observe().map { rows -> rows.map { it.toItem() } }.catch { Log.w(TAG, "Reading downloads failed", it) }

    /** Inserts [item] (keeping its id when it has one, for Undo) and returns the id. */
    suspend fun insert(item: DownloadItem): Long {
        val entity = item.toEntity()
        return recovery.withLock { withContext(Dispatchers.IO) { dao.insert(entity) } }
    }

    suspend fun update(item: DownloadItem) {
        val entity = item.toEntity()
        recovery.withLock { withContext(Dispatchers.IO) { dao.update(entity) } }
    }

    suspend fun delete(id: Long) = withContext(Dispatchers.IO) { dao.delete(id) }

    /** Removes every entry that is not in progress; files stay. */
    suspend fun clearFinished(): Int = withContext(Dispatchers.IO) { dao.deleteFinished() }

    /** After a process death nothing can resume: active rows become Failed. Returns them, so their partial files can be deleted. */
    suspend fun recoverInterrupted(): List<DownloadItem> = recovery.withLock {
        withContext(Dispatchers.IO) {
            val stale = dao.active().map { it.toItem() }
            // Limit updates to the cleanup set and stay below SQLite's legacy bind limit.
            stale.chunked(900).forEach { batch -> dao.failInterrupted(batch.map { it.id }) }
            stale
        }
    }

    companion object {
        private const val TAG = "DownloadRepository"

        fun create(context: Context) = DownloadRepository(TabDatabase.get(context).downloadDao())
    }
}
