package com.duck.acg.data

import kotlinx.serialization.Serializable
import java.util.UUID

const val CATEGORY_ALL = "all"

@Serializable
data class User(
    val id: String = UUID.randomUUID().toString(),
    val username: String,
    val email: String = "",
    val passwordHash: String,
    val nickname: String,
    val avatarUri: String? = null,
    val isAdmin: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class Category(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: String, // ALL / APP / PC
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class ResourceItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    val categoryId: String = CATEGORY_ALL,
    val fileName: String,
    val fileSize: Long = 0L,
    val mimeType: String = "application/octet-stream",
    val uri: String? = null,
    val uploaderId: String = "",
    val uploaderName: String = "",
    val downloadCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class Favorite(
    val id: String = UUID.randomUUID().toString(),
    val resourceId: String,
    val userId: String,
    val createdAt: Long = System.currentTimeMillis()
)

const val STATUS_QUEUED = "QUEUED"
const val STATUS_RUNNING = "RUNNING"
const val STATUS_PAUSED = "PAUSED"
const val STATUS_COMPLETED = "COMPLETED"
const val STATUS_FAILED = "FAILED"

@Serializable
data class DownloadItem(
    val id: String = UUID.randomUUID().toString(),
    val resourceId: String,
    val title: String,
    val status: String = STATUS_QUEUED,
    val progress: Int = 0,
    val totalBytes: Long = 0L,
    val transferredBytes: Long = 0L,
    val localPath: String? = null,
    val sourceUrl: String? = null,
    val sha256: String? = null,
    val error: String? = null,
    // 下载源类型，取值见 [MediaKind]。默认 DIRECT，兼容旧数据。
    val kind: String = "DIRECT",
    // HLS 实际使用的 media playlist 地址（master 会下钻一层），便于排障与续传。
    val mediaUrl: String? = null,
    // HLS 已完成分片数（仅用于 UI 展示；真正的续传依据是磁盘临时目录）。
    val segDone: Int = 0,
    // HLS 分片总数。
    val segTotal: Int = 0,
    // 防盗链请求头（JSON 序列化的 Map<String,String>），HLS 下载时透传。
    val headersJson: String? = null,
    // BT 任务被选中下载的文件 index 列表（JSON 数组；null = 全选）。
    val btFilesJson: String? = null,
    // 直链下载时服务器返回的 ETag，用于断点续传校验。
    val etag: String? = null,
    // 直链下载时服务器返回的 Last-Modified，与 ETag 一起校验文件是否变化。
    val lastModified: String? = null,
    // 队列优先级，越大越先下载。0 = 默认（按入队顺序）。
    val priority: Int = 0,
    // 单任务线程数覆盖；0 = 跟随全局设置 downloadThreads。
    val perTaskThreads: Int = 0,
    // 自动归类后落到的子目录名（如「视频」）；null = 未归类。
    val categoryName: String? = null,
    // WebDAV 远程路径（上传任务的目标 / 下载任务的来源）。
    val remotePath: String? = null,
    // 任务方向：DOWNLOAD / UPLOAD。
    val direction: String = "DOWNLOAD",
    val createdAt: Long = System.currentTimeMillis(),
    // 追番下载分组用的剧名（如「仙逆」）。
    // 只有从播放页「下载」进来的番剧任务才有值；普通下载为 null。
    // 有值时下载管理页按剧名折叠成分类卡片。
    val seriesTitle: String? = null,
    // 该集在剧里的序号（1 起）。用于分类页内「从小到大」排序。
    val episodeIndex: Int = 0,
    // 集名（如「第12集」），UI 直接展示。
    val episodeName: String? = null,
    // 该剧的封面图地址（dongpian poster / ZEY 封面），分类卡片左侧展示。
    val coverUrl: String? = null
)

@Serializable
data class UploadTask(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val fileSize: Long = 0L,
    val categoryId: String = CATEGORY_ALL,
    val uri: String,
    val status: String = STATUS_QUEUED,
    val progress: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

const val THEME_DEFAULT = "default"
const val THEME_MATERIAL3 = "material3"
const val THEME_MIUIX = "miuix"
const val THEME_IOS = "ios"
const val THEME_SYSTEM = THEME_DEFAULT
const val THEME_LIGHT = THEME_MATERIAL3
const val THEME_DARK = THEME_MIUIX

fun themeStyleOf(theme: String): String = when (theme) {
    // 主题精简Material3 风格已从设置里删除，旧设置统一回落到默认（iOS）主题，
    // 避免老用户停留在已经无法选择的主题上。
    THEME_MATERIAL3, "light" -> THEME_IOS
    THEME_MIUIX, "dark" -> THEME_MIUIX
    THEME_IOS, "ios", "apple" -> THEME_IOS
    else -> THEME_DEFAULT
}

const val FONT_SMALL = "small"
const val FONT_STANDARD = "standard"
const val FONT_LARGE = "large"

// 弹窗样式：「默认」= 白卡+阴影（无模糊）；「blur」= 高斯模糊玻璃。
const val DIALOG_STYLE_DEFAULT = "default"
const val DIALOG_STYLE_BLUR = "blur"
// ---- 按钮颜色（设置页左侧图标 + 弹窗选中态的强调色）----
const val ACCENT_BLACK = "black"
const val ACCENT_BLUE = "blue"
fun accentColorOf(accent: String): String = if (accent == ACCENT_BLUE) ACCENT_BLUE else ACCENT_BLACK
// ---- 导航栏样式 ----
// 默认：白色卡片底栏，不悬浮，不显示「首页/下载/资源/我的」文字。
const val NAV_STYLE_DEFAULT = "default"
// 悬浮底栏：胶囊玻璃样式，悬浮于内容之上，显示文字标签。
const val NAV_STYLE_FLOATING = "floating"
fun navStyleOf(style: String): String = if (style == NAV_STYLE_FLOATING) NAV_STYLE_FLOATING else NAV_STYLE_DEFAULT
// ---- 画质增强档位（GPU 实时滤镜 + AI 超分，见 data/VideoEnhance.kt）----
const val VIDEO_ENHANCE_OFF = "off"
const val VIDEO_ENHANCE_STANDARD = "standard"
const val VIDEO_ENHANCE_STRONG = "strong"
const val VIDEO_ENHANCE_VIVID = "vivid"

// AI 超分档位（独立于上面的锐化档位）。
//
// 这是本项目的「重型」画质能力：用 LiteRT 逐帧跑一个自训练的 2 倍超分网络，
// 重建插值无法恢复的高频细节。因此它不是锐化档位的一个选项，
// 而是需要单独开关的能力——因为：
// - 占用 GPU/NPU 算力，低端机可能掉帧（设置页据机型能力动态禁用）；
// - 会让 APK 体积增加约 5.3 MB（推理运行时 + 模型）；
// - 与锐化档位可叠加使用（先超分、后锐化，效果最好）。
const val VIDEO_ENHANCE_SR = "sr"

// 档位中文名，供设置页展示。
fun videoEnhanceLabel(value: String): String = when (value) {
    VIDEO_ENHANCE_STANDARD -> "效率档"
    VIDEO_ENHANCE_STRONG, VIDEO_ENHANCE_VIVID, VIDEO_ENHANCE_SR -> "质量档"
    else -> "关闭"
}

// 档位一句话说明，供设置页副标题展示。
fun videoEnhanceHint(value: String): String = when (value) {
    VIDEO_ENHANCE_STANDARD -> "效率档：AI 超分 + 轻度锐化，省电优先，长时间播放发热小"
    VIDEO_ENHANCE_STRONG, VIDEO_ENHANCE_VIVID, VIDEO_ENHANCE_SR ->
        "质量档：AI 超分 + 强力锐化，细节最锐利，更耗电"
    else -> "使用原始画质，不做任何处理"
}

// 归一化到设置页实际提供的两档。
//
// 设置页只保留「效率档 / 质量档」，旧版本存过的 vivid（极致）、sr（AI 超分）
// 统一归到质量档，避免弹窗里出现没有任何一项被选中的状态。
fun effectiveVideoEnhance(value: String): String = when (value) {
    VIDEO_ENHANCE_STANDARD -> VIDEO_ENHANCE_STANDARD
    VIDEO_ENHANCE_STRONG, VIDEO_ENHANCE_VIVID, VIDEO_ENHANCE_SR -> VIDEO_ENHANCE_STRONG
    else -> VIDEO_ENHANCE_OFF
}

@Serializable
data class AppSettings(
    // 默认主题改为「默认主题」（= 原 iOS 风格，UI 上排第一）。
    val theme: String = THEME_IOS,
    val fontSize: String = FONT_STANDARD,
    // 弹窗模糊效果开关。默认开启（保留原来的玻璃模糊观感）。
    // 关闭后弹窗背景改为纯白色、不做任何模糊采样。
    val dialogBlur: Boolean = true,
    // 弹窗样式：DIALOG_STYLE_DEFAULT（白卡+阴影，无模糊）或
    // DIALOG_STYLE_BLUR（高斯模糊玻璃）。默认白卡。
    val dialogStyle: String = DIALOG_STYLE_DEFAULT,
    // 按钮颜色：ACCENT_BLACK（默认，图标/弹窗选中态变黑）或
    // ACCENT_BLUE（恢复跟随主题蓝）。
    val accentColor: String = ACCENT_BLACK,
    // 导航栏样式：NAV_STYLE_DEFAULT（默认，白色卡片、不悬浮、不显示文字）
    // 或 NAV_STYLE_FLOATING（悬浮底栏，胶囊玻璃样式带文字）。
    // 默认 NAV_STYLE_DEFAULT。
    val navStyle: String = NAV_STYLE_DEFAULT,
    val downloadNotifications: Boolean = true,
    val downloadDirectory: String = "",
    val downloadThreads: Int = 256,
    val simultaneousTasks: Int = 3,
    val backgroundManager: Boolean = true,
    val warnCellular: Boolean = true,
    // 下载完成后按文件类型自动归类到子目录（视频/音乐/图片/...）。
    val autoCategorize: Boolean = false,
    // 白天限速（KB/s）；<= 0 表示不限速。
    val daySpeedKbps: Int = -1,
    // 夜间限速（KB/s）；<= 0 表示不限速。
    val nightSpeedKbps: Int = -1,
    // 夜间时段起始小时（含），0-23。
    val nightStartHour: Int = 1,
    // 夜间时段结束小时（不含），0-23。
    val nightEndHour: Int = 7,
    // WebDAV 服务器地址（含协议与端口）。
    val webdavUrl: String = "",
    val webdavUser: String = "",
    val webdavPass: String = "",
    // WebDAV 默认远程目录。
    val webdavRemoteDir: String = "/",
    // 是否允许自签名证书（仅对 WebDAV 连接生效）。
    val allowSelfSignedCert: Boolean = false,
    // 硬件解码。默认开启：优先用设备硬解（省电、低延迟、4K 不卡）；
    // 遇到设备不支持的编码自动回退软解，避免黑屏。
    // 关闭后强制走软解（兼容性最好，但更耗电、高分辨率可能掉帧）。
    val hardwareDecoding: Boolean = true,
    // 画质增强预设档位。见 [VIDEO_ENHANCE_*] 常量：
    // off=关闭 / standard=标准 / strong=增强 / vivid=鲜艳
    // 底层用 Media3 Effect（GPU 实时渲染），不增加解码负担。
    val videoEnhance: String = VIDEO_ENHANCE_OFF,
    // 自动跳过片头/片尾。
    //
    // 默认关闭：跳过行为会直接改动播放位置，误伤成本高（比如把正片开头当片头跳掉）。
    // 用户必须在播放器里为某部剧手动标记过片头结束点，标记 + 开关同时满足才生效，
    // 所以即便默认开启也不会乱跳；但仍选择默认关，让用户明确知道这个能力存在。
    val skipIntroOutro: Boolean = true,
    // 追番更新提醒。
    //
    // 开启后：启动 App 时检查一次 + 后台每 6 小时检查一次，追的番有新集时发系统通知。
    // 默认开启：这是追番功能的既定预期（追了就该被通知），且通知本身
    // 是可关闭的（独立通道 `anime_update`），用户想安静直接在系统里关掉即可。
    val animeUpdateNotify: Boolean = true,
    // 侧滑返回（跟手）。
    //
    // 开启后，所有可返回的页面都支持从屏幕右缘向左拖动返回：
    // 拖动过程中页面跟手位移 + 圆角裁切（圆角半径自动读取本机屏幕圆角），
    // 松手按拖动距离/速度决定「回弹」还是「退出」。
    //
    // 默认关闭：侧滑返回会和「屏幕左缘/右缘的系统返回手势」以及页面内
    // 自身的横向滚动、轮播、进度条拖动抢事件；不同 ROM 的冲突表现还不一样。
    // 让用户主动开启，而不是默认塞给他。
    val swipeBack: Boolean = false,
    // 自动进入画中画：切到后台（按 Home / 切出 App）时，若正在播放视频，
    // 自动进入系统画中画小窗继续播放。
    // 默认关闭：用户没主动开之前保持原来的「切后台即暂停」行为，不擅自弹小窗。
    val autoPip: Boolean = false
)
