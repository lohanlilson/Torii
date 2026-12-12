package eu.kanade.tachiyomi.ui.manga.cover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.MigrateSearchScreen
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.toast
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Lists the covers that other sources have for a library manga, searched by its title, to pick a newer or sharper one.
 */
class CoverSearchScreen(private val mangaId: Long) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current

        val viewModel =
            assistedMetroViewModel<CoverSearchViewModel, CoverSearchViewModel.Factory> { create(mangaId = mangaId) }
        val state by viewModel.state.collectAsState()
        val coverState by viewModel.coverState.collectAsState()

        MigrateSearchScreen(
            state = state,
            fromSourceId = state.from?.source,
            navigateUp = navigator::pop,
            onChangeSearchQuery = viewModel::updateSearchQuery,
            onSearch = { viewModel.search() },
            getManga = { viewModel.getManga(it) },
            onChangeSearchFilter = viewModel::setSourceFilter,
            onToggleResults = viewModel::toggleFilterResults,
            onClickSource = {},
            onClickItem = viewModel::pickCover,
            onLongClickItem = { navigator.push(MangaScreen(it.id, true)) },
        )

        when (val cover = coverState) {
            is CoverSearchViewModel.CoverState.Confirm -> {
                ConfirmCoverDialog(
                    current = state.from,
                    target = cover.target,
                    sourceName = cover.sourceName,
                    onConfirm = { viewModel.useCover(cover.target) },
                    onDismissRequest = viewModel::dismiss,
                )
            }
            CoverSearchViewModel.CoverState.Saving -> {
                AlertDialog(
                    onDismissRequest = {},
                    confirmButton = {},
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator()
                            Text(text = stringResource(MR.strings.cover_search_saving))
                        }
                    },
                )
            }
            CoverSearchViewModel.CoverState.Done -> {
                LaunchedEffect(Unit) {
                    context.toast(MR.strings.cover_updated)
                    navigator.pop()
                }
            }
            is CoverSearchViewModel.CoverState.Failed -> {
                LaunchedEffect(cover) {
                    context.toast(MR.strings.cover_search_failed)
                    viewModel.dismiss()
                }
            }
            CoverSearchViewModel.CoverState.Idle -> {}
        }
    }
}

@Composable
private fun ConfirmCoverDialog(
    current: Manga?,
    target: Manga,
    sourceName: String,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.cover_search_confirm_title)) },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (current != null) {
                    CoverWithLabel(
                        data = current,
                        label = stringResource(MR.strings.cover_search_current),
                        modifier = Modifier.weight(1f),
                    )
                }
                CoverWithLabel(
                    data = target,
                    label = sourceName,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(MR.strings.cover_search_use))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
private fun CoverWithLabel(
    data: Manga,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        MangaCover.Book(data = data, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
