package com.duck.acg.data.dongpian

import com.duck.acg.data.kazumi.PlayEpisode
import com.duck.acg.data.kazumi.PlayRoad
import kotlinx.serialization.Serializable

// souju6（搜剧AI）目录/搜索卡片（电影、电视剧、动漫）。
@Serializable
data class DongpianCard(
    val id: String,              // variantId，用于取集数
    val title: String,
    val poster: String = "",     // 竖版封面 poster_url
    val backdrop: String = "",   // 横版海报 backdrop_url / carousel_url
    val year: String = "",
    val remarks: String = "",    // "更新至第13集" / "高清"
    val kind: String = "",       // movie / series / anime
    // 详情元数据（souju6 catalog 返回就带上；不同源字段名不同，见 DongpianEngine.browse 的 pick）
    val area: String = "",       // 地区（中国大陆…）
    val genre: String = "",      // 类型（搞笑,战斗…）
    val score: String = "",      // 评分
    val hits: String = "",       // 热度
    val director: String = ""    // 导演（directors 数组取第一个，热搜榜信息行用）
)

// 题材清洗：接口 genres 常混着「动漫 / 国产动漫 / 国创(B站)」这类泛化标签，
// 等于没信息。只保留真正的题材（玄幻 / 热血 / 武侠…），最多 3 个，用「/」连接。
// 播放页（dongpian 与 Nivii 两路数据）共用。
fun cleanGenreTags(raw: String): String {
    if (raw.isBlank()) return ""
    val generic = setOf(
        "动漫", "国产动漫", "国创(B站)", "国创", "动画", "动画片", "番剧",
        "电视剧", "电影", "影片", "影视", "综艺", "连续剧"
    )
    return raw.split(",", "，", "/", "、")
        .map { it.trim() }
        .filter { it.isNotBlank() && it !in generic }
        .distinct()
        .take(3)
        .joinToString(" / ")
}

// souju6 集数（每集带 token，用于 resolve 拿播放线路）。
data class DongpianEpisode(
    val number: Int,
    val name: String,            // "第1集"
    val token: String             // episodeToken，传给 resolve
)

// souju6 播放线路（来自 resolve 的 line_options）。
//
// 两种形态（新增 direct）：
// - 官方系线路：url 是 `resolve://av_xxx` 形式的 ticket（[ticket] 非空，
// 为空），选中后调 resolveLine(ticket) 才能拿到真实直链；
// - 采集源线路（西瓜/红牛…）：url 是直接可播的 m3u8（[direct] 非空）。
// 按用户要求已从线路开关与兜底解析中整体移除（广告重灾区），
// 本字段仅为兼容 resolveLines 的完整解析保留。
data class DongpianLine(
    val label: String,            // "1080P-官方S · 普通话"
    val providerId: String,       // bytevod-lv3 / bytedance 等
    val ticket: String,           // 去掉 "resolve://" 前缀后的 ticket（官方线路）
    val direct: String = ""       // 直链 m3u8（采集源线路，duck.8 起不再对外提供）
)

// 目标线路（官方系，按 2026-10-08 实测速度重排）。
//
// 用户指定播放源顺序：官方S（第一）> 官方Z（第二）> 官方B（第三），
// 之后才是官方D / 官方R / 海外C / 4K海外C。这里的顺序同时决定：
// - 播放源 chip 的排列顺序
// - 默认选中哪一条（第 0 条 = 官方S）
//
// 实测 2MB 采样速度：官方S 13.2MB/s（字节 tos，最快最稳）> 官方Z 4.9~？
// > 官方D 6.9 > 官方B 5.7（但按片分配 CDN，部分片分到华为云节点慢/曾 403，
// 见 AnimePlayScreen duck.7 注释）。官方R / 海外C 为 souju6 自有 m3u8，
// 实测 0 广告断点。全部官方线均无广告（直链插不了，自有 m3u8 实测干净）。
//
// 默认线路由官方B 换为官方S（最快、节点稳），官方B 降级排第四。
val TARGET_LINES = listOf(
    "1080P-官方S",
    "1080P-官方Z",
    "高清-官方B",
    "1080P-官方D",
    "1080P-官方R",
    "海外-官方C",
    "4K海外-官方C"
)

// 线路显示名（用户要求重命名）：
// 1080P-官方S → 官方-A
// 1080P-官方Z → 官方-B
// 高清-官方B  → 官方-C
// 1080P-官方D → 官方-D
// 1080P-官方R → 官方-E
// 海外-官方C  → 官方-F
// 4K海外-官方C → 官方-G
// 「· 普通话 / 英语 / 韩语」等语言后缀原样保留在后面，方便区分配音版本。
//
// 只改显示：内部仍然用原始 label 去 resolve，ticket 匹配、缓存 key、
// 会话里存的 ruleName 全部不受影响。
private val LINE_DISPLAY_NAMES = linkedMapOf(
    "1080P-官方S" to "官方-A",
    "1080P-官方Z" to "官方-B",
    "高清-官方B" to "官方-C",
    "1080P-官方D" to "官方-D",
    "1080P-官方R" to "官方-E",
    "海外-官方C" to "官方-F",
    "4K海外-官方C" to "官方-G"
)

// 把 souju6 的原始线路 label 换成界面显示名（未登记的原样返回）。
fun lineDisplayName(raw: String): String {
    // label 形如 "1080P-官方S · 普通话"：拆成基础名 + 语言后缀
    val sep = raw.indexOf(" · ")
    val base = if (sep >= 0) raw.substring(0, sep) else raw
    val lang = if (sep >= 0) raw.substring(sep) else ""
    val pretty = LINE_DISPLAY_NAMES[base] ?: base
    return pretty + lang
}

// 显示名 → 原始 label 前缀（用于点 chip 后回写会话/找 roads）。
fun lineRawBase(display: String): String {
    val sep = display.indexOf(" · ")
    val base = if (sep >= 0) display.substring(0, sep) else display
    return LINE_DISPLAY_NAMES.entries.firstOrNull { it.value == base }?.key ?: base
}

// 默认线路（搜电影/电视剧时首选）。其它线路作为备选列在「线路」开关里。
const val DEFAULT_LINE = "1080P-官方S"

// 同一条官方线的多语言变体排序：裸 label（原声/主版本）> 英语 > 粤语 > 其它（普通话在后）。
private fun langRank(label: String): Int = when {
    !label.contains("·") -> 0
    label.contains("英语") -> 1
    label.contains("粤语") -> 2
    else -> 3
}

// 把 souju6 的集数 + 实际线路转成 PlayRoad 列表（与现有播放页 UI 兼容）。
//
// - 每条线路 = 一条 PlayRoad（name = 线路完整 label，含语言后缀）
// - 每集 = PlayEpisode，url 存的是 episodeToken（不是直链）
// - 播放页选中后由 DongpianEngine.resolvePlayUrl(token, lineLabel) 拿真实地址
//
// 三处行为变更（用户要求）：
// 1. 只保留官方线路——采集源（西瓜/红牛…）广告重灾区，整体移除出线路开关；
// 官方线全缺时返回空列表（播不了就明说，不再拿广告源兜底）。
// 2. 语言变体独立成路——「1080P-官方Z · 英语」与「1080P-官方Z · 普通话」
// 是两条线路，完整展示。修复《复仇者联盟4》点线路自动匹配到配音版的问题：
// 旧逻辑前缀合并语言、按接口顺序取到普通话；现在语言透明、同线路内
// 裸 label（原声）> 英语 > 粤语 > 普通话。
// 3. 排序按 [TARGET_LINES]（速度优先）× 语言 rank。
fun buildDongpianRoads(
    episodes: List<DongpianEpisode>,
    availableLabels: List<String> = emptyList()
): List<PlayRoad> {
    if (episodes.isEmpty()) return emptyList()
    val official = availableLabels.filter { it.contains("官方") }
    val labels = if (official.isEmpty()) {
        // 探测失败（没拿到线路列表）→ 按目标表给官方基础名，播放时现探现解析
        TARGET_LINES
    } else {
        official.sortedWith(
            compareBy(
                { lab: String ->
                    val idx = TARGET_LINES.indexOfFirst { base -> lab.startsWith(base) }
                    if (idx >= 0) idx else 99
                },
                { lab: String -> langRank(lab) }
            )
        )
    }
    return labels.map { lineLabel ->
        PlayRoad(
            // name 用显示名（官方-A/B/C…），点 chip 后由
            // lineRawBase() 反查回原始 label 再去 resolve。
            name = lineDisplayName(lineLabel),
            episodes = episodes.map { ep ->
                PlayEpisode(name = ep.name, url = ep.token)
            }
        )
    }
}
