package mihon.domain.manga.interactor

import com.aallam.similarity.NormalizedLevenshtein
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.domain.manga.model.Manga
import java.text.Normalizer
import java.util.Locale

/**
 * Other names of a manga, to search with when its main title finds nothing in a source: a Portuguese source may know
 * "Märchen Crown" as "Lendas de um Reino Encantado".
 *
 * The names come from the "alternative titles" list some sources put in the description, like MangaDex does, and from
 * the MangaDex catalogue itself, looked up by title, so they are found for manga of any source. Only names in the
 * Latin alphabet are kept, since the sources searched are Portuguese.
 */
@Inject
@SingleIn(AppScope::class)
class GetAlternativeTitles(
    private val network: NetworkHelper,
    private val json: Json,
) {
    private val similarity = NormalizedLevenshtein()
    private val cache = object : LinkedHashMap<String, List<String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) = size > 64
    }

    /**
     * The other names for [title], from the description of [manga] when there is one, best first, at most [limit].
     */
    suspend fun await(title: String, manga: Manga? = null, limit: Int = MAX_TITLES): List<String> {
        val key = normalize(title)
        if (key.isBlank()) return emptyList()

        val fromDescription = fromDescription(manga?.description)
        val fromMangaDex = synchronized(cache) { cache[key] } ?: fromMangaDex(title).also {
            synchronized(cache) { cache[key] = it }
        }

        val seen = mutableSetOf(key)
        return (fromDescription + fromMangaDex)
            .map { it.trim() }
            .filter { it.length >= 2 && isLatin(it) && seen.add(normalize(it)) }
            .take(limit)
    }

    private suspend fun fromMangaDex(title: String): List<String> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.mangadex.org/manga".toHttpUrl().newBuilder()
                .addQueryParameter("title", title)
                .addQueryParameter("limit", "5")
                .apply { CONTENT_RATINGS.forEach { addQueryParameter("contentRating[]", it) } }
                .build()
            // MangaDex sends browser-like clients to a challenge page; it wants the app to name itself
            val response = network.client
                .newCall(GET(url, okhttp3.Headers.headersOf("User-Agent", "Torii (github.com/lohanlilson/Torii)")))
                .awaitSuccess()
            val data = json.parseToJsonElement(response.body.string()).jsonObject["data"]?.jsonArray
                ?: return@withContext emptyList()

            val wanted = normalize(title)
            data.mapNotNull { entry ->
                val attributes = (entry as? JsonObject)?.get("attributes") as? JsonObject ?: return@mapNotNull null
                val names = titlesOf(attributes)
                val score = names.maxOfOrNull { (_, name) -> similarity.similarity(wanted, normalize(name)) } ?: 0.0
                names to score
            }
                .filter { it.second >= MIN_SIMILARITY }
                .maxByOrNull { it.second }
                ?.first
                ?.sortedBy { (lang, _) -> LANGUAGE_ORDER.indexOf(lang).let { if (it == -1) LANGUAGE_ORDER.size else it } }
                ?.map { it.second }
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Every name of one MangaDex entry with its language, the main title first. */
    private fun titlesOf(attributes: JsonObject): List<Pair<String, String>> {
        val main = (attributes["title"] as? JsonObject)?.entries
            ?.mapNotNull { (lang, value) -> (value as? JsonPrimitive)?.content?.let { lang to it } }
            .orEmpty()
        val alternatives = (attributes["altTitles"] as? JsonArray)
            ?.flatMap { item ->
                (item as? JsonObject)?.entries
                    ?.mapNotNull { (lang, value) -> (value as? JsonPrimitive)?.content?.let { lang to it } }
                    .orEmpty()
            }
            .orEmpty()
        return main + alternatives
    }

    companion object {
        private const val MAX_TITLES = 4
        private const val MIN_SIMILARITY = 0.8

        private val CONTENT_RATINGS = listOf("safe", "suggestive", "erotica", "pornographic")

        /** Portuguese names first, since the sources searched are Portuguese. */
        private val LANGUAGE_ORDER = listOf("pt-br", "pt", "en", "es", "es-la", "ja-ro", "ko-ro", "zh-ro")

        private val HEADER = Regex(
            """^\s*\**\s*(?:t[íi]tulos?\s+alternativos?|nomes?\s+alternativos?|alternative\s+titles?|alt(?:ernative)?\s+names?|associated\s+names?|tamb[ée]m\s+conhecido\s+como|other\s+names?)\s*\**\s*:?\s*\**\s*(.*)$""",
            RegexOption.IGNORE_CASE,
        )
        private val BULLET = Regex("""^\s*(?:[•·▪◦*\-–]|\d+[.)])\s*(.+)$""")
        private val LABEL = Regex("""^\s*\**[\p{L} ]{2,30}\**\s*:""")
        private val COMBINING = Regex("""\p{Mn}+""")
        private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")

        /**
         * The names listed under an "alternative titles" line of [description], either one per line below it, with or
         * without bullets, or on the same line separated by commas or semicolons.
         */
        fun fromDescription(description: String?): List<String> {
            if (description.isNullOrBlank()) return emptyList()
            val lines = description.lines()
            val start = lines.indexOfFirst { HEADER.matches(it) }
            if (start == -1) return emptyList()

            val sameLine = HEADER.find(lines[start])!!.groupValues[1].trim()
            if (sameLine.isNotEmpty()) {
                return sameLine.split(',', ';', '/').map { it.trim() }.filter { it.isNotEmpty() }
            }

            val names = mutableListOf<String>()
            val rest = lines.drop(start + 1)
            for ((index, line) in rest.withIndex()) {
                if (line.isBlank()) {
                    // A blank line inside a bulleted list doesn't end it
                    val next = rest.drop(index + 1).firstOrNull { it.isNotBlank() }
                    if (names.isEmpty() || (next != null && BULLET.containsMatchIn(next))) continue else break
                }
                val bullet = BULLET.find(line)
                when {
                    bullet != null -> names += bullet.groupValues[1].trim()
                    LABEL.containsMatchIn(line) -> break
                    line.length <= 80 -> names += line.trim()
                    else -> break
                }
            }
            return names
        }

        /** Lowercase without accents or punctuation, to compare names. */
        fun normalize(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(COMBINING, "")
            .replace(NOT_WORD, " ")
            .trim()

        /** Whether most letters of [text] are Latin, accented ones included. */
        fun isLatin(text: String): Boolean {
            val letters = text.filter { it.isLetter() }
            if (letters.isEmpty()) return false
            val latin = letters.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }
            return latin * 10 >= letters.length * 8
        }
    }
}
