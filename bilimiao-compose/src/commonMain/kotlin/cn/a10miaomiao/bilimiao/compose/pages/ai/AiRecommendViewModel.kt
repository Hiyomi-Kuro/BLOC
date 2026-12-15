package cn.a10miaomiao.bilimiao.compose.pages.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.a10miaomiao.bilimiao.compose.common.navigation.PageNavigation
import cn.a10miaomiao.bilimiao.compose.pages.knowledge.KnowledgeHomePage
import cn.a10miaomiao.bilimiao.compose.pages.video.VideoDetailPage
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.core.AiException
import com.a10miaomiao.bilimiao.comm.ai.discovery.RecommendationFeedbackType
import com.a10miaomiao.bilimiao.comm.ai.discovery.RecommendationItem
import com.a10miaomiao.bilimiao.comm.ai.discovery.RecommendationResult
import com.a10miaomiao.bilimiao.comm.ai.discovery.RecommendationSection
import com.a10miaomiao.bilimiao.comm.ai.discovery.RecommendationUserSignals
import com.a10miaomiao.bilimiao.comm.ai.settings.AiSettingsRepository
import com.a10miaomiao.bilimiao.comm.store.UserLibraryStore
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

class AiRecommendViewModel(
    override val di: DI,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val recommendationRepository = services.recommendationRepository
    private val knowledgeRepository = services.knowledgeRepository
    private val settingsRepository: AiSettingsRepository = services.settingsRepository
    private val userLibraryStore: UserLibraryStore by instance()

    private val _interests = MutableStateFlow<List<String>>(emptyList())
    val interests: StateFlow<List<String>> = _interests.asStateFlow()
    private val _sections = MutableStateFlow<List<RecommendationSection>>(emptyList())
    val sections: StateFlow<List<RecommendationSection>> = _sections.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()
    private val _warning = MutableStateFlow("")
    val warning: StateFlow<String> = _warning.asStateFlow()
    private val _usedAi = MutableStateFlow(false)
    val usedAi: StateFlow<Boolean> = _usedAi.asStateFlow()
    private val _feedback = MutableStateFlow<Map<String, String>>(emptyMap())
    val feedback: StateFlow<Map<String, String>> = _feedback.asStateFlow()

    init {
        viewModelScope.launch {
            val settings = settingsRepository.awaitLoaded()
            _interests.value = settings.recommendationInterests
            _feedback.value = recommendationRepository.getFeedbackMap()
        }
    }

    fun saveInterests(text: String) {
        val values = text.split(',', '，', ' ', '、')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        _interests.value = values
        viewModelScope.launch {
            settingsRepository.setRecommendationInterests(values)
            GlobalToaster.show("兴趣主题已保存")
        }
    }

    fun generateWithInterests(text: String) {
        val values = text.split(',', '，', ' ', '、')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        _interests.value = values
        viewModelScope.launch {
            settingsRepository.setRecommendationInterests(values)
            generate()
        }
    }

    fun generate() {
        viewModelScope.launch {
            _loading.value = true
            _error.value = ""
            _warning.value = ""
            try {
                val settings = settingsRepository.awaitLoaded()
                val knowledge = knowledgeRepository.getAll()
                val library = userLibraryStore.state
                val signals = RecommendationUserSignals(
                    interests = settings.recommendationInterests,
                    recentQueries = settings.recentSearchQueries,
                    historyTitles = library.history.map { it.title },
                    watchLaterTitles = library.watchLater.map { it.title },
                    savedItems = knowledge,
                )
                val result = recommendationRepository.generate(signals)
                _sections.value = result.sections
                _usedAi.value = result.usedAi
                _warning.value = result.warning
                _feedback.value = recommendationRepository.getFeedbackMap()
            } catch (e: Throwable) {
                _error.value = AiException.fromThrowable(e).toUserMessage()
            } finally {
                _loading.value = false
            }
        }
    }

    fun like(item: RecommendationItem) {
        viewModelScope.launch {
            recommendationRepository.setFeedback(item, RecommendationFeedbackType.LIKE)
            _feedback.value = recommendationRepository.getFeedbackMap()
            GlobalToaster.show("已记录喜欢，会影响后续推荐")
        }
    }

    fun favorite(item: RecommendationItem) {
        viewModelScope.launch {
            recommendationRepository.setFeedback(item, RecommendationFeedbackType.FAVORITE)
            _feedback.value = recommendationRepository.getFeedbackMap()
            GlobalToaster.show("已收藏到本地推荐反馈")
        }
    }

    fun notInterested(item: RecommendationItem) {
        viewModelScope.launch {
            recommendationRepository.setFeedback(item, RecommendationFeedbackType.NOT_INTERESTED)
            _sections.value = _sections.value.mapNotNull { section ->
                val items = section.items.filterNot { it.candidate.id == item.candidate.id }
                if (items.isEmpty()) null else section.copy(items = items)
            }
            _feedback.value = recommendationRepository.getFeedbackMap()
            GlobalToaster.show("已隐藏这类推荐")
        }
    }

    fun watched(item: RecommendationItem) {
        viewModelScope.launch {
            recommendationRepository.setFeedback(item, RecommendationFeedbackType.WATCHED)
            _feedback.value = recommendationRepository.getFeedbackMap()
            GlobalToaster.show("已标记为看过")
        }
    }

    fun saveToKnowledge(item: RecommendationItem) {
        viewModelScope.launch {
            runCatching { recommendationRepository.saveToKnowledge(item) }
                .onSuccess {
                    _feedback.value = recommendationRepository.getFeedbackMap()
                    GlobalToaster.show("已加入 AI 知识库")
                }
                .onFailure { _error.value = it.message ?: "加入知识库失败" }
        }
    }

    fun openVideo(item: RecommendationItem) {
        val candidate = item.candidate
        pageNavigation.navigate(
            VideoDetailPage(id = candidate.bvid?.takeIf { it.isNotBlank() } ?: candidate.id)
        )
    }

    fun openKnowledgeHome() {
        pageNavigation.navigate(KnowledgeHomePage)
    }

    fun openSearch() {
        pageNavigation.navigate(AiSearchPage())
    }

    fun openSettings() {
        pageNavigation.navigate(AiSettingsPage)
    }

    fun clearFeedbackHistory() {
        viewModelScope.launch {
            recommendationRepository.clearFeedback()
            _feedback.value = emptyMap()
            GlobalToaster.show("推荐反馈已清除")
        }
    }

    fun clearError() {
        _error.value = ""
    }
}
