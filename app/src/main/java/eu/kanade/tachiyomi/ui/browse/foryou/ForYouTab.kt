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
import androidx.compose.foundation.lazy.LazyRow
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
import eu.kanade.tachiyomi.data.library.ToriiShelfNames
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
                onSearch = { navigator.push(GlobalSearchScreen(it)) },
                onOpenManga = { navigator.push(MangaScreen(it, true)) },
            )
        },
    )
}

@Immutable
data class Recommendation(val title: String, val coverUrl: String?, val names: List<String> = listOf(title))

@Immutable
data class RecommendationGroup(val because: String, val items: List<Recommendation>)

@Immutable
data class PopularGroup(val sourceName: String, val items: List<Manga>)

@Immutable
data class ForYouState(
    val loading: Boolean = true,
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

            // Many titles in Portuguese aren't found on AniList, so more are tried to fill the groups
            val seeds = library
                .sortedByDescending { it.lastRead?.toEpochMilliseconds() ?: it.manga.favoriteAt?.toEpochMilliseconds() ?: 0L }
                .take(MAX_SEEDS)
                .map { it.manga.title }

            val groupsAsync = seeds.map { seed ->
                async {
                    val recs = fetchRecommendations(seed)
                    if (recs.isEmpty()) null else RecommendationGroup(seed, recs)
                }
            }
            val genreAsync = async {
                val recs = fetchByGenres(genres)
                if (recs.isEmpty()) null else RecommendationGroup(genres.take(2).joinToString(" e "), recs)
            }
            val popularAsync = async { fetchPopular(library.groupingBy { it.manga.source }.eachCount(), libraryTitles) }

            _state.value = ForYouState(
                loading = false,
                favoriteGenres = genres,
                groups = groupsAsync.awaitAll().filterNotNull().take(MAX_GROUPS),
                genreGroup = genreAsync.await(),
                popular = popularAsync.await(),
            ).withoutShelf(library.map { it.manga })

            // The other names of the shelf's titles are looked up once; suggestions of something already there go
            val missing = library.map { it.manga }.filterNot { ToriiShelfNames.isKnown(context, it) }
            for (batch in missing.chunked(3)) {
                batch.map { manga -> async(Dispatchers.IO) { ToriiShelfNames.lookUp(context, manga) } }.awaitAll()
                _state.value = _state.value.withoutShelf(library.map { it.manga })
            }
        }
    }

    /** Leaves out what is on the shelf, whatever the name it goes by. */
    private suspend fun ForYouState.withoutShelf(shelf: List<Manga>): ForYouState = withContext(Dispatchers.Default) {
        val mine = shelf.flatMap { ToriiShelfNames.known(context, it) }.map(ToriiShelfNames::words).distinct()
        fun onShelf(names: List<String>) = names.any { name ->
            val words = ToriiShelfNames.words(name)
            mine.any { ToriiShelfNames.same(it, words) }
        }
        fun RecommendationGroup.fresh() = copy(items = items.filterNot { onShelf(it.names) }).takeIf { it.items.isNotEmpty() }
        copy(
            groups = groups.mapNotNull { it.fresh() },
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

    private suspend fun fetchRecommendations(title: String): List<Recommendation> = withContext(Dispatchers.IO) {
        try {
            val body = buildJsonObject {
                put("query", ANILIST_QUERY)
                putJsonObject("variables") { put("search", title) }
            }.toString().toRequestBody("application/json".toMediaType())
            val response = network.client.newCall(POST("https://graphql.anilist.co", body = body)).awaitSuccess()
            val root = json.parseToJsonElement(response.body.string()).jsonObject
            val nodes = root["data"]?.jsonObject
                ?.get("Media")?.let { it as? JsonObject }
                ?.get("recommendations")?.jsonObject
                ?.get("nodes")?.jsonArray ?: JsonArray(emptyList())
            nodes.mapNotNull { node ->
                val media = node.jsonObject["mediaRecommendation"] as? JsonObject ?: return@mapNotNull null
                val titles = media["title"]?.jsonObject
                val name = titles?.get("english")?.jsonPrimitive?.contentOrNullSafe()
                    ?: titles?.get("romaji")?.jsonPrimitive?.contentOrNullSafe()
                    ?: return@mapNotNull null
                val cover = media["coverImage"]?.jsonObject?.get("large")?.jsonPrimitive?.contentOrNullSafe()
                val isAdult = media["isAdult"]?.jsonPrimitive?.contentOrNullSafe() == "true"
                val genres = media["genres"]?.let { it as? JsonArray }
                    ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullSafe() }
                if (!allowAdult && (isAdult || looksAdult(genres))) return@mapNotNull null
                Recommendation(name, cover, namesOf(media))
            }.distinctBy { it.title.lowercase() }.take(10)
        } catch (_: Exception) {
            emptyList()
        }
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
        private const val MAX_SEEDS = 8
        private const val MAX_GROUPS = 3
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

        private val ANILIST_QUERY = """
            query (${'$'}search: String) {
              Media(search: ${'$'}search, type: MANGA) {
                recommendations(sort: RATING_DESC, perPage: 12) {
                  nodes { mediaRecommendation { title { romaji english } synonyms coverImage { large } isAdult genres } }
                }
              }
            }
        """.trimIndent()
    }
}

@Composable
private fun ForYouContent(
    state: ForYouState,
    contentPadding: PaddingValues,
    onSearch: (String) -> Unit,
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
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                )
            }
        }
        state.groups.forEach { group ->
            item { Header("Porque você lê ${group.because}") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(group.items, key = { it.title }) { rec ->
                        CoverItem(cover = rec.coverUrl, title = rec.title) { onSearch(rec.title) }
                    }
                }
            }
        }
        state.genreGroup?.let { group ->
            item { Header("Destaques em ${group.because}") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(group.items, key = { it.title }) { rec ->
                        CoverItem(cover = rec.coverUrl, title = rec.title) { onSearch(rec.title) }
                    }
                }
            }
        }
        state.popular.forEach { group ->
            item { Header("Em alta em ${group.sourceName}") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(group.items, key = { it.id }) { manga ->
                        CoverItem(cover = manga.asMangaCover(), title = manga.title) { onOpenManga(manga.id) }
                    }
                }
            }
        }
        if (empty) {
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
        fontSize = 18.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun CoverItem(cover: Any?, title: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .clickable(onClick = onClick),
    ) {
        MangaCover.Book(data = cover, modifier = Modifier.fillMaxWidth())
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
