package eu.kanade.tachiyomi.data.library

import eu.kanade.domain.source.ToriiRemovedSources
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.notify
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.CancellationException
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
import tachiyomi.core.common.Constants
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.service.ChapterProgress
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import mihon.icons.materialsymbols.R as MaterialSymbolsR

/**
 * Torii: daily care of the shelf.
 *
 * 1. Looks for each title in the other sources, starting with those whose source is gone or stopped releasing, and
 *    keeps what it finds when another source is further ahead or can stand in for a dead one. With "Trocar para a
 *    fonte mais avançada" on, the title moves to the one ahead right away and its next chapters download.
 * 2. Deletes downloaded chapters already read, unless bookmarked, so the phone doesn't fill up.
 */
class ToriiDailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val graph: AppGraph = context.metroGraph()

    /** Searches that a source answered, even with nothing. None at all means there's no internet. */
    private val answers = AtomicInteger()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        // It may take longer than what Android gives to work in the background
        if (manual) setForegroundSafely()
        try {
            val favorites = graph.getFavorites.await()
            if (!manual) cleanReadDownloads(favorites)
            checkOtherSources(favorites, manual)
        } catch (e: CancellationException) {
            if (manual) ToriiAheadSearch.finish(applicationContext, "pesquisa interrompida")
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            if (manual) ToriiAheadSearch.finish(applicationContext, "a pesquisa parou com um erro")
        }
        Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = ForegroundInfo(
        PROGRESS_ID,
        progressNotification("Procurando fontes mais avançadas", 0, 0).build(),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
    )

    private fun progressNotification(text: String, done: Int, total: Int) =
        applicationContext.notificationBuilder(Notifications.CHANNEL_LIBRARY_PROGRESS) {
            setSmallIcon(MaterialSymbolsR.drawable.rounded_refresh)
            setContentTitle(if (total > 0) "Procurando fontes ($done de $total)" else "Procurando fontes")
            setContentText(text)
            setProgress(total, done, total == 0)
            setOngoing(true)
            setOnlyAlertOnce(true)
            addAction(
                MaterialSymbolsR.drawable.rounded_refresh,
                "Parar",
                applicationContext.workManager.createCancelPendingIntent(id),
            )
        }

    private suspend fun cleanReadDownloads(favorites: List<Manga>) {
        val downloadManager = graph.downloadManager
        if (downloadManager.getDownloadCount() == 0) return
        for (manga in favorites) {
            if (downloadManager.getDownloadCount(manga) == 0) continue
            val source = graph.sourceManager.get(manga.source) ?: continue
            val read = graph.getChaptersByMangaId.await(manga.id).filter { chapter ->
                chapter.read &&
                    !chapter.bookmark &&
                    downloadManager.isChapterDownloaded(
                        chapter.name,
                        chapter.scanlator,
                        chapter.url,
                        manga.title,
                        manga.source,
                    )
            }
            if (read.isNotEmpty()) downloadManager.deleteChapters(read, manga, source)
        }
    }

    private suspend fun checkOtherSources(favorites: List<Manga>, manual: Boolean) {
        val context = applicationContext
        ToriiAltSources.load(context)
        val now = System.currentTimeMillis()
        val sourceManager = graph.sourceManager
        val prefs = graph.sourcePreferences

        val pool: List<Source> = prefs.migrationSources.get()
            .mapNotNull { sourceManager.get(it) }
            .filter { it is CatalogueSource }
            .ifEmpty {
                val langs = prefs.enabledLanguages.get()
                val disabled = prefs.disabledSources.get()
                sourceManager.getOnlineSources()
                    .filter { it.lang in langs && it.id.toString() !in disabled }
            }
            .filter { it.id !in ToriiRemovedSources }
            .take(if (manual) MAX_SOURCES_MANUAL else MAX_SOURCES)
        if (pool.isEmpty()) {
            if (manual) ToriiAheadSearch.finish(context, "nenhuma fonte ligada para procurar")
            return
        }

        data class Candidate(val manga: Manga, val priority: Int, val progress: ChapterProgress)

        // Asked for by hand, it looks for every title, even the ones checked a while ago
        val recheckAfter = if (manual) -1L else TimeUnit.DAYS.toMillis(6)
        val candidates = favorites
            .filter { it.status.toInt() != SManga.COMPLETED && it.status.toInt() != SManga.CANCELLED }
            .filter { now - ToriiAltSources.lastChecked(context, it.id) > recheckAfter }
            .map { manga ->
                val chapters = graph.getChaptersByMangaId.await(manga.id)
                val source = sourceManager.get(manga.source)
                val lastNew = chapters.maxOfOrNull { it.dateFetch.toEpochMilliseconds() } ?: 0L
                val interval = abs(manga.fetchInterval).coerceAtLeast(7)
                val stalledAfter = TimeUnit.DAYS.toMillis(maxOf(21, interval * 3).toLong())
                val priority = when {
                    source == null || source is StubSource -> 0
                    now - lastNew > stalledAfter -> 1
                    else -> 2
                }
                Candidate(manga, priority, ChapterProgress.of(chapters.map { it.chapterNumber }))
            }
            .sortedWith(compareBy({ it.priority }, { ToriiAltSources.lastChecked(context, it.manga.id) }))
            .let { if (manual) it else it.take(MAX_TITLES) }

        val engine = SmartSourceSearchEngine(null)
        val semaphore = Semaphore(if (manual) 5 else 3)
        val newFindings = mutableListOf<Pair<Manga, AltFinding>>()

        // The ones that let their chapters be read move by themselves; the others stay as a notice on the shelf
        val moved = mutableSetOf<String>()
        var noticed = 0

        for ((index, candidate) in candidates.withIndex()) {
            val manga = candidate.manga
            if (manual) {
                ToriiAheadSearch.running(index, candidates.size, manga.title, moved.size)
                context.notify(PROGRESS_ID, progressNotification(manga.title, index, candidates.size).build())
            }
            val results = coroutineScope {
                pool.filter { it.id != manga.source }.map { source ->
                    async {
                        semaphore.withPermit {
                            withTimeoutOrNull(SEARCH_TIMEOUT) { progressIn(engine, source, manga) }
                                ?.let { source to it }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            ToriiAltSources.markChecked(context, manga.id, now)
            val best = results.maxWithOrNull { a, b -> a.second.compareTo(b.second) }
            val bestLatest = best?.second?.latest
            val currentLatest = candidate.progress.latest
            val ahead = bestLatest != null && bestLatest >= (currentLatest ?: -1.0) + 1.0
            val reserve = candidate.priority == 0 && bestLatest != null && bestLatest >= (currentLatest ?: -1.0)
            if (best != null && bestLatest != null && (ahead || reserve)) {
                val finding = AltFinding(
                    mangaId = manga.id,
                    sourceId = best.first.id,
                    sourceName = best.first.name,
                    latest = bestLatest,
                    current = currentLatest,
                    reserve = !ahead,
                )
                val previous = ToriiAltSources.findings.value[manga.id]
                if (previous == null || previous.latest < finding.latest || previous.sourceId != finding.sourceId) {
                    newFindings += manga to finding
                }
                ToriiAltSources.put(context, finding)
                val switch = if (ahead) ToriiAheadSwitcher.run(context, listOf(manga)).firstOrNull() else null
                if (switch != null) {
                    moved += manga.title
                    if (newFindings.none { it.first.id == manga.id }) newFindings += manga to finding
                    if (switch.toDownload.isNotEmpty()) {
                        graph.downloadManager.downloadChapters(switch.manga, switch.toDownload)
                    }
                } else {
                    noticed++
                }
            } else {
                ToriiAltSources.remove(context, manga.id)
            }
        }

        if (manual) {
            val result = when {
                candidates.isEmpty() -> "nenhuma obra em andamento na Estante"
                answers.get() == 0 -> "nenhuma fonte respondeu. Confira a internet"
                moved.isEmpty() && noticed == 0 -> "${candidates.size} obras, nenhuma fonte à frente das suas"
                else -> listOfNotNull(
                    "${candidates.size} obras",
                    moved.takeIf { it.isNotEmpty() }?.let { "trocadas de fonte: ${it.joinToString()}" },
                    noticed.takeIf { it > 0 }?.let { "$it com aviso na Estante" },
                ).joinToString(" · ")
            }
            ToriiAheadSearch.finish(context, result)
            if (newFindings.isEmpty()) {
                context.notify(RESULT_ID, Notifications.CHANNEL_NEW_CHAPTERS) {
                    setSmallIcon(MaterialSymbolsR.drawable.rounded_refresh)
                    setContentTitle("Pesquisa de fontes terminada")
                    setContentText(result)
                    setStyle(NotificationCompat.BigTextStyle().bigText(result))
                    setAutoCancel(true)
                }
            }
        }

        if (newFindings.isNotEmpty()) notify(newFindings, moved)
    }

    /** How far [manga] goes in [source], from the chapter list of the closest match by title. */
    private suspend fun progressIn(engine: SmartSourceSearchEngine, source: Source, manga: Manga): ChapterProgress? {
        return try {
            val found = engine.regularSearch(source, manga.title).also { answers.incrementAndGet() } ?: return null
            val chapters = source.getMangaUpdate(
                manga = found.toSManga(),
                chapters = emptyList(),
                fetchDetails = false,
                fetchChapters = true,
            ).chapters
            if (chapters.isEmpty()) return null
            ChapterProgress.of(
                chapters.map {
                    ChapterRecognition.parseChapterNumber(found.title, it.name, it.chapter_number.toDouble())
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun notify(findings: List<Pair<Manga, AltFinding>>, moved: Set<String>) {
        val context = applicationContext
        val lines = findings.map { (manga, f) ->
            if (manga.title in moved) {
                "${manga.title}: trocado para a fonte com o cap. ${f.latestText}"
            } else if (f.reserve) {
                "${manga.title}: sem a fonte atual, tem em ${f.sourceName}"
            } else {
                "${manga.title}: cap. ${f.latestText} em ${f.sourceName}"
            }
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            action = Constants.SHORTCUT_LIBRARY
        }
        val pending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        context.notify(NOTIFICATION_ID, Notifications.CHANNEL_NEW_CHAPTERS) {
            setSmallIcon(MaterialSymbolsR.drawable.rounded_refresh)
            setContentTitle(
                if (findings.size == 1) "Fonte mais avançada encontrada" else "${findings.size} títulos em fontes mais avançadas",
            )
            setContentText(lines.first())
            setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            setContentIntent(pending)
            setAutoCancel(true)
        }
    }

    companion object {
        private const val TAG = "ToriiDaily"
        private const val TAG_MANUAL = "ToriiDailyManual"
        private const val KEY_MANUAL = "manual"
        private const val NOTIFICATION_ID = -311
        private const val PROGRESS_ID = -312
        private const val RESULT_ID = -313
        private const val MAX_SOURCES = 10
        private const val MAX_SOURCES_MANUAL = 20
        private const val MAX_TITLES = 15
        private const val SEARCH_TIMEOUT = 45_000L

        fun setupTask(context: Context) {
            val request = PeriodicWorkRequestBuilder<ToriiDailyWorker>(1, TimeUnit.DAYS, 4, TimeUnit.HOURS)
                .setConstraints(
                    Constraints(
                        requiredNetworkType = NetworkType.UNMETERED,
                        requiresBatteryNotLow = true,
                    ),
                )
                .setInitialDelay(2, TimeUnit.HOURS)
                .addTag(TAG)
                .build()
            context.workManager.enqueueUniquePeriodicWork(TAG, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** Stops the search started by hand. */
        fun stop(context: Context) {
            context.workManager.cancelUniqueWork(TAG_MANUAL)
            ToriiAheadSearch.finish(context, "pesquisa interrompida")
        }

        /** Checks the other sources now, for every title still being released. */
        fun runNow(context: Context) {
            ToriiAheadSearch.waiting()
            val request = OneTimeWorkRequestBuilder<ToriiDailyWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setInputData(workDataOf(KEY_MANUAL to true))
                .addTag(TAG_MANUAL)
                .build()
            context.workManager.enqueueUniqueWork(TAG_MANUAL, ExistingWorkPolicy.KEEP, request)
        }
    }
}
