package eu.kanade.tachiyomi.ui.manga.join

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.toast
import androidx.compose.ui.platform.LocalContext
import tachiyomi.domain.manga.model.MangaCover as MangaCoverData
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.icons.ToriiIcons
import tachiyomi.presentation.core.theme.ToriiDisplayFont

/**
 * Torii: every source that has the manga, the furthest first, to tick the ones it should follow. "Procurar pelo
 * nome" covers the sources where the manga goes by another name.
 */
class JoinSourceScreen(private val mangaId: Long) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val viewModel =
            assistedMetroViewModel<JoinSourceViewModel, JoinSourceViewModel.Factory> { create(mangaId = mangaId) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val colors = MaterialTheme.colorScheme

        // Back from the search by name: what was picked there comes ticked
        LaunchedEffect(Unit) { viewModel.refreshLinked() }
        LaunchedEffect(state.saved) {
            if (state.saved) {
                context.toast(if (state.selected.isEmpty()) "Fontes separadas" else "Fontes juntadas")
                navigator.pop()
            }
        }

        Scaffold(
            topBar = { AppBar(title = "Juntar fontes", navigateUp = navigator::pop, scrollBehavior = it) },
            bottomBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { navigator.push(JoinSourceSearchScreen(mangaId)) },
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(ToriiIcons.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Procurar pelo nome", modifier = Modifier.padding(start = 6.dp))
                    }
                    Button(
                        onClick = viewModel::save,
                        shape = RoundedCornerShape(2.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.onBackground,
                            contentColor = colors.background,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            when (state.selected.size) {
                                0 -> "Salvar"
                                1 -> "Juntar 1 fonte"
                                else -> "Juntar ${state.selected.size} fontes"
                            },
                        )
                    }
                }
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            ) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(
                            state.title,
                            fontFamily = ToriiDisplayFont,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp,
                            lineHeight = 26.sp,
                        )
                        Text(
                            "Fonte atual: ${state.ownSource}" +
                                (state.ownLatest?.let { " · cap. ${number(it)}" } ?: ""),
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            "Marque as fontes que devem acompanhar este mangá. Os capítulos que elas tiverem à " +
                                "frente aparecem no Sumário.",
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        if (!state.done) {
                            LinearProgressIndicator(
                                progress = { if (state.total == 0) 0f else state.searched.toFloat() / state.total },
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .fillMaxWidth(),
                            )
                            Text(
                                "Procurando em ${state.searched} de ${state.total} fontes…",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        } else if (state.candidates.isEmpty()) {
                            Text(
                                "Nenhuma outra fonte achou este nome. Tente \"Procurar pelo nome\" com o nome que " +
                                    "você sabe que ele tem.",
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .fillMaxWidth()
                            .height(2.dp)
                            .drawBehind { drawRect(colors.onBackground) },
                    ) {}
                }
                items(state.candidates, key = { it.manga.id }) { candidate ->
                    val selected = candidate.manga.id in state.selected
                    val ahead = candidate.latest != null && (state.ownLatest == null || candidate.latest > state.ownLatest!!)
                    val rule = colors.outlineVariant
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.toggle(candidate.manga.id) }
                            .drawBehind {
                                drawLine(rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                            }
                            .padding(start = 8.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = selected, onCheckedChange = { viewModel.toggle(candidate.manga.id) })
                        MangaCover.Book(
                            data = MangaCoverData(
                                mangaId = candidate.manga.id,
                                sourceId = candidate.manga.source,
                                isMangaFavorite = candidate.manga.favorite,
                                url = candidate.manga.thumbnailUrl,
                                lastModified = candidate.manga.coverLastModified,
                            ),
                            modifier = Modifier.width(40.dp),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp),
                        ) {
                            Text(
                                candidate.sourceName,
                                fontFamily = ToriiDisplayFont,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                            )
                            Text(
                                candidate.manga.title,
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                candidate.latest?.let { "cap. ${number(it)}" } ?: "—",
                                fontFamily = ToriiDisplayFont,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = if (ahead) colors.primary else colors.onBackground,
                            )
                            if (ahead && state.ownLatest != null) {
                                val diff = candidate.latest!! - state.ownLatest!!
                                Text(
                                    "+${number(diff)} à frente",
                                    fontSize = 11.sp,
                                    color = colors.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            } else {
                                Text("${candidate.chapterCount} caps.", fontSize = 11.sp, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun number(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else "%.1f".format(value)
}
