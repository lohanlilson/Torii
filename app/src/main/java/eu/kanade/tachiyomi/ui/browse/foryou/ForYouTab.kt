package eu.kanade.tachiyomi.ui.browse.foryou

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.manga.components.MangaCover
import cafe.adriel.voyager.core.screen.Screen
import eu.kanade.tachiyomi.data.library.ToriiPortugueseNames
import eu.kanade.tachiyomi.data.library.ToriiRecommendations
import eu.kanade.tachiyomi.data.library.ToriiShelfNames
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mihon.domain.manga.model.toDomainManga
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.theme.ToriiDisplayFont
import tachiyomi.presentation.core.components.ToriiShelfGap
import tachiyomi.presentation.core.components.ToriiShelfRow

/**
 * Torii: aba "Para você" do Explorar, montada a partir do que o usuário lê.
 * - "Porque você lê X": recomendações do AniList para os títulos lidos por último.
 * - "Destaques em <gêneros>": os mais bem avaliados do AniList nos gêneros favoritos.
 * - "Em alta em <fonte>": populares de várias fontes, primeiro as com mais títulos na estante.
 */
@Composable
fun Screen.forYouTab(): TabContent {
    val navigator = LocalNavigator.currentOrThrow
    val viewModel = metroViewModel<ForYouViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }

    return TabContent(
        titleRes = MR.strings.torii_for_you,
        content = { contentPadding, _ ->
            ForYouContent(
                state = state,
                contentPadding = contentPadding,
                onSearch = { navigator.push(GlobalSearchScreen(it.shown, otherNames = it.searchNames())) },
                onOpenManga = { navigator.push(MangaScreen(it, true)) },
            )
        },
    )
}

@Immutable
data class Recommendation(
    val title: String,
    val coverUrl: String?,
    val names: List<String> = listOf(title),
    val portuguese: String? = null,
) {
    /** The name on the screen. [title] stays as AniList has it. */
    val shown: String get() = portuguese ?: title

    /** The other names to search with, since each source may use a different one. */
    fun searchNames(): ArrayList<String> =
        (listOf(title) + names).filter { name -> name != shown && name.any { it in 'a'..'z' } }.distinct().take(4)
            .toCollection(ArrayList())
}

@Immutable
data class RecommendationGroup(val because: String, val items: List<Recommendation>)

@Immutable
data class PopularGroup(val sourceName: String, val items: List<Manga>)

@Immutable
data class ForYouState(
    val loading: Boolean = true,
    val searching: Boolean = true,
    val favoriteGenres: List<String> = emptyList(),
    val groups: List<RecommendationGroup> = emptyList(),
    val genreGroup: RecommendationGroup? = null,
    val popular: List<PopularGroup> = emptyList(),
)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ForYouViewModel(
    private val getLibraryManga: GetLibraryManga,
    private val sourceManager: SourceManager,
    private val networkToLocalManga: NetworkToLocalManga,
    private val network: NetworkHelper,
    private val json: Json,
    private val sourcePreferences: eu.kanade.domain.source.service.SourcePreferences,
    private val extensionManager: eu.kanade.tachiyomi.extension.ExtensionManager,
    private val context: android.content.Context,
) : ViewModel() {

    private val allowAdult: Boolean
        get() = mihon.domain.extension.model.ContentWarning.NSFW in sourcePreferences.enabledContentWarnings.get()

    private fun looksAdult(genres: List<String>?, title: String = ""): Boolean {
        val text = (genres.orEmpty() + title).joinToString(" ").lowercase()
        return ADULT_KEYWORDS.any { it in text }
    }

    private val _state = MutableStateFlow(ForYouState())
    val state: StateFlow<ForYouState> = _state.asStateFlow()

    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            val library = runCatching { getLibraryManga.await() }.getOrDefault(emptyList())
            val libraryTitles = library.map { it.manga.title.lowercase() }.toSet()

            val genres = library
                .flatMap { it.manga.genre.orEmpty() }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .groupingBy { it.lowercase() }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(4)
                .mapNotNull { entry ->
                    library.flatMap { it.manga.genre.orEmpty() }
                        .firstOrNull { it.trim().lowercase() == entry.key }
                        ?.trim()
                }

            val shelf = library.map { it.manga }
            _state.value = ForYouState(favoriteGenres = genres)

            // Each part shows up as soon as it's ready
            val highlights = launch {
                val recs = fetchByGenres(genres)
                if (recs.isNotEmpty()) {
                    show(shelf) { it.copy(genreGroup = RecommendationGroup(genres.take(2).joinToString(" e "), recs)) }
                    namesInPortuguese(shelf)
                }
            }
            val popular = launch {
                val groups = fetchPopular(library.groupingBy { it.manga.source }.eachCount(), libraryTitles)
                show(shelf) { it.copy(popular = groups) }
            }

            val seeds = library
                .sortedByDescending { it.lastRead?.toEpochMilliseconds() ?: it.manga.favoriteAt?.toEpochMilliseconds() ?: 0L }
                .take(MAX_SEEDS)
                .map { it.manga }
            findGroups(seeds, shelf)
            highlights.join()
            popular.join()
            show(shelf) { it.copy(searching = false) }
            launch { namesInPortuguese(shelf) }

            // The other names of the shelf's titles are looked up once; suggestions of something already there go
            val missing = shelf.filterNot { ToriiShelfNames.isKnown(context, it) }
            for (batch in missing.chunked(3)) {
                batch.map { manga -> async(Dispatchers.IO) { ToriiShelfNames.lookUp(context, manga) } }.awaitAll()
                show(shelf) { it }
            }
        }
    }

    /** Goes through the last read titles until [MAX_GROUPS] of them have suggestions to show. */
    private suspend fun findGroups(seeds: List<Manga>, shelf: List<Manga>) {
        val found = mutableListOf<RecommendationGroup>()
        var pauses = 0
        var failures = 0
        for (manga in seeds) {
            if (_state.value.groups.size >= MAX_GROUPS || failures >= 3) break
            var items = ToriiRecommendations.cached(context, manga)
            while (items == null) {
                try {
                    if (!ToriiShelfNames.isKnown(context, manga)) {
                        withContext(Dispatchers.IO) { ToriiShelfNames.lookUp(context, manga) }
                    }
                    items = ToriiRecommendations.find(context, manga)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: ToriiRecommendations.Busy) {
                    if (++pauses > MAX_PAUSES) return
                    delay(61_000L)
                } catch (_: Exception) {
                    failures++
                    break
                }
            }
            val fresh = items.orEmpty()
                .filter { allowAdult || !(it.adult || looksAdult(it.genres)) }
                .map { Recommendation(it.title, it.cover, it.names) }
            if (fresh.isEmpty()) continue
            found += RecommendationGroup(manga.title, fresh)
            show(shelf) { it.copy(groups = found.toList()) }
            viewModelScope.launch { namesInPortuguese(shelf) }
        }
    }

    private val naming = Mutex()

    /** Changes the names on the screen to Portuguese, one row's worth at a time. */
    private suspend fun namesInPortuguese(shelf: List<Manga>) = naming.withLock {
        val shown = with(_state.value) { groups.flatMap { it.items } + genreGroup?.items.orEmpty() }
        val pending = shown.filter { it.portuguese == null }.distinctBy { it.title }
        for (row in pending.chunked(MAX_ITEMS)) {
            ToriiPortugueseNames.find(context, row.associate { it.title to it.names })
            show(shelf) { it }
        }
    }

    private val showing = Mutex()

    private suspend fun show(shelf: List<Manga>, change: (ForYouState) -> ForYouState) = showing.withLock {
        val next = change(_state.value).withoutShelf(shelf)
        _state.value = next.copy(
            loading = next.loading && next.searching && next.groups.isEmpty() && next.genreGroup == null && next.popular.isEmpty(),
        )
    }

    /** Leaves out what is on the shelf, whatever the name it goes by. */
    private suspend fun ForYouState.withoutShelf(shelf: List<Manga>): ForYouState = withContext(Dispatchers.Default) {
        val mine = shelf.flatMap { ToriiShelfNames.known(context, it) }.map(ToriiShelfNames::words).distinct()
        fun onShelf(names: List<String>) = names.any { name ->
            val words = ToriiShelfNames.words(name)
            mine.any { ToriiShelfNames.same(it, words) }
        }
        fun RecommendationGroup.fresh() = copy(
            items = items.map { it.copy(portuguese = ToriiPortugueseNames.known(context, it.title)) }
                .filterNot { onShelf(it.names + it.shown) },
        ).takeIf { it.items.isNotEmpty() }
        // A title suggested by one row isn't repeated in the next ones
        val seen = mutableSetOf<String>()
        fun RecommendationGroup.unseen() = copy(items = items.filter { it.title.lowercase() !in seen }.take(MAX_ITEMS))
            .takeIf { it.items.size >= MIN_ITEMS }
            ?.also { group -> group.items.forEach { seen += it.title.lowercase() } }
        copy(
            groups = groups.mapNotNull { it.fresh()?.unseen() }.take(MAX_GROUPS),
            genreGroup = genreGroup?.fresh(),
            popular = popular.map { group -> group.copy(items = group.items.filterNot { onShelf(listOf(it.title)) }) }
                .filter { it.items.isNotEmpty() },
        )
    }

    /** Every name AniList has for a title. */
    private fun namesOf(media: JsonObject): List<String> {
        val titles = (media["title"] as? JsonObject)?.values.orEmpty()
        val synonyms = (media["synonyms"] as? JsonArray).orEmpty()
        return (titles + synonyms).mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullSafe() }
    }

    /**
     * Popular titles from several sources: first the ones with the most titles on the shelf, then the other installed
     * sources, until [MAX_POPULAR_SOURCES] answer. A title shown in one row or already on the shelf is left out.
     */
    private suspend fun fetchPopular(
        countBySource: Map<Long, Int>,
        libraryTitles: Set<String>,
    ): List<PopularGroup> = withContext(Dispatchers.IO) {
        val loaded = runCatching { extensionManager.getLoadedExtensions() }.getOrDefault(emptyList())
        val enabledLanguages = sourcePreferences.enabledLanguages.get()
        val disabled = sourcePreferences.disabledSources.get()
        val shelfSources = countBySource.entries.sortedByDescending { it.value }.map { it.key }
        val otherSources = loaded.flatMap { it.sources }
            .filter { it.lang in enabledLanguages && "${it.id}" !in disabled }
            .map { it.id }
        val candidates = (shelfSources + otherSources).distinct()
            .mapNotNull { sourceManager.get(it) as? CatalogueSource }
            .filter { source ->
                val warning = loaded.find { ext -> ext.sources.any { it.id == source.id } }?.contentWarning
                allowAdult || warning != mihon.domain.extension.model.ContentWarning.NSFW
            }

        val seen = libraryTitles.toMutableSet()
        val groups = mutableListOf<PopularGroup>()
        // A few sources at a time, so slow or broken ones don't hold the tab
        for (batch in candidates.chunked(MAX_POPULAR_SOURCES)) {
            val pages = batch.map { source ->
                async {
                    runCatching {
                        source to source.getPopularManga(1).mangas
                            .filter { allowAdult || !looksAdult(it.genre?.split(",")?.map(String::trim), it.title) }
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
            for ((source, mangas) in pages) {
                if (groups.size >= MAX_POPULAR_SOURCES) break
                val fresh = mangas.filter { seen.add(it.title.lowercase()) }.take(15)
                if (fresh.isEmpty()) continue
                val local = runCatching { networkToLocalManga(fresh.map { it.toDomainManga(source.id) }) }
                    .getOrDefault(emptyList())
                if (local.isNotEmpty()) groups += PopularGroup(source.name, local)
            }
            if (groups.size >= MAX_POPULAR_SOURCES) break
        }
        groups
    }

    /**
     * The best rated titles on AniList in the favorite genres. "Manhwa", "Manhua" and "Mangá" pick the country instead
     * of a genre.
     */
    private suspend fun fetchByGenres(favorites: List<String>): List<Recommendation> = withContext(Dispatchers.IO) {
        val keys = favorites.map { it.lowercase() }
        val anilistGenres = keys.mapNotNull { GENRE_MAP[it] }.distinct().take(2)
        val country = keys.firstNotNullOfOrNull { COUNTRY_MAP[it] }
        if (anilistGenres.isEmpty() && country == null) return@withContext emptyList()
        try {
            val body = buildJsonObject {
                put("query", ANILIST_GENRE_QUERY)
                putJsonObject("variables") {
                    put("genres", JsonArray(anilistGenres.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                    if (country != null) put("country", country)
                    // Left out when +18 is on, so both kinds come
                    if (!allowAdult) put("adult", false)
                }
            }.toString().toRequestBody("application/json".toMediaType())
            val response = network.client.newCall(POST("https://graphql.anilist.co", body = body)).awaitSuccess()
            val root = json.parseToJsonElement(response.body.string()).jsonObject
            val media = root["data"]?.jsonObject
                ?.get("Page")?.jsonObject
                ?.get("media")?.jsonArray ?: JsonArray(emptyList())
            media.mapNotNull { node ->
                val item = node as? JsonObject ?: return@mapNotNull null
                val titles = item["title"]?.jsonObject
                val name = titles?.get("english")?.jsonPrimitive?.contentOrNullSafe()
                    ?: titles?.get("romaji")?.jsonPrimitive?.contentOrNullSafe()
                    ?: return@mapNotNull null
                val cover = item["coverImage"]?.jsonObject?.get("large")?.jsonPrimitive?.contentOrNullSafe()
                val genres = item["genres"]?.let { it as? JsonArray }
                    ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullSafe() }
                if (!allowAdult && looksAdult(genres)) return@mapNotNull null
                Recommendation(name, cover, namesOf(item))
            }.distinctBy { it.title.lowercase() }.take(15)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
        if (this is kotlinx.serialization.json.JsonNull) null else content.takeIf { it.isNotBlank() }

    companion object {
        private const val MAX_SEEDS = 30
        private const val MAX_GROUPS = 6
        private const val MIN_ITEMS = 3
        private const val MAX_ITEMS = 12
        private const val MAX_PAUSES = 3
        private const val MAX_POPULAR_SOURCES = 4

        private val GENRE_MAP = mapOf(
            "ação" to "Action", "acao" to "Action", "action" to "Action",
            "aventura" to "Adventure", "adventure" to "Adventure",
            "comédia" to "Comedy", "comedia" to "Comedy", "comedy" to "Comedy",
            "drama" to "Drama",
            "fantasia" to "Fantasy", "fantasy" to "Fantasy",
            "terror" to "Horror", "horror" to "Horror",
            "mistério" to "Mystery", "misterio" to "Mystery", "mystery" to "Mystery",
            "psicológico" to "Psychological", "psicologico" to "Psychological", "psychological" to "Psychological",
            "romance" to "Romance",
            "ficção científica" to "Sci-Fi", "ficcao cientifica" to "Sci-Fi", "sci-fi" to "Sci-Fi",
            "slice of life" to "Slice of Life", "cotidiano" to "Slice of Life",
            "esporte" to "Sports", "esportes" to "Sports", "sports" to "Sports",
            "sobrenatural" to "Supernatural", "supernatural" to "Supernatural",
            "suspense" to "Thriller", "thriller" to "Thriller",
            "mecha" to "Mecha",
            "música" to "Music", "musica" to "Music", "music" to "Music",
        )

        private val COUNTRY_MAP = mapOf(
            "manhwa" to "KR", "webtoon" to "KR",
            "manhua" to "CN",
            "mangá" to "JP", "manga" to "JP",
        )

        private val ANILIST_GENRE_QUERY = """
            query (${'$'}genres: [String], ${'$'}country: CountryCode, ${'$'}adult: Boolean) {
              Page(perPage: 20) {
                media(type: MANGA, genre_in: ${'$'}genres, countryOfOrigin: ${'$'}country, isAdult: ${'$'}adult,
                      sort: [TRENDING_DESC, SCORE_DESC]) {
                  title { romaji english } synonyms coverImage { large } genres
                }
              }
            }
        """.trimIndent()

        private val ADULT_KEYWORDS = listOf("hentai", "smut", "adult", "adulto", "+18", "18+", "pornô", "porn", "erótico", "erotico")
    }
}

@Composable
private fun ForYouContent(
    state: ForYouState,
    contentPadding: PaddingValues,
    onSearch: (Recommendation) -> Unit,
    onOpenManga: (Long) -> Unit,
) {
    if (state.loading) {
        Box(Modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val empty = state.groups.isEmpty() && state.genreGroup == null && state.popular.isEmpty()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        if (state.favoriteGenres.isNotEmpty()) {
            item {
                Text(
                    text = "Você curte " + state.favoriteGenres.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp),
                )
            }
        }
        state.groups.forEach { group ->
            item { Header("Porque você lê ${group.because}") }
            item {
                ToriiShelfRow(coverWidth = 108.dp) {
                    items(group.items, key = { it.title }) { rec ->
                        CoverItem(cover = rec.coverUrl, title = rec.shown) { onSearch(rec) }
                    }
                }
            }
        }
        state.genreGroup?.let { group ->
            item { Header("Destaques em ${group.because}") }
            item {
                ToriiShelfRow(coverWidth = 108.dp) {
                    items(group.items, key = { it.title }) { rec ->
                        CoverItem(cover = rec.coverUrl, title = rec.shown) { onSearch(rec) }
                    }
                }
            }
        }
        state.popular.forEach { group ->
            item { Header("Em alta em ${group.sourceName}") }
            item {
                ToriiShelfRow(coverWidth = 108.dp) {
                    items(group.items, key = { it.id }) { manga ->
                        CoverItem(cover = manga.asMangaCover(), title = manga.title) { onOpenManga(manga.id) }
                    }
                }
            }
        }
        if (state.searching) {
            item {
                Text(
                    text = "Procurando mais sugestões…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                )
            }
        } else if (empty) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Leia alguns títulos para receber sugestões",
                        fontFamily = ToriiDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = "As sugestões aparecem aqui conforme você adiciona títulos à estante e lê. " +
                            "Enquanto isso, use as abas Fontes e Extensões.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text = text,
        fontFamily = ToriiDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
    )
}

@Composable
private fun CoverItem(cover: Any?, title: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(108.dp)
            .clickable(onClick = onClick),
    ) {
        MangaCover.Book(data = cover, modifier = Modifier.fillMaxWidth())
        ToriiShelfGap()
        Text(
            text = title,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
