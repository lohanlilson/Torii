package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Tema padrão do Torii: estante de laca vermelha com filete dourado, sobre papel (claro) ou madeira escura (escuro).
 */
internal object TachiyomiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFDC4A57),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF7D2029),
        onPrimaryContainer = Color(0xFFFFE3DC),
        inversePrimary = Color(0xFFA62733),
        secondary = Color(0xFFE0606B),
        onSecondary = Color(0xFF1C1315),
        secondaryContainer = Color(0xFF5B1F27),
        onSecondaryContainer = Color(0xFFF0DCC8),
        tertiary = Color(0xFFDCB46A),
        onTertiary = Color(0xFF2A1614),
        tertiaryContainer = Color(0xFF4A3423),
        onTertiaryContainer = Color(0xFFF3D9A6),
        background = Color(0xFF1C1315),
        onBackground = Color(0xFFF6ECDC),
        surface = Color(0xFF1C1315),
        onSurface = Color(0xFFF6ECDC),
        surfaceVariant = Color(0xFF33221F),
        onSurfaceVariant = Color(0xFFC7B3A6),
        surfaceTint = Color(0xFFDC4A57),
        inverseSurface = Color(0xFFF3E8D6),
        inverseOnSurface = Color(0xFF2A1614),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF9A7B6C),
        outlineVariant = Color(0xFF4A3234),
        surfaceContainerLowest = Color(0xFF150D0F),
        surfaceContainerLow = Color(0xFF22171A),
        surfaceContainer = Color(0xFF281A1C),
        surfaceContainerHigh = Color(0xFF342325),
        surfaceContainerHighest = Color(0xFF402C2E),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFFA62733),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF2D3CC),
        onPrimaryContainer = Color(0xFF3E0509),
        inversePrimary = Color(0xFFFFB3AE),
        secondary = Color(0xFFA62733),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDCBFA6),
        onSecondaryContainer = Color(0xFF4A2320),
        tertiary = Color(0xFF8A6014),
        onTertiary = Color(0xFFFFFAF0),
        tertiaryContainer = Color(0xFFEBD5A8),
        onTertiaryContainer = Color(0xFF3A2708),
        background = Color(0xFFF3E8D6),
        onBackground = Color(0xFF2A1614),
        surface = Color(0xFFF3E8D6),
        onSurface = Color(0xFF2A1614),
        surfaceVariant = Color(0xFFE9DAC3),
        onSurfaceVariant = Color(0xFF6D5148),
        surfaceTint = Color(0xFFA62733),
        inverseSurface = Color(0xFF33221F),
        inverseOnSurface = Color(0xFFF6ECDC),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF8F7466),
        outlineVariant = Color(0xFFD8C4AB),
        surfaceContainerLowest = Color(0xFFFFFAF0),
        surfaceContainerLow = Color(0xFFF0E3CF),
        surfaceContainer = Color(0xFFEBDCC5),
        surfaceContainerHigh = Color(0xFFE5D4BA),
        surfaceContainerHighest = Color(0xFFDECBAF),
    )
}
