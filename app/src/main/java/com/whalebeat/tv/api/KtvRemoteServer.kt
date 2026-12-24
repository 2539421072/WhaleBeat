package com.whalebeat.tv.api

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.whalebeat.tv.data.KtvCatalog
import com.whalebeat.tv.player.KtvPlayback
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
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * KTV 点歌台二维码背后的局域网小服务：手机连同一个 Wi-Fi 扫码打开网页，
 * 搜 KTV 曲库、点歌入队、切歌，和电视上的已点队列是同一份 KtvPlayback 状态。
 */
object KtvRemoteServer {
    private const val TAG = "KtvRemote"
    private const val DEFAULT_PORT = 8788

    @Volatile private var catalog: KtvCatalog? = null
    @Volatile private var playback: KtvPlayback? = null
    @Volatile private var port = DEFAULT_PORT
    @Volatile private var binder: ServerSocket? = null
    @Volatile private var generation = 0
    @Volatile private var cachedIp: String? = null
    private val started = AtomicBoolean(false)
    private val worker = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())

    fun start(context: Context, catalog: KtvCatalog, playback: KtvPlayback): String {
        this.catalog = catalog
        this.playback = playback
        if (started.compareAndSet(false, true)) {
            val gen = ++generation
            worker.execute { acceptLoop(gen) }
        }
        return url()
    }

    fun stop() {
        if (!started.compareAndSet(true, false)) return
        generation++
        runCatching { binder?.close() }
        binder = null
    }

    fun url(): String = "http://${localIp()}:$port"

    private fun acceptLoop(gen: Int) {
        fun alive() = started.get() && gen == generation
        var last: Exception? = null
        var server: ServerSocket? = null
        for (candidate in DEFAULT_PORT..DEFAULT_PORT + 4) {
            try {
                server = ServerSocket().apply {
                    reuseAddress = true
                    bind(java.net.InetSocketAddress(candidate))
                }
                port = candidate
                last = null
                break
            } catch (e: Exception) {
                last = e
            }
        }
        if (server == null) {
            Log.e(TAG, "no free port: ${last?.message}")
            started.set(false)
            return
        }
        binder = server
        try {
            server.use {
                while (alive()) {
                    val socket = it.accept()
                    worker.execute { handle(socket) }
                }
            }
        } catch (e: Exception) {
            if (alive()) Log.e(TAG, "accept error: ${e.message}")
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.use { s ->
                s.soTimeout = 10_000
                val input = BufferedInputStream(s.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val target = parts[1]
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                }
                val qIdx = target.indexOf('?')
                val path = if (qIdx >= 0) target.substring(0, qIdx) else target
                val query = parseQuery(if (qIdx >= 0) target.substring(qIdx + 1) else "")
                when (path) {
                    "/", "/index.html" -> respond(s, "text/html; charset=utf-8", PAGE.toByteArray(Charsets.UTF_8))
                    "/api/search" -> respond(s, "application/json; charset=utf-8", search(query["q"].orEmpty()).toString().toByteArray())
                    "/api/enqueue" -> respond(s, "application/json; charset=utf-8", enqueue(query["musicno"].orEmpty()).toString().toByteArray())
                    "/api/queue" -> respond(s, "application/json; charset=utf-8", queue().toString().toByteArray())
                    "/api/skip" -> {
                        runOnMain { playback?.next() }
                        respond(s, "application/json; charset=utf-8", JSONObject().put("ok", true).toString().toByteArray())
                    }
                    "/api/audio" -> {
                        runOnMain { playback?.toggleAudio() }
                        respond(s, "application/json; charset=utf-8", JSONObject().put("ok", true).toString().toByteArray())
                    }
                    else -> respond(s, "application/json; charset=utf-8", JSONObject().put("ok", false).put("error", "not found").toString().toByteArray())
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "request error: ${e.message}")
        }
    }

    private fun search(q: String): JSONObject {
        val list = if (q.isBlank()) catalog?.hot(30).orEmpty() else catalog?.search(q, 30).orEmpty()
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("musicno", it.musicno)
                    .put("title", it.title)
                    .put("singer", it.singer)
                    .put("lang", it.lang)
            )
        }
        return JSONObject().put("ok", true).put("songs", arr)
    }

    private fun enqueue(musicno: String): JSONObject {
        val song = catalog?.byMusicno(musicno) ?: return JSONObject().put("ok", false).put("error", "歌曲不存在")
        // 点歌会碰播放器（自动预览态下还要立刻切过去），必须在主线程做；
        // 接口又要返回「已点」还是「已挪到队尾」，所以这里同步等主线程跑完。
        var added = false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            added = playback?.enqueue(song) ?: false
        } else {
            val latch = java.util.concurrent.CountDownLatch(1)
            main.post {
                try {
                    added = playback?.enqueue(song) ?: false
                } finally {
                    latch.countDown()
                }
            }
            runCatching { latch.await(3, java.util.concurrent.TimeUnit.SECONDS) }
        }
        return JSONObject().put("ok", true)
            .put("added", added)
            .put("message", if (added) "已点：${song.title}" else "这首歌已经在已点队列里，已挪到队尾")
    }

    private fun queue(): JSONObject {
        val st = playback?.state?.value
        val arr = JSONArray()
        st?.queue?.forEach {
            arr.put(
                JSONObject()
                    .put("musicno", it.musicno)
                    .put("title", it.title)
                    .put("singer", it.singer)
            )
        }
        return JSONObject().put("ok", true)
            .put("current", st?.song?.title ?: "")
            .put("currentIndex", st?.index ?: -1)
            .put("queue", arr)
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    private fun respond(socket: Socket, contentType: String, body: ByteArray) {
        val header = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        val out = BufferedOutputStream(socket.getOutputStream())
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(body)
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
            if (idx < 0) null else URLDecoder.decode(it.substring(0, idx), "UTF-8") to
                URLDecoder.decode(it.substring(idx + 1), "UTF-8")
        }.toMap()
    }

    internal fun localIp(): String {
        cachedIp?.let { return it }
        val resolved = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress
        }.getOrNull()
        if (!resolved.isNullOrBlank()) cachedIp = resolved
        return resolved ?: "127.0.0.1"
    }

    private val PAGE: String = """
<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>鲸歌 KTV 点歌台</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#070d1c;color:#f2f6ff;font-family:-apple-system,BlinkMacSystemFont,"PingFang SC",sans-serif;padding:16px 14px 90px}
h1{font-size:20px;margin:4px 0 12px;font-weight:800}
h1 small{font-size:12px;color:#8fa0c2;font-weight:500;margin-left:6px}
form{display:flex;gap:8px;position:sticky;top:0;background:#070d1c;padding:6px 0 10px;z-index:2}
input{flex:1;min-width:0;height:44px;border-radius:14px;border:1px solid #2a3c63;background:#101a33;color:#fff;padding:0 14px;font-size:16px;outline:none}
button{height:44px;border-radius:14px;border:0;background:linear-gradient(135deg,#4fe3ff,#4c7dff);color:#04101f;font-weight:800;font-size:15px;padding:0 16px}
.song{display:flex;align-items:center;gap:10px;padding:12px;margin-bottom:8px;border-radius:14px;background:#111c36;border:1px solid #1f2f52}
.song .t{flex:1;min-width:0}.song .t b{display:block;font-size:15px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.song .t span{font-size:12px;color:#8fa0c2}
.song button{height:34px;font-size:13px;padding:0 12px;background:#4fe3ff}
.sec{margin-top:16px;font-size:13px;color:#8fa0c2}
#q{position:fixed;left:0;right:0;bottom:0;background:#0d1730;border-top:1px solid #22345a;padding:10px 14px 14px;max-height:38vh;overflow:auto}
#q .hd{display:flex;align-items:center;gap:8px;margin-bottom:4px;font-size:14px;font-weight:700}
#q .hd span{flex:1;color:#4fe3ff;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
#q .hd button{height:30px;font-size:12px;padding:0 10px}
#q .item{font-size:13px;padding:5px 0;border-bottom:1px solid #1c2b4b;color:#c7d3ea}
#toast{position:fixed;left:50%;top:18%;transform:translateX(-50%);background:#000c;padding:10px 18px;border-radius:20px;font-size:14px;opacity:0;transition:.2s;pointer-events:none}
</style></head><body>
<h1>鲸歌 KTV<small>扫码点歌</small></h1>
<form id="f"><input id="kw" placeholder="搜歌名 / 歌手 / 拼音" autocomplete="off"><button>搜索</button></form>
<div id="list"></div>
<div id="q"><div class="hd"><span id="now">未在演唱</span><button id="skip">切歌</button><button id="audio">原/伴</button></div><div id="ql"></div></div>
<div id="toast"></div>
<script>
const $=s=>document.querySelector(s);let tid;
function toast(m){const t=$('#toast');t.textContent=m;t.style.opacity=1;clearTimeout(tid);tid=setTimeout(()=>t.style.opacity=0,1600)}
async function loadSongs(q){const r=await fetch('/api/search?q='+encodeURIComponent(q||''));const d=await r.json();$('#list').innerHTML='';
 (d.songs||[]).forEach(s=>{const el=document.createElement('div');el.className='song';el.innerHTML='<div class="t"><b></b><span></span></div><button>点歌</button>';
 el.querySelector('b').textContent=s.title;el.querySelector('span').textContent=(s.singer||'未知歌手')+(s.lang?' · '+s.lang:'');
 el.querySelector('button').onclick=async()=>{const x=await (await fetch('/api/enqueue?musicno='+encodeURIComponent(s.musicno))).json();toast(x.message||x.error||'已处理');loadQueue()};
 $('#list').appendChild(el)})}
async function loadQueue(){const d=await (await fetch('/api/queue')).json();
 $('#now').textContent=d.current?('正在唱：'+d.current):'未在演唱';$('#ql').innerHTML='';
 (d.queue||[]).forEach((s,i)=>{const el=document.createElement('div');el.className='item';el.textContent=(i+1)+'. '+s.title+' - '+(s.singer||'');$('#ql').appendChild(el)})}
$('#f').onsubmit=e=>{e.preventDefault();loadSongs($('#kw').value.trim())};
$('#skip').onclick=()=>fetch('/api/skip').then(loadQueue);
$('#audio').onclick=()=>fetch('/api/audio').then(loadQueue);
loadSongs('');loadQueue();setInterval(loadQueue,2500);
</script></body></html>
""".trimIndent()
}