package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.service.LibraryPreferences

/**
 * Torii: once, moves the shelf to the numbered list of the new layout, whatever grid was chosen before.
 */
@Inject
@ContributesIntoSet(AppScope::class)
class ToriiLayoutMigration(
    private val preferenceStore: PreferenceStore,
    private val libraryPreferences: LibraryPreferences,
) : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val done = preferenceStore.getBoolean(Preference.appStateKey("torii_layout_d"), false)
        if (done.get()) return true
        libraryPreferences.displayMode.set(LibraryDisplayMode.List)
        done.set(true)
        return true
    }
}
