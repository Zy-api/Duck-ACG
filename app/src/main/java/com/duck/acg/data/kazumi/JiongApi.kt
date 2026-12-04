package com.duck.acg.data.kazumi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import okio.ByteString.Companion.decodeBase64
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.PKCS8EncodedKeySpec
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

// 官方「4K1」接口（sourceKey = jiong）的本机直连实现。
//
// 官方 App 的 search / detail 不走云端爬虫，而是本机签名后直连
// http://43.145.33.254:27990，实测搜索/详情各 0.1s。旧实现把这两个
// 请求都交给 wss 桥（云端爬虫 + 手机代答），一次要 3~10 秒，这才是
// 「打开剧集半天不出来」的根因。
//
// 这里完整移植官方签名（AES/CBC/NoPadding + 自定义转置 + soup 流加密）
// 与响应解密（RSA + AES），只在 jiong 源上使用；播放解析仍走原桥。
// 任何失败都返回空，由 KazumiEngine 自动回退 NiviiClient，不影响可用性。
object JiongApi {

    private const val HOST = "http://43.145.33.254:27990"
    private const val APP_ID = "4150439554430529"
    private const val APP_VERSION = "2020-09-17"
    private const val CLIENT_VERSION = "1.5.8.0"

    private const val AUTH_KEY = "ziISjqkXPsGUMRNGyWigxDGtJbfTdcGv"
    private const val AUTH_IV = "WonrnVkxeIxDcFbv"

    private const val STD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val CUS = "5iW7S0GX6uf1cv3ny4q8es2Q+bdkYgKOIT/tzhAxUrFlVPmow9BHCZNMDpEaJRLj"

    private const val RESP_PRIV =
        "MIIEowIBAAKCAQEAxm2Kzu9L/FNX42em9Xo73JXtJCtrhleKN9jqclpK6/Iyah/TUjH5RCNItWiTKHg6LcsGxZs9+4fP6uU8oO5Qp1akaOrJTg3QTQQFyRxDrv+LN/nL6/MpSf3SnihyVPQWwlkj3yHZWrVC9HI3q2JmzGV/kzwnpVIj2as8zl4cO7OZr0F9bR+G4jblqLPmB/x/BBOGrWWCxn+YI2RVHw23dev9jql284eN/KV4tlDlbtoJGy4+Cb7nEV/THvRVZYbHAp+fMY0+NyqyslLX/btJqT8eSH6Hb8c+BSC77Dry4G8/m/wUYPdvXiL3cVhZmEaqjs8rUafGyQmW3mrflAbIJwIDAQABAoIBAQCbRhUdIbzAUyevV+kapvA5CUlsyF133wDV+vRbT7TZNcmlqgnfhCOe4k1/R7oALTS5qOo/r9+s+PYGxiPPey26BN7bCv9ECSM7YS511ZxRUL9MqjidBscEk49BHD17pRY6Ny8O6JoBlV4zkz1k67etsq9GNAiCIejT6F/IzXQicmO5MaJWCjBNSP+IPTvd5NW3DUNlt2NcCBvO2sCgSq2Z4B0IdNWeSvd4ZmA2qSkqk60A8glNR4HdRTG9VWR0fUOd/qzpN1vjBUKMaIHeUX50NCRdK8EGqrVOCq4uUgBRj7bjt0DOb9ck4vYxgBdkyK4HMYsAGdirYKxdDkseicqhAoGBAOZ750Vky38kq3MucAE/uaFpaDUSeOKDy03fumM6TLlkeAxnTQZWNBDzlrqNgQPMLu+tmm+ZsEN5buF8C2oKc97+Rz21rvrOufr4sX2PqHfj/kerYGq/NzX1jpRbqsmcs+3JxveeozHuXBbOFpd8teCGZPFPHREFDe4sZFtFmwX1AoGBANxlJNlKIz0TVmPgGCUZ4j8BRBiLPHMeFkUoam6Djou2iJLYey3ZNHhyMiRER7Smia0fY/QjqJIeSRWQlZExu6s9ijl4VSmoh4hLanOxxAE+gFnuhgK4XwMV0hvHbqSaupQdfkULZ+t3rGKzt+t+0ob7xx+LjYWEwpLsKCQKRKgrAoGADLPvfyea/5rpyCNbEPaOKJNCpwopl3JkFhqqjyV7bQxYgXaADEVcAUMrn4SFA8yRGaybwmLaEB31OoA3sNR6pmOlUYVd63zRSz/BqIXuZw0tyo1rdvaq+FJcVVjoBMyaLhTc3nDj1bCpaqhZHmhFLea6UYJmu7VnmyTfMxiW/rECgYAh4MJLTGQiTUioTZgoi9QFT1KCW1TNdUCDHPVPS5Wr0EEqIXC92XeBVDx06rIDCN586ChbLOgKnfEqCXGUQgrRBcKrlt2wa6F5x+3zHs48Srk8Gbgrzt97/+yuLHfLgaVQg0AXqOsufNTYzztkTbha23T+WltEvOWT5A0/jPyExQKBgCGbq62piyIEeMNoP/SoLvh4hTq/eeNw5yCcLEsLrgt45Xb/2YgeyXWvxTXl4c8bPdZTFYQ9A7IUYvhizpH032tDouqCsvgu3KtDO/pW6IteL17YBco7fRMQJhBuQjGDCMEGEJW76GwlXj/xUW32TN/5KeQXtHHZ4z2lZlJLU81B"

    private val SBOX: ByteArray = hexToBytes(
        "637c777bf26b6fc53001672bfed7ab76ca82c97dfa5947f0add4a2af9ca472c0" +
            "b7fd9326363ff7cc34a5e5f171d8311504c723c31896059a071280e2eb27b275" +
            "09832c1a1b6e5aa0523bd6b329e32f8453d100ed20fcb15b6acbbe394a4c58cf" +
            "d0efaafb434d338545f9027f503c9fa851a3408f929d38f5bcb6da2110fff3d2" +
            "cd0c13ec5f974417c4a77e3d645d197360814fdc222a908846eeb814de5e0bdb" +
            "e0323a0a4906245cc2d3ac629195e479e7c8376d8dd54ea96c56f4ea657aae08" +
            "ba78252e1ca6b4c6e8dd741f4bbd8b8a703eb5664803f60e613557b986c11d9e" +
            "e1f8981169d98e949b1e87e9ce5528df8ca1890dbfe6426841992d0fb054bb16"
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val directHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // 与 NiviiClient 相同的中转：用户运营商网络会 reset 裸 IP:27990，
    // 直连失败时经 Cloudflare Worker 打原始 TCP，实测仍比走 WS 桥快得多。
    private val relayHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
    private val relayBases = listOf("https://xyt.de5.net/relay")

    @Volatile
    private var directFailStreak = 0

    private val searchCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<JsonObject>>>()
    private val detailCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, JsonObject>>()
    private const val SEARCH_TTL_MS = 60_000L
    private const val DETAIL_TTL_MS = 10 * 60_000L

    // 是否是本实现支持的源。
    fun supports(sourceKey: String): Boolean = sourceKey == "jiong"

    // 对外接口

    suspend fun search(keyword: String): List<JsonObject> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return@withContext emptyList()
        val ck = kw.lowercase()
        searchCache[ck]?.let { (t, v) ->
            if (System.currentTimeMillis() - t < SEARCH_TTL_MS && v.isNotEmpty()) return@withContext v
        }
        val path = "/app/video/search?key=" + URLEncoder.encode(kw, "UTF-8") + "&limit=24&page=1"
        val body = call(path) ?: return@withContext emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return@withContext emptyList()
        val data = root["data"] as? JsonObject ?: return@withContext emptyList()
        val items = (data["items"] as? JsonArray)
            ?: (data["list"] as? JsonArray)
            ?: return@withContext emptyList()
        val list = items.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            JsonObject(
                buildMap {
                    put("vod_id", JsonPrimitive(id))
                    put("vod_name", JsonPrimitive(name))
                    put("vod_pic", JsonPrimitive(o["pic"]?.jsonPrimitive?.contentOrNull.orEmpty()))
                    put("vod_remarks", JsonPrimitive(o["continu"]?.jsonPrimitive?.contentOrNull.orEmpty()))
                    put("type_name", JsonPrimitive(o["type"]?.jsonPrimitive?.contentOrNull.orEmpty()))
                    put("vod_year", JsonPrimitive(o["year"]?.jsonPrimitive?.contentOrNull.orEmpty()))
                    put("vod_area", JsonPrimitive(o["area"]?.jsonPrimitive?.contentOrNull.orEmpty()))
                    put("vod_hits", JsonPrimitive(o["hits"]?.jsonPrimitive?.contentOrNull.orEmpty()))
                    put("vod_score", JsonPrimitive(o["stars"]?.jsonPrimitive?.contentOrNull.orEmpty()))
                }
            )
        }
        if (list.isNotEmpty()) {
            searchCache[ck] = System.currentTimeMillis() to list
        }
        list
    }

    // 详情：转成与云端一致的 maccms 结构，直接复用 parseNiviiDetail。
    suspend fun detail(vodId: String): JsonObject? = withContext(Dispatchers.IO) {
        val id = vodId.trim()
        if (id.isEmpty() || id.any { !it.isDigit() }) return@withContext null
        detailCache[id]?.let { (t, v) ->
            if (System.currentTimeMillis() - t < DETAIL_TTL_MS) return@withContext v
        }
        val body = call("/app/video/detail?id=" + URLEncoder.encode(id, "UTF-8"))
            ?: return@withContext null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return@withContext null
        val d = root["data"] as? JsonObject ?: return@withContext null

        val froms = ArrayList<String>()
        val groups = ArrayList<String>()
        (d["parts"] as? JsonArray)?.forEach { g ->
            val go = g as? JsonObject ?: return@forEach
            val play = go["play"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "mp4" }
            val playZh = go["play_zh"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { play }
            val eps = (go["part"] as? JsonArray)?.mapNotNull { p ->
                val part = p.jsonPrimitive.contentOrNull.orEmpty()
                if (part.isBlank()) null else "$part${'$'}$id||$play||$part"
            }.orEmpty()
            if (eps.isNotEmpty()) {
                froms.add(playZh)
                groups.add(eps.joinToString("#"))
            }
        }
        if (groups.isEmpty()) return@withContext null

        fun s(key: String): String = d[key]?.jsonPrimitive?.contentOrNull.orEmpty()
        val obj = JsonObject(
            buildMap {
                put("vod_id", JsonPrimitive(id))
                put("vod_name", JsonPrimitive(s("name")))
                put("vod_pic", JsonPrimitive(s("pic")))
                put("type_name", JsonPrimitive(s("type")))
                put("vod_year", JsonPrimitive(s("year")))
                put("vod_area", JsonPrimitive(s("area")))
                put("vod_actor", JsonPrimitive(s("actor")))
                put("vod_director", JsonPrimitive(s("director")))
                put("vod_content", JsonPrimitive(s("content")))
                put("vod_remarks", JsonPrimitive(s("continu")))
                put("vod_hits", JsonPrimitive(s("hits")))
                put("vod_score", JsonPrimitive(s("stars")))
                put("vod_play_from", JsonPrimitive(froms.joinToString("$$$")))
                put("vod_play_url", JsonPrimitive(groups.joinToString("$$$")))
            }
        )
        detailCache[id] = System.currentTimeMillis() to obj
        obj
    }

    // 网络：直连优先，失败自动中转

    private fun call(path: String): String? {
        val headers = sign()
        val preferRelay = directFailStreak >= 3
        if (!preferRelay) {
            val raw = runCatching { directGet(path, headers) }.getOrNull()
            if (raw != null) {
                directFailStreak = 0
                return runCatching { decrypt(raw) }.getOrNull()
            }
            directFailStreak++
        }
        val relayed = runCatching { relayGet(path, headers) }.getOrNull()
        if (relayed != null) {
            return runCatching { decrypt(relayed) }.getOrNull()
        }
        return null
    }

    private fun directGet(path: String, headers: Map<String, String>): String? {
        val b = Request.Builder().url(HOST + path)
        headers.forEach { (k, v) -> b.header(k, v) }
        return directHttp.newCall(b.get().build()).execute().use { r ->
            if (!r.isSuccessful) return@use null
            r.body?.bytes()?.toString(Charsets.UTF_8)
        }
    }

    private fun relayGet(path: String, headers: Map<String, String>): String? {
        val payload = JsonObject(
            mapOf(
                "url" to JsonPrimitive(HOST + path),
                "method" to JsonPrimitive("GET"),
                "headers" to JsonObject(headers.mapValues { JsonPrimitive(it.value) }),
                "bodyB64" to JsonPrimitive("")
            )
        ).toString()
        for (base in relayBases) {
            val txt = runCatching {
                relayHttp.newCall(
                    Request.Builder().url(base)
                        .post(payload.toRequestBody(jsonMedia))
                        .build()
                ).execute().use { it.body?.string().orEmpty() }
            }.getOrNull() ?: continue
            val jo = runCatching { json.parseToJsonElement(txt).jsonObject }.getOrNull() ?: continue
            val status = jo["status"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val b64 = jo["bodyB64"]?.jsonPrimitive?.contentOrNull ?: continue
            if (status !in 200..299 || b64.isBlank()) continue
            val bytes = b64.decodeBase64()?.toByteArray() ?: continue
            return bytes.toString(Charsets.UTF_8)
        }
        return null
    }

    // 签名

    private fun sign(): Map<String, String> {
        val ts = System.currentTimeMillis()
        val rnd = SecureRandom()
        val alnum = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val nonce = buildString { repeat(16) { append(alnum[rnd.nextInt(alnum.length)]) } }
        val randHex = buildString { repeat(16) { append("0123456789abcdef"[rnd.nextInt(16)]) } }

        val sb5 = "3.0.0.8-$ts-Android-$CLIENT_VERSION-$randHex-$nonce"
        val payload = remap(b64(sb5.toByteArray(Charsets.UTF_8)), STD, CUS).toByteArray(Charsets.UTF_8)
        val encrypted = aesCbc(
            transposeAll(pad(payload)),
            AUTH_KEY.toByteArray(),
            transposeAll(AUTH_IV.toByteArray()),
            true
        )
        val auth = remap(b64(soup(transposeAll(encrypted), AUTH_KEY.toByteArray())), STD, CUS)

        return linkedMapOf(
            "ts" to ts.toString(),
            "authentication" to auth,
            "tcs" to "2",
            "nonce" to nonce,
            "x-version" to APP_VERSION,
            "APPID" to APP_ID,
            "User-Agent" to "Dart/3.6 (dart:io)",
            "Accept" to "application/json, text/plain, */*"
        )
    }

    // 响应解密

    private fun decrypt(raw: String): String? {
        val t = raw.trim()
        if (t.startsWith("{")) return t
        val dot = t.indexOf('.')
        if (dot <= 0) return null
        val a = t.substring(0, dot)
        val b = t.substring(dot + 1)

        val ct = android.util.Base64.decode(remap(a, CUS, STD), android.util.Base64.DEFAULT)
        val priv = KeyFactory.getInstance("RSA").generatePrivate(
            PKCS8EncodedKeySpec(
                pkcs8Wrap(android.util.Base64.decode(RESP_PRIV, android.util.Base64.DEFAULT))
            )
        )
        val rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        rsa.init(Cipher.DECRYPT_MODE, priv)
        val key = rsa.doFinal(ct)
        if (key.size < 16) return null

        val data = android.util.Base64.decode(remap(b, CUS, STD), android.util.Base64.DEFAULT)
        val x = soup(data, key)
        val iv = transposeAll(key.reversedArray())
        val dec = aesCbc(transposeAll(x), key, iv, false)
        val rawBytes = unpad(transposeAll(dec))
        val utf8 = rawBytes.toString(Charsets.UTF_8)
        return if ('\uFFFD' in utf8) rawBytes.toString(charset("GBK")) else utf8
    }

    // 每个 16 字节块做官方自定义转置（输入输出各一次）。
    private fun transposeAll(data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var i = 0
        while (i + 15 < data.size) {
            for (r in 0..3) for (c in 0..3) out[i + r * 4 + c] = data[i + c * 4 + r]
            i += 16
        }
        while (i < data.size) { out[i] = data[i]; i++ }
        return out
    }

    private fun aesCbc(data: ByteArray, key: ByteArray, iv: ByteArray, encrypt: Boolean): ByteArray {
        val c = Cipher.getInstance("AES/CBC/NoPadding")
        c.init(
            if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE,
            SecretKeySpec(key.copyOf(16), "AES"),
            IvParameterSpec(iv.copyOf(16))
        )
        return c.doFinal(data)
    }

    private fun soup(data: ByteArray, key: ByteArray): ByteArray {
        val s = SBOX.copyOf()
        var j = 0
        for (i in 0..255) {
            val b = s[i].toInt() and 0xff
            j = (j + b + (key[i % key.size].toInt() and 0xff)) and 0xff
            s[i] = s[j]
            s[j] = b.toByte()
            s[j] = (b xor 102).toByte()
        }
        val out = ByteArray(data.size)
        var i = 0
        j = 0
        for (k in data.indices) {
            i = (i + 1) and 0xff
            val b = s[i].toInt() and 0xff
            j = (j + b) and 0xff
            s[i] = s[j]
            s[j] = b.toByte()
            val idx = (s[i].toInt() and 0xff) + b and 0xff
            out[k] = ((s[idx].toInt() and 0xff) xor ((k + 52) and 0xff) xor (data[k].toInt() and 0xff)).toByte()
        }
        return out
    }

    private fun pad(data: ByteArray): ByteArray {
        val n = 16 - (data.size % 16)
        return data + ByteArray(n) { n.toByte() }
    }

    private fun unpad(data: ByteArray): ByteArray {
        if (data.isEmpty()) return data
        val n = data.last().toInt() and 0xff
        return if (n in 1..16 && n <= data.size) data.copyOf(data.size - n) else data
    }

    private fun remap(text: String, from: String, to: String): String =
        buildString(text.length) {
            text.forEach { ch ->
                val i = from.indexOf(ch)
                append(if (i >= 0) to[i] else ch)
            }
        }

    private fun b64(data: ByteArray): String =
        android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP)

    // 官方配置里是 PKCS#1 RSAPrivateKey，Java KeyFactory 只认 PKCS#8，补一层头。
    private fun pkcs8Wrap(p1: ByteArray): ByteArray {
        val len = p1.size
        val pre = byteArrayOf(
            0x30, 0x82.toByte(), (((22 + len) ushr 8) and 0xff).toByte(), ((22 + len) and 0xff).toByte(),
            0x02, 0x01, 0x00,
            0x30, 0x0D, 0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(),
            0x0D, 0x01, 0x01, 0x01, 0x05, 0x00,
            0x04, 0x82.toByte(), ((len ushr 8) and 0xff).toByte(), (len and 0xff).toByte()
        )
        return pre + p1
    }

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i ->
            ((Character.digit(hex[i * 2], 16) shl 4) or Character.digit(hex[i * 2 + 1], 16)).toByte()
        }
}
