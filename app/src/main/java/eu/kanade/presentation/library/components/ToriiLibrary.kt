package eu.kanade.presentation.library.components

import androidx.compose.foundation.background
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
private fun Meta(icon: ImageVector, text: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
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

