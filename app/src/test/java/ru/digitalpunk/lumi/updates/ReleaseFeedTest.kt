package ru.digitalpunk.lumi.updates

import ru.digitalpunk.lumi.about.Channel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseFeedTest {
    // These fixtures exercise tag and page syntax only. Signed offers are
    // tested separately with their APK, revision and certificate evidence.
    private fun parseReleases(json: String) = releaseRows(json) { release, _ -> release }

    private fun newestUpdate(rows: List<Release>, installed: ReleaseTag, channel: Channel) =
        rankedUpdates(rows, installed, channel).firstOrNull()

    private val base = "https://github.com/rstrlnkv/lumi/releases/tag/"

    private fun release(tag: String, draft: Boolean = false, url: String = base + tag, prerelease: Boolean? = null): String {
        val flag = prerelease?.let { """, "prerelease":$it""" }.orEmpty()
        return """{"tag_name":"$tag","html_url":"$url","draft":$draft$flag}"""
    }

    private fun feed(vararg items: String) = items.joinToString(",", "[", "]")

    private fun parsed(json: String) = parseReleases(json)!!

    private val installed = installedTag("0.1.0", Channel.DEV, 3613543)!!

    @Test fun `release tags are read with their page`() {
        val list = parsed(feed(release("v0.1.0.DEV.3613600"), release("v0.1.0")))
        assertEquals(listOf("v0.1.0.DEV.3613600", "v0.1.0"), list.map { it.name })
        assertEquals(base + "v0.1.0", list[1].url)
    }

    @Test fun `explicit prerelease flags must agree with the tag`() {
        val list = parsed(feed(
            release("v0.1.0.DEV.51", prerelease = true),
            release("v0.1.2.DEV.78", prerelease = true),
            release("v0.1.2.DEV.79", prerelease = true),
            release("v0.1.2-alpha.90", prerelease = false),
            release("v0.1.2-beta.91", prerelease = true),
            release("v0.1.3", prerelease = true),
            release("v0.1.4", prerelease = false),
            release("v0.1.5"),
        ))
        assertEquals(listOf("v0.1.0.DEV.51", "v0.1.2.DEV.78", "v0.1.2.DEV.79", "v0.1.2-beta.91", "v0.1.4", "v0.1.5"), list.map { it.name })
    }

    @Test fun `the release URL must spell the tag exactly`() =
        assertEquals(emptyList(), parsed(feed(release("v0.1.2.DEV.79", url = base + "v0.1.2.dev.79"))))

    @Test fun `GitHub's own spelling of the repository name is accepted`() {
        val page = "https://github.com/rstrlnkv/Lumi/releases/tag/v0.1.0.DEV.3613543"
        assertEquals(listOf(page), parseReleases(feed(release("v0.1.0.DEV.3613543", url = page)))!!.map { it.url })
    }

    @Test fun `drafts and unknown tags are skipped`() =
        assertEquals(emptyList(), parseReleases(feed(release("v0.2.0.DEV.1", draft = true), release("v0.1.0-dev.1"), release("nightly"))))

    @Test fun `a page outside the project's releases is never kept`() {
        listOf(
            "https://evil.example/rstrlnkv/lumi/releases/tag/v0.2.0",
            "http://github.com/rstrlnkv/lumi/releases/tag/v0.2.0",
            "https://github.com/rstrlnkv/lumi.evil/releases/tag/v0.2.0",
            "https://github.com/other/lumi/releases/tag/v0.2.0",
            "https://github.com/rstrlnkv/lumi/releases/tag/v0.2.0\nX",
            "https://github.com/rstrlnkv/lumi/releases/../../../other/x",
            "https://github.com/rstrlnkv/lumi/releases/tag/v0.2.0/../../../../other",
            "https://github.com/rstrlnkv/lumi/releases/tag/v0.1.0",
        ).forEach { assertEquals(emptyList(), parseReleases(feed(release("v0.2.0", url = it.replace("\n", "\\n")))), it) }
    }

    @Test fun `a feed that is not a JSON array is a failure, not an empty list`() {
        listOf("", "{}", "not json", "[1,").forEach { assertNull(parseReleases(it), it) }
    }

    @Test fun `junk items in the array are skipped`() {
        listOf("[null]", "[1]", "[{}]", "[[]]", """[{"tag_name":null,"html_url":null}]""", """[{"tag_name":5,"html_url":true}]""").forEach {
            assertEquals(emptyList(), parseReleases(it), it)
        }
    }

    @Test fun `the installed build is not an update to itself`() =
        assertNull(newestUpdate(parsed(feed(release("v0.1.0.DEV.3613543"))), installed, Channel.DEV))

    @Test fun `the newest newer build of the channel is the update`() {
        val list = parsed(feed(release("v0.1.0.DEV.3613600"), release("v0.1.0.DEV.3613700"), release("v0.1.0.DEV.3613000")))
        assertEquals("v0.1.0.DEV.3613700", newestUpdate(list, installed, Channel.DEV)?.name)
    }

    @Test fun `builds of a less stable channel are not offered`() {
        val list = parsed(feed(release("v0.2.0.DEV.3700000"), release("v0.2.0.BETA.3690000")))
        assertNull(newestUpdate(list, installed, Channel.STABLE))
        assertEquals("v0.2.0.BETA.3690000", newestUpdate(list, installed, Channel.BETA)?.name)
    }

    @Test fun `an installed published build can find the dotted bridge before the spelling changes`() {
        val dev79 = installedTag("0.1.2", Channel.DEV, 79)!!
        val list = parsed(feed(release("v0.1.2.DEV.79", prerelease = true), release("v0.1.2.DEV.90", prerelease = true)))
        assertEquals("v0.1.2.DEV.90", newestUpdate(list, dev79, Channel.DEV)?.name)
    }

    @Test fun `the bridge skips its alias and preserves the chosen update channel`() {
        val bridge = installedTag("0.1.2", Channel.DEV, 90)!!
        val feeds = parsed(feed(
            release("v0.1.2-alpha.90"), release("v0.1.2-alpha.99"), release("v0.1.2-beta.91"),
        ))
        assertEquals("v0.1.2-beta.91", newestUpdate(feeds, bridge, Channel.DEV)?.name)
        assertEquals("v0.1.2-beta.91", newestUpdate(feeds, bridge, Channel.BETA)?.name)
        assertNull(newestUpdate(feeds, bridge, Channel.STABLE))
        assertNull(newestUpdate(feeds.take(1), bridge, Channel.DEV))
        assertEquals("v0.1.2-alpha.99", newestUpdate(feeds.take(2), bridge, Channel.DEV)?.name)
        assertNull(newestUpdate(feeds.take(2), bridge, Channel.BETA))
    }

    @Test fun `newer versions and channels cannot bypass the installed Android code`() {
        val bridge = installedTag("0.1.2", Channel.DEV, 90)!!
        for (name in listOf("v0.1.3.DEV.89", "v0.1.3-alpha.90", "v0.1.2.BETA.89", "v0.1.2-beta.90")) {
            assertNull(newestUpdate(parsed(feed(release(name))), bridge, Channel.DEV), name)
        }
        val list = parsed(feed(release("v0.1.3-beta.90"), release("v0.1.2-alpha.91")))
        assertEquals("v0.1.2-alpha.91", newestUpdate(list, bridge, Channel.DEV)?.name)
        val minuteNumberBuild = installedTag("0.1.0", Channel.DEV, 3613543)!!
        assertNull(newestUpdate(list, minuteNumberBuild, Channel.DEV))
    }

    @Test fun `a bare stable tag alone cannot prove a forward Android upgrade`() {
        val bridge = installedTag("0.1.2", Channel.DEV, 90)!!
        val stable = installedTag("0.1.2", Channel.STABLE, 91)!!
        val list = parsed(feed(release("v0.1.2", prerelease = false)))
        assertNull(newestUpdate(list, bridge, Channel.STABLE))
        assertNull(list.single().tag.build)
        assertNull(newestUpdate(list, stable, Channel.STABLE))
    }

    @Test fun `an older build is never offered`() =
        assertTrue(newestUpdate(parsed(feed(release("v0.0.9"), release("v0.1.0.DEV.3600000"))), installed, Channel.DEV) == null)
}
