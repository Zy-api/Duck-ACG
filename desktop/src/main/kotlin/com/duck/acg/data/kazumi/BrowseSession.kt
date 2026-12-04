package com.duck.acg.data.kazumi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.duck.acg.data.dongpian.DongpianCard

/**
 * 首页浏览会话：跨页面保留「用户刚才在首页看的是哪个分类、搜了什么」。
 *
 * 【fix86 返回错页修复】
 * 导航用的是 AnimatedContent(targetState = nav.current)：push 到播放页时
 * `Screen.Main` 分支会被移出组合、整棵内容树销毁，MovieScreen 内部所有
 * `remember` 状态（分类 Tab、搜索词、搜索结果）随之丢失。从播放页返回时
 * 重建 → 分类 Tab 回到默认「推荐」、搜索页变回目录页，用户看到的就是
 * 「我明明从电视剧页进去的，退出来怎么在推荐页」。
 *
 * 这里用 object 单例（与 AnimePlaySession 同模式）把这些状态放在组合之外，
 * 页面销毁重建后仍能恢复，返回即可停在原来的分类和搜索结果上。
 *
 * 【为什么不用 rememberSaveable】AnimatedContent 的分支既不在
 * SavedStateRegistry 的保存范围内，也没有稳定的 key，savedState 同样会丢；
 * 单例是这里唯一可靠的做法。
 */
object BrowseSession {

    /** 分类 Tab：0=推荐 1=动漫 2=电影 3=电视剧。 */
    var tab by mutableIntStateOf(0)

    /** 搜索框内容（用户输入但可能还没提交）。 */
    var draft by mutableStateOf("")

    /** 是否处于搜索结果视图（true 时展示 hits / dpHits 而不是目录）。 */
    var inSearch by mutableStateOf(false)

    /** 搜索命中的关键词（用于恢复时判断是否还需要重搜）。 */
    var searchKey by mutableStateOf("")

    // ========================================================================
    // 【fix149】封面/目录缓存提升为会话级
    // ------------------------------------------------------------------------
    // 问题：进播放页时 Screen.Main 整棵组合被销毁，MovieScreen 里那些
    // `remember` 的封面状态（coverOverrides / bannerOverrides / dpResolved /
    // animeCovers / movieCatalog / seriesCatalog）全部清零。退出播放页时页面重建，
    // 首帧没有任何封面来源 → 用户看到「兰香如故 / 我不是大师 / 交锋 的封面
    // 先白一下再出来」。同理，动漫/电影/电视剧目录也要重新加载。
    //
    // 做法：与上面 tab/draft 同模式 —— 沉到组合之外的单例，页面重建后原样还在。
    //
    // 用 mutableStateMapOf / mutableStateListOf 而不是普通 Map：
    // 它们是 Compose 可观察容器，页面重建后读到的是**当前内容**，
    // 不会像普通 Map 那样"值变了但组合不知道"。
    // ========================================================================

    /** 搜索/探活补拉到的竖版封面（title → cover）。 */
    val coverOverrides = mutableStateMapOf<String, String>()

    /** 横版海报（title → banner）。 */
    val bannerOverrides = mutableStateMapOf<String, String>()

    /** dongpian 解析结果（title → DongpianCard），轮播 + 今日推荐共用。 */
    val dpResolved = mutableStateMapOf<String, DongpianCard>()

    /** 动漫 Tab 封面（title → cover）。 */
    val animeCovers = mutableStateMapOf<String, String>()

    /** 已知失效的目录标题（避免反复用坏 URL）。 */
    val badCatalogTitles = mutableStateListOf<String>()

    /** 番剧目录（推荐页）。 */
    var catalog by mutableStateOf<List<AnimeCard>>(emptyList())

    /** dongpian 电影目录。 */
    var movieCatalog by mutableStateOf<List<DongpianCard>>(emptyList())

    /** dongpian 电视剧目录。 */
    var seriesCatalog by mutableStateOf<List<DongpianCard>>(emptyList())

    /** 【fix235】dongpian 动漫热门目录：启动预拉，首页精选封面直接内存匹配，秒出图。 */
    var animeCatalog by mutableStateOf<List<DongpianCard>>(emptyList())

    /** 已加载过的 dongpian 分类（"movie" / "series"），避免重复加载。 */
    val loadedKinds = mutableStateListOf<String>()

    /** 首屏大加载是否已完成（跨页保留，返回时不再重转圈）。 */
    var bootstrapped by mutableStateOf(false)

    /** 【fix237】「继续观看」启动弹窗本次进程是否已弹过（从播放页返回不再重复弹）。 */
    var continuePopupShown by mutableStateOf(false)
}
