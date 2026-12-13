package eu.kanade.presentation.more.settings.widget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tachiyomi.presentation.core.icons.ToriiIcons
import tachiyomi.presentation.core.theme.ToriiDisplayFont

/**
 * Torii: on/off switch drawn like a stamp pad, an ink outline that fills with carmine when it is on. Replaces the
 * Material switch in the settings so they don't look like any other reader.
 */
@Composable
fun ToriiToggle(checked: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val knobOffset by animateDpAsState(if (checked) 20.dp else 0.dp, label = "knob")
    val fill by animateColorAsState(if (checked) colors.primary else Color.Transparent, label = "fill")
    val knob by animateColorAsState(if (checked) colors.onPrimary else colors.onBackground, label = "knobColor")
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 24.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(fill)
            .border(1.5.dp, if (checked) colors.primary else colors.onBackground, RoundedCornerShape(5.dp))
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .offset(x = knobOffset)
                .size(16.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(knob),
        )
    }
}

/** Torii: a settings icon framed like a hanko stamp. */
@Composable
fun ToriiStamp(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.onBackground) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .border(1.2.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/**
 * Torii: the top of every settings page. A small carmine eyebrow, the page title in the display font and the ink rule
 * used across the app, instead of a Material app bar.
 */
@Composable
fun ToriiPageHeader(
    title: String,
    eyebrow: String = "設定 · CONFIGURAÇÕES",
    kanji: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "Voltar", onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(ToriiIcons.Back, contentDescription = "Voltar", tint = colors.onBackground)
                }
            }
            Spacer(Modifier.weight(1f))
            actions()
        }
        Text(
            text = eyebrow,
            modifier = Modifier.padding(horizontal = 20.dp),
            color = colors.primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp,
        )
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (kanji != null) {
                Text(
                    kanji,
                    fontFamily = ToriiDisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    color = colors.primary,
                )
            }
            Text(
                text = title,
                fontFamily = ToriiDisplayFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 32.sp,
                lineHeight = 36.sp,
                color = colors.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(colors.onBackground),
        )
    }
}

/** Torii: thin hairline under each settings row, inset like the rules of a magazine index. */
@Composable
internal fun ToriiHairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(horizontal = PrefsHorizontalPadding)
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)),
    )
}

/** Torii: chevron shown at the end of rows that open another page. */
@Composable
fun ToriiChevron() {
    Icon(
        ToriiIcons.Chevron,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f),
        modifier = Modifier
            .padding(start = 8.dp)
            .width(18.dp),
    )
}
