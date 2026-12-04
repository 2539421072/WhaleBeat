package com.whalebeat.tv.api

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.whalebeat.tv.BuildConfig
import com.whalebeat.tv.MvPlayerActivity
import com.whalebeat.tv.data.KuGouClient
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.player.PlayerManager
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Small LAN HTTP API for external voice assistants.
 *
 * Start it once when the app starts, then attach the player/API instances.
 * The protocol is intentionally JSON-only and uses a local bearer token.
 */
object ApiServer {
    const val DEFAULT_PORT = 8765
    private const val TAG = "WhaleApi"
    private const val PREFS = "whale_api"
    private const val TOKEN_KEY = "token"

    @Volatile private var context: Context? = null
    @Volatile private var api: KuGouClient? = null
    @Volatile private var player: PlayerManager? = null
    @Volatile private var port = DEFAULT_PORT
    @Volatile var token: String = ""
        private set

    private val started = AtomicBoolean(false)
    private val worker = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())

    /**
     * Bumped on every stop. An accept loop carries the generation it was
     * started with and exits the moment it no longer matches — without this,
     * stopping and immediately restarting could leave the old loop sleeping in
     * its 1.5s back-off, waking up, and fighting the new one for the port.
     */
    @Volatile private var generation = 0

    /** The live listening socket, so [stop] can unblock `accept()` right away. */
    @Volatile private var binder: ServerSocket? = null

    fun isRunning(): Boolean = started.get()

    fun start(context: Context) {
        this.context = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        token = prefs.getString(TOKEN_KEY, "").orEmpty()
        if (token.isBlank()) {
            token = randomToken()
            prefs.edit().putString(TOKEN_KEY, token).apply()
        }
        if (started.compareAndSet(false, true)) {
            val gen = ++generation
            worker.execute { acceptLoop(gen) }
        }
    }

    /**
     * 关掉监听。端口立即释放，accept 线程退出，cached pool 里的空闲线程自己
     * 回收；播放和界面完全不受影响，只是不再应答外部请求。
     */
    fun stop() {
        if (!started.compareAndSet(true, false)) return
        generation++
        runCatching { binder?.close() }
        binder = null
        Log.i(TAG, "stopped")
    }

    fun attach(api: KuGouClient, player: PlayerManager) {
        this.api = api
        this.player = player
    }

    fun baseUrl(): String = "http://${localIp()}:$port"

    fun statusLine(): String = "API ${baseUrl()} · Token ${token.take(8)}…"

    /** Resolved once: walking NetworkInterface is a blocking call. */
    @Volatile private var cachedIp: String? = null

    private fun acceptLoop(gen: Int) {
        fun alive() = started.get() && gen == generation
        while (alive()) {
            try {
                val server = openServer()
                binder = server
                server.use {
                    Log.i(TAG, "listening on $port")
                    while (alive()) {
                        val socket = server.accept()
                        worker.execute { handle(socket) }
                    }
                }
            } catch (e: Exception) {
                // stop() closes the socket, which lands here; that is an expected
                // exit, not an error worth backing off for.
                if (!alive()) return
                Log.e(TAG, "server error: ${e.message}")
                Thread.sleep(1500)
            }
        }
        binder = null
    }

    /**
     * 8765 is a popular default, so several TV apps can fight over it. Walk a
     * few ports before giving up instead of retrying the same one forever.
     */
    private fun openServer(): ServerSocket {
        var last: Exception? = null
        for (candidate in DEFAULT_PORT..DEFAULT_PORT + 4) {
            try {
                // reuseAddress matters here: without it a restart can find 8765
                // still in TIME_WAIT from the process that just died, silently
                // move to 8766, and invalidate every URL the user already saved.
                val socket = ServerSocket().apply {
                    reuseAddress = true
                    bind(java.net.InetSocketAddress(candidate))
                }
                port = candidate
                return socket
            } catch (e: Exception) {
                last = e
                Log.w(TAG, "port $candidate busy")
            }
        }
        throw last ?: IllegalStateException("no free port")
    }

    private fun handle(socket: Socket) {
        try {
            socket.use { s ->
                s.soTimeout = 15_000
                val input = BufferedInputStream(s.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val target = parts[1]
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] =
                        line.substring(idx + 1).trim()
                }
                val queryIndex = target.indexOf('?')
                val path = if (queryIndex >= 0) target.substring(0, queryIndex) else target
                val query = parseQuery(if (queryIndex >= 0) target.substring(queryIndex + 1) else "")
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val body = if (contentLength > 0) {
                    val bytes = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(bytes, read, contentLength - read)
                        if (n < 0) break
                        read += n
                    }
                    String(bytes, 0, read, Charsets.UTF_8)
                } else ""

                val supplied = headers["x-whale-token"] ?: query["token"] ?: ""

                // Browsers send a preflight before any request that carries the
                // X-Whale-Token header. Answering it here keeps web-based voice
                // assistants working -- without this the CORS header below is
                // decoration, because the preflight never reaches a real route.
                if (method == "OPTIONS") {
                    writePreflight(s)
                    return
                }
                if (path != "/api/v1/ping" && supplied != token) {
                    writeJson(s, 401, error("invalid token"))
                    return
                }
                val response = when {
                    path == "/api/v1/ping" -> JSONObject()
                        .put("ok", true)
                        .put("service", "whale-beat")
                        .put("version", BuildConfig.VERSION_NAME)
                    path == "/api/v1/status" -> status()
                    path == "/api/v1/search" && method == "GET" ->
                        search(query["q"].orEmpty(), query["limit"]?.toIntOrNull() ?: 30)
                    path == "/api/v1/play" && method == "POST" -> play(body)
                    path == "/api/v1/control" && method == "POST" -> control(body)
                    path == "/api/v1/queue" -> queue()
                    path == "/api/v1/lyrics" -> lyrics()
                    path == "/api/v1/open" && method == "POST" -> open(body)
                    path == "/api/v1/mv/play" && method == "POST" -> playMv(body)
                    else -> error("not found")
                }
                val code = if (response.optBoolean("ok", false)) 200 else 400
                writeJson(s, code, response)
            }
        } catch (e: Exception) {
            Log.e(TAG, "request error: ${e.message}")
        }
    }

    private fun status(): JSONObject {
        val p = player ?: return error("player not ready")
        val s = p.state.value
        return JSONObject()
            .put("ok", true)
            .put("ip", localIp())
            .put("port", port)
            .put("playing", s.isPlaying)
            .put("buffering", s.isBuffering)
            .put("positionMs", s.positionMs)
            .put("durationMs", s.durationMs)
            .put("index", s.index)
            .put("queueSize", s.queue.size)
            .put("current", s.current?.toJson())
            .put("queue", JSONArray().apply { s.queue.forEach { put(it.toJson()) } })
    }

    private fun queue(): JSONObject {
        val s = player?.state?.value ?: return error("player not ready")
        return JSONObject().put("ok", true)
            .put("index", s.index)
            .put("queue", JSONArray().apply { s.queue.forEach { put(it.toJson()) } })
    }

    private fun lyrics(): JSONObject {
        val s = player?.state?.value ?: return error("player not ready")
        return JSONObject().put("ok", true).put("lyrics", JSONArray().apply {
            s.lyrics.forEach {
                put(JSONObject().put("timeMs", it.timeMs).put("text", it.text))
            }
        })
    }

    private fun search(q: String, limit: Int): JSONObject {
        if (q.isBlank()) return error("q is required")
        val client = api ?: return error("api not ready")
        val songs = runBlocking { runCatching { client.search(q, pageSize = limit.coerceIn(1, 50)) }.getOrDefault(emptyList()) }
        return JSONObject().put("ok", true)
            .put("query", q)
            .put("songs", JSONArray().apply { songs.forEach { put(it.toJson()) } })
    }

    private fun play(body: String): JSONObject {
        val p = player ?: return error("player not ready")
        val client = api ?: return error("api not ready")
        val json = runCatching { JSONObject(body) }.getOrElse { return error("invalid json") }
        val direct = json.optJSONObject("song")?.let { it.toSong() }
        if (direct != null) {
            runOnMain {
                p.play(direct)
                ApiNavigation.requestNowPlaying()
            }
            return JSONObject().put("ok", true).put("accepted", true).put("current", direct.toJson())
        }
        val q = json.optString("query").ifBlank { json.optString("q") }
        if (q.isBlank()) return error("query or song is required")
        val index = json.optInt("index", 0).coerceAtLeast(0)
        val songs = runBlocking { runCatching { client.search(q, pageSize = 30) }.getOrDefault(emptyList()) }
        val song = songs.getOrNull(index) ?: songs.firstOrNull() ?: return error("no result")
        // indexOf() compares the whole data class, so a duplicated track in the
        // queue would resolve to the wrong slot. Use the real position.
        val queueIndex = if (songs.getOrNull(index) == song) index else songs.indexOfFirst { it.hash == song.hash }
        runOnMain {
            p.play(song, songs, queueIndex.coerceAtLeast(0))
            ApiNavigation.requestNowPlaying()
        }
        return JSONObject().put("ok", true).put("accepted", true)
            .put("current", song.toJson())
            .put("queue", songs.size)
    }

    private fun control(body: String): JSONObject {
        val p = player ?: return error("player not ready")
        val json = runCatching { JSONObject(body) }.getOrElse { return error("invalid json") }
        when (json.optString("action").lowercase()) {
            "play" -> if (!p.state.value.isPlaying) runOnMain { p.togglePlayPause() }
            "pause" -> if (p.state.value.isPlaying) runOnMain { p.togglePlayPause() }
            "toggle" -> runOnMain { p.togglePlayPause() }
            "next" -> runOnMain { p.next() }
            "previous", "prev" -> runOnMain { p.previous() }
            "seek" -> {
                val ms = json.optLong("positionMs", -1)
                if (ms < 0) return error("positionMs is required")
                runOnMain { p.seekTo(ms) }
            }
            else -> return error("unknown action")
        }
        return JSONObject().put("ok", true)
    }

    private fun playMv(body: String): JSONObject {
        val ctx = context ?: return error("context not ready")
        val json = runCatching { JSONObject(body) }.getOrElse { return error("invalid json") }
        val url = json.optString("url")
        if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            return error("http(s) url is required")
        }
        val title = json.optString("title")
        val intent = Intent(ctx, MvPlayerActivity::class.java)
            .putExtra(MvPlayerActivity.EXTRA_URL, url)
            .putExtra(MvPlayerActivity.EXTRA_TITLE, title)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return JSONObject().put("ok", true).put("playing", true).put("url", url)
    }

    private fun open(body: String): JSONObject {
        val ctx = context ?: return error("context not ready")
        val json = runCatching { JSONObject(body) }.getOrElse { return error("invalid json") }
        val url = json.optString("url")
        if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            return error("http(s) url is required")
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return JSONObject().put("ok", true).put("opened", url)
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    private fun Song.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("hash", hash)
        .put("albumAudioId", albumAudioId)
        .put("albumId", albumId)
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("durationMs", durationMs)
        .put("coverUrl", coverUrl ?: JSONObject.NULL)
        .put("privilege", privilege)

    private fun JSONObject.toSong(): Song? {
        val hash = optString("hash")
        if (hash.isBlank()) return null
        return Song(
            id = optString("id"),
            hash = hash,
            albumAudioId = optLong("albumAudioId", optLong("album_audio_id", 0)),
            albumId = optLong("albumId", optLong("album_id", 0)),
            title = optString("title"),
            artist = optString("artist"),
            album = optString("album"),
            durationMs = optLong("durationMs", 0),
            coverUrl = if (isNull("coverUrl")) null else optString("coverUrl"),
            privilege = optInt("privilege", 0),
        )
    }

    private fun error(message: String): JSONObject =
        JSONObject().put("ok", false).put("error", message)

    private fun writePreflight(socket: Socket) {
        val header = "HTTP/1.1 204 No Content\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: Content-Type, X-Whale-Token\r\n" +
            "Access-Control-Max-Age: 86400\r\n" +
            "Content-Length: 0\r\n" +
            "Connection: close\r\n\r\n"
        val out = BufferedOutputStream(socket.getOutputStream())
        out.write(header.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun writeJson(socket: Socket, code: Int, json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        val reason = if (code == 200) "OK" else "Bad Request"
        val header = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        val out = BufferedOutputStream(socket.getOutputStream())
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun readLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
            if (b == '\n'.code && prev == '\r'.code) {
                val bytes = out.toByteArray()
                return String(bytes, 0, (bytes.size - 1).coerceAtLeast(0), Charsets.UTF_8)
            }
            out.write(b)
            prev = b
        }
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split('&').mapNotNull {
            val idx = it.indexOf('=')
            if (idx < 0) null else {
                URLDecoder.decode(it.substring(0, idx), "UTF-8") to
                    URLDecoder.decode(it.substring(idx + 1), "UTF-8")
            }
        }.toMap()
    }

    private fun localIp(): String {
        cachedIp?.let { return it }
        val resolved = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress
        }.getOrNull()
        if (!resolved.isNullOrBlank()) cachedIp = resolved
        return resolved ?: "127.0.0.1"
    }

    private fun randomToken(): String {
        val bytes = ByteArray(12)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
