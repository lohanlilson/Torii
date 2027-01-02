package eu.kanade.tachiyomi.data.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Torii: what the daily check found in other sources for each title of the shelf, kept on the device so the shelf can
 * show it.
 *
 * @property reserve the title's own source isn't installed anymore, and this one has it at least as far.
 */
data class AltFinding(
    val mangaId: Long,
    val sourceId: Long,
    val sourceName: String,
    val latest: Double,
    val current: Double?,
    val reserve: Boolean,
) {
    val latestText: String
        get() = if (latest % 1.0 == 0.0) latest.toLong().toString() else latest.toString()
}

object ToriiAltSources {

    private const val PREFS = "torii_alt_sources"
    private const val FINDING = "f_"
    private const val CHECKED = "c_"

    private val state = MutableStateFlow<Map<Long, AltFinding>>(emptyMap())
    private var loaded = false

    /** Findings by manga id. Call [load] once before reading. */
    val findings: StateFlow<Map<Long, AltFinding>> = state.asStateFlow()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        state.value = prefs(context).all.mapNotNull { (key, value) ->
            if (!key.startsWith(FINDING) || value !is String) return@mapNotNull null
            runCatching {
                val o = JSONObject(value)
                // Before 4.0.5 a title was marked just for having no new chapter in a while
                if (o.optBoolean("r")) return@mapNotNull null
                AltFinding(
                    mangaId = key.removePrefix(FINDING).toLong(),
                    sourceId = o.getLong("s"),
                    sourceName = o.getString("n"),
                    latest = o.getDouble("l"),
                    current = if (o.has("c")) o.getDouble("c") else null,
                    reserve = o.optBoolean("gone"),
                )
            }.getOrNull()
        }.associateBy { it.mangaId }
    }

    @Synchronized
    fun put(context: Context, finding: AltFinding) {
        load(context)
        val o = JSONObject()
            .put("s", finding.sourceId)
            .put("n", finding.sourceName)
            .put("l", finding.latest)
            .put("gone", finding.reserve)
        finding.current?.let { o.put("c", it) }
        prefs(context).edit().putString(FINDING + finding.mangaId, o.toString()).apply()
        state.value = state.value + (finding.mangaId to finding)
    }

    @Synchronized
    fun remove(context: Context, mangaId: Long) {
        load(context)
        prefs(context).edit().remove(FINDING + mangaId).apply()
        state.value = state.value - mangaId
    }

    fun lastChecked(context: Context, mangaId: Long): Long = prefs(context).getLong(CHECKED + mangaId, 0L)

    fun markChecked(context: Context, mangaId: Long, at: Long) {
        prefs(context).edit().putLong(CHECKED + mangaId, at).apply()
    }
}
