package com.duck.acg.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// 远端账号系统客户端（Worker 端 auth 系列接口封装）。
//
// 数据流：App → HTTPS POST → Worker（KV MEMBER_ACCOUNTS）。
//
// 本地缓存（SharedPreferences "rh_auth"）：
// token       登录令牌（HMAC 签名，30 天有效）
// email       当前账号邮箱（也作为 username）
// nickname    昵称
// lastVerify  上次成功校验登录态的时间戳（用于离线宽限期）
//
// 降级策略：
// 启动时调 /auth/verify，网络异常 → 看 lastVerify，7 天宽限期内视为已登录。
// 业务错误（invalid_token 等）→ 清缓存，强制重新登录。
object AuthApi {

    private const val PREFS = "rh_auth"
    private const val KEY_TOKEN = "token"
    private const val KEY_EMAIL = "email"
    private const val KEY_NICKNAME = "nickname"
    private const val KEY_LAST_VERIFY = "lastVerify"
    private const val HMAC_SECRET = "rh_hmac_2b9f7e1c4a8d"

    // 7 天离线宽限期
    private const val GRACE_PERIOD_MS = 7L * 24 * 60 * 60 * 1000

    // 当前缓存的登录令牌（可能为空）
    fun token(ctx: Context): String? =
        prefs(ctx).getString(KEY_TOKEN, null)

    // 当前缓存的邮箱（也用作 username）
    fun currentEmail(ctx: Context): String? =
        prefs(ctx).getString(KEY_EMAIL, null)

    // 当前缓存的昵称（可能为空）
    fun currentNickname(ctx: Context): String? =
        prefs(ctx).getString(KEY_NICKNAME, null)

    // 注册：调 Worker /auth/register
    // 成功 → 缓存 token + email + nickname，返回 User
    suspend fun register(ctx: Context, email: String, password: String): Result<User> =
        withContext(Dispatchers.IO) {
            val normalized = email.trim().lowercase()
            val ts = System.currentTimeMillis().toString()
            val sig = hmacSha256("$normalized|$password|$ts", HMAC_SECRET)
            try {
                val res = Backend.post("/auth/register", mapOf(
                    "email" to normalized,
                    "password" to password,
                    "ts" to ts,
                    "sig" to sig
                ), true)
                val json = JSONObject(res)
                if (json.optBoolean("ok", false)) {
                    val token = json.getString("token")
                    val user = json.optJSONObject("user")
                    val nickname = user?.optString("nickname")?.takeIf { it.isNotBlank() }
                        ?: normalized.substringBefore("@")
                    saveSession(ctx, token, normalized, nickname)
                    // 注册即同步会员状态：新账号一般无会员，调 verify 清掉残留
                    val memberCode = user?.optString("memberCode")?.takeIf { it.isNotBlank() }
                    if (memberCode != null) {
                        // 永久卡约定：memberExpires==0 = 永不过期（duck.23）。
                        // 不能用 takeIf { it > 0 } 把 0 过滤成 null——adoptFromAuth
                        // 收到 null 会走 else 分支清缓存 + 置未激活，永久卡用户
                        // 每次重启 App 都会掉会员。
                        val memberExpires = if (user!!.has("memberExpires")) user.optLong("memberExpires", 0L) else null
                        // 档位透传：旧版 Worker 无此字段 → null → 按 VIP
                        val memberTier = user?.optString("memberTier")?.takeIf { it.isNotBlank() }
                        MemberShip.adoptFromAuth(ctx, normalized, memberCode, memberExpires, memberTier)
                    } else {
                        MemberShip.verify(ctx)
                    }
                    Result.success(makeUser(normalized, nickname))
                } else {
                    val err = json.optString("error", "register_failed")
                    Result.failure(IllegalArgumentException(translateError(err, json)))
                }
            } catch (e: Exception) {
                Result.failure(IllegalArgumentException("网络异常，无法连接服务器"))
            }
        }

    // 修改密码：调 Worker /auth/password（token 鉴权）。
    // 成功 → 服务端密码已更新，当前 token 保持有效，无需重登。
    // Worker 未部署该接口（404/HTML 响应）→ 明确提示「服务器暂未开通」，
    // 不再笼统报网络异常。
    suspend fun changePassword(ctx: Context, oldPassword: String, newPassword: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val tok = token(ctx)
                ?: return@withContext Result.failure(IllegalArgumentException("请先登录"))
            try {
                val res = Backend.post("/auth/password", mapOf(
                    "token" to tok,
                    "oldPassword" to oldPassword,
                    "newPassword" to newPassword
                ), true)
                if (!res.trimStart().startsWith("{")) {
                    return@withContext Result.failure(IllegalArgumentException("服务器暂未开通修改密码，请稍后再试"))
                }
                val json = JSONObject(res)
                if (json.optBoolean("ok", false)) {
                    Result.success(Unit)
                } else {
                    val err = json.optString("error", "change_failed")
                    Result.failure(IllegalArgumentException(
                        when (err) {
                            "wrong_password" -> "原密码不正确"
                            "not_found" -> "登录态已失效，请重新登录"
                            else -> json.optString("msg", "修改失败，请稍后重试")
                        }
                    ))
                }
            } catch (e: Exception) {
                Result.failure(IllegalArgumentException("网络异常，无法连接服务器"))
            }
        }

    // 更改邮箱：调 Worker /auth/email（token 鉴权）。
    // Worker 端迁移账号记录/同步数据/会员绑定并换发指向新邮箱的新 token
    // （旧 token 内嵌旧邮箱、改完即失效）→ 成功后 saveSession 无感接管会话。
    suspend fun changeEmail(ctx: Context, newEmail: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val tok = token(ctx)
                ?: return@withContext Result.failure(IllegalArgumentException("请先登录"))
            val normalized = newEmail.trim().lowercase()
            try {
                val res = Backend.post("/auth/email", mapOf(
                    "token" to tok,
                    "email" to normalized
                ), true)
                if (!res.trimStart().startsWith("{")) {
                    return@withContext Result.failure(IllegalArgumentException("服务器暂未开通更改邮箱，请稍后再试"))
                }
                val json = JSONObject(res)
                if (json.optBoolean("ok", false)) {
                    val newTok = json.optString("token", "")
                    if (newTok.isNotBlank()) {
                        saveSession(ctx, newTok, normalized, currentNickname(ctx) ?: normalized.substringBefore("@"))
                    }
                    Result.success(Unit)
                } else {
                    Result.failure(IllegalArgumentException(
                        when (json.optString("error", "change_failed")) {
                            "email_exists" -> "该邮箱已被占用"
                            "bad_email" -> "邮箱格式不正确"
                            else -> json.optString("msg", "修改失败，请稍后重试")
                        }
                    ))
                }
            } catch (e: Exception) {
                Result.failure(IllegalArgumentException("网络异常，无法连接服务器"))
            }
        }

    // 登录：调 Worker /auth/login
    // 成功 → 缓存 token + email + nickname，返回 User
    suspend fun login(ctx: Context, email: String, password: String): Result<User> =
        withContext(Dispatchers.IO) {
            val normalized = email.trim().lowercase()
            val ts = System.currentTimeMillis().toString()
            val sig = hmacSha256("$normalized|$password|$ts", HMAC_SECRET)
            try {
                val res = Backend.post("/auth/login", mapOf(
                    "email" to normalized,
                    "password" to password,
                    "ts" to ts,
                    "sig" to sig
                ), true)
                val json = JSONObject(res)
                if (json.optBoolean("ok", false)) {
                    val token = json.getString("token")
                    val user = json.optJSONObject("user")
                    val nickname = user?.optString("nickname")?.takeIf { it.isNotBlank() }
                        ?: normalized.substringBefore("@")
                    saveSession(ctx, token, normalized, nickname)
                    // 登录即同步会员状态：
                    // - 新版 Worker：/auth/login 返回 memberCode → 直接 adoptFromAuth
                    // - 旧版 Worker：不返回 memberCode → 用本地缓存的 code 调 /verify
                    val memberCode = user?.optString("memberCode")?.takeIf { it.isNotBlank() }
                    if (memberCode != null) {
                        // 永久卡：memberExpires==0 = 永不过期，不过滤 0（同上）
                        val memberExpires = if (user!!.has("memberExpires")) user.optLong("memberExpires", 0L) else null
                        // 档位透传：旧版 Worker 无此字段 → null → 按 VIP
                        val memberTier = user?.optString("memberTier")?.takeIf { it.isNotBlank() }
                        MemberShip.adoptFromAuth(ctx, normalized, memberCode, memberExpires, memberTier)
                    } else {
                        MemberShip.verify(ctx)
                    }
                    Result.success(makeUser(normalized, nickname))
                } else {
                    val err = json.optString("error", "login_failed")
                    Result.failure(IllegalArgumentException(translateError(err, json)))
                }
            } catch (e: Exception) {
                Result.failure(IllegalArgumentException("网络异常，无法连接服务器"))
            }
        }

    // 校验登录态：调 Worker /auth/verify
    // - 无 token → false
    // - 业务错误（invalid_token/user_not_found）→ 清缓存，返回 false
    // - 网络异常 + lastVerify 在 7 天内 → 视为有效（用缓存）
    // - 网络异常 + 超过 7 天 → false
    //
    // 成功时刷新 lastVerify 和缓存里的 nickname/email。
    suspend fun verify(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val p = prefs(app)
        val token = p.getString(KEY_TOKEN, null) ?: return@withContext false
        try {
            val res = Backend.post("/auth/verify", mapOf("token" to token))
            val json = JSONObject(res)
            if (json.optBoolean("ok", false)) {
                val user = json.optJSONObject("user")
                val email = user?.optString("email")?.takeIf { it.isNotBlank() }
                val nickname = user?.optString("nickname")?.takeIf { it.isNotBlank() }
                p.edit().apply {
                    putLong(KEY_LAST_VERIFY, System.currentTimeMillis())
                    if (email != null) putString(KEY_EMAIL, email)
                    if (nickname != null) putString(KEY_NICKNAME, nickname)
                }.apply()
                // 启动校验即同步会员状态：
                // - 新版 Worker：返回 memberCode → adoptFromAuth
                // - 旧版 Worker：不返回 → 用本地 code 调 /verify
                if (email != null) {
                    val memberCode = user?.optString("memberCode")?.takeIf { it.isNotBlank() }
                    if (memberCode != null) {
                        // 永久卡：memberExpires==0 = 永不过期，不过滤 0（同上）
                        val memberExpires = if (user!!.has("memberExpires")) user.optLong("memberExpires", 0L) else null
                        // 档位透传：旧版 Worker 无此字段 → null → 按 VIP
                        val memberTier = user?.optString("memberTier")?.takeIf { it.isNotBlank() }
                        MemberShip.adoptFromAuth(ctx, email, memberCode, memberExpires, memberTier)
                    } else {
                        MemberShip.verify(ctx)
                    }
                }
                return@withContext true
            }
            // 区分错误类型：
            // - invalid_token：token 真的失效（签名错/过期）→ 清缓存，重新登录
            // - user_not_found：token 签名有效但 Worker KV 找不到账号
            // （KV 数据丢失 / 账号系统迁移残留）→ 不要踢用户！走宽限期维持登录，
            // 让用户能继续用 App，重新登录或注册时再处理。
            // 否则用户会被突然踢出，且本地 token 还有效却要重新登录，体验极差。
            val err = json.optString("error")
            if (err == "invalid_token") {
                clear(app)
                return@withContext false
            }
            // user_not_found 或其他业务异常 → 当作"暂时性失败"走宽限期
            throw RuntimeException("verify biz error: $err")
        } catch (e: Exception) {
            // 网络异常或 user_not_found → 看本地缓存是否在宽限期内
            val lastVerify = p.getLong(KEY_LAST_VERIFY, 0L)
            val now = System.currentTimeMillis()
            return@withContext lastVerify > 0 && (now - lastVerify) < GRACE_PERIOD_MS
        }
    }

    // 退出登录：清空本地缓存的 token + 用户信息
    fun clear(ctx: Context) {
        prefs(ctx.applicationContext).edit().clear().apply()
    }

    // 扫码登录直接接管一个已下发的合法登录令牌（不跑 /auth/login）。
    //
    // 场景：另一台已登录设备扫码确认后，本机（登录页）轮询拿到对方下发的 auth
    // token + 邮箱 + 昵称，直接写入本地登录态，效果等同正常登录。
    // 因为 token 是 HMAC 签名、30 天有效、无设备绑定（见 [token] 注释），
    // 跨设备接管是安全的（须经已登录设备扫码授权）。
    fun adoptToken(ctx: Context, token: String, email: String, nickname: String) {
        saveSession(ctx, token, email, nickname)
    }

    // ============ 内部工具 ============

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun saveSession(ctx: Context, token: String, email: String, nickname: String) {
        prefs(ctx).edit().apply {
            putString(KEY_TOKEN, token)
            putString(KEY_EMAIL, email)
            putString(KEY_NICKNAME, nickname)
            putLong(KEY_LAST_VERIFY, System.currentTimeMillis())
        }.apply()
    }

    // 把远端账号转成本地 User 模型（id 复用 email，便于 DataStore session 查询）
    private fun makeUser(email: String, nickname: String): User = User(
        id = email,
        username = email,
        email = email,
        passwordHash = "",
        nickname = nickname,
        isAdmin = false
    )

    private fun translateError(err: String, json: JSONObject): String =
        when (err) {
            "email_exists" -> "该邮箱已注册，请直接登录"
            "user_not_found" -> "账号不存在，请先注册"
            "wrong_credentials" -> "邮箱或密码不正确"
            "weak_password" -> "密码至少 6 位"
            "bad_signature" -> "签名校验失败"
            "invalid_token" -> "登录已失效，请重新登录"
            else -> json.optString("msg").ifBlank { "操作失败" }
        }

    private fun hmacSha256(message: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(message.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
