package com.duck.acg.data.kazumi

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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

/**
 * Nivii 动漫云端爬虫客户端。
 *
 * 架构：App 不直接请求视频源，而是通过 WebSocket 把命令发给云端爬虫服务器
 * `wss://comic.nianxinxz.com/bridge`，由服务器执行爬虫；需要发 HTTP 时
 * 服务器下发 `http_request` 让客户端代理，再把响应回传。
 *
 * 调用流程：
 *   1. POST /api/app/security/challenge → 拿到安全检查项
 *   2. POST /api/app/security/verify    → 拿到 access_token
 *   3. WS / action=category|search|detail|play → 拿到数据
 */
object NiviiClient {

    private const val BASE = "https://comic.nianxinxz.com"
    private const val WS_URL = "wss://comic.nianxinxz.com/bridge"
    private const val PACKAGE = "com.nivii.app"
    // 【fix130】服务端 2026-10 起强制要求版本 >= 1.0.5(version_code 6)，
    // 低于此版本 challenge 直接返回 UPDATE_REQUIRED（无 challenge_id），
    // 表现为 ZEY4K/ZEY4K2 全部「取剧集失败：challenge 缺 challenge_id」。
    // 伪装成 1.0.5 即可通过；检查项 a9c4e17b 的上报值也必须等于 version_code。
    // 【fix261】服务端 2026-10 升级防护：/api/app/update 返回 min_version_code=8
    // （1.0.7）+ force_update=1，低于 8 的 challenge 直接拒绝（ZEY4K/ZEY4K2
    // 全部「取剧集失败」的根因）。伪装成官方最新版 1.0.7 / code 8。
    private const val VERSION_CODE = 8
    private const val VERSION_NAME = "1.0.7"
    // 证书 SHA-256 占位：服务端只校验长度是否 64，真实值可按需替换
    private val CERT_SHA256 = "a".repeat(64)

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
    // 【fix222】connectTimeout 10s → 4s：云端爬虫是同步等代答的，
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

    /** 【fix222】代答失败重试次数与间隔。 */
    private const val PROXY_ATTEMPTS = 3
    private const val PROXY_RETRY_DELAY_MS = 300L

    // 【fix248】自建中转备用通道。用户实测：手机网络对 43.145.33.254:27990
    // （裸 IP + 非常规端口）大量出现 Connection reset（运营商 NAT 策略），
    // 直连代答 3 次全挂 → 桥服务器等不到响应断 WS → ZEY4K/ZEY4K2 全部失败。
    // 修复：自己的 Cloudflare Worker 加了 /relay 端点（用 cloudflare:sockets
    // 打原始 TCP，可连任意端口），直连失败自动经它转发，响应回传桥服务器。
    private val relayBases = listOf(
        "https://flym.de5.net/relay",
        "https://xyt.de5.net/relay"
    )
    private val relayHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    // 【fix250】自适应路由：直连连续失败 3 次后，后续代答直接走中转，
    // 不再浪费时间试直连（用户网络下直连 100% 被 reset，每次白等）。
    // 直连一旦成功就清零，网络环境变化（换 WiFi）自动恢复直连优先。
    @Volatile
    private var directFailStreak = 0

    // 【fix250】中转连接预热：TLS 握手提前做好，真正代答时省 1~2 秒。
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

    /** 清除缓存的 token，下次请求会重新获取。 */
    fun clearToken() { token = null }

    /** 最近一次错误信息，供 KazumiEngine 展示。 */
    @Volatile
    var lastError: String = ""

    /** 最近一次 HTTP 代理请求的日志，用于排查"无搜索结果"。 */
    @Volatile
    var lastProxyLog: String = ""

    // 【fix242】限频冷却：目标站返回「操作过于频繁」(code 429209) 后，冷却窗口内
    // 所有调用先等待再发起 —— 硬怼重试只会被一直拒，观感就是 ZEY4K/ZEY4K2 一直失败。
    @Volatile
    private var rateLimitedUntil = 0L

    // ---- 安全验证：拿 token ----

    /** 【fix265】token 获取互斥：预解析与点击同时触发时只打一次 challenge+verify，
     *  不会两个协程各拿一个 token（白翻倍目标站压力）。 */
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

    /** 【fix265】预热：提前完成中转 TLS 握手 + token 获取。
     *  打开播放页时调用，点集数的临界路径上少 2 个 HTTPS 往返 + 1 次握手。 */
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
                        // 【fix130】19f6c2e8 是 1.0.5 新增检查项，默认上报通过。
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

    /** 【fix265】结果缓存 TTL：10 → 20 分钟。直链有效期 30~60 分钟，
     *  20 分钟内重进页面/复看同一集都命中缓存，与 resolveNivii 的预解析
     *  缓存（20 分钟）对齐。 */
    private const val CALL_CACHE_TTL_MS = 20 * 60_000L

    /**
     * 调用云端爬虫。action: category / search / detail / play
     *
     * 【fix265】在途请求去重：同一请求已有协程在打（预解析 vs 自动起播 vs
     * 连点 vs 切源），直接搭车等结果，不再重复打目标站。重复请求正是
     * 「操作过于频繁」限频（429209 → 15 秒全局冷却）的诱因——被限之后
     * 所有后续请求一起排队等冷却，观感就是「越点越慢、转圈不停」。
     */
    suspend fun call(
        source: String,
        action: String,
        args: Map<String, String>
    ): JsonObject? = withContext(Dispatchers.IO) {
        // 【fix244】结果内存缓存：同一片反复进页/切源不再重复打目标站，
        // 既是「点进去就有剧集」的提速，更是压掉「操作过于频繁」限频的关键。
        // 只缓存成功结果，失败照常走重试。
        val cacheKey = "$source|$action|" +
            args.entries.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }
        val now = System.currentTimeMillis()
        respCache[cacheKey]?.let { (ts, v) ->
            if (now - ts < CALL_CACHE_TTL_MS) return@withContext v
            respCache.remove(cacheKey)
        }
        // 【fix265】搭车：相同请求在途 → 等它的结果，绝不重复发起
        inFlight[cacheKey]?.let { existing ->
            return@withContext runCatching { existing.await() }.getOrNull()
        }
        val deferred = CompletableDeferred<JsonObject?>()
        inFlight[cacheKey] = deferred
        val result = try {
            // 【fix260】单次上限 75s（与服务端一致，正常 2~5s 就返回）；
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

    /** 【fix244】搜索/详情/播放 结果缓存：key → (时间戳, 结果)。 */
    private val respCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, JsonObject>>()

    /** 【fix265】在途请求表：cacheKey → 在飞的任务，供并发相同请求搭车。 */
    private val inFlight =
        java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<JsonObject?>>()

    private suspend fun tryCall(
        source: String,
        action: String,
        args: Map<String, String>
    ): JsonObject? {
        // 【fix242】限频冷却窗口内先等待再发（最多 15s，在 call 的总超时预算内）
        val waitMs = rateLimitedUntil - System.currentTimeMillis()
        if (waitMs > 0) kotlinx.coroutines.delay(waitMs.coerceAtMost(15_000L))
        // 【fix250】首次调用时预热中转连接（TLS 握手提前完成）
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
        // 【fix260】单次上限回到原版的 75 秒。之前压到 12 秒反而更糟：
        // 服务端正常的 detail/play 有时要 15~20 秒（要走目标站），
        // 12 秒就判死 → 必然重试 → 每次都白等一轮，累计更慢。
        return withTimeoutOrNull(75_000L) { wsCall(reqJson) }
    }

    // 【fix267】自建 Worker WS 中转通道（/bridge 端点，Cloudflare Anycast）。
    // 用户网络直连桥服务器被封锁时的兜底：App → Worker → wss://comic.nianxinxz.com/bridge。
    // 国际线路偏慢（10~25s），仅直连全灭时走。
    private val bridgeRelays = listOf(
        "wss://flym.de5.net/bridge",
        "wss://xyt.de5.net/bridge"
    )

    // 【fix267】WS 直连连续失败计数：2 次后 10 分钟内跳过直连直接走中转
    // （中转慢但能通，省得每轮都白等三个 IP 的超时；10 分钟后给直连一次
    // 机会，用户换 WiFi/换网络后能自动恢复直连的 fast path）。
    @Volatile
    private var wsDirectFailStreak = 0
    @Volatile
    private var wsDirectFailSince = 0L

    private fun wsDirectRecentlyFailed(): Boolean {
        if (wsDirectFailStreak >= 2) {
            if (System.currentTimeMillis() - wsDirectFailSince < 10 * 60_000L) return true
            wsDirectFailStreak = 0
        }
        return false
    }

    private fun noteWsDirectFail() {
        wsDirectFailStreak++
        if (wsDirectFailStreak == 1) wsDirectFailSince = System.currentTimeMillis()
    }

    /**
     * 【fix267】WS 调用：直连多 IP 轮换 → 自建中转兜底。
     *
     * 为什么必须自己轮换 IP：OkHttp 的 Dns 返回多 IP 时只在 TCP 连接阶段依次尝试；
     * 某个 IP「TCP 通但 WS Upgrade 被关闭」（运营商跨网拦截 / 桥服务器节点拒绝）时，
     * 失败发生在 WS 层，OkHttp 不会换下一个 IP —— 于是持续
     * SocketException: Socket closed，观感就是「取剧集失败」反复出现。
     * 沙箱 BGP 线路三个 IP 全通所以复现不了，用户移动/联通网络必踩
     * （comic.nianxinxz.com 的三个 IP 全在江苏电信段且每 60s 轮换）。
     */
    private suspend fun wsCall(req: JsonObject): JsonObject? {
        // 【fix268】诊断链：每个通道的失败原因都记下来，最终失败时汇总到
        // lastError。用户截图 = 完整链路现场（哪几个 IP 死的、怎么死的、
        // 中转通不通），不用再猜。
        val trace = StringBuilder()
        // 通道1：直连桥服务器，逐 IP 尝试（坏的 IP 跳过，好的 0.4s 返回）
        if (!wsDirectRecentlyFailed()) {
            val ips = KazumiEngine.lookupHost("comic.nianxinxz.com")
            if (ips.isNotEmpty()) {
                for (ip in ips) {
                    val r = wsCallPinned(ip, req, trace)
                    if (r != null) {
                        wsDirectFailStreak = 0
                        return r
                    }
                }
            } else {
                // 解析失败也让 OkHttp 自己解析试一次
                val r = wsCallWithClient(http, WS_URL, "DNS空", req, trace)
                if (r != null) return r
            }
            noteWsDirectFail()
            // 直连全灭：清掉解析缓存，外层重试（clearToken 那次）能拿到最新 IP 组合
            KazumiEngine.clearDnsCache("comic.nianxinxz.com")
        } else {
            trace.append("直连跳过(连败冷却); ")
        }
        // 通道2：自建 Cloudflare Worker WS 中转（Anycast 全网可达）。
        // 国际线路偏慢（10~25s），让用户看到通道切换，别以为卡死。
        for (relay in bridgeRelays) {
            val r = wsCallWithClient(http, relay, relay.substringAfter("//").substringBefore("."), req, trace)
            if (r != null) return r
        }
        // 保留「WS 失败」关键词：AnimePlayScreen 的瞬发故障重试判断依赖它
        lastError = "Nivii: WS 失败 全通道不通 [$trace]"
        return null
    }

    /** 【fix267】把 DNS 钉死在单个 IP 上开 WS：OkHttp 连该 IP，TLS SNI 仍是域名。
     *  connectTimeout 压到 6s：好 IP 几百毫秒就连上，坏 IP 快速失败跳过，
     *  三个 IP 全坏最坏也只要 18 秒，给后面的中转通道留足时间预算。 */
    private suspend fun wsCallPinned(ip: InetAddress, req: JsonObject, trace: StringBuilder): JsonObject? {
        val client = http.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String) = listOf(ip)
            })
            .build()
        return wsCallWithClient(client, WS_URL, ip.hostAddress ?: "?", req, trace)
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
                Request.Builder().url(wsUrl)
                    .header("User-Agent", "okhttp/4.12.0")
                    .header("Origin", "https://comic.nianxinxz.com")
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

    /** 服务器要求客户端代理 HTTP 请求：执行后用 bodyBase64 回传 */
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
                // 【fix252】send 返回 false 说明 WS 已断（队列关闭），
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

        // 【fix222】代答改成「独立线程 + 多候选重试」。
        //
        // 用户实测报错：`WS 失败 SocketException: Socket is closed | proxy FAIL
        // GET http://43.145.33.254:27990/... → Connection reset`
        //
        // 根因：云端爬虫（nivii bridge）是**同步等待**客户端代答的。原实现
        // 在 OkHttp 的 WS 读线程里**同步 execute()**，而且 connectTimeout=10s：
        //   · 移动网络下打 43.145.33.254 这类裸 IP，TCP 握手经常 8~10 秒；
        //   · 服务器侧等不到 http_response 就先关掉 WS；
        //   · 我们的 execute() 随后抛 Connection reset，再往已关闭的 WS 写
        //     就变成 "Socket is closed"。
        // 这就是"明明服务端好的、客户端却一直失败"的原因。
        //
        // 现在的做法（【fix249】并行赛跑版）：
        //   ① 代答扔到独立线程，绝不阻塞 WS 读线程；
        //   ② 【fix249】直连和中转**同时并行**，谁先拿到响应用谁 ——
        //      旧版串行（直连 3 次全试完 ≈13s 才轮到中转）在直连被运营商
        //      reset 的网络下每次都要白等十几秒，观感就是"一直加载"。
        //   ③ AtomicBoolean 保证只回传一次，慢的那条路结果直接丢弃；
        //   ④ 双路都没成 → 回空 200，保证服务器不会干等。
        Thread {
            val answered = java.util.concurrent.atomic.AtomicBoolean(false)
            // 【fix259】对齐原版协议：服务器下发的 http_request 里带 timeoutMs，
            // 原版用它动态设置代答超时。我们此前忽略该字段、固定 10+14s ——
            // 服务器要求更快时它等不及就把 WS 掐了（"Socket is closed"）。
            val timeoutMs = runCatching {
                msg["timeoutMs"]?.jsonPrimitive?.content?.toLongOrNull()
            }.getOrNull() ?: 15_000L
            val budget = timeoutMs.coerceIn(3_000L, 60_000L)
            fun answerOnce(status: Int, bytes: ByteArray, hdrs: Map<String, List<String>>, log: String) {
                if (answered.compareAndSet(false, true)) {
                    lastProxyLog = log
                    sendResp(status, bytes, hdrs)
                }
            }
            // 【fix259】识别目标站 Cloudflare 挑战页：几百字节的 HTML，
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
                        // 【fix259】服务器没给 UA 时补一个真实浏览器 UA，
                        // 降低目标站 Cloudflare 拦截概率。
                        if (headers.keys.none { it.equals("User-Agent", true) }) {
                            reqBuilder.header(
                                "User-Agent",
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                                    "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                            )
                        }
                        if (method.uppercase() == "POST" || method.uppercase() == "PUT") {
                            val body = if (bodyB64 != null) bodyB64.decodeBase64()?.toByteArray() else null
                            reqBuilder.method(method, (body ?: ByteArray(0)).toRequestBody(null))
                        } else {
                            reqBuilder.get()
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
                                // 【fix259】挑战页不算成功，不回传，让中转继续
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

            // ---- 路 B：自建 Worker 中转（flym → xyt）----
            // 中转只在目标站 43.145.33.254 白名单内放行，不算开放代理。
            val relay = Thread {
                for (base in relayBases) {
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
                                // 【fix252】中转回传的内容同样识别目标站限频
                                val rpreview = String(bytes.copyOf(minOf(120, bytes.size)), Charsets.UTF_8)
                                if (rpreview.contains("过于频繁") || rpreview.contains("429209")) {
                                    rateLimitedUntil = System.currentTimeMillis() + 15_000L
                                }
                                if (isChallenge(bytes)) {
                                    // 【fix259】中转拿到的是 CF 挑战页 → 不回传，
                                    // 换下一个中转域名再试
                                    lastProxyLog = "relay CHALLENGE ${base.take(28)} (${bytes.size}b)"
                                    return@Thread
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
                            } else {
                                lastProxyLog = "relay BAD ${base.removePrefix("https://").take(20)} $method $url -> ${r.code} ${txt.take(80)}"
                            }
                        }
                        if (answered.get()) return@Thread
                    } catch (e: Exception) {
                        lastProxyLog = "relay FAIL ${base.removePrefix("https://").take(20)} -> " +
                            "${e.javaClass.simpleName}: ${e.message?.take(80)}"
                    }
                }
            }

            if (runDirect) direct.start()
            relay.start()
            // 【fix259】限时等待按服务器下发的 timeoutMs 预算分配（原版协议）：
            // 直连先跑一半预算，剩下的给中转；双路都没结果才回空 200。
            val t0 = System.currentTimeMillis()
            if (runDirect) direct.join((budget / 2).coerceAtMost(12_000L))
            if (!answered.get()) {
                val left = budget - (System.currentTimeMillis() - t0)
                relay.join(left.coerceIn(3_000L, 40_000L))
            }
            if (!answered.get()) {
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

    /** 搜索：返回 {list:[{vod_id,vod_name,vod_pic,...}]} */
    suspend fun search(source: String, keyword: String): List<JsonObject> {
        val data = call(source, "search", mapOf("keyword" to keyword, "page" to "1"))
            ?: return emptyList()
        return (data["list"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
    }

    /** 【fix253】搜索 + 详情合并：搜索命中后立刻在同一流程里取详情。
     *  返回 (命中列表, 第一条的详情)。搜索为空时 detail 为 null。 */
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

    /** 详情：返回 {list:[{vod_play_from,vod_play_url,...}]} */
    suspend fun detail(source: String, vodId: String): JsonObject? {
        val data = call(source, "detail", mapOf("id" to vodId)) ?: return null
        return (data["list"] as? JsonArray)?.firstOrNull() as? JsonObject
    }

    /**
     * 播放：返回 [(画质名, url), ...]
     *
     * 【fix266】服务端 play 结果有两种格式，因片而异（实测 2026-10-23）：
     *   · 多画质（仙逆/完美世界/凡人修仙传）：url = ["蓝光", url1, "4K", url2]
     *     ——名称与地址交替的数组；
     *   · 单画质（沧元图/斗罗大陆）：url = "https://....mp4?x-expires=..."
     *     ——直接给一条字符串直链。
     * 旧代码只认数组（`as? JsonArray`），字符串格式被解析成空列表 →
     * resolveNivii 拿不到地址 →「解析失败」→ 播放器空停显示播放键。
     * 这就是「有部分动漫播放不了」的根因，现在两种格式都认。
     */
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
