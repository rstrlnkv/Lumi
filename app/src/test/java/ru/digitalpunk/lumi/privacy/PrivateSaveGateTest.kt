package ru.digitalpunk.lumi.privacy

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import ru.digitalpunk.lumi.data.privatetabs.PrivateStoredTab
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrivateSaveGateTest {
    private val tabs = listOf(PrivateStoredTab("p", "https://p", "P", null))

    @Test fun closingTheLastTabDuringTheFirstWriteStillClearsStorage() = runBlocking {
        val writes = PrivateWrites(emptyList())
        val release = CompletableDeferred<Unit>()
        val saved = mutableListOf<List<PrivateStoredTab>>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            writes.save(true, LockAvailability.Available, tabs) { release.await(); saved.add(it) }
        }
        val close = launch(start = CoroutineStart.UNDISPATCHED) {
            writes.save(true, LockAvailability.Available, emptyList()) { saved.add(it) }
        }
        release.complete(Unit)
        first.join()
        close.join()
        assertEquals(listOf(tabs, emptyList()), saved)
    }

    @Test fun wipeAndFailedWritesDoNotSuppressTheNextSave() = runBlocking {
        val writes = PrivateWrites(tabs)
        assertTrue(writes.wipe { true })
        var attempts = 0
        repeat(3) {
            writes.save(true, LockAvailability.Available, tabs) { ++attempts == 2 }
        }
        assertEquals(2, attempts)
    }

    @Test fun destructiveFailuresInvalidateTheCachedSnapshot() = runBlocking {
        val writes = PrivateWrites(tabs)
        var disk = tabs
        repeat(2) { attempt ->
            writes.save(true, LockAvailability.Available, tabs + tabs.single().copy(id = "new$attempt")) {
                disk = emptyList()
                false
            }
        }
        writes.save(true, LockAvailability.Available, tabs) { disk = it; true }
        assertEquals(tabs, disk)
    }

    @Test fun unconfirmedWipeDoesNotSuppressAnEmptySave() = runBlocking {
        val writes = PrivateWrites(tabs)
        var disk = tabs
        assertFalse(writes.wipe { false })
        writes.save(true, LockAvailability.Available, emptyList()) { disk = it; true }
        assertTrue(disk.isEmpty())
    }

    @Test fun nothingIsWrittenBeforeTheStoredTabsAreRestored() {
        assertFalse(shouldWritePrivate(restored = false, LockAvailability.Available, tabs, lastSaved = null))
        assertTrue(shouldWritePrivate(restored = true, LockAvailability.Available, tabs, lastSaved = null))
    }

    @Test fun nothingIsWrittenWhenNoScreenLock() {
        assertFalse(shouldWritePrivate(restored = true, LockAvailability.NoScreenLock, tabs, lastSaved = null))
        assertFalse(shouldWritePrivate(restored = true, LockAvailability.Unavailable, tabs, lastSaved = null))
    }

    @Test fun identicalSnapshotIsNotWrittenTwice() {
        assertFalse(shouldWritePrivate(restored = true, LockAvailability.Available, tabs, lastSaved = tabs.toList()))
        assertTrue(shouldWritePrivate(restored = true, LockAvailability.Available, emptyList(), lastSaved = tabs))
    }
}
