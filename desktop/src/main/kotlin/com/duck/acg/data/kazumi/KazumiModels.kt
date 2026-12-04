package com.duck.acg.data.kazumi

import kotlinx.serialization.Serializable

data class KazumiRule(
    val name: String,
    val baseUrl: String,
    val searchUrl: String,
    val searchList: String,
    val searchName: String,
    val searchResult: String,
    val chapterRoads: String,
    val chapterResult: String,
    /**
     * maccms（苹果CMS）采集接口地址，非空即走「接口模式」：
     * `search` / `chapters` 直接解析 JSON，不再抓 HTML。
     * 集地址本身就是直链 m3u8，播放时无需 WebView 嗅探。
     */
    val apiUrl: String = "",
    /** 接口模式下取片源的挂载点（vod_play_from），空则取第一个线路。 */
    val apiFlag: String = "",
    /**
     * 判定"这个集数页里直接写着播放直链"的页面片段（子串匹配，命中即走服务端解析）。
     *
     * 背景：站点规则（非接口模式）点集数后要靠 WebView 嗅探真实 m3u8。而嗅探
     * 用的 WebView 走的是系统 DNS —— 在用户网络下 baimaodm 被运营商污染，
     * 播放页根本加载不出来，界面就一直卡在「正在解析播放地址…」最后报
     * 「没抓到播放地址」。
     *
     * 这类站点的播放页其实把 m3u8 明文写在了 HTML 里（player_aaaa 配置或
     * `player.m3u8` 变量），所以完全可以绕开 WebView：用 OkHttp（已挂 DoH
     * 加密 DNS）拉页面源码，正则抠出直链直接喂播放器。
     */
    val directMark: String = "",
    /**
     * Nivii 云端爬虫源 key（如 "jiong"、"shizijs"）。
     * 非空即走 Nivii 模式：search/chapters 通过 WebSocket 调云端爬虫，
     * 播放时再调 play 拿直链。无需 XPath 规则。
     */
    val sourceKey: String = "",
    /**
     * dongpian13 线路名（如 "1080P-官方Z"）。非空即走 dongpian 模式：
     * 搜索/集数/解析全部由 [com.duck.acg.data.dongpian.DongpianEngine]
     * 处理，本规则只承载「用哪条线路」这一个信息。
     *
     * 【fix87】用户要求把 dongpian 的三条线路（1080P-官方Z / 1080P-官方S /
     * 高清-官方B）作为可选播放源加进动漫的规则列表，位置在 ZEY4K2 之后。
     * 这三条与 ZEY4K/ZEY4K2 并列展示，点了就用 dongpian 引擎搜片播放。
     */
    val dongpianLine: String = ""
) {
    /** 是否走 maccms 接口模式。 */
    val isApi: Boolean get() = apiUrl.isNotBlank()

    /** 是否走 Nivii 云端爬虫模式。 */
    val isNivii: Boolean get() = sourceKey.isNotBlank()

    /** 是否走 dongpian13 模式。 */
    val isDongpian: Boolean get() = dongpianLine.isNotBlank()
}

// 【fix147】加 @Serializable：目录现在会落盘缓存（kazumi_catalog.json），
// 让冷启动首屏直接命中上次成功的结果，不必干等网络。
@Serializable
data class AnimeCard(
    val title: String,
    val cover: String,
    val weekday: String = "",
    val airDate: String = "",
    val banner: String = ""
)

data class SearchHit(
    val rule: String,
    val title: String,
    val url: String,
    val cover: String = ""
)

@kotlinx.serialization.Serializable
data class PlayRoad(
    val name: String,
    val episodes: List<PlayEpisode>
)

@kotlinx.serialization.Serializable
data class PlayEpisode(
    val name: String,
    val url: String
)

object KazumiRules {
    // 【已移除】「最大」「魔都」两条 maccms 接口规则。
    // 移除原因：
    //   1) 魔都（caiji.moduapi.cc）虽然实测分片解码确为真 1920x1080，
    //      但在用户网络下 OkHttp 与 WebView 两条通道均被 RST
    //      （SocketException: Connection reset），完全不可用。
    //   2) 最大的分片实际多为 1920x816 / 1280x536 等裁切版，并非真 1080p，
    //      且分片 CDN 走 qwe132456.cc（18 个 IP 质量参差），常卡在加载中。
    // 结论：免费 maccms 采集源中未找到「可稳定访问 且 真 1080p」的源，
    // 故一并删除，只保留原有 4 条站点规则。
    val all: List<KazumiRule> = listOf(
        // 【Nivii 云端爬虫源】无需 XPath 规则，search/chapters/play 全部走
        // WebSocket 调云端爬虫服务器。sourceKey 对应云端部署的爬虫实例。
        // 播放地址在点击集数时才调 play 拿直链（蓝光/4K）。
        KazumiRule(
            name = "ZEY4K",
            baseUrl = "",
            searchUrl = "",
            searchList = "",
            searchName = "",
            searchResult = "",
            chapterRoads = "",
            chapterResult = "",
            sourceKey = "jiong"
        ),
        KazumiRule(
            name = "ZEY4K2",
            baseUrl = "",
            searchUrl = "",
            searchList = "",
            searchName = "",
            searchResult = "",
            chapterRoads = "",
            chapterResult = "",
            sourceKey = "shizijs"
        ),
        // 【fix87】官方系线路作为播放源排在 ZEY4K2 之后。
        // 走 DongpianEngine（搜索 → 集数 → resolve-line），name 直接显示线路名，
        // dongpianLine 告诉引擎用哪条线。三条都指向同一份 souju6 片库，
        // 区别只是解析时选用的线路，所以搜到的片单相同、可播线路不同。
        KazumiRule(
            name = "官方-A",
            baseUrl = "",
            searchUrl = "",
            searchList = "",
            searchName = "",
            searchResult = "",
            chapterRoads = "",
            chapterResult = "",
            dongpianLine = "1080P-官方S"
        ),
        KazumiRule(
            name = "官方-B",
            baseUrl = "",
            searchUrl = "",
            searchList = "",
            searchName = "",
            searchResult = "",
            chapterRoads = "",
            chapterResult = "",
            dongpianLine = "1080P-官方Z"
        ),
        KazumiRule(
            name = "官方-C",
            baseUrl = "",
            searchUrl = "",
            searchList = "",
            searchName = "",
            searchResult = "",
            chapterRoads = "",
            chapterResult = "",
            dongpianLine = "高清-官方B"
        ),
        KazumiRule(
            name = "ZEY",
            baseUrl = "https://dmbus.cc/",
            searchUrl = "https://dmbus.cc/s----------.html?wd=@keyword",
            searchList = "//ul[contains(@class,'v_list')]/li",
            searchName = "//a[contains(@class,'title')]",
            searchResult = "//a[contains(@class,'title')]",
            chapterRoads = "//ul[contains(@class,'play_list')]",
            chapterResult = "//li/a"
        ),
        KazumiRule(
            name = "ZEY2",
            baseUrl = "https://www.dcc3.com",
            searchUrl = "https://www.dcc3.com/search/?wd=@keyword",
            searchList = "//div[contains(@class, 'search')]/ul/li",
            searchName = "//h3/a",
            searchResult = "//h3/a",
            chapterRoads = "//div[@class='playlist']/div[@class='row']/ul",
            chapterResult = "//li/a"
        ),
        // 【规则来源】以下 XPath 全部取自官方 Kazumi 分享链接（kazumi:// 编码），
        // 与官方 App 完全一致。
        KazumiRule(
            name = "ZEY3",
            baseUrl = "https://www.baimaodm.com/",
            searchUrl = "https://www.baimaodm.com/s_all?ex=1&kw=@keyword",
            searchList = "//div[4]/div[2]/div[1]/ul/li",
            searchName = "//h2/a",
            searchResult = "//h2/a",
            chapterRoads = "//div[2]/div[2]/div[8]/div/div/ul",
            chapterResult = "//li/a"
            // 注：baimao 的播放直链是页面 JS 跑完 playinfo 接口后注入到
            // iframe[src]?...url=<m3u8> 的，HTML 源码里查无直链 —— 不能标
            // directMark（标了只会白抓一遍页面源码）。它的取址靠
            // resolveFinalUrl（DoH 走完 301）+ WebView 渲染 + DOM 抠取。
        )
    )
}
