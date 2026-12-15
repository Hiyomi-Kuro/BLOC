package com.a10miaomiao.bilimiao.comm.ai.provider

import com.a10miaomiao.bilimiao.comm.ai.core.AiHttpClient
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderConfig
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderType

/**
 * 任意 OpenAI Chat Completions 兼容服务。
 *
 * Base URL 支持以下写法：
 * - https://host/v1
 * - https://host/v1/chat/completions
 * - https://host/openai/v1
 *
 * 不使用 OpenCode 的会话头，不会携带任何 B 站数据。
 */
class CompatibleApiProvider(
    config: AiProviderConfig,
    http: AiHttpClient,
) : BaseOpenAiProvider(config, http) {

    override val type: AiProviderType = AiProviderType.OPENAI_COMPATIBLE

    private val base: String
        get() = config.baseUrl.trim().trimEnd('/')

    override fun chatUrl(): String = when {
        base.endsWith("/chat/completions") -> base
        base.endsWith("/v1") -> "$base/chat/completions"
        else -> "$base/v1/chat/completions"
    }

    override fun modelsUrl(): String = when {
        base.endsWith("/chat/completions") -> base.removeSuffix("/chat/completions") + "/models"
        base.endsWith("/v1") -> "$base/models"
        else -> "$base/v1/models"
    }
}
