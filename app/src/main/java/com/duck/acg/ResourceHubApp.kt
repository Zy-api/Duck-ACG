package com.duck.acg

import android.app.Application
import coil.Coil
import coil.ImageLoader
import com.duck.acg.data.AnimeUpdateWorker
import com.duck.acg.data.MovieCatalogPrefetcher
import com.duck.acg.data.dongpian.DongpianPrefetcher
import com.duck.acg.data.kazumi.KazumiEngine
import okhttp3.OkHttpClient

class ResourceHubApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 运行日志：先初始化，后面的引擎日志才写得进去。
        com.duck.acg.data.AppLog.init(this)
        // 激励视频体验时长：先于一切会员判断初始化全局上下文，
        // MemberShip.isActive() 需要无参读取体验时长状态。
        com.duck.acg.data.AdReward.init(this)
        // 传入 Application Context（供引擎的 WebView 兜底通道使用），
        // 影视封面磁盘缓存落在 filesDir/kazumi_covers.json：打开 App 即恢复，首屏直接有图
        KazumiEngine.init(this)

        // souju6 匿名会话：恢复磁盘 Cookie（一年有效）+ 后台预热，
        // 官方线路 resolve-line 必需，提前拿好首次播放免等一趟握手。
        com.duck.acg.data.dongpian.DongpianEngine.init(this)

        // 启动即预热 DNS（dmbus / dongpian 等关键域名）。
        // DoH 首查 ≈ 数百毫秒且是阻塞式的，提前解析可让首屏目录请求
        // 直接进入 TCP 连接阶段，明显缩短"点进去先转圈"的等待。
        KazumiEngine.warmUpDns()

        // 追番更新的后台周期检查（每 6 小时）。放在 Application.onCreate 而不是
        // Activity：进程只要被系统拉起来就会注册，不依赖用户进到主界面。
        // 用 KEEP 策略，重复调用是幂等的，不会重置周期。
        // 开关关闭时的取消在 AppViewModel.setAnimeUpdateNotify 里做。
        AnimeUpdateWorker.schedule(this)

        // 打开 app 即后台把「电影/电视剧」整个目录的剧集全部拉好。
        //
        // 内部逻辑：翻完 movie/series 所有分页拿到全部 variantId，再用 3 路并发
        // 逐个拉集数（详见 DongpianPrefetcher 的注释）。整个过程在独立 IO
        // 作用域里跑，不阻塞启动、不随界面销毁；播放页命中缓存即秒出剧集。
        //
        // 幂等：重复调用只有第一次真正执行，切 Tab / 重建 Activity 不会重复翻页。
        DongpianPrefetcher.prefetchAll()

        // 启动即预拉「动漫 / 电影 / 电视剧」三个页签的目录 + 封面，
        // 并预载番剧主页目录。这样用户第一次点这些 Tab 时内容是现成的，不用再等加载。
        //
        // 放在独立 IO 作用域里跑，不阻塞启动；结果写进 BrowseSession（会话级），
        // MovieScreen 首次进入时直接命中。
        MovieCatalogPrefetcher.prefetchAll()

        // 启动即预拉排行榜三个分段（动漫 / 电影 / 电视剧）。
        //
        // 修复用户报的「打开软件排行榜一部剧也没有，切到电影再点回动漫才有」：
        // 榜单以前是进页面才开始拉，且缓存容器不是 Compose 状态 → 网络回来后
        // 界面不重组。现在启动就并发拉好，进页面直接命中。
        com.duck.acg.ui.screens.warmUpRanking()

        val ok = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val original = chain.request()
                val url = original.url
                val builder = original.newBuilder()
                    .header("User-Agent", KazumiEngine.UA)
                // 给所有封面请求带上「同源 Referer」：
                // 多数 CDN 只校验 Referer 域名是否与自身匹配，用图片 URL 自身 origin 最通用。
                val origin = runCatching { "${url.scheme}://${url.host}/" }.getOrDefault("")
                if (origin.isNotBlank()) {
                    builder.header("Referer", origin)
                }
                chain.proceed(builder.build())
            }
            .build()
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .okHttpClient(ok)
                // 流畅度优化：关闭全局 crossfade。滑动列表时每张新进入视口的封面
                // 都会跑一次逐帧 alpha 淡入动画（Coil 用 Animatable 驱动、每帧重绘），
                // 一屏几十张图同时淡入直接吃掉帧预算 → 用户反馈"滑动帧率很低"。
                // 图片未加载时用静态骨架屏占位（见 CoverSkeleton），加载完直接显示，
                // 不再逐帧淡入，滑动立即恢复满帧。
                .crossfade(false)
                .build()
        )
    }
}
