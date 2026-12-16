package ru.digitalpunk.lumi.ui.about

import android.os.Build
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rstrlnkv.updater.AndroidApkCache
import io.github.rstrlnkv.updater.Stage
import kotlinx.coroutines.launch
import ru.digitalpunk.lumi.LumiApplication
import ru.digitalpunk.lumi.R
import ru.digitalpunk.lumi.about.Channel
import ru.digitalpunk.lumi.about.installedChannel
import ru.digitalpunk.lumi.ui.settings.labelRes
import ru.digitalpunk.lumi.ui.settings.summaryRes
import ru.digitalpunk.lumi.updates.CheckResult

/** About's update block (about-screen standard rule 4): the channel, the last successful check and "Check now". */
@Composable
internal fun UpdateBlock(onOpenUrl: (String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LumiApplication
    val scope = rememberCoroutineScope()
    val stored by app.settings.updateChannel.collectAsStateWithLifecycle<String?>(null)
    val lastCheck by app.settings.lastUpdateCheck.collectAsStateWithLifecycle<Long?>(null)
    var checking by remember { mutableStateOf(false) }
    val channel = stored?.let(Channel::subscription) ?: installedChannel
    var result by remember(channel) { mutableStateOf<CheckResult?>(null) }
    ListItem(
        overlineContent = { Text(stringResource(R.string.settings_update_channel)) },
        headlineContent = { Text(stringResource(channel.labelRes())) },
        supportingContent = { Text(stringResource(channel.summaryRes())) },
        leadingContent = { Icon(Icons.Filled.Build, contentDescription = null) },
    )
    ListItem(
        headlineContent = { Text(stringResource(R.string.about_last_checked)) },
        supportingContent = {
            Text(lastCheck?.let { DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH) }
                ?: stringResource(R.string.about_last_checked_never))
        },
        leadingContent = { Icon(painterResource(R.drawable.ic_refresh), contentDescription = null) },
        trailingContent = {
            TextButton(enabled = !checking, onClick = {
                checking = true
                result = null
                scope.launch {
                    try {
                        result = app.updates.check()
                    } finally {
                        checking = false
                    }
                }
            }) { Text(stringResource(R.string.about_check_now)) }
        },
    )
    val delivery by AndroidApkCache.state.collectAsStateWithLifecycle()
    val visible = result.takeUnless {
        (it is CheckResult.Available && it.release.apk != delivery.apk) ||
            (it == CheckResult.UpToDate && delivery.apk != null)
    }
    when (val r = visible) {
        is CheckResult.Available -> ListItem(
            headlineContent = { Text(stringResource(R.string.about_update_available, r.release.tag.display)) },
            modifier = Modifier.clickable(role = Role.Button) { onOpenUrl(r.release.url) },
        )
        CheckResult.UpToDate -> ListItem(headlineContent = { Text(stringResource(R.string.about_up_to_date)) })
        CheckResult.Failed -> ListItem(headlineContent = { Text(stringResource(R.string.about_check_failed)) })
        null -> Unit
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val progress = when (delivery.stage) {
            Stage.IDLE -> null
            Stage.COPYING -> stringResource(R.string.update_apk_copying, Formatter.formatFileSize(context, delivery.bytes))
            Stage.WAITING -> stringResource(R.string.update_apk_waiting)
            Stage.READY -> stringResource(R.string.update_apk_ready, delivery.apk?.filename.orEmpty())
            Stage.SAVED -> stringResource(R.string.update_apk_saved)
            Stage.FAILED -> stringResource(R.string.update_apk_failed)
            Stage.CHECK_DOWNLOADS -> stringResource(R.string.update_apk_check_downloads)
        }
        if (progress != null) ListItem(headlineContent = { Text(progress) })
        if (delivery.stage == Stage.COPYING || delivery.stage == Stage.WAITING) {
            TextButton(onClick = { AndroidApkCache.invalidate(context, cancel = true) }) {
                Text(stringResource(android.R.string.cancel))
            }
        }
        val apk = delivery.apk?.takeIf {
            visible is CheckResult.Available || delivery.stage == Stage.READY || delivery.stage == Stage.WAITING
        }
        if (apk != null && !checking && delivery.stage != Stage.COPYING && delivery.stage != Stage.SAVED) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.update_apk_save)) },
                supportingContent = { Text(stringResource(R.string.update_apk_manual)) },
                modifier = Modifier.clickable(role = Role.Button) {
                    scope.launch {
                        AndroidApkCache.save(context.applicationContext, apk) {
                            (app.updates.check() as? CheckResult.Available)?.release?.apk
                        }
                    }
                },
            )
        }
    }
}
