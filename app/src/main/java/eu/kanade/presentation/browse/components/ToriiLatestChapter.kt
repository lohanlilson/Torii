package eu.kanade.presentation.browse.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import eu.kanade.domain.manga.model.toSManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mihon.app.di.appGraph
import tachiyomi.domain.chapter.service.ChapterProgress
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.manga.model.Manga
import java.util.concurrent.ConcurrentHashMap

/**
 * Torii: the last chapter each search result has in its source, so the most updated one is easy to spot.
 * Fetched only for the results on screen, a few at a time, and kept while the app is open.
 */
object ToriiLatestChapter {

    /** Missing: not fetched yet. NaN: fetched, nothing found. */
    private val cache = ConcurrentHashMap<String, Double>()
    private val semaphore = Semaphore(4)

    private fun key(manga: Manga) = "${manga.source}|${manga.url}"

    fun cached(manga: Manga): Double? = cache[key(manga)]

    suspend fun fetch(context: Context, manga: Manga): Double {
        cache[key(manga)]?.let { return it }
        val latest = semaphore.withPermit {
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(30_000L) {
                    try {
                        val source = context.appGraph.sourceManager.get(manga.source) ?: return@withTimeoutOrNull null
                        val chapters = source.getMangaUpdate(
                            manga = manga.toSManga(),
                            chapters = emptyList(),
                            fetchDetails = false,
                            fetchChapters = true,
                        ).chapters
                        ChapterProgress.of(
                            chapters.map {
                                ChapterRecognition.parseChapterNumber(manga.title, it.name, it.chapter_number.toDouble())
                            },
                        ).latest ?: Double.NaN
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        } ?: return Double.NaN // failed: not kept, tried again next time
        cache[key(manga)] = latest
        return latest
    }

    fun format(number: Double): String =
        if (number % 1.0 == 0.0) number.toLong().toString() else number.toString()
}

/** "Cap. 123" over the cover, once known. */
@Composable
internal fun LatestChapterBadge(manga: Manga) {
    val context = LocalContext.current
    var latest by remember(manga.source, manga.url) { mutableStateOf(ToriiLatestChapter.cached(manga)) }
    LaunchedEffect(manga.source, manga.url) {
        if (latest == null) latest = ToriiLatestChapter.fetch(context, manga)
    }
    val number = latest ?: return
    if (number.isNaN()) return
    tachiyomi.presentation.core.components.Badge(text = "Cap. ${ToriiLatestChapter.format(number)}")
}
