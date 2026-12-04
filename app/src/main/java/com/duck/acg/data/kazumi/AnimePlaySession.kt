package com.duck.acg.data.kazumi

import com.duck.acg.data.dongpian.DongpianCard

// 播放会话：跨页面传递「正在播哪部剧 / 用哪条线路」的中间态。
//
// 路由约定：
// - 普通动漫（Kazumi 规则）：ruleName = "ZEY4K" / "ZEY" / ...（KazumiRule.name）
// - dongpian13 电影/电视剧：ruleName = "DONGPIAN:<lineLabel>"
// 例：ruleName = "DONGPIAN:1080P-官方S"
// 此时 query 存 variantId（用于取集数），不是剧名。
object AnimePlaySession {
    var title: String = ""
    var cover: String = ""
    var query: String = ""
    var startUrl: String = ""
    var ruleName: String = ""

    // 详情展示用元数据（由入口在 open 时带入；动漫侧暂无数据源时为空字符串）。
    // 热度 hot / 评分 rating / 年份 year / 类型 genre。
    var year: String = ""
    var genre: String = ""
    var rating: String = ""
    var hot: String = ""
    var area: String = ""

    // dongpian 路由的片类型（movie / series / anime），排行榜等入口传入。
    // 只有 dongpian 动漫才在播放页显示 ZEY4K/ZEY4K2 切换 ——
    // 用户澄清：电影/电视剧不要加 Kazumi 规则，只加在动漫上。
    var dongpianKind: String = ""

    // 是否走 dongpian 路由（电影/电视剧）。
    val isDongpian: Boolean get() = ruleName.startsWith("DONGPIAN:")

    // dongpian 路由且片类型是动漫（允许切 ZEY4K/ZEY4K2）。
    val isDongpianAnime: Boolean
        get() = isDongpian && dongpianKind == "anime"

    // 动漫电影 / 剧场版：片库虽标成 movie，但本质是动画剧场版。
    // 用标题「剧场版」关键词通用识别，不针对单片写死。这类片要跟动漫一样
    // 走 ZEY4K/ZEY4K2/官方A-C 那套 Kazumi 源，而不是只走单条 dongpian 官方线。
    val isTheaterAnime: Boolean
        get() = title.contains("剧场版")

    // dongpian 路由下的目标线路 label（如 "1080P-官方S"）；非 dongpian 时为空。
    val dongpianLine: String
        get() = if (isDongpian) ruleName.removePrefix("DONGPIAN:").trim() else ""

    fun open(
        title: String,
        cover: String = "",
        query: String = title,
        startUrl: String = "",
        ruleName: String = "",
        kind: String = "",
        year: String = "",
        genre: String = "",
        rating: String = "",
        hot: String = "",
        area: String = ""
    ) {
        this.title = title
        this.cover = cover
        this.query = query.ifBlank { title }
        this.startUrl = startUrl
        this.ruleName = ruleName
        this.dongpianKind = kind
        this.year = year
        this.genre = genre
        this.rating = rating
        this.hot = hot
        this.area = area
        // 详情元数据·零延迟补齐入口没带（收藏/追番/继续观看只存了片名和封面）
        // 时，直接从内存里已经拉好的 dongpian 目录同步取一次 —— 播放页第一帧
        // 就能显示热度/地区/年份/题材，不用等网络。
        fillMetaFromMemory()
        // 普通动漫才走 Kazumi 预加载；dongpian 用自己的引擎，预加载无效。
        if (!isDongpian) {
            KazumiEngine.preloadChapters(this.query)
        }
    }

    // 元数据是否已齐（四个展示字段都有值）。
    val metaComplete: Boolean
        get() = hot.isNotBlank() && area.isNotBlank() &&
            year.isNotBlank() && genre.isNotBlank()

    // 从内存目录同步补齐元数据（不发网络请求）。返回补完后是否齐全。
    // 播放页进入时先调它 —— 目录已预拉的情况下第一帧就有数据。
    fun fillMetaFromMemory(): Boolean {
        if (metaComplete) return true
        val c = lookupMeta(title) ?: return false
        if (hot.isBlank()) hot = c.hits
        if (area.isBlank()) area = c.area
        if (year.isBlank()) year = c.year
        if (genre.isBlank()) genre = c.genre
        if (rating.isBlank()) rating = c.score
        return metaComplete
    }

    // 从内存目录按片名找元数据卡片；找不到返回 null（同步、不发请求）。
    private fun lookupMeta(title: String): DongpianCard? {
        val pool = BrowseSession.animeCatalog + BrowseSession.seriesCatalog +
            BrowseSession.movieCatalog + BrowseSession.dpResolved.values
        if (pool.isEmpty()) return null
        val key = normTitle(title)
        return pool.firstOrNull { it.title == title }
            ?: pool.firstOrNull { normTitle(it.title) == key }
            ?: pool.firstOrNull {
                val a = normTitle(it.title)
                (a.contains(key) || key.contains(a)) &&
                    kotlin.math.abs(a.length - key.length) <= 4
            }
    }

    // 片名归一化：去空白与标点，便于「仙逆」与「仙逆·第2季」这类近似匹配。
    private fun normTitle(s: String): String =
        s.replace(Regex("[\\s·・:：()（）\\[\\]【】\\-—!！?？,，.。\"'《》<>]"), "").lowercase()

    // 评论分桶键：尽量跨入口稳定，保证同一部作品从不同页面（推荐/排行榜/
    // 搜索/收藏）进来，评论能互相看到。
    // - dongpian 路由：用稳定的 variantId（open 时写入的 query）作键，不受展示片名影响；
    // - 其余（普通动漫等）：用归一化片名（去标点/空白/大小写），避免「火影忍者」与
    // 「火影忍者 (NARUTO)」这类格式差异导致键对不上、互相看不到评论。
    val commentKey: String
        get() = if (isDongpian && query.isNotBlank()) query
                else normTitle(title).ifBlank { title }
}
