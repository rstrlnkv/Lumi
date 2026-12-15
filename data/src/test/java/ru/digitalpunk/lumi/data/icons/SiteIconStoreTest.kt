package ru.digitalpunk.lumi.data.icons

import java.io.File
import java.io.IOException
import kotlin.test.assertFailsWith
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SiteIconStoreTest {
    @Test fun partialSweepReportsFailureButStillRemovesOtherOrphans() {
        val store = SiteIconStore(dir)
        val blocked = File(dir, "blocked.png").apply { mkdirs() }
        File(blocked, "fixture").writeText("blocked")
        assertTrue(store.write("keep.example", byteArrayOf(1)))
        assertTrue(store.write("gone.example", byteArrayOf(2)))
        assertFailsWith<IOException> { store.retainOnly(setOf("keep.example")) }
        assertNull(store.read("gone.example"))
        assertContentEquals(byteArrayOf(1), store.read("keep.example"))
    }

    @Test fun anExistingUnlistableStoreIsNotAnEmptyStore() {
        dir.writeText("not a directory")
        assertFailsWith<IOException> { SiteIconStore(dir).retainOnly(emptySet()) }
    }

    private val dir = File(createTempDirectory("icons").toFile(), "icons")

    @Test fun theFileNameIs40HexCharactersAndPng() {
        val store = SiteIconStore(dir)
        assertTrue(store.write("example.com", byteArrayOf(1, 2, 3)))
        val names = dir.list()!!.toList()
        assertEquals(1, names.size)
        assertTrue(Regex("[0-9a-f]{40}\\.png").matches(names.single()), names.single())
        assertContentEquals(byteArrayOf(1, 2, 3), store.read("example.com"))
    }

    @Test fun aHostileHostCannotEscapeTheFolder() {
        val store = SiteIconStore(dir)
        assertTrue(store.write("../../x", byteArrayOf(9)))
        assertEquals(1, dir.list()!!.size)
        assertFalse(File(dir.parentFile, "x.png").exists())
    }

    @Test fun aMissingIconHasNoModificationTime() = assertNull(SiteIconStore(dir).lastModified("none.com"))

    @Test fun aFailedWriteLeavesNoPng() {
        val store = SiteIconStore(dir)
        val name = store.write("a.com", byteArrayOf(1)).let { dir.list()!!.single().removeSuffix(".png") }
        File(dir, "$name.png").delete()
        File(dir, "$name.tmp").apply { mkdirs(); File(this, "block").writeText("x") }
        assertFalse(store.write("a.com", byteArrayOf(2)))
        assertFalse(File(dir, "$name.png").exists())
    }

    @Test fun aStaleTempFileIsRemovedWhenTheStoreOpens() {
        dir.mkdirs()
        val tmp = File(dir, "0123.tmp").apply { writeText("half") }
        SiteIconStore(dir)
        assertFalse(tmp.exists())
    }

    @Test fun deleteRemovesTheIconAndALeftoverTempFileAndIsFalseWhenNothingIsStored() {
        val store = SiteIconStore(dir)
        store.write("a.com", byteArrayOf(1))
        val name = dir.list()!!.single().removeSuffix(".png")
        File(dir, "$name.tmp").writeText("half")
        assertTrue(store.delete("a.com"))
        assertEquals(emptyList(), dir.list()!!.toList())
        assertFalse(store.delete("a.com"))
    }

    @Test fun retainOnlyKeepsListedHostsAndDeletesOtherIconsButNoOtherFiles() {
        val store = SiteIconStore(dir)
        listOf("a.com", "b.com", "c.com").forEach { store.write(it, byteArrayOf(1)) }
        File(dir, "notes.txt").writeText("x")
        assertEquals(2, store.retainOnly(setOf("b.com", "z.com")))
        assertNull(store.read("a.com"))
        assertNull(store.read("c.com"))
        assertContentEquals(byteArrayOf(1), store.read("b.com"))
        assertTrue(File(dir, "notes.txt").exists())
    }

    @Test fun retainOnlyOnAMissingFolderDeletesNothing() {
        val store = SiteIconStore(dir)
        dir.deleteRecursively()
        assertEquals(0, store.retainOnly(emptySet()))
    }

    @Test fun onlyAPngWithIcons3MetaHasMeta() {
        val store = SiteIconStore(dir)
        assertNull(store.meta("a.com"))
        val meta = IconMeta(57, false, null)
        store.write("a.com", IconMeta.insert(fakePng(), meta)!!); assertEquals(meta, store.meta("a.com"))
        store.write("a.com", pngHeader(192)); assertNull(store.meta("a.com"))
        store.write("a.com", IconMeta.insert(fakePng(), meta)!!.copyOf(40)); assertNull(store.meta("a.com"))
        store.write("a.com", IconMeta.insert(fakePng(), meta)!!.also { it[1] = 'X'.code.toByte() }); assertNull(store.meta("a.com"))
    }
}
