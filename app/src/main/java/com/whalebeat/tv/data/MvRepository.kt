package com.whalebeat.tv.data

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 把「歌」翻译成「MV」。
 *
 * 酷狗的 MV 和音频是两套 ID，歌单里拿到的 Song 没有任何字段能直接跳到 MV，
 * 只能拿「歌名 + 歌手」再去 MV 搜索里捞一次，然后按规范化后的歌名做精确匹配。
 * 冷门歌、翻唱、纯音乐基本捞不到，那就当它没有 MV（跳过，不做模糊匹配，
 * 免得把别人的翻唱当成这支歌的 MV 播出去）。
 */
class MvRepository(private val api: KuGouClient) {

    /** 一次搜索最多问 4 个，再多容易被上游限流。 */
    private val semaphore = Semaphore(4)

    suspend fun search(keyword: String, page: Int = 1, pageSize: Int = 30): MvSearchPage =
        api.searchMv(keyword, page, pageSize)

    /** 为一首歌找 MV；返回 null 表示这支歌没有 MV（或匹配不到可信的结果）。 */
    suspend fun match(title: String, artist: String): MvItem? {
        if (title.isBlank()) return null
        val keyword = if (artist.isBlank()) title else "$title $artist"
        val page = semaphore.withPermit {
            runCatching { api.searchMv(keyword, 1, 10) }.getOrNull()
        } ?: return null
        return page.items.firstOrNull { isSame(title, artist, it) }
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
}
