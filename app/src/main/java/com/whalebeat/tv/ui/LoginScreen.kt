package com.whalebeat.tv.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.whalebeat.tv.ui.components.PulsingDots
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.components.WhaleBadge
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Gold
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue

@Composable
fun LoginOverlay(
    qrDataUrl: String?,
    statusText: String,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val image = remember(qrDataUrl) {
        val base64 = qrDataUrl?.substringAfter("base64,", "") ?: ""
        if (base64.isBlank()) null else runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    LaunchedEffect(qrDataUrl, loading) {
        if (!loading) runCatching { focus.requestFocus() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB8040814)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .width(790.dp)
                .height(452.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(
                    if (com.whalebeat.tv.ui.theme.AppTheme.isDark) {
                        Brush.linearGradient(listOf(Color(0xF2152347), Color(0xF2081124)))
                    } else {
                        Brush.linearGradient(listOf(Color(0xFAFFFFFF), Color(0xFAF8FAFF)))
                    },
                )
                .border(
                    1.dp,
                    if (com.whalebeat.tv.ui.theme.AppTheme.isDark) Color(0x33FFFFFF) else Color(0x1F000000),
                    RoundedCornerShape(30.dp),
                )
                .padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // QR / loading area
            Box(
                Modifier
                    .size(300.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        if (com.whalebeat.tv.ui.theme.AppTheme.isDark) Color(0xFF091226)
                        else Color(0xFFFFFFFF),
                    )
                    .border(
                        1.dp,
                        if (com.whalebeat.tv.ui.theme.AppTheme.isDark) Color(0x2EFFFFFF) else Color(0x1A000000),
                        RoundedCornerShape(22.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = "酷狗登录二维码",
                        modifier = Modifier.size(268.dp).padding(8.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (loading) {
                            PulsingDots()
                        } else {
                            Text("二维码暂不可用", color = Mist, fontSize = 13.sp)
                        }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                if (com.whalebeat.tv.ui.theme.AppTheme.isDark) {
                                    listOf(Color.Transparent, Color(0xCC091226))
                                } else {
                                    listOf(Color.Transparent, Color(0xE6FFFFFF))
                                },
                            ),
                        )
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "扫码登录 · 概念版 VIP 自动同步",
                        color = IceBlue.copy(alpha = 0.75f),
                        fontSize = 9.sp,
                        letterSpacing = 0.6.sp,
                    )
                }
            }

            Spacer(Modifier.width(24.dp))

            Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Text("账号同步", color = Dim, fontSize = 10.sp, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(12.dp))
                Text(
                    "扫码登录酷狗",
                    color = Foam,
                    fontSize = 31.sp,
                    lineHeight = 37.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "登录后即可同步你的概念版 VIP 权益，\n在线播放会员歌曲与高品质音源。",
                    color = Mist,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "1  打开酷狗音乐 App\n2  点右上角「扫一扫」\n3  在手机上确认登录",
                    color = Mist,
                    fontSize = 11.sp,
                    lineHeight = 21.sp,
                )
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(if (error != null) Color(0xFFFF7A90) else Aqua),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = error ?: statusText.ifBlank { "准备二维码…" },
                        color = if (error != null) Color(0xFFFFA3B5) else IceBlue,
                        fontSize = 11.sp,
                        maxLines = 2,
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(
                        "刷新二维码",
                        onRefresh,
                        icon = Icons.Filled.Refresh,
                        primary = true,
                        compact = true,
                        modifier = Modifier.focusRequester(focus),
                    )
                    TvButton("关闭", onClose, icon = Icons.Filled.Close, compact = true)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "登录凭证仅保存在本机电视中，不会上传到第三方服务器。",
                    color = Dim.copy(alpha = 0.8f),
                    fontSize = 9.sp,
                )
            }
        }

    }
}
