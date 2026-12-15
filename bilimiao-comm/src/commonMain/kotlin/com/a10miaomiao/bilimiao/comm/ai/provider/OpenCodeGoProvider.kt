package com.a10miaomiao.bilimiao.comm.ai.provider

import com.a10miaomiao.bilimiao.comm.ai.core.AiHttpClient
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderConfig
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderType
import io.ktor.http.HttpHeaders

/**
 * OpenCode Go Provider。
 *
 * 官方端点（2026-12 核实）：
 * - Base：https://opencode.ai/inference/go
 * - Chat：{base}/openai/v1/chat/completions
 * - Models：{base}/v1/models
 * - Usage：{base}/v1/usage
 * - 必须携带稳定会话头 x-opencode-session。
 *
 * 注意：Go 主要面向 OpenCode 等 coding agent 流量，有 5 小时/周/月额度，
 * 不适合被宣传为无条件的普通消费类生产 AI 服务。本类保持可替换，用户也可选
 * OpenAI 兼容 Provider。
 */
class OpenCodeGoProvider(
    config: AiProviderConfig,
    http: AiHttpClient,
) : BaseOpenAiProvider(config, http) {

    override val type: AiProviderType = AiProviderType.OPENCODE_GO

    override val extraHeaders: Map<String, String>
        get() = mapOf("x-opencode-session" to config.sessionId.ifBlank { "ses_bloc_unknown" })

    private val base: String
        get() = config.baseUrl.trim().trimEnd('/')

    /** 允许用户填写 API 根路径、/v1 或完整 chat 端点；派生出正确的模型/用量地址。 */
    private val apiRoot: String
        get() = base
            .removeSuffix("/openai/v1/chat/completions")
            .removeSuffix("/openai/v1")
            .removeSuffix("/v1/chat/completions")
            .removeSuffix("/v1")
            .trimEnd('/')

    override fun chatUrl(): String = when {
        base.endsWith("/chat/completions") -> base
        base.endsWith("/openai/v1") -> "$base/chat/completions"
        else -> "$apiRoot/openai/v1/chat/completions"
    }

    override fun modelsUrl(): String = when {
        base.endsWith("/v1/models") -> base
        base.endsWith("/v1") -> "$base/models"
        else -> "$apiRoot/v1/models"
    }

    override fun usageUrl(): String = when {
        base.endsWith("/v1/usage") -> base
        base.endsWith("/v1") -> "$base/usage"
        else -> "$apiRoot/v1/usage"
    }
}
