package tachiyomi.presentation.core.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.unit.Dp

private val ColorScheme.dark get() = background.luminance() < 0.5f

/** Torii: the gilded trim of the shelves. */
val ColorScheme.gold: Color get() = tertiary

/** Torii: red lacquer, for buttons, ribbons and the open curtain. White text reads well on it. */
val ColorScheme.lacquer: Color get() = if (dark) lerp(primary, Color.Black, 0.18f) else primary

/** Torii: the darker lacquer of the shelf's board. */
val ColorScheme.shelfBoard: Color get() = lerp(primary, Color.Black, if (dark) 0.36f else 0.14f)

/** Torii: text on [lacquer]. */
val OnLacquer = Color(0xFFFFF8EE)

val BoardHeight = 11.dp

/** Torii: the gilded rod under the titles, where the tabs hang from. */
@Composable
fun ToriiRod(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.gold),
    )
}

/** Torii: a shelf's board, edge to edge, with its shadow falling on what's below. */
@Composable
fun ToriiBoard(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val gold = colors.gold
    val board = colors.shelfBoard
    val shade = Color.Black.copy(alpha = if (colors.background.luminance() < 0.5f) 0.42f else 0.16f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(BoardHeight)
            .drawBehind {
                val fall = 10.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(listOf(shade, Color.Transparent), size.height, size.height + fall),
                    topLeft = Offset(0f, size.height),
                    size = Size(size.width, fall),
                )
                drawRect(board)
                drawRect(gold, size = Size(size.width, 1.5.dp.toPx()))
            },
    )
}

/** One hanging curtain. */
data class ToriiTab(val label: String, val badge: String? = null)

/** Torii: tabs as the curtains of a shop door, hanging from the rod. They scroll when they don't fit. */
@Composable
fun ToriiCurtains(
    tabs: List<ToriiTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    LaunchedEffect(selected, tabs.size, scroll.maxValue) {
        // Keeps the open one in sight
        if (tabs.size > 1 && scroll.maxValue in 1..<Int.MAX_VALUE) {
            scroll.animateScrollTo(scroll.maxValue * selected / (tabs.size - 1))
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        tabs.forEachIndexed { index, tab ->
            val open = index == selected
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
                    .background(if (open) colors.lacquer else colors.secondaryContainer)
                    .selectable(selected = open, role = Role.Tab, onClick = { onSelect(index) })
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val content = if (open) OnLacquer else colors.onSecondaryContainer
                Text(text = tab.label, color = content, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (tab.badge != null) {
                    Text(
                        text = tab.badge,
                        color = content,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.alpha(0.8f),
                    )
                }
            }
        }
    }
}

private val RibbonShape = GenericShape { size, _ ->
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height)
    lineTo(size.width / 2f, size.height * 0.8f)
    lineTo(0f, size.height)
    close()
}

/** Torii: the bookmark ribbon with how many chapters are new. */
@Composable
fun ToriiRibbon(count: Long, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RibbonShape)
            .background(MaterialTheme.colorScheme.lacquer)
            .widthIn(min = 26.dp)
            .height(38.dp)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Text(
            text = if (count > 999) "999+" else count.toString(),
            color = OnLacquer,
            fontSize = if (count > 99) 11.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Torii: a small lacquer tag with a number or a word. */
@Composable
fun ToriiTag(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = OnLacquer,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.lacquer)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

/** Torii: the main button, red lacquer with a gilded edge; without [filled] only the edge. */
@Composable
fun ToriiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    filled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val content = if (filled) OnLacquer else colors.onBackground
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(if (filled) colors.lacquer else Color.Transparent)
            .border(1.5.dp, colors.gold, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(
            text = text,
            color = content,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Torii: small gilded heading of a group, with its line running to the edge. */
@Composable
fun ToriiGroup(text: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = text, color = colors.gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(colors.outlineVariant),
        )
    }
}

/**
 * Torii: a shelf that scrolls sideways. Each item is a cover [coverWidth] wide followed by [ToriiShelfGap] and its
 * name, so the covers stand on the board and the names stay under it.
 */
@Composable
fun ToriiShelfRow(coverWidth: Dp, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    Box(modifier = modifier.fillMaxWidth()) {
        ToriiBoard(modifier = Modifier.padding(top = coverWidth * 1.5f))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** Torii: the room the board takes between a cover and its name. */
@Composable
fun ToriiShelfGap() = Spacer(Modifier.height(BoardHeight + 8.dp))

/** Torii: two empty shelves, shown over the message when there's nothing to list. */
@Composable
fun ToriiEmptyShelves(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(72.dp)) {
        ToriiBoard()
        ToriiBoard()
    }
}
