package ru.digitalpunk.lumi.about

import io.github.rstrlnkv.changelog.initialVersion
import io.github.rstrlnkv.changelog.readChangelog
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChangelogParserTest {
    private val sample = """
        # Changelog

        Intro line with [a link](https://keepachangelog.com/).

        ## [Unreleased]

        ### Added
        - Not out yet.

        ## [0.2.0] - 2026-12-01

        ### Added
        - Reader mode.
        ### Fixed
        - A long item that wraps
          onto a second line.

        ## [0.1.0-dev.1] - 2026-11-14

        ### Added
        - The first build.
    """.trimIndent()

    @Test fun `releases come newest first, without Unreleased and without group headings`() {
        val releases = parseChangelog(sample)
        assertEquals(listOf("0.2.0", "0.1.0-dev.1"), releases.map { it.version })
        assertEquals(LocalDate.of(2026, 12, 1), releases[0].date)
        assertEquals(listOf("Reader mode.", "A long item that wraps onto a second line."), releases[0].items)
        assertEquals(listOf("The first build."), releases[1].items)
    }

    @Test fun `localized groups remain distinct and the installed version opens first`() {
        val history = readChangelog(sample)
        assertEquals(parseChangelog(sample), history.map { Release(it.version, it.date, it.items) })
        assertEquals(listOf("Added", "Fixed"), history.first().groups.map { it.title })
        assertEquals("0.1.0-dev.1", history.initialVersion("0.1.0-dev.1"))
        assertEquals("0.2.0", history.initialVersion("0.3.0"))
    }

    @Test fun `root changelogs carry matching release groups in both languages`() {
        val english = readChangelog(File("../CHANGELOG.md").readText())
        val russian = readChangelog(File("../CHANGELOG.ru.md").readText())
        assertEquals(english.map { it.version to it.date }, russian.map { it.version to it.date })
        assertEquals(english.map { r -> r.groups.map { it.items.size } }, russian.map { r -> r.groups.map { it.items.size } })
        assertTrue(russian.first().groups.all { it.title.any { c -> c in 'А'..'я' } })
    }

    @Test fun `a heading without a date or with a bad date has no date`() {
        val releases = parseChangelog("## [1.0.0]\n- a\n## [0.9.0] - 2026-13-45\n- b\n")
        assertEquals(listOf("1.0.0", "0.9.0"), releases.map { it.version })
        assertNull(releases[0].date)
        assertNull(releases[1].date)
    }

    @Test fun `a heading with no items gives an empty list`() =
        assertEquals(emptyList(), parseChangelog("## [1.0.0] - 2026-01-01\n").single().items)

    @Test fun `CRLF line ends parse like LF`() =
        assertEquals(parseChangelog(sample), parseChangelog(sample.replace("\n", "\r\n")))

    @Test fun `empty or garbage input gives no releases`() {
        assertEquals(emptyList(), parseChangelog(""))
        assertEquals(emptyList(), parseChangelog("hello\n- loose item\n## not a release\n"))
    }

    @Test fun `both repository changelogs include the stable release and keep the original preview`() {
        for (path in listOf("../CHANGELOG.md", "../CHANGELOG.ru.md")) {
            val releases = parseChangelog(File(path).readText())
            assertEquals(listOf("0.2.0", "0.1.0-dev.1"), releases.map { it.version }, path)
            assertEquals(LocalDate.of(2026, 12, 13), releases.first().date, path)
            assertEquals(LocalDate.of(2026, 11, 14), releases.last().date, path)
            assertTrue(releases.all { it.items.isNotEmpty() }, path)
        }
    }
}
