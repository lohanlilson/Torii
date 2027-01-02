package eu.kanade.presentation.library.components

import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.category.visualName
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.library.LibraryItem
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.MangaCover as MangaCoverData
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.icons.ToriiIcons
import tachiyomi.presentation.core.theme.ToriiDisplayFont
import tachiyomi.presentation.core.util.plus
import tachiyomi.presentation.core.util.selectedBackground
import java.text.Normalizer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.alpha
import tachiyomi.presentation.core.components.BadgeGroup
import tachiyomi.presentation.core.components.ToriiBoard
import tachiyomi.presentation.core.components.ToriiRibbon
import tachiyomi.presentation.core.components.ToriiTag
import tachiyomi.presentation.core.components.gold

/** Torii: green of the "up to date" check, readable on paper and on ink. */
private val UpToDate = Color(0xFF7FA376)

private fun LibraryManga.cover() = MangaCoverData(
    mangaId = manga.id,
    sourceId = manga.source,
    isMangaFavorite = manga.favorite,
    url = manga.thumbnailUrl,
    lastModified = manga.coverLastModified,
)

/** What's new on the open tab, and in the others with a shortcut to them. */
@Composable
internal fun ToriiLibraryHeader(
    allItems: List<LibraryItem>,
    pageItems: List<LibraryItem> = allItems,
    otherTabs: List<Triple<String, Long, Int>> = emptyList(),
    onOpenTab: (Int) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    // Counts the tab on screen; news in the other tabs are shown apart, with a shortcut
    val newChapters = pageItems.sumOf { it.unreadCount }
    val titlesWithNew = pageItems.count { it.unreadCount > 0 }
    Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
        Text(
            text = when {
                newChapters == 0L -> "Tudo em dia na sua estante"
                titlesWithNew == 1 -> "$newChapters ${if (newChapters == 1L) "capítulo novo" else "capítulos novos"} em 1 título"
                else -> "$newChapters capítulos novos em $titlesWithNew títulos"
            },
            fontSize = 13.sp,
            color = colors.onSurfaceVariant,
        )
        otherTabs.forEach { (name, count, page) ->
            Text(
                text = "+ $count ${if (count == 1L) "capítulo novo" else "capítulos novos"} em $name  ›",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = colors.gold,
                modifier = Modifier.clickable { onOpenTab(page) }.padding(vertical = 3.dp),
            )
        }
        val duplicates = remember(allItems) { duplicateIds(allItems).size }
        if (duplicates > 0) {
            Text(
                text = "$duplicates entradas repetidas na estante (mesmo título em fontes diferentes)",
                fontSize = 12.sp,
                color = colors.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * Torii: the shelf itself. The covers stand in rows on lacquered boards, each with a ribbon for its new chapters, and
 * the names are under the board.
 */
@Composable
internal fun ToriiShelfGrid(
    items: List<LibraryItem>,
    columns: Int,
    showTitle: Boolean,
    showInfo: Boolean,
    contentPadding: PaddingValues,
    selection: Set<Long>,
    onClick: (LibraryManga) -> Unit,
    onLongClick: (LibraryManga) -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { eu.kanade.tachiyomi.data.library.ToriiAltSources.load(context) }
    val findings by eu.kanade.tachiyomi.data.library.ToriiAltSources.findings.collectAsState()
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val perRow = if (columns > 0) columns else (maxWidth / 124.dp).toInt().coerceAtLeast(2)
        val rows = remember(items, perRow) { items.chunked(perRow) }
        val gap = if (perRow > 4) 8.dp else 14.dp
        FastScrollLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(top = 18.dp, bottom = 24.dp),
        ) {
            if (!searchQuery.isNullOrEmpty()) {
                item {
                    GlobalSearchItem(
                        modifier = Modifier.fillMaxWidth(),
                        searchQuery = searchQuery,
                        onClick = onGlobalSearchClicked,
                    )
                }
            }
            items(items = rows, key = { row -> row.first().id }, contentType = { "torii_shelf_row" }) { row ->
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 22.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        row.forEach { item ->
                            ShelfBook(
                                item = item,
                                selected = item.id in selection,
                                onClick = { onClick(item.libraryManga) },
                                onLongClick = { onLongClick(item.libraryManga) },
                                onClickContinueReading = onClickContinueReading
                                    ?.takeIf { item.unreadCount > 0 }
                                    ?.let { { it(item.libraryManga) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    ToriiBoard()
                    if (showTitle) {
                        Row(
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            row.forEach { item ->
                                ShelfLabel(
                                    item = item,
                                    finding = findings[item.id],
                                    showInfo = showInfo,
                                    onClick = { onClick(item.libraryManga) },
                                    onLongClick = { onLongClick(item.libraryManga) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfBook(
    item: LibraryItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onClickContinueReading: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Box(modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        MangaCover.Book(
            data = item.libraryManga.cover(),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (selected) Modifier.border(3.dp, colors.gold).alpha(0.7f) else Modifier),
        )
        if (item.unreadCount > 0) {
            ToriiRibbon(
                count = item.unreadCount,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = (-8).dp, y = (-4).dp),
            )
        }
        BadgeGroup(modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 6.dp)) {
            DownloadsBadge(count = item.badges.downloadCount)
            LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
        }
        if (onClickContinueReading != null) {
            ContinueReadingButton(
                size = 32.dp,
                iconSize = 20.dp,
                onClick = onClickContinueReading,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
            )
        }
    }
}

@Composable
private fun ShelfLabel(
    item: LibraryItem,
    finding: eu.kanade.tachiyomi.data.library.AltFinding?,
    showInfo: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val manga = item.libraryManga
    Column(modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Text(
            text = manga.manga.title,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onBackground,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (!showInfo) return@Column
        Row(modifier = Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            eu.kanade.presentation.manga.rememberToriiScore(manga.manga)?.let {
                Text("★ ${it.text}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.gold, maxLines = 1)
            }
            Text(
                text = "${manga.readCount}/${manga.totalChapters}",
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (finding != null) {
            Text(
                text = if (finding.reserve) {
                    "Sem a fonte atual. Tem em ${finding.sourceName}"
                } else {
                    "Cap. ${finding.latestText} em ${finding.sourceName}"
                },
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The shelf as a list: cover, title, score, chapters and age, and the red tag with what's new. */
@Composable
internal fun ToriiLibraryList(
    items: List<LibraryItem>,
    contentPadding: PaddingValues,
    selection: Set<Long>,
    onClick: (LibraryManga) -> Unit,
    onLongClick: (LibraryManga) -> Unit,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { eu.kanade.tachiyomi.data.library.ToriiAltSources.load(context) }
    val findings by eu.kanade.tachiyomi.data.library.ToriiAltSources.findings.collectAsState()
    val duplicates = remember(items) { duplicateIds(items) }
    FastScrollLazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding + PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
    ) {
        item {
            if (!searchQuery.isNullOrEmpty()) {
                GlobalSearchItem(
                    modifier = Modifier.fillMaxWidth(),
                    searchQuery = searchQuery,
                    onClick = onGlobalSearchClicked,
                )
            }
        }
        items(items = items, key = { it.id }, contentType = { "torii_library_row" }) { item ->
            ToriiLibraryRow(
                item = item,
                finding = findings[item.id],
                duplicate = item.id in duplicates,
                selected = item.id in selection,
                onClick = { onClick(item.libraryManga) },
                onLongClick = { onLongClick(item.libraryManga) },
            )
        }
    }
}

@Composable
private fun ToriiLibraryRow(
    item: LibraryItem,
    finding: eu.kanade.tachiyomi.data.library.AltFinding?,
    duplicate: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val manga = item.libraryManga
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectedBackground(selected)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .drawBehind {
                drawLine(colors.outlineVariant, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(data = manga.cover(), modifier = Modifier.width(48.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = manga.manga.title,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = colors.onBackground,
            )
            Row(
                modifier = Modifier.padding(top = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                eu.kanade.presentation.manga.rememberToriiScore(manga.manga)?.let {
                    Text("★ ${it.text}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.gold, maxLines = 1)
                }
                Meta(ToriiIcons.Book, "${manga.readCount}/${manga.totalChapters}")
                manga.latestUpload?.let { Meta(ToriiIcons.Clock, it.ago()) }
                if (item.downloadCount > 0) Meta(ToriiIcons.Download, item.downloadCount.toString())
                manga.forecast()?.let { (text, late) ->
                    Meta(ToriiIcons.Bell, text, if (late) colors.primary else null)
                }
            }
            if (finding != null) {
                val navigator = cafe.adriel.voyager.navigator.LocalNavigator.current
                Row(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                        .background(colors.primary.copy(alpha = 0.1f))
                        .clickable {
                            navigator?.push(mihon.feature.migration.config.MigrationConfigScreen(manga.id))
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(ToriiIcons.Sync, contentDescription = null, tint = colors.primary, modifier = Modifier.size(13.dp))
                    Text(
                        text = if (finding.reserve) {
                            "Fonte parada · continua em ${finding.sourceName}"
                        } else {
                            "Cap. ${finding.latestText} em ${finding.sourceName}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (duplicate) {
                Text(
                    text = "Repetido na estante",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (item.unreadCount > 0) {
            ToriiTag(if (item.unreadCount > 999) "999+" else item.unreadCount.toString())
        } else {
            Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                Icon(ToriiIcons.Check, contentDescription = "Em dia", tint = UpToDate, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun Meta(icon: ImageVector, text: String, tint: Color? = null) {
    val color = tint ?: MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
        Text(text, fontSize = 12.sp, color = color, maxLines = 1)
    }
}

private fun Instant.ago(): String {
    val diff = Clock.System.now() - this
    return when {
        diff < 1.hours -> "agora"
        diff < 1.days -> "${diff.inWholeHours} h"
        diff < 7.days -> "${diff.inWholeDays} d"
        diff < 30.days -> "${diff.inWholeDays / 7} sem"
        diff < 365.days -> "${diff.inWholeDays / 30} m"
        else -> "${diff.inWholeDays / 365} a"
    }
}

/** Torii: a title reduced to letters and digits, so the same work from two sources matches. */
private fun titleKey(title: String): String =
    Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9]"), "")

/** Torii: ids of shelf entries that are the same work as another entry, usually added from two sources. */
internal fun duplicateIds(items: List<LibraryItem>): Set<Long> =
    items.groupBy { titleKey(it.libraryManga.manga.title) }
        .filter { (key, group) -> key.length >= 3 && group.size > 1 }
        .values
        .flatten()
        .map { it.id }
        .toSet()

/**
 * Torii: when the next chapter should come, from the title's release rhythm, and whether it is late. Finished titles
 * and titles without a known rhythm get nothing.
 */
private fun LibraryManga.forecast(): Pair<String, Boolean>? {
    val status = manga.status.toInt()
    if (status == eu.kanade.tachiyomi.source.model.SManga.COMPLETED ||
        status == eu.kanade.tachiyomi.source.model.SManga.CANCELLED ||
        status == eu.kanade.tachiyomi.source.model.SManga.PUBLISHING_FINISHED
    ) {
        return null
    }
    val interval = kotlin.math.abs(manga.fetchInterval)
    if (interval <= 0) return null
    val last = latestUpload ?: return null
    val expected = last + interval.days
    val now = Clock.System.now()
    val grace = maxOf(2, interval / 2).days
    return when {
        now > expected + grace -> "atrasado ${(now - expected).inWholeDays} d" to true
        now >= expected -> "sai hoje?" to false
        else -> {
            val zone = java.time.ZoneId.systemDefault()
            val day = java.time.Instant.ofEpochMilli(expected.toEpochMilliseconds()).atZone(zone).toLocalDate()
            val today = java.time.LocalDate.now(zone)
            val daysUntil = java.time.temporal.ChronoUnit.DAYS.between(today, day)
            val label = when {
                daysUntil <= 0L -> "hoje"
                daysUntil == 1L -> "amanhã"
                daysUntil < 7L -> WEEKDAYS[day.dayOfWeek.value - 1]
                else -> "%02d/%02d".format(day.dayOfMonth, day.monthValue)
            }
            "prev. $label" to false
        }
    }
}

private val WEEKDAYS = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")
