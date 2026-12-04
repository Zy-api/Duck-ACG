package com.duck.acg.data

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.duck.acg.data.kazumi.KazumiRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// 会员系统客户端（账号绑定版）
//
// 数据流：App → HTTPS POST → Worker → KV MEMBER_CODES
//
// 绑定方式：激活码绑"账号"（即登录邮箱），不再绑设备。
// - activate(ctx, code)：用当前登录的 email 作为 username 提交给 Worker
// - verify(ctx)：同样传 username 校验
// - 卸载重装/恢复出厂：重新登录账号即可，会员跟着账号走
//
// 本地缓存（SharedPreferences "rh_member"）：
// code          激活码
// username      绑定的账号（= 邮箱）
// expiresAt     到期时间戳
// lastVerify    上次成功校验时间戳
//
// 降级策略：
// 联网失败时，若 lastVerify 在 7 天内 → 仍视为会员（用缓存）
// 超过 7 天 → 降级为非会员

object MemberShip {

    private const val PREFS = "rh_member"
    private const val KEY_CODE = "code"
    private const val KEY_USERNAME = "username"
    private const val KEY_EXPIRES = "expiresAt"
    private const val KEY_LAST_VERIFY = "lastVerify"
    private const val KEY_TIER = "tier"
    private const val HMAC_SECRET = "rh_hmac_2b9f7e1c4a8d"

    // 最近一次成功开通的档位（VIP / SVIP），独立存储、不清空。
    // 会员到期后主缓存被清（tier 归 NONE），但「曾经开通过」这件事要保留，
    // 用于会员中心把按钮显示成「续费会员」而不是「开通会员」。
    private const val PREFS_HIST = "rh_member_hist"
    private const val KEY_LAST_TIER = "lastTier"

    // 7 天降级阈值
    private const val GRACE_PERIOD_MS = 7L * 24 * 60 * 60 * 1000

    // 单例状态，UI 可直接读
    @Volatile private var initialized = false
    @Volatile private var appContextRef: Context? = null
    @Volatile var active: Boolean = false
        private set
    // 会员档位（NONE / VIP / SVIP）。仅 [active] 为 true 时有意义；
    // 未开通时恒为 NONE。服务端激活码记录带 tier 字段，经 adoptFromAuth /
    // verify / activate 写入；旧版 Worker 不返回 tier 的有效会员按 VIP。
    @Volatile var tier: MemberTier = MemberTier.NONE
        private set
    @Volatile var expiresAt: Long = 0L
        private set
    @Volatile var daysLeft: Int = 0
        private set
    @Volatile var lastError: String = ""
        private set

    // Compose 可观察的会员状态版本号。
    // 任何状态变化（登录/激活/校验/退出/调试切换）都 +1；
    // UI 读一次即可在状态变化时自动重组刷新。
    val stateVersion = mutableStateOf(0)

    // 3.5.12 测试会员中心「自由切换会员状态」的本地调试覆盖。
    // null = 使用真实会员状态（服务器/激活码/体验时长）；
    // 非 null 时优先级最高，[isActive] / [effectiveTier] / 权益判定全部以它为准。
    // 仅本地生效，不影响账号；重新登录或启动校验后恢复真实状态。
    @Volatile var debugTier: MemberTier? = null
        private set

    // 调试覆盖的模拟到期时间（VIP/SVIP = now+30天；体验 = now+30分钟）
    @Volatile var debugExpiresAt: Long = 0L
        private set

    // 调试覆盖是否按「体验会员」展示（30 分钟体验权益）
    @Volatile var debugTrial: Boolean = false
        private set

    // verify 串行锁：多个页面同时 LaunchedEffect 调 verify 时排队执行，
    // 避免并发请求拿到不同结果导致会员状态在「有效/过期」间来回跳动。
    private val verifyMutex = Mutex()

    // 从登录/auth-verify 响应注入会员状态（权威来源：服务器直接返回）。
    //
    // Worker 在 /auth/login 和 /auth/verify 响应里直接带 memberCode/memberExpires
    // （读 account.memberCode，O(1) 无延迟），App 端登录/启动校验后立即调用本方法
    // 设置会员状态。会员跟账号走，不依赖本地缓存的激活码。
    //
    // - 有 memberCode 且未过期 → 写缓存 + active=true
    // - 有 memberCode 且 memberExpires==0 → 永久会员（2.7.8 新增，UI 显示「永久会员」）
    // - 无 memberCode 或已过期 → 清缓存 + active=false（此账号无会员，
    // 同时清掉上个账号残留的本地缓存）
    //
    // memberTier：服务端返回的档位（"vip"/"svip"）。旧版 Worker
    // 不返回（null）时，有效会员一律按 VIP 处理。
    fun adoptFromAuth(
        ctx: Context,
        email: String,
        memberCode: String?,
        memberExpires: Long?,
        memberTier: String? = null
    ) {
        val app = ctx.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        // 永久会员：Worker 对永久卡返回 memberExpires=0（约定 0 = 永不过期）。
        // 有 memberCode 且 memberExpires==0 → 永久会员；> now → 普通有效会员。
        val permanent = !memberCode.isNullOrBlank() && memberExpires == 0L
        if (!memberCode.isNullOrBlank() && memberExpires != null && (memberExpires == 0L || memberExpires > now)) {
            prefs.edit()
                .putString(KEY_CODE, memberCode)
                .putString(KEY_USERNAME, email)
                .putLong(KEY_EXPIRES, memberExpires)
                .putLong(KEY_LAST_VERIFY, now)
                .putString(KEY_TIER, tierOf(memberTier).name)
                .apply()
            active = true
            tier = tierOf(memberTier)
            rememberTier(app, tier)
            expiresAt = memberExpires
            // 永久会员天数记 0（UI 按 expiresAt==0 显示「永久会员」，不显示天数）
            daysLeft = if (permanent) 0
            else ((memberExpires - now) / (24 * 60 * 60 * 1000)).toInt().coerceAtLeast(0)
            lastError = ""
            bumpState()
        } else {
            // 此账号无有效会员：清掉本地缓存（含上个账号残留）
            prefs.edit().clear().apply()
            active = false
            tier = MemberTier.NONE
            expiresAt = 0
            daysLeft = 0
            lastError = if (memberCode.isNullOrBlank()) "no_member" else "expired"
            bumpState()
        }
    }

    // tier 字符串 → 档位；null/空/无法识别按 SVIP（激活码默认档）。
    private fun tierOf(raw: String?): MemberTier = MemberTier.parse(raw)

    // 积分兑换 / 签到体验等本地权益直接发放会员时长。
    // 不写服务器、不改账号绑定的激活码缓存；只更新内存状态 + 一份本地
    // 缓存（expiresAt / tier），重新登录或启动 verify 后会被真实账号状态覆盖。
    fun grantLocalMember(tier: MemberTier, expiresAt: Long) {
        val app = appContextRef ?: return
        val now = System.currentTimeMillis()
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_EXPIRES, expiresAt)
            .putString(KEY_TIER, tier.name)
            .putLong(KEY_LAST_VERIFY, now)
            .apply()
        active = true
        this.tier = tier
        rememberTier(app, tier)
        this.expiresAt = expiresAt
        daysLeft = ((expiresAt - now) / (24 * 60 * 60 * 1000)).toInt().coerceAtLeast(0)
        lastError = ""
        bumpState()
    }

    // 应用启动时调一次：拉取最新会员状态
    suspend fun init(ctx: Context) {
        if (initialized) return
        initialized = true
        appContextRef = ctx.applicationContext
        // 启动先读本地：有激活记录且没到期 → 直接视为会员，不联网、不等网络
        val app = ctx.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val code = prefs.getString(KEY_CODE, "") ?: ""
        val expires = prefs.getLong(KEY_EXPIRES, 0L)
        val now = System.currentTimeMillis()
        if (code.isNotBlank() && (expires == 0L || expires > now)) {
            active = true
            expiresAt = expires
            // 恢复档位：无法识别（旧数据/手改）按 SVIP（激活码默认档）
            tier = runCatching {
                MemberTier.valueOf(prefs.getString(KEY_TIER, MemberTier.SVIP.name) ?: MemberTier.SVIP.name)
            }.getOrDefault(MemberTier.SVIP)
            rememberTier(app, tier)
            // expires==0 = 永久会员：天数记 0，UI 按 expiresAt==0 显示「永久会员」
            daysLeft = if (expires == 0L) 0
            else ((expires - now) / (24 * 60 * 60 * 1000)).toInt().coerceAtLeast(0)
            bumpState()
        }
        // 后台静默复查（不阻塞启动）：失败/超时什么都不做，
        // 只有服务器明确说"不存在/已过期"才降级
        verify(ctx)
    }

    // 当前是否会员（不联网，只看本地缓存 + 激励视频体验时长 + 调试覆盖）。
    //
    // 激励视频发放的 30 分钟体验时长同样放开全部会员功能，
    // 因此这里把 AdReward 一并纳入：正式会员（服务器/激活码）或
    // 体验时长未过期，都算 active。
    //
    // debugTier 非空（测试切换）时优先级最高。
    fun isActive(): Boolean = debugTier?.let { it != MemberTier.NONE }
        ?: (active || AdReward.isActive())

    // 当前生效档位（权益判定的唯一入口）：
    // - 正式会员（服务器/激活码）→ 服务端档位（VIP / SVIP）
    // - 仅激励视频体验时长生效 → VIP（体验按 VIP 权益，不给 4K/双设备）
    // - 其余 → 无会员
    //
    // debugTier 非空（测试切换）时优先级最高。
    fun effectiveTier(): MemberTier = debugTier
        ?: when {
            active -> tier
            AdReward.isActive() -> MemberTier.VIP
            else -> MemberTier.NONE
        }

    // 当前到期时间戳（0 = 永久有效）。
    // 依次取：调试覆盖 → 正式会员 → 体验时长。
    fun effectiveExpiresAt(): Long = when {
        debugTier != null -> if (debugTier == MemberTier.NONE) 0L else debugExpiresAt
        active -> expiresAt
        AdReward.isActive() -> AdReward.expiresAt()
        else -> 0L
    }

    // 历史上开通过的最高档位（不清除）。
    // 到期后主状态 tier 归 NONE，这里仍能拿到 VIP / SVIP，
    // 用于区分「从未开通」与「已到期需续费」。
    fun lastKnownTier(ctx: Context): MemberTier {
        val raw = ctx.applicationContext
            .getSharedPreferences(PREFS_HIST, Context.MODE_PRIVATE)
            .getString(KEY_LAST_TIER, null)
            .takeIf { !it.isNullOrBlank() }
            ?: return MemberTier.NONE
        return runCatching { MemberTier.valueOf(raw) }.getOrDefault(MemberTier.NONE)
    }

    // 记下成功开通的档位（只升不降，NONE 忽略）。
    private fun rememberTier(ctx: Context, t: MemberTier) {
        if (t == MemberTier.NONE) return
        ctx.applicationContext
            .getSharedPreferences(PREFS_HIST, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_TIER, t.name)
            .apply()
    }

    // 是否按「体验会员」展示（真实激励视频体验，或测试切到体验）。
    fun isTrialNow(): Boolean = debugTier?.let { it != MemberTier.NONE && debugTrial }
        ?: (!active && AdReward.isActive())

    // 剩余天数（含调试覆盖；永久 / 无会员返回 0）。
    fun effectiveDaysLeft(): Int {
        val exp = effectiveExpiresAt()
        if (exp <= 0L) return 0
        val left = exp - System.currentTimeMillis()
        return if (left <= 0L) 0 else (left / (24L * 60 * 60 * 1000)).toInt()
    }

    // 当前调试切换选中的状态（无覆盖时按真实状态回显）。
    fun currentDebugState(): DebugMemberState = debugTier?.let { t ->
        when (t) {
            MemberTier.NONE -> DebugMemberState.NONE
            MemberTier.VIP -> if (debugTrial) DebugMemberState.TRIAL else DebugMemberState.VIP
            MemberTier.SVIP -> DebugMemberState.SVIP
        }
    } ?: when {
        active -> if (tier == MemberTier.SVIP) DebugMemberState.SVIP else DebugMemberState.VIP
        AdReward.isActive() -> DebugMemberState.TRIAL
        else -> DebugMemberState.NONE
    }

    // 3.5.12 测试会员中心「自由切换会员状态」。
    // 只改本地内存状态 + 通知 UI 重组，不写激活码缓存、不请求服务器。
    fun setDebugMemberState(state: DebugMemberState) {
        debugTrial = false
        debugExpiresAt = 0L
        debugTier = when (state) {
            DebugMemberState.NONE -> MemberTier.NONE
            DebugMemberState.TRIAL -> {
                debugTrial = true
                MemberTier.VIP
            }
            DebugMemberState.VIP -> MemberTier.VIP
            DebugMemberState.SVIP -> MemberTier.SVIP
        }
        if (debugTier != null && debugTier != MemberTier.NONE) {
            debugExpiresAt = if (debugTrial) {
                System.currentTimeMillis() + 30L * 60 * 1000
            } else {
                System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000
            }
        }
        bumpState()
    }

    // 状态变化通知：让所有读 [stateVersion] 的 UI 重组
    private fun bumpState() {
        stateVersion.value = stateVersion.value + 1
    }

    // 会员校验：用当前登录账号直接查 Worker，不靠本地缓存的激活码。
    //
    // 核心设计：会员跟账号绑定，登录后用账号（email）调 Worker /verify，
    // Worker 按 username 反查该账号绑定的激活码与有效期。本地缓存仅作为
    // 网络失败时的降级（7 天宽限期），不是主要数据源。
    //
    // - 无登录账号 → 非会员
    // - 联网成功 → 以 Worker 返回为准，并把 code 写回本地缓存
    // - 联网失败 + 缓存 < 7天 → 用缓存
    // - 联网失败 + 缓存 > 7天 → 降级为非会员
    suspend fun verify(ctx: Context) {
        // 串行化：多个页面 LaunchedEffect 同时触发 verify 时排队，
        // 避免并发请求返回不同结果导致 UI 会员状态闪烁
        verifyMutex.withLock { verifyInternal(ctx) }
    }

    private suspend fun verifyInternal(ctx: Context) {
        val app = ctx.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val username = AuthApi.currentEmail(app)
            ?: run {
                active = false; expiresAt = 0; daysLeft = 0; lastError = "no_account"
                bumpState()
                return
            }
        // 用本地缓存的激活码调 /verify（code+username 签名）。
        // 兼容当前部署的 Worker 版本：必须传 code 才能验签。
        // 新版 Worker 支持只传 username，但旧版要求 code+username，
        // 这里统一用 code+username，新旧版都能工作。
        val code = prefs.getString(KEY_CODE, "") ?: ""
        if (code.isBlank()) {
            // 本地无激活码：不发请求，保持当前 active 状态
            // （登录时若 Worker 返回 memberCode 会由 adoptFromAuth 设置）
            return
        }

        try {
            val res = withContext(Dispatchers.IO) {
                post("/verify", mapOf("code" to code, "username" to username))
            }
            val json = JSONObject(res)
            val activeNow = json.optBoolean("active", false)
            if (activeNow) {
                active = true
                // 服务端返回档位；旧版 Worker 不返回 → 默认 SVIP（激活码默认档）
                tier = tierOf(json.optString("tier").takeIf { it.isNotBlank() })
                rememberTier(app, tier)
                expiresAt = json.optLong("expiresAt")
                daysLeft = json.optInt("daysLeft")
                prefs.edit()
                    .putString(KEY_CODE, code)
                    .putString(KEY_USERNAME, username)
                    .putLong(KEY_EXPIRES, expiresAt)
                    .putLong(KEY_LAST_VERIFY, System.currentTimeMillis())
                    .putString(KEY_TIER, tier.name)
                    .apply()
                lastError = ""
                bumpState()
            } else {
                val errCode = json.optString("error", "verify_failed")
                active = false
                tier = MemberTier.NONE
                expiresAt = 0
                daysLeft = 0
                lastError = errCode
                bumpState()
                if (errCode == "no_member" || errCode == "device_mismatch" || errCode == "invalid_code") {
                    prefs.edit().clear().apply()
                }
            }
        } catch (e: Exception) {
            // 联网失败：不覆盖当前 active 状态（保持登录/激活时设置的值），
            // 只在本地缓存明确有未过期会员时补充刷新 expiresAt/daysLeft
            val lastVerify = prefs.getLong(KEY_LAST_VERIFY, 0L)
            val cachedExpires = prefs.getLong(KEY_EXPIRES, 0L)
            val now = System.currentTimeMillis()
            if (lastVerify > 0 && (now - lastVerify) < GRACE_PERIOD_MS && cachedExpires > now) {
                // 宽限期内有缓存 → 确认为会员（不改变 active，但刷新天数）
                active = true
                expiresAt = cachedExpires
                // 离线宽限期同样恢复档位，避免权益判定掉档（默认 SVIP）
                tier = runCatching {
                    MemberTier.valueOf(prefs.getString(KEY_TIER, MemberTier.SVIP.name) ?: MemberTier.SVIP.name)
                }.getOrDefault(MemberTier.SVIP)
                rememberTier(app, tier)
                daysLeft = ((cachedExpires - now) / (24 * 60 * 60 * 1000)).toInt().coerceAtLeast(0)
                lastError = "offline_grace"
                bumpState()
            }
            // 其余情况：保持 active 不变（不设 false），lastError 标记离线
            else if (!active) {
                lastError = "offline"
            }
        }
    }

    // 激活：调 Worker /activate
    // - 成功：保存 code/username/expiresAt，更新会员状态
    // - 失败：抛 [ActivateException] 带 error code
    suspend fun activate(ctx: Context, code: String): Boolean {
        val app = ctx.applicationContext
        val normalized = code.trim().uppercase()

        // 从 AuthApi 取当前登录账号作为绑定 username
        val username = AuthApi.currentEmail(app)
            ?: throw ActivateException("no_account", "请先登录账号再激活会员")

        val res = try {
            withContext(Dispatchers.IO) {
                // CDN 偶发返回非 JSON 的质验/错误页（HTML）时，等 600ms 重试一次。
                // 激活接口幂等（同账号重复激活返回相同结果），重试无副作用。
                var text = post("/activate", mapOf("code" to normalized, "username" to username), true)
                if (!text.trimStart().startsWith("{")) {
                    delay(600)
                    text = post("/activate", mapOf("code" to normalized, "username" to username), true)
                }
                text
            }
        } catch (e: Exception) {
            // 网络层失败（DNS/连接超时/TLS 等）—— 区分业务错误，方便 UI 给精准提示
            lastError = "network"
            throw ActivateException("network", "网络异常，无法连接服务器")
        }
        // 重试后仍是非 JSON 响应（CDN 质验页/网关错误页）→ 明确提示，
        // 不再笼统报「网络异常」（之前 JSONObject 解析抛异常，被弹窗的通用 catch
        // 兜成「网络异常，请检查网络后重试」，用户根本无法判断真正原因）
        if (!res.trimStart().startsWith("{")) {
            lastError = "bad_response"
            throw ActivateException("bad_response", "服务器繁忙，请稍后重试")
        }
        val json = JSONObject(res)
        val ok = json.optBoolean("ok", false)
        if (ok) {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_CODE, normalized)
                .putString(KEY_USERNAME, username)
                .putLong(KEY_EXPIRES, json.optLong("expiresAt"))
                .putLong(KEY_LAST_VERIFY, System.currentTimeMillis())
                // 激活即落档：服务端返回 tier（"vip"/"svip"）
                .putString(KEY_TIER, tierOf(json.optString("tier").takeIf { it.isNotBlank() }).name)
                .apply()
            active = true
            tier = tierOf(json.optString("tier").takeIf { it.isNotBlank() })
            rememberTier(app, tier)
            expiresAt = json.optLong("expiresAt")
            daysLeft = json.optInt("daysLeft")
            lastError = ""
            bumpState()
            return true
        } else {
            lastError = json.optString("error", "activate_failed")
            throw ActivateException(lastError, json.optString("msg", "激活失败"))
        }
    }

    // 退出登录 / 清除本地会员缓存（调试用）
    fun clear(ctx: Context) {
        val app = ctx.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        active = false
        tier = MemberTier.NONE
        expiresAt = 0
        daysLeft = 0
        bumpState()
    }

    // 已保存的激活码（用于 UI 显示，可能为空）
    fun savedCode(ctx: Context): String? {
        return ctx.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CODE, null)
    }

    // ============ HTTP 工具 ============

    // 发 POST 请求。自动给 /activate 和 /verify 加 HMAC 签名：
    // ts = 当前毫秒时间戳
    // /activate:  sig = HMAC(code + "|" + username + "|" + ts)
    // /verify 有 code: sig = HMAC(code + "|" + username + "|" + ts)
    // /verify 无 code（按账号查）: sig = HMAC(username + "|" + ts)
    // Worker 端校验 ts 在 ±5 分钟内、sig 匹配，否则拒绝。
    private fun post(path: String, body: Map<String, String>, isWrite: Boolean = false): String {
        val finalBody = body.toMutableMap()
        // 仅 activate/verify 加签名（admin 接口走 adminKey）
        if (path == "/activate" || path == "/verify") {
            val ts = System.currentTimeMillis().toString()
            val code = body["code"]
            val username = body["username"] ?: ""
            // 无 code 时只签 username|ts，与 Worker verifySig(fields=["username"]) 一致
            val sigMsg = if (code.isNullOrBlank()) "$username|$ts" else "$code|$username|$ts"
            val sig = hmacSha256(sigMsg, HMAC_SECRET)
            finalBody["ts"] = ts
            finalBody["sig"] = sig
        }
        return Backend.post(path, finalBody, isWrite)
    }

    private fun hmacSha256(message: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(message.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

class ActivateException(val code: String, val msg: String) : Exception(msg)

// 3.5.12 测试会员中心「自由切换会员状态」的选项。
// 仅本地调试覆盖用（见 [MemberShip.setDebugMemberState]）。
enum class DebugMemberState {
    // 无会员
    NONE,

    // 体验会员（30 分钟，按 VIP 权益）
    TRIAL,

    // VIP
    VIP,

    // SVIP
    SVIP
}

// 会员档位（用户 2026-10 定稿的三档体系）。
//
// 无会员  → 720P / 仅 ZEY 系源 / 下载 1 任务限速 500KB / 无悬浮窗与后台音频 / 仅本地存储
// VIP    → 1080P / +官方系源 / 下载 3 任务限速 3.5MB / 悬浮窗+后台音频 / 云同步 / 单设备
// SVIP   → 4K / 全部播放源 / 下载 5 任务不限速 / 2 台设备 / 云空间翻倍+记录永久 / 全免广告
//
// 激励视频发放的 30 分钟体验时长按 VIP 权益生效（见 [MemberShip.effectiveTier]）。
// 服务端（Worker）在激活码记录里存 tier（"vip"/"svip"），activate/verify/auth 响应透传；
// 旧版 Worker 不返回 tier 时，有效会员一律按 VIP 处理（向后兼容）。
enum class MemberTier {
    NONE, VIP, SVIP;

    // 卡片标题。
    val displayName: String
        get() = when (this) {
            NONE -> "无会员"
            VIP -> "VIP会员"
            SVIP -> "SVIP会员"
        }

    // 最高清晰度文案。
    val maxQuality: String
        get() = when (this) {
            NONE -> "720P"
            VIP -> "1080P"
            SVIP -> "4K"
        }

    // 允许使用的播放源（对应 [KazumiRules.all] 的 name）。
    // 无会员：仅 ZEY / ZEY2 / ZEY3（进入播放页自动选中第一个）
    // VIP：   ZEY 系 + 官方-A/B/C（不含 ZEY4K / ZEY4K2）
    // SVIP：  全部（含 ZEY4K / ZEY4K2 与官方系）
    val allowedSourceNames: Set<String>
        get() = when (this) {
            NONE -> setOf("ZEY", "ZEY2", "ZEY3")
            VIP -> setOf("ZEY", "ZEY2", "ZEY3", "官方-A", "官方-B", "官方-C")
            SVIP -> KazumiRules.all.map { it.name }.toSet()
        }

    // 同时下载任务数上限。
    val downloadConcurrency: Int
        get() = when (this) {
            NONE -> 1
            VIP -> 3
            SVIP -> 5
        }

    // 下载限速（字节/秒），0 = 不限速。
    // 用户定稿：无会员 500KB/s、VIP 3.5MB/s、SVIP 不限速。
    val downloadSpeedCapBps: Long
        get() = when (this) {
            NONE -> 500L * 1024
            VIP -> (3.5 * 1024 * 1024).toLong()
            SVIP -> 0L
        }

    // 悬浮小窗。
    val floatingWindow: Boolean get() = this != NONE

    // 后台音频播放。
    val backgroundAudio: Boolean get() = this != NONE

    // 播放记录 / 收藏夹云同步。
    val cloudSync: Boolean get() = this != NONE

    // 云同步空间倍数（SVIP 翻倍）。
    val syncSpaceMultiplier: Int get() = if (this == SVIP) 2 else 1

    // 播放记录永久保存（SVIP）。
    val permanentHistory: Boolean get() = this == SVIP

    // 可同时播放的设备数。
    val maxDevices: Int get() = if (this == SVIP) 2 else 1

    // 免开屏 + 插屏广告（VIP 起；开屏/插屏广告位尚未接入，标记预留）。
    val splashInterstitialFree: Boolean get() = this != NONE

    // 全部广告免除、含激励视频（仅 SVIP）。
    val allAdsFree: Boolean get() = this == SVIP

    companion object {
        // 解析服务端 tier 字符串；无法识别时按 SVIP（激活码默认档）。
        fun parse(raw: String?): MemberTier =
            if (raw.equals("svip", ignoreCase = true)) SVIP else if (raw.equals("vip", ignoreCase = true)) VIP else SVIP
    }
}
