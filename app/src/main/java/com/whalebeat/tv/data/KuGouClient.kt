package com.whalebeat.tv.data

import android.content.Context
import android.content.SharedPreferences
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

    suspend fun homeFeed(): HomeFeed = coroutineScope {
        val discover = async { runCatching { discoverSongs() }.getOrDefault(emptyList()) }
        val lists = async { runCatching { playlists() }.getOrDefault(emptyList()) }
        val rankList = async { runCatching { ranks() }.getOrDefault(emptyList()) }
        val fresh = async { runCatching { newSongs() }.getOrDefault(emptyList()) }
        HomeFeed(
            discover = discover.await(),
            playlists = lists.await(),
            ranks = rankList.await(),
            newSongs = fresh.await(),
        )
    }

    suspend fun discoverSongs(): List<Song> {
        val body = JSONObject().apply {
            put("support", "only_song")
            put("userid", userId)
            put("recall_type", "song")
            put("today_play_num", 0)
            put("pagesize", 8)
            put("go_ky_extra", JSONArray().apply {
                put(JSONObject().put("key", "network").put("val", "2"))
                put(JSONObject().put("key", "play_mode").put("val", "2"))
                put(JSONObject().put("key", "no_mv_ret").put("val", "1"))
            })
        }
        val json = post(
            path = "/homediscoverrec/v1/client/home_discover_rec",
            query = linkedMapOf(
                "module_key" to "home_discover_rec",
                "module_id" to "1",
                "area_code" to "1",
                "platform" to "android",
                "userid" to userId.toString(),
                "clientver" to "20809",
            ),
            body = body.toString(),
        )
        val items = json.optJSONObject("data")?.optJSONArray("items") ?: return emptyList()
        val songs = ArrayList<Song>()
        for (i in 0 until items.length()) {
            val info = items.optJSONObject(i)?.optJSONObject("song_info") ?: continue
            val hash = info.firstNonBlank("hash_128", "hash_320", "hash_flac")
            if (hash.isBlank()) continue
            songs += Song(
                id = info.text("mixsongid", "songid", "album_audio_id"),
                hash = hash,
                albumAudioId = info.long("album_audio_id", "mixsongid"),
                albumId = info.long("ori_album_id", "album_id"),
                title = info.text("songname").ifBlank { "未知歌曲" },
                artist = info.text("author_name").ifBlank { "未知歌手" },
                album = info.text("album_name"),
                durationMs = info.long("timelength_128", "timelength_320", "timelength"),
                coverUrl = info.text("album_cover").ifBlank { null },
                privilege = when {
                    info.has("privilege") -> info.optInt("privilege", 10)
                    info.has("privilege_128") -> info.optInt("privilege_128", 10)
                    else -> 10
                },
                source = "discover",
            )
        }
        return songs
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
        val body = JSONObject().apply {
            put("listid", playlist.listId)
            put("userid", userId)
            put("type", 0)
            put("page", 1)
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
        val info = data.optJSONObject("list_info")
        val arr = data.optJSONArray("info")
            ?: data.optJSONArray("songs")
            ?: data.optJSONArray("list")
            ?: json.optJSONArray("info")
            ?: JSONArray()
        val songs = ArrayList<Song>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val hash = item.firstNonBlank("hash", "filehash", "FileHash")
            if (hash.isBlank()) continue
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
        }
        val updated = playlist.copy(
            title = info?.text("name").orEmpty().ifBlank { playlist.title },
            creator = info?.text("list_create_username").orEmpty().ifBlank { playlist.creator },
            coverUrl = info?.firstNonBlank("pic", "imgurl")?.ifBlank { playlist.coverUrl }
                ?: playlist.coverUrl,
            intro = info?.text("intro").orEmpty().ifBlank { playlist.intro },
            songCount = info?.int("count", "song_count").takeIf { it != 0 } ?: songs.size,
        )
        return PlaylistDetail(updated, songs)
    }

    private suspend fun publicPlaylistSongs(id: String, pageSize: Int = 120): PlaylistDetail {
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
        val json = get("/pubsongs/v2/get_other_list_file_nofilt", params)
        val data = json.optJSONObject("data") ?: throw KuGouApiException("歌单加载失败")
        val info = data.optJSONObject("list_info")
        val playlist = Playlist(
            id = id,
            title = info?.text("name").orEmpty().ifBlank { "歌单" },
            creator = info?.text("list_create_username").orEmpty().ifBlank { "酷狗音乐" },
            coverUrl = info?.firstNonBlank("pic", "flexible_cover")?.ifBlank { null },
            playCount = info?.long("play_count") ?: 0,
            intro = info?.text("intro").orEmpty(),
            tags = info?.text("tags").orEmpty(),
        )
        val arr = data.optJSONArray("songs") ?: JSONArray()
        val songs = ArrayList<Song>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawName = item.text("name").ifBlank { item.text("filename") }
            val split = splitArtistTitle(rawName)
            val hash = item.text("hash")
            if (hash.isBlank()) continue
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
        }
        return PlaylistDetail(playlist, songs)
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

    suspend fun search(keyword: String, page: Int = 1, pageSize: Int = 30): List<Song> {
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
        val arr = json.optJSONObject("data")?.optJSONArray("lists") ?: return emptyList()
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
        return out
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

    /**
     * Resolve a stream URL. The public mobile endpoint is deliberately used first:
     * unlike /v5/url it usually does not require an interactive device captcha for
     * free / ad-supported tracks. Paid tracks then fall back to the signed tracker.
     */
    suspend fun resolvePlayback(song: Song): PlaybackInfo {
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
                return PlaybackInfo(
                    url = playUrl,
                    durationMs = json.long("timeLength").takeIf { it > 0 } ?: song.durationMs,
                    bitrate = normalizeBitrate(json.int("bitRate"), 128),
                    format = json.text("extName").ifBlank { "mp3" },
                    coverUrl = json.text("album_img").ifBlank { json.text("imgUrl") }.ifBlank { null },
                    lyricTitle = json.text("songName").ifBlank { song.title },
                    lyricArtist = json.text("author_name").ifBlank { song.artist },
                )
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
        val params = linkedMapOf(
            "album_id" to song.albumId.toString(),
            "area_code" to "1",
            "hash" to song.hash.lowercase(),
            "ssa_flag" to "is_fromtrack",
            "version" to "11430",
            "page_id" to "967177915",
            "quality" to "128",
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
        val json = get(
            "/v5/url",
            params,
            router = "trackercdn.kugou.com",
        )
        val url = extractUrl(json)
        if (url.isBlank()) {
            val code = json.int("errcode")
            if (code == 20028 || json.text("error").contains("验证")) {
                throw KuGouApiException("酷狗要求设备验证", code, verification = true)
            }
            throw PlaybackUnavailableException(json.text("error").ifBlank { "没有可用的音频地址" })
        }
        return PlaybackInfo(
            url = url,
            durationMs = json.long("timeLength", "timelength").takeIf { it > 0 } ?: song.durationMs,
            bitrate = normalizeBitrate(json.int("bitRate"), 128),
            format = "mp3",
            coverUrl = song.coverUrl,
            lyricTitle = song.title,
            lyricArtist = song.artist,
        )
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
            var best: JSONObject? = null
            var bestScore = Int.MAX_VALUE
            for (i in 0 until candidates.length()) {
                val c = candidates.optJSONObject(i) ?: continue
                val title = c.text("song")
                val duration = c.long("duration")
                var score = 100
                if (title.contains(song.title, ignoreCase = true) ||
                    song.title.contains(title, ignoreCase = true)
                ) score = 0
                if (song.durationMs > 0 && duration > 0) {
                    val diff = abs(duration - song.durationMs)
                    score += (diff / 1000).toInt()
                }
                if (score < bestScore) {
                    bestScore = score
                    best = c
                }
            }
            val chosen = best ?: return@runCatching emptyList()
            val id = chosen.text("id")
            val accessKey = chosen.text("accesskey")
            if (id.isBlank() || accessKey.isBlank()) return@runCatching emptyList()
            val downloadUrl = HttpUrl.Builder()
                .scheme("https")
                .host("lyrics.kugou.com")
                .addPathSegment("download")
                .addQueryParameter("ver", "1")
                .addQueryParameter("client", "pc")
                .addQueryParameter("id", id)
                .addQueryParameter("accesskey", accessKey)
                .addQueryParameter("fmt", "lrc")
                .addQueryParameter("charset", "utf8")
                .build()
            val download = executeRaw(
                Request.Builder().url(downloadUrl)
                    .header("User-Agent", MOBILE_UA)
                    .get().build(),
            )
            val content = download.text("content")
            if (content.isBlank()) return@runCatching emptyList()
            val text = String(android.util.Base64.decode(content, android.util.Base64.DEFAULT))
            parseLrc(text, song)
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

        for (quality in listOf("320", "128")) {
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
            }.getOrNull() ?: continue
            val url = extractUrl(urlJson)
            if (url.isBlank()) continue
            return PlaybackInfo(
                url = url,
                durationMs = urlJson.long("timeLength", "timelength").takeIf { it > 0 } ?: song.durationMs,
                bitrate = normalizeBitrate(urlJson.int("bitRate"), quality.toInt()),
                format = urlJson.text("extName").ifBlank { "mp3" },
                coverUrl = song.coverUrl,
                lyricTitle = song.title,
                lyricArtist = song.artist,
            )
        }
        return null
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

    private fun parseLrc(text: String, song: Song): List<LyricLine> {
        val regex = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        val map = LinkedHashMap<Long, String>()
        val titleLine = "${song.artist} - ${song.title}"
        val metaPrefix = Regex("^(作词|作曲|编曲|制作人|吉他|贝斯|鼓|混音|母带|和声|录音|监制|出品|发行|OP|SP)\\s*[:：]")
        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) return@forEach
            val matches = regex.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val content = line.substring(matches.last().range.last + 1).trim()
            if (content.isEmpty()) return@forEach
            if (content == titleLine || metaPrefix.containsMatchIn(content)) return@forEach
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
