package cn.a10miaomiao.bilimiao.compose.pages.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.a10miaomiao.bilimiao.compose.common.navigation.PageNavigation
import cn.a10miaomiao.bilimiao.compose.pages.ai.AiActionManagePage
import cn.a10miaomiao.bilimiao.compose.pages.ai.AiSettingsPage
import cn.a10miaomiao.bilimiao.compose.pages.video.VideoDetailPage
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.analysis.AiActionButton
import com.a10miaomiao.bilimiao.comm.ai.analysis.AiAnalysisEvent
import com.a10miaomiao.bilimiao.comm.ai.analysis.AiAnalysisResult
import com.a10miaomiao.bilimiao.comm.ai.context.AiComment
import com.a10miaomiao.bilimiao.comm.ai.context.AiDanmaku
import com.a10miaomiao.bilimiao.comm.ai.context.AiVideoContext
import com.a10miaomiao.bilimiao.comm.ai.core.AiException
import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiMessage
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope
import com.a10miaomiao.bilimiao.comm.ai.core.AiStreamEvent
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeItem
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeOrganizationSuggestion
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType
import com.a10miaomiao.bilimiao.comm.delegate.player.BasePlayerDelegate
import com.a10miaomiao.bilimiao.comm.miao.MiaoJson
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import kotlin.time.Clock

data class AiChatMessage(
    val role: AiRole,
    val content: String,
)

class AiAnalysisViewModel(
    override val di: DI,
    val video: AiVideoContext,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val playerDelegate: BasePlayerDelegate by instance()

    private val aiRepository = services.repository
    private val actionRepository = services.actionRepository
    private val settingsRepository = services.settingsRepository
    private val dataSource = services.analysisDataSource
    private val analysisEngine = services.analysisEngine
    private val knowledgeRepository = services.knowledgeRepository
    private val knowledgeService = services.knowledgeService

    val actions: StateFlow<List<AiActionButton>> = actionRepository.actions
    private val _actionsLoaded = MutableStateFlow(false)
    val actionsLoaded: StateFlow<Boolean> = _actionsLoaded.asStateFlow()

    private val _sourceScope = MutableStateFlow(AiSourceScope.BOTH)
    val sourceScope: StateFlow<AiSourceScope> = _sourceScope.asStateFlow()

    private val _sortOrder = MutableStateFlow(3)
    val sortOrder: StateFlow<Int> = _sortOrder.asStateFlow()

    private val _comments = MutableStateFlow<List<AiComment>>(emptyList())
    val comments: StateFlow<List<AiComment>> = _comments.asStateFlow()
    private val _commentsLoading = MutableStateFlow(false)
    val commentsLoading: StateFlow<Boolean> = _commentsLoading.asStateFlow()
    private val _commentsLoaded = MutableStateFlow(false)
    val commentsLoaded: StateFlow<Boolean> = _commentsLoaded.asStateFlow()
    private val _commentsError = MutableStateFlow("")
    val commentsError: StateFlow<String> = _commentsError.asStateFlow()
    private val _commentPages = MutableStateFlow(0)
    val commentPages: StateFlow<Int> = _commentPages.asStateFlow()
    private val _commentTotal = MutableStateFlow(0)
    val commentTotal: StateFlow<Int> = _commentTotal.asStateFlow()
    private val _commentHasMore = MutableStateFlow(true)
    val commentHasMore: StateFlow<Boolean> = _commentHasMore.asStateFlow()

    private val _danmaku = MutableStateFlow<List<AiDanmaku>>(emptyList())
    val danmaku: StateFlow<List<AiDanmaku>> = _danmaku.asStateFlow()
    private val _danmakuLoading = MutableStateFlow(false)
    val danmakuLoading: StateFlow<Boolean> = _danmakuLoading.asStateFlow()
    private val _danmakuLoaded = MutableStateFlow(false)
    val danmakuLoaded: StateFlow<Boolean> = _danmakuLoaded.asStateFlow()
    private val _danmakuError = MutableStateFlow("")
    val danmakuError: StateFlow<String> = _danmakuError.asStateFlow()

    private val _selectedActionId = MutableStateFlow("")
    val selectedActionId: StateFlow<String> = _selectedActionId.asStateFlow()

    private val _resultText = MutableStateFlow("")
    val resultText: StateFlow<String> = _resultText.asStateFlow()
    private val _currentResult = MutableStateFlow<AiAnalysisResult?>(null)
    val currentResult: StateFlow<AiAnalysisResult?> = _currentResult.asStateFlow()
    private val _streaming = MutableStateFlow(false)
    val streaming: StateFlow<Boolean> = _streaming.asStateFlow()
    private val _progressText = MutableStateFlow("")
    val progressText: StateFlow<String> = _progressText.asStateFlow()
    private val _analysisError = MutableStateFlow("")
    val analysisError: StateFlow<String> = _analysisError.asStateFlow()
    private val _fromCache = MutableStateFlow(false)
    val fromCache: StateFlow<Boolean> = _fromCache.asStateFlow()

    private val _configurationIssue = MutableStateFlow<String?>(null)
    val configurationIssue: StateFlow<String?> = _configurationIssue.asStateFlow()
    private val _configured = MutableStateFlow(false)
    val configured: StateFlow<Boolean> = _configured.asStateFlow()
    private val _configurationChecked = MutableStateFlow(false)
    val configurationChecked: StateFlow<Boolean> = _configurationChecked.asStateFlow()

    private val _pendingConsentAction = MutableStateFlow<AiActionButton?>(null)
    val pendingConsentAction: StateFlow<AiActionButton?> = _pendingConsentAction.asStateFlow()

    private val _followUpMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val followUpMessages: StateFlow<List<AiChatMessage>> = _followUpMessages.asStateFlow()
    private val _followUpStreamText = MutableStateFlow("")
    val followUpStreamText: StateFlow<String> = _followUpStreamText.asStateFlow()
    private val _followUpStreaming = MutableStateFlow(false)
    val followUpStreaming: StateFlow<Boolean> = _followUpStreaming.asStateFlow()
    private val _followUpError = MutableStateFlow("")
    val followUpError: StateFlow<String> = _followUpError.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()
    private val _saveSuccess = MutableStateFlow(0)
    val saveSuccess: StateFlow<Int> = _saveSuccess.asStateFlow()
    private val _saveError = MutableStateFlow("")
    val saveError: StateFlow<String> = _saveError.asStateFlow()
    private val _organizing = MutableStateFlow(false)
    val organizing: StateFlow<Boolean> = _organizing.asStateFlow()
    private val _organizeSuggestion = MutableStateFlow<KnowledgeOrganizationSuggestion?>(null)
    val organizeSuggestion: StateFlow<KnowledgeOrganizationSuggestion?> = _organizeSuggestion.asStateFlow()

    private val sessionId = aiRepository.newSessionId("ses_bloc_analysis")
    private var analysisJob: Job? = null
    private var followUpJob: Job? = null
    private var commentsJob: Job? = null
    private var danmakuJob: Job? = null
    private var resultBuilder = StringBuilder()
    private var resultFlushedAt = 0L
    private var followUpBuilder = StringBuilder()

    init {
        viewModelScope.launch {
            runCatching { actionRepository.awaitLoaded() }
            _actionsLoaded.value = true
            refreshConfiguration()
        }
        viewModelScope.launch {
            settingsRepository.settings.collect { refreshConfiguration() }
        }
        viewModelScope.launch {
            settingsRepository.apiKeyVersion.collect { refreshConfiguration() }
        }
        loadComments(reset = true, pages = 3)
        loadDanmaku()
    }

    fun selectScope(scope: AiSourceScope) {
        _sourceScope.value = scope
        if (scope.includesComments() && !_commentsLoaded.value && !_commentsLoading.value) {
            loadComments(reset = true, pages = 1)
        }
        if (scope.includesDanmaku() && !_danmakuLoaded.value && !_danmakuLoading.value) {
            loadDanmaku()
        }
    }

    fun setSortOrder(sort: Int) {
        if (_sortOrder.value == sort) return
        _sortOrder.value = sort
        loadComments(reset = true, pages = 3)
    }

    fun loadComments(reset: Boolean = false, pages: Int = 1) {
        if (_commentsLoading.value) return
        commentsJob?.cancel()
        commentsJob = viewModelScope.launch {
            _commentsLoading.value = true
            _commentsError.value = ""
            try {
                if (reset) {
                    _comments.value = emptyList()
                    _commentsLoaded.value = false
                    _commentPages.value = 0
                    _commentTotal.value = 0
                    _commentHasMore.value = true
                }
                var page = _commentPages.value + 1
                var completed = 0
                while (completed < pages && _commentHasMore.value) {
                    val result = dataSource.fetchComments(
                        aid = video.aid,
                        pageNum = page,
                        pageSize = 20,
                        sort = _sortOrder.value,
                    )
                    val merged = LinkedHashMap<String, AiComment>()
                    _comments.value.forEach { merged[it.id] = it }
                    result.comments.forEach { merged[it.id] = it }
                    _comments.value = merged.values.toList()
                    _commentPages.value = page
                    _commentTotal.value = result.totalCount
                    _commentHasMore.value = result.hasMore
                    _commentsLoaded.value = true
                    page += 1
                    completed += 1
                    if (!result.hasMore) break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _commentsError.value = e.message ?: e.toString()
            } finally {
                _commentsLoading.value = false
            }
        }
    }

    fun loadMoreComments() {
        if (!_commentsLoading.value && _commentHasMore.value) {
            loadComments(reset = false, pages = 2)
        }
    }

    fun loadDanmaku(force: Boolean = false) {
        if (_danmakuLoading.value || (_danmakuLoaded.value && !force)) return
        danmakuJob?.cancel()
        danmakuJob = viewModelScope.launch {
            _danmakuLoading.value = true
            _danmakuError.value = ""
            try {
                val result = dataSource.fetchDanmaku(video.cid)
                _danmaku.value = result.danmaku
                _danmakuLoaded.value = true
                if (result.danmaku.isEmpty()) {
                    _danmakuError.value = "没有解析到弹幕；可能视频没有弹幕或接口未返回。"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _danmakuError.value = e.message ?: e.toString()
            } finally {
                _danmakuLoading.value = false
            }
        }
    }

    fun refreshAllData() {
        _danmakuLoaded.value = false
        loadComments(reset = true, pages = 3)
        loadDanmaku(force = true)
    }

    fun requestRun(action: AiActionButton) {
        _selectedActionId.value = action.id
        _sourceScope.value = action.sourceScope
        viewModelScope.launch {
            val settings = settingsRepository.awaitLoaded()
            val issue = aiRepository.configurationIssue(AiFeature.ANALYSIS)
            if (issue != null) {
                _analysisError.value = "AI 尚未就绪：$issue"
                _configured.value = false
                _configurationIssue.value = issue
                _configurationChecked.value = true
            } else if (!settings.aiDataConsent) {
                _pendingConsentAction.value = action
            } else {
                executeAction(action, force = false)
            }
        }
    }

    fun confirmConsentAndRun() {
        val action = _pendingConsentAction.value ?: return
        _pendingConsentAction.value = null
        viewModelScope.launch {
            settingsRepository.setDataConsent(true)
            executeAction(action, force = false)
        }
    }

    fun dismissConsent() {
        _pendingConsentAction.value = null
    }

    fun regenerate() {
        val action = _currentResult.value?.let { result ->
            actions.value.firstOrNull { it.id == result.actionId }
        } ?: actions.value.firstOrNull { it.id == _selectedActionId.value }
        if (action == null) {
            _analysisError.value = "找不到当前分析按钮，可能已被删除"
            return
        }
        executeAction(action, force = true)
    }

    private fun executeAction(action: AiActionButton, force: Boolean) {
        analysisJob?.cancel()
        aiRepository.cancel(sessionId)
        _selectedActionId.value = action.id
        _sourceScope.value = action.sourceScope
        analysisJob = viewModelScope.launch {
            _streaming.value = true
            _analysisError.value = ""
            _progressText.value = "准备数据…"
            _resultText.value = ""
            _currentResult.value = null
            _fromCache.value = false
            resultBuilder = StringBuilder()
            resultFlushedAt = 0L
            try {
                ensureDataLoaded(action.sourceScope)
                if (action.sourceScope.includesComments() &&
                    !_commentsLoading.value && _comments.value.isEmpty()
                ) {
                    loadComments(reset = true, pages = 1)
                }
                analysisEngine.analyze(
                    video = video,
                    action = action,
                    scope = action.sourceScope,
                    comments = _comments.value,
                    danmaku = _danmaku.value,
                    commentPages = _commentPages.value,
                    commentTotal = _commentTotal.value,
                    force = force,
                    sessionId = sessionId,
                ).collect { event ->
                    when (event) {
                        is AiAnalysisEvent.Progress -> _progressText.value = event.message
                        is AiAnalysisEvent.Delta -> {
                            resultBuilder.append(event.text)
                            val now = Clock.System.now().toEpochMilliseconds()
                            if (now - resultFlushedAt >= 90) {
                                _resultText.value = resultBuilder.toString()
                                resultFlushedAt = now
                            }
                        }
                        is AiAnalysisEvent.Completed -> {
                            _resultText.value = event.result.result
                            _currentResult.value = event.result
                            _fromCache.value = event.result.fromCache
                            _progressText.value = ""
                            _streaming.value = false
                            _followUpMessages.value = emptyList()
                            _followUpStreamText.value = ""
                            _followUpError.value = ""
                        }
                        is AiAnalysisEvent.Failed -> {
                            _analysisError.value = event.error.toUserMessage()
                            _progressText.value = ""
                            _streaming.value = false
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _analysisError.value = AiException.fromThrowable(e).toUserMessage()
                _progressText.value = ""
                _streaming.value = false
            } finally {
                if (_streaming.value) _streaming.value = false
            }
        }
    }

    private suspend fun ensureDataLoaded(scope: AiSourceScope) {
        if (scope.includesDanmaku() && !_danmakuLoaded.value) {
            val result = runCatching { dataSource.fetchDanmaku(video.cid) }.getOrNull()
            if (result != null) {
                _danmaku.value = result.danmaku
                _danmakuLoaded.value = true
                if (result.danmaku.isEmpty()) {
                    _danmakuError.value = "没有解析到弹幕。"
                }
            }
        }
        if (scope.includesComments() && _comments.value.isEmpty()) {
            val result = runCatching {
                dataSource.fetchComments(video.aid, pageNum = 1, pageSize = 20, sort = _sortOrder.value)
            }.getOrNull()
            if (result != null) {
                _comments.value = result.comments
                _commentPages.value = 1
                _commentTotal.value = result.totalCount
                _commentHasMore.value = result.hasMore
                _commentsLoaded.value = true
            }
        }
    }

    fun cancel() {
        analysisJob?.cancel()
        aiRepository.cancel(sessionId)
        _streaming.value = false
        _progressText.value = ""
        if (_resultText.value.isBlank()) {
            _analysisError.value = "已取消分析"
        }
    }

    fun seekTo(timestampMs: Long) {
        val sameVideo = playerDelegate.isOpened() &&
            playerDelegate.getSourceIds().aid == video.aid
        if (sameVideo) {
            playerDelegate.seekTo(timestampMs)
            GlobalToaster.show("已跳转到 ${formatTime(timestampMs)}")
        } else {
            pageNavigation.navigate(
                VideoDetailPage(
                    id = video.bvid.ifBlank { video.aid },
                    seekPositionMs = timestampMs,
                )
            )
        }
    }

    fun sendFollowUp(question: String) {
        val clean = question.trim()
        if (clean.isBlank()) return
        val result = _currentResult.value ?: return
        val action = actions.value.firstOrNull { it.id == result.actionId } ?: return
        followUpJob?.cancel()
        followUpJob = viewModelScope.launch {
            _followUpError.value = ""
            _followUpMessages.value = _followUpMessages.value + AiChatMessage(AiRole.USER, clean)
            _followUpStreaming.value = true
            _followUpStreamText.value = ""
            followUpBuilder = StringBuilder()
            val history = _followUpMessages.value
                .dropLast(1)
                .map { AiMessage(it.role, it.content) }
            val messages = analysisEngine.buildFollowUpMessages(
                video = video,
                action = action,
                priorResult = result.result,
                sourceSummary = result.sourceSummary,
                question = clean,
                history = history,
            )
            try {
                aiRepository.stream(
                    feature = AiFeature.ANALYSIS,
                    messages = messages,
                    sessionId = sessionId,
                ).collect { event ->
                    when (event) {
                        is AiStreamEvent.Delta -> {
                            followUpBuilder.append(event.text)
                            val now = Clock.System.now().toEpochMilliseconds()
                            if (now - resultFlushedAt >= 90) {
                                _followUpStreamText.value = followUpBuilder.toString()
                                resultFlushedAt = now
                            }
                        }
                        is AiStreamEvent.Completed -> {
                            val answer = event.fullText.ifBlank { followUpBuilder.toString() }
                            _followUpStreamText.value = ""
                            _followUpMessages.value = _followUpMessages.value +
                                AiChatMessage(AiRole.ASSISTANT, answer)
                            _followUpStreaming.value = false
                            analysisEngine.appendConversationMessage(
                                videoId = video.aid,
                                actionId = action.id,
                                scope = result.scope,
                                role = AiRole.USER,
                                content = clean,
                            )
                            analysisEngine.appendConversationMessage(
                                videoId = video.aid,
                                actionId = action.id,
                                scope = result.scope,
                                role = AiRole.ASSISTANT,
                                content = answer,
                            )
                        }
                        is AiStreamEvent.Failed -> {
                            _followUpError.value = event.error.toUserMessage()
                            _followUpStreaming.value = false
                        }
                        else -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _followUpError.value = AiException.fromThrowable(e).toUserMessage()
                _followUpStreaming.value = false
            }
        }
    }

    fun cancelFollowUp() {
        followUpJob?.cancel()
        aiRepository.cancel(sessionId)
        _followUpStreaming.value = false
        _followUpStreamText.value = ""
    }

    fun saveAnalysis(title: String, tags: List<String>, type: KnowledgeType) {
        val result = _currentResult.value ?: return
        viewModelScope.launch {
            _saving.value = true
            _saveError.value = ""
            try {
                val content = buildString {
                    append(result.result.trim())
                    appendLine()
                    appendLine()
                    appendLine("---")
                    appendLine("**数据来源：** ${result.sourceSummary}")
                }
                val metadata = MiaoJson.toJson(
                    mapOf(
                        "actionId" to result.actionId,
                        "actionName" to result.actionName,
                        "prompt" to result.promptSnapshot,
                        "scope" to result.scope.name,
                        "knowledgeType" to type.name,
                        "modelId" to result.modelId,
                        "sourceSummary" to result.sourceSummary,
                        "analyzedAt" to result.createdAt.toString(),
                        "videoId" to video.aid,
                        "bvid" to video.bvid,
                    )
                )
                knowledgeRepository.createItem(
                    type = type,
                    title = title.ifBlank { "${result.actionName} · ${video.title}" },
                    content = content,
                    summary = result.result.take(220),
                    sourceVideoId = video.aid,
                    sourceBvid = video.bvid,
                    sourceVideoTitle = video.title,
                    sourceUrl = video.url.ifBlank { "https://www.bilibili.com/video/${video.bvid}" },
                    sourceCover = video.cover,
                    sourceAuthor = video.author,
                    tags = tags,
                    metadataJson = metadata,
                )
                _saveSuccess.value += 1
                GlobalToaster.show("已保存到 AI 知识库")
            } catch (e: Throwable) {
                _saveError.value = e.message ?: e.toString()
            } finally {
                _saving.value = false
            }
        }
    }

    /**
     * 把当前分析 + 追问保存为知识库里的 AI 对话记录。
     * 初始分析和追问已经持久化在 ai_conversations，这里转换成统一知识条目。
     */
    fun saveConversationToKnowledge() {
        val result = _currentResult.value ?: return
        val action = actions.value.firstOrNull { it.id == result.actionId }
            ?: AiActionButton(
                id = result.actionId,
                name = result.actionName,
                prompt = result.promptSnapshot,
                sourceScope = result.scope,
                sortOrder = 0,
            )
        viewModelScope.launch {
            _saving.value = true
            _saveError.value = ""
            runCatching {
                val savedMessages = analysisEngine.getConversationMessages(
                    videoId = video.aid,
                    actionId = action.id,
                    scope = result.scope,
                )
                val content = buildString {
                    appendLine("# AI 对话 · ${action.name}")
                    appendLine()
                    appendLine("视频：${video.title}（${video.bvid}）")
                    appendLine("数据来源：${result.sourceSummary}")
                    appendLine()
                    if (savedMessages.isEmpty()) {
                        appendLine("## 用户")
                        appendLine(action.prompt)
                        appendLine()
                        appendLine("## AI")
                        appendLine(result.result)
                    } else {
                        savedMessages.forEach { message ->
                            appendLine("## ${if (message.role == AiRole.USER.name) "用户" else "AI"}")
                            appendLine(message.content)
                            appendLine()
                        }
                    }
                }
                knowledgeRepository.createItem(
                    type = KnowledgeType.AI_CONVERSATION,
                    title = "AI 对话 · ${action.name} · ${video.title}".take(80),
                    content = content,
                    summary = result.result.take(220),
                    sourceVideoId = video.aid,
                    sourceBvid = video.bvid,
                    sourceVideoTitle = video.title,
                    sourceUrl = video.url.ifBlank { "https://www.bilibili.com/video/${video.bvid}" },
                    sourceCover = video.cover,
                    sourceAuthor = video.author,
                    tags = listOf("AI对话", action.name),
                    metadataJson = MiaoJson.toJson(
                        mapOf(
                            "actionId" to action.id,
                            "actionName" to action.name,
                            "prompt" to action.prompt,
                            "scope" to result.scope.name,
                            "sourceSummary" to result.sourceSummary,
                        )
                    ),
                )
            }.onSuccess {
                _saveSuccess.value += 1
                GlobalToaster.show("AI 对话已保存到知识库")
            }.onFailure {
                _saveError.value = it.message ?: "保存对话失败"
            }
            _saving.value = false
        }
    }

    fun requestAutoOrganize() {
        val result = _currentResult.value ?: return
        viewModelScope.launch {
            _organizing.value = true
            _saveError.value = ""
            try {
                val draft = KnowledgeItem(
                    id = "draft",
                    type = KnowledgeType.COMMENT_ANALYSIS,
                    title = "${result.actionName} · ${video.title}",
                    content = buildString {
                        append(result.result)
                        appendLine()
                        appendLine(result.sourceSummary)
                    },
                    sourceVideoId = video.aid,
                    sourceVideoTitle = video.title,
                    tags = emptyList(),
                )
                _organizeSuggestion.value = knowledgeService.autoOrganize(draft)
            } catch (e: Throwable) {
                _saveError.value = AiException.fromThrowable(e).toUserMessage()
            } finally {
                _organizing.value = false
            }
        }
    }

    fun clearOrganizeSuggestion() {
        _organizeSuggestion.value = null
    }

    fun clearSaveError() {
        _saveError.value = ""
    }

    fun refreshConfiguration() {
        viewModelScope.launch {
            _configured.value = aiRepository.isConfigured(AiFeature.ANALYSIS)
            _configurationIssue.value = aiRepository.configurationIssue(AiFeature.ANALYSIS)
            _configurationChecked.value = true
        }
    }

    fun openSettings() {
        pageNavigation.navigate(AiSettingsPage)
    }

    fun openActionManager() {
        pageNavigation.navigate(AiActionManagePage)
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000).toInt()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
        else "${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    }
}
