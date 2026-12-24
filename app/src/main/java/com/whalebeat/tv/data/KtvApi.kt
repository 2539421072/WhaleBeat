package com.whalebeat.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * 麦动 KTV 的取址协议（照 ktv_api.js 移植）：
 *  1. GET  <host>/i.php?appid&mac=<mac>_<sn>&sn&time&ver&vn&sign=md5(params+APP_KEY)  → token
 *  2. GET  <host>/music/do.php?appid&device=<mac>_<sn>&ish265=0&ls=1&musicno&resolution=720&sn&time&token&sign=md5(params+SDK_KEY)
 *     → data 为 .ts 直链（MPEG-TS，h264 画面 + 两条 mp2 音轨：原唱 / 伴唱）
 *
 * 设备号必须用 Muse 那台已认证的设备（mac = sn = s00e04b021b2d），随机设备
 * 在 i.php 也能拿到 token，但 do.php 只会吐回一个 404 的站内假地址。
 */
object KtvApi {
    private const val APP_ID = "d4eeacc6cec3434fbc8c41608a3056a0"
    private const val APP_KEY = "024210cba40d4385a93e6c2d3249bfb5"
    private const val SDK_KEY = "19042303a8374f67ae3fe1e25c97936f"
    private const val VN = "4.100.5.11121504"
    private const val VER = "4"
    private const val MAC = "s00e04b021b2d"
    private const val SN = MAC

    private val HOSTS = listOf(
        "http://zk.ktv1.top:6677",
        "http://mm.kk456.top",
        "http://desktok.top",
        "http://w.w345.my",
    )

    private data class Token(val value: String, val fetchedAt: Long)

    private data class CachedUrl(val url: String, val at: Long)
    private const val URL_TTL_MS = 5 * 60_000L

    private val tokens = ConcurrentHashMap<String, Token>()
    private val urlCache = ConcurrentHashMap<String, CachedUrl>()

    suspend fun resolve(musicno: String): String? = withContext(Dispatchers.IO) {
        val cached = urlCache[musicno]
        if (cached != null && System.currentTimeMillis() - cached.at < URL_TTL_MS && probePlayable(cached.url)) {
            return@withContext cached.url
        }
        urlCache.remove(musicno)
        for (host in HOSTS) {
            val token = getToken(host) ?: continue
            val url = fetchUrl(host, token, musicno) ?: continue
            // do.php 偶尔会吐回已失效的 CDN 域名（如 wb66.cn 超时），先探测 MPEG-TS 同步字节再采用
            if (probePlayable(url)) {
                urlCache[musicno] = CachedUrl(url, System.currentTimeMillis())
                return@withContext url
            }
        }
        null
    }

    /** 用 Range 请求探测：能连上，且偏移 512 处是 MPEG-TS 同步字节 0x47。 */
    private fun probePlayable(url: String): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            conn.setRequestProperty("Range", "bytes=512-1023")
            conn.setRequestProperty("User-Agent", "Dalvik/2.1.0 (Linux; U; Android 9)")
            val code = conn.responseCode
            if (code != 200 && code != 206) return false
            val skip = if (code == 206) 0 else 512
            val buf = ByteArray(skip + 1)
            var off = 0
            conn.inputStream.use { input ->
                while (off < buf.size) {
                    val n = input.read(buf, off, buf.size - off)
                    if (n < 0) break
                    off += n
                }
            }
            off == buf.size && buf[skip].toInt() == 0x47
        } catch (_: Exception) {
            false
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun getToken(host: String): String? {
        val cached = tokens[host]
        if (cached != null && System.currentTimeMillis() - cached.fetchedAt < 30 * 60_000L) return cached.value
        val ts = System.currentTimeMillis() / 1000
        val params = "appid=$APP_ID&mac=${MAC}_${SN}&sn=$SN&time=$ts&ver=$VER&vn=$VN"
        val sign = md5(params + APP_KEY)
        val body = httpGet("$host/i.php?$params&sign=$sign") ?: return null
        val json = parseJson(body) ?: return null
        if (json.optInt("code") != 200) return null
        val token = json.optString("token")
        if (token.isBlank()) return null
        tokens[host] = Token(token, System.currentTimeMillis())
        return token
    }

    private fun fetchUrl(host: String, token: String, musicno: String): String? {
        for (attempt in 0..1) {
            if (attempt > 0) Thread.sleep(3000)
            val ts = System.currentTimeMillis() / 1000
            val params = "appid=$APP_ID&device=${MAC}_${SN}&ish265=0&ls=1&musicno=$musicno" +
                "&resolution=720&sn=$SN&time=$ts&token=$token"
            val sign = md5(params + SDK_KEY)
            val body = httpGet("$host/music/do.php?$params&sign=$sign") ?: continue
            val json = parseJson(body) ?: continue
            if (json.optInt("code") == 200) {
                val data = json.optString("data")
                if (data.startsWith("http://") || data.startsWith("https://")) return data
            }
        }
        return null
    }

    private fun parseJson(body: String): JSONObject? {
        val start = body.indexOf('{')
        if (start < 0) return null
        return runCatching { JSONObject(body.substring(start)) }.getOrNull()
    }

    private fun httpGet(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "*/*")
            conn.setRequestProperty("User-Agent", "Dalvik/2.1.0 (Linux; U; Android 9)")
            val code = conn.responseCode
            if (code != 200) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun md5(s: String): String {
        val d = MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(d.size * 2)
        for (b in d) sb.append(String.format("%02x", b))
        return sb.toString()
    }
}