package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tachiyomi.presentation.core.icons.ToriiIcons
import androidx.compose.ui.graphics.Color
import tachiyomi.presentation.core.components.OnLacquer
import tachiyomi.presentation.core.components.gold
import tachiyomi.presentation.core.components.lacquer

/**
 * Torii: bottom bar on paper (or ink), icons with their names, a red dot under the open tab and, in the middle, the
 * red torii button that opens the last chapter read.
 */
@Composable
fun ToriiBottomBar(
    items: List<ToriiBarItem>,
    onCenterClick: () -> Unit,
    centerDescription: String,
) {
    val colors = MaterialTheme.colorScheme
    val half = items.size / 2
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainer)
            .drawBehind {
                drawLine(colors.gold, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 2.dp.toPx())
            }
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.take(half).forEach { BarItem(it) }
            Spacer(Modifier.width(64.dp))
            items.drop(half).forEach { BarItem(it) }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-22).dp)
                .size(62.dp)
                .clip(CircleShape)
                .background(colors.gold)
                .padding(3.dp)
                .clip(CircleShape)
                .background(colors.lacquer)
                .clickable(role = Role.Button, onClickLabel = centerDescription, onClick = onCenterClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ToriiIcons.Torii,
                contentDescription = centerDescription,
                tint = OnLacquer,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

data class ToriiBarItem(
    val label: String,
    val icon: ImageVector,
    val selected: Boolean,
    val onClick: () -> Unit,
    val badge: (@Composable () -> Unit)? = null,
)

@Composable
private fun BarItem(item: ToriiBarItem) {
    val colors = MaterialTheme.colorScheme
    val color = if (item.selected) colors.gold else colors.onSurfaceVariant
    Column(
        modifier = Modifier
            .width(68.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Tab, onClick = item.onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box {
            Icon(imageVector = item.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
            if (item.badge != null) {
                Box(modifier = Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp)) { item.badge.invoke() }
            }
        }
        Text(
            text = item.label,
            color = color,
            fontSize = 11.sp,
            fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(if (item.selected) colors.gold else Color.Transparent),
        )
    }
}
