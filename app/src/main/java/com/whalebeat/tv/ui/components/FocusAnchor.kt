package com.whalebeat.tv.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 列表顶部的不可见焦点锚点。
 * TV 遥控器把焦点往上移动时，Compose 只会把下一个可聚焦项滚进视口；
 * 如果列表第一项（头图 / 标题）本身不可聚焦，焦点到达首个可聚焦项后就再也滚不到最顶部。
 * 在每个滚动列表最前面放一个可聚焦的 1dp 锚点，就能让焦点一路滚回顶部。
 */
@Composable
fun TopFocusAnchor(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .focusable(),
    )
}