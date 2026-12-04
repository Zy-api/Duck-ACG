package com.duck.acg.data

import android.content.Context

// 激励视频奖励：看一条激励视频领 30 分钟会员体验时长。
//
// 设计要点：
// - 纯本地发放，不经过服务器（体验时长是营销手段，不涉及账号权益，
// 正式会员仍以 Worker /verify 为准，两者互不覆盖）
// - [isActive] 为 true 时 [MemberShip.isActive] 一并返回 true，
// 即会员功能（高清画质/下载加速等）在体验时长内全部放开
// - 每日上限 [DAILY_LIMIT] 次，防刷；次数按自然日（yyyyMMdd）清零
// - 多次领取时长累加（在当前到期时间基础上续期，不覆盖）
//
// SharedPreferences "rh_ad_reward"：
// expires  体验时长到期时间戳（0 = 无）
// day      计数所属自然日（yyyyMMdd）
// count    当日已领取次数
object AdReward {

    private const val PREFS = "rh_ad_reward"
    private const val KEY_EXPIRES = "expires"
    private const val KEY_DAY = "day"
    private const val KEY_COUNT = "count"

    // 每条激励视频奖励的体验时长（分钟）
    const val REWARD_MINUTES = 30

    // 每日最多领取次数
    const val DAILY_LIMIT = 5

    // 内存缓存：避免 isActive 被 UI 高频调用时反复读盘
    @Volatile
    private var cachedExpires: Long = -1L

    // 全局应用上下文（Application.onCreate 时初始化一次）。
    // 供 [isActive] 无参版本使用 —— [MemberShip.isActive] 没有 ctx 参数，
    // 但必须能读到体验时长状态。
    @Volatile
    private var appCtx: Context? = null

    // Application.onCreate 调一次
    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        cachedExpires = -1L // 强制下次读盘
    }

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun today(): String {
        val c = java.util.Calendar.getInstance()
        return "%04d%02d%02d".format(
            c.get(java.util.Calendar.YEAR),
            c.get(java.util.Calendar.MONTH) + 1,
            c.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }

    // 体验时长到期时间戳；0 = 当前无体验时长
    fun expiresAt(ctx: Context): Long {
        if (cachedExpires >= 0) return cachedExpires
        val v = prefs(ctx).getLong(KEY_EXPIRES, 0L)
        cachedExpires = v
        return v
    }

    // 当前是否处于体验时长内（无参版：用全局上下文，供 MemberShip.isActive 调用）
    fun isActive(): Boolean {
        val ctx = appCtx ?: return false
        return expiresAt(ctx) > System.currentTimeMillis()
    }

    // 体验时长到期时间戳（无参版：用全局上下文，供 MemberShip.effectiveExpiresAt 调用）
    fun expiresAt(): Long {
        val ctx = appCtx ?: return 0L
        return expiresAt(ctx)
    }

    // 当前是否处于体验时长内
    fun isActive(ctx: Context): Boolean = expiresAt(ctx) > System.currentTimeMillis()

    // 剩余体验分钟数（过期返回 0）
    fun remainingMinutes(ctx: Context): Int {
        val left = expiresAt(ctx) - System.currentTimeMillis()
        if (left <= 0) return 0
        return ((left + 59_999L) / 60_000L).toInt() // 向上取整，剩 1 秒也显示 1 分钟
    }

    // 今日已领取次数（跨天自动清零，只读不改盘）
    fun todayCount(ctx: Context): Int {
        val p = prefs(ctx)
        return if (p.getString(KEY_DAY, "") == today()) p.getInt(KEY_COUNT, 0) else 0
    }

    // 今日是否还能领取
    fun canWatchToday(ctx: Context): Boolean = todayCount(ctx) < DAILY_LIMIT

    // 发放奖励：在当前到期时间基础上续 [REWARD_MINUTES] 分钟
    // （已过期的从当前时刻起算），并记录一次当日领取。
    //
    // @return 新的到期时间戳
    fun grant(ctx: Context): Long {
        val now = System.currentTimeMillis()
        val base = maxOf(now, expiresAt(ctx))
        val newExpires = base + REWARD_MINUTES * 60_000L
        val day = today()
        val p = prefs(ctx)
        val count = if (p.getString(KEY_DAY, "") == day) p.getInt(KEY_COUNT, 0) else 0
        p.edit()
            .putLong(KEY_EXPIRES, newExpires)
            .putString(KEY_DAY, day)
            .putInt(KEY_COUNT, count + 1)
            .apply()
        cachedExpires = newExpires
        return newExpires
    }

    // 清除本地体验时长（调试/退出登录场景预留）
    fun clear(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        cachedExpires = 0L
    }
}
