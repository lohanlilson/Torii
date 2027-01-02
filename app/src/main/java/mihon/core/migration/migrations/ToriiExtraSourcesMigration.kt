package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.InstallStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import mihon.domain.extension.repository.ExtensionStoreRepository
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import kotlin.time.Duration.Companion.seconds

/**
 * Torii: adds and installs, once, the sources that the default repository doesn't have (Reino Mangá and GoMangas).
 * They come from Torii's own small index, which only lists them. Without internet it tries again at the next start,
 * and what the user removes later stays removed.
 */
@Inject
@ContributesIntoSet(AppScope::class)
class ToriiExtraSourcesMigration(
    private val preferenceStore: PreferenceStore,
    private val repository: ExtensionStoreRepository,
    private val extensionManager: ExtensionManager,
    @AppCoroutineScope private val appScope: CoroutineScope,
) : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val done = preferenceStore.getBoolean(Preference.appStateKey("torii_extra_sources"), false)
        if (done.get()) return true

        appScope.launch(Dispatchers.IO) {
            try {
                // On a new install the default ones go first: that step only runs while there is no extension
                val defaults = preferenceStore.getBoolean(Preference.appStateKey("torii_default_extensions"), false)
                repeat(60) { if (!defaults.get()) delay(5.seconds) }
                if (!defaults.get()) return@launch

                // Whoever added the whole repository by hand already has them there
                if (repository.getAll().none { it.signingKey == SIGNING_KEY }) {
                    if (repository.insert(STORE_URL).isFailure) return@launch
                }
                extensionManager.findAvailableExtensions()
                // The list only fills in while someone watches it
                val wanted = withTimeoutOrNull(30.seconds) {
                    extensionManager.availableExtensionsFlow
                        .map { list -> list.filter { extension -> extension.sources.any { it.id in SOURCE_IDS } } }
                        .first { it.isNotEmpty() }
                } ?: return@launch

                val installed = extensionManager.getLoadedExtensions().mapTo(HashSet()) { it.pkgName }
                var failed = false
                wanted.filter { it.pkgName !in installed }.forEach { extension ->
                    val step = extensionManager.installExtension(extension).first { it.isCompleted() }
                    if (step != InstallStep.Installed) failed = true
                }
                if (!failed) done.set(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            }
        }
        return true
    }

    companion object {
        const val STORE_URL = "https://raw.githubusercontent.com/lohanlilson/Torii/main/extensoes/index.pb"
        private const val SIGNING_KEY = "144f44e865cbfae6bde110489ef7ec142f0b1681f627a093a218650e21db5dad"
        private val SOURCE_IDS = setOf(
            52238947814373175L, // Reino Mangá
            2283787061999577853L, // GoMangas
        )
    }
}
