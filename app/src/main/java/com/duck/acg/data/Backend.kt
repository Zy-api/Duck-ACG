package com.duck.acg.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

// 统一双后端接入层。
//
// 两个后端互为活备：
// - 主：Cloudflare Workers（flym.de5.net）—— 数据最全、沿用已久
// - 备：Deno Deploy（resourcehub.zy-api.deno.net）—— 免卡、独立部署
//
// 行为：
// - 读操作（/sync、/notice、/update/check、/auth/verify、/ban/check、下载）：
// 依次尝试各后端，任意一个成功即用（自动容灾回退）。
// - 写操作（注册/登录/激活/同步/反馈/改昵称）：对两个后端都写（双写），
// 保证任一节点挂掉后切到另一节点数据仍在。
// - 选中后端带 60s sticky，避免同一会话内请求在两端间反复抖动。
// - 任意请求收到 403 且响应体为 ip_banned/account_banned 时统一触发封禁检测。
object Backend {

    // App 默认 UA 是 Dalvik/2.1.0 (Linux; ...)，部分 Cloudflare 节点
    // （security_level=medium）会把这类非浏览器 UA 判为机器人，间歇性返回 403 HTML
    // 质验页（error 1010），导致激活等 JSON 接口解析失败、App 误报「网络异常」。
    // 统一改用浏览器 UA 规避。
    const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    // 顺序：主在前。sticky 期间优先用 primary。
    private val BASES = listOf(
        "https://flym.de5.net",
        "https://resourcehub.zy-api.deno.net"
    )

    @Volatile private var primary = 0
    private val stickyUntil = AtomicLong(0L)

    // 当前应优先使用的后端地址（sticky 窗口内不变）。
    fun baseUrl(): String = BASES[primary.coerceIn(0, BASES.size - 1)]

    // 全部后端地址（按 sticky 优先级排序）；供下载类操作逐个候选。
    fun baseUrls(): List<String> = order(false).map { BASES[it] }

    // 标记当前后端失败，切到下一个（并刷新 sticky 窗口）。
    fun failover() {
        primary = (primary + 1) % BASES.size
        stickyUntil.set(System.currentTimeMillis() + 60_000L)
    }

    private fun markOk(i: Int) {
        primary = i
        stickyUntil.set(System.currentTimeMillis() + 60_000L)
    }

    private fun order(write: Boolean): List<Int> {
        if (write) return BASES.indices.toList()
        val out = ArrayList<Int>(BASES.size)
        for (k in 0 until BASES.size) out.add((primary + k) % BASES.size)
        return out
    }

    // 标准 POST，返回响应文本（错误响应也返回其 body，由调用方解析 ok 字段）。
    // 全部后端都连不上时抛 RuntimeException。
    //
    // 写操作（isWrite=true）依旧双写所有后端保证数据一致，但返回值
    // 优先取第一个"看起来是 JSON"的响应：
    // - 之前返回最后一个后端的响应，一旦备端故障（如 Deno 被暂停返回 503 HTML
    // 错误页），激活/登录等写操作就会拿到非 JSON 页面，误报「网络异常」。
    // - 现在主端（flym）正常时永远返回主端的 JSON；所有响应都不是 JSON 时，
    // 才退返回第一个文本，交由上层原有错误逻辑处理。
    fun post(path: String, body: Map<String, String>, isWrite: Boolean = false): String {
        val json = JSONObject(body).toString()
        val ord = order(isWrite)
        var firstText: String? = null
        var firstJson: String? = null
        var anyOk = false
        for (i in ord) {
            try {
                val text = rawPost(BASES[i] + path, json)
                anyOk = true
                if (firstText == null) firstText = text
                if (firstJson == null && text.trimStart().startsWith("{")) firstJson = text
                if (!isWrite) { markOk(i); return text }
            } catch (e: Exception) {
                if (!isWrite) failover()
            }
        }
        if (isWrite && anyOk) return firstJson ?: firstText!!
        throw RuntimeException("Backend.post failed: $path")
    }

    // 扫码登录跨后端取「第一个语义正确」的响应。
    //
    // 为什么需要单独一个方法：
    // - [post] 是 60 秒 sticky 选路 —— sticky 期间若 sticky 恰好落在备端
    // （Deno Deploy），请求会被打到没有 qr 前缀端点的备端，拿回 404 JSON；
    // - 而 qr 前缀端点只部署在 Cloudflare 主端，备端永远没有。
    //
    // 因此这里逐个后端尝试，用 [isValid] 判断响应是否语义正确，
    // 命中即返回；全都不对才回退到最后一个响应。
    fun postFirstValid(
        path: String,
        body: Map<String, String>,
        isValid: (String) -> Boolean
    ): String? {
        var last: String? = null
        // 用真实下标遍历（不能对 baseUrls() 用 indexOf —— 它是 sticky 重排后的副本，
        // 下标对不上 BASES，markOk 会标错后端）。
        val order = order(false)
        for (i in order) {
            try {
                val text = rawPost(BASES[i] + path, JSONObject(body).toString())
                last = text
                if (isValid(text)) {
                    markOk(i)
                    return text
                }
            } catch (e: Exception) { /* try next backend */ }
        }
        return last
    }

    // 标准 GET，返回响应文本；全部失败返回 null。
    fun get(path: String): String? {
        for (k in 0 until BASES.size) {
            val i = (primary + k) % BASES.size
            try {
                val text = rawGet(BASES[i] + path)
                markOk(i)
                return text
            } catch (e: Exception) { /* try next */ }
        }
        return null
    }

    // 聚合读：依次请求所有后端，把结果合并后返回。
    //
    // 背景：两个后端互为活备，但数据并非完全一致（例如公告只在一个后端发过，
    // 另一后端 /sync 返回 notice:{on:false}）。旧的 get() 只取"第一个成功响应"，
    // 若主端成功但内容为空 → 永远读不到备端的数据。
    //
    // 合并规则（针对 /sync 聚合接口）：
    // - notice：取第一个 on==true 且 content 非空的对象（任一后端有公告即用）
    // - update：取第一个 need==true 的对象
    // 其他路径：返回第一个"内容非空且非错误"的响应文本；都空则返回第一个响应。
    // 全部失败返回 null。
    fun getAggregated(path: String): String? {
        val results = ArrayList<String>(BASES.size)
        for (k in 0 until BASES.size) {
            val i = (primary + k) % BASES.size
            try {
                val text = rawGet(BASES[i] + path)
                markOk(i)
                results.add(text)
            } catch (e: Exception) { /* try next */ }
        }
        if (results.isEmpty()) return null
        // /sync 聚合接口：字段级合并
        if (path == "/sync") {
            var notice: JSONObject? = null
            var update: JSONObject? = null
            for (t in results) {
                val j = try { JSONObject(t) } catch (e: Exception) { continue }
                val n = j.optJSONObject("notice")
                if (notice == null && n != null && n.optBoolean("on")
                    && n.optString("content").isNotBlank()) notice = n
                val u = j.optJSONObject("update")
                if (update == null && u != null && u.optBoolean("need")) update = u
            }
            val out = JSONObject()
            out.put("notice", notice ?: JSONObject().put("on", false))
            out.put("update", update ?: JSONObject().put("need", false))
            return out.toString()
        }
        // 【消息管理】取第一个含非空 list 数组的响应（顺序即后台展示顺序）。
        if (path == "/messages") {
            for (t in results) {
                try {
                    val arr = JSONObject(t).optJSONArray("list")
                    if (arr != null) return t
                } catch (e: Exception) { /* try next */ }
            }
            return results[0]
        }
        // 其他路径：优先返回"有效"响应（非空、非 {"on":false}）
        for (t in results) {
            val s = t.trim()
            if (s.isEmpty()) continue
            val bad = s == "{\"on\":false}" || s.contains("\"on\":false") && !s.contains("notice")
            if (!bad) return t
        }
        return results[0]
    }

    // 需要状态码的 POST（如 /ban/check 要区分 200/403）。
    // 返回首个成功响应的 (code, text)；全部失败返回 null。
    fun postRaw(path: String, body: Map<String, String> = emptyMap()): Pair<Int, String>? {
        var fallback: Pair<Int, String>? = null
        for (k in 0 until BASES.size) {
            val i = (primary + k) % BASES.size
            try {
                val (code, text) = rawPostRaw(BASES[i] + path, JSONObject(body).toString())
                // 只接受 JSON 响应；备端故障时返回的 503 HTML 错误页
                // 不含有效信息，跳过继续试下一个后端（如 /ban/check 需要区分
                // 200/403，两者都是 JSON，不受影响）。
                if (text.trimStart().startsWith("{")) {
                    markOk(i)
                    return code to text
                }
                if (fallback == null) fallback = code to text
            } catch (e: Exception) { /* try next */ }
        }
        return fallback
    }

    // 流式下载（APK）：返回已连接且 responseCode==200 的 HttpURLConnection
    // （自动跟随 302 重定向到外部托管地址）。调用方负责读 inputStream 并 disconnect。
    // 全部失败返回 null。
    fun openGet(path: String): HttpURLConnection? {
        for (k in 0 until BASES.size) {
            val i = (primary + k) % BASES.size
            try {
                val conn = (URL(BASES[i] + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 60000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", BROWSER_UA)
                }
                conn.connect()
                if (conn.responseCode == 200) {
                    markOk(i)
                    return conn
                }
                conn.disconnect()
            } catch (e: Exception) { /* try next */ }
        }
        return null
    }

    private fun rawPost(url: String, json: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", BROWSER_UA)
        }
        try {
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun rawPostRaw(url: String, json: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", BROWSER_UA)
        }
        try {
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    private fun rawGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
            setRequestProperty("User-Agent", BROWSER_UA)
        }
        try {
            if (conn.responseCode != 200) throw RuntimeException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }
}
