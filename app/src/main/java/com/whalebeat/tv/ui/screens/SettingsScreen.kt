package com.whalebeat.tv.ui.screens

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whalebeat.tv.BuildConfig
import com.whalebeat.tv.api.ApiServer
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.CardBottom
import com.whalebeat.tv.ui.theme.CardTop
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue
import kotlinx.coroutines.delay

/**
 * Everything that used to hide behind the day/night icon, plus the knobs the
 * player page needs. All of it is written straight into the same
 * `whale_settings` file MainActivity reads on cold start, so a change survives
 * the process being killed by the TV launcher.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    restoreFocus: FocusRequester,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("whale_settings", 0) }
    var showApiSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { restoreFocus.requestFocus() }
    }

    Row(
        Modifier
            .fillMaxSize()
            .padding(start = 44.dp, end = 44.dp, top = 16.dp, bottom = 24.dp),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(CardTop.copy(alpha = if (AppTheme.isDark) 0.10f else 0.7f))
                        .border(1.dp, Line, CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onBack,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = Foam, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("设置", color = Foam, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
                    Text(
                        "外观与播放页的调节都在这里",
                        color = Dim,
                        fontSize = 12.sp,
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            SettingsGroup {
                SettingsRow(
                    title = "主题",
                    hint = "播放页固定深色，其余页面跟随这里",
                ) {
                    Segmented(
                        options = listOf("浅色", "深海"),
                        selected = if (AppTheme.isDark) 1 else 0,
                        firstChipFocus = restoreFocus,
                        onSelect = { i ->
                            AppTheme.isDark = i == 1
                            prefs.edit().putBoolean("dark_theme", AppTheme.isDark).apply()
                        },
                    )
                }

                SettingsRow(
                    title = "字号",
                    hint = "全局文字缩放，列表与标题同时生效",
                ) {
                    Segmented(
                        options = AppTheme.fontScaleOptions.map { it.second },
                        selected = AppTheme.fontScaleOptions.indexOfFirst { it.first == AppTheme.fontScale }
                            .coerceAtLeast(0),
                        onSelect = { i ->
                            AppTheme.fontScale = AppTheme.fontScaleOptions[i].first
                            prefs.edit().putFloat("font_scale", AppTheme.fontScale).apply()
                        },
                    )
                }

                SettingsRow(
                    title = "流畅模式",
                    hint = "关掉首页水波动画；机器吃力的电视建议开启",
                ) {
                    Segmented(
                        options = listOf("关闭", "开启"),
                        selected = if (AppTheme.reducedMotion) 1 else 0,
                        onSelect = { i ->
                            AppTheme.reducedMotion = i == 1
                            prefs.edit().putBoolean("reduced_motion", AppTheme.reducedMotion).apply()
                        },
                    )
                }

                SettingsRow(
                    title = "桌宠",
                    hint = "顶栏设置按钮左边那只小鲸鱼；关掉只影响动画，不影响播放",
                ) {
                    Segmented(
                        options = listOf("关闭", "开启"),
                        selected = if (AppTheme.petEnabled) 1 else 0,
                        onSelect = { i ->
                            AppTheme.petEnabled = i == 1
                            prefs.edit().putBoolean("pet_enabled", AppTheme.petEnabled).apply()
                        },
                    )
                }

                SettingsRow(
                    title = "MV 优先版本",
                    hint = "同一首歌有多支 MV 时，歌单逐首匹配优先挑哪一类",
                ) {
                    Segmented(
                        options = listOf("原版优先", "KTV 优先"),
                        selected = if (AppTheme.mvKtvFirst) 1 else 0,
                        onSelect = { i ->
                            AppTheme.mvKtvFirst = i == 1
                            prefs.edit().putBoolean("mv_ktv_first", AppTheme.mvKtvFirst).apply()
                        },
                    )
                }

                SettingsRow(
                    title = "KTV 字幕偏移",
                    hint = "KTV 页控制条里用 − / + 微调，±2 秒内每档 0.5 秒；正数 = 字幕提前",
                ) {
                    Text(
                        text = "%+.1f s".format(AppTheme.lyricOffsetMs / 1000f),
                        color = if (AppTheme.isDark) Color.White else Color(0xFF101828),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                SettingsRow(
                    title = "歌词页背景模糊",
                    hint = "0 最清晰、100 最模糊；左 / 右微调，OK 快速切换档位",
                ) {
                    BlurControl(
                        value = AppTheme.lyricBlur,
                        onChange = { v ->
                            AppTheme.lyricBlur = v
                            prefs.edit().putInt("lyric_blur", v).apply()
                        },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // "关于鲸歌" and the LAN API credentials used to live at the bottom of
            // 我的, which meant scrolling past every playlist to reach them and
            // duplicating the font/motion toggles that already live above. They
            // belong here.
            SettingsGroup {
                SettingsRow(
                    title = "关于鲸歌",
                    hint = "v${BuildConfig.VERSION_NAME} · 开源（GPL-3.0）· GitHub 2539421072/WhaleBeat",
                ) {
                    Text("KuGouMusicApi", color = Dim, fontSize = 11.sp)
                }
                SettingsRow(
                    title = "局域网语音 API",
                    hint = if (AppTheme.apiEnabled) {
                        "已开启 · ${ApiServer.statusLine()}"
                    } else {
                        "已关闭 · 不监听端口、不占线程，外部指令不会再被应答"
                    },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Segmented(
                            options = listOf("关闭", "开启"),
                            selected = if (AppTheme.apiEnabled) 1 else 0,
                            onSelect = { i ->
                                val on = i == 1
                                AppTheme.apiEnabled = on
                                prefs.edit().putBoolean("api_enabled", on).apply()
                                // 立刻生效：打开就开始监听，关掉马上释放端口。
                                if (on) {
                                    ApiServer.start(context.applicationContext)
                                } else {
                                    ApiServer.stop()
                                }
                            },
                        )
                        if (AppTheme.apiEnabled) {
                            Spacer(Modifier.width(10.dp))
                            TvButton(
                                text = "地址与 Token",
                                onClick = { showApiSheet = true },
                                primary = true,
                                compact = true,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "数据与音频版权归酷狗音乐所有，仅供个人学习与本地使用。",
                color = Dim,
                fontSize = 11.sp,
            )
        }
    }

    if (showApiSheet) {
        ApiInfoSheet(onDismiss = { showApiSheet = false })
    }
}

/**
 * Full-screen readout for the LAN API credentials. A 1080p TV shows 10sp text
 * from three metres away as a smudge, so this repeats the same values at a size
 * that can actually be read while typing them into another device.
 */
@Composable
private fun ApiInfoSheet(onDismiss: () -> Unit) {
    BackHandler { onDismiss() }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { closeFocus.requestFocus() }

    val veil = if (AppTheme.isDark) Color(0xFF070C16) else Color(0xFFF7F9FC)
    val cardSolid = if (AppTheme.isDark) Color(0xFF0E1626) else Color(0xFFFFFFFF)

    Box(
        Modifier
            .fillMaxSize()
            // Opaque, not a 90% scrim: at 0xE6 the page underneath still showed
            // through and every white-on-dark element left a ghost, which read as
            // a rendering bug rather than a modal.
            .background(veil)
            // Focus trap: there is a single button behind this scrim, so any
            // d-pad press just puts the focus back on it instead of letting the
            // selection wander into the list underneath.
            .onPreviewKeyEvent { event ->
                val isDpad = event.key == Key.DirectionUp || event.key == Key.DirectionDown ||
                    event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                if (isDpad && event.type == KeyEventType.KeyDown) {
                    closeFocus.requestFocus()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(760.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(cardSolid)
                .border(1.dp, Line, RoundedCornerShape(26.dp))
                .padding(32.dp),
        ) {
            Text("局域网语音 API", color = Foam, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "在手机或电脑上带着 Token 请求下面的地址即可控制播放。",
                color = Mist,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(22.dp))

            Text("地址", color = WhaleBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(
                ApiServer.baseUrl(),
                color = Foam,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 40.sp,
            )
            Spacer(Modifier.height(18.dp))

            Text("Token", color = WhaleBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(
                ApiServer.token,
                color = Foam,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 34.sp,
            )
            Spacer(Modifier.height(18.dp))

            Text(
                "示例：\ncurl \"${ApiServer.baseUrl()}/api/v1/status?token=${ApiServer.token}\"",
                color = Dim,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(
                    text = "关闭",
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(closeFocus),
                    primary = true,
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(CardTop, CardBottom)))
            .border(1.dp, Line, RoundedCornerShape(22.dp))
            .padding(vertical = 6.dp),
    ) {
        content()
    }
}

@Composable
private fun SettingsRow(
    title: String,
    hint: String,
    content: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Foam, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(hint, color = Dim, fontSize = 11.sp)
        }
        Spacer(Modifier.width(18.dp))
        content()
    }
}

@Composable
private fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    firstChipFocus: FocusRequester? = null,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (AppTheme.isDark) Color(0x14FFFFFF) else Color(0x0B101828))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val on = i == selected
            Box(
                Modifier
                    .then(if (i == 0 && firstChipFocus != null) Modifier.focusRequester(firstChipFocus) else Modifier)
                    .height(32.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        when {
                            on -> WhaleBlue
                            focused -> if (AppTheme.isDark) Color(0x2EFFFFFF) else Color(0x14101828)
                            else -> Color.Transparent
                        },
                    )
                    .border(
                        if (focused) 2.dp else 0.dp,
                        if (focused) {
                            if (AppTheme.isDark) Color.White else WhaleBlue
                        } else {
                            Color.Transparent
                        },
                        RoundedCornerShape(50),
                    )
                    .clickable(interactionSource = interaction, indication = null) { onSelect(i) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = when {
                        on -> if (AppTheme.isDark) Color(0xFF111111) else Color.White
                        focused -> Foam
                        else -> Mist
                    },
                    fontSize = 12.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun BlurControl(value: Int, onChange: (Int) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "blurFocus")

    Row(
        Modifier
            .width(280.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(if (focused) (if (AppTheme.isDark) Color(0x1FFFFFFF) else Color(0x0F101828)) else Color.Transparent)
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) {
                    if (AppTheme.isDark) Color.White else WhaleBlue
                } else {
                    Color.Transparent
                },
                RoundedCornerShape(50),
            )
            .focusable(interactionSource = interaction)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { onChange((value - 5).coerceIn(0, 100)); true }
                    Key.DirectionRight -> { onChange((value + 5).coerceIn(0, 100)); true }
                    Key.DirectionCenter -> {
                        val presets = listOf(0, 20, 35, 55, 80, 100)
                        onChange(presets.firstOrNull { it > value } ?: 0)
                        true
                    }
                    else -> false
                }
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.weight(1f).height(16.dp)) {
            val h = 4.dp.toPx()
            val cy = size.height / 2
            drawRoundRect(
                color = if (AppTheme.isDark) Color(0x33FFFFFF) else Color(0x22000000),
                topLeft = Offset(0f, cy - h / 2),
                size = Size(size.width, h),
                cornerRadius = CornerRadius(h / 2),
            )
            val frac = value / 100f
            drawRoundRect(
                color = if (AppTheme.isDark) Color.White else Color(0xFF111111),
                topLeft = Offset(0f, cy - h / 2),
                size = Size((size.width * frac).coerceAtLeast(1f), h),
                cornerRadius = CornerRadius(h / 2),
            )
            drawCircle(
                color = if (AppTheme.isDark) Color.White else Color(0xFF111111),
                radius = (3.5f + glow * 1.5f).dp.toPx(),
                center = Offset(size.width * frac, cy),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text("$value%", color = if (focused) Foam else Mist, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
