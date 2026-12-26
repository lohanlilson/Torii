package eu.kanade.presentation.manga

import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.relativeDateText
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.MangaChapterListItem
import eu.kanade.tachiyomi.data.download.model.Download
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.Warning
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.presentation.core.icons.ToriiIcons

/** Torii: a chapter of a joined source that the manga's own source doesn't have yet. */
@Immutable
data class ExtraChapter(
    val manga: Manga,
    val chapter: Chapter,
    val sourceName: String,
)

/** Torii: what the manga screen shows of the sources joined to the manga, and where the reading goes on from. */
@Immutable
data class ToriiMangaExtras(
    val onJoinSource: (() -> Unit)? = null,
    val joinedSources: List<String> = emptyList(),
    val extras: List<ExtraChapter> = emptyList(),
    val downloadStates: Map<Long, Download.State> = emptyMap(),
    val downloadProgress: (chapterId: Long) -> Int = { 0 },
    val onOpenExtra: (ExtraChapter) -> Unit = {},
    val onToggleReadExtra: (ExtraChapter) -> Unit = {},
    val onDownloadExtra: (ExtraChapter, ChapterDownloadAction) -> Unit = { _, _ -> },
    /** Number of the next chapter to read; null when everything is read. */
    val nextNumber: Double? = null,
    val started: Boolean = false,
    val nextUpdateDays: Int? = null,
    val onEditInterval: (() -> Unit)? = null,
)

val LocalToriiMangaExtras = compositionLocalOf { ToriiMangaExtras() }

/**
 * Torii: which manga of other sources are joined to a manga of the shelf, kept on the device. The chapters that the
 * joined ones have ahead show in the manga's table of contents, and what's read in one is marked in the other.
 */
object ToriiLinks {
    private const val PREFS = "torii_links"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(context: Context, mangaId: Long): List<Long> =
        prefs(context).getString(mangaId.toString(), null)
            ?.split(',')
            ?.mapNotNull { it.toLongOrNull() }
            .orEmpty()

    fun all(context: Context): Map<Long, List<Long>> =
        prefs(context).all.keys.mapNotNull { it.toLongOrNull() }.associateWith { get(context, it) }

    fun add(context: Context, mangaId: Long, joinedId: Long) {
        val ids = (get(context, mangaId) + joinedId).distinct().filter { it != mangaId }
        prefs(context).edit().putString(mangaId.toString(), ids.joinToString(",")).apply()
    }

    fun set(context: Context, mangaId: Long, joinedIds: List<Long>) {
        val ids = joinedIds.distinct().filter { it != mangaId }
        if (ids.isEmpty()) clear(context, mangaId)
        else prefs(context).edit().putString(mangaId.toString(), ids.joinToString(",")).apply()
    }

    fun clear(context: Context, mangaId: Long) {
        prefs(context).edit().remove(mangaId.toString()).apply()
    }
}

internal fun formatNumber(number: Double): String =
    if (number % 1.0 == 0.0) number.toLong().toString() else number.toString()

/** Torii: keep reading from the next chapter, and the shelf's heart. */
@Composable
internal fun ToriiReadRow(
    favorite: Boolean,
    onContinueReading: () -> Unit,
    onAddToLibraryClicked: () -> Unit,
    onEditCategory: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val extras = LocalToriiMangaExtras.current
    val colors = MaterialTheme.colorScheme
    val next = extras.nextNumber
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 16.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onContinueReading,
            enabled = next != null,
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
        ) {
            if (next != null) {
                Icon(ToriiIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            val number = next?.takeIf { it >= 0 }?.let { " · Cap. " + formatNumber(it) }.orEmpty()
            Text(
                text = when {
                    next == null -> "Tudo lido"
                    extras.started -> "Continuar$number"
                    else -> "Começar$number"
                },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(4.dp))
                .border(1.dp, if (favorite) colors.primary else colors.outline, RoundedCornerShape(4.dp))
                .combinedClickable(
                    role = Role.Button,
                    onClick = onAddToLibraryClicked,
                    onLongClick = onEditCategory,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (favorite) ToriiIcons.HeartFilled else ToriiIcons.Heart,
                contentDescription = if (favorite) "Na estante" else "Adicionar à estante",
                tint = if (favorite) colors.primary else colors.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Torii: the title's source and how many are joined to it, in one line. */
@Composable
internal fun ToriiSourcesLine(
    sourceName: String,
    missing: Boolean,
    onSourceClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = LocalToriiMangaExtras.current
    val colors = MaterialTheme.colorScheme
    val joined = extras.joinedSources.size
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (missing) MaterialSymbols.RoundedFilled.Warning else ToriiIcons.Globe,
            contentDescription = null,
            tint = if (missing) colors.error else colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = sourceName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable(onClick = onSourceClick)
                    .padding(vertical = 12.dp),
            )
            if (joined > 0) {
                Text(
                    text = if (joined == 1) "+ 1 fonte" else "+ $joined fontes",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        extras.onJoinSource?.let {
            TextButton(onClick = it) { Text(if (joined > 0) "Gerenciar" else "Juntar fonte") }
        }
    }
}

/** Torii: a chapter of a joined source, in the same list as the others, with its source underneath. */
@Composable
internal fun ToriiExtraChapterItem(
    extra: ExtraChapter,
    enabled: Boolean,
    showNumberOnly: Boolean,
    chapterSwipeStartAction: LibraryPreferences.ChapterSwipeAction,
    chapterSwipeEndAction: LibraryPreferences.ChapterSwipeAction,
) {
    val extras = LocalToriiMangaExtras.current
    val chapter = extra.chapter
    val number = formatNumber(chapter.chapterNumber)
    val state = extras.downloadStates[chapter.id] ?: Download.State.NOT_DOWNLOADED
    // A bookmark there would be out of sight here
    fun allowed(action: LibraryPreferences.ChapterSwipeAction) =
        if (action == LibraryPreferences.ChapterSwipeAction.ToggleBookmark) LibraryPreferences.ChapterSwipeAction.Disabled else action
    MangaChapterListItem(
        title = if (showNumberOnly) "Capítulo $number" else chapter.name,
        date = relativeDateText(chapter.dateUpload),
        chapterNumber = number,
        readProgress = chapter.lastPageRead.takeIf { !chapter.read && it > 0L }?.let { "Página ${it + 1}" },
        scanlator = extra.sourceName,
        read = chapter.read,
        bookmark = false,
        selected = false,
        downloadIndicatorEnabled = enabled,
        downloadStateProvider = { state },
        downloadProgressProvider = { extras.downloadProgress(chapter.id) },
        chapterSwipeStartAction = allowed(chapterSwipeStartAction),
        chapterSwipeEndAction = allowed(chapterSwipeEndAction),
        onLongClick = {},
        onClick = { if (enabled) extras.onOpenExtra(extra) },
        onDownloadClick = { extras.onDownloadExtra(extra, it) },
        onChapterSwipe = { action ->
            when (action) {
                LibraryPreferences.ChapterSwipeAction.ToggleRead -> extras.onToggleReadExtra(extra)
                LibraryPreferences.ChapterSwipeAction.Download -> extras.onDownloadExtra(
                    extra,
                    when (state) {
                        Download.State.ERROR, Download.State.NOT_DOWNLOADED -> ChapterDownloadAction.START_NOW
                        Download.State.QUEUE, Download.State.DOWNLOADING -> ChapterDownloadAction.CANCEL
                        Download.State.DOWNLOADED -> ChapterDownloadAction.DELETE
                    },
                )
                else -> {}
            }
        },
    )
}
