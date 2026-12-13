package tachiyomi.presentation.core.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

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

