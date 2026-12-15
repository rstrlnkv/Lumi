package ru.digitalpunk.lumi.data.tabs

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabRepositorySaveTest {
    @Test fun failedSamePageWriteKeepsTheLastReadableState() = runBlocking {
        assertTrue(save(StoredTab("a", "https://page.example", "", "old")))
        File(dir, "a.json.tmp").mkdirs()
        assertFalse(save(StoredTab("a", "https://page.example", "", "new")))
        assertEquals("old", repo.load()!!.tabs.single().sessionState)
    }

    @Test fun reversedIoDispatchCannotReplaceTheLatestSelectionWithAnEarlierFlush() = runBlocking {
        val waiting = ArrayDeque<Runnable>()
        val reverse = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) { waiting.addFirst(block) }
        }
        val ordered = TabRepository(dao, BlobFiles(dir, "json", 32), reverse)
        val writes = listOf("old", "new").map { id ->
            async(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                ordered.save(listOf(StoredTab(id, "https://$id.example", "", id)), id)
            }
        }
        while (waiting.isNotEmpty()) waiting.removeFirst().run()
        writes.forEach { assertTrue(it.await()) }
        assertEquals("new", dao.selected)
        assertEquals(listOf("new.json"), dir.list()!!.toList())
    }

    @Test fun interruptedStateReplacementDoesNotAttachOldStateToTheNewUrl() = runBlocking {
        assertTrue(save(StoredTab("a", "https://old.example", "", "old")))
        val blocked = File(dir, "a.json.tmp").apply { mkdirs() }
        assertFalse(save(StoredTab("a", "https://new.example", "", "new")))
        val restored = repo.load()!!.tabs.single()
        assertEquals("https://new.example", restored.url)
        assertEquals(null, restored.sessionState)
        blocked.delete()
        assertTrue(save(StoredTab("a", "https://new.example", "", "new")))
        assertEquals("new", repo.load()!!.tabs.single().sessionState)
    }

    private val dir = File(createTempDirectory("repo").toFile(), "state")
    private val dao = FakeTabDao()
    private val repo = TabRepository(dao, BlobFiles(dir, "json", maxBytes = 8), Dispatchers.Unconfined, now = { 5L })

    private fun save(vararg tabs: StoredTab) = runBlocking { repo.save(tabs.toList(), tabs.firstOrNull()?.id) }

    @Test fun savingAStateThatFitsWritesItAndReturnsTrue() {
        assertTrue(save(StoredTab("a", "https://x", "t", "123")))
        assertContentEquals("123".encodeToByteArray(), File(dir, "a.json").readBytes())
        assertEquals(listOf("a"), dao.rows.map { it.id })
    }

    @Test fun stateFileThatCannotBeWrittenMakesSaveReturnFalse() {
        File(dir, "a.json").mkdirs() // a folder where the file must go: the rename fails
        assertFalse(save(StoredTab("a", "https://x", "t", "123")))
    }

    @Test fun stateOverTheLimitIsDroppedOnPurposeAndSaveStillReturnsTrue() {
        assertTrue(save(StoredTab("a", "https://x", "t", "123456789")))
        assertFalse(File(dir, "a.json").exists())
    }

    @Test fun tabIdThatIsNotASafeKeyMakesSaveReturnFalse() {
        assertFalse(save(StoredTab("../a", "https://x", "t", "1")))
    }
}
