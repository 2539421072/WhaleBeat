package com.whalebeat.tv.player

import android.content.Context
import com.whalebeat.tv.data.KtvTrack
import com.whalebeat.tv.data.KtvVisual
import com.whalebeat.tv.data.KuGouClient
import com.whalebeat.tv.data.MvRepository
import com.whalebeat.tv.data.Playlist
import com.whalebeat.tv.data.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class KtvUiState(
    val tracks: List<KtvTrack> = emptyList(),
    val index: Int = -1,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val loading: Boolean = false,
    /** 歌单映射进度，0 表示没在映射。 */
    val mappingDone: Int = 0,
    val mappingTotal: Int = 0,
    val error: String? = null,
    val notice: String? = null,
    val photoIndex: Int = 0,
    /** 歌单/搜索列表的标题，只用于界面文案。 */
    val sourceTitle: String = "",
) {
    val current: KtvTrack? get() = tracks.getOrNull(index)
    val visual: KtvVisual get() = current?.visual ?: KtvVisual.PHOTO
    val hasVideo: Boolean get() = current?.mv != null
    val showLyrics: Boolean get() = current != null && visual != KtvVisual.KTV
    val progress: Float
        get() = if (durationMs <= 0L) 0f
        else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

/**
 * KTV 页的总控。
 *
 * 一条铁律：**声音永远是唯一的主时钟**。除了 KTV 版 MV（它自带的音轨就是主体），
 * 其余所有画面都只是「跟着声音放的幻灯片」——视频位置 = 音频位置 × 视频时长 / 歌曲时长，
 * 每 3 秒校一次，偏超过 1.5 秒才 seek，避免把 MV 拖得一卡一卡。
 */
class KaraokeController(
    context: Context,
    private val api: KuGouClient,
    private val playerManager: PlayerManager,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val visual = KtvVisualController(appContext, api)
    private val repo = MvRepository(api)
    private val photoSemaphore = Semaphore(2)

    private val _state = MutableStateFlow(KtvUiState())
    val state: StateFlow<KtvUiState> = _state.asStateFlow()
    val videoState: StateFlow<KtvVisualController.VisualState> = visual.state

    private var playJob: Job? = null
    private var matchJob: Job? = null
    private var photoJob: Job? = null
    private var lastPhotoShift = 0L
    private var syncTicks = 0
    /** 已经因为「放完」翻过页的那支 MV；同一个 hash 只翻一次。 */
    private var endedHash: String? = null

    init {
        // 音频自己往下走（自动切下一首、局域网接口 next）时，画面得跟着换。
        scope.launch {
            playerManager.state.collect { audio ->
                val s = _state.value
                val track = s.current ?: return@collect
                if (audio.current == null || s.index < 0) return@collect
                // KTV 版是用自己的音轨唱的，PlayerManager 里八成还停着上一首，
                // 这时去「跟随音频」会把正在放的画面重开一遍。
                if (s.visual == KtvVisual.KTV) return@collect
                // 暂停状态下的位置刷新不算换歌。
                if (!audio.isPlaying || audio.loading) return@collect
                if (audio.current.hash == track.song.hash) return@collect
                val target = if (audio.index in s.tracks.indices &&
                    s.tracks[audio.index].song.hash == audio.current.hash
                ) {
                    audio.index
                } else {
                    s.tracks.indexOfFirst { it.song.hash == audio.current.hash }
                }
                if (target < 0) return@collect
                // 声音已经换了，画面按新歌重新挂一次；不再重复启动音频。
                _state.update { it.copy(index = target, positionMs = 0L, durationMs = 0L) }
                bindVisualOnly(target)
            }
        }

        scope.launch {
            while (isActive) {
                tick()
                delay(250)
            }
        }
    }

    fun attach(view: android.view.TextureView?) = visual.attach(view)

    // ------------------------------------------------------------------
    // 入口
    // ------------------------------------------------------------------

    /** 从队列 / 搜索结果直接开唱，[index] 那一首优先。 */
    fun startFromSongs(songs: List<Song>, index: Int, title: String = "") {
        if (songs.isEmpty()) return
        matchJob?.cancel()
        val tracks = songs.map { KtvTrack(it) }
        _state.update {
            it.copy(
                tracks = tracks,
                index = -1,
                mappingTotal = 0,
                mappingDone = 0,
                sourceTitle = title,
                error = null,
                notice = null,
            )
        }
        play(index.coerceIn(0, songs.lastIndex))
    }

    /** 打开一张歌单：先出列表并逐首匹配画面，用户点哪首唱哪首。 */
    fun openPlaylist(playlist: Playlist) {
        matchJob?.cancel()
        _state.update {
            KtvUiState(mappingTotal = 1, mappingDone = 0, sourceTitle = playlist.title, loading = true)
        }
        matchJob = scope.launch {
            val songs = try {
                withContext(Dispatchers.IO) { api.playlistSongs(playlist).songs }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = "歌单读取失败") }
                return@launch
            }
            if (songs.isEmpty()) {
                _state.update { it.copy(loading = false, error = "这张歌单是空的") }
                return@launch
            }
            _state.update {
                it.copy(
                    tracks = songs.map { song -> KtvTrack(song) },
                    mappingTotal = songs.size,
                    mappingDone = 0,
                    loading = false,
                )
            }
            // 只预匹配前 40 首：一张歌单动辄上百首，全量预取会把接口打满，
            // 而用户多半是从头开始唱。后面的歌点开时再按需匹配。
            matchAll(indices = songs.indices.take(40).toList(), limit = 4)
        }
    }

    /**
     * 从舞台退回到选歌列表。满屏之后顶栏是让出来的，BACK 直接退到主页会太「远」，
     * 先回到列表换一首更顺手；队列留着，回来还能接着唱。
     */
    fun backToList() {
        playJob?.cancel()
        playerManager.pauseForMv()
        visual.pause()
        _state.update {
            it.copy(index = -1, isPlaying = false, positionMs = 0L, notice = null)
        }
    }

    // ------------------------------------------------------------------
    // 播放控制
    // ------------------------------------------------------------------

    fun play(index: Int) {
        val s = _state.value
        val track = s.tracks.getOrNull(index) ?: return
        _state.update {
            it.copy(
                index = index,
                error = null,
                notice = null,
                positionMs = 0L,
                durationMs = track.song.durationMs,
                loading = !track.matched,
                photoIndex = 0,
            )
        }
        playJob?.cancel()
        lastPhotoShift = System.currentTimeMillis()
        endedHash = null
        playJob = scope.launch {
            val ready = if (track.matched) track else matchOne(index) ?: track
            if (_state.value.index != index) return@launch
            _state.update { it.copy(loading = false) }
            startTrack(ready, index)
        }
    }

    fun next() {
        val s = _state.value
        if (s.index < 0 || s.tracks.isEmpty()) return
        if (s.index >= s.tracks.lastIndex) {
            notify("已经是最后一首")
            return
        }
        play(s.index + 1)
    }

    fun previous() {
        val s = _state.value
        if (s.index < 0) return
        if (s.positionMs > 8_000) {
            seekTo(0)
            return
        }
        if (s.index == 0) {
            seekTo(0)
            return
        }
        play(s.index - 1)
    }

    fun togglePlayPause() {
        val s = _state.value
        val track = s.current ?: return
        if (s.visual == KtvVisual.KTV && track.ktv != null) {
            if (videoState.value.isPlaying) visual.pause() else visual.play()
        } else {
            playerManager.togglePlayPause()
        }
    }

    /**
     * 实时位置，给歌词逐帧刷新用。**不经过 state**：state 是 250ms 一跳的，
     * 拿它推进高亮就会一格一格蹦。这里直接问底层播放器要当前毫秒数。
     */
    fun livePositionMs(): Long {
        val s = _state.value
        val track = s.current ?: return s.positionMs
        if (s.visual == KtvVisual.KTV && track.mv != null) {
            return visual.positionMs()
        }
        val player = playerManager.player
        if (player.currentMediaItem != null) return player.currentPosition
        return s.positionMs
    }

    /**
     * 现在是不是真的在出声。歌词插值只在播放中往外推：暂停时位置不该继续走，
     * 否则字会自己往前爬。
     */
    fun isPlayingNow(): Boolean {
        val s = _state.value
        return if (s.visual == KtvVisual.KTV && s.current?.mv != null) {
            videoState.value.isPlaying
        } else {
            playerManager.player.isPlaying
        }
    }

    fun seekBy(deltaMs: Long) {
        val s = _state.value
        if (s.current == null) return
        seekTo(s.positionMs + deltaMs)
    }

    fun seekTo(positionMs: Long) {
        val s = _state.value
        val track = s.current ?: return
        val duration = if (s.visual == KtvVisual.KTV) {
            videoState.value.durationMs.takeIf { it > 0 } ?: track.mv?.durationMs ?: 0L
        } else {
            s.durationMs
        }
        if (duration <= 0L) return
        val target = positionMs.coerceIn(0L, duration)
        if (s.visual == KtvVisual.KTV) {
            visual.seekTo(target)
        } else {
            playerManager.seekTo(target)
            // 别等 3 秒后的纠偏，手上先把它对齐。
            if (track.mv != null) syncVideoToAudio(target)
        }
        _state.update { it.copy(positionMs = target) }
    }

    /** 换画面：KTV 版 → 普通 MV → 写真，轮着来。 */
    fun cycleVisual() {
        val s = _state.value
        val index = s.index
        val track = s.current ?: return
        val options = track.availableVisuals
        if (options.size <= 1) {
            notify("这首歌只有一种画面")
            return
        }
        val next = options[(options.indexOf(track.visual) + 1) % options.size]
        val position = s.positionMs
        val tracks = s.tracks.toMutableList()
        tracks[index] = track.copy(override = next)
        _state.update { it.copy(tracks = tracks, photoIndex = 0, notice = null) }
        rebindVisual(index, position, next)
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    /** 离开 KTV 页：两条音轨都停，画面也停，省得在别的 tab 底下继续解码。 */
    fun pauseAll() {
        if (playerManager.state.value.isPlaying) playerManager.pauseForMv()
        visual.pause()
        _state.update { it.copy(isPlaying = false) }
    }

    fun release() {
        playJob?.cancel()
        matchJob?.cancel()
        photoJob?.cancel()
        playerManager.pauseForMv()
        visual.release()
        scope.cancel()
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    private fun startTrack(track: KtvTrack, index: Int) {
        when (track.visual) {
            KtvVisual.KTV -> {
                playerManager.pauseForMv()
                visual.setAudioEnabled(true)
                visual.open(track.mv, audio = true)
            }
            KtvVisual.PLAIN -> {
                playAudio(index)
                visual.setAudioEnabled(false)
                visual.open(track.mv, audio = false)
            }
            KtvVisual.PHOTO -> {
                playAudio(index)
                visual.open(null, audio = false)
                loadPhotos(track, index)
            }
        }
        previewNeighbours(index)
    }

    private fun playAudio(index: Int) {
        val songs = _state.value.tracks.map { it.song }
        playerManager.play(songs[index], songs, index)
    }

    /** 只重新挂画面（音频已经由别人切好了）。 */
    private fun bindVisualOnly(index: Int) {
        val track = _state.value.tracks.getOrNull(index) ?: return
        playJob?.cancel()
        playJob = scope.launch {
            val ready = if (track.matched) track else matchOne(index) ?: track
            when (ready.visual) {
                KtvVisual.KTV -> {
                    playerManager.pauseForMv()
                    visual.setAudioEnabled(true)
                    visual.open(ready.mv, audio = true)
                }
                KtvVisual.PLAIN -> {
                    visual.setAudioEnabled(false)
                    visual.open(ready.mv, audio = false)
                    // 音频已经在播了，画面从 0 起跳会明显对不上，等它 ready 再对齐。
                    awaitVideoReady()
                    visual.seekTo(scaleToVideo(playerManager.state.value.positionMs, ready))
                    visual.play()
                }
                KtvVisual.PHOTO -> {
                    visual.open(null, audio = false)
                    loadPhotos(ready, index)
                }
            }
        }
    }

    private fun rebindVisual(index: Int, position: Long, target: KtvVisual) {
        val track = _state.value.tracks.getOrNull(index) ?: return
        playJob?.cancel()
        playJob = scope.launch {
            when (target) {
                KtvVisual.KTV -> {
                    playerManager.pauseForMv()
                    visual.setAudioEnabled(true)
                    visual.open(track.mv, audio = true)
                    awaitVideoReady()
                    visual.seekTo(scaleToVideo(position, track))
                    visual.play()
                }
                KtvVisual.PLAIN -> {
                    ensureAudio(track, index, position)
                    visual.setAudioEnabled(false)
                    visual.open(track.mv, audio = false)
                    awaitVideoReady()
                    visual.seekTo(scaleToVideo(position, track))
                    visual.play()
                }
                KtvVisual.PHOTO -> {
                    ensureAudio(track, index, position)
                    visual.open(null, audio = false)
                    loadPhotos(track, index)
                }
            }
        }
    }

    /** 切回原曲时，如果播放器里还是上一首，就得先 load 再 seek 回来。 */
    private fun ensureAudio(track: KtvTrack, index: Int, position: Long) {
        val audio = playerManager.state.value
        val sameSong = audio.current?.hash == track.song.hash
        if (sameSong) {
            seekAudio(position, track)
            playerManager.player.play()
            return
        }
        playAudio(index)
        scope.launch {
            // 等新歌真的把 mediaItem 挂上再对齐位置。只看 durationMs 不行：
            // PlayerManager 在解析地址之前就把歌曲时长写进 state 了，那时 seek 会落在
            // 一个还没有媒体的播放器上，被静默丢掉，最后从 0 开始放。
            repeat(80) {
                val st = playerManager.state.value
                val hasMedia = playerManager.player.currentMediaItem != null
                if (st.current?.hash == track.song.hash && !st.loading && hasMedia) {
                    seekAudio(position, track)
                    return@launch
                }
                delay(100)
            }
        }
    }

    /**
     * 直接对播放器 seek，不走 PlayerManager.seekTo。
     * 后者用 `_state.durationMs` 夹取，而这个值在媒体刚挂上、还没解析出时长时是 0，
     * 于是 2:23 会被夹成 0:00 —— 切画面后进度跳回开头就是这么来的。
     */
    private fun seekAudio(position: Long, track: KtvTrack) {
        val player = playerManager.player
        val known = player.duration.takeIf { it > 0L }
            ?: track.song.durationMs.takeIf { it > 0L }
        val target = if (known != null) position.coerceIn(0L, known) else position
        player.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    private fun scaleToVideo(audioPositionMs: Long, track: KtvTrack): Long {
        val audioDuration = playerManager.state.value.durationMs
            .takeIf { it > 0 } ?: track.song.durationMs
        val videoDuration = track.mv?.durationMs ?: 0L
        if (audioDuration <= 0 || videoDuration <= 0) return audioPositionMs
        return (audioPositionMs.toDouble() * videoDuration / audioDuration).toLong()
    }

    private fun syncVideoToAudio(audioPositionMs: Long) {
        val track = _state.value.current ?: return
        if (track.mv == null) return
        visual.seekTo(scaleToVideo(audioPositionMs, track))
    }

    private suspend fun awaitVideoReady(timeoutMs: Long = 6_000) {
        val step = 100L
        var waited = 0L
        while (waited < timeoutMs) {
            if (videoState.value.ready) return
            delay(step)
            waited += step
        }
    }

    private fun tick() {
        val s = _state.value
        val track = s.current ?: return
        val video = videoState.value
        val ktvAudio = s.visual == KtvVisual.KTV && track.mv != null

        val position: Long
        val duration: Long
        val playing: Boolean
        if (ktvAudio) {
            position = visual.positionMs()
            duration = visual.durationMs().takeIf { it > 0 }
                ?: track.mv?.durationMs ?: track.song.durationMs
            playing = video.isPlaying
        } else {
            val audio = playerManager.state.value
            position = audio.positionMs
            duration = audio.durationMs.takeIf { it > 0 } ?: track.song.durationMs
            playing = audio.isPlaying
        }

        val photoCount = track.photos.size
        val rotatePhoto = s.visual == KtvVisual.PHOTO && playing && photoCount > 1 &&
            System.currentTimeMillis() - lastPhotoShift >= 8_000L
        if (rotatePhoto) lastPhotoShift = System.currentTimeMillis()

        _state.update {
            it.copy(
                positionMs = position,
                durationMs = duration,
                isPlaying = playing,
                photoIndex = if (rotatePhoto) (it.photoIndex + 1) % photoCount else it.photoIndex,
            )
        }

        if (!ktvAudio && s.visual == KtvVisual.PLAIN && video.ready && !video.loading) {
            syncTicks++
            if (syncTicks % 12 == 0) {
                val videoDuration = video.durationMs
                if (videoDuration > 0 && duration > 0 && position > 0) {
                    val target = (position.toDouble() * videoDuration / duration).toLong()
                    if (abs(visual.positionMs() - target) > 1_500L) {
                        visual.seekTo(target)
                    }
                }
                if (playing && !video.isPlaying) visual.play()
                if (!playing && video.isPlaying) visual.pause()
            }
        }

        if (video.ended && ktvAudio) {
            // KTV 版自己的音轨放完了，接着下一首；同一支只触发一次。
            val hash = video.mvHash
            if (hash != null && hash != endedHash) {
                endedHash = hash
                scope.launch { next() }
            }
        }
    }

    // ------------------------------------------------------------------
    // 匹配与写真
    // ------------------------------------------------------------------

    private suspend fun matchOne(index: Int): KtvTrack? {
        val track = _state.value.tracks.getOrNull(index) ?: return null
        val visuals = try {
            withContext(Dispatchers.IO) {
                repo.matchForKtv(track.song.title, track.song.artist, track.song.durationMs)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return track.copy(matched = true)
        }
        val updated = track.copy(
            ktv = visuals.ktv,
            plain = visuals.plain,
            matched = true,
        )
        updateTrack(index, updated)
        if (updated.visual == KtvVisual.PHOTO && updated.photos.isEmpty()) {
            loadPhotos(updated, index)
        }
        return updated
    }

    private fun updateTrack(index: Int, track: KtvTrack) {
        _state.update { s ->
            if (index !in s.tracks.indices) return@update s
            val list = s.tracks.toMutableList()
            list[index] = track
            s.copy(tracks = list)
        }
    }

    private fun matchAll(indices: List<Int>, limit: Int) {
        if (indices.isEmpty()) return
        scope.launch {
            val gate = Semaphore(limit)
            indices.map { i ->
                scope.launch {
                    gate.withPermit {
                        if (_state.value.tracks.getOrNull(i)?.matched == true) return@withPermit
                        matchOne(i)
                        _state.update { it.copy(mappingDone = it.mappingDone + 1) }
                    }
                }
            }.forEach { it.join() }
        }
    }

    /** 没有 MV 时的画面：歌手写真 → 同歌手其它封面 → 这首歌自己的封面。 */
    private fun loadPhotos(track: KtvTrack, index: Int) {
        if (track.photos.isNotEmpty()) return
        photoJob?.cancel()
        photoJob = scope.launch {
            val remote = photoSemaphore.withPermit {
                withContext(Dispatchers.IO) { api.artistImages(track.song.artist) }
            }
            val covers = _state.value.tracks
                .filter { it.song.artist == track.song.artist }
                .mapNotNull { it.song.coverLarge }
                .distinct()
            val photos = buildList {
                addAll(remote)
                addAll(covers)
                listOfNotNull(track.song.coverLarge).forEach { if (it !in this) add(it) }
            }.distinct().take(10)
            if (photos.isEmpty()) return@launch
            val current = _state.value.tracks.getOrNull(index) ?: return@launch
            updateTrack(index, current.copy(photos = photos))
        }
    }

    /** 提前把下一首的直链 / 匹配做掉，按上下键时不必站着等。 */
    private fun previewNeighbours(index: Int) {
        val s = _state.value
        listOf(index + 1, index - 1).forEach { i ->
            val track = s.tracks.getOrNull(i) ?: return@forEach
            if (!track.matched) {
                scope.launch { matchOne(i) }
            } else if (track.photos.isEmpty() && track.visual == KtvVisual.PHOTO) {
                loadPhotos(track, i)
            }
        }
    }

    private fun notify(text: String) {
        _state.update { it.copy(notice = text) }
        scope.launch {
            delay(1_800)
            _state.update { if (it.notice == text) it.copy(notice = null) else it }
        }
    }
}
