package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Tab
import eu.kanade.presentation.util.relativeTimeSpanString
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.browse.BrowseTab
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.updates.UpdatesTab
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.updates.interactor.GetUpdates
import tachiyomi.domain.updates.model.UpdatesWithRelations
import tachiyomi.presentation.core.theme.ToriiDisplayFont
import java.time.LocalTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Torii: aba "Início" — continuar lendo, capítulos novos e lidos recentemente.
 */
data object ToriiHomeTab : Tab {

    override val options: TabOptions
        @Composable
        get() = TabOptions(
            index = 0u,
            title = "Início",
            icon = painterResource(R.drawable.ic_mihon),
        )

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val tabNavigator = LocalTabNavigator.current
        val context = LocalContext.current
        val viewModel = metroViewModel<ToriiHomeViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) {
            (context as? eu.kanade.tachiyomi.ui.main.MainActivity)?.ready = true
        }
        LaunchedEffect(Unit) {
            viewModel.openChapter.receiveAsFlow().collect { chapter ->
                context.startActivity(ReaderActivity.newIntent(context, chapter.mangaId, chapter.id))
            }
        }

        ToriiHomeContent(
            state = state,
            onSearch = { navigator.push(GlobalSearchScreen()) },
            onContinue = viewModel::continueReading,
            onOpenManga = { navigator.push(MangaScreen(it)) },
            onSeeUpdates = { tabNavigator.current = UpdatesTab },
            onSeeHistory = { tabNavigator.current = HistoryTab },
            onExplore = { tabNavigator.current = BrowseTab },
        )
    }
}

@Immutable
data class ToriiHomeState(
    val loading: Boolean = true,
    val continueReading: HistoryWithRelations? = null,
    val recent: List<HistoryWithRelations> = emptyList(),
    val updates: List<UpdatesWithRelations> = emptyList(),
)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ToriiHomeViewModel(
    getHistory: GetHistory,
    getUpdates: GetUpdates,
    private val getNextChapters: GetNextChapters,
) : ViewModel() {

    val openChapter = Channel<Chapter>()

    val state: StateFlow<ToriiHomeState> = combine(
        getHistory.subscribe(""),
        getUpdates.subscribe(read = false, after = Clock.System.now() - 30.days),
    ) { history, updates ->
        val recent = history
            .sortedByDescending { it.readAt?.toEpochMilliseconds() ?: 0L }
            .distinctBy { it.mangaId }
        ToriiHomeState(
            loading = false,
            continueReading = recent.firstOrNull(),
            recent = recent.drop(1).take(15),
            updates = updates
                .sortedByDescending { it.dateFetch.toEpochMilliseconds() }
                .distinctBy { it.mangaId }
                .take(15),
        )
    }
        .catch { emit(ToriiHomeState(loading = false)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ToriiHomeState())

    fun continueReading(item: HistoryWithRelations) {
        viewModelScope.launch {
            val next = getNextChapters.await(item.mangaId, item.chapterId, onlyUnread = false).firstOrNull()
            if (next != null) openChapter.send(next)
        }
    }
}

private val Ink = Color(0xFF1D1A2E)
private val Paper = Color(0xFFF6F1E7)

@Composable
private fun ToriiHomeContent(
    state: ToriiHomeState,
    onSearch: () -> Unit,
    onContinue: (HistoryWithRelations) -> Unit,
    onOpenManga: (Long) -> Unit,
    onSeeUpdates: () -> Unit,
    onSeeHistory: () -> Unit,
    onExplore: () -> Unit,
) {
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "Bom dia"
            in 12..17 -> "Boa tarde"
            else -> "Boa noite"
        }
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 4.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_mihon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(width = 28.dp, height = 23.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Torii",
                    fontFamily = ToriiDisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    letterSpacing = 1.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onSearch) {
                    Icon(MaterialSymbols.Rounded.Search, contentDescription = "Buscar")
                }
            }
            Text(
                text = greeting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        val continueItem = state.continueReading
        if (continueItem != null) {
            item { ContinueCard(continueItem, onContinue, onOpenManga) }
        }

        if (state.updates.isNotEmpty()) {
            item { SectionHeader("Capítulos novos", "ver tudo", onSeeUpdates) }
            item {
                CoverRow(
                    items = state.updates,
                    key = { it.mangaId },
                    cover = { it.coverData },
                    title = { it.mangaTitle },
                    subtitle = { it.chapterName },
                    onClick = { onOpenManga(it.mangaId) },
                )
            }
        }

        if (state.recent.isNotEmpty()) {
            item { SectionHeader("Lidos recentemente", "histórico", onSeeHistory) }
            item {
                CoverRow(
                    items = state.recent,
                    key = { it.mangaId },
                    cover = { it.coverData },
                    title = { it.title },
                    subtitle = { relativeTimeSpanString(it.readAt?.toEpochMilliseconds() ?: 0L) },
                    onClick = { onOpenManga(it.mangaId) },
                )
            }
        }

        if (!state.loading && continueItem == null && state.updates.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Comece sua estante",
                        fontFamily = ToriiDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Text(
                        text = "Encontre um título em Explorar e adicione à sua estante. " +
                            "O que você estiver lendo aparece aqui.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onExplore) { Text("Explorar") }
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(
    item: HistoryWithRelations,
    onContinue: (HistoryWithRelations) -> Unit,
    onOpenManga: (Long) -> Unit,
) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .fillMaxWidth()
            .background(Ink, MaterialTheme.shapes.large)
            .clickable { onContinue(item) }
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MangaCover.Book(
            data = item.coverData,
            modifier = Modifier.width(72.dp),
            onClick = { onOpenManga(item.mangaId) },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .height(108.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "Continuar lendo",
                    color = Color(0xFFE0505E),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = item.title,
                    color = Paper,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.chapterNumber >= 0) {
                    Text(
                        text = "Capítulo ${formatChapter(item.chapterNumber)}",
                        color = Paper.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .background(Color(0xFFA61E2E), MaterialTheme.shapes.small)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("Ler agora", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun formatChapter(number: Double): String =
    if (number % 1.0 == 0.0) number.toLong().toString() else number.toString()

@Composable
private fun SectionHeader(title: String, action: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontFamily = ToriiDisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun <T> CoverRow(
    items: List<T>,
    key: (T) -> Any,
    cover: (T) -> Any?,
    title: (T) -> String,
    subtitle: @Composable (T) -> String,
    onClick: (T) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items, key = key) { item ->
            Column(
                modifier = Modifier
                    .width(104.dp)
                    .clickable { onClick(item) },
            ) {
                MangaCover.Book(data = cover(item), modifier = Modifier.fillMaxWidth())
                Text(
                    text = title(item),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = subtitle(item),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
