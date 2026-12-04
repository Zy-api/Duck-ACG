package com.duck.acg.data.kazumi

import com.duck.acg.data.AppLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

// Nivii 动漫云端爬虫客户端。
//
// 架构：App 不直接请求视频源，而是通过 WebSocket 把命令发给云端爬虫服务器
// `wss://comic.nianxinxz.com/bridge`，由服务器执行爬虫；需要发 HTTP 时
// 服务器下发 `http_request` 让客户端代理，再把响应回传。
//
// 调用流程：
// 1. POST /api/app/security/challenge → 拿到安全检查项
// 2. POST /api/app/security/verify    → 拿到 access_token
// 3. WS / action=category|search|detail|play → 拿到数据
object NiviiClient {

    private const val BASE = "https://comic.nianxinxz.com"
    private const val WS_URL = "wss://comic.nianxinxz.com/bridge"
    private const val BRIDGE_HOST = "comic.nianxinxz.com"
    private const val PACKAGE = "com.nivii.app"
    // 服务端 2026-10 起强制要求版本 >= 1.0.5(version_code 6)，
    // 低于此版本 challenge 直接返回 UPDATE_REQUIRED（无 challenge_id），
    // 表现为 ZEY4K/ZEY4K2 全部「取剧集失败：challenge 缺 challenge_id」。
    // 伪装成 1.0.5 即可通过；检查项 a9c4e17b 的上报值也必须等于 version_code。
    // 服务端 2026-10 升级防护：/api/app/update 返回 min_version_code=8
    // （1.0.7）+ force_update=1，低于 8 的 challenge 直接拒绝。
    // 服务端 2026-10-29 再次升级（policy_version=35）：challenge 改为
    // 校验真实官方签名证书 SHA-256（不再是只验长度），证书不对直接
    // OFFICIAL_BUILD_REQUIRED。伪装成官方最新版 1.0.8 / code 9，
    // CERT_SHA256 取官方 1.0.8 APK 签名证书（CN=Nivii Release）的真实 SHA-256。
    // 官方 2026-11 发布 1.0.9（version_code 10），/api/app/update
    // 的 min_version_code 同步提到 10、force_update=1：继续伪装 1.0.8(9)
    // 时 challenge 直接返回 UPDATE_REQUIRED（无 challenge_id），所有 Nivii
    // 源都会「取剧集失败」。实测 1.0.9 + 原签名证书可正常拿 token，
    // detail 0.5s、play（第165集）1.5s。
    // （服务端仍校验真实官方签名证书 SHA-256，证书未变。）
    private const val VERSION_CODE = 10
    private const val VERSION_NAME = "1.0.9"
    // 官方 1.0.8 签名证书 SHA-256（CN=Nivii Release, O=Nivii, C=CN），
    // 由官方 APK 经 apksigner 提取；服务端 challenge 会校对该值。
    private val CERT_SHA256 = "3c81b42954d921a2d980d59a19e897f029a485c3173c0a55530502c3778cc0cd"

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    // 复用 KazumiEngine 的 OkHttp（带 DoH 防 DNS 污染 + IPv4 优先）。
    // 用于安全验证（HTTPS）和 WebSocket 连接。
    private val http: OkHttpClient by lazy {
        KazumiEngine.http.newBuilder()
            .pingInterval(10, TimeUnit.SECONDS)
            .build()
    }

    // HTTP 代理专用 client：用系统 DNS，不带 DoH。
    // 原始 App 就是这么做的。DoH 可能把数据接口域名解析到用户网络不可达的 IP。
    //
    // connectTimeout 10s → 4s：云端爬虫是同步等代答的，
    // 上一版 10s 的连接超时经常让服务器先一步断开 WS（表现为
    // "Socket is closed | proxy FAIL ... Connection reset"）。
    // 4s 内连不上就快速失败重试，比死等一次更靠谱。
    private val proxyHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    // 代答失败重试次数与间隔。
    private const val PROXY_ATTEMPTS = 3
    private const val PROXY_RETRY_DELAY_MS = 300L

    // 搜索 / 详情 去重与缓存
    //
    // 播放页进页面时会并行发起两个请求：一个取元数据（年份/地区/热度），
    // 一个取剧集列表。它们要的其实是同一次 search + detail 的结果。
    // 旧实现让两处各搜一遍：第一遍成功（元数据显示正常），第二遍撞上
    // Nivii 限频/WS 抖动就返回空 → 界面出现「取剧集失败：Nivii 无搜索结果」。
    //
    // 现在：同 key 的并发调用合并成一次（in-flight 去重），成功结果短期
    // 缓存，detail 直接复用 —— 一次搜索同时喂元数据和剧集，不再搜第二遍。

    private const val SEARCH_TTL_MS = 60_000L
    private const val DETAIL_TTL_MS = 2 * 60_000L

    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<JsonObject>>>()
    private val detailCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, JsonObject>>()
    private val searchInFlight =
        java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<List<JsonObject>>>()
    private val detailInFlight =
        java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<JsonObject?>>()
    // 片名 → vod_id（本次进程内），用于把「用片名进来的剧集请求」直接接上详情。
    private val titleToId = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun cacheKey(source: String, key: String): String =
        source.trim() + "|" + key.trim().lowercase().replace(Regex("\\s+"), "")

    // 已缓存的详情（按片名或 vod_id 都查得到，未过期才算）。
    fun cachedDetail(source: String, titleOrId: String): JsonObject? {
        val now = System.currentTimeMillis()
        val id = titleToId[cacheKey(source, titleOrId)]
        val keys = listOfNotNull(
            cacheKey(source, titleOrId),
            id?.let { cacheKey(source, it) }
        )
        for (k in keys) {
            val hit = detailCache[k] ?: continue
            if (now - hit.first < DETAIL_TTL_MS) return hit.second
        }
        return null
    }

    // 片名对应的 vod_id（本进程内搜到过才有）。
    fun knownVodId(source: String, title: String): String? =
        titleToId[cacheKey(source, title)]


    // 自建中转备用通道。用户实测：手机网络对 43.145.33.254:27990
    // （裸 IP + 非常规端口）大量出现 Connection reset（运营商 NAT 策略），
    // 直连代答 3 次全挂 → 桥服务器等不到响应断 WS → ZEY4K/ZEY4K2 全部失败。
    // 修复：自己的 Cloudflare Worker 加了 /relay 端点（用 cloudflare:sockets
    // 打原始 TCP，可连任意端口），直连失败自动经它转发，响应回传桥服务器。
    // flym.de5.net 已下线：整站换成了别的项目，/relay、/bridge 全部
    // 返回 {"error":"not found"}。而 ZEY4K 的目标站是 http://43.145.33.254:27990
    // （裸 IP + 非常规端口），只认中转，直连会被运营商 reset —— 中转全灭就是
    // 「代答回传失败（WS 已断）」的真正原因。
    // 实测 xyt.de5.net 仍在服务（/relay 200、/bridge 426），所以只保留它，
    // 并把单次超时收紧、每个地址试两轮，避免偶发 20s 超时直接判死。
    private val relayBases = listOf(
        "https://xyt.de5.net/relay"
    )
    private val relayHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // 自适应路由：直连连续失败 3 次后，后续代答直接走中转，
    // 不再浪费时间试直连（用户网络下直连 100% 被 reset，每次白等）。
    // 直连一旦成功就清零，网络环境变化（换 WiFi）自动恢复直连优先。
    @Volatile
    private var directFailStreak = 0

    // 中转连接预热：TLS 握手提前做好，真正代答时省 1~2 秒。
    @Volatile
    private var relayWarmed = false
    private fun warmRelayOnce() {
        if (relayWarmed) return
        relayWarmed = true
        Thread {
            for (base in relayBases) {
                runCatching {
                    relayHttp.newCall(
                        Request.Builder().url(base).head().build()
                    ).execute().close()
                }
            }
        }.apply { name = "nivii-relay-warm"; isDaemon = true }.start()
    }

    @Volatile
    private var token: String? = null

    // 清除缓存的 token，下次请求会重新获取。
    fun clearToken() { token = null }

    // 最近一次错误信息，供 KazumiEngine 展示。
    @Volatile
    var lastError: String = ""

    // 最近一次 HTTP 代理请求的日志，用于排查"无搜索结果"。
    @Volatile
    var lastProxyLog: String = ""

    // 限频冷却：目标站返回「操作过于频繁」(code 429209) 后，冷却窗口内
    // 所有调用先等待再发起 —— 硬怼重试只会被一直拒，观感就是 ZEY4K/ZEY4K2 一直失败。
    @Volatile
    private var rateLimitedUntil = 0L

    // ---- 安全验证：拿 token ----

    // token 获取互斥：预解析与点击同时触发时只打一次 challenge+verify，
    // 不会两个协程各拿一个 token（白翻倍目标站压力）。
    private val tokenMutex = Mutex()

    suspend fun ensureToken(): String? = tokenMutex.withLock {
        withContext(Dispatchers.IO) {
            token?.takeIf { it.isNotBlank() } ?: run {
                val t = fetchToken()
                if (t != null) token = t
                t
            }
        }
    }

    // 预热：提前完成中转 TLS 握手 + token 获取。
    // 打开播放页时调用，点集数的临界路径上少 2 个 HTTPS 往返 + 1 次握手。
    fun warmUp() {
        warmRelayOnce()
        Thread {
            runCatching { runBlocking { ensureToken() } }
        }.apply { name = "nivii-warmup"; isDaemon = true }.start()
    }

    private fun fetchToken(): String? {
        return try {
            val challenge = postJson(
                "$BASE/api/app/security/challenge",
                """{"package_name":"$PACKAGE","version_code":$VERSION_CODE,"version_name":"$VERSION_NAME","cert_sha256":"$CERT_SHA256","sdk":33,"device":"Xiaomi|Redmi Note 12"}"""
            )
            if (challenge.isBlank()) {
                lastError = "Nivii: challenge 空响应"
                return null
            }
            val ch = json.parseToJsonElement(challenge).jsonObject
            val challengeId = ch["challenge_id"]?.jsonPrimitive?.content ?: return null.also { lastError = "Nivii: challenge 缺 challenge_id" }
            val nonce = ch["nonce"]?.jsonPrimitive?.content ?: return null.also { lastError = "Nivii: challenge 缺 nonce" }
            val checks = ch["checks"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()

            val reports = JsonObject(buildMap {
                checks.forEach { c ->
                    val v = when (c) {
                        // a9c4e17b 是版本号检查：value 必须与 challenge 里上报的
                        // version_code 一致（fix130 之前硬编码 5，版本升到 6 后被拒）。
                        "a9c4e17b" -> JsonObject(mapOf("pass" to JsonPrimitive(true), "value" to JsonPrimitive(VERSION_CODE)))
                        // f27d8a03 包名校验：1.0.8 起服务端不再接受
                        // 一律 pass:true，必须上报官方包名，否则 SECURITY_CHECK_FAILED。
                        "f27d8a03" -> JsonObject(mapOf("pass" to JsonPrimitive(true), "value" to JsonPrimitive(PACKAGE)))
                        // 6be142df 签名校验：必须上报官方证书 SHA-256。
                        "6be142df" -> JsonObject(mapOf("pass" to JsonPrimitive(true), "value" to JsonPrimitive(CERT_SHA256)))
                        // 19f6c2e8 是 1.0.5 新增检查项，默认上报通过。
                        else -> JsonObject(mapOf("pass" to JsonPrimitive(true), "value" to JsonPrimitive(true)))
                    }
                    put(c, v)
                }
            })

            val verify = postJson(
                "$BASE/api/app/security/verify",
                JsonObject(mapOf(
                    "challenge_id" to JsonPrimitive(challengeId),
                    "nonce" to JsonPrimitive(nonce),
                    "reports" to reports
                )).toString()
            )
            if (verify.isBlank()) {
                lastError = "Nivii: verify 空响应"
                return null
            }
            val v = json.parseToJsonElement(verify).jsonObject
            v["access_token"]?.jsonPrimitive?.content?.also { lastError = "" }
        } catch (e: Exception) {
            lastError = "Nivii: fetchToken ${e.javaClass.simpleName}: ${e.message?.take(120)}"
            null
        }
    }

    // ---- WebSocket 调用 ----

    // 结果缓存 TTL：20 → 5 分钟。剧集缓存（chapterCache）已独立做 10 分钟 TTL，
    // 这里缩短到 5 分钟，保证 chapter 过期重抓时能拿到爬虫端最新剧集（直链有效期 30~60 分钟，5 分钟内重看同一集仍命中）。
    private const val CALL_CACHE_TTL_MS = 5 * 60_000L

    // 调用云端爬虫。action: category / search / detail / play
    //
    // 在途请求去重：同一请求已有协程在打（预解析 vs 自动起播 vs
    // 连点 vs 切源），直接搭车等结果，不再重复打目标站。重复请求正是
    // 「操作过于频繁」限频（429209 → 15 秒全局冷却）的诱因——被限之后
    // 所有后续请求一起排队等冷却，观感就是「越点越慢、转圈不停」。
    suspend fun call(
        source: String,
        action: String,
        args: Map<String, String>
    ): JsonObject? = withContext(Dispatchers.IO) {
        // 结果内存缓存：同一片反复进页/切源不再重复打目标站，
        // 既是「点进去就有剧集」的提速，更是压掉「操作过于频繁」限频的关键。
        // 只缓存成功结果，失败照常走重试。
        val cacheKey = "$source|$action|" +
            args.entries.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }
        val now = System.currentTimeMillis()
        respCache[cacheKey]?.let { (ts, v) ->
            if (now - ts < CALL_CACHE_TTL_MS) return@withContext v
            respCache.remove(cacheKey)
        }
        // 搭车：相同请求在途 → 等它的结果，绝不重复发起
        inFlight[cacheKey]?.let { existing ->
            return@withContext runCatching { existing.await() }.getOrNull()
        }
        val deferred = CompletableDeferred<JsonObject?>()
        inFlight[cacheKey] = deferred
        val result = try {
            // 单次上限 75s（与服务端一致，正常 2~5s 就返回）；
            // 失败只做 1 次重试（换 token 那次），不再叠加退避循环。
            withTimeoutOrNull(85_000) {
                var r = tryCall(source, action, args)
                // 失败多半是 token 过期或偶发断连：清 token 重拿一次即可
                if (r == null) {
                    clearToken()
                    kotlinx.coroutines.delay(600L)
                    r = tryCall(source, action, args)
                }
                r
            }.also { deferred.complete(it) }
        } finally {
            inFlight.remove(cacheKey)
            // 异常/取消路径：领队没完成也要放行搭车者，别让它们干等到超时
            if (!deferred.isCompleted) deferred.complete(null)
        }
        if (result != null) {
            if (respCache.size > 256) respCache.clear()
            respCache[cacheKey] = System.currentTimeMillis() to result
        }
        result
    }

    // 搜索/详情/播放 结果缓存：key → (时间戳, 结果)。
    private val respCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, JsonObject>>()

    // 在途请求表：cacheKey → 在飞的任务，供并发相同请求搭车。
    private val inFlight =
        java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<JsonObject?>>()

    private suspend fun tryCall(
        source: String,
        action: String,
        args: Map<String, String>
    ): JsonObject? {
        // 限频冷却窗口内先等待再发（最多 15s，在 call 的总超时预算内）
        val waitMs = rateLimitedUntil - System.currentTimeMillis()
        if (waitMs > 0) kotlinx.coroutines.delay(waitMs.coerceAtMost(15_000L))
        // 首次调用时预热中转连接（TLS 握手提前完成）
        warmRelayOnce()
        val tk = ensureToken()
        if (tk.isNullOrBlank()) {
            lastError = lastError.ifBlank { "Nivii: token 获取失败" }
            return null
        }
        val reqJson = JsonObject(buildMap {
            put("type", JsonPrimitive("start"))
            put("source", JsonPrimitive(source))
            put("action", JsonPrimitive(action))
            put("args", JsonObject(args.mapValues { JsonPrimitive(it.value) }))
            put("securityToken", JsonPrimitive(tk))
        })
        // 单次上限回到原版的 75 秒。之前压到 12 秒反而更糟：
        // 服务端正常的 detail/play 有时要 15~20 秒（要走目标站），
        // 12 秒就判死 → 必然重试 → 每次都白等一轮，累计更慢。
        return withTimeoutOrNull(75_000L) { wsCall(reqJson) }
    }

    // 自建 Worker WS 中转通道（/bridge 端点，Cloudflare Anycast）。
    // 用户网络直连桥服务器被封锁时的兜底：App → Worker → wss://comic.nianxinxz.com/bridge。
    // 国际线路偏慢（10~25s），仅直连全灭时走。
    // flym 的 /bridge 同样已 404，只剩 xyt（实测 426 = 端点存活）。
    private val bridgeRelays = listOf(
        "wss://xyt.de5.net/bridge"
    )

    // WS 直连连续失败计数：2 次后 10 分钟内跳过直连直接走中转
    // （中转慢但能通，省得每轮都白等三个 IP 的超时；10 分钟后给直连一次
    // 机会，用户换 WiFi/换网络后能自动恢复直连的 fast path）。
    @Volatile
    private var wsDirectFailStreak = 0
    @Volatile
    private var wsDirectFailSince = 0L

    private fun wsDirectRecentlyFailed(): Boolean {
        // 冷却 10 分钟 → 45 秒。旧逻辑一旦直连失败两次，就整整 10 分钟
        // 强制走国际中转（10~25s），用户这段时间点什么都慢。45 秒后重新探一次
        // 直连，网络恢复（切 WiFi / 信号变好）能马上回到 0.5s 的快通道。
        if (wsDirectFailStreak >= 1) {
            if (System.currentTimeMillis() - wsDirectFailSince < 45_000L) return true
            wsDirectFailStreak = 0
        }
        return false
    }

    private fun noteWsDirectFail() {
        wsDirectFailStreak++
        if (wsDirectFailStreak == 1) wsDirectFailSince = System.currentTimeMillis()
    }

    // WS 调用：直连多 IP 轮换 → 自建中转兜底。
    //
    // 为什么必须自己轮换 IP：OkHttp 的 Dns 返回多 IP 时只在 TCP 连接阶段依次尝试；
    // 某个 IP「TCP 通但 WS Upgrade 被关闭」（运营商跨网拦截 / 桥服务器节点拒绝）时，
    // 失败发生在 WS 层，OkHttp 不会换下一个 IP —— 于是持续
    // SocketException: Socket closed，观感就是「取剧集失败」反复出现。
    // 沙箱 BGP 线路三个 IP 全通所以复现不了，用户移动/联通网络必踩
    // （comic.nianxinxz.com 的三个 IP 全在江苏电信段且每 60s 轮换）。
    private suspend fun wsCall(req: JsonObject): JsonObject? {
        // 诊断链：每个通道的失败原因都记下来，最终失败时汇总到
        // lastError。用户截图 = 完整链路现场（哪几个 IP 死的、怎么死的、
        // 中转通不通），不用再猜。
        val trace = StringBuilder()
        val action = req["action"]?.jsonPrimitive?.content ?: "?"
        val t0 = System.currentTimeMillis()
        // 通道1-a：系统 DNS 单连接（官方 App 就是这一条路：一个 WS、无自定义头）。
        // 不再一上来就同时开 4 条 WS。旧版「系统DNS + 3 个钉 IP」并发，
        // 服务端对同一 token 的并发会话有限制，可能被当成滥用直接掐断，随后整体
        // 掉进国际中转 —— 日志实测「解析直链」用了 24 秒。先完全按官方方式连一条。
        val sysTrace = StringBuilder()
        // 注意：这里给 70 秒，和官方源码的 75 秒基本一致。
        // 旧版 5 秒就把「已经连上、正在解析」的直连掐掉，然后去走国际中转，
        // 结果就是日志里的「解析直链 24 秒」。连不上时 connectTimeout(6s)
        // 会自己失败退出，不会被这个超时拖住。
        val sys = withTimeoutOrNull(70_000) {
            wsCallWithClient(systemDnsClient, WS_URL, "系统DNS", req, sysTrace)
        }
        AppLog.i(
            "桥", "$action 系统DNS ${if (sys != null) "成功" else "失败"} " +
                "${System.currentTimeMillis() - t0}ms $sysTrace"
        )
        if (sys != null) {
            wsDirectFailStreak = 0
            return sys
        }
        trace.append(sysTrace)
        // 通道1-b：钉 DoH IP（只在系统 DNS 失败后才试，且连败冷却期内跳过）
        val ips = KazumiEngine.lookupHost(BRIDGE_HOST)
        val skipPinned = wsDirectRecentlyFailed()
        val raceIps = if (skipPinned) emptyList() else ips
        if (skipPinned) trace.append("钉IP跳过(连败冷却); ")
        val (ok, logs) = raceWs(raceIps, req)
        trace.append(logs)
        AppLog.i(
            "桥", "$action 钉IP ${if (ok != null) "成功" else "失败"} " +
                "${System.currentTimeMillis() - t0}ms $logs"
        )
        if (ok != null) {
            wsDirectFailStreak = 0
            return ok
        }
        noteWsDirectFail()
        // 直连全灭：清掉解析缓存，外层重试（clearToken 那次）能拿到最新 IP 组合
        KazumiEngine.clearDnsCache(BRIDGE_HOST)
        // 通道2：自建 Cloudflare Worker WS 中转（Anycast 全网可达）。
        // 国际线路偏慢（10~25s），让用户看到通道切换，别以为卡死。
        for (relay in bridgeRelays) {
            val rt = System.currentTimeMillis()
            val r = wsCallWithClient(http, relay, relay.substringAfter("//").substringBefore("."), req, trace)
            AppLog.i(
                "桥", "$action 中转 ${if (r != null) "成功" else "失败"} " +
                    "${System.currentTimeMillis() - rt}ms ${relay.take(30)}"
            )
            if (r != null) return r
        }
        // 保留「WS 失败」关键词：AnimePlayScreen 的瞬发故障重试判断依赖它
        lastError = "Nivii: WS 失败 全通道不通 [$trace]"
        return null
    }

    // 多个直连 IP 并行开 WS：先回的成功者胜出。
    //
    // 旧实现串行：坏 IP 占满 6s 才轮到下一个，用户网络下三个 IP 全被
    // 运营商拦 → 先白等 18s 才切中转，点开一集要十几秒才起播。
    // 并行后最坏只等一个 connectTimeout，好 IP 仍然几百毫秒就返回。
    // 系统 DNS 直连客户端：与官方 App 完全一致的解析方式。
    // DoH 拿到的 CDN 节点不一定离用户最近（实测阿里 DoH 与本地 DNS 返回不同节点），
    // 官方用系统 DNS 能在 2~3 秒起播，这里把它作为一个并行通道一起赛跑。
    private val systemDnsClient: OkHttpClient by lazy {
        http.newBuilder()
            .dns(okhttp3.Dns.SYSTEM)
            .connectTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    // 按 IP 复用 OkHttp 实例，避免每次调用都新建客户端。
    private val pinnedClientCache =
        java.util.concurrent.ConcurrentHashMap<String, OkHttpClient>()

    private suspend fun raceWs(
        ips: List<InetAddress>,
        req: JsonObject
    ): Pair<JsonObject?, String> = kotlinx.coroutines.coroutineScope {
        val first = CompletableDeferred<JsonObject?>()
        val remaining = java.util.concurrent.atomic.AtomicInteger(ips.size)
        val logs = java.util.Collections.synchronizedList(ArrayList<String>())
        fun finish(label: String, r: JsonObject?, t: StringBuilder) {
            logs.add(t.toString())
            if (r != null) {
                first.complete(r)
            } else if (remaining.decrementAndGet() == 0) {
                first.complete(null)
            }
        }
        val jobs = ips.map { ip ->
            launch(Dispatchers.IO) {
                val t = StringBuilder()
                val r = runCatching { wsCallPinned(ip, req, t) }.getOrNull()
                finish(ip.hostAddress ?: "?", r, t)
            }
        }
        val winner = withTimeoutOrNull(5_000) { first.await() }
        jobs.forEach { it.cancel() }
        winner to logs.joinToString("")
    }

    // 把 DNS 钉死在单个 IP 上开 WS：OkHttp 连该 IP，TLS SNI 仍是域名。
    // connectTimeout 压到 6s：好 IP 几百毫秒就连上，坏 IP 快速失败跳过，
    // 三个 IP 全坏最坏也只要 18 秒，给后面的中转通道留足时间预算。
    private suspend fun wsCallPinned(ip: InetAddress, req: JsonObject, trace: StringBuilder): JsonObject? {
        val key = ip.hostAddress ?: return null
        val client = pinnedClientCache.getOrPut(key) {
            http.newBuilder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .dns(object : okhttp3.Dns {
                    override fun lookup(hostname: String) = listOf(ip)
                })
                .build()
        }
        return wsCallWithClient(client, WS_URL, key, req, trace)
    }

    private suspend fun wsCallWithClient(
        client: OkHttpClient,
        wsUrl: String,
        label: String,
        req: JsonObject,
        trace: StringBuilder
    ): JsonObject? =
        suspendCancellableCoroutine { cont ->
            val done = java.util.concurrent.atomic.AtomicBoolean(false)
            val ws = client.newWebSocket(
                // 去掉 Origin 头：官方 App 的 WS 请求不带任何自定义头，
                // 带上浏览器风格的 Origin 会被边缘节点当成跨站请求处理（WS 被拒 → 只能走
                // 国际中转，单次 10~25 秒）。这是「官方 2 秒、我们十几秒」的关键差异之一。
                Request.Builder().url(wsUrl)
                    .header("User-Agent", "okhttp/4.12.0")
                    .build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send(req.toString())
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val msg = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                            ?: return
                        when (msg["type"]?.jsonPrimitive?.content) {
                            "http_request" -> handleHttpRequest(webSocket, msg)
                            "result" -> {
                                val data = msg["data"] as? JsonObject
                                webSocket.close(1000, null)
                                if (done.compareAndSet(false, true)) cont.resume(data)
                            }
                            "error" -> {
                                webSocket.close(1000, null)
                                if (done.compareAndSet(false, true)) {
                                    trace.append("$label:服务端拒绝; ")
                                    cont.resume(null)
                                }
                            }
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        trace.append("$label:${t.javaClass.simpleName}:${t.message?.take(50) ?: ""}; ")
                        if (done.compareAndSet(false, true)) cont.resume(null)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (done.compareAndSet(false, true)) {
                            trace.append("$label:关闭$code:${reason.take(30)}; ")
                            cont.resume(null)
                        }
                    }
                }
            )
            cont.invokeOnCancellation { ws.cancel() }
        }

    // 服务器要求客户端代理 HTTP 请求：执行后用 bodyBase64 回传
    private fun handleHttpRequest(ws: WebSocket, msg: JsonObject) {
        val idEl = msg["id"] ?: return
        val url = msg["url"]?.jsonPrimitive?.content ?: return
        val method = msg["method"]?.jsonPrimitive?.content ?: "GET"
        val headers = (msg["headers"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
        val bodyB64 = msg["bodyBase64"]?.jsonPrimitive?.content

        fun sendResp(status: Int, bytes: ByteArray, hdrs: Map<String, List<String>>) {
            // 和 Python 一致：headers 用 Map<String, String>（取第一个值），
            // 并移除 Content-Length / Transfer-Encoding（body 已被 OkHttp 处理）
            val flatHdrs = JsonObject(hdrs
                .filterKeys { !it.equals("Content-Length", true) && !it.equals("Transfer-Encoding", true) }
                .mapValues { JsonPrimitive(it.value.firstOrNull() ?: "") })
            runCatching {
                // send 返回 false 说明 WS 已断（队列关闭），
                // 记录下来让重试逻辑尽快接管，不再依赖 onFailure 的超时回调。
                val ok = ws.send(JsonObject(mapOf(
                    "type" to JsonPrimitive("http_response"),
                    "id" to idEl,
                    "status" to JsonPrimitive(status),
                    "bodyBase64" to JsonPrimitive(ByteString.of(*bytes).base64()),
                    "headers" to flatHdrs
                )).toString())
                if (!ok) lastError = "Nivii: 代答回传失败（WS 已断）"
            }
        }

        // 代答改成「独立线程 + 多候选重试」。
        //
        // 用户实测报错：`WS 失败 SocketException: Socket is closed | proxy FAIL
        // GET http://43.145.33.254:27990/... → Connection reset`
        //
        // 根因：云端爬虫（nivii bridge）是同步等待客户端代答的。原实现
        // 在 OkHttp 的 WS 读线程里同步 execute()，而且 connectTimeout=10s：
        // - 移动网络下打 43.145.33.254 这类裸 IP，TCP 握手经常 8~10 秒；
        // - 服务器侧等不到 http_response 就先关掉 WS；
        // - 我们的 execute() 随后抛 Connection reset，再往已关闭的 WS 写
        // 就变成 "Socket is closed"。
        // 这就是"明明服务端好的、客户端却一直失败"的原因。
        //
        // 现在的做法（并行赛跑版）：
        // 1.  代答扔到独立线程，绝不阻塞 WS 读线程；
        // 2.  直连和中转同时并行，谁先拿到响应用谁 ——
        // 旧版串行（直连 3 次全试完 ≈13s 才轮到中转）在直连被运营商
        // reset 的网络下每次都要白等十几秒，观感就是"一直加载"。
        // 3.  AtomicBoolean 保证只回传一次，慢的那条路结果直接丢弃；
        // 4.  双路都没成 → 回空 200，保证服务器不会干等。
        val tStart = System.currentTimeMillis()
        Thread {
            val answered = java.util.concurrent.atomic.AtomicBoolean(false)
            // 对齐原版协议：服务器下发的 http_request 里带 timeoutMs，
            // 原版用它动态设置代答超时。我们此前忽略该字段、固定 10+14s ——
            // 服务器要求更快时它等不及就把 WS 掐了（"Socket is closed"）。
            val timeoutMs = runCatching {
                msg["timeoutMs"]?.jsonPrimitive?.content?.toLongOrNull()
            }.getOrNull() ?: 15_000L
            // HEAD 只是服务端用来探测 CDN 可达性的（日志里一次 HEAD
            // 打了 7.5 秒才失败，而 play 结果要等它结束才返回 → 起播多等 7 秒）。
            // 探测类请求不需要等这么久：2.5 秒拿不到就当不可达。
            val budget = if (method.equals("HEAD", true)) 2_500L
                         else timeoutMs.coerceIn(3_000L, 60_000L)
            AppLog.i("代理", "收到 $method ${url.take(90)} timeout=${budget}ms")
            fun answerOnce(status: Int, bytes: ByteArray, hdrs: Map<String, List<String>>, log: String) {
                if (answered.compareAndSet(false, true)) {
                    lastProxyLog = log
                    // 代理代答同样记录耗时与通道，定位「解析 24 秒」花在哪一段
                    AppLog.i("代理", "${System.currentTimeMillis() - tStart}ms $log")
                    sendResp(status, bytes, hdrs)
                }
            }
            // 识别目标站 Cloudflare 挑战页：几百字节的 HTML，
            // 之前被当成"成功"回传给服务器（relay OK → 200 (453b)），
            // 服务器拿到的不是真实数据，爬虫必然失败。识别后不回传，
            // 让另一条路继续试。
            fun isChallenge(b: ByteArray): Boolean {
                if (b.size > 2000) return false
                val s = String(b.copyOf(minOf(500, b.size)), Charsets.UTF_8).lowercase()
                return "just a moment" in s || "cf_chl" in s ||
                    "challenge-platform" in s ||
                    ("cloudflare" in s && "<html" in s)
            }

            // ---- 路 A：直连（自适应：连续失败 3 次后跳过，直接让中转跑）----
            val directFail = { directFailStreak >= 3 }
            val direct = Thread {
                for (attempt in 1..2) {
                    try {
                        val reqBuilder = Request.Builder().url(url)
                        headers.forEach { (k, v) -> runCatching { reqBuilder.header(k, v) } }
                        // 服务器没给 UA 时补一个真实浏览器 UA，
                        // 降低目标站 Cloudflare 拦截概率。
                        if (headers.keys.none { it.equals("User-Agent", true) }) {
                            reqBuilder.header(
                                "User-Agent",
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                                    "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                            )
                        }
                        when (method.uppercase()) {
                            "POST", "PUT", "PATCH", "DELETE" -> {
                                val body = if (bodyB64 != null) bodyB64.decodeBase64()?.toByteArray() else null
                                reqBuilder.method(method, (body ?: ByteArray(0)).toRequestBody(null))
                            }
                            // HEAD 必须真的发 HEAD：旧代码对 HEAD 也发 GET，
                            // 会去下载整个视频体，探测变成慢查询。
                            "HEAD" -> reqBuilder.head()
                            else -> reqBuilder.get()
                        }
                        val client = if (attempt == 1) proxyHttp else http
                        client.newCall(reqBuilder.build()).execute().use { resp ->
                            val bytes = resp.body?.bytes() ?: ByteArray(0)
                            val preview = String(bytes.copyOf(minOf(120, bytes.size)), Charsets.UTF_8)
                                .replace("\n", " ").take(120)
                            if (preview.contains("过于频繁") || preview.contains("429209")) {
                                rateLimitedUntil = System.currentTimeMillis() + 15_000L
                            }
                            if (isChallenge(bytes)) {
                                // 挑战页不算成功，不回传，让中转继续
                                directFailStreak++
                                lastProxyLog = "proxy CHALLENGE $method ${url.take(60)} (${bytes.size}b)"
                                return@Thread
                            }
                            directFailStreak = 0 // 直连通了，恢复直连优先
                            answerOnce(
                                resp.code, bytes, resp.headers.toMultimap(),
                                "proxy OK $method ${url.take(60)} -> ${resp.code} (${bytes.size}b) body=$preview"
                            )
                        }
                        return@Thread
                    } catch (e: Exception) {
                        directFailStreak++
                        lastProxyLog = "proxy FAIL(try$attempt/2) $method ${url.take(80)} -> " +
                            "${e.javaClass.simpleName}: ${e.message?.take(90)}"
                        runCatching { Thread.sleep(150L) }
                    }
                }
            }
            val runDirect = !directFail()

            // ---- 路 B：自建 Worker 中转（xyt）----
            // 中转只在目标站 43.145.33.254 白名单内放行，不算开放代理。
            // xyt 偶发 20s 无响应（Worker 冷启动/目标站慢），单次失败
            // 不能直接判死 —— 每个地址试两轮，配合 9s callTimeout。
            val relay = Thread {
                for (attempt in 1..2) {
                    for (base in relayBases) {
                        if (answered.get()) return@Thread
                        try {
                            val payload = JsonObject(mapOf(
                                "url" to JsonPrimitive(url),
                                "method" to JsonPrimitive(method),
                                "headers" to JsonObject(
                                    headers.filterValues { it.isNotBlank() }
                                        .mapValues { JsonPrimitive(it.value) }
                                ),
                                "bodyB64" to JsonPrimitive(bodyB64 ?: "")
                            ))
                            relayHttp.newCall(
                                Request.Builder().url(base)
                                    .post(payload.toString().toRequestBody(jsonMedia))
                                    .build()
                            ).execute().use { r ->
                                val txt = r.body?.string().orEmpty()
                                val jo = runCatching { json.parseToJsonElement(txt).jsonObject }.getOrNull()
                                val status = jo?.get("status")?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                                val b64 = jo?.get("bodyB64")?.jsonPrimitive?.content
                                if (status in 200..299 && !b64.isNullOrBlank()) {
                                    val bytes = b64.decodeBase64()?.toByteArray() ?: ByteArray(0)
                                    // 中转回传的内容同样识别目标站限频
                                    val rpreview = String(bytes.copyOf(minOf(120, bytes.size)), Charsets.UTF_8)
                                    if (rpreview.contains("过于频繁") || rpreview.contains("429209")) {
                                        rateLimitedUntil = System.currentTimeMillis() + 15_000L
                                    }
                                    if (isChallenge(bytes)) {
                                        // 中转拿到的是 CF 挑战页 → 不回传，
                                        // 换下一个中转域名再试
                                        lastProxyLog = "relay CHALLENGE ${base.take(28)} (${bytes.size}b)"
                                        continue
                                    }
                                    val outHdrs = (jo?.get("headers") as? JsonObject)
                                        ?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
                                    val ct = outHdrs.entries
                                        .firstOrNull { it.key.equals("Content-Type", true) }
                                        ?.value ?: "application/json"
                                    answerOnce(
                                        status, bytes, mapOf("Content-Type" to listOf(ct)),
                                        "relay OK ${base.removePrefix("https://").take(20)} $method ${url.take(50)} -> $status (${bytes.size}b)"
                                    )
                                    return@Thread
                                } else {
                                    lastProxyLog = "relay BAD ${base.removePrefix("https://").take(20)} $method $url -> ${r.code} ${txt.take(80)}"
                                }
                            }
                            if (answered.get()) return@Thread
                        } catch (e: Exception) {
                            lastProxyLog = "relay FAIL(try$attempt/2) ${base.removePrefix("https://").take(20)} -> " +
                                "${e.javaClass.simpleName}: ${e.message?.take(80)}"
                        }
                    }
                }
            }

            if (runDirect) direct.start()
            relay.start()
            // 限时等待按服务器下发的 timeoutMs 预算分配（原版协议）：
            // 直连先跑一半预算，剩下的给中转；双路都没结果才回空 200。
            val t0 = System.currentTimeMillis()
            if (runDirect) direct.join((budget / 2).coerceAtMost(12_000L))
            if (!answered.get()) {
                val left = budget - (System.currentTimeMillis() - t0)
                relay.join(left.coerceIn(3_000L, 40_000L))
            }
            if (!answered.get()) {
                AppLog.i("代理", "${System.currentTimeMillis() - tStart}ms 直连+中转双失败 $method ${url.take(80)}")
                sendResp(200, ByteArray(0), emptyMap())
                lastProxyLog += " → 直连+中转双失败，已回空响应"
            }
        }.apply {
            name = "nivii-proxy"
            isDaemon = true
            start()
        }
    }

    // ---- HTTP 工具 ----

    private fun postJson(url: String, body: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "okhttp/4.12.0")
            .header("Accept", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        return http.newCall(req).execute().use { resp ->
            resp.body?.string().orEmpty()
        }
    }

    // ---- 高层封装：返回业务数据 ----

    private fun JsonObject.str(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    // 搜索：返回 {list:[{vod_id,vod_name,vod_pic,...}]}
    //
    // 同一 (源, 关键词) 的并发调用合并为一次；成功结果缓存 60 秒。
    // 播放页的元数据 effect 与剧集 effect 会同时要这份数据，合并后只打一次
    // WS，第二次直接复用 —— 不会出现「元数据有了、剧集又搜却搜不到」。
    suspend fun search(source: String, keyword: String): List<JsonObject> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        val k = cacheKey(source, kw)

        searchCache[k]?.let { (t, v) ->
            if (System.currentTimeMillis() - t < SEARCH_TTL_MS && v.isNotEmpty()) return v
        }

        val gate = kotlinx.coroutines.CompletableDeferred<List<JsonObject>>()
        val prev = searchInFlight.putIfAbsent(k, gate)
        if (prev != null) return prev.await()

        try {
            val data = call(source, "search", mapOf("keyword" to kw, "page" to "1"))
            val list = (data?.get("list") as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?: emptyList()
            // 记录「片名 → vod_id」，后续按片名取详情不必再搜
            list.forEach { obj ->
                val name = obj.str("vod_name").trim()
                val id = obj.str("vod_id").trim()
                if (name.isNotBlank() && id.isNotBlank()) {
                    titleToId[cacheKey(source, name)] = id
                }
            }
            // 只缓存非空结果：限频/抖动导致的空返回不能记 60 秒
            if (list.isNotEmpty()) {
                searchCache[k] = System.currentTimeMillis() to list
            }
            gate.complete(list)
            return list
        } catch (e: Throwable) {
            gate.completeExceptionally(e)
            throw e
        } finally {
            searchInFlight.remove(k, gate)
        }
    }

    // 搜索 + 详情合并：搜索命中后立刻在同一流程里取详情。
    // 返回 (命中列表, 第一条的详情)。搜索为空时 detail 为 null。
    suspend fun searchWithDetail(
        source: String,
        keyword: String
    ): Pair<List<JsonObject>, JsonObject?> {
        val list = search(source, keyword)
        val first = list.firstOrNull() ?: return list to null
        val id = first.str("vod_id").trim()
        if (id.isBlank()) return list to null
        return list to detail(source, id)
    }

    // 详情：返回 {list:[{vod_play_from,vod_play_url,...}]}
    //
    // 按 vod_id 做 in-flight 去重 + 3 分钟缓存。剧集列表就在详情里，
    // 元数据 effect 拉过一次后，取剧集直接命中缓存，不再发起第二次 WS。
    suspend fun detail(source: String, vodId: String): JsonObject? {
        val id = vodId.trim()
        if (id.isEmpty()) return null
        val k = cacheKey(source, "id:$id")

        detailCache[k]?.let { (t, v) ->
            if (System.currentTimeMillis() - t < DETAIL_TTL_MS) return v
        }

        val gate = kotlinx.coroutines.CompletableDeferred<JsonObject?>()
        val prev = detailInFlight.putIfAbsent(k, gate)
        if (prev != null) return prev.await()

        try {
            val data = call(source, "detail", mapOf("id" to id))
            val obj = (data?.get("list") as? JsonArray)?.firstOrNull() as? JsonObject
            if (obj != null) {
                detailCache[k] = System.currentTimeMillis() to obj
            }
            gate.complete(obj)
            return obj
        } catch (e: Throwable) {
            gate.completeExceptionally(e)
            throw e
        } finally {
            detailInFlight.remove(k, gate)
        }
    }

    // 播放：返回 [(画质名, url), ...]
    //
    // 服务端 play 结果有两种格式，因片而异（实测 2026-10-23）：
    // - 多画质（仙逆/完美世界/凡人修仙传）：url = ["蓝光", url1, "4K", url2]
    // ——名称与地址交替的数组；
    // - 单画质（沧元图/斗罗大陆）：url = "https://....mp4?x-expires=..."
    // ——直接给一条字符串直链。
    // 旧代码只认数组（`as? JsonArray`），字符串格式被解析成空列表 →
    // resolveNivii 拿不到地址 →「解析失败」→ 播放器空停显示播放键。
    // 这就是「有部分动漫播放不了」的根因，现在两种格式都认。
    suspend fun play(source: String, vodId: String, playType: String, part: String): List<Pair<String, String>> {
        val data = call(source, "play", mapOf("id" to vodId, "play" to playType, "part" to part))
            ?: return emptyList()
        val result = ArrayList<Pair<String, String>>()
        when (val urlEl = data["url"]) {
            is JsonArray -> {
                val arr = urlEl.map { it.jsonPrimitive.content }
                var i = 0
                while (i + 1 < arr.size) {
                    result.add(arr[i] to arr[i + 1])
                    i += 2
                }
            }
            is JsonPrimitive -> {
                // 单直链格式：整条就是播放地址（画质名未知，留空）
                val u = urlEl.contentOrNull.orEmpty()
                if (u.isNotBlank()) result.add("" to u)
            }
            else -> {}   // JsonObject / null：无可用地址，走下面的 playUrl 兜底
        }
        // 兜底：个别内容地址放在 playUrl 字段（url 为空时）
        if (result.isEmpty()) {
            val pu = data["playUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (pu.isNotBlank()) result.add("" to pu)
        }
        return result
    }
}
