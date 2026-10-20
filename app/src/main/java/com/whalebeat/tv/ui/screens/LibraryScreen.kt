package com.whalebeat.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.whalebeat.tv.api.ApiServer
import com.whalebeat.tv.data.AccountState
import com.whalebeat.tv.data.Playlist
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.PlayerUiState
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.PulsingDots
import com.whalebeat.tv.ui.components.SongRow
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.TvCard
import com.whalebeat.tv.ui.components.PetView
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.Gold
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue

@Composable
fun LibraryScreen(
    vm: AppViewModel,
    account: AccountState,
    favorites: List<Song>,
    playerState: PlayerUiState,
    onPlay: (Song, List<Song>, Int) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onRefreshVip: () -> Unit,
) {
    val history by vm.library.history.collectAsState()
    val current = playerState.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 2.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item("hero") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                if (com.whalebeat.tv.ui.theme.AppTheme.isDark) Color(0x1FFFFFFF) else Color(0x0F000000),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PetView(Modifier.size(width = 104.dp, height = 124.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "我的音乐",
                        color = Foam,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                    )
                    Text(
                        "收藏和最近听过的歌，都在这里。",
                        color = Mist,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("COLLECTION", color = Dim, fontSize = 8.sp, letterSpacing = 2.sp)
                    Text(
                        "${favorites.size} + ${history.size}",
                        color = IceBlue,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Light,
                    )
                }
            }
        }

        item("account") {
            AccountPanel(
                account = account,
                onLogin = onLogin,
                onLogout = onLogout,
                onRefreshVip = onRefreshVip,
            )
        }

        item("myPlaylistsTitle") {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("我的歌单", color = Foam, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (account.loggedIn) "${vm.userPlaylists.size} 张 · 账号同步" else "登录后同步",
                    color = Dim,
                    fontSize = 10.sp,
                )
                Spacer(Modifier.weight(1f))
                if (vm.userPlaylistsLoading) {
                    PulsingDots()
                } else if (account.loggedIn) {
                    TvButton(
                        "重新同步",
                        { vm.loadUserPlaylists(force = true) },
                        icon = Icons.Filled.Refresh,
                        compact = true,
                    )
                }
            }
        }

        item("myPlaylistsRow") {
            when {
                !account.loggedIn -> EmptyState(
                    "登录后同步我的歌单",
                    "扫码登录酷狗后，自建歌单和收藏歌单会出现在这里。",
                )

                vm.userPlaylistsError != null && vm.userPlaylists.isEmpty() -> Column {
                    EmptyState("歌单同步失败", vm.userPlaylistsError.orEmpty())
                    TvButton(
                        "重新同步",
                        { vm.loadUserPlaylists(force = true) },
                        icon = Icons.Filled.Refresh,
                    )
                }

                vm.userPlaylistsLoading && vm.userPlaylists.isEmpty() -> Row(
                    Modifier.fillMaxWidth().height(110.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) { PulsingDots() }

                vm.userPlaylists.isEmpty() -> EmptyState(
                    "还没有同步到歌单",
                    "如果你在酷狗里有自建或收藏歌单，点「重新同步」试试。",
                )

                else -> LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 4.dp),
                ) {
                    itemsIndexed(vm.userPlaylists, key = { _, item -> "my-" + item.id }) { _, playlist ->
                        MyPlaylistCard(playlist = playlist, onClick = { onOpenPlaylist(playlist) })
                    }
                }
            }
        }

        item("stats") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("我的收藏", "${favorites.size}", "首", Icons.Filled.Star, Modifier.weight(1f))
                StatCard("最近播放", "${history.size}", "首", Icons.Filled.Refresh, Modifier.weight(1f))
                StatCard("播放内核", "EXO", "PLAYER", Icons.Filled.PlayArrow, Modifier.weight(1f))
            }
        }

        if (current != null) {
            item("now") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Glass)
                        .border(1.dp, Line, RoundedCornerShape(18.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverArt(
                        url = current.coverSmall,
                        title = current.title,
                        modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        showWatermark = false,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("正在播放", color = Aqua, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(
                            current.title,
                            color = Foam,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(current.artist, color = Dim, fontSize = 11.sp, maxLines = 1)
                    }
                    TvButton("打开播放器", onOpenPlayer, icon = Icons.Filled.PlayArrow, compact = true)
                }
            }
        }

        item("favTitle") {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("我的收藏", color = Foam, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text("${favorites.size} 首", color = Dim, fontSize = 10.sp)
                Spacer(Modifier.weight(1f))
                Text("在播放器里按 ♥ 收藏当前歌曲", color = Dim, fontSize = 10.sp)
            }
        }

        if (favorites.isEmpty()) {
            item("favEmpty") {
                EmptyState(
                    "收藏舱还是空的",
                    "播放一首喜欢的歌，在播放器里按「收藏」，它就会出现在这里。",
                )
            }
        } else {
            itemsIndexed(favorites, key = { _, song -> "fav" + song.hash + song.id }) { index, song ->
                SongRow(
                    index = index,
                    song = song,
                    isCurrent = current?.hash == song.hash,
                    onClick = { onPlay(song, favorites, index) },
                    showAlbum = false,
                )
            }
        }

        item("historyTitle") {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("最近播放", color = Foam, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text("${history.size} 首", color = Dim, fontSize = 10.sp)
                Spacer(Modifier.weight(1f))
                if (history.isNotEmpty()) {
                    TvButton(
                        "清空",
                        { vm.library.clearHistory() },
                        compact = true,
                    )
                }
            }
        }

        if (history.isEmpty()) {
            item("historyEmpty") {
                EmptyState(
                    "还没有听完一首歌",
                    "去「推荐」或「搜索」挑一首开始播放。",
                )
            }
        } else {
            itemsIndexed(history, key = { _, song -> "his" + song.hash + song.id }) { index, song ->
                SongRow(
                    index = index,
                    song = song,
                    isCurrent = current?.hash == song.hash,
                    onClick = { onPlay(song, history, index) },
                    showAlbum = false,
                )
            }
        }

        item("about") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Glass)
                    .border(1.dp, Line, RoundedCornerShape(18.dp))
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("关于鲸歌", color = Foam, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text("v1.3.3 · 双主题 · armeabi-v7a", color = Dim, fontSize = 10.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "基于 MakcRe/KuGouMusicApi 的接口与签名协议构建。数据与音频版权归酷狗音乐所有，仅供个人学习与本地使用。",
                    color = Dim,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "局域网语音 API 已开启",
                    color = Foam,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "地址：${ApiServer.baseUrl()}\nToken：${ApiServer.token}",
                    color = Dim,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
            }
        }
    }
}

@Composable
private fun MyPlaylistCard(playlist: Playlist, onClick: () -> Unit) {
    TvCard(
        onClick = onClick,
        modifier = Modifier.width(152.dp).height(188.dp),
        shape = RoundedCornerShape(18.dp),
    ) { focused ->
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(118.dp)) {
                CoverArt(
                    url = playlist.coverLarge,
                    title = playlist.title,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                )
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xB3050A16))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        "我的",
                        color = IceBlue,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                Text(
                    playlist.title,
                    color = Foam,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${playlist.songCount} 首",
                    color = Dim,
                    fontSize = 9.sp,
                )
            }
        }
    }
}

@Composable
private fun AccountPanel(
    account: AccountState,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onRefreshVip: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Glass)
            .border(1.dp, Line, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (account.loggedIn && !account.avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = account.avatarUrl,
                contentDescription = null,
                modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape),
            )
        } else {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(
                        if (account.loggedIn) {
                            Brush.linearGradient(listOf(WhaleBlue, WhaleBlue))
                        } else {
                            Brush.linearGradient(listOf(Glass, Color(0x0AFFFFFF)))
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = if (account.loggedIn) {
                        if (com.whalebeat.tv.ui.theme.AppTheme.isDark) Color.Black else Color.White
                    } else {
                        IceBlue
                    },
                    modifier = Modifier.size(23.dp),
                )
            }
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (account.loggedIn) account.nickname.ifBlank { "酷狗用户 ${account.userId}" } else "登录酷狗账号",
                    color = Foam,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (account.loggedIn) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (account.conceptVip) Gold.copy(alpha = 0.16f) else Color(0x14000000),
                            )
                            .border(
                                1.dp,
                                if (account.conceptVip) Gold.copy(alpha = 0.5f) else Line,
                                RoundedCornerShape(5.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            account.vipLabel.ifBlank { "已登录" },
                            color = if (account.conceptVip) Gold else IceBlue,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                if (account.loggedIn) {
                    if (account.conceptVip) "概念版 VIP 已同步 · 会员歌曲可在线播放"
                    else "已登录 · 可在酷狗概念版开通 VIP 后自动同步"
                } else {
                    "扫码登录后同步概念版 VIP，在线播放会员歌曲与高品质音源"
                },
                color = Dim,
                fontSize = 10.sp,
                lineHeight = 14.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        if (account.loggedIn) {
            TvButton("同步VIP", onRefreshVip, icon = Icons.Filled.Refresh, compact = true)
            Spacer(Modifier.width(8.dp))
            TvButton("退出登录", onLogout, icon = Icons.Filled.ExitToApp, compact = true)
        } else {
            TvButton("扫码登录", onLogin, icon = Icons.Filled.Person, primary = true, compact = true)
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    unit: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(74.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Glass)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (com.whalebeat.tv.ui.theme.AppTheme.isDark) Color(0x26FFFFFF) else Color(0x14000000)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = IceBlue, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, color = Dim, fontSize = 10.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, color = Foam, fontSize = 20.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.width(3.dp))
                Text(unit, color = Mist, fontSize = 9.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
    }
}





