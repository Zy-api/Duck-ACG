package com.duck.acg.data.kazumi

/**
 * 播放会话：跨页面传递「正在播哪部剧 / 用哪条线路」的中间态。
 *
 * 路由约定：
 * - 普通动漫（Kazumi 规则）：ruleName = "ZEY4K" / "ZEY" / ...（KazumiRule.name）
 * - dongpian13 电影/电视剧：ruleName = "DONGPIAN:<lineLabel>"
 *   例：ruleName = "DONGPIAN:1080P-官方S"
 *   此时 query 存 variantId（用于取集数），不是剧名。
 */
object AnimePlaySession {
    var title: String = ""
    var cover: String = ""
    var query: String = ""
    var startUrl: String = ""
    var ruleName: String = ""

    /**
     * dongpian 路由的片类型（movie / series / anime），排行榜等入口传入。
     * 【fix228】只有 dongpian 动漫才在播放页显示 ZEY4K/ZEY4K2 切换 ——
     * 用户澄清：电影/电视剧不要加 Kazumi 规则，只加在动漫上。
     */
    var dongpianKind: String = ""

    /** 是否走 dongpian 路由（电影/电视剧）。 */
    val isDongpian: Boolean get() = ruleName.startsWith("DONGPIAN:")

    /** dongpian 路由且片类型是动漫（允许切 ZEY4K/ZEY4K2）。 */
    val isDongpianAnime: Boolean
        get() = isDongpian && dongpianKind == "anime"

    /** dongpian 路由下的目标线路 label（如 "1080P-官方S"）；非 dongpian 时为空。 */
    val dongpianLine: String
        get() = if (isDongpian) ruleName.removePrefix("DONGPIAN:").trim() else ""

    fun open(
        title: String,
        cover: String = "",
        query: String = title,
        startUrl: String = "",
        ruleName: String = "",
        kind: String = ""
    ) {
        this.title = title
        this.cover = cover
        this.query = query.ifBlank { title }
        this.startUrl = startUrl
        this.ruleName = ruleName
        this.dongpianKind = kind
        // 普通动漫才走 Kazumi 预加载；dongpian 用自己的引擎，预加载无效。
        if (!isDongpian) {
            KazumiEngine.preloadChapters(this.query)
        }
    }
}
