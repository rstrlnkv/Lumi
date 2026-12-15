package ru.digitalpunk.lumi.downloads

import ru.digitalpunk.lumi.engine.DownloadOffer
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class Closing : ByteArrayInputStream(ByteArray(1)) {
    var closed = false
    override fun close() { closed = true }
}

class AskQueueTest {
    @Test fun overlappingStorageRequestCannotConsumeTheFirstGrantsCallback() {
        val pending = StorageAnswer()
        val events = mutableListOf<String>()
        assertTrue(pending.hold({ events.add("first started") }, { events.add("first refused") }))
        assertFalse(pending.hold({ events.add("second started") }, { events.add("second refused") }))
        assertTrue(pending.resolve(true))
        assertFalse(pending.resolve(true))
        assertEquals(listOf("second refused", "first started"), events)
    }

    @Test fun publicOffersRemainFifoBehindHiddenPrivateOffersAtCapacity() {
        val queue = AskQueue()
        val hidden = List(MAX_ASKS - 2) { offer(true) }
        val visible = List(2) { offer() }
        (hidden + visible).forEach { queue.add(it) }
        for (next in visible) {
            assertEquals(next, visibleOffer(queue.offers.value, false, privateLocked = true, selectedPrivate = false))
            queue.cancel(next)
        }
        assertEquals(hidden, queue.offers.value)
        queue.dropPrivate()
    }

    @Test fun allFiveSlotsOccupiedStillEnforceTheExistingStreamLimit() {
        val queue = AskQueue()
        repeat(MAX_ASKS) { queue.add(offer(true)) }
        val overflow = Closing()
        queue.add(offer(false, overflow))
        assertTrue(overflow.closed)
        queue.dropPrivate()
        val normal = offer()
        queue.add(normal, privateCount = 0)
        assertEquals(normal, visibleOffer(queue.offers.value, false, false, false))
        queue.cancel(normal)
    }

    @Test fun delayedPrivateOfferAfterTheZeroCountEmissionClosesImmediately() {
        val queue = AskQueue()
        queue.dropPrivate()
        val stream = Closing()
        queue.add(offer(true, stream), privateCount = 0)
        assertTrue(stream.closed)
        assertTrue(queue.offers.value.isEmpty())
    }

    @Test fun publicSelectionSkipsPrivateOffersEvenBeforeTheLockFlagChanges() {
        val queue = AskQueue()
        val privateOffer = offer(true)
        val publicOffer = offer()
        queue.add(privateOffer)
        queue.add(publicOffer)
        assertEquals(publicOffer, visibleOffer(queue.offers.value, false, privateLocked = false, selectedPrivate = false))
        queue.cancel(publicOffer)
        assertNull(visibleOffer(queue.offers.value, false, privateLocked = false, selectedPrivate = false))
        queue.cancel(privateOffer)
    }

    @Test fun confirmedPrivateTransferStillStartsOnceAfterLastTabClosesDuringStoragePrompt() {
        for (api in 26..28) {
            assertTrue(permissionPlan(api, false, false, false).askStorage)
            val queue = AskQueue()
            val stream = Closing()
            val confirmed = offer(true, stream)
            queue.add(confirmed)
            queue.remove(confirmed)
            val pending = StorageAnswer()
            var starts = 0
            pending.hold({ starts++; confirmed.take()!!.close() }, confirmed::discard)
            queue.dropPrivate()
            assertTrue(pending.resolve(true))
            assertFalse(pending.resolve(true))
            assertEquals(1, starts)
            assertTrue(stream.closed)
            assertTrue(queue.offers.value.isEmpty())
        }
    }

    @Test fun denialAndOverlapReleaseBothHeldStreams() {
        val pending = StorageAnswer()
        val first = Closing()
        val second = Closing()
        pending.hold({ error("unexpected transfer") }, offer(true, first)::discard)
        pending.hold({ error("unexpected transfer") }, offer(false, second)::discard)
        assertTrue(second.closed)
        assertFalse(first.closed)
        assertFalse(pending.resolve(false))
        assertTrue(first.closed)
        assertFalse(pending.resolve(true))
    }

    @Test fun privateOfferStaysHiddenAfterLeavingPrivateModeWithoutTheLockOverlay() {
        val queue = AskQueue()
        val stream = Closing()
        val hidden = offer(true, stream)
        val normal = offer()
        queue.add(hidden)
        assertNull(visibleOffer(queue.offers.value, lockShown = false, privateLocked = true, selectedPrivate = false))
        queue.add(normal)
        assertEquals(normal, visibleOffer(queue.offers.value, lockShown = false, privateLocked = true, selectedPrivate = false))
        assertNull(visibleOffer(queue.offers.value, lockShown = true, privateLocked = true, selectedPrivate = false))
        assertEquals(hidden, visibleOffer(queue.offers.value, lockShown = false, privateLocked = false, selectedPrivate = true))
        assertFalse(stream.closed)
        queue.dropPrivate()
        assertTrue(stream.closed)
        assertEquals(listOf(normal), queue.offers.value)
    }

    private fun offer(private: Boolean = false, s: Closing = Closing()) = DownloadOffer("https://x.org/a", null, null, -1, "x.org", private, s)

    @Test fun offersQueueInArrivalOrderAndTheHeadIsShown() {
        val q = AskQueue()
        val a = offer(); val b = offer()
        q.add(a); q.add(b)
        assertEquals(a, q.offers.value.first())
        q.remove(a)
        assertEquals(listOf(b), q.offers.value)
    }

    @Test fun aFullQueueDiscardsTheNewOfferSoAPageCannotPileUpStreams() {
        val q = AskQueue()
        repeat(MAX_ASKS) { q.add(offer()) }
        val s = Closing()
        q.add(offer(s = s))
        assertTrue(s.closed)
        assertEquals(MAX_ASKS, q.offers.value.size)
    }

    @Test fun droppingPrivateOffersDiscardsTheirStreamsAndKeepsNormalOnes() {
        val q = AskQueue()
        val s = Closing()
        val normal = offer()
        q.add(offer(private = true, s = s)); q.add(normal)
        q.dropPrivate()
        assertTrue(s.closed)
        assertEquals(listOf(normal), q.offers.value)
    }

    @Test fun cancelDiscardsTheStream() {
        val q = AskQueue()
        val s = Closing()
        val o = offer(s = s)
        q.add(o)
        q.cancel(o)
        assertTrue(s.closed)
        assertNull(q.offers.value.firstOrNull())
    }
}

class PermissionPlanTest {
    @Test fun storageIsAskedOnlyOnApi26To28() {
        assertTrue(permissionPlan(26, storageGranted = false, notificationsGranted = false, notificationsAsked = false).askStorage)
        assertTrue(permissionPlan(28, false, false, false).askStorage)
        assertFalse(permissionPlan(28, true, false, false).askStorage)
        assertFalse(permissionPlan(29, false, false, false).askStorage)
    }

    @Test fun notificationsAreAskedOnceFromApi33() {
        assertFalse(permissionPlan(32, true, false, false).askNotifications)
        assertTrue(permissionPlan(33, true, false, false).askNotifications)
        assertTrue(permissionPlan(37, true, false, false).askNotifications)
        assertFalse(permissionPlan(33, true, false, true).askNotifications)
        assertFalse(permissionPlan(33, true, true, false).askNotifications)
    }

    @Test fun neverBothOnOneDevice() {
        for (sdk in listOf(26, 28, 29, 32, 33, 37)) {
            val plan = permissionPlan(sdk, false, false, false)
            assertFalse(plan.askStorage && plan.askNotifications, "$sdk")
        }
    }

    @Test fun theHintShowsOncePerProcessWhileNotificationsAreOff() {
        assertTrue(showNoNotificationHint(enabled = false, shownThisProcess = false))
        assertFalse(showNoNotificationHint(enabled = false, shownThisProcess = true))
        assertFalse(showNoNotificationHint(enabled = true, shownThisProcess = false))
    }
}
