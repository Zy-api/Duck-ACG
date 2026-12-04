package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// 一部剧的片头/片尾标记。
//
// @param showKey     剧名（归一化后）。刻意用剧名而不是 URL 作键 ——
// 换线路/换片源后 URL 会变，但片头片尾的位置是内容属性，
// 同一部剧不管从哪个源播，OP 都在同一个位置。
// @param introEndMs  片头结束点。播放位置在这之前 → 自动跳过。
// 0 表示没标记。
// @param outroStartMs 片尾起点。播放位置到这里 → 自动跳下一集。
// 0 表示没标记。
// @param updatedAt   最后修改时间，用于清理
@Serializable
data class SkipMarker(
    val showKey: String,
    val introEndMs: Long = 0L,
    val outroStartMs: Long = 0L,
    val updatedAt: Long = 0L
)

// 片头/片尾标记存储（独立 DataStore 文件）。
//
// ## 为什么不做「自动识别 OP/ED」
// 自动识别要么依赖音频指纹库（体积大、番剧覆盖差），要么靠黑场/静音启发式
// （误判率高，跳过正片会非常恼人）。这里选择用户标一次、整部剧一直生效：
// 成本极低、结果 100% 准确，且符合看番的真实习惯 —— 同一部剧的 OP 时长是固定的。
//
// ## 键的选择
// 用归一化剧名而非 URL：见 [SkipMarker.showKey] 的说明。
private val Context.skipStore: DataStore<Preferences> by preferencesDataStore(name = "skip_markers")

object SkipMarkerStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SkipMarker.serializer())
    private val KEY = stringPreferencesKey("markers")
    private const val MAX = 300

    // 只砍这些扩展名，避免误伤带点的域名。
    private val MEDIA_EXTS = listOf(
        ".mp4", ".mkv", ".avi", ".mov", ".flv", ".wmv", ".webm", ".ts", ".m3u8", ".rmvb"
    )

    // 归一化剧名做键：去掉集数后缀、空白、全角空格。
    //
    // 为什么必须归一化：播放器拿到的标题常常带集数（「进击的巨人 第5集」），
    // 而用户标记时可能是在第 3 集，两边标题不一致就匹配不上了。
    // 这里统一砍掉「第N集/第N话/第N期」这类尾巴，让同一部剧归到同一个键。
    fun showKeyOf(title: String): String {
        var t = title.trim()
        if (t.isBlank()) return ""
        // 必须先去掉扩展名再削集数后缀 —— 顺序反了的话，
        // 「进击的巨人 第5集.mp4」这个集数后缀没落在字符串末尾，正则匹配不到。
        // 只认常见的媒体/字幕扩展名：直接用 substringBeforeLast('.') 会把
        // 「vip17.jimxtc.com」这种带点的域名误砍成「vip17」。
        for (ext in MEDIA_EXTS) {
            if (t.endsWith(ext, ignoreCase = true)) {
                t = t.dropLast(ext.length)
                break
            }
        }
        // 去掉常见集数后缀：第5集 / 第05话 / 第5話 / 第2期 / EP05 / [05] / (05)
        t = t.replace(Regex("""[\s　]*[\[\(【]?\s*(?:第\s*\d+\s*[集话話期回]|EP?\s*\d+|\d+)\s*[\]\)】]?\s*$""", RegexOption.IGNORE_CASE), "")
        return t.replace(Regex("""[\s　]+"""), " ").trim()
    }

    fun flow(context: Context): Flow<List<SkipMarker>> =
        context.skipStore.data.map { prefs -> decode(prefs[KEY]) }

    // 读某部剧的标记；null 表示没标过。
    suspend fun markerOf(context: Context, showKey: String): SkipMarker? {
        if (showKey.isBlank()) return null
        val all = context.skipStore.data.first().let { decode(it[KEY]) }
        return all.firstOrNull { it.showKey == showKey }
    }

    // 更新某部剧的标记。传 0 表示清除该项；
    // 两项都清掉时整条记录会被移除（不留空壳）。
    suspend fun update(
        context: Context,
        showKey: String,
        introEndMs: Long,
        outroStartMs: Long,
        now: Long = System.currentTimeMillis()
    ) {
        if (showKey.isBlank()) return
        context.skipStore.edit { prefs ->
            val others = decode(prefs[KEY]).filter { it.showKey != showKey }
            val next = if (introEndMs <= 0L && outroStartMs <= 0L) {
                others                                    // 两项都清 → 删掉整条
            } else {
                (listOf(
                    SkipMarker(showKey, introEndMs, outroStartMs, now)
                ) + others).take(MAX)
            }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    // 清除某部剧的全部标记。
    suspend fun clear(context: Context, showKey: String) =
        update(context, showKey, 0L, 0L)

    private fun decode(raw: String?): List<SkipMarker> =
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
        }
}
