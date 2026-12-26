package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import mihon.domain.extension.repository.ExtensionStoreRepository
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

/**
 * Torii: adiciona o repositório de extensões Keiyoushi na primeira abertura.
 * Se não houver internet, tenta de novo na próxima abertura. Se o usuário
 * remover o repositório depois, ele não é adicionado de novo.
 */
@Inject
@ContributesIntoSet(AppScope::class)
class ToriiDefaultStoreMigration(
    private val preferenceStore: PreferenceStore,
    private val repository: ExtensionStoreRepository,
) : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean = withContext(Dispatchers.IO) {
        // The repository left its old address (index.min.json / repo.json): whoever has that one moves to the new
        val old = repository.getAll().filter {
            it.indexUrl.contains("keiyoushi/extensions") &&
                (it.indexUrl.endsWith("/repo.json") || it.indexUrl.endsWith("/index.min.json"))
        }
        if (old.isNotEmpty()) {
            repository.insert(DEFAULT_STORE_URL).onSuccess { old.forEach { repository.remove(it.indexUrl) } }
        }

        val added = preferenceStore.getBoolean(Preference.appStateKey("torii_default_store_added"), false)
        if (added.get()) return@withContext true
        if (repository.getAll().any { it.indexUrl.contains("keiyoushi") }) {
            added.set(true)
            return@withContext true
        }
        repository.insert(DEFAULT_STORE_URL).onSuccess { added.set(true) }
        true
    }

    companion object {
        const val DEFAULT_STORE_URL = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
    }
}
