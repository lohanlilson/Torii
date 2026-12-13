package tachiyomi.domain.history.model

import kotlin.time.Instant

/** Torii: one chapter read, when and for how long, for the reading statistics. */
data class ReadingActivity(
    val mangaId: Long,
    val mangaTitle: String,
    val readAt: Instant,
    val readDurationMillis: Long,
)
