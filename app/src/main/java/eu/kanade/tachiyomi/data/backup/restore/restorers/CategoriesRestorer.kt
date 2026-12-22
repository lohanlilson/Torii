package eu.kanade.tachiyomi.data.backup.restore.restorers

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import mihon.core.migration.migrations.ToriiDefaultCategoriesMigration
import tachiyomi.domain.category.interactor.DeleteCategory
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.NewCategory
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetFavorites

@Inject
class CategoriesRestorer(
    private val categoryRepository: CategoryRepository,
    private val getCategories: GetCategories,
    private val libraryPreferences: LibraryPreferences,
    private val getFavorites: GetFavorites,
    private val deleteCategory: DeleteCategory,
) {

    suspend operator fun invoke(backupCategories: List<BackupCategory>) {
        if (backupCategories.isEmpty()) return

        val favorites = getFavorites.await()
        removeUnusedDefaults(backupCategories.mapTo(HashSet()) { it.name }, favorites.map { it.id })

        val dbCategories = getCategories.await()
        val dbCategoryNames = dbCategories.mapTo(HashSet()) { it.name }

        val newCategories = backupCategories
            .filter { it.name !in dbCategoryNames }
            .sortedBy { it.order }
        categoryRepository.insertAll(newCategories.map { NewCategory(name = it.name, flags = it.flags) })

        val flags = buildSet {
            dbCategories.mapTo(this) { it.flags }
            newCategories.mapTo(this) { it.flags }
        }
        libraryPreferences.categorizedDisplaySettings.set(flags.size > 1)

        // Torii: on a new install the tabs come in the backup's order
        if (favorites.isEmpty()) {
            val order = backupCategories.sortedBy { it.order }.map { it.name }
            categoryRepository.updateAllOrders(
                getCategories.await().filterNot { it.isSystemCategory }
                    .sortedBy { c -> order.indexOf(c.name).let { if (it < 0) Int.MAX_VALUE else it } }
                    .map { it.id },
            )
        }
    }

    /** Torii: the tabs a new install creates on its own don't come back when the backup's owner had removed them. */
    private suspend fun removeUnusedDefaults(backupNames: Set<String>, favorites: List<Long>) {
        val used = favorites.chunked(500)
            .flatMap { ids -> categoryRepository.getCategoriesByMangaIds(ids).values.flatten() }
            .mapTo(HashSet()) { it.id }
        getCategories.await()
            .filter { it.name in ToriiDefaultCategoriesMigration.NAMES && it.name !in backupNames && it.id !in used }
            .forEach { deleteCategory.await(it.id) }
    }
}
