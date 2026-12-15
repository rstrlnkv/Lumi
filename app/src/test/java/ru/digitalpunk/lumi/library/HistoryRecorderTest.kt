package ru.digitalpunk.lumi.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ru.digitalpunk.lumi.data.library.BookmarkNodeEntity
import ru.digitalpunk.lumi.data.library.ClearRange
import ru.digitalpunk.lumi.data.library.HistoryEntity
import ru.digitalpunk.lumi.data.library.HistoryHit
import ru.digitalpunk.lumi.data.library.LibraryDao
import ru.digitalpunk.lumi.data.library.LibraryRepository
import ru.digitalpunk.lumi.ui.settings.confirmedDeletion
import java.time.Instant
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Just enough of the DAO for the recorder: visits and the seeded Favorites. */
private class VisitsDao : LibraryDao {
    val nodes = ArrayList<BookmarkNodeEntity>()
    var visits = emptyList<HistoryEntity>()
    var prunes = 0
    private var next = 1L
    override fun observeNodes(): Flow<List<BookmarkNodeEntity>> = MutableStateFlow(nodes.toList())
    override suspend fun nodes() = nodes.toList()
    override suspend fun insertIfAbsent(node: BookmarkNodeEntity): Long { if (nodes.any { it.id == node.id }) return -1; nodes += node; return 1 }
    override suspend fun insertAll(nodes: List<BookmarkNodeEntity>) = error("unused")
    override suspend fun update(node: BookmarkNodeEntity) = error("unused")
    override suspend fun deleteNodes(ids: List<String>) = error("unused")
    override suspend fun childCount(parent: String) = nodes.count { it.parentId == parent }
    override suspend fun nextPosition(parent: String) = 0
    var insertGate: CompletableDeferred<Unit>? = null
    override suspend fun insertVisit(entry: HistoryEntity): Long {
        insertGate?.await()
        visits = visits + entry.copy(id = next++)
        return next - 1
    }
    override suspend fun titleLatest(url: String, title: String) {
        val latest = visits.filter { it.url == url }.maxWithOrNull(compareBy({ it.visitedAt }, { it.id })) ?: return
        visits = visits.map { if (it.id == latest.id) it.copy(title = title) else it }
    }
    override fun observeHistory(limit: Int): Flow<List<HistoryEntity>> = MutableStateFlow(visits)
    override suspend fun historyPages(limit: Int) = emptyList<HistoryHit>()
    override suspend fun insertVisits(entries: List<HistoryEntity>) { visits = visits + entries }
    override suspend fun visitsById(ids: List<Long>) = visits.filter { it.id in ids }
    override suspend fun deleteVisits(ids: List<Long>) { visits = visits.filterNot { it.id in ids } }
    override suspend fun deleteVisitsSince(from: Long) { visits = visits.filter { it.visitedAt < from } }
    override suspend fun deleteAllVisits() { visits = emptyList() }
    override suspend fun pruneVisits(cutoff: Long) { prunes++; visits = visits.filterNot { it.visitedAt < cutoff } }
}

class HistoryRecorderTest {
    private val dao = VisitsDao()
    private var clock = 1_000_000_000_000L
    private val job = Job()
    private val failures = mutableListOf<Throwable>()
    private val onFailure = CoroutineExceptionHandler { _, failure -> failures += failure }
    private val library = LibraryRepository(dao, Dispatchers.Unconfined, now = { clock })
    private val recorder = HistoryRecorder(
        library,
        CoroutineScope(Dispatchers.Unconfined + job + onFailure),
        clock = { clock },
    )

    @Test fun consecutiveClearsSeparateVisitsEvenWithAnIdenticalTimestamp() = runBlocking {
        withTimeout(3_000) {
            val zone = ZoneId.of("UTC")
            val gate = CompletableDeferred<Unit>()
            recorder.start()
            dao.insertGate = gate
            recorder.visited("https://first.example/")
            val first = async(start = CoroutineStart.UNDISPATCHED) { recorder.clearHistory(ClearRange.Today, zone) }
            recorder.visited("https://between.example/")
            val second = async(start = CoroutineStart.UNDISPATCHED) {
                confirmedDeletion({}) { recorder.clearHistory(ClearRange.AllTime, zone) }
            }
            recorder.visited("https://after.example/")
            assertFalse(first.isCompleted)
            assertFalse(second.isCompleted)
            gate.complete(Unit)
            assertTrue(first.await())
            assertTrue(second.await())
            assertEquals(listOf("https://after.example/"), dao.visits.map { it.url })
        }
    }

    @Test fun libraryAndSettingsClearsRejectQueuedUndoButAllowANewRemoval() = runBlocking {
        val zone = ZoneId.of("UTC")
        recorder.start()
        for (settings in listOf(false, true)) {
            recorder.visited("https://early.example/")
            recorder.visited("https://late.example/")
            val early = requireNotNull(library.deleteVisits(listOf(dao.visits.first().id)))
            val late = requireNotNull(library.deleteVisits(listOf(dao.visits.single().id)))
            library.restoreVisits(early)
            if (settings) {
                assertTrue(confirmedDeletion({}) { recorder.clearHistory(ClearRange.AllTime, zone) })
            } else {
                assertTrue(recorder.clearHistory(ClearRange.LastHour, zone))
            }
            library.restoreVisits(late)
            assertTrue(dao.visits.isEmpty())
        }
        recorder.visited("https://fresh.example/")
        val fresh = requireNotNull(library.deleteVisits(listOf(dao.visits.single().id)))
        library.restoreVisits(fresh)
        library.restoreVisits(fresh)
        assertEquals(listOf("https://fresh.example/"), dao.visits.map { it.url })
    }

    @AfterTest fun noUnhandledRecorderFailures() {
        job.cancel()
        assertEquals(emptyList(), failures)
    }

    @Test fun clearAllOrdersPendingAndNewVisitsEvenAtTheSameMillisecond() = checkClear(ClearRange.AllTime)

    @Test fun clearLastHourKeepsOlderVisitsButNotQueuedRecentOnes() = checkClear(ClearRange.LastHour)

    private fun checkClear(range: ClearRange) = runBlocking {
        withTimeout(3_000) {
            recorder.start()
            recorder.visited("https://old.example/")
            clock += 3_600_001
            val gate = CompletableDeferred<Unit>()
            dao.insertGate = gate
            recorder.visited("https://writing.example/")
            recorder.visited("https://queued.example/")
            recorder.titled("https://queued.example/", "Queued")
            val cleared = async(start = CoroutineStart.UNDISPATCHED) {
                recorder.clearHistory(range, ZoneId.of("UTC"))
            }
            recorder.visited("https://new.example/")
            recorder.titled("https://new.example/", "New")
            gate.complete(Unit)
            assertTrue(cleared.await())
            val old = if (range == ClearRange.AllTime) emptyList() else listOf("https://old.example/" to "")
            assertEquals(old + ("https://new.example/" to "New"), dao.visits.map { it.url to it.title })
        }
    }

    @Test fun clearingTodayKeepsTheDayChosenEvenIfTheQueueDrainsAfterMidnight() = runBlocking {
        withTimeout(3_000) {
            recorder.start()
            clock = Instant.parse("2026-01-30T23:59:59Z").toEpochMilli()
            val gate = CompletableDeferred<Unit>()
            dao.insertGate = gate
            recorder.visited("https://today.example/")
            val cleared = async(start = CoroutineStart.UNDISPATCHED) {
                recorder.clearHistory(ClearRange.Today, ZoneId.of("UTC"))
            }
            clock += 2_000
            gate.complete(Unit)
            assertTrue(cleared.await())
            assertEquals(emptyList(), dao.visits)
        }
    }

    @Test fun cancellingTheConsumerReleasesPendingClearsAndRejectsNewOnes() = runBlocking {
        withTimeout(3_000) {
            recorder.start()
            dao.insertGate = CompletableDeferred()
            recorder.visited("https://waiting.example/")
            val zone = ZoneId.of("UTC")
            val cleared = async(start = CoroutineStart.UNDISPATCHED) { recorder.clearHistory(ClearRange.AllTime, zone) }
            assertFalse(cleared.isCompleted)
            job.cancel()
            assertFailsWith<CancellationException> { cleared.await() }
            assertFalse(recorder.clearHistory(ClearRange.AllTime, zone))
        }
    }

    @Test fun visitsReportedBeforeStartAreKeptAndWrittenInOrderAfterIt() {
        recorder.visited("https://a.com/")
        clock += 1
        recorder.titled("https://a.com/", "A")
        clock += 1
        recorder.visited("https://b.com/")
        assertEquals(0, dao.visits.size)
        recorder.start()
        assertEquals(listOf("https://a.com/" to "A", "https://b.com/" to ""), dao.visits.map { it.url to it.title })
        assertEquals(listOf(1_000_000_000_000L, 1_000_000_000_002L), dao.visits.map { it.visitedAt })
    }

    @Test fun startingTwiceSeedsOnceAndWritesEachVisitOnce() {
        recorder.start()
        recorder.start()
        recorder.visited("https://a.com/")
        assertEquals(1, dao.visits.size)
        assertEquals(1, dao.nodes.size)
        assertEquals(1, dao.prunes)
    }

    @Test fun addressesThatAreNotWebPagesAreDropped() {
        recorder.start()
        listOf("about:blank", "javascript:alert(1)", "data:text/html,x", "file:///sdcard/a.html", "", "https://" + "a".repeat(2050)).forEach {
            recorder.visited(it)
            recorder.titled(it, "T")
        }
        assertEquals(0, dao.visits.size)
    }

    @Test fun aTitleForAPageNeverVisitedChangesNothing() {
        recorder.start()
        recorder.titled("https://nowhere.com/", "T")
        assertEquals(0, dao.visits.size)
    }

    @Test fun aBurstOfThousandsOfVisitsIsAllWritten() {
        recorder.start()
        repeat(3000) { recorder.visited("https://a.com/$it") }
        assertEquals(3000, dao.visits.size)
    }

    @Test fun eventsAfterTheScopeIsCancelledDoNotThrow() {
        recorder.start()
        job.cancel()
        recorder.visited("https://a.com/")
        recorder.titled("https://a.com/", "A")
        assertEquals(0, dao.visits.size)
    }
}
