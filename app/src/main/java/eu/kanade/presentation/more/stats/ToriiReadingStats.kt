package eu.kanade.presentation.more.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.more.stats.data.StatsData
import tachiyomi.presentation.core.icons.ToriiIcons
import tachiyomi.presentation.core.theme.ToriiDisplayFont

internal fun minutesText(minutes: Long): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0L -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60}"
}

/** Torii: the week's goal, the last 7 days, the week and the month, and the most read titles of the month. */
@Composable
internal fun ToriiReadingStats(
    data: StatsData.Reading,
    onChangeGoal: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(ToriiIcons.Book, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
            Text("Sua leitura", fontFamily = ToriiDisplayFont, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
        }

        // Weekly goal
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerLowest)
                .border(1.dp, colors.outlineVariant)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("META DA SEMANA", fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                    Text(
                        "${data.weekChapters} de ${data.weeklyGoal} capítulos",
                        fontFamily = ToriiDisplayFont,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                    )
                }
                IconButton(onClick = { onChangeGoal(-5) }) {
                    Text("−", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { onChangeGoal(5) }) {
                    Text("+", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
            val progress = (data.weekChapters.toFloat() / data.weeklyGoal).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(colors.outlineVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(colors.primary),
                )
            }
            Text(
                if (data.weekChapters >= data.weeklyGoal) {
                    "Meta cumprida nos últimos 7 dias"
                } else {
                    "Faltam ${data.weeklyGoal - data.weekChapters} nos últimos 7 dias"
                },
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
            )
        }

        // Last 7 days
        val max = (data.lastDays.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            data.lastDays.forEachIndexed { index, (day, count) ->
                val isToday = index == data.lastDays.lastIndex
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(if (count > 0) "$count" else "", fontSize = 11.sp, color = colors.onSurfaceVariant)
                    Box(
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .width(18.dp)
                            .height((60f * count / max).coerceAtLeast(2f).dp)
                            .background(if (isToday) colors.primary else colors.onBackground.copy(alpha = 0.75f)),
                    )
                    Text(
                        day,
                        fontSize = 12.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (isToday) colors.primary else colors.onSurfaceVariant,
                    )
                }
            }
        }

        // Week and month
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Period("7 dias", data.weekChapters, data.weekMinutes, Modifier.weight(1f))
            Period("30 dias", data.monthChapters, data.monthMinutes, Modifier.weight(1f))
        }

        // Most read
        if (data.top.isNotEmpty()) {
            Column {
                Text(
                    "Mais lidos em 30 dias",
                    fontFamily = ToriiDisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                data.top.forEachIndexed { index, title ->
                    Row(
                        modifier = Modifier.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "%02d".format(index + 1),
                            fontFamily = ToriiDisplayFont,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            color = colors.outlineVariant,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                title.title,
                                fontFamily = ToriiDisplayFont,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${title.chapters} ${if (title.chapters == 1) "capítulo" else "capítulos"} · ${minutesText(title.minutes)}",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Period(label: String, chapters: Int, minutes: Long, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .border(1.dp, colors.outlineVariant)
            .padding(12.dp),
    ) {
        Text(label.uppercase(), fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, color = colors.onSurfaceVariant)
        Text("$chapters caps.", fontFamily = ToriiDisplayFont, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        Text(minutesText(minutes), fontSize = 12.sp, color = colors.onSurfaceVariant)
    }
}
