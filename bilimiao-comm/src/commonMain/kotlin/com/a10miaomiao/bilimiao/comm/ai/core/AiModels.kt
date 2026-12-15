package com.a10miaomiao.bilimiao.comm.ai.core

import kotlinx.serialization.Serializable

/**
 * AI 功能分区。
 *
 * 每个功能可以独立选择模型，避免评论分析、知识库整理、搜索意图解析互相抢占/混用模型。
 */
@Serializable
enum class AiFeature(val label: String) {
    ANALYSIS("弹幕/评论分析"),
    KNOWLEDGE("知识库整理"),
    SEARCH("智能搜索"),
    RECOMMENDATION("智能推荐"),
    GENERAL("通用对话");

    companion object {
        fun fromName(name: String?): AiFeature? =
            entries.firstOrNull { it.name == name }
    }
}

@Serializable
enum class AiProviderType(val label: String) {
    OPENCODE_GO("OpenCode Go"),
    OPENAI_COMPATIBLE("OpenAI 兼容服务");

    val secretAlias: String
        get() = when (this) {
            OPENCODE_GO -> "opencode_go"
            OPENAI_COMPATIBLE -> "openai_compatible"
        }
}

@Serializable
enum class AiSourceScope(val label: String) {
    COMMENTS("仅评论"),
    DANMAKU("仅弹幕"),
    BOTH("评论 + 弹幕");

    fun includesComments(): Boolean = this == COMMENTS || this == BOTH
    fun includesDanmaku(): Boolean = this == DANMAKU || this == BOTH
}

@Serializable
enum class AiRole {
    SYSTEM, USER, ASSISTANT;

    val wireName: String
        get() = name.lowercase()
}

@Serializable
data class AiMessage(
    val role: AiRole,
    val content: String,
)

@Serializable
data class AiModel(
    val id: String,
    val name: String = id,
    val contextTokens: Int? = null,
    val maxOutputTokens: Int? = null,
    val description: String = "",
    val supportsStreaming: Boolean = true,
) {
    val displayName: String get() = if (name.isBlank()) id else name
}

@Serializable
data class AiUsage(
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val totalTokens: Long = 0,
    val cost: Double? = null,
    val allowancePercent: Int? = null,
) {
    val isZero: Boolean
        get() = inputTokens == 0L && outputTokens == 0L && totalTokens == 0L
}

/**
 * 持久化的使用统计。只记录计数，不记录提示词、用户数据或 API Key。
 */
@Serializable
data class AiUsageStats(
    val totalRequests: Long = 0,
    val successRequests: Long = 0,
    val failedRequests: Long = 0,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val lastUsedAt: Long = 0,
    val lastError: String = "",
) {
    fun recordSuccess(usage: AiUsage, now: Long): AiUsageStats = copy(
        totalRequests = totalRequests + 1,
        successRequests = successRequests + 1,
        inputTokens = inputTokens + usage.inputTokens,
        outputTokens = outputTokens + usage.outputTokens,
        lastUsedAt = now,
        lastError = "",
    )

    fun recordFailure(message: String, now: Long): AiUsageStats = copy(
        totalRequests = totalRequests + 1,
        failedRequests = failedRequests + 1,
        lastUsedAt = now,
        lastError = message,
    )
}

/**
 * 发送给 Provider 的统一请求。额外请求参数以 OpenAI 兼容 body 字段表达。
 */
data class AiRequest(
    val model: String,
    val messages: List<AiMessage>,
    val sessionId: String,
    val temperature: Double? = null,
    val maxTokens: Int? = null,
    val stream: Boolean = false,
    val extraBody: Map<String, String> = emptyMap(),
)

data class AiResponse(
    val content: String,
    val model: String,
    val usage: AiUsage = AiUsage(),
    val finishReason: String? = null,
)

sealed class AiStreamEvent {
    data class Started(val model: String) : AiStreamEvent()
    data class Delta(val text: String) : AiStreamEvent()
    data class UsageEvent(val usage: AiUsage) : AiStreamEvent()
    data class Completed(
        val fullText: String,
        val usage: AiUsage,
        val finishReason: String? = null,
    ) : AiStreamEvent()

    data class Failed(val error: AiException) : AiStreamEvent()
}

/**
 * URL/Key 等配置的不可变快照。Key 只在请求瞬间读取，不进入日志、不进入普通设置 JSON。
 */
data class AiProviderConfig(
    val type: AiProviderType,
    val baseUrl: String,
    val apiKey: String,
    val userAgent: String,
    val sessionId: String,
    val timeoutSeconds: Int,
    val retryCount: Int,
)

data class AiConnectionTest(
    val models: List<AiModel> = emptyList(),
    val modelReply: String? = null,
    val usage: AiUsage? = null,
    val message: String,
)

/**
 * OpenCode Go 的 /v1/usage 摘要。其他兼容服务可能不提供。
 */
data class AiUsageMeter(
    val status: String = "",
    val percent: Int = 0,
    val resetsAt: String = "",
)

data class AiUsageSnapshot(
    val rolling: AiUsageMeter? = null,
    val weekly: AiUsageMeter? = null,
    val monthly: AiUsageMeter? = null,
)
