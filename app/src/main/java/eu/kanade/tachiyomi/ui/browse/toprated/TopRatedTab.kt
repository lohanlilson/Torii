package eu.kanade.tachiyomi.ui.browse.toprated

import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.manga.ToriiRating
import eu.kanade.presentation.manga.ToriiScore
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.theme.ToriiDisplayFont
import tachiyomi.presentation.core.components.gold

/**
 * Torii: "Mais avaliados" in Explorar. The best rated titles on AniList, endless while scrolling, by kind, genre and
 * order. Tapping one searches it in every source.
 */
@Composable
fun Screen.topRatedTab(): TabContent {
    val navigator = LocalNavigator.currentOrThrow
    val viewModel = metroViewModel<TopRatedViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.start() }

    return TabContent(
        titleRes = MR.strings.torii_top_rated,
        content = { contentPadding, _ ->
            TopRatedContent(
                state = state,
                contentPadding = contentPadding,
                onSort = viewModel::setSort,
                onCountry = viewModel::setCountry,
                onGenre = viewModel::setGenre,
                onLoadMore = viewModel::loadMore,
                onRetry = viewModel::retry,
                onOpen = { navigator.push(GlobalSearchScreen(it.searchTitle)) },
            )
        },
    )
}

@Immutable
data class RatedTitle(
    val id: Int,
    val title: String,
    val searchTitle: String,
    val cover: String?,
    val score: Int?,
    val country: String?,
    val chapters: Int?,
    val status: String?,
    val genres: List<String>,
    val inLibrary: Boolean,
)

enum class TopSort(val label: String, val anilist: String) {
    SCORE("Nota", "SCORE_DESC"),
    POPULAR("Populares", "POPULARITY_DESC"),
    TRENDING("Em alta", "TRENDING_DESC"),
}

@Immutable
data class TopRatedState(
    val sort: TopSort = TopSort.SCORE,
    val country: String? = null,
    val genre: String? = null,
    val items: List<RatedTitle> = emptyList(),
    val loading: Boolean = false,
    val hasMore: Boolean = true,
    val error: Boolean = false,
)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class TopRatedViewModel(
    private val context: Context,
    private val network: NetworkHelper,
    private val json: Json,
    private val getLibraryManga: GetLibraryManga,
    private val sourcePreferences: SourcePreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(TopRatedState())
    val state: StateFlow<TopRatedState> = _state.asStateFlow()

    private var page = 0
    private var job: Job? = null
    private var started = false
    private var libraryTitles: Set<String> = emptySet()

    private val allowAdult: Boolean
        get() = mihon.domain.extension.model.ContentWarning.NSFW in sourcePreferences.enabledContentWarnings.get()

    fun start() {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) {
            libraryTitles = runCatching { getLibraryManga.await() }.getOrDefault(emptyList())
                .map { ToriiRating.normalize(it.manga.title) }
                .toSet()
            loadMore()
        }
    }

    fun setSort(sort: TopSort) = restart { it.copy(sort = sort) }
    fun setCountry(country: String?) = restart { it.copy(country = country) }
    fun setGenre(genre: String?) = restart { it.copy(genre = genre) }

    fun retry() {
        _state.update { it.copy(error = false) }
        loadMore()
    }

    private fun restart(change: (TopRatedState) -> TopRatedState) {
        job?.cancel()
        page = 0
        _state.update { change(it).copy(items = emptyList(), hasMore = true, loading = false, error = false) }
        loadMore()
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || !current.hasMore || current.error) return
        _state.update { it.copy(loading = true) }
        job = viewModelScope.launch(Dispatchers.IO) {
            try {
                val (items, hasMore) = fetch(current, page + 1)
                page++
                _state.update { state ->
                    val known = state.items.map { it.id }.toSet()
                    state.copy(
                        items = state.items + items.filter { it.id !in known },
                        hasMore = hasMore,
                        loading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(loading = false, error = true) }
            }
        }
    }

    private suspend fun fetch(filters: TopRatedState, page: Int): Pair<List<RatedTitle>, Boolean> {
        val body = buildJsonObject {
            put("query", QUERY)
            putJsonObject("variables") {
                put("page", page)
                put("sort", filters.sort.anilist)
                filters.country?.let { put("country", it) }
                filters.genre?.let { put("genre", it) }
                if (!allowAdult) put("adult", false)
                // A score from a handful of readers says little
                if (filters.sort == TopSort.SCORE) put("popularity", 3000)
            }
        }.toString().toRequestBody("application/json".toMediaType())
        val response = network.client.newCall(POST("https://graphql.anilist.co", body = body)).awaitSuccess()
        val pageObj = json.parseToJsonElement(response.body.string()).jsonObject["data"]?.jsonObject
            ?.get("Page")?.jsonObject ?: return emptyList<RatedTitle>() to false
        val hasMore = ((pageObj["pageInfo"] as? JsonObject)?.get("hasNextPage") as? JsonPrimitive)?.text() == "true"
        val media = pageObj["media"] as? JsonArray ?: return emptyList<RatedTitle>() to false
        val items = media.mapNotNull { node ->
            val item = node as? JsonObject ?: return@mapNotNull null
            val titles = item["title"] as? JsonObject
            val english = (titles?.get("english") as? JsonPrimitive)?.text()
            val romaji = (titles?.get("romaji") as? JsonPrimitive)?.text()
            val name = english ?: romaji ?: return@mapNotNull null
            val genres = (item["genres"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.text() }.orEmpty()
            if (!allowAdult && genres.any { it == "Hentai" }) return@mapNotNull null
            val score = (item["averageScore"] as? JsonPrimitive)?.text()?.toIntOrNull()
            if (score != null) {
                listOfNotNull(english, romaji).forEach { ToriiRating.remember(context, it, ToriiScore(score / 10.0, "AniList")) }
            }
            RatedTitle(
                id = (item["id"] as? JsonPrimitive)?.text()?.toIntOrNull() ?: return@mapNotNull null,
                title = name,
                searchTitle = english ?: romaji ?: name,
                cover = ((item["coverImage"] as? JsonObject)?.get("large") as? JsonPrimitive)?.text(),
                score = score,
                country = (item["countryOfOrigin"] as? JsonPrimitive)?.text(),
                chapters = (item["chapters"] as? JsonPrimitive)?.text()?.toIntOrNull(),
                status = (item["status"] as? JsonPrimitive)?.text(),
                genres = genres,
                inLibrary = listOfNotNull(english, romaji).any { ToriiRating.normalize(it) in libraryTitles },
            )
        }
        return items to hasMore
    }

    private fun JsonPrimitive.text(): String? = if (this is JsonNull) null else content.takeIf { it.isNotBlank() }

    companion object {
        private val QUERY = """
            query (${'$'}page: Int, ${'$'}sort: [MediaSort], ${'$'}country: CountryCode, ${'$'}genre: String,
                   ${'$'}adult: Boolean, ${'$'}popularity: Int) {
              Page(page: ${'$'}page, perPage: 30) {
                pageInfo { hasNextPage }
                media(type: MANGA, format_not: NOVEL, sort: ${'$'}sort, countryOfOrigin: ${'$'}country,
                      genre: ${'$'}genre, isAdult: ${'$'}adult, popularity_greater: ${'$'}popularity) {
                  id title { romaji english } coverImage { large } averageScore countryOfOrigin chapters status genres
                }
              }
            }
        """.trimIndent()
    }
}

private val COUNTRIES = listOf(null to "Todos", "JP" to "Mangá", "KR" to "Manhwa", "CN" to "Manhua")

private val GENRES = listOf(
    null to "Todos",
    "Action" to "Ação",
    "Adventure" to "Aventura",
    "Comedy" to "Comédia",
    "Drama" to "Drama",
    "Fantasy" to "Fantasia",
    "Romance" to "Romance",
    "Mystery" to "Mistério",
    "Psychological" to "Psicológico",
    "Horror" to "Terror",
    "Thriller" to "Suspense",
    "Supernatural" to "Sobrenatural",
    "Sci-Fi" to "Ficção científica",
    "Slice of Life" to "Cotidiano",
    "Sports" to "Esporte",
    "Mecha" to "Mecha",
    "Music" to "Música",
)

private val GENRE_PT = GENRES.mapNotNull { (key, label) -> key?.let { it to label } }.toMap()

private fun kindOf(country: String?) = when (country) {
    "JP" -> "Mangá"
    "KR" -> "Manhwa"
    "CN" -> "Manhua"
    "TW" -> "Manhua"
    else -> null
}

private fun statusOf(status: String?) = when (status) {
    "FINISHED" -> "Completo"
    "RELEASING" -> "Em andamento"
    "HIATUS" -> "Em hiato"
    "CANCELLED" -> "Cancelado"
    "NOT_YET_RELEASED" -> "Em breve"
    else -> null
}

@Composable
private fun TopRatedContent(
    state: TopRatedState,
    contentPadding: PaddingValues,
    onSort: (TopSort) -> Unit,
    onCountry: (String?) -> Unit,
    onGenre: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (RatedTitle) -> Unit,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, state.items.size) {
        if (nearEnd) onLoadMore()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "filters") {
            Column(
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ChipRow(TopSort.entries.map { it to it.label }, state.sort, onSort)
                ChipRow(COUNTRIES, state.country, onCountry)
                ChipRow(GENRES, state.genre, onGenre)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        itemsIndexed(state.items, key = { _, item -> item.id }) { index, item ->
            RatedRow(rank = index + 1, item = item, onClick = { onOpen(item) })
        }
        item(key = "footer") {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                when {
                    state.loading -> CircularProgressIndicator()
                    state.error -> TextButton(onClick = onRetry) { Text("Não carregou. Tentar de novo") }
                    !state.hasMore && state.items.isEmpty() -> Text(
                        text = "Nada encontrado com esses filtros",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> ChipRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun RatedRow(rank: Int, item: RatedTitle, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rank.toString(),
            fontFamily = ToriiDisplayFont,
            fontWeight = FontWeight.Bold,
            // Smaller from 100 on, so the number stays in one line and the covers stay aligned
            fontSize = when {
                rank <= 3 -> 26.sp
                rank < 100 -> 20.sp
                rank < 1000 -> 16.sp
                else -> 12.sp
            },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            color = if (rank <= 3) colors.gold else colors.onSurfaceVariant,
            modifier = Modifier.width(36.dp),
        )
        MangaCover.Book(data = item.cover, modifier = Modifier.width(64.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.title,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                item.score?.let {
                    Text(
                        text = "★ " + String.format(java.util.Locale("pt", "BR"), "%.1f", it / 10.0),
                        color = colors.gold,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    text = listOfNotNull(
                        kindOf(item.country),
                        item.chapters?.let { "$it caps" },
                        statusOf(item.status),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val genres = item.genres.mapNotNull { GENRE_PT[it] }.take(3)
            if (genres.isNotEmpty()) {
                Text(
                    text = genres.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.inLibrary) {
                Text(
                    text = "Na estante",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.gold,
                    modifier = Modifier
                        .border(1.dp, colors.primary)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
    }
}
