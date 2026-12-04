package com.duck.acg.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

// Sends one-time passwords to a real mailbox through the EmailJS REST API.
// The template variables are filled with several alias names so the message body
// renders regardless of which placeholder the remote template uses.
object EmailOtpSender {

    private const val ENDPOINT = "https://api.emailjs.com/api/v1.0/email/send"
    private const val SERVICE_ID = "service_xvyoopg"
    private const val TEMPLATE_ID = "template_3a4i94q"
    private const val PUBLIC_KEY = "obSLMQ90Bg1-DB-2d"
    private const val ACCESS_TOKEN = "9YNSU__q9lOzgEJeIejcY"

    suspend fun send(toEmail: String, code: String, validMinutes: Int = 10): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("email", toEmail)
                    put("to_email", toEmail)
                    put("user_email", toEmail)
                    put("code", code)
                    put("passcode", code)
                    put("otp", code)
                    put("verification_code", code)
                    put("message", "您的验证码是 $code，$validMinutes 分钟内有效。")
                    put("time", "$validMinutes")
                }
                val payload = buildJsonObject {
                    put("service_id", SERVICE_ID)
                    put("template_id", TEMPLATE_ID)
                    put("user_id", PUBLIC_KEY)
                    put("accessToken", ACCESS_TOKEN)
                    put("template_params", params)
                }

                val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                    // EmailJS 在严格模式下要求请求带有 Origin/Referer 才会以浏览器模式校验密钥
                    setRequestProperty("Origin", "https://dashboard.emailjs.com")
                    setRequestProperty("Referer", "https://dashboard.emailjs.com/")
                }
                try {
                    connection.outputStream.use {
                        it.write(payload.toString().toByteArray(Charsets.UTF_8))
                    }
                    val status = connection.responseCode
                    val detail = (if (status in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader()
                        ?.use { reader -> reader.readText() }
                        ?.trim()
                        .orEmpty()
                    if (status in 200..299) {
                        Result.success(Unit)
                    } else {
                        Result.failure(IllegalStateException(describe(status, detail)))
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (t: Throwable) {
                Result.failure(IllegalStateException("网络异常，无法发送验证码，请检查网络后重试"))
            }
        }

    private fun describe(status: Int, detail: String): String {
        val hint = when (status) {
            400 -> "邮件服务参数有误"
            401, 403 -> "邮件服务密钥无效或无访问权限"
            429 -> "发送过于频繁，请稍后再试"
            550 -> "目标邮箱不可达，请确认邮箱地址是否正确"
            else -> "验证码发送失败（HTTP $status）"
        }
        val extra = detail.take(120).ifBlank { "请稍后重试" }
        return "$hint：$extra"
    }
}
