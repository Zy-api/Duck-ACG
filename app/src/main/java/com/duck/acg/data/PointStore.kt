package com.duck.acg.data

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 积分 / 成长值 / 签到 / 兑换 本地存储。
//
// 数据全部存在 SharedPreferences "rh_points"，与账号无关（本地激励）。
//
// points        积分（签到 / 兑换消耗）
// growthDays    成长值（累计有效签到天数；每签一天进度 +5%，每 20 天升一级 V0/V1/V2…）
// streakDays    连续签到天数（1~7，断签归零）
// lastCheckIn   上次签到日期 yyyy-MM-dd
//
// 签到规则：第 1~3 天每天 50 积分，第 4~7 天每天 100 积分；第 7 天后再签
// 重置为第 1 天（即每 7 天一个循环）。
//
// 成长值规则（3.5.63 起）：每成功签到一天，距下一级进度 +5%（即累计签到天数 ×5%）。
// 每 20 天升一级：V0(0-19天) → V1(20-39天) → V2(40-59天) → …。
// 升级老版本做过一次性自动迁移：旧 growthValue（≈天数 / 或 3.5.62 复利值）反推成累计天数。
//
// 兑换规则：
// 500  积分 = VIP  1 天
// 1000 积分 = SVIP 1 天
// 5000 积分 = VIP  30 天
// 10000 积分 = SVIP 30 天
//
// 兑换直接调 [MemberShip.adoptFromAuth] 写入本地会员状态（不请求服务器，
// 重新登录/校验后会被真实账号状态覆盖，属于本地体验型权益）。
object PointStore {

    private const val PREFS = "rh_points"
    private const val KEY_POINTS = "points"
    private const val KEY_GROWTH = "growthValue"      // 旧字段，仅用于升级迁移
    private const val KEY_GROWTH_DAYS = "growthDays"  // 3.5.63 起：累计有效签到天数
    private const val KEY_STREAK = "streakDays"
    private const val KEY_LAST = "lastCheckIn"
    // 本机数据最后一次变更时间（云同步按「谁更新用谁」合并积分）
    private const val KEY_UPDATED = "updatedAt"

    // UI 可观察版本号：积分 / 成长值 / 签到 变化时 +1
    val stateVersion = mutableStateOf(0)

    @Volatile private var points: Int = 0
    @Volatile private var growthDays: Int = 0   // 累计有效签到天数（断签不清零，只增）
    @Volatile private var streakDays: Int = 0
    @Volatile private var lastCheckIn: String = ""
    @Volatile private var updatedAt: Long = 0L

    private lateinit var appContext: Context

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
        val p = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        points = p.getInt(KEY_POINTS, 0)
        streakDays = p.getInt(KEY_STREAK, 0)
        lastCheckIn = p.getString(KEY_LAST, "") ?: ""
        updatedAt = p.getLong(KEY_UPDATED, 0L)
        // 自动切换：老版本把成长值存成 growthValue，升级后用 growthDays（累计签到天数）
        // 驱动「每天 +5%」进度，这里做一次迁移，老用户无需手动操作。
        growthDays = p.getInt(KEY_GROWTH_DAYS, -1)
        if (growthDays < 0) {
            growthDays = migrateGrowthDays(Double.fromBits(p.getLong(KEY_GROWTH, 0L)))
            p.edit().putInt(KEY_GROWTH_DAYS, growthDays).apply()
        }
    }

    // 从旧版 growthValue 迁移成累计签到天数。
    private fun migrateGrowthDays(legacy: Double): Int {
        return when {
            legacy <= 0.0 -> 0
            legacy < 100.0 -> legacy.toInt().coerceAtLeast(0)   // 旧 +1 模式：growthValue≈签到天数
            else -> {                                   // 3.5.62 复利模式：反推天数
                var d = 1
                var v = 100.0
                while (v < legacy && d < 10000) {
                    d++
                    v = kotlin.math.ceil(v * 1.05)
                }
                d
            }
        }
    }

    private fun persist() {
        updatedAt = System.currentTimeMillis()
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putInt(KEY_POINTS, points)
            putInt(KEY_GROWTH_DAYS, growthDays)
            putInt(KEY_STREAK, streakDays)
            putString(KEY_LAST, lastCheckIn)
            putLong(KEY_UPDATED, updatedAt)
            apply()
        }
        stateVersion.value = stateVersion.value + 1
    }

    private fun todayStr(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    private fun yesterdayStr(): String {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(cal.time)
    }

    fun getPoints(): Int = points
    // 成长值（累计签到天数）
    fun getGrowth(): Double = growthDays.toDouble()

    // 直接增加积分（邀请奖励等场景），并触发 UI 刷新。
    fun addPoints(n: Int) {
        if (n <= 0) return
        points += n
        persist()
        pushToServer()
    }

    // ── 账号云同步（积分 / 成长值 / 签到）──────────────────
    // 本地存储是「按安装」的，两台设备/两个 App 各存各的 → 成长值对不上。
    // 这里通过 SyncApi 的 /sync/upload|download（KV: sync:{email}:points）
    // 把同一账号的数据对齐：各字段取较大值合并（成长值只增不减）。
    private val pushScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // 服务端同步用的数据快照。
    fun snapshotJson(): String = JSONObject().apply {
        put("points", points)
        put("growthDays", growthDays)
        put("streakDays", streakDays)
        put("lastCheckIn", lastCheckIn)
        put("updatedAt", updatedAt)
    }.toString()

    // 合并服务端快照。
    // - 成长值只增不减 → 取两者较大值
    // - 积分 / 签到进度按「谁更新用谁」（updatedAt 较大者胜），
    // 否则兑换扣掉的积分会被另一台设备的旧值"补回来"
    // 返回是否发生变化（有变化会持久化并刷新 UI）。
    fun mergeFromJson(data: String): Boolean {
        if (!::appContext.isInitialized) return false
        val j = runCatching { JSONObject(data) }.getOrNull() ?: return false
        val remoteUpdated = j.optLong("updatedAt", 0L)
        val takeRemote = remoteUpdated > updatedAt
        val newGrowth = maxOf(growthDays, j.optInt("growthDays", 0))
        val newPoints = if (takeRemote) j.optInt("points", 0) else points
        val newStreak = if (takeRemote) j.optInt("streakDays", 0) else streakDays
        val newLast = if (takeRemote) j.optString("lastCheckIn", "") else lastCheckIn
        val changed = newPoints != points || newGrowth != growthDays ||
            newStreak != streakDays || newLast != lastCheckIn
        if (!changed) return false
        points = newPoints
        growthDays = newGrowth
        streakDays = newStreak
        lastCheckIn = newLast
        persist()
        return true
    }

    // 后台把本机数据推到服务端（未初始化 / 未登录时静默跳过）。
    private fun pushToServer() {
        if (!::appContext.isInitialized) return
        val ctx = appContext
        pushScope.launch { runCatching { SyncManager.pushPoints(ctx) } }
    }
    fun getStreakDays(): Int = streakDays
    fun getLastCheckIn(): String = lastCheckIn

    // 今天是否已签到
    fun canCheckInToday(): Boolean = lastCheckIn != todayStr()

    // 当前签到循环里的第几天（1~7）。
    // 断签（lastCheckIn 不是昨天也不是今天）→ 1。
    // 今天已签 → 当前天 = streakDays 对应的天；
    // 今天没签但昨天签了 → 当前天 = 下一天（streakDays+1）。
    fun currentCheckInDay(): Int {
        if (lastCheckIn != todayStr() && lastCheckIn != yesterdayStr()) return 1
        return if (lastCheckIn == todayStr()) {
            // 今天已签到
            ((streakDays - 1) % 7) + 1
        } else {
            // 昨天签了，今天还没签
            (streakDays % 7) + 1
        }
    }

    // 执行签到。返回今日获得的积分；若已签到返回 0。
    // 同时累计签到天数 +1（成长值进度每签一天 +5%）。
    fun checkIn(): Int {
        if (!canCheckInToday()) return 0
        val today = todayStr()
        // 断签归零（仅影响连续天数与积分循环，不影响成长值累计）
        if (lastCheckIn != yesterdayStr()) streakDays = 0
        streakDays += 1
        val dayInCycle = ((streakDays - 1) % 7) + 1
        val earned = if (dayInCycle <= 3) 50 else 100
        points += earned
        // 成长值：累计有效签到天数 +1（每 20 天升一级，每天 +5% 进度）
        growthDays += 1
        lastCheckIn = today
        persist()
        pushToServer()
        return earned
    }

    // ── 成长值等级（3.5.63：累计签到天数驱动，每天 +5%）──
    // 每 20 天升一级：V0(0-19) → V1(20-39) → V2(40-59) → …
    private const val DAYS_PER_LEVEL = 20

    fun growthLevel(): Int = growthDays / DAYS_PER_LEVEL

    // 距下一级进度 0~1；每签一天 +5%（= 当天在等级内天数 / 20）。
    fun growthProgress(): Float {
        val within = growthDays % DAYS_PER_LEVEL
        return (within.toFloat() / DAYS_PER_LEVEL).coerceIn(0f, 1f)
    }

    fun growthPercentText(): String {
        val remain = (100 - (growthProgress() * 100).toInt()).coerceIn(0, 100)
        return "${remain}%"
    }

    // ── 积分兑换 ────────────────────────────────────────────
    data class ExchangeOption(
        val tier: MemberTier,
        val days: Int,
        val cost: Int,
        val label: String
    )

    val exchangeOptions: List<ExchangeOption> = listOf(
        ExchangeOption(MemberTier.VIP, 1, 500, "VIP 会员 1 天"),
        ExchangeOption(MemberTier.SVIP, 1, 1000, "SVIP 会员 1 天"),
        ExchangeOption(MemberTier.VIP, 30, 5000, "VIP 会员 30 天"),
        ExchangeOption(MemberTier.SVIP, 30, 10000, "SVIP 会员 30 天")
    )

    // 兑换会员。成功返回 true（已扣积分 + 写入本地会员状态）。
    // 与已有会员时长叠加：取 max(现在的到期时间, 兑换后到期时间)。
    fun exchange(option: ExchangeOption): Boolean {
        if (points < option.cost) return false
        points -= option.cost
        val now = System.currentTimeMillis()
        val currentExp = MemberShip.effectiveExpiresAt()
        val base = if (currentExp > now) currentExp else now
        val newExp = base + option.days * 24L * 60 * 60 * 1000
        MemberShip.grantLocalMember(option.tier, newExp)
        persist()
        pushToServer()
        return true
    }
}
