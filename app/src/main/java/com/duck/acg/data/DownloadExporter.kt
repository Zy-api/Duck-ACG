package com.duck.acg.data

import kotlinx.serialization.json.Json

// 下载记录导出（CSV / JSON）。
//
// CSV 会写入 UTF-8 BOM —— 否则 Excel 用本地编码打开会把中文显示成乱码，
// 这是导出中文表格最常见的坑。
object DownloadExporter {

    private val json = Json { prettyPrint = true }

    // CSV 字段转义：含逗号、引号、换行时用双引号包裹，内部引号翻倍。
    private fun escape(value: String): String {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuote) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }

    private fun formatTime(epochMillis: Long): String {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
        return fmt.format(java.util.Date(epochMillis))
    }

    // 生成 CSV 内容（含 BOM）。
    fun toCsv(items: List<DownloadItem>): String {
        val builder = StringBuilder()
        builder.append('\uFEFF')   // UTF-8 BOM，保证 Excel 正确识别中文
        builder.append("文件名,状态,进度,已下载(字节),总大小(字节),类型,本地路径,来源,创建时间\n")
        items.forEach { item ->
            builder.append(escape(item.title)).append(',')
            builder.append(escape(statusLabel(item.status))).append(',')
            builder.append(item.progress).append("%,")
            builder.append(item.transferredBytes).append(',')
            builder.append(item.totalBytes).append(',')
            builder.append(escape(item.kind)).append(',')
            builder.append(escape(item.localPath.orEmpty())).append(',')
            builder.append(escape(item.sourceUrl.orEmpty())).append(',')
            builder.append(escape(formatTime(item.createdAt))).append('\n')
        }
        return builder.toString()
    }

    fun toJson(items: List<DownloadItem>): String =
        json.encodeToString(kotlinx.serialization.builtins.ListSerializer(DownloadItem.serializer()), items)

    private fun statusLabel(status: String): String = when (status) {
        STATUS_QUEUED -> "等待中"
        STATUS_RUNNING -> "下载中"
        STATUS_PAUSED -> "已暂停"
        STATUS_COMPLETED -> "已完成"
        STATUS_FAILED -> "失败"
        else -> status
    }
}
