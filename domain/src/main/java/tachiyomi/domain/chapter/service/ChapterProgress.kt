package tachiyomi.domain.chapter.service

import kotlin.math.floor

/**
 * How far a manga has gone in one source, to compare the same manga across sources whatever the chapter names look
 * like ("Capítulo 120 - Nome", "Cap. 120", "120", "Ch.120"): the names are already turned into numbers by
 * [ChapterRecognition], so only the numbers are compared.
 *
 * @property latest the latest chapter number that fits the rest of the list, `null` when no chapter has a number.
 * @property distinctChapters how many different whole chapter numbers there are, so that parts (30.1, 30.2) and the
 * same chapter from several groups count once.
 * @property chapterCount every chapter in the source, numbered or not.
 */
data class ChapterProgress(
    val latest: Double?,
    val distinctChapters: Int,
    val chapterCount: Int,
) : Comparable<ChapterProgress> {

    override fun compareTo(other: ChapterProgress): Int = COMPARATOR.compare(this, other)

    companion object {

        private val COMPARATOR = compareBy<ChapterProgress>(
            { it.latest ?: -1.0 },
            { it.distinctChapters },
            { it.chapterCount },
        )

        /** A source without chapters. */
        val EMPTY = ChapterProgress(latest = null, distinctChapters = 0, chapterCount = 0)

        /**
         * At most this many lone numbers are left out from the top, e.g. a year in a name or a mistyped number.
         */
        private const val MAX_OUTLIERS = 2

        /**
         * A number is only left out above this many others, since short lists may really skip ahead, e.g. a source
         * with only the first and the latest chapters.
         */
        private const val MIN_CHAPTERS_BELOW = 10

        /**
         * Builds the progress from the recognized [chapterNumbers] of every chapter of one source. Negative numbers
         * mean the chapter has none and are only counted in [chapterCount].
         */
        fun of(chapterNumbers: List<Double>): ChapterProgress {
            val known = chapterNumbers.filter { it >= 0.0 }
            if (known.isEmpty()) return EMPTY.copy(chapterCount = chapterNumbers.size)

            val wholes = known.map { floor(it) }.distinct().sortedDescending()
            var top = 0
            // A number far past all the others is no real chapter, e.g. 1..150 and 2024 from "Especial de 2024"
            while (top < MAX_OUTLIERS && wholes.size - top > MIN_CHAPTERS_BELOW) {
                if (!isOutlier(wholes[top], wholes[top + 1])) break
                top++
            }
            val ceiling = wholes[top] + 1.0
            val latest = known.filter { it < ceiling }.max()

            return ChapterProgress(
                latest = latest,
                distinctChapters = wholes.size - top,
                chapterCount = chapterNumbers.size,
            )
        }

        private fun isOutlier(number: Double, next: Double): Boolean = number > next * 2 + 50
    }
}
