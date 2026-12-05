package com.whalebeat.tv.data

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs

/**
 * 把「歌」翻译成「MV」。
 *
 * 酷狗的 MV 和音频是两套 ID，歌单里拿到的 Song 没有任何字段能直接跳到 MV，
 * 只能拿「歌名 + 歌手」再去 MV 搜索里捞一次，然后按规范化后的歌名做精确匹配。
 * 冷门歌、翻唱、纯音乐基本捞不到，那就当它没有 MV（跳过，不做模糊匹配，
 * 免得把别人的翻唱当成这支歌的 MV 播出去）。
 */
/** MV 版本偏好，对应设置页里那个二选一。 */
enum class MvVersionPreference { ORIGINAL_FIRST, KTV_FIRST }

class MvRepository(
    private val api: KuGouClient,
    /**
     * 同一首歌在酷狗里常常有好几支 MV（原版 / KTV 版 / 演唱会版 / 伴奏版），
     * 搜索结果按热度排，默认拿到的不一定是想要的那一支。匹配成功后再按这里
     * 的偏好挑一次；设置页的「原版优先 / KTV 优先」就是通过这个回调传进来的，
     * 用回调而不是字段，切换后下一次匹配立刻生效。
     */
    private val preference: () -> MvVersionPreference = { MvVersionPreference.ORIGINAL_FIRST },
) {

    /** 一次搜索最多问 4 个，再多容易被上游限流。 */
    private val semaphore = Semaphore(4)

    suspend fun search(keyword: String, page: Int = 1, pageSize: Int = 30): MvSearchPage =
        api.searchMv(keyword, page, pageSize)

    /**
     * 为一首歌找 MV；返回 null 表示这支歌没有 MV（或匹配不到可信的结果）。
     *
     * [durationMs] 是这首歌本身的时长，用来把 27 秒的「副歌版」、88 秒的片段
     * 这类残片排到最后；拿不到就传 0，只按版本类型挑。
     */
    suspend fun match(title: String, artist: String, durationMs: Long = 0L): MvItem? {
        if (title.isBlank()) return null
        val keyword = if (artist.isBlank()) title else "$title $artist"
        val page = semaphore.withPermit {
            runCatching { api.searchMv(keyword, 1, 10) }.getOrNull()
        } ?: return null
        val hits = page.items.filter { isSame(title, artist, it) }
        if (hits.isEmpty()) return null

        // 先剔掉明显不是「一整支 MV」的残片。整页都是残片就退回原集合：
        // 宁可放一支短的，也不要凭空判这首歌没有 MV。
        val whole = if (durationMs > 0) {
            hits.filter { it.durationMs <= 0 || it.durationMs >= durationMs * 6 / 10 }
        } else {
            hits
        }
        val pool = whole.ifEmpty { hits }
        val ktvFirst = preference() == MvVersionPreference.KTV_FIRST
        return pool.minWithOrNull(
            compareBy<MvItem> { rank(it, ktvFirst) }
                .thenBy { durationGap(it, durationMs) }
                .thenByDescending { it.heat },
        )
    }

    /** 给一批歌批量找 MV，结果按原顺序回。并发上限由 semaphore 控制。 */
    suspend fun matchAll(
        songs: List<Song>,
        onEach: suspend (index: Int, mv: MvItem?) -> Unit,
    ) {
        songs.forEachIndexed { index, song ->
            val mv = match(song.title, song.artist)
            onEach(index, mv)
        }
    }

    /**
     * KTV 页专用：为一首歌同时找出「KTV 版」和「普通版」两档画面，找不到就都为空。
     *
     * 和 [match] 的区别有两处：优先级固定是 KTV 版在前（KTV 页就是要唱），
     * 以及带 KTV 标记的候选不再被时长扣分排到后面。原有 [match] 完全不受影响，
     * MV 页仍按设置里的版本偏好走。
     */
    suspend fun matchForKtv(title: String, artist: String, durationMs: Long = 0L): KtvVisuals {
        if (title.isBlank()) return KtvVisuals()
        val keyword = if (artist.isBlank()) title else "$title $artist"
        val page = semaphore.withPermit {
            runCatching { api.searchMv(keyword, 1, 10) }.getOrNull()
        } ?: return KtvVisuals()
        val hits = page.items.filter { isSame(title, artist, it) }
        if (hits.isEmpty()) return KtvVisuals()

        // 和 match() 同一套残片过滤：整页都是残片时退回原集合。
        val whole = if (durationMs > 0) {
            hits.filter { it.durationMs <= 0 || it.durationMs >= durationMs * 6 / 10 }
        } else {
            hits
        }
        val pool = whole.ifEmpty { hits }

        fun pick(candidates: List<MvItem>): MvItem? = candidates.minWithOrNull(
            compareBy<MvItem> { durationGap(it, durationMs) }.thenByDescending { it.heat },
        )

        val ktv = pick(pool.filter { isKtvTagged(it) })
        // 普通版优先挑非现场；整页只有现场时才退而求其次。
        val plain = pick(pool.filter { !isKtvTagged(it) && !isLiveTagged(it) })
            ?: pick(pool.filter { !isKtvTagged(it) })
        return KtvVisuals(ktv = ktv, plain = plain)
    }

    private fun isKtvTagged(mv: MvItem): Boolean = KTV_TAG.containsMatchIn(mv.title)

    private fun isLiveTagged(mv: MvItem): Boolean = LIVE_TAG.containsMatchIn(mv.title)

    /**
     * 版本类型的优先级，数字越小越优先。
     *
     * 原版优先：普通 MV 0、演唱会 1、其他 2、KTV 3。
     * KTV 优先：KTV 0、普通 1、演唱会 2、其他 3。
     * 之所以两边都把演唱会放在 KTV 后面（原版模式下反而把演唱会放第二），
     * 是因为「原版」的反面是伴奏/字幕版；演唱会至少还是原唱整首。
     * 注意要在原始标题上判，clean() 会把括号里的「(KTV版)」整段抹掉。
     */
    private fun rank(mv: MvItem, ktvFirst: Boolean): Int {
        val ktv = KTV_TAG.containsMatchIn(mv.title)
        val live = LIVE_TAG.containsMatchIn(mv.title)
        return if (ktvFirst) {
            when {
                ktv -> 0
                live -> 2
                else -> 1
            }
        } else {
            when {
                ktv -> 3
                live -> 1
                else -> 0
            }
        }
    }

    /** 时长和这首歌对不上就降一档，±15 秒以内算同一支。 */
    private fun durationGap(mv: MvItem, expectedMs: Long): Int {
        if (expectedMs <= 0 || mv.durationMs <= 0) return 0
        return if (abs(mv.durationMs - expectedMs) <= 15_000) 0 else 1
    }

    private fun isSame(title: String, artist: String, mv: MvItem): Boolean {
        val wanted = clean(title)
        val found = clean(mv.title)
        if (wanted.isBlank() || found.isBlank()) return false
        val titleOk = wanted == found ||
            (found.length > wanted.length && found.length - wanted.length <= 3 && found.contains(wanted))
        if (!titleOk) return false
        val wantArtist = clean(artist)
        val foundArtist = clean(mv.artist)
        if (wantArtist.isBlank() || foundArtist.isBlank()) return true
        if (wantArtist.contains(foundArtist) || foundArtist.contains(wantArtist)) return true
        val wantSet = splitArtists(artist)
        val foundSet = splitArtists(mv.artist)
        return wantSet.any { foundSet.contains(it) }
    }

    /** 去掉括号备注、空白和连接符，只留下「这首歌到底叫什么」。 */
    private fun clean(value: String): String = value
        .lowercase()
        .replace(Regex("[（(\\[【].*?[）)\\]】]"), "")
        .replace(Regex("[\\s·•\\-—_/、,，.。!！?？'\"“”]"), "")
        .trim()

    private fun splitArtists(value: String): Set<String> = value
        .split('/', '&', '、', ',', '，', ';', '；')
        .map { clean(it) }
        .filter { it.isNotBlank() }
        .toSet()

    private companion object {
        /** KTV 标记：KTV / KTV版 / 卡拉OK。 */
        val KTV_TAG = Regex("ktv|卡拉\\s*ok", RegexOption.IGNORE_CASE)

        /** 现场类标记。 */
        val LIVE_TAG = Regex("演唱会|现场|首唱会|巡演|live", RegexOption.IGNORE_CASE)
    }
}
