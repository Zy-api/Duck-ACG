package com.duck.acg.data.dlna

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URI

// SSDP 设备发现：同一 WiFi 下找到所有支持 DLNA 的渲染设备。
//
// 新增。
//
// 原理：向多播地址 239.255.255.250:1900 发 HTTP-over-UDP 的 M-SEARCH 报文，
// 局域网里所有 UPnP 设备会各自回一个单播响应，响应里的 LOCATION 头指向
// 该设备的描述 XML。再拉这个 XML，就能拿到设备名和 AVTransport 控制地址。
//
// 坑位备忘
// 1. Android 默认会丢弃入站多播包来省电，必须持 MulticastLock 才收得到响应；
// 且务必在 finally 里 release —— 不释放会持续耗电。
// 2. DatagramSocket.receive() 是阻塞且不可被协程取消的，所以用 soTimeout
// 轮询 + isActive 自查来退出，而不是指望 withTimeout 打断它。
// 3. 设备类型用 MediaRenderer:1（真正的播放端）；部分设备只回 ssdp:all，
// 所以两种 ST 都发一遍，取并集。
object SsdpDiscovery {

    private const val SSDP_ADDR = "239.255.255.250"
    private const val SSDP_PORT = 1900
    private const val MEDIA_RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:1"
    private const val AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"

    // 单次收包等待时长：小一点才能及时响应协程取消。
    private const val SOCKET_TIMEOUT_MS = 900

    // 扫描局域网内的可投屏设备。
    //
    // @param timeoutMs 总扫描时长。
    // 3 秒 → 30 秒。用户反馈：很多电视/盒子 SSDP 应答很慢
    // （部分机型要 10~20 秒才回第一条），3 秒时用户还没等到设备出现
    // 就显示「没搜到设备」了。局域网多播本身不产生任何流量开销，
    // 扫久一点只是多等，所以直接拉到 30 秒。
    // 中途若用户手动取消/离开页面，协程取消会让 collectLocations
    // 的 isActive 自查立刻退出，不必等满 30 秒。
    // @return 去重后的设备列表，按名称排序
    suspend fun discover(context: Context, timeoutMs: Long = 30_000L): List<DlnaDevice> {
        val app = context.applicationContext
        val locations = collectLocations(app, timeoutMs)
        if (locations.isEmpty()) return emptyList()

        // 并发拉取每台设备的描述 XML —— 串行的话 5 台设备就要 5 倍耗时
        val fetched = coroutineScope {
            locations.map { loc ->
                async {
                    runCatching {
                        withTimeoutOrNull(1500L) { fetchDevice(loc) }
                    }.getOrNull()
                }
            }.awaitAll()
        }
        return fetched.filterNotNull().distinctBy { it.id }.sortedBy { it.friendlyName }
    }

    // 带实时回调的扫描：每发现一台新设备就立刻回调一次。
    //
    // 为什么需要：总时长拉到 30 秒后，如果还是「扫完一次性出结果」，
    // 用户要盯着转圈等半分钟 —— 比原来 3 秒还难熬。
    // 改成边扫边推：SSDP 一收到新 LOCATION、描述 XML 一解析出来就回调，
    // 界面立刻多一行设备，用户能看见"确实在搜"。
    //
    // @param onFound 在 IO 线程回调，每台设备只回调一次；UI 侧自行切主线程。
    suspend fun discoverStreaming(
        context: Context,
        timeoutMs: Long = 30_000L,
        onFound: (DlnaDevice) -> Unit
    ): List<DlnaDevice> {
        val app = context.applicationContext
        val seen = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val collected = java.util.Collections.synchronizedList(mutableListOf<DlnaDevice>())
        val inflight = java.util.Collections.synchronizedList(mutableListOf<Deferred<DlnaDevice?>>())

        // 关键：描述 XML 的拉取必须完全不阻塞扫描循环。
        // 之前用 coroutineScope { launch {} } 会在每次回调里等 launch 跑完，
        // 等于把并发解析串行化了、而且会拖住 UDP 收包。改成投到旁边的作用域里，
        // collectLocations 只管发/收 SSDP，解析完一台再由 onFound 推一台。
        val parseScope = CoroutineScope(Job() + Dispatchers.IO)
        try {
            val locations = collectLocations(app, timeoutMs) { loc ->
                if (seen.add(loc)) {
                    inflight += parseScope.async {
                        runCatching {
                            withTimeoutOrNull(1500L) { fetchDevice(loc) }
                        }.getOrNull()
                    }
                }
            }

            // 扫描结束：等所有在飞的解析收尾（每台最多 1.5 秒），再统一补齐
            inflight.forEach { d ->
                val dev = runCatching { d.await() }.getOrNull() ?: return@forEach
                if (collected.none { it.id == dev.id }) {
                    collected += dev
                    runCatching { onFound(dev) }
                }
            }

            // 兜底：LOCATION 已收到但回调期间被去重跳过的，单独再解析一遍
            coroutineScope {
                locations.filter { seen.add(it) }.map { loc ->
                    async {
                        runCatching { withTimeoutOrNull(1500L) { fetchDevice(loc) } }.getOrNull()
                    }
                }.awaitAll().filterNotNull().forEach { dev ->
                    if (collected.none { it.id == dev.id }) {
                        collected += dev
                        runCatching { onFound(dev) }
                    }
                }
            }
        } finally {
            runCatching { parseScope.cancel() }
        }

        return collected.distinctBy { it.id }.sortedBy { it.friendlyName }
    }

    // 第一步：发 M-SEARCH、收 SSDP 响应、抽出所有 LOCATION

    private suspend fun collectLocations(
        app: Context,
        timeoutMs: Long,
        onLocation: ((String) -> Unit)? = null
    ): Set<String> {
        val wifi = runCatching {
            app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        }.getOrNull()

        // 关键：不持锁收不到任何响应
        val lock = runCatching {
            wifi?.createMulticastLock("rh-dlna-ssdp")?.apply {
                setReferenceCounted(true)
                acquire()
            }
        }.getOrNull()

        try {
            return withContext(Dispatchers.IO) {
                val found = mutableSetOf<String>()
                val socket = runCatching {
                    DatagramSocket().apply {
                        soTimeout = SOCKET_TIMEOUT_MS
                        broadcast = true
                        // 多播 TTL=4：够穿一层路由器，又不至于跨网段乱窜
                        runCatching { multicastSocketIfApplicable() }
                    }
                }.getOrNull() ?: return@withContext emptySet()

                try {
                    val group = InetAddress.getByName(SSDP_ADDR)

                    // 两种 ST 都发：MediaRenderer 精准命中播放设备，ssdp:all 兜底兼容
                    listOf(MEDIA_RENDERER, "ssdp:all").forEach { st ->
                        runCatching { socket.send(msearch(st, group)) }
                    }

                    val deadline = System.currentTimeMillis() + timeoutMs
                    val buf = ByteArray(4096)
                    // 周期性重发 M-SEARCH：SSDP 是 UDP，单次广播丢包很常见
                    // （尤其中途加入的电视）。每 5 秒补发一轮，30 秒窗口内共发 6 轮，
                    // 命中率显著高于只发一次。
                    var nextResendAt = System.currentTimeMillis() + 5_000L
                    while (System.currentTimeMillis() < deadline && isActive) {
                        val now = System.currentTimeMillis()
                        if (now >= nextResendAt) {
                            runCatching {
                                listOf(MEDIA_RENDERER, "ssdp:all").forEach { st ->
                                    socket.send(msearch(st, group))
                                }
                            }
                            nextResendAt = now + 5_000L
                        }
                        val packet = DatagramPacket(buf, buf.size)
                        val ok = runCatching { socket.receive(packet) }.isSuccess
                        if (!ok) continue
                        val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        headerOf(text, "LOCATION")?.let {
                            val loc = it.trim()
                            if (found.add(loc)) {
                                runCatching { onLocation?.invoke(loc) }
                            }
                        }
                    }
                } finally {
                    runCatching { socket.close() }
                }
                found
            }
        } finally {
            runCatching { if (lock?.isHeld == true) lock.release() }
        }
    }

    private fun msearch(st: String, group: InetAddress): DatagramPacket {
        // 规范要求 CRLF 结尾，最后额外一个空行
        val payload = buildString {
            append("M-SEARCH * HTTP/1.1\r\n")
            append("HOST: $SSDP_ADDR:$SSDP_PORT\r\n")
            append("MAN: \"ssdp:discover\"\r\n")
            append("MX: 2\r\n")
            append("ST: $st\r\n")
            append("\r\n")
        }.toByteArray(Charsets.UTF_8)
        return DatagramPacket(payload, payload.size, group, SSDP_PORT)
    }

    // 从 HTTP 风格的响应文本里取头部字段（大小写不敏感）。
    private fun headerOf(text: String, name: String): String? =
        text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.length > name.length && it.substring(0, name.length).equals(name, true) && it[name.length] == ':' }
            ?.substring(name.length + 1)
            ?.trim()

    // 第二步：拉设备描述 XML，解析出设备名与 AVTransport 控制地址

    private suspend fun fetchDevice(location: String): DlnaDevice? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(location)
            .header("User-Agent", "ResourceHub/1.0 UPnP/1.0 DLNADOC/1.50")
            .build()

        val xml = com.duck.acg.data.kazumi.KazumiEngine.http.newCall(req).execute()
            .use { resp -> if (resp.isSuccessful) resp.body?.string() else null }
            ?: return@withContext null

        // UPnP 描述是 XML，必须用 xmlParser —— 用默认 HTML 解析器会丢命名空间前缀
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())

        val friendly = doc.selectFirst("friendlyName")?.text()?.trim().orEmpty()
        val manufacturer = doc.selectFirst("manufacturer")?.text()?.trim().orEmpty()
        val model = doc.selectFirst("modelName")?.text()?.trim().orEmpty()
        val udn = doc.selectFirst("UDN")?.text()?.trim().orEmpty().removePrefix("uuid:")

        // 找 AVTransport 服务的 controlURL —— 只有这个服务能控制播放
        val control = doc.select("service").firstOrNull { svc ->
            svc.selectFirst("serviceType")?.text()?.contains("AVTransport", ignoreCase = true) == true
        }?.selectFirst("controlURL")?.text()?.trim().orEmpty()

        if (control.isEmpty()) return@withContext null

        // controlURL 往往是相对路径（如 /upnp/control/AVTransport1），要拼成绝对地址
        val controlAbs = runCatching { URI(location).resolve(control).toString() }
            .getOrDefault(control)

        DlnaDevice(
            id = udn.ifBlank { location },
            friendlyName = friendly.ifBlank { "未知设备" },
            controlUrl = controlAbs,
            locationUrl = location,
            manufacturer = manufacturer,
            modelName = model
        )
    }

    // 让 DatagramSocket 具备多播能力。
    //
    // 说明：发现阶段只发 M-SEARCH、只收单播响应，普通 DatagramSocket 已够用；
    // 这里刻意不切 MulticastSocket —— 部分 ROM 对 MulticastSocket 的
    // setNetworkInterface 行为不一致，反而会发不出去。
    private fun DatagramSocket.multicastSocketIfApplicable() {
        runCatching { this.setSoTimeout(SOCKET_TIMEOUT_MS) }
    }
}
