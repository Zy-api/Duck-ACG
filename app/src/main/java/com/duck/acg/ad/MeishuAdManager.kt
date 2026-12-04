package com.duck.acg.ad

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import com.meishu.sdk.core.AdSdk
import com.meishu.sdk.core.MSAdConfig
import com.meishu.sdk.core.ad.MsAdSlot
import com.meishu.sdk.core.ad.reward.RewardAdLoadListener
import com.meishu.sdk.core.ad.reward.RewardAdMediaListener
import com.meishu.sdk.core.ad.reward.RewardInteractionListener
import com.meishu.sdk.core.ad.reward.RewardVideoAd
import com.meishu.sdk.core.ad.reward.RewardVideoEventLoader
import com.meishu.sdk.core.ad.splash.ISplashAd
import com.meishu.sdk.core.ad.splash.SplashAdEventLoader
import com.meishu.sdk.core.ad.splash.SplashAdLoadListener
import com.meishu.sdk.core.utils.AdError

// 美数 AdMateM（ms-sdk 3.0.6.13）激励视频广告管理。
//
// 与 [SigmobAdManager] 接口形状保持一致（initSdk / showReward），
// 由调用方决定优先用哪一家、失败时如何回退。
//
// 配置（美数后台「Duck动漫」应用 ID 135141）：
// - 激励视频广告位：1129141（正式位）
// - 开屏广告位：1129139（正式位）
// 正式位不需要测试模式，[TEST_MODE] 必须为 false，否则会被判定为测试流量不给填充。
//
// 合规：必须在用户同意隐私政策后调用 [initSdk]（与 Sigmob 同一红线）。
object MeishuAdManager {

    private const val TAG = "MeishuAd"

    // 美数应用 ID（后台「应用管理」）
    private const val APP_ID = "135141"

    // 激励视频广告位 ID（后台「广告位管理」）
    private const val REWARD_PID = "1129141"

    // 开屏广告位 ID（后台「广告位管理」）
    private const val SPLASH_PID = "1129139"

    // true = 测试模式（仅测试位需要；正式位必须关掉）
    private const val TEST_MODE = false

    @Volatile
    private var inited = false

    // SDK 已初始化、可以加载广告
    @Volatile
    var sdkReady: Boolean = false
        private set

    // 是否已有加载好的激励视频
    @Volatile
    private var rewardReady = false

    // 是否正在加载（避免重复 loadAd）
    @Volatile
    private var loading = false

    // 本次展示是否已经发过奖（onReward 与 onVideoCompleted 都触发时只发一次）
    private var rewardGranted = false

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var appCtx: Context? = null

    @Volatile
    private var rewardAd: RewardVideoAd? = null

    @Volatile
    private var loader: RewardVideoEventLoader? = null

    private var pendingReward: (() -> Unit)? = null
    private var pendingClosed: (() -> Unit)? = null
    private var pendingError: ((String) -> Unit)? = null
    private var pendingActivity: Activity? = null

    // 初始化 SDK。重复调用安全。必须在用户同意隐私政策后调用。
    @Synchronized
    fun initSdk(ctx: Context) {
        if (inited) return
        inited = true
        val app = ctx.applicationContext
        appCtx = app
        runCatching {
            AdSdk.isTestMode = TEST_MODE
            val config = MSAdConfig.Builder()
                .appId(APP_ID)
                .enableDebug(false)
                .build()
            AdSdk.init(app, config)
            sdkReady = true
            Log.i(TAG, "init ok, testMode=$TEST_MODE")
            preloadReward(app)
        }.onFailure {
            Log.w(TAG, "init exception: ${it.message}")
        }
    }

    // 预加载一条激励视频；失败静默（下次展示前会再次尝试）
    @Synchronized
    fun preloadReward(ctx: Context) {
        if (!sdkReady || loading || rewardReady) return
        val app = ctx.applicationContext
        appCtx = app
        loading = true
        runCatching {
            runCatching { rewardAd?.destroy() }
            rewardAd = null
            val slot = MsAdSlot.Builder()
                .setPid(REWARD_PID)
                .build()
            val l = RewardVideoEventLoader(app, slot, loadListener)
            loader = l
            l.loadAd()
        }.onFailure {
            loading = false
            Log.w(TAG, "preload exception: ${it.message}")
        }
    }

    private val loadListener = object : RewardAdLoadListener {
        override fun onLoadSuccess(ad: RewardVideoAd) {
            main.post {
                loading = false
                rewardAd = ad
                ad.setInteractionListener(interactionListener)
                ad.setMediaListener(mediaListener)
                rewardReady = true
                Log.i(TAG, "reward loaded")
                val act = pendingActivity
                if (act != null && pendingError != null && !act.isDestroyed && !act.isFinishing) {
                    doShow(act)
                }
            }
        }

        override fun onLoadFail(error: AdError?) {
            main.post {
                loading = false
                rewardReady = false
                Log.w(TAG, "load fail: ${error?.message}")
                notifyErrorIfWaiting("广告加载失败，请稍后重试")
            }
        }

        override fun onRenderSuccess(ad: RewardVideoAd?) = Unit

        override fun onAdFail(ad: RewardVideoAd?, error: AdError?, code: Int) {
            main.post {
                loading = false
                rewardReady = false
                Log.w(TAG, "ad fail: ${error?.message} code=$code")
                notifyErrorIfWaiting("广告播放失败，请稍后重试")
            }
        }
    }

    private val interactionListener = object : RewardInteractionListener {
        override fun onReward(reward: MutableMap<String, Any>?) {
            main.post {
                Log.i(TAG, "onReward: $reward")
                grantOnce()
            }
        }

        override fun onAdClicked() = Unit
        override fun onAdExposure() = Unit

        override fun onAdClosed() {
            main.post {
                Log.i(TAG, "onAdClosed")
                val cb = pendingClosed
                clearPending()
                rewardReady = false
                cb?.invoke()
                appCtx?.let { preloadReward(it) }
            }
        }
    }

    private val mediaListener = object : RewardAdMediaListener {
        override fun onVideoStart() = Unit
        override fun onVideoPause() = Unit
        override fun onVideoResume() = Unit

        override fun onVideoCompleted() {
            main.post {
                Log.i(TAG, "onVideoCompleted")
                grantOnce()
            }
        }

        override fun onVideoError() {
            main.post {
                Log.w(TAG, "onVideoError")
                notifyErrorIfWaiting("广告播放失败，请稍后重试")
            }
        }

        override fun onSkippedVideo() {
            main.post { Log.i(TAG, "onSkippedVideo") }
        }
    }

    // 发奖只发一次（部分聚合平台会同时回调 onReward 与 onVideoCompleted）
    private fun grantOnce() {
        if (rewardGranted) return
        rewardGranted = true
        pendingReward?.invoke()
    }

    private fun notifyErrorIfWaiting(message: String) {
        val cb = pendingError ?: return
        clearPending()
        cb.invoke(message)
    }

    // 展示激励视频，签名与 [SigmobAdManager.showReward] 一致，便于调用方按顺序回退。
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
        rewardGranted = false

        val ad = rewardAd
        if (ad == null || !rewardReady) {
            preloadReward(activity)
            return
        }
        doShow(activity)
    }

    @Synchronized
    private fun doShow(activity: Activity) {
        val ad = rewardAd ?: return
        if (!rewardReady) return
        runCatching { ad.showAd(activity) }
            .onFailure {
                Log.w(TAG, "show exception: ${it.message}")
                notifyErrorIfWaiting("广告打开失败，请稍后重试")
            }
    }

    private fun clearPending() {
        pendingReward = null
        pendingClosed = null
        pendingError = null
        pendingActivity = null
    }

    // ==================== 开屏广告 ====================

    // 本次进程是否已展示过开屏（Activity 重建时不重复）
    @Volatile
    private var splashShown = false

    // 展示开屏广告（广告位 1129137）。
    //
    // 实现方式：在 Activity 的 content 根布局上叠一个全屏 FrameLayout，
    // 交给 SDK 的 SplashAdEventLoader 加载并渲染，广告结束/失败后移除容器。
    // 多层兜底保证不卡启动：加载失败立即移除、渲染后 4 秒移除、总共 6 秒移除。
    //
    // 调用方（MainActivity）负责只在「已同意隐私政策 + 非会员」时调用。
    fun showSplash(activity: Activity, onFinish: () -> Unit = {}) {
        if (!sdkReady || splashShown) return
        splashShown = true
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val container = FrameLayout(activity).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.WHITE)
        }
        var finished = false
        fun finish() {
            if (finished) return
            finished = true
            main.post {
                runCatching { root.removeView(container) }
                onFinish()
            }
        }
        val listener = object : SplashAdLoadListener {
            override fun onLoadSuccess(ad: ISplashAd<*>) {
                Log.i(TAG, "splash loaded")
            }

            override fun onLoadFail(error: AdError?) {
                Log.w(TAG, "splash load fail: ${error?.message}")
                finish()
            }

            override fun onRenderSuccess(ad: ISplashAd<*>?) {
                Log.i(TAG, "splash rendered")
                // 一般开屏 3~5 秒；这里 4 秒后收起，避免倒计时结束仍挡着界面
                main.postDelayed({ finish() }, 4000)
            }

            override fun onAdFail(ad: ISplashAd<*>?, error: AdError?, code: Int) {
                Log.w(TAG, "splash ad fail: ${error?.message} code=$code")
                finish()
            }
        }
        runCatching {
            root.addView(container)
            val slot = MsAdSlot.Builder()
                .setPid(SPLASH_PID)
                .setSplashIsFullScreen(true)
                .build()
            val loader = SplashAdEventLoader(activity, slot, listener, 3000)
            loader.loadAd(container)
            // 兜底：无论加载/展示走到哪一步，最多占用 6 秒
            main.postDelayed({ finish() }, 6000)
        }.onFailure {
            Log.w(TAG, "splash exception: ${it.message}")
            finish()
        }
    }
}
