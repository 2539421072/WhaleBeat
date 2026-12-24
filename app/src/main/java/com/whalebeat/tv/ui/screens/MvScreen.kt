package com.whalebeat.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.content.Context
import android.view.TextureView
import android.view.inputmethod.InputMethodManager
import coil.compose.AsyncImage
import com.whalebeat.tv.data.MvCandidate
import com.whalebeat.tv.data.MvItem
import com.whalebeat.tv.data.MvMatchState
import com.whalebeat.tv.data.MvRepository
import com.whalebeat.tv.data.MvVersionPreference
import com.whalebeat.tv.data.Playlist
import com.whalebeat.tv.player.MvPlayerController
import com.whalebeat.tv.player.MvUiState
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.Glyph
import com.whalebeat.tv.ui.components.GlyphShape
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.motionSpec
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// MV 页固定用一套暗色，不跟主题走。
//
// 全屏视频底下任何半透明的浅色面板都会变成一块脏灰；而浅色主题下
// TvButton / TvCard 是"深字浅底"，直接铺在黑视频上完全看不清。所以这里
// 自建了三个小控件（胶囊、圆钮、行），只认白字 + 白玻璃。
// ---------------------------------------------------------------------------

private val MvBg = Color(0xFF000000)
private val MvPanel = Color(0xF20A0C0E)
private val MvText = Color(0xFFFFFFFF)
private val MvSub = Color(0xCCFFFFFF)
private val MvDim = Color(0x8AFFFFFF)
private val MvFaint = Color(0x4DFFFFFF)
private val MvAccent = Color(0xFF7FD4E8)
private val MvGlass = Color(0x1FFFFFFF)
private val MvGlassStrong = Color(0x33FFFFFF)
private val MvLine = Color(0x1FFFFFFF)

private enum class MvDrawerTab(val label: String, val hint: String) {
    PLAYLIST("歌单", "挑一个歌单，逐首匹配 MV"),
    QUEUE("队列", "本次刷到的 MV"),
    SEARCH("搜索", "按歌名 / 歌手找 MV"),
}

@Composable
fun MvScreen(
    vm: AppViewModel,
    onExit: () -> Unit,
    onActiveChange: (MvPlayerController?) -> Unit = {},
) {
    val controller = vm.mv
    val state by controller.state.collectAsState()
    // 版本偏好走回调：设置页切换后，下一次逐首匹配立刻按新偏好挑。
    val repo = remember {
        MvRepository(vm.api) {
            if (AppTheme.mvKtvFirst) MvVersionPreference.KTV_FIRST else MvVersionPreference.ORIGINAL_FIRST
        }
    }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val hostView = LocalView.current
    val imeManager = remember(hostView) {
        hostView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    }

    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val drawerFirstFocus = remember { FocusRequester() }
    val emptyFirstFocus = remember { FocusRequester() }
    val errorFocus = remember { FocusRequester() }
    // 控制条打开时，↑ 把焦点送到进度条，←→ 在上面调 ±10 秒。
    val seekFocus = remember { FocusRequester() }
    var seekFocused by remember { mutableStateOf(false) }
    // 平板上输入框一聚焦就会弹软键盘，方向键全被 IME 吃掉。按键盘上的「搜索」
    // 之后把焦点交给结果列表第一项，才走得动。
    val searchListFocus = remember { FocusRequester() }

    var controlsOpen by remember { mutableStateOf(false) }
    var drawer by remember { mutableStateOf<MvDrawerTab?>(null) }
    var lastTab by remember { mutableStateOf(MvDrawerTab.PLAYLIST) }
    var hudVisible by remember { mutableStateOf(true) }
    var hudTick by remember { mutableIntStateOf(0) }
    var showHint by remember { mutableStateOf(true) }

    // 歌单抽屉：一级是歌单列表，二级是这个歌单的逐首 MV 匹配结果。
    var openedPlaylist by remember { mutableStateOf<Playlist?>(null) }
    val candidates = remember { mutableStateListOf<MvCandidate>() }
    var mappingTotal by remember { mutableIntStateOf(0) }
    var mappingDone by remember { mutableIntStateOf(0) }
    var playlistLoading by remember { mutableStateOf(false) }
    var playlistError by remember { mutableStateOf<String?>(null) }
    var mapJob by remember { mutableStateOf<Job?>(null) }

    // 搜索抽屉
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<MvItem>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onActiveChange(controller)
        onDispose {
            onActiveChange(null)
            // 离开 MV 页就停声，别让画面走了声音还在厅里响。
            if (controller.state.value.isPlaying) controller.togglePlayPause()
        }
    }

    LaunchedEffect(Unit) {
        rootFocus.requestFocus()
        delay(4_800)
        hudVisible = false
        delay(1_600)
        showHint = false
    }

    // 空态时焦点要落在「选歌单」上，否则第一次进来按方向键是在一块全屏黑玻璃里瞎逛。
    LaunchedEffect(state.queue.isEmpty()) {
        if (state.queue.isEmpty()) {
            delay(140)
            runCatching { emptyFirstFocus.requestFocus() }
        }
    }

    LaunchedEffect(state.error) {
        if (state.error != null) {
            delay(100)
            runCatching { errorFocus.requestFocus() }
        }
    }

    LaunchedEffect(hudTick) {
        if (hudTick > 0) {
            hudVisible = true
            delay(3_600)
            hudVisible = false
        }
    }

    LaunchedEffect(controlsOpen) {
        if (controlsOpen) {
            delay(60)
            runCatching { playFocus.requestFocus() }
        }
    }

    LaunchedEffect(drawer, openedPlaylist, playlistLoading) {
        if (drawer != null) {
            delay(90)
            runCatching { drawerFirstFocus.requestFocus() }
        }
    }

    val closeDrawer: () -> Unit = {
        drawer = null
        openedPlaylist = null
        mapJob?.cancel()
        keyboard?.hide()
        hudTick += 1
        scope.launch {
            delay(80)
            runCatching { rootFocus.requestFocus() }
        }
    }

    val startQueue: (List<MvItem>, Int, String) -> Unit = { items, index, title ->
        if (items.isNotEmpty()) {
            controller.playQueue(items, index, title)
            drawer = null
            openedPlaylist = null
            controlsOpen = false
            hudTick += 1
            scope.launch {
                delay(80)
                runCatching { rootFocus.requestFocus() }
            }
        }
    }

    val openDrawer: (MvDrawerTab) -> Unit = { tab ->
        lastTab = tab
        drawer = tab
        controlsOpen = false
        keyboard?.hide()
        if (tab == MvDrawerTab.PLAYLIST) {
            // 只取用户自己的歌单。歌单广场那批推荐歌单跟「我的音乐」没关系，
            // 拿来做 MV 队列对不上用户的预期。
            if (vm.account.loggedIn) vm.loadUserPlaylists()
        }
    }

    val runSearch: () -> Unit = {
        val q = query.trim()
        if (q.isNotEmpty()) {
            scope.launch {
                searching = true
                searchError = null
                runCatching { repo.search(q, 1, 30) }
                    .onSuccess {
                        searchResults = it.items
                        searching = false
                    }
                    .onFailure {
                        searchError = it.message ?: "MV 搜索失败"
                        searching = false
                    }
            }
        }
    }

    LaunchedEffect(query) {
        if (query.trim().length >= 2) {
            delay(600)
            runSearch()
        }
    }

    val openPlaylist: (Playlist) -> Unit = { playlist ->
        openedPlaylist = playlist
        candidates.clear()
        mappingTotal = 0
        mappingDone = 0
        playlistLoading = true
        playlistError = null
        mapJob?.cancel()
        mapJob = scope.launch {
            val detail = runCatching { vm.api.playlistSongs(playlist) }.getOrNull()
            if (detail == null) {
                playlistLoading = false
                playlistError = "歌单加载失败，检查网络后重试"
                return@launch
            }
            val songs = detail.songs
            songs.forEach {
                candidates += MvCandidate(
                    title = it.title,
                    artist = it.artist,
                    durationMs = it.durationMs,
                    coverUrl = it.coverSmall,
                )
            }
            mappingTotal = songs.size
            playlistLoading = false
            // 不预先占位：MatchAll 的并发由 MvRepository 的信号量控制，
            // 30 首歌大约 8-15 秒逐个点亮。
            songs.forEachIndexed { index, song ->
                launch {
                    if (index in candidates.indices) {
                        candidates[index] = candidates[index].copy(state = MvMatchState.SEARCHING)
                    }
                    val mv = repo.match(song.title, song.artist, song.durationMs)
                    if (index in candidates.indices) {
                        candidates[index] = candidates[index].copy(
                            state = if (mv != null) MvMatchState.FOUND else MvMatchState.MISSING,
                            mv = mv,
                        )
                    }
                    mappingDone += 1
                }
            }
        }
    }

    BackHandler {
        when {
            drawer != null -> closeDrawer()
            controlsOpen -> {
                controlsOpen = false
                scope.launch {
                    delay(60)
                    runCatching { rootFocus.requestFocus() }
                }
            }
            else -> onExit()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MvBg)
            .focusRequester(rootFocus)
            // BACK 在预览阶段就吃掉：抽屉/控制条里的列表项一旦有焦点，按键会先被
            // 焦点系统当成「取消选中」，用户得按两下才关得掉。这里让根先拿到返回，
            // 有抽屉就关抽屉、有控制条就收控制条，一次就够。
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (event.key == Key.Back) {
                    return@onPreviewKeyEvent when {
                        drawer != null -> {
                            closeDrawer()
                            true
                        }
                        controlsOpen -> {
                            controlsOpen = false
                            seekFocused = false
                            scope.launch {
                                delay(60)
                                runCatching { rootFocus.requestFocus() }
                            }
                            true
                        }
                        else -> false
                    }
                }
                // 控制条升起时上下键不再切 MV：↑ 把焦点送到进度条，↓ 送回按钮行。
                // 想换一支就按「下一支」或媒体键，别在调进度时被切走。
                if (controlsOpen && drawer == null) {
                    when (event.key) {
                        Key.DirectionUp -> {
                            if (!seekFocused) {
                                runCatching { seekFocus.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionDown -> {
                            if (seekFocused) {
                                runCatching { playFocus.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (drawer != null) return@onKeyEvent false
                if (state.queue.isEmpty()) return@onKeyEvent false
                if (!controlsOpen) {
                    when (event.key) {
                        Key.DirectionUp -> {
                            controller.previous()
                            hudTick += 1
                            true
                        }
                        Key.DirectionDown -> {
                            controller.next()
                            hudTick += 1
                            true
                        }
                        Key.DirectionLeft -> {
                            controller.seekBy(-10_000)
                            hudTick += 1
                            true
                        }
                        Key.DirectionRight -> {
                            controller.seekBy(10_000)
                            hudTick += 1
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                            controlsOpen = true
                            hudVisible = true
                            // 焦点先落在播放键上，↑ 才有「从按钮行上到进度条」这条路。
                            scope.launch {
                                delay(140)
                                runCatching { playFocus.requestFocus() }
                            }
                            true
                        }
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                            controller.togglePlayPause()
                            hudTick += 1
                            true
                        }
                        Key.MediaNext -> {
                            controller.next()
                            hudTick += 1
                            true
                        }
                        Key.MediaPrevious -> {
                            controller.previous()
                            hudTick += 1
                            true
                        }
                        else -> false
                    }
                } else {
                    // 控制条升起后，上下键交给焦点系统（见上面的 preview）。
                    // 切 MV 只剩媒体键和「下一支」按钮。
                    when (event.key) {
                        Key.MediaNext -> {
                            controller.next()
                            true
                        }
                        Key.MediaPrevious -> {
                            controller.previous()
                            true
                        }
                        else -> false
                    }
                }
            }
            .focusable(),
    ) {
        MvVideoLayer(state = state, controller = controller)

        // 触屏点一下画面 = 按 OK：没有控制条时把控制条唤出来（触屏设备没有 OK 键）。
        // 控制条或抽屉开着时这一层根本不挂上去，按钮自己的点击不会被打断。
        if (drawer == null && !controlsOpen && state.queue.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures {
                            controlsOpen = true
                            hudVisible = true
                            // 焦点先落在播放键上，↑ 才有「从按钮行上到进度条」这条路。
                            scope.launch {
                                delay(140)
                                runCatching { playFocus.requestFocus() }
                            }
                        }
                    },
            )
        }

        if (state.queue.isEmpty()) {
            MvEmptyState(
                firstFocus = emptyFirstFocus,
                onPlaylist = { openDrawer(MvDrawerTab.PLAYLIST) },
                onQueue = { openDrawer(MvDrawerTab.QUEUE) },
                onSearch = { openDrawer(MvDrawerTab.SEARCH) },
            )
        }

        // 底部细进度条：一直visible，但不抢焦点、不挡画面。
        if (state.queue.isNotEmpty()) {
            MvProgressLine(
                progress = state.progress,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 0.dp),
                dimmed = hudVisible || controlsOpen,
            )
        }

        AnimatedVisibility(
            visible = hudVisible && state.queue.isNotEmpty() && drawer == null && !controlsOpen,
            enter = if (AppTheme.reducedMotion) EnterTransition.None else fadeIn(tween(220)),
            exit = if (AppTheme.reducedMotion) ExitTransition.None else fadeOut(tween(420)),
            modifier = Modifier.align(Alignment.BottomStart),
        ) {
            MvHud(state = state)
        }

        AnimatedVisibility(
            visible = showHint && state.queue.isNotEmpty() && drawer == null && !controlsOpen,
            enter = if (AppTheme.reducedMotion) EnterTransition.None else fadeIn(tween(400)),
            exit = if (AppTheme.reducedMotion) ExitTransition.None else fadeOut(tween(600)),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            MvHint()
        }

        AnimatedVisibility(
            visible = controlsOpen && drawer == null && state.queue.isNotEmpty(),
            enter = if (AppTheme.reducedMotion) EnterTransition.None else slideInVertically(tween(220)) { it } + fadeIn(tween(180)),
            exit = if (AppTheme.reducedMotion) ExitTransition.None else slideOutVertically(tween(180)) { it } + fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            MvControlBar(
                state = state,
                playFocus = playFocus,
                seekFocus = seekFocus,
                onSeekFocusChange = { seekFocused = it },
                onSeekBy = {
                    controller.seekBy(it)
                    hudTick += 1
                },
                onPrevious = { controller.previous() },
                onNext = { controller.next() },
                onToggle = { controller.togglePlayPause() },
                onVolumeDown = { controller.nudgeVolume(-10) },
                onVolumeUp = { controller.nudgeVolume(10) },
                onPlaylist = { openDrawer(MvDrawerTab.PLAYLIST) },
                onQueue = { openDrawer(MvDrawerTab.QUEUE) },
                onSearch = { openDrawer(MvDrawerTab.SEARCH) },
            )
        }

        AnimatedVisibility(
            visible = drawer != null,
            enter = if (AppTheme.reducedMotion) EnterTransition.None else slideInHorizontally(tween(240)) { it } + fadeIn(tween(160)),
            exit = if (AppTheme.reducedMotion) ExitTransition.None else slideOutHorizontally(tween(180)) { it } + fadeOut(tween(140)),
        ) {
            MvDrawer(
                tab = drawer ?: lastTab,
                state = state,
                firstFocus = drawerFirstFocus,
                onClose = closeDrawer,
                onJumpInQueue = { index ->
                    controller.playAt(index)
                    drawer = null
                    openedPlaylist = null
                    hudTick += 1
                    scope.launch {
                        delay(80)
                        runCatching { rootFocus.requestFocus() }
                    }
                },
                // 歌单
                playlists = vm.userPlaylists,
                openedPlaylist = openedPlaylist,
                candidates = candidates,
                mappingTotal = mappingTotal,
                mappingDone = mappingDone,
                playlistLoading = playlistLoading,
                playlistError = playlistError,
                onOpenPlaylist = openPlaylist,
                onBackToPlaylists = {
                    openedPlaylist = null
                    mapJob?.cancel()
                },
                onPickCandidate = { candidate ->
                    candidate.mv?.let { mv ->
                        val playable = candidates.mapNotNull { it.mv }
                        startQueue(playable, playable.indexOf(mv).coerceAtLeast(0), openedPlaylist?.title ?: "歌单 MV")
                    }
                },
                // 搜索
                query = query,
                onQueryChange = { query = it },
                onSearch = {
                    runSearch()
                    // 只收键盘，不动焦点：clearFocus 会把焦点清成 null，
                    // 之后方向键会被 MvScreen 的根 focusable 吃掉，列表就进不去了。
                    runCatching { imeManager?.hideSoftInputFromWindow(hostView.windowToken, 0) }
                    keyboard?.hide()
                },
                listFocus = searchListFocus,
                searchResults = searchResults,
                searching = searching,
                searchError = searchError,
                onPickSearch = { index ->
                    startQueue(searchResults, index, "搜索：${query.trim()}")
                },
            )
        }

        state.error?.let { message ->
            MvErrorCard(
                message = message,
                firstFocus = errorFocus,
                onRetry = {
                    controller.clearError()
                    controller.playAt(state.index)
                },
                onDismiss = {
                    controller.clearError()
                    controller.next()
                    scope.launch { runCatching { rootFocus.requestFocus() } }
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 小控件：全部只认白字 + 白玻璃，跟主题无关
// ---------------------------------------------------------------------------

@Composable
private fun MvPill(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .height(44.dp)
            .clip(shape)
            .background(if (focused) MvGlassStrong else MvGlass)
            .border(if (focused) 2.dp else 1.dp, if (focused) MvAccent else MvLine, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (focused) MvAccent else MvSub,
            modifier = Modifier.size(17.dp),
        )
        Text(text, color = MvText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MvRoundButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    large: Boolean = false,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val size = if (large) 62.dp else 50.dp
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    primary -> Color(0xFFFFFFFF)
                    focused -> MvGlassStrong
                    else -> MvGlass
                },
            )
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = when {
                    focused && primary -> MvAccent
                    focused -> MvAccent
                    primary -> Color(0x00FFFFFF)
                    else -> MvLine
                },
                shape = CircleShape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun MvActionButton(
    text: String,
    icon: ImageVector? = null,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier
            .height(52.dp)
            .clip(shape)
            .background(if (primary) Color(0xFFFFFFFF) else MvGlass)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = when {
                    focused -> MvAccent
                    primary -> Color(0x00FFFFFF)
                    else -> MvLine
                },
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (primary) Color(0xFF000000) else MvText,
                modifier = Modifier.size(19.dp),
            )
        }
        Text(
            text = text,
            color = if (primary) Color(0xFF000000) else MvText,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun MvIconButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (focused) MvGlassStrong else Color(0x14FFFFFF))
            .border(if (focused) 2.dp else 1.dp, if (focused) MvAccent else MvLine, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = if (focused) MvAccent else MvSub, modifier = Modifier.size(18.dp))
    }
}

// ---------------------------------------------------------------------------
// 空态 / 错误
// ---------------------------------------------------------------------------

@Composable
private fun MvEmptyState(
    firstFocus: FocusRequester,
    onPlaylist: () -> Unit,
    onQueue: () -> Unit,
    onSearch: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0x222B6C7A), Color(0x00000000)),
                    radius = 900f,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 80.dp),
        ) {
            Text(
                text = "MV",
                color = MvText,
                fontSize = 76.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 14.sp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "全屏看 MV · 上下键换一支 · OK 出控制条",
                color = MvDim,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(52.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MvActionButton(
                    text = "选歌单",
                    icon = Icons.Filled.List,
                    primary = true,
                    modifier = Modifier.focusRequester(firstFocus),
                    onClick = onPlaylist,
                )
                MvActionButton("播放队列", Icons.Filled.QueueMusic, onClick = onQueue)
                MvActionButton("搜一支", Icons.Filled.Search, onClick = onSearch)
            }
        }
    }
}

@Composable
private fun MvErrorCard(
    message: String,
    firstFocus: FocusRequester,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xF2141618))
                .border(1.dp, MvLine, RoundedCornerShape(20.dp))
                .padding(horizontal = 32.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = message,
                color = MvText,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MvActionButton(
                    text = "下一支",
                    modifier = Modifier.focusRequester(firstFocus),
                    onClick = onDismiss,
                )
                MvActionButton("重试", primary = true, onClick = onRetry)
            }
        }
    }
}

private fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val minutes = total / 60
    val seconds = total % 60
    return if (minutes >= 60) {
        "%d:%02d:%02d".format(minutes / 60, minutes % 60, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

// ---------------------------------------------------------------------------
// 右侧抽屉：歌单 / 队列 / 搜索
//
// 三个功能共用同一块面板，由「刚才按的是哪个入口」决定内容，面板内不再做 tab
// 切换 —— 少一次「上键进 tab 行」的动作，也就少一个和「上下键切 MV」打架的地方。
// ---------------------------------------------------------------------------

@Composable
private fun MvDrawer(
    tab: MvDrawerTab,
    state: MvUiState,
    firstFocus: FocusRequester,
    onClose: () -> Unit,
    onJumpInQueue: (Int) -> Unit,
    playlists: List<Playlist>,
    openedPlaylist: Playlist?,
    candidates: List<MvCandidate>,
    mappingTotal: Int,
    mappingDone: Int,
    playlistLoading: Boolean,
    playlistError: String?,
    onOpenPlaylist: (Playlist) -> Unit,
    onBackToPlaylists: () -> Unit,
    onPickCandidate: (MvCandidate) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    listFocus: FocusRequester,
    searchResults: List<MvItem>,
    searching: Boolean,
    searchError: String?,
    onPickSearch: (Int) -> Unit,
) {
    val foundCount = candidates.count { it.mv != null }
    val subtitle = when {
        tab == MvDrawerTab.PLAYLIST && openedPlaylist != null ->
            if (mappingTotal > 0) "已匹配 $mappingDone / $mappingTotal · $foundCount 首有 MV" else "正在读取歌单…"
        tab == MvDrawerTab.PLAYLIST -> "挑一个歌单，逐首匹配 MV"
        tab == MvDrawerTab.QUEUE -> "本次刷到的 ${state.queue.size} 支"
        else -> "按歌名 / 歌手找 MV"
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0x52000000)))

        val sheetShape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.46f)
                .clip(sheetShape)
                .border(1.dp, MvLine, sheetShape),
        ) {
            // 磨砂玻璃：拿当前这支 MV 的封面放大、模糊当底，再压一层黑渐变。
            // 和歌词页的队列抽屉同一套做法——不做实时模糊（视频每帧 2MP，
            // 电视盒子一帧掉十几毫秒），静态封面糊一次就够了。
            val glassCover = state.current?.coverLarge
            if (glassCover != null) {
                AsyncImage(
                    model = glassCover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.4f
                            scaleY = 1.4f
                        }
                        // 实时模糊在弱机器上很贵（抽屉打开期间每帧都要糊一遍底图），流畅模式直接跳过。
                        .then(
                            if (AppTheme.reducedMotion) Modifier
                            else Modifier.blur(44.dp, BlurredEdgeTreatment.Unbounded),
                        ),
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xFF15181C)))
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        // 压暗别太重：太重就成一块纯黑板，磨砂感全没了。
                        // 60% 上下，封面糊出来的色块透得出来，白字也压得住。
                        Brush.horizontalGradient(
                            listOf(Color(0x9906080A), Color(0xB30A0C0E), Color(0x9906080A)),
                        ),
                    ),
            )
            Box(Modifier.fillMaxSize().background(Color(0x1AFFFFFF)))

            Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 20.dp, top = 24.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tab == MvDrawerTab.PLAYLIST && openedPlaylist != null) {
                    MvIconButton(
                        icon = Icons.Filled.ArrowBack,
                        description = "返回歌单",
                        modifier = Modifier.focusRequester(firstFocus),
                        onClick = onBackToPlaylists,
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (tab == MvDrawerTab.PLAYLIST && openedPlaylist != null) {
                            openedPlaylist.title
                        } else {
                            tab.label
                        },
                        color = MvText,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(subtitle, color = MvDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("BACK 关闭", color = MvFaint, fontSize = 10.sp)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(MvLine))

            when {
                tab == MvDrawerTab.PLAYLIST && openedPlaylist == null -> PlaylistList(
                    playlists = playlists,
                    loading = playlistLoading,
                    firstFocus = firstFocus,
                    onOpenPlaylist = onOpenPlaylist,
                )

                tab == MvDrawerTab.PLAYLIST -> CandidateList(
                    candidates = candidates,
                    mappingTotal = mappingTotal,
                    loading = playlistLoading,
                    error = playlistError,
                    firstFocus = firstFocus,
                    onPick = onPickCandidate,
                )

                tab == MvDrawerTab.QUEUE -> QueueList(
                    queue = state.queue,
                    currentIndex = state.index,
                    firstFocus = firstFocus,
                    onPick = onJumpInQueue,
                )

                else -> SearchPanel(
                    query = query,
                    onQueryChange = onQueryChange,
                    onSearch = onSearch,
                    results = searchResults,
                    searching = searching,
                    error = searchError,
                    firstFocus = firstFocus,
                    listFocus = listFocus,
                    onPick = onPickSearch,
                )
            }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 抽屉里的四块内容
// ---------------------------------------------------------------------------

@Composable
private fun MvDrawerLoading(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MvAccent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(14.dp))
            Text(text, color = MvDim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun MvDrawerNote(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            text = text,
            color = MvDim,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 28.dp),
        )
    }
}

@Composable
private fun PlaylistList(
    playlists: List<Playlist>,
    loading: Boolean,
    firstFocus: FocusRequester,
    onOpenPlaylist: (Playlist) -> Unit,
) {
    when {
        playlists.isEmpty() && loading -> MvDrawerLoading("歌单加载中…")
        playlists.isEmpty() -> MvDrawerNote("这里只有你自己的歌单。\n还没登酷狗账号的话，先去「我的」扫码登录。")
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(playlists, key = { index, item -> "${item.id}-$index" }) { index, playlist ->
                MvDrawerRow(
                    title = playlist.title,
                    subtitle = playlist.creator.ifBlank { "我的歌单" },
                    trailing = if (playlist.songCount > 0) "${playlist.songCount} 首" else "",
                    coverUrl = playlist.coverSmall,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    onClick = { onOpenPlaylist(playlist) },
                )
            }
        }
    }
}

@Composable
private fun CandidateList(
    candidates: List<MvCandidate>,
    mappingTotal: Int,
    loading: Boolean,
    error: String?,
    firstFocus: FocusRequester,
    onPick: (MvCandidate) -> Unit,
) {
    when {
        error != null -> MvDrawerNote(error)
        candidates.isEmpty() -> MvDrawerLoading(if (loading) "读取歌单…" else "这个歌单是空的")
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(candidates, key = { index, item -> "${item.title}-$index" }) { index, candidate ->
                val state = candidate.state
                MvDrawerRow(
                    title = candidate.title,
                    subtitle = candidate.artist,
                    trailing = when (state) {
                        MvMatchState.FOUND -> formatDuration(candidate.mv?.durationMs ?: candidate.durationMs)
                        MvMatchState.MISSING -> "无 MV"
                        MvMatchState.SEARCHING -> "匹配中"
                        MvMatchState.UNKNOWN -> "排队"
                    },
                    coverUrl = candidate.mv?.coverSmall ?: candidate.coverUrl,
                    active = state == MvMatchState.FOUND,
                    highlighted = state == MvMatchState.FOUND,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    onClick = { if (state == MvMatchState.FOUND) onPick(candidate) },
                )
            }
        }
    }
}

@Composable
private fun QueueList(
    queue: List<MvItem>,
    currentIndex: Int,
    firstFocus: FocusRequester,
    onPick: (Int) -> Unit,
) {
    if (queue.isEmpty()) {
        MvDrawerNote("队列是空的。先去「歌单」或「搜索」挑一支。")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(queue, key = { _, item -> item.hash }) { index, mv ->
            MvDrawerRow(
                title = mv.title,
                subtitle = mv.artist,
                trailing = formatDuration(mv.durationMs),
                coverUrl = mv.coverSmall,
                highlighted = index == currentIndex,
                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                onClick = { onPick(index) },
            )
        }
    }
}

@Composable
private fun SearchPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    results: List<MvItem>,
    searching: Boolean,
    error: String?,
    firstFocus: FocusRequester,
    listFocus: FocusRequester,
    onPick: (Int) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x1AFFFFFF))
                .border(1.dp, MvLine, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MvDim,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("搜 MV：歌名 / 歌手", color = MvFaint, fontSize = 14.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = MvText, fontSize = 15.sp),
                    cursorBrush = SolidColor(MvAccent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstFocus),
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "清空",
                    tint = MvDim,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable { onQueryChange("") },
                )
                Spacer(Modifier.width(8.dp))
            }
            // 平板上软键盘会吃方向键，留一个实心的「搜索」按钮：
            // 点它 = 收键盘 + 焦点交给结果列表。
            Box(
                Modifier
                    .size(width = 62.dp, height = 30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (query.isNotBlank()) MvAccent else Color(0x14FFFFFF))
                    .clickable(enabled = query.isNotBlank(), onClick = onSearch),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "搜索",
                    color = if (query.isNotBlank()) Color(0xFF06121A) else MvFaint,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        when {
            searching -> Box(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MvAccent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            }

            error != null -> MvDrawerNote(error)
            results.isEmpty() -> MvDrawerNote("打两个字以上就会自动搜。\n选中一支就开始刷，队列就是这次的结果。")
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(results, key = { _, item -> item.hash }) { index, mv ->
                    MvDrawerRow(
                        title = mv.title,
                        subtitle = mv.artist,
                        trailing = formatDuration(mv.durationMs),
                        coverUrl = mv.coverSmall,
                        modifier = if (index == 0) Modifier.focusRequester(listFocus) else Modifier,
                        onClick = { onPick(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MvDrawerRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String = "",
    coverUrl: String? = null,
    highlighted: Boolean = false,
    active: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(
                when {
                    focused -> MvGlassStrong
                    highlighted -> Color(0x14FFFFFF)
                    else -> Color(0x00000000)
                },
            )
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) MvAccent else Color(0x00000000),
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 70.dp, height = 39.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x14FFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            if (coverUrl != null) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.QueueMusic,
                    contentDescription = null,
                    tint = MvFaint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (active) MvText else MvDim,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = if (active) MvFaint else Color(0x40FFFFFF),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailing,
                color = when {
                    highlighted -> MvAccent
                    active -> MvDim
                    else -> Color(0x59FFFFFF)
                },
                fontSize = 11.sp,
            )
        }
    }
}



@Composable
private fun MvVideoLayer(state: MvUiState, controller: MvPlayerController) {
    val videoAlpha by animateFloatAsState(
        targetValue = if (state.firstFrame) 1f else 0f,
        animationSpec = motionSpec(tween(320)),
        label = "mvVideo",
    )
    val coverAlpha by animateFloatAsState(
        targetValue = if (state.firstFrame) 0f else 1f,
        animationSpec = motionSpec(tween(320)),
        label = "mvCover",
    )

    Box(Modifier.fillMaxSize().background(MvBg), contentAlignment = Alignment.Center) {
        // 首帧没到之前先铺这张 MV 的封面，按下键的瞬间就有画面变化，
        // 不至于盯着一块黑玻璃等两秒。
        state.current?.coverLarge?.let { cover ->
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = coverAlpha * 0.8f },
            )
        }

        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val ratio = if (state.videoWidth > 0 && state.videoHeight > 0) {
                state.videoWidth.toFloat() / state.videoHeight.toFloat()
            } else {
                16f / 9f
            }
            val containerRatio = maxWidth.value / maxHeight.value
            val boxWidth: Dp
            val boxHeight: Dp
            if (containerRatio > ratio) {
                boxHeight = maxHeight
                boxWidth = maxHeight * ratio
            } else {
                boxWidth = maxWidth
                boxHeight = maxWidth / ratio
            }
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { view -> controller.attach(view) }
                },
                modifier = Modifier
                    .size(boxWidth, boxHeight)
                    .graphicsLayer { alpha = videoAlpha },
            )
        }

        if (state.loading || state.isBuffering) {
            CircularProgressIndicator(
                color = MvAccent,
                strokeWidth = 3.dp,
                modifier = Modifier.size(46.dp),
            )
        }
    }
}

@Composable
private fun MvProgressLine(
    progress: Float,
    modifier: Modifier = Modifier,
    dimmed: Boolean,
) {
    Box(
        modifier
            .height(if (dimmed) 3.dp else 2.dp)
            .background(Color(0x33FFFFFF)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .background(
                    Brush.horizontalGradient(listOf(MvAccent, Color(0xFFFFFFFF))),
                ),
        )
    }
}

// ---------------------------------------------------------------------------
// HUD / 提示
// ---------------------------------------------------------------------------

@Composable
private fun MvHud(state: MvUiState) {
    Column(
        Modifier
            .fillMaxWidth(0.66f)
            .padding(start = 64.dp, bottom = 72.dp),
    ) {
        Text(
            text = "第 ${state.index + 1} / ${state.queue.size} 支",
            color = MvDim,
            fontSize = 11.sp,
            letterSpacing = 2.sp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = state.current?.title.orEmpty(),
            color = MvText,
            fontSize = 36.sp,
            lineHeight = 42.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.current?.artist.orEmpty(),
                color = MvSub,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(10.dp))
            Text("·", color = MvFaint, fontSize = 15.sp)
            Spacer(Modifier.width(10.dp))
            Text(
                text = formatDuration(state.durationMs),
                color = MvDim,
                fontSize = 13.sp,
            )
        }
        if (state.queueTitle.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "来自 ${state.queueTitle}",
                color = MvFaint,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MvHint() {
    Column(
        Modifier
            .padding(end = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xB3000000))
            .border(1.dp, MvLine, RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MvHintLine("↑ ↓", "上一支 / 下一支")
        MvHintLine("← →", "快退 / 快进 10 秒")
        MvHintLine("OK", "控制条 · 歌单 · 搜索")
        MvHintLine("BACK", "退出 MV")
    }
}

@Composable
private fun MvHintLine(key: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = key,
            color = MvAccent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(52.dp),
            textAlign = TextAlign.End,
        )
        Spacer(Modifier.width(12.dp))
        Text(text, color = MvSub, fontSize = 12.sp)
    }
}

// ---------------------------------------------------------------------------
// 控制条
// ---------------------------------------------------------------------------

@Composable
private fun MvControlBar(
    state: MvUiState,
    playFocus: FocusRequester,
    seekFocus: FocusRequester,
    onSeekFocusChange: (Boolean) -> Unit,
    onSeekBy: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggle: () -> Unit,
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
    onPlaylist: () -> Unit,
    onQueue: () -> Unit,
    onSearch: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x00000000), Color(0xE6000000), Color(0xFA000000)),
                ),
            )
            .padding(start = 56.dp, end = 56.dp, top = 64.dp, bottom = 26.dp),
    ) {
        // 进度行整条可聚焦：控制条升起后按 ↑ 焦点落到这里，←→ 调 ±10 秒。
        // 焦点在的时候轨道加粗、时间变白，看得出「现在调的是进度，不是音量」。
        var trackFocused by remember { mutableStateOf(false) }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .focusRequester(seekFocus)
                .onFocusChanged {
                    trackFocused = it.isFocused
                    onSeekFocusChange(it.isFocused)
                }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onSeekBy(-10_000)
                            true
                        }
                        Key.DirectionRight -> {
                            onSeekBy(10_000)
                            true
                        }
                        else -> false
                    }
                }
                .focusable(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(if (trackFocused) 8.dp else 4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (trackFocused) Color(0x59FFFFFF) else Color(0x33FFFFFF)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(state.progress)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.horizontalGradient(listOf(MvAccent, Color(0xFFFFFFFF))),
                        ),
                )
            }
            Spacer(Modifier.width(16.dp))
            Text(
                text = "${formatClock(state.positionMs)} / ${formatClock(state.durationMs)}",
                color = if (trackFocused) MvText else MvSub,
                fontSize = 12.sp,
            )
        }

        Spacer(Modifier.height(18.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            MvPill("歌单", Icons.Filled.List, onPlaylist)
            Spacer(Modifier.width(8.dp))
            MvPill("队列", Icons.Filled.QueueMusic, onQueue)
            Spacer(Modifier.width(8.dp))
            MvPill("搜索", Icons.Filled.Search, onSearch)

            Spacer(Modifier.weight(1f))

            MvRoundButton(onClick = onPrevious) {
                Glyph(GlyphShape.Prev, size = 24.dp, tint = MvText, fill = true)
            }
            Spacer(Modifier.width(14.dp))
            MvRoundButton(
                modifier = Modifier.focusRequester(playFocus),
                primary = true,
                large = true,
                onClick = onToggle,
            ) {
                if (state.loading) {
                    CircularProgressIndicator(
                        color = Color(0xFF000000),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    Glyph(
                        shape = if (state.isPlaying) GlyphShape.Pause else GlyphShape.Play,
                        size = 26.dp,
                        tint = Color(0xFF000000),
                        fill = true,
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            MvRoundButton(onClick = onNext) {
                Glyph(GlyphShape.Next, size = 24.dp, tint = MvText, fill = true)
            }

            Spacer(Modifier.weight(1f))

            MvRoundButton(onClick = onVolumeDown) {
                Text("−", color = MvText, fontSize = 22.sp, fontWeight = FontWeight.Light)
            }
            Text(
                text = "${state.volumePercent}",
                color = MvSub,
                fontSize = 12.sp,
                modifier = Modifier.width(40.dp),
                textAlign = TextAlign.Center,
            )
            MvRoundButton(onClick = onVolumeUp) {
                Text("+", color = MvText, fontSize = 20.sp, fontWeight = FontWeight.Light)
            }
        }
    }
}


