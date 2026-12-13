package ru.digitalpunk.lumi.updates

import ru.digitalpunk.lumi.about.Channel

private const val CORE_PART = "(0|[1-9][0-9]*)"
private const val VERSION_CORE = """$CORE_PART\.$CORE_PART\.$CORE_PART"""
private const val MAX_ANDROID_VERSION_CODE = 2_100_000_000L
private val TAG = Regex("""v$VERSION_CORE(?:(\.DEV|\.BETA|-alpha|-beta)\.([1-9][0-9]*))?""")
private val VERSION = Regex(VERSION_CORE)

/** A build as the versioning standard tags it; a STABLE tag carries no build number. */
data class ReleaseTag(val major: Int, val minor: Int, val patch: Int, val channel: Channel, val build: Long?) : Comparable<ReleaseTag> {
    val display: String get() = "$major.$minor.$patch" + if (channel == Channel.STABLE) "" else " ${channel.name} (Build $build)"

    /** Compare the base, then the channel, then the numeric prerelease identifier. */
    override fun compareTo(other: ReleaseTag): Int = compareValuesBy(
        this, other, { it.major }, { it.minor }, { it.patch }, { it.channel },
        { if (it.channel == Channel.STABLE) 0L else it.build ?: 0L },
    )
}

/** Read the dotted and SemVer prerelease spellings as the same build. */
fun parseTag(tag: String): ReleaseTag? {
    val match = TAG.matchEntire(tag) ?: return null
    val (major, minor, patch, stage, build) = match.destructured
    val channel = when (stage) {
        ".DEV", "-alpha" -> Channel.DEV
        ".BETA", "-beta" -> Channel.BETA
        else -> Channel.STABLE
    }
    val code = if (build.isEmpty()) {
        null
    } else {
        build.toLongOrNull()?.takeIf { it <= MAX_ANDROID_VERSION_CODE } ?: return null
    }
    return ReleaseTag(
        major.toIntOrNull() ?: return null,
        minor.toIntOrNull() ?: return null,
        patch.toIntOrNull() ?: return null,
        channel,
        code,
    )
}

/** The running build as a tag, or null when its version name is not plain `X.Y.Z`. */
fun installedTag(versionName: String, channel: Channel, versionCode: Long): ReleaseTag? {
    if (versionCode !in 1..MAX_ANDROID_VERSION_CODE) return null
    val (major, minor, patch) = VERSION.matchEntire(versionName)?.destructured ?: return null
    return ReleaseTag(major.toIntOrNull() ?: return null, minor.toIntOrNull() ?: return null, patch.toIntOrNull() ?: return null, channel, versionCode)
}

/** DEV gets every build, BETA gets BETA and STABLE, STABLE only STABLE. */
fun Channel.sees(other: Channel): Boolean = other.ordinal >= ordinal
