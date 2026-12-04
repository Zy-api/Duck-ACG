package com.duck.acg.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

// 账号数据同步：头像、追番列表、观看记录。
//
// 数据流：App → POST /sync/upload → Worker KV (sync:{email}:{type})
// App → POST /sync/download → Worker KV 读取
//
// type:
// avatar    头像（base64，data URI 格式 data:image/...;base64,...）
// followed  追番列表（JSON 数组）
// history   观看记录（JSON 数组）
object SyncApi {

    private const val PREFS = "rh_auth"
    private const val KEY_TOKEN = "token"

    private fun token(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, null)

    private fun post(path: String, body: Map<String, String>): String {
        // 同步上传/下载/改昵称/反馈均为写操作（除 /sync/download 外），启用双写
        val isWrite = path != "/sync/download"
        return Backend.post(path, body, isWrite)
    }

    // 上传数据（avatar/followed/history）
    suspend fun upload(ctx: Context, type: String, data: String): Boolean =
        withContext(Dispatchers.IO) {
            val tok = token(ctx) ?: return@withContext false
            try {
                val res = post("/sync/upload", mapOf(
                    "token" to tok,
                    "type" to type,
                    "data" to data
                ))
                JSONObject(res).optBoolean("ok", false)
            } catch (e: Exception) {
                false
            }
        }

    // 下载数据，失败返回 null
    suspend fun download(ctx: Context, type: String): String? =
        withContext(Dispatchers.IO) {
            val tok = token(ctx) ?: return@withContext null
            try {
                val res = post("/sync/download", mapOf("token" to tok, "type" to type))
                val j = JSONObject(res)
                if (j.optBoolean("ok")) j.optString("data").takeIf { it.isNotBlank() } else null
            } catch (e: Exception) {
                null
            }
        }

    // 把昵称写到服务端账号记录上。
    //
    // 之前昵称只存在本地 DataStore，服务端 /auth/register 写死成邮箱前缀，
    // 导致重装/重登后昵称变回默认值。这里改成写完本地后同步到服务端，
    // /auth/login 与 /auth/verify 都会返回 account.nickname，所以改完立即生效。
    suspend fun updateNickname(ctx: Context, nickname: String): Boolean =
        withContext(Dispatchers.IO) {
            val tok = token(ctx) ?: return@withContext false
            if (nickname.isBlank()) return@withContext false
            try {
                val res = post("/profile/update", mapOf("token" to tok, "nickname" to nickname))
                JSONObject(res).optBoolean("ok", false)
            } catch (e: Exception) {
                false
            }
        }

    // 提交问题反馈。
    //
    // 与同步接口同一条链路：POST /feedback → Worker 落库。
    // 除用户填写的内容外，自动附带设备诊断信息（机型 / 系统版本 / App 版本），
    // 便于定位偶发问题；联系方式由用户选填。
    //
    // 返回 true = 服务端确认收到；false = 网络失败或服务端未实现该端点。
    // 注意：不依赖登录 token —— 未登录用户也应该能反馈问题。
    suspend fun submitFeedback(
        ctx: Context,
        content: String,
        contact: String,
        category: String
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val res = post(
                "/feedback",
                mapOf(
                    "content" to content,
                    "contact" to contact,
                    "category" to category,
                    // 诊断信息：便于定位问题，用户无需手动描述机型
                    "device" to "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
                    "android" to "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
                    "appVersion" to appVersion(ctx)
                )
            )
            JSONObject(res).optBoolean("ok", false)
        } catch (e: Exception) {
            false
        }
    }

    // 读取本 App 的版本名，失败返回 "unknown"。
    private fun appVersion(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "unknown"
    } catch (e: Exception) {
        "unknown"
    }
}
