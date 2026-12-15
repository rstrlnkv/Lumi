package ru.digitalpunk.lumi.downloads

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import ru.digitalpunk.lumi.engine.DownloadOffer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DownloadCancellationTest {
    @Test fun overlappingRetriesHaveOneOwnerDuringRegistrationTransferAndFinalization() = runBlocking {
        val owners = mutableMapOf<Long, Job>()
        val registration = CompletableDeferred<Unit>()
        val transfer = CompletableDeferred<Unit>()
        val finishing = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val finalizing = CompletableDeferred<Unit>()
        var registrations = 0
        var fetches = 0
        fun retry() = launch(start = CoroutineStart.UNDISPATCHED) {
            owners.runDownload(7, { registrations++; registration.await() }) {
                fetches++
                started.complete(Unit)
                transfer.await()
                withContext(NonCancellable) {
                    finalizing.complete(Unit)
                    finishing.await()
                }
            }
        }
        val first = retry()
        retry()
        retry()
        assertEquals(1, registrations)
        assertEquals(first, owners[7])
        registration.complete(Unit)
        started.await()
        retry()
        owners.runDownload(8, {}, { assertEquals(2, owners.size) })
        transfer.complete(Unit)
        finalizing.await()
        retry()
        finishing.complete(Unit)
        first.join()
        assertEquals(1, fetches)
        assertEquals(0, owners.size)
        retry().join()
        assertEquals(2, fetches)
    }

    @Test fun interruptedRegistrationAndFailedTransferReleaseRetryOwnership() = runBlocking {
        val owners = mutableMapOf<Long, Job>()
        val owner = launch(start = CoroutineStart.UNDISPATCHED) {
            owners.runDownload(9, { awaitCancellation() }) { error("must not fetch") }
        }
        assertEquals(owner, owners[9])
        owners.getValue(9).cancelAndJoin()
        assertEquals(0, owners.size)
        assertFailsWith<IOException> { owners.runDownload(9, { throw IOException() }) {} }
        assertFailsWith<IOException> { owners.runDownload(9, {}) { throw IOException() } }
        var restarts = 0
        owners.runDownload(9, {}) { restarts++ }
        assertEquals(1, restarts)
        assertEquals(0, owners.size)
    }

    @Test fun cancellationReturnsFromFileCleanupToPersistTheTerminalState() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val transfer = launch {
            try {
                started.complete(Unit)
                awaitCancellation()
            } finally {
                cleanupPartialDownload { events.add("partial deleted") }
                withContext(NonCancellable) { events.add("terminal state written") }
            }
        }
        started.await()
        transfer.cancelAndJoin()
        assertEquals(listOf("partial deleted", "terminal state written"), events)
    }

    private class Output : ByteArrayOutputStream() {
        var closes = 0
        override fun close() { closes++ }
    }

    @Test fun databaseFailureClosesTheTargetBeforeTheFirstWrite() = runBlocking {
        val out = Output()
        assertFailsWith<IOException> {
            withDownloadOutput(out, record = { throw IOException("synthetic write failure") }) { it.write(1) }
        }
        assertEquals(0, out.size())
        assertEquals(1, out.closes)
    }

    @Test fun cancellationDuringRegistrationClosesTheTarget() = runBlocking {
        val out = Output()
        val entered = CompletableDeferred<Unit>()
        val task = launch {
            withDownloadOutput(out, record = { entered.complete(Unit); awaitCancellation() }) { it.write(1) }
        }
        entered.await()
        task.cancelAndJoin()
        assertEquals(0, out.size())
        assertEquals(1, out.closes)
    }

    @Test fun cancellationBeforeIoDispatchReleasesTheOfferedBody() = runBlocking {
        var closes = 0
        val body = object : ByteArrayInputStream(byteArrayOf(1)) {
            override fun close() { closes++ }
        }
        val offer = DownloadOffer("https://fixture.example", null, null, 1, null, false, body)
        launch {
            cancel()
            withDownloadBody(offer) { error("cancelled before reading") }
        }.join()
        assertEquals(1, closes)
        assertEquals(null, offer.take())
    }

    @Test fun successfulCopyRegistersFirstAndClosesBothStreams() = runBlocking {
        val out = Output()
        var registered = false
        var closes = 0
        val body = object : ByteArrayInputStream(byteArrayOf(1, 2)) {
            override fun close() { closes++ }
        }
        val offer = DownloadOffer("https://fixture.example", null, null, 2, null, true, body)
        withDownloadBody(offer) { input ->
            withDownloadOutput(out, record = { registered = true }) {
                check(registered)
                input.copyTo(it)
            }
        }
        assertEquals(2, out.size())
        assertEquals(1, out.closes)
        assertEquals(1, closes)
    }
}
