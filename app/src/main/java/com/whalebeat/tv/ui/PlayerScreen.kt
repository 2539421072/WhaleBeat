package com.whalebeat.tv.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.whalebeat.tv.data.LyricLine
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.PlayerManager
import com.whalebeat.tv.player.PlayerUiState
import com.whalebeat.tv.player.RepeatMode
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.Glyph
import com.whalebeat.tv.ui.components.GlyphShape
import com.whalebeat.tv.ui.components.STROKE_ACTION
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.WhaleMark
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.motionSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The player page is a cinema surface: it stays dark regardless of the app
 * skin, because the whole design is "colour of the album art behind white
 * lyrics" and any light scrim strong enough to carry dark text turns the
 * artwork into a blank page. Flip [FORCE_DARK] to false only together with a
 * light counterpart for the P* palette below.
 */
private const val FORCE_DARK = true

private val PBright = Color(0xFFFDFDFD)
private val PSub = Color(0xFFD6D6D6)
private val PMuted = Color(0xFFA8A8A8)
private val PFaint = Color(0xFF747474)
private val PLine = Color(0x24FFFFFF)
private val PHeart = Color(0xFFFF8A8A)

/** Width of the album/transport column contents inside the 42% left half. */
private val LEFT_INNER_WIDTH = 292.dp

/** 播放队列抽屉的宽度：约一屏的三分之一，够一列歌名，又不会盖掉歌词。 */
private val QUEUE_WIDTH = 430.dp

/** Elapsed/remaining labels: unlike [formatDuration], 0 reads as 0:00, not --:--. */
private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

/**
 * "正在播放" — the ambient lyrics page.
 *
 * Layout follows the reference capture: a blurred album backdrop, a white-
 * framed cover, a title row with the like/queue discs on its right, a hairline
 * seek bar with the elapsed/remaining pair underneath, a flat transport row
 * (shuffle / prev / play / next / repeat) and a hairline volume bar. Lyrics sit
 * on the right, left-aligned, with only the sung line bright.
 *
 * The backdrop is not a live blur: the cover is downsampled, box-blurred and
 * brightened once per track (see [bakeBackdrop]), then stretched over the page
 * as a single textured quad.
 */
@Composable
fun PlayerScreen(
    playerManager: PlayerManager,
    onClose: () -> Unit,
    onToggleFavorite: (Song) -> Unit,
    isFavorite: (Song) -> Boolean,
    onSearchAlternative: (Song) -> Unit,
    favNote: String? = null,
) {
    val state by playerManager.state.collectAsState()
    val song = state.current ?: return

    val backdrop by rememberBlurredCover(song.coverLarge, AppTheme.lyricBlur)
    val playFocus = remember { FocusRequester() }
    var queueOpen by remember { mutableStateOf(false) }

    LaunchedEffect(song.hash) {
        delay(150)
        runCatching { playFocus.requestFocus() }
    }
    LaunchedEffect(queueOpen) {
        if (!queueOpen) {
            delay(90)
            runCatching { playFocus.requestFocus() }
        }
    }
    BackHandler {
        if (queueOpen) {
            queueOpen = false
        } else {
            onClose()
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF101216))) {
        backdrop?.let { bd ->
            androidx.compose.foundation.Image(
                bitmap = bd.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.07f
                        scaleY = 1.07f
                    },
            )
        }

        // The reference sets no veil at all ("背景不再压暗"), so a dark cover
        // stays exactly as bright as its artwork. Only a white cover earns a
        // scrim, otherwise the lyrics have nothing to sit on.
        val scrim = scrimFor(backdrop?.luma ?: 0f)
        if (scrim > 0f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim)))
        }

        Row(Modifier.fillMaxSize()) {
            NowPlayingLeft(
                modifier = Modifier.weight(0.42f),
                song = song,
                state = state,
                isFav = isFavorite(song),
                playerManager = playerManager,
                playFocus = playFocus,
                onToggleFav = { onToggleFavorite(song) },
                onOpenQueue = { queueOpen = true },
                favNote = favNote,
            )
            LyricsPanel(
                lyrics = state.lyrics,
                positionMs = state.positionMs,
                loading = state.loading,
                onSeek = { playerManager.seekTo(it) },
                modifier = Modifier.weight(0.58f),
            )
        }

        // Ghost back affordance, top-left. It carries a faint dark disc because
        // on a bright cover a bare white arrow disappears into the artwork.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 20.dp, top = 14.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(0x3D101420))
                .border(1.dp, Color(0x2EFFFFFF), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            PlayerControl(
                icon = Icons.Filled.ArrowBack,
                description = "返回",
                iconSize = 17.dp,
            ) { onClose() }
        }

        if (state.loading) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 26.dp, bottom = 16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x66000000))
                    .border(1.dp, PLine, RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("正在加载音频…", color = PMuted, fontSize = 11.sp)
            }
        }

        if (state.paidError) {
            PaidTrackSheet(song = song, onClose = onClose, onSearchAlternative = onSearchAlternative)
        }

        if (queueOpen) {
            AnimatedVisibility(
                visible = true,
                enter = if (AppTheme.reducedMotion) EnterTransition.None else slideInHorizontally(tween(220)) { it } + fadeIn(tween(160)),
                exit = if (AppTheme.reducedMotion) ExitTransition.None else slideOutHorizontally(tween(180)) { it } + fadeOut(tween(140)),
            ) {
                QueueSheet(
                    queue = state.queue,
                    currentIndex = state.index,
                    backdrop = backdrop,
                    onSelect = { index ->
                        state.queue.getOrNull(index)?.let {
                            playerManager.play(it, state.queue, index)
                            queueOpen = false
                        }
                    },
                    onClose = { queueOpen = false },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Left column: art, titles, seek, transport, volume
// ---------------------------------------------------------------------------

@Composable
private fun NowPlayingLeft(
    modifier: Modifier,
    song: Song,
    state: PlayerUiState,
    isFav: Boolean,
    playerManager: PlayerManager,
    playFocus: FocusRequester,
    onToggleFav: () -> Unit,
    onOpenQueue: () -> Unit,
    favNote: String? = null,
) {
    Column(
        modifier
            .fillMaxHeight()
            .padding(top = 52.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // White frame + drop shadow, the one decorative flourish of the page.
        Box(
            Modifier
                .size(LEFT_INNER_WIDTH)
                .shadow(
                    elevation = 24.dp,
                    shape = RoundedCornerShape(10.dp),
                    clip = false,
                    ambientColor = Color(0x59000000),
                    spotColor = Color(0x8C000000),
                )
                .background(Color(0xFFFCFCFC), RoundedCornerShape(10.dp))
                .padding(10.dp),
        ) {
            CoverArt(
                url = song.coverLarge,
                title = song.title,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(3.dp)),
                shape = RoundedCornerShape(3.dp),
                showWatermark = false,
            )
        }

        Spacer(Modifier.height(18.dp))

        Row(
            Modifier.width(LEFT_INNER_WIDTH),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    color = PBright,
                    fontSize = 23.sp,
                    lineHeight = 27.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (song.artist.isNotBlank() || song.album.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        buildString {
                            append(song.artist)
                            if (song.album.isNotBlank()) append(" · ").append(song.album)
                        },
                        color = PBright.copy(alpha = 0.66f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            DiscButton(
                shape = GlyphShape.Heart,
                description = if (isFav) "取消「我喜欢」" else "加入我喜欢",
                tint = if (isFav) PHeart else PBright.copy(alpha = 0.92f),
                filled = isFav,
            ) { onToggleFav() }
            Spacer(Modifier.width(8.dp))
            DiscButton(
                shape = GlyphShape.List,
                description = "播放列表",
            ) { onOpenQueue() }
        }

        if (!favNote.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                favNote,
                color = PBright.copy(alpha = 0.72f),
                fontSize = 10.sp,
            )
        }

        Spacer(Modifier.height(16.dp))

        Column(Modifier.width(LEFT_INNER_WIDTH)) {
            HairlineBar(
                fraction = if (state.durationMs > 0) {
                    (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                },
                onLeft = { playerManager.seekBy(-10_000) },
                onRight = { playerManager.seekBy(10_000) },
                onCenter = { playerManager.togglePlayPause() },
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(
                    clock(state.positionMs),
                    color = PBright.copy(alpha = 0.62f),
                    fontSize = 10.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "-" + clock((state.durationMs - state.positionMs).coerceAtLeast(0)),
                    color = PBright.copy(alpha = 0.62f),
                    fontSize = 10.sp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            Modifier.width(LEFT_INNER_WIDTH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            PlayerControl(
                glyph = GlyphShape.Shuffle,
                description = if (state.shuffle) "关闭随机播放" else "随机播放",
                iconSize = 21.dp,
                active = state.shuffle,
            ) { playerManager.toggleShuffle() }
            PlayerControl(
                glyph = GlyphShape.Prev,
                description = "上一首",
                iconSize = 32.dp,
            ) { playerManager.previous() }
            PlayerControl(
                glyph = if (state.isPlaying) GlyphShape.Pause else GlyphShape.Play,
                description = if (state.isPlaying) "暂停" else "播放",
                iconSize = 37.dp,
                primary = true,
                modifier = Modifier.focusRequester(playFocus),
            ) { playerManager.togglePlayPause() }
            PlayerControl(
                glyph = GlyphShape.Next,
                description = "下一首",
                iconSize = 32.dp,
            ) { playerManager.next() }
            PlayerControl(
                glyph = if (state.repeatMode == RepeatMode.ONE) GlyphShape.RepeatOne else GlyphShape.Repeat,
                description = when (state.repeatMode) {
                    RepeatMode.OFF -> "开启循环"
                    RepeatMode.ALL -> "单曲循环"
                    RepeatMode.ONE -> "关闭循环"
                },
                iconSize = 21.dp,
                active = state.repeatMode != RepeatMode.OFF,
            ) { playerManager.cycleRepeat() }
        }

        Spacer(Modifier.height(16.dp))

        VolumeBlock(width = LEFT_INNER_WIDTH)
    }
}

/**
 * Flat transport glyph: no chip behind it, a hairline ring only while focused.
 * On a TV the ring is the only affordance that tells you where the D-pad is.
 */
@Composable
private fun PlayerControl(
    description: String,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    glyph: GlyphShape? = null,
    icon: ImageVector? = null,
    active: Boolean = false,
    primary: Boolean = false,
    // 白玻璃抽屉（浅色主题）里图标得翻成深色，否则白图标贴在白面板上等于消失。
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ring by animateFloatAsState(if (focused) 1f else 0f, motionSpec(tween(130)), label = "controlRing")
    val box = iconSize + 20.dp
    val base = tint ?: Color.White

    Box(
        modifier
            .size(box)
            .graphicsLayer {
                val s = 1f + ring * 0.06f
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(base.copy(alpha = ring * 0.16f))
            .border(1.5.dp, base.copy(alpha = ring * 0.9f), CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val glyphTint = tint ?: when {
            primary -> PBright
            active -> PBright
            focused -> PBright
            else -> PBright.copy(alpha = 0.88f)
        }
        if (glyph != null) {
            Glyph(shape = glyph, size = iconSize, tint = glyphTint)
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = glyphTint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun DiscButton(
    shape: GlyphShape,
    description: String,
    tint: Color = PBright.copy(alpha = 0.92f),
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (focused) 0.30f else 0.10f))
            .border(
                if (focused) 1.5.dp else 0.dp,
                Color.White.copy(alpha = if (focused) 0.9f else 0f),
                CircleShape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(
            shape = shape,
            size = 15.dp,
            tint = tint,
            strokeWidth = STROKE_ACTION,
            fill = filled,
        )
    }
}

/**
 * The reference draws both sliders as one thick fully-rounded rail with no
 * thumb until it is focused, so this is deliberately not a Material slider:
 * the D-pad does the stepping and the focus plate is the only affordance.
 *
 * Height is derived from the web player: `barThickness 14px` against a 425px
 * panel is 3.3%, which on this 292dp column lands on 9dp.
 */
@Composable
private fun HairlineBar(
    fraction: Float,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onCenter: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val glow by animateFloatAsState(if (focused) 1f else 0f, motionSpec(tween(130)), label = "barGlow")

    Box(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = glow * 0.10f))
            .border(1.5.dp, Color.White.copy(alpha = glow * 0.75f), RoundedCornerShape(50))
            .focusable(interactionSource = interaction)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { onLeft(); true }
                    Key.DirectionRight -> { onRight(); true }
                    Key.DirectionCenter -> { onCenter?.invoke(); onCenter != null }
                    else -> false
                }
            }
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val h = (9.dp.toPx()) * (1f + glow * 0.12f)
            val cy = size.height / 2
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(0f, cy - h / 2),
                size = Size(size.width, h),
                cornerRadius = CornerRadius(h / 2),
            )
            val w = (size.width * fraction.coerceIn(0f, 1f))
            if (w > 0) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, cy - h / 2),
                    size = Size(w.coerceAtLeast(h), h),
                    cornerRadius = CornerRadius(h / 2),
                )
            }
            if (glow > 0f) {
                drawCircle(
                    color = Color.White,
                    radius = h * 0.72f,
                    center = Offset(w.coerceIn(h / 2, size.width - h / 2), cy),
                )
            }
        }
    }
}

@Composable
private fun VolumeBlock(width: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val max = remember { audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1 }
    var level by remember { mutableIntStateOf(audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) }

    fun apply(next: Int) {
        val v = next.coerceIn(0, max)
        level = v
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
    }

    Column(Modifier.width(width)) {
        HairlineBar(
            fraction = level.toFloat() / max,
            onLeft = { apply(level - 1) },
            onRight = { apply(level + 1) },
            onCenter = { apply(if (level == 0) max / 2 else 0) },
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            Text("音量", color = PBright.copy(alpha = 0.62f), fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Text(
                if (level == 0) "静音" else "${(level * 100f / max).toInt()}%",
                color = PBright.copy(alpha = 0.62f),
                fontSize = 10.sp,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Right column: lyrics
// ---------------------------------------------------------------------------

@Composable
private fun LyricsPanel(
    lyrics: List<LyricLine>,
    positionMs: Long,
    loading: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // BoxWithConstraints re-subcomposes on every recomposition, which is why the
    // first cut captured the height through onSizeChanged instead -- but writing
    // that state changed contentPadding while the lazy layout was still measuring
    // and crashed it (ArrayList.remove(-1)). The subcompose cost is the lesser
    // evil until the list is measured against a fixed pad.
    BoxWithConstraints(modifier.fillMaxHeight().padding(top = 44.dp)) {
        if (lyrics.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (loading) "正在加载歌词…" else "纯音乐，请安静聆听",
                        color = PBright.copy(alpha = 0.6f),
                        fontSize = 19.sp,
                        style = TextStyle(shadow = lyricShadow),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "♪  ·  ♪  ·  ♪",
                        color = PBright.copy(alpha = 0.3f),
                        fontSize = 12.sp,
                        letterSpacing = 6.sp,
                    )
                }
            }
            return@BoxWithConstraints
        }

        val index = lyrics.indexOfLast { it.timeMs <= positionMs + 200 }.coerceAtLeast(0)
        val listState = rememberLazyListState()
        LaunchedEffect(index, lyrics.size) {
            runCatching {
                listState.animateScrollToItem(index.coerceIn(0, lyrics.lastIndex))
            }
        }

        // Leading padding of half the viewport turns "item at top" into
        // "item at the vertical centre" — no manual offset maths, no measure pass.
        val pad = (maxHeight / 2 - 30.dp).coerceAtLeast(0.dp)

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = pad),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(lyrics, key = { i, _ -> i }) { i, line ->
                LyricLineItem(
                    text = line.text.ifBlank { " " },
                    active = i == index,
                    distance = kotlin.math.abs(i - index),
                    onClick = { onSeek(line.timeMs) },
                )
            }
        }
    }
}

private val lyricShadow = Shadow(
    color = Color(0x66000000),
    offset = Offset(0f, 1.5f),
    blurRadius = 7f,
)

@Composable
private fun LyricLineItem(
    text: String,
    active: Boolean,
    distance: Int,
    onClick: () -> Unit,
) {
    // macdesk distinguishes the sung line by colour only (font size never
    // changes), which is also what keeps the list from re-flowing mid-song.
    // The web build fades the column edges with six stacked backdrop filters;
    // here the same falloff is a per-line alpha, which costs nothing to draw.
    val restAlpha = when {
        distance <= 2 -> 0.42f
        distance <= 4 -> 0.28f
        else -> 0.18f
    }
    val color by animateColorAsState(
        if (active) PBright else PBright.copy(alpha = restAlpha),
        tween(220),
        label = "lyricColor",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            // Tap-to-seek for touch screens. Deliberately not `clickable`: that
            // would turn every line into a focus target and DPAD RIGHT would
            // fall off the transport row into the lyrics.
            .pointerInput(text) {
                detectTapGestures { onClick() }
            }
            .padding(start = 30.dp, end = 34.dp, top = 12.dp, bottom = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            color = color,
            // 正在唱的那句放大 1.5 倍：参考页只靠颜色和字重区分，在电视上三步
            // 之外几乎看不出来，放大后一抬眼就能定位到当前行。
            fontSize = if (active) 40.sp else 27.sp,
            lineHeight = if (active) 55.sp else 37.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            letterSpacing = (-0.3).sp,
            textAlign = TextAlign.Start,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = if (active) TextStyle(shadow = lyricShadow) else TextStyle.Default,
        )
    }
}

// ---------------------------------------------------------------------------
// Queue overlay
// ---------------------------------------------------------------------------

@Composable
private fun QueueSheet(
    queue: List<Song>,
    currentIndex: Int,
    backdrop: Backdrop?,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val closeFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        delay(80)
        runCatching {
            if (currentIndex >= 0 && queue.isNotEmpty()) {
                listState.scrollToItem(currentIndex.coerceIn(0, queue.lastIndex))
            }
            closeFocus.requestFocus()
        }
    }

    Box(Modifier.fillMaxSize()) {
        // 只压暗，不铺满：队列是一列抽屉，不是一页新界面，歌词得一直留在旁边。
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x4D000000))
                .pointerInput(Unit) { detectTapGestures { onClose() } },
        )

        val sheetShape = RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp)
        // 抽屉的玻璃有两套：深海主题沿用暗玻璃，浅色主题换成白玻璃。
        // 播放页本身固定深色，所以浅色主题下这是一块亮色面板压在暗背景上，
        // 文字必须一起翻成深色，否则白字贴白玻璃什么都看不见。
        val light = !AppTheme.isDark
        val sheetTitle = if (light) Color(0xFF16181D) else PBright
        val sheetSub = if (light) Color(0x9916181D) else PFaint
        val sheetEdge = if (light) Color(0x14000000) else Color(0x26FFFFFF)
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(QUEUE_WIDTH)
                .clip(sheetShape)
                .border(1.dp, sheetEdge, sheetShape),
        ) {
            // 磨砂玻璃：面板底下不是纯黑，而是已经烤好的模糊封面本身。那张
            // 位图每首歌只算一次（见 bakeBackdrop），这里只是再画一遍并裁到
            // 抽屉区域，所以**不增加任何每帧成本**——没有实时高斯模糊。
            // ContentScale.Crop + CenterEnd 让裁切方向跟着右边缘走，露出的
            // 是封面靠右那一片色块，和面板后面的背景同源，接缝看不出来。
            if (backdrop != null) {
                androidx.compose.foundation.Image(
                    bitmap = backdrop.image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.CenterEnd,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.18f
                            scaleY = 1.18f
                        },
                )
                // 玻璃上的糖霜层：深海用深色压暗（白字才清楚），浅色用白色
                // 半透明（保留封面的色气，但整体是白磨砂）。
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            if (light) {
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xD9FFFFFF),
                                        Color(0xC2FFFFFF),
                                        Color(0xD2FFFFFF),
                                    ),
                                )
                            } else {
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xB80A0E18),
                                        Color(0x990A0E18),
                                        Color(0xAD080B12),
                                    ),
                                )
                            },
                        ),
                )
                // 顶部一线高光，模拟玻璃的边角反光。
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .background(
                            Brush.verticalGradient(
                                if (light) {
                                    listOf(Color(0x80FFFFFF), Color(0x00FFFFFF))
                                } else {
                                    listOf(Color(0x24FFFFFF), Color(0x00FFFFFF))
                                },
                            ),
                        ),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            if (light) {
                                Brush.horizontalGradient(
                                    listOf(Color(0xF7FFFFFF), Color(0xFFF2F4F8)),
                                )
                            } else {
                                Brush.horizontalGradient(
                                    listOf(Color(0xF20B0F19), Color(0xFA05070C)),
                                )
                            },
                        ),
                )
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .padding(start = 22.dp, end = 18.dp, top = 20.dp, bottom = 18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("播放队列", color = sheetTitle, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${if (currentIndex >= 0) currentIndex + 1 else 0} / ${queue.size}",
                            color = sheetSub,
                            fontSize = 11.sp,
                        )
                    }
                    PlayerControl(
                        icon = Icons.Filled.Close,
                        description = "关闭",
                        iconSize = 16.dp,
                        tint = if (light) Color(0xFF2A2F3A) else null,
                        modifier = Modifier.focusRequester(closeFocus),
                    ) { onClose() }
                }
                Spacer(Modifier.height(12.dp))
                if (queue.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无播放列表", color = sheetSub, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        itemsIndexed(queue, key = { _, s -> s.hash + s.id }) { i, s ->
                            QueueRow(
                                index = i,
                                song = s,
                                current = i == currentIndex,
                                light = light,
                                onClick = { onSelect(i) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    index: Int,
    song: Song,
    current: Boolean,
    light: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val accent = if (light) Color(0xFF111827) else PBright
    val strong = if (light) Color(0xE6111827) else PMuted
    val faint = if (light) Color(0x99111827) else PFaint
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    focused -> if (light) Color(0x1A111827) else Color(0x2EFFFFFF)
                    current -> if (light) Color(0x12111827) else Color(0x14FFFFFF)
                    else -> if (light) Color(0x08111827) else Color(0x08FFFFFF)
                },
            )
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> accent.copy(alpha = 0.85f)
                    current -> if (light) Color(0x24111827) else PLine
                    else -> if (light) Color(0x10111827) else Color(0x14FFFFFF)
                },
                RoundedCornerShape(12.dp),
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "%02d".format(index + 1),
                color = if (current) accent else faint,
                fontSize = 11.sp,
                modifier = Modifier.width(28.dp),
            )
            CoverArt(
                url = song.coverSmall,
                title = song.title,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)),
                shape = RoundedCornerShape(8.dp),
                showWatermark = false,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    color = if (current) accent else if (focused) accent else strong,
                    fontSize = 14.sp,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artist,
                    color = faint,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(formatDuration(song.durationMs), color = faint, fontSize = 11.sp)
        }
    }
}

@Composable
private fun PaidTrackSheet(
    song: Song,
    onClose: () -> Unit,
    onSearchAlternative: (Song) -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(if (FORCE_DARK) Color(0xF2060A11) else Color(0xF7F7F9FC)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(if (FORCE_DARK) Color(0xFF101826) else Color.White)
                .border(1.dp, if (FORCE_DARK) Color(0x4DFFFFFF) else Color(0x1A000000), RoundedCornerShape(24.dp))
                .padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WhaleMark(Modifier.size(width = 120.dp, height = 84.dp), tint = PSub.copy(alpha = 0.65f))
            Spacer(Modifier.height(10.dp))
            Text("这首歌在深海里藏起来了", color = PBright, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "这首歌需要酷狗会员授权。\n请确认已在「我的」里扫码登录，且概念版 VIP 在有效期内。",
                color = PMuted,
                fontSize = 12.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("返回", onClose, icon = Icons.Filled.ArrowBack, compact = true)
                TvButton("去搜索", { onSearchAlternative(song) }, primary = true, compact = true)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Backdrop baking
//
// The reference blurs a full-window cover with a 44px gaussian filter, which on
// a TV GPU would be a per-frame 2MP blur. We shrink the cover to a couple of
// hundred pixels, run two or three box-blur passes on it (a fraction of a
// millisecond), and stretch the result back up — the same look, one textured
// quad per frame, once per track.
//
// AppTheme.lyricBlur (0..100) drives both the downsample size and the radius,
// so "模糊程度" in Settings is a real render knob rather than an overlay.
// ---------------------------------------------------------------------------

private class Backdrop(val image: ImageBitmap, val luma: Float)

private suspend fun bakeBackdrop(context: Context, url: String, blur: Int): Backdrop? = runCatching {
    val strength = blur.coerceIn(0, 100)
    // Sample size is fixed and the radius carries the setting, so the result is
    // a real Gaussian of roughly `blur / 1920` of the viewport width — the same
    // ratio the web player gets from CSS `filter: blur(var(--np-bg-blur))`.
    // Scaling the sample down instead (the first cut) left the artwork's big
    // shapes intact, which read as "not blurred enough" even at 96.
    val side = 240
    val radius = if (strength <= 0) 0 else (strength * 0.145f).toInt().coerceIn(1, 40)
    val passes = if (strength <= 0) 0 else if (strength < 45) 2 else 3

    val request = ImageRequest.Builder(context)
        .data(url)
        .size(side)
        .allowHardware(false)
        .build()
    val drawable = (context.imageLoader.execute(request) as? SuccessResult)?.drawable ?: return null
    val src = drawable.toBitmap()
    val w = src.width
    val h = src.height
    if (w <= 0 || h <= 0) return null
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val blurred = if (passes == 0) pixels else boxBlur(pixels, w, h, radius, passes)
    // CSS: saturate(140%) and no brightness change — the page keeps the art's
    // own exposure and relies on text-shadow for contrast.
    punch(blurred, saturation = 1.4f, brightness = 1f)
    Backdrop(
        image = Bitmap.createBitmap(blurred, w, h, Bitmap.Config.ARGB_8888).asImageBitmap(),
        luma = meanLuma(blurred),
    )
}.getOrNull()

/**
 * How hard the page has to sink the artwork: none at all on dark art (that is
 * what the reference does), up to a moderate scrim when the cover is white, or
 * white lyrics would disappear into it.
 */
private fun scrimFor(luma: Float): Float = ((luma - 100f) / 90f).coerceIn(0f, 0.42f)

private fun meanLuma(pixels: IntArray): Float {
    if (pixels.isEmpty()) return 0f
    var sum = 0L
    for (c in pixels) {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        sum += ((299 * r + 587 * g + 114 * b) / 1000).toLong()
    }
    return sum.toFloat() / pixels.size
}

@Composable
private fun rememberBlurredCover(
    url: String?,
    blur: Int,
): androidx.compose.runtime.State<Backdrop?> {
    val context = LocalContext.current
    return androidx.compose.runtime.produceState<Backdrop?>(
        initialValue = null,
        key1 = url,
        key2 = blur,
    ) {
        value = null
        if (url.isNullOrBlank()) return@produceState
        value = withContext(Dispatchers.IO) { bakeBackdrop(context, url, blur) }
    }
}

private fun punch(pixels: IntArray, saturation: Float, brightness: Float) {
    for (i in pixels.indices) {
        val c = pixels[i]
        val a = (c ushr 24) and 0xFF
        val r0 = (c shr 16) and 0xFF
        val g0 = (c shr 8) and 0xFF
        val b0 = c and 0xFF
        val luma = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
        val r = ((luma + (r0 - luma) * saturation) * brightness).toInt().coerceIn(0, 255)
        val g = ((luma + (g0 - luma) * saturation) * brightness).toInt().coerceIn(0, 255)
        val b = ((luma + (b0 - luma) * saturation) * brightness).toInt().coerceIn(0, 255)
        pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

private fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int, passes: Int): IntArray {
    var input = src
    var output = IntArray(src.size)
    val span = radius * 2 + 1

    repeat(passes) {
        // Horizontal
        for (y in 0 until h) {
            val row = y * w
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (k in -radius..radius) {
                val c = input[row + k.coerceIn(0, w - 1)]
                a += (c ushr 24) and 0xFF
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
            }
            for (x in 0 until w) {
                output[row + x] = ((a / span) shl 24) or ((r / span) shl 16) or ((g / span) shl 8) or (b / span)
                val add = input[row + (x + radius + 1).coerceAtMost(w - 1)]
                val sub = input[row + (x - radius).coerceAtLeast(0)]
                a += ((add ushr 24) and 0xFF) - ((sub ushr 24) and 0xFF)
                r += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
                g += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
                b += (add and 0xFF) - (sub and 0xFF)
            }
        }
        var t = input
        input = output
        output = t

        // Vertical
        for (x in 0 until w) {
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (k in -radius..radius) {
                val c = input[k.coerceIn(0, h - 1) * w + x]
                a += (c ushr 24) and 0xFF
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
            }
            for (y in 0 until h) {
                output[y * w + x] = ((a / span) shl 24) or ((r / span) shl 16) or ((g / span) shl 8) or (b / span)
                val add = input[(y + radius + 1).coerceAtMost(h - 1) * w + x]
                val sub = input[(y - radius).coerceAtLeast(0) * w + x]
                a += ((add ushr 24) and 0xFF) - ((sub ushr 24) and 0xFF)
                r += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
                g += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
                b += (add and 0xFF) - (sub and 0xFF)
            }
        }
        t = input
        input = output
        output = t
    }
    return input
}
