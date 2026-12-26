package mihon.core.migration.migrations

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.domain.source.ToriiRemovedSources
import eu.kanade.presentation.manga.ToriiLinks
import eu.kanade.tachiyomi.extension.ExtensionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.interactor.GetManga

/** Torii: separates the titles joined to a removed source and takes its extension out, unless the shelf uses it. */
@Inject
@ContributesIntoSet(AppScope::class)
class ToriiRemovedSourcesMigration(
    private val context: Context,
    private val getManga: GetManga,
    private val getFavorites: GetFavorites,
    private val extensionManager: ExtensionManager,
    @AppCoroutineScope private val appScope: CoroutineScope,
) : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        appScope.launch(Dispatchers.IO) {
            try {
                ToriiLinks.all(context).forEach { (mangaId, joined) ->
                    val kept = joined.filter { id -> getManga.await(id)?.let { it.source !in ToriiRemovedSources } ?: true }
                    if (kept.size != joined.size) ToriiLinks.set(context, mangaId, kept)
                }
                val onShelf = getFavorites.await().any { it.source in ToriiRemovedSources }
                if (!onShelf) {
                    extensionManager.getLoadedExtensions()
                        .filter { ext -> !ext.isShared && ext.sources.isNotEmpty() && ext.sources.all { it.id in ToriiRemovedSources } }
                        .forEach { extensionManager.uninstallExtension(it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            }
        }
        return true
    }
}
