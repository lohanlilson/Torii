package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.category.interactor.CreateCategoryWithName
import tachiyomi.domain.category.repository.CategoryRepository

/**
 * Torii: cria as categorias Lendo, Favoritos e Concluídos uma única vez,
 * se a biblioteca ainda não tiver nenhuma categoria criada pelo usuário.
 */
@Inject
@ContributesIntoSet(AppScope::class)
class ToriiDefaultCategoriesMigration(
    private val preferenceStore: PreferenceStore,
    private val categoryRepository: CategoryRepository,
    private val createCategoryWithName: CreateCategoryWithName,
) : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean = withContext(Dispatchers.IO) {
        val done = preferenceStore.getBoolean(Preference.appStateKey("torii_default_categories"), false)
        if (done.get()) return@withContext true
        if (categoryRepository.getAll().none { !it.isSystemCategory }) {
            NAMES.forEach { createCategoryWithName.await(it) }
        }
        done.set(true)
        true
    }

    companion object {
        /** The tabs a new install starts with. */
        val NAMES = listOf("Lendo", "Favoritos", "Concluídos")
    }
}
