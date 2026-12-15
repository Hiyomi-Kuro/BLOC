package cn.a10miaomiao.bilimiao.compose.pages.knowledge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.a10miaomiao.bilimiao.compose.common.navigation.PageNavigation
import cn.a10miaomiao.bilimiao.compose.pages.video.VideoDetailPage
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.core.AiException
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeItem
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeOrganizationSuggestion
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeRelation
import com.a10miaomiao.bilimiao.comm.ai.knowledge.RelationSuggestion
import com.a10miaomiao.bilimiao.comm.ai.knowledge.ReviewCard
import com.a10miaomiao.bilimiao.comm.delegate.player.BasePlayerDelegate
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

class KnowledgeDetailViewModel(
    override val di: DI,
    private val itemId: String,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val playerDelegate: BasePlayerDelegate by instance()
    private val repository = services.knowledgeRepository
    private val knowledgeService = services.knowledgeService

    private val _item = MutableStateFlow<KnowledgeItem?>(null)
    val item: StateFlow<KnowledgeItem?> = _item.asStateFlow()
    private val _relations = MutableStateFlow<List<KnowledgeRelation>>(emptyList())
    val relations: StateFlow<List<KnowledgeRelation>> = _relations.asStateFlow()
    private val _cards = MutableStateFlow<List<ReviewCard>>(emptyList())
    val cards: StateFlow<List<ReviewCard>> = _cards.asStateFlow()
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _operation = MutableStateFlow("")
    val operation: StateFlow<String> = _operation.asStateFlow()
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()
    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    private val _organization = MutableStateFlow<KnowledgeOrganizationSuggestion?>(null)
    val organization: StateFlow<KnowledgeOrganizationSuggestion?> = _organization.asStateFlow()
    private val _relationSuggestions = MutableStateFlow<List<RelationSuggestion>>(emptyList())
    val relationSuggestions: StateFlow<List<RelationSuggestion>> = _relationSuggestions.asStateFlow()
    private val _relationWarning = MutableStateFlow("")
    val relationWarning: StateFlow<String> = _relationWarning.asStateFlow()
    private val _cardsReady = MutableStateFlow(0)
    val cardsReady: StateFlow<Int> = _cardsReady.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            repository.changeVersion.collect { load(silent = true) }
        }
    }

    fun load(silent: Boolean = false) {
        if (!silent) _loading.value = true
        viewModelScope.launch {
            runCatching {
                _item.value = repository.getById(itemId)
                _relations.value = repository.getRelations(itemId)
                _cards.value = repository.getCardsForItem(itemId)
            }.onFailure { _error.value = it.message ?: it.toString() }
            _loading.value = false
        }
    }

    fun openEdit() {
        _item.value?.let { pageNavigation.navigate(KnowledgeEditPage(it.id)) }
    }

    fun delete() {
        viewModelScope.launch {
            _operation.value = "删除"
            runCatching { repository.deleteItem(itemId) }
                .onSuccess {
                    _deleted.value = true
                    GlobalToaster.show("已删除知识条目")
                    pageNavigation.popBackStack()
                }
                .onFailure { _error.value = it.message ?: "删除失败" }
            _operation.value = ""
        }
    }

    fun openVideo() {
        openVideoAt(_item.value?.timestampMs)
    }

    fun openVideoAt(timestamp: Long?) {
        val item = _item.value ?: return
        val videoId = item.sourceBvid?.takeIf { it.isNotBlank() } ?: item.sourceVideoId ?: return
        val sameVideo = timestamp != null &&
            playerDelegate.isOpened() &&
            (playerDelegate.getSourceIds().aid == item.sourceVideoId ||
                playerDelegate.getSourceIds().aid == item.sourceBvid)
        if (sameVideo) {
            playerDelegate.seekTo(timestamp)
            GlobalToaster.show("已跳转到 ${formatKnowledgeTimestamp(timestamp)}")
        } else {
            pageNavigation.navigate(
                VideoDetailPage(
                    id = videoId,
                    seekPositionMs = timestamp,
                )
            )
        }
    }

    fun copyContent(content: String, platformCopy: (String) -> Unit) {
        platformCopy(content)
        GlobalToaster.show("已复制知识内容")
    }

    fun requestAutoOrganize() {
        val item = _item.value ?: return
        viewModelScope.launch {
            _operation.value = "AI 自动整理"
            _error.value = ""
            runCatching { knowledgeService.autoOrganize(item) }
                .onSuccess { _organization.value = it }
                .onFailure { _error.value = AiException.fromThrowable(it).toUserMessage() }
            _operation.value = ""
        }
    }

    fun applyOrganization(
        title: String,
        summary: String,
        tags: List<String>,
        type: com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType?,
    ) {
        val item = _item.value ?: return
        viewModelScope.launch {
            _operation.value = "应用整理建议"
            runCatching {
                repository.updateItem(
                    item.copy(
                        title = title.ifBlank { item.title },
                        summary = summary.ifBlank { item.summary },
                        tags = if (tags.isNotEmpty()) tags else item.tags,
                        type = type ?: item.type,
                    )
                )
            }.onSuccess {
                _item.value = it
                _organization.value = null
                GlobalToaster.show("已应用 AI 整理建议")
            }.onFailure { _error.value = it.message ?: "更新失败" }
            _operation.value = ""
        }
    }

    fun clearOrganization() {
        _organization.value = null
    }

    fun suggestRelations() {
        val item = _item.value ?: return
        viewModelScope.launch {
            _operation.value = "分析关联"
            _error.value = ""
            runCatching { repository.suggestRelations(item.id, services.repository) }
                .onSuccess {
                    _relationSuggestions.value = it.suggestions
                    _relationWarning.value = it.warning.ifBlank {
                        if (it.usedAi) "AI 已分析关联并校验为真实本地条目。" else "使用本地标签/关键词匹配得到建议。"
                    }
                }
                .onFailure { _error.value = it.message ?: "关联分析失败" }
            _operation.value = ""
        }
    }

    fun confirmRelations(selected: List<RelationSuggestion>) {
        val item = _item.value ?: return
        viewModelScope.launch {
            _operation.value = "保存关联"
            runCatching { repository.confirmRelations(item.id, selected) }
                .onSuccess {
                    _relationSuggestions.value = emptyList()
                    _relationWarning.value = ""
                    load(silent = true)
                    GlobalToaster.show("已保存 ${selected.size} 条知识关联")
                }
                .onFailure { _error.value = it.message ?: "保存关联失败" }
            _operation.value = ""
        }
    }

    fun clearRelationSuggestions() {
        _relationSuggestions.value = emptyList()
        _relationWarning.value = ""
    }

    fun deleteRelation(id: String) {
        viewModelScope.launch {
            runCatching { repository.deleteRelation(id) }
                .onSuccess {
                    load(silent = true)
                    GlobalToaster.show("已删除关联")
                }
                .onFailure { _error.value = it.message ?: "删除失败" }
        }
    }

    fun openRelation(relation: KnowledgeRelation) {
        val target = if (relation.fromItemId == itemId) relation.toItemId else relation.fromItemId
        if (target.isNotBlank()) pageNavigation.navigate(KnowledgeDetailPage(target))
    }

    fun generateCards() {
        val item = _item.value ?: return
        viewModelScope.launch {
            _operation.value = "生成复习卡片"
            _error.value = ""
            runCatching {
                val drafts = knowledgeService.generateReviewCards(item, 5)
                repository.createReviewCards(item, drafts)
            }.onSuccess {
                _cardsReady.value += 1
                load(silent = true)
                GlobalToaster.show("已生成 ${it.size} 张复习卡片")
            }.onFailure { _error.value = AiException.fromThrowable(it).toUserMessage() }
            _operation.value = ""
        }
    }

    fun deleteCard(card: ReviewCard) {
        viewModelScope.launch {
            runCatching { repository.deleteReviewCard(card.id) }
                .onSuccess {
                    load(silent = true)
                    GlobalToaster.show("已删除复习卡片")
                }
                .onFailure { _error.value = it.message ?: "删除失败" }
        }
    }

    fun openReview() {
        pageNavigation.navigate(ReviewPage)
    }

    fun clearError() {
        _error.value = ""
    }
}
