package com.duck.acg.data

import android.content.Context
import android.os.Build
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

// 一台已登录设备的信息（对应后端「我的设备 / 登录设备管理」接口返回的一条记录）。
//
// 字段说明：
// - [brand]       品牌中文名，如「一加」
// - [model]       型号（已友好化、小写），如「ace6」
// - [displayName] 展示用完整机型名，如「一加ace6」
// - [province]    登录地区-省，如「广东」（后端按登录 IP 解析；离线时为「—」）
// - [city]        登录地区-市，如「深圳」
// - [online]      是否在线
// - [isCurrent]   是否为当前设备（本机）
// - [lastActive]  最近活跃描述，如「刚刚」「3 小时前」
data class LoginDevice(
    val id: String,
    val brand: String,
    val model: String,
    val displayName: String,
    val province: String,
    val city: String,
    val online: Boolean,
    val isCurrent: Boolean,
    val lastActive: String
)

// 登录设备总览：设备总数 + 设备列表。
data class LoginDeviceSummary(
    val total: Int,
    val devices: List<LoginDevice>
)

// 把 [Build.MANUFACTURER]（英文）翻译成中文品牌名；未知品牌原样返回（去首尾空格）。
fun friendlyBrand(manufacturer: String): String {
    return when (manufacturer.trim().lowercase()) {
        "oneplus" -> "一加"
        "xiaomi" -> "小米"
        "redmi" -> "红米"
        "huawei" -> "华为"
        "honor" -> "荣耀"
        "oppo" -> "OPPO"
        "vivo" -> "vivo"
        "realme" -> "真我"
        "samsung" -> "三星"
        "meizu" -> "魅族"
        "google" -> "谷歌"
        "apple" -> "苹果"
        "lenovo" -> "联想"
        "nubia" -> "努比亚"
        "zte" -> "中兴"
        else -> manufacturer.trim().ifBlank { "未知" }
    }
}

// 常见官方型号代码 → 友好型号（小写、无空格）。
// 系统的 [Build.MODEL] 经常是一串内部代码（如一加的「PKR110」），直接展示体验很差，
// 这里维护一份常见机型的对照表；未收录的代码走 [friendlyModel] 的通用清理逻辑。
private val MODEL_CODE_MAP: Map<String, String> = mapOf(
    // 一加（OnePlus）—— 内部代码取自公开机型库 MobileModels，均已逐条核实
    "PLQ110" to "ace6",         // 一加 Ace 6
    "PLR110" to "ace6t",        // 一加 Ace 6T
    "PLK110" to "15",           // 一加 15
    "PKX110" to "13t",          // 一加 13T
    "PKR110" to "ace5pro",      // 一加 Ace 5 Pro（已核实：PKR110=ACE5PRO）
    "PKG110" to "ace5",         // 一加 Ace 5
    "PJZ110" to "13",           // 一加 13
    "PJD110" to "12",           // 一加 12
    "PJA110" to "ace2pro",      // 一加 Ace 2 Pro
    "PJE110" to "ace3",         // 一加 Ace 3
    "PJF110" to "ace3v",        // 一加 Ace 3V
    "PJX110" to "ace3pro",      // 一加 Ace 3 Pro
    "PHK110" to "ace2",         // 一加 Ace 2
    "PHP110" to "ace2v",        // 一加 Ace 2V
    "PHB110" to "11",           // 一加 11
    "PGP110" to "acepro",       // 一加 Ace Pro
    "PGKM10" to "ace",          // 一加 Ace（初代）
    "PGZ110" to "acejing",      // 一加 Ace 竞速版
    "NE2210" to "10pro",        // 一加 10 Pro
    "CPH2413" to "10t",         // 一加 10T
    "LE2100" to "9r",           // 一加 9R
    "LE2110" to "9",            // 一加 9
    "LE2120" to "9pro",         // 一加 9 Pro
    "MT2110" to "9rt",          // 一加 9RT
    "KB2000" to "8t",           // 一加 8T
    "KB2005" to "8t",           // 一加 8T（海外）
    "IN2010" to "8",            // 一加 8
    "IN2020" to "8pro",         // 一加 8 Pro
    "GM1910" to "7pro",         // 一加 7 Pro
    // 小米 / 红米（部分常见代码）
    "2201123G" to "12spro",     // 小米 12S Pro
    "2112123AG" to "11tpro",    // 小米 11T Pro
    "M2012K11AC" to "k40",      // 红米 K40
    "2201123C" to "12spro"      // 小米 12S Pro（海外）
)

// 把 [Build.MODEL] 清理成友好型号：优先查 [MODEL_CODE_MAP] 对照表，
// 未收录时再去掉开头的英文品牌词、字母转小写、去空格。
// 例：「PKR110」→「ace5pro」、「ACE 6」→「ace6」、「Redmi Note 12」→「redminote12」。
fun friendlyModel(rawModel: String, manufacturer: String): String {
    MODEL_CODE_MAP[rawModel.trim().uppercase()]?.let { return it }
    val enBrand = manufacturer.trim()
        .split(Regex("\\s+"))
        .firstOrNull().orEmpty()
        .lowercase()
        .replace(Regex("[^a-z0-9]"), "")
    var m = rawModel.trim().replace(Regex("\\s+"), " ")
    if (enBrand.isNotEmpty()) {
        m = m.replace(Regex("^(?i)${Regex.escape(enBrand)}[\\s-]*"), "")
    }
    return m.replace(Regex("\\s+"), "")
        .map { if (it.isLetter()) it.lowercaseChar() else it }
        .joinToString("")
        .ifBlank { rawModel.trim() }
}

// 离线情况下只能尽量推断地区：通过 SIM / 网络所属国家判断。
// 精确的省 / 市由 IP 归属地接口解析（见 [fetchRegionByIp]），离线时市返回「—」。
fun resolveRegion(context: Context): Pair<String, String> {
    cachedRegion(context)?.let { return it }
    return runCatching {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val iso = (tm.simCountryIso ?: tm.networkCountryIso)?.uppercase()
        val country = when (iso) {
            "CN" -> "中国"
            "HK" -> "中国香港"
            "TW" -> "中国台湾"
            "MO" -> "中国澳门"
            "US" -> "美国"
            "JP" -> "日本"
            "KR" -> "韩国"
            "SG" -> "新加坡"
            else -> iso?.let { "其他($it)" } ?: "—"
        }
        country to "—"
    }.getOrDefault("—" to "—")
}

// ---------- IP 归属地（省 / 市） ----------

private const val REGION_PREFS = "login_region"
private const val KEY_PROVINCE = "province"
private const val KEY_CITY = "city"
private const val KEY_TS = "ts"

// 归属地缓存有效期：6 小时。省市变化不频繁，避免每次进页面都发请求。
private const val REGION_TTL_MS = 6 * 60 * 60 * 1000L

private val regionClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

// 读取有效期内的归属地缓存。
private fun cachedRegion(context: Context): Pair<String, String>? {
    val sp = context.getSharedPreferences(REGION_PREFS, Context.MODE_PRIVATE)
    val province = sp.getString(KEY_PROVINCE, null) ?: return null
    val city = sp.getString(KEY_CITY, null) ?: return null
    if (province.isBlank()) return null
    if (System.currentTimeMillis() - sp.getLong(KEY_TS, 0L) > REGION_TTL_MS) return null
    return province to city
}

private fun saveRegion(context: Context, province: String, city: String) {
    context.getSharedPreferences(REGION_PREFS, Context.MODE_PRIVATE).edit()
        .putString(KEY_PROVINCE, province)
        .putString(KEY_CITY, city)
        .putLong(KEY_TS, System.currentTimeMillis())
        .apply()
}

// 按出口 IP 查询归属地，返回「省 to 市」。
// 接口返回纯文本，形如：「当前 IP：1.2.3.4  来自于：中国 广东 深圳  电信」。
// 直辖市（如「中国 北京 北京」）省市同名，调用方去重即可。
private fun fetchRegionByIp(): Pair<String, String>? = runCatching {
    val req = Request.Builder()
        .url("https://myip.ipip.net")
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 13)")
        .build()
    val text = regionClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@runCatching null
        resp.body?.string().orEmpty()
    }
    val tail = text.substringAfter("来自于：", "").trim()
    if (tail.isEmpty()) return@runCatching null
    val parts = tail.split(Regex("\\s+")).filter { it.isNotBlank() }
    // parts: [国家, 省, 市, (运营商)]；只有国家时省市都退回国家
    val province = parts.getOrNull(1) ?: parts.getOrNull(0) ?: return@runCatching null
    val city = parts.getOrNull(2) ?: province
    province to city
}.getOrNull()

// 后台刷新归属地并重建设备列表；网络失败时沿用缓存。
suspend fun refreshLoginDevices(context: Context): LoginDeviceSummary =
    withContext(Dispatchers.IO) {
        fetchRegionByIp()?.let { (province, city) -> saveRegion(context, province, city) }
        getLoginDevices(context)
    }

// 把英文型号首字母大写，并把后缀「pro」规范为「Pro」（如「ace5pro」→「Ace5Pro」）。
private fun capitalizeModelFirst(raw: String): String =
    raw.replaceFirstChar { if (it.isLetter()) it.uppercase() else it.toString() }
        .replace("pro", "Pro")

// 由本机 [Build] 信息构造「当前设备」记录（一定在线、标记 isCurrent）。
fun buildCurrentDevice(context: Context): LoginDevice {
    val brand = friendlyBrand(Build.MANUFACTURER)
    val model = capitalizeModelFirst(friendlyModel(Build.MODEL, Build.MANUFACTURER))
    val (province, city) = resolveRegion(context)
    return LoginDevice(
        id = "current",
        brand = brand,
        model = model,
        displayName = "$brand$model",
        province = province,
        city = city,
        online = true,
        isCurrent = true,
        lastActive = "刚刚"
    )
}

// 获取登录设备列表。
//
// TODO: 接入后端「我的设备」接口，用后端返回的设备记录（含真实省 / 市、
// 在线状态、最近活跃时间）替换或合并本记录。当前离线只能拿到本机信息，
// 因此列表仅包含当前这一台设备。
fun getLoginDevices(context: Context): LoginDeviceSummary {
    val devices = listOf(buildCurrentDevice(context))
    return LoginDeviceSummary(total = devices.size, devices = devices)
}
