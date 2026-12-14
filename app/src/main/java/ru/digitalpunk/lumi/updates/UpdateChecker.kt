package ru.digitalpunk.lumi.updates

import android.content.Context
import io.github.rstrlnkv.updater.AndroidApkCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import ru.digitalpunk.lumi.about.Channel
import ru.digitalpunk.lumi.about.installedChannel
import ru.digitalpunk.lumi.data.SettingsStore

sealed interface CheckResult {
    data class Available(val release: Release) : CheckResult
    data object UpToDate : CheckResult
    data object Failed : CheckResult
}

/** Report an unavailable feed separately from a successful check without a newer release. */
suspend fun guarded(block: suspend () -> CheckResult): CheckResult = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    CheckResult.Failed
}

/** Announce a build once, including when its tag has two supported spellings. */
fun shouldNotify(result: CheckResult, notifiedTag: String?): Release? =
    (result as? CheckResult.Available)?.release?.takeIf { it.tag != notifiedTag?.let(::parseTag) }

class UpdateChecker(
    private val context: Context,
    private val settings: SettingsStore,
    private val notifier: UpdateNotifier,
) {
    private suspend fun subscription() = settings.updateChannel.first()?.let(Channel::subscription) ?: installedChannel

    suspend fun check(): CheckResult = guarded {
        withContext(Dispatchers.IO) {
            val started = AndroidApkCache.preferences
            val channel = subscription()
            val offer = githubUpdate(context, installedChannel, channel, started)
            if (subscription() != channel) return@withContext CheckResult.Failed
            settings.setLastUpdateCheck(System.currentTimeMillis())
            if (offer == null) CheckResult.UpToDate else CheckResult.Available(offer)
        }
    }

    /** Turning off automatic checks also suppresses a job already in flight. */
    suspend fun checkAndNotify(): Boolean = guarded {
        val started = AndroidApkCache.preferences
        val result = check()
        shouldNotify(result, settings.notifiedUpdateTag.first())?.let {
            if (settings.updatesOn.first() && settings.updateNotifications.first() &&
                subscription().sees(it.tag.channel) && notifier.post(it)
            ) {
                settings.setNotifiedUpdateTag(it.name)
            }
        }
        val apk = (result as? CheckResult.Available)?.release?.apk
        if (apk != null && settings.updatesOn.first() && AndroidApkCache.automatic(context)) {
            AndroidApkCache.prefetch(context, apk, started)
        }
        result
    } != CheckResult.Failed
}
