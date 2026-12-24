package com.whalebeat.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.AppTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 日推无界海报墙（参考 mytv-android/myMusic 的海报墙交互，自行实现的几何与渲染）：
 *
 * - 12×8 格的块平铺成四向无限延伸的墙面，每块 11 个大小不一的封面位，30 首日推在墙上循环出现；
 * - 相机只改摆放偏移，移动时不再重组/测量全部格子；只组合视口附近若干块的格子；
 * - 遥控器方向键在格子间按空间位置移动焦点，相机平滑跟随；触屏可拖动/甩动/点按；
 * - 当前放大的那首占 6×6 格（大卡），显示封面、歌名、歌手、播放状态与进度；
 * - OK：焦点不是当前歌则切歌并放大，是当前歌则暂停/继续；返回键/M 菜单键把焦点交回左侧导航胶囊。
 */
@Composable
fun DailyPosterWall(
    dailySongs: List<Song>,
    guessSongs: List<Song>,
    currentSong: Song?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    todayLabel: String,
    restoreFocus: FocusRequester,
    onExit: () -> Unit,
    onPlay: (Song, List<Song>, Int) -> Unit,
    onTogglePlay: () -> Unit,
    onNeedMoreGuess: () -> Unit,
) {
    // 两面墙：每日推荐（当天固定 30 首）与猜你喜欢（可续拉）。
    // 切换只换墙面内容——镜头、焦点、放大卡的位置都不动，卡片在原地翻面。
    var wallIsGuess by remember { mutableStateOf(false) }
    var flipTick by remember { mutableIntStateOf(0) }
    var followSkipFlip by remember { mutableIntStateOf(-1) }
    var prevSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    // 切换那一刻屏幕上能看见的卡片（按位置 key 记）。只有它们播翻面；
    // 拖动时新滚进视口的卡片不在里面，不会莫名其妙翻一次。
    var flipKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val songs = if (wallIsGuess) guessSongs else dailySongs
    val wallLabel = if (wallIsGuess) "猜你喜欢" else "每日推荐"
    val onNeedMoreGuessRef = rememberUpdatedState(onNeedMoreGuess)
    // 手势 / 按键回调都是按 sessionKey remember 的长生命周期闭包（切换墙面不会重启它们），
    // 直接捕获局部 val 会永远读到进页那一刻的数据——切换按钮把「上一面墙」记成进页那面，
    // 墙面点卡片也会用进页那份歌单。所有回调必须通过这些 ref 读当前值。
    val songsRef = rememberUpdatedState(songs)
    val guessRef = rememberUpdatedState(guessSongs)
    val dailyRef = rememberUpdatedState(dailySongs)

    val songsKey = remember(songs) { songs.joinToString("|") { it.hash } }
    // 墙面会话 key：进入页面后固定不变。镜头 / 焦点 / 手势都按它 remember，
    // 这样切换墙面不会把镜头重置回原点。
    val sessionKey = remember { Any() }
    val currentHash = currentSong?.hash
    val currentIndex = remember(songs, currentHash) {
        if (currentHash.isNullOrBlank()) -1 else songs.indexOfFirst { it.hash == currentHash }
    }
    val currentIndexRef = rememberUpdatedState(currentIndex)
    val onPlayRef = rememberUpdatedState(onPlay)
    val onToggleRef = rememberUpdatedState(onTogglePlay)
    val onExitRef = rememberUpdatedState(onExit)

    val density = androidx.compose.ui.platform.LocalDensity.current
    val scope = rememberCoroutineScope()

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val viewWdp = viewportSize.width / density.density
    val viewHdp = viewportSize.height / density.density

    val cam = remember(sessionKey) { mutableStateOf(WallPoint.Zero) }
    var camAnimJob by remember { mutableStateOf<Job?>(null) }

    var grownPos by remember(sessionKey) { mutableStateOf<TilePos?>(null) }
    var focusedPos by remember(sessionKey) { mutableStateOf<TilePos?>(null) }
    var initialized by remember(sessionKey) { mutableStateOf(false) }
    var wallFocused by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }

    val tilesRef = remember { mutableStateOf<List<WallTile>>(emptyList()) }

    // 注意：LaunchedEffect 的协程可能在首帧布局之后才真正开始跑，此时 viewportSize 已经更新，
    // 但组合期算出来的 viewWdp/viewHdp 还是初始的 0。所有回调/协程里都从 State 现算。
    fun viewWidthDp(): Float = viewportSize.width / density.density
    fun viewHeightDp(): Float = viewportSize.height / density.density

    fun songAtPos(pos: TilePos): Int = songAt(pos.bx, pos.by, pos.slot, songsRef.value.size)

    // 切到另一面墙：先把当前这面记下来当「正面」，再换数据；
    // 卡片按 flipTick 播翻面动画，镜头和焦点位置一律不动。
    fun toggleWall() {
        val nextIsGuess = !wallIsGuess
        val next = if (nextIsGuess) guessRef.value else dailyRef.value
        if (next.isEmpty()) {
            // 那一面还没数据：先去要，不翻面（空墙没法翻）
            if (nextIsGuess) onNeedMoreGuessRef.value()
            return
        }
        prevSongs = songsRef.value
        flipKeys = tilesRef.value.mapTo(HashSet()) { it.posKey }
        flipTick++
        followSkipFlip = flipTick
        wallIsGuess = nextIsGuess
        interactionTick++
    }

    // 翻面播完就把名单清掉：之后拖进视口的卡片不该再翻一次
    LaunchedEffect(flipTick) {
        if (flipTick == 0) return@LaunchedEffect
        delay(1100)
        flipKeys = emptySet()
    }

    // 切到猜你喜欢后，歌不够就再要一批（串行多轮，不并发）
    LaunchedEffect(wallIsGuess) {
        if (wallIsGuess && guessSongs.size < 60) onNeedMoreGuessRef.value()
    }

    fun animateCamTo(target: WallPoint, baseMs: Int = 420) {
        camAnimJob?.cancel()
        camAnimJob = scope.launch {
            val start = cam.value
            val dist = hypot(target.x - start.x, target.y - start.y)
            if (dist < 0.75f) {
                cam.value = target
                return@launch
            }
            val ms = (baseMs * (0.55f + 0.45f * (dist / 720f).coerceAtMost(1.7f)))
                .toInt().coerceIn(180, 780)
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = ms, easing = FastOutSlowInEasing),
            ) { value, _ ->
                cam.value = WallPoint(
                    start.x + (target.x - start.x) * value,
                    start.y + (target.y - start.y) * value,
                )
            }
        }
    }

    fun reveal(pos: TilePos) {
        val vw = viewWidthDp()
        val vh = viewHeightDp()
        if (vw <= 0f || vh <= 0f) return
        val r = displayRectFor(pos, grownPos)
        val marginX = 110f
        val marginY = 92f
        var tx = cam.value.x
        var ty = cam.value.y
        if (r.x < tx + marginX) tx = r.x - marginX
        else if (r.right > tx + vw - marginX) tx = r.right - vw + marginX
        if (r.y < ty + marginY) ty = r.y - marginY
        else if (r.bottom > ty + vh - marginY) ty = r.bottom - vh + marginY
        if (abs(tx - cam.value.x) > 0.5f || abs(ty - cam.value.y) > 0.5f) {
            animateCamTo(WallPoint(tx, ty), 360)
        }
    }

    fun centerOn(pos: TilePos) {
        val vw = viewWidthDp()
        val vh = viewHeightDp()
        if (vw <= 0f || vh <= 0f) return
        val r = displayRectFor(pos, pos)
        animateCamTo(WallPoint(r.centerX - vw / 2f, r.centerY - vh / 2f), 420)
    }

    fun activate(pos: TilePos) {
        interactionTick++
        focusedPos = pos
        val cur = songsRef.value
        val idx = songAtPos(pos)
        if (idx < 0 || idx >= cur.size) return
        if (idx == currentIndexRef.value) {
            if (grownPos != pos) {
                grownPos = pos
                centerOn(pos)
            }
            onToggleRef.value()
        } else {
            grownPos = pos
            centerOn(pos)
            onPlayRef.value(cur[idx], cur, idx)
        }
    }

    fun moveFocus(dx: Int, dy: Int) {
        if (!initialized) return
        interactionTick++
        val vw = viewWidthDp()
        val vh = viewHeightDp()
        var cur = focusedPos ?: grownPos ?: return
        // 拖动/甩动后焦点可能已经滚出屏幕：先用视口中心附近的格子接上，避免按方向键时镜头猛地跳回去
        if (vw > 0f && vh > 0f) {
            val check = displayRectFor(cur, grownPos)
            val onScreen = check.right > cam.value.x && check.x < cam.value.x + vw &&
                check.bottom > cam.value.y && check.y < cam.value.y + vh
            if (!onScreen) {
                val cx = cam.value.x + vw / 2f
                val cy = cam.value.y + vh / 2f
                val near = tilesRef.value.minByOrNull { t ->
                    hypot(t.rect.centerX - cx, t.rect.centerY - cy)
                }
                if (near != null) {
                    cur = near.pos
                    focusedPos = cur
                }
            }
        }
        val curRect = displayRectFor(cur, grownPos)
        var best: TilePos? = null
        var bestScore = Float.MAX_VALUE

        for (radius in 1..3) {
            for (by in (cur.by - radius)..(cur.by + radius)) {
                for (bx in (cur.bx - radius)..(cur.bx + radius)) {
                    val rects = blockRects(bx, by, grownPos)
                    for (s in rects.indices) {
                        val pos = TilePos(bx, by, s)
                        if (pos == cur) continue
                        val r = worldRect(bx, by, rects[s])
                        val cdx = r.centerX - curRect.centerX
                        val cdy = r.centerY - curRect.centerY
                        val primary = cdx * dx + cdy * dy
                        if (primary <= 6f) continue
                        val perp = abs(cdx * dy - cdy * dx)
                        val overlap = if (dx != 0) {
                            overlapLength(r.y, r.bottom, curRect.y, curRect.bottom)
                        } else {
                            overlapLength(r.x, r.right, curRect.x, curRect.right)
                        }
                        val gap = if (dx != 0) {
                            if (dx > 0) r.x - curRect.right else curRect.x - r.right
                        } else {
                            if (dy > 0) r.y - curRect.bottom else curRect.y - r.bottom
                        }
                        val score = primary + perp * 2.2f - overlap * 0.55f + max(0f, gap) * 0.65f
                        if (score < bestScore) {
                            bestScore = score
                            best = pos
                        }
                    }
                }
            }
            if (best != null) break
        }

        if (best != null) {
            focusedPos = best
            reveal(best)
        }
    }

    fun handleKey(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        return when (e.key) {
            Key.DirectionLeft -> {
                moveFocus(-1, 0)
                true
            }
            Key.DirectionRight -> {
                moveFocus(1, 0)
                true
            }
            Key.DirectionUp -> {
                moveFocus(0, -1)
                true
            }
            Key.DirectionDown -> {
                moveFocus(0, 1)
                true
            }
            Key.DirectionCenter, Key.Enter -> {
                val pos = focusedPos ?: grownPos
                if (pos != null) {
                    activate(pos)
                    true
                } else false
            }
            Key.Menu -> {
                // 菜单键只做页内动作：在两面墙之间切换。退出统一走返回键。
                // 长按（系统 repeat 事件）不拦，留给系统，部分电视 ROM 用长按菜单键呼语音。
                if (e.nativeKeyEvent.repeatCount == 0) {
                    toggleWall()
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

    // 按键回调同样走 ref，避免长生命周期闭包拿到旧的 handleKey
    val handleKeyRef = rememberUpdatedState<(androidx.compose.ui.input.key.KeyEvent) -> Boolean> { e -> handleKey(e) }

    fun startFling(contentVelocity: WallPoint) {
        val v0 = WallPoint(-contentVelocity.x, -contentVelocity.y)
        camAnimJob?.cancel()
        camAnimJob = scope.launch {
            var vel = v0
            var last = withFrameNanos { it }
            while (isActive && vel.length() > 16f) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                last = now
                cam.value = cam.value + vel * dt
                val decay = exp(-3.4f * dt)
                vel = WallPoint(vel.x * decay, vel.y * decay)
            }
        }
    }

    // 首次拿到视口尺寸后，把当前在播（或日推第 1 首）放到屏幕中央并展开成大卡
    LaunchedEffect(songsKey, viewportSize) {
        val vw = viewWidthDp()
        val vh = viewHeightDp()
        if (!initialized && vw > 0f && vh > 0f && songs.isNotEmpty()) {
            val startIdx = currentIndex.takeIf { it in songs.indices } ?: 0
            val pos = findPosForSong(startIdx, BLOCK_W_DP / 2f, BLOCK_H_DP / 2f, songs.size)
            if (pos != null) {
                grownPos = pos
                focusedPos = pos
                val gr = displayRectFor(pos, pos)
                cam.value = WallPoint(gr.centerX - vw / 2f, gr.centerY - vh / 2f)
                initialized = true
            }
        }
    }

    // 外部切歌（下一首、从别处点播）如果切到日推里的歌，把大卡和镜头跟过去
    // 墙面切换带来的 currentIndex 变化不算（那时候镜头必须原地不动），用 followSkipFlip 挡一次
    LaunchedEffect(currentIndex, initialized, flipTick) {
        if (flipTick != 0 && followSkipFlip == flipTick) {
            followSkipFlip = -1
            return@LaunchedEffect
        }
        if (!initialized || currentIndex !in songs.indices) return@LaunchedEffect
        val g = grownPos
        if (g != null && songAtPos(g) == currentIndex) return@LaunchedEffect
        val cx = cam.value.x + viewWidthDp() / 2f
        val cy = cam.value.y + viewHeightDp() / 2f
        val target = findPosForSong(currentIndex, cx, cy, songs.size, radius = 3)
        if (target != null) {
            grownPos = target
            focusedPos = target
            centerOn(target)
        }
    }

    // 冷启动第一屏主动拿一次焦点
    LaunchedEffect(initialized) {
        if (initialized) {
            delay(140)
            runCatching { restoreFocus.requestFocus() }
        }
    }

    // 空闲 9 秒后墙面缓慢漂移一小段（最多约 2.5 格），制造“活的墙”
    LaunchedEffect(interactionTick, initialized, wallFocused, viewportSize) {
        if (!initialized || !wallFocused || viewWidthDp() <= 0f) return@LaunchedEffect
        delay(9_000)
        var last = withFrameNanos { it }
        var moved = 0f
        while (isActive && moved < 230f) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            last = now
            val step = WallPoint(11f * dt, 4.5f * dt)
            cam.value = cam.value + step
            moved += step.length()
        }
    }

    BackHandler(enabled = wallFocused) {
        onExitRef.value()
    }

    val blockRange by remember(viewWdp, viewHdp) {
        derivedStateOf {
            if (viewWdp <= 0f || viewHdp <= 0f) null
            else visibleBlockRange(cam.value, viewWdp, viewHdp)
        }
    }
    val tiles = remember(blockRange, songsKey, grownPos, focusedPos, wallFocused, currentIndex) {
        val range = blockRange
        if (range == null) emptyList() else buildTiles(
            range = range,
            songCount = songs.size,
            grownPos = grownPos,
            focusedPos = focusedPos,
            focusedActive = wallFocused,
            currentIndex = currentIndex,
        )
    }
    tilesRef.value = tiles
    // 镜头每帧都在动，墙面的 content lambda 一旦读到 cam.value 就会整面墙重组；
    // 翻页错峰只在切换那一刻需要镜头位置，这里快照一次就够。
    val camSnap = remember(flipTick) { cam.value }
    // 播放进度同理：包成 State 交给卡片自己读，墙面本身不跟着进度每秒重组一次。
    val positionState = rememberUpdatedState(positionMs)
    val durationState = rememberUpdatedState(durationMs)

    val measurePolicy = remember {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<androidx.compose.ui.layout.Measurable>,
                constraints: Constraints,
            ): androidx.compose.ui.layout.MeasureResult {
                val d = density.density
                val placeables = ArrayList<androidx.compose.ui.layout.Placeable>(measurables.size)
                val refs = ArrayList<WallTile>(measurables.size)
                for (m in measurables) {
                    val t = m.layoutId as? WallTile ?: continue
                    val w = max(1, (t.rect.w * d).roundToInt())
                    val h = max(1, (t.rect.h * d).roundToInt())
                    placeables += m.measure(Constraints.fixed(w, h))
                    refs += t
                }
                return layout(constraints.maxWidth, constraints.maxHeight) {
                    val c = cam.value
                    val cx = (c.x * d).roundToInt()
                    val cy = (c.y * d).roundToInt()
                    for (i in placeables.indices) {
                        val t = refs[i]
                        val x = (t.rect.x * d).roundToInt() - cx
                        val y = (t.rect.y * d).roundToInt() - cy
                        val z = when {
                            t.isGrown -> 3f
                            t.isFocused -> 2f
                            else -> 0f
                        }
                        placeables[i].placeWithLayer(x, y, z)
                    }
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1322), Color(0xFF05070C))))
            .onSizeChanged { viewportSize = it }
            .pointerInput(sessionKey) {
                awaitEachGesture {
                    // requireUnconsumed = true：左上角切换按钮先把按下消费掉，墙面就不会把点按钮当成点卡片
                    val down = awaitFirstDown(requireUnconsumed = true)
                    interactionTick++
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var lastPos = down.position
                    var dragging = false
                    val pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        val totalDx = change.position.x - down.position.x
                        val totalDy = change.position.y - down.position.y
                        if (!dragging && hypot(totalDx, totalDy) > viewConfiguration.touchSlop) {
                            dragging = true
                        }
                        if (dragging) {
                            val dx = (change.position.x - lastPos.x) / density.density
                            val dy = (change.position.y - lastPos.y) / density.density
                            camAnimJob?.cancel()
                            cam.value = WallPoint(cam.value.x - dx, cam.value.y - dy)
                            interactionTick++
                            change.consume()
                        }
                        lastPos = change.position
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!change.pressed) break
                    }
                    if (dragging) {
                        val v = tracker.calculateVelocity()
                        val contentV = WallPoint(v.x / density.density, v.y / density.density)
                        if (contentV.length() > 260f) startFling(contentV)
                    } else {
                        val worldX = cam.value.x + down.position.x / density.density
                        val worldY = cam.value.y + down.position.y / density.density
                        val list = tilesRef.value
                        val hit = list.lastOrNull { it.isGrown && it.rect.contains(worldX, worldY) }
                            ?: list.firstOrNull { !it.isGrown && it.rect.contains(worldX, worldY) }
                        if (hit != null) {
                            interactionTick++
                            runCatching { restoreFocus.requestFocus() }
                            activate(hit.pos)
                        }
                    }
                }
            }
            .focusRequester(restoreFocus)
            .onPreviewKeyEvent { handleKeyRef.value(it) }
            .onFocusChanged { wallFocused = it.isFocused }
            .focusable(),
    ) {
        Layout(
            content = {
                for (tile in tiles) {
                    val song = songs.getOrNull(tile.songIndex) ?: continue
                    // 只有切换那一刻就在屏幕上的卡片才翻面；正面是上一面墙在同一位置的那首歌
                    val flipping = tile.posKey in flipKeys
                    val oldSong = if (flipping) {
                        prevSongs.getOrNull(songAt(tile.pos.bx, tile.pos.by, tile.pos.slot, prevSongs.size))
                    } else {
                        null
                    }
                    val cx = camSnap.x + viewWidthDp() / 2f
                    val cy = camSnap.y + viewHeightDp() / 2f
                    val staggerMs = ((hypot(tile.rect.centerX - cx, tile.rect.centerY - cy) / 640f)
                        .coerceIn(0f, 1f) * 150f).toInt()
                    key(tile.posKey) {
                        FlipTile(
                            tile = tile,
                            newSong = song,
                            oldSong = oldSong,
                            flipping = flipping,
                            flipTick = flipTick,
                            staggerMs = staggerMs,
                            wallLabel = wallLabel,
                            total = songs.size,
                            isPlaying = isPlaying,
                            positionMsState = if (tile.isGrown && tile.isCurrent) positionState else null,
                            durationMsState = if (tile.isGrown && tile.isCurrent) durationState else null,
                            modifier = Modifier.layoutId(tile),
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
            measurePolicy = measurePolicy,
        )

        // 顶部淡淡的渐隐，托住左上角的切换按钮
        Box(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xCC04070D), Color(0x5504070D), Color.Transparent),
                    ),
                ),
        )
        // 左上角切换按钮：白色半透明磨砂玻璃（和主页胶囊同一套）。
        // 故意不参与焦点系统（用 pointerInput 而不是 clickable），遥控器方向键永远到不了它，
        // 这样无界墙面的焦点不会被吸走；遥控器用菜单键切换，触屏/鼠标直接点。
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 96.dp, top = 14.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x4DFFFFFF), Color(0x33FFFFFF), Color(0x1FFFFFFF)),
                    ),
                )
                .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(50))
                .pointerInput(sessionKey) {
                    awaitEachGesture {
                        // 先把按下消费掉，墙面才不会把点按钮当成点卡片（否则会顺带播起当前那首）
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var change = down
                        while (change.pressed) {
                            val event = awaitPointerEvent()
                            change = event.changes.firstOrNull { it.id == down.id } ?: break
                        }
                        toggleWall()
                    }
                }
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (wallIsGuess) Color(0xFFFF8A3D) else Aqua),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                wallLabel,
                color = Color(0xE6FFFFFF),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
            )
            Text(
                if (wallIsGuess) "  ${songs.size} 首" else "  $todayLabel · ${songs.size} 首",
                color = Color(0x99FFFFFF),
                fontSize = 10.sp,
            )
            Spacer(Modifier.width(9.dp))
            Icon(
                imageVector = Icons.Filled.SwapHoriz,
                contentDescription = "切换墙面",
                tint = Color(0xCCFFFFFF),
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                "菜单键 / 点按切换",
                color = Color(0x8AFFFFFF),
                fontSize = 9.5.sp,
            )
        }

        Text(
            "方向键移动 · OK 播放/暂停 · 菜单键切换墙面 · 返回键回到左侧导航",
            color = Color(0x80FFFFFF),
            fontSize = 10.sp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 10.dp),
        )
    }
}

/**
 * 墙面切换时的翻面卡片：正面是上一面墙的那首歌，背面是新墙的那首，
 * 原地绕 Y 轴翻 180°，像一张真的 3D 卡片。离屏幕中心越远起翻越晚（staggerMs）。
 *
 * 两个坑：
 * 1. 进度必须按 flipTick 重新创建（remember(flipTick)），初始就是 0 —— 否则切换那一帧
 *    进度还是上一轮的 1，会先直接闪成新封面再开始翻。
 * 2. 只有 flipping 的卡片才翻；拖动时新滚进视口的卡片 flipping = false，直接显示新歌。
 */
@Composable
private fun FlipTile(
    tile: WallTile,
    newSong: Song,
    oldSong: Song?,
    flipping: Boolean,
    flipTick: Int,
    staggerMs: Int,
    wallLabel: String,
    total: Int,
    isPlaying: Boolean,
    positionMsState: State<Long>?,
    durationMsState: State<Long>?,
    modifier: Modifier = Modifier,
) {
    // 播放进度按 State 传进来、在这里读：否则墙面的 content lambda 每秒都会整面墙重组一次。
    val positionMs = positionMsState?.value ?: 0L
    val durationMs = durationMsState?.value ?: 0L
    val progress = remember(flipTick) { Animatable(0f) }
    LaunchedEffect(flipTick) {
        // 流畅模式：不做翻面，直接换面。电视上几十张卡同时挂 3D 图层会整屏掉帧，
        // 而这个翻面只是装饰，直接换封面不影响理解当前是哪一面墙。
        if (!flipping || oldSong == null || AppTheme.reducedMotion) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        delay(staggerMs.toLong())
        progress.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
    }
    val p = progress.value
    val showBack = p >= 0.5f
    // 只有正在翻面的卡片才挂 3D 图层：每张卡都挂 graphicsLayer 会在电视上多出几十个离屏图层，
    // 绘制命令提交直接被拖到 100ms+（实测日推墙 100% 掉帧）。
    val turning = flipping && oldSong != null && p < 1f
    Box(
        if (turning) {
            modifier.graphicsLayer {
                rotationY = 180f * p
                cameraDistance = 10f * this.density
            }
        } else {
            modifier
        },
    ) {
        if (showBack) {
            // 背面再转 180° 抵消，内容才是正的
            Box(
                if (turning) {
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationY = 180f }
                } else {
                    Modifier.fillMaxSize()
                },
            ) {
                WallTileContent(
                    tile = tile,
                    song = newSong,
                    wallLabel = wallLabel,
                    total = total,
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    durationMs = durationMs,
                )
            }
        } else {
            WallTileContent(
                tile = tile,
                song = oldSong ?: newSong,
                wallLabel = wallLabel,
                total = total,
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 墙面几何（12×8 格一块，一块 11 个大小不一的封面位，四向循环）
// ---------------------------------------------------------------------------

private const val BLOCK_W = 12
private const val BLOCK_H = 8
private const val PITCH_DP = 82f
private const val GAP_DP = 5f
private const val BLOCK_W_DP = BLOCK_W * PITCH_DP
private const val BLOCK_H_DP = BLOCK_H * PITCH_DP

private data class WallPoint(val x: Float, val y: Float) {
    operator fun plus(o: WallPoint) = WallPoint(x + o.x, y + o.y)
    operator fun times(s: Float) = WallPoint(x * s, y * s)
    fun length() = hypot(x, y)
    companion object {
        val Zero = WallPoint(0f, 0f)
    }
}

private data class CellRect(val x: Int, val y: Int, val w: Int, val h: Int)

private data class WRect(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    val centerX: Float get() = x + w / 2f
    val centerY: Float get() = y + h / 2f
    fun contains(px: Float, py: Float): Boolean =
        px in x..right && py in y..bottom
}

private data class TilePos(val bx: Int, val by: Int, val slot: Int) {
    val key: String get() = "${bx}_${by}_$slot"
}

private data class BlockRange(val bx0: Int, val bx1: Int, val by0: Int, val by1: Int)

private data class WallTile(
    val pos: TilePos,
    val songIndex: Int,
    val rect: WRect,
    val cells: CellRect,
    val isGrown: Boolean,
    val isFocused: Boolean,
    val isCurrent: Boolean,
    val posKey: String,
)

/** 12×8 格铺满的一块模板（按阅读顺序排好）。 */
private val TEMPLATE: List<CellRect> = listOf(
    CellRect(0, 0, 4, 4),
    CellRect(4, 0, 3, 3),
    CellRect(7, 0, 5, 2),
    CellRect(7, 2, 2, 3),
    CellRect(9, 2, 3, 3),
    CellRect(4, 3, 3, 2),
    CellRect(0, 4, 4, 2),
    CellRect(4, 5, 3, 3),
    CellRect(7, 5, 2, 3),
    CellRect(9, 5, 3, 3),
    CellRect(0, 6, 4, 2),
).sortedWith(compareBy({ it.y }, { it.x }))

private val SLOTS = TEMPLATE.size

/**
 * 放大重排表（离线由本工程自己的回溯铺砖求解器生成）：
 * 某一格放大到 6×6 后，剩下 60 个格子被块内其余 10 个位严丝合缝铺满，
 * 不遮、不抠、不留空。键是「块镜像 0..3 × 原位 0..10」，每个数一位 13 进制，
 * 按位顺序排开 11 个矩形 (x,y,w,h)，共 44 位。
 */
private val REFLOW_PACKED: Array<String> = arrayOf(
    "00666032903262329232643236326632943296320632", "00232066a0238323a323802303233632663296320632", "002320234066a023a323232303233632663296320632", "00232023a0234066a323232303233632663296320632",
    "00232023a023a3234066232303233632663296320632", "00238023a0238323a323206603233632663296320632", "62326032903294329232643200663632663296320632", "0032303290328223a2236032022322668523a5230523",
    "0032303290326032a2232223022325234266a5230523", "0032303290326032a223222302232523a52342660523", "00326032903262329232643230326632943296320266", "60663032003232320232343266323632043206329632",
    "a02340660023232303232023a3236632363206329632", "a02380232066002303238323a3236632363206329632", "a02380230023206603238323a3236632363206329632", "a02380230023032320668323a3236632363206329632",
    "a02320230023232303234066a3236632363206329632", "32323032003204320232343260666632363206329632", "903260320032222302233032a223426625230523a523", "903260320032303202238223a223852322660523a523",
    "903260320032303202238223a223852305232266a523", "90323032003232320232343260323632043206326266", "02666632963264329432623230326032923290320032", "05232266a5238223a223852302233032603290320032",
    "052325234266a523a223222302233032603290320032", "05232523a5234266a223222302233032603290320032", "05232523a523a2234266222302233032603290320032", "05238523a5238223a223226602233032603290320032",
    "64326632963292329432623202663032603290320032", "0632363296328323a3236632032320668023a0230023", "0632363296326632a3232323032320234066a0230023", "0632363296326632a323232303232023a02340660023",
    "06326632963264329432623236326032923290320066", "62663632063234320432323260323032023200329032", "a52342660523222302232523a2236032303200329032", "a52385232266052302238223a2236032303200329032",
    "a52385230523226602238223a2236032303200329032", "a52385230523022322668223a2236032303200329032", "a52325230523222302234266a2236032303200329032", "34323632063202320432323262666032303200329032",
    "963266320632232303233632a323406620230023a023", "963266320632363203238323a323802320660023a023", "963266320632363203238323a323802300232066a023", "96323632063234320432323266323032023200326066",
)

private val REFLOW_RECTS: Array<List<CellRect>> by lazy {
    Array(4 * SLOTS) { i ->
        val s = REFLOW_PACKED[i]
        List(SLOTS) { k ->
            val o = k * 4
            CellRect(
                x = s[o].digitToInt(13),
                y = s[o + 1].digitToInt(13),
                w = s[o + 2].digitToInt(13),
                h = s[o + 3].digitToInt(13),
            )
        }
    }
}

private fun blockHash(bx: Int, by: Int): Int {
    var h = bx * 374761393 + by * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return h xor (h ushr 16)
}

private fun baseBlockRects(bx: Int, by: Int): List<CellRect> {
    val h = blockHash(bx, by)
    val mirrorX = (h and 1) != 0
    val mirrorY = (h and 2) != 0
    return TEMPLATE.map { r ->
        CellRect(
            x = if (mirrorX) BLOCK_W - (r.x + r.w) else r.x,
            y = if (mirrorY) BLOCK_H - (r.y + r.h) else r.y,
            w = r.w,
            h = r.h,
        )
    }
}

/** 某块此刻的 11 个格子位：放大格所在块换成重排布局（其余 10 格恰好填满剩下的 60 格），其他块用原模板。 */
private fun blockRects(bx: Int, by: Int, grownPos: TilePos? = null): List<CellRect> {
    if (grownPos != null && grownPos.bx == bx && grownPos.by == by) {
        val mirror = blockHash(bx, by) and 3
        return REFLOW_RECTS[mirror * SLOTS + grownPos.slot]
    }
    return baseBlockRects(bx, by)
}

private fun songAt(bx: Int, by: Int, slot: Int, n: Int): Int {
    if (n <= 0) return -1
    val base = Math.floorMod(bx * 5 + by * 11, n)
    return Math.floorMod(base + slot, n)
}

private fun worldRect(bx: Int, by: Int, r: CellRect): WRect = WRect(
    x = (bx * BLOCK_W + r.x) * PITCH_DP,
    y = (by * BLOCK_H + r.y) * PITCH_DP,
    w = r.w * PITCH_DP - GAP_DP,
    h = r.h * PITCH_DP - GAP_DP,
)

/** 某格此刻在墙面上的矩形：放大格取重排后的 6×6 位置，同块其余格也按重排后的位置排。 */
private fun displayRectFor(pos: TilePos, grownPos: TilePos?): WRect {
    val rects = blockRects(pos.bx, pos.by, grownPos)
    return worldRect(pos.bx, pos.by, rects[pos.slot])
}

private fun visibleBlockRange(cam: WallPoint, viewW: Float, viewH: Float): BlockRange {
    val margin = PITCH_DP * 0.9f
    return BlockRange(
        bx0 = floor((cam.x - margin) / BLOCK_W_DP).toInt(),
        bx1 = floor((cam.x + viewW + margin) / BLOCK_W_DP).toInt(),
        by0 = floor((cam.y - margin) / BLOCK_H_DP).toInt(),
        by1 = floor((cam.y + viewH + margin) / BLOCK_H_DP).toInt(),
    )
}

private fun buildTiles(
    range: BlockRange,
    songCount: Int,
    grownPos: TilePos?,
    focusedPos: TilePos?,
    focusedActive: Boolean,
    currentIndex: Int,
): List<WallTile> {
    if (songCount <= 0) return emptyList()
    val out = ArrayList<WallTile>(48)
    for (by in range.by0..range.by1) {
        for (bx in range.bx0..range.bx1) {
            val rects = blockRects(bx, by, grownPos)
            for (s in rects.indices) {
                val songIdx = songAt(bx, by, s, songCount)
                if (songIdx < 0) continue
                val pos = TilePos(bx, by, s)
                val isGrown = pos == grownPos
                val rect = worldRect(bx, by, rects[s])
                out += WallTile(
                    pos = pos,
                    songIndex = songIdx,
                    rect = rect,
                    cells = rects[s],
                    isGrown = isGrown,
                    isFocused = focusedActive && pos == focusedPos,
                    isCurrent = songIdx == currentIndex,
                    posKey = pos.key,
                )
            }
        }
    }
    return out
}

private fun findPosForSong(
    target: Int,
    cx: Float,
    cy: Float,
    songCount: Int,
    radius: Int = 3,
): TilePos? {
    if (songCount <= 0) return null
    val cbx = floor(cx / BLOCK_W_DP).toInt()
    val cby = floor(cy / BLOCK_H_DP).toInt()
    var best: TilePos? = null
    var bestDist = Float.MAX_VALUE
    for (by in (cby - radius)..(cby + radius)) {
        for (bx in (cbx - radius)..(cbx + radius)) {
            val rects = blockRects(bx, by)
            for (s in rects.indices) {
                if (songAt(bx, by, s, songCount) != target) continue
                val r = worldRect(bx, by, rects[s])
                val d = hypot(r.centerX - cx, r.centerY - cy)
                if (d < bestDist) {
                    bestDist = d
                    best = TilePos(bx, by, s)
                }
            }
        }
    }
    return best
}

private fun overlapLength(a1: Float, a2: Float, b1: Float, b2: Float): Float =
    max(0f, min(a2, b2) - max(a1, b1))

// ---------------------------------------------------------------------------
// 格子 UI
// ---------------------------------------------------------------------------

@Composable
private fun WallTileContent(
    tile: WallTile,
    song: Song,
    wallLabel: String,
    total: Int,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    // 海报墙的封面全部使用直角，不做圆角
    val shape = RectangleShape
    val cover = song.coverLarge ?: song.coverSmall
    val palette = remember(song.title) {
        val palettes = listOf(
            listOf(Color(0xFF2447D8), Color(0xFF7C5CFF)),
            listOf(Color(0xFF0F5C8C), Color(0xFF31C3D9)),
            listOf(Color(0xFF39296B), Color(0xFFB05CFF)),
            listOf(Color(0xFF104C6B), Color(0xFF36D6A4)),
            listOf(Color(0xFF6A2E55), Color(0xFFFF8FA3)),
            listOf(Color(0xFF26364F), Color(0xFF101A2E)),
        )
        palettes[(song.title.hashCode() and 0x7fffffff) % palettes.size]
    }

    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(palette)),
    ) {
        if (!cover.isNullOrBlank()) {
            AsyncImage(
                model = cover,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = song.title.take(1),
                    color = Color.White.copy(alpha = 0.28f),
                    fontSize = if (tile.isGrown) 120.sp else 42.sp,
                    fontWeight = FontWeight.Black,
                )
            }
        }

        if (tile.isGrown) {
            GrownPosterContent(
                tile = tile,
                song = song,
                wallLabel = wallLabel,
                total = total,
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
            )
        } else {
            SmallPosterContent(tile = tile, song = song)
        }

        // 当前在播的小格：金色描边；大卡也有自己的装饰边框
        if (tile.isCurrent && !tile.isGrown) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(2.dp, Color(0xCCFFC857), shape),
            )
        }
        // 焦点白/青描边，最后一个画，保证压在封面上
        if (tile.isFocused) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(
                        width = if (tile.isGrown) 4.dp else 3.dp,
                        color = Color(0xFF8FE9FF),
                        shape = shape,
                    ),
            )
        }
    }
}

@Composable
private fun SmallPosterContent(tile: WallTile, song: Song) {
    val widthDp = tile.rect.w
    val titleSp = when {
        widthDp >= 310f -> 18f
        widthDp >= 230f -> 15f
        widthDp >= 170f -> 12.5f
        else -> 11f
    }
    val artistSp = if (widthDp >= 230f) 10.5f else 9f
    val tallEnough = tile.rect.h >= 220f

    Box(Modifier.fillMaxSize()) {
        // 底部压暗，保证字能看清
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.42f to Color(0x1A000000),
                        0.72f to Color(0x99000000),
                        1f to Color(0xE6000000),
                    ),
                ),
        )
        // 序号角标
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(7.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0x8C000000))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = (tile.songIndex + 1).toString().padStart(2, '0'),
                color = if (tile.isCurrent) Color(0xFFFFD27A) else Color(0xE6FFFFFF),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = titleSp.sp,
                lineHeight = (titleSp * 1.16f).sp,
                fontWeight = FontWeight.Bold,
                maxLines = if (tallEnough) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = song.artist,
                color = Color(0xCCFFFFFF),
                fontSize = artistSp.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun GrownPosterContent(
    tile: WallTile,
    song: Song,
    wallLabel: String,
    total: Int,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
) {
    val current = tile.isCurrent
    val progress = if (durationMs > 0) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x26000000),
                        0.38f to Color(0x33000000),
                        0.68f to Color(0xCC000000),
                        1f to Color(0xF5000000),
                    ),
                ),
        )

        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x99000000))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (current) Color(0xFFFFC857) else Aqua),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when {
                        !current -> wallLabel
                        isPlaying -> "正在播放"
                        else -> "已暂停"
                    },
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                )
            }
            Text(
                text = "${(tile.songIndex + 1).toString().padStart(2, '0')} / $total",
                color = Color(0xCCFFFFFF),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x80000000))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 20.dp),
        ) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = 27.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = song.artist,
                color = Color(0xD9FFFFFF),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(15.dp))

            if (current) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x3DFFFFFF)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Aqua, Color(0xFFFFC857)),
                                ),
                            ),
                    )
                }
                Spacer(Modifier.height(7.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatDuration(positionMs),
                        color = Color(0xCCFFFFFF),
                        fontSize = 10.sp,
                    )
                    Text(
                        text = if (isPlaying) "OK 暂停" else "OK 继续",
                        color = Color(0x99FFFFFF),
                        fontSize = 10.sp,
                    )
                    Text(
                        text = formatDuration(if (durationMs > 0) durationMs else song.durationMs),
                        color = Color(0xCCFFFFFF),
                        fontSize = 10.sp,
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Aqua),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Color(0xFF06121E),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = "按 OK 播放",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 大卡常态边框：在播金色，未播半透明白
        Box(
            Modifier
                .matchParentSize()
                .border(
                    2.dp,
                    if (current) Color(0xCCFFC857) else Color(0x55FFFFFF),
                    RectangleShape,
                ),
        )
    }
}