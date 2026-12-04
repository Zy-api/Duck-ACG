package com.duck.acg.data

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.EnumMap

// 扫码登录二维码登录后端客户端（新增 Worker：duck-qr-login）。
//
// 数据流（与 [AuthApi] 共用 Backend 双后端路由，挂在 /qr/ 前缀路径下）：
// App（出码方：登录页）  → POST /qr/create    拿到二维码令牌 t（TTL 300s）
// App（扫码方：已登录）  → POST /qr/request   上报本机设备信息 + 地点，提交登录请求
// App（出码方）          → POST /qr/approve   用户在确认页点「允许」后放行
// App（出码方）          → POST /qr/reject    用户点「拒绝」
// App（出码方）          → 轮询 POST /qr/status  等扫码方请求 → 等自己确认
// App（任意）            → POST /qr/cancel    取消 / 关闭抽屉时清理
//
// 交互是双向确认：
// 扫码方扫码后只是「发起请求」并上报自己是谁（设备 + 地点），
// 真正的授权发生在出码方 —— 出码方看到「XX 设备在 XX 地点请求登录」后，
// 点「允许」才把登录态下发。这与常见 App 的「本机确认」习惯一致，
// 也避免二维码被旁人拍到就悄悄把账号交出去。
//
// 安全性：t 仅为一次性短时效票据；真正能登录的是 request 时由已登录设备
// 下发的 auth token（HMAC 签名、30 天有效、无设备绑定，见 [AuthApi.token]）。
// 没有已登录设备扫码授权，t 永远停在 pending，无法登录 —— 即"扫码登录"。
object AuthQrApi {

    // 二维码深链 scheme（扫码端按此解析出 t）。
    const val QR_SCHEME = "duck://qr"

    // 二维码有效期：30 秒（客户端强制）。
    //
    // 服务端票据本身 TTL 更长，但用户要求二维码 30 秒后即失效 →
    // 把签发时间戳编进二维码内容，扫码端按本地时间判断：
    // 超过 30 秒 → 提示「二维码已过期」；出码方页面同样 30 秒后转为过期态。
    const val QR_TTL_MS = 30_000L

    // 二维码内容：把 t 与签发时间戳编码进深链，供 App 内扫码端解析。
    // 格式：duck://qr?t=xxx&ts=1699999999999
    fun qrPayload(t: String, issuedAt: Long = System.currentTimeMillis()): String =
        "$QR_SCHEME?t=$t&ts=$issuedAt"

    // 轮询间隔（毫秒）。300s TTL 下约 120 次查询，控制 KV 读额度。
    private const val POLL_INTERVAL_MS = 2500L
    // 单次轮询最长等待（毫秒）。抽屉打开后最多轮询这么久。
    private const val POLL_TIMEOUT_MS = 290_000L
    // 「已过期」的宽限期（毫秒）。
    //
    // Cloudflare KV 是最终一致的：刚写入的票据在另一个边缘节点可能短暂读不到，
    // 服务端会返回「不存在 → expired」。开票后这段时间内不采信 expired，
    // 避免刚生成的二维码被立刻判死。
    private const val EXPIRED_GRACE_MS = 20_000L

    // 扫码方（已登录设备）上报的设备信息。
    //
    // 由 App 端主动填写 —— App 最清楚自己是什么设备（手机 / 平板 / 桌面端），
    // 比从 User-Agent 猜更准。IP 与地点由服务端根据请求来源判定。
    data class DeviceInfo(
        val type: String,      // phone | tablet | desktop
        val name: String,      // 设备型号，如「小米平板 5」
        val ua: String         // 完整 UA，供服务端兜底解析
    )

    // 登录地点（服务端根据客户端 IP 判定，来自 Cloudflare 边缘地理信息）。
    data class Geo(
        val city: String = "",
        val region: String = "",
        val country: String = "",
        val label: String = ""   // 拼好的可读文案，如「Beijing · 中国」
    )

    data class Status(
        val status: String,      // pending | requested | confirmed | rejected | expired
        val at: String? = null,  // confirmed 时下发的 auth token
        val email: String? = null,
        val nickname: String? = null,
        val device: DeviceInfo? = null,
        val geo: Geo? = null
    )

    // 创建二维码登录票据，返回令牌 t。
    suspend fun create(device: DeviceInfo? = null): Result<String> = withContext(Dispatchers.IO) {
        try {
            val body = HashMap<String, String>()
            if (device != null) {
                body["device"] = device.type
                body["deviceName"] = device.name
                body["ua"] = device.ua
            }
            val res = Backend.postFirstValid("/qr/create", body) { it.contains("\"ok\"") }
                ?: return@withContext Result.failure(IllegalStateException("网络异常，无法连接服务器"))
            val json = JSONObject(res)
            if (json.optBoolean("ok", false)) {
                val t = json.optString("t").takeIf { it.isNotBlank() }
                if (t != null) Result.success(t) else Result.failure(IllegalStateException("服务端未返回票据"))
            } else {
                Result.failure(IllegalStateException(json.optString("error", "create_failed")))
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("网络异常，无法连接服务器"))
        }
    }

    // 查询票据状态（pending / requested / confirmed / rejected / expired）。
    suspend fun status(t: String): Result<Status> = withContext(Dispatchers.IO) {
        try {
            val res = Backend.postFirstValid("/qr/status", mapOf("t" to t)) { it.contains("\"status\"") }
                ?: return@withContext Result.success(Status("pending"))
            val json = JSONObject(res)
            if (!json.optBoolean("ok", false)) {
                return@withContext Result.success(Status("expired"))
            }
            val s = json.optString("status", "pending")
            if (s == "confirmed") {
                Result.success(
                    Status(
                        status = "confirmed",
                        at = json.optString("at").takeIf { it.isNotBlank() },
                        email = json.optString("email").takeIf { it.isNotBlank() },
                        nickname = json.optString("nickname").takeIf { it.isNotBlank() },
                        device = json.optJSONObject("device")?.toDeviceInfo(),
                        geo = json.optJSONObject("geo")?.toGeo()
                    )
                )
            } else if (s == "requested") {
                Result.success(
                    Status(
                        status = "requested",
                        email = json.optString("email").takeIf { it.isNotBlank() },
                        nickname = json.optString("nickname").takeIf { it.isNotBlank() },
                        device = json.optJSONObject("device")?.toDeviceInfo(),
                        geo = json.optJSONObject("geo")?.toGeo()
                    )
                )
            } else {
                // pending / seen：这里返回的是出码方（要登录的那台）的设备与地点，
                // 扫码端弹确认框时要用它来告诉用户「是谁要登录、在哪登录」。
                Result.success(
                    Status(
                        status = s,
                        device = json.optJSONObject("device")?.toDeviceInfo(),
                        geo = json.optJSONObject("geo")?.toGeo()
                    )
                )
            }
        } catch (e: Exception) {
            // 网络抖动：当作仍 pending，由上层轮询重试
            Result.success(Status("pending"))
        }
    }

    // 扫码端确认放行（微信模式：由已登录的那台设备点「确认登录」时调用）。
    //
    // 服务端会用 HMAC 验签本机 auth token，邮箱取自签名载荷，
    // 放行后把 token 写进票据，出码方轮询 status 即可拿到它接管登录态。
    suspend fun confirm(
        t: String,
        at: String,
        nickname: String,
        device: DeviceInfo
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val res = Backend.postFirstValid(
                "/qr/confirm",
                mapOf(
                    "t" to t,
                    "at" to at,
                    "nickname" to nickname,
                    "device" to device.type,
                    "deviceName" to device.name,
                    "ua" to device.ua
                )
            ) { it.contains("\"ok\"") }
                ?: return@withContext Result.failure(IllegalStateException("网络异常，确认失败"))
            val json = JSONObject(res)
            if (json.optBoolean("ok", false)) Result.success(Unit)
            else Result.failure(IllegalStateException(
                when (json.optString("error")) {
                    "invalid_token" -> "登录态已失效，请重新登录后再扫码"
                    "expired" -> "二维码已过期，请让对方重新生成"
                    "already_done" -> "该二维码已被处理过了"
                    else -> json.optString("error", "确认失败")
                }
            ))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("网络异常，确认失败"))
        }
    }

    // 标记「已被扫描」（可选，仅用于出码方把提示文案从「等待扫码」改成「已扫描，等待确认」）。
    // 失败不影响主流程。
    suspend fun seen(t: String) {
        withContext(Dispatchers.IO) {
            runCatching { Backend.postFirstValid("/qr/seen", mapOf("t" to t)) { true } }
        }
    }

    // 扫码方提交登录请求：上报本机设备信息，通知出码方弹确认页。
    //
    // 注意：这四个端点只存在于 Cloudflare 主后端（duck-qr-login），
    // 所以走普通读路径（isWrite=false）而不是双写 —— 否则会给备端
    // （Deno Deploy）白发一次必然 404 的请求。
    suspend fun request(
        t: String,
        at: String,
        nickname: String,
        device: DeviceInfo
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val res = Backend.postFirstValid(
                "/qr/request",
                mapOf(
                    "t" to t,
                    "at" to at,
                    "nickname" to nickname,
                    "device" to device.type,
                    "deviceName" to device.name,
                    "ua" to device.ua
                )
            ) { it.contains("\"ok\"") }
                ?: return@withContext Result.failure(IllegalStateException("网络异常，提交失败"))
            val json = JSONObject(res)
            if (json.optBoolean("ok", false)) Result.success(Unit)
            else Result.failure(IllegalStateException(
                when (json.optString("error")) {
                    "invalid_token" -> "登录态已失效，请重新登录后再扫码"
                    "expired" -> "二维码已过期，请让对方重新生成"
                    "already_done" -> "该二维码已被处理过了"
                    else -> json.optString("error", "提交失败")
                }
            ))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("网络异常，提交失败"))
        }
    }

    // 出码方确认放行：把 auth token 下发到 t，完成授权。
    suspend fun approve(t: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val res = Backend.postFirstValid("/qr/approve", mapOf("t" to t)) { it.contains("\"ok\"") }
                ?: return@withContext Result.failure(IllegalStateException("网络异常，确认失败"))
            val json = JSONObject(res)
            if (json.optBoolean("ok", false)) Result.success(Unit)
            else Result.failure(IllegalStateException(
                when (json.optString("error")) {
                    "expired" -> "二维码已过期"
                    "no_request" -> "没有待确认的登录请求"
                    "already_done" -> "该请求已被处理"
                    else -> json.optString("error", "确认失败")
                }
            ))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("网络异常，确认失败"))
        }
    }

    // 出码方拒绝本次登录请求。
    suspend fun reject(t: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val res = Backend.postFirstValid("/qr/reject", mapOf("t" to t)) { it.contains("\"ok\"") }
                ?: return@withContext Result.failure(IllegalStateException("网络异常，操作失败"))
            val json = JSONObject(res)
            if (json.optBoolean("ok", false)) Result.success(Unit)
            else Result.failure(IllegalStateException(json.optString("error", "操作失败")))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("网络异常，操作失败"))
        }
    }

    // 取消 / 关闭抽屉时清理票据（尽力而为，不关心成败）。
    suspend fun cancel(t: String) {
        withContext(Dispatchers.IO) {
            runCatching { Backend.postFirstValid("/qr/cancel", mapOf("t" to t)) { true } }
        }
    }

    // 阻塞式轮询：直到 confirmed / rejected / expired 或超时。
    //
    // requested 不算终态出码方看到 requested 后要去弹确认页、等用户点「允许」，
    // 这期间状态会一直停在 requested —— 所以这里遇到 requested 继续等，
    // 直到真正 confirmed / rejected 才返回。
    //
    // KV 最终一致性服务端说「票据不存在」有两种可能：真的过期了，或者刚创建
    // 的票据还没同步到当前边缘节点。因此开票后的 [EXPIRED_GRACE_MS] 内一律把
    // expired 当成 pending 继续等 —— 否则刚出码就可能被误判为「二维码已过期」。
    suspend fun pollUntilDone(t: String): Status = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val deadline = start + POLL_TIMEOUT_MS
        var lastSeen = false
        while (System.currentTimeMillis() < deadline) {
            val s = status(t).getOrDefault(Status("pending"))
            // 注意：Status 是 data class，when 分支不能按「字段通配」匹配 ——
            // 这里只比对 status 字符串，避免带 token 的 confirmed 被漏判。
            if (s.status == "confirmed") return@withContext s
            if (s.status == "rejected") return@withContext s
            if (s.status == "requested") {
                // 旧版双向确认流程：记录请求信息，继续等
                delay(POLL_INTERVAL_MS)
                continue
            }
            if (s.status == "seen") {
                // 对方已扫码，正在对方设备上确认 —— 记录一下但不中断
                lastSeen = true
                delay(POLL_INTERVAL_MS)
                continue
            }
            if (s.status == "expired" && System.currentTimeMillis() - start >= EXPIRED_GRACE_MS) {
                return@withContext s
            }
            delay(POLL_INTERVAL_MS)
        }
        // 超时：如果期间对方扫过码，返回 seen 让上层提示「等待确认」
        if (lastSeen) Status("seen") else Status("expired")
    }

    // 轮询直到对方扫过码（status = seen）或超时。
    //
    // 用于出码方的第一段等待：「二维码已出 → 对方扫码」。
    // 看到 seen 后由上层把提示改成「对方已扫码，请在对方设备上确认」，
    // 然后再调 [pollUntilDone] 等 confirmed / rejected。
    suspend fun pollUntilSeen(t: String): Status = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val deadline = start + POLL_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val s = status(t).getOrDefault(Status("pending"))
            if (s.status == "seen") return@withContext s
            if (s.status == "confirmed") return@withContext s
            if (s.status == "rejected") return@withContext s
            if (s.status == "expired" && System.currentTimeMillis() - start >= EXPIRED_GRACE_MS) {
                return@withContext s
            }
            delay(POLL_INTERVAL_MS)
        }
        Status("expired")
    }

    // 轮询直到出现 requested（扫码方已提交请求）或超时。
    //
    // 用于出码方：「二维码已出 → 等对方扫码」这一段的等待。
    // 拿到 requested 后由用户决定允许/拒绝，不再继续等。
    suspend fun pollUntilRequested(t: String): Status = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val deadline = start + POLL_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val s = status(t).getOrDefault(Status("pending"))
            if (s.status == "requested") return@withContext s
            if (s.status == "confirmed") return@withContext s
            if (s.status == "rejected") return@withContext s
            if (s.status == "expired" && System.currentTimeMillis() - start >= EXPIRED_GRACE_MS) {
                return@withContext s
            }
            delay(POLL_INTERVAL_MS)
        }
        Status("expired")
    }

    // 从相册图片里解析二维码内容（扫码页「从相册选择」用）。
    //
    // 流程：Bitmap → 像素数组 → RGBLuminanceSource → HybridBinarizer →
    // MultiFormatReader 解码。识别不到返回 null。
    fun decodeBitmap(bitmap: Bitmap): String? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val bmp = BinaryBitmap(HybridBinarizer(source))
            val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
                put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
                put(DecodeHintType.TRY_HARDER, true)
            }
            MultiFormatReader().decode(bmp, hints)?.text
        } catch (e: Exception) {
            null
        }
    }

    // 解析结果。
    // @param token 票据 t（null = 不是本 App 的登录二维码）
    // @param expired 二维码是否已超过 [QR_TTL_MS]（30 秒）
    data class ParsedQr(
        val token: String?,
        val expired: Boolean = false
    )

    // 从扫码结果解析二维码内容。
    //
    // 区分三种情况，供扫码端给出对应轻提示：
    // - token != null && !expired → 有效登录码，继续流程；
    // - token != null && expired   → 本 App 的码但已过期（> 30 秒）；
    // - token == null              → 不是本 App 的登录码（无效）。
    fun parseQr(raw: String): ParsedQr {
        val text = raw.trim()
        val token: String?
        var ts: Long? = null
        when {
            text.startsWith(QR_SCHEME) -> {
                val uri = Uri.parse(text)
                token = uri.getQueryParameter("t")?.takeIf { looksLikeTicket(it) }
                ts = uri.getQueryParameter("ts")?.toLongOrNull()
            }
            text.startsWith("http://") || text.startsWith("https://") -> {
                val uri = Uri.parse(text)
                token = uri.getQueryParameter("t")?.takeIf { looksLikeTicket(it) }
                ts = uri.getQueryParameter("ts")?.toLongOrNull()
            }
            else -> {
                // 裸票据（无 ts → 无法本地判过期，交服务端判）
                token = text.takeIf { looksLikeTicket(it) }
            }
        }
        if (token == null) return ParsedQr(null)
        val expired = ts != null && (System.currentTimeMillis() - ts) > QR_TTL_MS
        return ParsedQr(token, expired)
    }

    // 从扫码结果（深链或裸 t）解析出二维码票据 t。
    //
    // 严格校验：只认本 App 发的登录二维码。
    // 之前这里对任意非空文本都兜底返回 → 扫到任何一个无关二维码（商品码、
    // 网页码…）都会被当成票据，随即弹出"确认登录"弹窗，用户根本没扫码却
    // 被弹窗打断。现在：
    // - duck://qr?t=xxx 深链 → 取 t；
    // - http(s)://…?t=xxx → 取 t；
    // - 裸票据 → 必须长得像本 App 的票据（长度 ≥ 16、只含字母数字/下划线/连字符）。
    // 其它一律返回 null（视为"不是登录二维码"）。
    fun parseToken(raw: String): String? = parseQr(raw).token

    // 判断字符串是否像本 App 的登录票据（服务端 /qr/create 返回的 t）。
    // 规则：长度 16~128、只含字母/数字/下划线/连字符。
    private fun looksLikeTicket(t: String): Boolean {
        if (t.length < 16 || t.length > 128) return false
        return t.all { it.isLetterOrDigit() || it == '_' || it == '-' }
    }

    // 生成二维码位图（白底黑块）。用于登录页抽屉展示。
    // 用 zxing core 的 QRCodeWriter 直接出 Bitmap，避免额外依赖图片库。
    fun generateQrBitmap(content: String, sizePx: Int): Bitmap {
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
            put(EncodeHintType.MARGIN, 1)
        }
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        for (x in 0 until matrix.width) {
            for (y in 0 until matrix.height) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }

    // 解析服务端的设备信息 JSON。
    private fun JSONObject.toDeviceInfo(): DeviceInfo = DeviceInfo(
        type = optString("type").takeIf { it.isNotBlank() } ?: "unknown",
        name = optString("name"),
        ua = optString("ua")
    )

    // 解析服务端的地点 JSON。
    private fun JSONObject.toGeo(): Geo = Geo(
        city = optString("city"),
        region = optString("region"),
        country = optString("country"),
        label = optString("label")
    )
}
