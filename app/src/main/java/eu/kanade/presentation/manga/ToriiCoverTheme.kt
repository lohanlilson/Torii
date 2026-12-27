package eu.kanade.presentation.manga

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.model.Manga
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf

/** The light behind the cover on the manga's page; null for the app's own. */
val LocalCoverGlow = compositionLocalOf<Color?> { null }

/**
 * Torii: the light behind the cover takes its color (purple for a purple cover, pink for a pink one). A cover with no
 * clear color (black and white, greys) keeps the app's own.
 */
@Composable
fun ToriiCoverTheme(manga: Manga, enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    val context = LocalContext.current
    val key = "${manga.id}|${manga.thumbnailUrl}|${manga.coverLastModified}"
    val seed by produceState(seeds[key], key) {
        if (value == null && key !in misses) {
            value = withContext(Dispatchers.Default) { seedOf(context, manga) }
            if (value != null) seeds[key] = value!! else misses.add(key)
        }
    }
    CompositionLocalProvider(LocalCoverGlow provides seed) { content() }
}

private val seeds = ConcurrentHashMap<String, Color>()
private val misses = ConcurrentHashMap.newKeySet<String>()

private suspend fun seedOf(context: android.content.Context, manga: Manga): Color? {
    return try {
        val request = ImageRequest.Builder(context)
            .data(manga)
            .size(64)
            .allowHardware(false)
            .build()
        val drawable = context.imageLoader.execute(request).image?.asDrawable(context.resources) ?: return null
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, 48, 48)
        drawable.draw(Canvas(bitmap))
        dominantColor(bitmap)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/** The most present lively color: hues weighted by how colorful and bright each pixel is. */
private fun dominantColor(bitmap: Bitmap): Color? {
    val bins = 24
    val weight = DoubleArray(bins)
    val red = DoubleArray(bins)
    val green = DoubleArray(bins)
    val blue = DoubleArray(bins)
    val hsv = FloatArray(3)
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    var counted = 0
    for (pixel in pixels) {
        if (android.graphics.Color.alpha(pixel) < 128) continue
        android.graphics.Color.colorToHSV(pixel, hsv)
        val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
        if (s < 0.25f || v < 0.2f) continue
        val bin = ((h / 360f) * bins).toInt().coerceIn(0, bins - 1)
        val w = (s * v).toDouble()
        weight[bin] += w
        red[bin] += android.graphics.Color.red(pixel) * w
        green[bin] += android.graphics.Color.green(pixel) * w
        blue[bin] += android.graphics.Color.blue(pixel) * w
        counted++
    }
    // Too few colorful pixels: a grey or black-and-white cover
    if (counted < pixels.size / 12) return null
    val best = weight.indices.maxByOrNull { weight[it] } ?: return null
    if (weight[best] <= 0.0) return null
    return Color(
        red = (red[best] / weight[best]).toFloat() / 255f,
        green = (green[best] / weight[best]).toFloat() / 255f,
        blue = (blue[best] / weight[best]).toFloat() / 255f,
    )
}
