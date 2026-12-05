package com.whalebeat.tv.player

import android.content.Context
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * KTV 页的画面播放器：只负责「画面」这一层，和负责声音的 PlayerManager 分开。
 *
 * 两种情况共用这一个播放器：
 *  - KTV 版 MV：音轨打开，它既是画面也是声音，此时 PlayerManager 暂停；
 *  - 普通 MV / 演唱会：音轨关掉（不是 volume=0，是真的不解码、不抢音频焦点），
 *    声音由 PlayerManager 播原曲，本播放器只按比例跟着音频走。
 *
 * 音轨开关用 trackSelectionParameters 的 setTrackTypeDisabled，体积和耗电都比
 * 静音一条正在解码的音轨低。
 */
class KtvVisualController(
    context: Context,
    private val api: KuGouClient,
) {
    data class VisualState(
        val mvHash: String? = null,
        val loading: Boolean = false,
        val ready: Boolean = false,
        val firstFrame: Boolean = false,
        val durationMs: Long = 0L,
        val videoWidth: Int = 0,
        val videoHeight: Int = 0,
        val audioEnabled: Boolean = false,
        val isPlaying: Boolean = false,
        val ended: Boolean = false,
        val error: String? = null,
    )

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null
    private var generation = 0
    private var pendingBackup: String? = null
    private var triedBackup = false

    private val urlCache = object : LinkedHashMap<String, String>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > 12
    }

    private val _state = MutableStateFlow(VisualState())
    val state: StateFlow<VisualState> = _state.asStateFlow()

    val player: ExoPlayer = ExoPlayer.Builder(appContext).build().apply {
        // handleAudioFocus = false：KTV 版这一路自己出声时也不跟 PlayerManager 抢焦点，
        // 抢焦点会让暂停中的原曲播放器直接被系统掐掉，切回原曲要重新 prepare。
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            false,
        )
        volume = 0f
        setWakeMode(C.WAKE_MODE_NETWORK)
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update {
                    it.copy(
                        ready = playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED,
                        durationMs = player.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                        ended = playbackState == Player.STATE_ENDED,
                        isPlaying = player.isPlaying,
                    )
                }
            }

            override fun onRenderedFirstFrame() {
                _state.update { it.copy(firstFrame = true) }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _state.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val backup = pendingBackup
                if (!triedBackup && !backup.isNullOrBlank()) {
                    triedBackup = true
                    player.setMediaItem(MediaItem.fromUri(backup))
                    player.prepare()
                    player.playWhenReady = true
                } else {
                    _state.update {
                        it.copy(loading = false, isPlaying = false, error = "画面加载失败")
                    }
                }
            }
        })
    }

    fun attach(view: TextureView?) {
        player.setVideoTextureView(view)
    }

    fun positionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    fun durationMs(): Long = player.duration.takeIf { it > 0 } ?: _state.value.durationMs

    /** 打开一支 MV；[audio] 为 true 时这一路自己出声（KTV 版）。 */
    fun open(item: MvItem?, audio: Boolean) {
        val gen = ++generation
        loadJob?.cancel()
        pendingBackup = null
        triedBackup = false
        setAudioEnabled(audio)

        if (item == null) {
            stop()
            return
        }

        _state.update {
            it.copy(
                mvHash = item.hash,
                loading = true,
                ready = false,
                firstFrame = false,
                ended = false,
                error = null,
                durationMs = item.durationMs,
                videoWidth = 0,
                videoHeight = 0,
                isPlaying = false,
            )
        }
        player.stop()
        player.clearMediaItems()

        loadJob = scope.launch {
            val stream = try {
                val cached = urlCache[item.hash]
                if (cached != null) {
                    com.whalebeat.tv.data.MvStream(cached)
                } else {
                    withContext(Dispatchers.IO) { api.resolveMv(item) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) {
                    _state.update { it.copy(loading = false, error = "这支 MV 取不到直链") }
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
        }
    }

    fun setAudioEnabled(on: Boolean) {
        player.volume = if (on) 1f else 0f
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !on)
            .build()
        _state.update { it.copy(audioEnabled = on) }
    }

    fun play() {
        if (player.mediaItemCount > 0) player.play()
    }

    fun pause() {
        player.pause()
    }

    fun seekTo(positionMs: Long) {
        val duration = durationMs()
        if (duration <= 0L) return
        player.seekTo(positionMs.coerceIn(0L, duration))
    }

    fun seekBy(deltaMs: Long) {
        seekTo(positionMs() + deltaMs)
    }

    fun stop() {
        loadJob?.cancel()
        generation++
        player.stop()
        player.clearMediaItems()
        _state.update {
            VisualState(audioEnabled = it.audioEnabled)
        }
    }

    fun release() {
        loadJob?.cancel()
        scope.cancel()
        player.release()
    }
}
