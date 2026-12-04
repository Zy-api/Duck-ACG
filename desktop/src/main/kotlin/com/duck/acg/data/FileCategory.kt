package com.duck.acg.data

/**
 * 下载文件的类型归类。
 *
 * 用于「下载完成后自动归类」：按扩展名把文件移进对应的中文子目录，
 * 避免所有文件平铺在下载根目录里难以查找。
 *
 * 归类只在 [com.duck.acg.AppViewModel] 的完成收尾阶段进行，
 * 且 BT（落盘是目录）与 HLS（有临时分片目录）不参与，以免破坏续传。
 */
enum class FileCategory(val dirName: String) {
    VIDEO("视频"),
    MUSIC("音乐"),
    IMAGE("图片"),
    DOCUMENT("文档"),
    INSTALLER("安装包"),
    ARCHIVE("压缩包"),
    OTHER("其他");

    companion object {
        /** 按文件名后缀判定归类，未知后缀归入 [OTHER]。 */
        fun of(fileName: String): FileCategory {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m4v", "rmvb", "wmv" -> VIDEO
                "mp3", "wav", "flac", "aac", "m4a", "ogg", "wma", "ape" -> MUSIC
                "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg" -> IMAGE
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
                "txt", "md", "csv", "json", "xml", "epub" -> DOCUMENT
                "apk", "exe", "msi", "dmg", "deb", "ipa", "apks", "xapk" -> INSTALLER
                "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso" -> ARCHIVE
                else -> OTHER
            }
        }
    }
}
