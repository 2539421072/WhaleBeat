package com.whalebeat.tv.api

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 设置页「扫码上传主题背景」用的临时局域网服务：只在弹窗打开时监听，
 * 手机扫码进网页选一张图，POST /upload 把原始字节发上来，直接存成应用内背景图。
 */
object ThemeUploadServer {
    const val FILE_NAME = "theme_bg.img"
    private const val TAG = "ThemeUpload"
    private const val DEFAULT_PORT = 8790
    private const val MAX_BYTES = 30 * 1024 * 1024

    @Volatile private var context: Context? = null
    @Volatile private var onUploaded: ((String) -> Unit)? = null
    @Volatile private var port = DEFAULT_PORT
    @Volatile private var binder: ServerSocket? = null
    @Volatile private var generation = 0
    private val started = AtomicBoolean(false)
    private val worker = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())

    fun backgroundFile(ctx: Context): File = File(ctx.applicationContext.filesDir, FILE_NAME)

    fun start(ctx: Context, callback: (String) -> Unit): String {
        context = ctx.applicationContext
        onUploaded = callback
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
        onUploaded = null
    }

    fun url(): String = "http://${KtvRemoteServer.localIp()}:$port"

    private fun acceptLoop(gen: Int) {
        fun alive() = started.get() && gen == generation
        var server: ServerSocket? = null
        var last: Exception? = null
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
                s.soTimeout = 30_000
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
                    if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
                val path = target.substringBefore('?')
                if (method == "GET" && (path == "/" || path == "/index.html")) {
                    respond(s, "text/html; charset=utf-8", PAGE.toByteArray(Charsets.UTF_8))
                    return
                }
                if (method == "POST" && path == "/upload") {
                    val len = headers["content-length"]?.toIntOrNull() ?: return respond(
                        s, "application/json", JSONObject().put("ok", false).put("error", "缺少文件内容").toString().toByteArray()
                    )
                    if (len <= 0 || len > MAX_BYTES) return respond(
                        s, "application/json", JSONObject().put("ok", false).put("error", "图片太大（上限 30MB）").toString().toByteArray()
                    )
                    val bytes = ByteArray(len)
                    var read = 0
                    while (read < len) {
                        val n = input.read(bytes, read, len - read)
                        if (n < 0) break
                        read += n
                    }
                    if (!looksLikeImage(bytes, read)) return respond(
                        s, "application/json", JSONObject().put("ok", false).put("error", "只支持 JPG / PNG / WebP / GIF 图片").toString().toByteArray()
                    )
                    val ctx = context
                    if (ctx == null) return respond(
                        s, "application/json", JSONObject().put("ok", false).put("error", "应用未就绪").toString().toByteArray()
                    )
                    val file = backgroundFile(ctx)
                    file.outputStream().use { it.write(bytes, 0, read) }
                    val pathStr = file.absolutePath
                    main.post { onUploaded?.invoke(pathStr) }
                    respond(s, "application/json", JSONObject().put("ok", true).toString().toByteArray())
                    return
                }
                respond(s, "text/plain; charset=utf-8", "not found".toByteArray())
            }
        } catch (e: Exception) {
            Log.e(TAG, "request error: ${e.message}")
        }
    }

    private fun looksLikeImage(b: ByteArray, len: Int): Boolean {
        if (len < 12) return false
        val jpg = (b[0].toInt() and 0xff) == 0xFF && (b[1].toInt() and 0xff) == 0xD8
        val png = (b[0].toInt() and 0xff) == 0x89 && b[1] == 0x50.toByte() && b[2] == 0x4E.toByte() && b[3] == 0x47.toByte()
        val gif = b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte()
        val webp = b[0] == 'R'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte() && b[3] == 'F'.code.toByte()
        return jpg || png || gif || webp
    }

    private fun respond(socket: Socket, contentType: String, body: ByteArray) {
        val header = "HTTP/1.1 200 OK\r\nContent-Type: $contentType\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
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

    private val PAGE: String = """
<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>上传鲸歌主题背景</title>
<style>
body{margin:0;background:#0b1224;color:#f2f6ff;font-family:-apple-system,BlinkMacSystemFont,"PingFang SC",sans-serif;padding:24px 18px}
h1{font-size:20px;margin:0 0 6px}p{color:#93a4c4;font-size:13px;line-height:1.6;margin:0 0 18px}
.pick{display:block;border:2px dashed #36507f;border-radius:18px;padding:28px 16px;text-align:center;color:#93a4c4;font-size:15px;margin-bottom:16px}
.pick img{max-width:100%;max-height:42vh;border-radius:12px;display:none;margin-top:10px}
input[type=file]{display:none}
button{width:100%;height:50px;border:0;border-radius:16px;background:linear-gradient(135deg,#4fe3ff,#4c7dff);color:#04101f;font-size:16px;font-weight:800}
button:disabled{opacity:.5}#m{margin-top:14px;text-align:center;font-size:14px}
</style></head><body>
<h1>鲸歌 · 更换主题背景</h1>
<p>从手机相册选一张图片上传，电视上的主页背景会立刻更换。建议横图（16:9）。</p>
<label class="pick" for="f">点击选择图片<div id="name"></div><img id="preview"></label>
<input id="f" type="file" accept="image/*">
<button id="go" disabled>上传到电视</button>
<div id="m"></div>
<script>
const f=document.querySelector('#f'),go=document.querySelector('#go'),m=document.querySelector('#m');
let file=null;
f.onchange=()=>{file=f.files[0];if(!file){go.disabled=true;return}document.querySelector('#name').textContent=file.name+' ('+(file.size/1024/1024).toFixed(1)+'MB)';
 const img=document.querySelector('#preview');img.style.display='block';img.src=URL.createObjectURL(file);go.disabled=false;m.textContent=''};
go.onclick=async()=>{if(!file)return;go.disabled=true;m.textContent='正在上传…';
 try{const r=await fetch('/upload',{method:'POST',body:file,headers:{'Content-Type':file.type||'application/octet-stream'}});const d=await r.json();
 if(d.ok){m.style.color='#4fe3ff';m.textContent='上传成功，回电视看看新背景吧！'}else{m.style.color='#ff7a90';m.textContent=d.error||'上传失败';go.disabled=false}}
 catch(e){m.style.color='#ff7a90';m.textContent='上传失败：'+e;go.disabled=false}};
</script></body></html>
""".trimIndent()
}