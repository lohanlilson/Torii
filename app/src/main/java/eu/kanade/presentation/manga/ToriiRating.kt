package eu.kanade.presentation.manga

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.aallam.similarity.NormalizedLevenshtein
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mihon.app.di.appGraph
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.model.Manga
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Torii: a score from 0 to 10 and where it came from. */
@Immutable
data class ToriiScore(val score: Double, val site: String) {
    val text: String get() = String.format(Locale("pt", "BR"), "%.1f", score)
}

/**
 * Torii: the users' score of a title, from AniList and, when AniList doesn't know it (many manhwas), MangaUpdates.
 * A result only counts when its name matches the title, so a different work's score never shows. Kept on the device
 * for some days.
 */
object ToriiRating {

    private const val PREFS = "torii_ratings_v3"
    private val KEEP_FOR = TimeUnit.DAYS.toMillis(7)
    private val KEEP_MISS_FOR = TimeUnit.DAYS.toMillis(2)
    private val levenshtein = NormalizedLevenshtein()
    private val JSON_TYPE = "application/json".toMediaType()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun normalize(title: String): String =
        java.text.Normalizer.normalize(title.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()

    private fun sameWork(a: String, b: String): Boolean {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        if (levenshtein.similarity(x, y) >= 0.88) return true
        val (shorter, longer) = if (x.length <= y.length) x to y else y to x
        return shorter.length >= 12 && longer.startsWith(shorter)
    }

    /** Known score for [title], when already looked up; a miss is null too. */
    fun cached(context: Context, title: String): ToriiScore? {
        val raw = prefs(context).getString(normalize(title), null) ?: return null
        val parts = raw.split('|')
        val score = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
        return ToriiScore(score, parts.getOrNull(1).orEmpty())
    }

    /** Keeps a score found elsewhere (e.g. the "Mais avaliados" list) for [title]. */
    fun remember(context: Context, title: String, score: ToriiScore) {
        prefs(context).edit()
            .putString(normalize(title), "${score.score}|${score.site}|${System.currentTimeMillis()}")
            .apply()
    }

    suspend fun get(context: Context, manga: Manga): ToriiScore? = withContext(Dispatchers.IO) {
        val key = normalize(manga.title)
        val raw = prefs(context).getString(key, null)
        if (raw != null) {
            val parts = raw.split('|')
            val time = parts.getOrNull(2)?.toLongOrNull() ?: 0L
            val score = parts.getOrNull(0)?.toDoubleOrNull()
            val age = System.currentTimeMillis() - time
            if (score != null && age < KEEP_FOR) return@withContext ToriiScore(score, parts.getOrNull(1).orEmpty())
            if (score == null && age < KEEP_MISS_FOR) return@withContext null
        }

        val graph = context.appGraph
        var incomplete = false
        suspend fun <T> safe(block: suspend () -> T?): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            incomplete = true
            null
        }

        val found = semaphore.withPermit {
            // MangaDex knows the names in Portuguese and links to AniList and MangaUpdates
            safe { viaMangaDex(context, manga.title) } ?: run {
                val titles = buildList {
                    add(manga.title)
                    // The same title in the joined sources, often under another name
                    ToriiLinks.get(context, manga.id).forEach { id -> safe { graph.getMangaById.await(id) }?.let { add(it.title) } }
                    safe { graph.getAlternativeTitles.await(manga.title, manga) }?.let(::addAll)
                    // "Título: subtítulo" is often known by the first part only
                    manga.title.substringBefore(':').trim().takeIf { it.length >= 8 && it != manga.title }?.let(::add)
                }.distinctBy { normalize(it) }.take(6)
                titles.firstNotNullOfOrNull { title -> safe { mangaUpdates(context, title) } }
                    ?: titles.take(3).firstNotNullOfOrNull { title -> safe { anilist(context, title) } }
            }
        }
        // A lookup cut short (no internet, a site busy) is tried again next time instead of kept as "not found"
        if (found != null || !incomplete) {
            prefs(context).edit()
                .putString(key, "${found?.score ?: "x"}|${found?.site.orEmpty()}|${System.currentTimeMillis()}")
                .apply()
        }
        found ?: cached(context, manga.title)
    }

    /** AniList answers about 30 requests a minute; past that it refuses for a while. */
    private val aniListLock = kotlinx.coroutines.sync.Mutex()
    private var aniListLast = 0L
    private var aniListPausedUntil = 0L

    private suspend fun aniListTurn() {
        aniListLock.withLock {
            val now = System.currentTimeMillis()
            if (now < aniListPausedUntil) throw IllegalStateException("AniList busy")
            val wait = aniListLast + 2_200L - now
            if (wait > 0) kotlinx.coroutines.delay(wait)
            aniListLast = System.currentTimeMillis()
        }
    }

    private suspend fun aniListCall(context: Context, body: okhttp3.RequestBody): String {
        aniListTurn()
        val response = context.appGraph.networkHelper.client
            .newCall(POST("https://graphql.anilist.co", body = body))
            .await()
        response.use {
            if (it.code == 429) {
                aniListPausedUntil = System.currentTimeMillis() + 60_000L
                throw IllegalStateException("AniList busy")
            }
            if (!it.isSuccessful) throw IllegalStateException("AniList ${it.code}")
            return it.body.string()
        }
    }

    private val semaphore = Semaphore(2)

    private suspend fun viaMangaDex(context: Context, title: String): ToriiScore? {
        val graph = context.appGraph
        val url = "https://api.mangadex.org/manga?limit=5&title=" + java.net.URLEncoder.encode(title, "UTF-8") +
            "&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica&contentRating[]=pornographic"
        val response = runCatching { graph.networkHelper.client.newCall(GET(url)).awaitSuccess() }.getOrNull()
            ?: return null
        val data = graph.json.parseToJsonElement(response.body.string()).jsonObject["data"] as? JsonArray ?: return null
        for (node in data) {
            val attributes = (node as? JsonObject)?.get("attributes") as? JsonObject ?: continue
            val names = buildList {
                (attributes["title"] as? JsonObject)?.values?.forEach { (it as? JsonPrimitive)?.text()?.let(::add) }
                (attributes["altTitles"] as? JsonArray)?.forEach { alt ->
                    (alt as? JsonObject)?.values?.forEach { (it as? JsonPrimitive)?.text()?.let(::add) }
                }
            }
            if (names.none { sameWork(it, title) }) continue
            val links = attributes["links"] as? JsonObject
            val anilistId = (links?.get("al") as? JsonPrimitive)?.text()?.toIntOrNull()
            val muId = (links?.get("mu") as? JsonPrimitive)?.text()
            anilistId?.let { id -> runCatching { anilistById(context, id) }.getOrNull()?.let { return it } }
            muId?.let { id -> mangaUpdatesById(context, id)?.let { return it } }
        }
        return null
    }

    private suspend fun anilistById(context: Context, id: Int): ToriiScore? {
        val graph = context.appGraph
        val body = buildJsonObject {
            put("query", "query (${'$'}id: Int) { Media(id: ${'$'}id) { averageScore } }")
            putJsonObject("variables") { put("id", id) }
        }.toString().toRequestBody(JSON_TYPE)
        val text = aniListCall(context, body)
        val score = ((graph.json.parseToJsonElement(text).jsonObject["data"] as? JsonObject)
            ?.get("Media") as? JsonObject)?.get("averageScore") as? JsonPrimitive
        return score?.text()?.toDoubleOrNull()?.let { ToriiScore(it / 10.0, "AniList") }
    }

    /** MangaDex gives MangaUpdates' old id, in base 36; the API takes it as a number. */
    private suspend fun mangaUpdatesById(context: Context, id: String): ToriiScore? {
        val graph = context.appGraph
        val numeric = id.toLongOrNull(36) ?: return null
        val response = runCatching {
            graph.networkHelper.client.newCall(GET("https://api.mangaupdates.com/v1/series/$numeric")).awaitSuccess()
        }.getOrNull() ?: return null
        val score = graph.json.parseToJsonElement(response.body.string()).jsonObject["bayesian_rating"] as? JsonPrimitive
        return score?.text()?.toDoubleOrNull()?.takeIf { it > 0 }?.let { ToriiScore(it, "MangaUpdates") }
    }

    private suspend fun anilist(context: Context, title: String): ToriiScore? {
        val graph = context.appGraph
        val body = buildJsonObject {
            put(
                "query",
                """
                query (${'$'}search: String) {
                  Page(perPage: 6) {
                    media(search: ${'$'}search, type: MANGA, format_not: NOVEL) {
                      averageScore title { romaji english native } synonyms
                    }
                  }
                }
                """.trimIndent(),
            )
            putJsonObject("variables") { put("search", title) }
        }.toString().toRequestBody(JSON_TYPE)
        val media = graph.json.parseToJsonElement(aniListCall(context, body)).jsonObject["data"]?.jsonObject
            ?.get("Page")?.jsonObject?.get("media") as? JsonArray ?: return null
        for (node in media) {
            val item = node as? JsonObject ?: continue
            val score = (item["averageScore"] as? JsonPrimitive)?.text()?.toDoubleOrNull() ?: continue
            val names = buildList {
                (item["title"] as? JsonObject)?.values?.forEach { (it as? JsonPrimitive)?.text()?.let(::add) }
                (item["synonyms"] as? JsonArray)?.forEach { (it as? JsonPrimitive)?.text()?.let(::add) }
            }
            if (names.any { sameWork(it, title) }) return ToriiScore(score / 10.0, "AniList")
        }
        return null
    }

    private suspend fun mangaUpdates(context: Context, title: String): ToriiScore? {
        val graph = context.appGraph
        val body = buildJsonObject {
            put("search", title)
            put("perpage", 6)
        }.toString().toRequestBody(JSON_TYPE)
        val response = graph.networkHelper.client
            .newCall(POST("https://api.mangaupdates.com/v1/series/search", body = body))
            .awaitSuccess()
        val results = graph.json.parseToJsonElement(response.body.string()).jsonObject["results"]
            ?.jsonArray ?: return null
        for (node in results) {
            val item = node as? JsonObject ?: continue
            val record = item["record"] as? JsonObject ?: continue
            val score = (record["bayesian_rating"] as? JsonPrimitive)?.text()?.toDoubleOrNull() ?: continue
            if (score <= 0.0) continue
            val names = listOfNotNull(
                (item["hit_title"] as? JsonPrimitive)?.text(),
                (record["title"] as? JsonPrimitive)?.text(),
            )
            if (names.any { sameWork(it, title) }) return ToriiScore(score, "MangaUpdates")
        }
        return null
    }

    private fun JsonPrimitive.text(): String? = if (this is JsonNull) null else content.takeIf { it.isNotBlank() }
}

/** The score of [manga], looked up once it shows. */
@Composable
fun rememberToriiScore(manga: Manga): ToriiScore? {
    val context = LocalContext.current
    val rating by produceState(ToriiRating.cached(context, manga.title), manga.title) {
        value = ToriiRating.get(context, manga) ?: value
    }
    return rating
}

/** "★ 8,4 · AniList" on the manga screen, once found. */
@Composable
fun ToriiRatingRow(manga: Manga, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val rating by produceState(ToriiRating.cached(context, manga.title), manga.title) {
        value = ToriiRating.get(context, manga) ?: value
    }
    val score = rating ?: return
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "★ ${score.text}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = " · ${score.site}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** "★ 7,8" over a cover on the shelf. */
@Composable
fun ToriiRatingBadge(manga: Manga) {
    val score = rememberToriiScore(manga) ?: return
    tachiyomi.presentation.core.components.Badge(
        text = "★ ${score.text}",
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
        textColor = MaterialTheme.colorScheme.onBackground,
    )
}
