package com.whalebeat.tv

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃日志：未捕获异常发生时把设备信息 + 完整堆栈写到
 * `getExternalFilesDir("crash")` 下（免存储权限），同时把上一份 handler 接着调，
 * 保证系统原有的崩溃流程（弹窗 / 进程被杀）不受影响。
 *
 * 设置页「崩溃日志」一行可以查看最近一次崩溃、翻看历史、整体清空。
 */
object CrashLogger {

    private const val DIR = "crash"
    private const val KEEP = 10
    private const val HEAD_CHARS = 1200
    private const val MAX_CHARS = 64_000

    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
    private val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.CHINA)

    private fun dir(context: Context): File {
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        return File(root, DIR).apply { mkdirs() }
    }

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    /** 崩溃日志列表，新的在前。 */
    fun logs(context: Context): List<File> =
        dir(context).listFiles()
            ?.filter { it.isFile && it.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val now = Date()
        val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val version = runCatching {
            val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else pkg.versionCode.toLong()
            "${pkg.versionName} ($code)"
        }.getOrDefault("?")
        val head = buildString {
            appendLine("=== WhaleBeat 崩溃日志 ===")
            appendLine("时间    : ${stamp.format(now)}")
            appendLine("应用    : ${context.packageName}  v$version")
            appendLine("设备    : ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("系统    : Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("线程    : ${thread.name}")
            appendLine("异常    : ${error.javaClass.name}: ${error.message.orEmpty()}")
            appendLine("------------------------------")
        }
        val body = (head + stack).let { if (it.length > MAX_CHARS) it.take(MAX_CHARS) + "\n…(已截断)" else it }
        val file = File(dir(context), "crash_${fileStamp.format(now)}.log")
        file.writeText(body)
        // 只留最近 KEEP 份
        logs(context).drop(KEEP).forEach { runCatching { it.delete() } }
    }

    /** 展示用：时间 + 异常摘要。 */
    fun summarize(file: File): String {
        val text = runCatching { file.readText() }.getOrDefault("")
        val time = Regex("时间\\s*:\\s*(.+)").find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val error = Regex("异常\\s*:\\s*(.+)").find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        return listOf(time, error).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { file.name }
    }

    /** 日志正文（最多读前 64k 字符，避免设置页卡死）。 */
    fun readText(file: File): String =
        runCatching { file.readText() }.getOrDefault("(读取失败)").let {
            if (it.length > HEAD_CHARS * 40) it.take(HEAD_CHARS * 40) + "\n…(仅显示前部，完整内容见文件)\n${file.absolutePath}" else it
        }
}
