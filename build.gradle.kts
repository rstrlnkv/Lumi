plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.androidx.room) apply false
    alias(libs.plugins.aboutlibraries) apply false
}

// Resolve the build number during Gradle configuration. Stop before compilation if the script cannot determine it.
fun refuse(why: String): Nothing = throw GradleException("Lumi build refused: $why")

fun git(vararg args: String): Pair<Int, String> {
    val out = providers.exec {
        commandLine(listOf("git") + args); workingDir = rootDir; isIgnoreExitValue = true
        // No system or user config: no include, core.* or replace setting outside the repository can change the build number or the channel.
        environment("GIT_CONFIG_NOSYSTEM", "1")
        environment("GIT_CONFIG_GLOBAL", "/dev/null")
    }
    val code = try { out.result.get().exitValue } catch (e: Exception) { refuse("git cannot run (${e.javaClass.simpleName})") }
    return code to out.standardOutput.asText.get().trim()
}

val lumiVersionCode: Int = run {
    val script = providers.exec {
        commandLine("bash", "gradle/build-number.sh"); workingDir = rootDir; isIgnoreExitValue = true
    }
    val code = try { script.result.get().exitValue } catch (e: Exception) { refuse("gradle/build-number.sh cannot run (${e.javaClass.simpleName})") }
    if (code != 0) refuse(script.standardError.asText.get().trim())
    script.standardOutput.asText.get().trim().toIntOrNull() ?: refuse("gradle/build-number.sh printed no build number")
}

// The channel comes from the branch, not the tree: dev, beta and stable can point to the same commit.
val lumiBranch = git("rev-parse", "--abbrev-ref", "HEAD").second
val lumiChannel: String = when (lumiBranch) {
    "stable" -> "STABLE"
    "beta" -> "BETA"
    else -> "DEV"
}

// Read from the project's own file, so a lumi.version in ~/.gradle/gradle.properties cannot override it.
val lumiVersionName: String = run {
    val text = providers.fileContents(layout.projectDirectory.file("gradle.properties")).asText.get()
    val v = java.util.Properties().apply { load(text.reader()) }.getProperty("lumi.version")?.trim()
        ?: refuse("lumi.version is missing in gradle.properties")
    if (!Regex("""(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}""").matches(v)) refuse("lumi.version '$v' must be MAJOR.MINOR.PATCH with no leading zeroes or suffix")
    v
}

// The operator passes the current reservation for a distribution build.
// Run the ordinary Git checks even then. The publisher independently checks
// the reservation against the signed APK and live register before admission.
// ANDROID_BUILD_RESERVATION_V2
// This is an untrusted packaging projection. The issuer verifies the installed ID against the ledger.
var distributionIdentifier = ""
val packageBuildNumber = providers.environmentVariable("ANDROID_BUILD_RESERVATION").orNull?.let { record ->
    val parts = record.split(':')
    val source = git("rev-parse", "HEAD").second
    require(lumiBranch == lumiChannel.lowercase() && Regex("[a-f0-9]{40}").matches(source))
    require(parts.size == 8 && parts.take(5) ==
        listOf("ru.digitalpunk.lumi", lumiChannel, lumiVersionName, source, lumiVersionCode.toString())) {
        "The reservation does not match this checkout."
    }
    require(Regex("bid1-[1-9][0-9]*-[A-Za-z0-9._-]+").matches(parts[5]) && parts[5].length <= 100)
    val code = parts[6].toIntOrNull()
    require(code != null && parts[6] == code.toString() && code in lumiVersionCode..2_100_000_000) {
        "The reserved Android build number is invalid or below the Git count."
    }
    val suffix = if (lumiChannel == "STABLE") "" else "[a-z]+"
    require(Regex("(?:0|[1-9][0-9]*)(?:[0-9]{2}|M[1-9][0-9]{2,})[A-Z]+$code$suffix").matches(parts[7])) {
        "The build identifier must contain the reserved number and the correct channel suffix."
    }
    distributionIdentifier = parts[7]
    code
} ?: lumiVersionCode
extra["lumiVersionCode"] = packageBuildNumber
extra["lumiVersionName"] = lumiVersionName
extra["lumiChannel"] = lumiChannel
extra["lumiBuildIdentifier"] = distributionIdentifier
