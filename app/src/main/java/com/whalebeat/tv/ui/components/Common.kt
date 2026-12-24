package com.whalebeat.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.whalebeat.tv.R
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.CardBottom
import com.whalebeat.tv.ui.theme.CardTop
import com.whalebeat.tv.ui.theme.Coral
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.GlassStrong
import com.whalebeat.tv.ui.theme.Gold
import com.whalebeat.tv.ui.theme.HoverGlass
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue
import com.whalebeat.tv.ui.theme.motionSpec
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun WhaleMark(
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    Icon(
        imageVector = Icons.Filled.MusicNote,
        contentDescription = null,
        tint = if (tint == Color.Unspecified) IceBlue else tint,
        modifier = modifier,
    )
}

@Composable
fun WhaleBadge(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (AppTheme.isDark) Color(0x1FFFFFFF) else Color(0x0F000000))
            .border(1.dp, Line, RoundedCornerShape(50))
            .padding(horizontal = if (compact) 9.dp else 12.dp, vertical = if (compact) 5.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        WhaleMark(Modifier.size(width = if (compact) 19.dp else 24.dp, height = if (compact) 13.dp else 17.dp))
        Text(
            text = if (compact) "音乐" else "音乐播放器",
            color = IceBlue,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
fun TvCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    glow: Boolean = true,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.045f else 1f, motionSpec(tween(150)), label = "cardScale")
    val borderColor by animateColorAsState(
        when {
            focused && AppTheme.isDark -> Color.White
            focused -> WhaleBlue
            else -> Line
        },
        motionSpec(tween(150)),
        label = "cardBorder",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (focused && glow) 20.dp else 0.dp,
                shape = shape,
                ambientColor = WhaleBlue.copy(alpha = 0.8f),
                spotColor = WhaleBlue,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(CardTop, CardBottom),
                ),
            )
            .border(if (focused) 3.dp else 1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        content(focused)
    }
}

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    compact: Boolean = false,
    dense: Boolean = false,
    centered: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val primaryText = if (AppTheme.isDark) Color(0xFF111111) else Color.White
    val bg = if (primary) {
        Brush.horizontalGradient(listOf(WhaleBlue, WhaleBlue))
    } else {
        Brush.horizontalGradient(
            listOf(
                if (focused) HoverGlass else Glass,
                if (focused) GlassStrong else HoverGlass,
            ),
        )
    }
    Row(
        modifier = modifier
            .shadow(if (focused) 16.dp else 0.dp, shape, ambientColor = WhaleBlue, spotColor = WhaleBlue)
            .clip(shape)
            .background(bg)
            .border(
                if (focused) 3.dp else 1.dp,
                when {
                    focused && primary -> if (AppTheme.isDark) Color.Black else Color.White
                    focused && AppTheme.isDark -> Color.White
                    focused -> WhaleBlue
                    else -> Line
                },
                shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(
                horizontal = when {
                    dense -> 8.dp
                    compact -> 16.dp
                    else -> 24.dp
                },
                vertical = when {
                    dense -> 7.dp
                    compact -> 9.dp
                    else -> 13.dp
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            if (dense) 5.dp else 9.dp,
            if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (primary) primaryText else Foam,
                modifier = Modifier.size(if (dense) 15.dp else if (compact) 17.dp else 20.dp),
            )
        }
        Text(
            text = text,
            color = if (primary) primaryText else Foam,
            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = if (dense) 1 else Int.MAX_VALUE,
            softWrap = !dense,
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 4.dp, height = 20.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Brush.verticalGradient(listOf(Aqua, WhaleBlue))),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Foam,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Dim,
                    modifier = Modifier.padding(start = 14.dp, top = 3.dp),
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun CoverArt(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    showWatermark: Boolean = true,
    dim: Boolean = false,
) {
    val palettes = listOf(
        listOf(Color(0xFF2447D8), Color(0xFF7C5CFF)),
        listOf(Color(0xFF0F5C8C), Color(0xFF31C3D9)),
        listOf(Color(0xFF39296B), Color(0xFFB05CFF)),
        listOf(Color(0xFF104C6B), Color(0xFF36D6A4)),
        listOf(Color(0xFF6A2E55), Color(0xFFFF8FA3)),
        listOf(Color(0xFF2A2A2A), Color(0xFF111111)),
    )
    val colors = remember(title) { palettes[(title.hashCode() and 0x7fffffff) % palettes.size] }
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(colors)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = size.minDimension * 0.48f,
                center = androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.18f),
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.12f),
                radius = size.minDimension * 0.36f,
                center = androidx.compose.ui.geometry.Offset(size.width * 0.15f, size.height * 0.86f),
            )
            val wave = Path().apply {
                moveTo(0f, size.height * 0.78f)
                var x = 0f
                while (x <= size.width) {
                    val y = size.height * 0.78f + sin(x / size.width * 9f) * size.height * 0.035f
                    lineTo(x, y)
                    x += 10f
                }
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(wave, Color.Black.copy(alpha = 0.12f))
            drawPath(wave, Color.White.copy(alpha = 0.12f), style = Stroke(1.dp.toPx()))
        }
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = title.take(1),
                color = Color.White.copy(alpha = 0.22f),
                fontSize = 64.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (dim) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f)),
            )
        }
        if (showWatermark) {
            WhaleMark(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(9.dp)
                    .size(width = 44.dp, height = 31.dp)
                    .graphicsLayer { alpha = 0.30f },
                tint = Color.White,
            )
        }
    }
}

@Composable
fun AccessBadge(free: Boolean, privilege: Int) {
    if (free) return
    val label = if (privilege >= 10) "VIP" else "试听"
    val color = if (privilege >= 10) Gold else Coral
    Text(
        text = label,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

@Composable
fun EqualizerBars(
    modifier: Modifier = Modifier,
    color: Color = Aqua,
    playing: Boolean = true,
    bars: Int = 4,
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val values = (0 until bars).map { index ->
        val p by transition.animateFloat(
            initialValue = 0.15f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(380 + index * 110, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar$index",
        )
        p
    }
    Canvas(modifier) {
        val gap = size.width / (bars * 2f)
        val barWidth = gap * 0.9f
        values.forEachIndexed { index, value ->
            val h = size.height * (if (playing) value else 0.18f)
            drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(index * gap * 2f + gap * 0.5f, size.height - h),
                size = androidx.compose.ui.geometry.Size(barWidth, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(listOf(CardTop, CardBottom)),
            )
            .border(1.dp, Line, shape),
        content = content,
    )
}

@Composable
fun EmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WhaleMark(Modifier.size(width = 110.dp, height = 77.dp), tint = IceBlue.copy(alpha = 0.5f))
        Spacer(Modifier.height(14.dp))
        Text(title, color = Foam, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = Dim, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun PulsingDots(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "dots")
    val phase by transition.animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(1000), RepeatMode.Restart),
        label = "phase",
    )
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(3) { index ->
            val a = ((phase + index * 0.2f) % 1f)
            val alpha = 0.25f + (1f - kotlin.math.abs(a - 0.5f) * 2f) * 0.75f
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(WhaleBlue.copy(alpha = alpha)),
            )
        }
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatCount(count: Long): String = when {
    count >= 100_000_000 -> "%.1f亿".format(count / 100_000_000.0)
    count >= 10_000 -> "%.1f万".format(count / 10_000.0)
    count > 0 -> count.toString()
    else -> "—"
}

fun Modifier.focusBorder(focused: Boolean, shape: Shape): Modifier = this.then(
    Modifier.border(
        width = if (focused) 2.dp else 1.dp,
        color = if (focused) Color.White.copy(alpha = 0.85f) else Line,
        shape = shape,
    ),
)
