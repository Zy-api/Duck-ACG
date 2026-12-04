package com.duck.acg.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

// 追番更新的后台定时检查（每 6 小时一次）。
//
// ## 为什么需要 WorkManager 而不是只靠「启动时检查」
// 启动检查只在用户主动打开 App 时生效 —— 一个几天没开 App 的用户，
// 恰恰是最需要「更新了」提醒的人。WorkManager 由系统调度，进程被杀也会按时唤醒，
// 这是它相对协程/Handler 的唯一价值。
//
// ## 为什么要挂 CONNECTED 约束
// 检查本质是几次网络请求，没有网时跑一遍纯属浪费电；挂上约束后
// 系统会在有网时再唤醒，不需要自己做网络判断和重试。
class AnimeUpdateWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repo = AppRepository(applicationContext)
        // 用户关掉了提醒：直接成功退出。不 return failure ——
        // 这不是错误，是「按用户意愿什么都没做」，失败会让 WorkManager
        // 按退避策略反复重试这个注定不做事的任务。
        val settings = runCatching { repo.settings.first() }.getOrNull()
        if (settings?.animeUpdateNotify != true) return Result.success()

        val updated = runCatching { AnimeUpdateChecker.checkAll(applicationContext) }
            .getOrDefault(emptyList())
        if (updated.isNotEmpty()) {
            runCatching { AnimeNotifier.notifyUpdates(applicationContext, updated) }
        }
        // 任何异常都吞掉并返回 success：追番提醒是锦上添花的功能，
        // 让它在后台不断重试（消耗电量与流量）比漏掉一次检查更糟。
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "anime_update_periodic"

        // 检查间隔。6 小时对周更番剧足够及时，又不会太费电。
        private const val INTERVAL_HOURS = 6L

        // 入队周期任务。[ExistingPeriodicWorkPolicy.KEEP] 保证重复调用不会
        // 重置周期（否则每次开 App 都 enqueue，间隔被无限推迟，实际永远不触发）。
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<AnimeUpdateWorker>(
                INTERVAL_HOURS, TimeUnit.HOURS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }

        // 用户关掉提醒：取消周期任务，别让它白跑。
        fun cancel(context: Context) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
        }
    }
}
