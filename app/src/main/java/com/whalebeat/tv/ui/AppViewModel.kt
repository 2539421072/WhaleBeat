package com.whalebeat.tv.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.whalebeat.tv.data.AccountState
import com.whalebeat.tv.data.HomeFeed
import com.whalebeat.tv.data.KuGouClient
import com.whalebeat.tv.data.LibraryStore
import com.whalebeat.tv.data.LoginQr
import com.whalebeat.tv.data.Playlist
import com.whalebeat.tv.data.Rank
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.MvPlayerController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data object Playlists : Screen
    data object Ranks : Screen
    data object NowPlaying : Screen
    data object Search : Screen
    data object Library : Screen
    data object Mv : Screen
    data object Ktv : Screen
    data object Settings : Screen
    data class PlaylistDetail(val playlist: Playlist) : Screen
    data class RankDetail(val rank: Rank) : Screen
}

data class DetailState(
    val title: String = "",
    val subtitle: String = "",
    val coverUrl: String? = null,
    val intro: String = "",
    val songs: List<Song> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val isUserPlaylist: Boolean = false,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    val api = KuGouClient(application)
    val library = LibraryStore(application)

    /**
     * MV 播放器挂在 ViewModel 上而不是 MV 页面上：退出 MV 页只暂停不销毁，
     * 再进来还是刚才那一支，也和「切页不重载」的整体思路一致。
     *
     * 懒建：第二个 ExoPlayer 实例在没人看 MV 的时候完全是白占内存，
     * 而 1.4.0 刚把常驻开销压下去，别在这里又加回去。
     */
    private var mvInstance: MvPlayerController? = null
    val mv: MvPlayerController
        get() = mvInstance ?: MvPlayerController(getApplication(), api).also { mvInstance = it }

    /**
     * KTV 页的总控也挂在这里：它要借 PlayerManager 出声，而 PlayerManager 是
     * Activity 级的，所以只能由页面传进来。懒建——KTV 页没人进的时候不该多养
     * 一个 ExoPlayer。
     */
    private var ktvInstance: com.whalebeat.tv.player.KaraokeController? = null
    fun ktv(playerManager: com.whalebeat.tv.player.PlayerManager): com.whalebeat.tv.player.KaraokeController =
        ktvInstance ?: com.whalebeat.tv.player.KaraokeController(
            getApplication(),
            api,
            playerManager,
        ).also { ktvInstance = it }

    /** 启动默认落在「我的」页（Library），而不是日推海报墙。 */
    var screen by mutableStateOf<Screen>(Screen.Library)
        private set

    /** 最近一次停留的普通一级页面（带左侧胶囊）。日推海报墙是全屏页，按返回时回到这里。 */
    var lastNonHomeRoot by mutableStateOf<Screen>(Screen.Library)
        private set

    /**
     * 当前页面是不是从左侧胶囊点进来的（或刚从全屏页退回来）。
     *
     * 这两种情况都不抢焦点——焦点留在胶囊按钮上，用户按方向键自己进页面；
     * 冷启动、从详情返回时仍然是 false，页面照常把焦点还给自己。
     */
    var enteredFromNav by mutableStateOf(false)
        private set

    /**
     * 最近一次是从哪个全屏页（日推 / 歌词 / MV / KTV）退出来的。
     *
     * 退出全屏页同样不抢普通页的焦点，焦点还给胶囊里刚才那颗按钮，由 UI 层读取这个值去抓。
     */
    var exitedFullscreen by mutableStateOf<Screen?>(null)
        private set

    /** 麦动 KTV 曲库（Muse 同步 + 本地索引），首次进入 KTV 页才创建。 */
    val ktvCatalog: com.whalebeat.tv.data.KtvCatalog by lazy {
        com.whalebeat.tv.data.KtvCatalog(getApplication())
    }

    /** 真 KTV 页的 ExoPlayer：懒建，没人进 KTV 时不多养一个播放器。 */
    private var ktvPlayInstance: com.whalebeat.tv.player.KtvPlayback? = null
    val ktvPlay: com.whalebeat.tv.player.KtvPlayback
        get() = ktvPlayInstance ?: com.whalebeat.tv.player.KtvPlayback(getApplication()).also {
            // 取不到源时播放层要靠曲库找同名其它版本
            it.catalog = ktvCatalog
            ktvPlayInstance = it
        }

    var home by mutableStateOf(HomeFeed())
        private set
    var homeLoading by mutableStateOf(false)
        private set
    var homeError by mutableStateOf<String?>(null)
        private set

    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var playlistsLoading by mutableStateOf(false)
        private set
    var playlistsError by mutableStateOf<String?>(null)
        private set

    var userPlaylists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var userPlaylistsLoading by mutableStateOf(false)
        private set
    var userPlaylistsError by mutableStateOf<String?>(null)
        private set

    // 「我的」页上次聚焦的歌单下标。故意不是 Compose 状态：只在进出页面时读一次，
    // 从歌单详情返回时把焦点还给原来那张卡片，写它不应该触发重组。
    var libraryFocusIndex: Int = 0

    var ranks by mutableStateOf<List<Rank>>(emptyList())
        private set
    var ranksLoading by mutableStateOf(false)
        private set
    var ranksError by mutableStateOf<String?>(null)
        private set

    var detail by mutableStateOf(DetailState())
        private set

    var searchText by mutableStateOf("")
    var searchResults by mutableStateOf<List<Song>>(emptyList())
        private set
    var searchLoading by mutableStateOf(false)
        private set
    var searchMoreLoading by mutableStateOf(false)
        private set
    // 上游命中总数（酷狗那边可能给到几百上千），用来算"还剩多少首"。
    var searchTotal by mutableStateOf(0)
        private set
    var searchPageNo by mutableStateOf(1)
        private set
    var searchError by mutableStateOf<String?>(null)
        private set
    var hasSearched by mutableStateOf(false)
        private set
    var hotWords by mutableStateOf<List<String>>(emptyList())
        private set

    // 「我的」页顶部的猜你喜欢（私人 FM，一次 5 首，卡片只推第一首）
    var guess by mutableStateOf<List<Song>>(emptyList())
        private set
    var guessNote by mutableStateOf("")
        private set
    var guessLoading by mutableStateOf(false)
        private set

    // 爱心按钮：改成了"加进酷狗我喜欢"，这里记本次会话里已经加过的 hash，
    // 因为曲库侧没有轻量的"是否已在歌单里"查询接口。
    var favHashes by mutableStateOf<Set<String>>(emptySet())
        private set
    var favMessage by mutableStateOf<String?>(null)
        private set
    var favBusy by mutableStateOf(false)
        private set

    /** 「我喜欢」里 hash -> fileid 的索引，删歌要用 fileid。第一次点爱心时拉一次。 */
    private var favIndex by mutableStateOf<Map<String, Long>>(emptyMap())

    var account by mutableStateOf(AccountState())
        private set
    var showLogin by mutableStateOf(false)
        private set
    var loginQr by mutableStateOf<LoginQr?>(null)
        private set
    var loginStatusText by mutableStateOf("")
        private set
    var loginLoading by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
        private set

    private var loginJob: Job? = null
    private val stack = ArrayDeque<Screen>()
    private var detailRequest = 0

    init {
        loadHome()
        loadGuess()
        viewModelScope.launch {
            hotWords = api.hotSearch()
        }
        account = api.savedAccount()
        if (account.loggedIn) {
            viewModelScope.launch {
                account = runCatching { api.refreshAccount() }.getOrDefault(account)
                loadUserPlaylists(force = true)
            }
        }
    }

    fun openLogin() {
        showLogin = true
        loginError = null
        if (loginQr == null) beginQrLogin()
    }

    fun closeLogin() {
        loginJob?.cancel()
        loginJob = null
        showLogin = false
        loginLoading = false
    }

    fun beginQrLogin() {
        loginJob?.cancel()
        loginLoading = true
        loginError = null
        loginQr = null
        loginStatusText = "正在向酷狗请求二维码…"
        loginJob = viewModelScope.launch {
            val qr = runCatching { api.loginQrKey() }
                .onFailure {
                    loginLoading = false
                    loginError = it.message ?: "二维码获取失败"
                    loginStatusText = ""
                }
                .getOrNull() ?: return@launch
            loginQr = qr
            loginLoading = false
            loginStatusText = "请用酷狗音乐 App 扫码"
            val deadline = System.currentTimeMillis() + qr.expiresInSeconds * 1000L
            while (System.currentTimeMillis() < deadline) {
                delay(2_000)
                val status = runCatching { api.checkLoginQr(qr.key) }.getOrNull()
                if (status == null) {
                    loginStatusText = "网络波动，正在重试…"
                    continue
                }
                when (status.status) {
                    1 -> loginStatusText = "等待扫码…"
                    2 -> loginStatusText = "已扫码，请在手机上点「确认登录」"
                    4 -> {
                        val token = status.token ?: continue
                        api.saveSession(token, status.userId, status.nickname, status.avatarUrl)
                        account = api.savedAccount().copy(
                            nickname = status.nickname.orEmpty(),
                            vipLabel = "同步中…",
                        )
                        loginStatusText = "登录成功，正在同步会员权益…"
                        loginLoading = false
                        showLogin = false
                        viewModelScope.launch {
                            account = runCatching { api.refreshAccount() }
                                .getOrDefault(account)
                            loadUserPlaylists(force = true)
                        }
                        return@launch
                    }
                    0 -> {
                        loginError = "二维码已过期，请重新获取"
                        loginStatusText = ""
                        loginLoading = false
                        return@launch
                    }
                }
            }
            loginError = "二维码已过期，请重新获取"
            loginStatusText = ""
        }
    }

    fun refreshVip() {
        if (!account.loggedIn) return
        viewModelScope.launch {
            account = runCatching { api.refreshAccount() }.getOrDefault(account)
        }
    }

    fun logout() {
        api.logout()
        account = AccountState()
        userPlaylists = emptyList()
        userPlaylistsError = null
        showLogin = false
    }

    fun loadHome(force: Boolean = false) {
        if (homeLoading && !force) return
        if (!force && home.daily.isNotEmpty()) return
        homeLoading = true
        homeError = null
        viewModelScope.launch {
            runCatching { api.homeFeed(force) }
                .onSuccess {
                    home = it
                    homeLoading = false
                }
                .onFailure {
                    homeError = it.message ?: "网络连接失败，请稍后再试"
                    homeLoading = false
                }
        }
    }

    /** 「我的」页顶部的猜你喜欢，拉一次就复用；「换一批」才重新要。 */
    fun loadGuess(force: Boolean = false) {
        if (guessLoading) return
        if (!force && guess.isNotEmpty()) return
        guessLoading = true
        viewModelScope.launch {
            runCatching { api.guessYouLike() }
                .onSuccess {
                    guess = it.songs
                    guessNote = it.note
                    guessLoading = false
                }
                .onFailure {
                    guess = emptyList()
                    guessNote = ""
                    guessLoading = false
                }
        }
    }

    /**
     * 猜你喜欢续拉：再要一批，去重后接到已有列表后面（最多攒到 [GUESS_MAX] 首）。
     *
     * 私人 FM 每调一次只回 5 首，所以每批内部仍然是串行多轮、不是并发；
     * 墙面那边每次切到「猜你喜欢」发现不够就调一次，歌多了墙上重复就少。
     */
    fun appendGuess() {
        if (guessLoading) return
        if (guess.size >= GUESS_MAX) return
        guessLoading = true
        viewModelScope.launch {
            runCatching { api.guessYouLike() }
                .onSuccess { feed ->
                    val seen = guess.mapTo(HashSet()) { it.hash }
                    val merged = guess + feed.songs.filter { seen.add(it.hash) }
                    guess = merged.take(GUESS_MAX)
                    if (guessNote.isBlank()) guessNote = feed.note
                    guessLoading = false
                }
                .onFailure {
                    guessLoading = false
                }
        }
    }

    /**
     * 爱心按钮：在账号的「我喜欢」里加上 / 去掉当前这首。
     *
     * 成功不弹任何文字——按钮变红 / 变空心本身就是反馈。只有失败或还没登录
     * 时才在按钮下面留一行原因。
     */
    fun toggleFavorites(song: Song) {
        if (favBusy) return
        if (!account.loggedIn) {
            favMessage = "先扫码登录酷狗，才能管理「我喜欢」"
            viewModelScope.launch {
                delay(2600)
                favMessage = null
            }
            return
        }
        favBusy = true
        viewModelScope.launch {
            ensureFavIndex()
            val fileId = favIndex[song.hash]
            val error = if (fileId != null && fileId > 0) {
                api.removeSongFromFavorites(fileId)
            } else {
                api.addSongToFavorites(song)
            }
            favMessage = error
            if (error == null) {
                val removed = fileId != null && fileId > 0
                // 列表侧的两份状态一起跟上：hash 集合（按钮颜色）和歌单曲目数。
                favHashes = if (removed) favHashes - song.hash else favHashes + song.hash
                favIndex = if (removed) {
                    favIndex - song.hash
                } else {
                    val newId = api.favoriteFileIdOf(song.hash) ?: 0L
                    if (newId > 0) favIndex + (song.hash to newId) else favIndex
                }
                userPlaylists = userPlaylists.map {
                    if (it.title.trim() == "我喜欢") {
                        val delta = if (removed) -1 else 1
                        it.copy(songCount = (it.songCount + delta).coerceAtLeast(0))
                    } else {
                        it
                    }
                }
                // 正开着「我喜欢」这个歌单，曲目也跟着刷。
                val open = screen
                if (open is Screen.PlaylistDetail && open.playlist.title.trim() == "我喜欢") {
                    loadPlaylist(open.playlist)
                }
            }
            favBusy = false
            if (favMessage != null) {
                delay(3000)
                favMessage = null
            }
        }
    }

    /** 拉一次「我喜欢」的全量索引，顺便让爱心颜色对得上服务端（不只反映本次会话加过的）。 */
    private suspend fun ensureFavIndex() {
        if (favIndex.isNotEmpty() || !account.loggedIn) return
        val index = runCatching { api.favoriteIndex() }.getOrDefault(emptyMap())
        if (index.isNotEmpty()) {
            favIndex = index
            favHashes = index.keys
        }
    }

    fun loadPlaylists(force: Boolean = false) {
        if (playlistsLoading) return
        if (!force && playlists.isNotEmpty()) return
        playlistsLoading = true
        playlistsError = null
        viewModelScope.launch {
            runCatching { api.playlists(pageSize = 24) }
                .onSuccess {
                    playlists = it
                    playlistsLoading = false
                }
                .onFailure {
                    playlistsError = it.message ?: "歌单加载失败"
                    playlistsLoading = false
                }
        }
    }

    fun loadUserPlaylists(force: Boolean = false) {
        if (!account.loggedIn || userPlaylistsLoading) return
        if (!force && userPlaylists.isNotEmpty()) return
        userPlaylistsLoading = true
        userPlaylistsError = null
        viewModelScope.launch {
            runCatching { api.userPlaylists() }
                .onSuccess {
                    userPlaylists = it
                    userPlaylistsLoading = false
                    // 顺手把「我喜欢」的索引备好，进播放页时红心就是服务端的真实状态，
                    // 而不是"本次会话点过才算红"。
                    if (favIndex.isEmpty()) {
                        viewModelScope.launch { ensureFavIndex() }
                    }
                }
                .onFailure {
                    userPlaylistsError = it.message ?: "我的歌单加载失败"
                    userPlaylistsLoading = false
                }
        }
    }

    fun loadRanks(force: Boolean = false) {
        if (ranksLoading) return
        if (!force && ranks.isNotEmpty()) return
        ranksLoading = true
        ranksError = null
        viewModelScope.launch {
            runCatching { api.ranks() }
                .onSuccess {
                    ranks = it
                    ranksLoading = false
                }
                .onFailure {
                    ranksError = it.message ?: "榜单加载失败"
                    ranksLoading = false
                }
        }
    }

    fun openRoot(target: Screen, fromNav: Boolean = false) {
        val currentRoot = selectedRoot()
        if (currentRoot != Screen.Home && !currentRoot.isImmersivePage()) {
            lastNonHomeRoot = currentRoot
        }
        stack.clear()
        enteredFromNav = fromNav
        exitedFullscreen = null
        screen = target
        when (target) {
            Screen.Playlists -> loadPlaylists()
            Screen.Library -> if (account.loggedIn) loadUserPlaylists()
            Screen.Ranks -> loadRanks()
            else -> Unit
        }
    }

    /** 关闭日推/MV/KTV/歌词页等全屏页：回到最近停留的普通页面，左侧胶囊随之恢复。 */
    fun exitFullscreen() {
        val from = screen
        val target = lastNonHomeRoot.takeIf { it != Screen.Home && !it.isImmersivePage() } ?: Screen.Playlists
        // 退回来也不抢普通页的焦点：焦点还给胶囊里刚才那颗按钮。
        openRoot(target, fromNav = true)
        exitedFullscreen = from
    }

    fun openPlaylist(playlist: Playlist) {
        stack.addLast(screen)
        enteredFromNav = false
        screen = Screen.PlaylistDetail(playlist)
        loadPlaylist(playlist)
    }

    fun openRank(rank: Rank) {
        stack.addLast(screen)
        enteredFromNav = false
        screen = Screen.RankDetail(rank)
        loadRank(rank)
    }

    private fun loadPlaylist(playlist: Playlist) {
        val request = ++detailRequest
        detail = DetailState(
            title = playlist.title,
            subtitle = "${playlist.creator} · ${playlist.playCount} 次播放",
            coverUrl = playlist.coverLarge,
            intro = playlist.intro,
            loading = true,
            isUserPlaylist = playlist.isUserPlaylist,
        )
        viewModelScope.launch {
            runCatching { api.playlistSongs(playlist) }
                .onSuccess { result ->
                    if (request != detailRequest) return@onSuccess
                    detail = DetailState(
                        title = result.playlist.title,
                        subtitle = "${result.playlist.creator} · ${result.songs.size} 首",
                        coverUrl = result.playlist.coverLarge ?: playlist.coverLarge,
                        intro = result.playlist.intro,
                        songs = result.songs,
                        loading = false,
                        isUserPlaylist = result.playlist.isUserPlaylist,
                    )
                }
                .onFailure {
                    if (request != detailRequest) return@onFailure
                    detail = detail.copy(loading = false, error = it.message ?: "歌单加载失败")
                }
        }
    }

    private fun loadRank(rank: Rank) {
        val request = ++detailRequest
        detail = DetailState(
            title = rank.name,
            subtitle = rank.updateFrequency.ifBlank { "酷狗排行榜" },
            coverUrl = rank.coverLarge,
            intro = rank.intro,
            loading = true,
        )
        viewModelScope.launch {
            runCatching { api.rankSongs(rank.id) }
                .onSuccess { songs ->
                    if (request != detailRequest) return@onSuccess
                    detail = DetailState(
                        title = rank.name,
                        subtitle = "${rank.updateFrequency.ifBlank { "每日更新" }} · ${songs.size} 首",
                        coverUrl = rank.coverLarge,
                        intro = rank.intro,
                        songs = songs,
                        loading = false,
                    )
                }
                .onFailure {
                    if (request != detailRequest) return@onFailure
                    detail = detail.copy(loading = false, error = it.message ?: "榜单加载失败")
                }
        }
    }

    fun search(keyword: String = searchText) {
        val cleaned = keyword.trim()
        if (cleaned.isBlank()) return
        searchText = cleaned
        openRoot(Screen.Search)
        hasSearched = true
        searchLoading = true
        searchError = null
        searchResults = emptyList()
        searchPageNo = 1
        searchTotal = 0
        viewModelScope.launch {
            runCatching { api.searchPage(cleaned, page = 1, pageSize = SEARCH_PAGE_SIZE) }
                .onSuccess {
                    searchResults = it.songs
                    searchTotal = it.total
                    searchLoading = false
                }
                .onFailure {
                    searchError = it.message ?: "搜索失败"
                    searchLoading = false
                }
        }
    }

    /**
     * 再要一页。酷狗单页最多 30 首，所以「搜歌只有 30 首」不是接口缺数据，是
     * 从来没翻过页——这里按页追加并按 hash 去重。
     */
    fun searchMore() {
        if (searchMoreLoading || searchLoading) return
        if (searchText.isBlank()) return
        if (searchTotal > 0 && searchResults.size >= searchTotal) return
        val next = searchPageNo + 1
        searchMoreLoading = true
        viewModelScope.launch {
            runCatching { api.searchPage(searchText, page = next, pageSize = SEARCH_PAGE_SIZE) }
                .onSuccess { page ->
                    if (page.songs.isEmpty()) {
                        // 上游没货了：把总数记成当前条数，按钮就地变成"到底了"。
                        searchTotal = searchResults.size
                    } else {
                        val seen = searchResults.mapTo(HashSet()) { it.hash }
                        searchResults = searchResults + page.songs.filter { seen.add(it.hash) }
                        searchPageNo = next
                        if (page.total > 0) searchTotal = page.total
                    }
                    searchMoreLoading = false
                }
                .onFailure {
                    searchError = it.message ?: "加载更多失败"
                    searchMoreLoading = false
                }
        }
    }

    fun retrySearch() {
        if (searchText.isNotBlank()) search(searchText)
    }

    fun retryDetail() {
        when (val current = screen) {
            is Screen.PlaylistDetail -> loadPlaylist(current.playlist)
            is Screen.RankDetail -> loadRank(current.rank)
            else -> Unit
        }
    }

    /** 详情页（歌单 / 榜单）开着时返回键先回上一层，而不是直接退出。 */
    val canGoBack: Boolean get() = stack.isNotEmpty()

    /** Returns true when the back press was consumed. */
    fun back(): Boolean {
        if (stack.isNotEmpty()) {
            enteredFromNav = false
            screen = stack.removeLast()
            return true
        }
        return if (screen != Screen.Home) {
            val currentRoot = selectedRoot()
            if (currentRoot != Screen.Home && !currentRoot.isImmersivePage()) {
                lastNonHomeRoot = currentRoot
            }
            enteredFromNav = false
            screen = Screen.Home
            true
        } else {
            false
        }
    }

    fun selectedRoot(): Screen = when (val s = screen) {
        is Screen.PlaylistDetail -> Screen.Playlists
        is Screen.RankDetail -> Screen.Ranks
        else -> s
    }

    private fun Screen.isImmersivePage(): Boolean =
        this == Screen.Mv || this == Screen.Ktv || this == Screen.NowPlaying

    override fun onCleared() {
        mvInstance?.release()
        ktvInstance?.release()
        ktvPlayInstance?.release()
        super.onCleared()
    }

    companion object {
        /** 酷狗 /v2/search/song 一页最多就 30 首，要多要得翻页。 */
        const val SEARCH_PAGE_SIZE = 30

        /** 猜你喜欢墙面最多攒多少首（每次切过去不够就再要一批）。 */
        const val GUESS_MAX = 90
    }
}
