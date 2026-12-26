package eu.kanade.domain.source

/**
 * Torii: sources taken out because their chapters don't open. They aren't offered, searched nor joined. A title that
 * already lives in one stays on the shelf, so it can still be moved to another source.
 */
object ToriiRemovedSources {
    private val IDS = setOf(
        4704251131541894836L, // Animy: lists the chapters, but they come with no pages
    )

    operator fun contains(sourceId: Long): Boolean = sourceId in IDS
}
