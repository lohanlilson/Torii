package eu.kanade.tachiyomi.data.library

import android.content.Context
import eu.kanade.presentation.manga.ToriiLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.ChapterProgress
import tachiyomi.domain.manga.model.Manga
import kotlin.time.Duration.Companion.seconds

/**
 * Torii: on the library update, a title whose joined source is further ahead moves to that source (as a migration:
 * read chapters, categories, tracking and the other joined sources go along). The chapters it didn't have before,
 * and the unread ones that were downloaded, are downloaded from the new source. They show as new chapters, like any
 * other update.
 */
object ToriiAheadSwitcher {

    data class Switch(val manga: Manga, val newChapters: List<Chapter>, val toDownload: List<Chapter>)

    suspend fun run(context: Context, mangas: List<Manga>): List<Switch> {
        val graph: AppGraph = context.metroGraph()
        if (!graph.sourcePreferences.autoSwitchAhead.get()) return emptyList()
        return mangas.mapNotNull { manga ->
            if (ToriiLinks.get(context, manga.id).isEmpty()) return@mapNotNull null
            try {
                withTimeoutOrNull(180.seconds) { check(context, graph, manga) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Torii: couldn't move ${manga.title}" }
                null
            }
        }
    }

    private suspend fun check(context: Context, graph: AppGraph, original: Manga): Switch? {
        val current = graph.getMangaById.await(original.id)?.takeIf { it.favorite } ?: return null
        val currentChapters = graph.getChaptersByMangaId.await(current.id)
        val currentLatest = ChapterProgress.of(currentChapters.map { it.chapterNumber }).latest ?: -1.0

        // The furthest joined source, after checking each for new chapters
        var best: Pair<Manga, Double>? = null
        for (id in ToriiLinks.get(context, current.id)) {
            val joined = graph.getMangaById.await(id) ?: continue
            runCatching { graph.updateMangaFromRemote(joined, fetchChapters = true) }
            val latest = ChapterProgress.of(graph.getChaptersByMangaId.await(id).map { it.chapterNumber }).latest
                ?: continue
            if (latest > (best?.second ?: currentLatest)) best = joined to latest
        }
        val (target, targetLatest) = best ?: return null
        if (targetLatest < currentLatest + 1.0) return null

        // Unread chapters downloaded in the old source get downloaded again in the new one
        val downloadedUnread = currentChapters
            .filter { !it.read && it.chapterNumber >= 0 }
            .filter {
                graph.downloadManager.isChapterDownloaded(it.name, it.scanlator, it.url, current.title, current.source)
            }
            .map { it.chapterNumber }
            .toSet()

        graph.migrateMangaUseCase(current, target, replace = true)

        val moved = graph.getMangaById.await(target.id)?.takeIf { it.favorite } ?: return null
        val chapters = graph.getChaptersByMangaId.await(moved.id).filter { !it.read }
        val newChapters = chapters.filter { it.chapterNumber > currentLatest }
        val toDownload = chapters
            .filter { it.chapterNumber > currentLatest || it.chapterNumber in downloadedUnread }
            .distinctBy { it.chapterNumber }
        return Switch(moved, newChapters, toDownload)
    }
}
