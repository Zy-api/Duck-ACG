package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// 播放相关设置的轻量镜像存储。
//
// ## 为什么要有这个类
// 主设置存在 [AppRepository] 的 `resource_hub_store` 里，但那个 DataStore 的
// `Context.dataStore` 扩展是 file-private，且 `PlayerScreen` 跑在独立的
// `PlayerActivity` 中，拿不到 `AppViewModel`。为了既不改动主存储的可见性、
// 又让播放器能读到最新设置，这里按 [PlaybackStore] 的既有模式另开一个
// 独立的 DataStore 文件（`playback_settings`）。
//
// ## 同步语义
// AppViewModel 在写入主设置的同时会调用 [mirror] 把这两个字段镜像过来；
// 播放器侧用 [current] 同步读取（`runBlocking`），因此不存在竞态。
// 镜像写入失败不影响主设置，播放器会退回默认值（硬解开、增强关）。
private val Context.playbackSettingsStore: DataStore<Preferences> by preferencesDataStore(
    name = "playback_settings"
)

object PlaybackSettingsStore {

    private val KEY_HW_DECODE = booleanPreferencesKey("hardware_decoding")
    private val KEY_ENHANCE = stringPreferencesKey("video_enhance")

    // 播放倍速。持久化的理由：看番的人一旦选到 1.25x/1.5x 就是长期习惯，
    // 每次进播放器都要重设一遍是每天都在发生的摩擦。
    private val KEY_SPEED = floatPreferencesKey("playback_speed")

    // 自动跳过片头/片尾开关。与主设置 [AppSettings.skipIntroOutro] 镜像同步。
    private val KEY_SKIP_OP = booleanPreferencesKey("skip_intro_outro")

    // 自动进入画中画开关。与主设置 [AppSettings.autoPip] 镜像同步。
    // 两个播放 Activity 的 onUserLeaveHint 同步读它决定是否进小窗。
    private val KEY_AUTO_PIP = booleanPreferencesKey("auto_pip")

    // 播放器实际生效的设置子集。
    data class PlaybackSettings(
        val hardwareDecoding: Boolean = true,
        val videoEnhance: String = VIDEO_ENHANCE_OFF,
        val playbackSpeed: Float = 1f,
        val skipIntroOutro: Boolean = true,
        val autoPip: Boolean = false
    )

    // 供播放器线程同步读取（`PlayerScreen` 构建 ExoPlayer 时调用）。
    // 读取失败时返回默认值，绝不抛异常拖垮播放。
    fun current(context: Context): PlaybackSettings = runCatching {
        kotlinx.coroutines.runBlocking {
            val prefs = context.playbackSettingsStore.data.first()
            PlaybackSettings(
                hardwareDecoding = prefs[KEY_HW_DECODE] ?: true,
                videoEnhance = prefs[KEY_ENHANCE] ?: VIDEO_ENHANCE_OFF,
                playbackSpeed = normalSpeed(prefs[KEY_SPEED]),
                skipIntroOutro = prefs[KEY_SKIP_OP] ?: true,
                autoPip = prefs[KEY_AUTO_PIP] ?: false
            )
        }
    }.getOrDefault(PlaybackSettings())

    // 供设置页观察（调试/展示用）。
    fun observe(context: Context): Flow<PlaybackSettings> =
        context.playbackSettingsStore.data.map { prefs ->
            PlaybackSettings(
                hardwareDecoding = prefs[KEY_HW_DECODE] ?: true,
                videoEnhance = prefs[KEY_ENHANCE] ?: VIDEO_ENHANCE_OFF,
                playbackSpeed = normalSpeed(prefs[KEY_SPEED]),
                skipIntroOutro = prefs[KEY_SKIP_OP] ?: true,
                autoPip = prefs[KEY_AUTO_PIP] ?: false
            )
        }

    // 单独持久化倍速（播放器内选档时调用）。
    //
    // 刻意不走 [mirror]：倍速只由播放器改，主设置里没有对应字段，
    // 走 mirror 反而要连带覆写硬件解码/画质增强，多一个出错面。
    suspend fun saveSpeed(context: Context, speed: Float) {
        runCatching {
            context.playbackSettingsStore.edit { prefs -> prefs[KEY_SPEED] = normalSpeed(speed) }
        }
    }

    // 倍速兜底校验：越界或非法值一律回 1.0x。
    // DataStore 里读到坏值（0f 会让 ExoPlayer 直接抛异常）时不能把播放拖垮。
    private fun normalSpeed(raw: Float?): Float =
        raw?.takeIf { it.isFinite() && it in 0.25f..4f } ?: 1f

    // 把主设置镜像到本存储。由 AppViewModel 在写入设置后调用。
    //
    // 注意 [saveSpeed] 是独立的、不走这里：倍速只由播放器改，
    // 主设置里没有对应字段，硬塞进 mirror 会逼着调用方多传四个无关参数。
    suspend fun mirror(
        context: Context,
        hardwareDecoding: Boolean,
        videoEnhance: String,
        skipIntroOutro: Boolean,
        autoPip: Boolean = false
    ) {
        runCatching {
            context.playbackSettingsStore.edit { prefs ->
                prefs[KEY_HW_DECODE] = hardwareDecoding
                prefs[KEY_ENHANCE] = videoEnhance
                prefs[KEY_SKIP_OP] = skipIntroOutro
                prefs[KEY_AUTO_PIP] = autoPip
            }
        }
    }
}
