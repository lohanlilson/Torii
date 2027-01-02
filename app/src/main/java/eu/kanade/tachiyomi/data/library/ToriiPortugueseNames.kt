package eu.kanade.tachiyomi.data.library

import android.content.Context
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import mihon.app.di.appGraph
import mihon.domain.manga.interactor.GetAlternativeTitles
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.Locale

/**
 * Torii: the Portuguese name of a suggestion, to show it. The one MangaDex has comes first; without one the name is
 * translated, except for Japanese titles, which are known here by their original name. Kept on the device.
 */
object ToriiPortugueseNames {

    private const val PREFS = "torii_portuguese_names"
    private val SMALL = setOf("a", "o", "e", "as", "os", "um", "uma", "de", "do", "da", "dos", "das", "em", "no", "na", "nos", "nas", "ao", "à", "com", "por", "para", "que", "se")

    /** The hero's companions, which the translator takes for a political party. */
    private val PARTY = Regex("partido (?:heroico|do herói|de heróis|dos heróis)", RegexOption.IGNORE_CASE)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The name to show for [title], or null while it wasn't looked up. */
    fun known(context: Context, title: String): String? = prefs(context).getString(title, null)

    /** Looks up the names of [titles], each with the other names it goes by. What fails is tried again another time. */
    suspend fun find(context: Context, titles: Map<String, List<String>>) = withContext(Dispatchers.IO) {
        val pending = titles.filterKeys { known(context, it) == null }
        if (pending.isEmpty()) return@withContext
        val semaphore = Semaphore(3)
        val official = coroutineScope {
            pending.map { (title, names) ->
                async {
                    semaphore.withPermit {
                        // MangaDex takes five searches a second
                        delay(300)
                        title to attempt { mangaDex(context, title, names) }
                    }
                }
            }.awaitAll()
        }
        val found = official.mapNotNull { (title, answer) -> answer?.name?.let { title to it } }.toMap()
        val left = official.filter { (title, answer) -> answer != null && title !in found }.map { it.first }
        val translated = if (left.isEmpty()) emptyMap() else attempt { translate(context, left) }.orEmpty()
        prefs(context).edit().apply {
            (found + translated).forEach { (title, name) -> putString(title, name) }
        }.apply()
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** [name] is null when it has to be translated. */
    private class Answer(val name: String?)

    private suspend fun mangaDex(context: Context, title: String, names: List<String>): Answer {
        val graph = context.appGraph
        val url = "https://api.mangadex.org/manga".toHttpUrl().newBuilder()
            .addQueryParameter("limit", "8")
            .addQueryParameter("title", title)
            .build()
        val data = graph.networkHelper.client.newCall(GET(url)).awaitSuccess().use {
            graph.json.parseToJsonElement(it.body.string()).jsonObject["data"] as? JsonArray
        }.orEmpty()
        val mine = (names + title).mapTo(HashSet()) { GetAlternativeTitles.normalize(it) }
        for (entry in data) {
            val attributes = (entry as? JsonObject)?.get("attributes") as? JsonObject ?: continue
            val main = (attributes["title"] as? JsonObject)?.entries.orEmpty()
            val others = (attributes["altTitles"] as? JsonArray).orEmpty().flatMap { (it as? JsonObject)?.entries.orEmpty() }
            val all = (main + others).mapNotNull { (lang, value) -> value.text()?.let { lang to it } }
            if (all.none { (_, name) -> GetAlternativeTitles.normalize(name) in mine }) continue
            val portuguese = all.firstOrNull { it.first == "pt-br" } ?: all.firstOrNull { it.first == "pt" }
            val original = title.takeIf { attributes["originalLanguage"].text() == "ja" }
            return Answer(portuguese?.second?.trim()?.replaceFirstChar { it.uppercase(Locale.ROOT) } ?: original)
        }
        return Answer(null)
    }

    /** All in one request, one name in each line, since the translator refuses many in a row. */
    private suspend fun translate(context: Context, titles: List<String>): Map<String, String> {
        val graph = context.appGraph
        val url = "https://translate.googleapis.com/translate_a/single".toHttpUrl().newBuilder()
            .addQueryParameter("client", "gtx")
            .addQueryParameter("sl", "en")
            .addQueryParameter("tl", "pt")
            .addQueryParameter("dt", "t")
            .addQueryParameter("q", titles.joinToString("\n") { it.replace('\n', ' ') })
            .build()
        val lines = graph.networkHelper.client.newCall(GET(url)).awaitSuccess().use {
            (graph.json.parseToJsonElement(it.body.string()) as? JsonArray)?.firstOrNull() as? JsonArray
        }.orEmpty()
            .mapNotNull { ((it as? JsonArray)?.firstOrNull()).text() }
            .joinToString("")
            .trim()
            .split("\n")
        if (lines.size != titles.size) return emptyMap()
        return titles.zip(lines) { title, line -> title to titleCase(line.trim().replace(PARTY, "Grupo do Herói")).ifEmpty { title } }.toMap()
    }

    private fun titleCase(text: String) = text.split(" ").mapIndexed { index, word ->
        if (index > 0 && word.lowercase() in SMALL) word.lowercase() else word.replaceFirstChar { it.uppercase(Locale.ROOT) }
    }.joinToString(" ")

    private fun kotlinx.serialization.json.JsonElement?.text(): String? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotBlank() }
}
