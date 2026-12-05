package com.whalebeat.tv.ui.screens

import android.content.Context
import android.view.TextureView
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import coil.compose.AsyncImage
import com.whalebeat.tv.data.KtvTrack
import com.whalebeat.tv.data.KtvVisual
import com.whalebeat.tv.data.LyricLine
import com.whalebeat.tv.data.Playlist
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.KaraokeController
import com.whalebeat.tv.player.KtvUiState
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.Glyph
import com.whalebeat.tv.ui.components.GlyphShape
import com.whalebeat.tv.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val KtvBg = Color(0xFF000000)
private val KtvText = Color(0xFFFFFFFF)
private val KtvSub = Color(0xCCFFFFFF)
private val KtvDim = Color(0x8AFFFFFF)
private val KtvFaint = Color(0x4DFFFFFF)
private val KtvAccent = Color(0xFF7FD4E8)
private val KtvGlass = Color(0x1FFFFFFF)
private val KtvGlassStrong = Color(0x33FFFFFF)
private val KtvLine = Color(0x1FFFFFFF)

private enum class KtvDrawer(val label: String) {
    PLAYLIST("歌单"),
    QUEUE("队列"),
    SEARCH("搜索"),
}

@Composable
fun KtvScreen(
    vm: AppViewModel,
    playerManager: com.whalebeat.tv.player.PlayerManager,
    controller: KaraokeController,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val video by controller.videoState.collectAsState()
    val playerState by playerManager.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current
    val ime = remember(hostView) {
        hostView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    }

    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val drawerFocus = remember { FocusRequester() }
    val welcomeFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }

    var controlsOpen by remember { mutableStateOf(false) }
    var drawer by remember { mutableStateOf<KtvDrawer?>(null) }
    var hudVisible by remember { mutableStateOf(true) }
    var hudTick by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var seekFocused by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        rootFocus.requestFocus()
        onDispose {
            // 离开 KTV 页只暂停，不清队列：回来还是这首歌。
            controller.pauseAll()
            controller.attach(null)
        }
    }

    LaunchedEffect(Unit) {
        delay(4_200)
        hudVisible = false
    }

    LaunchedEffect(hudTick) {
        if (hudTick > 0) {
            hudVisible = true
            delay(3_400)
            hudVisible = false
        }
    }

    LaunchedEffect(state.tracks.isEmpty(), state.index) {
        if (state.tracks.isEmpty()) {
            delay(120)
            runCatching { welcomeFocus.requestFocus() }
        } else if (state.index < 0 && drawer == null) {
            // 歌单刚读完，焦点直接落在第一行，省一次方向键。
            delay(160)
            runCatching { drawerFocus.requestFocus() }
        } else if (state.index >= 0) {
            runCatching { rootFocus.requestFocus() }
        }
    }

    LaunchedEffect(drawer, state.mappingTotal) {
        if (drawer != null) {
            delay(90)
            runCatching { drawerFocus.requestFocus() }
        }
    }

    LaunchedEffect(controlsOpen) {
        if (controlsOpen) {
            delay(60)
            runCatching { playFocus.requestFocus() }
        }
    }

    val closeDrawer: () -> Unit = {
        drawer = null
        keyboard?.hide()
        hudTick += 1
        scope.launch {
            delay(60)
            runCatching { rootFocus.requestFocus() }
        }
    }

    // 点过控制条 / 换过画面之后，焦点有可能落在已经被移除的节点上，
    // 这时 Compose 的按键链整条断掉，BACK 会漏到 Activity 直接把页面退掉。
    // BackHandler 挂在 Activity 上，不依赖焦点，保证 BACK 一定先被这里接住。
    val goBack: () -> Unit = {
        when {
            drawer != null -> closeDrawer()
            controlsOpen -> {
                controlsOpen = false
                hudTick += 1
                scope.launch {
                    delay(60)
                    runCatching { rootFocus.requestFocus() }
                }
            }
            else -> onExit()
        }
    }
    BackHandler(onBack = goBack)

    // 字幕整体挪半秒，边唱边调；顺手落盘，重启后还是这个值。
    val shiftOffset: (Long) -> Unit = { delta ->
        val next = (AppTheme.lyricOffsetMs + delta).coerceIn(-2_000L, 2_000L)
        AppTheme.lyricOffsetMs = next
        context.getSharedPreferences("whale_settings", Context.MODE_PRIVATE)
            .edit()
            .putLong("ktv_lyric_offset", next)
            .apply()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(KtvBg)
            .focusRequester(rootFocus)
            // 注意顺序：按键修饰符必须在 focusable() **之前**（也就是外层），
            // 焦点落在控制条按钮上时事件才会往上传到这里。写成 focusable().onKeyEvent{}
            // 的话根节点收不到任何按键，BACK 会直接被 Activity 吃掉退出应用。
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Back, Key.Escape -> {
                        goBack()
                        true
                    }
                    else -> false
                }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (drawer != null) return@onKeyEvent false
                when (event.key) {
                    // 控制条升起后 ↑↓ 交给焦点系统（播放键 → 进度条），这里不再抢。
                    Key.DirectionUp -> {
                        if (controlsOpen) return@onKeyEvent false
                        controller.previous()
                        hudTick += 1
                        true
                    }
                    Key.DirectionDown -> {
                        if (controlsOpen) return@onKeyEvent false
                        controller.next()
                        hudTick += 1
                        true
                    }
                    Key.DirectionLeft -> {
                        if (!controlsOpen) controller.seekBy(-10_000L)
                        false
                    }
                    Key.DirectionRight -> {
                        if (!controlsOpen) controller.seekBy(10_000L)
                        false
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (state.index >= 0) {
                            controlsOpen = true
                            hudTick += 1
                        }
                        true
                    }
                    Key.Menu, Key.M -> {
                        controller.cycleVisual()
                        hudTick += 1
                        true
                    }
                    else -> false
                }
            }
            // focusable 放最后：它是最内层的焦点目标，按键修饰符在它外层才收得到。
            .focusable(),
    ) {
        when {
            state.tracks.isEmpty() -> KtvWelcome(
                vm = vm,
                firstFocus = welcomeFocus,
                onPlaylist = {
                    drawer = KtvDrawer.PLAYLIST
                    vm.loadUserPlaylists()
                },
                onSearch = { drawer = KtvDrawer.SEARCH },
            )

            state.index < 0 -> KtvTrackList(
                state = state,
                firstFocus = drawerFocus,
                onPick = { index ->
                    controller.play(index)
                    hudTick += 1
                },
                onOpenDrawer = { which ->
                    drawer = which
                    if (which == KtvDrawer.PLAYLIST) vm.loadUserPlaylists()
                },
            )

            else -> KtvStage(
                state = state,
                controller = controller,
                video = video,
            )
        }

        // 顶部信息：曲名 / 歌手 / 画面来源
        if (state.index >= 0) {
            KtvHud(
                state = state,
                visible = hudVisible || controlsOpen,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }

        // 歌词：KTV 版自己带字幕，这一层就必须让位，否则双字幕。
        if (state.index >= 0 && state.showLyrics) {
            KtvLyrics(
                lyrics = playerState.lyrics,
                positionMs = state.positionMs,
                offsetMs = AppTheme.lyricOffsetMs,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (controlsOpen) 210.dp else 64.dp, start = 80.dp, end = 80.dp),
            )
        }

        if (state.notice != null) {
            Text(
                text = state.notice.orEmpty(),
                color = KtvText,
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (controlsOpen) 224.dp else 150.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xE60E1114))
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            )
        }

        AnimatedVisibility(
            visible = controlsOpen && state.index >= 0,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            KtvControlBar(
                state = state,
                playFocus = playFocus,
                seekFocus = seekFocus,
                seekFocused = seekFocused,
                onSeekFocus = { seekFocused = it },
                onSeekBy = {
                    controller.seekBy(it)
                    hudTick += 1
                },
                onToggle = {
                    controller.togglePlayPause()
                    hudTick += 1
                },
                onPrevious = { controller.previous() },
                onNext = { controller.next() },
                onPlaylist = {
                    drawer = KtvDrawer.PLAYLIST
                    controlsOpen = false
                    vm.loadUserPlaylists()
                },
                onQueue = {
                    drawer = KtvDrawer.QUEUE
                    controlsOpen = false
                },
                onSearch = {
                    drawer = KtvDrawer.SEARCH
                    controlsOpen = false
                },
                onSwitch = {
                    controller.cycleVisual()
                    hudTick += 1
                    // 触摸点完也没丢焦点，遥控器接着还能按。
                    scope.launch {
                        delay(150)
                        runCatching { playFocus.requestFocus() }
                    }
                },
                onOffsetMinus = { shiftOffset(-500L) },
                onOffsetPlus = { shiftOffset(500L) },
            )
        }

        if (state.error != null) {
            KtvError(
                text = state.error.orEmpty(),
                onRetry = { controller.clearError() },
                onNext = {
                    controller.clearError()
                    controller.next()
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        drawer?.let { which ->
            KtvDrawerPanel(
                tab = which,
                vm = vm,
                state = state,
                query = query,
                onQueryChange = { query = it },
                results = results,
                searching = searching,
                searchError = searchError,
                firstFocus = drawerFocus,
                onClose = closeDrawer,
                onOpenPlaylist = { playlist ->
                    controller.openPlaylist(playlist)
                    closeDrawer()
                },
                onPickQueue = { index ->
                    controller.play(index)
                    closeDrawer()
                    hudTick += 1
                },
                onSearch = {
                    val keyword = query.trim()
                    if (keyword.isBlank()) return@KtvDrawerPanel
                    searching = true
                    searchError = null
                    scope.launch {
                        val list = runCatching {
                            withContext(kotlinx.coroutines.Dispatchers.IO) {
                                vm.api.search(keyword, page = 1, pageSize = 20)
                            }
                        }
                        list.onSuccess {
                            results = it
                            if (it.isEmpty()) searchError = "没有搜到，换个关键词"
                            ime?.hideSoftInputFromWindow(hostView.windowToken, 0)
                        }.onFailure {
                            searchError = it.message ?: "搜索失败"
                        }
                        searching = false
                    }
                },
                onPickSong = { index ->
                    val songs = results
                    controller.startFromSongs(songs, index, "搜索：${query.trim()}")
                    closeDrawer()
                    hudTick += 1
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 舞台
// ---------------------------------------------------------------------------

@Composable
private fun KtvStage(
    state: KtvUiState,
    controller: KaraokeController,
    video: com.whalebeat.tv.player.KtvVisualController.VisualState,
) {
    val track = state.current ?: return
    val videoAlpha by animateFloatAsState(
        targetValue = if (video.firstFrame) 1f else 0f,
        animationSpec = tween(300),
        label = "ktvVideo",
    )

    Box(Modifier.fillMaxSize().background(KtvBg), contentAlignment = Alignment.Center) {
        when (track.visual) {
            KtvVisual.PHOTO -> KtvPhotoLayer(track = track, photoIndex = state.photoIndex)
            else -> {
                // 首帧没到之前先铺封面，切换的瞬间不至于黑一下。
                track.song.coverLarge?.let { cover ->
                    AsyncImage(
                        model = cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.55f - videoAlpha * 0.55f }
                            .blur(18.dp),
                    )
                }
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val ratio = if (video.videoWidth > 0 && video.videoHeight > 0) {
                        video.videoWidth.toFloat() / video.videoHeight.toFloat()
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
                        factory = { ctx -> TextureView(ctx).also { controller.attach(it) } },
                        modifier = Modifier
                            .size(boxWidth, boxHeight)
                            .graphicsLayer { alpha = videoAlpha },
                    )
                }
            }
        }

        if (state.loading || video.loading) {
            CircularProgressIndicator(
                color = KtvAccent,
                strokeWidth = 3.dp,
                modifier = Modifier.size(46.dp),
            )
        }
    }
}

@Composable
private fun KtvPhotoLayer(track: KtvTrack, photoIndex: Int) {
    val photos = track.photos
    val current = when {
        photos.isNotEmpty() -> photos[photoIndex % photos.size]
        track.song.coverLarge != null -> track.song.coverLarge
        else -> null
    }
    Box(Modifier.fillMaxSize().background(KtvBg), contentAlignment = Alignment.Center) {
        if (current == null) {
            Text("这首歌暂时没有画面", color = KtvDim, fontSize = 14.sp)
        } else {
            // 写真垫两层：底下一层放大模糊当氛围，上面一张完整显示。
            AsyncImage(
                model = current,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = 1.25f; scaleY = 1.25f; alpha = 0.5f }
                    .blur(38.dp),
            )
            AsyncImage(
                model = current,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxHeight(0.82f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .graphicsLayer {
                        // 很慢的推拉，别让静止照片看起来像卡住了。
                        val beat = if (AppTheme.reducedMotion) 1f else 1.03f
                        scaleX = beat
                        scaleY = beat
                    },
            )
        }
    }
}

@Composable
private fun KtvHud(state: KtvUiState, visible: Boolean, modifier: Modifier = Modifier) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(240), label = "hud")
    val track = state.current ?: return
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
            .background(
                Brush.verticalGradient(listOf(Color(0xCC000000), Color(0x00000000))),
            )
            .padding(start = 46.dp, end = 46.dp, top = 26.dp, bottom = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when (state.visual) {
                        KtvVisual.KTV -> "KTV 版"
                        KtvVisual.PLAIN -> "MV 画面"
                        KtvVisual.PHOTO -> "歌手写真"
                    },
                    color = KtvAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x267FD4E8))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "${state.index + 1} / ${state.tracks.size}",
                    color = KtvDim,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = track.song.title,
                color = KtvText,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = track.song.artist,
                color = KtvSub,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            // 不少电视盒子/平板的 MENU 键被系统拿去开最近任务了，这里只提示一定能用的路子。
            text = "OK 控制条 · 换画面",
            color = KtvFaint,
            fontSize = 10.sp,
        )
    }
}

// ---------------------------------------------------------------------------
// 歌词
// ---------------------------------------------------------------------------

@Composable
private fun KtvLyrics(
    lyrics: List<LyricLine>,
    positionMs: Long,
    offsetMs: Long,
    modifier: Modifier = Modifier,
) {
    if (lyrics.isEmpty()) return
    val effective = positionMs + offsetMs
    var index = -1
    for (i in lyrics.indices) {
        if (lyrics[i].timeMs <= effective) index = i else break
    }
    val current = lyrics.getOrNull(index)
    val next = lyrics.getOrNull(index + 1)
    val currentStart = current?.timeMs ?: 0L
    val currentEnd = next?.timeMs ?: (currentStart + 4_000L)
    val span = (currentEnd - currentStart).coerceAtLeast(1L)
    val progress = if (current == null) 0f
    else ((effective - currentStart).toFloat() / span.toFloat()).coerceIn(0f, 1f)

    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (current != null) {
            Text(
                text = current.text.ifBlank { "♪" },
                textAlign = TextAlign.Center,
                maxLines = 1,
                style = TextStyle(
                    brush = Brush.horizontalGradient(
                        0f to KtvText,
                        progress.coerceIn(0f, 0.999f) to KtvText,
                        (progress + 0.001f).coerceAtMost(1f) to Color(0x99FFFFFF),
                        1f to Color(0x99FFFFFF),
                    ),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = next?.text.orEmpty(),
            color = KtvDim,
            fontSize = 18.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------------------
// 控制条
// ---------------------------------------------------------------------------

@Composable
private fun KtvControlBar(
    state: KtvUiState,
    playFocus: FocusRequester,
    seekFocus: FocusRequester,
    seekFocused: Boolean,
    onSeekFocus: (Boolean) -> Unit,
    onSeekBy: (Long) -> Unit,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPlaylist: () -> Unit,
    onQueue: () -> Unit,
    onSearch: () -> Unit,
    onSwitch: () -> Unit,
    onOffsetMinus: () -> Unit,
    onOffsetPlus: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x00000000), Color(0xE6000000), Color(0xFA000000)),
                ),
            )
            .padding(start = 56.dp, end = 56.dp, top = 64.dp, bottom = 24.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .focusRequester(seekFocus)
                .onFocusChanged { onSeekFocus(it.isFocused) }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onSeekBy(-10_000L)
                            true
                        }
                        Key.DirectionRight -> {
                            onSeekBy(10_000L)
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
                    .height(if (seekFocused) 8.dp else 4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (seekFocused) Color(0x59FFFFFF) else Color(0x33FFFFFF)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(state.progress)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Brush.horizontalGradient(listOf(KtvAccent, Color.White))),
                )
            }
            Spacer(Modifier.width(16.dp))
            Text(
                text = "${formatKtvClock(state.positionMs)} / ${formatKtvClock(state.durationMs)}",
                color = if (seekFocused) KtvText else KtvSub,
                fontSize = 12.sp,
            )
        }

        Spacer(Modifier.height(16.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            KtvPill("歌单", Icons.Filled.List, onPlaylist)
            Spacer(Modifier.width(8.dp))
            KtvPill("队列", Icons.Filled.QueueMusic, onQueue)
            Spacer(Modifier.width(8.dp))
            KtvPill("搜索", Icons.Filled.Search, onSearch)
            Spacer(Modifier.width(8.dp))
            KtvPill("换画面", Icons.Filled.PlayArrow, onSwitch)

            Spacer(Modifier.weight(1f))

            KtvRoundButton(onClick = onPrevious) {
                Glyph(GlyphShape.Prev, size = 24.dp, tint = KtvText, fill = true)
            }
            Spacer(Modifier.width(14.dp))
            KtvRoundButton(
                modifier = Modifier.focusRequester(playFocus),
                primary = true,
                large = true,
                onClick = onToggle,
            ) {
                if (state.loading) {
                    CircularProgressIndicator(
                        color = Color.Black,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    Glyph(
                        shape = if (state.isPlaying) GlyphShape.Pause else GlyphShape.Play,
                        size = 26.dp,
                        tint = Color.Black,
                        fill = true,
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            KtvRoundButton(onClick = onNext) {
                Glyph(GlyphShape.Next, size = 24.dp, tint = KtvText, fill = true)
            }

            Spacer(Modifier.weight(1f))

            KtvRoundButton(onClick = onOffsetMinus) {
                Text("−", color = KtvText, fontSize = 22.sp, fontWeight = FontWeight.Light)
            }
            Column(
                Modifier.width(86.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "%+.1fs".format(AppTheme.lyricOffsetMs / 1000f),
                    color = KtvSub,
                    fontSize = 12.sp,
                )
                Text("字幕", color = KtvFaint, fontSize = 9.sp)
            }
            KtvRoundButton(onClick = onOffsetPlus) {
                Text("+", color = KtvText, fontSize = 20.sp, fontWeight = FontWeight.Light)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 空态与列表
// ---------------------------------------------------------------------------

@Composable
private fun KtvWelcome(
    vm: AppViewModel,
    firstFocus: FocusRequester,
    onPlaylist: () -> Unit,
    onSearch: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "KTV",
                color = KtvText,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "有 KTV 版就唱 KTV 版；只有普通 MV 时关掉原声、画面跟着原曲走；连 MV 都没有就放歌手写真。",
                color = KtvDim,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(0.56f),
            )
            Spacer(Modifier.height(28.dp))
            Row {
                KtvActionButton(
                    text = "从歌单选",
                    primary = true,
                    modifier = Modifier.focusRequester(firstFocus),
                    onClick = onPlaylist,
                )
                Spacer(Modifier.width(14.dp))
                KtvActionButton(text = "搜一首", onClick = onSearch)
            }
            if (!vm.account.loggedIn) {
                Spacer(Modifier.height(18.dp))
                Text("登录后「歌单」里才会出现你收藏的歌单", color = KtvFaint, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun KtvTrackList(
    state: KtvUiState,
    firstFocus: FocusRequester,
    onPick: (Int) -> Unit,
    onOpenDrawer: (KtvDrawer) -> Unit,
) {
    val listState = rememberLazyListState()
    Column(Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 34.dp, bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.sourceTitle.ifBlank { "选一首开唱" },
                    color = KtvText,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (state.mappingTotal > 0) {
                        "已预匹配 ${state.mappingDone} 首 · 点一首直接开唱"
                    } else {
                        "点一首直接开唱"
                    },
                    color = KtvDim,
                    fontSize = 12.sp,
                )
            }
            KtvPill("歌单", Icons.Filled.List) { onOpenDrawer(KtvDrawer.PLAYLIST) }
            Spacer(Modifier.width(8.dp))
            KtvPill("搜索", Icons.Filled.Search) { onOpenDrawer(KtvDrawer.SEARCH) }
        }
        Spacer(Modifier.height(18.dp))
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(state.tracks) { index, track ->
                KtvTrackRow(
                    index = index,
                    track = track,
                    current = index == state.index,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    onClick = { onPick(index) },
                )
            }
        }
    }
}

@Composable
private fun KtvTrackRow(
    index: Int,
    track: KtvTrack,
    current: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(shape)
            .background(
                when {
                    focused -> KtvGlassStrong
                    current -> Color(0x1A7FD4E8)
                    else -> Color(0x0DFFFFFF)
                },
            )
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) KtvAccent else if (current) Color(0x4D7FD4E8) else Color(0x0FFFFFFF),
                shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "%02d".format(index + 1),
            color = if (current) KtvAccent else KtvFaint,
            fontSize = 12.sp,
            modifier = Modifier.width(34.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = track.song.title,
                color = KtvText,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.song.artist,
                color = KtvDim,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = when {
                !track.matched -> "匹配中…"
                track.ktv != null -> "KTV"
                track.plain != null -> "MV"
                else -> "写真"
            },
            color = when {
                !track.matched -> KtvFaint
                track.ktv != null -> KtvAccent
                else -> KtvDim
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.width(10.dp))
        Text(formatKtvClock(track.song.durationMs), color = KtvFaint, fontSize = 11.sp)
    }
}

// ---------------------------------------------------------------------------
// 抽屉
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KtvDrawerPanel(
    tab: KtvDrawer,
    vm: AppViewModel,
    state: KtvUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<Song>,
    searching: Boolean,
    searchError: String?,
    firstFocus: FocusRequester,
    onClose: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onPickQueue: (Int) -> Unit,
    onSearch: () -> Unit,
    onPickSong: (Int) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x52000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
        )
        val shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.44f)
                .clip(shape)
                .border(1.dp, KtvLine, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            state.current?.song?.coverLarge?.let { cover ->
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = 1.4f; scaleY = 1.4f }
                        .blur(44.dp),
                )
            } ?: Box(Modifier.fillMaxSize().background(Color(0xFF15181C)))
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(listOf(Color(0x9906080A), Color(0xB30A0C0E), Color(0x9906080A))),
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
                    Column(Modifier.weight(1f)) {
                        Text(
                            tab.label,
                            color = KtvText,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            when (tab) {
                                KtvDrawer.PLAYLIST -> "挑一张歌单，逐首匹配画面"
                                KtvDrawer.QUEUE -> "本次的歌单 ${state.tracks.size} 首"
                                KtvDrawer.SEARCH -> "按歌名 / 歌手找歌"
                            },
                            color = KtvDim,
                            fontSize = 11.sp,
                        )
                    }
                    Text("BACK 关闭", color = KtvFaint, fontSize = 10.sp)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(KtvLine))

                when (tab) {
                    KtvDrawer.PLAYLIST -> KtvPlaylistList(
                        vm = vm,
                        firstFocus = firstFocus,
                        onOpenPlaylist = onOpenPlaylist,
                    )

                    KtvDrawer.QUEUE -> LazyColumn(
                        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(state.tracks) { index, track ->
                            KtvTrackRow(
                                index = index,
                                track = track,
                                current = index == state.index,
                                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                onClick = { onPickQueue(index) },
                            )
                        }
                    }

                    KtvDrawer.SEARCH -> Column(Modifier.fillMaxSize().padding(20.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            placeholder = { Text("歌名 或 歌手", color = KtvFaint, fontSize = 13.sp) },
                            textStyle = TextStyle(color = KtvText, fontSize = 15.sp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = KtvAccent,
                                unfocusedBorderColor = KtvLine,
                                cursorColor = KtvAccent,
                                focusedContainerColor = Color(0x14FFFFFF),
                                unfocusedContainerColor = Color(0x0DFFFFFF),
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(firstFocus),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row {
                            KtvActionButton(
                                text = if (searching) "搜索中…" else "搜索",
                                primary = true,
                                onClick = onSearch,
                            )
                        }
                        if (searchError != null) {
                            Spacer(Modifier.height(10.dp))
                            Text(searchError, color = Color(0xFFFF9E9E), fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(results) { index, song ->
                                KtvSongRow(song = song, onClick = { onPickSong(index) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KtvPlaylistList(
    vm: AppViewModel,
    firstFocus: FocusRequester,
    onOpenPlaylist: (Playlist) -> Unit,
) {
    val playlists = vm.userPlaylists
    when {
        !vm.account.loggedIn -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("登录后才能读取你的歌单", color = KtvDim, fontSize = 13.sp)
        }
        vm.userPlaylistsLoading && playlists.isEmpty() -> Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = KtvAccent, strokeWidth = 3.dp, modifier = Modifier.size(38.dp))
        }
        vm.userPlaylistsError != null && playlists.isEmpty() -> Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(vm.userPlaylistsError.orEmpty(), color = Color(0xFFFF9E9E), fontSize = 12.sp)
        }
        playlists.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("还没有收藏歌单", color = KtvDim, fontSize = 13.sp)
        }
        else -> LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(playlists) { index, playlist ->
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val shape = RoundedCornerShape(12.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clip(shape)
                        .background(if (focused) KtvGlassStrong else Color(0x0DFFFFFF))
                        .border(if (focused) 2.dp else 1.dp, if (focused) KtvAccent else Color(0x0FFFFFFF), shape)
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                        .clickable(interactionSource = interaction, indication = null) {
                            onOpenPlaylist(playlist)
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    playlist.coverUrl?.let {
                        AsyncImage(
                            model = it,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            playlist.title,
                            color = KtvText,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text("${playlist.songCount} 首", color = KtvDim, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun KtvSongRow(song: Song, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(if (focused) KtvGlassStrong else Color(0x0DFFFFFF))
            .border(if (focused) 2.dp else 0.dp, if (focused) KtvAccent else Color.Transparent, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                color = KtvText,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(song.artist, color = KtvDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(formatKtvClock(song.durationMs), color = KtvFaint, fontSize = 11.sp)
    }
}

// ---------------------------------------------------------------------------
// 错误提示
// ---------------------------------------------------------------------------

@Composable
private fun KtvError(
    text: String,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth(0.4f)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF21A1D21))
            .border(1.dp, KtvLine, RoundedCornerShape(18.dp))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = KtvText, fontSize = 14.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Row {
            KtvActionButton("重试", primary = true, onClick = onRetry)
            Spacer(Modifier.width(12.dp))
            KtvActionButton("换一首", onClick = onNext)
        }
    }
}

// ---------------------------------------------------------------------------
// 小控件
// ---------------------------------------------------------------------------

@Composable
private fun KtvPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .height(44.dp)
            .clip(shape)
            .background(if (focused) KtvGlassStrong else KtvGlass)
            .border(if (focused) 2.dp else 1.dp, if (focused) KtvAccent else KtvLine, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (focused) KtvAccent else KtvSub,
            modifier = Modifier.size(17.dp),
        )
        Text(text, color = KtvText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun KtvRoundButton(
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
                    primary -> Color.White
                    focused -> KtvGlassStrong
                    else -> KtvGlass
                },
            )
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = when {
                    focused -> KtvAccent
                    primary -> Color.Transparent
                    else -> KtvLine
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
private fun KtvActionButton(
    text: String,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .height(52.dp)
            .clip(shape)
            .background(if (primary) Color.White else KtvGlass)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = when {
                    focused -> KtvAccent
                    primary -> Color.Transparent
                    else -> KtvLine
                },
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 26.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (primary) Color.Black else KtvText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun formatKtvClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val minutes = total / 60
    val seconds = total % 60
    return if (minutes >= 60) {
        "%d:%02d:%02d".format(minutes / 60, minutes % 60, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
