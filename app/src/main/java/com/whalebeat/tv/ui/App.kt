package com.whalebeat.tv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.whalebeat.tv.MainActivity
import com.whalebeat.tv.api.ApiNavigation
import com.whalebeat.tv.data.AccountState
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.MvPlayerController
import com.whalebeat.tv.player.PlaybackKeepService
import com.whalebeat.tv.player.PlayerManager
import com.whalebeat.tv.player.PlayerUiState
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.EqualizerBars
import com.whalebeat.tv.ui.components.OceanBackground
import com.whalebeat.tv.ui.components.PetView
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.screens.DetailScreen
import com.whalebeat.tv.ui.screens.HomeScreen
import com.whalebeat.tv.ui.screens.KtvScreen
import com.whalebeat.tv.ui.screens.LibraryScreen
import com.whalebeat.tv.ui.screens.MvScreen
import com.whalebeat.tv.ui.screens.PlaylistsScreen
import com.whalebeat.tv.ui.screens.RanksScreen
import com.whalebeat.tv.ui.screens.SearchScreen
import com.whalebeat.tv.ui.screens.SettingsScreen
import com.whalebeat.tv.ui.theme.Abyss
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue
import com.whalebeat.tv.ui.theme.motionSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.hypot

/** 全屏沉浸页：歌词（原正在播放）、MV、KTV。进入时走圆点扩张遮罩动画。 */
private fun Screen.isImmersive(): Boolean =
    this == Screen.NowPlaying || this == Screen.Mv || this == Screen.Ktv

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
    val homeFocus = remember { FocusRequester() }
    val navHomeFocus = remember { FocusRequester() }
    val searchNavFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    // 胶囊「设置」按钮专用：settingsFocus 已经挂在设置页第一行那个 chip 上（restoreFocus / firstChipFocus），
    // 同一个 FocusRequester 挂两个节点时 requestFocus() 会落到后挂的那个，页内按左键就永远跳不回胶囊。
    val settingsNavFocus = remember { FocusRequester() }
    // 搜索页输入框专用：胶囊「搜索」按钮按右键要直接进输入框。
    // 靠 Compose 自己的几何搜索不靠谱——从靠下的胶囊按钮往右找，输入框在屏幕顶部，
    // 找不到候选时焦点会跳到胶囊第一个按钮上。
    val searchFieldFocus = remember { FocusRequester() }
    // 记录左侧胶囊里「歌词黑胶 / MV / KTV」按钮在屏幕上的中心点，用作全屏页圆点动画的起止圆心
    val navOrigins = remember { mutableStateMapOf<Screen, Offset>() }

    // 普通页按返回：第一下只提示，2 秒内第二下弹出「后台播放 / 退出 / 取消」。
    var exitArmed by remember { mutableStateOf(false) }
    var showExitSheet by remember { mutableStateOf(false) }
    LaunchedEffect(exitArmed) {
        if (exitArmed) {
            delay(2_000)
            exitArmed = false
        }
    }
    BackHandler {
        when {
            // 退出面板开着：返回键 = 取消。
            showExitSheet -> showExitSheet = false
            vm.showLogin -> vm.closeLogin()
            // 歌单 / 榜单详情：回上一层列表。
            vm.canGoBack -> {
                exitArmed = false
                vm.back()
            }
            // 日推海报墙和全屏页（歌词 / MV / KTV）：回最近停留的普通页。
            vm.screen == Screen.Home || vm.screen.isImmersive() -> {
                exitArmed = false
                vm.exitFullscreen()
            }
            // 我的 / 歌单 / 榜单 / 搜索 / 设置：本身就是终点页，返回键不切页，
            // 第一下只提示，2 秒内再按一次弹出退出选项。
            exitArmed -> {
                exitArmed = false
                showExitSheet = true
            }
            else -> exitArmed = true
        }
    }

    // 进 MV / KTV 页先把手里的歌停下：两条音轨同时出声只会互相打架。
    LaunchedEffect(vm.screen) {
        if (vm.screen == Screen.Mv || vm.screen == Screen.Ktv) playerManager.pauseForMv()
    }

    LaunchedEffect(playerState.error) {
        errorVisible = playerState.error != null
        if (playerState.error != null) {
            delay(6_000)
            errorVisible = false
            playerManager.clearError()
        }
    }

    // ---- 全屏页入场/退出：圆点从导航按钮位置扩张/收缩，圆周羽化（类高斯模糊）过渡到下层界面 ----
    // 关键：用两个稳定槽位（slot0/slot1）交替承载“当前页”和“动画旧页”。切页时新页放进空闲槽位，
    // 正在显示的旧页留在原槽位里不搬动；动画结束后只清掉旧槽位，当前页节点自始至终没被重建，
    // 不会出现动画播完“闪一下又出现”。
    val screen = vm.screen
    val reveal = remember { Animatable(1f) }
    val localDensity = LocalDensity.current
    val config = LocalConfiguration.current
    // 冷启动直接落在日推时胶囊还没画过、没有实测坐标；按胶囊固定布局推算「日推」按钮中心，
    // 保证第一次退出日推时圆点也是从日推按钮处收缩而不是屏幕中心。
    val defaultHomeOrigin = remember(localDensity.density, config.screenHeightDp) {
        val d = localDensity.density
        Offset(47.5f * d, config.screenHeightDp * d / 2f - 176f * d)
    }
    var prevScreen by remember { mutableStateOf<Screen>(screen) }
    var transition by remember { mutableStateOf<ImmersiveTransition?>(null) }
    var transSeq by remember { mutableStateOf(0L) }
    var animStarted by remember { mutableStateOf(false) }
    val slot0 = remember { mutableStateOf<Screen?>(screen) }
    val slot1 = remember { mutableStateOf<Screen?>(null) }
    var activeSlot by remember { mutableStateOf(0) }
    if (screen != prevScreen) {
        val prev = prevScreen
        prevScreen = screen
        val animate = !AppTheme.reducedMotion
        val prevImmersive = prev.isImmersive()
        val curImmersive = screen.isImmersive()
        // 日推也是整屏海报墙：胶囊在其它基础页之间切换时不播动画，但进出日推走同一套圆点扩张/收缩。
        val enterHome = animate && screen == Screen.Home && !curImmersive && prev != Screen.Home && !prevImmersive
        val exitHome = animate && prev == Screen.Home && !prevImmersive && screen != Screen.Home && !curImmersive
        val enterImmersive = animate && curImmersive && !prevImmersive
        val exitImmersive = animate && !curImmersive && prevImmersive
        val entering = enterHome || enterImmersive
        val exiting = exitHome || exitImmersive
        val revealTarget = when {
            enterHome || exitHome -> Screen.Home
            enterImmersive -> screen
            exitImmersive -> prev
            else -> null
        }
        val origin = revealTarget?.let {
            navOrigins[it] ?: if (it == Screen.Home) defaultHomeOrigin else Offset.Zero
        } ?: Offset.Zero
        transition = when {
            entering -> ImmersiveTransition(++transSeq, from = prev, to = screen, enter = true, origin = origin)
            exiting -> ImmersiveTransition(++transSeq, from = prev, to = screen, enter = false, origin = origin)
            else -> null
        }
        animStarted = false
        if (entering || exiting) {
            // 新页面放进另一个空槽位，旧页面继续留在当前槽位里当动画层
            val newSlot = 1 - activeSlot
            if (newSlot == 0) slot0.value = screen else slot1.value = screen
            activeSlot = newSlot
        } else {
            if (activeSlot == 0) {
                slot0.value = screen
                slot1.value = null
            } else {
                slot1.value = screen
                slot0.value = null
            }
        }
    }
    LaunchedEffect(transition) {
        val t = transition ?: return@LaunchedEffect
        val start = if (t.enter) 0f else 1f
        val end = if (t.enter) 1f else 0f
        reveal.snapTo(start)
        animStarted = true
        reveal.animateTo(end, tween(if (t.enter) 760 else 620, easing = FastOutSlowInEasing))
        if (transition === t) {
            transition = null
            // 只清掉动画旧页面所在的槽位；当前页留在自己的槽位里继续显示，不换节点。
            if (activeSlot == 0) slot1.value = null else slot0.value = null
        }
    }

    Box(Modifier.fillMaxSize().background(Abyss)) {
        val t = transition
        val activeIndex = activeSlot
        val maskProgress = when {
            t == null -> 1f
            !animStarted -> if (t.enter) 0f else 1f
            else -> reveal.value
        }
        val origin = t?.origin ?: Offset.Zero
        // 两个槽位始终用固定 key 占位：当前页与动画旧页各在自己的槽位里渲染。
        // 入场：旧页在下、当前页(新) 在上并被圆形遮罩扩张裁出；
        // 退出：当前页(新) 在下、旧页在上并被圆形遮罩收缩裁掉。
        for (slotIndex in 0..1) {
            key("screen-slot-$slotIndex") {
                val s = if (slotIndex == 0) slot0.value else slot1.value
                if (s != null) {
                    val isActive = slotIndex == activeIndex
                    val maskNeeded = t != null && ((t.enter && isActive) || (!t.enter && !isActive))
                    val z = when {
                        t == null -> 0f
                        t.enter -> if (isActive) 1f else 0f
                        else -> if (isActive) 0f else 1f
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .zIndex(z)
                            .then(if (maskNeeded) Modifier.circleReveal(maskProgress, origin) else Modifier),
                    ) {
                        ScreenShell(
                            screen = s,
                            vm = vm,
                            playerManager = playerManager,
                            playerState = playerState,
                            homeFocus = homeFocus,
                            navHomeFocus = navHomeFocus,
                            searchNavFocus = searchNavFocus,
                            settingsFocus = settingsFocus,
                            settingsNavFocus = settingsNavFocus,
                            searchFieldFocus = searchFieldFocus,
                            onMvPlayer = onMvPlayer,
                            onNavOrigin = { target, offset -> navOrigins[target] = offset },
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
                    "再按一次返回键 · 退出或后台播放",
                    // 底色是固定的深色胶囊，文字不能跟皮肤走（浅色皮肤下 Foam 是深色，会看不见）。
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (showExitSheet) {
            ExitSheet(
                onBackground = {
                    showExitSheet = false
                    val activity = context.findActivity()
                    val goBackground: () -> Unit = {
                        val song = playerState.current
                        if (song != null) {
                            PlaybackKeepService.start(context, song.title, song.artist)
                        }
                        // 退到桌面，播放器留在进程里继续放；前台服务负责别让进程被回收。
                        activity?.moveTaskToBack(true)
                    }
                    // 第一次用要先过通知授权框：授权框没处理完就退桌面，框会被一起带走。
                    if (activity is MainActivity) {
                        activity.withNotificationPermission(goBackground)
                    } else {
                        goBackground()
                    }
                },
                onExit = {
                    showExitSheet = false
                    PlaybackKeepService.stop(context)
                    context.findActivity()?.finish()
                },
                onCancel = { showExitSheet = false },
            )
        }
    }
}

/**
 * 退出选项面板：后台播放 / 退出 / 取消。
 *
 * 沿用主页胶囊那套白色半透明玻璃；文字固定深色、不跟皮肤走，深色皮肤下也读得清。
 * 焦点锁在三个按钮之间：左右键手动切换，上下键直接吞掉，不会跑到面板外面去。
 */
@Composable
private fun ExitSheet(
    onBackground: () -> Unit,
    onExit: () -> Unit,
    onCancel: () -> Unit,
) {
    val requesters = remember { List(3) { FocusRequester() } }
    var focusedIndex by remember { mutableStateOf(0) }

    // 这个 Compose 版本的 requestFocus() 不返回结果，所以用「隔一会儿再请求一次」兜底：
    // 面板刚挂上时焦点可能还没量好，第一次请求会落空。
    LaunchedEffect(Unit) {
        repeat(4) {
            delay(120)
            runCatching { requesters[0].requestFocus() }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x73000000))
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val delta = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> null
                }
                if (delta == null) {
                    // 上下键吞掉：面板是唯一可操作的东西，不让焦点逃到底下那页。
                    return@onPreviewKeyEvent event.key == Key.DirectionUp || event.key == Key.DirectionDown
                }
                val next = (focusedIndex + delta).coerceIn(0, requesters.lastIndex)
                if (next != focusedIndex) {
                    focusedIndex = next
                    runCatching { requesters[next].requestFocus() }
                }
                true
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(540.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xF5FFFFFF), Color(0xE2FFFFFF)),
                    ),
                )
                .border(1.dp, Color(0xFFFFFFFF), RoundedCornerShape(30.dp))
                .padding(horizontal = 34.dp, vertical = 30.dp),
        ) {
            Text(
                "要离开吗？",
                color = Color(0xFF0A0A0A),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "后台播放：退到桌面，歌继续放\n退出：停止播放并关闭 App",
                color = Color(0xA6000000),
                fontSize = 14.sp,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExitChoice(
                    label = "后台播放",
                    primary = true,
                    onClick = onBackground,
                    modifier = Modifier.focusRequester(requesters[0]),
                )
                ExitChoice(
                    label = "退出",
                    primary = false,
                    onClick = onExit,
                    modifier = Modifier.focusRequester(requesters[1]),
                )
                ExitChoice(
                    label = "取消",
                    primary = false,
                    onClick = onCancel,
                    modifier = Modifier.focusRequester(requesters[2]),
                )
            }
        }
    }
}

@Composable
private fun ExitChoice(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(22.dp)
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = motionSpec(tween(120)),
        label = "exitChoiceScale",
    )
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                if (primary) {
                    Brush.verticalGradient(listOf(WhaleBlue, WhaleBlue.copy(alpha = 0.86f)))
                } else {
                    Brush.verticalGradient(listOf(Color(0x14101828), Color(0x0A101828)))
                },
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                // 深色主按钮上用白色选框，浅色次按钮上用鲸蓝，避免选框和底色同色而“消失”。
                color = when {
                    !focused -> Color(0x2E101828)
                    primary -> Color.White
                    else -> WhaleBlue
                },
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            // 链尾显式 focusable：只有 clickable 时外部 requestFocus() 会静默失败。
            .focusable(interactionSource = interaction)
            .padding(horizontal = 24.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (primary) Color.White else Color(0xFF0A0A0A),
            fontSize = 16.sp,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

/**
 * 全屏页转场的圆形遮罩：从导航按钮位置扩张/收缩。
 *
 * 早期版本给圆周做了一圈径向羽化（类高斯模糊），实现上要整屏离屏合成（Offscreen）
 * 再叠一层 DstIn 径向渐变遮罩，弱机器上每帧都很贵。现在改成硬边圆：直接 clipPath
 * 裁剪，不需要离屏图层，也不需要渐变遮罩。
 */
private fun Modifier.circleReveal(progress: Float, origin: Offset = Offset.Zero): Modifier =
    this.drawWithContent {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0.0005f) return@drawWithContent
        val center = if (origin == Offset.Zero) Offset(size.width / 2f, size.height / 2f) else origin
        // 从圆心到屏幕最远角的距离：保证进度 1 时完全盖满屏幕
        val maxR = hypot(
            maxOf(center.x, size.width - center.x),
            maxOf(center.y, size.height - center.y),
        )
        val radius = (p * maxR).coerceAtLeast(1f)
        val circle = Path().apply {
            addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
        }
        clipPath(circle) {
            this@drawWithContent.drawContent()
        }
        if (p < 1f) {
            // 圆周一圈细亮边，标出扩张/收缩的前沿
            drawCircle(
                color = Color.White.copy(alpha = 0.24f * (1f - p * 0.5f) * p),
                radius = radius,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }

private data class ImmersiveTransition(
    val id: Long,
    val from: Screen,
    val to: Screen,
    val enter: Boolean,
    val origin: Offset = Offset.Zero,
)

@Composable
private fun ScreenShell(
    screen: Screen,
    vm: AppViewModel,
    playerManager: PlayerManager,
    playerState: PlayerUiState,
    homeFocus: FocusRequester,
    navHomeFocus: FocusRequester,
    searchNavFocus: FocusRequester,
    settingsFocus: FocusRequester,
    settingsNavFocus: FocusRequester,
    searchFieldFocus: FocusRequester,
    onMvPlayer: (MvPlayerController?) -> Unit,
    onNavOrigin: (Screen, Offset) -> Unit = { _, _ -> },
) {
    val isHome = screen == Screen.Home
    if (screen.isImmersive()) {
        ScreenContent(screen, vm, playerManager, playerState, homeFocus, navHomeFocus, searchNavFocus, settingsFocus, settingsNavFocus, searchFieldFocus, onMvPlayer)
    } else {
        Box(Modifier.fillMaxSize()) {
            OceanBackground(Modifier.fillMaxSize()) {}
            val selected = when (screen) {
                is Screen.PlaylistDetail -> Screen.Playlists
                is Screen.RankDetail -> Screen.Ranks
                else -> screen
            }
            // 日推海报墙是一个全屏页面：不占胶囊列也不画胶囊，墙面铺满整屏；
            // 其他页面正常保留左侧 78dp 胶囊栏。进出日推时由圆点遮罩把胶囊盖住/揭开。
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = if (isHome) 0.dp else 78.dp),
            ) {
                ScreenContent(screen, vm, playerManager, playerState, homeFocus, navHomeFocus, searchNavFocus, settingsFocus, settingsNavFocus, searchFieldFocus, onMvPlayer)
            }
            if (!isHome) {
                CapsuleNav(
                    vm = vm,
                    selected = selected,
                    account = vm.account,
                    currentSong = playerState.current,
                    isPlaying = playerState.isPlaying,
                    showPet = AppTheme.petEnabled,
                    onSelect = { vm.openRoot(it, fromNav = true) },
                    onLogin = { vm.openLogin() },
                    navFocus = navHomeFocus,
                    searchFocus = searchNavFocus,
                    settingsFocus = settingsNavFocus,
                    onEnterSearch = { runCatching { searchFieldFocus.requestFocus() } },
                    onNavOrigin = onNavOrigin,
                )
            }
        }
    }
}

@Composable
private fun ScreenContent(
    screen: Screen,
    vm: AppViewModel,
    playerManager: PlayerManager,
    playerState: PlayerUiState,
    homeFocus: FocusRequester,
    navHomeFocus: FocusRequester,
    searchNavFocus: FocusRequester,
    settingsFocus: FocusRequester,
    settingsNavFocus: FocusRequester,
    searchFieldFocus: FocusRequester,
    onMvPlayer: (MvPlayerController?) -> Unit,
) {
    when (screen) {
        Screen.Home -> HomeScreen(
            vm = vm,
            playerState = playerState,
            restoreFocus = homeFocus,
            onExit = { vm.exitFullscreen() },
            onTogglePlay = { playerManager.togglePlayPause() },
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
                // 无歌时也要让返回键回到进入前的普通页，而不是落到顶层返回逻辑跑回日推
                androidx.activity.compose.BackHandler { vm.exitFullscreen() }
                // 无歌时歌词页同样是全屏舞台，必须自带背景，否则启动圆点动画里只剩文字、背景是空的
                Box(Modifier.fillMaxSize()) {
                    OceanBackground(Modifier.fillMaxSize()) {}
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
                }
            } else {
                PlayerScreen(
                    playerManager = playerManager,
                    onClose = { vm.exitFullscreen() },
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
                runCatching { searchNavFocus.requestFocus() }
            },
            fieldFocus = searchFieldFocus,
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
            onExit = { vm.exitFullscreen() },
            onActiveChange = onMvPlayer,
        )

        Screen.Ktv -> KtvScreen(
            vm = vm,
            playback = vm.ktvPlay,
            onExit = { vm.exitFullscreen() },
        )

        Screen.Settings -> SettingsScreen(
            onBack = { vm.openRoot(Screen.Home) },
            restoreFocus = settingsFocus,
            // 每行最左边那个按钮按左键要跳回胶囊，而不是串到下一行。
            // 必须用胶囊按钮自己的 requester：settingsFocus 挂在设置页第一个 chip 上。
            navFocus = settingsNavFocus,
            // 从胶囊点进来时焦点留在胶囊按钮上，不往设置页里跳。
            autoFocus = !vm.enteredFromNav,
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

// ---------------------------------------------------------------------------
// 纵向磨砂-glass 胶囊导航（取代原来的整条顶栏）
// ---------------------------------------------------------------------------

@Composable
private fun CapsuleNav(
    vm: AppViewModel,
    selected: Screen,
    account: AccountState,
    currentSong: Song?,
    isPlaying: Boolean,
    showPet: Boolean,
    onSelect: (Screen) -> Unit,
    onLogin: () -> Unit,
    navFocus: FocusRequester,
    searchFocus: FocusRequester,
    settingsFocus: FocusRequester,
    onEnterSearch: () -> Unit,
    onNavOrigin: (Screen, Offset) -> Unit,
) {
    // 把每个全屏入口按钮的中心点报给上层，用于圆点扩张/收缩动画的圆心定位
    val originModifier: (Screen) -> Modifier = { target ->
        Modifier.onGloballyPositioned { coords ->
            val b = coords.boundsInRoot()
            onNavOrigin(target, Offset(b.center.x, b.center.y))
        }
    }
    val mvFocus = remember { FocusRequester() }
    val ktvFocus = remember { FocusRequester() }
    val vinylFocus = remember { FocusRequester() }
    // 从全屏页（日推 / 歌词 / MV / KTV）退回来时，普通页不抢焦点，焦点还给刚才那颗胶囊按钮。
    // 胶囊是在退出动画里重新挂上的，所以重试几次直到拿到焦点。
    LaunchedEffect(vm.exitedFullscreen) {
        val requester = when (vm.exitedFullscreen) {
            Screen.Home -> navFocus
            Screen.Mv -> mvFocus
            Screen.Ktv -> ktvFocus
            Screen.NowPlaying -> vinylFocus
            else -> null
        } ?: return@LaunchedEffect
        // 胶囊是在退出动画里重新挂上的，没挂载时 requestFocus() 会抛异常，所以要重试；
        // 但一拿到焦点就立刻停手——原来固定连抢 1.4 秒，会把用户这期间按的每一个方向键都顶回去。
        repeat(12) {
            delay(100)
            val ok = runCatching { requester.requestFocus() }.isSuccess
            if (ok) return@LaunchedEffect
        }
    }
    Column(
        Modifier
            .fillMaxHeight()
            .width(78.dp)
            .padding(start = 15.dp, top = 18.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (showPet) {
            PetView(Modifier.size(width = 36.dp, height = 42.dp))
            Spacer(Modifier.height(3.dp))
        }
        // 窄版半透明白色磨砂玻璃胶囊（比上一版再窄 15%）
        // 注意：不要给这块加 Modifier.shadow，MIUI/HyperOS 上会给模糊层画出一块白色矩形底板。
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xD9FFFFFF),
                            Color(0xA6FFFFFF),
                            Color(0x80FFFFFF),
                        ),
                    ),
                )
                .border(1.dp, Color(0xCCFFFFFF), RoundedCornerShape(30.dp))
                .padding(horizontal = 5.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // 登录 / 已登录显示账号昵称
            val loginLabel = if (account.loggedIn) {
                account.nickname.trim().ifBlank { "我的" }.take(4)
            } else {
                "登录"
            }
            CapsuleItem(
                label = loginLabel,
                icon = Icons.Filled.Person,
                selected = selected == Screen.Library,
                avatarUrl = if (account.loggedIn) account.avatarUrl else null,
                onClick = { if (account.loggedIn) onSelect(Screen.Library) else onLogin() },
            )
            CapsuleItem(
                "日推",
                Icons.Filled.Home,
                selected == Screen.Home,
                modifier = Modifier.focusRequester(navFocus).then(originModifier(Screen.Home)),
            ) { onSelect(Screen.Home) }
            // 歌单与 MV 换位、榜单与 KTV 换位
            CapsuleItem(
                "MV",
                Icons.Filled.Movie,
                selected == Screen.Mv,
                modifier = Modifier.focusRequester(mvFocus).then(originModifier(Screen.Mv)),
            ) { onSelect(Screen.Mv) }
            CapsuleItem(
                "KTV",
                Icons.Filled.Mic,
                selected == Screen.Ktv,
                modifier = Modifier.focusRequester(ktvFocus).then(originModifier(Screen.Ktv)),
            ) { onSelect(Screen.Ktv) }

            // 「歌词」入口：当前歌曲封面做成的小黑胶唱片，播放时匀速转动
            VinylNavItem(
                song = currentSong,
                playing = isPlaying,
                selected = selected == Screen.NowPlaying,
                modifier = Modifier.focusRequester(vinylFocus).then(originModifier(Screen.NowPlaying)),
            ) { onSelect(Screen.NowPlaying) }
            CapsuleItem("歌单", Icons.Filled.List, selected == Screen.Playlists) { onSelect(Screen.Playlists) }
            CapsuleItem("榜单", Icons.Filled.Star, selected == Screen.Ranks) { onSelect(Screen.Ranks) }
            CapsuleItem(
                "搜索",
                Icons.Filled.Search,
                selected == Screen.Search,
                modifier = Modifier.focusRequester(searchFocus),
                onEnter = onEnterSearch,
            ) { onSelect(Screen.Search) }
            // 设置按钮收进胶囊里，排在搜索下面
            CapsuleItem(
                "设置",
                Icons.Filled.Settings,
                selected == Screen.Settings,
                modifier = Modifier.focusRequester(settingsFocus),
            ) { onSelect(Screen.Settings) }
        }
    }
}

/** 胶囊里的小黑胶唱片：中间是当前播放歌曲的封面，正在播放时转动；暂停则停在当前角度。 */
@Composable
private fun VinylNavItem(
    song: Song?,
    playing: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(19.dp)
    // 焦点态统一用白色高亮：浅色皮肤默认背景已经换成壁纸图，不再有"纯白底上白色高亮看不见"的问题。
    val focusFill = Color(0xCCFFFFFF)
    val pressedFill = Color(0xF5FFFFFF)
    val selectedFill = Color(0x66FFFFFF)
    val scale by animateFloatAsState(
        when {
            pressed -> 0.88f
            focused -> 1.05f
            else -> 1f
        },
        motionSpec(tween(130)),
        label = "vinylScale",
    )
    val angle = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        // 流畅模式：唱片不转了。它只要在播就一直转，等于播放期间每帧都要重绘这一块。
        if (!playing || AppTheme.reducedMotion) return@LaunchedEffect
        while (true) {
            angle.animateTo(
                targetValue = angle.value + 360f,
                animationSpec = tween(durationMillis = 6000, easing = LinearEasing),
            )
            angle.snapTo(angle.value % 360f)
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                when {
                    pressed -> pressedFill
                    focused -> focusFill
                    selected -> selectedFill
                    else -> Color.Transparent
                },
            )
            .border(
                if (focused) 2.dp else 0.dp,
                if (focused) Color.White else Color.Transparent,
                shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            // 同 CapsuleItem：链尾显式 focusable，外部 requestFocus() 才不会静默失败。
            .focusable(interactionSource = interaction)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .graphicsLayer { rotationZ = angle.value }
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            Color(0xFF34343A),
                            Color(0xFF0B0B0D),
                            Color(0xFF1B1B1F),
                        ),
                    ),
                )
                // 聚焦时黑胶自己再套一圈亮白边：墨色焦点块里它也是深色的，不加这圈容易糊成一团
                .border(
                    if (focused) 2.dp else 1.dp,
                    if (focused) Color.White else Color(0x44FFFFFF),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val cover = song?.coverSmall ?: song?.coverLarge
            if (!cover.isNullOrBlank()) {
                AsyncImage(
                    model = cover,
                    contentDescription = "歌词",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(21.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color(0x33FFFFFF), CircleShape),
                )
            } else {
                Box(
                    Modifier
                        .size(21.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF26364F)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.PlayCircle,
                        contentDescription = "歌词",
                        tint = Foam,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Box(
                Modifier
                    .size(3.5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF050505)),
            )
        }
    }
}

@Composable
private fun CapsuleItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    compact: Boolean = false,
    avatarUrl: String? = null,
    onEnter: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val selfFocus = remember { FocusRequester() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(17.dp)
    // 焦点态统一用白色高亮（和深色皮肤同一套）。
    // 以前浅色皮肤默认是纯白背景，白色高亮看不见，才临时换成墨色底；现在浅色默认背景是壁纸图，
    // 那套墨色逻辑删掉了。
    val focusFill = Color(0xCCFFFFFF)
    val pressedFill = Color(0xF5FFFFFF)
    val focusStroke = Color.White
    val selectedFill = Color(0x66FFFFFF)
    val contentColor = when {
        focused -> Color(0xFF0A0A0A)
        selected -> Color(0xFF0A0A0A)
        else -> Foam
    }
    // 聚焦 = 轻微放大；按下（遥控器 OK / 触摸）= 立刻缩一下再弹回，按下态优先于聚焦态
    val scale by animateFloatAsState(
        when {
            pressed -> 0.88f
            focused -> 1.05f
            else -> 1f
        },
        motionSpec(tween(130)),
        label = "capsuleScale",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                when {
                    pressed -> pressedFill
                    focused -> focusFill
                    selected -> selectedFill
                    else -> Color.Transparent
                },
            )
            .border(
                if (focused) 2.dp else 0.dp,
                if (focused) focusStroke else Color.Transparent,
                shape,
            )
            .focusRequester(selfFocus)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    // 手指/鼠标点胶囊不会把焦点带过来，而切页会把原来的焦点节点整个销毁，
                    // 结果下一次按方向键时焦点是从头开始找、落到胶囊第一个按钮上。
                    // 这里点完立刻把焦点按回自己。
                    runCatching { selfFocus.requestFocus() }
                    onClick()
                },
            )
            // 链尾显式挂一个 focusable：只有 clickable 自带的焦点目标时，外部 requestFocus() 会静默失败。
            .focusable(interactionSource = interaction)
            // 右键进页面：靠 Compose 几何搜索不可靠（页面入口离胶囊太远时会跳到胶囊第一个按钮上），
            // 所以这里显式把焦点交给页面自己的入口节点。
            .onPreviewKeyEvent { event ->
                if (
                    onEnter != null &&
                    event.type == KeyEventType.KeyDown &&
                    event.key == Key.DirectionRight
                ) {
                    onEnter()
                    true
                } else {
                    false
                }
            }
            .padding(horizontal = 2.dp, vertical = if (compact) 4.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (avatarUrl != null) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(17.dp).clip(CircleShape).border(1.dp, Color(0x66FFFFFF), CircleShape),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(17.dp),
                )
            }
            if (playing) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Aqua),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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

private fun NavGlass(): Color =
    if (AppTheme.isDark) Color(0x26FFFFFF) else Color(0x14101828)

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