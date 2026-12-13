package eu.kanade.tachiyomi.ui.manga.join

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.MigrateSearchScreen
import eu.kanade.presentation.manga.ToriiLinks
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.toast
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Torii: searches by name for a manga in another source to join to [mangaId], when the automatic search misses it. */
class JoinSourceSearchScreen(private val mangaId: Long) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val viewModel =
            assistedMetroViewModel<JoinSourceSearchViewModel, JoinSourceSearchViewModel.Factory> { create(mangaId = mangaId) }
        val state by viewModel.state.collectAsState()
        val joinState by viewModel.joinState.collectAsState()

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
            onClickItem = viewModel::pick,
            onLongClickItem = { navigator.push(MangaScreen(it.id, true)) },
        )

        when (val join = joinState) {
            is JoinSourceSearchViewModel.JoinState.Confirm -> AlertDialog(
                onDismissRequest = viewModel::dismiss,
                title = { Text("Juntar com ${join.sourceName}?") },
                text = {
                    Text(
                        "\"${join.target.title}\" passa a emprestar os capítulos que a fonte atual ainda não tem. " +
                            "O que você ler numa fonte fica marcado na outra.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        ToriiLinks.add(context, mangaId, join.target.id)
                        viewModel.join(join.target)
                    }) { Text("Juntar") }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismiss) { Text(stringResource(MR.strings.action_cancel)) }
                },
            )
            JoinSourceSearchViewModel.JoinState.Joining -> AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        CircularProgressIndicator()
                        Text("Buscando os capítulos…")
                    }
                },
            )
            is JoinSourceSearchViewModel.JoinState.Done -> LaunchedEffect(join) {
                context.toast("Adicionada à lista")
                navigator.pop()
            }
            JoinSourceSearchViewModel.JoinState.Idle -> {}
        }
    }
}
