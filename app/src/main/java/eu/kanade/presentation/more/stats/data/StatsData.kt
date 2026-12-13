package eu.kanade.presentation.more.stats.data

sealed interface StatsData {

    /** Torii: chapters and time read lately, the most read titles and the weekly goal. */
    data class Reading(
        val weekChapters: Int,
        val weekMinutes: Long,
        val monthChapters: Int,
        val monthMinutes: Long,
        /** Chapters read on each of the last 7 days, the oldest first, with the day's initial. */
        val lastDays: List<Pair<String, Int>>,
        val top: List<TopTitle>,
        val weeklyGoal: Int,
    ) : StatsData

    data class TopTitle(val mangaId: Long, val title: String, val chapters: Int, val minutes: Long)

    data class Overview(
        val libraryMangaCount: Int,
        val completedMangaCount: Int,
        val totalReadDuration: Long,
    ) : StatsData

    data class Titles(
        val globalUpdateItemCount: Int,
        val startedMangaCount: Int,
        val localMangaCount: Int,
    ) : StatsData

    data class Chapters(
        val totalChapterCount: Int,
        val readChapterCount: Int,
        val downloadCount: Int,
    ) : StatsData

    data class Trackers(
        val trackedTitleCount: Int,
        val meanScore: Double,
        val trackerCount: Int,
    ) : StatsData
}
