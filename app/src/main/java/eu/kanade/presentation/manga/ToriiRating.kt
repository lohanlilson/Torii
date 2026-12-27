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
import tachiyomi.presentation.core.components.gold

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

    private const val PREFS = "torii_ratings_v5"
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
            safe { viaMangaDex(context, manga.title) } ?: safe { viaAuthors(context, manga) } ?:
                safe { viaTranslation(context, manga.title) } ?: run {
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
        // MangaDex sends browser-like clients to a challenge page; it wants the app to name itself
        val response = graph.networkHelper.client.newCall(GET(url, MANGADEX_HEADERS)).awaitSuccess()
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

    /**
     * Manhwas are often only known by their English name. Their authors, though, are written the same way: the works
     * of the author (and of the artist) on MangaUpdates narrow it to the one, or the one whose name is the same in
     * English ("Regressão Absoluta" and "Absolute Regression").
     */
    private suspend fun viaAuthors(context: Context, manga: Manga): ToriiScore? {
        val names = listOfNotNull(manga.author, manga.artist)
            .flatMap { it.split(',', '/', '&', ';') }
            .map { it.trim() }
            .filter { it.length >= 3 && !it.contains("desconhecid", ignoreCase = true) }
            .distinctBy { squash(it) }
            .take(2)
        if (names.isEmpty()) return null
        val works = names.mapNotNull { authorWorks(context, it) }
        if (works.isEmpty()) return null
        val shared = works.map { it.keys }.reduce { a, b -> a intersect b }
        val pool = when {
            works.size > 1 && shared.size == 1 -> return mangaUpdatesById(context, shared.first())
            works.size > 1 && shared.isNotEmpty() -> works.first().filterKeys { it in shared }
            else -> works.fold(emptyMap<Long, String>()) { acc, map -> acc + map }
        }
        if (pool.size == 1) return mangaUpdatesById(context, pool.keys.first())
        // Several works: the one whose words look like the title's ("absoluta" / "absolute")
        val scored = pool.map { (id, title) -> id to likeness(manga.title, title) }.sortedByDescending { it.second }
        val best = scored.firstOrNull() ?: return null
        if (best.second < 0.5 || (scored.getOrNull(1)?.second ?: 0.0) == best.second) return null
        return mangaUpdatesById(context, best.first)
    }

    /**
     * Many Portuguese names are a plain translation of the English one ("Despertar em Tempo Integral" is
     * "Full-Time Awakening"): the title is put in English and looked up on MangaUpdates, keeping only a result whose
     * words are the same.
     */
    private suspend fun viaTranslation(context: Context, title: String): ToriiScore? {
        val graph = context.appGraph
        val english = toEnglish(context, title) ?: return null

        val body = buildJsonObject { put("search", english) }.toString().toRequestBody(JSON_TYPE)
        val found = graph.networkHelper.client
            .newCall(POST("https://api.mangaupdates.com/v1/series/search", body = body))
            .awaitSuccess()
        val results = graph.json.parseToJsonElement(found.body.string()).jsonObject["results"] as? JsonArray
            ?: return null
        for (node in results.take(8)) {
            val item = node as? JsonObject ?: continue
            val record = item["record"] as? JsonObject ?: continue
            val names = listOfNotNull(
                (item["hit_title"] as? JsonPrimitive)?.text(),
                (record["title"] as? JsonPrimitive)?.text(),
            )
            if (names.any { it.contains("(Novel)", ignoreCase = true) }) continue
            val score = (record["bayesian_rating"] as? JsonPrimitive)?.text()?.toDoubleOrNull() ?: continue
            if (score <= 0.0) continue
            val same = names.any { sameWork(it, english) || (likeness(english, it) >= 0.75 && likeness(it, english) >= 0.6) }
            if (same) return ToriiScore(score, "MangaUpdates")
        }
        return null
    }

    /** [title] in English, by the translator; null when it's the same or there's none. */
    internal suspend fun toEnglish(context: Context, title: String): String? = withContext(Dispatchers.IO) {
        val graph = context.appGraph
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=t&q=" +
            java.net.URLEncoder.encode(title, "UTF-8")
        val response = graph.networkHelper.client.newCall(GET(url)).awaitSuccess()
        ((graph.json.parseToJsonElement(response.body.string()) as? JsonArray)
            ?.firstOrNull() as? JsonArray)
            ?.mapNotNull { ((it as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.text() }
            ?.joinToString("")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && normalize(it) != normalize(title) }
    }

    /** The title on MangaUpdates, among its author's works, closest to [english]. */
    internal suspend fun authorTitle(context: Context, manga: Manga, english: String): String? = withContext(Dispatchers.IO) {
        listOfNotNull(manga.author, manga.artist)
            .flatMap { it.split(',', '/', '&', ';') }
            .map { it.trim() }
            .filter { it.length >= 3 && !it.contains("desconhecid", ignoreCase = true) && !it.contains("unknown", ignoreCase = true) }
            .distinct()
            .take(2)
            .flatMap { authorWorks(context, it)?.values.orEmpty() }
            .distinct()
            .map { it to likeness(english, it) }
            .filter { it.second >= 0.6 }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun squash(name: String) = normalize(name).replace(" ", "")

    /** MangaUpdates' works of [author], without novels, by id. Null when the author isn't found. */
    private suspend fun authorWorks(context: Context, author: String): Map<Long, String>? {
        val graph = context.appGraph
        val search = buildJsonObject { put("search", author) }.toString().toRequestBody(JSON_TYPE)
        val found = graph.networkHelper.client
            .newCall(POST("https://api.mangaupdates.com/v1/authors/search", body = search)).awaitSuccess()
        val results = graph.json.parseToJsonElement(found.body.string()).jsonObject["results"] as? JsonArray
            ?: return null
        val record = results.asSequence()
            .mapNotNull { (it as? JsonObject)?.get("record") as? JsonObject }
            .firstOrNull { rec ->
                val name = (rec["name"] as? JsonPrimitive)?.text() ?: return@firstOrNull false
                levenshtein.similarity(squash(name), squash(author)) >= 0.75
            } ?: return null
        val id = (record["id"] as? JsonPrimitive)?.text() ?: return null
        val body = buildJsonObject { put("orderby", "year") }.toString().toRequestBody(JSON_TYPE)
        val list = graph.networkHelper.client
            .newCall(POST("https://api.mangaupdates.com/v1/authors/$id/series", body = body)).awaitSuccess()
        val series = graph.json.parseToJsonElement(list.body.string()).jsonObject["series_list"] as? JsonArray
            ?: return null
        return series.mapNotNull { node ->
            val item = node as? JsonObject ?: return@mapNotNull null
            val title = (item["title"] as? JsonPrimitive)?.text() ?: return@mapNotNull null
            if (title.contains("(Novel)", ignoreCase = true)) return@mapNotNull null
            val seriesId = (item["series_id"] as? JsonPrimitive)?.text()?.toLongOrNull() ?: return@mapNotNull null
            seriesId to title
        }.toMap().takeIf { it.isNotEmpty() }
    }

    /** Share of the title's words that have a look-alike in [other], e.g. "regressao" and "regression". */
    private fun likeness(title: String, other: String): Double {
        val stop = setOf(
            "de", "da", "do", "das", "dos", "a", "o", "as", "os", "e", "um", "uma", "se",
            "the", "of", "to", "and", "an", "in", "as", "for", "with", "into",
        )
        val mine = normalize(title).split(' ').filter { it.length >= 3 && it !in stop }
        val theirs = normalize(other).split(' ').filter { it.length >= 3 && it !in stop }
        if (mine.isEmpty() || theirs.isEmpty()) return 0.0
        val hits = mine.count { word ->
            theirs.any { it.take(4) == word.take(4) || levenshtein.similarity(it, word) >= 0.6 }
        }
        return hits.toDouble() / mine.size
    }

    private val MANGADEX_HEADERS = okhttp3.Headers.headersOf("User-Agent", "Torii (github.com/lohanlilson/Torii)")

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
    private suspend fun mangaUpdatesById(context: Context, id: String): ToriiScore? =
        id.toLongOrNull(36)?.let { mangaUpdatesById(context, it) }

    private suspend fun mangaUpdatesById(context: Context, numeric: Long): ToriiScore? {
        val graph = context.appGraph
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
            color = MaterialTheme.colorScheme.gold,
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
