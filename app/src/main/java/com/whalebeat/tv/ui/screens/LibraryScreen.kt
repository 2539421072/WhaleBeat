package com.whalebeat.tv.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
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
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.Gold
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue
import kotlinx.coroutines.launch

/**
 * 「我的」页。这一页只留三件事：猜你喜欢、账号、我的歌单，加上正在播放和最近播放。
 * 收藏入口已经去掉（收藏的歌在「我喜欢的音乐」歌单里）。
 */
@Composable
fun LibraryScreen(
    vm: AppViewModel,
    account: AccountState,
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
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 2.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item("guess") {
            GuessCard(
                songs = vm.guess,
                note = vm.guessNote,
                loading = vm.guessLoading,
                onPlay = onPlay,
                onRefresh = { vm.loadGuess(force = true) },
                spinning = playerState.isPlaying &&
                    vm.guess.firstOrNull()?.hash == current?.hash,
            )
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

        item("footer") {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                TvButton(
                    text = "回到顶部",
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    compact = true,
                )
            }
        }
    }
}

/**
 * 顶部卡片：猜你喜欢。数据来自酷狗私人 FM（`/v2/personal_recommend`，就是手机
 * 端那个"猜你喜欢"），一次回 5 首，卡片只主推第一首。
 *
 * 高度压到原来的一半：左边 96dp 圆形黑胶，右边歌名/歌手/推荐理由，按钮竖排在
 * 最右侧——卡片整体 120dp 左右，不再占掉近三分之一屏。唱片在"这一首正在播"
 * 的时候会转，切歌或暂停就停在当前角度。
 */
@Composable
private fun GuessCard(
    songs: List<Song>,
    note: String,
    loading: Boolean,
    onPlay: (Song, List<Song>, Int) -> Unit,
    onRefresh: () -> Unit,
    spinning: Boolean,
) {
    val song = songs.firstOrNull()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        if (AppTheme.isDark) Color(0x1FFFFFFF) else Color(0x0F000000),
                        Color.Transparent,
                    ),
                ),
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VinylDisc(
            url = song?.coverLarge ?: song?.coverSmall,
            title = song?.title.orEmpty(),
            size = 96.dp,
            spinning = spinning,
        )
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "猜你喜欢",
                    color = Foam,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (AppTheme.isDark) Color(0x1FFFFFFF) else Color(0x0F000000))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        "PERSONAL FM",
                        color = Dim,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            when {
                loading && song == null -> PulsingDots()

                song == null -> Text(
                    "暂时没猜到，点「换一批」再试一次。",
                    color = Dim,
                    fontSize = 11.sp,
                )

                else -> {
                    Text(
                        song.title,
                        color = Foam,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        song.artist,
                        color = Mist,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        // 末尾报一下这一批有多少首——点「播放」是整批进队列，
                        // 和日推一样 30 首，不再只有 5 首就到底。
                        "${note.ifBlank { "根据你的听歌口味推荐" }} · ${songs.size} 首",
                        color = Dim,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (song != null) {
            Spacer(Modifier.width(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TvButton(
                    text = "播放",
                    onClick = { onPlay(song, songs, 0) },
                    icon = Icons.Filled.PlayArrow,
                    primary = true,
                    compact = true,
                )
                Spacer(Modifier.width(8.dp))
                TvButton(
                    text = "换一批",
                    onClick = onRefresh,
                    icon = Icons.Filled.Refresh,
                    compact = true,
                )
            }
        }
    }
}

/**
 * 圆形黑胶：封面裁成圆，叠两圈唱纹和一个轴心孔。
 * `spinning` 时匀速转，第一次转满一圈就把角度归零，避免长时间播放后
 * float 越滚越大。
 */
@Composable
private fun VinylDisc(
    url: String?,
    title: String,
    size: androidx.compose.ui.unit.Dp,
    spinning: Boolean,
) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(spinning) {
        if (!spinning) return@LaunchedEffect
        while (true) {
            angle.animateTo(
                targetValue = angle.value + 360f,
                animationSpec = tween(durationMillis = 12000, easing = LinearEasing),
            )
            angle.snapTo(angle.value % 360f)
        }
    }
    Box(
        Modifier
            .size(size)
            .graphicsLayer { rotationZ = angle.value }
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Color(0xFF0A0A0C)),
        )
        CoverArt(
            url = url,
            title = title,
            modifier = Modifier
                .fillMaxSize()
                .padding(size * 0.085f)
                .clip(CircleShape),
            shape = CircleShape,
            showWatermark = false,
        )
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            drawCircle(
                color = Color(0x1FFFFFFF),
                radius = r * 0.975f,
                style = Stroke(width = r * 0.014f),
            )
            drawCircle(
                color = Color(0x14FFFFFF),
                radius = r * 0.60f,
                style = Stroke(width = r * 0.010f),
            )
            drawCircle(
                color = Color(0x0DFFFFFF),
                radius = r * 0.55f,
                style = Stroke(width = r * 0.008f),
            )
        }
        Box(
            Modifier
                .size(size * 0.085f)
                .clip(CircleShape)
                .background(Color(0xFF0A0A0C))
                .border(1.dp, Color(0x33FFFFFF), CircleShape),
        )
    }
}

@Composable
private fun MyPlaylistCard(playlist: Playlist, onClick: () -> Unit) {
    TvCard(
        onClick = onClick,
        modifier = Modifier.width(152.dp).height(188.dp),
        shape = RoundedCornerShape(18.dp),
    ) {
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
                modifier = Modifier.size(52.dp).clip(CircleShape),
            )
        } else {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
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
                        if (AppTheme.isDark) Color.Black else Color.White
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
