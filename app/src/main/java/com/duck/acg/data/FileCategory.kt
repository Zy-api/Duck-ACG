package com.duck.acg.data

// 下载文件的类型归类。
//
// 用于「下载完成后自动归类」：按扩展名把文件移进对应的中文子目录，
// 避免所有文件平铺在下载根目录里难以查找。
//
// 归类只在 [com.duck.acg.AppViewModel] 的完成收尾阶段进行，
// 且 BT（落盘是目录）与 HLS（有临时分片目录）不参与，以免破坏续传。
enum class FileCategory(val dirName: String) {
    VIDEO("视频"),
    MUSIC("音乐"),
    IMAGE("图片"),
    DOCUMENT("文档"),
    INSTALLER("安装包"),
    ARCHIVE("压缩包"),
    OTHER("其他");

    companion object {
        // 按文件名后缀判定归类，未知后缀归入 [OTHER]。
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

        // 从视频条目推导「动漫名」文件夹名，用于二级归类：
        //   视频/仙逆/仙逆 第1集.mp4
        //
        // @param seriesTitle 追番下载带的剧名（如「仙逆」），优先使用
        // @param fileName    落盘文件名（如「仙逆 第12集.mp4」），无剧名时从中提取
        //
        // 提取规则（无 seriesTitle 时）：去掉扩展名 → 去掉末尾的「第N集/话/期」、
        // 纯数字集数、「EP12」等常见集数后缀 → 得到剧名。最后统一清理文件系统非法字符。
        fun animeFolderName(seriesTitle: String?, fileName: String): String {
            val raw = if (!seriesTitle.isNullOrBlank()) {
                seriesTitle
            } else {
                val nameOnly = fileName.substringBeforeLast('.', fileName)
                // 去掉常见集数后缀：第12集 / 第12话 / 第12期 / EP12 / 12 / 12集 等
                val trimmed = Regex(
                    """[ _\-—]*第?\s*\d+\s*(集|话|期)?[ _\-—]*$""",
                    RegexOption.IGNORE_CASE
                ).replace(nameOnly, "")
                val epTrimmed = Regex("""[ _\-—]*EP\.?\s*\d+[ _\-—]*$""", RegexOption.IGNORE_CASE)
                    .replace(trimmed, "")
                epTrimmed.trim().ifBlank { nameOnly.trim() }
            }
            // 清理文件名非法字符（Windows / Linux / Android 通用）
            val cleaned = raw.trim()
                .replace(Regex("""[\\/:*?"<>|]"""), "")
                .replace('\n', ' ').replace('\r', ' ').trim()
            return cleaned.ifBlank { "未分类" }
        }
    }
}
