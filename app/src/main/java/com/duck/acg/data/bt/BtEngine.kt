package com.duck.acg.data.bt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.AlertListener
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.TorrentAlert
import org.libtorrent4j.swig.byte_vector
import org.libtorrent4j.swig.sha1_hash
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File
import java.util.Locale

class BtException(message: String) : Exception(message)

// 种子内的单个文件（index 对应 libtorrent 的 file index）。
data class BtFileInfo(val index: Int, val path: String, val size: Long)

// 磁力解析结果：种子名 + 文件清单。
data class BtMeta(
    val infoHash: String,
    val name: String,
    val totalSize: Long,
    val files: List<BtFileInfo>
) {
    val fileCount: Int get() = files.size
}

// BT 任务实时状态快照。
data class BtStatus(
    val totalDone: Long,
    val totalWanted: Long,
    val speedBps: Long,
    val peers: Int,
    val finished: Boolean
) {
    val progress01: Double
        get() = if (totalWanted > 0) totalDone.toDouble() / totalWanted.toDouble() else 0.0
}

// BT / 磁力下载内核（libtorrent4j 封装）。
//
// 设计：
// - 进程级单例，整个 App 共用一个 libtorrent session（常驻，随进程存活）
// - 「暂停」= handle.pause()（句柄与已下数据保留在 session/磁盘），「继续」= handle.resume()
// - 元数据解析：magnet → addTorrent → 轮询 handle.torrentFile() 直到就绪（磁力没有
// 元数据前连「有哪些文件」都不知道，必须等 DHT/Tracker 送来 metadata）
// - 完成即停：TORRENT_FINISHED alert 里立即 pause，不做种（用户无做种需求，且省上行）
// - 文件选择：filePriority 逐文件设 DEFAULT / IGNORE；pad 文件跳过（libtorrent 自管理）
//
// 线程：所有命令方法可在任意线程调用（内部 synchronized + native 线程安全），
// resolveMagnet 是挂起函数，轮询间隔 400ms。
class BtEngine private constructor() {

    companion object {
        @Volatile
        private var instance: BtEngine? = null

        fun get(): BtEngine = instance ?: synchronized(this) {
            instance ?: BtEngine().also { instance = it }
        }

        // BT 任务默认保存根目录（<下载目录>/BT）。
        fun defaultRoot(downloadDir: File): File = File(downloadDir, "BT")

        // ---------- magnet 解析 ----------

        private val BTIH = Regex("urn:btih:([A-Za-z0-9]+)")

        // 从 magnet URI 提取 v1 info-hash（支持 40 位 hex 与 32 位 base32）。
        fun magnetInfoHash(magnet: String): Sha1Hash? {
            val token = BTIH.find(magnet)?.groupValues?.get(1) ?: return null
            val bytes = when (token.length) {
                40 -> hexToBytes(token)
                32 -> base32Decode(token.uppercase(Locale.US))
                else -> null
            } ?: return null
            if (bytes.size != 20) return null
            return runCatching { Sha1Hash(sha1_hash(byte_vector(bytes))) }.getOrNull()
        }

        private fun hexToBytes(hex: String): ByteArray? {
            if (hex.length % 2 != 0) return null
            return try {
                ByteArray(hex.length / 2) { i ->
                    ((Character.digit(hex[i * 2], 16) shl 4) or Character.digit(hex[i * 2 + 1], 16)).toByte()
                }
            } catch (_: Exception) {
                null
            }
        }

        // RFC 4648 base32（magnet 的 btih 常见变体），解码 32 字符 → 20 字节。
        private fun base32Decode(input: String): ByteArray? {
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
            var buffer = 0
            var bits = 0
            val out = ArrayList<Byte>(20)
            for (c in input) {
                val v = alphabet.indexOf(c)
                if (v < 0) return null
                buffer = (buffer shl 5) or v
                bits += 5
                if (bits >= 8) {
                    bits -= 8
                    out.add(((buffer shr bits) and 0xFF).toByte())
                }
            }
            return out.toByteArray()
        }

        // pad 文件（libtorrent 为对齐生成的占位文件）不可见、不可选。
        private fun isPadFile(path: String): Boolean =
            path.contains("/.pad/") || path.startsWith(".pad/")
    }

    private val sm = SessionManager()
    private val lock = Any()

    // session 是否已启动。
    @Volatile
    var started: Boolean = false
        private set

    // 原生库加载失败（罕见），BT 功能整体不可用。
    @Volatile
    var unsupported: Boolean = false
        private set

    // 已完成（收到 TORRENT_FINISHED）的 info-hash，完成即停不做种。
    private val finishedSet = HashSet<String>()

    fun ensureStarted() {
        if (started || unsupported) return
        synchronized(lock) {
            if (started || unsupported) return
            try {
                sm.addListener(object : AlertListener {
                    override fun types(): IntArray =
                        intArrayOf(AlertType.TORRENT_FINISHED.swig())

                    override fun alert(alert: Alert<*>) {
                        val a = alert as? TorrentAlert<*> ?: return
                        val h = runCatching { a.handle() }.getOrNull() ?: return
                        if (!runCatching { h.isValid }.getOrDefault(false)) return
                        val hex = runCatching { h.infoHash().toHex() }.getOrNull() ?: return
                        synchronized(lock) { finishedSet.add(hex.lowercase(Locale.US)) }
                        // 完成即停：不做种
                        runCatching { h.pause() }
                    }
                })
                sm.start()
                // 上行限速 512KB/s：避免 BT 跑满上行影响其他任务
                runCatching { sm.uploadRateLimit(512 * 1024) }
                started = true
            } catch (t: Throwable) {
                unsupported = true
                throw BtException("BT 内核初始化失败：${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    // 解析磁力链接：确保种子已加入 session，并等元数据就绪。
    // 若同 info-hash 的任务已在 session 中（暂停中/下载中），直接返回其元数据。
    suspend fun resolveMagnet(
        magnet: String,
        saveDir: File,
        timeoutMs: Long = 90_000L
    ): BtMeta = withContext(Dispatchers.IO) {
        ensureStarted()
        val hash = magnetInfoHash(magnet)
            ?: throw BtException("无法识别的磁力链接（缺少 btih 信息）")
        val hex = hash.toHex().lowercase(Locale.US)

        val existing = runCatching { sm.find(hash) }.getOrNull()
        if (existing == null || !runCatching { existing.isValid }.getOrDefault(false)) {
            // 加入 session；方法内部对重复添加幂等（已存在则直接 return）
            try {
                sm.download(magnet, saveDir, torrent_flags_t())
            } catch (t: Throwable) {
                throw BtException("磁力链接无效：${t.message ?: "解析失败"}")
            }
        }

        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val h = runCatching { sm.find(hash) }.getOrNull()
            if (h != null && runCatching { h.isValid }.getOrDefault(false)) {
                val ti = runCatching { h.torrentFile() }.getOrNull()
                if (ti != null) {
                    return@withContext metaOf(ti, hex)
                }
            }
            delay(400)
        }
        throw BtException("获取种子信息超时：资源可能已失效或网络受限（DHT/Tracker 无响应）")
    }

    // 应用文件选择：selectedIndexes 为 null 表示全选。
    // 必须在 resolveMagnet 成功之后调用（需要元数据）。
    fun applyFileSelection(magnet: String, selectedIndexes: Set<Int>?) {
        ensureStarted()
        val hash = magnetInfoHash(magnet)
            ?: throw BtException("无法识别的磁力链接")
        val h = runCatching { sm.find(hash) }.getOrNull()
            ?: throw BtException("任务不在下载列表中，请先解析磁力链接")
        val ti = runCatching { h.torrentFile() }.getOrNull()
            ?: throw BtException("种子信息尚未就绪")
        val fs = ti.files()
        for (i in 0 until fs.numFiles()) {
            val path = runCatching { fs.filePath(i) }.getOrNull() ?: continue
            if (isPadFile(path)) continue
            val priority = if (selectedIndexes == null || i in selectedIndexes) {
                Priority.DEFAULT
            } else {
                Priority.IGNORE
            }
            runCatching { h.filePriority(i, priority) }
        }
    }

    // 查询实时状态；任务不在 session 中（或元数据未到）返回 null。
    fun statusOf(magnet: String): BtStatus? {
        if (!started) return null
        val hash = magnetInfoHash(magnet) ?: return null
        val h = runCatching { sm.find(hash) }.getOrNull() ?: return null
        if (!runCatching { h.isValid }.getOrDefault(false)) return null
        val st = runCatching { h.status() }.getOrNull() ?: return null
        val hex = hash.toHex().lowercase(Locale.US)
        val done = runCatching { st.totalWantedDone() }.getOrDefault(0L)
        val wanted = runCatching { st.totalWanted() }.getOrDefault(0L)
        return BtStatus(
            totalDone = done,
            totalWanted = wanted,
            speedBps = runCatching { st.downloadPayloadRate() }.getOrDefault(0).toLong(),
            peers = runCatching { st.numPeers() }.getOrDefault(0),
            finished = runCatching { st.isFinished() }.getOrDefault(false) ||
                synchronized(lock) { hex in finishedSet }
        )
    }

    // 暂停（句柄保留在 session，可 resume）。
    fun pause(magnet: String) {
        handleOf(magnet)?.let { runCatching { it.pause() } }
    }

    // 继续。
    fun resume(magnet: String) {
        handleOf(magnet)?.let { runCatching { it.resume() } }
    }

    // 从 session 移除任务（默认不删除已下载文件，与直链删除行为一致）。
    fun remove(magnet: String, deleteFiles: Boolean = false) {
        val hash = magnetInfoHash(magnet) ?: return
        val h = runCatching { sm.find(hash) }.getOrNull() ?: return
        if (runCatching { h.isValid }.getOrDefault(false)) {
            runCatching {
                if (deleteFiles) {
                    sm.remove(h, org.libtorrent4j.swig.session_handle.delete_files)
                } else {
                    sm.remove(h)
                }
            }
        }
        synchronized(lock) { finishedSet.remove(hash.toHex().lowercase(Locale.US)) }
    }

    private fun handleOf(magnet: String): TorrentHandle? {
        if (!started) return null
        val hash = magnetInfoHash(magnet) ?: return null
        val h = runCatching { sm.find(hash) }.getOrNull() ?: return null
        return if (runCatching { h.isValid }.getOrDefault(false)) h else null
    }

    private fun metaOf(ti: TorrentInfo, infoHash: String): BtMeta {
        val fs = ti.files()
        val files = buildList {
            for (i in 0 until fs.numFiles()) {
                val path = runCatching { fs.filePath(i) }.getOrNull() ?: continue
                if (isPadFile(path)) continue
                add(BtFileInfo(index = i, path = path, size = runCatching { fs.fileSize(i) }.getOrDefault(0L)))
            }
        }
        return BtMeta(
            infoHash = infoHash,
            name = runCatching { ti.name() }.getOrNull().orEmpty()
                .ifBlank { "BT 任务" },
            totalSize = files.sumOf { it.size },
            files = files
        )
    }
}
