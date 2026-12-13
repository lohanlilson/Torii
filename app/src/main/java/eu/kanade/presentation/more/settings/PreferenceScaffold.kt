package eu.kanade.presentation.more.settings

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.more.settings.widget.ToriiPageHeader
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun PreferenceScaffold(
    titleRes: StringResource,
    actions: @Composable RowScope.() -> Unit = {},
    onBackPressed: (() -> Unit)? = null,
    itemsProvider: @Composable () -> List<Preference>,
) {
    Scaffold(
        topBar = {
            // Torii: page head with kanji, title in the display font and the ink rule, instead of a Material app bar.
            ToriiPageHeader(
                title = stringResource(titleRes),
                kanji = settingsKanji(titleRes),
                onBack = onBackPressed,
                actions = actions,
            )
        },
        content = { contentPadding ->
            PreferenceScreen(
                items = itemsProvider(),
                contentPadding = contentPadding,
            )
        },
    )
}

/** Torii: the kanji shown beside the title of each settings page. */
fun settingsKanji(titleRes: StringResource): String? = when (titleRes) {
    MR.strings.pref_category_appearance -> "彩"
    MR.strings.pref_category_library -> "棚"
    MR.strings.pref_category_reader -> "読"
    MR.strings.pref_category_downloads -> "取"
    MR.strings.pref_category_tracking -> "追"
    MR.strings.browse -> "探"
    MR.strings.label_data_storage -> "蔵"
    MR.strings.pref_category_security -> "守"
    MR.strings.pref_category_advanced -> "技"
    MR.strings.pref_category_about -> "鳥"
    else -> null
}
