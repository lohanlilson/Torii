package eu.kanade.presentation.library.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import eu.kanade.presentation.category.visualName
import tachiyomi.presentation.core.components.ToriiCurtains
import tachiyomi.presentation.core.components.ToriiTab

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
    // Torii: the header slides away as the shelf scrolls and is back on the way up
    val header = remember { CollapsingHeader() }
    Column(
        modifier = Modifier.nestedScroll(header).padding(
            top = contentPadding.calculateTopPadding(),
            start = contentPadding.calculateStartPadding(LocalLayoutDirection.current),
            end = contentPadding.calculateEndPadding(LocalLayoutDirection.current),
        ),
    ) {
        val pagerState = rememberPagerState(currentPage) { categories.size }
        LaunchedEffect(pagerState.currentPage) { header.show() }

        val scope = rememberCoroutineScope()
        var isRefreshing by remember(pagerState.currentPage) { mutableStateOf(false) }

        // Torii: the categories as curtains hanging from the rod, always in sight
        if (showPageTabs && categories.isNotEmpty() && (categories.size > 1 || !categories.first().isSystemCategory)) {
            LaunchedEffect(categories) {
                if (categories.size <= pagerState.currentPage) {
                    pagerState.scrollToPage(categories.size - 1)
                }
            }
            ToriiCurtains(
                tabs = categories.map { ToriiTab(it.visualName, getItemCountForCategory(it)?.toString()) },
                selected = pagerState.currentPage.coerceAtMost(categories.lastIndex),
                onSelect = { scope.launch { pagerState.animateScrollToPage(it) } },
            )
        }

        // Torii: header with the new chapters, hidden while searching or selecting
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
            Box(modifier = Modifier.clipToBounds().collapsing(header)) {
                // Gone while searching or selecting: then the scroll belongs only to the list
                DisposableEffect(Unit) { onDispose { header.clear() } }
                ToriiLibraryHeader(
                    allItems = allItems,
                    pageItems = pageItems,
                    otherTabs = otherTabs,
                    onOpenTab = { scope.launch { pagerState.animateScrollToPage(it) } },
                )
            }
        }

        Row(modifier = Modifier.weight(1f)) {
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

/** Torii: how much of the shelf's header is out of sight, moved by the scroll before the list takes it. */
private class CollapsingHeader : NestedScrollConnection {
    var height = 0
    var offset by mutableFloatStateOf(0f)

    fun show() {
        offset = 0f
    }

    fun clear() {
        height = 0
        offset = 0f
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val before = offset
        offset = (before + available.y).coerceIn(-height.toFloat(), 0f)
        return Offset(0f, offset - before)
    }
}

private fun Modifier.collapsing(header: CollapsingHeader) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    header.height = placeable.height
    val shift = header.offset.roundToInt()
    layout(placeable.width, (placeable.height + shift).coerceAtLeast(0)) { placeable.place(0, shift) }
}
