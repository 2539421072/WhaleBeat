package com.whalebeat.tv.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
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
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher

/**
 * 麦动 KTV 的 Muse 曲库：登录 → 拉取全量 SQLite 快照（.db.gz）→ 解压成临时库 →
 * 抽取成紧凑点歌库（歌名 / 歌手 / 语种 / 拼音 / 标签 / 热度 + 歌手表 + 分类表）。
 *
 * 下游点歌只需要 musicno，所以原始 1GB 的曲库不会留在设备上。
 */
class KtvCatalog(context: Context) {
    data class KtvSong(
        val musicno: String,
        val title: String,
        val singer: String,
        val lang: String,
        val titleInit: String = "",
        val titlePy: String = "",
        val singerInit: String = "",
        val singerPy: String = "",
        val tags: String = "",
    )

    data class CatalogState(
        val ready: Boolean = false,
        val count: Int = 0,
        val busy: Boolean = false,
        val phase: String = "",
        val progress: Float = 0f,
        val error: String? = null,
        /** 旧版曲库索引（缺少拼音/歌手/分类字段），需要重新同步一次。 */
        val outdated: Boolean = false,
    )

    data class TagInfo(val name: String, val count: Int)
    data class SingerInfo(val name: String, val count: Int)
    data class LangInfo(val name: String, val count: Int)

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val dir: File =
        File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "ktv").apply { mkdirs() }

    private val dbFile = File(dir, "catalog.db")
    private val gzFile = File(dir, "catalog.db.gz")
    private val rawFile = File(dir, "catalog_raw.db")
    private val tmpDbFile = File(dir, "catalog_build.db")

    private val _state = MutableStateFlow(CatalogState())
    val state: StateFlow<CatalogState> = _state.asStateFlow()

    private var job: Job? = null

    @Volatile private var hotCache: List<KtvSong>? = null
    @Volatile private var singerCache: List<SingerInfo>? = null
    @Volatile private var tagCache: List<TagInfo>? = null
    @Volatile private var langCache: List<LangInfo>? = null

    init {
        refresh()
    }

    fun refresh() {
        scope.launch {
            val info = withContext(Dispatchers.IO) {
                if (!dbFile.exists() || dbFile.length() < 4096) return@withContext null
                runCatching {
                    SQLiteDatabase.openDatabase(
                        dbFile.path, null, SQLiteDatabase.OPEN_READONLY,
                    ).use { db ->
                        val version = db.version
                        val count = db.rawQuery("SELECT COUNT(*) FROM songs", null).use { c ->
                            if (c.moveToFirst()) c.getInt(0) else 0
                        }
                        Triple(version, count, dbHasColumn(db, "songs", "title_py"))
                    }
                }.getOrNull()
            }
            if (info == null) {
                _state.update { it.copy(ready = false, count = 0, outdated = false) }
            } else {
                val (version, count, hasCol) = info
                val current = version >= SCHEMA_VERSION && hasCol
                _state.update {
                    it.copy(
                        ready = current && count > 0,
                        count = if (current) count else 0,
                        outdated = !current && count > 0,
                    )
                }
            }
        }
    }

    fun sync() {
        if (_state.value.busy) return
        job?.cancel()
        job = scope.launch {
            _state.update {
                it.copy(busy = true, error = null, outdated = false, phase = "正在登录 Muse 曲库…", progress = 0f)
            }
            try {
                val t0 = nowMs()
                val info = withContext(Dispatchers.IO) { fetchSyncInfo() }
                val t1 = nowMs()
                perf("syncInfo ${t1 - t0}ms")
                withContext(Dispatchers.IO) { download(info.url, gzFile) }
                val t2 = nowMs()
                perf("download ${t2 - t1}ms gz=${gzFile.length() / 1048576}MB")
                _state.update { it.copy(phase = "正在解压曲库…", progress = 0f) }
                withContext(Dispatchers.IO) { decompress(gzFile, rawFile) }
                gzFile.delete()
                val t3 = nowMs()
                perf("decompress ${t3 - t2}ms raw=${rawFile.length() / 1048576}MB")
                _state.update { it.copy(phase = "正在生成点歌索引…", progress = 0f) }
                withContext(Dispatchers.IO) { buildCompact(rawFile, tmpDbFile) }
                rawFile.delete()
                val t4 = nowMs()
                perf("buildCompact ${t4 - t3}ms out=${tmpDbFile.length() / 1048576}MB")
                if (dbFile.exists()) dbFile.delete()
                if (!tmpDbFile.renameTo(dbFile)) {
                    tmpDbFile.copyTo(dbFile, overwrite = true)
                    tmpDbFile.delete()
                }
                clearCaches()
                val count = withContext(Dispatchers.IO) { countRows() }
                perf("total ${nowMs() - t0}ms songs=$count")
                _state.update {
                    CatalogState(ready = count > 0, count = count, busy = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                perf("sync failed: ${e.javaClass.simpleName} ${e.message}")
                gzFile.delete()
                rawFile.delete()
                tmpDbFile.delete()
                _state.update {
                    it.copy(busy = false, error = e.message ?: "曲库同步失败")
                }
            }
        }
    }

    fun cancelSync() {
        job?.cancel()
        job = null
        gzFile.delete()
        rawFile.delete()
        tmpDbFile.delete()
        _state.update { it.copy(busy = false, phase = "", progress = 0f, error = "已取消同步") }
    }

    /** 只保留最近一次同步时间，方便设置页以后显示。 */
    fun catalogUpdatedAt(): Long = dbFile.lastModified()

    // ------------------------------------------------------------------ 查询

    private fun openRo(): SQLiteDatabase? {
        if (!dbFile.exists() || dbFile.length() < 4096) return null
        return runCatching {
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        }.getOrNull()
    }

    private fun cursorSong(c: android.database.Cursor): KtvSong? {
        val musicno = c.getString(0) ?: return null
        return KtvSong(
            musicno = musicno,
            title = c.getString(1) ?: "",
            singer = c.getString(2) ?: "",
            lang = c.getString(3) ?: "",
            titleInit = c.getString(4) ?: "",
            titlePy = c.getString(5) ?: "",
            singerInit = c.getString(6) ?: "",
            singerPy = c.getString(7) ?: "",
            tags = c.getString(8) ?: "",
        )
    }

    private fun querySongs(sql: String, args: Array<String>?): List<KtvSong> {
        val db = openRo() ?: return emptyList()
        val out = ArrayList<KtvSong>()
        runCatching {
            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) cursorSong(c)?.let { out.add(it) }
            }
        }
        db.close()
        return out
    }

    private val songCols =
        "SELECT musicno, title, singer, lang, title_init, title_py, singer_init, singer_py, tags FROM songs "

    fun hot(limit: Int = 60): List<KtvSong> {
        hotCache?.let { return it.take(limit) }
        val list = querySongs(
            songCols + "ORDER BY hot DESC, rec DESC LIMIT 240", null,
        )
        hotCache = list
        return list.take(limit)
    }

    private fun compactKey(value: String): String =
        value.lowercase().filter { it.isLetterOrDigit() }

    /**
     * 搜歌：支持中文歌名 / 歌手原名、完整拼音（linjunjie）、外文名去空格标点（shapeofyou）
     * 以及拼音首字母串（bwsezdg / ljj）。
     *
     * 首字母串这一路是兜底：曲库表里的 title_init / singer_init 只存了首字母一个字符，
     * 光靠它永远匹配不上「不为谁而作的歌」→ bwsezdg。这里改用拼音连写串做
     * 「按顺序依次出现」的子序列匹配（b%w%s%e%z%d%g%），命中后排在精确匹配之后。
     */
    fun search(keyword: String, limit: Int = 60): List<KtvSong> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return hot(limit)
        val escaped = escapeLike(kw)
        val like = "%$escaped%"
        // 曲库里的外文歌名/歌手去掉了空格和标点（如 SHAPEOFYOU / CREEPINUPONYOU / EDSHEERAN），
        // 搜索词也必须只保留字母数字后再去匹配 title_py / singer_py，
        // 否则带空格或撇号的英文歌（Shape of You / Creepin' Up On You）永远搜不到。
        val compact = compactKey(kw).ifEmpty { kw.lowercase() }
        val pyLike = "%${escapeLike(compact)}%"
        val initLike = "${escapeLike(compact.uppercase())}%"
        val exact =
            "title LIKE ? ESCAPE '\\' OR singer LIKE ? ESCAPE '\\' " +
                "OR title_py LIKE ? ESCAPE '\\' OR singer_py LIKE ? ESCAPE '\\' " +
                "OR title_init LIKE ? ESCAPE '\\'"
        val exactArgs = arrayOf(like, like, pyLike, pyLike, initLike)
        // 纯字母、长度 2~12 才当拼音首字母串处理，避免单字母把整库拖进来
        val initials: String? = if (compact.length in 2..12 && compact.all { it in 'a'..'z' }) {
            compact.map { escapeLike(it.toString()) }.joinToString("%") + "%"
        } else {
            null
        }
        if (initials == null) {
            return querySongs(
                songCols + "WHERE $exact ORDER BY hot DESC, rec DESC LIMIT ?",
                exactArgs + limit.toString(),
            )
        }
        return querySongs(
            songCols +
                "WHERE $exact OR title_py LIKE ? ESCAPE '\\' OR singer_py LIKE ? ESCAPE '\\' " +
                // 排序：精确命中（原名 / 完整拼音 / 首字母前缀）→ 歌手首字母串命中 → 仅歌名首字母串命中，
                // 同一档里再按热度，这样搜 ljj 先出林俊杰，而不是被歌名里碰巧撞上字母的歌挤掉
                "ORDER BY (CASE WHEN $exact THEN 0 WHEN singer_py LIKE ? ESCAPE '\\' THEN 1 ELSE 2 END), " +
                "hot DESC, rec DESC LIMIT ?",
            exactArgs + arrayOf(initials, initials) + exactArgs + arrayOf(initials) + limit.toString(),
        )
    }

    fun byMusicno(musicno: String): KtvSong? =
        querySongs(songCols + "WHERE musicno = ? LIMIT 1", arrayOf(musicno)).firstOrNull()

    /**
     * 同一首歌的其它版本：曲库里常有几条同名条目（不同 musicno），其中一部分在麦动那边没有可用源。
     * 播放层取不到源时用它在同名版本之间自动换一个试。同歌手的排前面，再按热度。
     */
    fun alternates(song: KtvSong, limit: Int = 6): List<KtvSong> {
        val title = song.title.trim()
        val key = compactKey(title)
        if (key.isBlank()) return emptyList()
        val raw = querySongs(
            songCols + "WHERE (title = ? OR title LIKE ? ESCAPE '\\') AND musicno != ? " +
                "ORDER BY hot DESC, rec DESC LIMIT 60",
            arrayOf(title, "%${escapeLike(title)}%", song.musicno),
        )
        val same = raw.filter {
            val c = compactKey(it.title.trim())
            c.isNotBlank() && (c == key || c.startsWith(key) || c.endsWith(key) || key.startsWith(c) || key.endsWith(c))
        }
        val sKey = compactKey(song.singer.substringBefore("/"))
        val sameSinger = if (sKey.isBlank()) emptyList() else same.filter { compactKey(it.singer).contains(sKey) }
        return (sameSinger + same.filterNot { sameSinger.contains(it) }).distinctBy { it.musicno }.take(limit)
    }

    /**
     * 把酷狗歌单里的一首歌匹配到 KTV 曲库（歌名精确 + 歌手优先，其次歌名包含）。
     * 酷狗歌单里的歌名常带《》、引号、全角括号、(Live)、feat. 之类的修饰，
     * 直接拿去 LIKE 很容易一条都搜不到，所以先规范化，再逐级回退。
     */
    fun matchSong(title: String, artist: String): KtvSong? {
        val raw = title.trim()
        if (raw.isBlank()) return null
        val t = normalizeTitle(raw)
        if (t.isBlank()) return null
        val a = normalizeArtist(artist)
        android.util.Log.d("KtvMatch", "in raw=[$raw] len=${raw.length} norm=[$t] artist=[$a]")

        fun pick(candidates: List<KtvSong>, key: String): KtvSong? {
            if (candidates.isEmpty()) return null
            val tKey = compactKey(key)
            if (tKey.isBlank()) return null
            val exact = candidates.filter { compactKey(it.title.trim()) == tKey }
            // 没有完全同名的，就只认「标题互以前后缀相接」的（曲库标题带后缀 / 歌单标题带后缀）；
            // 中间包含不算（否则「lit」会硬塞进 REALITY 这种毫不相干的歌），再不沾边的一律不认。
            val pool = if (exact.isNotEmpty()) {
                exact
            } else {
                candidates.filter {
                    val c = compactKey(it.title.trim())
                    c.isNotBlank() &&
                        (c.startsWith(tKey) || c.endsWith(tKey) || tKey.startsWith(c) || tKey.endsWith(c))
                }
            }
            if (pool.isEmpty()) return null
            val aKey = compactKey(a)
            if (aKey.isNotBlank()) {
                pool.firstOrNull {
                    val sKey = compactKey(it.singer)
                    sKey.contains(aKey) || aKey.contains(sKey)
                }?.let { return it }
            }
            return pool.firstOrNull()
        }

        // 1) 规范化后的原样
        var hit = pick(search(t, limit = 60), t)
        // 2) 歌名中间夹了空格（如「茉 莉 雨」）
        val squeezed = t.replace(" ", "")
        if (hit == null && squeezed.isNotBlank() && squeezed != t) {
            hit = pick(search(squeezed, limit = 60), squeezed)
        }
        // 3) 去掉括号 / 横线 / feat 等后缀（主歌名太短的不做这一步，免得匹配到不相干的歌）
        val base = stripDecorations(t)
        val baseOk = base.isNotBlank() && base != t && baseWorthTrying(base)
        if (hit == null && baseOk) {
            hit = pick(search(base, limit = 60), base)
        }
        // 4) 曲库自己带后缀：按主歌名前缀再查一次
        if (hit == null && baseOk) {
            val like = "${escapeLike(base)}%"
            val prefix = querySongs(
                songCols + "WHERE title LIKE ? ESCAPE '\\' ORDER BY hot DESC, rec DESC LIMIT 60",
                arrayOf(like),
            )
            hit = pick(prefix, base)
        }
        android.util.Log.d("KtvMatch", "out ${hit?.musicno} [${hit?.title}] / [${hit?.singer}]")
        return hit
    }

    /** 去掉书名号、引号、零宽字符，把全角括号 / 空格规整成半角，供 LIKE 匹配。 */
    private fun normalizeTitle(raw: String): String =
        raw
            .replace('\u3000', ' ')
            .replace(Regex("[\u200B-\u200D\uFEFF]"), "")
            .replace('《', ' ')
            .replace('》', ' ')
            .replace('「', ' ')
            .replace('」', ' ')
            .replace('“', ' ')
            .replace('”', ' ')
            .replace('"', ' ')
            .replace('【', '[')
            .replace('】', ']')
            .replace('（', '(')
            .replace('）', ')')
            .replace(Regex("\\s+"), " ")
            .trim()

    /** 取歌单里歌手字段的第一位（常写成「A/B」「A、B」）。 */
    private fun normalizeArtist(raw: String): String =
        raw.trim()
            .substringBefore("/")
            .substringBefore("、")
            .substringBefore(",")
            .substringBefore("，")
            .replace('\u3000', ' ')
            .trim()

    /** 主歌名是否值得拿来回退匹配：含中文的 2 字以上即可，纯英文的至少 4 个字母。 */
    private fun baseWorthTrying(base: String): Boolean {
        val compact = compactKey(base)
        if (compact.isBlank()) return false
        val hasCjk = base.any { it.code in 0x4E00..0x9FFF }
        return if (hasCjk) compact.length >= 2 else compact.length >= 4
    }

    /** 去掉 (Live)、[伴奏]、- 现场版、feat. xxx 之类的主歌名后缀。 */
    private fun stripDecorations(t: String): String {
        var s = t
            .substringBefore("(")
            .substringBefore("[")
            .substringBefore("{")
        s = s.substringBefore(" - ").substringBefore("-").substringBefore(" / ").substringBefore("/").substringBefore("|")
        val lower = s.lowercase()
        listOf(" feat.", " feat ", " ft.", " ft ", " featuring ").forEach { k ->
            val idx = lower.indexOf(k)
            if (idx > 0) s = s.substring(0, idx)
        }
        return s.trim()
    }

    fun byLanguage(lang: String, limit: Int = 120): List<KtvSong> =
        querySongs(
            songCols + "WHERE lang = ? ORDER BY hot DESC, rec DESC LIMIT ?",
            arrayOf(lang, limit.toString()),
        )

    /** tag 为纯标签名，库里存成 |a|b| 形式，用 |tag| 精确匹配。 */
    fun byTag(tag: String, limit: Int = 120): List<KtvSong> =
        querySongs(
            songCols + "WHERE tags LIKE ? ESCAPE '\\' ORDER BY hot DESC, rec DESC LIMIT ?",
            arrayOf("%|${escapeLike(tag)}|%", limit.toString()),
        )

    fun songsBySinger(singer: String, limit: Int = 120): List<KtvSong> =
        querySongs(
            songCols + "WHERE singer = ? ORDER BY hot DESC, rec DESC LIMIT ?",
            arrayOf(singer, limit.toString()),
        )

    fun byInitial(letter: String, limit: Int = 120): List<KtvSong> {
        val ch = letter.trim().uppercase().take(1)
        if (ch.isEmpty()) return emptyList()
        return querySongs(
            songCols + "WHERE title_init LIKE ? ESCAPE '\\' ORDER BY hot DESC, rec DESC LIMIT ?",
            arrayOf("${escapeLike(ch)}%", limit.toString()),
        )
    }

    fun singers(limit: Int = 300): List<SingerInfo> {
        singerCache?.let { c ->
            if (c.size >= limit) return c.take(limit)
        }
        val db = openRo() ?: return emptyList()
        val out = ArrayList<SingerInfo>()
        runCatching {
            db.rawQuery(
                "SELECT name, count FROM singers WHERE count > 0 ORDER BY hot DESC, count DESC LIMIT 600",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    if (name.isNotBlank()) out.add(SingerInfo(name, c.getInt(1)))
                }
            }
        }
        db.close()
        singerCache = out
        return out.take(limit)
    }

    fun searchSingers(keyword: String, limit: Int = 120): List<SingerInfo> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return singers(limit)
        val db = openRo() ?: return emptyList()
        val out = ArrayList<SingerInfo>()
        val like = "%${escapeLike(kw)}%"
        runCatching {
            db.rawQuery(
                "SELECT name, count FROM singers WHERE name LIKE ? ESCAPE '\\' AND count > 0 " +
                    "ORDER BY hot DESC, count DESC LIMIT ?",
                arrayOf(like, limit.toString()),
            ).use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    if (name.isNotBlank()) out.add(SingerInfo(name, c.getInt(1)))
                }
            }
        }
        db.close()
        return out
    }

    fun tags(limit: Int = 80): List<TagInfo> {
        tagCache?.let { c ->
            if (c.size >= limit) return c.take(limit)
        }
        val db = openRo() ?: return emptyList()
        val out = ArrayList<TagInfo>()
        runCatching {
            db.rawQuery(
                "SELECT name, count FROM tags WHERE count > 0 ORDER BY count DESC LIMIT 200", null,
            ).use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    if (name.isNotBlank()) out.add(TagInfo(name, c.getInt(1)))
                }
            }
        }
        db.close()
        tagCache = out
        return out.take(limit)
    }

    fun languages(): List<LangInfo> {
        langCache?.let { return it }
        val db = openRo() ?: return emptyList()
        val out = ArrayList<LangInfo>()
        runCatching {
            db.rawQuery(
                "SELECT lang, COUNT(*) FROM songs WHERE lang IS NOT NULL AND lang != '' " +
                    "GROUP BY lang ORDER BY COUNT(*) DESC",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(LangInfo(c.getString(0) ?: "", c.getInt(1)))
                }
            }
        }
        db.close()
        langCache = out
        return out
    }

    private fun escapeLike(s: String) = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    /**
     * 建库时写 title_init / singer_init：原始库的 name_cap 如果本身就是完整的拼音首字母串
     * （全是字母、并且比全拼 name_full 短），就整串留下来，「不为谁而作的歌」→ BWSEZDG 才能精确命中；
     * 拿不准（长度不够、带数字或符号、和全拼一样长）时退回只存首字母，按首字母分类照旧可用。
     */
    private fun initialsOf(nameCap: String, nameFull: String): String =
        if (nameCap.length >= 2 && nameCap.length < nameFull.length && nameCap.all { it.isLetter() }) {
            nameCap.uppercase()
        } else {
            nameCap.take(1).uppercase()
        }

    private fun clearCaches() {
        hotCache = null
        singerCache = null
        tagCache = null
        langCache = null
    }

    private fun nowMs(): Long = android.os.SystemClock.elapsedRealtime()

    /**
     * 曲库同步各阶段耗时，排查「电视上建索引要半小时」用。
     * 除了 logcat（部分电视固件会把第三方日志丢掉）再落一份到 ktv/perf.log，方便事后对比。
     */
    private fun perf(msg: String) {
        android.util.Log.i("KtvPerf", msg)
        runCatching {
            val f = File(dir, "perf.log")
            if (f.length() > 256L * 1024) f.delete()
            val stamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA)
                .format(java.util.Date())
            f.appendText("$stamp $msg\n")
        }
    }


    // ------------------------------------------------------------ Muse 接口

    private data class SyncInfo(val url: String)

    private fun fetchSyncInfo(): SyncInfo {
        val enc = rsaEncrypt("{\"device_id\":\"$DEVICE_ID\"}")
        val loginBody = JSONObject()
            .put("encrypted_data", enc)
            .put("ip", "172.16.32.15")
            .put("dns", "")
            .put("router", "")
            .put("subnet_mask", "255.255.255.0")
            .put("channel", "common")
            .put("mode", "ott")
            .toString()
        val (code1, text1, cookie) = postJson("$MUSE_HOST/mls-api/v1/login", loginBody, null)
        if (code1 !in 200..299) throw IllegalStateException("Muse 登录失败（HTTP $code1）")
        val j1 = JSONObject(text1)
        if (!j1.optBoolean("authorized")) throw IllegalStateException("Muse 拒绝了设备认证")

        val syncBody = JSONObject().put("last_sync_at", 0).put("music_file_type", 214).toString()
        val (code2, text2, _) = postJson("$MUSE_HOST/mls-api/v1/sqlite/sync", syncBody, cookie)
        if (code2 !in 200..299) throw IllegalStateException("曲库同步接口失败（HTTP $code2）")
        val files = JSONObject(text2).optJSONArray("files") ?: throw IllegalStateException("曲库接口没有返回文件")
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val url = f.optString("url")
            if (url.startsWith("http")) return SyncInfo(url)
        }
        throw IllegalStateException("曲库接口没有可下载的地址")
    }

    private fun postJson(url: String, body: String, cookie: String?): Triple<Int, String, String?> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15_000
        conn.readTimeout = 25_000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        conn.setRequestProperty("User-Agent", "MaidongKTV/1.2")
        if (cookie != null) conn.setRequestProperty("Cookie", cookie)
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val newCookie = cookie ?: conn.headerFields["Set-Cookie"]
            ?.firstOrNull { it.startsWith("muse-portal-connector=") }
            ?.substringBefore(";")
        conn.disconnect()
        return Triple(code, text, newCookie)
    }

    private fun rsaEncrypt(plain: String): String {
        val keyBytes = Base64.decode(RSA_PUBKEY, Base64.DEFAULT)
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    // ------------------------------------------------------------ 下载/构建

    private fun download(url: String, out: File) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", "MaidongKTV/1.2")
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("曲库下载失败（HTTP ${conn.responseCode}）")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: -1L
            var done = 0L
            var lastPost = 0L
            BufferedInputStream(conn.inputStream, 1 shl 18).use { input ->
                FileOutputStream(out).use { output ->
                    val buf = ByteArray(1 shl 18)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done - lastPost > 2 shl 20) {
                            lastPost = done
                            val mb = done / (1024 * 1024)
                            val progress = if (total > 0) (done.toFloat() / total) else 0f
                            _state.update {
                                it.copy(
                                    phase = if (total > 0) {
                                        "正在下载曲库 $mb / ${total / (1024 * 1024)} MB"
                                    } else {
                                        "正在下载曲库 $mb MB"
                                    },
                                    progress = progress.coerceIn(0f, 1f),
                                )
                            }
                        }
                    }
                }
            }
            if (total > 0 && done < total) throw IllegalStateException("曲库下载中断（$done / $total）")
        } finally {
            conn.disconnect()
        }
    }

    private fun decompress(src: File, dst: File) {
        var done = 0L
        var lastPost = 0L
        GZIPInputStream(FileInputStream(src), 1 shl 18).use { input ->
            FileOutputStream(dst).use { output ->
                val buf = ByteArray(1 shl 18)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    if (done - lastPost > (16 shl 20)) {
                        lastPost = done
                        _state.update {
                            it.copy(
                                phase = "正在解压曲库 ${done / (1024 * 1024)} MB",
                                progress = (done.toFloat() / 1_040_000_000f).coerceIn(0f, 1f),
                            )
                        }
                    }
                }
            }
        }
        if (dst.length() < 4096) throw IllegalStateException("曲库解压失败")
    }

    private fun parseTags(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<String>(4)
        // tags_str 形如 ["流行歌曲","寂寞空灵"]
        val trimmed = raw.trim().removePrefix("[").removeSuffix("]")
        for (part in trimmed.split(',')) {
            val t = part.trim().trim('"', ' ', '\'', '[', ']')
            if (t.isNotEmpty() && t != "null" && !out.contains(t)) out.add(t)
        }
        return out
    }

    /** PRAGMA 赋值会返回一行，走 execSQL 会被判成「查询」直接抛异常（等于没设置），这里用 rawQuery 真正生效。 */
    private fun pragma(db: SQLiteDatabase, sql: String) {
        runCatching { db.rawQuery(sql, null).use { it.moveToFirst() } }
    }

    /**
     * 把 1 GB 的原始曲库压成点歌库。
     *
     * 原来是把「歌曲 × 关系表 × 歌手表」的 JOIN 结果一行一行读进 Kotlin 再写出去，
     * 每首歌都要在原始库里做两次 B 树随机查找，电视内存小、闪存慢，半小时就耗在这。
     * 现在把原始库 ATTACH 进来，关联和聚合全部交给 SQLite：
     * 关系表先聚成「song_id → 歌手串」放进临时表，扫描歌曲时每首只需在本地临时表点查一次。
     */
    /**
     * 把 1 GB 的原始曲库压成点歌库。
     *
     * 原来每首歌都要在原始库里做两次 B 树随机查找（关系表一次、歌手表一次），
     * 电视内存小、闪存慢，半小时就耗在这。
     * 现在关系表和歌手表整表读进内存（键用 128 位哈希存成原生数组，不占 Java 堆），
     * 歌曲表只做一次顺序扫描，歌手在内存里配对。
     */
    private fun buildCompact(raw: File, target: File) {
        target.delete()
        val rawDb = SQLiteDatabase.openDatabase(raw.path, null, SQLiteDatabase.OPEN_READONLY)
        val outDb = SQLiteDatabase.openOrCreateDatabase(target, null)
        try {
            pragma(rawDb, "PRAGMA cache_size = -24000")
            pragma(rawDb, "PRAGMA mmap_size = 134217728")
            // 一次性构建的临时库，失败重跑就行：关掉日志和 fsync，排序走临时文件别撑爆电视内存。
            pragma(outDb, "PRAGMA journal_mode = OFF")
            pragma(outDb, "PRAGMA synchronous = OFF")
            pragma(outDb, "PRAGMA temp_store = FILE")
            pragma(outDb, "PRAGMA cache_size = -24000")
            outDb.execSQL(
                "CREATE TABLE songs (" +
                    "musicno TEXT PRIMARY KEY, title TEXT, singer TEXT, lang TEXT, rec INTEGER, hot INTEGER, " +
                    "title_init TEXT, title_py TEXT, singer_init TEXT, singer_py TEXT, tags TEXT)"
            )
            outDb.execSQL("CREATE TABLE singers (name TEXT PRIMARY KEY, count INTEGER, hot INTEGER)")
            outDb.execSQL("CREATE TABLE tags (name TEXT PRIMARY KEY, count INTEGER)")
            val total = rawDb.rawQuery("SELECT COUNT(*) FROM songs WHERE deleted_at IS NULL", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }.coerceAtLeast(1)

            // ---- 歌手表整表进内存（约 14 万行）
            val singerStart = nowMs()
            val singerTotal = rawDb.rawQuery("SELECT COUNT(*) FROM singers", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
            val singerSlot = KeyIndex(singerTotal)
            val sNames = ArrayList<String>(singerTotal)
            val sCaps = ArrayList<String>(singerTotal)
            val sFulls = ArrayList<String>(singerTotal)
            val sHots = IntArray(singerTotal)
            var sLoaded = 0
            rawDb.rawQuery(
                "SELECT id, COALESCE(NULLIF(TRIM(name_trim),''), TRIM(name)), name_cap, name_full, hot_score " +
                    "FROM singers",
                null,
            ).use { c ->
                while (c.moveToNext() && sLoaded < singerTotal) {
                    val id = c.getString(0) ?: continue
                    singerSlot.put(id, sLoaded)
                    sNames.add(c.getString(1) ?: "")
                    sCaps.add(c.getString(2) ?: "")
                    sFulls.add(c.getString(3) ?: "")
                    sHots[sLoaded] = if (c.isNull(4)) Int.MIN_VALUE else c.getInt(4)
                    sLoaded++
                }
            }
            perf("singers loaded ${nowMs() - singerStart}ms rows=$sLoaded")

            // ---- 关系表整表进内存，按 song_id 串成链。
            // 倒序读：链头是 rowid 最小的那一行，遍历顺序和原来 SQL JOIN 的顺序一致。
            val relStart = nowMs()
            val relTotal = rawDb.rawQuery(
                "SELECT COUNT(*) FROM song_singer_relations WHERE deleted_at IS NULL",
                null,
            ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            val songHead = KeyIndex(relTotal)
            val relSlot = IntArray(relTotal)
            val relNext = IntArray(relTotal) { -1 }
            var relLoaded = 0
            var singerMiss = 0
            rawDb.rawQuery(
                "SELECT song_id, singer_id FROM song_singer_relations WHERE deleted_at IS NULL ORDER BY rowid DESC",
                null,
            ).use { c ->
                while (c.moveToNext() && relLoaded < relTotal) {
                    val songId = c.getString(0) ?: continue
                    val singerId = c.getString(1) ?: continue
                    val slot = singerSlot.get(singerId)
                    if (slot < 0) {
                        singerMiss++
                        continue
                    }
                    val prev = songHead.getOrPut(songId, relLoaded)
                    relSlot[relLoaded] = slot
                    relNext[relLoaded] = prev
                    relLoaded++
                }
            }
            perf("relations loaded ${nowMs() - relStart}ms rows=$relLoaded singerNotFound=$singerMiss")

            // ---- 歌曲表顺序扫描，歌手在内存里配对
            val scanStart = nowMs()
            val stmt = outDb.compileStatement(
                "INSERT OR REPLACE INTO songs " +
                    "(musicno, title, singer, lang, rec, hot, title_init, title_py, singer_init, singer_py, tags) " +
                    "VALUES (?,?,?,?,?,?,?,?,?,?,?)"
            )
            val singerCounts = HashMap<String, Int>(1 shl 16)
            val singerHot = HashMap<String, Int>(1 shl 16)
            val tagCounts = HashMap<String, Int>(1 shl 8)
            val singers = ArrayList<String>(4)
            val curTags = ArrayList<String>(4)
            var songs = 0
            var lastPost = 0
            var songMiss = 0
            var multiSinger = 0

            outDb.beginTransaction()
            rawDb.rawQuery(
                "SELECT id, tid, COALESCE(NULLIF(TRIM(name_trim),''), TRIM(name)), name_cap, name_full, " +
                    "lang, rec_score, hot_score, tags_str FROM songs " +
                    "WHERE deleted_at IS NULL AND tid IS NOT NULL AND tid != ''",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    val songId = c.getString(0) ?: continue
                    val tid = c.getString(1) ?: continue
                    val title = c.getString(2) ?: ""
                    val nameCap = c.getString(3)?.trim().orEmpty()
                    val nameFull = c.getString(4)?.trim().orEmpty()
                    val titleInit = initialsOf(nameCap, nameFull)
                    val titlePy = nameFull.lowercase()
                    val lang = c.getString(5) ?: ""
                    val rec = c.getInt(6)
                    val hot = c.getInt(7)
                    curTags.clear()
                    curTags.addAll(parseTags(c.getString(8) ?: ""))
                    val tagsNorm = if (curTags.isEmpty()) "" else "|" + curTags.joinToString("|") + "|"

                    singers.clear()
                    var singerInit = ""
                    var singerPy = ""
                    var singerRawHot = Int.MIN_VALUE
                    var k = songHead.get(songId)
                    var linked = 0
                    while (k >= 0) {
                        linked++
                        val slot = relSlot[k]
                        val singerName = sNames[slot]
                        if (singerName.isNotEmpty() && !singers.contains(singerName)) singers.add(singerName)
                        if (singerInit.isEmpty()) singerInit = initialsOf(sCaps[slot], sFulls[slot])
                        if (singerPy.isEmpty()) singerPy = sFulls[slot].lowercase()
                        val h = sHots[slot]
                        if (h != Int.MIN_VALUE && h > singerRawHot) singerRawHot = h
                        k = relNext[k]
                    }
                    if (linked == 0) songMiss++ else if (linked >= 2) multiSinger++
                    val joined = if (singers.isEmpty()) "" else singers.joinToString("/")

                    stmt.clearBindings()
                    stmt.bindString(1, tid)
                    stmt.bindString(2, title)
                    stmt.bindString(3, joined)
                    stmt.bindString(4, lang)
                    stmt.bindLong(5, rec.toLong())
                    stmt.bindLong(6, hot.toLong())
                    stmt.bindString(7, titleInit)
                    stmt.bindString(8, titlePy)
                    stmt.bindString(9, singerInit)
                    stmt.bindString(10, singerPy)
                    stmt.bindString(11, tagsNorm)
                    stmt.executeInsert()

                    for (s in singers) {
                        singerCounts[s] = (singerCounts[s] ?: 0) + 1
                        val sh = if (singerRawHot != Int.MIN_VALUE) singerRawHot else hot
                        val prev = singerHot[s] ?: Int.MIN_VALUE
                        if (sh > prev) singerHot[s] = sh
                    }
                    for (t in curTags) {
                        tagCounts[t] = (tagCounts[t] ?: 0) + 1
                    }

                    songs++
                    if (songs - lastPost >= 20000) {
                        lastPost = songs
                        _state.update {
                            it.copy(
                                phase = "正在生成点歌索引 $songs / $total",
                                progress = (songs.toFloat() / total).coerceIn(0f, 1f),
                            )
                        }
                    }
                }
            }
            perf("scan ${nowMs() - scanStart}ms songs=$songs noRelation=$songMiss multiSinger=$multiSinger")

            val sStmt = outDb.compileStatement("INSERT OR REPLACE INTO singers (name, count, hot) VALUES (?,?,?)")
            for ((name, cnt) in singerCounts) {
                if (name.isBlank()) continue
                sStmt.clearBindings()
                sStmt.bindString(1, name)
                sStmt.bindLong(2, cnt.toLong())
                sStmt.bindLong(3, (singerHot[name] ?: 0).toLong())
                sStmt.executeInsert()
            }
            val tStmt = outDb.compileStatement("INSERT OR REPLACE INTO tags (name, count) VALUES (?,?)")
            for ((name, cnt) in tagCounts) {
                if (name.isBlank()) continue
                tStmt.clearBindings()
                tStmt.bindString(1, name)
                tStmt.bindLong(2, cnt.toLong())
                tStmt.executeInsert()
            }

            outDb.setTransactionSuccessful()
            outDb.endTransaction()
            val indexStart = nowMs()
            outDb.execSQL("CREATE INDEX idx_songs_hot ON songs(hot DESC, rec DESC)")
            outDb.execSQL("CREATE INDEX idx_songs_lang ON songs(lang)")
            outDb.execSQL("CREATE INDEX idx_songs_singer ON songs(singer)")
            outDb.execSQL("CREATE INDEX idx_songs_init ON songs(title_init)")
            outDb.execSQL("CREATE INDEX idx_singers_hot ON singers(hot DESC, count DESC)")
            outDb.execSQL("CREATE INDEX idx_tags_count ON tags(count DESC)")
            perf("createIndex ${nowMs() - indexStart}ms")
            outDb.version = SCHEMA_VERSION
        } finally {
            runCatching { outDb.close() }
            runCatching { rawDb.close() }
        }
    }

    /**
     * 字符串键 → 整数的开放寻址哈希表，键压成 128 位哈希（两个 Long）。
     * 原始库的 id 是 36 位 UUID，存 71 万个 Java String 会吃掉电视只有 192 MB 的 Java 堆，
     * 这样整张表只是几十兆原生数组，查找纯内存、零磁盘 IO。
     */
    private class KeyIndex(expected: Int) {
        private val mask: Int
        private val h1: LongArray
        private val h2: LongArray
        private val value: IntArray
        private val scratch = LongArray(2)

        init {
            var cap = 16
            while (cap < expected * 2) cap = cap shl 1
            mask = cap - 1
            h1 = LongArray(cap)
            h2 = LongArray(cap)
            value = IntArray(cap) { Int.MIN_VALUE }
        }

        private fun hash(key: String) {
            var a: Long = -0x340d631b7bdddcdbL
            var b: Long = 0x61c8864680b583ebL // 0x9E3779B97F4A7C15 的补码
            for (i in 0 until key.length) {
                val c: Long = key[i].code.toLong()
                a = (a xor c) * 0x100000001B3L
                b = (b + c) * 0x61c8864680b583ebL
                b = b xor (b ushr 29)
            }
            scratch[0] = a
            scratch[1] = b
        }

        fun put(key: String, v: Int) {
            hash(key)
            var i = scratch[0].toInt() and mask
            while (true) {
                val cur = value[i]
                if (cur == Int.MIN_VALUE) {
                    h1[i] = scratch[0]
                    h2[i] = scratch[1]
                    value[i] = v
                    return
                }
                if (h1[i] == scratch[0] && h2[i] == scratch[1]) {
                    value[i] = v
                    return
                }
                i = (i + 1) and mask
            }
        }

        /** 已有就返回旧值并把表头换成 [v]（串链表用）；没有就插入 [v] 并返回 -1。 */
        fun getOrPut(key: String, v: Int): Int {
            hash(key)
            var i = scratch[0].toInt() and mask
            while (true) {
                val cur = value[i]
                if (cur == Int.MIN_VALUE) {
                    h1[i] = scratch[0]
                    h2[i] = scratch[1]
                    value[i] = v
                    return -1
                }
                if (h1[i] == scratch[0] && h2[i] == scratch[1]) {
                    value[i] = v
                    return cur
                }
                i = (i + 1) and mask
            }
        }

        fun get(key: String): Int {
            hash(key)
            var i = scratch[0].toInt() and mask
            while (true) {
                val cur = value[i]
                if (cur == Int.MIN_VALUE) return -1
                if (h1[i] == scratch[0] && h2[i] == scratch[1]) return cur
                i = (i + 1) and mask
            }
        }
    }

    private fun dbHasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        var found = false
        runCatching {
            db.rawQuery("PRAGMA table_info($table)", null).use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) == column) {
                        found = true
                        break
                    }
                }
            }
        }
        return found
    }

    private fun countRows(): Int {
        val db = openRo() ?: return 0
        return db.use { d ->
            d.rawQuery("SELECT COUNT(*) FROM songs", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }
    }

    fun release() {
        job?.cancel()
        scope.cancel()
    }

    private companion object {
        const val SCHEMA_VERSION = 2
        const val DEVICE_ID = "s00e04b021b2d"
        const val MUSE_HOST = "https://mconn.cherryonline.cn"
        const val RSA_PUBKEY =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAucL0oFErd7REM6TSNa3EZdN1YaOs4J1eCybLPyoQ9ru3q1HU67agC9FzhrCG/RvAQUya5iPmQ8Caed05vqcCVcyJChmkSOGQ7DVShe2rGuTMNlpoRV6UzfcraaVS++7m2K/+kSZJ8OAhhhVuqPruMjsFYpdtstAwvyZT28b+eENwzpp9UHqsooZc7FZ0H8kTbs6XMkw4nIWo+4HoPAhNLEY+xdHvwY6drF/3WDTvsaoMrs73TVQCEEHzZNIz2H/is9VLMnIyOfnfcJi9br78Fj2xHzxu3sAySBOTVLmUMxqYh/g1ox5OXGcW93HJkQLkBi42tFAEkWYlYyl93+jbbQIDAQAB"
    }
}