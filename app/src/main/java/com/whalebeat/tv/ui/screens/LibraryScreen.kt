package com.whalebeat.tv.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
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
import com.whalebeat.tv.ui.components.TopFocusAnchor
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.CardTop
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.WhaleBlue
import com.whalebeat.tv.ui.theme.motionSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 「我的」页：一面唱片架。
 *
 * 结构只有一层：我的歌单墙（5 列方形封面）。聚焦放大 + 描边 + 阴影，按下有回弹，和主页胶囊、
 * KTV 点歌键同一套手感。
 *
 * 墙里的第一张卡是账号卡：外观和歌单卡一样，封面是用户头像，但整张卡不可聚焦，方向键只会
 * 选到卡里的「同步」「退出」按钮（未登录时是「扫码登录」）。
 *
 * 交互：方向键在卡片间移动，OK 打开歌单；「同步」同时刷新歌单和 VIP。
 * 猜你喜欢已经挪到日推页的海报墙里，这里不再出现。
 */
@Suppress("UNUSED_PARAMETER")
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
    val playlists = vm.userPlaylists
    val loginFocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()

    // 焦点：进页时落到歌单墙上，而且优先回到上次聚焦的那张（从歌单详情返回时不丢位置）。
    // requestFocus 可能在卡片还没挂上时静默失败（歌单是异步拉的、又叠着进页动画），
    // 所以拿到焦点之前重试几次。两个 effect：进入这一页时 + 歌单从空变成有数据时。
    // 从胶囊点进来时不抢焦点——焦点留在胶囊按钮上，用户按方向键自己进歌单墙。
    val fromNav = vm.enteredFromNav
    var focusDone by remember { mutableStateOf(false) }
    var focusedIndex by remember { mutableIntStateOf(-1) }
    val requesters = remember { mutableStateMapOf<Int, FocusRequester>() }
    // 几个 effect 可能同时触发抓焦点，加锁串行，避免互相把焦点抢来抢去。
    val focusLock = remember { Mutex() }

    suspend fun grabFocus() = focusLock.withLock {
        if (fromNav || focusDone || !account.loggedIn || playlists.isEmpty()) return@withLock
        val target = vm.libraryFocusIndex
        repeat(20) {
            delay(160)
            val requester = requesters[target] ?: requesters[0]
            if (requester != null) runCatching { requester.requestFocus() }
            delay(80)
            if (focusedIndex >= 0) {
                focusDone = true
                return@withLock
            }
        }
    }

    LaunchedEffect(Unit) {
        focusDone = false
        focusedIndex = -1
        if (fromNav) return@LaunchedEffect
        if (!account.loggedIn) {
            delay(220)
            runCatching { loginFocus.requestFocus() }
        } else {
            grabFocus()
        }
    }
    // 歌单从空变成有数据、皮肤切换（冷启动时主题从持久化读回来也算）都会整页重组并把焦点清掉，
    // 这时再抓一次，否则切完皮肤回到本页方向键就失灵了。
    LaunchedEffect(playlists.size, account.loggedIn, AppTheme.isDark) { grabFocus() }

    LazyVerticalGrid(
        columns = GridCells.Fixed(5),
        state = gridState,
        modifier = Modifier
            .fillMaxSize()
            // 深色皮肤 + 自定义背景图时整页压一层暗：否则浅色字直接压在亮色壁纸上看不清。
            .background(
                if (AppTheme.isDark && AppTheme.backgroundPath != null) {
                    Color(0x8C000000)
                } else {
                    Color.Transparent
                },
            ),
        contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 6.dp, bottom = 30.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "topAnchor") { TopFocusAnchor() }

        // 账号卡就是歌单墙的第一张卡：外观和旁边的歌单卡一样，只是整张卡不可聚焦，
        // 焦点只会落到卡里的「同步」「退出」（未登录时是「扫码登录」）按钮上。
        item(key = "profile") {
            ProfileTile(
                account = account,
                loading = vm.userPlaylistsLoading,
                loginFocus = loginFocus,
                onLogin = onLogin,
                onLogout = onLogout,
                onSync = {
                    vm.loadUserPlaylists(force = true)
                    onRefreshVip()
                },
            )
        }

        when {
            !account.loggedIn -> item(span = { GridItemSpan(maxLineSpan) }, key = "guest") {
                EmptyState(
                    "登录后同步我的歌单",
                    "扫码登录酷狗后，自建歌单和收藏歌单会出现在这里。",
                )
            }

            vm.userPlaylistsError != null && playlists.isEmpty() ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "error") {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EmptyState("歌单同步失败", vm.userPlaylistsError.orEmpty())
                        TvButton(
                            "重新同步",
                            { vm.loadUserPlaylists(force = true) },
                            icon = Icons.Filled.Refresh,
                        )
                    }
                }

            vm.userPlaylistsLoading && playlists.isEmpty() ->
                items(10, key = { "skeleton-$it" }) { PlaylistSkeleton() }

            playlists.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                EmptyState(
                    "还没有同步到歌单",
                    "如果你在酷狗里有自建或收藏歌单，点第一张卡片里的「同步」试试。",
                )
            }

            else -> itemsIndexed(playlists, key = { _, item -> "pl-${item.id}" }) { index, playlist ->
                val requester = remember { FocusRequester() }
                SideEffect { requesters[index] = requester }
                PlaylistTile(
                    playlist = playlist,
                    onClick = { onOpenPlaylist(playlist) },
                    onFocused = {
                        focusedIndex = index
                        vm.libraryFocusIndex = index
                    },
                    onBlurred = {
                        focusedIndex = -1
                        focusDone = false
                    },
                    modifier = Modifier.focusRequester(requester),
                )
            }
        }
    }
}

/**
 * 账号卡：歌单墙里的第一张卡，外观和歌单卡一致（方形封面 + 下方标题区），封面是用户头像。
 * 标题区固定写「我的歌单」，下面一行是「同步」「退出」按钮（未登录时是「扫码登录」）。
 *
 * 整张卡不可聚焦——没有 clickable / focusable，方向键永远选不中它，只能选卡里的按钮。
 */
@Composable
private fun ProfileTile(
    account: AccountState,
    loading: Boolean,
    loginFocus: FocusRequester,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onSync: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .clip(shape)
            .background(if (AppTheme.isDark) Color(0xE014171C) else CardTop)
            .border(1.dp, Line, shape),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            if (account.loggedIn && !account.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = account.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(Glass, Color(0x0AFFFFFF)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = null,
                        tint = IceBlue,
                        modifier = Modifier.size(64.dp),
                    )
                }
            }

        }

        // 标题区：固定写「我的歌单」，下面一行是「同步」「退出」（未登录时是「扫码登录」）。
        // 用 heightIn 而不是固定 68dp：按钮实际高度由 TvButton 决定，万一比预估高一点也不会被裁掉。
        Column(
            Modifier
                .heightIn(min = 68.dp)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = "我的歌单",
                color = Foam,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            // 按钮行铺满卡片内容宽并等分：窄卡（电视 5 列墙）下也不会把「退出」挤成两行。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (account.loggedIn) {
                    TvButton(
                        text = if (loading) "同步中" else "同步",
                        onClick = onSync,
                        icon = if (loading) null else Icons.Filled.Refresh,
                        compact = true,
                        dense = true,
                        centered = true,
                        modifier = Modifier.weight(1f),
                    )
                    TvButton(
                        text = "退出",
                        onClick = onLogout,
                        icon = Icons.Filled.ExitToApp,
                        compact = true,
                        dense = true,
                        centered = true,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    TvButton(
                        text = "扫码登录",
                        onClick = onLogin,
                        icon = Icons.Filled.Person,
                        primary = true,
                        compact = true,
                        dense = true,
                        centered = true,
                        modifier = Modifier
                            .focusRequester(loginFocus)
                            .weight(1f),
                    )
                }
            }
        }
    }
}

/** 歌单卡片：方形封面 + 歌单名 + 创建者。聚焦放大提亮，按下回弹。 */
@Composable
private fun PlaylistTile(
    playlist: Playlist,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    onBlurred: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        when {
            pressed -> 0.96f
            focused -> 1.05f
            else -> 1f
        },
        motionSpec(tween(150)),
        label = "tileScale",
    )
    val borderColor by animateColorAsState(
        when {
            focused && AppTheme.isDark -> Color.White
            focused -> WhaleBlue
            else -> Line
        },
        motionSpec(tween(150)),
        label = "tileBorder",
    )
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (AppTheme.isDark) Color(0xE014171C) else CardTop)
            .border(if (focused) 3.dp else 1.dp, borderColor, shape)
            // 这张卡片上有两个焦点目标：clickable 自带一个，链尾再显式挂一个 focusable。
            // 实测只留 clickable 的目标时，从左侧胶囊切回本页 requestFocus 会静默失败。
            // onFocusChanged / focusRequester 挂载时只向「链的后续节点」找焦点目标，
            // 所以每个 onFocusChanged 都要紧挨在它要监听的那个目标之前。
            .onFocusChanged { if (it.isFocused) onFocused() else onBlurred() }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .onFocusChanged { if (it.isFocused) onFocused() else onBlurred() }
            .then(modifier)
            .focusable(interactionSource = interaction),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            CoverArt(
                url = playlist.coverLarge,
                title = playlist.title,
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x99040A18))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(
                    "${playlist.songCount} 首",
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 9.sp,
                )
            }
        }
        Column(
            Modifier
                .height(68.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                playlist.title,
                color = if (focused && AppTheme.isDark) Color.White else Foam,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                playlist.creator,
                color = Dim,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaylistSkeleton() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (AppTheme.isDark) Color(0x990F1216) else Glass),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(if (AppTheme.isDark) Color(0x14FFFFFF) else Color(0x0A101828)),
        )
        Column(
            Modifier
                .height(68.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(0.72f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (AppTheme.isDark) Color(0x1FFFFFFF) else Color(0x14101828)),
            )
            Spacer(Modifier.height(7.dp))
            Box(
                Modifier
                    .fillMaxWidth(0.42f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (AppTheme.isDark) Color(0x14FFFFFF) else Color(0x0F101828)),
            )
        }
    }
}
