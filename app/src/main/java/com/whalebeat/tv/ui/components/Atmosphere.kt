package com.whalebeat.tv.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.whalebeat.tv.ui.theme.Abyss
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.DeepBlue
import com.whalebeat.tv.ui.theme.OceanNight
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * The app-wide "deep sea" backdrop.
 *
 * History, because this file has been rewritten twice for the same reason:
 *
 *  1. Originally one Canvas that rebuilt three gradient shaders, two Paths and 70
 *     random stars on *every* frame.
 *  2. Then moved behind `drawWithCache` -- which turned out not to help much:
 *     the cache only keeps the *objects*, so the GPU still re-rasterised a
 *     full-screen vertical gradient plus two large radial glows every frame.
 *     Measured on a 2560x1600 tablet: p50 22ms animated vs 14ms static, i.e.
 *     the "optimisation" was the single most expensive thing on screen.
 *  3. Now both layers are baked into textures:
 *       - the still backdrop (gradient + glows + beams + star dust) becomes one
 *         [ImageBitmap], replayed as a single blended quad;
 *       - the water band becomes a horizontally tileable strip, slid by its own
 *         width. The curve is built from sine terms with a whole number of
 *         cycles across the strip, so the wrap is seamless and no path is
 *         rebuilt per frame.
 *
 * Both textures are built at half resolution: they are nothing but soft
 * gradients, so upscaling is invisible and it quarters build cost and memory
 * (a 1080p TV holds a 960x540 backdrop, not a 1920x1080 one).
 *
 * Only the bubbles stay live, on a throttled ~30fps clock. 流畅模式 drops them.
 */

private data class Star(val x: Float, val y: Float, val radius: Float, val alpha: Float)

private data class Bubble(
    val x: Float,
    val size: Float,
    val speed: Float,
    val offset: Float,
    val alpha: Float,
    val drift: Float,
)

private const val PERIOD_NS = 24_000_000_000L    // one full bubble cycle

private const val BACKDROP_SCALE = 0.5f

private const val WAVE_BASE_CYCLES = 2f           // whole cycles across the strip
private const val WAVE_FINE_CYCLES = 5f

@Composable
fun OceanBackground(
    modifier: Modifier = Modifier,
    accent: Color = DeepBlue,
    content: @Composable BoxScope.() -> Unit,
) {
    val dark = AppTheme.isDark
    val reduced = AppTheme.reducedMotion

    val stars = remember(dark) {
        val random = Random(7)
        val count = if (dark) 70 else 34
        List(count) {
            Star(
                x = random.nextFloat(),
                y = random.nextFloat() * 0.85f,
                radius = random.nextFloat() * 1.1f + 0.3f,
                alpha = if (dark) random.nextFloat() * 0.28f + 0.05f
                else random.nextFloat() * 0.16f + 0.03f,
            )
        }
    }

    val bubbles = remember {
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

    // 0..1 clock. It advances once per frame: an artificial frame cap was tried
    // here and made things *worse* on measured hardware -- it does not reduce the
    // per-frame cost, it only presents fewer, older frames (a 30fps cap turned a
    // 14ms frame into a 28-30ms frame-time reading). The cheap textures are what
    // makes full rate affordable; 流畅模式 is the escape hatch for weak boxes.
    val phase = remember { mutableFloatStateOf(0f) }

    if (!reduced) {
        LaunchedEffect(Unit) {
            var start = -1L
            while (true) {
                withFrameNanos { now ->
                    if (start < 0) start = now
                    phase.floatValue = ((now - start) % PERIOD_NS).toFloat() / PERIOD_NS
                }
            }
        }
    }

    val customBg = AppTheme.backgroundPath
    // 换图后文件名不变，路径也就不再触发重组；Coil 也会按旧路径命中内存缓存。
    // 把版本号拼进 memoryCacheKey，保证每次换图都重新解码。
    val bgVersion = AppTheme.backgroundVersion
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Box(modifier.background(Abyss)) {
        when {
        customBg != null -> {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(ctx)
                    .data(java.io.File(customBg))
                    .memoryCacheKey("$customBg#$bgVersion")
                    .diskCachePolicy(coil.request.CachePolicy.DISABLED)
                    .build(),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // 轻蒙版：任何图片上当导航文字/卡片都能看清
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(
                                Color(0x66000000),
                                Color(0x33000000),
                                Color(0x73000000),
                            ),
                        ),
                    ),
            )
        }

        !dark -> {
            // 浅色皮肤默认背景：一张烘焙好的水下光影图。
            // 以前浅色默认是纯白渐变，胶囊的白色高亮在纯白底上几乎看不见。
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(
                    com.whalebeat.tv.R.drawable.bg_light_default,
                ),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        else -> {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val baked = bakeBackdrop(size, dark, accent, stars)
                    onDrawBehind {
                        drawImage(
                            image = baked,
                            dstSize = IntSize(
                                size.width.toInt().coerceAtLeast(1),
                                size.height.toInt().coerceAtLeast(1),
                            ),
                            filterQuality = FilterQuality.Low,
                        )
                    }
                },
        )

        if (!reduced) {
            val bubbleColour = if (dark) Color(0xFFB9D4FF) else Color(0xFF6F8DFF)

            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val bandTop = size.height * 0.88f - 30.dp.toPx()
                        val strip = bakeWaveStrip(
                            width = size.width,
                            bandHeight = size.height - bandTop,
                            dark = dark,
                        )
                        val stripWidth = size.width
                        val bandHeight = size.height - bandTop

                        onDrawBehind {
                            val p = phase.floatValue
                            val slide = (p * stripWidth) % stripWidth
                            clipRect(top = bandTop, bottom = size.height) {
                                val dst = IntSize(
                                    stripWidth.toInt().coerceAtLeast(1),
                                    bandHeight.toInt().coerceAtLeast(1),
                                )
                                drawImage(
                                    image = strip,
                                    dstOffset = IntOffset((-slide).toInt(), bandTop.toInt()),
                                    dstSize = dst,
                                    filterQuality = FilterQuality.Low,
                                )
                                drawImage(
                                    image = strip,
                                    dstOffset = IntOffset((stripWidth - slide).toInt(), bandTop.toInt()),
                                    dstSize = dst,
                                    filterQuality = FilterQuality.Low,
                                )
                            }
                            drawBubbles(bubbles, p, dark, bubbleColour)
                        }
                    },
            )
        }
        }
        }

        content()
    }
}

/**
 * Still backdrop: base gradient, two glow washes, two light beams and the star
 * dust, baked once per size/theme.
 */
private fun bakeBackdrop(
    size: Size,
    dark: Boolean,
    accent: Color,
    stars: List<Star>,
): ImageBitmap {
    val fullW = max(2, size.width.toInt())
    val fullH = max(2, size.height.toInt())
    val w = max(2, (fullW * BACKDROP_SCALE).toInt())
    val h = max(2, (fullH * BACKDROP_SCALE).toInt())

    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    val backdropColors = if (dark) {
        intArrayOf(0xFF07132C.toInt(), 0xFF050B1B.toInt(), Abyss.toArgbInt())
    } else {
        intArrayOf(0xFFFFFFFF.toInt(), 0xFFFBFCFD.toInt(), 0xFFF7F8FA.toInt())
    }
    paint.shader = LinearGradient(
        0f, 0f, 0f, h.toFloat(),
        backdropColors, floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

    val warmRadius = w * 0.62f
    paint.shader = RadialGradient(
        w * 0.78f, h * 0.08f, warmRadius,
        intArrayOf(
            accent.copy(alpha = if (dark) 0.30f else 0.055f).toArgbInt(),
            accent.copy(alpha = 0f).toArgbInt(),
        ),
        null,
        Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(w * 0.78f, h * 0.08f, warmRadius, paint)

    val coolRadius = w * 0.42f
    paint.shader = RadialGradient(
        w * 0.12f, h * 0.72f, coolRadius,
        intArrayOf(
            Aqua.copy(alpha = if (dark) 0.12f else 0.025f).toArgbInt(),
            Aqua.copy(alpha = 0f).toArgbInt(),
        ),
        null,
        Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(w * 0.12f, h * 0.72f, coolRadius, paint)

    paint.shader = LinearGradient(
        0f, 0f, 0f, h * 0.75f,
        intArrayOf(if (dark) 0x0AFFFFFF else 0x0B6F8DFF, 0x00000000),
        null,
        Shader.TileMode.CLAMP,
    )
    canvas.drawPath(
        AndroidPath().apply {
            moveTo(w * 0.18f, -h * 0.08f)
            lineTo(w * 0.28f, -h * 0.08f)
            lineTo(w * 0.55f, h * 0.75f)
            lineTo(w * 0.42f, h * 0.75f)
            close()
        },
        paint,
    )

    paint.shader = LinearGradient(
        0f, 0f, 0f, h * 0.66f,
        intArrayOf(if (dark) 0x06FFFFFF else 0x066F8DFF, 0x00000000),
        null,
        Shader.TileMode.CLAMP,
    )
    canvas.drawPath(
        AndroidPath().apply {
            moveTo(w * 0.60f, -h * 0.10f)
            lineTo(w * 0.67f, -h * 0.10f)
            lineTo(w * 0.82f, h * 0.66f)
            lineTo(w * 0.72f, h * 0.66f)
            close()
        },
        paint,
    )

    paint.shader = null
    val starColor = if (dark) 0xFFFFFFFF.toInt() else 0xFF8FA8FF.toInt()
    stars.forEach { star ->
        paint.color = starColor
        paint.alpha = (star.alpha * 255).toInt().coerceIn(0, 255)
        canvas.drawCircle(star.x * w, star.y * h, star.radius * BACKDROP_SCALE, paint)
    }
    paint.alpha = 255

    return bitmap.asImageBitmap()
}

/**
 * Water band, baked as a strip that tile-wraps on itself.
 *
 * The curve uses whole cycles across the strip width (2 and 5), so shifting the
 * texture horizontally by exactly one strip width lands the same pixels -- the
 * travelling wave comes from sliding the texture, not from rebuilding a path.
 */
private fun Density.bakeWaveStrip(width: Float, bandHeight: Float, dark: Boolean): ImageBitmap {
    val w = max(2, (width * BACKDROP_SCALE).toInt())
    val h = max(2, (bandHeight * BACKDROP_SCALE).toInt())

    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Where the curve sits inside this strip: the band starts 30dp above the
    // water line, and the wave rides +/-25dp around it.
    val waveY = h * 0.55f
    val ampA = 18.dp.toPx() * BACKDROP_SCALE
    val ampB = 7.dp.toPx() * BACKDROP_SCALE

    fun curveY(fx: Float): Float {
        val a = sin(2f * PI.toFloat() * WAVE_BASE_CYCLES * fx) * ampA
        val b = sin(2f * PI.toFloat() * WAVE_FINE_CYCLES * fx) * ampB
        return waveY + a + b
    }

    val steps = w / 8
    val fill = AndroidPath().apply {
        moveTo(0f, h.toFloat())
        lineTo(0f, curveY(0f))
        for (i in 1..steps) {
            val fx = i.toFloat() / steps
            lineTo(fx * w, curveY(fx))
        }
        lineTo(w.toFloat(), h.toFloat())
        close()
    }

    paint.shader = LinearGradient(
        0f, curveY(0f) - ampA * 2f, 0f, h.toFloat(),
        intArrayOf(
            OceanNight.copy(alpha = if (dark) 0.75f else 1f).toArgbInt().let {
                if (dark) it else 0x99FFFFFF.toInt()
            },
            Abyss.toArgbInt(),
        ),
        floatArrayOf(0.15f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawPath(fill, paint)

    paint.shader = null
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = max(1f, 1.dp.toPx() * BACKDROP_SCALE)
    paint.color = if (dark) 0x15FFFFFF else 0x22000000
    val edge = AndroidPath().apply {
        moveTo(0f, curveY(0f))
        for (i in 1..steps) {
            val fx = i.toFloat() / steps
            lineTo(fx * w, curveY(fx))
        }
    }
    canvas.drawPath(edge, paint)

    return bitmap.asImageBitmap()
}

private fun Color.toArgbInt(): Int =
    android.graphics.Color.argb(
        (alpha * 255).toInt(),
        (red * 255).toInt(),
        (green * 255).toInt(),
        (blue * 255).toInt(),
    )

private fun DrawScope.drawBubbles(
    bubbles: List<Bubble>,
    phase: Float,
    dark: Boolean,
    colour: Color,
) {
    val w = size.width
    val h = size.height
    val strokeWidth = 1.1.dp.toPx()
    bubbles.forEach { bubble ->
        val progress = (phase * bubble.speed + bubble.offset) % 1f
        val y = h * (1.05f - progress * 1.18f)
        val x = w * bubble.x + sin((progress * 6.283f) + bubble.offset * 9f) * bubble.drift
        drawCircle(
            color = colour.copy(alpha = bubble.alpha * (if (dark) 1f else 0.4f) * (1f - progress * 0.25f)),
            radius = bubble.size.dp.toPx(),
            center = androidx.compose.ui.geometry.Offset(x, y),
            style = Stroke(width = strokeWidth),
        )
    }
}
