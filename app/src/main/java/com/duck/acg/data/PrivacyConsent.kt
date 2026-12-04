package com.duck.acg.data

import android.content.Context

// 隐私政策同意状态（广告 SDK 合规基础）。
//
// 合规要求：第三方广告 SDK（Sigmob WindAds）必须在用户同意隐私政策后
// 才允许初始化与采集设备信息。因此首次启动先弹同意弹窗：
// - 同意 → 记录 + 初始化广告 SDK
// - 拒绝 → 记录 + 不初始化 SDK；App 基本功能照常可用
// （《个人信息保护法》：不得因拒绝非必要信息而拒绝提供基本功能）
//
// 状态存 SharedPreferences "duck_prefs"：
// privacy_consent_v1: true=同意 / false=拒绝 / 不存在=未决定
object PrivacyConsent {

    private const val PREFS = "duck_prefs"
    private const val KEY = "privacy_consent_v1"

    // 未决定（首次启动，需要弹窗）
    const val UNDECIDED = 0

    // 已同意
    const val AGREED = 1

    // 已拒绝
    const val DECLINED = 2

    fun state(ctx: Context): Int {
        val p = ctx.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when {
            !p.contains(KEY) -> UNDECIDED
            p.getBoolean(KEY, false) -> AGREED
            else -> DECLINED
        }
    }

    fun isAgreed(ctx: Context): Boolean = state(ctx) == AGREED

    fun agree(ctx: Context) {
        ctx.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, true).apply()
    }

    fun decline(ctx: Context) {
        ctx.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, false).apply()
    }
}
