package com.whalebeat.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whalebeat.tv.data.Rank
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.PulsingDots
import com.whalebeat.tv.ui.components.SectionHeader
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.TvCard
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.Gold
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Mist

@Composable
fun RanksScreen(
    vm: AppViewModel,
    onOpenRank: (Rank) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(vm.ranks.size) {
        if (vm.ranks.isNotEmpty()) {
            kotlinx.coroutines.delay(180)
            runCatching { firstFocus.requestFocus() }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = rememberLazyGridState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                SectionHeader(
                    title = "潮汐榜单",
                    subtitle = "酷狗实时榜单，看看此刻大家在听什么",
                    modifier = Modifier.weight(1f),
                )
                if (vm.ranksLoading) PulsingDots(Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    "共 ${vm.ranks.size} 个榜单",
                    color = Dim,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }

        if (vm.ranksError != null && vm.ranks.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth()) {
                    EmptyState("榜单暂时退潮了", vm.ranksError.orEmpty())
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TvButton("重新查看", { vm.loadRanks(force = true) }, icon = Icons.Filled.Refresh)
                    }
                }
            }
        }

        if (vm.ranksLoading && vm.ranks.isEmpty()) {
            items(8) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Glass),
                )
            }
        }

        itemsIndexed(vm.ranks, key = { _, item -> item.id }) { index, rank ->
            TvCard(
                onClick = { onOpenRank(rank) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                shape = RoundedCornerShape(20.dp),
            ) { focused ->
                Box(Modifier.fillMaxSize()) {
                    // The cover is the point of a chart tile, so it gets no dim
                    // pass and only a bottom-anchored scrim: the top 40% is the
                    // artwork at full brightness, and the gradient exists purely
                    // to carry the white title at the bottom.
                    CoverArt(
                        url = rank.coverLarge,
                        title = rank.name,
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(20.dp),
                        dim = false,
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.45f to Color(0x0D040A18),
                                    1f to Color(0xC7040A18),
                                ),
                            ),
                    )
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(15.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0x26FFD479))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text("TOP", color = Gold, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                rank.updateFrequency.ifBlank { "每日更新" },
                                color = IceBlue.copy(alpha = 0.7f),
                                fontSize = 9.sp,
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            rank.name,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            rank.intro.ifBlank { "好音乐正在涨潮" },
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}


