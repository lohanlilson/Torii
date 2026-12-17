package eu.kanade.presentation.library.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import eu.kanade.core.preference.PreferenceMutableState
import eu.kanade.tachiyomi.ui.library.LibraryItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.presentation.core.components.material.PullRefresh
import kotlin.time.Duration.Companion.seconds

@Composable
fun LibraryContent(
    categories: List<Category>,
    searchQuery: String?,
    selection: Set<Long>,
    contentPadding: PaddingValues,
    currentPage: Int,
    hasActiveFilters: Boolean,
    showPageTabs: Boolean,
    onChangeCurrentPage: (Int) -> Unit,
    onClickManga: (Long) -> Unit,
    onContinueReadingClicked: ((LibraryManga) -> Unit)?,
    onToggleSelection: (Category, LibraryManga) -> Unit,
    onToggleRangeSelection: (Category, LibraryManga) -> Unit,
    onRefresh: suspend () -> Boolean,
    onGlobalSearchClicked: () -> Unit,
    getItemCountForCategory: (Category) -> Int?,
    getDisplayMode: (Int) -> PreferenceMutableState<LibraryDisplayMode>,
    getColumnsForOrientation: (Boolean) -> PreferenceMutableState<Int>,
    getItemsForCategory: (Category) -> List<LibraryItem>,
    onResumeManga: (LibraryManga) -> Unit = {},
) {
    Column(
        modifier = Modifier.padding(
            top = contentPadding.calculateTopPadding(),
            start = contentPadding.calculateStartPadding(LocalLayoutDirection.current),
            end = contentPadding.calculateEndPadding(LocalLayoutDirection.current),
        ),
    ) {
        val pagerState = rememberPagerState(currentPage) { categories.size }

        val scope = rememberCoroutineScope()
        var isRefreshing by remember(pagerState.currentPage) { mutableStateOf(false) }

        // Torii: header with the new chapters and "Continuar lendo", hidden while searching or selecting
        if (searchQuery.isNullOrEmpty() && selection.isEmpty()) {
            val allItems = remember(categories, getItemsForCategory) {
                categories.flatMap(getItemsForCategory).distinctBy { it.id }
            }
            val page = pagerState.currentPage.coerceIn(0, (categories.size - 1).coerceAtLeast(0))
            val pageItems = categories.getOrNull(page)?.let(getItemsForCategory) ?: allItems
            val otherTabs = remember(categories, getItemsForCategory, page) {
                if (categories.size <= 1) {
                    emptyList()
                } else {
                    categories.mapIndexedNotNull { index, category ->
                        if (index == page) return@mapIndexedNotNull null
                        val count = getItemsForCategory(category).sumOf { it.unreadCount }
                        if (count > 0) Triple(category.name.ifBlank { "Sem categoria" }, count, index) else null
                    }
                }
            }
            ToriiLibraryHeader(
                allItems = allItems,
                onOpenManga = onClickManga,
                onResume = onResumeManga,
                pageItems = pageItems,
                otherTabs = otherTabs,
                onOpenTab = { scope.launch { pagerState.animateScrollToPage(it) } },
            )
        }

        val showRail = showPageTabs && categories.isNotEmpty() &&
            (categories.size > 1 || !categories.first().isSystemCategory)
        if (showRail) {
            LaunchedEffect(categories) {
                if (categories.size <= pagerState.currentPage) {
                    pagerState.scrollToPage(categories.size - 1)
                }
            }
        }

        Row(modifier = Modifier.weight(1f)) {
            if (showRail) {
                ToriiCategoryRail(
                    categories = categories,
                    currentPage = pagerState.currentPage.coerceAtMost(categories.lastIndex),
                    getItemCountForCategory = getItemCountForCategory,
                    onClick = { scope.launch { pagerState.animateScrollToPage(it) } },
                )
            }

            PullRefresh(
                modifier = Modifier.weight(1f),
                refreshing = isRefreshing,
                enabled = selection.isEmpty(),
                onRefresh = {
                    scope.launch {
                        if (!onRefresh()) return@launch
                        // Fake refresh status but hide it after a second as it's a long running task
                        isRefreshing = true
                        delay(1.seconds)
                        isRefreshing = false
                    }
                },
            ) {
                LibraryPager(
                    state = pagerState,
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
                    hasActiveFilters = hasActiveFilters,
                    selection = selection,
                    searchQuery = searchQuery,
                    onGlobalSearchClicked = onGlobalSearchClicked,
                    getCategoryForPage = { page -> categories[page] },
                    getDisplayMode = getDisplayMode,
                    getColumnsForOrientation = getColumnsForOrientation,
                    getItemsForCategory = getItemsForCategory,
                    onClickManga = { category, manga ->
                        if (selection.isNotEmpty()) {
                            onToggleSelection(category, manga)
                        } else {
                            onClickManga(manga.manga.id)
                        }
                    },
                    onLongClickManga = onToggleRangeSelection,
                    onClickContinueReading = onContinueReadingClicked,
                )
            }
        }

        LaunchedEffect(pagerState.currentPage) {
            onChangeCurrentPage(pagerState.currentPage)
        }
    }
}
