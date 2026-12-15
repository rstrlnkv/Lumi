package ru.digitalpunk.lumi.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiveSessionsTest {
    @Test fun trimDuringPrivateLockAndExternalNavigationKeepsTheVisibleSession() {
        val tabs = TabsStore()
        tabs.add(a)
        tabs.add(b, private = true)
        live.touch(a)
        live.touch(b)
        tabs.lock()
        val normal = requireNotNull(tabs.tabs.value.selectedId)
        assertEquals(a, normal)
        val cap = liveSessionCap(8192, 256, false)
        val evicted = live.evictions(capForTrim(cap, 60), normal)
        assertEquals(listOf(b), evicted)
        evicted.forEach(live::remove)
        tabs.add(c, url = "https://external.example", fromApp = true)
        live.touch(c)
        assertTrue(tabs.tabs.value.privateLocked)
        assertTrue(!tabs.tabs.value.privateResume)
        assertEquals(listOf(a), live.evictions(1, c))
        tabs.close(c)
        live.remove(c)
        assertEquals(a, tabs.tabs.value.selectedId)
        tabs.unlock()
        assertEquals(a, tabs.tabs.value.selectedId)
        assertEquals(listOf(b), tabs.privateIds())
    }

    @Test fun crashThenLateNavigationCallbacksDoNotReviveBackHistory() {
        val store = TabsStore()
        store.add(a)
        val page = PageStateStore()
        val history = listOf(HistoryEntry("First", "https://first.example"), HistoryEntry("Last", "https://last.example"))
        page.pageStarted(history.last().url)
        page.historyChanged(history, 1)
        page.canGoBackChanged(true)
        assertTrue(page.state.value.history.canGoTo(0))
        page.crashed()
        page.historyChanged(history, 1)
        page.canGoBackChanged(true)
        page.progressChanged(100)
        store.pageChanged(a, page.state.value)
        assertTrue(store.tabs.value.tabs.single().isCrashed)
        assertTrue(page.state.value.history.rows.isEmpty())
        assertTrue(!page.state.value.canGoBack)
        page.recovering()
        page.pageStarted(history.first().url)
        store.pageChanged(a, page.state.value)
        assertEquals(history.first().url, store.tabs.value.tabs.single().url)
    }

    private val a = TabId("a")
    private val b = TabId("b")
    private val c = TabId("c")
    private val live = LiveSessions()

    @Test fun evictsLeastRecentlyTouchedOverCap() {
        listOf(a, b, c).forEach(live::touch)
        assertEquals(listOf(a), live.evictions(cap = 2, keep = c))
    }

    @Test fun neverEvictsTheKeptTab() {
        listOf(a, b, c).forEach(live::touch)
        assertEquals(listOf(b), live.evictions(cap = 2, keep = a))
    }

    @Test fun touchMovesTabToMostRecent() {
        listOf(a, b, c).forEach(live::touch)
        live.touch(a)
        assertEquals(listOf(b), live.evictions(cap = 2, keep = a))
    }

    @Test fun nothingIsEvictedUnderCap() {
        listOf(a, b).forEach(live::touch)
        assertTrue(live.evictions(cap = 2, keep = b).isEmpty())
    }

    @Test fun removedTabIsNotCounted() {
        listOf(a, b, c).forEach(live::touch)
        live.remove(a)
        assertTrue(live.evictions(cap = 2, keep = c).isEmpty())
    }

    @Test fun capOfOneEvictsAllButKept() {
        listOf(a, b, c).forEach(live::touch)
        assertEquals(listOf(a, b), live.evictions(cap = 1, keep = c))
    }
}
