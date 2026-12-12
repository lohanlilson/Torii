package eu.kanade.tachiyomi.ui.manga.cover

import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SourceFilter
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.domain.manga.interactor.GetAlternativeTitles
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal

/**
 * Searches the title of a library manga in other sources, so that a newer or sharper cover from one of them can be
 * set as its cover.
 */
@AssistedInject
class CoverSearchViewModel(
    @Assisted val mangaId: Long,
    sourcePreferences: SourcePreferences,
    extensionManager: ExtensionManager,
    networkToLocalManga: NetworkToLocalManga,
    private val getManga: GetManga,
    preferences: SourcePreferences,
    getAlternativeTitles: GetAlternativeTitles,
    private val sourceManager: SourceManager,
    private val coverCache: CoverCache,
    private val updateManga: UpdateManga,
    private val network: NetworkHelper,
) : SearchViewModel(
    initialState = State(sourceFilter = SourceFilter.All),
    sourcePreferences = sourcePreferences,
    sourceManager = sourceManager,
    extensionManager = extensionManager,
    networkToLocalManga = networkToLocalManga,
    getManga = getManga,
    preferences = preferences,
    getAlternativeTitles = getAlternativeTitles,
) {
    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): CoverSearchViewModel
    }

    private val _coverState = MutableStateFlow<CoverState>(CoverState.Idle)
    val coverState: StateFlow<CoverState> = _coverState.asStateFlow()

    init {
        viewModelScope.launch {
            val manga = getManga.await(mangaId) ?: return@launch
            updateState { it.copy(from = manga, searchQuery = manga.title) }
            search()
        }
    }

    // The local source has no covers to download
    override suspend fun getEnabledSources(): List<Source> = super.getEnabledSources().filterNot { it.isLocal() }

    fun pickCover(target: Manga) {
        viewModelScope.launch {
            val sourceName = sourceManager.get(target.source)?.name.orEmpty()
            _coverState.value = CoverState.Confirm(target, sourceName)
        }
    }

    fun dismiss() {
        _coverState.value = CoverState.Idle
    }

    /**
     * Sets the cover of [target] as the custom cover of this manga. The details of [target] are fetched first, since a
     * source often shows a smaller picture in its search results than on the manga page.
     */
    fun useCover(target: Manga) {
        val manga = state.value.from ?: return
        _coverState.value = CoverState.Saving
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val source = sourceManager.get(target.source)
                    val detailsUrl = runCatching {
                        source?.getMangaUpdate(
                            manga = target.toSManga(),
                            chapters = emptyList(),
                            fetchDetails = true,
                            fetchChapters = false,
                        )?.manga?.thumbnail_url
                    }.getOrNull()
                    val urls = listOfNotNull(detailsUrl, target.thumbnailUrl)
                        .filter { it.isNotBlank() }
                        .distinct()
                    if (urls.isEmpty()) throw IOException("No cover")

                    val httpSource = source as? HttpSource
                    val client = httpSource?.client ?: network.client
                    var lastError: Throwable? = null
                    for (url in urls) {
                        try {
                            val request = if (httpSource != null) GET(url, httpSource.headers) else GET(url)
                            client.newCall(request).await().use { response ->
                                if (!response.isSuccessful) throw IOException(response.message)
                                response.body.byteStream().use { coverCache.setCustomCoverToCache(manga, it) }
                            }
                            updateManga.awaitUpdateCoverLastModified(manga.id)
                            return@withContext
                        } catch (e: Exception) {
                            lastError = e
                        }
                    }
                    throw lastError ?: IOException("No cover")
                }
            }
            result.exceptionOrNull()?.let { logcat(LogPriority.ERROR, it) }
            _coverState.update { if (result.isSuccess) CoverState.Done else CoverState.Failed(target) }
        }
    }

    sealed interface CoverState {
        data object Idle : CoverState
        data class Confirm(val target: Manga, val sourceName: String) : CoverState
        data object Saving : CoverState
        data object Done : CoverState
        data class Failed(val target: Manga) : CoverState
    }
}
