package tachiyomi.presentation.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Scale
import dev.zacsweers.metro.HasMemberInjections
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.util.system.dpToPx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.core.metro.metroGraph
import mihon.presentation.widget.di.PresentationWidgetGraph
import tachiyomi.core.common.Constants
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.presentation.widget.components.CoverHeight
import tachiyomi.presentation.widget.components.CoverWidth
import tachiyomi.presentation.widget.components.UpdatesMangaCover

private val Paper = Color(0xFFF6F1E7)
private val Ink = Color(0xFF1D1A2E)
private val Carmine = Color(0xFFA61E2E)

/** Torii: home screen widget with the manga read last; a tap opens the chapter where the reading stopped. */
@HasMemberInjections
class ContinueReadingGlanceWidget : GlanceAppWidget() {

    @Inject private lateinit var getNextChapters: GetNextChapters

    @Inject private lateinit var getManga: GetManga

    @Inject private lateinit var preferences: SecurityPreferences

    private data class Data(val title: String, val chapter: String, val cover: Bitmap?)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        context.metroGraph<PresentationWidgetGraph>().inject(this)
        val locked = preferences.useAuthenticator.get()
        val data = if (locked) null else withContext(Dispatchers.IO) { load(context) }
        provideContent { Content(context, data, locked) }
    }

    private suspend fun load(context: Context): Data? {
        val chapter = getNextChapters.await(onlyUnread = false).firstOrNull() ?: return null
        val manga = getManga.await(chapter.mangaId) ?: return null
        val request = ImageRequest.Builder(context)
            .data(
                MangaCover(
                    mangaId = manga.id,
                    sourceId = manga.source,
                    isMangaFavorite = manga.favorite,
                    url = manga.thumbnailUrl,
                    lastModified = manga.coverLastModified,
                ),
            )
            .memoryCachePolicy(CachePolicy.DISABLED)
            .size(CoverWidth.value.toInt().dpToPx, CoverHeight.value.toInt().dpToPx)
            .scale(Scale.FILL)
            .build()
        val cover = runCatching {
            context.imageLoader.execute(request).image?.asDrawable(context.resources)?.toBitmap()
        }.getOrNull()
        return Data(manga.title, chapter.name, cover)
    }

    @Composable
    private fun Content(context: Context, data: Data?, locked: Boolean) {
        val intent = Intent(context, Class.forName(Constants.MAIN_ACTIVITY)).apply {
            action = if (data != null) Constants.SHORTCUT_CONTINUE_READING else Constants.SHORTCUT_LIBRARY
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(16.dp)
                .background(Paper)
                .padding(10.dp)
                .clickable(actionStartActivity(intent)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (data != null) {
                UpdatesMangaCover(cover = data.cover)
                Spacer(GlanceModifier.width(12.dp))
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "鳥居 · CONTINUAR LENDO",
                    style = TextStyle(color = ColorProvider(Carmine), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    text = when {
                        locked -> "Torii bloqueado"
                        data == null -> "Nada lido ainda"
                        else -> data.title
                    },
                    maxLines = 2,
                    style = TextStyle(color = ColorProvider(Ink), fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.padding(top = 2.dp),
                )
                Text(
                    text = data?.chapter ?: "Toque para abrir a estante",
                    maxLines = 1,
                    style = TextStyle(color = ColorProvider(Ink.copy(alpha = 0.7f)), fontSize = 13.sp),
                    modifier = GlanceModifier.padding(top = 2.dp),
                )
            }
        }
    }
}

class ContinueReadingGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget
        get() = ContinueReadingGlanceWidget()
}

/** Torii: refreshes the "Continuar lendo" widgets, for the app module, which doesn't see Glance. */
object ContinueReadingWidgets {
    suspend fun refresh(context: Context) {
        runCatching { ContinueReadingGlanceWidget().updateAll(context) }
        runCatching { PendingReadingGlanceWidget().updateAll(context) }
    }
}
