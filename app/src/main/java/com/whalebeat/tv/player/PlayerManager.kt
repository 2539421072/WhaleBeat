package com.whalebeat.tv.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import com.whalebeat.tv.data.KuGouClient
import com.whalebeat.tv.data.LyricLine
import com.whalebeat.tv.data.PaidTrackException
import com.whalebeat.tv.data.PlaybackInfo
import com.whalebeat.tv.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RepeatMode { OFF, ALL, ONE }

data class PlayerUiState(
    val current: Song? = null,
    val queue: List<Song> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val loading: Boolean = false,
    val error: String? = null,
    val paidError: Boolean = false,
    val playbackInfo: PlaybackInfo? = null,
    val lyrics: List<LyricLine> = emptyList(),
    val showPlayer: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
) {
    val hasNext: Boolean get() = index >= 0 && index < queue.lastIndex
    val hasPrevious: Boolean get() = index > 0
}

class PlayerManager(
    context: Context,
    private val api: KuGouClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null
    private var generation = 0

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        setWakeMode(C.WAKE_MODE_NETWORK)
        addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        durationMs = if (duration > 0) duration else it.durationMs,
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (_state.value.repeatMode == RepeatMode.ONE) {
                        replay()
                    } else {
                        this@PlayerManager.next(auto = true)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.update {
                    it.copy(
                        error = "音频播放失败，可能网络不稳或版权受限",
                        isBuffering = false,
                        isPlaying = false,
                    )
                }
            }


        })
    }

    init {
        scope.launch {
            while (true) {
                val current = _state.value
                if (current.current != null) {
                    _state.update {
                        it.copy(
                            positionMs = player.currentPosition.coerceAtLeast(0),
                            durationMs = player.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                        )
                    }
                }
                delay(400)
            }
        }
    }

    fun togglePlayer(show: Boolean? = null) {
        _state.update { it.copy(showPlayer = show ?: !it.showPlayer) }
    }

    fun play(song: Song, queue: List<Song> = listOf(song), index: Int = 0) {
        val safeIndex = index.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        // Do not let the previous track keep playing underneath the loading
        // overlay (especially when the new pick turns out to be VIP-only).
        player.stop()
        player.clearMediaItems()
        _state.update {
            it.copy(
                current = song,
                queue = queue,
                index = safeIndex,
                loading = true,
                error = null,
                paidError = false,
                lyrics = emptyList(),
                playbackInfo = null,
                durationMs = song.durationMs,
                positionMs = 0L,
                showPlayer = true,
            )
        }
        load(song)
    }

    private fun load(song: Song) {
        loadJob?.cancel()
        val token = ++generation
        loadJob = scope.launch {
            val info = try {
                withContext(Dispatchers.IO) { api.resolvePlayback(song) }
            } catch (e: PaidTrackException) {
                if (token != generation) return@launch
                _state.update {
                    it.copy(
                        loading = false,
                        paidError = true,
                        error = e.message ?: "会员歌曲暂不可播放",
                        isBuffering = false,
                    )
                }
                return@launch
            } catch (e: Exception) {
                if (token != generation) return@launch
                _state.update {
                    it.copy(
                        loading = false,
                        error = e.message ?: "无法获取播放地址",
                        isBuffering = false,
                    )
                }
                return@launch
            }

            if (token != generation) return@launch
            _state.update {
                it.copy(
                    loading = false,
                    playbackInfo = info,
                    durationMs = info.durationMs.takeIf { d -> d > 0 } ?: song.durationMs,
                    error = null,
                )
            }

            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(info.url))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(song.title)
                        .setArtist(song.artist)
                        .setAlbumTitle(song.album)
                        .apply {
                            (song.coverLarge ?: info.coverUrl)?.let {
                                setArtworkUri(Uri.parse(it))
                            }
                        }
                        .build(),
                )
                .build()
            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = true

            val lyricsJob = launch {
                val lines = withContext(Dispatchers.IO) { api.lyrics(song) }
                if (token == generation) {
                    _state.update { it.copy(lyrics = lines) }
                }
            }
            lyricsJob.join()
        }
    }

    /**
     * 进 MV 页时静默暂停音乐。不清队列、不改 UI 状态，退出 MV 页用户自己按播放，
     * 也不打断正在缓冲的下一首。
     */
    fun pauseForMv() {
        if (player.isPlaying) player.pause()
    }

    fun togglePlayPause() {
        if (_state.value.current == null) return
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_IDLE) {
                _state.value.current?.let { load(it) }
            } else {
                player.play()
            }
        }
    }

    /** Replays the current track in place; used by single-track repeat. */
    private fun replay() {
        player.seekTo(0)
        player.play()
    }

    fun next(auto: Boolean = false) {
        val s = _state.value
        if (s.queue.isEmpty()) return
        // Auto-advance at the end of the queue stops there unless the user asked
        // for repeat-all (or shuffle, which has no "end").
        if (auto && !s.shuffle && s.repeatMode == RepeatMode.OFF && s.index >= s.queue.lastIndex) {
            player.pause()
            return
        }
        val nextIndex = when {
            s.shuffle && s.queue.size > 1 ->
                generateSequence { kotlin.random.Random.nextInt(s.queue.size) }
                    .first { it != s.index }
            s.index < s.queue.lastIndex -> s.index + 1
            else -> 0
        }
        val song = s.queue[nextIndex]
        _state.update { it.copy(index = nextIndex) }
        play(song, s.queue, nextIndex)
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffle = !it.shuffle) }
    }

    fun cycleRepeat() {
        _state.update {
            it.copy(
                repeatMode = when (it.repeatMode) {
                    RepeatMode.OFF -> RepeatMode.ALL
                    RepeatMode.ALL -> RepeatMode.ONE
                    RepeatMode.ONE -> RepeatMode.OFF
                },
            )
        }
    }

    fun previous() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        if (player.currentPosition > 8_000) {
            player.seekTo(0)
            return
        }
        val prevIndex = if (s.index > 0) s.index - 1 else s.queue.lastIndex
        val song = s.queue[prevIndex]
        _state.update { it.copy(index = prevIndex) }
        play(song, s.queue, prevIndex)
    }

    fun seekTo(positionMs: Long) {
        val duration = _state.value.durationMs
        val target = positionMs.coerceIn(0L, duration.coerceAtLeast(0L))
        player.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun seekBy(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun currentLyric(): LyricLine? {
        val s = _state.value
        if (s.lyrics.isEmpty()) return null
        return s.lyrics.lastOrNull { it.timeMs <= s.positionMs + 250 }
    }

    fun clearError() {
        _state.update { it.copy(error = null, paidError = false) }
    }

    fun release() {
        generation++
        loadJob?.cancel()
        player.release()
    }
}
