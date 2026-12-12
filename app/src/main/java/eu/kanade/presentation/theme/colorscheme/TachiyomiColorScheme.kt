package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Tema padrão do Torii: papel washi (claro) e nanquim (escuro), com destaque carmim.
 */
internal object TachiyomiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFD0384C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF7E1622),
        onPrimaryContainer = Color(0xFFFFDAD7),
        inversePrimary = Color(0xFFA61E2E),
        secondary = Color(0xFFE0505E),
        onSecondary = Color(0xFF15131C),
        secondaryContainer = Color(0xFF3A2A2E),
        onSecondaryContainer = Color(0xFFF6E3E1),
        tertiary = Color(0xFFECE6DA),
        onTertiary = Color(0xFF15131C),
        tertiaryContainer = Color(0xFF2E2A36),
        onTertiaryContainer = Color(0xFFECE6DA),
        background = Color(0xFF15131D),
        onBackground = Color(0xFFF4EEE2),
        surface = Color(0xFF15131D),
        onSurface = Color(0xFFF4EEE2),
        surfaceVariant = Color(0xFF26222E),
        onSurfaceVariant = Color(0xFFA9A2B3),
        surfaceTint = Color(0xFFD0384C),
        inverseSurface = Color(0xFFECE6DA),
        inverseOnSurface = Color(0xFF2A2633),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF948C9E),
        outlineVariant = Color(0xFF2E2A3C),
        surfaceContainerLowest = Color(0xFF100E16),
        surfaceContainerLow = Color(0xFF1B1823),
        surfaceContainer = Color(0xFF1F1C2B),
        surfaceContainerHigh = Color(0xFF2A2633),
        surfaceContainerHighest = Color(0xFF35303F),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFFA61E2E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF6D9D6),
        onPrimaryContainer = Color(0xFF3E0509),
        inversePrimary = Color(0xFFFFB3AE),
        secondary = Color(0xFFA61E2E),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFEBDCCB),
        onSecondaryContainer = Color(0xFF2B1E14),
        tertiary = Color(0xFF1D1A2E),
        onTertiary = Color(0xFFF6F1E7),
        tertiaryContainer = Color(0xFFE2DDF0),
        onTertiaryContainer = Color(0xFF15121F),
        background = Color(0xFFF4EEE2),
        onBackground = Color(0xFF1A1714),
        surface = Color(0xFFF4EEE2),
        onSurface = Color(0xFF1A1714),
        surfaceVariant = Color(0xFFEDE5D6),
        onSurfaceVariant = Color(0xFF6E655B),
        surfaceTint = Color(0xFFA61E2E),
        inverseSurface = Color(0xFF2E2A36),
        inverseOnSurface = Color(0xFFF6F1E7),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF8A8173),
        outlineVariant = Color(0xFFD9CFBE),
        surfaceContainerLowest = Color(0xFFFBF7EF),
        surfaceContainerLow = Color(0xFFF2ECDF),
        surfaceContainer = Color(0xFFEDE5D6),
        surfaceContainerHigh = Color(0xFFE8DFCE),
        surfaceContainerHighest = Color(0xFFE2D8C5),
    )
}
