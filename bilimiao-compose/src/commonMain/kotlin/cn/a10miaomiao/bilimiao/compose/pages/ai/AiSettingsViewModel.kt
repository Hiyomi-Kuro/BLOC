package cn.a10miaomiao.bilimiao.compose.pages.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.a10miaomiao.bilimiao.compose.common.navigation.PageNavigation
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiModel
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderType
import com.a10miaomiao.bilimiao.comm.ai.core.AiUsageSnapshot
import com.a10miaomiao.bilimiao.comm.ai.settings.AiSettings
import com.a10miaomiao.bilimiao.comm.ai.settings.AiSettingsRepository
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

class AiSettingsViewModel(
    override val di: DI,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val repository = services.repository
    private val settingsRepository = services.settingsRepository
    private val knowledgeRepository = services.knowledgeRepository

    val settings: StateFlow<AiSettings> = settingsRepository.settings
    val usage: StateFlow<com.a10miaomiao.bilimiao.comm.ai.core.AiUsageStats> = settingsRepository.usageStats
    val loaded: StateFlow<Boolean> = settingsRepository.loaded

    private val _keyPresent = MutableStateFlow(false)
    val keyPresent: StateFlow<Boolean> = _keyPresent.asStateFlow()
    private val _busy = MutableStateFlow("")
    val busy: StateFlow<String> = _busy.asStateFlow()
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()
    private val _message = MutableStateFlow("")
    val message: StateFlow<String> = _message.asStateFlow()
    private val _models = MutableStateFlow<List<AiModel>>(emptyList())
    val models: StateFlow<List<AiModel>> = _models.asStateFlow()
    private val _goUsage = MutableStateFlow<AiUsageSnapshot?>(null)
    val goUsage: StateFlow<AiUsageSnapshot?> = _goUsage.asStateFlow()
    private val _backupPath = MutableStateFlow("")
    val backupPath: StateFlow<String> = _backupPath.asStateFlow()
    private val _markdownPath = MutableStateFlow("")
    val markdownPath: StateFlow<String> = _markdownPath.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.awaitLoaded()
            _models.value = settingsRepository.settings.value.selectedModels
            refreshKeyState(settingsRepository.settings.value.providerType)
        }
        viewModelScope.launch {
            settingsRepository.settings.collect {
                if (it.selectedModels.isNotEmpty()) _models.value = it.selectedModels
            }
        }
    }

    fun refreshKeyState(providerType: AiProviderType) {
        viewModelScope.launch {
            _keyPresent.value = settingsRepository.hasApiKey(providerType)
        }
    }

    fun saveApiKey(providerType: AiProviderType, key: String) {
        if (key.isBlank()) {
            _error.value = "API Key 不能为空"
            return
        }
        viewModelScope.launch {
            _busy.value = "保存密钥"
            runCatching { settingsRepository.saveApiKey(providerType, key) }
                .onSuccess {
                    _keyPresent.value = true
                    _message.value = "API Key 已加密保存"
                    _error.value = ""
                }
                .onFailure { _error.value = it.message ?: "保存密钥失败" }
            _busy.value = ""
        }
    }

    fun clearApiKey(providerType: AiProviderType) {
        viewModelScope.launch {
            runCatching { settingsRepository.clearApiKey(providerType) }
                .onSuccess {
                    _keyPresent.value = false
                    _message.value = "已清除 API Key"
                }
                .onFailure { _error.value = it.message ?: "清除失败" }
        }
    }

    fun saveSettings(
        providerType: AiProviderType,
        baseUrl: String,
        temperature: Double,
        maxTokens: Int,
        timeoutSeconds: Int,
        retryCount: Int,
        maxInputChars: Int,
        enableStreaming: Boolean,
        consent: Boolean,
    ) {
        if (!baseUrl.trim().startsWith("http://") && !baseUrl.trim().startsWith("https://")) {
            _error.value = "Base URL 必须以 http:// 或 https:// 开头"
            return
        }
        viewModelScope.launch {
            _busy.value = "保存设置"
            runCatching {
                settingsRepository.update {
                    it.copy(
                        providerType = providerType,
                        baseUrl = baseUrl.trim().trimEnd('/'),
                        temperature = temperature,
                        maxTokens = maxTokens,
                        timeoutSeconds = timeoutSeconds,
                        retryCount = retryCount,
                        maxInputChars = maxInputChars,
                        enableStreaming = enableStreaming,
                        aiDataConsent = consent,
                    )
                }
            }.onSuccess {
                _message.value = "AI 设置已保存"
                _error.value = ""
                refreshKeyState(providerType)
            }.onFailure { _error.value = it.message ?: "保存失败" }
            _busy.value = ""
        }
    }

    fun fetchModels(
        providerType: AiProviderType,
        baseUrl: String,
        apiKeyDraft: String,
    ) {
        viewModelScope.launch {
            _busy.value = "获取模型列表"
            _error.value = ""
            runCatching {
                repository.fetchModels(
                    providerType = providerType,
                    baseUrl = baseUrl,
                    apiKeyOverride = apiKeyDraft,
                )
            }.onSuccess { list ->
                if (apiKeyDraft.isNotBlank()) {
                    runCatching { settingsRepository.saveApiKey(providerType, apiKeyDraft) }
                    _keyPresent.value = true
                }
                _models.value = list
                _message.value = "已获取 ${list.size} 个模型，请为每个功能选择模型"
            }.onFailure {
                _error.value = com.a10miaomiao.bilimiao.comm.ai.core.AiException
                    .fromThrowable(it).toUserMessage()
            }
            _busy.value = ""
        }
    }

    fun testConnection(
        providerType: AiProviderType,
        baseUrl: String,
        apiKeyDraft: String,
        modelId: String?,
    ) {
        viewModelScope.launch {
            _busy.value = "测试连接"
            _error.value = ""
            runCatching {
                repository.testConnection(
                    providerType = providerType,
                    baseUrl = baseUrl,
                    apiKeyOverride = apiKeyDraft,
                    modelId = modelId,
                )
            }.onSuccess { result ->
                if (apiKeyDraft.isNotBlank()) {
                    runCatching { settingsRepository.saveApiKey(providerType, apiKeyDraft) }
                    _keyPresent.value = true
                }
                if (result.models.isNotEmpty()) _models.value = result.models
                _message.value = buildString {
                    append(result.message)
                    val reply = result.modelReply.orEmpty()
                    if (reply.isNotBlank()) {
                        append("；模型回复：${reply.take(200)}")
                    }
                    result.usage?.let {
                        append("；token：${it.totalTokens}")
                    }
                }
            }.onFailure {
                _error.value = com.a10miaomiao.bilimiao.comm.ai.core.AiException
                    .fromThrowable(it).toUserMessage()
            }
            _busy.value = ""
        }
    }

    fun setFeatureModel(feature: AiFeature, modelId: String) {
        viewModelScope.launch {
            settingsRepository.setFeatureModel(feature, modelId)
            _message.value = "已将「${feature.label}」设为 $modelId"
        }
    }

    fun setAllFeatureModels(modelId: String) {
        viewModelScope.launch {
            settingsRepository.setAllFeatureModels(modelId)
            _message.value = "所有功能已使用 $modelId"
        }
    }

    fun setModelParameters(modelId: String, temperature: Double?, maxTokens: Int?) {
        viewModelScope.launch {
            settingsRepository.setModelParameters(modelId, temperature, maxTokens)
            _message.value = "已保存模型 $modelId 的参数覆盖"
        }
    }

    fun queryGoUsage() {
        viewModelScope.launch {
            _busy.value = "查询用量"
            _error.value = ""
            runCatching { repository.getUsageSnapshot() }
                .onSuccess {
                    _goUsage.value = it
                    _message.value = if (it == null) "当前 Provider 不提供用量查询" else "已获取 OpenCode Go 用量"
                }
                .onFailure {
                    _error.value = com.a10miaomiao.bilimiao.comm.ai.core.AiException
                        .fromThrowable(it).toUserMessage()
                }
            _busy.value = ""
        }
    }

    fun createBackup() {
        viewModelScope.launch {
            _busy.value = "生成 JSON 备份"
            runCatching { knowledgeRepository.saveBackupToFile() }
                .onSuccess {
                    _backupPath.value = it
                    _message.value = "备份已保存：$it"
                }
                .onFailure { _error.value = it.message ?: "备份失败" }
            _busy.value = ""
        }
    }

    fun createMarkdown() {
        viewModelScope.launch {
            _busy.value = "导出 Markdown"
            runCatching { knowledgeRepository.saveMarkdownToFile() }
                .onSuccess {
                    _markdownPath.value = it
                    _message.value = "Markdown 已保存：$it"
                }
                .onFailure { _error.value = it.message ?: "导出失败" }
            _busy.value = ""
        }
    }

    fun restoreBackup(path: String, replaceExisting: Boolean) {
        if (path.isBlank()) {
            _error.value = "请填写备份文件路径"
            return
        }
        viewModelScope.launch {
            _busy.value = "恢复备份"
            runCatching {
                val content = knowledgeRepository.readExportFile(path)
                    ?: throw IllegalArgumentException("找不到备份文件：$path")
                knowledgeRepository.restoreBackupJson(content, replaceExisting)
            }.onSuccess {
                _message.value = it.message
                _error.value = ""
            }.onFailure { _error.value = it.message ?: "恢复失败" }
            _busy.value = ""
        }
    }

    fun clearAnalysisCache() {
        viewModelScope.launch {
            runCatching { knowledgeRepository.clearAnalysisCache() }
                .onSuccess { _message.value = "分析缓存已清除" }
                .onFailure { _error.value = it.message ?: "清除失败" }
        }
    }

    fun clearConversations() {
        viewModelScope.launch {
            runCatching { knowledgeRepository.clearConversations() }
                .onSuccess { _message.value = "AI 对话记录已清除" }
                .onFailure { _error.value = it.message ?: "清除失败" }
        }
    }

    fun clearFeedbackAndSearch() {
        viewModelScope.launch {
            runCatching {
                knowledgeRepository.clearFeedbackAndSearchHistory()
                settingsRepository.clearRecentSearchQueries()
            }.onSuccess { _message.value = "推荐反馈与搜索历史已清除" }
                .onFailure { _error.value = it.message ?: "清除失败" }
        }
    }

    fun resetUsage() {
        viewModelScope.launch {
            settingsRepository.resetUsageStats()
            _message.value = "本地用量统计已重置"
        }
    }

    fun openKnowledge() {
        pageNavigation.navigate(cn.a10miaomiao.bilimiao.compose.pages.knowledge.KnowledgeHomePage)
    }

    fun clearMessages() {
        _message.value = ""
        _error.value = ""
    }

    fun setConsent(consent: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDataConsent(consent)
            _message.value = if (consent) "已允许发送必要数据给 AI 服务" else "已撤回 AI 数据发送授权"
        }
    }
}
