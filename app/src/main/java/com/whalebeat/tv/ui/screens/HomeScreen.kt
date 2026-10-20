package com.whalebeat.tv.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.verticalScroll
import coil.compose.AsyncImage
import com.whalebeat.tv.data.Playlist
import com.whalebeat.tv.data.Rank
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.PlayerUiState
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.AccessBadge
import com.whalebeat.tv.ui.components.SectionHeader
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.TvCard
import com.whalebeat.tv.ui.components.PetView

import com.whalebeat.tv.ui.components.formatCount
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Coral
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.Gold
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue
import kotlin.math.sin

@Composable
fun HomeScreen(
    vm: AppViewModel,
    playerState: PlayerUiState,
    restoreFocus: FocusRequester,
    onPlay: (Song, List<Song>, Int) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenRank: (Rank) -> Unit,
) {
    val home = vm.home

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 44.dp,
                end = 44.dp,
                top = 24.dp,
                bottom = 28.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        if (vm.homeError != null && home.playlists.isEmpty()) {
            EmptyState(
                title = "海面暂时起了雾",
                subtitle = vm.homeError.orEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TvButton("重新连接", { vm.loadHome(force = true) }, icon = Icons.Filled.Refresh)
            }
        } else {
            DiscoverRow(
                title = "每日推荐",
                subtitle = "为你挑到的 4 首歌",
                songs = home.discover,
                loading = vm.homeLoading,
                current = playerState.current,
                onClick = { index ->
                    onPlay(home.discover[index], home.discover, index)
                },
            )
            Column {
                SectionHeader(
                    title = "精选歌单",
                    subtitle = "挑一张适合现在的歌单",
                )
                Spacer(Modifier.height(12.dp))
                PlaylistRow(home.playlists.take(4), vm.homeLoading, onOpenPlaylist)
            }
            Column {
                SectionHeader(
                    title = "热门榜单",
                    subtitle = "此刻大家都在听",
                )
                Spacer(Modifier.height(12.dp))
                RankRow(home.ranks.take(4), vm.homeLoading, onOpenRank)
            }
            Column {
                SectionHeader(
                    title = "新歌推荐",
                    subtitle = "最近发布的新声音",
                )
                Spacer(Modifier.height(12.dp))
                NewSongRow(home.newSongs.take(4), vm.homeLoading) { index ->
                    onPlay(home.newSongs[index], home.newSongs, index)
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    "鲸歌 · 安静听歌",
                    color = Dim.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun HeroPanel(
    firstFocus: FocusRequester,
    loading: Boolean,
    onStart: () -> Unit,
    onExplore: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "hero")
    val float by transition.animateFloat(
        initialValue = -7f,
        targetValue = 7f,
        animationSpec = infiniteRepeatable(tween(2600), RepeatMode.Reverse),
        label = "float",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(188.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(
                Brush.linearGradient(
                    if (AppTheme.isDark) {
                        listOf(Color(0x332B4AD9), Color(0x141B2F63), Color(0x0AFFFFFF))
                    } else {
                        listOf(Color(0xFFF3F6FF), Color(0xFFFAFBFF), Color(0xFFFFFFFF))
                    },
                ),
            )
            .border(1.dp, Line, RoundedCornerShape(30.dp)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(WhaleBlue.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(size.width * 0.80f, size.height * 0.40f),
                    radius = size.width * 0.36f,
                ),
                radius = size.width * 0.36f,
                center = Offset(size.width * 0.80f, size.height * 0.40f),
            )
            val path = Path().apply {
                moveTo(size.width * 0.56f, 0f)
                cubicTo(
                    size.width * 0.72f, size.height * 0.22f,
                    size.width * 0.55f, size.height * 0.66f,
                    size.width * 0.74f, size.height,
                )
            }
            drawPath(path, Color.White.copy(alpha = 0.08f), style = Stroke(1.dp.toPx()))
            val path2 = Path().apply {
                moveTo(size.width * 0.47f, 0f)
                cubicTo(
                    size.width * 0.60f, size.height * 0.28f,
                    size.width * 0.44f, size.height * 0.72f,
                    size.width * 0.59f, size.height,
                )
            }
            drawPath(path2, Color.White.copy(alpha = 0.05f), style = Stroke(1.dp.toPx()))
        }

        Row(
            Modifier
                .fillMaxSize()
                .padding(start = 32.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    "音乐播放器",
                    color = Dim,
                    fontSize = 10.sp,
                    letterSpacing = 2.2.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    text = "把喜欢的歌留在耳边",
                    color = Foam,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp,
                    maxLines = 1,
                )
                Spacer(Modifier.height(7.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Text(
                        text = "简单、干净的电视音乐播放器。\n遥控器一按，音乐就来了。",
                        color = Mist,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.focusRequester(firstFocus)) {
                        TvButton("开始听歌", onStart, icon = Icons.Filled.PlayArrow, primary = true)
                    }
                    TvButton("探索歌单", onExplore)
                }
            }

            Box(
                Modifier
                    .width(150.dp)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                PetView(
                    Modifier
                        .width(128.dp)
                        .height(154.dp),
                )
                if (loading) {
                    Text(
                        text = "正在打捞今日好音乐…",
                        color = IceBlue.copy(alpha = 0.7f),
                        fontSize = 9.sp,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverRow(
    title: String,
    subtitle: String,
    songs: List<Song>,
    loading: Boolean,
    current: Song?,
    onClick: (Int) -> Unit,
) {
    Column {
        SectionHeader(
            title = title,
            subtitle = subtitle,
        )
        Spacer(Modifier.height(12.dp))
        if (songs.isEmpty()) {
            SkeletonRow(height = 150.dp, loading = loading)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                songs.take(4).forEachIndexed { index, song ->
                    TvCard(
                        onClick = { onClick(index) },
                        modifier = Modifier
                            .weight(1f)
                            .height(156.dp),
                        shape = RoundedCornerShape(18.dp),
                    ) { focused ->
                        Box(Modifier.fillMaxSize()) {
                            CoverArt(
                                url = song.coverSmall,
                                title = song.title,
                                modifier = Modifier.fillMaxSize(),
                                shape = RoundedCornerShape(18.dp),
                                dim = true,
                            )
                            Column(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color(0xE6040A18)),
                                        ),
                                    )
                                    .padding(horizontal = 13.dp, vertical = 11.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (current?.hash == song.hash) {
                                        Text("正在播放", color = Aqua, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    AccessBadge(song.isFree, song.privilege)
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    song.title,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    song.artist,
                                    color = Color.White.copy(alpha = 0.66f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (focused) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (AppTheme.isDark) Color(0xE6FFFFFF) else Color(0xE6111111)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistRow(
    playlists: List<Playlist>,
    loading: Boolean,
    onOpen: (Playlist) -> Unit,
) {
    if (playlists.isEmpty()) {
        SkeletonRow(height = 232.dp, loading = loading)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        playlists.forEach { playlist ->
            TvCard(
                onClick = { onOpen(playlist) },
                modifier = Modifier
                    .weight(1f)
                    .height(232.dp),
                shape = RoundedCornerShape(20.dp),
            ) { focused ->
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().height(150.dp)) {
                        CoverArt(
                            url = playlist.coverSmall,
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
                            Text("歌单", color = IceBlue, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(
                            playlist.title,
                            color = if (focused && !AppTheme.isDark) Foam else if (focused) Color.White else Foam,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "${formatCount(playlist.playCount)} 播放 · ${playlist.creator}",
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

@Composable
private fun RankRow(
    ranks: List<Rank>,
    loading: Boolean,
    onOpen: (Rank) -> Unit,
) {
    if (ranks.isEmpty()) {
        SkeletonRow(height = 180.dp, loading = loading)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        ranks.forEach { rank ->
            TvCard(
                onClick = { onOpen(rank) },
                modifier = Modifier
                    .weight(1f)
                    .height(180.dp),
                shape = RoundedCornerShape(18.dp),
            ) { focused ->
                Box(Modifier.fillMaxSize()) {
                    CoverArt(
                        url = rank.coverSmall,
                        title = rank.name,
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(18.dp),
                        dim = true,
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xE6040A18), Color(0x66040A18), Color(0x22040A18)),
                                ),
                            ),
                    )
                    Column(
                        Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 16.dp, end = 20.dp),
                    ) {
                        Text(
                            "TOP",
                            color = Gold,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                        )
                        Text(
                            rank.name,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            rank.updateFrequency.ifBlank { "每日更新" },
                            color = Color.White.copy(alpha = 0.62f),
                            fontSize = 10.sp,
                        )
                    }
                    if (focused) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(12.dp)
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xE6FFD479)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color(0xFF231A00),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewSongRow(
    songs: List<Song>,
    loading: Boolean,
    onPlay: (Int) -> Unit,
) {
    if (songs.isEmpty()) {
        SkeletonRow(height = 196.dp, loading = loading)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        songs.forEachIndexed { index, song ->
            TvCard(
                onClick = { onPlay(index) },
                modifier = Modifier
                    .weight(1f)
                    .height(196.dp),
                shape = RoundedCornerShape(18.dp),
            ) { focused ->
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().height(126.dp)) {
                        CoverArt(
                            url = song.coverSmall,
                            title = song.title,
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                        )
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                        ) {
                            AccessBadge(song.isFree, song.privilege)
                        }
                    }
                    Column(Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) {
                        Text(
                            song.title,
                            color = if (focused && !AppTheme.isDark) Foam else if (focused) Color.White else Foam,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            song.artist,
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

@Composable
private fun SkeletonRow(height: androidx.compose.ui.unit.Dp, loading: Boolean) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        0.06f,
        if (loading) 0.16f else 0.07f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        repeat(4) {
            Box(
                Modifier
                    .weight(1f)
                    .height(height)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (AppTheme.isDark) Color.White.copy(alpha = alpha)
                        else Color(0xFF101828).copy(alpha = alpha),
                    )
                    .then(
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    if (AppTheme.isDark) Color(0x22040A18) else Color(0x0A101828),
                                ),
                            ),
                        ),
                    ),
            )
        }
    }
}





