package com.duck.acg.data.dongpian

import android.content.Context
import com.duck.acg.data.kazumi.KazumiEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// souju6（搜剧AI）API 客户端 —— duck.6 换源原 dongpian13（懂片帝）同框架站点。
//
// 为什么要换：dongpian13 的官方线路（1080P-官方Z/S/B）匿名一律 401
// `playback_user_session_required`，实际基本播不了。souju6.ai 是同一套
// movie-card-runtime 框架（签名头结构完全一致，仅密钥不同），且官方线路
// `minimum_user_level: 0` —— 配上匿名会话即可直接解析播放（实测 2026-10-08，
// 《仙逆剧场版》官方 B/Z/S/R/C 全部成功）。
//
// 鉴权两件套：
// 1. HMAC-SHA256 请求签名 header（密钥来自 souju6 前端 movie-card-runtime-*.js）
// 2. 匿名会话 Cookie（ai_movie_session）—— 仅 resolve-line 接口需要。
// 通过 POST /v1/users/anonymous {"anonymous_id":"web_<uuid>"} 获取，
// 实测有效期一年；失效时自动重建重试一次。
//
// 完整链路（4 步）：
// 1. browse/catalog  → 拿目录/搜索结果（variantId + 封面）
// 2. catalog/{id}/episodes → 拿每集 episodeToken
// 3. playback/resolve/{episodeToken} → 拿 line_options（各线路 ticket）
// 4. playback/resolve-line POST {ticket} → 拿真实播放地址
//
// 详见 /workspace/搜剧AI播放源对接文档.md
object DongpianEngine {

    private const val BASE = "https://souju6.ai"

    // 签名密钥（前端硬编码常量，来自 souju6 前端 movie-card-runtime-*.js）。
    // 网站更新可能更换 —— 失效时需重新从前端 JS 抓取。
    private const val SIGN_KEY =
        "f39d73aa7a6426203cdee1ef17b31d3b7ea8c23f4c59c62a3a8aa0f39ee5e79d"

    private val http get() = KazumiEngine.http

    private val rand = SecureRandom()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    // GET 最大尝试次数（含首次）。
    private const val GET_ATTEMPTS = 3

    // 目录 / 集数的「上次成功结果」缓存。
    //
    // souju6 偶发返回 `HTTP 200` 但 `cards` / `episodes` 为空数组（限流或风控软失败），
    // 这种空结果不会抛异常，重试也拿不到数据。上层拿到空列表就直接显示「没有剧」。
    // 因此只在非空时写缓存；本次结果为空时，若该 key 曾经成功过，
    // 就用上次结果顶上，避免列表在「有 / 没有」之间来回跳。
    private data class CachedList<T>(val items: List<T>, val at: Long)

    private const val LIST_CACHE_TTL_MS = 10 * 60 * 1000L
    private val browseCache = ConcurrentHashMap<String, CachedList<DongpianCard>>()
    private val episodesCache = ConcurrentHashMap<String, CachedList<DongpianEpisode>>()

    private fun <T> ConcurrentHashMap<String, CachedList<T>>.putIfNonEmpty(
        key: String, items: List<T>
    ) {
        if (items.isEmpty()) return
        if (size > 256) clear()
        put(key, CachedList(items, System.currentTimeMillis()))
    }

    private fun <T> ConcurrentHashMap<String, CachedList<T>>.fallback(key: String): List<T> {
        val hit = get(key) ?: return emptyList()
        if (System.currentTimeMillis() - hit.at > LIST_CACHE_TTL_MS) {
            remove(key)
            return emptyList()
        }
        return hit.items
    }

    // ─────────────────── 匿名会话（duck.6 新增） ───────────────────

    private const val SESSION_FILE = "souju6_session.txt"
    private const val COOKIE_NAME = "ai_movie_session"

    // 会话 Cookie 值（形如 "ums_d_xxx"；不含 name 与分号）。
    @Volatile private var sessionCookie: String = ""

    // 匿名用户 ID：长期复用（服务端按它恢复用户），一次安装生成一次。
    @Volatile private var anonymousId: String = ""

    private var sessionFile: File? = null
    private val sessionMutex = Mutex()
    private val sessionScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Application 启动时调用：恢复磁盘会话 + 后台预热，首次播放免等一趟握手。
    fun init(context: Context?) {
        val dir = context?.applicationContext?.filesDir ?: return
        sessionFile = File(dir, SESSION_FILE)
        runCatching {
            val text = sessionFile?.takeIf { it.exists() }?.readText().orEmpty()
            if (text.isNotBlank()) {
                val parts = text.split("\n")
                anonymousId = parts.getOrNull(0).orEmpty().trim()
                sessionCookie = parts.getOrNull(1).orEmpty().trim()
            }
        }
        if (sessionCookie.isBlank()) {
            sessionScope.launch { runCatching { ensureSession() } }
        }
    }

    // 确保匿名会话可用；force=true 时强制重建（解析失败自愈用）。
    // Mutex 防止并发请求打出多个匿名用户。
    //
    // force 重建时连 anonymous_id 一起换新：旧身份可能已被
    // 服务端标记（风控/配额），复用旧 ID 重建等于没换 —— 直接弃旧换新。
    private suspend fun ensureSession(force: Boolean = false) {
        if (!force && sessionCookie.isNotBlank()) return
        sessionMutex.withLock {
            if (!force && sessionCookie.isNotBlank()) return
            if (force || anonymousId.isBlank()) {
                anonymousId = "web_" + java.util.UUID.randomUUID().toString()
            }
            val path = "/v1/users/anonymous"
            val body = JSONObject().put("anonymous_id", anonymousId).toString()
            val req = Request.Builder()
                .url(BASE + path)
                .headers(signedHeaders("POST", path, withCookie = false))
                .addHeader("content-type", "application/json")
                .addHeader("origin", BASE)
                .addHeader("user-agent", KazumiEngine.UA)
                .addHeader("referer", "$BASE/")
                .post(body.toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                // duck.10 修复服务端一次响应会下发多个 Set-Cookie：
                // 前几条是空值清除指令（ai_movie_session=; Max-Age=0），
                // 最后一条才是有效会话 token（ai_movie_session=ums_xxx; Max-Age=31535999）。
                // OkHttp 单数 header("Set-Cookie") 只返回第一个头（恰好是空值清除指令），
                // 直接解析会拿到空字符串 → sessionCookie 永远为空 → resolve-line 必然 401。
                // 改用复数 headers("Set-Cookie") 遍历全部，取 ai_movie_session 后非空的那条。
                val v = resp.headers("Set-Cookie")
                    .mapNotNull { hdr -> Regex("$COOKIE_NAME=([^;]+)").find(hdr)?.groupValues?.get(1) }
                    .firstOrNull { it.isNotBlank() }
                    .orEmpty()
                if (v.isNotBlank()) {
                    sessionCookie = v
                    runCatching { sessionFile?.writeText("$anonymousId\n$sessionCookie") }
                }
            }
        }
    }

    // ─────────────────── 签名与请求 ───────────────────

    // 生成 HMAC-SHA256 签名 header（待签串 = METHOD\npath\nts\nnonce，POST 不签 body）。
    private fun signedHeaders(method: String, path: String, withCookie: Boolean = true): Headers {
        val ts = System.currentTimeMillis().toString()
        val ncBytes = ByteArray(16).also { rand.nextBytes(it) }
        val nonce = ncBytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val msg = "$method\n$path\n$ts\n$nonce"
        val mac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(SIGN_KEY.toByteArray(), "HmacSHA256"))
        }
        val sig = mac.doFinal(msg.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val b = Headers.Builder()
            .add("accept", "application/json")
            .add("x-ai-movie-client-name", "movie-search-frontend")
            .add("x-ai-movie-client-version", "1.0.0")
            .add("x-ai-movie-protocol-version", "2026-07-05.library-v2.playback-v1")
            .add("x-ai-movie-timestamp", ts)
            .add("x-ai-movie-nonce", nonce)
            .add("x-ai-movie-signature", sig)
        // 匿名会话 Cookie：resolve-line 必需；其余接口带着也无害
        if (withCookie && sessionCookie.isNotBlank()) {
            b.add("cookie", "$COOKIE_NAME=$sessionCookie")
        }
        return b.build()
    }

    // GET 请求，带自动重试。
    //
    // souju6 在弱网 / CDN 抖动 / 短时限流时会偶发超时或 5xx，
    // 原来单次失败就直接抛异常，上层一律 `runCatching{}.getOrDefault(emptyList())`
    // 静默吞成空列表 —— 用户看到的就是「筛选页有时没剧」「官方源有时没剧集」。
    // 这里对可重试错误（网络异常、5xx、429）最多重试 [GET_ATTEMPTS] 次，
    // 退避递增；4xx 确定性错误不重试；协程取消必须原样传播。
    private suspend fun getJson(path: String): JSONObject = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for (attempt in 1..GET_ATTEMPTS) {
            if (attempt > 1) delay(200L * attempt)
            try {
                // 每次重试都重新签名：HMAC 里带时间戳与 nonce，不能复用旧 Request
                val req = Request.Builder()
                    .url(BASE + path)
                    .headers(signedHeaders("GET", path))
                    .addHeader("user-agent", KazumiEngine.UA)
                    .addHeader("referer", "$BASE/")
                    .build()
                var text = ""
                var code = -1
                http.newCall(req).execute().use { resp ->
                    code = resp.code
                    text = resp.body?.string().orEmpty()
                }
                if (code !in 200..299) {
                    val ex = RuntimeException("HTTP $code")
                    if (code in 400..499 && code != 429) throw NonRetryable(ex)
                    throw ex
                }
                return@withContext JSONObject(text)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: NonRetryable) {
                throw e.cause ?: e
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: RuntimeException("请求失败: $path")
    }

    // 4xx（429 除外）属于确定性失败，重试没有意义，直接抛出。
    private class NonRetryable(cause: Throwable) : RuntimeException(cause)

    private suspend fun postJson(path: String, body: String): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(BASE + path)
            .headers(signedHeaders("POST", path))
            .addHeader("content-type", "application/json")
            .addHeader("user-agent", KazumiEngine.UA)
            .addHeader("referer", "$BASE/")
            .post(body.toRequestBody(jsonMedia))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw RuntimeException("HTTP ${resp.code}")
            JSONObject(resp.body?.string().orEmpty())
        }
    }

    // 宽容版 POST：非 2xx 不抛异常，而是把响应体解析成 JSON 返回。
    //
    // souju6 的失败语义藏在 4xx 响应体里，例如会话缺失时
    // `401 {"statusCode":401,"code":"playback_user_session_required",
    // "state":"login_required","message":"该内容需要登录后播放"}`。
    // 用会抛异常的 postJson 只能拿到一个 "HTTP 401"，读不到具体错误码，
    // 就没法区分「会话失效（可自愈）」和「线路真失效」。
    private suspend fun postJsonLenient(path: String, body: String): JSONObject =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(BASE + path)
                .headers(signedHeaders("POST", path))
                .addHeader("content-type", "application/json")
                .addHeader("user-agent", KazumiEngine.UA)
                .addHeader("referer", "$BASE/")
                .post(body.toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                // 仅在能解析出 JSON 时返回；否则给出携带状态码的兜底对象
                runCatching { JSONObject(text) }.getOrElse {
                    JSONObject().put(
                        "error",
                        JSONObject().put("code", "http_${resp.code}")
                    )
                }
            }
        }

    // ─────────────────── 目录/搜索 ───────────────────

    // 拉取目录（trending）或搜索结果。
    // @param kind "movie" | "series" | "anime"
    // @param q 搜索关键词，空则拉 trending 目录
    // @param page 分页
    suspend fun browse(
        kind: String,
        q: String = "",
        page: Int = 1,
        limit: Int = 24,
        window: String = "week"
    ): List<DongpianCard> {
        val cacheKey = "$kind|$q|$page|$limit|$window"
        val path = if (q.isNotBlank()) {
            "/v1/browse/catalog?kind=$kind&q=${url(q)}&page=$page&limit=$limit"
        } else {
            "/v1/browse/catalog?sort=trending&window=$window&kind=$kind&page=$page&limit=$limit"
        }
        // 请求最终失败、或接口软失败返回空数组时，用上次成功结果顶上，
        // 不再让上层拿到一个空列表就显示「没有剧」。
        val data = runCatching { getJson(path) }
            .getOrElse { return browseCache.fallback(cacheKey) }
        val cards = data.optJSONArray("cards")
            ?: return browseCache.fallback(cacheKey)
        val out = ArrayList<DongpianCard>(cards.length())
        // 「哪里有在哪里拉」：接口返回这些字段就带上
        // 注意 heat_value / playback_count / year 是 JSON 数字（56678.87），
        // 不能只认 String 和数组 —— 数字必须单独接，否则热度永远为空。
        fun pick(c: JSONObject, vararg keys: String): String {
            for (k in keys) {
                when (val v = c.opt(k)) {
                    is String -> if (v.isNotBlank()) return v
                    is Number -> return v.toString()
                    is org.json.JSONArray -> {
                        val list = (0 until v.length())
                            .mapNotNull { v.optString(it).takeIf { s -> s.isNotBlank() } }
                        if (list.isNotEmpty()) return list.joinToString(",")
                    }
                }
            }
            return ""
        }
        for (i in 0 until cards.length()) {
            val c = cards.optJSONObject(i) ?: continue
            out += DongpianCard(
                id = c.optString("id").ifBlank { c.optString("selected_variant_id") },
                title = c.optString("title"),
                poster = c.optString("poster_url").ifBlank { c.optString("backdrop_url") },
                backdrop = c.optString("carousel_url").ifBlank { c.optString("backdrop_url") },
                year = c.optString("year"),
                remarks = c.optString("remarks"),
                kind = c.optString("content_kind", kind),
                area = pick(c, "area", "region", "country", "vod_area"),
                genre = cleanGenreTags(pick(c, "class", "genres", "genre", "category", "tags", "vod_class")),
                score = pick(c, "score", "rating", "douban_score", "vod_score"),
                // 实测 souju6 的真实热度字段名是 heat_value（如 56678.87）；
                // 其余为不同源的兼容别名。playback_count / play_count 是「播放次数」，
                // 量级只有几百，绝不能和真实热度混在一起抢优先级，否则会出现
                // 同一部番热度从几万乱跳到几百。只有真实热度字段全缺时才用它兜底。
                hits = pick(
                    c, "heat_value", "hits", "hot", "popularity", "vod_hits"
                ).ifBlank { pick(c, "playback_count", "play_count") },
                // 导演：directors 是数组（pick 会拼成 "a,b,c"），只取第一位
                director = pick(c, "directors", "director", "vod_director").substringBefore(",").trim()
            )
        }
        // 屏蔽片单：这类条目不再下发给任何页面（首页轮播 / 电影网格 /
        // 筛选结果 / 搜索结果共用 browse）。剔除后列表自然由其余热门条目顶上，
        // 调用方把 limit 稍微放大即可保持原有展示数量。
        val result = out.filterNot { isBlockedTitle(it.title) }
        // 只在非空时写缓存；空结果（HTTP 200 但 cards=[]）用上次成功结果兜底，
        // 避免列表在「有剧 / 没剧」之间随机跳变。
        if (result.isEmpty()) return browseCache.fallback(cacheKey)
        browseCache.putIfNonEmpty(cacheKey, result)
        return result
    }

    // 拉取指定时间窗的 trending 目录（供筛选页大幅扩容用）。
    // window 取 "all" / "month" / "week"，不同窗返回不同的热门集合，合并后覆盖面更广。
    suspend fun browseTrending(kind: String, window: String, page: Int, limit: Int): List<DongpianCard> =
        browse(kind = kind, page = page, limit = limit, window = window)

    // 片名关键字屏蔽（归一化后按包含判断，括号/间隔号/全半角都不影响）。
    private fun isBlockedTitle(title: String): Boolean {
        val t = title.replace(" ", "").replace("　", "")
            .replace("·", "").replace("：", "").replace(":", "")
        return BLOCKED_TITLE_HINTS.any { t.contains(it) }
    }

    private val BLOCKED_TITLE_HINTS = listOf("色戒")

    // ─────────────────── 集数 ───────────────────

    // 拉取某剧的全部集数（每集含 episodeToken）。
    suspend fun episodes(variantId: String): List<DongpianEpisode> {
        val cacheKey = variantId.trim()
        val path = "/v1/catalog/$cacheKey/episodes?limit=200&offset=0"
        // 同 browse：失败或软失败空数组时用上次成功结果，官方-A/B/C
        // 不再偶发「没有剧集」。
        val data = runCatching { getJson(path) }
            .getOrElse { return episodesCache.fallback(cacheKey) }
        val eps = data.optJSONArray("episodes") ?: return episodesCache.fallback(cacheKey)
        val out = ArrayList<DongpianEpisode>(eps.length())
        for (i in 0 until eps.length()) {
            val e = eps.optJSONObject(i) ?: continue
            val num = e.optInt("number", i + 1)
            out += DongpianEpisode(
                number = num,
                name = e.optString("title", "第${num}集").ifBlank { "第${num}集" },
                token = e.optString("token")
            )
        }
        if (out.isEmpty()) return episodesCache.fallback(cacheKey)
        episodesCache.putIfNonEmpty(cacheKey, out)
        return out
    }

    // ─────────────────── 线路解析 ───────────────────

    // resolve GET：拿某集的全部线路。
    //
    // 两类线路：
    // - resolve_required=true（全部官方系线路）：url 是 "resolve://av_xxx" ticket，
    // 需再走 resolve-line 换真实地址；
    // - resolve_required=false（约 24 条采集源：西瓜/红牛/新浪/魔都/极速…）：
    // url 就是直接可播的 m3u8，填进 [DongpianLine.direct]，播放零解析。
    suspend fun resolveLines(episodeToken: String): List<DongpianLine> {
        val path = "/v1/playback/resolve/$episodeToken?view=compact"
        // 重试已统一下沉到 getJson（最多 3 次、退避递增），这里不再叠一层，
        // 否则失败时最多会打 6 次请求，反而拖慢起播。
        val data = runCatching { getJson(path) }.getOrDefault(JSONObject())
        val arr = data.optJSONArray("line_options") ?: return emptyList()
        val out = ArrayList<DongpianLine>(arr.length())
        for (i in 0 until arr.length()) {
            val l = arr.optJSONObject(i) ?: continue
            val label = l.optString("label")
            val url = l.optString("url")
            if (url.startsWith("resolve://")) {
                out += DongpianLine(
                    label = label,
                    providerId = l.optString("provider_id"),
                    ticket = url.removePrefix("resolve://")
                )
            } else if (url.startsWith("http")) {
                out += DongpianLine(
                    label = label,
                    providerId = l.optString("provider_id"),
                    ticket = "",
                    direct = url
                )
            }
        }
        return out
    }

    // resolve-line POST：用 ticket 换真实播放地址。
    // 返回 (realUrl, nextEpisodeToken) —— next 用于切集。
    suspend fun resolveLine(ticket: String): Pair<String, String> {
        val path = "/v1/playback/resolve-line?view=compact"
        val body = JSONObject().put("ticket", ticket).toString()
        val data = postJson(path, body)
        val line = data.optJSONObject("line") ?: return "" to ""
        val url = line.optString("url")
        val next = data.optJSONObject("current_episode")?.optString("next_episode_token") ?: ""
        return url to next
    }

    // 一步到位：用 (episodeToken, 线路 label) 直接拿到真实播放地址。
    // 内部先 resolve 拿该线路，再换地址；采集源直链线路直接返回不解析。
    //
    // fix85 电影没集数修复线路 label 的实际格式带语言后缀，
    // 电影是「1080P-官方S · 普通话」，电视剧才是「1080P-官方S」。
    // 用「前缀匹配」：目标短名是实际 label 的前缀即命中，
    // 同时优先选没有语言后缀的那条（精确命中优先）。
    suspend fun resolvePlayUrl(episodeToken: String, lineLabel: String): String {
        // 只在官方线路里匹配（用户要求删非官方源）
        val lines = resolveLines(episodeToken).filter { it.label.contains("官方") }
        val line = lines.firstOrNull { it.label == lineLabel }
            ?: lines.firstOrNull { it.label.startsWith(lineLabel) }
            ?: return ""
        if (line.direct.isNotBlank()) return line.direct
        if (line.ticket.isBlank()) return ""
        return resolveLine(line.ticket).first
    }

    // 带失败原因的多线路解析结果。
    //
    // souju6 实测（2026-10）resolve-line 的失败响应体形如：
    // - 会话缺失/过期：HTTP 401 {"statusCode":401,"code":"playback_user_session_required",
    // "state":"login_required","message":"该内容需要登录后播放"}
    // - 线路失效：HTTP 400 {"statusCode":400,"code":"playback_line_unavailable",...}
    // 注意错误码在顶层 code，不在 error.code 里。
    data class ResolveOutcome(
        val url: String,
        val lineLabel: String,
        val reason: String,          // "ok" / "need_login" / "unavailable" / "no_line" / "error"
        val tried: List<String> = emptyList(),
        val detail: String = ""      // 最后一个失败线路的服务端错误码（诊断透出）
    ) {
        val ok: Boolean get() = url.isNotBlank()
    }

    // duck.9 扩展按顺序尝试多条官方线路，返回第一个成功的地址。
    //
    // 相比 dongpian 版本的升级：
    // - 只试官方线路（采集源广告重灾区，整体移除）；
    // - 401 会话失效自动重建匿名会话并重试一次（自愈）；
    // - 整轮全失败时换全新匿名身份（连 anonymous_id 一起换）
    // 再重试一轮 —— souju6 风控按会话/IP 限流，旧身份被标记时
    // 所有解析都会失败，换新身份往往立刻恢复。整体只重试一次。
    //
    // @param preferred 优先尝试的线路 label（用户当前选中的那条），可为空。
    suspend fun resolvePlayUrlWithFallback(
        episodeToken: String,
        preferred: String = "",
    ): ResolveOutcome = withContext(Dispatchers.IO) {
        val first = attemptResolve(episodeToken, preferred)
        if (first.ok || first.reason == "no_line") {
            first
        } else {
            runCatching { ensureSession(force = true) }
            delay(300)
            val second = attemptResolve(episodeToken, preferred)
            if (second.ok) second else first
        }
    }

    // 单轮解析：官方线路按优先级逐条试，全失败带回原因与诊断码。
    private suspend fun attemptResolve(
        episodeToken: String,
        preferred: String,
    ): ResolveOutcome = withContext(Dispatchers.IO) {
        // 只试官方线路：采集源（西瓜/红牛…）是广告重灾区，用户要求
        // 整体移除 —— 官方线全失败就如实报「没有可用线路」，不再拿广告源兜底。
        val tLines = System.nanoTime()
        val lines = runCatching { resolveLines(episodeToken) }
            .getOrDefault(emptyList())
            .filter { it.label.contains("官方") }
        // 3.5.41 测量拉线路表（resolve）耗时
        com.duck.acg.data.AppLog.i(
            "耗时",
            "· 拉线路表 resolve：${(System.nanoTime() - tLines) / 1_000_000}ms，" +
                "官方线路 ${lines.size} 条"
        )
        if (lines.isEmpty()) return@withContext ResolveOutcome("", preferred, "no_line")

        // 排序：用户选中的线路优先，其次官方优先级（接口返回顺序官方线天然在前），
        // 同基础名时裸 label（原声）> 英语 > 粤语 > 普通话
        val ordered = if (preferred.isBlank()) lines
        else lines.sortedByDescending {
            when {
                it.label == preferred -> 3
                it.label.startsWith(preferred) -> 2
                else -> 0
            }
        }

        val tried = ArrayList<String>(ordered.size)
        var lastReason = "unavailable"
        var lastDetail = ""
        for (line in ordered) {
            tried += line.label
            // 官方线路理论上也可能是直链（兜底保留，当前版本 souju6 全是 ticket）
            if (line.direct.isNotBlank()) {
                return@withContext ResolveOutcome(line.direct, line.label, "ok", tried)
            }
            if (line.ticket.isBlank()) continue
            // 3.5.41 测量每条线路换直链（resolve-line）耗时
            val tLine = System.nanoTime()
            val (real, reason, code) = runCatching { resolveLineChecked(line.ticket) }
                .getOrElse { Triple("", "error", "") }
            com.duck.acg.data.AppLog.i(
                "耗时",
                "· 换直链 ${line.label}：${(System.nanoTime() - tLine) / 1_000_000}ms，" +
                    (if (real.isNotBlank()) "成功" else "失败:$reason${if (code.isBlank()) "" else "($code)"}")
            )
            if (real.isNotBlank()) {
                return@withContext ResolveOutcome(real, line.label, "ok", tried)
            }
            lastReason = reason
            if (code.isNotBlank()) lastDetail = code
        }
        ResolveOutcome("", preferred, lastReason, tried, lastDetail)
    }

    // resolve-line 的「带错误码」版本：解析失败时读出服务端错误码。
    // 返回 (真实地址, 原因分类, 原始错误码)。
    //
    // resolve-line 是全站唯一需要会话的接口 —— 调用前确保匿名会话在手；
    // 若服务端仍回 401 playback_user_session_required（会话过期/被吊销），
    // 强制重建一次会话并重试本 ticket（仅重试一次，避免循环打请求）。
    // 原始错误码随 Triple 返回，供 UI 诊断透出。
    private suspend fun resolveLineChecked(ticket: String): Triple<String, String, String> {
        val path = "/v1/playback/resolve-line?view=compact"
        val body = JSONObject().put("ticket", ticket).toString()
        runCatching { ensureSession() }

        var data = runCatching { postJsonLenient(path, body) }.getOrNull()
            ?: return Triple("", "error", "network")
        var real = data.optJSONObject("line")?.optString("url").orEmpty()
        if (real.isNotBlank()) return Triple(real, "ok", "")
        var code = readErrCode(data)

        if (code.contains("session_required", ignoreCase = true)) {
            runCatching { ensureSession(force = true) }
            data = runCatching { postJsonLenient(path, body) }.getOrNull()
                ?: return Triple("", "error", "network")
            real = data.optJSONObject("line")?.optString("url").orEmpty()
            if (real.isNotBlank()) return Triple(real, "ok", "")
            code = readErrCode(data)
        }

        val reason = when {
            code.contains("session_required", ignoreCase = true) -> "need_login"
            code.contains("unavailable", ignoreCase = true) -> "unavailable"
            code.contains("invalid_public_playback_id", ignoreCase = true) -> "expired"
            code.isNotBlank() -> "error"
            else -> "unavailable"
        }
        return Triple("", reason, code)
    }

    // 错误码可能在外层 code，也可能在 error.code，两处都读。
    private fun readErrCode(data: JSONObject): String =
        data.optString("code")
            .ifBlank { data.optJSONObject("error")?.optString("code").orEmpty() }

    // ─────────────────── 工具 ───────────────────

    // URL 编码（与 JS encodeURIComponent 等价，用于 query 参数）。
    private fun url(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
