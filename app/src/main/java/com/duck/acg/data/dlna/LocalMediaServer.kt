package com.duck.acg.data.dlna

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

// 手机端本地 HTTP 服务器：把视频暴露给同一 WiFi 下的电视。
//
// 新增。
//
// 为什么必须要有它
// 电视只能播放它自己 HTTP 拉得到的地址。而本 App 的视频有三种：
// 1. 已下载 / BT 完成的文件 —— 在手机内部存储里，电视根本访问不到；
// 2. 带防盗链的在线流 —— 电视不会带 Referer/UA，CDN 直接 403；
// 3. 公网无防盗链直链 —— 只有这种电视能直接放。
// 所以起一个局域网 HTTP 服务，由手机去取流（该带的头都带上），
// 电视只跟手机要字节流，三种源就都能投了。
//
// 实现要点
// - Range 请求必须支持 —— 电视拖进度条时发 `Range: bytes=x-y`，要回 206，
// 否则很多电视表现为「无法拖动」甚至直接播放失败。
// - HLS 的 m3u8 是分片清单，里面的分片地址要重写成走本服务的代理地址，
// 否则电视会去直连原始 CDN（又 403 了）。AES-128 的 KEY 地址同理。
// - 加随机 token 校验：服务只绑定局域网 IP，但同网段任何人仍能访问，
// token 能挡住顺手扫端口的行为。
object LocalMediaServer {

    // 想用的固定端口：好记，且一般不会被占。被占则退化为系统随机分配。
    private const val PREFERRED_PORT = 8266

    // 资源的两种来源。
    sealed interface MediaSource {
        // 手机本地文件（已下载 / BT 完成）。
        data class LocalFile(val file: File) : MediaSource

        // 远程流。
        // @param headers 防盗链三件套（Referer / UA / Cookie），转发时原样带上
        // @param isHls   是否 m3u8 清单 —— 是的话要重写内容里的分片地址
        data class Remote(
            val url: String,
            val headers: Map<String, String>,
            val isHls: Boolean
        ) : MediaSource
    }

    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var localIp: String = ""
    private var port: Int = 0

    // 本次会话的访问令牌，[stop] 后即失效。
    private var token: String = ""

    // 路径 → 资源。key 是 `/token/xxx` 里的 `xxx`。
    private val routes = ConcurrentHashMap<String, MediaSource>()

    // HLS 分片的临时资源：key 为完整原始 URL，避免同一分片重复注册。
    private val hlsCache = ConcurrentHashMap<String, String>()

    val isRunning: Boolean get() = serverSocket?.isClosed == false

    // 服务是否已经可用（供 UI 判断能否投屏）。
    val baseUrl: String get() = if (isRunning && localIp.isNotEmpty()) "http://$localIp:$port" else ""

    // 启动服务。
    //
    // @return 是否启动成功。非 WiFi（拿不到局域网 IP）时返回 false
    fun start(context: Context): Boolean {
        if (isRunning) return true

        val ip = findLanIp() ?: return false
        localIp = ip
        token = UUID.randomUUID().toString().replace("-", "")

        val socket = runCatching {
            // 只绑局域网 IP：不绑 0.0.0.0，避免在移动数据/其它接口上暴露
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(ip, PREFERRED_PORT), 16)
            }
        }.recoverCatching {
            ServerSocket(0, 16, java.net.InetAddress.getByName(ip))
        }.getOrNull() ?: return false

        serverSocket = socket
        port = socket.localPort

        val s = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scope = s
        s.launch {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: continue
                launch { runCatching { handle(context, client) } }
            }
        }
        return true
    }

    // 注册一个资源，返回电视可直接访问的 URL。
    //
    // @param name 展示用文件名（仅用于让 URL 看起来像个视频文件，部分电视靠扩展名判断类型）
    fun register(name: String, source: MediaSource): String {
        val key = sanitize(name)
        routes[key] = source
        return "$baseUrl/$token/$key"
    }

    // 关闭服务并清空所有已注册资源。
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { scope?.cancel() }
        scope = null
        routes.clear()
        hlsCache.clear()
        token = ""
        port = 0
    }

    // HTTP 处理

    private fun handle(context: Context, client: Socket) {
        client.use { socket ->
            socket.soTimeout = 15_000
            val input = socket.getInputStream().buffered()
            val output = socket.getOutputStream().buffered()

            // 只读请求头，最多 8KB，防恶意长行
            val headerText = readHeaders(input) ?: return
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty().split(" ")
            if (requestLine.size < 2) return
            val method = requestLine[0].uppercase()
            val rawPath = requestLine[1]
            val rangeHeader = lines.drop(1)
                .firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()

            // 路径形如 /<token>/<name>，多出来的 query 直接忽略
            val path = rawPath.substringBefore('?')
            val segments = path.trimStart('/').split("/", limit = 2)
            if (segments.size < 2 || segments[0] != token) {
                respondError(output, 403, "Forbidden")
                return
            }
            val key = URLDecoder.decode(segments[1], "UTF-8")

            when (val src = routes[key]) {
                is MediaSource.LocalFile -> serveLocalFile(output, method, src.file, rangeHeader)
                is MediaSource.Remote -> serveRemote(context, output, method, key, src, rangeHeader)
                null -> respondError(output, 404, "Not Found")
            }
        }
    }

    // 读取 HTTP 请求头（到空行为止）。
    private fun readHeaders(input: InputStream): String? {
        val sb = StringBuilder()
        val buf = ByteArray(1)
        var consecutive = 0
        var total = 0
        while (total < 8192) {
            val n = input.read(buf)
            if (n <= 0) return if (sb.isEmpty()) null else sb.toString()
            total++
            val c = buf[0].toInt().toChar()
            sb.append(c)
            consecutive = if (c == '\n') consecutive + 1 else 0
            if (consecutive == 2) break
        }
        return sb.toString()
    }

    // 本地文件：支持 Range，电视才能拖进度

    private fun serveLocalFile(output: OutputStream, method: String, file: File, range: String?) {
        if (!file.exists() || !file.isFile) {
            respondError(output, 404, "Not Found")
            return
        }
        val total = file.length()
        val mime = mimeOf(file.name)
        val (start, end) = parseRange(range, total)

        val partial = range != null && start >= 0
        val contentLength = if (partial) end - start + 1 else total

        val head = buildString {
            append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLength\r\n")
            if (partial) append("Content-Range: bytes $start-$end/$total\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(head.toByteArray(Charsets.US_ASCII))
        output.flush()
        if (method == "HEAD") return

        RandomAccessFile(file, "r").use { raf ->
            if (partial) raf.seek(start)
            val buf = ByteArray(64 * 1024)
            var remaining = contentLength
            while (remaining > 0) {
                val want = minOf(buf.size.toLong(), remaining).toInt()
                val read = raf.read(buf, 0, want)
                if (read <= 0) break
                output.write(buf, 0, read)
                remaining -= read
            }
        }
        output.flush()
    }

    // 远程流：由手机去取（带上防盗链头），再转发给电视

    private fun serveRemote(
        context: Context,
        output: OutputStream,
        method: String,
        key: String,
        src: MediaSource.Remote,
        range: String?
    ) {
        // m3u8 清单：取回文本 → 重写分片地址 → 返回纯文本（不支持 Range）
        if (src.isHls || src.url.contains(".m3u8", ignoreCase = true)) {
            val text = fetchText(src) ?: run {
                respondError(output, 502, "Bad Gateway")
                return
            }
            val rewritten = rewriteHls(text, src)
            val bytes = rewritten.toByteArray(Charsets.UTF_8)
            val head = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: application/vnd.apple.mpegurl\r\n")
                append("Content-Length: ${bytes.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(head.toByteArray(Charsets.US_ASCII))
            if (method != "HEAD") output.write(bytes)
            output.flush()
            return
        }

        val resp = fetchStream(src, range) ?: run {
            respondError(output, 502, "Bad Gateway")
            return
        }
        resp.use { r ->
            val body = r.body ?: run {
                respondError(output, 502, "Bad Gateway")
                return
            }
            val code = r.code
            val partial = code == 206
            val head = buildString {
                append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: ${body.contentType()?.toString() ?: mimeOf(src.url)}\r\n")
                append("Accept-Ranges: bytes\r\n")
                if (partial) {
                    r.header("Content-Range")?.let { append("Content-Range: $it\r\n") }
                }
                append("Content-Length: ${body.contentLength()}\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(head.toByteArray(Charsets.US_ASCII))
            output.flush()
            if (method == "HEAD") return

            body.byteStream().use { ins ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                }
            }
            output.flush()
        }
    }

    private fun buildUpstreamRequest(src: MediaSource.Remote): Request.Builder {
        val b = Request.Builder().url(src.url)
        // 防盗链三件套原样透传 —— 这是带防盗链的流能不能放的关键
        src.headers.forEach { (k, v) ->
            runCatching { b.header(k, v) }
        }
        if (src.headers.keys.none { it.equals("User-Agent", true) }) {
            b.header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
            )
        }
        return b
    }

    private fun fetchText(src: MediaSource.Remote): String? = runCatching {
        com.duck.acg.data.kazumi.KazumiEngine.http
            .newCall(buildUpstreamRequest(src).build())
            .execute().use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    private fun fetchStream(src: MediaSource.Remote, range: String?): okhttp3.Response? = runCatching {
        val b = buildUpstreamRequest(src)
        if (range != null) b.header("Range", range)
        val resp = com.duck.acg.data.kazumi.KazumiEngine.http.newCall(b.build()).execute()
        if (resp.isSuccessful) resp else { resp.close(); null }
    }.getOrNull()

    // 重写 HLS 清单：把分片、子清单、密钥的地址换成本服务的代理地址。
    //
    // 不重写的话，电视会拿着原始 CDN 地址自己去请求 —— 那些请求不带 Referer，
    // 会被防盗链挡掉，表现为「投屏后黑屏 / 一直转圈」。
    private fun rewriteHls(text: String, src: MediaSource.Remote): String {
        val base = src.url
        val sb = StringBuilder()
        text.lineSequence().forEach { line ->
            val t = line.trim()
            when {
                // 空行 / 普通注释：原样
                t.isEmpty() || (t.startsWith("#") && !t.startsWith("#EXT-X-KEY") &&
                    !t.startsWith("#EXT-X-MAP") && !t.startsWith("#EXT-X-MEDIA")) -> sb.append(line)

                // 带 URI="..." 的标签：只替换 URI 里的地址
                t.startsWith("#EXT-X-KEY") || t.startsWith("#EXT-X-MAP") || t.startsWith("#EXT-X-MEDIA") -> {
                    val proxied = replaceUriAttr(t, base, src)
                    sb.append(proxied)
                }

                // 分片 / 子清单地址行
                else -> sb.append(proxyMedia(base, t, src))
            }
            sb.append("\n")
        }
        return sb.toString()
    }

    // 替换 `URI="xxx"` 里的地址。
    private fun replaceUriAttr(line: String, base: String, src: MediaSource.Remote): String {
        val marker = "URI=\""
        val i = line.indexOf(marker)
        if (i < 0) return line
        val start = i + marker.length
        val end = line.indexOf('"', start)
        if (end < 0) return line
        val raw = line.substring(start, end)
        val abs = com.duck.acg.data.hls.HlsParser.resolveUri(base, raw)
        val local = proxyMedia(base, abs, src, alreadyAbsolute = true)
        return line.substring(0, start) + local + line.substring(end)
    }

    // 把一个媒体地址注册成走本服务的代理地址。
    //
    // @param alreadyAbsolute 传入的 `ref` 是否已经是绝对地址
    private fun proxyMedia(
        base: String,
        ref: String,
        src: MediaSource.Remote,
        alreadyAbsolute: Boolean = false
    ): String {
        val abs = if (alreadyAbsolute) ref else
            com.duck.acg.data.hls.HlsParser.resolveUri(base, ref)

        // 同一分片可能被多次引用，缓存避免 routes 无限膨胀
        hlsCache[abs]?.let { return "$baseUrl/$token/$it" }

        val ext = abs.substringBefore('?').substringAfterLast('.', "")
        val name = "seg_${hlsCache.size.toString().padStart(5, '0')}${if (ext.isNotEmpty()) ".$ext" else ""}"
        val key = sanitize(name)
        routes[key] = src.copy(url = abs, isHls = false)
        hlsCache[abs] = key
        return "$baseUrl/$token/$key"
    }

    // 工具

    // 解析 Range 头，返回 (start, end)；无 Range 时返回 (-1, total-1)。
    private fun parseRange(range: String?, total: Long): Pair<Long, Long> {
        if (range == null || total <= 0) return -1L to (total - 1).coerceAtLeast(0L)
        val spec = range.substringAfter("bytes=", "").trim()
        if (spec.isEmpty()) return -1L to (total - 1).coerceAtLeast(0L)
        val parts = spec.split("-")
        val startStr = parts.getOrNull(0).orEmpty().trim()
        val endStr = parts.getOrNull(1).orEmpty().trim()
        return when {
            startStr.isEmpty() -> {
                // `-500`：最后 500 字节
                val len = endStr.toLongOrNull() ?: return -1L to (total - 1).coerceAtLeast(0L)
                (total - len).coerceAtLeast(0L) to (total - 1)
            }
            endStr.isEmpty() -> {
                // `500-`：从 500 到结尾
                val s = startStr.toLongOrNull() ?: return -1L to (total - 1).coerceAtLeast(0L)
                s.coerceIn(0L, (total - 1).coerceAtLeast(0L)) to (total - 1)
            }
            else -> {
                val s = startStr.toLongOrNull() ?: return -1L to (total - 1).coerceAtLeast(0L)
                val e = endStr.toLongOrNull() ?: (total - 1)
                s.coerceIn(0L, (total - 1).coerceAtLeast(0L)) to e.coerceAtMost(total - 1)
            }
        }
    }

    private fun respondError(output: OutputStream, code: Int, msg: String) {
        val body = msg.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code $msg\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        runCatching {
            output.write(head.toByteArray(Charsets.US_ASCII))
            output.write(body)
            output.flush()
        }
    }

    // 按扩展名推断 MIME —— 电视很依赖这个来决定用哪个解码器。
    fun mimeOf(name: String): String {
        val path = Uri.parse(name).path ?: name
        return when (path.substringAfterLast('.', "").lowercase()) {
            "m3u8" -> "application/vnd.apple.mpegurl"
            "ts" -> "video/mp2t"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "flv" -> "video/x-flv"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            else -> "application/octet-stream"
        }
    }

    // URL 路径里只保留安全字符，避免中文/空格把 URL 弄坏。
    private fun sanitize(name: String): String {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return safe.ifBlank { "media_${System.currentTimeMillis()}" }
    }

    // 找一个可用的局域网 IPv4 地址（优先 wlan 接口）。
    private fun findLanIp(): String? {
        val candidates = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { ni ->
                    ni.inetAddresses.toList()
                        .filterIsInstance<Inet4Address>()
                        .filter { it.isSiteLocalAddress }
                        .map { ni.name to it.hostAddress }
                }
        }.getOrDefault(emptyList())

        // wlan 优先：更可能真的是当前 WiFi 的地址
        return candidates.firstOrNull { it.first.startsWith("wlan") }?.second
            ?: candidates.firstOrNull()?.second
    }
}
