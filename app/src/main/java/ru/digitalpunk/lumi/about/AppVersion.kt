package ru.digitalpunk.lumi.about

import ru.digitalpunk.lumi.BuildConfig

/** The build's release channel (versioning standard). */
enum class Channel {
    DEV, BETA, STABLE;

    companion object {
        /** A damaged preference must never opt the user into prereleases. */
        fun subscription(name: String): Channel = entries.firstOrNull { it.name == name } ?: STABLE

        /** From `BuildConfig.CHANNEL`; any other name is DEV, the least promised channel. */
        fun of(name: String): Channel = entries.firstOrNull { it.name == name } ?: DEV
    }
}

/** This build's channel, from the branch it was built on. */
val installedChannel: Channel get() = Channel.of(BuildConfig.CHANNEL)

/** The running app's version name, build number and channel, as the About screen shows them. */
data class AppVersion(val name: String, val code: Long, val channel: Channel, val identifier: String = "") {
    val build: String get() = identifier.ifEmpty { code.toString() }
    val copyText: String get() = "$name ${channel.name} (Build $build)"
}

/** From API 33 the system shows its own confirmation when an app copies to the clipboard. */
fun showCopiedSnackbar(sdkInt: Int): Boolean = sdkInt < 33
