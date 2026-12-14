package eu.kanade.tachiyomi.ui.manga

import android.content.Context
import eu.kanade.presentation.manga.ExtraChapter
import eu.kanade.presentation.manga.ToriiLinks
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.util.system.logcat

/**
 * Torii: gathers the sources joined to a manga, the chapters they have ahead of the manga's own source, and marks
 * as read on each side the chapters already read on the other.
 */
object ToriiJoinedLoader {

    data class Joined(val sources: List<String>, val extras: List<ExtraChapter>)

    val EMPTY = Joined(emptyList(), emptyList())

    suspend fun load(context: Context, mangaId: Long, refreshRemote: Boolean): Joined {
        val links = ToriiLinks.get(context, mangaId)
        if (links.isEmpty()) return EMPTY
        val graph = context.appGraph
        return try {
            val primary = graph.getChaptersByMangaId.await(mangaId).filter { it.chapterNumber >= 0 }
            val primaryRead = primary.filter { it.read }.map { it.chapterNumber }.toSet()
            val maxPrimary = eu.kanade.tachiyomi.data.library.ToriiAheadSwitcher.plausibleLatest(primary) ?: -1.0
            val sources = mutableListOf<String>()
            val extras = linkedMapOf<Double, ExtraChapter>()
            for (id in links) {
                val joined = graph.getMangaById.await(id) ?: continue
                if (refreshRemote) {
                    runCatching { graph.updateMangaFromRemote(joined, fetchChapters = true) }
                }
                val sourceName = graph.sourceManager.getOrStub(joined.source).name
                sources += sourceName
                val chapters = graph.getChaptersByMangaId.await(id).filter { it.chapterNumber >= 0 }
                val joinedRead = chapters.filter { it.read }.map { it.chapterNumber }.toSet()

                // What was read in one source is read in the other
                primary.filter { !it.read && it.chapterNumber in joinedRead }
                    .takeIf { it.isNotEmpty() }
                    ?.let { graph.setReadStatus.await(true, *it.toTypedArray()) }
                chapters.filter { !it.read && it.chapterNumber in primaryRead }
                    .takeIf { it.isNotEmpty() }
                    ?.let { graph.setReadStatus.await(true, *it.toTypedArray()) }

                val plausible = eu.kanade.tachiyomi.data.library.ToriiAheadSwitcher.plausibleLatest(chapters) ?: -1.0
                chapters.filter { it.chapterNumber > maxPrimary && it.chapterNumber <= plausible }
                    .forEach { chapter ->
                        extras.getOrPut(chapter.chapterNumber) {
                            ExtraChapter(
                                mangaId = id,
                                chapterId = chapter.id,
                                number = chapter.chapterNumber,
                                name = chapter.name,
                                sourceName = sourceName,
                                read = chapter.read,
                            )
                        }
                    }
            }
            Joined(sources, extras.values.sortedByDescending { it.number })
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            EMPTY
        }
    }
}
