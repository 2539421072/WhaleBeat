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
import com.whalebeat.tv.data.Playlist
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.PulsingDots
import com.whalebeat.tv.ui.components.SectionHeader
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.TvCard
import com.whalebeat.tv.ui.components.formatCount
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue

@Composable
fun PlaylistsScreen(
    vm: AppViewModel,
    onOpenPlaylist: (Playlist) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(vm.playlists.size) {
        if (vm.playlists.isNotEmpty()) {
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
                Column(Modifier.weight(1f)) {
                    SectionHeader(
                        title = "海风歌单",
                        subtitle = "从酷狗每日精选里，挑一张适合今晚的",
                    )
                }
                if (vm.playlistsLoading) {
                    PulsingDots(Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "共 ${vm.playlists.size} 张",
                    color = Dim,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }

        if (vm.playlistsError != null && vm.playlists.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth()) {
                    EmptyState("歌单被浪冲走了", vm.playlistsError.orEmpty())
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TvButton(
                            "重新打捞",
                            { vm.loadPlaylists(force = true) },
                            icon = Icons.Filled.Refresh,
                        )
                    }
                }
            }
        }

        if (vm.playlistsLoading && vm.playlists.isEmpty()) {
            items(8) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(236.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Glass),
                )
            }
        }

        itemsIndexed(vm.playlists, key = { _, item -> item.id }) { index, playlist ->
            TvCard(
                onClick = { onOpenPlaylist(playlist) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(236.dp)
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                shape = RoundedCornerShape(20.dp),
            ) { focused ->
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().height(154.dp)) {
                        CoverArt(
                            url = playlist.coverLarge,
                            title = playlist.title,
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                        )
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(9.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xB3050A16))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                            Text(
                                if (playlist.isUserPlaylist) "我的" else "歌单",
                                color = IceBlue,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(9.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0x99040A18))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                            Text(
                                if (playlist.isUserPlaylist) {
                                    "${playlist.songCount} 首"
                                } else {
                                    "${formatCount(playlist.playCount)} 播放"
                                },
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 9.sp,
                            )
                        }
                    }
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(
                            playlist.title,
                            color = if (focused && com.whalebeat.tv.ui.theme.AppTheme.isDark) Color.White else Foam,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "${playlist.creator}${if (playlist.tags.isBlank()) "" else " · ${playlist.tags}"}",
                            color = Dim,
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


