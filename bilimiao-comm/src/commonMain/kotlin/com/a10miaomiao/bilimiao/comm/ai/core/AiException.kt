package com.a10miaomiao.bilimiao.comm.ai.core

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class AiErrorKind {
    NOT_CONFIGURED,
    AUTH,
    FORBIDDEN,
    RATE_LIMIT,
    TIMEOUT,
    NETWORK,
    SERVER,
    BAD_REQUEST,
    CONTEXT_TOO_LONG,
    PARSE,
    INVALID_INPUT,
    CANCELLED,
    UNKNOWN,
}

class AiException(
    val kind: AiErrorKind,
    override val message: String,
    val retryable: Boolean = kind in setOf(
        AiErrorKind.NETWORK,
        AiErrorKind.TIMEOUT,
        AiErrorKind.SERVER,
        AiErrorKind.RATE_LIMIT,
    ),
    cause: Throwable? = null,
) : Exception(message, cause) {

    fun toUserMessage(): String = when (kind) {
        AiErrorKind.NOT_CONFIGURED -> "AI 尚未配置：$message"
        AiErrorKind.AUTH -> "API Key 无效或已过期（401）。请到「设置 → AI 设置」重新填写。"
        AiErrorKind.FORBIDDEN -> "当前 API Key 无权使用该模型或服务（403）。$message"
        AiErrorKind.RATE_LIMIT -> "请求过于频繁或已达到额度上限（429）。请稍后重试，或在设置中查看用量。"
        AiErrorKind.TIMEOUT -> "AI 请求超时。请检查网络，或调大设置中的超时时间。"
        AiErrorKind.NETWORK -> "无法连接 AI 服务：$message"
        AiErrorKind.SERVER -> "AI 服务暂时异常（$message）。可以稍后重试。"
        AiErrorKind.BAD_REQUEST -> "AI 请求参数无效：$message"
        AiErrorKind.CONTEXT_TOO_LONG -> "发送的数据超出模型上下文限制。请减少评论/弹幕数量，或更换上下文更大的模型。"
        AiErrorKind.PARSE -> "AI 返回内容无法解析：$message"
        AiErrorKind.INVALID_INPUT -> message
        AiErrorKind.CANCELLED -> "请求已取消"
        AiErrorKind.UNKNOWN -> "AI 请求失败：$message"
    }

    companion object {
        fun notConfigured(message: String) = AiException(AiErrorKind.NOT_CONFIGURED, message)

        fun fromThrowable(
            throwable: Throwable,
            context: String = "AI 请求",
        ): AiException {
            if (throwable is CancellationException) {
                return AiException(AiErrorKind.CANCELLED, "请求已取消", cause = throwable)
            }
            if (throwable is AiException) return throwable
            val message = throwable.message ?: throwable::class.simpleName ?: "未知错误"
            val lower = message.lowercase()
            val kind = when {
                "timeout" in lower || "timed out" in lower -> AiErrorKind.TIMEOUT
                "unable to resolve host" in lower ||
                    "connect" in lower ||
                    "connection" in lower ||
                    "network" in lower ||
                    "failed to connect" in lower -> AiErrorKind.NETWORK
                else -> AiErrorKind.UNKNOWN
            }
            return AiException(
                kind = kind,
                message = "$context：$message",
                cause = throwable,
            )
        }

        fun fromHttpStatus(
            status: Int,
            responseBody: String,
            context: String = "AI 服务",
        ): AiException {
            val serverMessage = extractErrorMessage(responseBody)
            val kind = when (status) {
                400 -> if (
                    "context" in serverMessage.lowercase() ||
                    "too long" in serverMessage.lowercase() ||
                    "maximum context" in serverMessage.lowercase() ||
                    "token" in serverMessage.lowercase() && "exceed" in serverMessage.lowercase()
                ) {
                    AiErrorKind.CONTEXT_TOO_LONG
                } else {
                    AiErrorKind.BAD_REQUEST
                }
                401 -> AiErrorKind.AUTH
                403 -> AiErrorKind.FORBIDDEN
                408 -> AiErrorKind.TIMEOUT
                409, 425, 500, 502, 503, 504 -> AiErrorKind.SERVER
                413 -> AiErrorKind.CONTEXT_TOO_LONG
                429 -> AiErrorKind.RATE_LIMIT
                else -> AiErrorKind.UNKNOWN
            }
            return AiException(
                kind = kind,
                message = "$context 返回 HTTP $status" +
                    serverMessage.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty(),
            )
        }

        private fun extractErrorMessage(body: String): String {
            if (body.isBlank()) return ""
            return runCatching {
                val root = Json.parseToJsonElement(body).jsonObject
                val error = root["error"]
                when (error) {
                    is JsonObject -> error["message"]?.jsonPrimitive?.content
                    null -> root["message"]?.jsonPrimitive?.content
                    else -> error.toString()
                }
            }.getOrNull()
                ?.replace(Regex("sk-[A-Za-z0-9_-]+"), "[已隐藏]")
                ?.replace(Regex("oc_sk_[A-Za-z0-9_-]+"), "[已隐藏]")
                ?.take(300)
                .orEmpty()
        }
    }
}
