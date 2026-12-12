package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.extension.ExtensionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import kotlin.time.Duration.Companion.seconds

/**
 * Torii: on a new install, installs the sources that come with the app (Nexus Mangás, Nexus Toons, Sagrado Império
 * da Britannia, Geass Comics, OneReader, MangaDex and two more). They go in privately, with no install prompts, and
 * the user can remove any of them later. Without internet it tries again at the next start. An install that already
 * has extensions, like an update of the app, is left as it is.
 */
@Inject
@ContributesIntoSet(AppScope::class)
class ToriiDefaultExtensionsMigration(
    private val preferenceStore: PreferenceStore,
    private val extensionManager: ExtensionManager,
    @AppCoroutineScope private val appScope: CoroutineScope,
) : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val done = preferenceStore.getBoolean(Preference.appStateKey("torii_default_extensions"), false)
        if (done.get()) return true

        // In the background, so the app opens without waiting for the downloads
        appScope.launch(Dispatchers.IO) {
            try {
                if (extensionManager.getLoadedExtensions().isNotEmpty()) {
                    done.set(true)
                    return@launch
                }
                // The default store is added by another step of the first start
                var available = emptyList<eu.kanade.tachiyomi.extension.model.Extension.Available>()
                repeat(5) {
                    extensionManager.findAvailableExtensions()
                    available = extensionManager.availableExtensionsFlow.value
                    if (available.isNotEmpty()) return@repeat
                    delay(10.seconds)
                }
                if (available.isEmpty()) return@launch

                val wanted = available.filter { extension -> extension.sources.any { it.id in DEFAULT_SOURCE_IDS } }
                var failed = false
                wanted.forEach { extension ->
                    val step = extensionManager.installExtension(extension).first { it.isCompleted() }
                    if (step != eu.kanade.tachiyomi.extension.model.InstallStep.Installed) failed = true
                }
                if (!failed) done.set(true)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            }
        }
        return true
    }

    companion object {
        /** Sources of the extensions that come installed: their manga are found by these ids. */
        val DEFAULT_SOURCE_IDS = setOf(
            3647960912061862872L, // Nexus Mangás
            5304928452449566995L, // Nexus Toons
            7355004027880350247L, // Sagrado Império da Britannia
            7839519253265657488L, // Geass Comics
            5026351287650198434L, // OneReader
            2655149515337070132L, // MangaDex (pt-BR)
            8929946374100381402L,
            35546023386335815L,
        )
    }
}
