package com.whalebeat.tv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.whalebeat.tv.ui.theme.Abyss
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.DeepBlue
import com.whalebeat.tv.ui.theme.OceanNight
import kotlin.math.sin
import kotlin.random.Random

private data class Bubble(
    val x: Float,
    val size: Float,
    val speed: Float,
    val offset: Float,
    val alpha: Float,
    val drift: Float,
)

@Composable
fun OceanBackground(
    modifier: Modifier = Modifier,
    accent: Color = DeepBlue,
    content: @Composable BoxScope.() -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "ocean")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(24_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "bubbles",
    )
    val shimmer by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "shimmer",
    )
    val bubbles = androidx.compose.runtime.remember {
        val random = Random(41)
        List(18) {
            Bubble(
                x = random.nextFloat(),
                size = 1.4f + random.nextFloat() * 4.2f,
                speed = 0.45f + random.nextFloat() * 0.8f,
                offset = random.nextFloat(),
                alpha = 0.12f + random.nextFloat() * 0.34f,
                drift = (random.nextFloat() - 0.5f) * 26f,
            )
        }
    }

    val dark = AppTheme.isDark
    Box(modifier = modifier.background(Abyss)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (dark) {
                        listOf(Color(0xFF07132C), Color(0xFF050B1B), Abyss)
                    } else {
                        listOf(Color(0xFFFFFFFF), Color(0xFFFBFCFD), Color(0xFFF7F8FA))
                    },
                ),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = if (dark) 0.30f else 0.055f), Color.Transparent),
                    center = Offset(w * 0.78f, h * 0.08f),
                    radius = w * 0.62f,
                ),
                radius = w * 0.62f,
                center = Offset(w * 0.78f, h * 0.08f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Aqua.copy(alpha = if (dark) 0.12f else 0.025f), Color.Transparent),
                    center = Offset(w * 0.12f, h * 0.72f),
                    radius = w * 0.42f,
                ),
                radius = w * 0.42f,
                center = Offset(w * 0.12f, h * 0.72f),
            )

            // soft caustic light shafts
            val beam = Path().apply {
                moveTo(w * 0.18f, -h * 0.08f)
                lineTo(w * 0.28f, -h * 0.08f)
                lineTo(w * 0.55f, h * 0.75f)
                lineTo(w * 0.42f, h * 0.75f)
                close()
            }
            drawPath(
                beam,
                brush = Brush.verticalGradient(
                    listOf(
                        if (dark) Color.White.copy(alpha = 0.035f + shimmer * 0.015f)
                        else Color(0xFF6F8DFF).copy(alpha = 0.04f + shimmer * 0.01f),
                        Color.Transparent,
                    ),
                ),
            )
            val beam2 = Path().apply {
                moveTo(w * 0.60f, -h * 0.10f)
                lineTo(w * 0.67f, -h * 0.10f)
                lineTo(w * 0.82f, h * 0.66f)
                lineTo(w * 0.72f, h * 0.66f)
                close()
            }
            drawPath(
                beam2,
                brush = Brush.verticalGradient(
                    listOf(
                        if (dark) Color.White.copy(alpha = 0.025f)
                        else Color(0xFF6F8DFF).copy(alpha = 0.025f),
                        Color.Transparent,
                    ),
                ),
            )

            // tiny stars / dust
            val random = Random(7)
            repeat(if (dark) 70 else 34) {
                val x = random.nextFloat() * w
                val y = random.nextFloat() * h * 0.85f
                val radius = random.nextFloat() * 1.1f + 0.3f
                drawCircle(
                    color = if (dark) Color.White.copy(alpha = random.nextFloat() * 0.28f + 0.05f)
                    else Color(0xFF8FA8FF).copy(alpha = random.nextFloat() * 0.16f + 0.03f),
                    radius = radius,
                    center = Offset(x, y),
                )
            }

            // rising bubbles
            bubbles.forEach { bubble ->
                val progress = (phase * bubble.speed + bubble.offset) % 1f
                val y = h * (1.05f - progress * 1.18f)
                val x = w * bubble.x + sin((progress * 6.283f) + bubble.offset * 9f) * bubble.drift
                drawCircle(
                    color = (if (dark) Color(0xFFB9D4FF) else Color(0xFF6F8DFF))
                        .copy(alpha = bubble.alpha * (if (dark) 1f else 0.4f) * (1f - progress * 0.25f)),
                    radius = bubble.size.dp.toPx(),
                    center = Offset(x, y),
                    style = Stroke(width = 1.1.dp.toPx()),
                )
            }

            // bottom waves
            val waveY = h * 0.88f
            val wave = Path().apply {
                moveTo(-10f, h)
                lineTo(-10f, waveY)
                var x = 0f
                while (x <= w + 20f) {
                    val y = waveY + sin((x / w) * 6.283f * 1.35f + phase * 6.283f) * 18.dp.toPx() +
                        sin((x / w) * 6.283f * 2.2f - phase * 3.4f) * 7.dp.toPx()
                    lineTo(x, y)
                    x += 12f
                }
                lineTo(w + 10f, h)
                close()
            }
            drawPath(
                wave,
                brush = Brush.verticalGradient(
                    listOf(
                        if (dark) OceanNight.copy(alpha = 0f) else Color(0x00FFFFFF),
                        if (dark) OceanNight.copy(alpha = 0.75f) else Color(0x99FFFFFF),
                        Abyss,
                    ),
                    startY = waveY - 24.dp.toPx(),
                    endY = h,
                ),
            )
            drawPath(
                wave,
                color = (if (dark) Color(0xFFFFFFFF) else Color(0xFF000000)).copy(alpha = 0.06f),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        content()
    }
}
