package com.duck.acg.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

// 公告 + 更新聚合轮询（KV 读配额优化）。
//
// 背景：Cloudflare 免费版 KV 每日读配额有限，旧方案 App 常驻 10 秒轮询
// 每次要打 2 个接口（GET /notice + POST /update/check → 服务端读 2 个 KV key），
// 已收到 Cloudflare 50% 配额告警。
//
// 新方案（worker 端新增 GET /sync 聚合接口）：
// 1.  公告 + 更新合并为 1 个 KV 聚合 key → 每次轮询只读 1 个 key（读取量减半）
// 2.  worker isolate 内存缓存 4 秒 → 多设备共享同一次 KV 读
// 3.  App 退到后台/锁屏即停止轮询（弹窗本来就只有前台可见）→ 空闲时段零消耗
//
// 三项叠加，KV 读取量约为旧方案的 5~10%，前台实时性不变（仍 10 秒一轮）。
object PushApi {

    // 拉一次聚合状态并分发：
    // - notice 部分交给 NoticeApi.handleNoticeJson（写缓存 + 频率/已看过判重 → 回调）
    // - update 部分解析后交给 onUpdate（是否弹由调用方按版本/已忽略 code 判断）
    // 网络失败静默返回（轮询循环 runCatching 包裹，绝不影响正常使用）。
    suspend fun poll(
        ctx: Context,
        currentCode: Long,
        onNotice: (NoticeApi.Notice) -> Unit,
        onUpdate: (UpdateApi.UpdateInfo) -> Unit
    ) = withContext(Dispatchers.IO) {
        val j = fetchNet() ?: return@withContext

        // ---- 公告 ----
        NoticeApi.handleNoticeJson(ctx, j.optJSONObject("notice"), onNotice)

        // ---- 更新：服务端不再比较版本，客户端自己比；且与 Gitee 交叉校验 ----
        val u = j.optJSONObject("update")
        val backendUpdate = if (u != null && u.optBoolean("need")) {
            val code = u.optLong("code", 0L)
            val name = u.optString("name")
            if (code > 0L && name.isNotBlank())
                UpdateApi.UpdateInfo(
                    code, name, u.optString("notes"),
                    u.optLong("size", 0L), u.optBoolean("force")
                )
            else null
        } else null

        // Gitee 是更新的事实来源（永久下载直链，不会过期）：
        // - Gitee 有更新 → 用 Gitee 结果，覆盖后端（防后端脏数据 / 过期 foruda 签名链接）
        // - Gitee 可达但无更新 → 忽略后端这条（后端可能是误发的脏数据）
        // - Gitee 不可达 → 才信任后端推送
        val giteeUpdate = GiteeUpdate.check(currentCode)
        val chosen = when {
            giteeUpdate != null -> giteeUpdate
            GiteeUpdate.isReachable() -> null
            else -> backendUpdate
        }
        chosen?.let { onUpdate(it) }
    }

    // GET /sync（聚合两端：任一后端有公告/更新即用），失败返回 null。
    private fun fetchNet(): JSONObject? = try {
        val text = Backend.getAggregated("/sync") ?: return null
        JSONObject(text)
    } catch (e: Exception) {
        null
    }
}
