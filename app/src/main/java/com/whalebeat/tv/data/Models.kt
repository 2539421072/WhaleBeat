package com.whalebeat.tv.data

/**
 * A single playable track. KuGou identifies audio by the file hash plus the
 * album-audio id; both are required by most playback endpoints.
 */
data class Song(
    val id: String,
    val hash: String,
    val albumAudioId: Long,
    val albumId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverUrl: String?,
    val privilege: Int,
    val source: String = "",
) {
    val isFree: Boolean get() = privilege == 0 || privilege == 8

    val coverLarge: String?
        get() = coverUrl?.replace("{size}", "640")

    val coverSmall: String?
        get() = coverUrl?.replace("{size}", "240")
}

data class Playlist(
    val id: String,
    val title: String,
    val creator: String,
    val coverUrl: String?,
    val playCount: Long,
    val intro: String,
    val tags: String,
    val listId: Long = 0L,
    val isUserPlaylist: Boolean = false,
    val songCount: Int = 0,
) {
    val coverLarge: String? get() = coverUrl?.replace("{size}", "640")
    val coverSmall: String? get() = coverUrl?.replace("{size}", "320")
}

data class Rank(
    val id: Int,
    val name: String,
    val coverUrl: String?,
    val intro: String,
    val updateFrequency: String,
    val playCount: Long,
) {
    val coverLarge: String? get() = coverUrl?.replace("{size}", "640")
    val coverSmall: String? get() = coverUrl?.replace("{size}", "320")
}

data class HomeFeed(
    val daily: List<Song> = emptyList(),
)

/** One page of search hits plus the upstream total, so the UI can page on. */
data class SearchPage(
    val songs: List<Song>,
    val total: Int,
)

/**
 * 猜你喜欢的一条回包：几首候选歌 + 服务端给的一句话理由
 * （"根据你的听歌口味推荐"这种）。
 */
data class GuessFeed(
    val songs: List<Song> = emptyList(),
    val note: String = "",
)

data class PlaylistDetail(
    val playlist: Playlist,
    val songs: List<Song>,
)

data class PlaybackInfo(
    val url: String,
    val durationMs: Long,
    val bitrate: Int,
    val format: String,
    val coverUrl: String?,
    val lyricTitle: String,
    val lyricArtist: String,
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    /**
     * 逐字时间轴（酷狗 KRC 才有，LRC 是空的）。有它才能按字推进高亮——
     * 每个字唱多久就用多久，而不是把一句按字数均分。
     */
    val chars: List<LyricChar> = emptyList(),
)

data class LyricChar(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

data class AccountState(
    val loggedIn: Boolean = false,
    val userId: Long = 0,
    val nickname: String = "",
    val avatarUrl: String? = null,
    val vipLabel: String = "",
    val conceptVip: Boolean = false,
    val superVip: Boolean = false,
)

data class LoginQr(
    val key: String,
    val imageDataUrl: String?,
    val expiresInSeconds: Int = 180,
)

data class LoginQrStatus(
    val status: Int,
    val token: String? = null,
    val userId: Long = 0,
    val nickname: String? = null,
    val avatarUrl: String? = null,
)

class KuGouApiException(
    message: String,
    val code: Int = 0,
    val verification: Boolean = false,
) : Exception(message)

class PaidTrackException(message: String) : Exception(message)

class PlaybackUnavailableException(message: String) : Exception(message)
