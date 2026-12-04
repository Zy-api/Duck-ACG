package com.duck.acg.data

import android.content.Context
import android.content.res.Configuration
import android.os.Build

// 扫码登录设备信息采集 —— 用于扫码确认页显示「什么设备在登录」。
//
// App 自己最清楚自己是什么设备，比让服务端从 User-Agent 猜准得多：
// - 手机 / 平板：用 [Configuration.smallestScreenWidthDp] 判断（>=600dp 视为平板，
// 这是 Android 官方判定平板的标准口径）；
// - 桌面端：Windows / macOS / Linux 走桌面版 App（Compose Desktop）。
object DeviceInfo {

    // 设备类型标识（与后端约定的取值一致）。
    const val TYPE_PHONE = "phone"
    const val TYPE_TABLET = "tablet"
    const val TYPE_DESKTOP = "desktop"

    // 采集当前设备信息。
    //
    // @param ctx 上下文
    // @param isDesktop 桌面端 App 传 true（桌面版不是 Android，用 Build 判断会失真）
    fun collect(ctx: Context, isDesktop: Boolean = false): AuthQrApi.DeviceInfo {
        val type = if (isDesktop) TYPE_DESKTOP else detectAndroidType(ctx)
        return AuthQrApi.DeviceInfo(
            type = type,
            name = deviceName(type),
            ua = buildUserAgent(type)
        )
    }

    // Android 设备类型判定：sw600dp 及以上视为平板。
    private fun detectAndroidType(ctx: Context): String {
        return try {
            val cfg = ctx.resources.configuration
            val sw = cfg.smallestScreenWidthDp
            if (sw >= 600) TYPE_TABLET else TYPE_PHONE
        } catch (e: Exception) {
            TYPE_PHONE
        }
    }

    // 设备型号文案，如「小米平板 5」「Pixel 8」。
    private fun deviceName(type: String): String {
        val model = Build.MODEL?.trim().orEmpty()
        val brand = Build.BRAND?.trim().orEmpty()
        val raw = when {
            model.isNotBlank() && brand.isNotBlank() && !model.startsWith(brand, true) -> "$brand $model"
            model.isNotBlank() -> model
            else -> "未知设备"
        }
        return when (type) {
            TYPE_TABLET -> if (raw.contains("平板")) raw else "$raw 平板"
            TYPE_DESKTOP -> "$raw 电脑"
            else -> raw
        }
    }

    // 构造 UA。
    //
    // 带上 DuckAnime 前缀，服务端据此判断「这是 App 而不是浏览器」，
    // 同时把设备类型写进 UA 作为兜底（App 上报字段缺失时服务端仍能猜对）。
    private fun buildUserAgent(type: String): String {
        val os = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "unknown"
        val model = Build.MODEL?.trim().orEmpty().replace(" ", "_")
        val kind = when (type) {
            TYPE_TABLET -> "tablet"
            TYPE_DESKTOP -> "desktop"
            else -> "phone"
        }
        return "DuckAnime/3.5.63 (Android $os; $model; $kind)"
    }
}
