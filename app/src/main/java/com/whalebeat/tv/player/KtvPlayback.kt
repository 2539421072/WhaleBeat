package com.whalebeat.tv.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.whalebeat.tv.data.KtvApi
import com.whalebeat.tv.data.KtvCatalog
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer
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

/**
 * 真 KTV 页的播放器：直接播麦动 KTV 源返回的 MPEG-TS（画面 + 两条音轨）。
 * 音轨 0 约定为原唱、音轨 1 为伴唱，可在播放中热切换。
 *
 * 队列由播放器统一管理：点歌入队、顶歌、删歌、切歌、重唱、自动续播都只改这一份 State。
 */
class KtvPlayback(context: Context) {
    data class State(
        val song: KtvCatalog.KtvSong? = null,
        val queue: List<KtvCatalog.KtvSong> = emptyList(),
        val index: Int = -1,
        val loading: Boolean = false,
        val ready: Boolean = false,
        val isPlaying: Boolean = false,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val videoWidth: Int = 0,
        val videoHeight: Int = 0,
        val audioTracks: Int = 0,
        val selectedAudio: Int = 0,
        val error: String? = null,
    ) {
        val hasNext: Boolean get() = index >= 0 && index + 1 < queue.size
        val nextSong: KtvCatalog.KtvSong? get() = queue.getOrNull(index + 1)
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null
    private var generation = 0
    private var audioGroups: List<TrackGroup> = emptyList()
    private var attachedView: TextureView? = null

    /**
     * 离开 KTV 页时只停了播放、没有清状态（见 parkForExit）。
     * 这个标记让「再次进入页面时把上次那首接上」只发生一次，正常播放流程不会误触发。
     */
    private var parked = false

    /** 曲库：某个 musicno 取不到源时，用它找同一首歌的其它版本接着试。 */
    var catalog: KtvCatalog? = null

    /** 本次运行里已确认取不到 KTV 源的 musicno，避免反复去撞同一堵墙。 */
    private val deadMusicno = java.util.Collections.synchronizedSet(HashSet<String>())

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val player: ExoPlayer = ExoPlayer.Builder(appContext, FfmpegRenderersFactory(appContext)).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        setWakeMode(C.WAKE_MODE_NETWORK)
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update {
                    it.copy(
                        ready = playbackState == Player.STATE_READY,
                        isPlaying = player.isPlaying,
                        durationMs = player.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                    )
                }
                if (playbackState == Player.STATE_ENDED) next(auto = true)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _state.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val groups = tracks.groups
                    .filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
                    .map { it.mediaTrackGroup }
                audioGroups = groups
                var selected = _state.value.selectedAudio
                if (selected !in groups.indices) selected = 0
                _state.update {
                    it.copy(audioTracks = groups.size, selectedAudio = selected)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // 源拿到了但解不开（容器/加密头不对）也是「这个版本坏了」，
                // 换曲库里同名的其它版本再试一次，全都试过才报错。
                val st = _state.value
                val song = st.song
                if (song != null && catalog != null) {
                    android.util.Log.w(
                        "KtvPlayback",
                        "playback error ${error.errorCodeName} on ${song.musicno} [${song.title}]",
                    )
                    deadMusicno.add(song.musicno)
                    retryWithAlternates(song, st.selectedAudio, st.index < 0)
                    return
                }
                _state.update {
                    it.copy(loading = false, isPlaying = false, error = "KTV 视频播放失败：${error.errorCodeName}")
                }
            }
        })
        scope.launch {
            while (isActive) {
                if (player.mediaItemCount > 0) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    if (pos != _state.value.positionMs) _state.update { it.copy(positionMs = pos) }
                }
                delay(200)
            }
        }
    }

    fun attach(view: TextureView?) {
        attachedView = view
        player.setVideoTextureView(view)
    }

    /** 只解绑自己：防止点歌台预览卡片卸载时把全屏舞台刚绑上的 TextureView 解掉。 */
    fun detach(view: TextureView) {
        if (attachedView === view) {
            attachedView = null
            player.setVideoTextureView(null)
        }
    }

    // ------------------------------------------------------------------ 队列

    /**
     * 点歌：只加入已点队列（不自动切走点歌台），要开唱由用户在队列里点「开始演唱」。
     * 队列里已经有这首歌时不拒绝，而是把它挪到队尾（相当于重新点一次）。
     * 返回 true 表示新点入队，返回 false 表示原本就在队列里、已挪到队尾。
     */
    fun enqueue(song: KtvCatalog.KtvSong): Boolean {
        val st = _state.value
        val existing = st.queue.indexOfFirst { it.musicno == song.musicno }
        if (existing < 0) {
            _state.update { it.copy(queue = st.queue + song) }
            // 现在播的只是系统自动挑的预览曲（它不在已点队列里，用户还没点过歌）：
            // 这时用户点的第一首应该立刻开唱，而不是继续放预览、等用户再点一次切歌。
            // 已经在唱用户点过的歌（state.song 在队列里）时，点歌照旧不打断当前播放。
            val autoPreview = st.index < 0 &&
                st.song != null &&
                st.queue.none { it.musicno == st.song?.musicno }
            if (autoPreview) {
                // 切歌失败也不能影响「已点成功」这个结果，播放器只允许在主线程碰
                runCatching { startPreview(song) }.onFailure {
                    android.util.Log.e("KtvPlayback", "auto preview switch failed: ${it.message}")
                }
            }
            return true
        }
        val q = st.queue.toMutableList()
        val moved = q.removeAt(existing)
        q.add(moved)
        // 正在唱的那首位置可能因为挪动而变化，index 要跟着重新指向同一首
        val curNo = st.song?.musicno
        val newIndex = if (st.index >= 0 && curNo != null) {
            q.indexOfFirst { it.musicno == curNo }.takeIf { it >= 0 } ?: st.index
        } else {
            st.index
        }
        _state.update { it.copy(queue = q, index = newIndex) }
        return false
    }

    /** 从队列里点某一首直接开唱。 */
    fun playFromQueue(queueIndex: Int, startPositionMs: Long = 0L) {
        val st = _state.value
        if (queueIndex !in st.queue.indices) return
        start(st.queue, queueIndex, audioIndex = 0, startPositionMs = startPositionMs)
    }

    /** 顶歌：把某首挪到当前歌之后（下一首就唱它）。 */
    fun moveToNext(queueIndex: Int) {
        val st = _state.value
        val q = st.queue.toMutableList()
        if (queueIndex !in q.indices) return
        if (st.song == null) {
            val song = q.removeAt(queueIndex)
            q.add(0, song)
            // 还没开唱时只是调整待唱顺序，index 必须保持 -1
            _state.update { it.copy(queue = q, index = -1) }
            return
        }
        if (queueIndex == st.index) return
        val song = q.removeAt(queueIndex)
        val target = if (queueIndex < st.index) st.index else st.index + 1
        q.add(target.coerceIn(0, q.size), song)
        val newIndex = q.indexOfFirst { it.musicno == st.song.musicno }
        _state.update { it.copy(queue = q, index = newIndex) }
    }

    /** 删除队列中某一首；删到正在唱的会自动切下一首。 */
    fun removeAt(queueIndex: Int) {
        val st = _state.value
        val q = st.queue.toMutableList()
        if (queueIndex !in q.indices) return
        if (st.song == null) {
            q.removeAt(queueIndex)
            _state.update { it.copy(queue = q, index = -1) }
            return
        }
        if (queueIndex == st.index) {
            q.removeAt(queueIndex)
            if (q.isEmpty()) {
                resetAll()
            } else {
                start(q, queueIndex.coerceAtMost(q.size - 1), audioIndex = 0, startPositionMs = 0L)
            }
        } else {
            q.removeAt(queueIndex)
            val ni = if (queueIndex < st.index) st.index - 1 else st.index
            _state.update { it.copy(queue = q, index = ni) }
        }
    }

    /** 清空待唱队列（保留正在唱的这一首）。 */
    fun clearUpcoming() {
        val st = _state.value
        val song = st.song
        if (song == null) {
            _state.update { it.copy(queue = emptyList(), index = -1) }
        } else {
            _state.update { it.copy(queue = listOf(song), index = 0) }
        }
    }

    /**
     * 点歌台卡片点 OK 进全屏：不重新加载、不回到开头，沿用当前正在播的预览画面，
     * 只是把状态从「预览」（index = -1）提升为正式演唱（index >= 0）。
     */
    fun enterStage(): Boolean {
        val st = _state.value
        val song = st.song ?: return false
        if (st.index >= 0) return true
        var q = st.queue
        var idx = q.indexOfFirst { it.musicno == song.musicno }
        if (idx < 0) {
            q = q + song
            idx = q.size - 1
        }
        _state.update { it.copy(queue = q, index = idx) }
        return true
    }

    /**
     * 返回点歌台：不停止播放，只从「正式演唱」退回「预览」态（index = -1），
     * 画面和进度都原样保留，点歌台视频卡片会继续播放刚才全屏里的那首歌。
     */
    fun backToPicker() {
        val st = _state.value
        if (st.song == null) return
        _state.update { it.copy(index = -1) }
    }

    // ------------------------------------------------------------------ 播放

    /** 点歌台视频卡片预览：不占「已点」队列（State.index 记 -1），画面照常播放已点/随机歌曲。 */
    fun startPreview(song: KtvCatalog.KtvSong) {
        start(listOf(song), 0, audioIndex = 0, startPositionMs = 0L, preview = true)
    }

    private fun start(
        queue: List<KtvCatalog.KtvSong>,
        index: Int,
        audioIndex: Int = 0,
        startPositionMs: Long = 0L,
        preview: Boolean = false,
    ) {
        val song = queue.getOrNull(index) ?: return
        val gen = ++generation
        loadJob?.cancel()
        audioGroups = emptyList()
        player.stop()
        player.clearMediaItems()
        val userQueue = _state.value.queue
        _state.value = State(
            song = song,
            queue = if (preview) userQueue else queue,
            index = if (preview) -1 else index,
            loading = true,
            selectedAudio = audioIndex,
        )
        loadJob = scope.launch {
            val resolved = resolveWithAlternates(song) { gen != generation }
            if (gen != generation) return@launch
            val url = resolved?.second
            val playSong = resolved?.first ?: song
            if (url == null) {
                _state.update {
                    it.copy(loading = false, error = "取不到这首歌的 KTV 源，换一首试试")
                }
                return@launch
            }
            if (playSong.musicno != song.musicno) replaceSong(song.musicno, playSong)
            android.util.Log.d("KtvPlayback", "musicno=${playSong.musicno} audio=$audioIndex url=$url")
            // 麦动 KTV 的 CDN 文件：前 512 字节为加密头，正文里每 interval 段有一段 AES 加密；
            // KtvTsDataSource 负责流式跳过头部 + 实时解密，向 ExoPlayer 输出干净的 TS。
            val upstreamFactory = DefaultDataSource.Factory(appContext)
            val decryptFactory = DataSource.Factory { KtvTsDataSource(upstreamFactory.createDataSource()) }
            val mediaSource = ProgressiveMediaSource.Factory(decryptFactory)
                .createMediaSource(MediaItem.fromUri(url))
            // 平板上的 mp2 硬解同时只允许一路：先禁用音频轨 prepare，等轨道表出来后再一次性
            // 直接选中目标音轨（原唱/伴唱）再启用音频，避免两台解码器同时在世导致 DECODER_INIT_FAILED。
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .build()
            player.setMediaSource(mediaSource)
            player.prepare()
            player.playWhenReady = false
            _state.update { it.copy(loading = false) }

            var waited = 0
            var groups: List<TrackGroup> = emptyList()
            while (waited < 8000 && gen == generation) {
                groups = player.currentTracks.groups
                    .filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
                    .map { it.mediaTrackGroup }
                if (groups.isNotEmpty()) break
                delay(40)
                waited += 40
            }
            if (gen != generation) return@launch
            audioGroups = groups
            val target = if (groups.isEmpty()) 0 else audioIndex.coerceIn(0, groups.size - 1)
            val params = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            groups.getOrNull(target)?.let { params.setOverrideForType(TrackSelectionOverride(it, 0)) }
            player.trackSelectionParameters = params.build()
            if (startPositionMs > 0L) player.seekTo(startPositionMs)
            _state.update { it.copy(audioTracks = groups.size, selectedAudio = target) }
            player.playWhenReady = true
        }
    }

    /**
     * 取 KTV 源；这个 musicno 取不到时（麦动那边常有几条同名条目，其中一部分没有源），
     * 自动换成曲库里同一首歌的其它版本再试，返回真正能播的那一条和它的地址。
     */
    private suspend fun resolveWithAlternates(
        song: KtvCatalog.KtvSong,
        stale: () -> Boolean,
    ): Pair<KtvCatalog.KtvSong, String>? {
        suspend fun tryResolve(s: KtvCatalog.KtvSong): String? = try {
            KtvApi.resolve(s.musicno)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        if (!deadMusicno.contains(song.musicno)) {
            val url = tryResolve(song)
            if (url != null) return song to url
            deadMusicno.add(song.musicno)
            android.util.Log.w("KtvPlayback", "no KTV source: ${song.musicno} [${song.title}] / [${song.singer}]")
        }
        val alts = catalog?.alternates(song).orEmpty().filterNot { deadMusicno.contains(it.musicno) }
        for (alt in alts) {
            if (stale()) return null
            val url = tryResolve(alt)
            if (url != null) {
                android.util.Log.i(
                    "KtvPlayback",
                    "fallback ${song.musicno} -> ${alt.musicno} [${alt.title}] / [${alt.singer}]",
                )
                return alt to url
            }
            deadMusicno.add(alt.musicno)
            android.util.Log.w("KtvPlayback", "no KTV source: ${alt.musicno} [${alt.title}] / [${alt.singer}]")
        }
        return null
    }

    /**
     * 播放出错（源能取到但解不开）时：换一个同名版本重开。
     * 每次失败都会把 musicno 记进 deadMusicno，候选试完就只剩报错，不会来回死循环。
     */
    private fun retryWithAlternates(failed: KtvCatalog.KtvSong, audioIndex: Int, preview: Boolean) {
        val st = _state.value
        loadJob?.cancel()
        val gen = ++generation
        loadJob = scope.launch {
            val resolved = resolveWithAlternates(failed) { gen != generation }
            if (gen != generation) return@launch
            val alt = resolved?.first
            if (alt == null || alt.musicno == failed.musicno) {
                _state.update {
                    it.copy(
                        loading = false,
                        isPlaying = false,
                        error = "KTV 视频播放失败：同名版本都试过了，换一首试试",
                    )
                }
                return@launch
            }
            val q = st.queue.map { if (it.musicno == failed.musicno) alt else it }
            val idx = if (preview) 0 else q.indexOfFirst { it.musicno == alt.musicno }.coerceAtLeast(0)
            // start() 会重新 ++generation 并取消本协程，所以这里必须立刻返回
            start(if (preview) listOf(alt) else q, idx, audioIndex = audioIndex, startPositionMs = 0L, preview = preview)
        }
    }

    /** 把当前这首（以及队列里对应的那条）换成真正有源的同名版本。 */    private fun replaceSong(oldNo: String, newSong: KtvCatalog.KtvSong) {
        _state.update { st ->
            val q = st.queue.filterNot { it.musicno == newSong.musicno && it.musicno != oldNo }.toMutableList()
            val i = q.indexOfFirst { it.musicno == oldNo }
            if (i >= 0) q[i] = newSong
            val newIndex = if (st.index >= 0) {
                q.indexOfFirst { it.musicno == newSong.musicno }.takeIf { it >= 0 } ?: st.index
            } else {
                st.index
            }
            st.copy(
                song = if (st.song?.musicno == oldNo) newSong else st.song,
                queue = q,
                index = newIndex,
            )
        }
    }

    /** 兼容旧入口：按给定列表从头开唱。 */
    fun play(
        song: KtvCatalog.KtvSong,
        queue: List<KtvCatalog.KtvSong> = listOf(song),
        index: Int = 0,
        audioIndex: Int = 0,
        startPositionMs: Long = 0L,
    ) {
        val q = if (queue.isEmpty()) listOf(song) else queue
        start(q, index.coerceIn(0, q.size - 1), audioIndex, startPositionMs)
    }

    fun selectAudio(index: Int) {
        val st = _state.value
        if (index == st.selectedAudio) return
        if (audioGroups.getOrNull(index) == null) return
        // 不走 trackSelectionOverride 热切（会同时初始化第二台 mp2 解码器而失败），
        // 改为从当前位置重启管线并直接选中目标音轨。
        val pos = player.currentPosition.coerceAtLeast(0L)
        if (st.index < 0) {
            st.song?.let {
                start(listOf(it), 0, audioIndex = index, startPositionMs = pos, preview = true)
            }
            return
        }
        start(st.queue, st.index, audioIndex = index, startPositionMs = pos)
    }

    fun toggleAudio() {
        val st = _state.value
        if (st.audioTracks < 2) return
        selectAudio((st.selectedAudio + 1) % st.audioTracks)
    }

    /** 重唱：回到开头，保留当前原唱/伴唱选择。 */
    fun replay() {
        val st = _state.value
        val song = st.song ?: return
        val preview = st.index < 0
        val q = if (preview) listOf(song) else st.queue
        val idx = if (preview) 0 else st.index
        start(q, idx, audioIndex = st.selectedAudio, startPositionMs = 0L, preview = preview)
    }

    /** 切歌/下一首；auto=true 表示当前歌自然播完。 */
    fun next(auto: Boolean = false) {
        val st = _state.value
        val curSong = st.song
        if (curSong != null && st.index < 0) {
            // 点歌台预览态：有已点歌曲就按队列轮换，否则重播当前随机歌
            val q = st.queue
            if (q.isEmpty()) {
                startPreview(curSong)
            } else {
                val cur = q.indexOfFirst { it.musicno == curSong.musicno }
                val ni = if (cur >= 0) (cur + 1) % q.size else 0
                startPreview(q[ni])
            }
            return
        }
        if (st.queue.isEmpty() || st.index < 0) return
        val nextIndex = st.index + 1
        if (nextIndex < st.queue.size) {
            start(st.queue, nextIndex, audioIndex = 0, startPositionMs = 0L)
        } else if (auto) {
            resetAll()
        } else {
            // 手动切歌且没有下一首：曲终人散，回到未播放状态
            resetAll()
        }
    }

    fun previous() {
        val st = _state.value
        if (st.queue.isEmpty() || st.index <= 0) {
            replay()
            return
        }
        start(st.queue, st.index - 1, audioIndex = 0, startPositionMs = 0L)
    }

    fun togglePlayPause() {
        if (player.mediaItemCount == 0) return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekTo(positionMs: Long) {
        val duration = player.duration.takeIf { it > 0 } ?: _state.value.durationMs
        if (duration <= 0) return
        player.seekTo(positionMs.coerceIn(0L, duration))
    }

    fun seekBy(deltaMs: Long) {
        seekTo(player.currentPosition.coerceAtLeast(0L) + deltaMs)
    }

    /** 彻底停止并清空队列（用户主动清空、队列被删空时用）。 */
    fun stop() {
        parked = false
        resetAll()
    }

    /**
     * 离开 KTV 页：停掉解码和声音，但已点队列、正在唱的那首、播放进度、原/伴音轨全部原样留着。
     * 下次再进 KTV 页时由 resumeAfterPark() 接着唱；只有 App 真正被关掉（进程结束）才会丢。
     */
    fun parkForExit() {
        loadJob?.cancel()
        generation++
        player.stop()
        player.clearMediaItems()
        audioGroups = emptyList()
        parked = true
        _state.update {
            it.copy(
                loading = false,
                ready = false,
                isPlaying = false,
                audioTracks = 0,
                error = null,
            )
        }
    }

    /**
     * 上次退出时停在 parkForExit()：状态都在，只是播放器被清空了。
     * 再进页面时把那一首重新接上，保留原来的队列位置、原/伴音轨和播放进度。
     */
    fun resumeAfterPark() {
        if (!parked) return
        parked = false
        val st = _state.value
        val song = st.song ?: return
        if (st.index >= 0 && st.index in st.queue.indices) {
            start(st.queue, st.index, audioIndex = st.selectedAudio, startPositionMs = st.positionMs)
        } else {
            // 退出前只是点歌台里的预览态（index = -1）：照样接回去，但仍然不算「已点」
            start(listOf(song), 0, audioIndex = st.selectedAudio, startPositionMs = st.positionMs, preview = true)
        }
    }

    private fun resetAll() {
        loadJob?.cancel()
        generation++
        player.stop()
        player.clearMediaItems()
        audioGroups = emptyList()
        _state.value = State()
    }

    fun release() {
        loadJob?.cancel()
        scope.cancel()
        player.release()
    }
}

/**
 * KTV 的 TS 音轨是 MPEG-1 Layer II（audio/mpeg-L2），很多电视/平板系统里没有 MP2 解码器。
 * 这里在默认渲染器之外追加一个基于 FFmpeg 的音频渲染器（NextLib 的 FfmpegAudioRenderer，
 * 原生库 libmedia3ext.so + libavcodec 等已按 arm64-v8a / armeabi-v7a 打进 jniLibs），专门接管 MP2 解码。
 */
@UnstableApi
private class FfmpegRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        // 注意：DefaultRenderersFactory 默认 extensionRendererMode=OFF 只表示"不自动加载扩展"，
        // 这里是手动注入 FFmpeg 渲染器，不能因 OFF 直接返回，否则 MP2 永远没人接管。
        var idx = out.size
        if (extensionRendererMode == EXTENSION_RENDERER_MODE_PREFER) idx--
        try {
            out.add(idx, FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
            android.util.Log.i("KtvPlayback", "FfmpegAudioRenderer loaded, version=${io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary.getVersion()}")
        } catch (e: Throwable) {
            android.util.Log.e("KtvPlayback", "FfmpegAudioRenderer init failed", e)
        }
    }
}