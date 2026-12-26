package eu.kanade.tachiyomi.ui.manga.join

import eu.kanade.domain.source.ToriiRemovedSources
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.manga.ToriiLinks
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import mihon.domain.manga.interactor.GetAlternativeTitles
import mihon.domain.source.interactor.UpdateMangaFromRemote
import mihon.feature.migration.list.search.SmartSourceSearchEngine
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.service.ChapterProgress
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

/**
 * Torii: looks for the manga in every source on its own, shows how far each one goes, and lets the user tick the
 * ones to follow. Those already joined come ticked.
 */
@AssistedInject
class JoinSourceViewModel(
    @Assisted val mangaId: Long,
    private val context: Context,
    private val getManga: GetManga,
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val getAlternativeTitles: GetAlternativeTitles,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): JoinSourceViewModel
    }

    @Immutable
    data class Candidate(
        val manga: Manga,
        val sourceName: String,
        val latest: Double?,
        val chapterCount: Int,
    )

    @Immutable
    data class State(
        val title: String = "",
        val ownSource: String = "",
        val ownLatest: Double? = null,
        val candidates: List<Candidate> = emptyList(),
        val selected: Set<Long> = emptySet(),
        val searched: Int = 0,
        val total: Int = 0,
        val done: Boolean = false,
        val saved: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val engine = SmartSourceSearchEngine(null)

    init {
        viewModelScope.launch(Dispatchers.IO) { searchAll() }
    }

    private suspend fun progressOf(id: Long): ChapterProgress =
        ChapterProgress.of(getChaptersByMangaId.await(id).map { it.chapterNumber })

    private fun add(candidate: Candidate) {
        _state.update { current ->
            val list = (current.candidates.filterNot { it.manga.id == candidate.manga.id } + candidate)
                .sortedWith(compareByDescending<Candidate> { it.latest ?: -1.0 }.thenByDescending { it.chapterCount })
            current.copy(candidates = list)
        }
    }

    /** Adds the joined manga found outside the automatic search, e.g. by name, ticked. */
    fun refreshLinked() {
        viewModelScope.launch(Dispatchers.IO) {
            val linked = ToriiLinks.get(context, mangaId)
            linked.filter { id -> _state.value.candidates.none { it.manga.id == id } }.forEach { id ->
                val joined = getManga.await(id) ?: return@forEach
                val progress = progressOf(id)
                add(Candidate(joined, sourceManager.getOrStub(joined.source).name, progress.latest, progress.chapterCount))
            }
            _state.update { it.copy(selected = it.selected + linked) }
        }
    }

    private suspend fun searchAll() {
        val manga = getManga.await(mangaId) ?: return
        val own = progressOf(mangaId)
        val linked = ToriiLinks.get(context, mangaId).toSet()
        _state.update {
            it.copy(
                title = manga.title,
                ownSource = sourceManager.getOrStub(manga.source).name,
                ownLatest = own.latest,
                selected = linked,
            )
        }
        refreshLinked()

        val languages = sourcePreferences.enabledLanguages.get()
        val disabled = sourcePreferences.disabledSources.get()
        val sources = sourceManager.getOnlineSources()
            .filter { it is CatalogueSource && it.lang in languages && "${it.id}" !in disabled && it.id != manga.source && it.id !in ToriiRemovedSources }
        _state.update { it.copy(total = sources.size) }

        val semaphore = Semaphore(5)
        kotlinx.coroutines.coroutineScope {
            // Other names of the manga, looked up only if a source doesn't find it by its title
            val alternatives = async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                runCatching { getAlternativeTitles.await(manga.title, manga) }.getOrDefault(emptyList())
            }
            sources.forEach { source ->
                launch {
                    semaphore.withPermit {
                        try {
                            var found = engine.regularSearch(source, manga.title)
                            if (found == null) {
                                for (title in alternatives.await()) {
                                    found = engine.regularSearch(source, title)
                                    if (found != null) break
                                }
                            }
                            if (found != null) {
                                val local = networkToLocalManga(found)
                                runCatching { updateMangaFromRemote(local, fetchChapters = true) }
                                val progress = progressOf(local.id)
                                if (progress.chapterCount > 0) {
                                    // Torii: not the novel, nor something numbered far beyond this title
                                    if (ChapterProgress.looksLikeNovel(local.title, manga.title)) return@withPermit
                                    if (!progress.plausibleNextTo(own.latest)) return@withPermit
                                    add(Candidate(local, source.name, progress.latest, progress.chapterCount))
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                        _state.update { it.copy(searched = it.searched + 1) }
                    }
                }
            }
        }
        _state.update { it.copy(done = true) }
    }

    fun toggle(id: Long) {
        _state.update { it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id) }
    }

    fun save() {
        val selected = _state.value.selected
        // Kept in the order of the list, the furthest first
        val ordered = _state.value.candidates.map { it.manga.id }.filter { it in selected }
        ToriiLinks.set(context, mangaId, ordered)
        _state.update { it.copy(saved = true) }
    }
}
