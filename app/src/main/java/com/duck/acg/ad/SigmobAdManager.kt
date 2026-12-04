package com.duck.acg.ad

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.sigmob.windad.OnInitializationListener
import com.sigmob.windad.OnStartListener
import com.sigmob.windad.WindAdError
import com.sigmob.windad.WindAdOptions
import com.sigmob.windad.WindAds
import com.sigmob.windad.rewardVideo.WindRewardAdRequest
import com.sigmob.windad.rewardVideo.WindRewardInfo
import com.sigmob.windad.rewardVideo.WindRewardVideoAd
import com.sigmob.windad.rewardVideo.WindRewardVideoAdListener
import java.util.HashMap

// Sigmob WindAds 激励视频广告管理。
//
// 接入位置：用户首次启动同意隐私政策后由 AppRoot 调用 [initSdk]，
// 初始化成功并 start 后自动预加载一条激励视频。
//
// 使用方（设置页「看视频领会员」）调用 [showReward]：
// - 广告未填充 / 加载失败 → onError 给原因
// - 完整播放（onRewardAdRewarded + isReward）→ onReward 发奖
// - 关闭（onRewardAdClosed）→ onClosed，并自动预加载下一条
//
// 配置说明：
// - APP_ID / PLACEMENT_ID / APP_KEY 均由 Sigmob 后台提供，已全部配置
// - 展示场景 ID：member_reward（看视频领会员体验时长），仅用于后台报表
object SigmobAdManager {

    private const val TAG = "SigmobAd"

    // Sigmob 应用 ID（后台创建应用后获得）
    const val APP_ID = "84817"

    // Sigmob 应用密钥（AppKey），Sigmob 后台「应用管理」获取。
    const val APP_KEY = "d9ed3e88f874b519"

    // 激励视频广告位 ID
    const val PLACEMENT_ID = "sp104e7c66b9d4"

    // 展示场景 ID / 描述（仅用于后台报表，可自定义）
    private const val SCENE_ID = "member_reward"
    private const val SCENE_DESC = "看视频领会员体验时长"

    // SDK 初始化并 start 成功（可以加载/展示广告）
    @Volatile
    var sdkReady: Boolean = false
        private set

    // 是否已有可展示的激励视频（加载成功且未展示/未销毁）
    @Volatile
    private var rewardReady: Boolean = false

    // 是否正在加载中（避免重复 loadAd）
    @Volatile
    private var loading: Boolean = false

    private val main = Handler(Looper.getMainLooper())

    // 应用上下文（init 时保存，供关闭后自动预加载使用）
    @Volatile
    private var appCtx: Context? = null

    @Volatile
    private var rewardAd: WindRewardVideoAd? = null

    // 用户本次点击「看视频」后的回调（仅一次展示生命周期内有效）
    private var pendingReward: (() -> Unit)? = null
    private var pendingClosed: (() -> Unit)? = null
    private var pendingError: ((String) -> Unit)? = null

    // 展示意图暂存：用户点「看视频」时广告还没缓存好 → 先加载，
    // 加载成功后用这个 Activity 自动接上展示（用户无感知）。
    // 关闭/失败/发奖后立即清空，不长期持有 Activity。
    private var pendingActivity: Activity? = null

    // 初始化广告 SDK。必须在用户同意隐私政策后调用（合规红线）。
    // 重复调用安全（内部按 sdkReady 去重）。
    fun initSdk(ctx: Context) {
        if (sdkReady) return
        val app = ctx.applicationContext
        appCtx = app
        runCatching {
            WindAds.sharedAds().setDebugEnable(false)
            val options = WindAdOptions(APP_ID, APP_KEY)
            WindAds.sharedAds().init(app, options, object : OnInitializationListener {
                override fun onInitializationSuccess() {
                    Log.i(TAG, "init success")
                    startSdk(app)
                }

                override fun onInitializationFail(error: String?) {
                    Log.w(TAG, "init fail: $error")
                }
            })
        }.onFailure { Log.w(TAG, "init exception: ${it.message}") }
    }

    private fun startSdk(app: Context) {
        runCatching {
            WindAds.sharedAds().start(object : OnStartListener {
                override fun onStartSuccess() {
                    Log.i(TAG, "start success")
                    sdkReady = true
                    preloadReward(app)
                }

                override fun onStartFail(error: String?) {
                    Log.w(TAG, "start fail: $error")
                }
            })
        }.onFailure { Log.w(TAG, "start exception: ${it.message}") }
    }

    // 预加载一条激励视频（无广告可加载时静默失败，下次展示前会重试）
    @Synchronized
    fun preloadReward(ctx: Context) {
        if (!sdkReady || loading || rewardReady) return
        val app = ctx.applicationContext
        loading = true
        runCatching {
            // 旧对象先销毁，避免回调串味
            runCatching { rewardAd?.destroy() }
            val request = WindRewardAdRequest(PLACEMENT_ID, null, null)
            rewardAd = WindRewardVideoAd(request).also { ad ->
                ad.setWindRewardVideoAdListener(listener)
                ad.loadAd()
            }
        }.onFailure {
            loading = false
            Log.w(TAG, "preload exception: ${it.message}")
        }
    }

    private val listener = object : WindRewardVideoAdListener {
        override fun onRewardAdLoadSuccess(placementId: String?) {
            main.post {
                loading = false
                rewardReady = true
                Log.i(TAG, "reward load success: $placementId")
                // 用户正在等待展示（点击时还没缓存好）→ 加载完成自动接上
                val act = pendingActivity
                if (act != null && pendingError != null && !act.isDestroyed && !act.isFinishing) {
                    doShow(act)
                }
            }
        }

        override fun onRewardAdPreLoadSuccess(placementId: String?) = Unit
        override fun onRewardAdPreLoadFail(placementId: String?) = Unit

        override fun onRewardAdPlayStart(placementId: String?) = Unit

        override fun onRewardAdPlayEnd(placementId: String?) = Unit

        override fun onRewardAdClicked(placementId: String?) = Unit

        override fun onRewardAdRewarded(info: WindRewardInfo?, placementId: String?) {
            main.post {
                Log.i(TAG, "rewarded: ${info?.isReward()} $placementId")
                if (info?.isReward() == true) {
                    pendingReward?.invoke()
                }
            }
        }

        override fun onRewardAdClosed(placementId: String?) {
            main.post {
                Log.i(TAG, "reward closed: $placementId")
                val cb = pendingClosed
                clearPending()
                // 关闭后预加载下一条，下次领取无需等待
                rewardReady = false
                cb?.invoke()
                appCtx?.let { preloadReward(it) }
            }
        }

        override fun onRewardAdLoadError(error: WindAdError?, placementId: String?) {
            main.post {
                loading = false
                rewardReady = false
                Log.w(TAG, "load error: ${error?.message} $placementId")
                // 展示阶段才报错给用户（预加载失败静默）
                if (pendingError != null) {
                    val cb = pendingError
                    clearPending()
                    cb?.invoke("广告加载失败，请稍后重试")
                }
            }
        }

        override fun onRewardAdPlayError(error: WindAdError?, placementId: String?) {
            main.post {
                loading = false
                rewardReady = false
                Log.w(TAG, "play error: ${error?.message} $placementId")
                val cb = pendingError
                clearPending()
                cb?.invoke("广告播放失败，请稍后重试")
            }
        }
    }

    // 展示激励视频。
    //
    // @param activity 当前 Activity（SDK 内部需要前台页面承载视频）
    // @param onReward 完整播放获得奖励时回调（主线程）
    // @param onClosed 广告关闭时回调（主线程，无论是否看完）
    // @param onError  无法展示/加载/播放失败时回调（主线程），参数为可展示给用户的原因
    @Synchronized
    fun showReward(
        activity: Activity,
        onReward: () -> Unit,
        onClosed: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (!sdkReady) {
            onError("广告服务未开启")
            return
        }
        pendingReward = onReward
        pendingClosed = onClosed
        pendingError = onError
        pendingActivity = activity

        val ad = rewardAd
        if (ad == null || !rewardReady) {
            // 还没有缓存好的广告：先加载，onRewardAdLoadSuccess 里自动接上展示；
            // 加载失败会走 onRewardAdLoadError → onError。
            preloadReward(activity)
            return
        }
        doShow(activity)
    }

    // 真正调 SDK 展示（调用方需持有同步锁）
    @Synchronized
    private fun doShow(activity: Activity) {
        val ad = rewardAd
        if (ad == null || !rewardReady) return
        val showOption = HashMap<String, String>().apply {
            put(WindAds.AD_SCENE_ID, SCENE_ID)
            put(WindAds.AD_SCENE_DESC, SCENE_DESC)
        }
        runCatching { ad.show(showOption) }
            .onFailure {
                val cb = pendingError
                clearPending()
                cb?.invoke("广告打开失败，请稍后重试")
            }
    }

    private fun clearPending() {
        pendingReward = null
        pendingClosed = null
        pendingError = null
        pendingActivity = null
    }
}
