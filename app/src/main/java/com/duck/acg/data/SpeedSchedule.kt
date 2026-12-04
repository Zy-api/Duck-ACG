package com.duck.acg.data

import java.util.Calendar

// 分时段限速：白天与夜间各自一个限速值，到点自动切换。
//
// 典型用法是「白天限速少占带宽，夜间全速跑」——夜间时段支持跨 0 点
// （例如 23 点到次日 7 点，[nightStartHour] > [nightEndHour]）。
object SpeedSchedule {

    // 夜间时段是否包含 [hour]（0-23）。跨 0 点与不跨 0 点两种情况都正确处理。
    fun isNightHour(hour: Int, startHour: Int, endHour: Int): Boolean {
        if (startHour == endHour) return false
        return if (startHour < endHour) {
            hour in startHour until endHour
        } else {
            // 跨 0 点：如 23 → 7，则 23 点与 0-6 点都算夜间
            hour >= startHour || hour < endHour
        }
    }

    // 当前生效的限速（字节/秒）。
    // @return 0 表示不限速。
    fun effectiveLimitBps(
        daySpeedKbps: Int,
        nightSpeedKbps: Int,
        nightStartHour: Int,
        nightEndHour: Int,
        hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Long {
        val kbps = if (isNightHour(hour, nightStartHour, nightEndHour)) nightSpeedKbps else daySpeedKbps
        return if (kbps <= 0) 0L else kbps * 1024L
    }

    // 供设置页展示的一句话摘要。
    fun describe(
        daySpeedKbps: Int,
        nightSpeedKbps: Int,
        nightStartHour: Int,
        nightEndHour: Int
    ): String {
        if (daySpeedKbps <= 0 && nightSpeedKbps <= 0) return "未启用"
        val day = if (daySpeedKbps <= 0) "不限" else "$daySpeedKbps KB/s"
        val night = if (nightSpeedKbps <= 0) "不限" else "$nightSpeedKbps KB/s"
        return "$day / $night"
    }
}
