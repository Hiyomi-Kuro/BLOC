package com.a10miaomiao.bilimiao.comm.ai.core

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode

/**
 * AI 专用 HTTP 客户端。
 *
 * 与 BLOC 的 `MiaoHttp` 完全独立：不携带 B 站 Cookie、buvid、Referer、登录信息。
 * 只由 AI Provider 使用。
 */
class AiHttpClient {
    val client: HttpClient = HttpClient {
        install(HttpTimeout) {
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 300_000
            requestTimeoutMillis = 300_000
        }
        expectSuccess = false
    }

    companion object {
        const val USER_AGENT = "BLOC-AI/2.5.4 (Android; Kotlin Multiplatform)"
    }
}

internal fun HttpStatusCode.isRetryableHttpStatus(): Boolean =
    value == 408 || value == 425 || value == 429 || value >= 500

internal fun sanitizeAiErrorText(text: String): String = text
    .replace(Regex("(?i)bearer\\s+[A-Za-z0-9._\\-]+"), "Bearer [已隐藏]")
    .replace(Regex("oc_sk_[A-Za-z0-9_\\-]+"), "[已隐藏]")
    .replace(Regex("sk-[A-Za-z0-9_\\-]+"), "[已隐藏]")
    .take(500)

internal fun headerValue(headers: io.ktor.http.Headers, name: String): String =
    headers[name].orEmpty()
