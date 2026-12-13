package ru.digitalpunk.lumi.about

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppVersionTest {
    @Test fun `unknown preferences never select a prerelease feed`() {
        Channel.entries.forEach { assertEquals(it, Channel.subscription(it.name)) }
        listOf("", "nightly", "stable", "RC").forEach { assertEquals(Channel.STABLE, Channel.subscription(it)) }
    }

    @Test fun `the copied text is version, channel and build`() {
        assertEquals("0.1.0 DEV (Build 3613543)", AppVersion("0.1.0", 3613543, Channel.DEV).copyText)
        assertEquals("0.1.0 BETA (Build 3613543)", AppVersion("0.1.0", 3613543, Channel.BETA).copyText)
        assertEquals("0.1.0 STABLE (Build 3613543)", AppVersion("0.1.0", 3613543, Channel.STABLE).copyText)
    }

    @Test fun `all phases show the assigned ID or the existing local number`() {
        Channel.entries.forEach { channel ->
            assertEquals("7", AppVersion("0.1.0", 7, channel).build)
        }
        assertEquals("010A7", AppVersion("0.1.0", 7, Channel.STABLE, "010A7").build)
    }

    @Test fun `the channel name from the build is read exactly`() {
        assertEquals(Channel.DEV, Channel.of("DEV"))
        assertEquals(Channel.BETA, Channel.of("BETA"))
        assertEquals(Channel.STABLE, Channel.of("STABLE"))
    }

    @Test fun `the Copied snackbar shows only before the system clipboard confirmation of API 33`() {
        listOf(26, 30, 32).forEach { assertTrue(showCopiedSnackbar(it), "API $it") }
        listOf(33, 34).forEach { assertFalse(showCopiedSnackbar(it), "API $it") }
    }
}
