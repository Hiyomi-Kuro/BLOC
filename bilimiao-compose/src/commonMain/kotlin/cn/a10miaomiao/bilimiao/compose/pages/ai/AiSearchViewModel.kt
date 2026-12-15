package cn.a10miaomiao.bilimiao.compose.pages.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.a10miaomiao.bilimiao.compose.common.navigation.PageNavigation
import cn.a10miaomiao.bilimiao.compose.pages.knowledge.KnowledgeDetailPage
import cn.a10miaomiao.bilimiao.compose.pages.video.VideoDetailPage
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.core.AiException
import com.a10miaomiao.bilimiao.comm.ai.discovery.AiSearchIntent
import com.a10miaomiao.bilimiao.comm.ai.discovery.AiSearchMode
import com.a10miaomiao.bilimiao.comm.ai.discovery.AiSearchVideoResult
import com.a10miaomiao.bilimiao.comm.ai.discovery.BiliVideoCandidate
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeSearchHit
import com.a10miaomiao.bilimiao.comm.ai.settings.AiSettingsRepository
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

class AiSearchViewModel(
    override val di: DI,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val searchRepository = services.searchRepository
    private val knowledgeService = services.knowledgeService
    private val settingsRepository: AiSettingsRepository = services.settingsRepository

    private val _mode = MutableStateFlow(AiSearchMode.MIXED)
    val mode: StateFlow<AiSearchMode> = _mode.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _videos = MutableStateFlow<List<AiSearchVideoResult>>(emptyList())
    val videos: StateFlow<List<AiSearchVideoResult>> = _videos.asStateFlow()
    private val _localHits = MutableStateFlow<List<KnowledgeSearchHit>>(emptyList())
    val localHits: StateFlow<List<KnowledgeSearchHit>> = _localHits.asStateFlow()
    private val _intent = MutableStateFlow<AiSearchIntent?>(null)
    val intent: StateFlow<AiSearchIntent?> = _intent.asStateFlow()
    private val _warning = MutableStateFlow("")
    val warning: StateFlow<String> = _warning.asStateFlow()
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()
    private val _usedAi = MutableStateFlow(false)
    val usedAi: StateFlow<Boolean> = _usedAi.asStateFlow()
    private val _recentQueries = MutableStateFlow<List<String>>(emptyList())
    val recentQueries: StateFlow<List<String>> = _recentQueries.asStateFlow()
    private val _answer = MutableStateFlow("")
    val answer: StateFlow<String> = _answer.asStateFlow()
    private val _answerLoading = MutableStateFlow(false)
    val answerLoading: StateFlow<Boolean> = _answerLoading.asStateFlow()
    private val _lastQuery = MutableStateFlow("")
    val lastQuery: StateFlow<String> = _lastQuery.asStateFlow()

    init {
        viewModelScope.launch {
            _recentQueries.value = searchRepository.recentQueries()
        }
    }

    fun setMode(mode: AiSearchMode) {
        _mode.value = mode
    }

    fun search(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) {
            _error.value = "请输入想搜索的内容"
            return
        }
        _lastQuery.value = clean
        viewModelScope.launch {
            _loading.value = true
            _error.value = ""
            _warning.value = ""
            _answer.value = ""
            try {
                when (_mode.value) {
                    AiSearchMode.BILIBILI -> {
                        val result = searchRepository.searchBili(clean)
                        _videos.value = result.videos
                        _localHits.value = emptyList()
                        _intent.value = result.intent
                        _warning.value = result.warning
                        _usedAi.value = result.usedAiRerank || result.intent.usedAi
                    }
                    AiSearchMode.KNOWLEDGE -> {
                        val result = searchRepository.searchLocal(clean)
                        _videos.value = emptyList()
                        _localHits.value = result.hits
                        _intent.value = result.intent
                        _warning.value = result.warning
                        _usedAi.value = result.intent.usedAi
                    }
                    AiSearchMode.MIXED -> {
                        val result = searchRepository.searchMixed(clean)
                        _videos.value = result.videos
                        _localHits.value = result.localHits
                        _intent.value = result.intent
                        _warning.value = result.warning
                        _usedAi.value = result.usedAiRerank || result.intent.usedAi
                    }
                }
                searchRepository.recordQuery(clean, _mode.value)
                settingsRepository.addRecentSearchQuery(clean)
                _recentQueries.value = searchRepository.recentQueries()
            } catch (e: Throwable) {
                _error.value = AiException.fromThrowable(e).toUserMessage()
            } finally {
                _loading.value = false
            }
        }
    }

    fun askKnowledge() {
        val query = _lastQuery.value
        val hits = _localHits.value
        if (hits.isEmpty()) {
            _warning.value = "知识库没有命中记录，AI 不会凭空生成答案。"
            return
        }
        viewModelScope.launch {
            _answerLoading.value = true
            _error.value = ""
            runCatching { knowledgeService.answerFromKnowledge(query, hits) }
                .onSuccess { _answer.value = it.answer }
                .onFailure { _error.value = AiException.fromThrowable(it).toUserMessage() }
            _answerLoading.value = false
        }
    }

    fun openVideo(candidate: BiliVideoCandidate) {
        pageNavigation.navigate(
            VideoDetailPage(id = candidate.bvid?.takeIf { it.isNotBlank() } ?: candidate.id)
        )
    }

    fun openKnowledge(id: String) {
        pageNavigation.navigate(KnowledgeDetailPage(id))
    }

    fun openSettings() {
        pageNavigation.navigate(AiSettingsPage)
    }

    fun openRecommend() {
        pageNavigation.navigate(AiRecommendPage)
    }

    fun useRecent(query: String) {
        _lastQuery.value = query
    }

    fun clearError() {
        _error.value = ""
    }
}
