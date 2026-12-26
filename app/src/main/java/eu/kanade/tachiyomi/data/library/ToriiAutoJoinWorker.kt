package eu.kanade.tachiyomi.data.library

import eu.kanade.domain.source.ToriiRemovedSources
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import eu.kanade.presentation.manga.ToriiLinks
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notify
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import mihon.feature.migration.list.search.SmartSourceSearchEngine
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.service.ChapterProgress
import tachiyomi.domain.manga.model.Manga
import java.util.concurrent.TimeUnit
import mihon.icons.materialsymbols.R as MaterialSymbolsR

/**
 * Torii: when "Juntar fontes sozinho" is on, joins each title on the shelf with the (up to) 3 other sources that are
 * furthest ahead, the same as "Juntar com outra fonte" would after ticking the top ones. Titles already joined, by
 * hand or before, are left as they are. Titles with nothing found are tried again after some days.
 */
class ToriiAutoJoinWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val graph: AppGraph = context.metroGraph()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!graph.sourcePreferences.autoJoinSources.get()) return@withContext Result.success()
        try {
            joinAll()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
        } finally {
            applicationContext.cancelNotification(PROGRESS_ID)
        }
        Result.success()
    }

    private suspend fun joinAll() {
        val context = applicationContext
        val now = System.currentTimeMillis()
        val checked = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pending = graph.getFavorites.await()
            .filter { ToriiLinks.get(context, it.id).isEmpty() }
            .filter { now - checked.getLong(it.id.toString(), 0L) > RECHECK_AFTER }
        if (pending.isEmpty()) return

        val prefs = graph.sourcePreferences
        val languages = prefs.enabledLanguages.get()
        val disabled = prefs.disabledSources.get()
        val sources = graph.sourceManager.getOnlineSources()
            .filter { it is CatalogueSource && it.lang in languages && "${it.id}" !in disabled && it.id !in ToriiRemovedSources }
        if (sources.isEmpty()) return

        val engine = SmartSourceSearchEngine(null)
        val semaphore = Semaphore(5)
        var joinedTitles = 0

        pending.forEachIndexed { index, manga ->
            progress(index, pending.size, manga.title)
            val found = coroutineScope {
                val alternatives = async(start = CoroutineStart.LAZY) {
                    runCatching { graph.getAlternativeTitles.await(manga.title, manga) }.getOrDefault(emptyList())
                }
                sources.filter { it.id != manga.source }.map { source ->
                    async {
                        semaphore.withPermit {
                            withTimeoutOrNull(SEARCH_TIMEOUT) { findIn(engine, source, manga) { alternatives.await() } }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val best = found
                .sortedWith { a, b -> b.second.compareTo(a.second) }
                .take(MAX_JOINED)
                .map { it.first.id }
            if (best.isNotEmpty()) {
                ToriiLinks.set(context, manga.id, best)
                joinedTitles++
            }
            checked.edit().putLong(manga.id.toString(), now).apply()
        }

        if (joinedTitles > 0) done(joinedTitles)
    }

    private suspend fun findIn(
        engine: SmartSourceSearchEngine,
        source: eu.kanade.tachiyomi.source.Source,
        manga: Manga,
        alternatives: suspend () -> List<String>,
    ): Pair<Manga, ChapterProgress>? {
        return try {
            var hit = engine.regularSearch(source, manga.title)
            if (hit == null) {
                for (title in alternatives()) {
                    hit = engine.regularSearch(source, title)
                    if (hit != null) break
                }
            }
            hit ?: return null
            val local = graph.networkToLocalManga(hit)
            runCatching { graph.updateMangaFromRemote(local, fetchChapters = true) }
            val progress = ChapterProgress.of(graph.getChaptersByMangaId.await(local.id).map { it.chapterNumber })
            val own = ChapterProgress.of(graph.getChaptersByMangaId.await(manga.id).map { it.chapterNumber })
            when {
                progress.chapterCount == 0 -> null
                ChapterProgress.looksLikeNovel(local.title, manga.title) -> null
                !progress.plausibleNextTo(own.latest) -> null
                else -> local to progress
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun progress(index: Int, total: Int, title: String) {
        applicationContext.notify(PROGRESS_ID, Notifications.CHANNEL_LIBRARY_PROGRESS) {
            setSmallIcon(MaterialSymbolsR.drawable.rounded_refresh)
            setContentTitle("Juntando fontes (${index + 1}/$total)")
            setContentText(title)
            setProgress(total, index, false)
            setOngoing(true)
            setOnlyAlertOnce(true)
        }
    }

    private fun done(count: Int) {
        applicationContext.notify(DONE_ID, Notifications.CHANNEL_LIBRARY_PROGRESS) {
            setSmallIcon(MaterialSymbolsR.drawable.rounded_refresh)
            setContentTitle("Fontes juntas")
            setContentText(
                if (count == 1) "1 título ganhou fontes extras" else "$count títulos ganharam fontes extras",
            )
            setStyle(NotificationCompat.BigTextStyle())
            setAutoCancel(true)
        }
    }

    companion object {
        private const val TAG = "ToriiAutoJoin"
        private const val TAG_NOW = "ToriiAutoJoinNow"
        private const val PREFS = "torii_auto_join"
        private const val PROGRESS_ID = -312
        private const val DONE_ID = -313
        private const val MAX_JOINED = 3
        private const val SEARCH_TIMEOUT = 45_000L
        private val RECHECK_AFTER = TimeUnit.DAYS.toMillis(7)

        /** Daily pass for titles added since, while the option is on. */
        fun setupTask(context: Context) {
            val graph: AppGraph = context.metroGraph()
            if (!graph.sourcePreferences.autoJoinSources.get()) return
            val request = PeriodicWorkRequestBuilder<ToriiAutoJoinWorker>(1, TimeUnit.DAYS, 4, TimeUnit.HOURS)
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setInitialDelay(1, TimeUnit.HOURS)
                .addTag(TAG)
                .build()
            context.workManager.enqueueUniquePeriodicWork(TAG, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<ToriiAutoJoinWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .addTag(TAG_NOW)
                .build()
            context.workManager.enqueueUniqueWork(TAG_NOW, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        /** Lets [mangaId] be searched again on the next pass, e.g. after it moved to another source. */
        fun forget(context: Context, mangaId: Long) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(mangaId.toString()).apply()
        }

        fun cancel(context: Context) {
            context.workManager.cancelUniqueWork(TAG)
            context.workManager.cancelUniqueWork(TAG_NOW)
        }
    }
}
