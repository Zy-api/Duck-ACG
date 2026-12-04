package com.duck.acg.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

// 简易运行日志（）。
//
// 背景：播放页原来把「正在解析 xxx」「解析失败：…」直接写在画面上，
// 用户看着乱。改成只写进这里，出错时去「关于我们 → 运行日志」查。
//
// 设计取舍：
// - 纯内存环形缓冲（最多 [MAX_LINES] 条）+ 一个落盘 txt，
// 不引第三方库、不做 logcat 抓取（权限/机型差异太大）。
// - 写盘用追加模式，文件过大（> [MAX_FILE_BYTES]）自动截断重写，
// 避免长年累积成几十 MB。
// - 所有写入都在 IO 线程外包一层 try/catch：日志本身绝不能把播放搞崩。
object AppLog {

    private const val MAX_LINES = 2000
    private const val MAX_FILE_BYTES = 1024 * 1024   // 1MB

    private val buffer = ConcurrentLinkedQueue<String>()

    // SimpleDateFormat 不是线程安全的：日志会被主线程（首帧回调）、
    // IO 预载线程、WS 回调同时写入，共用同一个实例时 format() 会偶发抛
    // ArrayIndexOutOfBoundsException —— 未捕获 → 整个进程闪退。
    // 这就是「出画面没多久就闪退」的直接原因：那一瞬间日志最密集。
    // 改成每线程一个实例，并且格式化本身也包在 runCatching 里双保险。
    private val fmt = ThreadLocal.withInitial {
        SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault())
    }

    // 落盘改为单线程异步：原实现每条日志都在调用线程同步 appendText，
    // 首帧回调在主线程写盘会卡 UI（观感就是「出画面时卡死」）。
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "duck-applog").apply { isDaemon = true }
    }

    @Volatile private var file: File? = null

    // crash.log 路径（外部私有目录），clear() 时一并删掉，弹窗里的崩溃区才会真正消失。
    @Volatile private var crashFile: File? = null

    @Volatile private var initialized = false

    // 在 Application 启动时调用一次；重复调用无害。
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        runCatching {
            val app = context.applicationContext
            val dir = File(app.filesDir, "logs")
            if (!dir.exists()) dir.mkdirs()
            val f = File(dir, "duck_runtime.log")
            // 上次遗留的超大文件先清掉
            if (f.exists() && f.length() > MAX_FILE_BYTES) f.delete()
            file = f
            crashFile = File(app.getExternalFilesDir(null) ?: app.filesDir, "crash.log")
            // 启动分隔线
            append("info", "App", "---- 应用启动 v${appVersion(context)} ----")
        }
    }

    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    // 记录一条日志。tag 建议用 "播放" / "解析" / "片源" 这类短词。
    fun i(tag: String, msg: String) = append("info", tag, msg)

    fun w(tag: String, msg: String) = append("warn", tag, msg)

    fun e(tag: String, msg: String, tr: Throwable? = null) =
        append("error", tag, if (tr == null) msg else "$msg | ${tr.javaClass.simpleName}: ${tr.message}")

    private fun append(level: String, tag: String, msg: String) {
        // 格式化失败（极端的线程竞争/非法字符）就丢掉这一条，绝不让日志把 App 弄崩。
        val line = runCatching {
            "${fmt.get()!!.format(Date())} [$level] [$tag] $msg"
        }.getOrNull() ?: return
        // 环形缓冲：超量就丢最旧的
        buffer.add(line)
        while (buffer.size > MAX_LINES) buffer.poll()
        // 落盘（异步单线程 + 失败静默）
        val f = file ?: return
        runCatching {
            writer.execute {
                runCatching {
                    if (f.exists() && f.length() > MAX_FILE_BYTES) f.delete()
                    f.appendText(line + "\n")
                }
            }
        }
    }

    // 内存里最近的日志（新的在最后）。
    fun recent(limit: Int = 500): List<String> = buffer.toList().takeLast(limit)

    // 从磁盘日志文件读最后 N 条。
    //
    // 用途：进程闪退后内存缓冲全丢，重启后「运行日志」页只看内存会显示
    // 「暂无日志」，上一个进程临死前的记录（往往就是排查线索）全没了。
    // 读磁盘尾部把上一个进程的最后日志捞回来。读失败静默返回空表。
    fun recentFromDisk(limit: Int = 60): List<String> = runCatching {
        val f = file ?: return@runCatching emptyList()
        if (!f.exists()) emptyList() else f.readLines().takeLast(limit)
    }.getOrDefault(emptyList())

    // 崩溃现场同步落盘。
    //
    // 由 [com.duck.acg.player.CrashLogger] 在未捕获异常处理器里调用：
    // 此时进程马上要死，常规的异步单线程 executor 来不及执行，
    // 必须在当前线程直接 appendText，抢在进程死亡前把堆栈写进文件。
    fun crashSync(msg: String) {
        val f = file ?: return
        runCatching {
            if (f.exists() && f.length() > MAX_FILE_BYTES) f.delete()
            f.appendText(msg.trimEnd() + "\n")
        }
    }

    // 导出为 txt：写到应用外部私有目录（Android/data/…/files/），返回文件。
    // 调用方负责提示用户路径，或用系统分享面板发出去。
    fun exportTxt(context: Context, limit: Int = 2000): File? = runCatching {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "logs")
        if (!dir.exists()) dir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val out = File(dir, "duck_log_$stamp.txt")
        val head = buildString {
            appendLine("Duck 动漫 运行日志")
            appendLine("版本: ${appVersion(context)}")
            appendLine("导出时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
            appendLine("共 ${buffer.size} 条（最多导出 $limit 条）")
            appendLine("----------------------------------------")
        }
        // 崩溃堆栈一并导出：CrashLogger 把未捕获异常写到外部私有目录的
        // crash.log，但那个目录在 Android 11+ 用户摸不到，导出 TXT 是唯一
        // 能把崩溃原因带出来的通道。不合并进来，用户发的日志永远看不到
        // 闪退记录（这正是「点封面闪退」排查卡住的直接原因）。
        val crash = runCatching {
            val cf = File(context.getExternalFilesDir(null) ?: context.filesDir, "crash.log")
            if (cf.exists() && cf.length() > 0) cf.readText() else null
        }.getOrNull()
        val body = buildString {
            append(head)
            if (crash != null) {
                appendLine("======== 最近一次崩溃（crash.log）========")
                appendLine(crash.trimEnd())
                appendLine("========================================")
            }
            appendLine(recent(limit).joinToString("\n"))
        }
        out.writeText(body)
        AppLog.i("日志", "导出成功：${out.absolutePath}")
        out
    }.getOrNull()

    fun clear() {
        buffer.clear()
        runCatching { file?.delete() }
        runCatching { crashFile?.delete() }
    }
}
