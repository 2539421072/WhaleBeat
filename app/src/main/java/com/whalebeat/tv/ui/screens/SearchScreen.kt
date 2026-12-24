package com.whalebeat.tv.ui.screens

import com.whalebeat.tv.ui.components.TopFocusAnchor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.PlayerUiState
import com.whalebeat.tv.ui.AppViewModel
import com.whalebeat.tv.ui.components.EmptyState
import com.whalebeat.tv.ui.components.PulsingDots
import com.whalebeat.tv.ui.components.SectionHeader
import com.whalebeat.tv.ui.components.SongRow
import com.whalebeat.tv.ui.components.TvButton
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.Glass
import com.whalebeat.tv.ui.theme.GlassStrong
import com.whalebeat.tv.ui.theme.HoverGlass
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Line
import com.whalebeat.tv.ui.theme.Mist
import com.whalebeat.tv.ui.theme.WhaleBlue

@Composable
fun SearchScreen(
    vm: AppViewModel,
    playerState: PlayerUiState,
    onPlay: (Song, List<Song>, Int) -> Unit,
    onFocusTopBar: () -> Unit,
) {
    val hotFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val firstResultFocus = remember { FocusRequester() }
    val searchButtonFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // 从胶囊点进来时焦点留在胶囊按钮上；只有用户在本页自己发起过搜索，才把焦点交给第一条结果。
    var searchedHere by remember { mutableStateOf(false) }
    val search: (String) -> Unit = { keyword ->
        searchedHere = true
        vm.search(keyword)
    }
    val leaveDown: () -> Unit = {
        when {
            vm.searchResults.isNotEmpty() -> runCatching { firstResultFocus.requestFocus() }
            vm.hotWords.isNotEmpty() -> runCatching { hotFocus.requestFocus() }
            else -> runCatching { searchButtonFocus.requestFocus() }
        }
    }
    val leaveUp: () -> Unit = { onFocusTopBar() }

    LaunchedEffect(vm.searchResults.size, vm.hasSearched, vm.hotWords.size) {
        if (vm.enteredFromNav && !searchedHere) return@LaunchedEffect
        kotlinx.coroutines.delay(160)
        if (vm.searchResults.isNotEmpty()) {
            runCatching { firstResultFocus.requestFocus() }
        } else if (vm.hotWords.isNotEmpty()) {
            runCatching { hotFocus.requestFocus() }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 44.dp),
    ) {
        Spacer(Modifier.height(12.dp))

        SearchField(
            value = vm.searchText,
            onValueChange = { vm.searchText = it },
            onSearch = {
                keyboard?.hide()
                search(vm.searchText)
            },
            onLeaveDown = leaveDown,
            onLeaveUp = leaveUp,
            searchButtonFocus = searchButtonFocus,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .focusRequester(fieldFocus),
        )
        Text(
            "遥控器：OK 键盘 · ↓ 离开输入框 · ↑ 返回顶部标签",
            color = Dim.copy(alpha = 0.75f),
            fontSize = 9.sp,
            modifier = Modifier.padding(start = 18.dp, top = 4.dp),
        )

        Spacer(Modifier.height(9.dp))

        if (vm.hotWords.isNotEmpty() && vm.searchResults.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                vm.hotWords.take(4).forEachIndexed { index, word ->
                    HotChip(
                        word = word,
                        modifier = if (index == 0) Modifier.focusRequester(hotFocus) else Modifier,
                        onUp = onFocusTopBar,
                        onClick = { search(word) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                vm.hotWords.drop(4).take(4).forEach { word ->
                    HotChip(word = word, onUp = onFocusTopBar, onClick = { search(word) })
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (vm.searchLoading) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 28.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PulsingDots()
                Spacer(Modifier.width(12.dp))
                Text("正在搜索…", color = Mist, style = MaterialTheme.typography.bodyMedium)
            }
        } else if (vm.searchError != null) {
            EmptyState("搜索被浪打断了", vm.searchError.orEmpty())
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TvButton(
                    text = "重新搜索",
                    onClick = {
                        searchedHere = true
                        vm.retrySearch()
                    },
                )
            }
        } else if (vm.hasSearched && vm.searchResults.isEmpty()) {
            EmptyState(
                "没有捞到「${vm.searchText}」",
                "换一个关键词试试，或点上面的热搜词",
            )
        } else if (vm.searchResults.isNotEmpty()) {
            val hitTotal = if (vm.searchTotal > 0) vm.searchTotal else vm.searchResults.size
            val hitLoaded = vm.searchResults.size
            val moreLeft = hitLoaded < hitTotal
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "找到 $hitTotal 首",
                    color = Foam,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    if (moreLeft) "已加载 $hitLoaded 首" else "按 OK 播放",
                    color = Dim,
                    fontSize = 10.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "登录概念版 VIP 可在线播放会员歌曲",
                    color = Dim,
                    fontSize = 10.sp,
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "topAnchor") { TopFocusAnchor() }
                itemsIndexed(vm.searchResults, key = { _, song -> song.hash + song.id }) { index, song ->
                    SongRow(
                        index = index,
                        song = song,
                        isCurrent = playerState.current?.hash == song.hash,
                        onClick = { onPlay(song, vm.searchResults, index) },
                        modifier = if (index == 0) {
                            Modifier
                                .focusRequester(firstResultFocus)
                                .onPreviewKeyEvent { event ->
                                    if (
                                        event.type == KeyEventType.KeyDown &&
                                        event.key == Key.DirectionUp
                                    ) {
                                        onFocusTopBar()
                                        true
                                    } else {
                                        false
                                    }
                                }
                        } else {
                            Modifier
                        },
                    )
                }
                item("searchMore") {
                    val total = vm.searchTotal
                    val loaded = vm.searchResults.size
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when {
                            vm.searchMoreLoading -> PulsingDots()

                            total > 0 && loaded >= total -> Text(
                                "已经到底了 · 共 $loaded 首",
                                color = Dim,
                                fontSize = 11.sp,
                            )

                            else -> TvButton(
                                text = if (total > 0) "加载更多（$loaded / $total）" else "加载更多",
                                onClick = { vm.searchMore() },
                                compact = true,
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
            Column(
                Modifier.fillMaxWidth().padding(bottom = 90.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "输入歌名，开始搜索",
                    color = Foam.copy(alpha = 0.75f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "会找到最像的那首",
                    color = Dim,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
    onLeaveDown: () -> Unit,
    onLeaveUp: () -> Unit,
    searchButtonFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    var fieldFocused by remember { mutableStateOf(false) }
    val focused = fieldFocused
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        if (focused) HoverGlass else Glass,
                        if (focused) GlassStrong else HoverGlass,
                    ),
                ),
            )
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) Aqua.copy(alpha = 0.75f) else Line,
                RoundedCornerShape(50),
            )
            .padding(start = 18.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = if (focused) Aqua else Dim,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(11.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { state ->
                    fieldFocused = state.isFocused
                    if (!state.isFocused) keyboard?.hide()
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown, Key.Back -> {
                            keyboard?.hide()
                            onLeaveDown()
                            true
                        }
                        Key.DirectionUp -> {
                            keyboard?.hide()
                            onLeaveUp()
                            true
                        }
                        Key.DirectionCenter, Key.Enter -> {
                            keyboard?.show()
                            true
                        }
                        else -> false
                    }
                },
            singleLine = true,
            textStyle = TextStyle(
                color = Foam,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
            ),
            cursorBrush = SolidColor(Aqua),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text("搜索歌曲 / 歌手…", color = Dim, fontSize = 15.sp)
                    }
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Close, contentDescription = "清空", tint = Dim, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.width(5.dp))
        TvButton(
            text = "搜索",
            onClick = onSearch,
            primary = true,
            compact = true,
            modifier = Modifier
                .focusRequester(searchButtonFocus)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                        onLeaveUp()
                        true
                    } else {
                        false
                    }
                },
        )
    }
}

@Composable
private fun HotChip(
    word: String,
    modifier: Modifier = Modifier,
    onUp: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier = modifier
            .onPreviewKeyEvent { event ->
                if (
                    onUp != null &&
                    event.type == KeyEventType.KeyDown &&
                    event.key == Key.DirectionUp
                ) {
                    onUp()
                    true
                } else {
                    false
                }
            }
            .height(38.dp)
            .clip(RoundedCornerShape(50))
            .background(if (focused) HoverGlass else Glass)
            .border(
                1.dp,
                if (focused) Aqua.copy(alpha = 0.55f) else Line,
                RoundedCornerShape(50),
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = word,
            color = if (focused) Foam else Mist,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(120.dp),
        )
    }
}

