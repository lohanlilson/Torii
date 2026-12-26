package eu.kanade.tachiyomi.data.backup

import eu.kanade.domain.source.ToriiRemovedSources
import android.content.Context
import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.model.hasCustomCover
import eu.kanade.presentation.manga.ToriiLinks
import eu.kanade.tachiyomi.data.backup.models.BackupToriiCover
import eu.kanade.tachiyomi.data.backup.models.BackupToriiJoin
import eu.kanade.tachiyomi.data.backup.models.BackupToriiTarget
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.InstallStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import kotlin.time.Duration.Companion.seconds

/**
 * Torii: what Torii keeps outside Mihon's backup, so a new phone ends up like the old one:
 * - the sources joined to each title ("Juntar com outra fonte");
 * - covers picked by the user (from the phone or another source);
 * - the extensions of every source used, installed again after a restore.
 */
@Inject
class ToriiBackupExtras(
    private val context: Context,
    private val getManga: GetManga,
    private val networkToLocalManga: NetworkToLocalManga,
    private val coverCache: CoverCache,
    private val extensionManager: ExtensionManager,
    private val sourceManager: SourceManager,
) {

    suspend fun joins(mangas: List<Manga>): List<BackupToriiJoin> = mangas.mapNotNull { manga ->
        val joined = ToriiLinks.get(context, manga.id).mapNotNull { id ->
            getManga.await(id)?.let { BackupToriiTarget(it.source, it.url, it.title) }
        }
        if (joined.isEmpty()) null else BackupToriiJoin(manga.source, manga.url, joined)
    }

    fun covers(mangas: List<Manga>): List<BackupToriiCover> = mangas.mapNotNull { manga ->
        try {
            if (!manga.hasCustomCover(coverCache)) return@mapNotNull null
            val file = coverCache.getCustomCoverFile(manga.id)
            if (!file.exists() || file.length() > MAX_COVER_BYTES) return@mapNotNull null
            BackupToriiCover(manga.source, manga.url, file.readBytes())
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            null
        }
    }

    /** Ids of the sources the joined titles come from, so their extensions are installed too. */
    fun joinedSourceIds(joins: List<BackupToriiJoin>): Set<Long> =
        joins.flatMap { join -> join.joined.map { it.source } }.toSet()

    private suspend fun local(source: Long, url: String, title: String = ""): Manga =
        networkToLocalManga(Manga.create().copy(source = source, url = url, title = title))

    suspend fun restoreJoins(joins: List<BackupToriiJoin>) {
        joins.forEach { join ->
            try {
                val manga = local(join.source, join.url)
                val ids = join.joined.filter { it.source !in ToriiRemovedSources }.map { local(it.source, it.url, it.title).id }
                ToriiLinks.set(context, manga.id, (ToriiLinks.get(context, manga.id) + ids).distinct())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e)
            }
        }
    }

    suspend fun restoreCovers(covers: List<BackupToriiCover>) {
        covers.forEach { cover ->
            try {
                val manga = local(cover.source, cover.url)
                coverCache.setCustomCoverToCache(manga, cover.image.inputStream())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e)
            }
        }
    }

    /** Installs the extensions of [sourceIds] that aren't on this phone yet. */
    suspend fun installExtensions(sourceIds: Set<Long>) {
        val missing = sourceIds.filter { it !in ToriiRemovedSources && sourceManager.get(it) == null }.toSet()
        if (missing.isEmpty()) return
        try {
            var available = emptyList<eu.kanade.tachiyomi.extension.model.Extension.Available>()
            for (attempt in 1..3) {
                extensionManager.findAvailableExtensions()
                available = withTimeoutOrNull(20.seconds) {
                    extensionManager.availableExtensionsFlow.first { it.isNotEmpty() }
                }.orEmpty()
                if (available.isNotEmpty()) break
                delay(10.seconds)
            }
            val installed = extensionManager.getLoadedExtensions().map { it.pkgName }.toSet()
            available
                .filter { ext -> ext.pkgName !in installed && ext.sources.any { it.id in missing } }
                .forEach { ext ->
                    withTimeoutOrNull(120.seconds) {
                        extensionManager.installExtension(ext).first { it.isCompleted() }
                    }.let { if (it != InstallStep.Installed) logcat(LogPriority.WARN) { "Not installed: ${ext.name}" } }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
        }
    }

    companion object {
        private const val MAX_COVER_BYTES = 2L * 1024 * 1024
    }
}
