package com.whalebeat.tv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.whalebeat.tv.R
import com.whalebeat.tv.api.ApiNavigation
import com.whalebeat.tv.player.MvPlayerController
import com.whalebeat.tv.player.PlayerManager
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.EqualizerBars
import com.whalebeat.tv.ui.components.OceanBackground
import com.whalebeat.tv.ui.components.PetView
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.WhaleBadge
import com.whalebeat.tv.ui.components.WhaleMark
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.screens.DetailScreen
import com.whalebeat.tv.ui.screens.HomeScreen
import com.whalebeat.tv.ui.screens.LibraryScreen
import com.whalebeat.tv.ui.screens.KtvScreen
import com.whalebeat.tv.ui.screens.MvScreen
import com.whalebeat.tv.ui.screens.PlaylistsScreen
import com.whalebeat.tv.ui.screens.RanksScreen
import com.whalebeat.tv.ui.screens.SearchScreen
import com.whalebeat.tv.ui.screens.SettingsScreen
import com.whalebeat.tv.data.AccountState
import com.whalebeat.tv.ui.theme.Abyss
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.CardBottom
import com.whalebeat.tv.ui.theme.CardTop
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Gold
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.OceanNight
import com.whalebeat.tv.ui.theme.TopBarMid
import com.whalebeat.tv.ui.theme.TopBarStart
import com.whalebeat.tv.ui.theme.WhaleBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WhaleBeatApp(
    playerManager: PlayerManager,
    onMvPlayer: (MvPlayerController?) -> Unit = {},
) {
    val vm: AppViewModel = viewModel()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        ApiNavigation.openNowPlaying.collect {
            vm.openRoot(Screen.NowPlaying)
        }
    }
    val playerState by playerManager.state.collectAsState()
    var errorVisible by remember { mutableStateOf(true) }
    val homeFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val searchTabFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val settingsFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    // 主页按一次 BACK 直接退出太容易误触（电视上尤其），改成两下：
    // 第一下在底部提示「再按一次返回键退出」，2 秒内没有第二下就自动撤销。
    // 其它页面仍然是按一次就回上一层，MV 页和播放页有自己的 BACK 处理。
    var exitArmed by remember { mutableStateOf(false) }
    LaunchedEffect(exitArmed) {
        if (exitArmed) {
            delay(2_000)
            exitArmed = false
        }
    }
    BackHandler {
        when {
            vm.showLogin -> vm.closeLogin()
            vm.screen != Screen.Home -> {
                exitArmed = false
                vm.back()
            }
            exitArmed -> {
                exitArmed = false
                context.findActivity()?.finish()
            }
            else -> exitArmed = true
        }
    }

    // 进 MV 页先把手里的歌停下：两条音轨同时出声只会互相打架。
    // 退出 MV 不自动续播，用户自己按播放。
    LaunchedEffect(vm.screen) {
        if (vm.screen == Screen.Mv) playerManager.pauseForMv()
    }

    LaunchedEffect(playerState.error) {
        errorVisible = playerState.error != null
        if (playerState.error != null) {
            delay(6_000)
            errorVisible = false
            playerManager.clearError()
        }
    }

    Box(Modifier.fillMaxSize().background(Abyss)) {
        // The animated ocean backdrop repaints every frame. The player page is
        // fully covered by its own album-art backdrop, so keeping the waves
        // alive underneath it only burns frames.
        // 播放页和 MV 页都是全屏沉浸的，海面动画在底下没人看得见，白烧帧。
        if (vm.screen != Screen.NowPlaying && vm.screen != Screen.Mv && vm.screen != Screen.Ktv) {
            OceanBackground(Modifier.fillMaxSize()) {}
        }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                // The player page is a full-bleed ambient screen; keeping the tab
                // bar on top would frame it and kill the effect.
                if (vm.screen != Screen.NowPlaying && vm.screen != Screen.Mv) {
                    TopBar(
                        selected = vm.selectedRoot(),
                        nowPlaying = playerState.current != null,
                        // 每页都有这只桌宠，位置固定在设置按钮左边；"我的"页原来
                        // 把它塞进顶部大卡片里，卡片改版后就只剩这里这一只了。
                        // 设置里可以关掉（AppTheme.petEnabled）。
                        showPet = AppTheme.petEnabled,
                        searchTabFocus = searchTabFocus,
                        account = vm.account,
                        onSelect = { vm.openRoot(it) },
                        onLogin = { vm.openLogin() },
                        onAccount = {
                            if (vm.account.loggedIn) vm.openRoot(Screen.Library) else vm.openLogin()
                        },
                        onOpenSettings = { vm.openRoot(Screen.Settings) },
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Crossfade(
                        targetState = vm.screen,
                        animationSpec = tween(220),
                        label = "screen",
                    ) { screen ->
                        when (screen) {
                            Screen.Home -> HomeScreen(
                                vm = vm,
                                playerState = playerState,
                                restoreFocus = homeFocus,
                                onPlay = { song, queue, index ->
                                    playerManager.play(song, queue, index)
                                    vm.library.recordPlayed(song)
                                },
                            )

                            Screen.Playlists -> PlaylistsScreen(
                                vm = vm,
                                onOpenPlaylist = vm::openPlaylist,
                            )

                            Screen.Ranks -> RanksScreen(
                                vm = vm,
                                onOpenRank = vm::openRank,
                            )

                            Screen.NowPlaying -> {
                                if (playerState.current == null) {
                                    Column(
                                        Modifier.fillMaxSize(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        EmptyState(
                                            "还没有正在播放",
                                            "去「日推」或「搜索」挑一首，播放器会在这里展开。",
                                        )
                                        TvButton(
                                            "去日推",
                                            { vm.openRoot(Screen.Home) },
                                            primary = true,
                                            icon = Icons.Filled.PlayArrow,
                                        )
                                    }
                                } else {
                                    PlayerScreen(
                                        playerManager = playerManager,
                                        onClose = { vm.openRoot(Screen.Home) },
                                        onToggleFavorite = { vm.toggleFavorites(it) },
                                        isFavorite = { vm.favHashes.contains(it.hash) },
                                        favNote = vm.favMessage,
                                        onSearchAlternative = { song ->
                                            playerManager.clearError()
                                            vm.openRoot(Screen.Search)
                                            vm.search(song.title)
                                        },
                                    )
                                }
                            }

                            Screen.Search -> SearchScreen(
                                vm = vm,
                                playerState = playerState,
                                onPlay = { song, queue, index ->
                                    playerManager.play(song, queue, index)
                                    vm.library.recordPlayed(song)
                                },
                                onFocusTopBar = {
                                    runCatching { searchTabFocus.requestFocus() }
                                },
                            )

                            Screen.Library -> LibraryScreen(
                                vm = vm,
                                account = vm.account,
                                playerState = playerState,
                                onPlay = { song, queue, index ->
                                    playerManager.play(song, queue, index)
                                    vm.library.recordPlayed(song)
                                },
                                onOpenPlayer = { vm.openRoot(Screen.NowPlaying) },
                                onOpenPlaylist = vm::openPlaylist,
                                onLogin = { vm.openLogin() },
                                onLogout = vm::logout,
                                onRefreshVip = vm::refreshVip,
                            )

                            Screen.Mv -> MvScreen(
                                vm = vm,
                                onExit = { vm.openRoot(Screen.Home) },
                                onActiveChange = onMvPlayer,
                            )

                            Screen.Ktv -> KtvScreen(
                                vm = vm,
                                playerManager = playerManager,
                                controller = vm.ktv(playerManager),
                                onExit = { vm.openRoot(Screen.Home) },
                            )

                            Screen.Settings -> SettingsScreen(
                                onBack = { vm.openRoot(Screen.Home) },
                                restoreFocus = settingsFocus,
                            )

                            is Screen.PlaylistDetail -> DetailScreen(
                                vm = vm,
                                playerState = playerState,
                                onPlay = { song, queue, index ->
                                    playerManager.play(song, queue, index)
                                    vm.library.recordPlayed(song)
                                },
                            )

                            is Screen.RankDetail -> DetailScreen(
                                vm = vm,
                                playerState = playerState,
                                onPlay = { song, queue, index ->
                                    playerManager.play(song, queue, index)
                                    vm.library.recordPlayed(song)
                                },
                            )
                        }
                    }
                }
            }

            if (playerState.error != null && errorVisible) {
                PlayerErrorToast(
                    message = playerState.error.orEmpty(),
                    paid = playerState.paidError,
                    onDismiss = {
                        errorVisible = false
                        playerManager.clearError()
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 28.dp),
                )
            }
        }


        if (vm.showLogin) {
            LoginOverlay(
                qrDataUrl = vm.loginQr?.imageDataUrl,
                statusText = vm.loginStatusText,
                loading = vm.loginLoading,
                error = vm.loginError,
                onRefresh = vm::beginQrLogin,
                onClose = vm::closeLogin,
            )
        }

        AnimatedVisibility(
            visible = exitArmed,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 96.dp),
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC0A0C0E))
                    .border(1.dp, Line, RoundedCornerShape(50))
                    .padding(horizontal = 24.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "再按一次返回键退出",
                    color = Foam,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun TopBar(
    selected: Screen,
    nowPlaying: Boolean,
    showPet: Boolean,
    searchTabFocus: androidx.compose.ui.focus.FocusRequester,
    account: AccountState,
    onSelect: (Screen) -> Unit,
    onLogin: () -> Unit,
    onAccount: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val now by produceState(initialValue = Date()) {
        while (true) {
            value = Date()
            delay(30_000)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .background(
                Brush.verticalGradient(
                    listOf(TopBarStart, TopBarMid, Color.Transparent),
                ),
            )
            .padding(horizontal = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Brand tile: the shipped artwork itself, cropped into the same
            // 13dp-radius square the vector mark used to sit in. The illustration
            // already carries its own pale backdrop, so it needs no fill colour —
            // only the hairline that keeps it from bleeding into the dark bar.
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .border(1.dp, Line, RoundedCornerShape(13.dp)),
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo),
                    contentDescription = "鲸歌",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text(
                    text = "鲸歌",
                    color = Foam,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    lineHeight = 24.sp,
                )
                Text(
                    text = "MUSIC PLAYER",
                    color = Dim,
                    fontSize = 8.sp,
                    letterSpacing = 2.4.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Spacer(Modifier.width(34.dp))
        // 8 个 tab 之后每个 tab 的横向空间被压得很紧，行内间隔从 4dp 收到 2dp，
        // 单个 tab 的内边距也在 NavTab 里收了一档，才不至于在 1080p 上换行。
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            NavTab("日推", Icons.Filled.Home, selected == Screen.Home) { onSelect(Screen.Home) }
            NavTab(
                "正在播放",
                Icons.Filled.PlayCircle,
                selected == Screen.NowPlaying,
                playing = nowPlaying,
            ) {
                onSelect(Screen.NowPlaying)
            }
            // 我的紧挨着正在播放：这两页是"我这一侧"的入口，歌单/榜单/搜索是"去找歌"。
            NavTab("我的", Icons.Filled.Person, selected == Screen.Library) { onSelect(Screen.Library) }
            // MV 夹在「我的」和「歌单」之间：左边是"我的东西"，右边是"去找东西"，
            // MV 更像前者——刷自己收藏/常听的歌的画面。
            NavTab("MV", Icons.Filled.Movie, selected == Screen.Mv) { onSelect(Screen.Mv) }
            // KTV 单独一页，紧挨着 MV：同一批歌、同一套画面，唱法不同而已。
            NavTab("KTV", Icons.Filled.Mic, selected == Screen.Ktv) { onSelect(Screen.Ktv) }
            NavTab("歌单", Icons.Filled.List, selected == Screen.Playlists) { onSelect(Screen.Playlists) }
            NavTab("榜单", Icons.Filled.Star, selected == Screen.Ranks) { onSelect(Screen.Ranks) }
            NavTab(
                "搜索",
                Icons.Filled.Search,
                selected == Screen.Search,
                modifier = Modifier.focusRequester(searchTabFocus),
            ) { onSelect(Screen.Search) }
        }
        Spacer(Modifier.weight(1f))
        if (showPet) {
            PetView(Modifier.size(width = 46.dp, height = 54.dp))
            Spacer(Modifier.width(8.dp))
        }
        SettingsButton(onClick = onOpenSettings)
        Spacer(Modifier.width(8.dp))
        AccountChip(
            account = account,
            onLogin = onLogin,
            onAccount = onAccount,
        )
        Spacer(Modifier.width(16.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now),
                color = Foam,
                fontSize = 20.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 1.sp,
            )
            Text(
                text = SimpleDateFormat("M月d日 EEE", Locale.CHINA).format(now),
                color = Dim,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun SettingsButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (focused) NavGlass() else Color.Transparent)
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) {
                    if (AppTheme.isDark) Color.White else WhaleBlue
                } else {
                    Line
                },
                CircleShape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Settings,
            contentDescription = "设置",
            tint = if (focused) Aqua else Mist,
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun AccountChip(
    account: AccountState,
    onLogin: () -> Unit,
    onAccount: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .height(38.dp)
            .clip(shape)
            .background(if (focused) NavGlass() else CardTop.copy(alpha = if (AppTheme.isDark) 0.06f else 0.7f))
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) {
                    if (AppTheme.isDark) Color.White else WhaleBlue
                } else {
                    Line
                },
                shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = if (account.loggedIn) onAccount else onLogin,
            )
            // 只留头像：8 个 tab 之后顶栏已经排满，昵称这一列在这里只是噪音，
            // 名字和 VIP 在「我的」页里还有完整的一份。
            .padding(horizontal = if (account.loggedIn) 6.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (account.loggedIn) {
            if (!account.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = account.avatarUrl,
                    contentDescription = account.nickname.ifBlank { "账号" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(26.dp).clip(CircleShape),
                )
            } else {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(WhaleBlue, WhaleBlue))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        account.nickname.take(1).ifBlank { "鲸" },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else {
            Icon(
                Icons.Filled.Person,
                contentDescription = null,
                tint = if (focused) Aqua else Mist,
                modifier = Modifier.size(15.dp),
            )
            Text("登录", color = Foam, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun NavGlass(): Color =
    if (AppTheme.isDark) Color(0x26FFFFFF) else Color(0x14101828)

@Composable
private fun NavTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    playing: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val scale by animateFloatAsState(if (focused) 1.045f else 1f, label = "navScale")
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                when {
                    focused -> if (AppTheme.isDark) Color(0x33FFFFFF) else Color(0x18101828)
                    selected -> if (AppTheme.isDark) Color(0x26FFFFFF) else Color(0x14000000)
                    else -> Color.Transparent
                },
            )
            .border(
                if (focused) 2.dp else 0.dp,
                if (focused) {
                    if (AppTheme.isDark) Color.White else WhaleBlue
                } else {
                    Color.Transparent
                },
                shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                focused -> Color.White
                selected -> IceBlue
                else -> Dim
            },
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            color = when {
                selected || focused -> Foam
                else -> Mist
            },
            style = MaterialTheme.typography.labelLarge,
            fontSize = 13.sp,
        )
        if (playing) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Aqua),
            )
        }
    }
}

@Composable
private fun MiniPlayer(
    playerManager: PlayerManager,
    modifier: Modifier = Modifier,
) {
    val state by playerManager.state.collectAsState()
    val song = state.current ?: return
    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 44.dp, vertical = 16.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.horizontalGradient(
                        if (AppTheme.isDark) {
                            listOf(Color(0xE6101B36), Color(0xE60B1428), Color(0xE6121D3B))
                        } else {
                            listOf(Color(0xF7FFFFFF), Color(0xF2FFFFFF), Color(0xF7FFFFFF))
                        },
                    ),
                )
                .border(
                    1.dp,
                    if (AppTheme.isDark) Color(0x2EFFFFFF) else Color(0x1A000000),
                    RoundedCornerShape(20.dp),
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { playerManager.togglePlayer(true) },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Line),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress)
                        .height(2.dp)
                        .background(Brush.horizontalGradient(listOf(Aqua, WhaleBlue))),
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    url = song.coverSmall,
                    title = song.title,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(11.dp)),
                    shape = RoundedCornerShape(11.dp),
                    showWatermark = false,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        color = Foam,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = song.artist,
                            color = Dim,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.isPlaying) {
                            Spacer(Modifier.width(9.dp))
                            EqualizerBars(Modifier.size(width = 16.dp, height = 10.dp), color = Aqua, bars = 3)
                        }
                    }
                }
                Text(
                    text = "${formatDuration(state.positionMs)} / ${formatDuration(state.durationMs)}",
                    color = Dim,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                MiniControl(Icons.Filled.SkipPrevious, "上一首") { playerManager.previous() }
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(WhaleBlue, WhaleBlue)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { playerManager.togglePlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                MiniControl(Icons.Filled.SkipNext, "下一首") { playerManager.next() }
            }
        }
    }
}

@Composable
private fun MiniControl(icon: ImageVector, description: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (focused) NavGlass() else Color.Transparent)
            .border(1.dp, if (focused) Aqua.copy(alpha = 0.5f) else Color.Transparent, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = if (focused) Foam else Mist, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun PlayerErrorToast(
    message: String,
    paid: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .width(600.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    if (AppTheme.isDark) {
                        listOf(Color(0xF01A1730), Color(0xF0161328))
                    } else {
                        listOf(Color(0xF7FFFFFF), Color(0xF2FFF7FA))
                    },
                ),
            )
            .border(
                1.dp,
                if (AppTheme.isDark) Color(0x55FF9BC4) else Color(0x33E85D7A),
                RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0x22FF9BC4)),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (paid) "VIP" else "!", color = Color(0xFFFFB3CE), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (paid) "这首会员歌曲暂时没播出来" else "播放遇到一点小浪花",
                color = Foam,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = if (paid) "$message · 也可去搜索现场版/翻唱版" else message,
                color = Mist,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Close, contentDescription = "关闭", tint = Mist, modifier = Modifier.size(16.dp))
        }
    }
}

/** Compose 里拿到的 Context 常常是 ContextWrapper，往上剥到 Activity 才能 finish。 */
private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
