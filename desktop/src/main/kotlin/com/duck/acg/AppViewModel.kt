package com.duck.acg

import com.duck.acg.data.AppSettings
import com.duck.acg.data.Category
import com.duck.acg.data.Favorite
import com.duck.acg.data.ResourceItem
import com.duck.acg.data.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/**
 * 【桌面版】AppViewModel 精简实现（原 Android 版为 AndroidViewModel + DataStore）。
 *
 * 桌面壳阶段只保留四个 Tab 需要的最小 API：
 *   · resources / categories：资源列表（桌面版暂无云端目录，空列表起步）
 *   · favorites：收藏，持久化到 ~/.duck-acg/favorites.json
 *   · settings：设置，持久化到 ~/.duck-acg/settings.json
 *   · currentUser：登录态（桌面壳未接登录，恒 null）
 *   · showMessage / message：全局提示
 *   · toggleFavorite / enqueueDownload：收藏 / 下载入口（下载为占位）
 */
class AppViewModel {

    private val dir: File = File(System.getProperty("user.home"), ".duck-acg").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private val _resources = MutableStateFlow<List<ResourceItem>>(emptyList())
    val resources: StateFlow<List<ResourceItem>> = _resources.asStateFlow()

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    private val _favorites = MutableStateFlow(loadFavorites())
    val favorites: StateFlow<List<Favorite>> = _favorites.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun showMessage(message: String) {
        _message.value = message
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun toggleFavorite(resourceId: String) {
        val list = _favorites.value
        val existing = list.firstOrNull { it.resourceId == resourceId }
        _favorites.value = if (existing != null) list - existing else list + Favorite(resourceId = resourceId, userId = "local")
        saveFavorites()
    }

    fun enqueueDownload(resource: ResourceItem) {
        showMessage("桌面版下载功能适配中：${resource.title}")
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _settings.value = transform(_settings.value)
        saveSettings()
    }

    // ---------- 本地持久化 ----------

    private fun loadFavorites(): List<Favorite> = runCatching {
        val f = File(dir, "favorites.json")
        if (f.exists()) json.decodeFromString(ListSerializer(Favorite.serializer()), f.readText()) else emptyList()
    }.getOrDefault(emptyList())

    private fun saveFavorites() = runCatching {
        File(dir, "favorites.json").writeText(
            json.encodeToString(ListSerializer(Favorite.serializer()), _favorites.value)
        )
    }.let {}

    private fun loadSettings(): AppSettings = runCatching {
        val f = File(dir, "settings.json")
        if (f.exists()) json.decodeFromString(AppSettings.serializer(), f.readText()) else AppSettings()
    }.getOrDefault(AppSettings())

    private fun saveSettings() = runCatching {
        File(dir, "settings.json").writeText(
            json.encodeToString(AppSettings.serializer(), _settings.value)
        )
    }.let {}
}
