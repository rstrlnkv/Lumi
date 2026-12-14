package ru.digitalpunk.lumi.ui.about

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rstrlnkv.changelog.ChangelogRelease
import io.github.rstrlnkv.changelog.historyText
import io.github.rstrlnkv.changelog.initialVersion
import io.github.rstrlnkv.changelog.readChangelog
import java.io.IOException
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.digitalpunk.lumi.R

/** Read the offline journal in the app's selected language. Skip entries that have no published version. */
@Composable
internal fun WhatsNewScreen(onBack: () -> Unit, onOpenUrl: (String) -> Unit, modifier: Modifier) {
    val resources = LocalResources.current
    val locales = LocalConfiguration.current.locales
    val installed = rememberAppVersion().name
    val releases by produceState<List<ChangelogRelease>?>(null, resources, locales) {
        value = null
        value = withContext(Dispatchers.IO) {
            try {
                resources.openRawResource(R.raw.changelog).bufferedReader().use { readChangelog(it.readText()) }
            } catch (_: Resources.NotFoundException) {
                emptyList()
            } catch (_: IOException) {
                emptyList()
            }
        }
    }
    // The user's choice, including collapsing everything, survives rotation.
    var expanded by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locales[0])
    AboutScaffold(stringResource(R.string.about_whats_new), onBack, modifier) {
        val list = releases ?: return@AboutScaffold
        if (list.isEmpty()) {
            Text(stringResource(R.string.whats_new_empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@AboutScaffold
        }
        val open = expanded ?: listOfNotNull(list.initialVersion(installed))
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.version }) { release ->
                val isOpen = release.version in open
                Column {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp)
                            .clickable(
                                onClickLabel = stringResource(if (isOpen) R.string.cd_collapse else R.string.cd_expand),
                                role = Role.Button,
                            ) { expanded = if (isOpen) open - release.version else open + release.version }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(release.version, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            release.date?.let {
                                Text(dates.format(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Icon(if (isOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
                    }
                    if (isOpen) {
                        Column(Modifier.padding(start = 40.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            release.groups.forEach { group ->
                                if (group.title.isNotBlank()) {
                                    Text(
                                        group.title,
                                        modifier = Modifier.semantics { heading() },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                group.paragraphs.forEach { HistoryLine(it, onOpenUrl) }
                                group.items.forEach { HistoryLine("•  $it", onOpenUrl) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryLine(line: String, onOpenUrl: (String) -> Unit) {
    val styles = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val text = buildAnnotatedString {
        for (part in historyText(line)) {
            val anchor = part.readmeAnchor
            if (anchor == null) append(part.text)
            else withLink(LinkAnnotation.Clickable(anchor, styles) { onOpenUrl("https://github.com/rstrlnkv/Lumi#$anchor") }) {
                append(part.text)
            }
        }
    }
    Text(text, fontSize = 14.sp)
}
