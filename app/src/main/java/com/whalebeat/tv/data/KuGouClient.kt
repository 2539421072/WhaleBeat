package com.whalebeat.tv.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Direct KuGou client.
 *
 * The signing / device parameter scheme is a Kotlin port of the request layer in
 * MakcRe/KuGouMusicApi (`util/helper.js`, `util/request.js` and `util/util.js`).
 * Metadata comes from the same gateway endpoints that the Node service exposes;
 * playback URLs come from KuGou's public mobile play-info endpoint, which avoids
 * the interactive SSA captcha that the v5 tracker endpoint may demand.
 */
class KuGouClient(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("whale_device", Context.MODE_PRIVATE)

    /** 设置页写的偏好（音质档位等），和 MainActivity / SettingsScreen 用同一个文件。 */
    private val settingsPrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("whale_settings", Context.MODE_PRIVATE)

    /**
     * 当前音质档位对应的 quality 参数链，从高到低；拿不到地址就顺着链往下降。
     * 每次解析播放地址时读一次设置，改完档位下一首就生效。
     */
    private fun qualityCandidates(): List<String> =
        AudioQuality.fromKey(settingsPrefs.getString("audio_quality", null)).candidates

    /**
     * 档位允许的最高码率（kbps）。只有「320」「128」两档有硬上限；
     * 无损 / Hi-Res / 最高优先不设上限（本来就是要高码率）。
     * 用来判断无 quality 参数的兜底接口是不是「给高了」。
     */
    private fun qualityCeilingKbps(): Int =
        when (AudioQuality.fromKey(settingsPrefs.getString("audio_quality", null))) {
            AudioQuality.Q128 -> 128
            AudioQuality.Q320 -> 320
            else -> Int.MAX_VALUE
        }

    /**
     * 这次返回的地址是否真的达到了该档位应有的水平。
     *
     * 酷狗对不认识的 quality 不会报错，而是「假装成功」：要蝰蛇超清也给你一个 128kbps 的 mp3。
     * 不自己核对格式和码率的话，选「最高优先」会静默变成最低档。
     * 返回 false 就继续往下降一档；所有档位都不达标时用最后一个能播的地址兜底。
     */
    private fun qualitySatisfied(quality: String, json: JSONObject, url: String): Boolean {
        val bitrate = json.int("bitRate")
        val tag = (json.text("extName") + " " + url.substringBefore('?').substringAfterLast('.', "")).lowercase()
        val lossless = listOf("flac", "ape", "wav", "aiff", "ogg").any { tag.contains(it) }
        return when (quality) {
            "128" -> true
            "320" -> bitrate >= 256_000 || lossless
            "flac", "high" -> lossless
            "hires" -> lossless && bitrate >= 900_000
            "viper_clear", "viper_atmos", "viper_tape" -> bitrate >= 2_000_000
            else -> true
        }
    }

    private val guid: String = prefs.getString("guid", null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString("guid", it).apply()
    }
    private val mid: String = calculateMid(guid)
    private val dfid: String = prefs.getString("dfid", null) ?: randomToken(24).also {
        prefs.edit().putString("dfid", it).apply()
    }
    private val dev: String = prefs.getString("dev", null) ?: randomToken(10).uppercase().also {
        prefs.edit().putString("dev", it).apply()
    }
    private val webgl: String = prefs.getString("webgl", null) ?: (1000000000000000000L..8999999999999999999L)
        .random().toString().also { prefs.edit().putString("webgl", it).apply() }

    var userToken: String
        get() = prefs.getString("token", "").orEmpty()
        set(value) = prefs.edit().putString("token", value).apply()

    var userId: Long
        get() = prefs.getLong("userid", 0L)
        set(value) = prefs.edit().putLong("userid", value).apply()

    private val cookieHeader: String
        get() = buildString {
            append("dfid=").append(dfid)
            append("; KUGOU_API_MID=").append(mid)
            append("; KUGOU_API_GUID=").append(guid)
            append("; KUGOU_API_DEV=").append(dev)
            append("; KUGOU_API_MAC=02:00:00:00:00:00")
            append("; KUGOU_API_WEBGL=").append(webgl)
            if (userToken.isNotBlank()) append("; token=").append(userToken)
            if (userId > 0) append("; userid=").append(userId)
        }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    // ---------------------------------------------------------------------
    // Public API
    // ---------------------------------------------------------------------

    suspend fun homeFeed(force: Boolean = false): HomeFeed = coroutineScope {
        val daily = async { runCatching { dailySongs(force) }.getOrDefault(emptyList()) }
        HomeFeed(daily = daily.await())
    }

    /**
     * 每日推荐（30 首，按账号每天刷新）。
     *
     * 走的是 everydayrec 这个 router：`POST /everyday_song_recommend`，
     * header `x-router: everydayrec.service.kugou.com`。之前首页用的是
     * `home_discover_rec`（首页猜你喜欢），那是通用推荐流，不是每天 0 点给你
     * 重算的「每日推荐」，所以推荐出来的歌对不上号。
     */
    suspend fun dailySongs(force: Boolean = false): List<Song> {
        // 上游这份列表在同一天里并不保证稳定（没登录时更是每次请求重新算），
        // 而「每日推荐」的产品语义是「今天就是这 30 首」。所以按 账号+日期 落一份
        // 本地缓存，当天只取一次，跨天自动失效。
        val cacheKey = "daily_${userId}_${todayStamp()}"
        if (!force) prefs.getString(cacheKey, null)?.let { cached ->
            runCatching { decodeSongs(cached) }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
        }

        val body = JSONObject().apply {
            put("platform", "android")
            put("userid", if (userId > 0) userId.toString() else "0")
        }
        val json = post(
            path = "/everyday_song_recommend",
            query = emptyMap(),
            body = body.toString(),
            router = "everydayrec.service.kugou.com",
        )
        val data = json.optJSONObject("data") ?: return emptyList()
        val items = data.optJSONArray("song_list")
            ?: data.optJSONArray("songs")
            ?: return emptyList()
        val songs = ArrayList<Song>(items.length())
        for (i in 0 until items.length()) {
            val info = items.optJSONObject(i) ?: continue
            val hash = info.firstNonBlank("hash_128", "hash", "hash_320")
            if (hash.isBlank()) continue
            // 这个接口的时长是「秒」，别的接口给的是毫秒，统一成毫秒。
            val length = info.long("timelength_320", "timelength", "time_length")
            songs += Song(
                id = info.text("mixsongid", "album_audio_id", "songid"),
                hash = hash,
                albumAudioId = info.long("album_audio_id", "mixsongid", "songid"),
                albumId = info.long("album_id"),
                title = info.text("songname").ifBlank { "未知歌曲" },
                artist = info.text("author_name").ifBlank { "未知歌手" },
                album = info.text("album_name"),
                durationMs = if (length in 1..9_999) length * 1000 else length,
                coverUrl = info.firstNonBlank("sizable_cover", "album_cover", "img").ifBlank { null },
                privilege = info.int("privilege").takeIf { it != 0 } ?: 10,
                source = "daily",
            )
        }
        if (songs.isNotEmpty()) {
            prefs.edit().putString(cacheKey, encodeSongs(songs)).apply()
        }
        return songs
    }

    /**
     * 猜你喜欢 = 酷狗的私人 FM（`/v2/personal_recommend`，router
     * `persnfm.service.kugou.com`）。一次只回 5 首，`rec_song_info.rec_desc`
     * 是"根据你的听歌口味推荐"这类文案，正好当卡片副标题用。
     *
     * 想凑够 [target] 首（和日推一样 30 首）只能连着要多轮——服务端每调一次
     * 就往下吐 5 首，跟 App 里往下滑是一个行为。停在"某一轮全是重复"或
     * [MAX_ROUNDS] 轮为止，免得接口出问题时无限请求。
     *
     * 注意 `key` 是 `md5(appid + SIGN_KEY + clientver + clienttime)`，
     * 服务端靠它验客户端时间，缺了直接 20010。
     */
    suspend fun guessYouLike(target: Int = 30): GuessFeed {
        val out = ArrayList<Song>()
        val seen = HashSet<String>()
        var note = ""
        var deadRounds = 0
        repeat(MAX_GUESS_ROUNDS) {
            if (out.size >= target) return@repeat
            val before = out.size
            val one = runCatching { guessBatch() }.getOrElse {
                android.util.Log.e("WhaleBeat", "guessYouLike failed: ${it.message}", it)
                GuessFeed()
            }
            if (note.isBlank()) note = one.note
            for (song in one.songs) {
                if (out.size >= target) break
                if (seen.add(song.hash)) out += song
            }
            if (out.size == before) deadRounds++
            if (deadRounds >= 2) return GuessFeed(out, note)
        }
        return GuessFeed(out, note)
    }

    /** 拉一轮私人 FM（5 首）。 */
    private suspend fun guessBatch(): GuessFeed {        val stamp = System.currentTimeMillis()
        val body = JSONObject().apply {
            put("appid", APP_ID)
            put("clienttime", stamp)
            put("mid", mid)
            put("action", "play")
            put("recommend_source_locked", 0)
            put("song_pool_id", 0)
            put("callerid", 0)
            put("m_type", 1)
            put("platform", "android")
            put("area_code", 1)
            put("remain_songcnt", 0)
            put("clientver", CLIENT_VER)
            put("is_overplay", 0)
            put("mode", "normal")
            put("fakem", "ca981cfc583a4c37f28d2d49000013c16a0a")
            put("key", signParamsKey(stamp.toString()))
            if (userId > 0) {
                put("userid", userId)
                put("kguid", userId)
            }
            if (userToken.isNotBlank()) put("token", userToken)
        }
        val json = post(
            path = "/v2/personal_recommend",
            query = emptyMap(),
            body = body.toString(),
            router = "persnfm.service.kugou.com",
        )
        val data = json.optJSONObject("data") ?: return GuessFeed()
        val arr = data.optJSONArray("song_list") ?: return GuessFeed()
        val out = ArrayList<Song>()
        val seen = HashSet<String>()
        var note = ""
        for (i in 0 until arr.length()) {
            val info = arr.optJSONObject(i) ?: continue
            val hash = info.firstNonBlank("hash", "hash_320", "hash_128", "hash_flac")
            if (hash.isBlank() || !seen.add(hash)) continue
            if (note.isBlank()) {
                note = info.optJSONObject("rec_song_info")
                    ?.firstNonBlank("rec_desc", "rec_desc2")
                    .orEmpty()
            }
            val seconds = info.long("time_length", "timelength")
            out += Song(
                id = info.text("mixsongid", "songid"),
                hash = hash,
                albumAudioId = info.long("mixsongid", "songid"),
                albumId = info.long("album_id"),
                title = info.text("songname").ifBlank { "未知歌曲" },
                artist = info.text("author_name").ifBlank { "未知歌手" },
                album = "",
                durationMs = if (seconds > 0) seconds * 1000L else info.long("timelength_320"),
                coverUrl = info.optJSONObject("trans_param")?.text("union_cover").orEmpty()
                    .ifBlank { null },
                privilege = if (info.has("privilege")) info.optInt("privilege", 10) else 10,
                source = "guess",
            )
        }
        return GuessFeed(songs = out, note = note)
    }

    /**
     * 把一首歌加进账号的「我喜欢」（就是列表里那个固定的 listid=2 的歌单）。
     * 返回 null 表示成功，否则是给人看的失败原因。
     *
     * 上游是 `POST /cloudlist.service/v6/add_song`，body 里每个资源只要给
     * name/hash/album_id/mixsongid，服务端会自己去匹配音频。
     */
    suspend fun addSongToFavorites(song: Song): String? {
        if (userToken.isBlank() || userId <= 0) return "先登录酷狗账号"
        val listId = favoriteListId()
        val resource = JSONObject().apply {
            put("number", 1)
            put("name", "${song.artist} - ${song.title}")
            put("hash", song.hash)
            put("size", 0)
            put("sort", 0)
            put("timelen", song.durationMs)
            put("bitrate", 0)
            put("album_id", song.albumId)
            put("mixsongid", song.albumAudioId)
        }
        val body = JSONObject().apply {
            put("userid", userId)
            put("token", userToken)
            put("listid", listId)
            put("list_ver", 0)
            put("type", 0)
            put("slow_upload", 1)
            put("scene", "false;null")
            put("data", JSONArray().put(resource))
        }
        val stamp = System.currentTimeMillis() / 1000
        return runCatching {
            val json = post(
                // 上游是 https://cloudlist.service.kugou.com/v6/add_song。
                // 这里只能写 /v6/add_song，域名靠 router 选；把它拼进 path
                // 会打到 gateway 的 404。
                path = "/v6/add_song",
                query = linkedMapOf(
                    "last_time" to stamp.toString(),
                    "last_area" to "gztx",
                ),
                body = body.toString(),
                router = "cloudlist.service.kugou.com",
            )
            val status = json.optInt("status", 1)
            val code = json.optInt("error_code", 0)
            if (status == 1 && code == 0) {
                null
            } else {
                json.firstNonBlank("error", "errmsg", "msg", "error_msg")
                    .ifBlank { "加入失败（$code）" }
            }
        }.getOrElse { it.message ?: "加入失败" }
    }

    /** 「我喜欢」的 listid。正常是 2，登录信息异常时退到 2，实在不行就让上游报错。 */
    private suspend fun favoriteListId(): Long {
        val cached = runCatching { userPlaylists() }.getOrDefault(emptyList())
            .firstOrNull { it.title.trim() == "我喜欢" }?.listId?.takeIf { it > 0 }
        return cached ?: 2L
    }

    /**
     * 读一遍「我喜欢」，建成 `hash -> fileid` 的表。
     *
     * 加歌只要 hash，**删歌要的是这首歌在这个歌单里的 fileid**（不是 hash、
     * 也不是 mixsongid），所以想在播放页做「红心可点掉」，就必须先把这张表
     * 拿到手。一首歌一页 120 条，500 首大概 5 个请求，只在第一次用到时拉一次。
     */
    suspend fun favoriteIndex(): Map<String, Long> {
        if (userToken.isBlank() || userId <= 0) return emptyMap()
        val listId = favoriteListId()
        val index = HashMap<String, Long>()
        var total = Int.MAX_VALUE
        for (page in 1..MAX_SONG_PAGES) {
            val body = JSONObject().apply {
                put("listid", listId)
                put("userid", userId)
                put("type", 0)
                put("page", page)
                put("pagesize", 120)
                put("area_code", 1)
                put("allplatform", 1)
                put("show_cover", 0)
                put("token", userToken)
            }
            val json = try {
                post(
                    path = "/v4/get_list_all_file_v3",
                    query = emptyMap(),
                    body = body.toString(),
                    router = "cloudlist.service.kugou.com",
                )
            } catch (e: Exception) {
                android.util.Log.e("WhaleBeat", "favoriteIndex page $page: ${e.message}", e)
                break
            }
            val data = json.optJSONObject("data") ?: json
            if (page == 1) {
                val count = data.optJSONObject("list_info")?.int("count", "song_count") ?: 0
                if (count > 0) total = count
            }
            val arr = data.optJSONArray("info")
                ?: data.optJSONArray("songs")
                ?: data.optJSONArray("list")
                ?: break
            var added = 0
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val hash = item.firstNonBlank("hash", "filehash", "FileHash")
                val fileId = item.long("fileid", "file_id", "kv_id", "fileId")
                if (hash.isBlank() || fileId <= 0) continue
                index[hash] = fileId
                added++
            }
            if (added == 0 || arr.length() < 120 || index.size >= total) break
        }
        return index
    }

    /**
     * 把一首歌从「我喜欢」删掉。参数是 [favoriteIndex] 里拿到的 fileid。
     * 返回 null 表示成功。
     */
    suspend fun removeSongFromFavorites(fileId: Long): String? {
        if (userToken.isBlank() || userId <= 0) return "先登录酷狗账号"
        if (fileId <= 0) return "没拿到这首歌的歌单 ID"
        val body = JSONObject().apply {
            put("listid", favoriteListId())
            put("userid", userId)
            put("token", userToken)
            put("type", 0)
            put("list_ver", 0)
            put(
                "data",
                JSONArray().put(JSONObject().put("fileid", fileId)),
            )
        }
        return runCatching {
            val json = post(
                path = "/v4/delete_songs",
                query = emptyMap(),
                body = body.toString(),
                router = "cloudlist.service.kugou.com",
            )
            val status = json.optInt("status", 1)
            val code = json.optInt("error_code", 0)
            if (status == 1) {
                null
            } else {
                json.firstNonBlank("error", "errmsg", "msg", "error_msg")
                    .ifBlank { "移出失败（$code）" }
            }
        }.getOrElse { it.message ?: "移出失败" }
    }

    /** 刚加进去的歌，回头从歌单第一页把它的 fileid 捞回来（新歌排在最前）。 */
    suspend fun favoriteFileIdOf(hash: String): Long? =
        runCatching { favoriteIndex()[hash] }.getOrNull()

    private fun todayStamp(): String {
        val cal = java.util.Calendar.getInstance()
        return String.format(
            java.util.Locale.US,
            "%04d%02d%02d",
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH),
        )
    }

    private fun encodeSongs(songs: List<Song>): String {
        val arr = JSONArray()
        for (song in songs) {
            arr.put(
                JSONObject().apply {
                    put("id", song.id)
                    put("hash", song.hash)
                    put("aaid", song.albumAudioId)
                    put("aid", song.albumId)
                    put("t", song.title)
                    put("ar", song.artist)
                    put("al", song.album)
                    put("d", song.durationMs)
                    put("c", song.coverUrl.orEmpty())
                    put("p", song.privilege)
                },
            )
        }
        return arr.toString()
    }

    private fun decodeSongs(raw: String): List<Song> {
        val arr = JSONArray(raw)
        val out = ArrayList<Song>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val hash = item.optString("hash")
            if (hash.isBlank()) continue
            out += Song(
                id = item.optString("id"),
                hash = hash,
                albumAudioId = item.optLong("aaid"),
                albumId = item.optLong("aid"),
                title = item.optString("t"),
                artist = item.optString("ar"),
                album = item.optString("al"),
                durationMs = item.optLong("d"),
                coverUrl = item.optString("c").ifBlank { null },
                privilege = item.optInt("p", 10),
                source = "daily",
            )
        }
        return out
    }

    suspend fun playlists(page: Int = 1, pageSize: Int = 24): List<Playlist> {
        val clienttime = nowSeconds().toString()
        val special = JSONObject().apply {
            put("withtag", 1)
            put("withsong", 1)
            put("sort", 1)
            put("ugc", 1)
            put("is_selected", 0)
            put("withrecommend", 1)
            put("area_code", 1)
            put("categoryid", 0)
        }
        val body = JSONObject().apply {
            put("appid", APP_ID)
            put("mid", mid)
            put("clientver", CLIENT_VER)
            put("platform", "android")
            put("clienttime", clienttime)
            put("userid", userId)
            put("module_id", 1)
            put("page", page)
            put("pagesize", pageSize)
            put("key", signParamsKey(clienttime))
            put("special_recommend", special)
            put("req_multi", 1)
            put("retrun_min", 5)
            put("return_special_falg", 1)
        }
        val json = post(
            path = "/v2/special_recommend",
            query = emptyMap(),
            body = body.toString(),
            router = "specialrec.service.kugou.com",
        )
        val list = json.optJSONObject("data")?.optJSONArray("special_list") ?: return emptyList()
        val out = ArrayList<Playlist>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val id = item.text("global_collection_id")
            if (id.isBlank()) continue
            out += Playlist(
                id = id,
                title = item.text("specialname").ifBlank { "未命名歌单" },
                creator = item.text("nickname").ifBlank { "酷狗音乐" },
                coverUrl = item.firstNonBlank("flexible_cover", "imgurl", "pic").ifBlank { null },
                playCount = item.long("play_count"),
                intro = item.text("intro"),
                tags = item.optJSONArray("tags")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.text("tag_name") }
                        .joinToString(" · ")
                }.orEmpty(),
            )
        }
        return out
    }

    /**
     * The logged-in user's own/collected playlists (cloudlist service).
     * `type=2` returns both created and collected playlists.
     */
    suspend fun userPlaylists(pageSize: Int = 50): List<Playlist> {
        if (userToken.isBlank() || userId <= 0) return emptyList()
        val body = JSONObject().apply {
            put("userid", userId)
            put("token", userToken)
            put("total_ver", 979)
            put("type", 2)
            put("page", 1)
            put("pagesize", pageSize)
        }
        val json = post(
            path = "/v7/get_all_list",
            query = linkedMapOf("plat" to "1", "userid" to userId.toString(), "token" to userToken),
            body = body.toString(),
            router = "cloudlist.service.kugou.com",
        )
        val data = json.optJSONObject("data")
        val arr = data?.optJSONArray("info")
            ?: json.optJSONArray("info")
            ?: data?.optJSONArray("list")
            ?: return emptyList()
        val out = ArrayList<Playlist>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val listid = item.long("listid", "specialid", "id")
            if (listid <= 0) continue
            val gid = item.firstNonBlank("global_collection_id", "gid", "list_create_gid")
            out += Playlist(
                id = gid.ifBlank { listid.toString() },
                title = item.text("name", "specialname", "title").ifBlank { "未命名歌单" },
                creator = item.text("list_create_username", "nickname", "username").ifBlank { "我的歌单" },
                coverUrl = item.firstNonBlank("pic", "imgurl", "cover", "img").ifBlank { null },
                playCount = item.long("play_count", "playcount", "play_total"),
                intro = item.text("intro", "description"),
                tags = item.text("tags"),
                listId = listid,
                isUserPlaylist = true,
                songCount = item.int("count", "song_count", "songcount"),
            )
        }
        return out
    }

    suspend fun playlistSongs(playlist: Playlist, pageSize: Int = 120): PlaylistDetail {
        if (playlist.isUserPlaylist && playlist.listId > 0) {
            return userPlaylistSongs(playlist, pageSize)
        }
        return publicPlaylistSongs(playlist.id, pageSize)
    }

    private suspend fun userPlaylistSongs(playlist: Playlist, pageSize: Int): PlaylistDetail {
        val songs = ArrayList<Song>()
        // The cloud list carries its own ordering key. Keeping it alongside the
        // songs lets us sort instead of guessing (see the fix below).
        val orderKeys = ArrayList<Long>()
        val seen = HashSet<String>()
        var info: JSONObject? = null
        var declaredTotal = 0

        // #6 (reported): a 500-song playlist only ever showed 120, because this
        // used to ask for page 1 / pagesize 120 and stop. The service never
        // returns more than `pagesize` per call, so the only way to see the whole
        // list is to walk the pages until `list_info.count` is reached.
        for (page in 1..MAX_SONG_PAGES) {
            val body = JSONObject().apply {
                put("listid", playlist.listId)
                put("userid", userId)
                put("type", 0)
                put("page", page)
                put("pagesize", pageSize)
                put("area_code", 1)
                put("allplatform", 1)
                put("show_cover", 1)
                put("token", userToken)
            }
            val json = post(
                path = "/v4/get_list_all_file_v3",
                query = emptyMap(),
                body = body.toString(),
                router = "cloudlist.service.kugou.com",
            )
            val data = json.optJSONObject("data") ?: json
            if (info == null) {
                info = data.optJSONObject("list_info")
                declaredTotal = data.optJSONObject("list_info")?.int("count", "song_count") ?: 0
                if (declaredTotal == 0) {
                    declaredTotal = data.int("count", "song_count", "total", "total_count")
                }
            }
            val arr = data.optJSONArray("info")
                ?: data.optJSONArray("songs")
                ?: data.optJSONArray("list")
                ?: json.optJSONArray("info")
                ?: JSONArray()
            var added = 0
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val hash = item.firstNonBlank("hash", "filehash", "FileHash")
                if (hash.isBlank()) continue
                if (!seen.add(hash)) continue
                val rawName = item.text("filename", "name", "songname", "SongName")
                val split = splitArtistTitle(rawName)
                val rawDuration = item.long("timelen", "duration", "Duration")
                songs += Song(
                    id = item.text("album_audio_id", "mixsongid", "audio_id", "Audioid"),
                    hash = hash,
                    albumAudioId = item.long("album_audio_id", "mixsongid", "audioid", "audio_id"),
                    albumId = item.long("album_id", "AlbumID"),
                    title = cleanTrackTitle(
                        item.text("songname", "SongName").ifBlank { split.second }.ifBlank { rawName },
                    ),
                    artist = item.text("author_name", "singer", "SingerName").ifBlank { split.first },
                    album = item.text("album_name", "AlbumName"),
                    durationMs = if (rawDuration in 1..999) rawDuration * 1000 else rawDuration,
                    coverUrl = item.firstNonBlank("cover", "imgurl", "album_img", "union_cover").ifBlank { null },
                    privilege = if (item.has("privilege")) item.optInt("privilege", 10) else 10,
                    source = "user-playlist",
                )
                orderKeys += item.long("sort", "sortid", "add_time", "addtime", "create_time")
                added++
            }
            // Short page, empty page, or we have everything the service claims:
            // any of the three means there is nothing left to fetch.
            if (added == 0 || arr.length() < pageSize) break
            if (declaredTotal in 1..songs.size) break
        }

        // #2 (reported): user playlists came back in reverse of what the app
        // shows. The service returns newest-added first and never promises an
        // order, so sort on its own key when every item carries one; otherwise
        // fall back to flipping the list, which is what the official client
        // effectively does.
        val ordered = if (orderKeys.size == songs.size && orderKeys.all { it > 0 }) {
            songs.indices.sortedBy { orderKeys[it] }.map { songs[it] }
        } else {
            songs.asReversed().toList()
        }
        val updated = playlist.copy(
            title = info?.text("name").orEmpty().ifBlank { playlist.title },
            creator = info?.text("list_create_username").orEmpty().ifBlank { playlist.creator },
            coverUrl = info?.firstNonBlank("pic", "imgurl")?.ifBlank { playlist.coverUrl }
                ?: playlist.coverUrl,
            intro = info?.text("intro").orEmpty().ifBlank { playlist.intro },
            songCount = if (declaredTotal > 0) declaredTotal else ordered.size,
        )
        return PlaylistDetail(updated, ordered)
    }

    private suspend fun publicPlaylistSongs(id: String, pageSize: Int): PlaylistDetail {
        val params = linkedMapOf(
            "area_code" to "1",
            "begin_idx" to "0",
            "plat" to "1",
            "type" to "1",
            "mode" to "1",
            "personal_switch" to "1",
            "extend_fields" to "abtags,hot_cmt,popularization",
            "pagesize" to pageSize.toString(),
            "global_collection_id" to id,
        )
        val songs = ArrayList<Song>()
        val seen = HashSet<String>()
        var playlist: Playlist? = null
        var declaredTotal = 0

        // Same #6 fix for public playlists: `begin_idx` walks the list.
        for (page in 0 until MAX_SONG_PAGES) {
            params["begin_idx"] = (page * pageSize).toString()
            val json = try {
                get("/pubsongs/v2/get_other_list_file_nofilt", params)
            } catch (e: Exception) {
                if (page == 0) throw e else break
            }
            val data = json.optJSONObject("data")
            if (data == null) {
                if (page == 0) throw KuGouApiException("歌单加载失败") else break
            }
            val info = data!!.optJSONObject("list_info")
            if (playlist == null) {
                playlist = Playlist(
                    id = id,
                    title = info?.text("name").orEmpty().ifBlank { "歌单" },
                    creator = info?.text("list_create_username").orEmpty().ifBlank { "酷狗音乐" },
                    coverUrl = info?.firstNonBlank("pic", "flexible_cover")?.ifBlank { null },
                    playCount = info?.long("play_count") ?: 0,
                    intro = info?.text("intro").orEmpty(),
                    tags = info?.text("tags").orEmpty(),
                )
                declaredTotal = info?.int("count", "song_count") ?: 0
                if (declaredTotal == 0) {
                    declaredTotal = data.int("count", "song_count", "total", "total_count")
                }
            }
            val arr = data.optJSONArray("songs") ?: JSONArray()
            var added = 0
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val rawName = item.text("name").ifBlank { item.text("filename") }
                val split = splitArtistTitle(rawName)
                val hash = item.text("hash")
                if (hash.isBlank()) continue
                if (!seen.add(hash)) continue
                songs += Song(
                    id = item.text("mixsongid", "audio_id"),
                    hash = hash,
                    albumAudioId = item.long("mixsongid", "add_mixsongid", "audio_id"),
                    albumId = item.long("album_id"),
                    title = split.second.ifBlank { rawName },
                    artist = split.first.ifBlank { item.text("singerinfo") },
                    album = item.optJSONObject("albuminfo")?.text("name").orEmpty(),
                    durationMs = item.long("timelen"),
                    coverUrl = item.text("cover").ifBlank { item.text("union_cover") }.ifBlank { null },
                    privilege = if (item.has("privilege")) item.optInt("privilege", 10) else 10,
                    source = "playlist",
                )
                added++
            }
            if (added == 0 || arr.length() < pageSize) break
            if (declaredTotal in 1..songs.size) break
        }
        return PlaylistDetail(
            (playlist ?: Playlist(
                id = id,
                title = "歌单",
                creator = "酷狗音乐",
                coverUrl = null,
                playCount = 0,
                intro = "",
                tags = "",
            )).let {
                if (declaredTotal > 0) it.copy(songCount = declaredTotal) else it
            },
            songs,
        )
    }

    suspend fun ranks(): List<Rank> {
        val json = get(
            "/ocean/v6/rank/list",
            linkedMapOf("plat" to "2", "withsong" to "1", "parentid" to "0"),
        )
        val arr = json.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        val out = ArrayList<Rank>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.int("rankid")
            if (id == 0) continue
            out += Rank(
                id = id,
                name = item.text("rankname").ifBlank { "排行榜" },
                coverUrl = item.firstNonBlank("album_img_9", "img_9", "imgurl", "banner_9").ifBlank { null },
                intro = item.text("intro"),
                updateFrequency = item.text("update_frequency"),
                playCount = item.long("play_times"),
            )
        }
        return out
    }

    suspend fun rankSongs(rankId: Int, pageSize: Int = 60): List<Song> {
        val body = JSONObject().apply {
            put("show_portrait_mv", 1)
            put("show_type_total", 1)
            put("filter_original_remarks", 1)
            put("area_code", 1)
            put("pagesize", pageSize)
            put("rank_cid", 0)
            put("type", 1)
            put("page", 1)
            put("rank_id", rankId.toString())
        }
        val json = post(
            path = "/openapi/kmr/v2/rank/audio",
            query = emptyMap(),
            body = body.toString(),
            extraHeaders = mapOf("kg-tid" to "369"),
        )
        val arr = json.optJSONObject("data")?.optJSONArray("songlist") ?: return emptyList()
        val out = ArrayList<Song>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val audio = item.optJSONObject("audio_info")
            val hash = audio?.firstNonBlank("hash_128", "hash_320", "hash_flac").orEmpty()
            if (hash.isBlank()) continue
            val albumInfo = item.optJSONObject("album_info")
            out += Song(
                id = item.text("album_audio_id", "audio_id"),
                hash = hash,
                albumAudioId = item.long("album_audio_id"),
                albumId = item.long("album_id"),
                title = item.text("songname").ifBlank { "未知歌曲" },
                artist = item.text("author_name").ifBlank { "未知歌手" },
                album = albumInfo?.text("album_name").orEmpty(),
                durationMs = audio?.long("duration_128") ?: 0,
                coverUrl = albumInfo?.text("sizable_cover")?.ifBlank { null }
                    ?: item.optJSONObject("trans_param")?.text("union_cover")?.ifBlank { null },
                privilege = item.optJSONObject("privilege_download")?.int("privilege") ?: 10,
                source = "rank",
            )
        }
        return out
    }

    suspend fun newSongs(pageSize: Int = 30): List<Song> {
        val body = JSONObject().apply {
            put("rank_id", 21608)
            put("userid", userId)
            put("page", 1)
            put("pagesize", pageSize)
            put("tags", JSONArray())
        }
        val json = post(
            path = "/musicadservice/container/v1/newsong_publish",
            query = emptyMap(),
            body = body.toString(),
        )
        val arr = json.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<Song>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val hash = item.firstNonBlank("hash", "hash_128")
            if (hash.isBlank()) continue
            val union = item.optJSONObject("trans_param")?.text("union_cover").orEmpty()
            out += Song(
                id = item.text("album_audio_id", "audio_id"),
                hash = hash,
                albumAudioId = item.long("album_audio_id"),
                albumId = item.long("album_id"),
                title = item.text("songname").ifBlank { "未知歌曲" },
                artist = item.text("author_name").ifBlank { "未知歌手" },
                album = item.text("album_name"),
                durationMs = item.long("timelength"),
                coverUrl = union.ifBlank { null },
                privilege = if (item.has("privilege")) item.optInt("privilege", 10) else 10,
                source = "new",
            )
        }
        return out
    }

    suspend fun search(keyword: String, page: Int = 1, pageSize: Int = 30): List<Song> =
        searchPage(keyword, page, pageSize).songs

    /**
     * 搜索一页，连带把总命中数带回来。
     *
     * 原来只发 `page=1&pagesize=30` 就把结果当成全部，所以不管搜什么都只有 30
     * 首——酷狗这边一页最多就 30，剩下的必须靠翻页。总条数在 `data.total`。
     */
    suspend fun searchPage(keyword: String, page: Int = 1, pageSize: Int = 30): SearchPage {
        val params = linkedMapOf(
            "keyword" to keyword,
            "page" to page.toString(),
            "pagesize" to pageSize.toString(),
            "platform" to "AndroidFilter",
            "iscorrection" to "1",
            "privilegefilter" to "0",
            "area_code" to "1",
            "dopicfull" to "1",
            "clientver" to "201",
        )
        val json = get("/v2/search/song", params, router = "complexsearch.kugou.com")
        val data = json.optJSONObject("data")
        val arr = data?.optJSONArray("lists") ?: return SearchPage(emptyList(), 0)
        val out = ArrayList<Song>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val hash = item.text("FileHash")
            if (hash.isBlank()) continue
            out += Song(
                id = item.text("MixSongID", "ID"),
                hash = hash,
                albumAudioId = item.long("MixSongID", "Audioid"),
                albumId = item.long("AlbumID"),
                title = item.text("SongName").ifBlank { "未知歌曲" },
                artist = item.text("SingerName").ifBlank { "未知歌手" },
                album = item.text("AlbumName"),
                durationMs = item.long("Duration") * 1000L,
                coverUrl = item.text("Image").ifBlank {
                    item.optJSONObject("trans_param")?.text("union_cover").orEmpty()
                }.ifBlank { null },
                privilege = item.int("Privilege"),
                source = "search",
            )
        }
        val total = data.int("total", "total_count", "count")
        return SearchPage(out, if (total > 0) total else out.size)
    }

    suspend fun hotSearch(): List<String> {
        return runCatching {
            val json = get(
                "/api/v3/search/hot_tab",
                linkedMapOf("navid" to "1", "plat" to "2"),
                router = "msearch.kugou.com",
            )
            val list = json.optJSONObject("data")?.optJSONArray("list") ?: return@runCatching emptyList()
            val words = LinkedHashSet<String>()
            for (i in 0 until list.length()) {
                val key = list.optJSONObject(i)?.optJSONArray("keywords") ?: continue
                for (j in 0 until key.length()) {
                    val word = key.optJSONObject(j)?.text("keyword").orEmpty()
                    if (word.isNotBlank()) words += word
                    if (words.size >= 12) break
                }
                if (words.size >= 12) break
            }
            words.toList()
        }.getOrDefault(
            listOf("周杰伦", "林俊杰", "陈奕迅", "纯音乐", "华语流行", "轻音乐", "粤语", "摇滚"),
        )
    }

    // ---------------------------------------------------------------------
    // MV
    // ---------------------------------------------------------------------

    /**
     * MV 搜索。这是 msearch 的公开接口，不需要签名，回包外面裹了一层
     * `<!--KG_TAG_RES_START-->` 注释，解析前先剥掉。
     *
     * 注意字段名是 `data.info`，不是歌曲搜索那套 `data.lists`。
     */
    suspend fun searchMv(keyword: String, page: Int = 1, pageSize: Int = 30): MvSearchPage =
        withContext(Dispatchers.IO) {
            if (keyword.isBlank()) return@withContext MvSearchPage()
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("msearch.kugou.com")
                .addPathSegments("api/v3/search/mv")
                .addQueryParameter("keyword", keyword)
                .addQueryParameter("page", page.toString())
                .addQueryParameter("pagesize", pageSize.toString())
                .addQueryParameter("version", "9108")
                .addQueryParameter("sver", "2")
                .addQueryParameter("with_res_tag", "1")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", ANDROID_UA)
                .get()
                .build()
            val raw = client.newCall(request).execute().use { it.body?.string().orEmpty() }
            val text = stripTagWrapper(raw)
            if (text.isBlank()) throw KuGouApiException("MV 搜索返回了空响应")
            val json = runCatching { JSONObject(text) }.getOrElse {
                throw KuGouApiException("MV 搜索响应格式异常")
            }
            val data = json.optJSONObject("data")
            val array = data?.optJSONArray("info") ?: data?.optJSONArray("lists")
                ?: json.optJSONArray("info")
            val out = ArrayList<MvItem>()
            if (array != null) {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val hash = item.text("hash")
                    if (hash.isBlank()) continue
                    out += MvItem(
                        hash = hash,
                        title = item.text("filename").ifBlank { item.text("songname") },
                        artist = item.text("singername").ifBlank { "未知歌手" },
                        durationMs = item.long("duration") * 1000L,
                        coverUrl = item.text("imgurl").ifBlank { null },
                        albumId = item.long("album_id"),
                        publishDate = item.text("publishdate"),
                        heat = item.long("historyheat"),
                    )
                }
            }
            val total = data?.int("total") ?: out.size
            MvSearchPage(out, if (total > 0) total else out.size)
        }

    /**
     * MV 直链。和歌曲 v5 是同一套 signKey：md5(hash + 概念版盐 + appid + mid + userid)，
     * 只是 router 换成 trackermv、cmd 换成 123。
     *
     * 回包结构是 `data[hash].downurl`，备份在 `backupdownurl` 数组里，
     * 不是歌曲那套 `url` / `backup_url`。
     */
    suspend fun resolveMv(mv: MvItem): MvStream {
        val hash = mv.hash.lowercase()
        val key = md5("$hash$SIGN_KEY_AUTH$APP_ID$mid${userId.coerceAtLeast(0)}")
        val params = linkedMapOf(
            "backupdomain" to "1",
            "cmd" to "123",
            "ext" to "mp4",
            "ismp3" to "0",
            "hash" to hash,
            "pid" to "1",
            "type" to "1",
            "key" to key,
        )
        val json = get("/v2/interface/index", params, router = "trackermv.kugou.com")
        val data = json.optJSONObject("data")
        val node = data?.optJSONObject(hash) ?: data?.let { obj ->
            obj.keys().asSequence().mapNotNull { obj.optJSONObject(it) }.firstOrNull()
        }
        val direct = node?.text("downurl").orEmpty()
        val backup = node?.optJSONArray("backupdownurl")?.let { arr ->
            if (arr.length() > 0) arr.optString(0) else null
        }
        val size = node?.text("filesize")?.toLongOrNull() ?: 0L
        if (direct.isBlank()) {
            throw PlaybackUnavailableException("这支 MV 暂时没有可用的播放地址")
        }
        return MvStream(url = direct, backupUrl = backup, sizeBytes = size)
    }

    /** 把 `<!--KG_TAG_RES_START-->` 之类的包裹剥掉，只留 JSON 主体。 */
    private fun stripTagWrapper(raw: String): String {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw.trim()
    }

    /**
     * Resolve a stream URL. The public mobile endpoint is deliberately used first:
     * unlike /v5/url it usually does not require an interactive device captcha for
     * free / ad-supported tracks. Paid tracks then fall back to the signed tracker.
     */
    suspend fun resolvePlayback(song: Song): PlaybackInfo {
        val quality = AudioQuality.fromKey(settingsPrefs.getString("audio_quality", null))
        Log.d(TAG, "resolvePlayback ${song.title} quality=${quality.key} chain=${quality.candidates}")
        // Logged-in accounts (including concept VIP) use the authenticated
        // user_verify -> authorization -> tracker flow first.
        if (userToken.isNotBlank()) {
            runCatching { resolvePlaybackAuthorized(song) }.getOrNull()?.let { return it }
        }
        var mobileError: String = "播放地址解析失败"
        try {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("m.kugou.com")
                .addPathSegments("app/i/getSongInfo.php")
                .addQueryParameter("cmd", "playInfo")
                .addQueryParameter("hash", song.hash)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", MOBILE_UA)
                .header("Referer", "https://m.kugou.com/")
                .header("Cookie", cookieHeader)
                .get()
                .build()
            // The mobile endpoint reports status=0 for a perfectly valid free
            // track, so it must bypass the gateway-level "status == 0" check.
            val json = executeRaw(request)
            val playUrl = extractUrl(json)
            if (playUrl.isNotBlank()) {
                val mobile = PlaybackInfo(
                    url = playUrl,
                    durationMs = json.long("timeLength").takeIf { it > 0 } ?: song.durationMs,
                    bitrate = normalizeBitrate(json.int("bitRate"), 128),
                    format = json.text("extName").ifBlank { "mp3" },
                    coverUrl = json.text("album_img").ifBlank { json.text("imgUrl") }.ifBlank { null },
                    lyricTitle = json.text("songName").ifBlank { song.title },
                    lyricArtist = json.text("author_name").ifBlank { song.artist },
                )
                Log.d(TAG, "mobile hit ${mobile.format} ${mobile.bitrate}kbps (ceiling=${qualityCeilingKbps()})")
                // 这个接口没有 quality 参数：档位设得比它给的低（比如设 128 却拿到无损）时，
                // 先按档位走一次 v5；v5 也拿不到就退回这个地址，优先保证能播。
                if (mobile.bitrate > qualityCeilingKbps()) {
                    val byQuality = runCatching { resolvePlaybackV5(song) }.getOrNull()
                    if (byQuality != null) return byQuality
                    Log.d(TAG, "v5 by quality missed, fall back to mobile url")
                }
                return mobile
            }
            mobileError = json.text("error").ifBlank { "该歌曲暂无可用的播放地址" }
        } catch (e: KuGouApiException) {
            mobileError = e.message ?: "播放地址解析失败"
        }

        // Signed v5 fallback. It can work for some free tracks / accounts and gives
        // us a more precise error for VIP-only material.
        val v5 = runCatching { resolvePlaybackV5(song) }.getOrNull()
        if (v5 != null) return v5

        val paid = mobileError.contains("付费") || mobileError.contains("购买") ||
            song.privilege == 10
        if (paid) {
            throw PaidTrackException("这首歌需要酷狗会员授权，请确认登录与概念版 VIP 状态")
        }
        throw PlaybackUnavailableException(mobileError)
    }

    private suspend fun resolvePlaybackV5(song: Song): PlaybackInfo {
        val key = md5("${song.hash}$SIGN_KEY_AUTH$APP_ID$mid${userId.coerceAtLeast(0)}")
        // 按音质档位从高到低试，拿不到地址（或请求直接失败）就自动降一档。
        var lastJson: JSONObject? = null
        var fallback: PlaybackInfo? = null
        for (quality in qualityCandidates()) {
            val params = linkedMapOf(
                "album_id" to song.albumId.toString(),
                "area_code" to "1",
                "hash" to song.hash.lowercase(),
                "ssa_flag" to "is_fromtrack",
                "version" to "11430",
                "page_id" to "967177915",
                "quality" to quality,
                "album_audio_id" to song.albumAudioId.toString(),
                "behavior" to "play",
                "pid" to "411",
                "cmd" to "26",
                "pidversion" to "3001",
                "IsFreePart" to "0",
                "ppage_id" to "356753938,823673182,967485191",
                "cdnBackup" to "1",
                "module" to "",
                "clientver" to "11430",
                "key" to key,
            )
            val json = runCatching {
                get(
                    "/v5/url",
                    params,
                    router = "trackercdn.kugou.com",
                )
            }.getOrNull()
            if (json == null) {
                Log.d(TAG, "v5 quality=$quality -> request failed")
                continue
            }
            val url = extractUrl(json)
            if (url.isBlank()) {
                Log.d(TAG, "v5 quality=$quality -> miss (errcode=${json.int("errcode")})")
                lastJson = json
                continue
            }
            val info = PlaybackInfo(
                url = url,
                durationMs = json.long("timeLength", "timelength").takeIf { it > 0 } ?: song.durationMs,
                bitrate = normalizeBitrate(json.int("bitRate"), quality.toIntOrNull() ?: 128),
                format = json.text("extName").ifBlank { "mp3" },
                coverUrl = song.coverUrl,
                lyricTitle = song.title,
                lyricArtist = song.artist,
            )
            if (qualitySatisfied(quality, json, url)) {
                Log.d(TAG, "v5 quality=$quality -> hit ${info.format} ${info.bitrate}kbps")
                return info
            }
            Log.d(TAG, "v5 quality=$quality -> below level (${info.format} ${info.bitrate}kbps), downgrade")
            if (fallback == null) fallback = info
        }
        // 所有档位都没达标：退回第一个能播的地址，优先保证有声音。
        if (fallback != null) return fallback
        val failed = lastJson ?: throw PlaybackUnavailableException("没有可用的音频地址")
        val code = failed.int("errcode")
        if (code == 20028 || failed.text("error").contains("验证")) {
            throw KuGouApiException("酷狗要求设备验证", code, verification = true)
        }
        throw PlaybackUnavailableException(failed.text("error").ifBlank { "没有可用的音频地址" })
    }

    private fun cleanTrackTitle(value: String): String =
        value.replace(Regex("(?i)\\.(mp3|flac|m4a|ogg|wav|ape)$"), "").trim()

    private fun normalizeBitrate(raw: Int, fallback: Int): Int = when {
        raw >= 1000 -> raw / 1000
        raw > 0 -> raw
        else -> fallback
    }

    private fun extractUrl(json: JSONObject): String {
        val direct = listOf("url", "play_url", "playUrl")
            .firstNotNullOfOrNull { key -> stringFromJsonValue(json.opt(key)) }
        if (!direct.isNullOrBlank()) return direct
        val backup = stringFromJsonValue(json.opt("backup_url"))
            ?: stringFromJsonValue(json.opt("backupUrl"))
        if (!backup.isNullOrBlank()) return backup
        val data = json.optJSONObject("data")
        if (data != null) {
            val nested = listOf("url", "play_url", "playUrl", "backup_url", "backupUrl")
                .firstNotNullOfOrNull { key -> stringFromJsonValue(data.opt(key)) }
            if (!nested.isNullOrBlank()) return nested
        }
        return ""
    }

    /**
     * The lite tracker returns `url` as a JSON array of CDN candidates, not a
     * plain string. Passing that array's toString() to ExoPlayer produces
     * "MalformedURLException: no protocol: [\"http://...\"]".
     */
    private fun stringFromJsonValue(value: Any?): String? {
        return when (value) {
            is String -> value.takeIf { it.isNotBlank() }
            is JSONArray -> {
                var found: String? = null
                for (i in 0 until value.length()) {
                    val candidate = value.optString(i, "")
                    if (candidate.isNotBlank()) {
                        found = candidate
                        break
                    }
                }
                found
            }
            is JSONObject -> value.firstNonBlank("url", "play_url", "playUrl")
                .takeIf { it.isNotBlank() }
            else -> null
        }
    }

    suspend fun lyrics(song: Song): List<LyricLine> {
        return runCatching {
            val searchUrl = HttpUrl.Builder()
                .scheme("https")
                .host("krcs.kugou.com")
                .addPathSegment("search")
                .addQueryParameter("ver", "1")
                .addQueryParameter("man", "yes")
                .addQueryParameter("client", "mobi")
                .addQueryParameter("keyword", "${song.artist} - ${song.title}")
                .addQueryParameter("duration", song.durationMs.coerceAtLeast(1000).toString())
                .addQueryParameter("hash", song.hash)
                .build()
            // Lyrics endpoints use errcode=200 as a success marker, so they
            // cannot go through the gateway's generic error-code check.
            val search = executeRaw(
                Request.Builder().url(searchUrl)
                    .header("User-Agent", MOBILE_UA)
                    .header("Referer", "https://www.kugou.com/")
                    .get().build(),
            )
            val candidates = search.optJSONArray("candidates") ?: return@runCatching emptyList()
            // 挑歌词不能只看时长：酷狗上同一首歌躺着一堆翻唱 / Live / 伴奏版，
            // 标题、时长都跟原曲对得上，时间轴却能差出半分钟——字幕「跑调」跑成
            // 这样就废了。先按「标题像不像 + 歌手对不对 + 时长差多少」排名，
            // 下载后再拿「最后一句落在第几秒」验一遍，不像的就换下一个。
            val wantTitle = lyricKey(song.title)
            val wantArtist = lyricKey(song.artist)
            val ranked = ArrayList<Pair<Int, JSONObject>>()
            for (i in 0 until candidates.length()) {
                val c = candidates.optJSONObject(i) ?: continue
                val title = lyricKey(c.text("song"))
                val singer = lyricKey(c.text("singer"))
                var score = when {
                    wantTitle.isEmpty() -> 0
                    title == wantTitle -> 0
                    title.contains(wantTitle) || wantTitle.contains(title) -> 40
                    else -> 200
                }
                if (wantArtist.isNotEmpty() && singer.isNotEmpty() &&
                    !singer.contains(wantArtist) && !wantArtist.contains(singer)
                ) score += 120
                val duration = c.long("duration")
                if (song.durationMs > 0 && duration > 0) {
                    score += (abs(duration - song.durationMs) / 1000).toInt()
                }
                ranked += score to c
            }
            ranked.sortBy { it.first }
            // 候选里同一首歌可能有好几份：有的完整、有的少一两句，有的干脆是别的
            // 版本。都下下来（最多 4 份）比一比，优先要「最后一句落在歌尾」且行数
            // 最多的那份——少一句就会整段错位，比时间轴歪半秒还难忍。
            var best: List<LyricLine> = emptyList()
            var bestValid = false
            for ((_, chosen) in ranked.take(4)) {
                val id = chosen.text("id")
                val accessKey = chosen.text("accesskey")
                if (id.isBlank() || accessKey.isBlank()) continue
                val lines = downloadLyric(id, accessKey, song) ?: continue
                if (lines.isEmpty()) continue
                val last = lines.last().timeMs
                val valid = song.durationMs <= 0 || (last in
                    (song.durationMs - 90_000)..(song.durationMs + 8_000))
                // 逐字的 KRC 优先：句内高亮要跟着唱，只有它给得出每个字的起止时间。
                val wordByWord = lines.any { it.chars.isNotEmpty() }
                val bestWordByWord = best.any { it.chars.isNotEmpty() }
                val better = when {
                    valid != bestValid -> valid
                    wordByWord != bestWordByWord -> wordByWord
                    else -> lines.size > best.size
                }
                if (better) {
                    best = lines
                    bestValid = valid
                }
                android.util.Log.d(
                    "WhaleLyric",
                    "cand=$id lines=${lines.size} chars=${lines.count { it.chars.isNotEmpty() }} " +
                        "first=${lines.first().timeMs} last=${lines.last().timeMs} valid=$valid $better",
                )
            }
            android.util.Log.d(
                "WhaleLyric",
                "picked=${best.size} chars=${best.count { it.chars.isNotEmpty() }} " +
                    "text0=${best.firstOrNull()?.text} textLast=${best.lastOrNull()?.text}",
            )
            best
        }.getOrDefault(emptyList())
    }

    /**
     * 一份歌词：优先逐字的 KRC（酷狗客户端用的就是它，每个字都带起止时间），
     * 没有再退回 LRC。KRC 是加密的，密钥是酷狗客户端里写死的那串，按字节
     * 循环异或、去掉开头的 "krc1" 就是明文。
     */
    private suspend fun downloadLyric(id: String, accessKey: String, song: Song): List<LyricLine>? {
        // 先要逐字的 KRC。contenttype 0 才是加密二进制，等于 1 时接口直接给了
        // 明文 LRC，按 LRC 解析就行。
        val krc = downloadRaw(id, accessKey, "krc")
        if (krc != null && krc.first == 0) {
            val text = decodeKrc(krc.second)
            if (!text.isNullOrBlank()) {
                val lines = parseKrc(text, song)
                if (lines.any { it.chars.isNotEmpty() }) return lines
            }
        }
        val lrc = downloadRaw(id, accessKey, "lrc") ?: return null
        val text = lrc.second.toString(Charsets.UTF_8)
        if (text.isBlank()) return null
        return parseLrc(text, song)
    }

    /** (contenttype, 原始字节)：0 = 加密 KRC，1 = 明文 LRC。 */
    private suspend fun downloadRaw(id: String, accessKey: String, fmt: String): Pair<Int, ByteArray>? {
        // client 必须是 android：pc 那份 contenttype 恒为 0 却也解不出东西，
        // 移动端这一路才是客户端在用的（KuGouMusicApi 默认也是 android）。
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("lyrics.kugou.com")
            .addPathSegment("download")
            .addQueryParameter("ver", "1")
            .addQueryParameter("client", "android")
            .addQueryParameter("id", id)
            .addQueryParameter("accesskey", accessKey)
            .addQueryParameter("fmt", fmt)
            .addQueryParameter("charset", "utf8")
            .build()
        val response = runCatching {
            executeRaw(
                Request.Builder().url(url)
                    .header("User-Agent", MOBILE_UA)
                    .get().build(),
            )
        }.getOrNull() ?: return null
        val content = response.text("content")
        if (content.isBlank()) return null
        val bytes = runCatching {
            android.util.Base64.decode(content, android.util.Base64.DEFAULT)
        }.getOrNull() ?: return null
        val type = response.optInt("contenttype", if (fmt == "lrc") 1 else 0)
        return type to bytes
    }

    /**
     * KRC 解密，算法与 KuGouMusicApi 的 decodeLyrics() 一致：
     * 跳过 4 字节 "krc1" 文件头 → 16 字节密钥循环异或 → zlib 解压。
     *
     * 第三步是整个流程里唯一的坑：异或完的正文以 78 9c 开头，是带 zlib 头的
     * 流，用裸 deflate 去解会报「不支持的压缩方法」。必须用 Inflater 默认的
     * zlib 模式（nowrap = false）。
     */
    private fun decodeKrc(raw: ByteArray): String? = runCatching {
        val body = if (raw.size > 4) raw.copyOfRange(4, raw.size) else raw.copyOf()
        for (i in body.indices) {
            body[i] = (body[i].toInt() xor KRC_KEY[i % KRC_KEY.size].toInt()).toByte()
        }
        val inflater = java.util.zip.Inflater()
        inflater.setInput(body)
        val out = java.io.ByteArrayOutputStream(body.size * 5)
        val buf = ByteArray(8192)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        inflater.end()
        String(out.toByteArray(), Charsets.UTF_8)
    }.getOrNull()

    /**
     * KRC 一行长这样：[起始ms,时长ms]<相对偏移,时长,0>字<...>字
     * 偏移是相对这一行开头的毫秒数，换算成绝对时间才好在播放器上比对。
     */
    private fun parseKrc(text: String, song: Song): List<LyricLine> {
        // 文件头 [offset:N] 是整份歌词的基准偏移，行首时间是相对它的毫秒数。
        val offsetTag = Regex("^\\[offset:(-?\\d+)]")
        val lineHead = Regex("^\\[(\\d+),(\\d+)(?:,\\d+)?]")
        val charTag = Regex("<(-?\\d+),(-?\\d+),\\d+>([^<]*)")
        val meta = Regex(
            "^(作词|作曲|编曲|制作|监制|出品|发行|录音|混音|母带|和声|词曲|词|曲|演唱|原唱|" +
                "OP|SP|ISRC)\\s*[:：]",
            RegexOption.IGNORE_CASE,
        )
        val titleLine = "${song.artist} - ${song.title}".replace(" ", "")
        var base = 0L
        val out = ArrayList<LyricLine>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            offsetTag.find(line)?.let {
                base = it.groupValues[1].toLongOrNull() ?: 0L
                return@forEach
            }
            val head = lineHead.find(line) ?: return@forEach
            val start = base + (head.groupValues[1].toLongOrNull() ?: return@forEach)
            val chars = charTag.findAll(line).mapNotNull { m ->
                val offset = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val duration = m.groupValues[2].toLongOrNull() ?: 0L
                val charText = m.groupValues[3]
                if (charText.isEmpty()) return@mapNotNull null
                LyricChar(
                    startMs = start + offset,
                    endMs = start + offset + duration.coerceAtLeast(1L),
                    text = charText,
                )
            }.toList()
            if (chars.isEmpty()) return@forEach
            val content = chars.joinToString("") { it.text }.trim()
            if (content.isEmpty()) return@forEach
            if (content.replace(" ", "") == titleLine) return@forEach
            if (meta.containsMatchIn(content)) return@forEach
            out += LyricLine(start, content, chars)
        }
        return out.sortedBy { it.timeMs }
    }

    /**
     * 歌手写真，给 KTV 页「没有 MV」那一档当画面。
     *
     * 三步：先在 mobilecdn 上按名字搜到 singerid；再取这个歌手的头像；最后拿
     * 专辑封面凑一组轮播图。都是 mobilecdn 的老接口，走明文 HTTP——这个 CDN 的
     * 证书名和域名对不上，OkHttp 走 HTTPS 会直接 TLS 失败（实测），而 App 的
     * network_security_config 允许明文，所以这里固定 http。
     *
     * 任何一步挂了都返回已有部分；全空就交给页面用专辑封面兜底。
     */
    suspend fun artistImages(name: String, limit: Int = 8): List<String> {
        if (name.isBlank()) return emptyList()
        val host = "mobilecdn.kugou.com"
        return runCatching {
            val searchUrl = HttpUrl.Builder()
                .scheme("http")
                .host(host)
                .addPathSegments("api/v3/search/singer")
                .addQueryParameter("keyword", name)
                .addQueryParameter("page", "1")
                .addQueryParameter("pagesize", "1")
                .addQueryParameter("showtype", "1")
                .build()
            val search = executeRaw(
                Request.Builder().url(searchUrl).header("User-Agent", MOBILE_UA).get().build(),
            )
            // 实测 data 直接是数组；老版本包成 {info:[...]}，两种都认。
            val data = search.optJSONObject("data")
            val list = search.optJSONArray("data") ?: data?.optJSONArray("info")
            val singer = list?.optJSONObject(0) ?: return@runCatching emptyList()
            val singerId = singer.optLong("singerid", 0L)
            if (singerId <= 0L) return@runCatching emptyList()

            fun urlOf(path: String, pageSize: Int): String = HttpUrl.Builder()
                .scheme("http")
                .host(host)
                .addPathSegments(path)
                .addQueryParameter("singerid", singerId.toString())
                .addQueryParameter("page", "1")
                .addQueryParameter("pagesize", pageSize.toString())
                .build()
                .toString()

            fun polish(raw: String): String = raw.replace("{size}", "480")

            val images = linkedSetOf<String>()

            runCatching {
                val info = executeRaw(
                    Request.Builder().url(urlOf("api/v3/singer/info", 1))
                        .header("User-Agent", MOBILE_UA).get().build(),
                )
                info.optJSONObject("data")?.text("imgurl")
                    ?.takeIf { it.startsWith("http") }
                    ?.let { images.add(polish(it)) }
            }

            runCatching {
                val albums = executeRaw(
                    Request.Builder().url(urlOf("api/v3/singer/album", limit.coerceAtLeast(4)))
                        .header("User-Agent", MOBILE_UA).get().build(),
                )
                val info = albums.optJSONObject("data")?.optJSONArray("info") ?: return@runCatching
                for (i in 0 until info.length()) {
                    val url = info.optJSONObject(i)?.text("imgurl").orEmpty()
                    if (url.startsWith("http")) images.add(polish(url))
                }
            }

            images.toList().take(limit + 1)
        }.getOrDefault(emptyList())
    }

    // ---------------------------------------------------------------------
    // Account / QR login / concept VIP
    // ---------------------------------------------------------------------

    fun savedAccount(): AccountState {
        if (userToken.isBlank() || userId <= 0) return AccountState()
        return AccountState(
            loggedIn = true,
            userId = userId,
            nickname = prefs.getString("nickname", "").orEmpty(),
            avatarUrl = prefs.getString("avatar", "").orEmpty().ifBlank { null },
            vipLabel = prefs.getString("vip_label", "").orEmpty(),
            conceptVip = prefs.getBoolean("concept_vip", false),
            superVip = prefs.getBoolean("super_vip", false),
        )
    }

    fun saveSession(
        token: String,
        uid: Long,
        nickname: String? = null,
        avatarUrl: String? = null,
    ) {
        userToken = token
        userId = uid
        prefs.edit().apply {
            if (!nickname.isNullOrBlank()) putString("nickname", nickname)
            if (!avatarUrl.isNullOrBlank()) putString("avatar", avatarUrl)
        }.apply()
    }

    fun updateProfile(nickname: String?, avatarUrl: String?) {
        prefs.edit().apply {
            if (!nickname.isNullOrBlank()) putString("nickname", nickname)
            if (!avatarUrl.isNullOrBlank()) putString("avatar", avatarUrl)
        }.apply()
    }

    fun logout() {
        userToken = ""
        userId = 0L
        prefs.edit()
            .remove("token")
            .remove("userid")
            .remove("nickname")
            .remove("avatar")
            .remove("vip_label")
            .remove("concept_vip")
            .remove("super_vip")
            .apply()
    }

    suspend fun loginQrKey(): LoginQr {
        val json = webGetAt(
            host = "login-user.kugou.com",
            path = "/v2/qrcode",
            params = linkedMapOf(
                "appid" to "1001",
                "type" to "1",
                "plat" to "4",
                "qrcode_txt" to "https://h5.kugou.com/apps/loginQRCode/html/index.html?appid=$APP_ID&",
                "srcappid" to "2919",
            ),
        )
        val data = json.optJSONObject("data") ?: throw KuGouApiException("二维码获取失败")
        val key = data.text("qrcode")
        if (key.isBlank()) throw KuGouApiException("二维码获取失败")
        return LoginQr(
            key = key,
            imageDataUrl = data.text("qrcode_img").ifBlank { null },
            expiresInSeconds = data.optInt("expires_in", 180).takeIf { it > 0 } ?: 180,
        )
    }

    suspend fun checkLoginQr(key: String): LoginQrStatus {
        val json = webGetAt(
            host = "login-user.kugou.com",
            path = "/v2/get_userinfo_qrcode",
            params = linkedMapOf(
                "plat" to "4",
                "appid" to APP_ID,
                "srcappid" to "2919",
                "qrcode" to key,
                "dev" to dev,
            ),
            raw = true,
        )
        val data = json.optJSONObject("data") ?: JSONObject()
        val status = data.optInt("status", 1)
        if (status == 4) {
            val token = data.text("token")
            val uid = data.long("userid")
            if (token.isBlank() || uid <= 0) {
                throw KuGouApiException("授权成功但未返回登录凭证")
            }
            return LoginQrStatus(
                status = 4,
                token = token,
                userId = uid,
                nickname = data.firstNonBlank("nickname", "username").ifBlank { null },
                avatarUrl = data.firstNonBlank("pic", "user_pic", "avatar").ifBlank { null },
            )
        }
        return LoginQrStatus(status = status)
    }

    /**
     * Reads the concept/Young VIP product list. This is the same entitlement
     * source used by the concept build, and is what enables 320K playback for
     * an account that has concept VIP.
     */
    suspend fun refreshAccount(): AccountState {
        if (userToken.isBlank() || userId <= 0) return AccountState()
        val base = savedAccount()
        val json = runCatching {
            getAt(
                host = "kugouvip.kugou.com",
                path = "/v1/get_union_vip",
                params = linkedMapOf(
                    "busi_type" to "concept",
                    "opt_product_types" to "dvip,qvip",
                    "product_type" to "svip",
                ),
                raw = true,
            )
        }.getOrNull()

        val data = json?.optJSONObject("data") ?: return base
        val products = data.optJSONArray("busi_vip")
        var concept = false
        var superVip = false
        if (products != null) {
            for (i in 0 until products.length()) {
                val product = products.optJSONObject(i) ?: continue
                if (product.optInt("is_vip", 0) != 1) continue
                when (product.text("product_type")) {
                    "svip" -> {
                        concept = true
                        superVip = true
                    }
                    "tvip" -> concept = true
                }
            }
        }
        val vipType = data.optInt("vip_type", 0)
        val userType = data.optInt("user_type", 0)
        if (vipType == 6) concept = true
        if (userType and 16 != 0) {
            concept = true
            superVip = true
        }
        val label = when {
            superVip -> "超级VIP"
            concept -> "概念VIP"
            base.vipLabel.isNotBlank() -> base.vipLabel
            else -> ""
        }
        val updated = base.copy(
            vipLabel = label,
            conceptVip = concept,
            superVip = superVip,
        )
        prefs.edit()
            .putString("vip_label", label)
            .putBoolean("concept_vip", concept)
            .putBoolean("super_vip", superVip)
            .apply()
        return updated
    }

    private suspend fun webGetAt(
        host: String,
        path: String,
        params: Map<String, String>,
        raw: Boolean = false,
    ): JSONObject {
        val all = withCommonParams(params)
        all["signature"] = webSign(all)
        val builder = HttpUrl.Builder()
            .scheme("https")
            .host(host)
        path.trim('/').split('/').forEach { builder.addPathSegment(it) }
        all.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        val request = Request.Builder()
            .url(builder.build())
            .header("User-Agent", ANDROID_UA)
            .header("dfid", dfid)
            .header("mid", mid)
            .header("clienttime", all["clienttime"].orEmpty())
            .header("Cookie", cookieHeader)
            .header("Referer", "https://www.kugou.com/")
            .get()
            .build()
        return if (raw) executeRaw(request) else execute(request)
    }

    // ---------------------------------------------------------------------
    // Authorized playback (song auth -> tracker URL)
    // ---------------------------------------------------------------------

    private suspend fun resolvePlaybackAuthorized(song: Song): PlaybackInfo? {
        val verify = get(
            "/v1/user_verify",
            linkedMapOf("module_id" to "51"),
            router = "trackercdngz.kugou.com",
        )
        val auth = verify.optJSONObject("data")?.text("auth").orEmpty()
        if (auth.isBlank()) return null

        val authorization = get(
            "/v1/authorization",
            linkedMapOf(
                "authorization" to auth,
                "module_id" to "51",
                "album_audio_id" to song.albumAudioId.toString(),
                "clientver" to "11561",
                "hash" to song.hash.lowercase(),
            ),
            router = "trackercdngz.kugou.com",
        )
        val authData = authorization.optJSONObject("data") ?: return null
        val songAuth = authData.text("auth")
        val openTime = authData.long("open_time")
        if (songAuth.isBlank()) return null
        val key = md5("${song.hash.lowercase()}$SIGN_KEY_AUTH$APP_ID$mid${userId.coerceAtLeast(0)}")

        var fallback: PlaybackInfo? = null
        for (quality in qualityCandidates()) {
            val urlJson = runCatching {
                get(
                    "/tracker/v5/url",
                    linkedMapOf(
                        "album_id" to song.albumId.toString(),
                        "area_code" to "1",
                        "module" to "",
                        "hash" to song.hash.lowercase(),
                        "need_m" to "0",
                        "ssa_flag" to "is_fromtrack",
                        "version" to "11430",
                        "open_time" to openTime.toString(),
                        "ptype" to "0",
                        "need_ogg" to "1",
                        "page_id" to "967177915",
                        "auth" to songAuth,
                        "mtype" to "0",
                        "quality" to quality,
                        "album_audio_id" to song.albumAudioId.toString(),
                        "behavior" to "play",
                        "pid" to "411",
                        "module_id" to "51",
                        "cmd" to "26",
                        "ppage_id" to "356753938,823673182,967485191",
                        "clientver" to "11561",
                        "pidversion" to "3001",
                        "cdnBackup" to "1",
                        "key" to key,
                    ),
                )
            }.getOrNull()
            if (urlJson == null) {
                Log.d(TAG, "authorized quality=$quality -> request failed")
                continue
            }
            val url = extractUrl(urlJson)
            if (url.isBlank()) {
                Log.d(TAG, "authorized quality=$quality -> miss (errcode=${urlJson.int("errcode")})")
                continue
            }
            val info = PlaybackInfo(
                url = url,
                durationMs = urlJson.long("timeLength", "timelength").takeIf { it > 0 } ?: song.durationMs,
                bitrate = normalizeBitrate(urlJson.int("bitRate"), quality.toIntOrNull() ?: 128),
                format = urlJson.text("extName").ifBlank { "mp3" },
                coverUrl = song.coverUrl,
                lyricTitle = song.title,
                lyricArtist = song.artist,
            )
            if (qualitySatisfied(quality, urlJson, url)) {
                Log.d(TAG, "authorized quality=$quality -> hit ${info.format} ${info.bitrate}kbps")
                return info
            }
            Log.d(TAG, "authorized quality=$quality -> below level (${info.format} ${info.bitrate}kbps), downgrade")
            if (fallback == null) fallback = info
        }
        // 所有档位都没达标：退回第一个能播的地址，优先保证有声音。
        return fallback
    }

    // ---------------------------------------------------------------------
    // HTTP / signing
    // ---------------------------------------------------------------------

    private suspend fun get(
        path: String,
        params: Map<String, String>,
        router: String? = null,
    ): JSONObject = getAt("gateway.kugou.com", path, params, router)

    private suspend fun getAt(
        host: String,
        path: String,
        params: Map<String, String>,
        router: String? = null,
        raw: Boolean = false,
    ): JSONObject {
        val all = withCommonParams(params)
        all["signature"] = sign(all, "")
        val builder = HttpUrl.Builder()
            .scheme("https")
            .host(host)
        path.trim('/').split('/').forEach { builder.addPathSegment(it) }
        all.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        val request = Request.Builder()
            .url(builder.build())
            .header("User-Agent", ANDROID_UA)
            .header("dfid", dfid)
            .header("mid", mid)
            .header("clienttime", all["clienttime"].orEmpty())
            .header("Cookie", cookieHeader)
            .header("kg-rc", "1")
            .header("kg-thash", "5d816a0")
            .header("kg-rec", "1")
            .header("kg-rf", "B9EDA08A64250DEFFBCADDEE00F8F25F")
            .apply { if (!router.isNullOrBlank()) header("x-router", router) }
            .get()
            .build()
        return if (raw) executeRaw(request) else execute(request)
    }

    private suspend fun post(
        path: String,
        query: Map<String, String>,
        body: String,
        router: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject {
        val all = withCommonParams(query)
        all["signature"] = sign(all, body)
        val builder = HttpUrl.Builder()
            .scheme("https")
            .host("gateway.kugou.com")
        path.trim('/').split('/').forEach { builder.addPathSegment(it) }
        all.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        val requestBuilder = Request.Builder()
            .url(builder.build())
            .header("User-Agent", ANDROID_UA)
            .header("dfid", dfid)
            .header("mid", mid)
            .header("clienttime", all["clienttime"].orEmpty())
            .header("Cookie", cookieHeader)
            .header("kg-rc", "1")
            .header("kg-thash", "5d816a0")
            .header("kg-rec", "1")
            .header("kg-rf", "B9EDA08A64250DEFFBCADDEE00F8F25F")
            .apply {
                if (!router.isNullOrBlank()) header("x-router", router)
                extraHeaders.forEach { (k, v) -> header(k, v) }
            }
            .post(body.toRequestBody(jsonType))
        return execute(requestBuilder.build())
    }

    private suspend fun executeRaw(request: Request): JSONObject = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (text.isBlank()) {
                throw KuGouApiException("服务器返回了空响应", response.code)
            }
            runCatching { JSONObject(text) }.getOrElse {
                throw KuGouApiException("响应格式异常 (${response.code})", response.code)
            }
        }
    }

    private suspend fun execute(request: Request): JSONObject = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (text.isBlank()) {
                throw KuGouApiException("服务器返回了空响应", response.code)
            }
            val json = runCatching { JSONObject(text) }.getOrElse {
                throw KuGouApiException("响应格式异常 (${response.code})", response.code)
            }
            val errorCode = json.optInt("error_code", 0)
            val status = json.optInt("status", 1)
            val errcode = json.optInt("errcode", 0)
            val apiCode = when {
                errorCode != 0 -> errorCode
                errcode != 0 -> errcode
                else -> 0
            }
            val failed = apiCode != 0 || status == 0 || !response.isSuccessful
            if (failed) {
                val message = json.firstNonBlank("error", "errmsg", "message", "msg", "error_msg")
                    .ifBlank { "请求失败 (${response.code})" }
                throw KuGouApiException(
                    message = message,
                    code = if (apiCode != 0) apiCode else response.code,
                    verification = apiCode == 20028 || message.contains("验证"),
                )
            }
            json
        }
    }

    private fun withCommonParams(extra: Map<String, String>): LinkedHashMap<String, String> {
        val result = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "uuid" to "-",
            "appid" to APP_ID,
            "clientver" to CLIENT_VER,
            "clienttime" to nowSeconds().toString(),
        )
        extra.forEach { (k, v) -> if (v.isNotBlank() || k == "module") result[k] = v }
        if (userToken.isNotBlank()) result["token"] = userToken
        if (userId > 0) result["userid"] = userId.toString()
        return result
    }

    private fun sign(params: Map<String, String>, body: String): String {
        val joined = params.entries
            .sortedBy { it.key }
            .joinToString("") { "${it.key}=${it.value}" }
        return md5("$SIGN_KEY$joined$body$SIGN_KEY")
    }

    private fun webSign(params: Map<String, String>): String {
        val joined = params.entries
            .sortedBy { it.key }
            .joinToString("") { "${it.key}=${it.value}" }
        return md5("$WEB_SIGN_KEY$joined$WEB_SIGN_KEY")
    }

    private fun signParamsKey(data: String): String = md5("$APP_ID$SIGN_KEY$CLIENT_VER$data")

    // ---------------------------------------------------------------------
    // Parsing helpers
    // ---------------------------------------------------------------------

    /**
     * 比对歌词标题 / 歌手用的归一键：去括号补充（Live、KTV、伴奏…）、去标点空格、
     * 统一大小写。这样「暗号 +Ⅳ」和「暗号」能拉开，「周婕纶」和「周杰伦」拉不开。
     */
    private fun lyricKey(value: String): String = value
        .lowercase()
        .replace(Regex("[（(\\[【].*?[）)\\]】]"), "")
        .replace(Regex("[^\\p{IsHan}a-z0-9]"), "")
        .trim()

    private fun parseLrc(text: String, song: Song): List<LyricLine> {
        val regex = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        val map = LinkedHashMap<Long, String>()
        val titleLine = "${song.artist} - ${song.title}"
        val titleLineAlt = "${song.title} - ${song.artist}"
        // Karaoke LRC files carry a credit block ("词：林夕" / "曲：陈小霞") that is
        // timestamped like a lyric line; rendered as-is it becomes the line the
        // player highlights in the middle of the song.
        val metaPrefix = Regex(
            "^(作词|作曲|编曲|制作|制作人|监制|出品|发行|录音|混音|母带|和声|吉他|贝斯|鼓|键盘|弦乐|" +
                "词曲|词|曲|演唱|原唱|歌手|策划|统筹|宣传|美术|设计|视觉|封面|翻译|校对|OP|SP|ISRC|" +
                "Music|Lyrics|Lyricist|Composer|Arranger|Producer|Mixed|Mastered|Words)\\s*[:：]",
            RegexOption.IGNORE_CASE,
        )
        val norm = { s: String -> s.replace(" ", "").replace("　", "") }
        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) return@forEach
            val matches = regex.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val content = line.substring(matches.last().range.last + 1).trim()
            if (content.isEmpty()) return@forEach
            if (content == titleLine || content == titleLineAlt) return@forEach
            if (norm(content) == norm(titleLine) || norm(content) == norm(titleLineAlt)) return@forEach
            if (norm(content) == norm(song.title)) return@forEach
            if (metaPrefix.containsMatchIn(content)) return@forEach
            matches.forEach { m ->
                val min = m.groupValues[1].toLongOrNull() ?: 0
                val sec = m.groupValues[2].toLongOrNull() ?: 0
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> fracRaw.toLong() * 100
                    2 -> fracRaw.toLong() * 10
                    else -> fracRaw.take(3).toLong()
                }
                val time = min * 60_000 + sec * 1000 + ms
                val existing = map[time]
                map[time] = if (existing.isNullOrBlank() || existing == content) {
                    content
                } else if (existing.contains(content) || content.contains(existing)) {
                    existing
                } else {
                    "$existing  ·  $content"
                }
            }
        }
        return map.entries.sortedBy { it.key }.map { LyricLine(it.key, it.value) }
    }

    private fun splitArtistTitle(raw: String): Pair<String, String> {
        val marker = " - "
        val idx = raw.indexOf(marker)
        if (idx <= 0) return "" to raw.trim()
        return raw.substring(0, idx).trim() to raw.substring(idx + marker.length).trim()
    }

    private fun JSONObject.text(vararg keys: String): String {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                val value = optString(key, "")
                if (value.isNotBlank()) return value
            }
        }
        return ""
    }

    private fun JSONObject.firstNonBlank(vararg keys: String): String {
        for (key in keys) {
            val value = optString(key, "")
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun JSONObject.long(vararg keys: String): Long {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                val value = optLong(key, 0L)
                if (value != 0L) return value
                val asString = optString(key, "0").toLongOrNull()
                if (asString != null && asString != 0L) return asString
            }
        }
        return 0L
    }

    private fun JSONObject.int(vararg keys: String): Int {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                val value = optInt(key, 0)
                if (value != 0) return value
                val asString = optString(key, "0").toIntOrNull()
                if (asString != null && asString != 0) return asString
            }
        }
        return 0
    }

    companion object {
        private const val TAG = "WhaleBeat"

        /** KRC 逐字歌词的异或密钥，循环使用。 */
        private val KRC_KEY = byteArrayOf(
            0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47,
            0x51, 0x36, 0x31, 0x2d, 0xce.toByte(), 0xd2.toByte(), 0x6e, 0x69,
        )
        // Hard stop for the playlist walkers: 60 pages of 120 is 7200 songs,
        // well past anything a person keeps in one list, and it guarantees the
        // loop cannot spin forever if the service keeps answering "full page".
        private const val MAX_SONG_PAGES = 60

        // 私人 FM 一次给 5 首，凑 30 首要 6 轮；留点余量防止某一轮全是重复。
        private const val MAX_GUESS_ROUNDS = 8
        // Concept/Young build. EchoMusic deliberately runs the API service in
        // lite mode, which is what unlocks the account's concept VIP entitlements.
        private const val APP_ID = "3116"
        private const val CLIENT_VER = "11440"
        private const val SIGN_KEY = "LnT6xpN3khm36zse0QzvmgTZ3waWdRSA"
        private const val SIGN_KEY_AUTH = "185672dd44712f60bb1736df5a377e82"
        private const val WEB_SIGN_KEY = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
        private const val ANDROID_UA = "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi"
        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 10; SM-G960F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

        private fun nowSeconds(): Long = System.currentTimeMillis() / 1000L

        private fun md5(value: String): String {
            val digest = MessageDigest.getInstance("MD5")
            return digest.digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }

        private fun randomToken(length: Int): String {
            val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
            return (1..length).map { alphabet.random() }.joinToString("")
        }

        fun calculateMid(guid: String): String {
            val digest = MessageDigest.getInstance("MD5")
            val hex = digest.digest(guid.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            return BigInteger(hex, 16).toString()
        }

        fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
    }
}
