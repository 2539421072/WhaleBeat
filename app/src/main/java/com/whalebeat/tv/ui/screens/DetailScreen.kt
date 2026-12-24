package com.whalebeat.tv.ui.screens

import com.whalebeat.tv.ui.components.TopFocusAnchor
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.whalebeat.tv.ui.components.WhaleMark
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue

@Composable
fun DetailScreen(
    vm: AppViewModel,
    playerState: PlayerUiState,
    onPlay: (Song, List<Song>, Int) -> Unit,
) {
    val detail = vm.detail
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(detail.loading, detail.songs.size) {
        if (!detail.loading && detail.songs.isNotEmpty()) {
            kotlinx.coroutines.delay(160)
            runCatching { firstFocus.requestFocus() }
        }
    }

    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 2.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("topAnchor") { TopFocusAnchor() }
        item("header") {
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvButton(
                        text = "返回",
                        onClick = { vm.back() },
                        icon = Icons.Filled.ArrowBack,
                        compact = true,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (vm.screen is com.whalebeat.tv.ui.Screen.RankDetail) "排行榜" else "歌单",
                        color = Dim,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Spacer(Modifier.height(12.dp))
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
                        url = detail.coverUrl,
                        title = detail.title,
                        modifier = Modifier
                            .size(164.dp)
                            .clip(RoundedCornerShape(20.dp)),
                        shape = RoundedCornerShape(20.dp),
                    )
                    Spacer(Modifier.width(22.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (AppTheme.isDark) Color(0x1FFFFFFF) else Color(0x0F000000))
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    when {
                                        vm.screen is com.whalebeat.tv.ui.Screen.RankDetail -> "CURATED CHART"
                                        detail.isUserPlaylist -> "MY PLAYLIST"
                                        else -> "CURATED PLAYLIST"
                                    },
                                    color = Aqua,
                                    fontSize = 8.sp,
                                    letterSpacing = 1.4.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            detail.title,
                            color = Foam,
                            fontSize = 28.sp,
                            lineHeight = 34.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            detail.subtitle,
                            color = Mist,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (detail.intro.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                detail.intro.replace("\n", " "),
                                color = Dim,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(13.dp))
                        val playQueue = detail.songs
                        Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                            Box(Modifier.focusRequester(firstFocus)) {
                                TvButton(
                                    text = "播放全部",
                                    onClick = {
                                        playQueue.firstOrNull()?.let {
                                            onPlay(it, playQueue, 0)
                                        }
                                    },
                                    icon = Icons.Filled.PlayArrow,
                                    primary = true,
                                    compact = true,
                                )
                            }
                            TvButton(
                                text = "随机播放",
                                onClick = {
                                    if (playQueue.isNotEmpty()) {
                                        val index = playQueue.indices.random()
                                        onPlay(playQueue[index], playQueue, index)
                                    }
                                },
                                compact = true,
                            )
                            if (detail.songs.isNotEmpty()) {
                                Text(
                                    "共 ${detail.songs.size} 首 · ${formatDuration(detail.songs.sumOf { it.durationMs })}",
                                    color = Dim,
                                    fontSize = 10.sp,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (detail.loading) {
            item("loading") {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 34.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WhaleMark(Modifier.size(width = 74.dp, height = 52.dp))
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("正在把这首歌单捞上来", color = Foam, style = MaterialTheme.typography.titleMedium)
                        Text("正在加载…", color = Dim, style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.width(18.dp))
                    PulsingDots()
                }
            }
        }

        if (detail.error != null && detail.songs.isEmpty()) {
            item("error") {
                Column(Modifier.fillMaxWidth()) {
                    EmptyState("这张歌单暂时听不到", detail.error.orEmpty())
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TvButton(
                            "再试一次",
                            { vm.retryDetail() },
                            icon = Icons.Filled.Refresh,
                        )
                    }
                }
            }
        }

        if (detail.songs.isNotEmpty()) {
            item("listTitle") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "歌曲列表",
                        color = Foam,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        "按 OK 播放 · 按返回键回到上一层",
                        color = Dim,
                        fontSize = 10.sp,
                    )
                }
            }
            itemsIndexed(detail.songs, key = { _, song -> song.hash + song.id }) { index, song ->
                SongRow(
                    index = index,
                    song = song,
                    isCurrent = playerState.current?.hash == song.hash,
                    onClick = { onPlay(song, detail.songs, index) },
                )
            }
        }
    }
}

