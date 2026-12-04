package com.duck.acg.data.kazumi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.duck.acg.data.dongpian.DongpianCard
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Dns
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

object KazumiEngine {

    // 最近一次网络失败原因（空串 = 上次成功）。
    // 界面上「没有剧集」时把它一并显示出来，避免再出现「只看到结果为空、
    // 却不知道是超时、DNS、HTTP 4xx 还是 TLS」的黑盒排查。
    @Volatile
    var lastError: String = ""
        private set

    @Volatile
    private var catalogCache: List<AnimeCard>? = null

    // 目录磁盘缓存：冷启动先用上次成功的结果渲染，网络回来再刷新。
    //
    // 为什么需要：loadCatalog() 只有拿到非空结果才写 catalogCache，
    // 冷启动第一次必然要等 DoH 解析 + 站点响应（数秒），这期间推荐页只能转圈。
    // 把上次成功的目录落盘，下次开 App 立刻就有内容，不再"白屏等网络"。
    @Volatile
    private var catalogFile: File? = null
    private val catalogSerializer = ListSerializer(AnimeCard.serializer())

    // 剧集缓存：key = "${rule.name}::${query}"，value = 该规则下的剧集列表。
    // 用于「打开 app 即预加载所有规则的剧集」，播放页直接命中缓存，无需等待。
    private val chapterCache = java.util.concurrent.ConcurrentHashMap<String, List<PlayRoad>>()
    // 剧集缓存 TTL：旧实现只存 List<PlayRoad>，无时间戳、永不过期（且写盘冷启动直读），
    // 新出的集数要很久甚至跨会话才刷出来。并行时间戳 Map 记录每条缓存写入时刻，超过 TTL 即失效重抓；
    // 不改磁盘格式（chapterSerializer 仍是 Map<String,List<PlayRoad>>），旧盘自动按文件时间老化。
    private val chapterTs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val CHAPTER_TTL_MS = 10 * 60_000L
    private fun isChapterFresh(key: String): Boolean {
        val ts = chapterTs[key] ?: return false
        return chapterCache.containsKey(key) && System.currentTimeMillis() - ts < CHAPTER_TTL_MS
    }
    // 剧集磁盘缓存文件（init 恢复 / 命中缓存后落盘）。
    // 内存缓存随进程死亡清零，冷启动后全要重拉 —— 这就是「每次都刷新」的
    // 最后一块拼图。落盘后：拉过一次的剧，重启 App 也直接出剧集。
    private var chapterFile: File? = null
    private val chapterSerializer =
        MapSerializer(String.serializer(), ListSerializer(PlayRoad.serializer()))

    // 「规则|片名」→ vod_id 映射表。有这张表就能免搜索直接查详情。
    private val vodIdMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var vodIdDirty = false
    private var vodIdFile: File? = null
    private val vodIdSerializer = MapSerializer(String.serializer(), String.serializer())

    // 片名归一化：去空格/书名号/全角括号，用于匹配。
    private fun normalizeTitle(s: String): String =
        s.replace(Regex("\\s+"), "")
            .replace("《", "").replace("》", "")
            .replace("（", "(").replace("）", ")")
            .trim()

    // 查缓存的 vod_id（没有返回 null）。
    fun cachedVodId(ruleName: String, title: String): String? =
        vodIdMap[ruleName + "|" + normalizeTitle(title)]

    private fun schedulePersistVodIds() {
        vodIdDirty = false
        runCatching {
            vodIdFile?.writeText(json.encodeToString(vodIdSerializer, vodIdMap.toMap()))
        }
    }
    // 正在加载中的 key 集合，避免同一规则+剧名重复发起请求
    private val chapterLoading = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    // 预加载用的协程作用域（IO 线程，不随界面销毁）
    private val preloadScope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO + SupervisorJob())

    // fix252 补全局预载闸门。
    //
    // 旧实现的 Semaphore 是 preloadChapters() 里的局部变量 —— 每个推荐位
    // 各建一个，首页 15 个推荐位同时预载时实际并发是 15 × 2 = 30 路，
    // 弱网下会把带宽和连接池全部吃满，视频刚开始播就一直在缓冲。
    // 改成单例后才是真正的「整个 App 同时最多 2 条规则在预载」。
    // 并发 3 → 2。3 路并行时弱网下仍然抢带宽，回到 2 路更稳。
    private val preloadGate = Semaphore(2)

    // 播放优先正在播放视频时暂停后台预载。
    //
    // 预载会在打开 App/进入影视页时把「所有规则 × 所有推荐位」的剧集都抓一遍，
    // 即便限到 2 路并发，在多 IP / 低速 CDN 上仍会抢走视频分片的带宽，
    // 表现就是「点开播放后要缓冲很久，退出播放页又变快」。
    // 播放页进入时调用 setPlaybackActive(true)，取消在跑的预载并阻止新预载；
    // 退出后首页重新组合会再次触发预载，不影响原有秒出剧集的能力。
    @Volatile
    private var playbackActive: Boolean = false

    // 预载任务登记：key("规则::剧名") → Job。播放开始时只取消
    // HTML 爬虫的预载，Nivii WS 预载（几 KB JSON，不抢带宽）继续跑。
    private val preloadJobByKey =
        java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()

    // 预取去抖：剧名 → 上次发起时间。
    private val preloadSeen = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun isNiviiRuleName(ruleName: String): Boolean =
        ruleName == "ZEY4K" || ruleName == "ZEY4K2"

    // 播放开始/结束时调用。
    // 播放期间把预载全部停掉：之前只停 HTML 爬虫、放行 Nivii，
    // 结果 200+ 个 WS 请求继续跑，用户 52KB/s 的 4G 被抢光，视频一直缓冲。
    // 现在一律让路，退出播放页后由首页重新触发补充。
    fun setPlaybackActive(active: Boolean) {
        playbackActive = active
        if (!active) return
        for ((key, job) in preloadJobByKey) {
            preloadJobByKey.remove(key)
            job.cancel()
        }
        chapterLoading.clear()
    }

    private fun chapterKey(ruleName: String, query: String): String = "${ruleName}::${query.trim()}"

    // 预加载指定剧名在所有规则下的剧集，后台并发执行。
    // 播放页打开时直接从 chapterCache 命中，秒出剧集列表。
    fun preloadChapters(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        // 全局去抖：同一部片 10 分钟内只预取一次。
        // MovieScreen 的 LaunchedEffect 会在每次重组/回到首页时重跑，
        // 没有这层去抖就会反复发起同一批请求，观感就是「一直在刷新」。
        val nowTs = System.currentTimeMillis()
        val last = preloadSeen[q]
        if (last != null && nowTs - last < 3 * 60_000L) return
        if (chapterCache.size >= 600) return
        preloadSeen[q] = nowTs
        // 预载策略反转：HTML 爬虫抓整页（几十 KB），播放期间继续跑
        // 会抢视频分片带宽；Nivii WS 只发几 KB 的 JSON 命令，对播放几乎无影响。
        // 旧逻辑「一播放就全取消」把正在拉剧集的请求拦腰砍断（Canceled），
        // 用户点开播放页反而要重新加载 —— 恰恰和「打开就有剧集」背道而驰。
        // 现在：播放期间 Nivii 预载照常进行，只停 HTML 爬虫。
        // ZEY4K / ZEY4K2（Nivii）排最前：预载并发只有 2 路，
        // 按原顺序轮到它们要等几十个 HTML 爬虫任务，用户点开播放页时缓存还没好，
        // 表现就是「这两个源打开特别慢」。优先抓它们，打开即秒出剧集。
        val orderedRules = KazumiRules.all.sortedBy { if (isNiviiRuleName(it.name)) 0 else 1 }
        for (rule in orderedRules) {
            val key = chapterKey(rule.name, q)
            if (isChapterFresh(key) || !chapterLoading.add(key)) continue
            if (playbackActive) continue
            val job = preloadScope.launch {
                preloadGate.acquire()
                try {
                    // 播放期间所有预载都让路。上一版让 Nivii 继续跑，
                    // 结果 240 个 WS 请求和视频分片抢同一条 4G（用户实测 52KB/s），
                    // 视频反而一直卡。正确做法：你看片时，预载全部暂停。
                    if (playbackActive) return@launch
                    runCatching {
                        val pageUrl = when {
                            rule.isApi -> q
                            // Nivii 直接传剧名，chapters 内部搜索+详情
                            // 一次完成；旧代码先 bestHit 搜一遍，chapters 又搜
                            // 一遍，白费一次 WS 往返。
                            rule.isNivii -> "nivii://$q"
                            else -> runCatching { bestHit(rule, q) }.getOrNull()?.url
                        }
                        if (!pageUrl.isNullOrBlank()) {
                            val roads = chapters(rule, pageUrl)
                            // 空结果不落盘（避免把一次失败固化）；
                            // 有结果立即写盘，下次冷启动直接命中。
                            if (roads.isNotEmpty()) {
                                chapterCache[key] = roads
                                chapterTs[key] = System.currentTimeMillis()
                                persistChapters()
                            }
                        }
                    }
                } finally {
                    chapterLoading.remove(key)
                    preloadGate.release()
                }
            }
            preloadJobByKey[key] = job
            job.invokeOnCompletion { preloadJobByKey.remove(key) }
        }
    }

    // 从缓存取剧集（无缓存返回 null）。
    fun cachedChapters(ruleName: String, query: String): List<PlayRoad>? {
        val key = chapterKey(ruleName, query)
        // 过期即视为未命中，触发重新抓取最新剧集。
        val ts = chapterTs[key] ?: return null
        if (System.currentTimeMillis() - ts >= CHAPTER_TTL_MS) return null
        return chapterCache[key]
    }

    // 过期缓存（stale）：只要拉过就直接返回，不再因为超过 TTL 而当作没缓存。
    // 播放页先用它秒出剧集列表，再后台静默刷新最新集数 —— 用户不再为「过期」等一次完整网络。
    fun staleChapters(ruleName: String, query: String): List<PlayRoad>? {
        val v = chapterCache[chapterKey(ruleName, query)] ?: return null
        return v.takeIf { it.isNotEmpty() }
    }

    // 后台静默刷新某条规则的剧集（绕过 3 分钟去抖），成功后回写缓存并回调。
    // 只用于 stale 命中后的补偿刷新：调用方已经把旧数据渲染出去了，这里慢一点无感。
    suspend fun refreshChaptersQuiet(rule: KazumiRule, pageUrl: String): List<PlayRoad>? {
        if (pageUrl.isBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching { chapters(rule, pageUrl) }.getOrNull()?.takeIf { it.isNotEmpty() }?.also { roads ->
                val q = pageUrl.removePrefix("nivii://").substringBefore("||").trim()
                val key = chapterKey(rule.name, q)
                chapterCache[key] = roads
                chapterTs[key] = System.currentTimeMillis()
                persistChapters()
            }
        }
    }

    // 把剧集缓存落盘（限 300 条，防止无限膨胀）。
    private fun persistChapters() {
        val f = chapterFile ?: return
        runCatching {
            val snapshot = chapterCache.toMap()
            val trimmed = if (snapshot.size > 300) {
                snapshot.entries.sortedByDescending { it.value.isNotEmpty() }
                    .take(300).associate { it.key to it.value }
            } else snapshot
            f.writeText(json.encodeToString(chapterSerializer, trimmed))
        }
    }

    // Application Context：WebView 兜底通道（getViaWebView）需要。
    @Volatile
    private var appContext: android.content.Context? = null

    // 封面缓存（title → cover URL）：内存 + 磁盘（init 传入的目录/kazumi_covers.json）。
    // 目的：打开影视页时已拉过的封面立即显示，只对真正缺的发起搜索请求。
    private val coverCache = LinkedHashMap<String, String>()
    @Volatile
    private var coverFile: File? = null
    private val coverSerializer = MapSerializer(String.serializer(), String.serializer())

    // dongpian 卡片缓存（title → DongpianCard）：内存 + 磁盘（kazumi_dp.json）。
    // 目的：把「排行榜/精选动漫」的 dongpian 封面（poster + backdrop）连同 variantId
    // 一起落盘。冷启动首帧直接读盘里的正确封面秒显，不再等网络、也不再先显示目录旧封面
    // 再跳变（用户原话「拉得太慢、好假不好看」的根因就是 dpResolved 是进程内存缓存，
    // 每次冷启动都得重新联网拉）。后台 dpJob 拉到新图会覆盖并回写磁盘。
    private val dpCache = LinkedHashMap<String, DongpianCard>()
    @Volatile
    private var dpFile: File? = null
    private val dpSerializer = MapSerializer(String.serializer(), DongpianCard.serializer())

    const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    private val weekdays = listOf(
        "", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"
    )

    private val json = Json { ignoreUnknownKeys = true }

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    // maccms 多线路分隔符：vod_play_from / vod_play_url 用三个美元符分隔线路。
    private val ROAD_SEP = "\u0024\u0024\u0024"

    // 单条「集名$地址」的分隔符。
    private const val EP_SEP = '$'

    // 接口模式下承载「片名」的伪协议前缀，避免与真实 URL 混淆。
    private const val API_SCHEME = "api://"

    // DoH 引导客户端：自身不挂自定义 DNS（bootstrap 用 IP 直连）。
    private val bootstrapClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    // 加密 DNS（DoH）：阿里公共 DNS。
    // 实测用户网络下 baimaodm 被运营商 DNS 污染 —— 解析到假 IP、假服务器出示
    // 假证书，OkHttp 报 `Trust anchor for certification path not found`。
    // 浏览器因自带加密 DNS 不受影响。DoH 查询走 443 加密，运营商无法篡改。
    private val doh: okhttp3.dnsoverhttps.DnsOverHttps =
        okhttp3.dnsoverhttps.DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url("https://dns.alidns.com/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("223.5.5.5"),
                InetAddress.getByName("223.6.6.6")
            )
            .build()

    // 简易解析缓存：DoH 有网络开销，同一域名 10 分钟内不重复查。
    //
    // 例外：桥服务器域名 comic.nianxinxz.com 上游 A 记录 TTL 仅 60s
    // 且三个 IP 轮换。长缓存会把 WS 粘死在某一个「TCP 通但 Upgrade 被关闭」的
    // 坏 IP 上（用户网络持续 SocketException: Socket closed 的根因），
    // 跟随上游缩到 30 秒。
    private val dnsCache = HashMap<String, Pair<Long, List<InetAddress>>>()
    private val dnsCacheLock = Any()

    // 桥服务器域名：短 TTL，避免 WS 粘在坏 IP 上。
    private const val BRIDGE_HOST = "comic.nianxinxz.com"

    private fun cachedLookup(hostname: String): List<InetAddress>? {
        val now = System.currentTimeMillis()
        val ttl = if (hostname == BRIDGE_HOST) 30_000L else 10 * 60_000L
        synchronized(dnsCacheLock) {
            val hit = dnsCache[hostname]
            if (hit != null && now - hit.first < ttl) return hit.second
            if (hit != null) dnsCache.remove(hostname)
        }
        return null
    }

    // 对外暴露 DNS 查询（DoH 优先 + 缓存），供 NiviiClient 做 WS 多 IP 轮换。
    fun lookupHost(hostname: String): List<InetAddress> =
        runCatching { http.dns.lookup(hostname) }.getOrDefault(emptyList())

    // 清掉某个域名的解析缓存：WS 连接失败后调用，下次重试拿到最新 IP 列表。
    fun clearDnsCache(hostname: String) {
        synchronized(dnsCacheLock) { dnsCache.remove(hostname) }
    }

    private fun putDnsCache(hostname: String, ips: List<InetAddress>) {
        if (ips.isEmpty()) return
        synchronized(dnsCacheLock) {
            if (dnsCache.size > 256) dnsCache.clear()
            dnsCache[hostname] = System.currentTimeMillis() to ips
        }
    }

    internal val http: OkHttpClient = OkHttpClient.Builder()
        // 默认单 host 并发 5：首页精选 + 排行榜同时拉 dongpian 时会互相排队
        // （用户看到的「拉得那么慢」）。放宽到 16，配合页内 Semaphore(8) 快一倍以上。
        .dispatcher(okhttp3.Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        })
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(object : Dns {
            // 优先 IPv4：部分网络 IPv6 半通（能解析、连不上），会白等一个超时周期。
            private fun preferV4(r: List<InetAddress>): List<InetAddress> {
                val v4 = r.filterIsInstance<Inet4Address>()
                return v4.ifEmpty { r }
            }
            override fun lookup(hostname: String): List<InetAddress> {
                cachedLookup(hostname)?.let { return it }
                // 1) DoH（防污染）；2) 系统 DNS 兜底
                val ips = runCatching { preferV4(doh.lookup(hostname)) }
                    .getOrElse { emptyList() }
                    .takeIf { it.isNotEmpty() }
                    ?: runCatching { preferV4(Dns.SYSTEM.lookup(hostname)) }
                        .getOrElse { emptyList() }
                putDnsCache(hostname, ips)
                if (ips.isEmpty()) throw java.net.UnknownHostException(hostname)
                return ips
            }
        })
        .build()

    // 预热 DNS：在 App 启动时就把关键域名解析进缓存。
    //
    // 为什么：DoH 查询本身要一趟 HTTPS（≈200~800ms），而 `lookup()` 是
    // 阻塞的 —— 首次请求站点时要先等这一趟解析完才能开始 TCP 连接。
    // 冷启动时「解析 + 连接 + 首字节」串起来就是用户感觉到的"加载慢"。
    // 提前并发解析，把这段开销挪到用户还在看启动/首屏的时候。
    fun warmUpDns() {
        val hosts = listOfNotNull(
            KazumiRules.all.firstOrNull { it.name == "ZEY" }?.baseUrl,
            "https://dmbus.cc/",
            "https://souju6.ai/"
        ).mapNotNull { runCatching { it.toHttpUrl().host }.getOrNull() }.distinct()
        preloadScope.launch {
            for (h in hosts) {
                if (cachedLookup(h) != null) continue
                runCatching { cachedLookup(h) ?: http.dns.lookup(h) }
            }
        }
    }

    // 启动时调用：保存 Application Context（WebView 兜底通道要用），并恢复封面缓存。
    fun init(context: android.content.Context?) {
        appContext = context?.applicationContext
        if (context == null) return
        coverFile = File(context.filesDir, "kazumi_covers.json")
        // 目录磁盘缓存文件
        catalogFile = File(context.filesDir, "kazumi_catalog.json")
        // dongpian 卡片磁盘缓存文件
        dpFile = File(context.filesDir, "kazumi_dp.json")
        runCatching {
            coverFile?.takeIf { it.exists() && it.length() > 0 }?.let { f ->
                val map = json.decodeFromString(coverSerializer, f.readText())
                synchronized(coverCache) { coverCache.putAll(map) }
                sanitizeCoversOnLoad()
            }
        }
        // 恢复磁盘目录：进 App 首帧就有内容可渲染。
        runCatching {
            catalogFile?.takeIf { it.exists() && it.length() > 0 }?.let { f ->
                // 目录磁盘缓存超过 6 小时视为过期，冷启动不恢复，进入即重新拉取最新目录。
                if (System.currentTimeMillis() - f.lastModified() < 6 * 60 * 60_000L) {
                    val list = json.decodeFromString(catalogSerializer, f.readText())
                    if (list.isNotEmpty()) catalogCache = list
                }
            }
        }
        // 恢复 dongpian 卡片：冷启动首帧直接显示正确封面，不依赖网络。
        runCatching {
            dpFile?.takeIf { it.exists() && it.length() > 0 }?.let { f ->
                val map = json.decodeFromString(dpSerializer, f.readText())
                synchronized(dpCache) { dpCache.putAll(map) }
            }
        }
        // 恢复剧集磁盘缓存：冷启动也能秒出剧集列表。
        chapterFile = File(context.filesDir, "kazumi_chapters.json")
        runCatching {
            chapterFile?.takeIf { it.exists() && it.length() > 0 }?.let { f ->
                val map = json.decodeFromString(chapterSerializer, f.readText())
                chapterCache.putAll(map)
                // 冷启动恢复时按文件修改时间打时间戳：盘上越久的条目越先过期，
                // 不会一开机就永远显示上一次缓存的旧剧集。
                val mts = f.lastModified()
                for (k in map.keys) chapterTs[k] = mts
            }
        }
        // 恢复「片名→vod_id」表：冷启动也能免搜索。
        vodIdFile = File(context.filesDir, "kazumi_vodids.json")
        runCatching {
            vodIdFile?.takeIf { it.exists() && it.length() > 0 }?.let { f ->
                vodIdMap.putAll(json.decodeFromString(vodIdSerializer, f.readText()))
            }
        }
    }

    // 把目录落盘（下次冷启动直接命中）。
    private fun persistCatalog(list: List<AnimeCard>) {
        val f = catalogFile ?: return
        runCatching { f.writeText(json.encodeToString(catalogSerializer, list)) }
    }

    // 恢复磁盘缓存后做一次「同图多题」去污。
    //
    // fix74 的 bulkCovers 兜底 bug 曾把二十多个标题写成同一个封面 URL 并落盘，
    // 表现就是整页全是同一张海报。正常数据里不同番剧不会共用同一条封面 URL
    // （同系列共享一般也就 1-2 条），所以一个 URL 被 ≥ 4 个标题引用即判定为
    // 污染数据，把这些标题全部清掉 —— 之后 ensureCovers 会用各自的关键词
    // 重新拉正确封面。
    private fun sanitizeCoversOnLoad() {
        val snapshot = synchronized(coverCache) { coverCache.toMap() }
        if (snapshot.size < 4) return
        val byUrl = HashMap<String, Int>()
        for (c in snapshot.values) byUrl.merge(c, 1, Int::plus)
        val dirty = snapshot.filterValues { (byUrl[it] ?: 0) >= 4 }.keys
        if (dirty.isEmpty()) return
        synchronized(coverCache) { coverCache.keys.removeAll(dirty) }
        persistCovers()
    }

    private fun cachedCover(title: String): String? =
        synchronized(coverCache) { coverCache[title] }.takeIf { !it.isNullOrBlank() }

    // 批量读持久封面缓存（title → cover），只返回命中的那些。
    //
    // 给 UI 的「抗闪烁」用：界面上把这份持久缓存与页内的临时 override
    // 一起当作封面来源，这样重新进入页面时首帧就有图，不必等网络补拉。
    fun cachedCovers(titles: List<String>): Map<String, String> {
        if (titles.isEmpty()) return emptyMap()
        return synchronized(coverCache) {
            buildMap {
                for (t in titles) coverCache[t]?.takeIf { it.isNotBlank() }?.let { put(t, it) }
            }
        }
    }

    private fun persistCovers() {
        val f = coverFile ?: return
        runCatching {
            val snapshot = synchronized(coverCache) { coverCache.toMap() }
            f.writeText(json.encodeToString(coverSerializer, snapshot))
        }
    }

    // 批量读持久 dongpian 卡片缓存（title → DongpianCard），只返回命中的。
    // 冷启动首帧用它把正确封面（poster + backdrop）直接灌进 dpResolved，秒显、不闪。
    fun cachedDpCards(titles: List<String>): Map<String, DongpianCard> {
        if (titles.isEmpty()) return emptyMap()
        return synchronized(dpCache) {
            buildMap {
                for (t in titles) dpCache[t]?.let { put(t, it) }
            }
        }
    }

    // 把解析到的 dongpian 卡片写进内存 + 磁盘缓存（覆盖同名旧值）。
    fun saveDpCards(cards: Map<String, DongpianCard>) {
        if (cards.isEmpty()) return
        synchronized(dpCache) { dpCache.putAll(cards) }
        persistDp()
    }

    private fun persistDp() {
        val f = dpFile ?: return
        runCatching {
            val snapshot = synchronized(dpCache) { dpCache.toMap() }
            f.writeText(json.encodeToString(dpSerializer, snapshot))
        }
    }

    // 自动补拉封面：对缺封面的标题用规则站搜索并发拉取（每站 6 路并发），
    // 每拿到一个立即通过 [onEach] 回调上屏；命中结果写入内存 + 磁盘缓存。
    // 已有缓存的标题直接回调、不发网络请求。
    // 批量补封面（预取宽词）。
    //
    // ## 实测结论（决定了这个函数的取舍）
    // 原本设想「用『动漫』这类宽词一次带回一大批封面」，但实测 DM84：
    // 搜「动漫」只回 1 条、「番剧」只回 2 条 —— 站点按完整标题匹配，
    // 宽词没有命中面，这条捷径不成立。
    //
    // 但它仍有用武之地：搜一个具体标题时，返回的是一个列表
    // （搜「咒术回战」回来 4 条：第三季 / 本体 / 第二季 / 剧场版）。
    // 所以这里改成「用一次搜索的结果去匹配多个待补标题」——
    // 当待补清单里存在同系列的多部（如「咒术回战」「咒术回战 第二季」）
    // 时，一次请求能一起填掉，减少重复请求。
    //
    // 命中率不高时也不亏：只是多花一次请求，返回值里没有就算了，
    // 剩下的照旧走 [ensureCovers] 逐个精搜（那条路径已验证可靠）。
    //
    // @param keyword 已确认会有结果的具体关键词（通常是某个待补标题本身）
    // @param titles  想顺带覆盖的其它标题
    // @return 命中的 title → cover
    suspend fun bulkCovers(
        rule: KazumiRule,
        keyword: String,
        titles: List<String>
    ): Map<String, String> = withContext(Dispatchers.IO) {
        if (titles.isEmpty()) return@withContext emptyMap()
        val hits = runCatching { search(rule, keyword) }.getOrDefault(emptyList())
        if (hits.isEmpty()) return@withContext emptyMap()
        val matched = hits.filter { it.cover.isNotBlank() && it.cover.startsWith("http") }
        val out = HashMap<String, String>()
        for (t in titles) {
            // 只在结果列表里找真正匹配 t 的条目，匹配不到就不给图。
            // 绝不能用列表里剩下的封面兜底：这里一次搜索的结果只覆盖
            // keyword 的同系列，拿它给其它标题兜底，等于把同一张海报
            // 发给所有标题 —— fix74 实测翻车：pending 里 20 多部全部
            // 领到第一张可达封面（吞噬星空），整页变成同一张图。
            val ordered = buildList {
                addAll(matched.filter { it.title.equals(t, true) }.map { it.cover })
                addAll(
                    matched.filter {
                        !it.title.equals(t, true) &&
                            (it.title.startsWith(t) || t.startsWith(it.title))
                    }.map { it.cover }
                )
                addAll(
                    matched.filter {
                        !it.title.equals(t, true) &&
                            !it.title.startsWith(t) && !t.startsWith(it.title) &&
                            (it.title.contains(t) || t.contains(it.title))
                    }.map { it.cover }
                )
            }.distinct()
            val cover = ordered.firstOrNull { coverReachable(it) }
            if (!cover.isNullOrBlank()) out[t] = cover
        }
        if (out.isNotEmpty()) {
            synchronized(coverCache) { coverCache.putAll(out) }
            persistCovers()
        }
        out
    }

    suspend fun ensureCovers(
        rule: KazumiRule,
        titles: List<String>,
        onEach: (String, String) -> Unit
    ): Unit = coroutineScope {
        // 并发从 6 提到 12：每个任务只发一次搜索请求（DM84 搜索页是完整 HTML，
        // 不会走 20s 的 WebView 兜底），单请求很轻，12 路不会把站点打爆，
        // 但能让 24 部的耗时从 4 轮压到 2 轮。配合 bulkCovers 预填，
        // 真正需要逐个搜的通常只剩个位数。
        val sem = Semaphore(12)
        titles.map { title ->
            launch(Dispatchers.IO) {
                sem.withPermit {
                    val hit = cachedCover(title)
                    if (hit != null) {
                        onEach(title, hit)
                        return@withPermit
                    }
                    val cover = fetchCoverBySearch(rule, title)
                    if (!cover.isNullOrBlank()) onEach(title, cover)
                }
            }
        }
    }

    // 封面加载失败时调用：清掉该标题的缓存 URL。
    // 之后 ensureCovers / fetchCoverBySearch 会重新搜索拉新封面，
    // 不再被失效的旧缓存短路（旧缓存短路正是「封面永久占位」的根因）。
    fun invalidateCover(title: String) {
        synchronized(coverCache) { coverCache.remove(title) }
        persistCovers()
    }

    // 用搜索页给单个标题拉封面。
    // 个别标题规则站搜不到，用别名搜索词（如「仙逆弑仙之战」→「仙逆剧场版」，
    // 按站内实际名「仙逆剧场版 弑仙之战」匹配结果）。
    // 再依次尝试：原标题 → 去掉「 年番」后的基名（规则站普遍不收录「xx 年番」词条）。
    // 结果匹配（按匹配名）：精确 → 前缀 → 包含，取第一个带封面的命中。
    suspend fun fetchCoverBySearch(
        rule: KazumiRule,
        title: String,
        forceRefresh: Boolean = false
    ): String? {
        // forceRefresh：缓存命中也要重查。
        // 用在「已知当前这张封面加载失败、要换一张」的场景 —— 否则会被
        // 同一个失效 URL 的缓存短路，重拉一百次还是那张坏图。
        if (!forceRefresh) cachedCover(title)?.let { return it }
        // 走到这里说明要么调用方明确要求重查，要么本来就没缓存。
        // 清一次：如果缓存里存的是一条已被探活判定不可用的 URL，
        // 不删掉它，下面探活失败 return null 后，下次进来还是会被它短路。
        synchronized(coverCache) { coverCache.remove(title) }
        // 别名：站内搜不到的标题 → 站内实际使用的搜索词 / 展示名
        val (searchAlias, matchAlias) = when (title) {
            "仙逆弑仙之战", "仙逆剧场版 弑仙之战" -> "仙逆剧场版" to "仙逆剧场版 弑仙之战"
            "剑来第二季", "剑来 第二季" -> "剑来" to "剑来 第二季"
            else -> null to null
        }
        val primary = searchAlias ?: title
        val base = title.replace(" 年番", "").replace("年番", "")
        val keywords = buildList {
            add(primary)
            if (base.isNotBlank() && base != title && base != primary) add(base)
        }
        val matchName = matchAlias ?: title
        for (key in keywords) {
            val hits = runCatching { search(rule, key) }.getOrDefault(emptyList())
            // 逐个候选探活，取第一个真能下载的。
            // 不能只取首选：站内封面的首选命中可能是私有 ACL 的百度图床对象
            // （403 ObjectAclNotPass），只取第一张就等于把这部番钉死在灰块上。
            for (candidate in pickCoverCandidates(hits, matchName)) {
                // 探活通过才写缓存：写进去就会被 cachedCover 短路，
                // 一条 403 的 URL 一旦落盘，这部番就再也换不掉图了。
                if (!coverReachable(candidate)) continue
                synchronized(coverCache) { coverCache[title] = candidate }
                persistCovers()
                return candidate
            }
        }
        return null
    }

    // 按匹配优先级返回全部候选封面 URL（精确 → 前缀 → 包含）。
    //
    // 为什么要全部而不是只给最好的那张：站点返回的封面走的是百度图床，
    // 其中一部分对象权限是私有的（返回 `ObjectAclNotPass` / HTTP 403），
    // 无论怎么改 Referer/UA 都拉不到（实测确认）。只取第一张的话，
    // 一旦首选恰好是这种坏图，这部番就永远是灰块 —— 这正是「紫罗兰永恒花园
    // 显示空白」的原因：它的精确命中那张在 pic.rmb.bdstatic.com 上是 403。
    //
    // 所以改为给出候选序列，由调用方逐张探活，取第一个真正能下载的。
    private fun pickCoverCandidates(hits: List<SearchHit>, title: String): List<String> {
        val withCover = hits.filter { it.cover.isNotBlank() && it.cover.startsWith("http") }
        val exact = withCover.filter { it.title.equals(title, true) }.map { it.cover }
        val prefix = withCover.filter {
            !it.title.equals(title, true) &&
                (it.title.startsWith(title) || title.startsWith(it.title))
        }.map { it.cover }
        val contains = withCover.filter {
            !it.title.equals(title, true) &&
                !it.title.startsWith(title) && !title.startsWith(it.title) &&
                (it.title.contains(title) || title.contains(it.title))
        }.map { it.cover }
        val matched = (exact + prefix + contains).distinct()
        // 完全无匹配时宁可不给图：这个词搜回来的列表和标题毫无关系，
        // 把列表里的封面兜底给它，就是把别人的海报安到这部番头上
        // （fix74 整页同图的根因之一）。
        if (matched.isEmpty()) return emptyList()
        // 有匹配时，列表里剩余的封面作为最后兜底：站点按词搜索，
        // 返回的多为同系列条目（本体/第二季/剧场版），宁可同系列换一张，
        // 也好过永远灰块（紫罗兰的精确命中正是 403 私有图）。
        return (matched + withCover.map { it.cover }).distinct()
    }

    // 探测封面 URL 是否真的可下载。
    //
    // 用 GET + `Range: bytes=0-0` 而不是 HEAD：部分图床对 HEAD 直接 405/403，
    // 但 GET 正常；只要 1 字节且不支持 Range 时服务器会回 200 全量，
    // 所以两者都当成功。任何非 2xx/3xx 都判定为不可用。
    private suspend fun coverReachable(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            withTimeoutOrNull(8_000) {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Range", "bytes=0-0")
                    .header("Referer", originOf(url))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val code = resp.code
                    // 200=完整返回（不支持 Range）；206=Range 生效。304 也说明资源在。
                    code in 200..299 || code == 304
                }
            } ?: false
        }.getOrDefault(false)
    }

    private fun originOf(url: String): String =
        runCatching {
            val u = url.toHttpUrl()
            "${u.scheme}://${u.host}/"
        }.getOrDefault("")

    // 读取目录。优先返回已有缓存（内存或上次落盘的），
    // 没有缓存时才走网络，且整条链路有硬超时，绝不无限转圈。
    //
    // 旧行为的问题：只有拿到非空结果才写 catalogCache，冷启动必须干等
    // DoH 解析 + 站点响应；站点慢的时候推荐页就一直停在转圈。
    //
    // @param forceRefresh true = 忽略缓存强制走网络（下拉刷新用）。
    suspend fun loadCatalog(forceRefresh: Boolean = false): List<AnimeCard> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            catalogCache?.let { if (it.isNotEmpty()) return@withContext it }
        }
        // 硬超时 15s：超时返回已有缓存（可能为 null → 空），
        // 由调用方据空列表显示空态，而不是永远转圈。
        val fresh = withTimeoutOrNull(15_000) {
            runCatching { fetchCatalog() }.getOrDefault(emptyList())
        }.orEmpty()
        if (fresh.isNotEmpty()) {
            catalogCache = fresh
            persistCatalog(fresh)
            fresh
        } else {
            catalogCache.orEmpty()
        }
    }

    // 追剧日历数据源：本地固定清单按星期分组。
    //
    // 背景：bgm.tv（next.bgm.tv / api.bgm.tv）在国内被墙，沙箱里也完全连不上
    // （SSL_ERROR_SYSCALL），之前日历一直是空的。改用本地按星期分组的热门番剧清单，
    // 稳定可靠、秒出、不依赖外网。
    //
    // 标题全部取自「动漫 Tab」（CN_ANIME_24）和「近期更新」（RECENT_JP）的固定片单，
    // 封面由 dpResolved（dongpian 目录直配）兜底，跟热播榜/今日推荐同源。
    suspend fun loadWeekCalendar(): List<AnimeCard> = withContext(Dispatchers.IO) {
        val titles = listOf(
            // 国漫 24
            "斗破苍穹", "凡人修仙传", "吞噬星空", "完美世界", "仙逆", "遮天",
            "沧元图", "斗罗大陆", "神印王座", "武动乾坤", "剑来", "师兄啊师兄",
            "大夏守墓人", "牧神记", "诛仙", "仙逆剧场版 弑仙之战", "光阴之外",
            "炼气十万年", "百炼成神", "绝世唐门", "西行纪", "一念永恒", "灵笼", "仙武传",
            // 日漫 24
            "咒术回战", "鬼灭之刃", "进击的巨人", "间谍过家家",
            "葬送的芙莉莲", "我推的孩子", "孤独摇滚", "药屋少女的呢喃",
            "地狱乐", "链锯人", "赛马娘", "辉夜大小姐想让我告白",
            "紫罗兰永恒花园", "关于我转生变成史莱姆这档事",
            "盾之勇者成名录", "刀剑神域", "排球少年", "蓝色监狱",
            "胆大党", "夏日重现", "文豪野犬", "天官赐福",
            "名侦探柯南", "海贼王"
        )
        val wd = listOf("", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
        titles.mapIndexed { i, t ->
            AnimeCard(title = t, cover = "", weekday = wd[(i % 7) + 1], airDate = "")
        }
    }

    // 真正的网络拉取：DM84 首页 → bgm.tv 日历 → api.bgm.tv 三级回退。
    private suspend fun fetchCatalog(): List<AnimeCard> {
        // 优先从 DM84 首页拉取（速度快、封面全），失败再回退 bgm.tv 日历
        val dm84 = KazumiRules.all.firstOrNull { it.name == "ZEY" }
        val fromRule = dm84?.let { runCatching { loadCatalogFromRule(it) }.getOrDefault(emptyList()) }
            .orEmpty()
        return fromRule.ifEmpty {
            val next = runCatching { parseNextCalendar(get("https://next.bgm.tv/p1/calendar", "https://bgm.tv/")) }
                .getOrDefault(emptyList())
            next.ifEmpty {
                runCatching { parseLegacyCalendar(get("https://api.bgm.tv/calendar", "https://bgm.tv/")) }
                    .getOrDefault(emptyList())
            }
        }
    }

    // 从规则站点首页解析番剧列表（DM84 等）。
    suspend fun loadCatalogFromRule(rule: KazumiRule): List<AnimeCard> = withContext(Dispatchers.IO) {
        val html = get(rule.baseUrl, rule.baseUrl)
        if (html.isBlank()) return@withContext emptyList()
        val doc = Jsoup.parse(html, rule.baseUrl)
        val out = ArrayList<AnimeCard>(60)
        // 通用结构：ul.v_list / div.item / a.cover[data-bg] + a.title
        val items = doc.select("ul.v_list > li, ul > li > div.item").select("div.item")
        for (item in items) {
            val coverA = item.selectFirst("a.cover") ?: item.selectFirst("a[href]") ?: continue
            val titleA = item.selectFirst("a.title") ?: coverA
            val title = titleA.attr("title").ifBlank { titleA.text() }.trim()
            if (title.isBlank()) continue
            val cover = coverA.attr("data-bg").ifBlank {
                coverA.attr("data-src").ifBlank { coverA.attr("src") }
            }
            val href = absUrl(rule.baseUrl, coverA.absUrl("href").ifBlank { coverA.attr("href") })
            if (href.isBlank()) continue
            out += AnimeCard(
                title = title,
                cover = absUrl(rule.baseUrl, cover).https(),
                weekday = item.selectFirst("span.desc")?.text()?.trim().orEmpty(),
                airDate = href
            )
        }
        out.distinctBy { it.title }.take(60)
    }

    suspend fun searchBangumi(keyword: String): List<SearchHit> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val escaped = q.replace("\\", "\\\\").replace("\"", "\\\"")
        val payload =
            """{"keyword":"$escaped","sort":"heat","filter":{"type":[2],"rank":[">=0","<=99999"],"nsfw":false}}"""
        val body = postJson(
            "https://api.bgm.tv/v0/search/subjects?limit=24&offset=0",
            payload,
            "https://bgm.tv/"
        )
        if (body.isBlank()) return@withContext emptyList()
        val data = json.parseToJsonElement(body).jsonObject["data"] as? JsonArray
            ?: return@withContext emptyList()
        data.mapNotNull { el ->
            val it = el as? JsonObject ?: return@mapNotNull null
            cardFromSubject(it)?.let { card ->
                SearchHit(rule = "", title = card.title, url = "", cover = card.cover)
            }
        }.distinctBy { it.title }
    }

    suspend fun search(rule: KazumiRule, keyword: String): List<SearchHit> =
        withContext(Dispatchers.IO) {
            // 预算 = OkHttp（最长 12s 连接超时）+ WebView 兜底（最长 20s）
            withTimeoutOrNull(25_000) {
                if (rule.isApi) return@withTimeoutOrNull searchViaApi(rule, keyword)
                if (rule.isNivii) return@withTimeoutOrNull searchNivii(rule, keyword)
                val encoded = URLEncoder.encode(keyword.trim(), Charsets.UTF_8.name())
                val url = rule.searchUrl.replace("@keyword", encoded)
                var html = get(url, rule.baseUrl)
                // 部分站点（7sefun 等）搜索页是 JS 渲染的空壳，OkHttp 只能拿到
                // 几 KB 骨架。官方规则对这些站标注 useWebview=true —— 这里用
                // 「HTML 过短或缺少结果容器」判定，改由 WebView 渲染后再取。
                if (html.length < 15_000) {
                    val rendered = getViaWebView(url)
                    if (rendered.length > html.length) html = rendered
                }
                if (html.isBlank()) return@withTimeoutOrNull emptyList()
                val doc = Jsoup.parse(html, rule.baseUrl)
                val root = doc.body() ?: doc
                var items = XPathLite.select(root, rule.searchList)
                // Fallback: 如果规则 XPath 没命中，用通用 CSS 选择器找搜索结果
                if (items.isEmpty()) {
                    items = root.select(
                        "ul.v_list > li, .search_list li, .vodlist > div, .search-result li, " +
                            ".video-list li, .list-vod li, [class*='search'] li, [class*='result'] li"
                    )
                }
                // 再兜底：找所有包含详情页链接的元素
                if (items.isEmpty()) {
                    items = root.select("a").filter { a ->
                        val href = a.attr("href")
                        (href.contains("/v/") || href.contains("/show/") || href.contains("/detail/") ||
                            href.contains("/vod/") || href.contains("/video/")) && href.endsWith(".html")
                    }.map { it.parent() ?: it }.distinct()
                }
                items.mapNotNull { el ->
                    val title = XPathLite.text(el, rule.searchName)
                        .ifBlank { el.selectFirst("a.title, h2 a, h3 a, .title")?.text().orEmpty() }
                        .ifBlank { el.text() }
                        .trim()
                    val hrefEl = el.selectFirst("a[href]") ?: el
                    val href = absUrl(rule.baseUrl, hrefEl.absUrl("href").ifBlank { hrefEl.attr("href") })
                    if (title.isBlank() || href.isBlank()) return@mapNotNull null
                    SearchHit(
                        rule = rule.name,
                        title = title,
                        url = href,
                        cover = coverOf(el, rule.baseUrl)
                    )
                }.distinctBy { it.url }
            } ?: emptyList()
        }

    // maccms（苹果CMS）接口模式
    // 接口样例：?ac=detail&wd=<kw> → { code, list: [ { vod_name, vod_pic,
    // vod_play_from: "zuidam3u8", vod_play_url: "第01集$http://...m3u8#第02集$..." } ] }

    // 接口模式下统一「详情页 URL / 标题 → 搜索词」。
    // search() 返回的 url 形如 `api://<vod_name>`，直接取出即可；
    // 其它规则的详情页 URL 则从末段路径里抠出片名。
    private fun apiTitleFrom(rule: KazumiRule, raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        if (s.startsWith(API_SCHEME, true)) return s.removePrefix(API_SCHEME).trim()
        // 其它规则（HTML 站）的详情页 URL 在接口模式下没有意义，
        // 但绝不能返回空 —— 空会让 chapters() 直接放弃。
        // 这里从 URL 末段抠出标题（`/voddetail/灵笼.html` → `灵笼`）。
        if (s.startsWith("http://", true) || s.startsWith("https://", true) || s.startsWith("/")) {
            return titleFromUrl(s)
        }
        return s
    }

    // 从详情页 URL 里提取片名：去查询串/后缀/百分号编码，取最后一段路径。
    private fun titleFromUrl(url: String): String {
        val path = url.substringBefore('#').substringBefore('?')
        val seg = path.trimEnd('/').substringAfterLast('/')
        if (seg.isBlank() || seg.contains('=')) return ""
        val decoded = runCatching {
            java.net.URLDecoder.decode(seg, Charsets.UTF_8.name())
        }.getOrDefault(seg)
        // 去掉 `灵笼.html` / `linglong-1.html` 这类后缀
        val base = decoded.substringBeforeLast('.', decoded)
        if (base.isEmpty()) return ""
        // 纯 ASCII 且不是中文的 slug（如 `voddetail`、`12345`）不具备检索价值
        if (base.none { it.code > 0x2E80 }) return ""
        return base.trim()
    }

    private suspend fun searchViaApi(rule: KazumiRule, keyword: String): List<SearchHit> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(kw, Charsets.UTF_8.name())
        val url = rule.apiUrl.replace("@keyword", encoded)
        // 先走 OkHttp（快）；被 RST/超时等拿不到数据时，改走 WebView
        // （与用户浏览器同内核，实测能通过被阻断的链路）。
        var body = get(url, rule.baseUrl)
        if (body.isBlank()) body = getViaWebView(url)
        if (body.isBlank()) return emptyList()
        val list = runCatching {
            json.parseToJsonElement(body).jsonObject["list"] as? JsonArray
        }.getOrNull() ?: return emptyList()
        return list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj.str("vod_name").trim()
            if (name.isBlank()) return@mapNotNull null
            // 接口模式不走详情页：url 直接用 api://<vod_name> 承载标题，
            // 供 chaptersViaApi 取回搜索词。
            SearchHit(
                rule = rule.name,
                title = name,
                url = API_SCHEME + name,
                cover = absUrl(rule.baseUrl, obj.str("vod_pic")).https()
            )
        }.distinctBy { it.title }
    }

    // Nivii 云端爬虫模式
    // 搜索/详情走 WebSocket 调云端爬虫；播放时再调 play 拿直链。
    // URL 用 nivii:// 协议承载参数，播放入口解析后调 NiviiClient.play()。

    private const val NIVII_SCHEME = "nivii://"

    // jiong 源优先本机直连（官方签名，搜索/详情实测各 0.1s），
    // 失败再回退云端桥。旧实现所有请求都走 WS 桥 + 手机代答，
    // 一次搜索要 3~10 秒，这就是「打开剧集半天不出来」的根因。
    private suspend fun searchNiviiRaw(rule: KazumiRule, keyword: String): List<JsonObject> {
        if (JiongApi.supports(rule.sourceKey)) {
            val fast = runCatching { JiongApi.search(keyword) }.getOrDefault(emptyList())
            if (fast.isNotEmpty()) return fast
        }
        return NiviiClient.search(rule.sourceKey, keyword)
    }

    private suspend fun detailNiviiRaw(rule: KazumiRule, vodId: String): JsonObject? {
        if (JiongApi.supports(rule.sourceKey)) {
            runCatching { JiongApi.detail(vodId) }.getOrNull()?.let { return it }
        }
        return NiviiClient.detail(rule.sourceKey, vodId)
    }

    // 播放页元数据：jiong 源直连拿搜索+详情，避免再等一次 WS 往返。
    suspend fun searchWithDetailFast(
        rule: KazumiRule,
        keyword: String
    ): Pair<List<JsonObject>, JsonObject?> {
        val list = searchNiviiRaw(rule, keyword)
        val first = list.firstOrNull() ?: return list to null
        val id = first.str("vod_id").trim()
        if (id.isBlank()) return list to null
        return list to detailNiviiRaw(rule, id)
    }

    private suspend fun searchNivii(rule: KazumiRule, keyword: String): List<SearchHit> {
        val kw = keyword.trim()
        // 先按原词搜；空结果时逐级降级 —— 「仙逆剧场版 弑仙之战」
        // 这类带副标题/剧场版的长名整串搜必空，降级到主标题或核心名才命中。
        var list = searchNiviiRaw(rule, kw)
        if (list.isEmpty() && kw.isNotEmpty()) {
            for (alt in degradeKeywords(kw).drop(1)) {
                val l = searchNiviiRaw(rule, alt)
                if (l.isNotEmpty()) {
                    list = l
                    break
                }
            }
        }
        if (list.isEmpty()) {
            val proxyInfo = NiviiClient.lastProxyLog
            lastError = NiviiClient.lastError.ifBlank { "Nivii 无搜索结果" } +
                if (proxyInfo.isNotBlank()) " | $proxyInfo" else ""
            return emptyList()
        }
        lastError = ""
        // 按标题相似度重排，把最像目标片的一条放到最前：
        // 降级搜索（如用「仙逆」搜「仙逆剧场版 弑仙之战」）时，
        // 原顺序第一条不一定是目标，盲取第一条会播错片。
        val wantNorm = normalizeTitle(kw)
        if (wantNorm.isNotBlank()) {
            list = list.sortedByDescending {
                titleScore(it.str("vod_name").trim(), wantNorm, kw)
            }
        }
        // 把「片名 → vod_id」记下来（内存+磁盘）。
        // 有了这张表，首页/收藏点进播放页就能直接拿 vod_id 查详情，
        // 完全跳过搜索：搜一次，之后永久免搜。
        list.forEach { obj ->
            val name = obj.str("vod_name").trim()
            val id = obj.str("vod_id").trim()
            if (name.isNotBlank() && id.isNotBlank()) {
                val k = rule.name + "|" + normalizeTitle(name)
                if (vodIdMap[k] != id) {
                    vodIdMap[k] = id
                    vodIdDirty = true
                }
            }
        }
        if (vodIdDirty) schedulePersistVodIds()
        return list.mapNotNull { obj ->
            val name = obj.str("vod_name").trim()
            val id = obj.str("vod_id").trim()
            if (name.isBlank() || id.isBlank()) return@mapNotNull null
            SearchHit(
                rule = rule.name,
                title = name,
                url = NIVII_SCHEME + id,
                cover = obj.str("vod_pic").ifBlank { "" }.https()
            )
        }.distinctBy { it.title }
    }

    private suspend fun chaptersNivii(rule: KazumiRule, pageUrl: String): List<PlayRoad> {
        val raw = pageUrl.removePrefix(NIVII_SCHEME).trim()
        val vodId = raw.substringBefore("||").trim()
        // 元数据 effect 已经用同一个片名搜过、详情里就带剧集列表。
        // 直接用缓存，不再为「取剧集」二次搜索 —— 这正是「无搜索结果」的来源：
        // 第一遍搜到了，第二遍撞上限频/WS 抖动就回空。
        NiviiClient.cachedDetail(rule.sourceKey, raw)?.let { d ->
            return parseNiviiDetail(d, NiviiClient.knownVodId(rule.sourceKey, raw).orEmpty())
        }
        // 有 vod_id 就直接查详情，绝不搜索。
        // 收藏/追番里缓存的地址就是 nivii://<vod_id>，重进时一步到位。
        // 也接受 `vod_id||play_type||集名`（集数地址反推/旧缓存），
        // 首段是数字就当 ID 查；查不到再降级搜索（不会误伤纯数字片名）。
        if (vodId.isNotBlank() && vodId.all { it.isDigit() }) {
            val detail = detailNiviiRaw(rule, vodId)
            if (detail != null) return parseNiviiDetail(detail, vodId)
            // 详情失败才退化为关键词搜索（例如剧库已改 ID）
        }
        // 先查「片名→vod_id」表：预取/历史搜索存过 ID 的，
        // 这里直接用它查详情，无需再搜一遍。这才是「为什么不搜索也能播」。
        val known = cachedVodId(rule.name, raw)
        if (!known.isNullOrBlank()) {
            val detail = detailNiviiRaw(rule, known)
            if (detail != null) return parseNiviiDetail(detail, known)
        }
        // 表里没有（第一次看这部）：才走搜索，并顺手把 ID 记进表里
        // 把剧名交给 searchWithDetail，搜索命中后在同一流程里取详情。
        // 改为降级搜索：完整片名搜不到时逐级放宽关键词。
        val (hits, detail) = searchNiviiFallback(rule, raw)
        if (detail == null) {
            lastError = NiviiClient.lastError.ifBlank {
                if (hits.isEmpty()) "Nivii 无搜索结果" else "Nivii 取详情失败"
            }
            return emptyList()
        }
        return parseNiviiDetail(detail, vodId = "")
    }

    // Nivii 搜索降级链。完整片名在 Nivii 常常搜不到 —— 例如
    // 「仙逆剧场版 弑仙之战」这种带副标题 / 剧场版标记的长名，整串搜直接
    // 返回空，观感就是「取剧集失败：Nivii 无搜索结果」。
    //
    // 依次尝试：原片名 → 去空格 → 空格前主标题 → 去版本后缀的核心名 →
    // 核心名前 4 字。命中后按标题相似度挑最佳条目，不再盲取第一条
    // （避免「搜错片、播错片」）；全都不像就返回 null，宁可报无结果。
    private suspend fun searchNiviiFallback(
        rule: KazumiRule,
        rawTitle: String
    ): Pair<List<JsonObject>, JsonObject?> {
        val title = rawTitle.trim()
        if (title.isEmpty()) return emptyList<JsonObject>() to null
        val want = normalizeTitle(title)
        val keywords = degradeKeywords(title)

        var lastHits: List<JsonObject> = emptyList()
        for (kw in keywords) {
            val list = searchNiviiRaw(rule, kw)
            if (list.isEmpty()) continue
            lastHits = list
            val best = pickBestHit(list, want, title) ?: continue
            val id = best.str("vod_id").trim()
            if (id.isBlank()) continue
            val d = detailNiviiRaw(rule, id) ?: continue
            // 记进「片名 → vod_id」表，下次直接免搜
            val name = best.str("vod_name").trim()
            if (name.isNotBlank()) {
                val k = rule.name + "|" + normalizeTitle(name)
                if (vodIdMap[k] != id) {
                    vodIdMap[k] = id
                    vodIdDirty = true
                }
            }
            if (vodIdDirty) schedulePersistVodIds()
            return list to d
        }
        return lastHits to null
    }

    // 搜索关键词降级候选：原片名 → 去空格 → 空格前主标题 →
    // 去掉「剧场版/第N季/OVA」等后缀的核心名 → 核心名前 4 字。
    // 搜索页与播放页共用，避免同一部片两处表现不一致。
    private fun degradeKeywords(rawTitle: String): List<String> {
        val title = rawTitle.trim()
        if (title.isEmpty()) return emptyList()
        val mainTitle = title.split(Regex("\\s+")).firstOrNull().orEmpty()
        val core = stripEditionSuffix(if (mainTitle.isNotBlank()) mainTitle else title)
        return buildList {
            add(title)                                                      // 原样
            val compact = title.replace(Regex("\\s+"), "")
            if (compact != title) add(compact)                              // 去空格
            if (mainTitle.isNotBlank() && mainTitle != title) add(mainTitle) // 主标题
            if (core.isNotBlank() && core != title && core != mainTitle) add(core)
            if (core.length > 4) add(core.take(4))                          // 核心名前 4 字
        }.distinct().filter { it.isNotBlank() }
    }

    // 去掉「剧场版 / 电影版 / 第N季 / OVA / 特别篇」等版本后缀，得到核心片名。
    private fun stripEditionSuffix(name: String): String =
        name.replace(
            Regex(
                "(?i)\\s*(剧场版|电影版|特别篇|特别版|番外篇?|OVA|OAD|SP|第[0-9一二三四五六七八九十]+[季期部]|[0-9]+(st|nd|rd|th)?\\s*season)"
            ),
            ""
        ).replace(Regex("\\s+"), "").trim()

    // 在搜索命中里挑最像目标片的条目。评分：完全同名 120 → 互相包含 85 →
    // 共同前缀每字 12（至少 2 字）；原标题带「剧场版/电影版」时，
    // 命中里同样带标记的再加 15。低于 2 字前缀一律不用（宁可空）。
    private fun pickBestHit(
        list: List<JsonObject>,
        wantNormalized: String,
        wantRaw: String
    ): JsonObject? {
        var best: JsonObject? = null
        var bestScore = 0
        list.forEach { obj ->
            val score = titleScore(obj.str("vod_name").trim(), wantNormalized, wantRaw)
            if (score > bestScore) {
                bestScore = score
                best = obj
            }
        }
        return if (bestScore >= 24) best else null
    }

    // 标题相似度评分：完全同名 120 → 互相包含 85 → 共同前缀每字 12
    // （至少 2 字）；原标题带「剧场版/电影版」时，命中里同带标记的再加 15。
    // 低于 24（即不足 2 字前缀）视为不同片。
    private fun titleScore(name: String, wantNormalized: String, wantRaw: String): Int {
        if (name.isBlank() || wantNormalized.isBlank()) return 0
        val n = normalizeTitle(name)
        var score = when {
            n == wantNormalized -> 120
            n.contains(wantNormalized) || wantNormalized.contains(n) -> 85
            else -> {
                var common = 0
                val max = minOf(n.length, wantNormalized.length)
                while (common < max && n[common] == wantNormalized[common]) common++
                if (common >= 2) common * 12 else 0
            }
        }
        if (score > 0 && (wantRaw.contains("剧场版") || wantRaw.contains("电影版")) &&
            (name.contains("剧场版") || name.contains("电影版"))
        ) score += 15
        return score
    }

    // 把 Nivii detail 的 vod_play_from / vod_play_url 解析成线路列表。
    private fun parseNiviiDetail(detail: JsonObject, vodId: String): List<PlayRoad> {
        val froms = detail.str("vod_play_from").split(ROAD_SEP)
        val urls = detail.str("vod_play_url").split(ROAD_SEP)
        val keep = froms.map { it.trim() }.filter { it.isNotBlank() }
        val roads = ArrayList<PlayRoad>(urls.size)
        urls.forEachIndexed { index, group ->
            val flag = keep.getOrElse(index) { "" }
            val eps = group.split('#').mapNotNull { seg ->
                val s = seg.trim()
                if (s.isBlank()) return@mapNotNull null
                // 格式：集名$vod_id||play_type||集名
                val epName = s.substringBefore('$').trim()
                val param = s.substringAfter('$', s)
                // param = "vod_id||play_type||集名"，从中取 play_type
                val parts = param.split("||")
                val realId = parts.getOrElse(0) { vodId }
                val playType = parts.getOrElse(1) { "mp4" }
                val part = parts.getOrElse(2) { epName }
                val href = "${NIVII_SCHEME}${realId}||${playType}||${part}"
                PlayEpisode(epName.ifBlank { "第${index + 1}集" }, href)
            }.distinctBy { it.url }
                .sortedBy { episodeNumber(it.name) }
            if (eps.isNotEmpty()) {
                roads += PlayRoad(name = flag.ifBlank { "线路${roads.size + 1}" }, episodes = eps)
            }
        }
        return roads
    }

    // Nivii 播放地址解析：把 nivii://vod_id||play_type||part 解析成真实直链。
    // 返回 (直链, referer)，直链为空表示失败。
    // Nivii 直链预解析缓存：epUrl → (时间戳, 直链)。
    // 直链一般 30~60 分钟过期，TTL 取 20 分钟。预解析命中后
    // 点集数 0 等待直接播 ——「为什么要解析」的答案就是这一行。
    val niviiResolveCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()

    // 播放中后台预解析的放行判断，由播放页按缓冲余量设置。
    //
    // fix260 的做法是「播放一开始就全停预载」——保护了带宽，但连看时
    // 第 3 集往后每集都是冷解析（5~15 秒转圈），这就是「起播慢」。
    // 现在改成：缓冲有余量（>20s）才预取下一集，缓冲见底立即停，
    // 视频分片的带宽永远优先；弱网下缓冲永远不健康 → 自动退化为
    // 「播放即停」，不会比旧版更糟。
    @Volatile
    var prefetchGate: (() -> Boolean)? = null

    // 预解析单飞锁：同一时刻只允许一批预解析在跑。
    private val niviiPrefetchBusy = java.util.concurrent.atomic.AtomicBoolean(false)

    // 后台预解析某集直链（fire-and-forget，失败静默）。
    fun prefetchNiviiDirect(rule: KazumiRule, epUrls: List<String>) {
        // 只预解析前 2 集。
        // 旧逻辑从第 1 集一路排到 100+ 集（每 0.8s 一次 WS 解析），
        // 用户点第 3 集以后，请求排在几十个后台解析后面，再叠加目标站限频，
        // 起播要等十几秒 —— 这是「越改越慢」的直接原因。官方只解析当前集，
        // 这里保留前 2 集用于秒开，其余交给点击时按需解析。
        val batch = epUrls.take(2)
        if (batch.isEmpty()) return
        if (!niviiPrefetchBusy.compareAndSet(false, true)) return
        preloadScope.launch(Dispatchers.IO) {
            try {
            for (epUrl in batch) {
                if (playbackActive) {
                    // 播放中：有放行门（播放页设置）就按缓冲余量决定是否继续；
                    // 没有门（非播放页调用）保持旧行为直接停，不无谓抢带宽。
                    val gate = prefetchGate ?: break
                    var waited = 0L
                    while (!gate() && waited < 120_000L) {
                        kotlinx.coroutines.delay(1_000L)
                        waited += 1_000L
                    }
                    if (!gate()) break
                }
                val now = System.currentTimeMillis()
                val cachedNow = niviiResolveCache[epUrl]
                if (cachedNow != null && now - cachedNow.first < 20 * 60_000L && cachedNow.second.isNotBlank()) {
                    continue
                }
                val r = runCatching { resolveNivii(rule, epUrl) }.getOrNull() ?: continue
                if (r.first.isNotBlank()) {
                    niviiResolveCache[epUrl] = System.currentTimeMillis() to r.first
                }
                // 播放中放慢到 1.5s 间隔，未播放 0.8s：都低于目标站限频阈值
                kotlinx.coroutines.delay(if (playbackActive) 1_500L else 800L)
            }
            } finally {
                niviiPrefetchBusy.set(false)
            }
        }
    }

    // 同一集的解析请求合并：预解析与用户起播经常同时打同一集，
    // 云端爬虫按会话/IP 限频，两路并发很容易被限速（表现为 8~9 秒才回来）。
    // 这里让第二个调用者直接等第一个的结果，不再重复发请求。
    private val niviiInflight =
        java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<Pair<String, String>>>()

    suspend fun resolveNivii(rule: KazumiRule, epUrl: String): Pair<String, String> =
        withContext(Dispatchers.IO) {
            // 先查预解析缓存，命中直接返回 —— 点集数零等待。
            niviiResolveCache[epUrl]?.let { (ts, v) ->
                if (System.currentTimeMillis() - ts < 20 * 60_000L && v.isNotBlank()) {
                    val referer = runCatching {
                        val u = java.net.URI(v); "${u.scheme}://${u.host}/"
                    }.getOrDefault("")
                    return@withContext v to referer
                }
                niviiResolveCache.remove(epUrl)
            }
            // 已有同一集的解析在跑 → 直接复用它的结果
            val mine = kotlinx.coroutines.CompletableDeferred<Pair<String, String>>()
            val running = niviiInflight.putIfAbsent(epUrl, mine)
            if (running != null) return@withContext running.await()
            try {
                val result = resolveNiviiOnce(rule, epUrl)
                mine.complete(result)
                result
            } catch (t: Throwable) {
                mine.completeExceptionally(t)
                throw t
            } finally {
                niviiInflight.remove(epUrl, mine)
            }
        }

    // 真正的解析动作（不含缓存与并发合并）。
    private suspend fun resolveNiviiOnce(rule: KazumiRule, epUrl: String): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val param = epUrl.removePrefix(NIVII_SCHEME)
            val parts = param.split("||")
            val vodId = parts.getOrElse(0) { "" }
            val playType = parts.getOrElse(1) { "mp4" }
            val part = parts.getOrElse(2) { "第1集" }
            if (vodId.isBlank()) return@withContext "" to ""
            // 解析加 25s 硬超时。
            // 旧实现没有任何超时，NiviiClient.play 内部「首次 + 换 token 重试 +
            // 3 次退避重试」全跑完最坏要 75 秒，期间播放器一直黑屏转圈 ——
            // 用户圈出来的「正在解析」卡死就是这个。
            val urls = withTimeoutOrNull(25_000L) {
                NiviiClient.play(rule.sourceKey, vodId, playType, part)
            } ?: run {
                lastError = "Nivii 解析超时"
                return@withContext "" to ""
            }
            // 取第一个清晰度（通常是蓝光/4K）；空串/非媒体直链则往后找下一个
            val direct = urls.map { it.second }
                .firstOrNull { it.isNotBlank() && isDirectMedia(it) }
                ?: urls.firstOrNull()?.second.orEmpty()
            val referer = runCatching {
                val u = java.net.URI(direct)
                "${u.scheme}://${u.host}/"
            }.getOrDefault("")
            direct to referer
        }

    // 判断是否是 Nivii 编码的播放地址。
    fun isNiviiUrl(url: String): Boolean = url.startsWith(NIVII_SCHEME)

    // 接口模式取剧集。入参既可能是标题，也可能是 search() 返回的
    // `${baseUrl}/detail/<id>` 伪详情页 URL —— 两种都还原成搜索词。
    private suspend fun chaptersViaApi(rule: KazumiRule, pageUrlOrTitle: String): List<PlayRoad> {
        val kw = apiTitleFrom(rule, pageUrlOrTitle)
        if (kw.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(kw, Charsets.UTF_8.name())
        var body = get(rule.apiUrl.replace("@keyword", encoded), rule.baseUrl)
        if (body.isBlank()) body = getViaWebView(rule.apiUrl.replace("@keyword", encoded))
        if (body.isBlank()) return emptyList()
        val list = runCatching {
            json.parseToJsonElement(body).jsonObject["list"] as? JsonArray
        }.getOrNull() ?: return emptyList()
        val objs = list.mapNotNull { it as? JsonObject }
        // 命中优先级：完全相等 → 互为前缀 → 互相包含
        val hit = objs.firstOrNull { it.str("vod_name").trim().equals(kw, true) }
            ?: objs.firstOrNull {
                val n = it.str("vod_name").trim()
                n.startsWith(kw) || kw.startsWith(n)
            }
            ?: objs.firstOrNull {
                val n = it.str("vod_name").trim()
                n.contains(kw) || kw.contains(n)
            }
            ?: objs.firstOrNull()
            ?: return emptyList()

        val froms = hit.str("vod_play_from").split(ROAD_SEP)
        val urls = hit.str("vod_play_url").split(ROAD_SEP)
        // 只保留挂载点标记里出现的线路（无标记则全收）
        val keep = froms.map { it.trim() }.filter { it.isNotBlank() }
        val roads = ArrayList<PlayRoad>(urls.size)
        urls.forEachIndexed { index, group ->
            val flag = keep.getOrElse(index) { "" }
            if (rule.apiFlag.isNotBlank() && flag.isNotBlank() && flag != rule.apiFlag) return@forEachIndexed
            val eps = group.split('#').mapNotNull { seg ->
                val s = seg.trim()
                if (s.isBlank()) return@mapNotNull null
                // 形如「第01集$http://xxx.m3u8」，也可能只有 URL
                val name = s.substringBefore(EP_SEP).trim()
                val link = s.substringAfter(EP_SEP, s).trim()
                val href = absUrl(rule.baseUrl, link)
                if (href.isBlank()) return@mapNotNull null
                PlayEpisode(name.ifBlank { "第${index + 1}集" }, href)
            }.distinctBy { it.url }
                .sortedBy { episodeNumber(it.name) }
            if (eps.isNotEmpty()) {
                roads += PlayRoad(name = flag.ifBlank { "线路${roads.size + 1}" }, episodes = eps)
            }
        }
        return roads
    }

    // 直链媒体判定：接口模式给出的就是 m3u8/mp4，可直接喂播放器。
    fun isDirectMedia(url: String): Boolean {
        val u = url.substringBefore('#').substringBefore('?').lowercase()
        return u.endsWith(".m3u8") || u.endsWith(".mp4") || u.endsWith(".flv") || u.endsWith(".mkv")
    }

    // 画质优化把 HLS master 解析成"最高码率的 media playlist 直链"。
    //
    // 背景：本站 m3u8 的 master 里 `BANDWIDTH` 声明值严重失真（如最大源写 128，
    // 实际分片码率 ~2.6Mbps）。ExoPlayer 默认按 BANDWIDTH 做自适应，会被这个
    // 假值误导，选了低清轨道 → 画面发糊。
    //
    // 做法：直接读 master，按 RESOLUTION（面积）> BANDWIDTH 选出最高档变体，
    // 返回该变体的 media playlist 绝对地址；播放器拿到的是单条 media playlist，
    // 没有可选轨道，自然不会降质。解析失败则原样返回。
    suspend fun bestVariant(url: String, referer: String): String = withContext(Dispatchers.IO) {
        if (!url.substringBefore('?').lowercase().endsWith(".m3u8")) return@withContext url
        // 限时 4s：个别源（如最大）CDN 多 IP，DNS 轮询很慢；解析超时就退回 master，
        // 绝不因为"画质优化"把播放卡死。
        val body = runCatching {
            kotlinx.coroutines.withTimeoutOrNull(4_000) { get(url, referer) }
        }.getOrNull().orEmpty()
        if (body.isBlank() || "#EXTM3U" !in body) return@withContext url
        // 单条 media playlist（含 #EXTINF）直接返回，无需处理
        if (body.contains("#EXTINF")) return@withContext url
        val lines = body.lines()
        // 收集 (分辨率像素数, BANDWIDTH, 相对地址)
        data class Variant(val pixels: Long, val bw: Long, val path: String)
        val variants = ArrayList<Variant>()
        var pendingPixels = 0L
        var pendingBw = 0L
        for (raw in lines) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-STREAM-INF", true)) {
                pendingPixels = Regex("""RESOLUTION=(\d+)x(\d+)""").find(line)?.let { m ->
                    val w = m.groupValues[1].toLongOrNull() ?: 1L
                    val h = m.groupValues[2].toLongOrNull() ?: 1L
                    w * h
                } ?: 0L
                pendingBw = Regex("""BANDWIDTH=(\d+)""").find(line)
                    ?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            } else if (line.isNotBlank() && !line.startsWith("#")) {
                variants += Variant(pendingPixels, pendingBw, line)
                pendingPixels = 0L
                pendingBw = 0L
            }
        }
        if (variants.isEmpty()) return@withContext url
        // 先按分辨率面积，再按带宽，取最大
        val best = variants.maxWithOrNull(
            compareBy<Variant> { it.pixels }.thenBy { it.bw }
        ) ?: return@withContext url
        // 注意：m3u8 的相对路径是相对 master 所在目录（RFC 3986，相对最后一段），
        // 不能用 absUrl —— 那会把 base 当目录补 "/"，得到 index.m3u8/xxx 的 404 地址。
        return@withContext runCatching {
            java.net.URI(url).resolve(best.path).toString()
        }.getOrDefault(url)
    }

    // 播放页里「明文写着直链」的几种写法，全部覆盖：
    // 1) 苹果CMS 标准 player_aaaa 配置：{"url":"http://x.m3u8","url_next":...}
    // 2) JS 变量赋值：player.m3u8 = "http://x.m3u8" / var videoUrl = '...'
    // 3) 干脆把 m3u8/mp4 地址裸露在 HTML 里（属性、脚本字符串都算）
    private val DIRECT_URL_RES = listOf(
        Regex(""""url"\s*:\s*"([^"]+?\.(?:m3u8|mp4|flv)(?:\?[^"]*)?)"""", RegexOption.IGNORE_CASE),
        Regex("""(?:player|video|videoUrl|source|sourceUrl)\w*\s*=\s*["']([^"']+?\.(?:m3u8|mp4|flv)(?:\?[^"']*)?)["']""", RegexOption.IGNORE_CASE),
        Regex("""["']((?:https?:)?// +?\.(?:m3u8|mp4|flv)(?:\?[^"'\s<>\\]*)["'])""", RegexOption.IGNORE_CASE)
    )

    // 服务端解析集数页里的明文直链 —— 绕开 WebView 嗅探。
    //
    // 为什么需要它：站点规则点集数后原本靠一个隐藏 WebView 加载播放页、拦截
    // 请求嗅探 m3u8。但那个 WebView 走系统 DNS，在用户网络下 baimaodm 被污染，
    // 播放页压根加载不出来 → 界面永远停在「正在解析播放地址…」→ 最后报
    // 「这一集没抓到播放地址」。
    //
    // 这里改走 OkHttp（已挂 DoH 加密 DNS），直接读源码抠直链。返回 null 表示
    // 这个页面没有明文直链（那就仍需 WebView 嗅探，例如 MSE/blob: 播放的站点）。
    //
    // @return 直链 URL，或 null
    suspend fun resolveDirect(pageUrl: String, referer: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                kotlinx.coroutines.withTimeoutOrNull(15_000) {
                    val html = get(pageUrl, referer)
                    if (html.isBlank()) return@withTimeoutOrNull null
                    for (re in DIRECT_URL_RES) {
                        for (m in re.findAll(html)) {
                            var u = m.groupValues[1].trim()
                            u = u.replace("\\/", "/")   // JS 里常见的转义斜杠
                            if (u.startsWith("//")) u = "https:$u"
                            if (!u.startsWith("http", true)) continue
                            if (isDirectMedia(u)) return@withTimeoutOrNull u
                        }
                    }
                    null
                }
            }.getOrNull()
        }

    // DM84 修复HHJX「前端解析器」内嵌播放地址的服务端抓取。
    //
    // 症状：DM84 动漫（番剧）点集数后界面永远停在「正在解析播放地址…」，约 30 秒后
    // 报「这一集没抓到播放地址」；但同一站点的动漫电影能正常播放。
    //
    // 根因（实测 curl 逐跳验证）：
    // 1. 番剧集数页 `/p/{id}-{line}-{ep}.html` 源码里没有任何明文 m3u8，
    // 也没有 `player_aaaa` / `player.m3u8` 这类可正则的标记
    // （`grep -c m3u8` = 0），所以 directMark 不适用，resolveDirect 必然返回 null。
    // 2. 它内嵌的是一个第三方加密播放器 iframe：
    // `<iframe src="https://hhjx.hhplayer.com/?url=<HEX>" name="tv">`
    // 3. hhplayer 页面是个纯前端解析器（artplayer + hls.js）。真正的
    // m3u8 由它的后端接口 `POST /api/parse` 返回 —— 而那个请求发生在
    // 跨域 iframe 内部，宿主 App 的 WebView 嗅探拦不到（嗅探只能看到
    // 主 frame 和自己的子资源）。于是 repeat(60)×500ms 空转 30 秒 → 失败。
    // 4. 电影走的是另一条链路（zip0 等直链源），所以能播。
    //
    // 做法：完全绕开 WebView 嗅探，用已挂 DoH 的 OkHttp 复刻浏览器的三步：
    // 集数页 → 抠 iframe src → 拉 hhplayer 页 → 正则取 `__HHJX_BOOTSTRAP__`
    // （内含 url/t/key 三个参数，key 是服务端签发的时效令牌）→ POST /api/parse
    // → 返回体里的 `url` 就是真实 m3u8（实测 200，23144 B，VOD，带 .ts 分片）。
    //
    // 注意 `t`/`key` 是一次一签、有时效的，所以每一步都实时抓取，不能缓存。
    //
    // @return 真实播放直链，或 null（表示这个页面不是 hhplayer 型，交给上层兜底）
    suspend fun resolveHhplayer(pageUrl: String, referer: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                kotlinx.coroutines.withTimeoutOrNull(20_000) {
                    // ── 第 1 步：集数页，抠出 hhplayer iframe 的 src ──
                    val page = get(pageUrl, referer)
                    if (page.isBlank()) {
                        lastError = "hhplayer: 集数页为空 ${KazumiEngine.hostOf(pageUrl)}"
                        return@withTimeoutOrNull null
                    }
                    val iframe = HHPLAYER_IFRAME_RE.find(page)
                        ?.groupValues?.getOrNull(1)
                        ?.let { decodeHtmlEntities(it.trim()) }
                        ?.let { if (it.startsWith("//")) "https:$it" else it }
                    if (iframe.isNullOrBlank() || !iframe.startsWith("http", true)) {
                        return@withTimeoutOrNull null   // 不是 hhplayer 型，安静退回
                    }
                    // ── 第 2 步：hhplayer 页面，取 __HHJX_BOOTSTRAP__ ──
                    val hh = get(iframe, pageUrl)
                    if (hh.isBlank()) {
                        lastError = "hhplayer: 解析器页为空 ${KazumiEngine.hostOf(iframe)}"
                        return@withTimeoutOrNull null
                    }
                    val boot = HHJX_BOOTSTRAP_RE.find(hh)
                        ?.groupValues?.getOrNull(1)
                        ?.trim()
                    if (boot.isNullOrBlank()) {
                        lastError = "hhplayer: 未找到 __HHJX_BOOTSTRAP__"
                        return@withTimeoutOrNull null
                    }
                    val obj = runCatching { json.parseToJsonElement(boot).jsonObject }.getOrNull()
                        ?: return@withTimeoutOrNull null
                    val u = obj.str("url")
                    val t = obj.str("t")
                    val key = obj.str("key")
                    if (u.isBlank() || t.isBlank() || key.isBlank()) {
                        lastError = "hhplayer: bootstrap 字段不全"
                        return@withTimeoutOrNull null
                    }
                    // ── 第 3 步：POST /api/parse 换真实 m3u8 ──
                    // t 是数字，必须保持数字字面量（带引号会被后端拒），因此不转义。
                    val body = """{"url":${jsStr(u)},"t":$t,"key":${jsStr(key)},"client_fallback":false}"""
                    val apiHost = KazumiEngine.hostOf(iframe)
                    val apiUrl = "${schemeOf(iframe)}://$apiHost/api/parse"
                    val resp = postJson(apiUrl, body, iframe)
                    if (resp.isBlank()) {
                        if (lastError.isBlank()) lastError = "hhplayer: /api/parse 无响应"
                        return@withTimeoutOrNull null
                    }
                    val root = runCatching { json.parseToJsonElement(resp).jsonObject }.getOrNull()
                        ?: return@withTimeoutOrNull null
                    val code = root.str("code")
                    val real = root.str("url")
                    if (code != "200" || real.isBlank()) {
                        lastError = "hhplayer: 解析接口返回 code=$code msg=${root.str("msg")}"
                        return@withTimeoutOrNull null
                    }
                    if (!isDirectMedia(real)) {
                        lastError = "hhplayer: 返回的不是媒体直链"
                        return@withTimeoutOrNull null
                    }
                    lastError = ""
                    real
                }
            }.getOrNull()
        }

    // 只取主机名，用于日志（异常输入不抛）。
    private fun hostOf(url: String): String =
        runCatching { java.net.URI(url).host }.getOrNull() ?: "?"

    private fun schemeOf(url: String): String =
        runCatching { java.net.URI(url).scheme }.getOrNull()?.takeIf { it.startsWith("http") } ?: "https"

    // JSON 字符串字面量（仅转义反斜杠与双引号，够用于 hex/URL/令牌）。
    private fun jsStr(s: String): String =
        '"' + s.replace("\\", "\\\\").replace("\"", "\\\"") + '"'

    // HTML 实体最小解码：iframe src 里可能写成 &amp; / &#38;。
    private fun decodeHtmlEntities(s: String): String =
        s.replace("&amp;", "&").replace("&#38;", "&")
            .replace("&#x2F;", "/").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")

    // hhplayer 播放器 iframe（DM84 等站点用它承载番剧播放页）
    private val HHPLAYER_IFRAME_RE =
        Regex("""<iframe[^>]+src\s*=\s*["']([^"']*hhplayer\.com[^"']*)["']""", RegexOption.IGNORE_CASE)

    // hhplayer 前端把解析参数烘在 window.__HHJX_BOOTSTRAP__ = {...}; 里
    private val HHJX_BOOTSTRAP_RE =
        Regex("""__HHJX_BOOTSTRAP__\s*=\s*(\{[^\n]*?\})\s*;""")

    suspend fun chapters(rule: KazumiRule, pageUrl: String): List<PlayRoad> =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(30_000) {
                if (rule.isApi) return@withTimeoutOrNull chaptersViaApi(rule, pageUrl)
                if (rule.isNivii) return@withTimeoutOrNull chaptersNivii(rule, pageUrl)
                var html = get(pageUrl, rule.baseUrl)
                // 同 search：详情页也可能是 JS 渲染的空壳，过短则交给 WebView 渲染
                if (html.length < 15_000) {
                    val rendered = getViaWebView(pageUrl)
                    if (rendered.length > html.length) html = rendered
                }
                if (html.isBlank()) return@withTimeoutOrNull emptyList()
                val doc = Jsoup.parse(html, rule.baseUrl)
                val root = doc.body() ?: doc
                // 1. 先用规则里定义的 XPath
                var roads = XPathLite.select(root, rule.chapterRoads)
                // 2. 如果规则 XPath 没命中，用通用 fallback 选择器（覆盖各站常见结构）
                if (roads.isEmpty()) {
                    roads = root.select(
                        ".play_list, .playlist, .anthology-list, .stui-content__playlist, " +
                            ".vod_list, .video_list, .movurl, [class*='playlist'], [class*='play_list'], " +
                            ".anthology, .episodes, .episode-list, [class*='movurl']"
                    )
                }
                // 3. 再兜底：找所有包含 <a> 的 ul
                if (roads.isEmpty()) {
                    roads = root.select("ul").filter { ul ->
                        ul.select("li a").size >= 3
                    }
                }
                roads.mapIndexed { index, roadEl ->
                    // 先按规则的 chapterResult 取，再用通用 fallback
                    var eps = XPathLite.select(roadEl, rule.chapterResult).mapNotNull { a ->
                        val name = a.text().trim().ifBlank { a.attr("title") }.trim()
                        val href = absUrl(rule.baseUrl, a.absUrl("href").ifBlank { a.attr("href") })
                        if (name.isBlank() || href.isBlank()) null else PlayEpisode(name, href)
                    }
                    // fallback：直接找所有 a
                    if (eps.isEmpty()) {
                        eps = roadEl.select("a").mapNotNull { a ->
                            val name = a.text().trim().ifBlank { a.attr("title") }.trim()
                            val href = absUrl(rule.baseUrl, a.absUrl("href").ifBlank { a.attr("href") })
                            if (name.isBlank() || href.isBlank()) null else PlayEpisode(name, href)
                        }
                    }
                    eps = eps.distinctBy { it.url }
                        .sortedBy { episodeNumber(it.name) }
                    PlayRoad(name = "线路${index + 1}", episodes = eps)
                }.filter { it.episodes.isNotEmpty() }
            } ?: emptyList()
        }

    // 从集名里提取集号，纯数字优先，否则取末尾数字段。
    //
    // internal 而非 private：追番更新检查器（[com.duck.acg.data.AnimeUpdateChecker]）
    // 要用同一套规则判断「最新是第几集」，两处各写一份迟早会跑偏
    // （比如「第12话」vs「12」的解析差异会让检查器一直误报新集）。
    internal fun episodeNumber(name: String): Int {
        val n = name.trim()
        n.toIntOrNull()?.let { return it }
        val m = Regex("""(\d+)""").find(n)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE
    }

    suspend fun bestHit(rule: KazumiRule, title: String): SearchHit? {
        val hits = search(rule, title)
        if (hits.isEmpty()) return null
        val key = title.trim()
        return hits.firstOrNull { it.title.equals(key, true) }
            ?: hits.firstOrNull { it.title.contains(key) || key.contains(it.title) }
            ?: hits.first()
    }

    private fun parseNextCalendar(body: String): List<AnimeCard> {
        if (body.isBlank()) return emptyList()
        val root = json.parseToJsonElement(body).jsonObject
        val out = ArrayList<AnimeCard>(80)
        for (i in 1..7) {
            val day = root["$i"] as? JsonArray ?: continue
            val weekday = weekdays.getOrElse(i) { "" }
            for (item in day) {
                val subject = (item as? JsonObject)?.get("subject") as? JsonObject ?: continue
                cardFromSubject(subject, weekday)?.let { out += it }
            }
        }
        return out.distinctBy { it.title }
    }

    private fun parseLegacyCalendar(body: String): List<AnimeCard> {
        if (body.isBlank()) return emptyList()
        val root = json.parseToJsonElement(body).jsonArray
        val out = ArrayList<AnimeCard>(80)
        for (day in root) {
            val obj = day as? JsonObject ?: continue
            val weekday = obj["weekday"]?.jsonObject
                ?.get("cn")?.jsonPrimitive?.contentOrNull.orEmpty()
            val items = obj["items"] as? JsonArray ?: continue
            for (item in items) {
                val it = item as? JsonObject ?: continue
                cardFromSubject(it, weekday)?.let { out += it }
            }
        }
        return out.distinctBy { it.title }
    }

    private fun cardFromSubject(it: JsonObject, weekday: String = ""): AnimeCard? {
        val title = it.str("nameCN", "name_cn", "name")
        if (title.isBlank()) return null
        val images = it["images"] as? JsonObject
        val cover = listOf("large", "common", "medium", "small")
            .mapNotNull { key -> images?.str(key)?.takeIf { c -> c.isNotBlank() } }
            .firstOrNull()
            .orEmpty()
            .https()
        val air = it.str("date", "air_date", "info")
        return AnimeCard(title = title, cover = cover, weekday = weekday, airDate = air)
    }

    private fun JsonObject.str(vararg keys: String): String {
        for (key in keys) {
            val raw = this[key] ?: continue
            val value = runCatching { raw.jsonPrimitive.contentOrNull }.getOrNull()
            if (!value.isNullOrBlank()) return value
        }
        return ""
    }

    private fun coverOf(el: Element, base: String): String {
        // 1. 优先取元素自身的封面属性（DM84 等站点用 a.cover[data-bg]，无 img）
        val selfAttrs = listOf("data-bg", "data-src", "data-original", "data-url", "src", "style")
        for (attr in selfAttrs) {
            val v = el.attr(attr)
            if (v.isNotBlank()) {
                val url = if (attr == "style") extractBgFromStyle(v) else v
                if (url.isNotBlank()) return absUrl(base, url).https()
            }
        }
        // 2. 查找子元素中的封面（a.cover / img / 任何带 data-bg 的元素）
        val coverChild = el.selectFirst("a.cover, .cover, img, [data-bg], [data-src]")
        if (coverChild != null) {
            for (attr in selfAttrs) {
                val v = coverChild.attr(attr)
                if (v.isNotBlank()) {
                    val url = if (attr == "style") extractBgFromStyle(v) else v
                    if (url.isNotBlank()) return absUrl(base, url).https()
                }
            }
        }
        // 3. 兜底：任意 img
        val img = el.selectFirst("img") ?: return ""
        val raw = listOf("data-src", "data-original", "data-url", "data-bg", "src")
            .map { img.attr(it) }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
        return absUrl(base, img.absUrl("src").ifBlank { raw }).https()
    }

    // 从 style="background:url(...)" 里抠出图片地址。
    private fun extractBgFromStyle(style: String): String {
        val m = Regex("""url\(['"]?([^'")]+)['"]?\)""").find(style)
        return m?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun get(url: String, referer: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json,text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("Referer", referer)
            .get()
            .build()
        return execute(req)
    }

    private fun postJson(url: String, jsonBody: String, referer: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json")
            .header("Referer", referer)
            .post(jsonBody.toRequestBody(jsonMedia))
            .build()
        return execute(req)
    }

    private fun execute(req: Request): String {
        val t0 = System.currentTimeMillis()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    lastError = "HTTP ${resp.code} ${req.url.host}"
                    return ""
                }
                val bytes = resp.body?.bytes() ?: run {
                    lastError = "空响应体 ${req.url.host}"
                    return ""
                }
                lastError = ""
                val charset = resp.body?.contentType()?.charset() ?: guessCharset(bytes)
                return String(bytes, charset)
            }
        } catch (e: Exception) {
            // 原来是 runCatching 静默吞掉，导致界面只看到「没有剧集」，查不到原因。
            lastError = "${e.javaClass.simpleName}: ${e.message?.take(120)} @${req.url.host} " +
                "(${System.currentTimeMillis() - t0}ms)"
            return ""
        }
    }

    private fun guessCharset(bytes: ByteArray): Charset {
        val head = String(bytes.copyOf(minOf(bytes.size, 512)), Charsets.ISO_8859_1).lowercase()
        return when {
            "gbk" in head || "gb2312" in head || "gb18030" in head -> Charset.forName("GBK")
            else -> Charsets.UTF_8
        }
    }

    // WebView 兜底用系统 WebView（Chromium 内核）抓取 URL 的纯文本内容。
    //
    // 背景：实测部分网络对 OkHttp 的 TLS 握手（明文 SNI）直接发 RST
    // （界面显示 `SocketException: Connection reset @域名`），而同一设备的
    // 浏览器却能正常打开 —— 浏览器内核支持 ECH（加密 SNI）、QUIC、Happy
    // Eyeballs 等一整套绕行手段。WebView 与浏览器同内核同行为，用它请求
    // 就等于复刻用户浏览器里「能打开」的那条路径。
    //
    // 实现：主线程创建未 attach 的 headless WebView，加载完成后取
    // `document.body.innerText`（JSON 接口在浏览器里就是纯文本展示），
    // 20s 超时，用完即毁。
    private suspend fun getViaWebView(url: String): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            val ctx = appContext ?: return@withContext ""
            try {
                kotlinx.coroutines.withTimeoutOrNull(20_000) {
                    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                        val main = android.os.Handler(android.os.Looper.getMainLooper())
                        val wv = android.webkit.WebView(ctx)
                        cont.invokeOnCancellation { main.post { runCatching { wv.destroy() } } }
                        wv.settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            blockNetworkImage = true
                            userAgentString = UA
                        }
                        wv.webViewClient = object : android.webkit.WebViewClient() {
                            override fun onPageFinished(view: android.webkit.WebView, u: String) {
                                view.evaluateJavascript("document.body.innerText") { raw ->
                                    val text = runCatching {
                                        // evaluateJavascript 返回的是 JSON 字符串字面量，需要解一层
                                        if (raw == "null" || raw.isNullOrBlank()) ""
                                        else json.decodeFromString(String.serializer(), raw)
                                    }.getOrDefault("")
                                    if (cont.isActive) cont.resume(text)
                                    main.post { runCatching { view.destroy() } }
                                }
                            }
                        }
                        wv.loadUrl(url)
                    }
                } ?: ""
            } catch (e: Exception) {
                lastError = "WebView: ${e.javaClass.simpleName}: ${e.message?.take(100)}"
                ""
            }
        }

    // 跟随重定向，返回最终 URL（OkHttp 挂着 DoH，解析不受污染影响）。
    //
    // 背景（baimao 实测）：播放页 `www.baimaodm.com/play/xxx` 会 301 到
    // `www.bmmdmm.com/play/xxx`（再跳 m. 移动版）。用户网络下 baimaodm.com
    // 被 DNS 污染 —— WebView 第一步就死，301 都收不到；但 bmmdmm.com 是
    // 正常的（用户浏览器/app 内置浏览器都能打开）。所以先在 OkHttp 侧把
    // 整条重定向链走完，把最终 URL 交给 WebView 加载，入口域被污染
    // 也不影响。
    //
    // @return 最终 URL；任何异常时原样返回入参（退回旧行为）
    suspend fun resolveFinalUrl(url: String): String = withContext(Dispatchers.IO) {
        runCatching {
            kotlinx.coroutines.withTimeoutOrNull(12_000) {
                http.newCall(
                    Request.Builder().url(url).header("User-Agent", UA).build()
                ).execute().use { resp -> resp.request.url.toString() }
            }
        }.getOrNull() ?: url
    }

    private fun absUrl(base: String, href: String): String {
        val h = href.trim()
        if (h.isEmpty() || h.startsWith("javascript:", true)) return ""
        if (h.startsWith("http://", true) || h.startsWith("https://", true)) return h
        val root = if (base.endsWith("/")) base else "$base/"
        return runCatching { java.net.URI(root).resolve(h).toString() }.getOrDefault(h)
    }

    private fun String.https(): String = when {
        startsWith("//") -> "https:$this"
        startsWith("http://") -> "https://" + removePrefix("http://")
        else -> this
    }
}
