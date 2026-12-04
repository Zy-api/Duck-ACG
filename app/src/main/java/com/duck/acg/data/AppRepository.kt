package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "resource_hub_store")

class AppRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val USERS = stringPreferencesKey("users")
        val RESOURCES = stringPreferencesKey("resources")
        val CATEGORIES = stringPreferencesKey("categories")
        val FAVORITES = stringPreferencesKey("favorites")
        val DOWNLOADS = stringPreferencesKey("downloads")
        val UPLOADS = stringPreferencesKey("uploads")
        val SETTINGS = stringPreferencesKey("settings")
        val SESSION = stringPreferencesKey("session_user")
        val LAST_ACCOUNT = stringPreferencesKey("last_account")
    }

    private fun <T> decode(raw: String?, serializer: KSerializer<T>, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(fallback)
    }

    private fun <T> encode(serializer: KSerializer<T>, value: T): String =
        json.encodeToString(serializer, value)

    private val userList = ListSerializer(User.serializer())
    private val resourceList = ListSerializer(ResourceItem.serializer())
    private val categoryList = ListSerializer(Category.serializer())
    private val favoriteList = ListSerializer(Favorite.serializer())
    private val downloadList = ListSerializer(DownloadItem.serializer())
    private val uploadList = ListSerializer(UploadTask.serializer())

    val users: Flow<List<User>> = context.dataStore.data.map { decode(it[Keys.USERS], userList, emptyList()) }
    val resources: Flow<List<ResourceItem>> = context.dataStore.data.map { decode(it[Keys.RESOURCES], resourceList, emptyList()) }
    val categories: Flow<List<Category>> = context.dataStore.data.map { decode(it[Keys.CATEGORIES], categoryList, emptyList()) }
    val favorites: Flow<List<Favorite>> = context.dataStore.data.map { decode(it[Keys.FAVORITES], favoriteList, emptyList()) }
    val downloads: Flow<List<DownloadItem>> = context.dataStore.data.map { decode(it[Keys.DOWNLOADS], downloadList, emptyList()) }
    val uploads: Flow<List<UploadTask>> = context.dataStore.data.map { decode(it[Keys.UPLOADS], uploadList, emptyList()) }
    val settings: Flow<AppSettings> = context.dataStore.data.map { decode(it[Keys.SETTINGS], AppSettings.serializer(), AppSettings()) }
    val currentUserId: Flow<String?> = context.dataStore.data.map { it[Keys.SESSION] }
    val lastAccount: Flow<String> = context.dataStore.data.map { it[Keys.LAST_ACCOUNT].orEmpty() }
    val storeReady: Flow<Boolean> = context.dataStore.data.map { true }

    suspend fun ensureSeeded() {
        context.dataStore.edit { prefs ->
            val existing = decode(prefs[Keys.CATEGORIES], categoryList, emptyList())
            if (existing.isEmpty()) {
                prefs[Keys.CATEGORIES] = encode(
                    categoryList,
                    listOf(
                        Category(name = "应用", kind = "APP"),
                        Category(name = "PC", kind = "PC")
                    )
                )
            }
            val settings = decode(prefs[Keys.SETTINGS], AppSettings.serializer(), AppSettings())
            var next = settings
            // 默认 256 线程：配合 1MB 分片粒度，256MB 文件即可吃满并发；手动改过 512 的不动
            if (next.downloadThreads in 1..127) next = next.copy(downloadThreads = 256)
            if (next != settings) {
                prefs[Keys.SETTINGS] = encode(AppSettings.serializer(), next)
            }
        }
    }

    private fun hashPassword(password: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(("resource-hub::" + password).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // 密码字符集校验：只允许数字 + 英文大小写 + 常见符号。
    // 中文/全角/Emoji 等多字节字符一律拒绝，避免 IME 误输入导致登录异常。
    fun isValidPassword(value: String): Boolean {
        if (value.length < 6) return false
        // 仅 ASCII 可见字符（0x21~0x7E），不含空格；长度 6~64
        val regex = Regex("^[A-Za-z0-9!@#\$%^&*()\\-_=+\\[\\]{};:'\",.<>/?\\\\|`~]{6,64}$")
        return regex.matches(value)
    }

    fun passwordRuleHint(): String = "密码只能由数字、英文大小写、符号组成（不支持中文）"

    suspend fun register(username: String, email: String, password: String): Result<User> = withContext(Dispatchers.IO) {
        val cleaned = email.trim().lowercase()
        if (!isValidEmail(cleaned)) return@withContext Result.failure(IllegalArgumentException("请输入有效的邮箱地址"))
        if (!isValidPassword(password)) return@withContext Result.failure(IllegalArgumentException(passwordRuleHint()))

        // 调 Worker /auth/register 注册并缓存登录态
        val result = AuthApi.register(context, cleaned, password)
        result.onSuccess { user ->
            // 写本地 session：让现有 UI 流（currentUser/session）能拿到当前用户
            context.dataStore.edit { prefs ->
                val list = decode(prefs[Keys.USERS], userList, emptyList())
                val merged = if (list.any { it.id == user.id }) list.map { if (it.id == user.id) user else it } else list + user
                prefs[Keys.USERS] = encode(userList, merged)
                prefs[Keys.SESSION] = user.id
                prefs[Keys.LAST_ACCOUNT] = cleaned
            }
        }
        result
    }

    fun isValidEmail(value: String): Boolean =
        value.isNotBlank() && android.util.Patterns.EMAIL_ADDRESS.matcher(value).matches()

    suspend fun login(account: String, password: String): Result<User> = withContext(Dispatchers.IO) {
        val key = account.trim()
        if (key.isEmpty() || password.isEmpty()) return@withContext Result.failure(IllegalArgumentException("请输入账号和密码"))
        // 客户端先做密码字符集校验，含中文/非法字符直接拒绝，避免无谓网络 IO。
        // 登录失败一律提示"账号或密码错误"（用户要求），不暴露具体规则细节。
        if (!isValidPassword(password)) return@withContext Result.failure(IllegalArgumentException("账号或密码错误"))

        // 调 Worker /auth/login 验证账号密码并缓存登录态
        val emailKey = if (isValidEmail(key)) key.lowercase() else key.lowercase()
        val raw = AuthApi.login(context, emailKey, password)
        // 服务端返回的任何登录失败也统一成"账号或密码错误"，避免暴露
        // "user_not_found / wrong_password" 等内部错误（用户要求统一提示）。
        val result = when {
            raw.isFailure -> Result.failure(IllegalArgumentException("账号或密码错误"))
            else -> raw
        }
        result.onSuccess { user ->
            context.dataStore.edit { prefs ->
                val list = decode(prefs[Keys.USERS], userList, emptyList())
                // 服务端返回的 User 不带 avatarUri（头像是独立同步的），
                // 若直接整条覆盖会把本地已恢复的 base64 头像清掉，
                // 导致「换头像→重登就没了」。所以这里显式保留本地 avatarUri。
                val localAvatar = list.firstOrNull { it.id == user.id }?.avatarUri
                val mergedUser = if (localAvatar.isNullOrBlank()) user
                                 else user.copy(avatarUri = localAvatar)
                val merged = if (list.any { it.id == user.id }) list.map { if (it.id == user.id) mergedUser else it } else list + mergedUser
                prefs[Keys.USERS] = encode(userList, merged)
                prefs[Keys.SESSION] = user.id
                prefs[Keys.LAST_ACCOUNT] = user.email
            }
            // 登录成功后从服务器拉取头像、追番、观看记录（不阻塞登录 UI）
            GlobalScope.launch(Dispatchers.IO) {
                runCatching { SyncManager.pullAll(context) }
                // 把服务端权威资料（昵称 + 头像）写回本地，
                // 重装/换机后重新登录即可恢复用户改过的昵称与头像。
                runCatching { syncServerProfileToLocal() }
            }
        }
        result
    }

    // 扫码登录用已下发的合法登录令牌接管会话（不调 /auth/login）。
    //
    // 与 [login] 的区别：不校验账号密码，直接信任扫码确认后下发的 token。
    // 落盘逻辑与 [login] 完全一致（USERS / SESSION / LAST_ACCOUNT），
    // 并保留本地已恢复的头像；登录后拉取会员状态 + 云端资料。
    suspend fun loginByQrToken(email: String, token: String, nickname: String): Result<User> = withContext(Dispatchers.IO) {
        val cleaned = email.trim().lowercase()
        val user = User(
            id = cleaned,
            username = cleaned,
            email = cleaned,
            passwordHash = "",
            nickname = nickname.takeIf { it.isNotBlank() } ?: cleaned.substringBefore("@"),
            isAdmin = false
        )
        // 1) 写入 AuthApi 登录态（HMAC token）
        AuthApi.adoptToken(context, token, cleaned, user.nickname)
        // 2) 写入本地 users / session（与 login 同款，保留本地头像）
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.USERS], userList, emptyList())
            val localAvatar = list.firstOrNull { it.id == user.id }?.avatarUri
            val mergedUser = if (localAvatar.isNullOrBlank()) user else user.copy(avatarUri = localAvatar)
            val merged = if (list.any { it.id == user.id }) list.map { if (it.id == user.id) mergedUser else it } else list + mergedUser
            prefs[Keys.USERS] = encode(userList, merged)
            prefs[Keys.SESSION] = user.id
            prefs[Keys.LAST_ACCOUNT] = cleaned
        }
        // 3) 会员状态以服务端为准（扫码确认只下发 token，不含会员档位）
        runCatching { MemberShip.verify(context) }
        // 4) 后台拉取头像 / 追番 / 观看记录 + 服务端权威资料回写
        GlobalScope.launch(Dispatchers.IO) {
            runCatching { SyncManager.pullAll(context) }
            runCatching { syncServerProfileToLocal() }
        }
        Result.success(user)
    }

    suspend fun logout() {
        AuthApi.clear(context)
        // 不清 MemberShip 本地激活记录：重新登录后本地还有激活码，
        // verify 会用当前账号 + 本地 code 去服务器校验。
        // - 同账号 → 验证通过，会员恢复
        // - 不同账号 → Worker 返回 device_mismatch，verify 自动清缓存
        context.dataStore.edit {
            it.remove(Keys.SESSION)
            it.remove(Keys.LAST_ACCOUNT)
        }
    }


    suspend fun updateProfile(
        userId: String,
        nickname: String? = null,
        avatarUri: String? = null,
        email: String? = null,
        username: String? = null
    ): Result<Unit> {
        var failure: Throwable? = null
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.USERS], userList, emptyList())
            val nextUsername = username?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (nextUsername != null) {
                if (list.any { it.id != userId && (it.username.equals(nextUsername, true) || it.email.equals(nextUsername, true)) }) {
                    failure = IllegalArgumentException("该账号已被占用")
                    return@edit
                }
            }
            val nextEmail = email?.trim()?.lowercase()
            if (!nextEmail.isNullOrEmpty() && !isValidEmail(nextEmail)) {
                failure = IllegalArgumentException("请输入有效的邮箱地址")
                return@edit
            }
            if (!nextEmail.isNullOrEmpty() && list.any { it.id != userId && it.email.equals(nextEmail, true) }) {
                failure = IllegalArgumentException("该邮箱已被占用")
                return@edit
            }
            prefs[Keys.USERS] = encode(userList, list.map {
                if (it.id == userId) {
                    it.copy(
                        nickname = nickname?.trim()?.takeIf { n -> n.isNotEmpty() } ?: it.nickname,
                        avatarUri = avatarUri ?: it.avatarUri,
                        email = nextEmail ?: it.email,
                        username = nextUsername ?: it.username
                    )
                } else it
            })
        }
        // 头像变更 → 上传到服务器
        if (failure == null && avatarUri != null) {
            GlobalScope.launch(Dispatchers.IO) {
                runCatching { SyncManager.pushAvatar(context, avatarUri) }
            }
        }
        // 昵称变更 → 上传到服务器账号记录。
        // 只写本地的话，重装/重登会变回服务端的旧昵称（注册时写死的邮箱前缀）。
        if (failure == null && !nickname.isNullOrBlank()) {
            GlobalScope.launch(Dispatchers.IO) {
                runCatching { SyncManager.pushNickname(context, nickname) }
            }
        }
        // 邮箱变更不走这里上传：/auth/email 成功后 Worker 会换发
        // 新 token（旧 token 内嵌旧邮箱、改完即失效），必须由 repo.changeEmail
        // 同步接管会话；fire-and-forget 上传会把用户踢下线。
        return failure?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    suspend fun changePassword(userId: String, oldPassword: String, newPassword: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            // 改密码已真实接入：调 Worker /auth/password（token 鉴权）。
            // Worker 需部署配套接口（见交付的 Worker 补丁文件）；未部署时明确
            // 提示「服务器暂未开通」，不再出现「暂不支持」死文案。
            AuthApi.changePassword(context, oldPassword, newPassword)
        }

    // 服务端更改邮箱：调 Worker /auth/email（token 鉴权）。
    // 成功后 Worker 换发新 token，AuthApi 内部已无感接管会话。
    suspend fun changeEmail(newEmail: String): Result<Unit> = withContext(Dispatchers.IO) {
        AuthApi.changeEmail(context, newEmail)
    }

    // 启动时调用：用缓存的 token 调 Worker /auth/verify 验证登录态。
    // - token 失效（业务错误）→ 自动登出
    // - 网络异常 + 7 天宽限期内 → 维持登录态
    // - 网络异常 + 超过 7 天 → 维持现状（AppViewModel 各页面会再触发 verify）
    suspend fun bootstrapSession() = withContext(Dispatchers.IO) {
        val token = AuthApi.token(context) ?: return@withContext
        val ok = AuthApi.verify(context)
        if (!ok) {
            // token 失效，清掉本地登录态
            AuthApi.clear(context)
            context.dataStore.edit { it.remove(Keys.SESSION) }
            return@withContext
        }
        // verify 成功后把服务端权威资料回写本地：
        // - nickname —— 用户改过的昵称存在服务端账号记录里，
        // 换机/重装/重登都要以服务端为准，否则显示的是注册时的邮箱前缀。
        // - avatar   —— 拉回头像 base64 并补进 user.avatarUri。
        runCatching { SyncManager.pullAll(context) }
        runCatching { syncServerProfileToLocal() }
    }

    // 把服务端权威资料（昵称 + 头像）合并进本地用户记录。
    //
    // 策略：服务端有的字段才覆盖，本地已有的头像不被空值清掉。
    // 这样「改了昵称/头像 → 卸载重装 → 重新登录」也能恢复成用户改过的样子。
    private suspend fun syncServerProfileToLocal() {
        val email = AuthApi.currentEmail(context) ?: return
        val serverNick = AuthApi.currentNickname(context)
        val serverAvatar = SyncManager.getSyncedAvatar(context)
        if (serverNick.isNullOrBlank() && serverAvatar.isNullOrBlank()) return
        runCatching {
            context.dataStore.edit { prefs ->
                val list = decode(prefs[Keys.USERS], userList, emptyList())
                val idx = list.indexOfFirst { it.email.equals(email, ignoreCase = true) }
                if (idx < 0) return@edit
                val cur = list[idx]
                val next = cur.copy(
                    nickname = serverNick?.takeIf { it.isNotBlank() } ?: cur.nickname,
                    avatarUri = serverAvatar?.takeIf { it.startsWith("data:") } ?: cur.avatarUri
                )
                if (next != cur) {
                    prefs[Keys.USERS] = encode(userList, list.toMutableList().also { it[idx] = next })
                }
            }
        }
    }

    suspend fun toggleFavorite(resourceId: String, userId: String) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.FAVORITES], favoriteList, emptyList())
            val existing = list.firstOrNull { it.resourceId == resourceId && it.userId == userId }
            prefs[Keys.FAVORITES] = encode(
                favoriteList,
                if (existing != null) list - existing else list + Favorite(resourceId = resourceId, userId = userId)
            )
        }
    }

    suspend fun addResource(item: ResourceItem) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.RESOURCES], resourceList, emptyList())
            prefs[Keys.RESOURCES] = encode(resourceList, listOf(item) + list)
        }
    }

    suspend fun updateResource(item: ResourceItem) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.RESOURCES], resourceList, emptyList())
            prefs[Keys.RESOURCES] = encode(resourceList, list.map { if (it.id == item.id) item else it })
        }
    }

    suspend fun deleteResource(id: String) {        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.RESOURCES], resourceList, emptyList())
            prefs[Keys.RESOURCES] = encode(resourceList, list.filterNot { it.id == id })
            val favs = decode(prefs[Keys.FAVORITES], favoriteList, emptyList())
            prefs[Keys.FAVORITES] = encode(favoriteList, favs.filterNot { it.resourceId == id })
        }
    }

    suspend fun incrementDownloadCount(id: String) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.RESOURCES], resourceList, emptyList())
            prefs[Keys.RESOURCES] = encode(resourceList, list.map {
                if (it.id == id) it.copy(downloadCount = it.downloadCount + 1) else it
            })
        }
    }

    suspend fun addCategory(name: String, kind: String): Result<Category> = withContext(Dispatchers.IO) {
        val cleaned = name.trim()
        if (cleaned.isEmpty()) return@withContext Result.failure(IllegalArgumentException("分类名称不能为空"))
        var created: Category? = null
        var failure: Throwable? = null
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.CATEGORIES], categoryList, emptyList())
            if (list.any { it.name.equals(cleaned, ignoreCase = true) }) {
                failure = IllegalArgumentException("该分类已存在")
                return@edit
            }
            val category = Category(name = cleaned, kind = kind)
            created = category
            prefs[Keys.CATEGORIES] = encode(categoryList, list + category)
        }
        failure?.let { Result.failure(it) } ?: Result.success(created!!)
    }

    suspend fun deleteCategory(id: String) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.CATEGORIES], categoryList, emptyList())
            prefs[Keys.CATEGORIES] = encode(categoryList, list.filterNot { it.id == id })
            val res = decode(prefs[Keys.RESOURCES], resourceList, emptyList())
            prefs[Keys.RESOURCES] = encode(resourceList, res.map {
                if (it.categoryId == id) it.copy(categoryId = CATEGORY_ALL) else it
            })
        }
    }

    suspend fun upsertDownload(item: DownloadItem) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.DOWNLOADS], downloadList, emptyList())
            val idx = list.indexOfFirst { it.id == item.id }
            val updated = if (idx >= 0) list.toMutableList().also { it[idx] = item } else list + item
            prefs[Keys.DOWNLOADS] = encode(downloadList, updated)
        }
    }

    suspend fun removeDownload(id: String) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.DOWNLOADS], downloadList, emptyList())
            prefs[Keys.DOWNLOADS] = encode(downloadList, list.filterNot { it.id == id })
        }
    }

    suspend fun removeAllDownloads(deleteLocalFiles: Boolean) {
        val list = withContext(Dispatchers.IO) {
            var snapshot: List<DownloadItem> = emptyList()
            context.dataStore.edit { prefs ->
                snapshot = decode(prefs[Keys.DOWNLOADS], downloadList, emptyList())
                prefs[Keys.DOWNLOADS] = encode(downloadList, emptyList())
            }
            snapshot
        }
        if (deleteLocalFiles) {
            withContext(Dispatchers.IO) {
                list.mapNotNull { it.localPath }.forEach { path ->
                    runCatching { File(path).takeIf { it.exists() }?.delete() }
                }
            }
        }
    }

    suspend fun upsertUpload(item: UploadTask) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.UPLOADS], uploadList, emptyList())
            val idx = list.indexOfFirst { it.id == item.id }
            val updated = if (idx >= 0) list.toMutableList().also { it[idx] = item } else list + item
            prefs[Keys.UPLOADS] = encode(uploadList, updated)
        }
    }

    suspend fun removeUpload(id: String) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[Keys.UPLOADS], uploadList, emptyList())
            prefs[Keys.UPLOADS] = encode(uploadList, list.filterNot { it.id == id })
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = decode(prefs[Keys.SETTINGS], AppSettings.serializer(), AppSettings())
            prefs[Keys.SETTINGS] = encode(AppSettings.serializer(), transform(current))
        }
    }

    suspend fun downloadDirectory(custom: String = ""): File = withContext(Dispatchers.IO) {
        val fallback = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        if (!fallback.exists()) fallback.mkdirs()
        if (custom.isBlank() || custom.startsWith("content:", true)) return@withContext fallback
        val dir = File(custom)
        if (!dir.exists()) dir.mkdirs()
        if (dir.exists() && dir.canWrite()) dir else fallback
    }

    // 同步版下载目录解析（不建目录、不做 IO 阻塞等待）。
    // 供清理临时文件这类「拿个路径就行」的场景使用，避免多一次协程切换。
    fun downloadDirectorySync(custom: String = ""): File {
        val fallback = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        if (custom.isBlank() || custom.startsWith("content:", true)) return fallback
        val dir = File(custom)
        return if (dir.exists() || dir.mkdirs()) dir else fallback
    }

    fun exportToPickedTree(file: File, treeUri: String): Boolean {
        if (!treeUri.startsWith("content:", true) || !file.exists()) return false
        return runCatching {
            val tree = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, android.net.Uri.parse(treeUri))
                ?: return false
            val existing = tree.findFile(file.name)
            val dest = existing ?: tree.createFile(guessExportMime(file.name), file.name) ?: return false
            context.contentResolver.openOutputStream(dest.uri, "wt")?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            } ?: return false
            true
        }.getOrDefault(false)
    }

    private fun guessExportMime(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    suspend fun uniqueTarget(dir: File, fileName: String): File = withContext(Dispatchers.IO) {
        val safe = FastDownloader.sanitize(fileName.ifBlank { UUID.randomUUID().toString() })
        var target = File(dir, safe)
        if (!target.exists()) return@withContext target
        val stem = safe.substringBeforeLast('.', safe)
        val ext = if (safe.contains('.')) "." + safe.substringAfterLast('.') else ""
        var i = 1
        while (target.exists()) {
            target = File(dir, "$stem ($i)$ext")
            i++
        }
        target
    }
}
