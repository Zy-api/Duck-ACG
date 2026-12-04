package com.duck.acg.player

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 崩溃日志落盘。
//
// 之前用户反馈「播着播着闪退」时，只能靠猜（改一版让他再试），
// 没有堆栈就很难定位。这里挂一个全局未捕获异常处理器，把堆栈写到
// 应用私有目录：
//
// Android/data/com.duck.acg/files/crash.log
//
// 用户用系统「文件管理」进 Android/data/com.duck.acg/files/ 就能把
// crash.log 发出来，按栈定位比盲改快得多。
//
// 只记录，不吞异常：写完后仍然交回系统原处理器，App 该崩还是崩。
object CrashLogger {

    private const val TAG = "CrashLogger"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { write(app, thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun write(context: Context, thread: Thread, throwable: Throwable) {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val file = File(dir, "crash.log")
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        val text = buildString {
            appendLine("===== $time =====")
            appendLine("thread: ${thread.name}")
            appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine(Log.getStackTraceString(throwable))
            appendLine()
        }
        // 只保留最近一次崩溃，避免文件越滚越大
        runCatching { file.writeText(text) }
        // 同步追加进运行日志文件：崩溃日志页（关于我们 → 运行日志）直接
        // 展示这段堆栈。外部私有目录的 crash.log 在 Android 11+ 用户摸不到，
        // 放进应用内日志页用户截图就能把崩溃原因发回来。
        com.duck.acg.data.AppLog.crashSync(text)
        Log.e(TAG, text)
    }
}
