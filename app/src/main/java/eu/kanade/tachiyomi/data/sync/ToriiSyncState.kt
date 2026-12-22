package eu.kanade.tachiyomi.data.sync

import kotlinx.serialization.Serializable

/**
 * Torii: what is kept in step between devices, item by item, each with the time it last changed ("at").
 * Merging keeps, for every item, the side that changed it last, so the phone and the computer never overwrite each
 * other's newer changes, and a change made offline goes out when the device is online again.
 * The same format is read and written by Torii for Windows.
 */
@Serializable
data class SyncState(
    val version: Int = 1,
    val device: String = "",
    val updatedAt: Long = 0,
    val manga: Map<String, SyncManga> = emptyMap(),
    val chapters: Map<String, SyncChapter> = emptyMap(),
    /** The user's profile (name and avatar); the newest edit wins. */
    val profile: SyncProfile? = null,
    /** The shelf's tabs, in order; the newest edit wins, so a tab removed on one device goes from all. */
    val tabs: SyncTabs? = null,
)

@Serializable
data class SyncTabs(
    val names: List<String> = emptyList(),
    val at: Long = 0,
)

@Serializable
data class SyncProfile(
    val name: String = "",
    val avatar: String = "",
    val at: Long = 0,
)

@Serializable
data class SyncManga(
    val source: String,
    val url: String,
    val title: String = "",
    val thumbnail: String? = null,
    /** Name of the source, so a device without its extension can install it. */
    val sourceName: String = "",
    val inLibrary: Boolean = false,
    val libraryAt: Long = 0,
    val categories: List<String> = emptyList(),
    val categoriesAt: Long = 0,
    /** Local only: not yet on this device (no extension, offline); applied when it is. */
    val pending: Boolean = false,
)

@Serializable
data class SyncChapter(
    val url: String,
    val name: String = "",
    val number: Double = -1.0,
    val read: Boolean = false,
    val bookmark: Boolean = false,
    val page: Int = 0,
    val at: Long = 0,
    val pending: Boolean = false,
)

object SyncKeys {
    fun manga(source: Long, url: String) = "$source|$url"
    fun chapter(source: Long, mangaUrl: String, chapterUrl: String) = "$source|$mangaUrl|$chapterUrl"
}

object SyncMerge {

    private fun SyncManga.sameLibrary(o: SyncManga) = inLibrary == o.inLibrary
    private fun SyncManga.sameCategories(o: SyncManga) = categories.sorted() == o.categories.sorted()
    private fun SyncChapter.sameState(o: SyncChapter) = read == o.read && bookmark == o.bookmark && page == o.page

    /**
     * The device's own state now: [current] is what the app has, [previous] what was agreed at the last sync.
     * Whatever differs from [previous] changed here since, at [now].
     */
    fun local(current: SyncState, previous: SyncState, now: Long): SyncState {
        val manga = previous.manga.toMutableMap()
        for ((key, m) in current.manga) {
            val old = previous.manga[key]
            if (old == null) {
                manga[key] = m.copy(libraryAt = now, categoriesAt = now)
                continue
            }
            if (old.pending) {
                // Arrived from another device; not a change made here
                manga[key] = old.copy(pending = false, title = m.title.ifBlank { old.title }, thumbnail = m.thumbnail ?: old.thumbnail)
                continue
            }
            manga[key] = old.copy(
                sourceName = m.sourceName.ifBlank { old.sourceName },
                title = m.title.ifBlank { old.title },
                thumbnail = m.thumbnail ?: old.thumbnail,
                inLibrary = m.inLibrary,
                libraryAt = if (old.sameLibrary(m)) old.libraryAt else now,
                categories = m.categories,
                categoriesAt = if (old.sameCategories(m)) old.categoriesAt else now,
            )
        }
        val chapters = previous.chapters.toMutableMap()
        for ((key, c) in current.chapters) {
            val old = previous.chapters[key]
            chapters[key] = when {
                old == null -> c.copy(at = if (c.read || c.page > 0 || c.bookmark) now else 0)
                old.pending -> old.copy(pending = false, name = c.name, number = c.number)
                old.sameState(c) -> old.copy(name = c.name, number = c.number)
                else -> c.copy(at = now)
            }
        }
        // A new install's own tabs (at 0) never win over the ones the user arranged
        val tabs = current.tabs?.let { now0 ->
            val old = previous.tabs
            when {
                old == null -> now0.copy(at = if (previous.manga.isEmpty()) 0 else now)
                old.names == now0.names -> old
                else -> now0.copy(at = now)
            }
        } ?: previous.tabs
        return SyncState(device = current.device, updatedAt = now, manga = manga, chapters = chapters, profile = current.profile, tabs = tabs)
    }

    /** Every item from whichever side changed it last. */
    fun merge(states: List<SyncState>, device: String, now: Long): SyncState {
        val manga = mutableMapOf<String, SyncManga>()
        val chapters = mutableMapOf<String, SyncChapter>()
        for (state in states) {
            for ((key, m) in state.manga) {
                val have = manga[key]
                manga[key] = if (have == null) {
                    m.copy(pending = false)
                } else {
                    val lib = if (m.libraryAt > have.libraryAt) m else have
                    val cat = if (m.categoriesAt > have.categoriesAt) m else have
                    have.copy(
                        title = have.title.ifBlank { m.title },
                        thumbnail = have.thumbnail ?: m.thumbnail,
                        sourceName = have.sourceName.ifBlank { m.sourceName },
                        inLibrary = lib.inLibrary,
                        libraryAt = lib.libraryAt,
                        categories = cat.categories,
                        categoriesAt = cat.categoriesAt,
                    )
                }
            }
            for ((key, c) in state.chapters) {
                val have = chapters[key]
                chapters[key] = when {
                    have == null -> c.copy(pending = false)
                    c.at > have.at -> c.copy(pending = false, name = c.name.ifBlank { have.name })
                    else -> have
                }
            }
        }
        val tabs = states.mapNotNull { it.tabs }.maxByOrNull { it.at }
        val profile = states.mapNotNull { it.profile }.maxByOrNull { it.at }
        return SyncState(device = device, updatedAt = now, manga = manga, chapters = chapters, profile = profile, tabs = tabs)
    }
}
