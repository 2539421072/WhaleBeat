package com.whalebeat.tv.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.whalebeat.tv.data.LyricLine
import com.whalebeat.tv.player.PlayerManager
import com.whalebeat.tv.ui.components.CoverArt
import com.whalebeat.tv.ui.components.EqualizerBars
import com.whalebeat.tv.ui.components.PulsingDots
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.TvCard
import com.whalebeat.tv.ui.components.WhaleBadge
import com.whalebeat.tv.ui.components.WhaleMark
import com.whalebeat.tv.ui.components.formatDuration
import com.whalebeat.tv.ui.theme.Abyss
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Coral
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.Gold
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.PlayerBottom
import com.whalebeat.tv.ui.theme.PlayerMid
import com.whalebeat.tv.ui.theme.PlayerTop
import com.whalebeat.tv.ui.theme.WhaleBlue
import kotlin.math.sin

@Composable
fun PlayerScreen(
    playerManager: PlayerManager,
    onClose: () -> Unit,
    onToggleFavorite: (com.whalebeat.tv.data.Song) -> Unit,
    isFavorite: (com.whalebeat.tv.data.Song) -> Boolean,
    onSearchAlternative: (com.whalebeat.tv.data.Song) -> Unit,
) {
    val state by playerManager.state.collectAsState()
    val song = state.current ?: return
    val playFocus = remember { FocusRequester() }
    val transition = rememberInfiniteTransition(label = "player")
    val ringRotation by transition.animateFloat(
        0f,
        360f,
        infiniteRepeatable(tween(26_000, easing = LinearEasing)),
        label = "ring",
    )
    val float by transition.animateFloat(
        -5f,
        6f,
        infiniteRepeatable(tween(2800), RepeatMode.Reverse),
        label = "mascotFloat",
    )
    val glow by transition.animateFloat(
        0.25f,
        0.55f,
        infiniteRepeatable(tween(2400), RepeatMode.Reverse),
        label = "glow",
    )

    LaunchedEffect(song.hash) {
        kotlinx.coroutines.delay(120)
        runCatching { playFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize().background(Abyss)) {
        AsyncImage(
            model = song.coverLarge,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alpha = if (AppTheme.isDark) 0.17f else 0.08f,
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(PlayerTop, PlayerMid, PlayerBottom),
                    ),
                ),
        )
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(WhaleBlue.copy(alpha = glow * 0.5f), Color.Transparent),
                    center = Offset(size.width * 0.24f, size.height * 0.46f),
                    radius = size.width * 0.42f,
                ),
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.24f, size.height * 0.46f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Aqua.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.84f, size.height * 0.22f),
                    radius = size.width * 0.38f,
                ),
                radius = size.width * 0.38f,
                center = Offset(size.width * 0.84f, size.height * 0.22f),
            )
            repeat(14) { index ->
                val random = ((index * 73) % 100) / 100f
                val x = size.width * (0.05f + random * 0.9f)
                val y = size.height * (0.1f + ((index * 37) % 80) / 100f)
                drawCircle(
                    color = Color(0xFFA9C9FF).copy(alpha = 0.05f + (index % 5) * 0.015f),
                    radius = (2 + index % 4).dp.toPx(),
                    center = Offset(
                        x + sin(ringRotation / 40f + index) * 10.dp.toPx(),
                        y + sin(ringRotation / 60f + index) * 6.dp.toPx(),
                    ),
                    style = Stroke(1.dp.toPx()),
                )
            }
        }

        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(horizontal = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerIconButton(Icons.Filled.ArrowBack, "返回") { onClose() }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "NOW PLAYING",
                        color = IceBlue.copy(alpha = 0.7f),
                        fontSize = 8.sp,
                        letterSpacing = 2.6.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("音乐播放器", color = Foam, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            Row(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 48.dp, end = 320.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left: porthole album art + mascot
                Box(
                    Modifier
                        .width(280.dp)
                        .fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(246.dp)
                            .rotate(ringRotation)
                            .border(1.dp, Line, CircleShape),
                    )
                    Canvas(Modifier.size(264.dp)) {
                        rotate(ringRotation) {
                            drawArc(
                                color = Aqua.copy(alpha = 0.65f),
                                startAngle = 0f,
                                sweepAngle = 34f,
                                useCenter = false,
                                style = Stroke(width = 2.dp.toPx()),
                            )
                            drawArc(
                                color = WhaleBlue.copy(alpha = 0.75f),
                                startAngle = 180f,
                                sweepAngle = 58f,
                                useCenter = false,
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                        drawCircle(
                            color = Line,
                            radius = size.minDimension / 2 - 10.dp.toPx(),
                            style = Stroke(1.dp.toPx()),
                        )
                    }
                    Box(
                        Modifier
                            .size(218.dp)
                            .clip(CircleShape)
                            .background(if (AppTheme.isDark) Color(0xFF151515) else Color(0xFFF1F1F1))
                            .border(
                                3.dp,
                                Line,
                                CircleShape,
                            ),
                    ) {
                        CoverArt(
                            url = song.coverLarge,
                            title = song.title,
                            modifier = Modifier.fillMaxSize().padding(8.dp),
                            shape = CircleShape,
                            showWatermark = false,
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        if (AppTheme.isDark) {
                                            listOf(Color(0x22FFFFFF), Color.Transparent, Color(0x44040A18))
                                        } else {
                                            listOf(Color(0x55FFFFFF), Color.Transparent, Color(0x11040A18))
                                        },
                                    ),
                                ),
                        )
                    }
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EqualizerBars(
                            Modifier.size(width = 38.dp, height = 13.dp),
                            color = Aqua,
                            playing = state.isPlaying,
                            bars = 5,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "NOW PLAYING",
                            color = Dim.copy(alpha = 0.7f),
                            fontSize = 7.sp,
                            letterSpacing = 1.9.sp,
                        )
                    }
                }

                Spacer(Modifier.width(28.dp))

                // Right: title, lyrics, progress, controls
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .padding(vertical = 18.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        song.title,
                        color = Foam,
                        fontSize = 38.sp,
                        lineHeight = 43.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.8).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            song.artist,
                            color = IceBlue,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (song.album.isNotBlank()) {
                            Text("  ·  ${song.album}", color = Dim, fontSize = 12.sp, maxLines = 1)
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    LyricView(
                        lyrics = state.lyrics,
                        positionMs = state.positionMs,
                        loading = state.loading,
                    )
                    Spacer(Modifier.height(14.dp))

                    Slider(
                        value = if (state.durationMs > 0) state.positionMs.toFloat() else 0f,
                        onValueChange = { playerManager.seekTo(it.toLong()) },
                        valueRange = 0f..(state.durationMs.coerceAtLeast(1L)).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = if (AppTheme.isDark) Color.White else WhaleBlue,
                            activeTrackColor = WhaleBlue,
                            inactiveTrackColor = Line,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .focusProperties { canFocus = false },
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(formatDuration(state.positionMs), color = Mist, fontSize = 10.sp)
                        Spacer(Modifier.weight(1f))
                        Text(formatDuration(state.durationMs), color = Dim, fontSize = 10.sp)
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PlayerIconButton(Icons.Filled.SkipPrevious, "上一首", size = 46) {
                            playerManager.previous()
                        }
                        SeekButton("−10s") { playerManager.seekBy(-10_000) }
                        PlayerIconButton(
                            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            if (state.isPlaying) "暂停" else "播放",
                            size = 62,
                            primary = true,
                            modifier = Modifier.focusRequester(playFocus),
                        ) { playerManager.togglePlayPause() }
                        SeekButton("+10s") { playerManager.seekBy(10_000) }
                        PlayerIconButton(Icons.Filled.SkipNext, "下一首", size = 46) {
                            playerManager.next()
                        }
                        Spacer(Modifier.width(4.dp))
                        PlayerIconButton(
                            if (isFavorite(song)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            if (isFavorite(song)) "取消收藏" else "收藏",
                            size = 40,
                            tint = if (isFavorite(song)) Coral else Mist,
                        ) { onToggleFavorite(song) }
                    }
                }

            }
        }

        QueuePanel(
            queue = state.queue,
            currentIndex = state.index,
            onSelect = { index ->
                state.queue.getOrNull(index)?.let { playerManager.play(it, state.queue, index) }
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(280.dp)
                .fillMaxHeight()
                .padding(top = 8.dp, end = 24.dp, bottom = 8.dp),
        )

        if (state.loading) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (AppTheme.isDark) Color(0xCC0B1428) else Color(0xF2FFFFFF))
                    .border(1.dp, Line, RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PulsingDots()
                Spacer(Modifier.width(10.dp))
                Text("正在加载音频…", color = Mist, fontSize = 11.sp)
            }
        }

        if (state.paidError) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(if (AppTheme.isDark) Color(0xA6040814) else Color(0x66040A18)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .width(480.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            if (AppTheme.isDark) {
                                Brush.verticalGradient(listOf(Color(0xFF152347), Color(0xFF0B1428)))
                            } else {
                                Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF4F7FC)))
                            },
                        )
                        .border(1.dp, Color(0x4DFF9BC4), RoundedCornerShape(24.dp))
                        .padding(26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WhaleMark(Modifier.size(width = 120.dp, height = 84.dp), tint = IceBlue.copy(alpha = 0.65f))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "这首歌在深海里藏起来了",
                        color = Foam,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "这首歌需要酷狗会员授权。\n请确认已在「我的」里扫码登录，且概念版 VIP 在有效期内。",
                        color = Mist,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton("返回歌单", onClose, icon = Icons.Filled.ArrowBack, compact = true)
                        TvButton(
                            "去搜索",
                            { onSearchAlternative(song) },
                            primary = true,
                            compact = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuePanel(
    queue: List<com.whalebeat.tv.data.Song>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0 && queue.isNotEmpty()) {
            listState.animateScrollToItem(currentIndex.coerceIn(0, queue.lastIndex))
        }
    }
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Glass)
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("播放列表", color = Foam, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "${currentIndex + 1} / ${queue.size}",
                color = Dim,
                fontSize = 10.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        if (queue.isEmpty()) {
            Text("暂无播放列表", color = Dim, fontSize = 12.sp)
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 4.dp),
            ) {
                itemsIndexed(queue, key = { _, song -> song.hash + song.id }) { index, song ->
                    QueueRow(
                        index = index,
                        song = song,
                        current = index == currentIndex,
                        onClick = { onSelect(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    index: Int,
    song: com.whalebeat.tv.data.Song,
    current: Boolean,
    onClick: () -> Unit,
) {
    TvCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(46.dp),
        shape = RoundedCornerShape(10.dp),
        glow = false,
    ) { focused ->
        Row(
            Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "%02d".format(index + 1),
                color = if (current) WhaleBlue else Dim,
                fontSize = 9.sp,
                modifier = Modifier.width(20.dp),
            )
            CoverArt(
                url = song.coverSmall,
                title = song.title,
                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)),
                shape = RoundedCornerShape(6.dp),
                showWatermark = false,
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    color = if (current) WhaleBlue else if (focused) Foam else Mist,
                    fontSize = 11.sp,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artist,
                    color = Dim,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LyricView(
    lyrics: List<LyricLine>,
    positionMs: Long,
    loading: Boolean,
) {
    if (lyrics.isEmpty()) {
        Column(
            Modifier.fillMaxWidth().height(100.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                if (loading) "正在加载歌词…" else "纯音乐，请安静聆听",
                color = Mist.copy(alpha = 0.75f),
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "♪  ·  ♪  ·  ♪",
                color = WhaleBlue.copy(alpha = 0.6f),
                fontSize = 12.sp,
                letterSpacing = 4.sp,
            )
        }
        return
    }
    val index = lyrics.indexOfLast { it.timeMs <= positionMs + 200 }.coerceAtLeast(0)
    val listState = rememberLazyListState()
    LaunchedEffect(index) {
        listState.animateScrollToItem((index - 2).coerceAtLeast(0))
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .height(152.dp)
            .focusProperties { canFocus = false },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(lyrics, key = { i, _ -> i }) { i, line ->
            val current = i == index
            Text(
                text = line.text.ifBlank { " " },
                color = when {
                    current -> Color(0xFF2563EB)
                    AppTheme.isDark -> Color.White
                    else -> Color.Black
                },
                fontSize = if (current) 20.sp else 14.sp,
                lineHeight = if (current) 27.sp else 22.sp,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().height(28.dp),
            )
        }
    }
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    description: String,
    size: Int = 42,
    tint: Color = Mist,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        if (focused) (if (primary) 1.14f else 1.1f) else 1f,
        label = "playerButtonScale",
    )
    Box(
        modifier
            .size(size.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (focused) 18.dp else 0.dp,
                shape = CircleShape,
                ambientColor = WhaleBlue,
                spotColor = WhaleBlue,
            )
            .clip(CircleShape)
            .background(
                when {
                    primary -> Brush.linearGradient(listOf(WhaleBlue, WhaleBlue))
                    focused -> Brush.linearGradient(
                        if (AppTheme.isDark) {
                            listOf(Color(0x33FFFFFF), Color(0x1AFFFFFF))
                        } else {
                            listOf(Color(0x14101828), Color(0x0A101828))
                        },
                    )
                    else -> Brush.linearGradient(
                        if (AppTheme.isDark) {
                            listOf(Color(0x0FFFFFFF), Color(0x08FFFFFF))
                        } else {
                            listOf(Color(0x0A101828), Color(0x05101828))
                        },
                    )
                },
            )
            .border(
                if (focused) (if (primary) 4.dp else 3.dp) else 1.dp,
                when {
                    focused && primary -> if (AppTheme.isDark) Color.Black else Color.White
                    focused && AppTheme.isDark -> Color.White
                    focused -> WhaleBlue
                    else -> Line
                },
                CircleShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = when {
                primary -> if (AppTheme.isDark) Color.Black else Color.White
                focused -> if (AppTheme.isDark) Color.White else Color.Black
                else -> tint
            },
            modifier = Modifier.size((size * 0.46f).dp),
        )
    }
}

@Composable
private fun SeekButton(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "seekScale")
    Box(
        Modifier
            .height(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (focused) 12.dp else 0.dp,
                shape = RoundedCornerShape(50),
                ambientColor = WhaleBlue,
                spotColor = WhaleBlue,
            )
            .clip(RoundedCornerShape(50))
            .background(
                if (focused) {
                    if (AppTheme.isDark) Color(0x26FFFFFF) else Color(0x14101828)
                } else {
                    if (AppTheme.isDark) Color(0x0DFFFFFF) else Color(0x08101828)
                },
            )
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused && AppTheme.isDark -> Color.White
                    focused -> WhaleBlue
                    else -> Line
                },
                RoundedCornerShape(50),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (focused) Foam else Mist, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}



