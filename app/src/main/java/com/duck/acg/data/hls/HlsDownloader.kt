package com.duck.acg.data.hls

import com.duck.acg.data.DownloadProgress
import com.duck.acg.data.NetworkMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

// HLS（m3u8）下载器。
//
// 与 [com.duck.acg.data.FastDownloader] 分工：
// - FastDownloader 负责「单个文件 + HTTP Range 多线程分片」
// - 本类负责「playlist 解析 + 分片并发抓取 + AES-128 解密 + 顺序拼接」
//
// 输出格式：不做转封装，直接把解密后的分片按顺序字节拼接为 `.ts`。
// 这是零转码、无损、最快的做法，VLC / MX Player / 系统播放器均可播放。
//
// 断点续传：每个分片落盘在 `dest.parent/.{dest.name}.hls/seg_{index}.part`，
// 重新进入时已存在的分片直接跳过 —— 因此暂停/杀进程后继续都能续上。
class HlsDownloader(
    private val client: OkHttpClient,
    private val network: NetworkMonitor
) {

    private val ioPool = Dispatchers.IO.limitedParallelism(64)

    suspend fun download(
        url: String,
        dest: File,
        headers: Map<String, String>,
        requestedThreads: Int,
        onProgress: suspend (DownloadProgress) -> Unit
    ): Result<HlsDownloadResult> = withContext(Dispatchers.IO) {
        runCatching {
            dest.parentFile?.mkdirs()
            val partDir = partsDirOf(dest).apply { mkdirs() }

            // ---- 1. 拉取 playlist，必要时从 master 下钻到 media ----
            val rootText = fetchText(url, headers)
            val mediaUrl: String
            val segments: List<HlsSegment>
            if (HlsParser.isMaster(rootText)) {
                val variants = HlsParser.parseMaster(rootText, url)
                if (variants.isEmpty()) throw HlsException("master playlist 里没有可用的码率")
                val best = variants.first() // 已按 bandwidth 降序
                mediaUrl = best.uri
                segments = HlsParser.parseMedia(fetchText(best.uri, headers), best.uri)
            } else {
                mediaUrl = url
                segments = HlsParser.parseMedia(rootText, url)
            }
            if (segments.isEmpty()) throw HlsException("playlist 里没有可下载的分片")

            // ---- 2. 加密方式检查 + 预取密钥 ----
            val unsupported = segments.mapNotNull { it.key }.firstOrNull { it.isUnsupported }
            if (unsupported != null) {
                throw HlsException("该视频使用了 ${unsupported.method} 加密，暂不支持下载")
            }
            val keyCache = HashMap<String, ByteArray>()
            segments.mapNotNull { it.key?.takeIf { k -> k.isEncrypted }?.uri }
                .distinct()
                .forEach { keyUrl -> keyCache[keyUrl] = fetchBytes(keyUrl, headers) }

            // ---- 3. 并发下载分片（已存在的分片跳过 = 断点续传）----
            val pending = segments.filter { seg ->
                val f = segFile(partDir, seg.index)
                !(f.exists() && f.length() > 0)
            }
            val doneBytes = AtomicLong(
                segments.sumOf { seg ->
                    val f = segFile(partDir, seg.index)
                    if (f.exists()) f.length() else 0L
                }
            )
            val finished = AtomicInteger(segments.size - pending.size)
            val live = AtomicInteger(0)
            val clock = SpeedClock()
            val queue = ArrayDeque(pending)
            val queueMutex = Mutex()

            val workers = min(requestedThreads.coerceIn(4, 32), pending.size)
            if (workers > 0) {
                coroutineScope {
                    repeat(workers) {
                        launch(ioPool) {
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                if (!network.current().online) {
                                    delay(500)
                                    continue
                                }
                                val seg = queueMutex.withLock { queue.removeFirstOrNull() } ?: break
                                live.incrementAndGet()
                                try {
                                    downloadSegment(seg, partDir, headers, keyCache)
                                    val now = doneBytes.addAndGet(
                                        segFile(partDir, seg.index).length()
                                    )
                                    finished.incrementAndGet()
                                    // total 传 0：HLS 总大小事先不可知，UI 显示不确定进度；
                                    // 已传字节数用 transferred 表达，速率由 SpeedClock 提供。
                                    clock.sample(now)?.let { bps ->
                                        onProgress(
                                            DownloadProgress(
                                                transferred = now,
                                                total = 0L,
                                                speedBps = bps,
                                                activeThreads = live.get()
                                            )
                                        )
                                    }
                                } catch (t: Throwable) {
                                    currentCoroutineContext().ensureActive()
                                    // 失败分片重新入队，做退避重试
                                    if (t is HlsException) throw t // 结构性错误直接抛
                                    queueMutex.withLock { queue.addLast(seg) }
                                    delay(150)
                                } finally {
                                    live.decrementAndGet()
                                }
                            }
                        }
                    }
                }
            }

            // ---- 4. 按顺序拼接（先删旧文件，保证续传幂等）----
            if (dest.exists()) dest.delete()
            FileOutputStream(dest).use { out ->
                val buffer = ByteArray(256 * 1024)
                for (seg in segments.sortedBy { it.index }) {
                    val f = segFile(partDir, seg.index)
                    if (!f.exists() || f.length() == 0L) {
                        throw HlsException("分片 ${seg.index} 缺失，下载不完整")
                    }
                    f.inputStream().use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                }
                out.flush()
            }

            // ---- 5. 清理临时分片目录 ----
            runCatching { partDir.deleteRecursively() }

            val total = dest.length()
            onProgress(DownloadProgress(total, total, 0L, 0))
            HlsDownloadResult(dest, total, mediaUrl, segments.size)
        }
    }

    // 下载单个分片并落盘；加密分片先解密再写。
    private suspend fun downloadSegment(
        seg: HlsSegment,
        partDir: File,
        headers: Map<String, String>,
        keyCache: Map<String, ByteArray>
    ) {
        val target = segFile(partDir, seg.index)
        val key = seg.key

        if (key == null || !key.isEncrypted) {
            // 明文分片：流式写盘，避免大分片占内存
            client.newCall(request(seg.uri, headers)).execute().use { response ->
                if (!response.isSuccessful) throw HlsException("分片下载失败 HTTP ${response.code}")
                val body = response.body ?: throw HlsException("分片响应为空")
                // 单分片超过 64MB 视为异常流，直接拒绝（正常 HLS 分片只有几 MB）
                if (body.contentLength() > MAX_SEGMENT_BYTES) {
                    throw HlsException("分片体积异常（>64MB）")
                }
                val tmp = File(partDir, "seg_${seg.index}.tmp")
                body.byteStream().use { input ->
                    FileOutputStream(tmp).use { out ->
                        val buffer = ByteArray(256 * 1024)
                        var written = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n <= 0) break
                            written += n
                            if (written > MAX_SEGMENT_BYTES) {
                                out.close()
                                tmp.delete()
                                throw HlsException("分片体积异常（>64MB）")
                            }
                            out.write(buffer, 0, n)
                        }
                        out.flush()
                    }
                }
                if (tmp.length() == 0L) {
                    tmp.delete()
                    throw HlsException("分片内容为空")
                }
                // 原子落位：先写 .tmp，成功后再改名，避免半截分片被当成已完成
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }
            return
        }

        // 加密分片：AES-CBC 需要整块数据，只能全量读入内存
        val encrypted = fetchBytes(seg.uri, headers)
        if (encrypted.size > MAX_SEGMENT_BYTES) throw HlsException("分片体积异常（>64MB）")
        val keyBytes = key.uri?.let { keyCache[it] }
            ?: throw HlsException("缺少解密密钥")
        if (keyBytes.size != 16) throw HlsException("解密密钥长度非法（应为 16 字节）")
        val iv = HlsParser.deriveIv(key, seg.mediaSequence, seg.index)
        val decrypted = decrypt(encrypted, keyBytes, iv)
        val tmp = File(partDir, "seg_${seg.index}.tmp")
        tmp.writeBytes(decrypted)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    // AES-128-CBC 解密。
    // 多数 CDN 使用标准 PKCS5 padding；少数不加 padding，
    // 因此先按 PKCS5 解，抛 BadPadding 再退回 NoPadding 重试。
    private fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val keySpec = SecretKeySpec(key, "AES")
        val ivSpec = IvParameterSpec(iv)
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
            cipher.doFinal(data)
        } catch (padError: Throwable) {
            runCatching {
                val cipher = Cipher.getInstance("AES/CBC/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
                cipher.doFinal(data)
            }.getOrElse { throw HlsException("分片解密失败：${padError.message ?: "未知错误"}") }
        }
    }

    private fun fetchText(url: String, headers: Map<String, String>): String =
        fetchBytes(url, headers).toString(Charsets.UTF_8)

    private fun fetchBytes(url: String, headers: Map<String, String>): ByteArray {
        client.newCall(request(url, headers)).execute().use { response ->
            if (!response.isSuccessful) throw HlsException("请求失败 HTTP ${response.code}")
            val body = response.body ?: throw HlsException("响应为空")
            if (body.contentLength() > MAX_PLAYLIST_BYTES && isLikelyPlaylist(url)) {
                throw HlsException("playlist 体积异常")
            }
            return body.bytes()
        }
    }

    private fun isLikelyPlaylist(url: String): Boolean =
        url.substringBefore('?').lowercase().let {
            it.endsWith(".m3u8") || it.endsWith(".m3u")
        }

    private fun request(url: String, headers: Map<String, String>): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", USER_AGENT)
            .header("Connection", "keep-alive")
        headers.forEach { (k, v) -> if (v.isNotBlank()) builder.header(k, v) }
        return builder.build()
    }

    private fun segFile(dir: File, index: Int): File = File(dir, "seg_$index.part")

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
            if (elapsed < 400_000_000L) return@withLock null
            val delta = (transferred - windowBytes).coerceAtLeast(0L)
            val instant = (delta * 1_000_000_000.0) / elapsed.coerceAtLeast(1)
            ema = if (ema <= 0.0) instant else ema * 0.72 + instant * 0.28
            windowStart = now
            windowBytes = transferred
            ema.toLong().coerceAtLeast(0L)
        }
    }

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        private const val MAX_SEGMENT_BYTES = 64L * 1024 * 1024
        private const val MAX_PLAYLIST_BYTES = 32L * 1024 * 1024

        // 某个下载目标对应的临时分片目录。
        fun partsDirOf(dest: File): File =
            File(dest.parentFile, ".${dest.name}.hls")

        // 清理临时分片目录（删除任务 / 删除全部时调用）。
        fun cleanupParts(dest: File) {
            runCatching { partsDirOf(dest).deleteRecursively() }
        }

        // 把 URL 归一化成适合作为文件名的形式。
        // m3u8 的 URL 末段常是 `index.m3u8` 这类泛化名字，
        // 因此用「主机名 + 末段」组合，避免一堆同名文件互相覆盖。
        fun suggestFileName(url: String, fallback: String = "video"): String {
            val uri = runCatching { java.net.URI(url) }.getOrNull()
            val path = uri?.path.orEmpty()
            val last = path.substringAfterLast('/', "").substringBefore('?')
            val stem = last.substringBeforeLast('.', last)
            val host = uri?.host.orEmpty().substringBefore('.')
            val base = when {
                stem.isNotBlank() && stem != "index" && stem.length > 2 -> stem
                host.isNotBlank() -> host
                else -> fallback
            }
            return com.duck.acg.data.FastDownloader.sanitize("$base.ts")
        }
    }
}
