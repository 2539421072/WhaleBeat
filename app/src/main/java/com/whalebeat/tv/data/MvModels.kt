package com.whalebeat.tv.data

/**
 * 一支 MV。
 *
 * MV 和音频是两套 ID：音频用 file hash + album_audio_id，MV 只有自己的 mvhash，
 * 搜索结果里也拿不到歌曲 hash。所以歌单里的歌要变成 MV 只能按「歌名 + 歌手」重新搜一次，
 * 这也是 MvRepository 存在的原因。
 */
data class MvItem(
    val hash: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val coverUrl: String?,
    val albumId: Long = 0L,
    val publishDate: String = "",
    val heat: Long = 0L,
) {
    /** 搜索结果里的 imgurl 带 {size} 占位，和歌曲封面一个套路。 */
    val coverLarge: String? get() = coverUrl?.replace("{size}", "720")
    val coverSmall: String? get() = coverUrl?.replace("{size}", "320")
}

data class MvSearchPage(
    val items: List<MvItem> = emptyList(),
    val total: Int = 0,
)

/** MV 直链。backupUrl 只在主域名挂掉时用，平时忽略。 */
data class MvStream(
    val url: String,
    val backupUrl: String? = null,
    val sizeBytes: Long = 0L,
)

/**
 * 歌单里某一首歌找到 MV 没有。歌单详情先出歌单，MV 映射在后台逐首补，
 * 所以每一项都会经历 UNKNOWN -> SEARCHING -> FOUND / MISSING。
 */
enum class MvMatchState { UNKNOWN, SEARCHING, FOUND, MISSING }

data class MvCandidate(
    val title: String,
    val artist: String,
    val durationMs: Long,
    val coverUrl: String?,
    val state: MvMatchState = MvMatchState.UNKNOWN,
    val mv: MvItem? = null,
)
