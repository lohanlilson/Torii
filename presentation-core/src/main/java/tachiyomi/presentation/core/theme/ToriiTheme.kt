package tachiyomi.presentation.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tachiyomi.presentation.core.R

/** Títulos: Shippori Mincho (serifa de estilo japonês). */
val ToriiDisplayFont = FontFamily(
    Font(R.font.shippori_mincho_semi_bold, FontWeight.SemiBold),
    Font(R.font.shippori_mincho_semi_bold, FontWeight.Medium),
    Font(R.font.shippori_mincho_semi_bold, FontWeight.Normal),
    Font(R.font.shippori_mincho_extra_bold, FontWeight.Bold),
    Font(R.font.shippori_mincho_extra_bold, FontWeight.ExtraBold),
)

/** Texto: Zen Kaku Gothic New. */
val ToriiTextFont = FontFamily(
    Font(R.font.zen_kaku_gothic_new_regular, FontWeight.Normal),
    Font(R.font.zen_kaku_gothic_new_medium, FontWeight.Medium),
    Font(R.font.zen_kaku_gothic_new_bold, FontWeight.SemiBold),
    Font(R.font.zen_kaku_gothic_new_bold, FontWeight.Bold),
)

private val base = Typography()

private fun TextStyle.display() = copy(fontFamily = ToriiDisplayFont, fontWeight = FontWeight.SemiBold)
private fun TextStyle.text() = copy(fontFamily = ToriiTextFont)

val ToriiTypography = Typography(
    displayLarge = base.displayLarge.display(),
    displayMedium = base.displayMedium.display(),
    displaySmall = base.displaySmall.display(),
    headlineLarge = base.headlineLarge.display(),
    headlineMedium = base.headlineMedium.display(),
    headlineSmall = base.headlineSmall.display(),
    titleLarge = base.titleLarge.display(),
    titleMedium = base.titleMedium.text(),
    titleSmall = base.titleSmall.text(),
    bodyLarge = base.bodyLarge.text(),
    bodyMedium = base.bodyMedium.text(),
    bodySmall = base.bodySmall.text(),
    labelLarge = base.labelLarge.text(),
    labelMedium = base.labelMedium.text(),
    labelSmall = base.labelSmall.text(),
)

/** Cantos mais retos que o padrão do Material 3. */
val ToriiShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)
