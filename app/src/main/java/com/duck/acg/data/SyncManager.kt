package com.duck.acg.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// 账号数据同步管理：登录后拉取，变更时推送。
//
// 同步内容：
// - nickname  昵称（服务端账号记录，fix179 新增）
// - avatar    头像（base64 data URI）
// - followed  追番列表（JSON）
// - history   观看记录（JSON）
//
// 策略：
// - 登录成功后 pullAll：把服务器数据合并到本地（服务器优先）
// - 本地数据变更时 push：把本地数据上传到服务器
object SyncManager {

    private val json = Json { ignoreUnknownKeys = true }

    // 登录后拉取所有同步数据到本地
    suspend fun pullAll(ctx: Context) = withContext(Dispatchers.IO) {
        pullAvatar(ctx)
        pullFollowed(ctx)
        pullHistory(ctx)
        // 积分 / 成长值 / 签到：先取较大值合并，再把结果写回服务端，
        // 保证同一账号在两台设备（或两个 App）上显示一致。
        pullPoints(ctx)
        runCatching { SyncApi.upload(ctx, "points", PointStore.snapshotJson()) }
    }

    // ============ 积分 / 成长值 / 签到 ============

    // 把本机的积分 / 成长值 / 签到进度上传到服务端（KV: sync:{email}:points）。
    suspend fun pushPoints(ctx: Context) = withContext(Dispatchers.IO) {
        runCatching { SyncApi.upload(ctx, "points", PointStore.snapshotJson()) }
        Unit
    }

    private suspend fun pullPoints(ctx: Context) {
        val data = SyncApi.download(ctx, "points") ?: return
        PointStore.mergeFromJson(data)
    }

    // ============ 昵称（fix179） ============

    // 把昵称推送到服务端账号记录。
    //
    // 写完本地的那一刻必须同时调这个，否则下次重装/重登
    // /auth/login 返回的还是服务端那个旧昵称，用户就会觉得「改了没用」。
    suspend fun pushNickname(ctx: Context, nickname: String): Boolean =
        withContext(Dispatchers.IO) {
            if (nickname.isBlank()) return@withContext false
            SyncApi.updateNickname(ctx, nickname.trim())
        }

    // ============ 头像 ============

    suspend fun pushAvatar(ctx: Context, avatarUri: String?) = withContext(Dispatchers.IO) {
        if (avatarUri.isNullOrBlank()) return@withContext
        // 服务端回传的就是 data URI 本身，再次编辑时会原样传回来，
        // 这时没必要重新读本地文件（contentResolver 也读不了 data URI）。
        val base64 = if (avatarUri.startsWith("data:")) avatarUri
                     else uriToBase64(ctx, avatarUri) ?: return@withContext
        SyncApi.upload(ctx, "avatar", base64)
    }

    private suspend fun pullAvatar(ctx: Context) {
        val data = SyncApi.download(ctx, "avatar") ?: return
        // 服务端存的是 base64 data URI，直接落本地 SharedPreferences，
        // 由 AppRepository 在登录/启动时写进 user.avatarUri。
        // 这样即使 DataStore 里那个临时 content:// URI 失效（重装后必然失效），
        // 头像也能从服务端恢复。
        val prefs = ctx.getSharedPreferences("rh_auth", Context.MODE_PRIVATE)
        prefs.edit().putString("avatar_base64", data).apply()
    }

    // 把本地图片 URI 压成 256×256 的 JPEG data URI。
    //
    // 之前是原图直传：一张 1520×1920 的照片 base64 后有 27 万字符，
    // 既白占 KV 空间，加载端也容易出问题。头像实际显示只有 72~96dp，
    // 256px 早已够用（3x 屏也清晰），压缩后通常只有几 KB。
    private fun uriToBase64(ctx: Context, uriStr: String): String? {
        return try {
            val uri = Uri.parse(uriStr)
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val compressed = compressAvatar(bytes)
            if (compressed == null) {
                // 解码失败（非常规图片格式）：回退原图，至少不丢用户设置
                "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            } else {
                "data:image/jpeg;base64," + Base64.encodeToString(compressed, Base64.NO_WRAP)
            }
        } catch (e: Exception) {
            null
        }
    }

    // 等比缩放到最长边 256px 并压成 JPEG；失败返回 null。
    private fun compressAvatar(src: ByteArray): ByteArray? = try {
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(src, 0, src.size) ?: return null
        val maxSide = 256
        val scale = maxSide.toFloat() / maxOf(bitmap.width, bitmap.height)
        val target = if (scale >= 1f) bitmap else android.graphics.Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true
        )
        val out = java.io.ByteArrayOutputStream()
        target.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
        if (target !== bitmap) target.recycle()
        bitmap.recycle()
        out.toByteArray()
    } catch (e: Exception) {
        null
    }

    // 获取同步的头像（base64 data URI），无则返回 null
    fun getSyncedAvatar(ctx: Context): String? =
        ctx.getSharedPreferences("rh_auth", Context.MODE_PRIVATE)
            .getString("avatar_base64", null)

    // ============ 追番 ============

    suspend fun pushFollowed(ctx: Context) = withContext(Dispatchers.IO) {
        val list = FollowedAnimeStore.getAll(ctx)
        val data = json.encodeToString(ListSerializer(FollowedAnime.serializer()), list)
        SyncApi.upload(ctx, "followed", data)
    }

    private suspend fun pullFollowed(ctx: Context) {
        val data = SyncApi.download(ctx, "followed") ?: return
        try {
            val list = json.decodeFromString(ListSerializer(FollowedAnime.serializer()), data)
            // 服务器优先：直接覆盖本地追番列表
            FollowedAnimeStore.replaceAll(ctx, list)
        } catch (e: Exception) { /* 解析失败忽略 */ }
    }

    // ============ 观看记录 ============

    suspend fun pushHistory(ctx: Context) = withContext(Dispatchers.IO) {
        val list = WatchHistoryStore.getAll(ctx)
        val data = json.encodeToString(ListSerializer(WatchHistoryItem.serializer()), list)
        SyncApi.upload(ctx, "history", data)
    }

    private suspend fun pullHistory(ctx: Context) {
        val data = SyncApi.download(ctx, "history") ?: return
        try {
            val list = json.decodeFromString(ListSerializer(WatchHistoryItem.serializer()), data)
            WatchHistoryStore.replaceAll(ctx, list)
        } catch (e: Exception) { /* 解析失败忽略 */ }
    }
}
