package ru.digitalpunk.lumi.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LnaQueueTest {
    @Test fun delayedAnswerCannotApplyToAReofferedIdenticalOrigin() {
        val q = LnaQueue<String>()
        val same = prompt("https://a.example")
        q.offer(a, same, "first")
        val previous = requireNotNull(q.current)
        assertEquals(listOf("first"), q.cancelTab(a))
        q.offer(b, same, "replacement")
        val replacement = requireNotNull(q.current)
        assertTrue(previous !== replacement)
        assertTrue(q.answerCurrent(previous).isEmpty())
        assertEquals(listOf("replacement"), q.answerCurrent(replacement))
    }

    @Test fun privateRequestNeedsAnUnlockedPrivateSelectionEvenWithoutAnOverlay() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://p.example", private = true), "p")
        val request = requireNotNull(q.current)
        assertTrue(!request.visible(selectedPrivate = false, privateLocked = false))
        assertTrue(!request.visible(selectedPrivate = true, privateLocked = true))
        assertTrue(request.visible(selectedPrivate = true, privateLocked = false))
    }

    @Test fun mixedPromptsCompleteExactlyOnceAcrossCancellationAndRepeatedAnswers() {
        val q = LnaQueue<Int>()
        val handles = (0 until 2048).toList()
        val keys = handles.map { n ->
            val p = lnaPrompt("https://site.example", "https://frame.example:${8000 + n % 17}", LnaKind.entries[n % 2], n % 3 == 0)
            q.offer(TabId("t${n % 23}"), p, n)
            p.key
        }
        val cancelled = (0 until 23 step 2).flatMap { q.cancelTab(TabId("t$it")) }
        assertEquals(handles.filter { it % 23 % 2 == 0 }, cancelled.sorted())
        val answered = keys.reversed().flatMap { q.answer(it) }
        assertEquals(handles, (cancelled + answered).sorted())
        assertNull(q.head)
    }

    @Test fun groupClosureCancelsPendingPermissionsBeforeClosingEachGeckoSession() {
        val engine = java.io.File("src/main/java/ru/digitalpunk/lumi/engine/BrowserEngine.kt").readText()
        val close = engine.substringAfter("fun deleteGroup(").substringBefore("val wasLast")
        val loop = close.substringAfter("tabsStore.idsIn(id).forEach")
        assertTrue(loop.indexOf("cancelLna(tabId)") in 0 until loop.indexOf("session?.close()"))
    }

    @Test fun differentFrameOriginsCannotShareAnAnswerEvenWhenTheirLabelsMatch() {
        val q = LnaQueue<String>()
        val frames = listOf("https://frame.example", "https://frame.example:8443", "http://frame.example")
        val prompts = frames.map { lnaPrompt("https://page.example", it, LnaKind.Network, false) }
        prompts.forEachIndexed { index, p -> q.offer(a, p, frames[index]) }
        q.offer(b, prompts.first(), "peer")
        assertEquals(listOf(frames.first(), "peer"), q.answer(prompts.first().key))
        assertEquals(prompts[1], q.head)
        assertEquals(frames.drop(1), q.cancelTab(a))
        assertNull(q.head)
    }

    @Test fun sameHostFrameWithDifferentPortIsSeparateFromTopLevel() {
        val page = "https://page.example"
        val q = LnaQueue<String>()
        q.offer(a, prompt(page), "top")
        q.offer(b, lnaPrompt(page, "$page:9443", LnaKind.Network, false), "frame")
        assertEquals(listOf("top"), q.answer(prompt(page).key))
        assertEquals(listOf("frame"), q.cancelTab(b))
    }

    private val a = TabId("a")
    private val b = TabId("b")
    private fun prompt(uri: String, kind: LnaKind = LnaKind.Network, private: Boolean = false) = lnaPrompt(uri, null, kind, private)

    @Test fun requestsForTheSameSiteKindAndModeShareOneSheet() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "1")
        q.offer(b, prompt("https://x.com/"), "2")
        assertEquals(prompt("https://x.com/"), q.head)
        assertEquals(listOf("1", "2"), q.answer(prompt("https://x.com/").key))
        assertNull(q.head)
    }

    @Test fun aPrivateRequestNeverMergesWithANormalOne() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "normal")
        q.offer(b, prompt("https://x.com/", private = true), "private")
        assertEquals(listOf("normal"), q.answer(prompt("https://x.com/").key))
        assertEquals(prompt("https://x.com/", private = true), q.head)
    }

    @Test fun differentRequestsWaitInArrivalOrderOneAtATime() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "x")
        q.offer(a, prompt("https://y.com/"), "y")
        q.offer(a, prompt("https://x.com/", LnaKind.Device), "xd")
        assertEquals(prompt("https://x.com/"), q.head)
        q.answer(prompt("https://x.com/").key)
        assertEquals(prompt("https://y.com/"), q.head)
        q.answer(prompt("https://y.com/").key)
        assertEquals(prompt("https://x.com/", LnaKind.Device), q.head)
    }

    @Test fun closingOrNavigatingATabCancelsOnlyThatTabsRequests() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "a1")
        q.offer(b, prompt("https://x.com/"), "b1")
        q.offer(a, prompt("https://y.com/"), "a2")
        assertEquals(listOf("a1", "a2"), q.cancelTab(a))
        assertEquals(prompt("https://x.com/"), q.head)
        assertEquals(listOf("b1"), q.cancelTab(b))
        assertNull(q.head)
        assertTrue(q.cancelTab(b).isEmpty())
    }

    @Test fun anAnswerCompletesEachRequestOnce() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "1")
        assertEquals(listOf("1"), q.answer(prompt("https://x.com/").key))
        assertTrue(q.answer(prompt("https://x.com/").key).isEmpty())
        assertTrue(q.cancelTab(a).isEmpty())
    }
}

class LnaQueueEdgeTest {
    private val a = TabId("a")
    private fun prompt(uri: String, kind: LnaKind = LnaKind.Network) = lnaPrompt(uri, null, kind, false)

    @Test fun otherPortsAndSchemesOfTheSameHostAreOtherSites() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "443")
        q.offer(a, prompt("https://x.com:8443/"), "8443")
        q.offer(a, prompt("http://x.com/"), "http")
        assertEquals(listOf("443"), q.answer(prompt("https://x.com/").key))
        assertEquals(listOf("8443"), q.answer(prompt("https://x.com:8443/").key))
        assertEquals(listOf("http"), q.answer(prompt("http://x.com/").key))
    }

    @Test fun answeringAKeyBehindTheHeadLeavesTheHeadOnScreen() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "x")
        q.offer(a, prompt("https://y.com/"), "y")
        assertEquals(listOf("y"), q.answer(prompt("https://y.com/").key))
        assertEquals(prompt("https://x.com/"), q.head)
    }

    @Test fun oneTabAskingTwiceUnderTheSameKeyGetsBothAnswersAndBothCancel() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "1")
        q.offer(a, prompt("https://x.com/"), "2")
        assertEquals(listOf("1", "2"), q.cancelTab(a))
        assertNull(q.head)
    }

    @Test fun aRequestOfferedAfterItsKeyWasAnsweredStartsAFreshSheetAtTheBack() {
        val q = LnaQueue<String>()
        q.offer(a, prompt("https://x.com/"), "1")
        q.offer(a, prompt("https://y.com/"), "y")
        q.answer(prompt("https://x.com/").key)
        q.offer(a, prompt("https://x.com/"), "again")
        assertEquals(prompt("https://y.com/"), q.head)
        q.answer(prompt("https://y.com/").key)
        assertEquals(listOf("again"), q.answer(prompt("https://x.com/").key))
    }
}
