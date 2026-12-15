package com.a10miaomiao.bilimiao.comm.ai.settings

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiModel
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderType
import com.a10miaomiao.bilimiao.comm.ai.core.AiUsage
import com.a10miaomiao.bilimiao.comm.ai.core.AiUsageStats
import com.a10miaomiao.bilimiao.comm.datastore.appDataStore
import com.a10miaomiao.bilimiao.comm.miao.MiaoJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/**
 * AI 设置与用量统计的持久化仓库。
 *
 * - 普通设置：DataStore JSON。
 * - API Key：独立安全存储（Android Keystore AES-GCM / 桌面受限权限文件）。
 * - 任何日志与异常都不会写出 API Key。
 */
class AiSettingsRepository(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val settingsKey = stringPreferencesKey("ai_settings_v1")
    private val usageKey = stringPreferencesKey("ai_usage_v1")

    private val _settings = MutableStateFlow(AiSettings())
    val settings: StateFlow<AiSettings> = _settings.asStateFlow()

    private val _usageStats = MutableStateFlow(AiUsageStats())
    val usageStats: StateFlow<AiUsageStats> = _usageStats.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _apiKeyVersion = MutableStateFlow(0)
    val apiKeyVersion: StateFlow<Int> = _apiKeyVersion.asStateFlow()

    private val mutex = Mutex()
    private val secretStore: AiSecretStore by lazy { createAiSecretStore() }

    init {
        scope.launch {
            reload()
        }
    }

    suspend fun reload() {
        mutex.withLock {
            val prefs = runCatching { appDataStore.data.first() }.getOrNull()
            val loadedSettings = prefs?.get(settingsKey)?.let {
                runCatching { MiaoJson.fromJson<AiSettings>(it) }.getOrNull()
            }
            if (loadedSettings != null) {
                _settings.value = loadedSettings.sanitized()
            }
            val loadedUsage = prefs?.get(usageKey)?.let {
                runCatching { MiaoJson.fromJson<AiUsageStats>(it) }.getOrNull()
            }
            if (loadedUsage != null) {
                _usageStats.value = loadedUsage
            }
            _loaded.value = true
        }
    }

    suspend fun awaitLoaded(): AiSettings {
        if (!_loaded.value) reload()
        return _settings.value
    }

    suspend fun update(transform: (AiSettings) -> AiSettings): AiSettings {
        val next = mutex.withLock {
            awaitLoadedLocked()
            val updated = transform(_settings.value).sanitized()
            _settings.value = updated
            persist(updated)
            updated
        }
        return next
    }

    private suspend fun awaitLoadedLocked() {
        if (_loaded.value) return
        val prefs = runCatching { appDataStore.data.first() }.getOrNull()
        val loadedSettings = prefs?.get(settingsKey)?.let {
            runCatching { MiaoJson.fromJson<AiSettings>(it) }.getOrNull()
        }
        if (loadedSettings != null) {
            _settings.value = loadedSettings.sanitized()
        }
        val loadedUsage = prefs?.get(usageKey)?.let {
            runCatching { MiaoJson.fromJson<AiUsageStats>(it) }.getOrNull()
        }
        if (loadedUsage != null) {
            _usageStats.value = loadedUsage
        }
        _loaded.value = true
    }

    private suspend fun persist(settings: AiSettings) {
        runCatching {
            appDataStore.edit {
                it[settingsKey] = MiaoJson.toJson(settings)
            }
        }
    }

    private fun AiSettings.sanitized(): AiSettings = copy(
        baseUrl = baseUrl.trim().trimEnd('/').ifBlank {
            when (providerType) {
                AiProviderType.OPENCODE_GO -> AiSettings.DEFAULT_OPENCODE_GO_BASE_URL
                AiProviderType.OPENAI_COMPATIBLE -> AiSettings.DEFAULT_OPENAI_COMPATIBLE_BASE_URL
            }
        },
        temperature = temperature.coerceIn(0.0, 2.0),
        maxTokens = maxTokens.coerceIn(128, 32768),
        timeoutSeconds = timeoutSeconds.coerceIn(10, 600),
        retryCount = retryCount.coerceIn(0, 4),
        maxInputChars = maxInputChars.coerceIn(4000, 200000),
        recentSearchQueries = recentSearchQueries.distinct().take(20),
        recommendationInterests = recommendationInterests
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(20),
    )

    suspend fun saveApiKey(providerType: AiProviderType, apiKey: String) {
        val value = apiKey.trim()
        if (value.isBlank()) return
        secretStore.write(providerType.secretAlias, value)
        _apiKeyVersion.value += 1
    }

    suspend fun clearApiKey(providerType: AiProviderType) {
        secretStore.delete(providerType.secretAlias)
        _apiKeyVersion.value += 1
    }

    suspend fun getApiKey(providerType: AiProviderType): String =
        runCatching { secretStore.read(providerType.secretAlias) }.getOrNull().orEmpty()

    suspend fun hasApiKey(providerType: AiProviderType): Boolean = getApiKey(providerType).isNotBlank()

    suspend fun updateSelectedModels(models: List<AiModel>) {
        update {
            it.copy(
                selectedModels = models
                    .filter { model -> model.id.isNotBlank() }
                    .distinctBy { model -> model.id },
            )
        }
    }

    suspend fun setFeatureModel(feature: AiFeature, modelId: String) {
        update {
            it.copy(
                featureModels = it.featureModels + (feature.name to modelId),
            )
        }
    }

    suspend fun setAllFeatureModels(modelId: String) {
        update {
            it.copy(
                featureModels = AiFeature.entries.associate { feature -> feature.name to modelId },
            )
        }
    }

    suspend fun setModelParameters(modelId: String, temperature: Double?, maxTokens: Int?) {
        if (modelId.isBlank()) return
        update {
            val temps = it.modelTemperatures.toMutableMap()
            val maxToks = it.modelMaxTokens.toMutableMap()
            if (temperature != null) temps[modelId] = temperature.coerceIn(0.0, 2.0) else temps.remove(modelId)
            if (maxTokens != null) maxToks[modelId] = maxTokens.coerceIn(128, 32768) else maxToks.remove(modelId)
            it.copy(
                modelTemperatures = temps,
                modelMaxTokens = maxToks,
            )
        }
    }

    suspend fun setDataConsent(consent: Boolean) {
        update { it.copy(aiDataConsent = consent) }
    }

    suspend fun recordUsageSuccess(usage: AiUsage) {
        mutex.withLock {
            val now = Clock.System.now().toEpochMilliseconds()
            val next = _usageStats.value.recordSuccess(usage, now)
            _usageStats.value = next
            runCatching {
                appDataStore.edit { it[usageKey] = MiaoJson.toJson(next) }
            }
        }
    }

    suspend fun recordUsageFailure(message: String) {
        mutex.withLock {
            val now = Clock.System.now().toEpochMilliseconds()
            val next = _usageStats.value.recordFailure(
                message = message.take(200),
                now = now,
            )
            _usageStats.value = next
            runCatching {
                appDataStore.edit { it[usageKey] = MiaoJson.toJson(next) }
            }
        }
    }

    suspend fun resetUsageStats() {
        mutex.withLock {
            _usageStats.value = AiUsageStats()
            runCatching {
                appDataStore.edit { it[usageKey] = MiaoJson.toJson(AiUsageStats()) }
            }
        }
    }

    suspend fun addRecentSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        update {
            it.copy(
                recentSearchQueries = (listOf(trimmed) + it.recentSearchQueries)
                    .distinct()
                    .take(20),
            )
        }
    }

    suspend fun clearRecentSearchQueries() {
        update { it.copy(recentSearchQueries = emptyList()) }
    }

    suspend fun setRecommendationInterests(interests: List<String>) {
        update { it.copy(recommendationInterests = interests) }
    }
}
