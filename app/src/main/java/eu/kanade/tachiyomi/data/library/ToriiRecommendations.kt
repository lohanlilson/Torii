package eu.kanade.tachiyomi.data.library

import android.content.Context
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mihon.app.di.appGraph
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.model.Manga

/**
 * Torii: what readers of a title also like, from AniList. AniList doesn't know the Portuguese names, so the original
 * one is found on MangaUpdates first. Answers are kept on the device for some days.
 */
object ToriiRecommendations {

    @Serializable
    data class Item(
        val title: String,
        val cover: String? = null,
        val names: List<String> = emptyList(),
        val genres: List<String> = emptyList(),
        val adult: Boolean = false,
    )

    @Serializable
    private data class Kept(val at: Long, val items: List<Item>)

    /** AniList refuses for about a minute after too many requests. */
    class Busy : Exception("AniList busy")

    private const val PREFS = "torii_recommendations"
    private const val DAY = 24 * 60 * 60 * 1000L
    private const val MAX_NAMES = 3
    private const val MAX_SEARCHES = 4
    private val JSON_TYPE = "application/json".toMediaType()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** What was already found for [manga], or null when it has to be looked up. */
    fun cached(context: Context, manga: Manga): List<Item>? {
        val text = prefs(context).getString(manga.title, null) ?: return null
        val kept = runCatching { context.appGraph.json.decodeFromString(Kept.serializer(), text) }.getOrNull() ?: return null
        val limit = if (kept.items.isEmpty()) 3 * DAY else 14 * DAY
        return kept.items.takeIf { System.currentTimeMillis() - kept.at < limit }
    }

    /** Throws [Busy] when AniList asks to wait, and other errors without internet. */
    suspend fun find(context: Context, manga: Manga): List<Item> = withContext(Dispatchers.IO) {
        // The first is the official name and the last the English one; between them come other languages
        val others = ToriiShelfNames.known(context, manga).drop(1).filter(::latin)
        val useful = others.take(1) + others.drop(1).asReversed()
        val original = try {
            // The title, then its other names, until MangaUpdates knows one of them
            (listOf(manga.title) + useful)
                .take(MAX_SEARCHES)
                .firstNotNullOfOrNull { originalName(context, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val known = (listOfNotNull(original) + ToriiShelfNames.known(context, manga)).distinctBy { ToriiShelfNames.words(it) }
        // Few names, since each one counts for AniList's limit; the ones in Latin letters say more
        val names = (listOfNotNull(original, manga.title) + useful)
            .distinctBy { ToriiShelfNames.words(it) }
            .take(MAX_NAMES)
        val items = aniList(context, names, known.map(ToriiShelfNames::words))
        val kept = context.appGraph.json.encodeToString(Kept.serializer(), Kept(System.currentTimeMillis(), items))
        prefs(context).edit().putString(manga.title, kept).apply()
        items
    }

    private fun latin(name: String) = name.any { it in 'a'..'z' }

    private suspend fun originalName(context: Context, title: String): String? {
        val graph = context.appGraph
        val body = buildJsonObject {
            put("search", title)
            put("perpage", 6)
        }.toString().toRequestBody(JSON_TYPE)
        val answer = graph.networkHelper.client
            .newCall(POST("https://api.mangaupdates.com/v1/series/search", body = body))
            .awaitSuccess()
            .use { graph.json.parseToJsonElement(it.body.string()).jsonObject }
        val words = ToriiShelfNames.words(title)
        return (answer["results"] as? JsonArray).orEmpty().firstNotNullOfOrNull { node ->
            val hit = (node as? JsonObject) ?: return@firstNotNullOfOrNull null
            val name = (hit["record"] as? JsonObject)?.get("title").text() ?: return@firstNotNullOfOrNull null
            val matched = listOfNotNull(hit["hit_title"].text(), name)
            name.takeIf { !it.endsWith("(Novel)") && matched.any { m -> ToriiShelfNames.same(ToriiShelfNames.words(m), words) } }
        }
    }

    private suspend fun aniList(context: Context, names: List<String>, mine: List<Set<String>>): List<Item> {
        if (names.isEmpty()) return emptyList()
        val graph = context.appGraph
        val query = names.indices.joinToString(" ", names.indices.joinToString(",", "query(", "){") { "\$s$it:String" }, "}") {
            "a$it:Page(perPage:3){media(search:\$s$it,type:MANGA,format_not:NOVEL){title{romaji english} synonyms " +
                "recommendations(sort:RATING_DESC,perPage:20){nodes{mediaRecommendation{type format title{romaji english} " +
                "synonyms coverImage{large} isAdult genres}}}}}"
        }
        val body = buildJsonObject {
            put("query", query)
            putJsonObject("variables") { names.forEachIndexed { index, name -> put("s$index", name) } }
        }.toString().toRequestBody(JSON_TYPE)
        val data = graph.networkHelper.client.newCall(POST("https://graphql.anilist.co", body = body)).await().use {
            if (it.code == 429) throw Busy()
            if (!it.isSuccessful) throw IllegalStateException("AniList ${it.code}")
            graph.json.parseToJsonElement(it.body.string()).jsonObject["data"] as? JsonObject
        }
        val media = names.indices.flatMap { ((data?.get("a$it") as? JsonObject)?.get("media") as? JsonArray).orEmpty() }
            .mapNotNull { it as? JsonObject }
        val found = media.firstOrNull { item ->
            namesOf(item).any { name -> ToriiShelfNames.words(name).let { words -> mine.any { ToriiShelfNames.same(it, words) } } }
        } ?: return emptyList()
        val nodes = ((found["recommendations"] as? JsonObject)?.get("nodes") as? JsonArray).orEmpty()
        return nodes.mapNotNull { node ->
            val item = (node as? JsonObject)?.get("mediaRecommendation") as? JsonObject ?: return@mapNotNull null
            if (item["type"].text() != "MANGA" || item["format"].text() == "NOVEL") return@mapNotNull null
            val title = item["title"] as? JsonObject
            Item(
                title = title?.get("english").text() ?: title?.get("romaji").text() ?: return@mapNotNull null,
                cover = (item["coverImage"] as? JsonObject)?.get("large").text(),
                names = namesOf(item),
                genres = (item["genres"] as? JsonArray).orEmpty().mapNotNull { it.text() },
                adult = item["isAdult"].text() == "true",
            )
        }.distinctBy { it.title.lowercase() }
    }

    private fun namesOf(media: JsonObject): List<String> =
        ((media["title"] as? JsonObject)?.values.orEmpty() + (media["synonyms"] as? JsonArray).orEmpty()).mapNotNull { it.text() }

    private fun kotlinx.serialization.json.JsonElement?.text(): String? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotBlank() }
}
