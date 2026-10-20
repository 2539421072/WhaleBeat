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
    private val api = KuGouClient(application)
    val library = LibraryStore(application)

    var screen by mutableStateOf<Screen>(Screen.Home)
        private set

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
    var searchError by mutableStateOf<String?>(null)
        private set
    var hasSearched by mutableStateOf(false)
        private set
    var hotWords by mutableStateOf<List<String>>(emptyList())
        private set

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
        if (!force && home.playlists.isNotEmpty()) return
        homeLoading = true
        homeError = null
        viewModelScope.launch {
            runCatching { api.homeFeed() }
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

    fun openRoot(target: Screen) {
        stack.clear()
        screen = target
        when (target) {
            Screen.Playlists -> loadPlaylists()
            Screen.Library -> if (account.loggedIn) loadUserPlaylists()
            Screen.Ranks -> loadRanks()
            else -> Unit
        }
    }

    fun openPlaylist(playlist: Playlist) {
        stack.addLast(screen)
        screen = Screen.PlaylistDetail(playlist)
        loadPlaylist(playlist)
    }

    fun openRank(rank: Rank) {
        stack.addLast(screen)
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
        viewModelScope.launch {
            runCatching { api.search(cleaned) }
                .onSuccess {
                    searchResults = it
                    searchLoading = false
                }
                .onFailure {
                    searchError = it.message ?: "搜索失败"
                    searchLoading = false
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

    /** Returns true when the back press was consumed. */
    fun back(): Boolean {
        if (stack.isNotEmpty()) {
            screen = stack.removeLast()
            return true
        }
        return if (screen != Screen.Home) {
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
}
