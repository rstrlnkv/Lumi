package ru.digitalpunk.lumi.about

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The root build script makes the version, build number and channel (versioning standard); it runs only in Gradle, so this reads it. */
class VersionScriptTest {
    private val script = File("../build.gradle.kts").readText()

    @Test fun `the build number comes from the commit count script, not from the committer time`() {
        assertTrue("gradle/build-number.sh" in script, "the root build does not run the build-number script")
        assertFalse("%ct" in script, "still the committer time")
        assertFalse("1577836800" in script, "still minutes since 2020")
    }

    @Test fun `the channel comes from the branch`() {
        assertTrue("\"stable\" -> \"STABLE\"" in script)
        assertFalse("\"main\" -> \"STABLE\"" in script)
        assertTrue("\"beta\" -> \"BETA\"" in script)
        assertTrue("else -> \"DEV\"" in script)
    }

    @Test fun `the version name is a canonical SemVer core`() {
        val pattern = script.substringAfter("if (!Regex(\"\"\"", "")
            .substringBefore("\"\"\").matches(v)", "")
        assertTrue(pattern.isNotEmpty(), "Could not read the version validator")
        val version = Regex(pattern)
        for (valid in listOf("0.0.0", "0.1.2", "12.3.40")) {
            assertTrue(version.matches(valid), valid)
        }
        for (invalid in listOf("01.2.3", "1.02.3", "1.2.03", "1.2", "1.2.3-dev.1", "1.2.3+4")) {
            assertFalse(version.matches(invalid), invalid)
        }
    }
}
