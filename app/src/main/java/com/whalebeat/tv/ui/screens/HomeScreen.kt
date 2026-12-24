package com.whalebeat.tv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.PlayerUiState
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.PulsingDots
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.theme.Mist
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 日推：30 首每日推荐不再是一张 Hero 卡 + 竖排列表，而是一整面可以四向无限移动的
 * 封面海报墙（实现见 [DailyPosterWall]）。还没拿到数据时只显示加载/错误重试。
 */
@Composable
fun HomeScreen(
    vm: AppViewModel,
    playerState: PlayerUiState,
    restoreFocus: FocusRequester,
    onExit: () -> Unit,
    onTogglePlay: () -> Unit,
    onPlay: (Song, List<Song>, Int) -> Unit,
) {
    val daily = vm.home.daily
    val today = remember { SimpleDateFormat("M月d日", Locale.CHINA).format(Date()) }

    if (daily.isNotEmpty()) {
        DailyPosterWall(
            dailySongs = daily,
            guessSongs = vm.guess,
            currentSong = playerState.current,
            isPlaying = playerState.isPlaying,
            positionMs = playerState.positionMs,
            durationMs = playerState.durationMs,
            todayLabel = today,
            restoreFocus = restoreFocus,
            onExit = onExit,
            onPlay = onPlay,
            onTogglePlay = onTogglePlay,
            onNeedMoreGuess = { vm.appendGuess() },
        )
        return
    }

    val error = vm.homeError
    LaunchedEffect(error) {
        if (error != null) {
            delay(120)
            runCatching { restoreFocus.requestFocus() }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (error != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                EmptyState("今天还没拿到推荐", error)
                Box(Modifier.focusRequester(restoreFocus)) {
                    TvButton(
                        "再试一次",
                        { vm.loadHome(force = true) },
                        icon = Icons.Filled.Refresh,
                    )
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PulsingDots()
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "正在取今天的那 30 首…",
                    color = Mist,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}