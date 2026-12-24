package com.whalebeat.tv.ui.screens

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.whalebeat.tv.api.KtvRemoteServer
import com.whalebeat.tv.data.KtvCatalog
import com.whalebeat.tv.data.Playlist
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.KtvPlayback
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.QrCode
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.motionSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

/** 新 KTV 系统配色：与深海主页/设置页一致的深蓝玻璃风。 */
private object KtvColors {
    val BgTop = Color(0xFF050912)
    val BgMid = Color(0xFF0A1226)
    val BgBottom = Color(0xFF101B36)
    val Panel = Color(0xB30D162B)
    val PanelSolid = Color(0xFF0E1730)
    val PanelHi = Color(0xFF15213D)
    val Line = Color(0x2EFFFFFF)
    val Text = Color(0xFFF4F7FF)
    val Sub = Color(0xFF97A6C5)
    val Cyan = Color(0xFF4FE3FF)
    val Blue = Color(0xFF4C7DFF)
    val Pink = Color(0xFFFF5C9A)
    val Gold = Color(0xFFFFD166)
    val Danger = Color(0xFFFF7A90)

    /** 点歌台的墨黑文字与危险色；强调色改为「随当前歌曲封面取色」，不再固定琥珀。 */
    val Ink = Color(0xFF0B1220)
    val InkSoft = Color(0xFF475166)
    val DangerInk = Color(0xFFB33A2B)

    /** 封面取色失败时的氛围色轮：每首歌按曲号稳定落在一色上，不会每次都长一个样。 */
    val FallbackAccents = listOf(
        Color(0xFFFF5E62),
        Color(0xFF3FA9F5),
        Color(0xFF2ECC9B),
        Color(0xFFB266FF),
        Color(0xFFFFA62B),
        Color(0xFFFF4D8D),
    )
}

/** 当前歌曲封面的主色：整页的强调色、焦点色、进度色都跟着它走。 */
private val LocalAccent = compositionLocalOf { Color(0xFFFFA62B) }

private val accentCache = java.util.concurrent.ConcurrentHashMap<String, Color>()

private fun fallbackAccent(seed: String): Color {
    if (seed.isBlank()) return KtvColors.FallbackAccents.first()
    return KtvColors.FallbackAccents[seed.hashCode().absoluteValue % KtvColors.FallbackAccents.size]
}

/**
 * 从封面缩略图里取一个「够鲜明」的主色：按色相分 12 桶加权（偏好高饱和、亮度适中的像素），
 * 取最重的桶后把饱和度/亮度归一化到可读区间，避免拿到发灰或发黑的颜色。
 */
private fun dominantAccent(bitmap: Bitmap): Color? {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return null
    val stepX = maxOf(1, w / 28)
    val stepY = maxOf(1, h / 28)
    val buckets = Array(12) { FloatArray(4) }
    val hsv = FloatArray(3)
    for (y in 0 until h step stepY) {
        for (x in 0 until w step stepX) {
            val px = bitmap.getPixel(x, y)
            android.graphics.Color.colorToHSV(px, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            if (sat < 0.18f || value < 0.12f) continue
            val weight = sat * sat * (0.35f + value)
            val idx = (hsv[0] / 30f).toInt().coerceIn(0, 11)
            buckets[idx][0] += android.graphics.Color.red(px) * weight
            buckets[idx][1] += android.graphics.Color.green(px) * weight
            buckets[idx][2] += android.graphics.Color.blue(px) * weight
            buckets[idx][3] += weight
        }
    }
    val best = buckets.maxByOrNull { it[3] } ?: return null
    if (best[3] <= 0f) return null
    val avg = android.graphics.Color.rgb(
        (best[0] / best[3]).toInt().coerceIn(0, 255),
        (best[1] / best[3]).toInt().coerceIn(0, 255),
        (best[2] / best[3]).toInt().coerceIn(0, 255),
    )
    android.graphics.Color.colorToHSV(avg, hsv)
    hsv[1] = hsv[1].coerceIn(0.55f, 0.92f)
    hsv[2] = hsv[2].coerceIn(0.62f, 0.86f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** 封面主色：按封面 URL 缓存，换歌时平滑过渡；取不到就用曲号稳定回退色。 */
@Composable
private fun rememberCoverAccent(coverUrl: String?, seed: String): Color {
    val context = LocalContext.current
    val cached = coverUrl?.takeIf { it.isNotBlank() }?.let { accentCache[it] }
    var target by remember(coverUrl, seed) { mutableStateOf(cached ?: fallbackAccent(seed)) }
    LaunchedEffect(coverUrl, seed) {
        if (coverUrl.isNullOrBlank()) {
            target = fallbackAccent(seed)
            return@LaunchedEffect
        }
        accentCache[coverUrl]?.let {
            target = it
            return@LaunchedEffect
        }
        val picked = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(coverUrl)
                    .allowHardware(false)
                    .size(120)
                    .build()
                val result = context.imageLoader.execute(request)
                (result.drawable as? BitmapDrawable)?.bitmap?.let { dominantAccent(it) }
            }.getOrNull()
        }
        if (picked != null) {
            accentCache[coverUrl] = picked
            target = picked
        }
    }
    return animateColorAsState(target, label = "ktv-accent").value
}

/** 未添加任何歌曲时，从登录用户的随机酷狗歌单里随机挑一首能匹配到 KTV 曲库的歌。 */
private suspend fun randomUserPlaylistKtvSong(
    vm: AppViewModel,
    catalog: KtvCatalog,
): KtvCatalog.KtvSong? {
    if (!vm.account.loggedIn) return null
    val playlists = runCatching { vm.api.userPlaylists(pageSize = 40) }.getOrNull().orEmpty()
    if (playlists.isEmpty()) return null
    for (p in playlists.shuffled().take(3)) {
        val songs = runCatching { vm.api.playlistSongs(p, pageSize = 80) }.getOrNull()?.songs.orEmpty()
        if (songs.isEmpty()) continue
        for (s in songs.shuffled().take(12)) {
            catalog.matchSong(s.title, s.artist)?.let { return it }
        }
    }
    return null
}

@Composable
private fun KtvBackground(coverUrl: String?, accent: Color, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        accent.copy(alpha = 0.30f).compositeOver(Color(0xFF070A12)),
                        Color(0xFF0A0D18),
                        Color(0xFF070A12),
                    ),
                ),
            ),
    ) {
        // 当前正在播放的 KTV 歌曲的酷狗封面，铺满整页做背景，不做高斯模糊：
        // 整页实时模糊是这一页最贵的一笔开销（每帧全屏 RenderEffect），实测去掉后
        // 清晰封面 + 下面那层压暗遮罩反而更好看，色温照样跟着歌走。
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.22f),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x8C070A12),
                            0.45f to Color(0x55080B16),
                            0.72f to Color(0x9A080B16),
                            1f to Color(0xF0070A12),
                        ),
                    ),
            )
        }
        // 两团取自封面的光晕：左上压住搜索区、右下托住歌单区，让氛围有方向而不是一片灰
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.50f), accent.copy(alpha = 0.16f), Color.Transparent),
                            center = Offset(size.width * 0.14f, size.height * 0.12f),
                            radius = size.width * 0.62f,
                        ),
                    )
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.40f), accent.copy(alpha = 0.12f), Color.Transparent),
                            center = Offset(size.width * 0.92f, size.height * 0.88f),
                            radius = size.width * 0.56f,
                        ),
                    )
                },
        )
        content()
    }
}

private data class PickerPlaylistState(
    val items: List<Playlist>,
    val loading: Boolean,
    val error: String?,
)

@Composable
fun KtvScreen(
    vm: AppViewModel,
    playback: KtvPlayback,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by playback.state.collectAsState()
    val catalog by vm.ktvCatalog.state.collectAsState()
    var remoteUrl by remember { mutableStateOf("") }

    // 进入 KTV 页时启动局域网扫码点歌服务；离开（舞台卸载后）停掉服务与解码器，
    // 但已点队列和正在唱的那首都留着——下次再进来接着唱，只有 App 被关掉才清空。
    DisposableEffect(Unit) {
        remoteUrl = runCatching { KtvRemoteServer.start(context.applicationContext, vm.ktvCatalog, playback) }
            .getOrDefault("")
        onDispose {
            runCatching { KtvRemoteServer.stop() }
            runCatching { playback.parkForExit() }
        }
    }

    // 上次离开时只是停了播放（状态还在）：再进来把那一首重新接上，队列、进度、原/伴都不丢。
    LaunchedEffect(Unit) { playback.resumeAfterPark() }

    // 只有「正式演唱」（index >= 0）才进全屏舞台；点歌台卡片里的 index = -1 预览态不算
    var showStage by remember { mutableStateOf(state.song != null && state.index >= 0) }
    LaunchedEffect(state.song?.musicno, state.index) {
        if (state.song != null && state.index >= 0) showStage = true
    }

    BackHandler {
        if (showStage) {
            playback.backToPicker()
            showStage = false
        } else {
            onExit()
        }
    }

    if (showStage && state.song != null && state.index >= 0) {
        KtvStage(
            vm = vm,
            playback = playback,
            state = state,
            catalog = vm.ktvCatalog,
            remoteUrl = remoteUrl,
            onBackToPicker = {
                playback.backToPicker()
                showStage = false
            },
        )
    } else {
        KtvPicker(
            vm = vm,
            playback = playback,
            state = state,
            catalogState = catalog,
            remoteUrl = remoteUrl,
            onExit = onExit,
            onPreparedStage = { showStage = true },
        )
    }
}

// =====================================================================================
// 点歌台
// =====================================================================================

@Composable
private fun KtvPicker(
    vm: AppViewModel,
    playback: KtvPlayback,
    state: KtvPlayback.State,
    catalogState: KtvCatalog.CatalogState,
    remoteUrl: String,
    onExit: () -> Unit,
    onPreparedStage: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast: (String) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }

    // KTV 曲库本身不带封面，用当前歌曲的「歌名 + 歌手」去酷狗搜一下拿封面，模糊后做页面背景
    var bgCover by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.song?.musicno) {
        val song = state.song
        if (song == null) {
            bgCover = null
            return@LaunchedEffect
        }
        val url = withContext(Dispatchers.IO) {
            runCatching {
                val hits = vm.api.search("${song.title} ${song.singer}", pageSize = 3)
                (hits.firstOrNull { it.title.equals(song.title, ignoreCase = true) } ?: hits.firstOrNull())?.coverLarge
            }.getOrNull()
        }
        if (!url.isNullOrBlank()) bgCover = url
    }

    val accent = rememberCoverAccent(bgCover, state.song?.musicno.orEmpty())

    KtvBackground(coverUrl = bgCover, accent = accent) {
        CompositionLocalProvider(LocalAccent provides accent) {
        if (!catalogState.ready || catalogState.outdated) {
            CatalogSyncScrim(vm = vm, catalogState = catalogState, onExit = onExit)
        } else {
            val catalog = vm.ktvCatalog
            var query by remember { mutableStateOf("") }
            var results by remember { mutableStateOf<List<KtvCatalog.KtvSong>>(emptyList()) }
            var searching by remember { mutableStateOf(false) }
            var queueOpen by remember { mutableStateOf(false) }

            // 搜索：只有敲了字母才去查 KTV 曲库；输入清空就回到酷狗歌单，不再展示热门推荐。
            LaunchedEffect(query, catalogState.ready) {
                if (!catalogState.ready) return@LaunchedEffect
                if (query.isBlank()) {
                    results = emptyList()
                    searching = false
                    return@LaunchedEffect
                }
                searching = true
                results = withContext(Dispatchers.IO) {
                    runCatching { catalog.search(query.trim(), 40) }.getOrDefault(emptyList())
                }
                searching = false
            }

            // 点歌台视频卡片预览：没歌在播时，有已点播已点第一首；
            // 已点为空时先从登录用户的随机酷狗歌单里随机挑一首（匹配 KTV 曲库），
            // 未登录或匹配不到再退回曲库热门随机播放。
            LaunchedEffect(catalogState.ready, state.song?.musicno, state.queue.size) {
                if (!catalogState.ready) return@LaunchedEffect
                if (state.song == null) {
                    val target = state.queue.firstOrNull() ?: withContext(Dispatchers.IO) {
                        val fromUser = runCatching { randomUserPlaylistKtvSong(vm, catalog) }.getOrNull()
                        fromUser ?: catalog.hot(60).let { if (it.isEmpty()) null else it.random() }
                    }
                    if (target != null) playback.startPreview(target)
                }
            }

            // 酷狗歌单（登录后是我的歌单，未登录退回公开歌单）。
            var playlists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
            var playlistsLoading by remember { mutableStateOf(true) }
            var playlistsError by remember { mutableStateOf<String?>(null) }
            var openedPlaylist by remember { mutableStateOf<Playlist?>(null) }
            var playlistSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
            var songsLoading by remember { mutableStateOf(false) }
            var songsError by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(catalogState.ready) {
                if (!catalogState.ready) return@LaunchedEffect
                playlistsLoading = true
                playlistsError = null
                val mine = withContext(Dispatchers.IO) {
                    runCatching { vm.api.userPlaylists(pageSize = 30) }.getOrNull().orEmpty()
                }
                if (mine.isNotEmpty()) {
                    playlists = mine
                } else {
                    val pub = withContext(Dispatchers.IO) {
                        runCatching { vm.api.playlists(pageSize = 24) }.getOrNull().orEmpty()
                    }
                    playlists = pub
                    if (pub.isEmpty()) playlistsError = "登录酷狗后同步「我的歌单」，或稍后重试"
                }
                playlistsLoading = false
            }

            LaunchedEffect(openedPlaylist) {
                val p = openedPlaylist ?: run {
                    playlistSongs = emptyList()
                    return@LaunchedEffect
                }
                songsLoading = true
                songsError = null
                playlistSongs = emptyList()
                val detail = withContext(Dispatchers.IO) {
                    runCatching { vm.api.playlistSongs(p, pageSize = 80) }.getOrNull()
                }
                if (detail == null) {
                    songsError = "歌单加载失败"
                } else {
                    playlistSongs = detail.songs
                    if (detail.songs.isEmpty()) songsError = "这个歌单是空的"
                }
                songsLoading = false
            }

            // 点歌：只加入已点队列等待，绝不打断正在播放的 KTV 视频
            val enqueueSong: (KtvCatalog.KtvSong) -> Unit = { song ->
                if (playback.enqueue(song)) {
                    toast("已点：${song.title} - ${song.singer}")
                } else {
                    toast("「${song.title}」已在已点列表，已挪到队尾")
                }
            }

            val capsuleFocus = remember { FocusRequester() }
            val firstItemFocus = remember { FocusRequester() }
            // 歌单里的「返回歌单」按钮：列表第一项按上键直接落到它上面
            val backFocus = remember { FocusRequester() }
            val keyboardFocus = remember { FocusRequester() }
            val cardFocus = remember { FocusRequester() }
            val controlsFocus = remember { FocusRequester() }
            val queueBtnFocus = remember { FocusRequester() }
            // 已点抽屉里「收起」按钮的 requester
            val queueCloseFocus = remember { FocusRequester() }
            // 抽屉内节点上报焦点状态：目前只用于诊断日志。
            // 抽屉的焦点进出完全由抽屉自己管（弹出时抢焦点 + 边界按键吞掉 + 行内手动交接），
            // 外层这个 Box 并不是抽屉的父节点，在这里拦按键对抽屉一点用都没有。
            val reportQueueInside: (Boolean) -> Unit = { has ->
            }
            var paneExpanded by remember { mutableStateOf(false) }
            var keysHaveFocus by remember { mutableStateOf(false) }

            // 关掉已点抽屉：抽屉连同「收起」按钮一起消失，焦点不能跟着丢，交还给「已点」按钮
            val closeQueue: () -> Unit = {
                queueOpen = false
                scope.launch {
                    delay(150)
                    runCatching { queueBtnFocus.requestFocus() }
                }
            }

            // 面板展开后把焦点交给列表第一项；列表还没布局出来就退到键盘首键；收起时把焦点还给视频
            LaunchedEffect(paneExpanded) {
                // 已点抽屉开着的时候绝不能抢焦点：抽屉是模态的，焦点必须留在抽屉里
                if (queueOpen) return@LaunchedEffect
                if (paneExpanded) {
                    delay(300)
                    if (queueOpen) return@LaunchedEffect
                    val ok = runCatching { firstItemFocus.requestFocus() }.isSuccess
                    if (!ok) runCatching { keyboardFocus.requestFocus() }
                } else {
                    delay(160)
                    if (queueOpen) return@LaunchedEffect
                    runCatching { cardFocus.requestFocus() }
                }
            }

            // 列表内容一换（敲字母切搜索结果 / 清空回歌单 / 打开歌单），原来聚焦的那一行就没了，
            // 焦点会整个丢掉导致面板被收起；这里把焦点接回列表第一项（焦点本来就在键盘上就不动）。
            LaunchedEffect(query, openedPlaylist) {
                if (!paneExpanded) return@LaunchedEffect
                if (queueOpen) return@LaunchedEffect
                delay(150)
                if (queueOpen) return@LaunchedEffect
                if (!keysHaveFocus) {
                    val ok = runCatching { firstItemFocus.requestFocus() }.isSuccess
                    if (!ok) {
                        val fallback = if (query.isBlank() && openedPlaylist != null) backFocus else keyboardFocus
                        runCatching { fallback.requestFocus() }
                    }
                }
            }

            BackHandler {
                when {
                    queueOpen -> closeQueue()
                    // 人在某个歌单里：返回键先回上一级的歌单选择，而不是把整个面板收起来
                    openedPlaylist != null -> openedPlaylist = null
                    paneExpanded -> paneExpanded = false
                    else -> onExit()
                }
            }

            Box(
                Modifier.fillMaxSize(),
            ) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // -------- 左：点歌本 —— 焦点不在它上面时只在左边留一个「>>」箭头，焦点一落上去就展开 --------
                    SongbookPane(
                        expanded = paneExpanded,
                        onExpand = { paneExpanded = true },
                        onCollapse = { paneExpanded = false },
                        capsuleFocus = capsuleFocus,
                        contentKey = if (query.isNotBlank()) "q:$query" else "pl:${openedPlaylist?.id ?: "root"}",
                    ) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (query.isBlank() && openedPlaylist != null) {
                                    var backFocused by remember { mutableStateOf(false) }
                                    Box(
                                        Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(
                                                if (backFocused) LocalAccent.current else Color(0x140B1220),
                                            )
                                            .border(
                                                if (backFocused) 1.5.dp else 0.dp,
                                                if (backFocused) Color.White.copy(alpha = 0.9f) else Color.Transparent,
                                                RoundedCornerShape(11.dp),
                                            )
                                            .focusRequester(backFocus)
                                            .onFocusChanged { backFocused = it.isFocused }
                                            .focusable()
                                            .clickable { openedPlaylist = null },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowBack,
                                            contentDescription = "返回歌单",
                                            tint = if (backFocused) {
                                                if (LocalAccent.current.luminance() > 0.55f) KtvColors.Ink else Color.White
                                            } else {
                                                KtvColors.Ink
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(9.dp))
                                } else {
                                    Box(
                                        Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(KtvColors.Ink),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            if (query.isBlank()) Icons.Rounded.QueueMusic else Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = LocalAccent.current,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(9.dp))
                                }
                                // 标题只做展示，不参与焦点：否则列表第一项按上键会落到没有高亮的标题上，
                                // 看起来就像焦点凭空消失。
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        when {
                                            query.isNotBlank() -> "搜索结果"
                                            openedPlaylist != null -> openedPlaylist?.title ?: "歌单"
                                            else -> "我的酷狗歌单"
                                        },
                                        color = Frost.Text,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        when {
                                            query.isNotBlank() -> if (searching) "搜索中…" else "${results.size} 首"
                                            openedPlaylist != null -> if (songsLoading) "加载中…" else "${playlistSongs.size} 首"
                                            else -> if (playlistsLoading) "加载中…" else "${playlists.size} 个歌单"
                                        },
                                        color = Frost.Sub,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                if (query.isNotEmpty()) {
                                    var clearFocused by remember { mutableStateOf(false) }
                                    Text(
                                        "清空",
                                        color = if (clearFocused) Color.White else Frost.Text,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(if (clearFocused) LocalAccent.current else Color(0x140B1220))
                                            .border(
                                                1.dp,
                                                if (clearFocused) Color.White.copy(alpha = 0.85f) else Color(0x220B1220),
                                                RoundedCornerShape(50),
                                            )
                                            .onFocusChanged { clearFocused = it.isFocused }
                                            .focusable()
                                            .clickable { query = "" }
                                            .padding(horizontal = 9.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                when {
                                    // 敲了字母：这一块就变成 KTV 曲库搜索结果
                                    query.isNotBlank() -> when {
                                        searching && results.isEmpty() -> CenterHint("搜索中…", color = Frost.Sub)
                                        results.isEmpty() -> CenterHint(
                                            "没有找到相关歌曲\n试试少打几个字母",
                                            color = Frost.Sub,
                                        )
                                        else -> LazyColumn(
                                            contentPadding = PaddingValues(vertical = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            itemsIndexed(results, key = { _, it -> it.musicno }) { index, song ->
                                                SearchResultRow(
                                                    song = song,
                                                    modifier = if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier,
                                                    selected = state.song?.musicno == song.musicno,
                                                    queued = state.queue.any { it.musicno == song.musicno },
                                                    onClick = { enqueueSong(song) },
                                                )
                                            }
                                        }
                                    }
                                    // 清空输入：回到酷狗歌单（打开着的歌单就继续显示歌单里的歌）
                                    openedPlaylist != null -> when {
                                        songsLoading -> CenterHint("正在加载歌单歌曲…", color = Frost.Sub)
                                        songsError != null -> CenterHint(songsError!!, color = Frost.Sub)
                                        playlistSongs.isEmpty() -> CenterHint("这个歌单没有歌曲", color = Frost.Sub)
                                        else -> LazyColumn(
                                            contentPadding = PaddingValues(vertical = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            itemsIndexed(playlistSongs, key = { _, it -> it.hash.ifBlank { it.id } }) { index, songItem ->
                                                SongRow(
                                                    song = songItem,
                                                    modifier = if (index == 0) {
                                                        Modifier
                                                            .focusRequester(firstItemFocus)
                                                            // 已经在歌单里：上键直接去「返回歌单」，不会跳出面板
                                                            .focusProperties { up = backFocus }
                                                    } else {
                                                        Modifier
                                                    },
                                                    inQueue = state.queue.any { it.title == songItem.title },
                                                    onClickRow = {
                                                        scope.launch {
                                                            val ktv = withContext(Dispatchers.IO) {
                                                                runCatching {
                                                                    catalog.matchSong(songItem.title, songItem.artist)
                                                                }.getOrNull()
                                                            }
                                                            if (ktv == null) {
                                                                toast("KTV 曲库没找到『${songItem.title}』")
                                                            } else {
                                                                enqueueSong(ktv)
                                                            }
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    else -> when {
                                        playlistsLoading -> CenterHint("正在加载酷狗歌单…", color = Frost.Sub)
                                        playlistsError != null -> CenterHint(playlistsError!!, color = Frost.Sub)
                                        playlists.isEmpty() -> CenterHint("暂无歌单", color = Frost.Sub)
                                        else -> LazyColumn(
                                            contentPadding = PaddingValues(vertical = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            itemsIndexed(playlists, key = { _, it -> it.id.ifBlank { it.title } }) { index, p ->
                                                PlaylistRow(
                                                    playlist = p,
                                                    modifier = if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier,
                                                    onClick = { openedPlaylist = p },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            // 键盘直接并进同一张纸：一条细分隔线 + 当前输入 + 实体感键帽
                            Box(
                                Modifier
                                    .padding(top = 10.dp)
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(KtvColors.Ink.copy(alpha = 0.10f)),
                            )
                            Spacer(Modifier.height(9.dp))
                            Text(
                                query.ifBlank { "输入歌名或首字母" },
                                color = if (query.isBlank()) Frost.Sub.copy(alpha = 0.75f) else KtvColors.Ink,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 3.dp),
                            )
                            Spacer(Modifier.height(7.dp))
                            Column(Modifier.onFocusChanged { keysHaveFocus = it.hasFocus }) {
                                KeyRow(
                                    keys = listOf("A", "B", "C", "D", "E", "F", "G"),
                                    keyFocus = keyboardFocus,
                                    onKey = { ch -> query = (query + ch).take(24) },
                                )
                                KeyRow(
                                    keys = listOf("H", "I", "J", "K", "L", "M", "N"),
                                    onKey = { ch -> query = (query + ch).take(24) },
                                )
                                KeyRow(
                                    keys = listOf("O", "P", "Q", "R", "S", "T", "U"),
                                    onKey = { ch -> query = (query + ch).take(24) },
                                )
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    listOf("V", "W", "X", "Y", "Z").forEach { ch ->
                                        KeyCap(
                                            label = ch,
                                            modifier = Modifier.weight(1f),
                                        ) { query = (query + ch).take(24) }
                                    }
                                    KeyCap(
                                        icon = Icons.Rounded.Backspace,
                                        modifier = Modifier.weight(0.85f),
                                    ) { query = query.dropLast(1) }
                                    KeyCap(
                                        label = "清空",
                                        accent = KtvColors.DangerInk,
                                        modifier = Modifier.weight(1.15f),
                                    ) { query = "" }
                                }
                            }
                        }
                    }

                    // -------- 中：状态行 + 16:9 画面 + 播放控件 + 当前歌曲信息 --------
                    BoxWithConstraints(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        // 视频下面固定要留给控件行（54dp）和当前歌曲条：先把这部分高度扣掉，
                        // 视频放不下就按 16:9 收窄宽度——否则矮屏（电视 720dp 高）会把底部进度条顶出屏幕。
                        val reservedHeight = 208.dp
                        val videoHeight = (maxHeight - reservedHeight).coerceAtLeast(160.dp)
                        val videoWidth = minOf(maxWidth, 920.dp, videoHeight * 16f / 9f)

                        Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                        var cardFocused by remember { mutableStateOf(false) }

                        Box(
                            Modifier
                                .width(videoWidth)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Color.Black)
                                .border(
                                    if (cardFocused) 3.dp else 1.5.dp,
                                    if (cardFocused) LocalAccent.current else Color(0x59FFFFFF),
                                    RoundedCornerShape(22.dp),
                                )
                                .focusRequester(cardFocus)
                                .focusProperties {
                                    left = capsuleFocus
                                    down = controlsFocus
                                }
                                .onFocusChanged { cardFocused = it.isFocused }
                                .focusable()
                                .clickable {
                                    // 直接沿用卡片里正在播的画面和进度进全屏，不重新加载、不回到开头
                                    if (playback.enterStage()) {
                                        onPreparedStage()
                                    } else {
                                        toast("正在准备 KTV 视频…")
                                    }
                                },
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    FitTextureView(ctx).also { playback.attach(it) }
                                },
                                update = { view ->
                                    view.setVideoSize(state.videoWidth, state.videoHeight)
                                },
                                onRelease = { view -> playback.detach(view) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (state.loading || state.error != null) {
                                Box(
                                    Modifier.fillMaxSize().background(Color(0x66000000)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        if (state.error != null) state.error!! else "加载中…",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // 播放控件：原来视频上方的四个按钮改成下面这排控件，并补上暂停/播放、快进快退、上一首
                        Row(
                            Modifier.width(videoWidth),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TransportButton(
                                icon = Icons.Rounded.ArrowBack,
                                contentDescription = "返回",
                                onClick = onExit,
                                upFocus = cardFocus,
                                modifier = Modifier.focusRequester(controlsFocus),
                            )
                            Spacer(Modifier.width(10.dp))
                            TransportButton(
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = "上一首",
                                upFocus = cardFocus,
                                onClick = {
                                    if (state.song != null) playback.previous()
                                    else toast("还没有在唱的歌")
                                },
                            )
                            Spacer(Modifier.width(10.dp))
                            TransportButton(
                                icon = Icons.Rounded.FastRewind,
                                contentDescription = "快退 10 秒",
                                upFocus = cardFocus,
                                onClick = {
                                    if (state.song != null) playback.seekBy(-10_000L)
                                    else toast("还没有在唱的歌")
                                },
                            )
                            Spacer(Modifier.width(14.dp))
                            TransportButton(
                                icon = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "暂停" else "播放",
                                primary = true,
                                upFocus = cardFocus,
                                onClick = {
                                    if (state.song != null) playback.togglePlayPause()
                                    else toast("还没有在唱的歌")
                                },
                            )
                            Spacer(Modifier.width(14.dp))
                            TransportButton(
                                icon = Icons.Rounded.FastForward,
                                contentDescription = "快进 10 秒",
                                upFocus = cardFocus,
                                onClick = {
                                    if (state.song != null) playback.seekBy(10_000L)
                                    else toast("还没有在唱的歌")
                                },
                            )
                            Spacer(Modifier.width(10.dp))
                            TransportButton(
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = "切歌",
                                upFocus = cardFocus,
                                onClick = {
                                    if (state.song != null) playback.next()
                                    else toast("还没有在唱的歌")
                                },
                            )
                            Spacer(Modifier.width(10.dp))
                            TransportButton(
                                icon = Icons.Rounded.Mic,
                                label = if (state.selectedAudio == 0) "原" else "伴",
                                contentDescription = if (state.selectedAudio == 0) {
                                    "当前原唱，点按切到伴唱"
                                } else {
                                    "当前伴唱，点按切回原唱"
                                },
                                active = state.audioTracks >= 2 && state.selectedAudio != 0,
                                upFocus = cardFocus,
                                onClick = {
                                    if (state.song == null) toast("先点一首歌开唱")
                                    else if (state.audioTracks >= 2) playback.toggleAudio()
                                    else toast("这首歌暂时只有一条音轨")
                                },
                            )
                            Spacer(Modifier.width(10.dp))
                            TransportButton(
                                icon = Icons.Rounded.QueueMusic,
                                contentDescription = "已点歌曲",
                                active = queueOpen,
                                badge = state.queue.size,
                                upFocus = cardFocus,
                                modifier = Modifier.focusRequester(queueBtnFocus),
                                onClick = { queueOpen = !queueOpen },
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Box(Modifier.width(videoWidth)) {
                            NowPlayingStrip(
                                musicNo = state.song?.musicno,
                                title = state.song?.title,
                                singer = state.song?.singer,
                                previewing = state.index < 0,
                                positionMs = state.positionMs,
                                durationMs = state.durationMs,
                                nextTitle = state.nextSong?.title,
                                nextSinger = state.nextSong?.singer,
                                queueCount = state.queue.size,
                            )
                        }
                        }
                    }

                    // -------- 右：二维码直接贴在右下角，不再套卡片 --------
                    QrCorner(
                        remoteUrl = remoteUrl,
                        modifier = Modifier.width(108.dp).fillMaxHeight(),
                    )
                }
            }
            // -------- 已点抽屉（点歌台右上角「已点」按钮）--------
            if (queueOpen) {
                PickerQueueDrawer(
                    state = state,
                    playback = playback,
                    closeFocus = queueCloseFocus,
                    onInsideChange = reportQueueInside,
                    onClose = closeQueue,
                    onPlay = { idx ->
                        playback.playFromQueue(idx)
                        queueOpen = false
                        onPreparedStage()
                    },
                    onToast = toast,
                )
            }
        }
        }
    }
}

/**
 * 点歌本：焦点不在它上面时只在左边留一个「>>」箭头提示，焦点一落到箭头上就展开成完整的
 * 「酷狗歌单 / 搜索结果 + 键盘」卡片；焦点离开再收回去。
 */
@Composable
private fun SongbookPane(
    expanded: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    capsuleFocus: FocusRequester,
    contentKey: Any? = null,
    content: @Composable () -> Unit,
) {
    val width by animateDpAsState(
        targetValue = if (expanded) 296.dp else 44.dp,
        animationSpec = motionSpec(tween(260)),
        label = "ktv-pane-width",
    )
    val fraction by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = motionSpec(tween(240)),
        label = "ktv-pane-fade",
    )
    var capsuleFocused by remember { mutableStateOf(false) }
    var paneHasFocus by remember { mutableStateOf(false) }
    // 触屏点箭头也能展开：手指不会把焦点带进面板，所以不能按「焦点离开就收起」的规则
    // 把它立刻收回去；焦点真的进过面板之后（遥控器 / 鼠标），回到原来的规则。
    var touchExpanded by remember { mutableStateOf(false) }
    val accent = LocalAccent.current

    // 列表内容（打开歌单 / 敲字母切搜索结果）换掉的那一瞬间，原来聚焦的那一行会被移除，
    // 焦点会短暂报「无焦点」；这段时间不能当成焦点离开了面板。
    var contentSwapAt by remember { mutableStateOf(0L) }
    LaunchedEffect(contentKey) { contentSwapAt = System.currentTimeMillis() }
    LaunchedEffect(paneHasFocus) { if (paneHasFocus) touchExpanded = false }

    // 焦点离开整个面板就立刻收起（不再等待确认）；只有列表内容刚换、聚焦行被替换的那一瞬间除外
    LaunchedEffect(paneHasFocus, expanded, touchExpanded) {
        if (expanded && !paneHasFocus && !touchExpanded) {
            delay(0)
            // 内容刚换时新列表会把焦点接回来，接回来这个 effect 会被取消；一直接不回来才按离开处理
            while (!paneHasFocus && System.currentTimeMillis() - contentSwapAt < 400) {
                delay(50)
            }
            if (!paneHasFocus) onCollapse()
        }
    }

    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .onFocusChanged { paneHasFocus = it.hasFocus },
    ) {
        // 收起态：贴左边的一个「>>」箭头，没有底板
        Row(
            Modifier
                .align(Alignment.CenterStart)
                .width(44.dp)
                .height(96.dp)
                .alpha(1f - fraction)
                .clip(RoundedCornerShape(22.dp))
                .background(if (capsuleFocused) accent.copy(alpha = 0.28f) else Color.Transparent)
                .focusRequester(capsuleFocus)
                .onFocusChanged {
                    capsuleFocused = it.isFocused
                    if (it.isFocused) onExpand()
                }
                .focusable()
                .clickable {
                    if (expanded) {
                        touchExpanded = false
                        onCollapse()
                    } else {
                        touchExpanded = true
                        onExpand()
                    }
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PaneChevrons(tint = if (capsuleFocused) Color.White else Color.White.copy(alpha = 0.9f))
        }

        // 展开态：完整点歌本（酷狗歌单 / 搜索结果 + 键盘）
        if (fraction > 0.02f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .alpha(fraction)
                    .frostedLight(RoundedCornerShape(30.dp)),
            ) {
                content()
            }
        }

        // 触屏展开后焦点不在面板里，箭头就留在原地当「收起」把手，再点一下收回去。
        // 遥控器 / 鼠标靠焦点展开时不显示，免得挡住卡片内容。
        if (expanded && !paneHasFocus && touchExpanded) {
            Row(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(44.dp)
                    .height(96.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0x66000000))
                    .clickable {
                        touchExpanded = false
                        onCollapse()
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PaneChevrons(tint = Color.White)
            }
        }
    }
}

/**
 * 点歌本左侧的「»」双折线箭头：比原来的图标高约两倍、线条粗约三倍，电视上远看也认得出方向。
 */
@Composable
private fun PaneChevrons(tint: Color) {
    Canvas(Modifier.size(width = 36.dp, height = 52.dp)) {
        val stroke = 6.5.dp.toPx()
        val h = size.height
        val span = 14.dp.toPx()
        val gap = 13.dp.toPx()
        val startX = (size.width - (span + gap)) / 2f
        val top = stroke / 2f
        val bottom = h - stroke / 2f
        for (i in 0..1) {
            val ox = startX + i * gap
            val path = Path().apply {
                moveTo(ox, top)
                lineTo(ox + span, h / 2f)
                lineTo(ox, bottom)
            }
            drawPath(
                path = path,
                color = tint,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/** 视频下方的圆形播放控件：白色磨砂底，聚焦时整块翻成当前歌曲的主色。 */
@Composable
private fun TransportButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    upFocus: FocusRequester? = null,
    primary: Boolean = false,
    active: Boolean = false,
    badge: Int = 0,
    label: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val onAccent = if (accent.luminance() > 0.55f) KtvColors.Ink else Color.White
    val size = if (primary) 54.dp else 46.dp
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(
                when {
                    focused -> accent
                    primary -> accent.copy(alpha = 0.92f)
                    active -> accent.copy(alpha = 0.30f)
                    else -> Color(0xE6FFFFFF)
                },
            )
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> Color.White
                    primary || active -> accent.copy(alpha = 0.8f)
                    else -> Color(0x99FFFFFF)
                },
                shape,
            )
            .then(if (upFocus != null) Modifier.focusProperties { up = upFocus } else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (label != null) {
            // 原唱 / 伴唱这类状态用汉字直接写在按钮上
            Text(
                label,
                color = if (focused || primary) onAccent else KtvColors.Ink,
                fontSize = if (primary) 20.sp else 17.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
        } else {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = if (focused || primary) onAccent else KtvColors.Ink,
                modifier = Modifier.size(if (primary) 26.dp else 21.dp),
            )
        }
        if (badge > 0) {
            Text(
                badge.toString(),
                color = if (focused || primary) onAccent else Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (focused || primary) KtvColors.Ink else accent)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

/** 右下角的扫码点歌二维码：直接压在氛围背景上，不再套卡片。 */
@Composable
private fun QrCorner(remoteUrl: String, modifier: Modifier = Modifier) {
    Column(
        modifier,
        verticalArrangement = Arrangement.Bottom,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .padding(5.dp),
        ) {
            if (remoteUrl.isNotBlank()) {
                QrCode(
                    text = remoteUrl,
                    modifier = Modifier.size(92.dp),
                    sizePx = 400,
                )
            } else {
                Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                    Text("服务未启动", color = KtvColors.InkSoft, fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "手机扫码点歌",
            color = Color.White.copy(alpha = 0.80f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 点歌台预览卡片用的 TextureView：按视频原始比例完整放进卡片（fit），不裁剪、不拉伸。 */
private class FitTextureView(context: android.content.Context) : android.view.TextureView(context) {
    private var videoW = 0
    private var videoH = 0

    fun setVideoSize(w: Int, h: Int) {
        if (w == videoW && h == videoH) return
        videoW = w
        videoH = h
        applyTransform()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyTransform()
    }

    private fun applyTransform() {
        if (videoW <= 0 || videoH <= 0 || width <= 0 || height <= 0) {
            setTransform(null)
            return
        }
        // TextureView 默认会把画面拉伸铺满整个 View；这里按 min 比例分别缩放 X/Y，
        // 让画面完整保持原始宽高比居中显示（多出来的地方留黑边），既不会裁切也不会变形。
        val fitScale = minOf(width.toFloat() / videoW, height.toFloat() / videoH)
        val sx = videoW * fitScale / width
        val sy = videoH * fitScale / height
        val m = android.graphics.Matrix()
        m.setScale(sx, sy, width / 2f, height / 2f)
        setTransform(m)
    }
}

@Composable
private fun CatalogSyncScrim(
    vm: AppViewModel,
    catalogState: KtvCatalog.CatalogState,
    onExit: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB8000000))
            .padding(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(KtvColors.PanelSolid)
                .border(1.dp, KtvColors.Line, RoundedCornerShape(26.dp))
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("同步 KTV 曲库", color = KtvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    catalogState.busy -> catalogState.phase.ifBlank { "正在同步 70 万+ 曲库…" }
                    catalogState.outdated -> "检测到旧版曲库索引，需要重新同步一次曲库（约 1 分钟）"
                    catalogState.error != null -> catalogState.error!!
                    else -> "曲库尚未同步，同步完成后即可点歌"
                },
                color = KtvColors.Sub,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
            )
            if (catalogState.busy) {
                Spacer(Modifier.height(14.dp))
                Text("已写入 ${catalogState.count} 首 · ${(catalogState.progress * 100).toInt()}%", color = KtvColors.Cyan, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x2EFFFFFF)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(catalogState.progress.coerceIn(0f, 1f))
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(KtvColors.Cyan, KtvColors.Blue))),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (catalogState.busy) {
                    TopPill(icon = Icons.Rounded.Pause, text = "取消同步", active = false) { vm.ktvCatalog.cancelSync() }
                } else {
                    TopPill(icon = Icons.Rounded.Search, text = "开始同步", active = true) { vm.ktvCatalog.sync() }
                }
                TopPill(icon = Icons.Rounded.ArrowBack, text = "返回", active = false, onClick = onExit)
            }
        }
    }
}

@Composable
private fun CenterHint(text: String, color: Color = KtvColors.Sub) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = color, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
    }
}

@Composable
private fun TopPill(
    icon: ImageVector,
    text: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    focused -> KtvColors.Cyan.copy(alpha = 0.28f)
                    active -> KtvColors.Cyan.copy(alpha = 0.16f)
                    else -> Color(0x8C13203D)
                },
            )
            .border(
                1.dp,
                when {
                    focused -> KtvColors.Cyan
                    active -> KtvColors.Cyan.copy(alpha = 0.55f)
                    else -> KtvColors.Line
                },
                RoundedCornerShape(50),
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (active || focused) KtvColors.Cyan else KtvColors.Sub, modifier = Modifier.size(16.dp))
        Text(text, color = KtvColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun GlassCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(26.dp),
    content: @Composable () -> Unit,
) {
    Box(modifier.frostedLight(shape)) {
        content()
    }
}

/** 点歌台中央操作胶囊：白磨砂底墨黑字；聚焦时整块翻成当前歌曲的主色。 */
@Composable
private fun PickerActionPill(
    icon: ImageVector,
    text: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val onAccent = if (accent.luminance() > 0.55f) KtvColors.Ink else Color.White
    val contentColor = when {
        focused -> onAccent
        else -> KtvColors.Ink
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    focused -> accent
                    active -> accent.copy(alpha = 0.28f)
                    else -> Color(0xE6FFFFFF)
                },
            )
            .border(
                1.dp,
                when {
                    focused -> Color.White.copy(alpha = 0.9f)
                    active -> accent.copy(alpha = 0.75f)
                    else -> Color(0x99FFFFFF)
                },
                RoundedCornerShape(50),
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(15.dp))
        Text(text, color = contentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** 视频下方：曲号 + 超大歌名 + 进度，直接压在氛围背景上（不再套一层卡片）。 */
@Composable
private fun NowPlayingStrip(
    musicNo: String?,
    title: String?,
    singer: String?,
    previewing: Boolean,
    positionMs: Long,
    durationMs: Long,
    nextTitle: String?,
    nextSinger: String?,
    queueCount: Int,
) {
    val accent = LocalAccent.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "No.${musicNo?.takeLast(5) ?: "—"}",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (previewing) "正在预览" else "正在播放",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${formatDuration(positionMs)} / ${formatDuration(durationMs)}",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    title ?: "准备开唱",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.6).sp,
                    lineHeight = 34.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    singer?.ifBlank { "未知歌手" } ?: "从左边搜歌，或从右边歌单里点一首",
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.width(176.dp), horizontalAlignment = Alignment.End) {
                Text(
                    "下一首",
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    nextTitle ?: if (queueCount == 0) "还没有点歌" else "队列里只有这一首",
                    color = Color.White.copy(alpha = if (nextTitle == null) 0.58f else 0.96f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!nextSinger.isNullOrBlank()) {
                    Text(
                        nextSinger,
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 11.sp,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val fraction = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.18f)),
        ) {
            if (fraction > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent),
                )
            }
        }
    }
}

@Composable
private fun MiniTag(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun SearchResultRow(
    song: KtvCatalog.KtvSong,
    modifier: Modifier = Modifier,
    selected: Boolean,
    queued: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val onAccent = if (accent.luminance() > 0.55f) KtvColors.Ink else Color.White
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                when {
                    focused -> accent
                    selected -> accent.copy(alpha = 0.16f)
                    else -> Color.Transparent
                },
            )
            .border(
                1.dp,
                when {
                    focused -> Color.White.copy(alpha = 0.9f)
                    selected -> accent.copy(alpha = 0.6f)
                    else -> Color.Transparent
                },
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                color = if (focused) onAccent else Frost.Text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.singer.ifBlank { "未知歌手" },
                color = if (focused) onAccent.copy(alpha = 0.72f) else Frost.Sub,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (queued) {
            Spacer(Modifier.width(5.dp))
            Text(
                "已点",
                color = if (focused) onAccent else accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, if (focused) onAccent.copy(alpha = 0.7f) else accent.copy(alpha = 0.7f), RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun KeyRow(
    keys: List<String>,
    keyFocus: FocusRequester? = null,
    onKey: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        keys.forEachIndexed { index, ch ->
            var modifier = Modifier.weight(1f)
            if (index == 0 && keyFocus != null) {
                modifier = modifier.focusRequester(keyFocus)
            }
            KeyCap(label = ch, modifier = modifier) { onKey(ch) }
        }
    }
}

@Composable
private fun KeyCap(
    label: String = "",
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    accent: Color = KtvColors.Ink,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val songAccent = LocalAccent.current
    val onSongAccent = if (songAccent.luminance() > 0.55f) KtvColors.Ink else Color.White
    val shape = RoundedCornerShape(13.dp)
    // 按下（遥控器 OK / 触摸）时立刻缩一下再弹回，和主页胶囊按钮的按压反馈一致
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, motionSpec(tween(120)), label = "keyScale")
    Box(
        modifier
            .height(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (focused) songAccent else Color(0xCCFFFFFF))
            .border(
                if (focused) 1.5.dp else 1.dp,
                if (focused) Color.White.copy(alpha = 0.9f) else Color(0x1F0B1220),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = "退格",
                tint = if (focused) onSongAccent else accent,
                modifier = Modifier.size(16.dp),
            )
        } else {
            Text(
                label,
                color = if (focused) onSongAccent else accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val onAccent = if (accent.luminance() > 0.55f) KtvColors.Ink else Color.White
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) accent else Color(0x0F0B1220))
            .border(
                if (focused) 1.5.dp else 1.dp,
                if (focused) Color.White.copy(alpha = 0.9f) else Color(0x14FFFFFF),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color(0x1F0B1220)),
            contentAlignment = Alignment.Center,
        ) {
            val cover = playlist.coverLarge ?: playlist.coverUrl ?: ""
            if (cover.isNotBlank()) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = if (focused) onAccent.copy(alpha = 0.85f) else Frost.Sub,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                playlist.title.ifBlank { "未命名歌单" },
                color = if (focused) onAccent else Frost.Text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    if (playlist.songCount > 0) append("${playlist.songCount} 首")
                    if (playlist.creator.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(playlist.creator)
                    }
                },
                color = if (focused) onAccent.copy(alpha = 0.72f) else Frost.Sub,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = if (focused) onAccent else Frost.Sub,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun SongRow(
    song: Song,
    modifier: Modifier = Modifier,
    inQueue: Boolean,
    onClickRow: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val onAccent = if (accent.luminance() > 0.55f) KtvColors.Ink else Color.White
    val shape = RoundedCornerShape(13.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) accent else Color.Transparent)
            .border(
                if (focused) 1.5.dp else 1.dp,
                if (focused) Color.White.copy(alpha = 0.9f) else Color.Transparent,
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClickRow)
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 歌曲封面（酷狗封面 URL 里的 {size} 占位符由 coverSmall 替换成 240）
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x1F0B1220)),
            contentAlignment = Alignment.Center,
        ) {
            val cover = song.coverSmall ?: song.coverUrl
            if (!cover.isNullOrBlank()) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = if (focused) onAccent.copy(alpha = 0.85f) else Frost.Sub,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                color = if (focused) onAccent else Frost.Text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artist.ifBlank { "未知歌手" },
                color = if (focused) onAccent.copy(alpha = 0.72f) else Frost.Sub,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (inQueue) {
            Text(
                "已点",
                color = if (focused) onAccent else accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, if (focused) onAccent.copy(alpha = 0.7f) else accent.copy(alpha = 0.7f), RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

// ---- 白色磨砂玻璃（与主页左侧胶囊统一的视觉语言） ----
private object Frost {
    val Text = Color(0xE60B1220)
    val Sub = Color(0x99101828)
    val Row = Color(0x40FFFFFF)
    val RowHi = Color(0x8CFFFFFF)
    val Line = Color(0x66FFFFFF)
    val Border = Color(0xCCFFFFFF)
    val Accent = Color(0xFF1565D8)
    val Gold = Color(0xFF8A5A00)
    val Danger = Color(0xFFC92A48)
}

private fun Modifier.frostedLight(shape: RoundedCornerShape): Modifier =
    this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    Color(0xD9FFFFFF),
                    Color(0xA6FFFFFF),
                    Color(0x80FFFFFF),
                ),
            ),
        )
        .border(1.dp, Frost.Border, shape)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PickerQueueDrawer(
    state: KtvPlayback.State,
    playback: KtvPlayback,
    closeFocus: FocusRequester,
    onInsideChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onPlay: (Int) -> Unit,
    onToast: (String) -> Unit,
) {
    BackHandler { onClose() }
    // 这个 requester 必须真正挂在「收起」按钮上；没挂载时 requestFocus() 会直接抛异常把应用带崩
    val focusClose: () -> Unit = { runCatching { closeFocus.requestFocus() } }
    // 抽屉刚弹出时点歌台那边可能还有兜底逻辑在抢焦点。
    // 注意：requestFocus() 只要不抛异常就算「成功返回」，但这不等于真的拿到了焦点，
    // 所以这里必须以「收起」实际报焦点」为准，拿不到就一直重试。
    var closeGotFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(12) {
            if (closeGotFocus) {
                return@LaunchedEffect
            }
            val r = runCatching { closeFocus.requestFocus() }
            delay(150)
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0x55000000))) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(430.dp)
                .padding(top = 76.dp, bottom = 22.dp, end = 18.dp)
                .frostedLight(RoundedCornerShape(24.dp))
                // focusGroup 是必须的：FocusProperties.exit 只在焦点组边界上生效，
                // 不加的话从「收起」按左键焦点会直接穿到背后的视频卡片上。
                .focusGroup()
                // 方向键在抽屉里正常走（上下选歌、左右去「顶歌 / 删除」）；
                // 焦点不许离开抽屉：要出去就按回「收起」，否则会跑到背后的点歌台上而抽屉还开着。
                .focusProperties { exit = { closeFocus } }
                // Column 上也挂一个焦点监听：一来把「焦点在不在抽屉里」上报给外层，
                // 二来这个监听会让抽屉整块在焦点树里成为可解析的目标，
                // 去掉它的话抽屉刚弹出时 requestFocus(收起) 会静默失效、焦点留在背后。
                .onFocusChanged {
                    onInsideChange(it.hasFocus)
                }
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "已点歌曲 · ${state.queue.size} 首",
                    color = Frost.Text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                FrostPill(
                    text = "收起",
                    focusRequester = closeFocus,
                    onFocusChange = {
                        closeGotFocus = it
                        onInsideChange(it)
                    },
                    // 抽屉是模态的：收起按钮的左、上、右都没有抽屉内的邻居，直接吞掉，
                    // 否则焦点会穿到背后的点歌台 / 视频卡片上，而抽屉还开着。
                    modifier = Modifier.onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                        }
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft, Key.DirectionUp, Key.DirectionRight -> true
                            else -> false
                        }
                    },
                    onClick = onClose,
                )
            }
            Spacer(Modifier.height(10.dp))
            if (state.queue.isEmpty()) {
                CenterHint("还没有点歌\n在左边的点歌本里搜歌，或从酷狗歌单选歌加入", color = Frost.Sub)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    itemsIndexed(state.queue, key = { idx, s -> "${s.musicno}_$idx" }) { idx, s ->
                        val playing = state.song?.musicno == s.musicno
                        var focused by remember { mutableStateOf(false) }
                        // 行内「行 → 顶歌 → 删除」的焦点全靠这几个 requester 手动交接：
                        // 靠 Compose 自己按几何位置找右侧焦点在这台设备上不生效（行内右键没反应）。
                        val rowFocus = remember { FocusRequester() }
                        val topFocus = remember { FocusRequester() }
                        val removeFocus = remember { FocusRequester() }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        focused -> Frost.RowHi
                                        playing -> Color(0x55CDE7FF)
                                        else -> Frost.Row
                                    },
                                )
                                .border(
                                    1.dp,
                                    when {
                                        focused -> Color.White
                                        playing -> Frost.Accent.copy(alpha = 0.45f)
                                        else -> Frost.Line
                                    },
                                    RoundedCornerShape(12.dp),
                                )
                                .focusRequester(rowFocus)
                                .onFocusChanged {
                                    focused = it.isFocused
                                    onInsideChange(it.hasFocus)
                                }
                                .focusable()
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    // 焦点已经进到行内的「顶歌 / 删除」上：这一层必须放行，
                                    // 否则行的拦截会先于子节点执行，把左右键全吞掉。
                                    if (!focused) return@onPreviewKeyEvent false
                                    when (event.key) {
                                        // 左边是背后的点歌台，焦点不许出去
                                        Key.DirectionLeft -> true
                                        // 右边交给行内的「顶歌」
                                        Key.DirectionRight -> {
                                            runCatching { topFocus.requestFocus() }
                                            true
                                        }
                                        // 第一行往上回「收起」，最后一行往下吞掉
                                        Key.DirectionUp -> if (idx == 0) { focusClose(); true } else false
                                        Key.DirectionDown -> idx >= state.queue.lastIndex
                                        else -> false
                                    }
                                }
                                .clickable {
                                    focusClose()
                                    onPlay(idx)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (playing) "▶" else "${idx + 1}",
                                color = if (playing) Frost.Accent else Frost.Sub,
                                fontSize = 11.sp,
                                modifier = Modifier.width(22.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    s.title,
                                    color = Frost.Text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    s.singer,
                                    color = Frost.Sub,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            // 「顶歌 / 删除」原来只有 clickable，遥控器根本选不到；补上焦点目标和高亮。
                            var topFocused by remember { mutableStateOf(false) }
                            Text(
                                "顶歌",
                                color = Frost.Gold,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (topFocused) Color(0x33FFFFFF) else Color.Transparent)
                                    .border(
                                        if (topFocused) 1.dp else 0.dp,
                                        if (topFocused) Color.White else Color.Transparent,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .focusRequester(topFocus)
                                    .onFocusChanged {
                                        topFocused = it.isFocused
                                        onInsideChange(it.hasFocus)
                                    }
                                    .focusable()
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            // 上下留给行与行之间；左右在「行 → 顶歌 → 删除」里手动交接
                                            Key.DirectionUp, Key.DirectionDown -> true
                                            Key.DirectionLeft -> {
                                                runCatching { rowFocus.requestFocus() }
                                                true
                                            }
                                            Key.DirectionRight -> {
                                                runCatching { removeFocus.requestFocus() }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .clickable {
                                        playback.moveToNext(idx)
                                        onToast("已把「${s.title}」顶到下一首")
                                        focusClose()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                            )
                            var removeFocused by remember { mutableStateOf(false) }
                            Text(
                                "删除",
                                color = Frost.Danger,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (removeFocused) Color(0x33FFFFFF) else Color.Transparent)
                                    .border(
                                        if (removeFocused) 1.dp else 0.dp,
                                        if (removeFocused) Color.White else Color.Transparent,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .focusRequester(removeFocus)
                                    .onFocusChanged {
                                        removeFocused = it.isFocused
                                        onInsideChange(it.hasFocus)
                                    }
                                    .focusable()
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            // 删除已经是行内最右，再往右是抽屉外，吞掉；左键回「顶歌」
                                            Key.DirectionUp, Key.DirectionDown, Key.DirectionRight -> true
                                            Key.DirectionLeft -> {
                                                runCatching { topFocus.requestFocus() }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .clickable {
                                        playback.removeAt(idx)
                                        focusClose()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostPill(
    text: String,
    icon: ImageVector? = null,
    active: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    focused -> Color.White
                    active || focused -> Color(0xCCFFFFFF)
                    else -> Color(0x55FFFFFF)
                },
            )
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) Color.White else Frost.Line,
                RoundedCornerShape(50),
            )
            .onFocusChanged {
                focused = it.isFocused
                onFocusChange?.invoke(it.hasFocus)
            }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Frost.Text, modifier = Modifier.size(15.dp))
        }
        Text(text, color = Frost.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// =====================================================================================
// 全屏 KTV 舞台
// =====================================================================================

private enum class StageDrawer { Queue, Playlists, PlaylistSongs }

@Composable
private fun KtvStage(
    vm: AppViewModel,
    playback: KtvPlayback,
    state: KtvPlayback.State,
    catalog: KtvCatalog,
    remoteUrl: String,
    onBackToPicker: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast: (String) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    val song = state.song ?: return

    var controlsOpen by remember { mutableStateOf(false) }
    // 0=暂停/继续大按钮，1=切歌，2=伴唱/原唱，3=已点，4=我的歌单
    var focusIndex by remember { mutableStateOf(0) }
    var lastRowIndex by remember { mutableStateOf(1) }
    var drawer by remember { mutableStateOf<StageDrawer?>(null) }
    var drawerIndex by remember { mutableStateOf(0) }
    var drawerBusy by remember { mutableStateOf(false) }
    var drawerPlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var drawerPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var drawerSongs by remember { mutableStateOf<List<Song>>(emptyList()) }

    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    // 切歌后控制层保留、抽屉关闭、焦点回到暂停键
    LaunchedEffect(song.musicno) {
        drawer = null
        focusIndex = 0
    }

    // 抽屉打开时按需加载酷狗歌单 / 歌单歌曲
    LaunchedEffect(drawer) {
        drawerIndex = 0
        if (drawer == StageDrawer.Playlists && drawerPlaylists.isEmpty()) {
            drawerBusy = true
            val mine = withContext(Dispatchers.IO) {
                runCatching { vm.api.userPlaylists(pageSize = 40) }.getOrNull()?.takeIf { it.isNotEmpty() }
                    ?: runCatching { vm.api.playlists(pageSize = 24) }.getOrNull().orEmpty()
            }
            drawerBusy = false
            if (drawer == StageDrawer.Playlists) {
                if (mine.isNotEmpty()) drawerPlaylists = mine
                else toast("没有读到酷狗歌单，请先在主页登录酷狗账号")
            }
        }
    }
    LaunchedEffect(drawerPlaylist) {
        val p = drawerPlaylist ?: run {
            drawerSongs = emptyList()
            return@LaunchedEffect
        }
        drawerBusy = true
        drawerSongs = emptyList()
        val songs = withContext(Dispatchers.IO) {
            runCatching { vm.api.playlistSongs(p, pageSize = 100).songs }.getOrNull().orEmpty()
        }
        drawerBusy = false
        drawerSongs = songs
        drawerIndex = 0
        if (songs.isEmpty()) toast("这个歌单没有可点的歌")
    }

    BackHandler {
        when {
            drawer != null -> {
                when (drawer) {
                    StageDrawer.PlaylistSongs -> {
                        drawerPlaylist = null
                        drawer = StageDrawer.Playlists
                        drawerIndex = 0
                    }
                    else -> drawer = null
                }
            }
            controlsOpen -> controlsOpen = false
            else -> onBackToPicker()
        }
    }

    val drawerCount = when (drawer) {
        StageDrawer.Queue -> state.queue.size
        StageDrawer.Playlists -> drawerPlaylists.size
        StageDrawer.PlaylistSongs -> drawerSongs.size
        null -> 0
    }

    fun closeDrawer() {
        when (drawer) {
            StageDrawer.PlaylistSongs -> {
                drawerPlaylist = null
                drawer = StageDrawer.Playlists
                drawerIndex = 0
            }
            else -> drawer = null
        }
    }

    fun handleDrawerOk() {
        when (drawer) {
            StageDrawer.Queue -> {
                if (drawerIndex in state.queue.indices) {
                    playback.playFromQueue(drawerIndex)
                    drawer = null
                    controlsOpen = false
                }
            }
            StageDrawer.Playlists -> {
                val p = drawerPlaylists.getOrNull(drawerIndex)
                if (p != null) {
                    drawerPlaylist = p
                    drawer = StageDrawer.PlaylistSongs
                }
            }
            StageDrawer.PlaylistSongs -> {
                val s = drawerSongs.getOrNull(drawerIndex) ?: return
                scope.launch {
                    val ktv = withContext(Dispatchers.IO) {
                        runCatching { catalog.matchSong(s.title, s.artist) }.getOrNull()
                    }
                    if (ktv == null) {
                        toast("KTV 曲库没找到『${s.title}』")
                    } else if (playback.enqueue(ktv)) {
                        toast("已点：${ktv.title} - ${ktv.singer}")
                    } else {
                        toast("「${ktv.title}」已在已点列表，已挪到队尾")
                    }
                }
            }
            null -> Unit
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val k = event.key
                val isEnter = k == Key.Enter || k == Key.DirectionCenter || k == Key.NumPadEnter
                val isBack = k == Key.Back
                // ---------- 抽屉优先 ----------
                val d = drawer
                if (d != null) {
                    when {
                        k == Key.DirectionUp -> {
                            if (drawerIndex > 0) drawerIndex-- else drawerIndex = (drawerCount - 1).coerceAtLeast(0)
                            true
                        }
                        k == Key.DirectionDown -> {
                            if (drawerCount > 0) drawerIndex = (drawerIndex + 1) % drawerCount
                            true
                        }
                        k == Key.DirectionLeft -> {
                            closeDrawer()
                            true
                        }
                        isEnter -> {
                            handleDrawerOk()
                            true
                        }
                        isBack -> {
                            closeDrawer()
                            true
                        }
                        else -> true
                    }
                } else if (controlsOpen) {
                    // ---------- 控制层：方向键只做按钮导航 ----------
                    when {
                        k == Key.DirectionLeft -> {
                            if (focusIndex == 0) {
                                focusIndex = 4
                            } else if (focusIndex == 1) {
                                focusIndex = 4
                            } else {
                                focusIndex -= 1
                            }
                            if (focusIndex != 0) lastRowIndex = focusIndex
                            true
                        }
                        k == Key.DirectionRight -> {
                            if (focusIndex == 0) {
                                focusIndex = lastRowIndex
                            } else if (focusIndex >= 4) {
                                focusIndex = 1
                            } else {
                                focusIndex += 1
                            }
                            if (focusIndex != 0) lastRowIndex = focusIndex
                            true
                        }
                        // 暂停键在屏幕正中间，一排功能按钮在它下面：
                        // 下键从暂停键去按钮行，上键从按钮行回暂停键。
                        k == Key.DirectionDown -> {
                            if (focusIndex == 0) focusIndex = lastRowIndex
                            true
                        }
                        k == Key.DirectionUp -> {
                            if (focusIndex != 0) focusIndex = 0
                            true
                        }
                        isEnter -> {
                            when (focusIndex) {
                                0 -> playback.togglePlayPause()
                                1 -> playback.next()
                                2 -> {
                                    if (state.audioTracks >= 2) playback.toggleAudio()
                                    else toast("这首歌暂时只有一条音轨")
                                }
                                3 -> {
                                    drawer = StageDrawer.Queue
                                    drawerIndex = 0
                                }
                                4 -> {
                                    drawer = StageDrawer.Playlists
                                    drawerIndex = 0
                                }
                            }
                            true
                        }
                        isBack -> {
                            controlsOpen = false
                            true
                        }
                        else -> false
                    }
                } else {
                    // ---------- 观赏模式：上下切歌、左右调进度、OK 呼出控制层 ----------
                    when {
                        k == Key.DirectionUp -> {
                            playback.previous()
                            true
                        }
                        k == Key.DirectionDown -> {
                            playback.next()
                            true
                        }
                        k == Key.DirectionLeft -> {
                            playback.seekBy(-10_000L)
                            toast("-10 秒")
                            true
                        }
                        k == Key.DirectionRight -> {
                            playback.seekBy(10_000L)
                            toast("+10 秒")
                            true
                        }
                        isEnter -> {
                            controlsOpen = true
                            focusIndex = 0
                            true
                        }
                        isBack -> {
                            onBackToPicker()
                            true
                        }
                        else -> false
                    }
                }
            },
    ) {
        // 视频层
        AndroidView(
            factory = { ctx ->
                FitTextureView(ctx).also { playback.attach(it) }
            },
            update = { view -> view.setVideoSize(state.videoWidth, state.videoHeight) },
            onRelease = { view -> playback.detach(view) },
            modifier = Modifier.fillMaxSize(),
        )

        // 触屏点一下画面 = 按 OK：观赏模式下把控制层唤出来（触屏设备没有 OK 键）。
        // 控制层或抽屉开着时这一层根本不挂上去，按钮自己的点击不会被打断。
        if (drawer == null && !controlsOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures {
                            controlsOpen = true
                            focusIndex = 0
                        }
                    },
            )
        }

        // 加载 / 错误遮罩
        if (state.loading || state.error != null) {
            Box(
                Modifier.fillMaxSize().background(Color(0xB8000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (state.loading) "正在准备 KTV 视频…" else (state.error ?: "播放失败"),
                        color = KtvColors.Text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    if (state.error != null) {
                        Spacer(Modifier.height(8.dp))
                        Text("按 OK 重试 · 按返回键回到点歌台", color = KtvColors.Sub, fontSize = 13.sp)
                    }
                }
            }
        }

        // 常驻右上角小二维码：扫码点歌（打开右侧抽屉时让位隐藏，避免与卡片重叠）
        if (remoteUrl.isNotBlank() && drawer == null) {
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 20.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x99101828))
                    .border(1.dp, KtvColors.Line, RoundedCornerShape(16.dp))
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color.White)
                        .padding(4.dp),
                ) {
                    QrCode(text = remoteUrl, modifier = Modifier.size(92.dp), sizePx = 300)
                }
                Spacer(Modifier.height(4.dp))
                Text("扫码点歌", color = KtvColors.Text, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // 切歌后的歌名提示（顶部左侧，常驻但不抢戏）
        if (!controlsOpen && drawer == null) {
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 20.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x99101828))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = KtvColors.Cyan, modifier = Modifier.size(15.dp))
                Text("${song.title} · ${song.singer}", color = KtvColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (state.audioTracks >= 2) (if (state.selectedAudio == 0) "原唱" else "伴唱") else "",
                    color = KtvColors.Gold,
                    fontSize = 11.sp,
                )
            }
        }

        // ---------------- 控制层 ----------------
        if (controlsOpen && drawer == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x99000000),
                            0.28f to Color(0x00000000),
                            0.62f to Color(0x00000000),
                            1f to Color(0xE6000000),
                        ),
                    ),
            ) {
                // 左上角歌名 + 模式
                Column(
                    Modifier.align(Alignment.TopStart).padding(start = 28.dp, top = 26.dp).width(520.dp),
                ) {
                    Text(song.title, color = KtvColors.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(song.singer.ifBlank { "未知歌手" }, color = KtvColors.Sub, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "方向键切换按钮 · OK 确认 · 返回键收起控制层",
                        color = KtvColors.Sub.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                    )
                }

                // 底部控制区
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 进度条
                    val dur = state.durationMs.coerceAtLeast(1L)
                    val frac = (state.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(formatDuration(state.positionMs), color = KtvColors.Text, fontSize = 12.sp)
                            Spacer(Modifier.weight(1f))
                            Text(formatDuration(state.durationMs), color = KtvColors.Sub, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0x4DFFFFFF)),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(frac)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Brush.horizontalGradient(listOf(KtvColors.Cyan, KtvColors.Blue))),
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))

                    // 一排按钮：切歌 / 伴唱·原唱 / 已点 / 我的歌单
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StageButton(
                            icon = Icons.Rounded.SkipNext,
                            label = "切歌",
                            focused = focusIndex == 1,
                            active = false,
                            onClick = { playback.next() },
                        )
                        StageButton(
                            icon = Icons.Rounded.Mic,
                            label = "伴唱/原唱",
                            focused = focusIndex == 2,
                            active = state.audioTracks >= 2 && state.selectedAudio != 0,
                            sub = if (state.audioTracks >= 2) (if (state.selectedAudio == 0) "当前：原唱" else "当前：伴唱") else "单音轨",
                            onClick = {
                                if (state.audioTracks >= 2) playback.toggleAudio()
                                else toast("这首歌暂时只有一条音轨")
                            },
                        )
                        StageButton(
                            icon = Icons.Rounded.QueueMusic,
                            label = "已点 · ${state.queue.size}",
                            focused = focusIndex == 3,
                            active = false,
                            onClick = {
                                drawer = StageDrawer.Queue
                                drawerIndex = 0
                            },
                        )
                        StageButton(
                            icon = Icons.Rounded.MusicNote,
                            label = "我的歌单",
                            focused = focusIndex == 4,
                            active = false,
                            onClick = {
                                drawer = StageDrawer.Playlists
                                drawerIndex = 0
                            },
                        )
                    }
                }

                // 暂停 / 继续 大按钮：放在屏幕正中间
                val isPauseFocused = focusIndex == 0
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(92.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isPauseFocused) KtvColors.Cyan.copy(alpha = 0.30f)
                            else Color(0xCC18243F),
                        )
                        .border(
                            if (isPauseFocused) 2.dp else 1.dp,
                            if (isPauseFocused) KtvColors.Cyan else KtvColors.Line,
                            RoundedCornerShape(50),
                        )
                        // 触屏没有 OK 键：手指点这个大按钮等于按 OK（暂停 / 继续）
                        .clickable { playback.togglePlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "继续",
                        tint = if (isPauseFocused) KtvColors.Cyan else KtvColors.Text,
                        modifier = Modifier.size(44.dp),
                    )
                }
            }
        }

        // 播放中但未开控制层，隐藏进度信息；控制层关闭时只需要按 OK 打开

        // ---------------- 右侧抽屉（已点 / 我的歌单 / 歌单歌曲） ----------------
        val d = drawer
        if (d != null) {
            Box(Modifier.fillMaxSize().background(Color(0x55000000)))
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(460.dp)
                    .padding(top = 88.dp, bottom = 26.dp, end = 20.dp)
                    .frostedLight(RoundedCornerShape(24.dp))
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            when (d) {
                                StageDrawer.Queue -> "已点 · ${state.queue.size} 首"
                                StageDrawer.Playlists -> "我的歌单 · ${drawerPlaylists.size} 个"
                                StageDrawer.PlaylistSongs -> drawerPlaylist?.title ?: "歌单歌曲"
                            },
                            color = Frost.Text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            when (d) {
                                StageDrawer.Queue -> "上下选择 · OK 播放 · 返回键收起"
                                StageDrawer.Playlists -> "上下选择 · OK 打开歌单"
                                StageDrawer.PlaylistSongs -> "上下选择 · OK 加入已点 · 返回键回歌单列表"
                            },
                            color = Frost.Sub,
                            fontSize = 10.sp,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (drawerBusy) {
                        CenterHint("加载中…", color = Frost.Sub)
                    } else when (d) {
                        StageDrawer.Queue -> {
                            if (state.queue.isEmpty()) {
                                CenterHint("还没有点歌\n用右上角二维码，或在「我的歌单」里选歌加入", color = Frost.Sub)
                            } else {
                                val listState = rememberLazyListState()
                                LaunchedEffect(drawerIndex) {
                                    runCatching { listState.animateScrollToItem(drawerIndex.coerceAtLeast(0)) }
                                }
                                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    itemsIndexed(state.queue, key = { idx, s -> "${s.musicno}_$idx" }) { idx, s ->
                                        val playing = state.song?.musicno == s.musicno
                                        DrawerRow(
                                            title = s.title,
                                            subtitle = s.singer,
                                            leading = when {
                                                playing -> "▶"
                                                else -> "${idx + 1}"
                                            },
                                            leadingColor = if (playing) Frost.Accent else Frost.Sub,
                                            focused = drawerIndex == idx,
                                            highlight = playing,
                                            highlightLabel = "正在唱",
                                        )
                                    }
                                }
                            }
                        }
                        StageDrawer.Playlists -> {
                            if (drawerPlaylists.isEmpty()) {
                                CenterHint("暂无歌单\n请先在主页登录酷狗账号", color = Frost.Sub)
                            } else {
                                val listState = rememberLazyListState()
                                LaunchedEffect(drawerIndex) {
                                    runCatching { listState.animateScrollToItem(drawerIndex.coerceAtLeast(0)) }
                                }
                                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    itemsIndexed(drawerPlaylists, key = { _, p -> p.id.ifBlank { p.title } }) { idx, p ->
                                        DrawerRow(
                                            title = p.title.ifBlank { "未命名歌单" },
                                            subtitle = buildString {
                                                if (p.songCount > 0) append("${p.songCount} 首")
                                                if (p.creator.isNotBlank()) {
                                                    if (isNotEmpty()) append(" · ")
                                                    append(p.creator)
                                                }
                                            },
                                            leading = "♪",
                                            leadingColor = Frost.Accent,
                                            coverUrl = p.coverSmall ?: p.coverLarge,
                                            focused = drawerIndex == idx,
                                            highlight = false,
                                        )
                                    }
                                }
                            }
                        }
                        StageDrawer.PlaylistSongs -> {
                            val listState = rememberLazyListState()
                            LaunchedEffect(drawerIndex) {
                                runCatching { listState.animateScrollToItem(drawerIndex.coerceAtLeast(0)) }
                            }
                            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                itemsIndexed(drawerSongs, key = { idx, s -> "${s.hash}_$idx" }) { idx, s ->
                                    val queued = state.queue.any { it.title == s.title && it.singer.contains(s.artist.take(2)) }
                                    DrawerRow(
                                        title = s.title,
                                        subtitle = s.artist.ifBlank { "未知歌手" },
                                        leading = if (queued) "✓" else "${idx + 1}",
                                        leadingColor = if (queued) Frost.Gold else Frost.Sub,
                                        coverUrl = s.coverSmall ?: s.coverUrl,
                                        focused = drawerIndex == idx,
                                        highlight = queued,
                                        highlightLabel = "已点",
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
private fun StageButton(
    icon: ImageVector,
    label: String,
    focused: Boolean,
    active: Boolean,
    sub: String? = null,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(
                    when {
                        focused -> KtvColors.Cyan.copy(alpha = 0.30f)
                        active -> KtvColors.Cyan.copy(alpha = 0.16f)
                        else -> Color(0xCC14203A)
                    },
                )
                .border(
                    if (focused) 2.dp else 1.dp,
                    when {
                        focused -> KtvColors.Cyan
                        active -> KtvColors.Cyan.copy(alpha = 0.55f)
                        else -> KtvColors.Line
                    },
                    RoundedCornerShape(50),
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = if (focused || active) KtvColors.Cyan else KtvColors.Text, modifier = Modifier.size(18.dp))
            Text(label, color = KtvColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        if (sub != null) {
            Spacer(Modifier.height(3.dp))
            Text(sub, color = if (active) KtvColors.Cyan else KtvColors.Sub, fontSize = 10.sp)
        }
    }
}

@Composable
private fun DrawerRow(
    title: String,
    subtitle: String,
    leading: String,
    leadingColor: Color,
    focused: Boolean,
    highlight: Boolean,
    coverUrl: String? = null,
    highlightLabel: String = "已点",
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    focused -> Frost.RowHi
                    highlight -> Color(0x55CDE7FF)
                    else -> Frost.Row
                },
            )
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> Color.White
                    highlight -> Frost.Accent.copy(alpha = 0.45f)
                    else -> Frost.Line
                },
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!coverUrl.isNullOrBlank()) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0x33203048)),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            Text(leading, color = leadingColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Frost.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Frost.Sub, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (highlight) Text(highlightLabel, color = Frost.Gold, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
    }
}
