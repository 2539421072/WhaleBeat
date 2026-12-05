package com.whalebeat.tv.player

import android.content.Context
import android.media.AudioManager
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.whalebeat.tv.data.KuGouClient
import com.whalebeat.tv.data.MvItem
import com.whalebeat.tv.data.MvStream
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
import kotlinx.coroutines.withContext

/**
 * 一支 MV 的播放状态。刻意和 PlayerUiState 分开：MV 队列装的是 MvItem 而不是
 * Song（两套 ID 不通用），页面层也不需要在两种对象之间来回转换。
 */
data class MvUiState(
    val queue: List<MvItem> = emptyList(),
    val index: Int = -1,
    val queueTitle: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val loading: Boolean = false,
    val error: String? = null,
    val firstFrame: Boolean = false,
    val volumePercent: Int = 100,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
) {
    val current: MvItem? get() = queue.getOrNull(index)
    val hasNext: Boolean get() = index >= 0 && index < queue.lastIndex
    val hasPrevious: Boolean get() = index > 0
    val progress: Float
        get() = if (durationMs <= 0L) 0f
        else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

/**
 * 抖式全屏 MV 播放器。
 *
 * 只有一个 ExoPlayer 实例，切 MV 的开销靠两件事压住：
 *  1. 直链在内存里缓存（LRU，12 条），回头看不重复请求；
 *  2. 每切一支就静默预取下一支的直链，所以上下键按下时只等解码，不等接口。
 *
 * 画面用 TextureView 而不是 PlayerView：不要控制条、要能跟封面做 alpha 叠化，
 * 而 SurfaceView 做不了透明度。
 */
class MvPlayerController(
    context: Context,
    private val api: KuGouClient,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var loadJob: Job? = null
    private var generation = 0
    private var pendingBackup: String? = null
    private var triedBackup = false

    /** 直链 40 秒左右就会过期，但一次会话内翻来覆去用同一批没有问题。 */
    private val urlCache = object : LinkedHashMap<String, String>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > 12
    }

    private val _state = MutableStateFlow(MvUiState(volumePercent = currentVolumePercent()))
    val state: StateFlow<MvUiState> = _state.asStateFlow()

    val player: ExoPlayer = ExoPlayer.Builder(appContext).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
        setWakeMode(C.WAKE_MODE_NETWORK)
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        durationMs = player.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                    )
                }
                if (playbackState == Player.STATE_ENDED) next(auto = true)
            }

            override fun onRenderedFirstFrame() {
                _state.update { it.copy(firstFrame = true, loading = false) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _state.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val backup = pendingBackup
                if (!triedBackup && !backup.isNullOrBlank()) {
                    // 主域名偶发 403/断流，换备份域名再试一次，失败才报错。
                    triedBackup = true
                    player.setMediaItem(MediaItem.fromUri(backup))
                    player.prepare()
                    player.playWhenReady = true
                } else {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            loading = false,
                            error = "这支 MV 播放失败，可能已下架或网络不稳",
                        )
                    }
                }
            }
        })

        scope.launch {
            while (isActive) {
                val current = _state.value
                if (current.index >= 0) {
                    _state.update {
                        it.copy(
                            positionMs = player.currentPosition.coerceAtLeast(0),
                            durationMs = player.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                        )
                    }
                }
                delay(500)
            }
        }
    }

    fun attach(view: TextureView?) {
        player.setVideoTextureView(view)
    }

    fun playQueue(items: List<MvItem>, startIndex: Int = 0, title: String = "") {
        if (items.isEmpty()) return
        val index = startIndex.coerceIn(0, items.lastIndex)
        _state.update {
            it.copy(queue = items, queueTitle = title, index = index, error = null)
        }
        load(index)
    }

    fun playAt(index: Int) {
        val s = _state.value
        if (index !in s.queue.indices) return
        if (index == s.index && player.mediaItemCount > 0) {
            player.seekTo(0)
            player.play()
            return
        }
        load(index)
    }

    fun next(auto: Boolean = false) {
        val s = _state.value
        if (s.index < 0) return
        if (s.index >= s.queue.lastIndex) {
            if (auto) {
                player.pause()
                _state.update { it.copy(isPlaying = false) }
            }
            return
        }
        load(s.index + 1)
    }

    fun previous() {
        val s = _state.value
        if (s.index <= 0) {
            // 已经是第一支：回到开头，和抖音「上滑到底」的手感一致。
            if (player.mediaItemCount > 0) player.seekTo(0)
            return
        }
        load(s.index - 1)
    }

    fun togglePlayPause() {
        if (_state.value.loading) return
        if (player.mediaItemCount == 0) return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekTo(positionMs: Long) {
        val duration = player.duration.takeIf { it > 0 } ?: _state.value.durationMs
        if (duration <= 0) return
        player.seekTo(positionMs.coerceIn(0L, duration))
        _state.update { it.copy(positionMs = positionMs.coerceIn(0L, duration)) }
    }

    fun seekBy(deltaMs: Long) {
        seekTo(player.currentPosition + deltaMs)
    }

    fun nudgeVolume(deltaPercent: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        // 之前这里写的是 coerceAtLeast(1)，负数 delta 被掰成正 1，于是「−」和「+」
        // 都在加音量。符号要保住，只保证最小步长是 1 格。
        val raw = max * (deltaPercent / 100f)
        val step = if (raw >= 0) raw.toInt().coerceAtLeast(1) else raw.toInt().coerceAtMost(-1)
        val target = (current + step).coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        _state.update { it.copy(volumePercent = (target * 100 / max)) }
    }

    fun syncVolume() {
        _state.update { it.copy(volumePercent = currentVolumePercent()) }
    }

    private fun currentVolumePercent(): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (current * 100 / max).coerceIn(0, 100)
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun release() {
        loadJob?.cancel()
        scope.cancel()
        player.release()
    }

    // ---------------------------------------------------------------------

    private fun load(index: Int) {
        val item = _state.value.queue.getOrNull(index) ?: return
        val gen = ++generation
        loadJob?.cancel()
        pendingBackup = null
        triedBackup = false

        _state.update {
            it.copy(
                index = index,
                loading = true,
                isBuffering = true,
                error = null,
                firstFrame = false,
                isPlaying = false,
                positionMs = 0L,
                durationMs = item.durationMs,
            )
        }
        player.stop()
        player.clearMediaItems()

        loadJob = scope.launch {
            val stream: MvStream = try {
                val cached = urlCache[item.hash]
                if (cached != null) {
                    MvStream(cached)
                } else {
                    withContext(Dispatchers.IO) { api.resolveMv(item) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) {
                    _state.update {
                        it.copy(
                            loading = false,
                            isBuffering = false,
                            error = e.message?.takeIf { m -> m.isNotBlank() } ?: "MV 播放地址解析失败",
                        )
                    }
                }
                return@launch
            }
            if (gen != generation) return@launch

            urlCache[item.hash] = stream.url
            pendingBackup = stream.backupUrl
            player.setMediaItem(MediaItem.fromUri(stream.url))
            player.prepare()
            player.playWhenReady = true
            _state.update { it.copy(loading = false) }
            prefetchNeighbor(index)
        }
    }

    /** 预取下一支的直链。只预取一支：再往后猜也不一定准，白费流量。 */
    private fun prefetchNeighbor(index: Int) {
        val item = _state.value.queue.getOrNull(index + 1) ?: return
        if (urlCache.containsKey(item.hash)) return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { api.resolveMv(item) } }
                .onSuccess { stream -> urlCache[item.hash] = stream.url }
        }
    }
}
