package eu.kanade.tachiyomi.data.library

import android.content.Context
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.presentation.manga.ToriiLinks
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import mihon.feature.migration.list.search.SmartSourceSearchEngine
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.ChapterProgress
import tachiyomi.domain.manga.model.Manga
import kotlin.time.Duration.Companion.seconds

/**
 * Torii: on the library update, a title whose joined source is further ahead (or whose own source blocks reading,
 * with a captcha or extra clicks) moves to a joined source that lets the chapters be read (as a migration:
 * read chapters, categories, tracking and the other joined sources go along). The chapters it didn't have before,
 * and the unread ones that were downloaded, are downloaded from the new source. They show as new chapters, like any
 * other update.
 */
object ToriiAheadSwitcher {

    data class Switch(val manga: Manga, val newChapters: List<Chapter>, val toDownload: List<Chapter>)

    // The library update and the daily check may run together
    private val running = Mutex()

    suspend fun run(context: Context, mangas: List<Manga>): List<Switch> = running.withLock { runAll(context, mangas) }

    private suspend fun runAll(context: Context, mangas: List<Manga>): List<Switch> {
        val graph: AppGraph = context.metroGraph()
        if (!graph.sourcePreferences.autoSwitchAhead.get()) return emptyList()
        ToriiAltSources.load(context)
        return mangas.distinctBy { it.id }.mapNotNull { manga ->
            val finding = ToriiAltSources.findings.value[manga.id]?.takeIf { !it.reserve }
            if (finding == null && ToriiLinks.get(context, manga.id).isEmpty()) return@mapNotNull null
            try {
                withTimeoutOrNull(180.seconds) {
                    val added = finding?.let { joinFinding(context, graph, manga, it) }
                    var switch: Switch? = null
                    try {
                        switch = check(context, graph, manga)
                    } finally {
                        // It only stays joined when the title really moved to it
                        if (switch == null && added != null) {
                            ToriiLinks.set(context, manga.id, ToriiLinks.get(context, manga.id) - added)
                        }
                    }
                    if (switch != null) ToriiAltSources.remove(context, manga.id)
                    switch
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Torii: couldn't move ${manga.title}" }
                null
            }
        }
    }

    /**
     * The daily check looks in every source, joined or not. The one it found ahead is joined here, so [check] can move
     * the title to it. Only with the same name: nobody confirms this one by hand. Returns what it joined, if anything.
     */
    private suspend fun joinFinding(context: Context, graph: AppGraph, manga: Manga, finding: AltFinding): Long? {
        val own = plausibleLatest(graph.getChaptersByMangaId.await(manga.id)) ?: -1.0
        if (own >= finding.latest) {
            ToriiAltSources.remove(context, manga.id)
            return null
        }
        val links = ToriiLinks.get(context, manga.id)
        if (links.any { graph.getMangaById.await(it)?.source == finding.sourceId }) return null
        val source = graph.sourceManager.get(finding.sourceId) ?: return null
        val hit = SmartSourceSearchEngine(null).regularSearch(source, manga.title) ?: return null
        if (!ToriiShelfNames.isKnown(context, manga)) ToriiShelfNames.lookUp(context, manga)
        val theirs = ToriiShelfNames.words(hit.title)
        if (ToriiShelfNames.known(context, manga).none { ToriiShelfNames.same(ToriiShelfNames.words(it), theirs) }) return null
        val joined = graph.networkToLocalManga(hit)
        // On the shelf on its own: it's the reader's choice to have both
        if (joined.favorite) return null
        ToriiLinks.add(context, manga.id, joined.id)
        return joined.id
    }

    private suspend fun check(context: Context, graph: AppGraph, original: Manga): Switch? {
        val current = graph.getMangaById.await(original.id)?.takeIf { it.favorite } ?: return null
        val currentChapters = graph.getChaptersByMangaId.await(current.id)
        val currentLatest = plausibleLatest(currentChapters) ?: -1.0

        // Is the source blocking (captcha, extra clicks)? Tested on its newest unread chapter not yet downloaded.
        val pending = currentChapters
            .filter { !it.read && it.chapterNumber >= 0 && it.chapterNumber <= currentLatest }
            .filterNot { graph.downloadManager.isChapterDownloaded(it.name, it.scanlator, it.url, current.title, current.source) }
            .maxByOrNull { it.chapterNumber }
        val blocked = pending != null && !readable(graph, current, pending)

        // The joined sources, furthest first, after checking each for new chapters
        val candidates = mutableListOf<Triple<Manga, Double, List<Chapter>>>()
        for (id in ToriiLinks.get(context, current.id)) {
            val joined = graph.getMangaById.await(id) ?: continue
            runCatching { graph.updateMangaFromRemote(joined, fetchChapters = true) }
            val chapters = graph.getChaptersByMangaId.await(id)
            val latest = plausibleLatest(chapters) ?: continue
            // Never the novel, nor a numbering far beyond this title
            if (ChapterProgress.looksLikeNovel(joined.title, current.title)) continue
            if (currentLatest >= 20 && latest > currentLatest * 1.5 + 30) continue
            candidates += Triple(joined, latest, chapters)
        }
        candidates.sortByDescending { it.second }

        // Ahead of this one; or, when this one blocks, at least with the blocked chapter. And it has to let us read:
        // a source that blocks too is skipped for the next one. With none, nothing changes.
        val need = if (blocked) pending!!.chapterNumber else currentLatest + 1.0
        val (target, targetLatest) = candidates
            .filter { it.second >= need }
            .firstOrNull { (joined, latest, chapters) ->
                val test = if (blocked && latest < currentLatest + 1.0) {
                    chapters.firstOrNull { it.chapterNumber == pending!!.chapterNumber }
                } else {
                    chapters.filter { it.chapterNumber in 0.0..latest }.maxByOrNull { it.chapterNumber }
                }
                test != null && readable(graph, joined, test)
            }
            ?.let { it.first to it.second }
            ?: return null
        if (blocked) logcat(LogPriority.INFO) { "Torii: ${current.title} blocked in its source, moving to ${target.title}" }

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
        val newChapters = chapters.filter { it.chapterNumber > currentLatest && it.chapterNumber <= targetLatest }
        // Blocked chapters of the old source come along too
        val blockedFrom = if (blocked) pending!!.chapterNumber else Double.MAX_VALUE
        // As many as "baixar os próximos" says: the next ones to read and the first of the new ones
        val amount = graph.downloadPreferences.autoDownloadWhileReading.get().takeIf { it > 0 } ?: Int.MAX_VALUE
        val inOrder = chapters.filter { it.chapterNumber in 0.0..targetLatest }
            .distinctBy { it.chapterNumber }
            .sortedBy { it.chapterNumber }
        val next = if (amount == Int.MAX_VALUE) emptyList() else inOrder.take(amount)
        val new = inOrder.filter { it.chapterNumber > currentLatest || it.chapterNumber >= blockedFrom }.take(amount)
        val toDownload = (inOrder.filter { it.chapterNumber in downloadedUnread } + next + new)
            .distinctBy { it.id }
            .sortedBy { it.chapterNumber }
        return Switch(moved, newChapters, toDownload)
    }

    /**
     * Can this chapter actually be read? Gets its pages and the first image, like a download would. A source that asks
     * for a captcha or extra clicks fails here.
     */
    private suspend fun readable(graph: AppGraph, manga: Manga, chapter: Chapter): Boolean {
        val source = graph.sourceManager.get(manga.source) as? HttpSource ?: return true
        return withTimeoutOrNull(45.seconds) {
            try {
                val pages = source.getPageList(chapter.toSChapter())
                val page = pages.firstOrNull() ?: return@withTimeoutOrNull false
                if (page.imageUrl.isNullOrBlank()) page.imageUrl = source.getImageUrl(page)
                source.getImage(page).use { response ->
                    response.isSuccessful && response.body.contentType()?.subtype != "html"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.INFO) { "Torii: ${source.name} didn't let ${chapter.name} be read: ${e.message}" }
                false
            }
        } ?: false
    }

    /**
     * The last chapter that looks real. Sources sometimes list an old chapter under a number ahead (e.g. "192" put up
     * before 190 and 191); a top chapter whose upload date is older than the chapters below it is left out.
     */
    fun plausibleLatest(chapters: List<Chapter>): Double? {
        val numbers = ChapterProgress.of(chapters.map { it.chapterNumber }).latest ?: return null
        val sorted = chapters.filter { it.chapterNumber in 0.0..numbers }.sortedByDescending { it.chapterNumber }
        val day = 24L * 60 * 60 * 1000
        for ((index, chapter) in sorted.withIndex()) {
            if (index >= 5) return chapter.chapterNumber
            val date = chapter.dateUpload?.toEpochMilliseconds()?.takeIf { it > 0 } ?: return chapter.chapterNumber
            val newestBelow = sorted.drop(index + 1)
                .filter { it.chapterNumber < chapter.chapterNumber }
                .mapNotNull { it.dateUpload?.toEpochMilliseconds()?.takeIf { d -> d > 0 } }
                .maxOrNull() ?: return chapter.chapterNumber
            if (date >= newestBelow - day) return chapter.chapterNumber
        }
        return sorted.lastOrNull()?.chapterNumber
    }
}
