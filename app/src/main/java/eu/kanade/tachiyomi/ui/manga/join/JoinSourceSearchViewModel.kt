package eu.kanade.tachiyomi.ui.manga.join

import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SourceFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.domain.manga.interactor.GetAlternativeTitles
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal

/**
 * Torii: searches the title of a manga of the shelf in the other sources, to join one of them to it. The joined
 * source then lends the chapters the manga's own source doesn't have yet.
 */
@AssistedInject
class JoinSourceSearchViewModel(
    @Assisted val mangaId: Long,
    sourcePreferences: SourcePreferences,
    extensionManager: ExtensionManager,
    networkToLocalManga: NetworkToLocalManga,
    private val getManga: GetManga,
    preferences: SourcePreferences,
    private val sourceManager: SourceManager,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    getAlternativeTitles: GetAlternativeTitles,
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
        fun create(mangaId: Long): JoinSourceSearchViewModel
    }

    sealed interface JoinState {
        data object Idle : JoinState
        data class Confirm(val target: Manga, val sourceName: String) : JoinState
        data object Joining : JoinState
        data class Done(val target: Manga) : JoinState
    }

    private val _joinState = MutableStateFlow<JoinState>(JoinState.Idle)
    val joinState: StateFlow<JoinState> = _joinState.asStateFlow()

    init {
        viewModelScope.launch {
            val manga = getManga.await(mangaId) ?: return@launch
            updateState { it.copy(from = manga, searchQuery = manga.title) }
            search()
        }
    }

    // The manga's own source and the local one have nothing to lend
    override suspend fun getEnabledSources(): List<Source> {
        val own = state.value.from?.source
        return super.getEnabledSources().filterNot { it.isLocal() || it.id == own }
    }

    fun pick(target: Manga) {
        viewModelScope.launch {
            val name = sourceManager.get(target.source)?.name.orEmpty()
            _joinState.value = JoinState.Confirm(target, name)
        }
    }

    fun dismiss() {
        _joinState.value = JoinState.Idle
    }

    /** Fetches the chapters of [target] so they can be shown right away; the link itself is kept by the screen. */
    fun join(target: Manga) {
        _joinState.value = JoinState.Joining
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { updateMangaFromRemote(target, fetchDetails = true, fetchChapters = true) }
            }
            _joinState.value = JoinState.Done(target)
        }
    }
}
