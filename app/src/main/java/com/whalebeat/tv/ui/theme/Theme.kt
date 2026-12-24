package com.whalebeat.tv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A single source of truth for the two visual skins. The color properties below
 * deliberately read this state, so every screen recomposes when the skin flips.
 */
object AppTheme {
    var isDark by mutableStateOf(false)

    /**
     * Global text scale. Applied through LocalDensity.fontScale so the ~120
     * hard-coded sp sizes across the screens all follow it without edits.
     */
    var fontScale by mutableFloatStateOf(1.15f)

    /** 流畅模式: keeps the still backdrop but stops the animated layer. */
    var reducedMotion by mutableStateOf(false)

    /** 顶栏那只小桌宠（设置按钮左边）的开关。 */
    var petEnabled by mutableStateOf(true)

    /** 自定义主题背景图的本地绝对路径；null 表示使用默认深海/纸感背景。 */
    var backgroundPath by mutableStateOf<String?>(null)

    /**
     * 背景图版本号：每次换图（选图 / 扫码上传 / 恢复默认）都自增。
     *
     * 自定义背景固定写同一个文件名，第二次换图时路径没变，Compose 不会重组、
     * Coil 也会命中旧缓存，壁纸看起来"换不掉"。带上版本号强制重新解码。
     */
    var backgroundVersion by mutableIntStateOf(0)

    /**
     * 局域网语音 API 的开关。关掉就停止监听 8765（不占端口、不起线程），
     * 播放和界面完全不受影响；需要外部控制时再打开即可。
     */
    var apiEnabled by mutableStateOf(true)

    /**
     * Strength of the blurred album backdrop on the player page, 0..100.
     * 0 draws the cover almost sharp, 100 is a heavy wash. It is a real render
     * switch, not a cosmetic one: the value picks both the downsample size and
     * the box-blur radius used when the backdrop bitmap is baked.
     */
    var lyricBlur by mutableIntStateOf(96)

    /**
     * MV 版本偏好。同一首歌在酷狗里经常有好几支 MV（原版 / KTV 版 /
     * 演唱会版），歌单逐首匹配时按这个偏好挑；false = 原版优先，
     * true = KTV 优先。只影响匹配，不影响搜索抽屉里手选的结果。
     */
    var mvKtvFirst by mutableStateOf(false)

    /**
     * KTV 页歌词的整体偏移，单位毫秒，范围 ±2000、步进 500。
     *
     * 正数 = 字幕提前出（时间轴整体往前挪）。各家 MV 和原曲的起唱点常差半秒到
     * 一秒，跟着 MV 画面唱时用得上；这个值直接加在音频位置上，不写进歌词本身。
     */
    var lyricOffsetMs by mutableLongStateOf(0L)

    /**
     * KTV 页歌词字号倍率，1.0 = 主句 48sp / 下一句 27sp。
     *
     * 电视观看距离远，又常被 MV 画面抢注意力，默认给了比播放页更大的字；
     * 觉得还不够或嫌挤，在设置里四档调。
     */
    var ktvLyricScale by mutableFloatStateOf(1f)

    val fontScaleOptions = listOf(1.0f to "标准", 1.15f to "大", 1.3f to "特大")
}

/**
 * 流畅模式下的动画退化：打开「流畅模式」时，所有 tween 动画退化成 snap（瞬时到位），
 * 弱机器上不再为焦点缩放、抽屉滑入、卡片翻面这类装饰动画付出动画帧。
 *
 * 用法：`animateFloatAsState(target, motionSpec(tween(150)), label = "x")`
 */
@Composable
fun <T> motionSpec(spec: AnimationSpec<T>): AnimationSpec<T> =
    if (AppTheme.reducedMotion) snap() else spec

// ---------------------------------------------------------------------------
// Dark "deep sea" palette
// ---------------------------------------------------------------------------
private val DarkAbyss = Color(0xFF0A0A0A)
private val DarkOceanNight = Color(0xFF121212)
private val DarkMidnight = Color(0xFF1A1A1A)
private val DarkWhaleBlue = Color(0xFFF2F2F2)
private val DarkIceBlue = Color(0xFFD6D6D6)
private val DarkAqua = Color(0xFFFFFFFF)
private val DarkFoam = Color(0xFFF7F7F7)
private val DarkMist = Color(0xFFA8A8A8)
private val DarkDim = Color(0xFF747474)
private val DarkLine = Color(0x24FFFFFF)

// ---------------------------------------------------------------------------
// Light "paper" palette
// ---------------------------------------------------------------------------
private val LightAbyss = Color(0xFFF6F6F6)
private val LightOceanNight = Color(0xFFFFFFFF)
private val LightMidnight = Color(0xFFEFEFEF)
private val LightWhaleBlue = Color(0xFF111111)
private val LightIceBlue = Color(0xFF333333)
private val LightAqua = Color(0xFF000000)
private val LightFoam = Color(0xFF111111)
private val LightMist = Color(0xFF4A4A4A)
private val LightDim = Color(0xFF8A8A8A)
private val LightLine = Color(0x1A000000)

val Abyss: Color get() = if (AppTheme.isDark) DarkAbyss else LightAbyss
val OceanNight: Color get() = if (AppTheme.isDark) DarkOceanNight else LightOceanNight
val Midnight: Color get() = if (AppTheme.isDark) DarkMidnight else LightMidnight
val DeepBlue: Color get() = if (AppTheme.isDark) Color(0xFFF2F2F2) else Color(0xFF111111)
val WhaleBlue: Color get() = if (AppTheme.isDark) DarkWhaleBlue else LightWhaleBlue
val IceBlue: Color get() = if (AppTheme.isDark) DarkIceBlue else LightIceBlue
val Aqua: Color get() = if (AppTheme.isDark) DarkAqua else LightAqua
val Foam: Color get() = if (AppTheme.isDark) DarkFoam else LightFoam
val Mist: Color get() = if (AppTheme.isDark) DarkMist else LightMist
val Dim: Color get() = if (AppTheme.isDark) DarkDim else LightDim
val Coral: Color get() = if (AppTheme.isDark) Color(0xFFFF8A8A) else Color(0xFFB3261E)
val Gold: Color get() = if (AppTheme.isDark) Color(0xFFD0D0D0) else Color(0xFF5A5A5A)
val Glass: Color get() = if (AppTheme.isDark) Color(0x14FFFFFF) else Color(0x0B101828)
val GlassStrong: Color get() = if (AppTheme.isDark) Color(0x22FFFFFF) else Color(0x14101828)
val Line: Color get() = if (AppTheme.isDark) DarkLine else LightLine

// 卡片底：两套皮肤统一成半透明，浅色皮肤以前是纯不透明白，和深海皮肤的玻璃感不一致。
val CardTop: Color get() = if (AppTheme.isDark) Color(0x1FFFFFFF) else Color(0xD9FFFFFF)
val CardBottom: Color get() = if (AppTheme.isDark) Color(0x0AFFFFFF) else Color(0xB8FFFFFF)
val NavGlass: Color get() = if (AppTheme.isDark) Color(0x26FFFFFF) else Color(0x14101828)
val HoverGlass: Color get() = if (AppTheme.isDark) Color(0x14FFFFFF) else Color(0x0A101828)
val PlayerTop: Color get() = if (AppTheme.isDark) Color(0xE60A0A0A) else Color(0xF2F6F6F6)
val PlayerMid: Color get() = if (AppTheme.isDark) Color(0xF0121212) else Color(0xFAEFEFEF)
val PlayerBottom: Color get() = if (AppTheme.isDark) Color(0xFF0A0A0A) else Color(0xFFF6F6F6)
val TopBarStart: Color get() = if (AppTheme.isDark) Color(0xE60A0A0A) else Color(0xF2F6F6F6)
val TopBarMid: Color get() = if (AppTheme.isDark) Color(0xB30A0A0A) else Color(0xD9F6F6F6)

private val DarkColors = darkColorScheme(
    primary = DarkWhaleBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2A2A2A),
    onPrimaryContainer = DarkFoam,
    secondary = DarkAqua,
    onSecondary = Color(0xFF111111),
    tertiary = Color(0xFFBDBDBD),
    background = DarkAbyss,
    onBackground = DarkFoam,
    surface = DarkOceanNight,
    onSurface = DarkFoam,
    surfaceVariant = Color(0xFF242424),
    onSurfaceVariant = DarkMist,
    outline = Color(0x33FFFFFF),
    error = Color(0xFFFF8A8A),
)

private val LightColors = lightColorScheme(
    primary = LightWhaleBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8E8E8),
    onPrimaryContainer = Color(0xFF111111),
    secondary = LightAqua,
    onSecondary = Color.White,
    tertiary = Color(0xFF6B6B6B),
    background = LightAbyss,
    onBackground = LightFoam,
    surface = LightOceanNight,
    onSurface = LightFoam,
    surfaceVariant = Color(0xFFEFEFEF),
    onSurfaceVariant = LightMist,
    outline = Color(0x33000000),
    error = Color(0xFFB3261E),
)

private val AppTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 54.sp,
        lineHeight = 62.sp,
        letterSpacing = (-1).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        lineHeight = 50.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 38.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 23.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 25.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.3.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun WhaleBeatTheme(content: @Composable () -> Unit) {
    val base = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density = base.density, fontScale = AppTheme.fontScale),
    ) {
        MaterialTheme(
            colorScheme = if (AppTheme.isDark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
