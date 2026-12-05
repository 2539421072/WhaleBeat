package com.whalebeat.tv.data

/**
 * KTV 页的画面来源。
 *
 * KTV 版自带烧录字幕、多半还是伴奏，是唱起来最省事的一档；
 * 普通 MV 只当画面，声音走原曲、字幕由 App 画；
 * 连 MV 都没有的歌，用歌手写真顶画面，其它两样照旧。
 */
enum class KtvVisual { KTV, PLAIN, PHOTO }

/** 一首歌在 KTV 页里的完整形态：声音永远是这首歌，画面按 [visual] 决定。 */
data class KtvTrack(
    val song: Song,
    /** 标题带 KTV 标记、时长也对得上的那支 MV。 */
    val ktv: MvItem? = null,
    /** 普通 / 演唱会版 MV，用来在 KTV 版不可用时顶画面。 */
    val plain: MvItem? = null,
    /** 歌手写真，取不到就退到队列里同歌手的封面。 */
    val photos: List<String> = emptyList(),
    /** 这首歌的画面已经查过一轮了（UI 用来显示「匹配中 / 已匹配」）。 */
    val matched: Boolean = false,
    /** 用户手动换过画面源，非空时优先于自动判定。 */
    val override: KtvVisual? = null,
) {
    val autoVisual: KtvVisual
        get() = when {
            ktv != null -> KtvVisual.KTV
            plain != null -> KtvVisual.PLAIN
            else -> KtvVisual.PHOTO
        }

    val visual: KtvVisual get() = override ?: autoVisual

    /** 当前画面用哪支 MV；写真模式没有。 */
    val mv: MvItem?
        get() = when (visual) {
            KtvVisual.KTV -> ktv ?: plain
            KtvVisual.PLAIN -> plain ?: ktv
            KtvVisual.PHOTO -> null
        }

    /** 这支画面需要它自己的声音吗（只有 KTV 版需要）。 */
    val videoCarriesAudio: Boolean get() = visual == KtvVisual.KTV

    /** 切换画面源时能切到哪几档，至少有一个（写真一定可用）。 */
    val availableVisuals: List<KtvVisual>
        get() = buildList {
            if (ktv != null) add(KtvVisual.KTV)
            if (plain != null) add(KtvVisual.PLAIN)
            add(KtvVisual.PHOTO)
        }
}

/** 一首歌能拿到的两档 MV 画面。都为空就说明只能放写真。 */
data class KtvVisuals(
    val ktv: MvItem? = null,
    val plain: MvItem? = null,
)
