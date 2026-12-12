package mihon.domain.category.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.chapter.interactor.SetReadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.interactor.GetManga
import java.text.Normalizer
import java.util.Locale

/**
 * Torii: sets the categories of a manga like [SetMangaCategories], and when it goes into the "Concluídos" category,
 * marks all its chapters as read. A manga added from a source has no chapters yet, so they are fetched first.
 */
@Inject
class SetMangaCategoriesMarkingCompleted(
    private val setMangaCategories: SetMangaCategories,
    private val categoryRepository: CategoryRepository,
    private val chapterRepository: ChapterRepository,
    private val getManga: GetManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val setReadStatus: SetReadStatus,
    @AppCoroutineScope private val appScope: CoroutineScope,
) {

    suspend fun await(mangaId: Long, categoryIds: List<Long>) {
        val before = runCatching { categoryRepository.getCategoriesByMangaId(mangaId).map { it.id } }
            .getOrDefault(emptyList())
        setMangaCategories.await(mangaId, categoryIds)

        val entered = categoryIds.filter { it !in before }
        if (entered.isEmpty()) return
        val completed = runCatching { categoryRepository.getAll() }.getOrDefault(emptyList())
            .filter { it.id in entered && isCompletedCategory(it) }
        if (completed.isEmpty()) return

        // On the app scope, so leaving the screen doesn't stop the chapters from being fetched and marked
        appScope.launch(Dispatchers.IO) {
            try {
                if (chapterRepository.getChapterByMangaId(mangaId).isEmpty()) {
                    val manga = getManga.await(mangaId) ?: return@launch
                    updateMangaFromRemote(manga, fetchChapters = true)
                }
                setReadStatus.await(mangaId, read = true)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            }
        }
    }

    companion object {
        private val COMPLETED_NAMES = setOf(
            "concluido", "concluidos", "concluida", "concluidas",
            "completo", "completos", "completa", "completas",
            "finalizado", "finalizados", "lido", "lidos",
            "completed", "finished", "read",
        )

        fun isCompletedCategory(category: Category): Boolean {
            val name = Normalizer.normalize(category.name.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .replace(Regex("""\p{Mn}+"""), "")
            return name in COMPLETED_NAMES
        }
    }
}
