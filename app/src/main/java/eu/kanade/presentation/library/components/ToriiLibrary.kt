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

/** Torii: green of the "up to date" check, readable on paper and on ink. */
private val UpToDate = Color(0xFF7FA376)

private fun LibraryManga.cover() = MangaCoverData(
    mangaId = manga.id,
    sourceId = manga.source,
    isMangaFavorite = manga.favorite,
    url = manga.thumbnailUrl,
    lastModified = manga.coverLastModified,
)

/**
 * The top of the shelf: 棚 Estante, how many new chapters there are and the "Continuar lendo" card for the manga read
 * last that still has chapters to read.
 */
@Composable
internal fun ToriiLibraryHeader(
    allItems: List<LibraryItem>,
    onOpenManga: (Long) -> Unit,
    onResume: (LibraryManga) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val newChapters = allItems.sumOf { it.unreadCount }
    val titlesWithNew = allItems.count { it.unreadCount > 0 }
    val resume = remember(allItems) {
        allItems
            .filter { it.libraryManga.lastRead != null && it.unreadCount > 0 }
            .maxByOrNull { it.libraryManga.lastRead!! }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("棚", fontFamily = ToriiDisplayFont, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, color = colors.primary)
            Text(
                "Estante",
                fontFamily = ToriiDisplayFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 40.sp,
                lineHeight = 42.sp,
                color = colors.onBackground,
            )
        }
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(ToriiIcons.Bell, contentDescription = null, tint = colors.primary, modifier = Modifier.size(15.dp))
            Text(
                text = when {
                    newChapters == 0L -> "Tudo em dia na sua estante"
                    titlesWithNew == 1 -> "$newChapters ${if (newChapters == 1L) "capítulo novo" else "capítulos novos"} em 1 título"
                    else -> "$newChapters capítulos novos em $titlesWithNew títulos"
                },
                fontSize = 13.sp,
                color = colors.onSurfaceVariant,
            )
        }
        val duplicates = remember(allItems) { duplicateIds(allItems).size }
        if (duplicates > 0) {
            Text(
                text = "$duplicates entradas repetidas na estante (mesmo título em fontes diferentes)",
                fontSize = 12.sp,
                color = colors.primary,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp),
            )
        }
        if (resume != null) {
            ContinueCard(resume, onOpen = { onOpenManga(resume.id) }, onResume = { onResume(resume.libraryManga) })
        }
        Box(
            modifier = Modifier
                .padding(start = 20.dp, end = 20.dp, top = 14.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(colors.onBackground),
        )
    }
}

@Composable
private fun ContinueCard(item: LibraryItem, onOpen: () -> Unit, onResume: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val manga = item.libraryManga
    val total = manga.totalChapters.coerceAtLeast(1)
    Row(
        modifier = Modifier
            .padding(start = 20.dp, end = 20.dp, top = 14.dp)
            .fillMaxWidth()
            .background(colors.surfaceContainerLowest)
            .border(1.dp, colors.outlineVariant)
            .combinedClickable(onClick = onOpen)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .shadow(4.dp)
                .background(colors.background)
                .padding(4.dp),
        ) {
            MangaCover.Book(data = manga.cover(), modifier = Modifier.width(60.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "CONTINUAR LENDO",
                fontSize = 10.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
            )
            Text(
                manga.manga.title,
                fontFamily = ToriiDisplayFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = colors.onBackground,
            )
            Text(
                "${manga.readCount} de ${manga.totalChapters} lidos · ${item.unreadCount} " +
                    if (item.unreadCount == 1L) "novo" else "novos",
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(colors.outlineVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(manga.readCount.toFloat() / total)
                        .fillMaxHeight()
                        .background(colors.primary),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.onBackground)
                .combinedClickable(role = Role.Button, onClickLabel = "Continuar a leitura", onClick = onResume),
            contentAlignment = Alignment.Center,
        ) {
            Icon(ToriiIcons.Play, contentDescription = "Continuar a leitura", tint = colors.background, modifier = Modifier.size(16.dp))
        }
    }
}

/** The categories as a vertical ruler at the left of the shelf, each with its symbol. */
@Composable
internal fun ToriiCategoryRail(
    categories: List<Category>,
    currentPage: Int,
    getItemCountForCategory: (Category) -> Int?,
    onClick: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(top = 8.dp, start = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        categories.forEachIndexed { index, category ->
            val selected = index == currentPage
            val tint = if (selected) colors.primary else colors.onSurfaceVariant
            val count = getItemCountForCategory(category)
            Column(
                modifier = Modifier
                    .width(44.dp)
                    .drawBehind {
                        if (selected) {
                            val x = size.width - 1.5.dp.toPx()
                            drawLine(colors.primary, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx())
                        }
                    }
                    .combinedClickable(role = Role.Tab, onClick = { onClick(index) })
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(categoryIcon(category.visualName), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                VerticalText(
                    text = if (count != null) "${category.visualName}  $count" else category.visualName,
                    color = if (selected) colors.onBackground else colors.onSurfaceVariant,
                )
            }
        }
    }
}

private fun categoryIcon(name: String): ImageVector {
    val key = Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    return when {
        key.startsWith("lend") || key.startsWith("reading") -> ToriiIcons.Book
        key.startsWith("favorit") -> ToriiIcons.Heart
        key.startsWith("conclu") || key.startsWith("complet") || key.startsWith("lido") ||
            key.startsWith("finaliz") -> ToriiIcons.Check
        key.startsWith("padr") || key == "default" -> ToriiIcons.Shelf
        else -> ToriiIcons.Bookmark
    }
}

/** Text written from bottom to top, like the spine labels of a book. */
@Composable
private fun VerticalText(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontFamily = ToriiDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 14.sp,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints())
                layout(placeable.height, placeable.width) {
                    placeable.place(
                        x = (placeable.height - placeable.width) / 2,
                        y = (placeable.width - placeable.height) / 2,
                    )
                }
            }
            .rotate(-90f),
    )
}

/** The shelf as a numbered list: number, cover, title, chapters and age, and the red stamp with what's new. */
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
        contentPadding = contentPadding + PaddingValues(start = 10.dp, end = 20.dp, bottom = 24.dp),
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
            val index = items.indexOf(item) + 1
            ToriiLibraryRow(
                index = index,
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
    index: Int,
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
        Text(
            text = index.toString().padStart(2, '0'),
            fontFamily = ToriiDisplayFont,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp,
            color = colors.outlineVariant,
            modifier = Modifier.width(32.dp),
        )
        MangaCover.Book(data = manga.cover(), modifier = Modifier.width(44.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = manga.manga.title,
                fontFamily = ToriiDisplayFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = colors.onBackground,
            )
            Row(
                modifier = Modifier.padding(top = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .rotate(-8f)
                    .border(2.dp, colors.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (item.unreadCount > 99) "99+" else "+${item.unreadCount}",
                    fontFamily = ToriiDisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (item.unreadCount > 9) 11.sp else 13.sp,
                    color = colors.primary,
                )
            }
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
