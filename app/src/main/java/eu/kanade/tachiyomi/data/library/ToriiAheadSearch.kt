package eu.kanade.tachiyomi.data.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Torii: how the search started in "Procurar fontes mais avançadas" is going, and how the last one ended. */
object ToriiAheadSearch {

    sealed interface State {
        data object Idle : State

        /** Asked for, but not started yet: usually there's no internet. */
        data object Waiting : State

        data class Running(val done: Int, val total: Int, val title: String, val moved: Int) : State
    }

    private const val PREFS = "torii_ahead_search"
    private const val LAST = "last"

    private val current = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = current.asStateFlow()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun waiting() {
        current.compareAndSet(State.Idle, State.Waiting)
    }

    fun running(done: Int, total: Int, title: String, moved: Int) {
        current.value = State.Running(done, total, title, moved)
    }

    fun finish(context: Context, result: String) {
        val time = SimpleDateFormat("dd/MM 'às' HH:mm", Locale.forLanguageTag("pt-BR")).format(Date())
        prefs(context).edit().putString(LAST, "$time: $result").apply()
        current.value = State.Idle
    }

    /** How the last search ended, or null when there was none. */
    fun last(context: Context): String? = prefs(context).getString(LAST, null)
}
