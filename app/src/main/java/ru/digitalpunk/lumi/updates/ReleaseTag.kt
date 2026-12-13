package ru.digitalpunk.lumi.updates

import io.github.rstrlnkv.updater.Feed
import io.github.rstrlnkv.updater.Phase
import io.github.rstrlnkv.updater.Version
import ru.digitalpunk.lumi.about.Channel

data class ReleaseTag(val major: Int, val minor: Int, val patch: Int, val channel: Channel, val build: Long?) : Comparable<ReleaseTag> {
    val display: String get() = "$major.$minor.$patch" + if (channel == Channel.STABLE) "" else " ${channel.name} (Build $build)"

    internal fun version() = Version(major, minor, patch, Phase.valueOf(channel.name), build)

    override fun compareTo(other: ReleaseTag): Int = version().compareTo(other.version())
}

// Keep RC disabled until the signed status protocol and the deployed bridge are proven.
private fun Version.asTag(): ReleaseTag? =
    if (phase == Phase.RC) null else ReleaseTag(major, minor, patch, Channel.valueOf(phase.name), code)

fun parseTag(tag: String): ReleaseTag? =
    Version.parse(tag, dotted = true)?.asTag()

fun installedTag(versionName: String, channel: Channel, versionCode: Long): ReleaseTag? =
    Version.installed(versionName, Phase.valueOf(channel.name), versionCode)?.asTag()

internal fun Channel.feed() = Feed.valueOf(name)

fun Channel.sees(other: Channel): Boolean =
    feed().includes(Phase.valueOf(other.name))
