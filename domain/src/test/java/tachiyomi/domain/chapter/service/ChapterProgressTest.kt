package tachiyomi.domain.chapter.service

import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class ChapterProgressTest {

    @Test
    fun `Latest is the highest number`() {
        ChapterProgress.of(listOf(1.0, 2.0, 2.5, 3.0)) shouldBe ChapterProgress(3.0, 3, 4)
    }

    @Test
    fun `Chapters without a number only count in the total`() {
        ChapterProgress.of(listOf(-1.0, 5.0, 4.0)) shouldBe ChapterProgress(5.0, 2, 3)
        ChapterProgress.of(listOf(-1.0, -1.0)) shouldBe ChapterProgress(null, 0, 2)
    }

    @Test
    fun `A lone number far past the others is left out`() {
        val numbers = (1..150).map { it.toDouble() } + 2024.0
        ChapterProgress.of(numbers).latest shouldBe 150.0
    }

    @Test
    fun `Parts of the latest chapter still count`() {
        ChapterProgress.of(listOf(10.0, 11.0, 12.0, 12.1, 12.2)).latest shouldBe 12.2
    }

    @Test
    fun `Same chapter from several groups counts once`() {
        ChapterProgress.of(listOf(1.0, 1.0, 2.0, 2.0)).distinctChapters shouldBe 2
    }

    @Test
    fun `Further source wins, then more chapters`() {
        ChapterProgress.of(listOf(1.0, 2.0, 121.0)) shouldBeGreaterThan ChapterProgress.of(listOf(1.0, 120.0))
        ChapterProgress.of(listOf(1.0, 2.0, 3.0)) shouldBeGreaterThan ChapterProgress.of(listOf(1.0, 3.0))
    }
}
