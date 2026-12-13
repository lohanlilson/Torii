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
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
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
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.MangaCover

private val Paper = Color(0xFFF4EEE2)
private val Ink = Color(0xFF1A1714)
private val Muted = Color(0xFF6E655B)
private val Rule = Color(0xFFD9CFBE)
private val Carmine = Color(0xFFA61E2E)

/**
 * Torii: large home screen widget with every title that has chapters to read, newest first, scrolling. A tap on a
 * title opens it in the app.
 */
@HasMemberInjections
class PendingReadingGlanceWidget : GlanceAppWidget() {

    @Inject private lateinit var getLibraryManga: GetLibraryManga

    @Inject private lateinit var preferences: SecurityPreferences

    private data class Item(val id: Long, val title: String, val unread: Long, val read: Long, val cover: Bitmap?)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        context.metroGraph<PresentationWidgetGraph>().inject(this)
        val locked = preferences.useAuthenticator.get()
        val items = if (locked) emptyList() else withContext(Dispatchers.IO) { load(context) }
        provideContent { Content(context, items, locked) }
    }

    private suspend fun load(context: Context): List<Item> {
        val pending = getLibraryManga.await()
            .distinctBy { it.id }
            .filter { it.unreadCount > 0 }
            .sortedByDescending { it.latestUpload }
            .take(MAX_ITEMS)
        return pending.map { manga ->
            val request = ImageRequest.Builder(context)
                .data(
                    MangaCover(
                        mangaId = manga.id,
                        sourceId = manga.manga.source,
                        isMangaFavorite = true,
                        url = manga.manga.thumbnailUrl,
                        lastModified = manga.manga.coverLastModified,
                    ),
                )
                .memoryCachePolicy(CachePolicy.DISABLED)
                .size(COVER_WIDTH.dpToPx, COVER_HEIGHT.dpToPx)
                .scale(Scale.FILL)
                .build()
            val cover = runCatching {
                context.imageLoader.execute(request).image?.asDrawable(context.resources)?.toBitmap()
            }.getOrNull()
            Item(manga.id, manga.manga.title, manga.unreadCount, manga.readCount, cover)
        }
    }

    @Composable
    private fun Content(context: Context, items: List<Item>, locked: Boolean) {
        val openLibrary = Intent(context, Class.forName(Constants.MAIN_ACTIVITY)).apply {
            action = Constants.SHORTCUT_LIBRARY
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(16.dp)
                .background(Paper)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity(openLibrary)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "鳥居 · PARA LER",
                    style = TextStyle(color = ColorProvider(Carmine), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.defaultWeight(),
                )
                Text(
                    text = if (items.isEmpty()) "" else "${items.sumOf { it.unread }} capítulos",
                    style = TextStyle(color = ColorProvider(Muted), fontSize = 11.sp),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            Box(modifier = GlanceModifier.fillMaxWidth().height(2.dp).background(Ink)) {}
            when {
                locked -> Message("Torii bloqueado")
                items.isEmpty() -> Message("Tudo em dia na sua estante")
                else -> LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(items, itemId = { it.id }) { item -> PendingRow(context, item) }
                }
            }
        }
    }

    @Composable
    private fun Message(text: String) {
        Text(
            text = text,
            style = TextStyle(color = ColorProvider(Ink), fontSize = 15.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.padding(top = 12.dp),
        )
    }

    @Composable
    private fun PendingRow(context: Context, item: Item) {
        val open = Intent(context, Class.forName(Constants.MAIN_ACTIVITY)).apply {
            action = Constants.SHORTCUT_MANGA
            putExtra(Constants.MANGA_EXTRA, item.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            // A distinct intent per title, so each row opens its own manga
            data = android.net.Uri.parse("torii://manga/${item.id}")
        }
        Column(modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity(open))) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.cover != null) {
                    Image(
                        provider = ImageProvider(item.cover),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier.size(COVER_WIDTH.dp, COVER_HEIGHT.dp).cornerRadius(3.dp),
                    )
                } else {
                    Box(modifier = GlanceModifier.size(COVER_WIDTH.dp, COVER_HEIGHT.dp).background(Rule)) {}
                }
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = item.title,
                        maxLines = 2,
                        style = TextStyle(color = ColorProvider(Ink), fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = "${item.read} lidos",
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp),
                    )
                }
                Spacer(GlanceModifier.width(8.dp))
                Box(
                    modifier = GlanceModifier.size(36.dp).cornerRadius(18.dp).background(Carmine),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (item.unread > 99) "99+" else "+${item.unread}",
                        style = TextStyle(color = ColorProvider(Paper), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    )
                }
            }
            Box(modifier = GlanceModifier.fillMaxWidth().height(1.dp).background(Rule)) {}
        }
    }

    companion object {
        private const val MAX_ITEMS = 25
        private const val COVER_WIDTH = 36
        private const val COVER_HEIGHT = 52
    }
}

class PendingReadingGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget
        get() = PendingReadingGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetManager.onWidgetEnabled(glanceAppWidget)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetManager.onWidgetDisabled(glanceAppWidget)
    }
}
