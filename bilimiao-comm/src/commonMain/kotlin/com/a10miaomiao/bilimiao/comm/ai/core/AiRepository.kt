package com.a10miaomiao.bilimiao.comm.ai.core

import com.a10miaomiao.bilimiao.comm.ai.provider.CompatibleApiProvider
import com.a10miaomiao.bilimiao.comm.ai.provider.OpenCodeGoProvider
import com.a10miaomiao.bilimiao.comm.ai.settings.AiSettings
import com.a10miaomiao.bilimiao.comm.ai.settings.AiSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 三个 AI 模块共用的统一调用入口。
 *
 * 负责：配置密钥读取、Provider 选择、模型选择、并发限制、会话取消、用量统计、错误转换。
 * 禁止业务模块绕过此类自行调用 HTTP。
 */
class AiRepository(
    private val settingsRepository: AiSettingsRepository,
    private val sessionManager: AiSessionManager = AiSessionManager(),
    private val httpClient: AiHttpClient = AiHttpClient(),
) {
    /** 合理并发上限，避免用户连续点击导致多个大请求同时打满网络/额度。 */
    private val concurrency = Semaphore(2)

    fun newSessionId(prefix: String = "ses_bloc"): String =
        sessionManager.createSession(prefix)

    fun settingsSnapshot(): AiSettings = settingsRepository.settings.value

    fun settingsFlow(): kotlinx.coroutines.flow.StateFlow<AiSettings> = settingsRepository.settings

    fun cancel(sessionId: String) = sessionManager.cancel(sessionId)

    fun cancelAll() = sessionManager.cancelAll()

    fun isSessionActive(sessionId: String): Boolean = sessionManager.isActive(sessionId)

    suspend fun isConfigured(feature: AiFeature? = null): Boolean {
        val settings = settingsRepository.awaitLoaded()
        val key = settingsRepository.getApiKey(settings.providerType)
        val hasKey = key.isNotBlank() || isLocalEndpoint(settings.effectiveBaseUrl)
        val hasModel = feature == null || settings.modelFor(feature).isNotBlank()
        return hasKey && hasModel && settings.effectiveBaseUrl.isNotBlank()
    }

    suspend fun configurationIssue(feature: AiFeature? = null): String? {
        val settings = settingsRepository.awaitLoaded()
        if (settings.effectiveBaseUrl.isBlank()) return "请先填写 Base URL"
        if (!isLocalEndpoint(settings.effectiveBaseUrl) &&
            settingsRepository.getApiKey(settings.providerType).isBlank()
        ) {
            return "请先填写 API Key"
        }
        if (feature != null && settings.modelFor(feature).isBlank()) {
            return "请先为「${feature.label}」选择模型"
        }
        return null
    }

    suspend fun fetchModels(): List<AiModel> {
        val settings = settingsRepository.awaitLoaded()
        val provider = buildProvider(settings, settings.modelFor(AiFeature.GENERAL).ifBlank { "model-list" })
        val models = provider.getModels()
        if (models.isNotEmpty()) {
            settingsRepository.updateSelectedModels(models)
        }
        return models
    }

    suspend fun fetchModels(
        providerType: AiProviderType,
        baseUrl: String,
        apiKeyOverride: String = "",
    ): List<AiModel> {
        val settings = settingsRepository.awaitLoaded()
        val effectiveBase = baseUrl.trim().trimEnd('/').ifBlank { settings.effectiveBaseUrl }
        val key = apiKeyOverride.trim().takeIf { it.isNotBlank() }
            ?: settingsRepository.getApiKey(providerType)
        if (key.isBlank() && !isLocalEndpoint(effectiveBase)) {
            throw AiException.notConfigured("请先填写 API Key")
        }
        if (!effectiveBase.startsWith("http://") && !effectiveBase.startsWith("https://")) {
            throw AiException(AiErrorKind.INVALID_INPUT, "Base URL 必须以 http:// 或 https:// 开头")
        }
        val provider = createProvider(
            settings = settings.copy(providerType = providerType, baseUrl = effectiveBase),
            apiKey = key,
            sessionId = newSessionId("ses_bloc_models"),
        )
        val models = provider.getModels()
        if (models.isNotEmpty()) {
            settingsRepository.updateSelectedModels(models)
        }
        return models
    }

    suspend fun testConnection(
        providerType: AiProviderType? = null,
        baseUrl: String? = null,
        apiKeyOverride: String? = null,
        modelId: String? = null,
    ): AiConnectionTest {
        val settings = settingsRepository.awaitLoaded()
        val effectiveBase = (baseUrl ?: settings.baseUrl).trim().trimEnd('/')
        val effectiveType = providerType ?: settings.providerType
        val key = apiKeyOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: settingsRepository.getApiKey(effectiveType)
        if (key.isBlank() && !isLocalEndpoint(effectiveBase)) {
            throw AiException.notConfigured("请填写 API Key")
        }
        val sessionId = newSessionId("ses_bloc_test")
        val provider = createProvider(
            settings = settings.copy(providerType = effectiveType, baseUrl = effectiveBase),
            apiKey = key,
            sessionId = sessionId,
        )
        val result = provider.testConnection(modelId)
        if (result.models.isNotEmpty()) {
            settingsRepository.updateSelectedModels(result.models)
        }
        return result
    }

    suspend fun getUsageSnapshot(): AiUsageSnapshot? {
        val settings = settingsRepository.awaitLoaded()
        if (settings.providerType != AiProviderType.OPENCODE_GO) return null
        return buildProvider(settings, "usage").getUsage()
    }

    /**
     * 非流式调用，适用于意图解析、自动标签、分批摘要等中间步骤。
     */
    suspend fun complete(
        feature: AiFeature,
        messages: List<AiMessage>,
        sessionId: String,
        temperature: Double? = null,
        maxTokens: Int? = null,
    ): AiResponse = concurrency.withPermit {
        val request = buildRequest(feature, messages, sessionId, temperature, maxTokens, stream = false)
        val provider = buildProviderFromSettings(request.sessionId)
        try {
            val response = provider.generate(request)
            settingsRepository.recordUsageSuccess(response.usage)
            response
        } catch (e: CancellationException) {
            throw e
        } catch (throwable: Throwable) {
            val error = AiException.fromThrowable(throwable)
            settingsRepository.recordUsageFailure(error.toUserMessage())
            throw error
        }
    }

    /**
     * 流式调用。事件已完成用量统计并做了最终错误转换。
     */
    fun stream(
        feature: AiFeature,
        messages: List<AiMessage>,
        sessionId: String,
        temperature: Double? = null,
        maxTokens: Int? = null,
    ): Flow<AiStreamEvent> = flow {
        try {
            concurrency.withPermit {
                val request = buildRequest(
                    feature = feature,
                    messages = messages,
                    sessionId = sessionId,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    stream = true,
                )
                val provider = buildProviderFromSettings(request.sessionId)
                var terminalEventSeen = false
                try {
                    sessionManager.managedStream(provider, request).collect { event ->
                        when (event) {
                            is AiStreamEvent.Completed -> {
                                terminalEventSeen = true
                                settingsRepository.recordUsageSuccess(event.usage)
                            }
                            is AiStreamEvent.Failed -> {
                                terminalEventSeen = true
                                settingsRepository.recordUsageFailure(event.error.toUserMessage())
                            }
                            else -> Unit
                        }
                        emit(event)
                    }
                    if (!terminalEventSeen) {
                        emit(
                            AiStreamEvent.Failed(
                                AiException(
                                    AiErrorKind.UNKNOWN,
                                    "AI 流式响应意外结束，没有返回最终结果",
                                )
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (throwable: Throwable) {
                    val error = AiException.fromThrowable(throwable)
                    settingsRepository.recordUsageFailure(error.toUserMessage())
                    emit(AiStreamEvent.Failed(error))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (throwable: Throwable) {
            emit(AiStreamEvent.Failed(AiException.fromThrowable(throwable)))
        }
    }

    private suspend fun buildRequest(
        feature: AiFeature,
        messages: List<AiMessage>,
        sessionId: String,
        temperature: Double?,
        maxTokens: Int?,
        stream: Boolean,
    ): AiRequest {
        val settings = settingsRepository.awaitLoaded()
        val model = settings.modelFor(feature)
        if (model.isBlank()) {
            throw AiException.notConfigured(
                "尚未为「${feature.label}」选择模型。请到「设置 → AI 设置」获取模型列表并选择。"
            )
        }
        val key = settingsRepository.getApiKey(settings.providerType)
        if (key.isBlank() && !isLocalEndpoint(settings.effectiveBaseUrl)) {
            throw AiException.notConfigured("请先填写 API Key")
        }
        if (settings.effectiveBaseUrl.isBlank()) {
            throw AiException.notConfigured("请先填写 Base URL")
        }
        return AiRequest(
            model = model,
            messages = messages,
            sessionId = sessionId.ifBlank { newSessionId() },
            temperature = temperature ?: settings.temperatureFor(model),
            maxTokens = maxTokens ?: settings.maxTokensFor(model),
            stream = stream,
        )
    }

    private suspend fun buildProviderFromSettings(sessionId: String): AiProvider {
        val settings = settingsRepository.awaitLoaded()
        val key = settingsRepository.getApiKey(settings.providerType)
        if (key.isBlank() && !isLocalEndpoint(settings.effectiveBaseUrl)) {
            throw AiException.notConfigured("请先填写 API Key")
        }
        return createProvider(settings, key, sessionId)
    }

    private suspend fun buildProvider(settings: AiSettings, sessionId: String): AiProvider {
        val key = runCatching { settingsRepository.getApiKey(settings.providerType) }.getOrDefault("")
        return createProvider(settings, key, sessionId)
    }

    private fun createProvider(
        settings: AiSettings,
        apiKey: String,
        sessionId: String,
    ): AiProvider {
        val config = AiProviderConfig(
            type = settings.providerType,
            baseUrl = settings.effectiveBaseUrl,
            apiKey = apiKey,
            userAgent = AiHttpClient.USER_AGENT,
            sessionId = sessionId,
            timeoutSeconds = settings.timeoutSeconds,
            retryCount = settings.retryCount,
        )
        return when (settings.providerType) {
            AiProviderType.OPENCODE_GO -> OpenCodeGoProvider(config, httpClient)
            AiProviderType.OPENAI_COMPATIBLE -> CompatibleApiProvider(config, httpClient)
        }
    }

    private fun isLocalEndpoint(url: String): Boolean {
        val lower = url.lowercase()
        return "localhost" in lower || "127.0.0.1" in lower || "10.0.2.2" in lower
    }
}
