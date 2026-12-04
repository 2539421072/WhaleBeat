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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.PlayerUiState
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.PulsingDots
import com.whalebeat.tv.ui.components.SongRow
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.Mist
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 日推：整页只有一份「每日推荐」。
 *
 * 结构照抄歌单详情页（`DetailScreen`）：顶部一张大封面卡片，下面是歌单式的
 * 竖排曲目。之前只有列表没有卡片，看着不像一张"歌单"，而每日推荐在上游就是
 * 一张固定 30 首的歌单，卡片正好把"这是什么、今天几号、共多少首"一次讲清。
 */
@Composable
fun HomeScreen(
    vm: AppViewModel,
    playerState: PlayerUiState,
    restoreFocus: FocusRequester,
    onPlay: (Song, List<Song>, Int) -> Unit,
) {
    val daily = vm.home.daily
    val today = remember { SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date()) }

    // 首页是冷启动第一屏，没人替它求焦点：不主动要一次，遥控器第一次方向键
    // 只会落到顶栏，得按第二下才进列表。焦点落在卡片上的「播放全部」，和
    // 歌单详情页保持一致。
    LaunchedEffect(daily.size) {
        if (daily.isNotEmpty()) {
            delay(180)
            runCatching { restoreFocus.requestFocus() }
        }
    }

    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("hero") {
            DailyHeroCard(
                daily = daily,
                today = today,
                loading = vm.homeLoading,
                focus = restoreFocus,
                onPlay = onPlay,
                onRefresh = { vm.loadHome(force = true) },
            )
        }

        if (daily.isEmpty() && vm.homeError != null) {
            item("error") {
                Column(Modifier.fillMaxWidth()) {
                    EmptyState("今天还没拿到推荐", vm.homeError.orEmpty())
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TvButton(
                            "再试一次",
                            { vm.loadHome(force = true) },
                            icon = Icons.Filled.Refresh,
                        )
                    }
                }
            }
        }

        if (daily.isEmpty() && vm.homeError == null) {
            items(9) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(62.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Glass),
                )
            }
        }

        itemsIndexed(daily, key = { _, song -> song.hash + song.id }) { index, song ->
            SongRow(
                index = index,
                song = song,
                isCurrent = playerState.current?.hash == song.hash,
                onClick = { onPlay(song, daily, index) },
            )
        }
    }
}

/**
 * 大封面卡片。几何与 `DetailScreen` 的表头一致（164dp 封面、26dp 圆角、
 * 同一层横向渐变），这样从日推点进任意歌单不会觉得换了个应用。
 */
@Composable
private fun DailyHeroCard(
    daily: List<Song>,
    today: String,
    loading: Boolean,
    focus: FocusRequester,
    onPlay: (Song, List<Song>, Int) -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(Color(0x1F000000), Color(0x0A000000), Color(0x05FFFFFF)),
                ),
            )
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            url = daily.firstOrNull()?.coverLarge,
            title = "每日推荐",
            modifier = Modifier
                .size(164.dp)
                .clip(RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
        )
        Spacer(Modifier.width(22.dp))
        Column(Modifier.weight(1f)) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x1FFFFFFF))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    "DAILY MIX",
                    color = Aqua,
                    fontSize = 8.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "每日推荐",
                color = Foam,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                when {
                    daily.isNotEmpty() -> "$today · 每天零点后重算，固定 30 首"
                    loading -> "正在取今天的那 30 首…"
                    else -> "每天零点后重算一次"
                },
                color = Mist,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(13.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                if (daily.isNotEmpty()) {
                    Box(Modifier.focusRequester(focus)) {
                        TvButton(
                            text = "播放全部",
                            onClick = { onPlay(daily[0], daily, 0) },
                            icon = Icons.Filled.PlayArrow,
                            primary = true,
                            compact = true,
                        )
                    }
                    TvButton(
                        text = "随机播放",
                        onClick = {
                            val index = daily.indices.random()
                            onPlay(daily[index], daily, index)
                        },
                        compact = true,
                    )
                } else if (loading) {
                    PulsingDots()
                }
                TvButton(
                    text = "刷新",
                    onClick = onRefresh,
                    icon = Icons.Filled.Refresh,
                    compact = true,
                )
                if (daily.isNotEmpty()) {
                    Text(
                        "共 ${daily.size} 首 · ${formatDuration(daily.sumOf { it.durationMs })}",
                        color = Dim,
                        fontSize = 10.sp,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
        }
    }
}
