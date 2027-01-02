package eu.kanade.presentation.more

import mihon.icons.materialsymbols.rounded.Schedule
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.more.settings.widget.SwitchPreferenceWidget
import tachiyomi.presentation.core.icons.ToriiIcons
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.tachiyomi.ui.more.DownloadQueueState
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Help
import mihon.icons.materialsymbols.automirroredrounded.Label
import mihon.icons.materialsymbols.rounded.CloudOff
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Eyeglasses2
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.QueryStats
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.Storage
import mihon.icons.materialsymbols.roundedfilled.VolunteerActivism
import tachiyomi.core.common.Constants
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.data.library.ToriiAheadSearch
import eu.kanade.tachiyomi.data.library.ToriiDailyWorker
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import tachiyomi.presentation.core.components.gold
import tachiyomi.presentation.core.components.shelfBoard

@Composable
fun MoreScreen(
    stats: YouStats,
    profile: eu.kanade.tachiyomi.data.sync.ToriiProfile.Profile,
    onClickProfile: () -> Unit,
    onClickHistory: () -> Unit,
    downloadQueueStateProvider: () -> DownloadQueueState,
    downloadedOnly: Boolean,
    onDownloadedOnlyChange: (Boolean) -> Unit,
    incognitoMode: Boolean,
    onIncognitoModeChange: (Boolean) -> Unit,
    onClickDownloadQueue: () -> Unit,
    onClickCategories: () -> Unit,
    onClickStats: () -> Unit,
    onClickSettings: () -> Unit,
    onClickSupport: () -> Unit,
    onClickAbout: () -> Unit,
) {
    Scaffold { contentPadding ->
        // Torii: the list stops under the status bar, so nothing scrolls behind the clock
        ScrollbarLazyColumn(
            modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                bottom = contentPadding.calculateBottomPadding(),
            ),
        ) {
            item { YouHeader(stats, profile, onClickProfile) }
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_recent_manga),
                    icon = ToriiIcons.Clock,
                    onPreferenceClick = onClickHistory,
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(MR.strings.label_downloaded_only),
                    icon = ToriiIcons.Offline,
                    checked = downloadedOnly,
                    onCheckedChanged = onDownloadedOnlyChange,
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(MR.strings.pref_incognito_mode),
                    icon = ToriiIcons.Mask,
                    checked = incognitoMode,
                    onCheckedChanged = onIncognitoModeChange,
                )
            }


            item {
                val downloadQueueState = downloadQueueStateProvider()
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_download_queue),
                    subtitle = when (downloadQueueState) {
                        DownloadQueueState.Stopped -> null
                        is DownloadQueueState.Paused -> {
                            val pending = downloadQueueState.pending
                            if (pending == 0) {
                                stringResource(MR.strings.paused)
                            } else {
                                "${stringResource(MR.strings.paused)} • ${
                                    pluralStringResource(
                                        MR.plurals.download_queue_summary,
                                        count = pending,
                                        pending,
                                    )
                                }"
                            }
                        }
                        is DownloadQueueState.Downloading -> {
                            val pending = downloadQueueState.pending
                            pluralStringResource(MR.plurals.download_queue_summary, count = pending, pending)
                        }
                    },
                    icon = ToriiIcons.Download,
                    onPreferenceClick = onClickDownloadQueue,
                )
            }
            item { AheadSearchRow() }
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.categories),
                    icon = ToriiIcons.Tag,
                    onPreferenceClick = onClickCategories,
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_stats),
                    icon = ToriiIcons.Chart,
                    onPreferenceClick = onClickStats,
                )
            }


            item {
                TextPreferenceWidget(
                    title = stringResource(MR.strings.label_settings),
                    icon = ToriiIcons.Sliders,
                    onPreferenceClick = onClickSettings,
                )
            }
        }
    }
}

/** Torii: starts the search for sources further ahead, and shows how it's going and how the last one ended. */
@Composable
private fun AheadSearchRow() {
    val context = LocalContext.current
    val state by ToriiAheadSearch.state.collectAsState()
    val running = state as? ToriiAheadSearch.State.Running
    val idle = state == ToriiAheadSearch.State.Idle
    Column {
        TextPreferenceWidget(
            title = "Procurar fontes mais avançadas",
            subtitle = when {
                running != null -> buildString {
                    append("Procurando ${running.done + 1} de ${running.total}: ${running.title}")
                    if (running.moved > 0) append("\nJá trocadas de fonte: ${running.moved}")
                }
                !idle -> "Começando… Se não sair daqui, confira a internet"
                else -> remember(state) { ToriiAheadSearch.last(context) }?.let { "Última pesquisa em $it" }
            },
            icon = ToriiIcons.Sync,
            onPreferenceClick = { if (idle) ToriiDailyWorker.runNow(context) },
        )
        if (!idle) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 56.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val bar = Modifier.weight(1f)
                if (running != null) {
                    LinearProgressIndicator(
                        progress = { running.done.toFloat() / running.total.coerceAtLeast(1) },
                        modifier = bar,
                        color = MaterialTheme.colorScheme.gold,
                    )
                } else {
                    LinearProgressIndicator(modifier = bar, color = MaterialTheme.colorScheme.gold)
                }
                TextButton(onClick = { ToriiDailyWorker.stop(context) }) { Text("Parar") }
            }
        }
    }
}

/** Torii: números de leitura mostrados no topo da tela "Você". */
@androidx.compose.runtime.Immutable
data class YouStats(
    val chapters: Long = 0,
    val titles: Int = 0,
    val minutesRead: Long = 0,
)

/**
 * The reading time as it reads best: minutes under an hour, then hours with one decimal under ten.
 * Only the time with a chapter open in the reader counts.
 */
private fun formatReadTime(minutes: Long, numberFormat: java.text.NumberFormat): Pair<String, String> = when {
    minutes < 60 -> "$minutes min" to "de leitura"
    minutes < 600 -> {
        val hours = minutes / 60.0
        val text = java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("pt-BR")).apply {
            maximumFractionDigits = 1
        }.format(hours)
        "$text h" to "de leitura"
    }
    else -> "${numberFormat.format(minutes / 60)} h" to "de leitura"
}

@Composable
private fun YouHeader(
    stats: YouStats,
    profile: eu.kanade.tachiyomi.data.sync.ToriiProfile.Profile,
    onClickProfile: () -> Unit,
) {
    val numberFormat = androidx.compose.runtime.remember { java.text.NumberFormat.getIntegerInstance() }
    val headerColor = MaterialTheme.colorScheme.shelfBoard
    val gold = MaterialTheme.colorScheme.gold
    androidx.compose.foundation.layout.Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(headerColor)
            .drawBehind {
                drawLine(gold, Offset(0f, size.height), Offset(size.width, size.height), 3.dp.toPx())
            }
            .padding(horizontal = 20.dp, vertical = 20.dp),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(Modifier.clickable(onClick = onClickProfile)),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            eu.kanade.tachiyomi.ui.more.ToriiAvatar(profile, 56.dp)
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
            ) {
                Text(
                    text = profile.displayName,
                    color = androidx.compose.ui.graphics.Color(0xFFF6F1E7),
                    fontFamily = tachiyomi.presentation.core.theme.ToriiDisplayFont,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    text = if (profile.online) {
                        "Online · ${profile.email ?: "Conta Google"}"
                    } else {
                        "Perfil offline · toque para entrar com o Google"
                    },
                    color = androidx.compose.ui.graphics.Color(0xFFF6D9D6),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
            Text(text = "›", color = androidx.compose.ui.graphics.Color(0xFFF6F1E7), fontSize = 28.sp)
        }
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        ) {
            listOf(
                numberFormat.format(stats.chapters) to "capítulos lidos",
                numberFormat.format(stats.titles) to "títulos na estante",
                formatReadTime(stats.minutesRead, numberFormat),
            ).forEach { (value, label) ->
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = value,
                        color = androidx.compose.ui.graphics.Color(0xFFFBE3B4),
                        fontFamily = tachiyomi.presentation.core.theme.ToriiDisplayFont,
                        fontSize = 26.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                    )
                    Text(
                        text = label,
                        color = androidx.compose.ui.graphics.Color(0xFFF6D9D6),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}
