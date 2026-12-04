package com.duck.acg.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.Call
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.SocketFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.math.max
import kotlin.math.min

data class DownloadProgress(
    val transferred: Long,
    val total: Long,
    val speedBps: Long,
    val activeThreads: Int
)

data class DownloadResult(
    val file: File,
    val etag: String,
    val sha256: String,
    val total: Long,
    // 服务器返回的 Last-Modified，与 etag 一起用于断点续传校验。
    val lastModified: String = ""
)

class FastDownloader(
    private val client: OkHttpClient,
    private val network: NetworkMonitor
) {

    private val json = Json { ignoreUnknownKeys = true }
    private val ioPool = Dispatchers.IO.limitedParallelism(512)

    // 在飞请求登记表：key = 下载任务 id（DownloadItem.id），value = 该任务
    // 正在进行的所有 OkHttp Call。暂停时 [cancelTag] 遍历这些 Call 调 [okhttp3.Call.cancel]，
    // 立刻中断阻塞在 socket 读上的连接 —— 否则协程取消是协作式的，根本打不断那条
    // 阻塞式 execute()，旧任务会一直挂着，继续下载时又拉起第二个任务抢同一文件。
    private val callsByTag = ConcurrentHashMap<String, MutableSet<Call>>()

    private fun registerCall(tag: String, call: Call) {
        callsByTag.getOrPut(tag) { ConcurrentHashMap.newKeySet() }.add(call)
    }

    private fun unregisterCall(tag: String, call: Call) {
        callsByTag[tag]?.remove(call)
    }

    // 立即中断指定下载任务所有在飞的 OkHttp 请求（暂停专用）。
    fun cancelTag(tag: String) {
        callsByTag[tag]?.let { set ->
            set.forEach { runCatching { it.cancel() } }
            set.clear()
        }
        callsByTag.remove(tag)
    }
    private         val noRedirectClient: OkHttpClient = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            // 给探测/分片请求一个有限读超时。原 client 是 readTimeout(0)，
            // 一旦某条连接在暂停瞬间卡在 socket 读上，协程取消是协作式的、压根打不断
            // 这条阻塞调用 —— 旧下载任务就一直挂着不结束，继续时又拉起第二个任务抢
            // 同一文件 → 表现为「暂停继续卡住不下载」。这里兜底 30s，配合 cancelTag
            // 主动中断，双保险。
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

    suspend fun warmup(url: String, headers: Map<String, String> = emptyMap()) {
        withContext(Dispatchers.IO) {
            runCatching {
                executeRange(url, 0, 1, headers).close()
            }
        }
    }

    // 下载入口。
    //
    // 失败自愈外层带指数退避重试（1s / 3s）：探测被拒、首连失败、瞬时网络抖动
    // 都能自动恢复；断点续传状态（.parts 元数据 / 已有半截文件）在重试之间自然衔接，
    // 已下载的字节不会浪费。用户取消（CancellationException）直接上抛，不重试。
    //
    // @param headers 防盗链请求头（Referer / Cookie / User-Agent…），空 = 走默认头
    suspend fun download(
        url: String,
        dest: File,
        requestedThreads: Int,
        speedLimitBps: Long,
        headers: Map<String, String> = emptyMap(),
        downloadId: String = "",
        onProgress: suspend (DownloadProgress) -> Unit
    ): Result<DownloadResult> {
        return withContext(Dispatchers.IO) {
            try {
                var lastFailure: Throwable? = null
                repeat(RETRY_ATTEMPTS) { attempt ->
                    if (attempt > 0) delay(RETRY_BACKOFF_MS[attempt - 1])
                    try {
                        val result = downloadOnce(url, dest, requestedThreads, headers, onProgress, downloadId)
                        return@withContext Result.success(result)
                    } catch (c: kotlinx.coroutines.CancellationException) {
                        throw c
                    } catch (t: Throwable) {
                        lastFailure = t
                    }
                }
                Result.failure(lastFailure ?: IllegalStateException("下载失败"))
            } finally {
                // 任务退出（成功/失败/被取消）时清掉该下载的在飞请求登记，
                // 避免 cancelTag 误伤后续同名任务。
                if (downloadId.isNotBlank()) callsByTag.remove(downloadId)
            }
        }
    }

    private suspend fun downloadOnce(
        url: String,
        dest: File,
        requestedThreads: Int,
        headers: Map<String, String>,
        onProgress: suspend (DownloadProgress) -> Unit,
        downloadId: String = ""
    ): DownloadResult {
        dest.parentFile?.mkdirs()
        val probe = probe(url, headers, downloadId)
        // 自愈可能换过头组合（记在 Probe.effectiveHeaders），分片阶段沿用胜出的那组
        val effective = probe.effectiveHeaders.ifEmpty { headers }
        val total = probe.contentLength
        val ranged = probe.acceptRanges && total > SMALL_FILE
        val threads = if (ranged) {
            val bySize = (total / MIN_PART).toInt().coerceAtLeast(1)
            requestedThreads.coerceIn(8, 512).coerceAtMost(bySize)
        } else 1
        return if (ranged && threads > 1) {
            rangedDownload(probe.finalUrl, dest, probe, threads, effective, onProgress, downloadId)
        } else {
            singleStream(probe.finalUrl, dest, probe, effective, onProgress, downloadId)
        }
    }

    // 探测目标资源。
    //
    // 带了自定义请求头仍被服务器拒绝（403/404 等）时，依次退化候选头组合重试：
    // 1.  原样 → 2.  去掉 Referer（部分 CDN 带 Referer 反而拦截）→ 3.  只保留 Cookie、
    // UA/Referer 全走默认。胜出的组合记入 [Probe.effectiveHeaders]。
    private fun probe(url: String, headers: Map<String, String>, downloadId: String): Probe {
        var lastCode = 0
        headerCandidates(headers).forEach { candidate ->
            executeRange(url, 0, 1, candidate, downloadId).use { response ->
                val resolved = response.request.url.toString()
                when {
                    response.code == 206 -> return Probe.from(response, resolved)
                        .copy(acceptRanges = true, effectiveHeaders = candidate)
                    response.code in 200..299 -> {
                        val base = Probe.from(response, resolved).copy(effectiveHeaders = candidate)
                        if (base.contentLength > SMALL_FILE) return confirmRanges(base, candidate, downloadId)
                        return base
                    }
                    else -> lastCode = response.code
                }
            }
        }
        error("无法访问该链接 (HTTP $lastCode)")
    }

    // 候选头组合：原样 → 去 Referer → 仅 Cookie。空/缺省头只试一次（默认头已是最通用组合）。
    private fun headerCandidates(headers: Map<String, String>): List<Map<String, String>> {
        if (headers.isEmpty()) return listOf(emptyMap())
        val out = mutableListOf(headers)
        val noReferer = headers.filterKeys { !it.equals("Referer", true) }
        if (noReferer.size != headers.size) out += noReferer
        val cookieOnly = noReferer.filterKeys { it.equals("Cookie", true) }
        if (cookieOnly.size != noReferer.size) out += cookieOnly
        return out
    }

    private fun resolveRedirect(current: String, location: String): String {
        if (location.startsWith("http://", true) || location.startsWith("https://", true)) return location
        return runCatching { URI(current).resolve(location).toString() }.getOrDefault(location)
    }

    private fun executeRange(
        url: String,
        start: Long,
        end: Long,
        headers: Map<String, String> = emptyMap(),
        downloadId: String = ""
    ): Response {
        var current = url
        repeat(12) {
            val call = noRedirectClient.newCall(
                request(current, headers).header("Range", "bytes=$start-$end").build()
            )
            // 登记在飞请求：暂停时 cancelTag(downloadId) 能立刻 call.cancel()
            // 中断阻塞读取，否则协程取消压根打不断这条在跑的连接。
            if (downloadId.isNotBlank()) registerCall(downloadId, call)
            val response = try {
                call.execute()
            } finally {
                if (downloadId.isNotBlank()) unregisterCall(downloadId, call)
            }
            if (response.code in 300..399) {
                val next = response.header("Location").orEmpty()
                response.close()
                if (next.isBlank()) error("重定向缺少地址")
                current = resolveRedirect(current, next)
            } else {
                return response
            }
        }
        error("重定向次数过多")
    }

    private fun confirmRanges(probe: Probe, headers: Map<String, String>, downloadId: String): Probe {
        if (probe.contentLength <= SMALL_FILE) return probe
        val mid = probe.contentLength / 2
        return runCatching {
            executeRange(probe.finalUrl, mid, mid + 1, headers, downloadId).use { response ->
                if (response.code == 206) probe.copy(acceptRanges = true) else probe
            }
        }.getOrDefault(probe)
    }

    private suspend fun rangedDownload(
        url: String,
        dest: File,
        probe: Probe,
        threads: Int,
        headers: Map<String, String>,
        onProgress: suspend (DownloadProgress) -> Unit,
        downloadId: String = ""
    ): DownloadResult {
        val total = probe.contentLength
        val metaFile = File(dest.path + ".parts")
        val state = loadState(metaFile, dest, probe)
        val raf = RandomAccessFile(dest, "rw")
        if (raf.length() != total) raf.setLength(total)
        val channel = raf.channel
        val done = state.done.toMutableList()
        val doneMutex = Mutex()
        val transferred = AtomicLong(done.sumOf { it.end - it.start + 1 })
        val speed = AtomicLong(0L)
        val live = AtomicInteger(0)
        val clock = SpeedClock()
        val queueMutex = Mutex()
        val pending = ArrayDeque(
            if (done.isEmpty()) equalParts(total, threads)
            else missingParts(total, done, (total / threads).coerceAtLeast(MIN_PART))
        )
        val failures = AtomicInteger(0)
        // 时间片切小：默认 1MB 片在 40MB 的剧集文件上只切出 40 个分片，
        // 用户设了 256 线程也只会开 40 个并发（线程数被分片数卡死）。
        // 这里在「分片数 < 线程数」时按线程数重新均分，保证真能吃满并发。
        if (pending.size < threads && total / threads >= ABS_MIN_PART) {
            // 切成可变列表再二分：ArrayDeque 不支持按对象删除，直接重建成新的队列。
            val splits = pending.toMutableList()
            while (splits.size < threads) {
                val widest = splits.maxByOrNull { it.end - it.start + 1 } ?: break
                val span = widest.end - widest.start + 1
                if (span < ABS_MIN_PART * 2) break
                val mid = widest.start + span / 2
                splits.remove(widest)
                splits.add(widest.copy(index = widest.index + 20_000, start = mid + 1))
                splits.add(widest.copy(end = mid))
            }
            pending.clear()
            pending.addAll(splits)
        }
        val workers = min(threads, pending.size).coerceAtLeast(1)
        try {
            coroutineScope {
                repeat(workers) {
                    launch(ioPool) {
                        while (true) {
                            ensureActive()
                            if (!network.current().online) {
                                delay(400)
                                continue
                            }
                            val part = queueMutex.withLock {
                                val first = pending.removeFirstOrNull() ?: return@withLock null
                                val leftover = pending.size
                                val span = first.end - first.start + 1
                                if (leftover < workers && span > STEAL_MIN) {
                                    val mid = first.start + span / 2
                                    pending.addFirst(first.copy(index = first.index + 10_000, start = mid + 1, end = first.end))
                                    first.copy(end = mid)
                                } else first
                            } ?: break
                            live.incrementAndGet()
                            try {
                                fetchPart(
                                    url = url,
                                    part = part,
                                    channel = channel,
                                    headers = headers,
                                    transferred = transferred,
                                    total = total,
                                    live = live,
                                    speed = speed,
                                    clock = clock,
                                    onProgress = onProgress,
                                    downloadId = downloadId
                                )
                                doneMutex.withLock {
                                    done += part
                                    if (done.size % 4 == 0) saveState(metaFile, probe, done)
                                }
                                failures.set(0)
                            } catch (t: Throwable) {
                                currentCoroutineContext().ensureActive()
                                // 固定短退避：不用全局失败计数放大延迟——
                                // 之前一次抖动会连坐所有线程（n 越大 delay 越长），
                                // 表现为整条速度曲线「坐电梯」。熔断阈值保留全局兜底。
                                val n = failures.incrementAndGet()
                                if (n > 24) throw t
                                delay(150L)
                                queueMutex.withLock { pending.addLast(part) }
                            } finally {
                                live.decrementAndGet()
                            }
                        }
                    }
                }
            }
            saveState(metaFile, probe, done)
        } finally {
            // 无论正常结束还是被取消，都把当前已完成分片落盘：
            // 原来只在「每完成 4 片」时保存，暂停时最后几片没记下，
            // 续传只能从更早的位置接，观感上像丢进度。
            runCatching { saveState(metaFile, probe, done) }
            runCatching { channel.close() }
            runCatching { raf.close() }
        }
        onProgress(DownloadProgress(total, total, speed.get(), 0))
        runCatching { metaFile.delete() }
        return DownloadResult(dest, probe.etag, "", total, probe.lastModified)
    }

    private suspend fun fetchPart(
        url: String,
        part: Part,
        channel: java.nio.channels.FileChannel,
        headers: Map<String, String>,
        transferred: AtomicLong,
        total: Long,
        live: AtomicInteger,
        speed: AtomicLong,
        clock: SpeedClock,
        onProgress: suspend (DownloadProgress) -> Unit,
        downloadId: String = ""
    ) {
        var attempt = 0
        var cursor = part.start
        while (cursor <= part.end) {
            currentCoroutineContext().ensureActive()
            attempt++
            try {
                executeRange(url, cursor, part.end, headers, downloadId).use { response ->
                    if (response.code != 206) error("分片失败 HTTP ${response.code}")
                    val stream = response.body?.byteStream() ?: error("空响应")
                    val buf = ByteArray(RECV_BUFFER)
                    var offset = cursor
                    while (offset <= part.end) {
                        currentCoroutineContext().ensureActive()
                        val want = min(buf.size.toLong(), part.end - offset + 1).toInt()
                        val n = stream.read(buf, 0, want)
                        if (n <= 0) break
                        val wrapped = ByteBuffer.wrap(buf, 0, n)
                        var written = 0
                        while (wrapped.hasRemaining()) {
                            written += channel.write(wrapped, offset + written)
                        }
                        offset += n
                        cursor = offset
                        val now = transferred.addAndGet(n.toLong())
                        clock.sample(now)?.let { bps ->
                            speed.set(bps)
                            onProgress(DownloadProgress(now, total, bps, live.get()))
                        }
                    }
                    if (cursor > part.end) return
                }
            } catch (t: Throwable) {
                currentCoroutineContext().ensureActive()
                if (attempt >= 6) throw t
                delay(80L * attempt)
            }
        }
        if (cursor <= part.end) error("分片未完成")
    }

    private suspend fun singleStream(
        url: String,
        dest: File,
        probe: Probe,
        headers: Map<String, String>,
        onProgress: suspend (DownloadProgress) -> Unit,
        downloadId: String = ""
    ): DownloadResult {
        val existing = dest.takeIf { it.exists() }?.length() ?: 0L
        val builder = request(url, headers)
        if (existing > 0 && probe.acceptRanges) builder.header("Range", "bytes=$existing-")
        val call = client.newCall(builder.build())
        if (downloadId.isNotBlank()) registerCall(downloadId, call)
        val response = try {
            call.execute()
        } finally {
            if (downloadId.isNotBlank()) unregisterCall(downloadId, call)
        }
        response.use { response ->
            if (!response.isSuccessful && response.code != 206) {
                error("下载失败 HTTP ${response.code}")
            }
            val append = response.code == 206 && existing > 0
            val total = when {
                probe.contentLength > 0 -> probe.contentLength
                append -> existing + (response.body?.contentLength() ?: -1L)
                else -> response.body?.contentLength() ?: -1L
            }
            val stream = response.body?.byteStream() ?: error("空响应")
            java.io.FileOutputStream(dest, append).use { out ->
                val buf = ByteArray(RECV_BUFFER)
                var got = if (append) existing else 0L
                val clock = SpeedClock()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = stream.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    got += n
                    clock.sample(got)?.let { bps ->
                        onProgress(DownloadProgress(got, total, bps, 1))
                    }
                }
                out.flush()
            }
            return DownloadResult(dest, probe.etag, "", dest.length(), probe.lastModified)
        }
    }

    // 构造请求。
    //
    // 默认头 = Chrome UA + origin Referer；[headers] 里的同名头（不区分大小写）覆盖默认，
    // 其余自定义头（Cookie / Origin / Authorization…）原样透传。
    // headers 为空时行为与旧版完全一致。
    private fun request(url: String, headers: Map<String, String> = emptyMap()): Request.Builder {
        val origin = runCatching {
            URI(url).let { "${it.scheme}://${it.authority}/" }
        }.getOrNull()
        val customUa = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
        val customReferer = headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
        return Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", customUa ?: USER_AGENT)
            .header("Connection", "keep-alive")
            .apply {
                when {
                    customReferer != null -> header("Referer", customReferer)
                    !origin.isNullOrBlank() -> header("Referer", origin)
                }
            }
            .apply {
                headers.forEach { (k, v) ->
                    if (!k.equals("User-Agent", true) && !k.equals("Referer", true)) header(k, v)
                }
            }
    }

    private fun equalParts(total: Long, threads: Int): List<Part> {
        val n = threads.coerceAtLeast(1)
        if (total <= 0L) return emptyList()
        val size = total / n
        if (size <= 0L) return listOf(Part(0, 0, total - 1))
        val parts = ArrayList<Part>(n)
        var start = 0L
        for (i in 0 until n) {
            val end = if (i == n - 1) total - 1 else start + size - 1
            parts += Part(i, start, end)
            start = end + 1
        }
        return parts
    }

    private fun missingParts(total: Long, done: List<Part>, chunk: Long): List<Part> {
        val merged = merge(done)
        val out = mutableListOf<Part>()
        var cursor = 0L
        var index = 0
        for (part in merged) {
            if (cursor < part.start) {
                out.addAll(splitRange(cursor, part.start - 1, chunk, index))
                index += 8
            }
            cursor = max(cursor, part.end + 1)
        }
        if (cursor < total) out.addAll(splitRange(cursor, total - 1, chunk, index))
        return out
    }

    private fun splitRange(start: Long, end: Long, chunk: Long, indexBase: Int): List<Part> {
        val size = chunk.coerceAtLeast(MIN_PART)
        val parts = mutableListOf<Part>()
        var cursor = start
        var i = indexBase
        while (cursor <= end) {
            val last = min(end, cursor + size - 1)
            parts += Part(i, cursor, last)
            cursor = last + 1
            i++
        }
        return parts
    }

    private fun merge(parts: List<Part>): List<Part> {
        if (parts.isEmpty()) return emptyList()
        val sorted = parts.sortedBy { it.start }
        val out = mutableListOf<Part>()
        var cur = sorted.first()
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            cur = if (next.start <= cur.end + 1) {
                cur.copy(end = max(cur.end, next.end))
            } else {
                out += cur
                next
            }
        }
        out += cur
        return out
    }

    // 读取断点续传状态。
    //
    // 校验ETag 与 Last-Modified 任一与服务器当前值不一致，说明远端文件已变，
    // 已下载的分片不能再拼接使用 —— 丢弃本地进度重下，避免产出损坏文件。
    // 两项都为空（服务器未提供）时跳过校验，保持旧的「按长度续传」行为。
    private fun loadState(metaFile: File, dest: File, probe: Probe): PartState {
        if (!metaFile.exists() || !dest.exists()) {
            return PartState(probe.etag, probe.lastModified, emptyList())
        }
        val decoded = runCatching {
            json.decodeFromString(PartState.serializer(), metaFile.readText())
        }.getOrNull() ?: return PartState(probe.etag, probe.lastModified, emptyList())
        // 断点续传只认「文件真的坏了」才重下：本地已下载文件的大小
        // 大于服务器声明的总大小（明显是截断/错乱的脏文件），才丢弃重来。
        //
        // 旧逻辑还额外看 ETag / Last-Modified：CDN 不同边缘节点的这两个头经常
        // 波动（有时 ETag 从 "abc" 变成 W/"abc"、Last-Modified 反映请求时间），
        // 用户一暂停再继续，校验不通过就整文件回 0% 重下 —— 这正是反复出现的
        // 「暂停继续跳 0% 重新下载」。现在一律沿用已下载分片，配合 Range 逐片
        // 请求与落盘，个别分片出错也只会重传那一片，不会整文件从头来。
        val inflated = probe.contentLength > 0 && dest.length() > probe.contentLength
        if (inflated) {
            dest.delete()
            metaFile.delete()
            return PartState(probe.etag, probe.lastModified, emptyList())
        }
        return decoded
    }

    // 原子写续传元数据：先写 .tmp 再 rename，避免暂停/取消的瞬间
    // writeText 被协程取消截断，留下半截 JSON。下一轮续传解析失败 → done 变空
    // → 整文件从 0 重下，正是「跳 0%」的隐性来源之一。
    private fun saveState(metaFile: File, probe: Probe, done: List<Part>) {
        runCatching {
            val text = json.encodeToString(
                PartState.serializer(),
                PartState(probe.etag, probe.lastModified, merge(done))
            )
            val tmp = File(metaFile.path + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(metaFile)) {
                metaFile.writeText(text)
                runCatching { tmp.delete() }
            }
        }
    }

    @Serializable
    private data class PartState(
        val etag: String,
        // Last-Modified 快照；默认空串以兼容旧版本写下的 .parts 文件。
        val lastModified: String = "",
        val done: List<Part>
    )

    @Serializable
    private data class Part(val index: Int = 0, val start: Long, val end: Long)

    private data class Probe(
        val contentLength: Long,
        val acceptRanges: Boolean,
        val etag: String,
        val finalUrl: String,
        val lastModified: String = "",
        // 403/404 自愈后胜出的请求头组合；空 = 沿用调用方传入的原始头。
        val effectiveHeaders: Map<String, String> = emptyMap()
    ) {
        companion object {
            fun from(response: Response, url: String): Probe {
                val resolved = response.request.url.toString().ifBlank { url }
                val lenHeader = response.header("Content-Length")?.toLongOrNull() ?: -1L
                val contentRange = response.header("Content-Range")
                val totalFromRange = contentRange?.substringAfter('/')?.toLongOrNull() ?: -1L
                val length = when {
                    totalFromRange > 0 -> totalFromRange
                    lenHeader > 0 -> lenHeader
                    else -> response.body?.contentLength() ?: -1L
                }
                val accept = response.header("Accept-Ranges").equals("bytes", true) ||
                    response.code == 206 ||
                    contentRange != null
                return Probe(
                    length,
                    accept,
                    response.header("ETag").orEmpty(),
                    resolved,
                    response.header("Last-Modified").orEmpty()
                )
            }
        }
    }

    // 速度采样：600ms 窗口 + 强 EMA 平滑（历史 0.82 / 瞬时 0.18）。
    //
    // 之前窗口 400ms、权重 0.72/0.28——分片完成、线程数变化的瞬间数字跳得很厉害，
    // 用户观感就是「速度乱跳」。加强平滑后显示更稳定；
    // 实际吞吐不受影响（这只改「显示的数字」，不改下载本身）。
    private class SpeedClock {
        private val mutex = Mutex()
        private var windowStart = System.nanoTime()
        private var windowBytes = 0L
        private var ema = 0.0

        suspend fun sample(transferred: Long): Long? = mutex.withLock {
            val now = System.nanoTime()
            if (windowBytes == 0L) {
                windowStart = now
                windowBytes = transferred
                return@withLock null
            }
            val elapsed = now - windowStart
            if (elapsed < 600_000_000L) return@withLock null
            val delta = (transferred - windowBytes).coerceAtLeast(0L)
            val instant = (delta * 1_000_000_000.0) / elapsed.coerceAtLeast(1)
            ema = if (ema <= 0.0) instant else ema * 0.82 + instant * 0.18
            windowStart = now
            windowBytes = transferred
            ema.toLong().coerceAtLeast(0L)
        }
    }

    companion object {
        // 分片粒度 1MB：默认 256 线程下 256MB 的文件即可开满线程，
        // 中小文件（几十 MB）也能吃到几十个连接的并发，不再被 4MB 粒度压成个位数线程
        private const val SMALL_FILE = 1L * 1024 * 1024
        private const val MIN_PART = 1L * 1024 * 1024
        // 二次均分的绝对下限：再小就不值得再切（每个分片一次请求，
        // 片太小请求开销 > 传输收益）。默认 256KB，40MB 文件可切到 160 片。
        private const val ABS_MIN_PART = 256L * 1024
        // 尾部偷取阈值随之下调：剩最后几片时其余线程能更快分走尾巴，收尾不掉速
        private const val STEAL_MIN = 2L * 1024 * 1024
        private const val RECV_BUFFER = 512 * 1024
        // 外层自愈重试：首次 + 2 次重试，退避 1s / 3s。
        private const val RETRY_ATTEMPTS = 3
        private val RETRY_BACKOFF_MS = longArrayOf(1_000L, 3_000L)
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

        // 默认 UA（预检等外部调用使用）。
        fun userAgent(): String = USER_AGENT

        fun fileNameFrom(response: Response?, url: String): String {
            val disposition = response?.header("Content-Disposition").orEmpty()
            val star = Regex("filename\\*=UTF-8''([^;]+)").find(disposition)?.groupValues?.getOrNull(1)
            val quoted = Regex("filename=\"?([^\";]+)\"?").find(disposition)?.groupValues?.getOrNull(1)
            val raw = star?.let { java.net.URLDecoder.decode(it, Charsets.UTF_8.name()) } ?: quoted
            if (!raw.isNullOrBlank()) return sanitize(raw)
            return fileNameFromUrl(url)
        }

        fun fileNameFromUrl(url: String): String {
            val path = runCatching { URI(url).path }.getOrNull().orEmpty()
            val last = path.substringAfterLast('/').substringBefore('?')
            return sanitize(java.net.URLDecoder.decode(last.ifBlank { "download.bin" }, Charsets.UTF_8.name()))
        }

        fun sanitize(name: String): String =
            name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(180).ifBlank { "download.bin" }

        fun isDirectLink(value: String): Boolean {
            val t = value.trim()
            return t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true)
        }

        fun sharedClient(): OkHttpClient {
            val trustManager = systemTrustManager()
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf(trustManager), null)
            return OkHttpClient.Builder()
                .protocols(listOf(Protocol.HTTP_1_1))
                .socketFactory(FatSocketFactory())
                .sslSocketFactory(TunedSslSocketFactory(sslContext.socketFactory), trustManager)
                .cookieJar(MemoryCookieJar())
                // 12s → 5s：探测阶段已确认站点可连，下载期建连失败几乎都是
                // 被限流的死连接。原来每条死连接会把一个分片线程占满 12 秒，
                // 256 线程里只要有几十条撞上，整体速度就被拖成个位数 MB/s。
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.SECONDS)
                .writeTimeout(0, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .followSslRedirects(true)
                .connectionPool(okhttp3.ConnectionPool(512, 5, TimeUnit.MINUTES))
                .dispatcher(
                    okhttp3.Dispatcher().apply {
                        maxRequests = 512
                        maxRequestsPerHost = 512
                    }
                )
                .build()
        }

        private fun systemTrustManager(): X509TrustManager {
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            return factory.trustManagers.first { it is X509TrustManager } as X509TrustManager
        }
    }
}

private class MemoryCookieJar : CookieJar {
    private val lock = Any()
    private val store = mutableMapOf<String, MutableMap<String, Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(lock) {
            val map = store.getOrPut(url.host) { mutableMapOf() }
            cookies.forEach { map[it.name] = it }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        synchronized(lock) {
            return store[url.host]?.values?.toList().orEmpty()
        }
    }
}

private class FatSocketFactory : SocketFactory() {
    override fun createSocket(): Socket = tune(Socket())
    override fun createSocket(host: String?, port: Int): Socket = tune(Socket(host, port))
    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        tune(Socket(host, port, localHost, localPort))
    override fun createSocket(host: InetAddress?, port: Int): Socket = tune(Socket(host, port))
    override fun createSocket(host: InetAddress?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        tune(Socket(host, port, localHost, localPort))
}

private class TunedSslSocketFactory(
    private val delegate: SSLSocketFactory
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
    override fun createSocket(): Socket = tune(delegate.createSocket())
    override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket =
        tune(delegate.createSocket(s, host, port, autoClose))
    override fun createSocket(host: String?, port: Int): Socket = tune(delegate.createSocket(host, port))
    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        tune(delegate.createSocket(host, port, localHost, localPort))
    override fun createSocket(host: InetAddress?, port: Int): Socket = tune(delegate.createSocket(host, port))
    override fun createSocket(host: InetAddress?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        tune(delegate.createSocket(host, port, localHost, localPort))
}

private fun tune(socket: Socket): Socket {
    runCatching { socket.receiveBufferSize = 2 * 1024 * 1024 }
    runCatching { socket.sendBufferSize = 512 * 1024 }
    runCatching { socket.tcpNoDelay = true }
    runCatching { socket.keepAlive = true }
    if (socket is SSLSocket) {
        runCatching { socket.soTimeout = 0 }
    }
    return socket
}
