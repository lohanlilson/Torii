package eu.kanade.presentation.manga

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tachiyomi.presentation.core.icons.ToriiIcons
import tachiyomi.presentation.core.theme.ToriiDisplayFont

/** Torii: a chapter of a joined source that the manga's own source doesn't have yet. */
@Immutable
data class ExtraChapter(
    val mangaId: Long,
    val chapterId: Long,
    val number: Double,
    val name: String,
    val sourceName: String,
    val read: Boolean,
)

/** Torii: what the manga screen shows of the sources joined to the manga. */
@Immutable
data class ToriiMangaExtras(
    val onJoinSource: (() -> Unit)? = null,
    val joinedSources: List<String> = emptyList(),
    val extras: List<ExtraChapter> = emptyList(),
    val onOpenExtra: (ExtraChapter) -> Unit = {},
    val onUnjoin: () -> Unit = {},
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

/** Torii: under "Sumário", the chapters ahead in the joined sources, each read right from its source. */
@Composable
internal fun ToriiExtraChaptersBlock() {
    val extras = LocalToriiMangaExtras.current
    if (extras.joinedSources.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .border(1.dp, colors.outlineVariant)
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(ToriiIcons.Torii, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
            Text(
                text = "Junto com " + extras.joinedSources.joinToString(", "),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = extras.onUnjoin) { Text("Separar", fontSize = 12.sp) }
        }
        if (extras.extras.isEmpty()) {
            Text(
                text = "Nenhum capítulo à frente por lá agora.",
                fontSize = 13.sp,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        } else {
            Text(
                text = "${extras.extras.size} ${if (extras.extras.size == 1) "capítulo à frente" else "capítulos à frente"}",
                fontFamily = ToriiDisplayFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp,
            )
            extras.extras.forEach { chapter ->
                val dots = colors.outlineVariant
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { extras.onOpenExtra(chapter) }
                        .padding(vertical = 10.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatNumber(chapter.number),
                        fontFamily = ToriiDisplayFont,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = if (chapter.read) colors.onSurfaceVariant else colors.primary,
                        modifier = Modifier.width(44.dp),
                    )
                    Text(
                        text = chapter.name,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        color = if (chapter.read) colors.onSurfaceVariant else colors.onBackground,
                    )
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                            .height(4.dp),
                    ) {
                        val r = 1.dp.toPx()
                        var x = r
                        while (x < size.width) {
                            drawCircle(dots, radius = r, center = Offset(x, size.height - r))
                            x += 5.dp.toPx()
                        }
                    }
                    Text(chapter.sourceName, fontSize = 11.sp, color = colors.onSurfaceVariant, maxLines = 1)
                    Icon(
                        imageVector = if (chapter.read) ToriiIcons.Check else ToriiIcons.Play,
                        contentDescription = null,
                        tint = if (chapter.read) colors.onSurfaceVariant else colors.primary,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(14.dp),
                    )
                }
            }
        }
    }
}
