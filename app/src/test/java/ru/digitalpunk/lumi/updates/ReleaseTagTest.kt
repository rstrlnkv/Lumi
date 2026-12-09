package ru.digitalpunk.lumi.updates

import ru.digitalpunk.lumi.about.Channel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseTagTest {
    private fun tag(s: String) = parseTag(s)!!

    @Test fun `a DEV tag gives version, channel and build`() =
        assertEquals(ReleaseTag(0, 1, 0, Channel.DEV, 3613543), parseTag("v0.1.0.DEV.3613543"))

    @Test fun `published DEV tags have the same identity as their alpha aliases`() {
        assertEquals(ReleaseTag(0, 1, 0, Channel.DEV, 51), parseTag("v0.1.0.DEV.51"))
        assertEquals(ReleaseTag(0, 1, 2, Channel.DEV, 78), parseTag("v0.1.2.DEV.78"))
        assertEquals(ReleaseTag(0, 1, 2, Channel.DEV, 79), parseTag("v0.1.2.DEV.79"))
        assertEquals(tag("v0.1.0.DEV.51"), parseTag("v0.1.0-alpha.51"))
        assertEquals(tag("v0.1.2.DEV.78"), parseTag("v0.1.2-alpha.78"))
        assertEquals(tag("v0.1.2.DEV.79"), parseTag("v0.1.2-alpha.79"))
        assertEquals(tag("v0.1.2.BETA.90"), parseTag("v0.1.2-beta.90"))
    }

    @Test fun `both prerelease spellings enforce positive Android build codes`() {
        for (stage in listOf(".DEV", ".BETA", "-alpha", "-beta")) {
            assertEquals(2_100_000_000L, parseTag("v0.1.2$stage.2100000000")?.build)
            for (badCode in listOf("0", "01", "+1", "-1", "2100000001", "9223372036854775808")) {
                val malformed = "v0.1.2$stage.$badCode"
                assertNull(parseTag(malformed), malformed)
            }
        }
    }

    @Test fun `only canonical version cores and supported stages are accepted`() {
        for (malformed in listOf(
            "V0.1.2", "0.1.2-alpha.90", "v00.1.2", "v0.01.2.DEV.90", "v0.1.02-alpha.90",
            "v+0.1.2", "v0.1.-2", "v٠.1.2", "v2147483648.1.2", "v0.1.2-alpha.９０",
            "v0.1.2-alpha", "v0.1.2-alpha.90+build", "v0.1.2+build", "v0.1.2-alpha.90.1",
            "v0.1.2-ALPHA.90", "v0.1.2-BETA.90", "v0.1.2.beta.90", "v0.1.2-rc.90",
            "v0.1.2-dev.90", "v0.1.2.alpha.90", "v0.1.2-DEV.90", "v0.1.2-beta.90 ",
        )) {
            assertNull(parseTag(malformed), malformed)
        }
        assertNull(installedTag("0.01.2", Channel.DEV, 89))
    }

    @Test fun `a STABLE tag has no build`() = assertEquals(ReleaseTag(1, 2, 3, Channel.STABLE, null), parseTag("v1.2.3"))

    @Test fun `old, lower-case, unprefixed, cut or oversize tags are not release tags`() {
        listOf("v0.1.0-dev.1", "0.1.0.DEV.1", "v0.1.0.dev.1", "v0.1.0.DEV.", "v99999999999.0.0", "v1.2.3.RC.4", "").forEach {
            assertNull(parseTag(it), it)
        }
    }

    @Test fun `a higher version wins over any channel`() = assertTrue(tag("v0.2.0.DEV.1") > tag("v0.1.0"))

    @Test fun `a STABLE release is above the DEV and BETA builds of its version`() {
        assertTrue(tag("v0.1.0") > tag("v0.1.0.BETA.9"))
        assertTrue(tag("v0.1.0") > tag("v0.1.0.DEV.9999999"))
    }

    @Test fun `within one version the channel comes before the numeric build`() {
        assertTrue(tag("v0.1.0.BETA.9") > tag("v0.1.0.DEV.100"))
        assertTrue(tag("v0.1.0-beta.9") > tag("v0.1.0-alpha.100"))
        assertTrue(tag("v0.1.0-alpha.10") > tag("v0.1.0.DEV.9"))
        assertTrue(tag("v0.1.0.DEV.5") > tag("v0.1.0.DEV.4"))
        assertEquals(0, tag("v0.1.0").compareTo(installedTag("0.1.0", Channel.STABLE, 100)!!))
    }

    // Build numbers are commit counts (a few dozen to thousands), compared as numbers, not as text.
    @Test fun `a commit count of two digits is above one of one digit and the installed build is compared with it`() {
        assertTrue(tag("v0.1.0.DEV.51") > tag("v0.1.0.DEV.9"))
        assertTrue(tag("v0.1.0.DEV.51") > installedTag("0.1.0", Channel.DEV, 50)!!)
    }

    @Test fun `display reads as the About screen writes it`() {
        assertEquals("0.1.0 DEV (Build 3613543)", tag("v0.1.0.DEV.3613543").display)
        assertEquals("1.2.3", tag("v1.2.3").display)
    }

    @Test fun `each channel sees itself and the more stable ones`() {
        assertTrue(Channel.STABLE.sees(Channel.STABLE))
        assertFalse(Channel.STABLE.sees(Channel.BETA))
        assertFalse(Channel.STABLE.sees(Channel.DEV))
        assertTrue(Channel.BETA.sees(Channel.STABLE))
        assertTrue(Channel.BETA.sees(Channel.BETA))
        assertFalse(Channel.BETA.sees(Channel.DEV))
        Channel.entries.forEach { assertTrue(Channel.DEV.sees(it)) }
    }

    @Test fun `the installed build reads like its tag`() {
        assertEquals(tag("v0.1.0.DEV.3613543"), installedTag("0.1.0", Channel.DEV, 3613543))
        assertEquals(ReleaseTag(1, 0, 0, Channel.STABLE, 3613543), installedTag("1.0.0", Channel.STABLE, 3613543))
        assertNull(installedTag("0.1.0-dev.1", Channel.DEV, 27))
    }
}
