package com.duck.acg.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// 邀请归因后端（a.zeyl.de5.net 的 duck-invite Worker，KV：rh_invite）。
//
// - register(uid, inviter)：被邀请方首次启动（注册账号）调用，创建账号并向邀请人计分
// （count+1、邀请人累计积分 +200，同一邀请关系不重复计）。
// - stats(code)：查询某邀请码的有效邀请数 + 邀请人累计积分（邀请人展示 / 领奖用）。
// - credit(inviter, invitee)：兼容旧路径的计分接口（已逐步被 register 取代）。
//
// 走系统 DNS + 浏览器 UA（规避 Cloudflare 把非浏览器 UA 判为机器人的 403）。
// 任意异常均静默降级，绝不影响 App 正常使用。
object InviteApi {

    private const val BASE = "https://a.zeyl.de5.net"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    // 被邀请方首次启动（注册账号）时调用：创建账号并向邀请人计分。成功返回 true。
    fun register(uid: String, inviter: String?): Boolean = runCatching {
        val body = JSONObject().apply {
            put("uid", uid.uppercase())
            put("inviter", (inviter ?: "").uppercase())
        }.toString()
        val conn = URL("$BASE/user/register").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("content-type", "application/json")
        conn.setRequestProperty("user-agent", UA)
        conn.doOutput = true
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        conn.disconnect()
        code in 200..299
    }.getOrDefault(false)

    // 给邀请人计分（兼容路径）。成功返回 true。
    fun credit(inviter: String, invitee: String): Boolean = runCatching {
        val body = JSONObject().apply {
            put("inviter", inviter.uppercase())
            put("invitee", invitee.uppercase())
        }.toString()
        val conn = URL("$BASE/invite/credit").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("content-type", "application/json")
        conn.setRequestProperty("user-agent", UA)
        conn.doOutput = true
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        conn.disconnect()
        code in 200..299
    }.getOrDefault(false)

    // 查询有效邀请数 + 邀请人累计积分；失败返回 null。
    fun stats(code: String): InviteStats? = runCatching {
        val conn = URL("$BASE/invite/stats?code=${code.uppercase()}").openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.setRequestProperty("user-agent", UA)
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        val text = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        val obj = JSONObject(text)
        InviteStats(obj.optInt("count", 0), obj.optInt("points", 0))
    }.getOrNull()

    data class InviteStats(val count: Int, val points: Int)
}
