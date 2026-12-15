package ru.digitalpunk.lumi.data.library

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.digitalpunk.lumi.data.SettingsStore
import ru.digitalpunk.lumi.data.icons.IconRetention
import ru.digitalpunk.lumi.data.icons.bookmarkIconHosts
import ru.digitalpunk.lumi.data.icons.orphanedIconHosts
import ru.digitalpunk.lumi.data.library.LibraryIds.FAVORITES
import ru.digitalpunk.lumi.data.library.LibraryIds.ROOT
import ru.digitalpunk.lumi.data.tabs.TabDatabase
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.WeakHashMap

/**
 * Bookmarks and history in `tabs.db`. Writes are serialised; a failure is logged, and a call that returns a value
 * reports it as false or null. Titles are cut to [MAX_TITLE_LENGTH]; a bookmark URL over [MAX_URL_LENGTH] is refused.
 * A host's site icon goes with its last bookmark (delete or URL edit), and "All time" clears the icons of hosts with none.
 * With a [seedMarker], the first [open] fills an empty Favorites with [FAVORITES_SEED] once (see [seedAction]).
 */
class LibraryRepository(
    private val dao: LibraryDao,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val icons: IconRetention? = null,
    private val seedMarker: SeedMarker? = null,
) {
    private val mutex = Mutex()
    private val ready = CompletableDeferred<Unit>()

    /** Waits for [open], so the start page never reads Favorites before the seed. */
    val nodes: Flow<List<BookmarkNodeEntity>> = flow { ready.await(); emitAll(dao.observeNodes()) }
        .catch { Log.e(TAG, "Reading bookmarks failed", it) }
    val history: Flow<List<HistoryEntity>> = dao.observeHistory(HISTORY_LIMIT).catch { Log.e(TAG, "Reading history failed", it) }

    /** Creates Favorites if it is missing, seeds it once, and prunes visits older than [HISTORY_KEEP_DAYS]. */
    suspend fun open() {
        try {
            write("Opening the library", Unit) {
                dao.insertIfAbsent(BookmarkNodeEntity(FAVORITES, ROOT, BookmarkNodeEntity.FOLDER, "", null, 0, 0))
            }
            write("Seeding Favorites", Unit) {
                val marker = seedMarker ?: return@write
                if (dao.seedFavorites(marker.isSet(), seedNodes(now())) != SeedAction.Nothing) marker.set()
            }
        } finally {
            ready.complete(Unit)
        }
        write("Pruning history", Unit) { dao.pruneVisits(now() - HISTORY_KEEP_DAYS * DAY_MILLIS) }
    }

    /** The new bookmark's id, at the end of [parent]; null for an empty URL. A blank title becomes the host. */
    suspend fun addBookmark(parent: String, title: String, url: String): String? {
        if (url.isBlank() || url.length > MAX_URL_LENGTH) return null
        return write("Adding a bookmark", null) {
            val id = newId()
            dao.append(BookmarkNodeEntity(id, parent, BookmarkNodeEntity.BOOKMARK, titleOrHost(title, url), url, 0, now()))
            id
        }
    }

    /** A new folder in [parent], or null when [name] is empty (the caller cleans it). */
    suspend fun createFolder(parent: String, name: String): String? {
        if (name.isBlank()) return null
        return write("Creating a folder", null) {
            val id = newId()
            dao.append(BookmarkNodeEntity(id, parent, BookmarkNodeEntity.FOLDER, name.take(MAX_TITLE_LENGTH), null, 0, now()))
            id
        }
    }

    suspend fun renameFolder(id: String, name: String): Boolean {
        if (name.isBlank()) return false
        return write("Renaming a folder", false) {
            val node = dao.nodes().firstOrNull { it.id == id && it.isFolder } ?: return@write false
            dao.update(node.copy(title = name.take(MAX_TITLE_LENGTH)))
            true
        }
    }

    /** Changes title and URL, and moves the bookmark to the end of [parent] when that changed. */
    suspend fun updateBookmark(id: String, title: String, url: String, parent: String): Boolean {
        if (url.isBlank() || url.length > MAX_URL_LENGTH) return false
        return write("Updating a bookmark", false) {
            val all = dao.nodes()
            val node = all.firstOrNull { it.id == id && !it.isFolder } ?: return@write false
            val edited = node.copy(title = titleOrHost(title, url), url = url)
            when {
                parent == node.parentId -> dao.update(edited)
                canMoveNode(all, id, parent) -> dao.append(edited.copy(parentId = parent))
                else -> return@write false
            }
            forgetIcons(all.map { it.url }, all.map { if (it.id == id) url else it.url })
            true
        }
    }

    /** Moves [id] to the end of [newParent]; false for Favorites or a folder into its own subtree. */
    suspend fun moveNode(id: String, newParent: String): Boolean = write("Moving a bookmark", false) {
        val all = dao.nodes()
        if (!canMoveNode(all, id, newParent)) return@write false
        val node = all.first { it.id == id }
        if (node.parentId != newParent) dao.append(node.copy(parentId = newParent))
        true
    }

    /** Moves [id] to [toIndex] among its siblings, rewriting the positions that change in one write; false when nothing was written (unknown id, orphan, no change, failure). */
    suspend fun reorder(id: String, toIndex: Int): Boolean = write("Reordering bookmarks", false) {
        val changed = reordered(dao.nodes(), id, toIndex)
        if (changed.isEmpty()) return@write false
        dao.insertAll(changed)
        true
    }

    /** The removed subtree, for Undo; null for Favorites, an unknown id or a failure. */
    suspend fun delete(id: String): List<BookmarkNodeEntity>? {
        if (!canDelete(id)) return null
        return write("Deleting a bookmark", null) {
            val all = dao.nodes()
            val removed = subtree(all, id).ifEmpty { return@write null }
            removed.map { it.id }.chunked(CHUNK).forEach { dao.deleteNodes(it) }
            val gone = removed.mapTo(HashSet()) { it.id }
            forgetIcons(all.map { it.url }, all.filterNot { it.id in gone }.map { it.url })
            removed
        }
    }

    /** Puts [removed] back with the same ids and positions; a node whose parent is gone goes to the root. */
    suspend fun restore(removed: List<BookmarkNodeEntity>) {
        write("Restoring bookmarks", Unit) {
            val folders = (dao.nodes() + removed).filter { it.isFolder }.mapTo(HashSet()) { it.id }
            dao.insertAll(removed.map { if (it.parentId == ROOT || it.parentId in folders) it else it.copy(parentId = ROOT) })
        }
    }

    suspend fun recordVisit(url: String, atMillis: Long) {
        write("Recording a visit", Unit) { dao.insertVisit(HistoryEntity(url = url, title = "", visitedAt = atMillis)) }
    }

    /** Names the newest visit of [url]. */
    suspend fun titleVisit(url: String, title: String) {
        write("Naming a visit", Unit) { dao.titleLatest(url, title.take(MAX_TITLE_LENGTH)) }
    }

    /**
     * Bookmarks and history for the address bar's suggestions, one entry per URL (a bookmark takes its history counts).
     * A read, so no write lock; empty on failure.
     */
    suspend fun suggestionPages(): List<SuggestPage> = withContext(io) {
        try {
            val visits = dao.historyPages(HISTORY_LIMIT).associateBy { it.url }
            val bookmarks = dao.nodes().mapNotNull { node ->
                val url = node.url?.takeIf { !node.isFolder } ?: return@mapNotNull null
                val hit = visits[url]
                SuggestPage(url, node.title, hit?.visits ?: 0, hit?.lastVisit ?: 0, bookmark = true)
            }.distinctBy { it.url }
            val marked = bookmarks.mapTo(HashSet()) { it.url }
            bookmarks + visits.values.filter { it.url !in marked }.map { SuggestPage(it.url, it.title, it.visits, it.lastVisit, bookmark = false) }
        } catch (e: Exception) {
            Log.e(TAG, "Reading suggestion pages failed", e)
            emptyList()
        }
    }

    /** The snackbar owns this token. Dismissed actions must not keep deleted visits alive. */
    class VisitUndo internal constructor(internal var rows: List<HistoryEntity>)

    private val pending = WeakHashMap<VisitUndo, Unit>()

    suspend fun deleteVisits(ids: List<Long>): VisitUndo? = write("Deleting visits", null) {
        // A stale swipe may arrive after a clear. Only restore rows that still existed at removal.
        val batches = ids.chunked(CHUNK)
        val rows = batches.flatMap { dao.visitsById(it) }
        if (rows.isEmpty()) return@write null
        batches.forEach { dao.deleteVisits(it) }
        VisitUndo(rows).also { pending[it] = Unit }
    }

    suspend fun restoreVisits(undo: VisitUndo) {
        write("Restoring visits", Unit) {
            if (pending.remove(undo) != null && undo.rows.isNotEmpty()) dao.insertVisits(undo.rows)
        }
    }

    /** Use the request time, not the time the pending writes finally release the database. */
    suspend fun clearHistory(range: ClearRange, zone: ZoneId, atMillis: Long = now()): Boolean =
        write("Clearing history", false) {
            val from = clearFrom(range, Instant.ofEpochMilli(atMillis), zone)
            if (from == null) dao.deleteAllVisits() else dao.deleteVisitsSince(from)
            // Share the write lock with Undo. A later icon failure cannot undo the database clear.
            for (undo in pending.keys) {
                undo.rows = if (from == null) emptyList() else undo.rows.filter { it.visitedAt < from }
            }
            if (from == null) icons?.retainOnly(bookmarkIconHosts(dao.nodes().map { it.url }))
            true
        }

    /** After the rows are written: a failure here is logged and never turns a saved change into a failed one. */
    private fun forgetIcons(before: List<String?>, after: List<String?>) {
        val hosts = orphanedIconHosts(before, after)
        if (hosts.isEmpty()) return
        try {
            icons?.forget(hosts)
        } catch (e: Exception) {
            Log.e(TAG, "Deleting site icons failed", e)
        }
    }

    private suspend fun <T> write(what: String, onFailure: T, block: suspend () -> T): T = withContext(io) {
        mutex.withLock {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$what failed", e)
                onFailure
            }
        }
    }

    private fun titleOrHost(title: String, url: String): String =
        title.trim().ifEmpty { runCatching { URI(url).host }.getOrNull() ?: url }.take(MAX_TITLE_LENGTH)

    companion object {
        private const val TAG = "LibraryRepository"
        private const val HISTORY_LIMIT = 5000
        private const val CHUNK = 500
        private const val DAY_MILLIS = 24L * 3_600_000

        fun create(context: Context, icons: IconRetention? = null, settings: SettingsStore? = null) = LibraryRepository(
            TabDatabase.get(context).libraryDao(),
            icons = icons,
            seedMarker = settings?.let {
                object : SeedMarker {
                    override suspend fun isSet() = it.favoritesSeeded.first()
                    override suspend fun set() = it.setFavoritesSeeded()
                }
            },
        )
    }
}
