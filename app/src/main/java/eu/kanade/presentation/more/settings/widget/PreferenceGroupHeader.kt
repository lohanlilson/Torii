package eu.kanade.presentation.more.settings.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import tachiyomi.presentation.core.components.ToriiGroup

/** Torii: title of a group of settings, gilded, with its line running to the edge. */
@Composable
fun PreferenceGroupHeader(title: String, highlighted: Boolean = false) {
    ToriiGroup(text = title, modifier = Modifier.highlightBackground(highlighted))
}
