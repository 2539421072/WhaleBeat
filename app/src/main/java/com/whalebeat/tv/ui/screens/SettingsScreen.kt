package com.whalebeat.tv.ui.screens

import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whalebeat.tv.BuildConfig
import com.whalebeat.tv.CrashLogger
import com.whalebeat.tv.api.ApiServer
import com.whalebeat.tv.api.ThemeUploadServer
import com.whalebeat.tv.data.AudioQuality
import com.whalebeat.tv.ui.components.QrCode
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.theme.AppTheme
import com.whalebeat.tv.ui.theme.CardBottom
import com.whalebeat.tv.ui.theme.CardTop
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue
import com.whalebeat.tv.ui.theme.motionSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    navFocus: FocusRequester,
    autoFocus: Boolean = true,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("whale_settings", 0) }
    var showApiSheet by remember { mutableStateOf(false) }
    var showBgSheet by remember { mutableStateOf(false) }
    var showCrashSheet by remember { mutableStateOf(false) }
    var bgError by remember { mutableStateOf<String?>(null) }
    // 播放音质：默认「无损优先」，写进 whale_settings，KuGouClient 每次解析播放地址时读。
    var quality by remember { mutableStateOf(AudioQuality.fromKey(prefs.getString("audio_quality", null))) }
    var crashLogs by remember { mutableStateOf(CrashLogger.logs(context)) }

    fun applyBackground(path: String) {
        AppTheme.backgroundPath = path
        prefs.edit().putString("custom_bg", path).apply()
    }

    // 系统文件管理器选图：复制到应用私有目录，避免重启/撤权后图片失效
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val ok = runCatching {
                val dest = ThemeUploadServer.backgroundFile(context)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                    true
                } ?: false
            }.getOrDefault(false)
            if (ok) {
                bgError = null
                applyBackground(ThemeUploadServer.backgroundFile(context).absolutePath)
            } else {
                bgError = "读取图片失败，换一张试试"
            }
        }
    }

    // 从胶囊点进来时不抢焦点（焦点留在胶囊按钮上），用户按方向键自己进设置页。
    LaunchedEffect(Unit) {
        if (!autoFocus) return@LaunchedEffect
        delay(150)
        runCatching { restoreFocus.requestFocus() }
    }

    Row(
        Modifier
            .fillMaxSize()
            .padding(start = 44.dp, end = 44.dp, top = 16.dp, bottom = 24.dp),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(12.dp))

            SettingsGroup {
                SettingsRow(
                    title = "主题",
                    hint = "播放页固定深色，其余页面跟随这里",
                ) {
                    Segmented(
                        options = listOf("浅色", "深海"),
                        selected = if (AppTheme.isDark) 1 else 0,
                        firstChipFocus = restoreFocus,
                        leftFocus = navFocus,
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
                        leftFocus = navFocus,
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
                    hint = "关掉全部装饰动画：页面转场、卡片翻面、实时模糊、焦点缩放、首页水波；机器吃力的电视建议开启",
                ) {
                    Segmented(
                        options = listOf("关闭", "开启"),
                        selected = if (AppTheme.reducedMotion) 1 else 0,
                        leftFocus = navFocus,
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
                        leftFocus = navFocus,
                        onSelect = { i ->
                            AppTheme.petEnabled = i == 1
                            prefs.edit().putBoolean("pet_enabled", AppTheme.petEnabled).apply()
                        },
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

                SettingsRow(
                    title = "主题背景",
                    hint = when {
                        bgError != null -> bgError!!
                        AppTheme.backgroundPath != null -> "已使用自定义背景图，可在主页看到"
                        else -> "默认深海 / 纸感背景；也可以选图或手机扫码上传自己的图片"
                    },
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvButton(
                            text = "选择图片",
                            onClick = { runCatching { pickImage.launch(arrayOf("image/*")) } },
                            primary = AppTheme.backgroundPath == null,
                            compact = true,
                            modifier = Modifier
                                .focusProperties { left = navFocus }
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                        runCatching { navFocus.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                },
                        )
                        TvButton(
                            text = "扫码上传",
                            onClick = { showBgSheet = true },
                            primary = false,
                            compact = true,
                        )
                        if (AppTheme.backgroundPath != null) {
                            TvButton(
                                text = "恢复默认",
                                onClick = {
                                    AppTheme.backgroundPath = null
                                    prefs.edit().remove("custom_bg").apply()
                                    runCatching { ThemeUploadServer.backgroundFile(context).delete() }
                                },
                                primary = false,
                                compact = true,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            SettingsGroup {
                SettingsRow(
                    title = "播放音质",
                    hint = when (quality) {
                        AudioQuality.Best -> "从蝰蛇超清开始往下试；拿不到自动降档"
                        AudioQuality.HiRes -> "优先 Hi-Res，往下依次无损 / 320 / 128"
                        AudioQuality.Lossless -> "默认档：优先无损，往下依次 320 / 128"
                        AudioQuality.Q320 -> "最高 320kbps；拿不到就降到 128"
                        AudioQuality.Q128 -> "只用 128kbps，省流"
                    },
                ) {
                    Segmented(
                        options = AudioQuality.values().map { it.label },
                        leftFocus = navFocus,
                        selected = AudioQuality.values().indexOf(quality).coerceAtLeast(0),
                        onSelect = { i ->
                            val picked = AudioQuality.values()[i]
                            quality = picked
                            prefs.edit().putString("audio_quality", picked.key).apply()
                        },
                    )
                }

                SettingsRow(
                    title = "崩溃日志",
                    hint = crashLogs.firstOrNull()?.let { file ->
                        val summary = CrashLogger.summarize(file)
                        "最近一次：${if (summary.length > 48) summary.take(48) + "…" else summary}"
                    } ?: "暂无崩溃记录",
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvButton(
                            text = "查看",
                            onClick = { showCrashSheet = true },
                            primary = crashLogs.isNotEmpty(),
                            compact = true,
                            modifier = Modifier
                                .focusProperties { left = navFocus }
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                        runCatching { navFocus.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                },
                        )
                        if (crashLogs.isNotEmpty()) {
                            TvButton(
                                text = "清空",
                                onClick = {
                                    CrashLogger.clear(context)
                                    crashLogs = CrashLogger.logs(context)
                                },
                                primary = false,
                                compact = true,
                            )
                        }
                    }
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
                            leftFocus = navFocus,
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
    if (showBgSheet) {
        BackgroundUploadSheet(
            onApplied = { path -> bgError = null; applyBackground(path) },
            onDismiss = { showBgSheet = false },
        )
    }
    if (showCrashSheet) {
        CrashLogSheet(onDismiss = { showCrashSheet = false })
    }
}

/** 手机扫码上传主题背景：本地起一个临时上传页，电视上展示对应二维码。 */
@Composable
private fun BackgroundUploadSheet(
    onApplied: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler { onDismiss() }
    val context = LocalContext.current
    val closeFocus = remember { FocusRequester() }
    var uploadUrl by remember { mutableStateOf("") }
    var uploaded by remember { mutableStateOf(false) }
    val appliedRef = remember { androidx.compose.runtime.mutableStateOf(onApplied) }
    appliedRef.value = onApplied
    androidx.compose.runtime.DisposableEffect(Unit) {
        uploadUrl = runCatching {
            ThemeUploadServer.start(context.applicationContext) { path ->
                uploaded = true
                appliedRef.value(path)
            }
        }.getOrDefault("")
        onDispose { runCatching { ThemeUploadServer.stop() } }
    }
    LaunchedEffect(Unit) { closeFocus.requestFocus() }

    val veil = Color(0xE6070C16)
    val cardSolid = if (AppTheme.isDark) Color(0xFF0E1626) else Color(0xFFFFFFFF)
    Box(
        Modifier
            .fillMaxSize()
            .background(veil)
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
                .width(620.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(cardSolid)
                .border(1.dp, Line, RoundedCornerShape(26.dp))
                .padding(horizontal = 32.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("扫码上传主题背景", color = Foam, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "用手机扫下面二维码（需与电视连同一个 Wi-Fi），在网页里选一张图片上传，电视上的背景会立刻更换。",
                color = Mist,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(18.dp))
            if (uploadUrl.isNotBlank()) {
                QrCode(text = uploadUrl, modifier = Modifier.size(230.dp), sizePx = 640)
                Spacer(Modifier.height(10.dp))
                Text(uploadUrl, color = Dim, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (uploaded) "已收到图片并应用！手机端还会显示“上传成功”" else "等待手机上传…",
                    color = if (uploaded) Color(0xFF4FE3FF) else Mist,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Text("局域网服务启动失败，请改用「选择图片」", color = Color(0xFFFF7A90), fontSize = 14.sp)
            }
            Spacer(Modifier.height(20.dp))
            TvButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.focusRequester(closeFocus),
                primary = true,
                compact = true,
            )
        }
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
    leftFocus: FocusRequester? = null,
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
                    // 行内第一个按钮按左键：跳回胶囊，而不是串到上一行 / 下一行的按钮上。
                    // focusProperties.left 在这台设备的 Compose 上实测不生效（焦点照样串行），
                    // 所以再叠一层按键拦截兜底。
                    .then(
                        if (i == 0 && leftFocus != null) {
                            Modifier
                                .focusProperties { left = leftFocus }
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                        runCatching { leftFocus.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                }
                        } else {
                            Modifier
                        },
                    )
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
                            // 已选中的深色胶囊上用白色选框，未选中的浅底上用鲸蓝，避免选框与底色同色而“消失”
                            if (on) Color.White else if (AppTheme.isDark) Color.White else WhaleBlue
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
                        on -> Color.White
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
    val glow by animateFloatAsState(if (focused) 1f else 0f, motionSpec(tween(140)), label = "blurFocus")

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

/**
 * 崩溃日志查看面板：最新一条在前，可以翻看历史（最多保留 10 条）。
 * 文本区自己吃上下键做滚动，返回键直接关闭。
 */
@Composable
private fun CrashLogSheet(onDismiss: () -> Unit) {
    BackHandler { onDismiss() }
    val context = LocalContext.current
    val closeFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val logs = remember { CrashLogger.logs(context) }
    var index by remember { mutableStateOf(0) }
    val current = logs.getOrNull(index)
    val scroll = rememberScrollState()
    val textInteraction = remember { MutableInteractionSource() }
    val textFocused by textInteraction.collectIsFocusedAsState()

    LaunchedEffect(index) { scroll.scrollTo(0) }
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { closeFocus.requestFocus() }
    }

    val veil = if (AppTheme.isDark) Color(0xFF070C16) else Color(0xFFF7F9FC)
    val cardSolid = if (AppTheme.isDark) Color(0xFF0E1626) else Color(0xFFFFFFFF)

    Box(
        Modifier
            .fillMaxSize()
            .background(veil)
            .onPreviewKeyEvent { event ->
                val isDpad = event.key == Key.DirectionUp || event.key == Key.DirectionDown ||
                    event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                // 没有日志时面板里只有「关闭」一个可聚焦的东西：方向键一律把焦点按回它。
                if (isDpad && event.type == KeyEventType.KeyDown && current == null) {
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
                .width(920.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(cardSolid)
                .border(1.dp, Line, RoundedCornerShape(26.dp))
                .padding(30.dp),
        ) {
            Text("崩溃日志", color = Foam, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (logs.isEmpty()) {
                    "还没有崩溃记录。App 异常退出时会把设备信息和完整堆栈写到本机，下次打开可以在这里查看。"
                } else {
                    "共 ${logs.size} 条（最多保留最近 10 条）· 正在看第 ${index + 1} 条"
                },
                color = Mist,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(16.dp))

            if (current != null) {
                val body = remember(current) { CrashLogger.readText(current) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (AppTheme.isDark) Color(0x14FFFFFF) else Color(0x0B101828))
                        .border(
                            if (textFocused) 2.dp else 1.dp,
                            if (textFocused) WhaleBlue else Line,
                            RoundedCornerShape(16.dp),
                        )
                        .focusable(interactionSource = textInteraction)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    scope.launch { scroll.animateScrollBy(-180f) }
                                    true
                                }

                                Key.DirectionDown -> {
                                    scope.launch { scroll.animateScrollBy(180f) }
                                    true
                                }

                                else -> false
                            }
                        }
                        .verticalScroll(scroll)
                        .padding(14.dp),
                ) {
                    Text(
                        body,
                        color = Foam,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(current.absolutePath, color = Dim, fontSize = 10.sp)
                Spacer(Modifier.height(18.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (logs.size > 1) {
                    TvButton(
                        text = "上一条",
                        onClick = { index = (index - 1).coerceAtLeast(0) },
                        primary = false,
                        compact = true,
                    )
                    TvButton(
                        text = "下一条",
                        onClick = { index = (index + 1).coerceAtMost(logs.lastIndex) },
                        primary = false,
                        compact = true,
                    )
                }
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
