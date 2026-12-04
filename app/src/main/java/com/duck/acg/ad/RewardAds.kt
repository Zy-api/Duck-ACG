package com.duck.acg.ad

import android.app.Activity

// 激励视频统一入口：优先美数（AdMateM），加载/展示失败自动回退 Sigmob。
//
// 两个 SDK 的回调语义保持一致（onReward 完整看完发奖、onClosed 关闭、
// onError 无法展示），调用方只关心业务结果，不感知具体广告平台。
object RewardAds {

    fun show(
        activity: Activity,
        onReward: () -> Unit,
        onClosed: () -> Unit,
        onError: (String) -> Unit
    ) {
        MeishuAdManager.showReward(
            activity = activity,
            onReward = onReward,
            onClosed = onClosed,
            onError = {
                SigmobAdManager.showReward(
                    activity = activity,
                    onReward = onReward,
                    onClosed = onClosed,
                    onError = onError
                )
            }
        )
    }
}
