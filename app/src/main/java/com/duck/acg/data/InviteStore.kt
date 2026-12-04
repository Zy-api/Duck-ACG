package com.duck.acg.data

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 邀请好友本地存储 + 积分奖励。
//
// 数据全部存在 SharedPreferences "rh_invite"，与账号无关（本地体验型激励）：
//
// myCode    本机专属 6 位邀请码（大写字母 + 数字，安装后生成一次、长期不变）
// usedCodes 本机已成功填写过的邀请码集合（防止重复刷分）
// records   邀请记录（每条 = 一次成功邀请：被填的码 + 时间 + 奖励积分）
//
// 规则：
// - 邀请一位（填一个有效且未用过的邀请码）→ 本人 +200 积分（[PointStore]）。
// - 同一邀请码只能在本机领一次奖励；不能填自己的码。
// - 邀请码格式：6 位，仅含大写字母 A–Z 与数字 0–9（避开易混的 0/O/1/I）。
//
// 说明：纯本地实现，没有服务端做双向对账。邀请记录记录的是「本机成功领取奖励」
// 的事件；邀请方那一侧的奖励需联网后端才能真实发放（此处仅本地模拟展示）。
object InviteStore {

    private const val PREFS = "rh_invite"
    private const val KEY_MY_CODE = "my_code"
    private const val KEY_USED = "used_codes"
    private const val KEY_RECORDS = "records"
    private const val KEY_INVITER_CLAIMED = "inviter_claimed_points"
    private const val REWARD_PER_INVITE = 200

    // UI 可观察版本号：邀请码 / 记录 / 已用集合变化时 +1
    val stateVersion = mutableStateOf(0)

    private lateinit var appContext: Context
    private var myCode: String = ""
    private var usedCodes: MutableSet<String> = mutableSetOf()
    private var records: MutableList<InviteRecord> = mutableListOf()
    // 本机已领取的「邀请人积分」额度（防止重复发放）
    private var inviterClaimedPoints: Int = 0

    // 单条邀请记录（展示用，按时间倒序）
    data class InviteRecord(
        // 被填写的邀请码（大写）
        val code: String,
        // 领取时间（ms）
        val time: Long,
        // 本次奖励积分
        val reward: Int
    )

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
        val p = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        myCode = p.getString(KEY_MY_CODE, "") ?: ""
        if (myCode.isBlank()) {
            myCode = generateCode()
            p.edit().putString(KEY_MY_CODE, myCode).apply()
        }
        val usedRaw = p.getString(KEY_USED, "") ?: ""
        usedCodes = usedRaw.split(",").map { it.trim() }.filter { it.isNotBlank() }
            .toMutableSet()
        val recRaw = p.getString(KEY_RECORDS, "") ?: ""
        records = recRaw.split("|").mapNotNull { parseRecord(it) }.toMutableList()
        inviterClaimedPoints = p.getInt(KEY_INVITER_CLAIMED, 0)
    }

    // 本机专属邀请码（大写字母+数字，6 位）
    fun myCode(): String = myCode

    // 邀请落地链接（a.zeyl.de5.net，国内免 VPN 可达；打开后显示邀请码 + 断网安装教程 + 下载入口）
    fun inviteLink(): String = "https://a.zeyl.de5.net/i/$myCode"

    // 邀请奖励额度（每人次）
    fun rewardPerInvite(): Int = REWARD_PER_INVITE

    // 邀请记录（最新在前）
    fun records(): List<InviteRecord> = records.reversed()

    fun recordsCount(): Int = records.size

    // 已成功邀请人数
    fun invitedCount(): Int = records.size

    // 把服务器记录的「邀请人累计积分」按增量发放到本机余额。
    // 本地只记录已领取额度，避免重复发放；返回实际发放的量（用于弹提示）。
    fun claimInviterPoints(serverPoints: Int): Int {
        val delta = (serverPoints - inviterClaimedPoints).coerceAtLeast(0)
        if (delta > 0) {
            PointStore.addPoints(delta)
            inviterClaimedPoints += delta
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY_INVITER_CLAIMED, inviterClaimedPoints).apply()
        }
        return delta
    }

    private enum class FillResult { SUCCESS, EMPTY, INVALID, OWN, USED }

    // 填写好友邀请码。
    //
    // @return 0=成功（已 +200）、1=空、2=格式非法、3=不能填自己、4=该码已用过
    fun fillCode(raw: String): Int {
        val code = raw.trim().uppercase()
        if (code.isEmpty()) return 1
        if (code.length != 6 || !code.all { it in 'A'..'Z' || it in '0'..'9' }) return 2
        if (code == myCode) return 3
        if (usedCodes.contains(code)) return 4
        usedCodes.add(code)
        records.add(InviteRecord(code, System.currentTimeMillis(), REWARD_PER_INVITE))
        persist()
        PointStore.addPoints(REWARD_PER_INVITE)
        return 0
    }

    private fun persist() {
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putString(KEY_MY_CODE, myCode)
            putString(KEY_USED, usedCodes.joinToString(","))
            putString(KEY_RECORDS, records.joinToString("|") { "${it.code}#${it.time}#${it.reward}" })
            apply()
        }
        stateVersion.value = stateVersion.value + 1
    }

    private fun parseRecord(s: String): InviteRecord? {
        val parts = s.split("#")
        if (parts.size != 3) return null
        return try {
            InviteRecord(parts[0], parts[1].toLong(), parts[2].toInt())
        } catch (e: Exception) {
            null
        }
    }

    // 生成 6 位邀请码：大写字母+数字，避开易混字符 0/O/1/I
    private fun generateCode(): String {
        val charset = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val sb = StringBuilder()
        repeat(6) { sb.append(charset[(Math.random() * charset.length).toInt()]) }
        return sb.toString()
    }

    // 把时间格式化为「yyyy-MM-dd HH:mm」
    fun formatTime(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
}
