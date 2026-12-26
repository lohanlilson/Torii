package eu.kanade.tachiyomi.data.library

import android.content.Context
import eu.kanade.presentation.manga.ToriiRating
import kotlinx.coroutines.CancellationException
import mihon.app.di.appGraph
import mihon.domain.manga.interactor.GetAlternativeTitles
import tachiyomi.domain.manga.model.Manga

/**
 * Torii: every name the titles of the shelf go by, so a suggestion of "The Swordmaster's Youngest Son" is known to be
 * "O Filho Mais Novo do Mestre Espadachim". Looked up once for each title and kept on the device.
 */
object ToriiShelfNames {

    private const val PREFS = "torii_shelf_names"
    private const val SEPARATOR = "\n"

    private val STOP = setOf("the", "a", "an", "of", "s", "in", "to", "and", "o", "os", "as", "de", "do", "da", "dos", "das", "e", "um", "uma", "no", "na")

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The names already known, the title itself first. */
    fun known(context: Context, manga: Manga): List<String> =
        listOf(manga.title) + GetAlternativeTitles.fromDescription(manga.description) +
            prefs(context).getString(manga.title, null)?.split(SEPARATOR).orEmpty()

    fun isKnown(context: Context, manga: Manga) = prefs(context).contains(manga.title)

    /** Finds the other names of [manga]: MangaDex, the English translation and its author's works. */
    suspend fun lookUp(context: Context, manga: Manga) {
        var failed = false
        suspend fun <T> safe(block: suspend () -> T?): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            null
        }
        val names = mutableListOf<String>()
        safe { context.appGraph.getAlternativeTitles.await(manga.title, manga, limit = 8) }?.let { names += it }
        val english = safe { ToriiRating.toEnglish(context, manga.title) }
        if (english != null) {
            names += english
            safe { ToriiRating.authorTitle(context, manga, english) }?.let { names += it }
        }
        // Without internet it's tried again another time
        if (failed && names.isEmpty()) return
        prefs(context).edit().putString(manga.title, names.distinct().joinToString(SEPARATOR)).apply()
    }

    /** The words that tell a title apart: "The Youngest Son of the Swordmaster" and "Swordmaster's Youngest Son" match. */
    fun words(name: String): Set<String> = GetAlternativeTitles.normalize(name)
        .replace("master swordsman", "swordmaster")
        .replace("sword master", "swordmaster")
        .split(" ")
        .filterTo(HashSet()) { it.isNotEmpty() && it !in STOP }

    fun same(a: Set<String>, b: Set<String>): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        if (minOf(a.size, b.size) < 3) return false
        val shared = a.count { it in b }
        return shared.toDouble() / (a.size + b.size - shared) >= 0.75
    }
}
