package com.a10miaomiao.bilimiao.comm.ai.settings

import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiModel
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderType
import kotlinx.serialization.Serializable

/**
 * AI 设置（不含 API Key，Key 存安全存储）。
 *
 * 所有字段都有默认值，设置文件损坏或缺失时回退到默认值，不覆盖用户其他设置。
 */
@Serializable
data class AiSettings(
    val providerType: AiProviderType = AiProviderType.OPENCODE_GO,
    val baseUrl: String = DEFAULT_OPENCODE_GO_BASE_URL,
    val featureModels: Map<String, String> = emptyMap(),
    val selectedModels: List<AiModel> = emptyList(),
    val temperature: Double = 0.4,
    val maxTokens: Int = 2048,
    val timeoutSeconds: Int = 120,
    val retryCount: Int = 2,
    val maxInputChars: Int = 24000,
    val enableStreaming: Boolean = true,
    /** 每个模型可单独覆盖参数；未配置时使用全局参数。 */
    val modelTemperatures: Map<String, Double> = emptyMap(),
    val modelMaxTokens: Map<String, Int> = emptyMap(),
    /** 用户确认过会把必要的数据发送给 AI 服务。未确认前不发起 AI 请求。 */
    val aiDataConsent: Boolean = false,
    val recentSearchQueries: List<String> = emptyList(),
    val recommendationInterests: List<String> = emptyList(),
) {
    fun modelFor(feature: AiFeature): String =
        featureModels[feature.name].orEmpty().ifBlank {
            featureModels.values.firstOrNull { it.isNotBlank() }.orEmpty()
        }

    fun temperatureFor(model: String): Double =
        modelTemperatures[model] ?: temperature

    fun maxTokensFor(model: String): Int =
        modelMaxTokens[model] ?: maxTokens

    val effectiveBaseUrl: String
        get() = baseUrl.trim().trimEnd('/')

    companion object {
        const val DEFAULT_OPENCODE_GO_BASE_URL = "https://opencode.ai/inference/go"
        const val DEFAULT_OPENAI_COMPATIBLE_BASE_URL = "https://api.openai.com/v1"
    }
}

interface AiSecretStore {
    fun read(alias: String): String?
    fun write(alias: String, value: String)
    fun delete(alias: String)
}

expect fun createAiSecretStore(): AiSecretStore
