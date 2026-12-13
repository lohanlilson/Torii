package eu.kanade.presentation.reader.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import eu.kanade.tachiyomi.ui.reader.setting.ReaderSettingsViewModel
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.util.collectAsState

/** Torii: the reading settings used most, together on the first tab. */
@Composable
internal fun ColumnScope.QuickPage(viewModel: ReaderSettingsViewModel) {
    val preferences = viewModel.preferences

    HeadingItem("Conforto")
    CheckboxItem(label = "Filtro noturno (tom quente)", pref = preferences.nightFilter)
    val nightFilter by preferences.nightFilter.collectAsState()
    if (nightFilter) {
        val strength by preferences.nightFilterStrength.collectAsState()
        SliderItem(
            value = strength,
            valueRange = 10..100,
            steps = 0,
            label = "Intensidade",
            valueString = "$strength%",
            onChange = { preferences.nightFilterStrength.set(it) },
        )
    }
    CheckboxItem(label = "Manter a tela ligada", pref = preferences.keepScreenOn)
    CheckboxItem(label = "Tela cheia", pref = preferences.fullscreen)
    CheckboxItem(label = "Mostrar número da página", pref = preferences.showPageNumber)

    HeadingItem("Rolagem automática (webtoon)")
    val speed by preferences.autoScrollSpeed.collectAsState()
    SliderItem(
        value = speed,
        valueRange = 1..10,
        label = "Velocidade",
        onChange = { preferences.autoScrollSpeed.set(it) },
    )
}
