package cn.a10miaomiao.bilimiao.compose.pages.knowledge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.a10miaomiao.bilimiao.compose.base.ComposePage
import cn.a10miaomiao.bilimiao.compose.common.diViewModel
import cn.a10miaomiao.bilimiao.compose.common.localContentInsets
import cn.a10miaomiao.bilimiao.compose.common.mypage.PageConfig
import cn.a10miaomiao.bilimiao.compose.common.navigation.PageNavigation
import cn.a10miaomiao.bilimiao.compose.common.toPaddingValues
import cn.a10miaomiao.bilimiao.compose.pages.video.VideoDetailPage
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.knowledge.ReviewCard
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

@Serializable
object ReviewPage : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: ReviewViewModel = diViewModel { ReviewViewModel(it) }
        ReviewPageContent(viewModel)
    }
}

private class ReviewViewModel(
    override val di: DI,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val repository = services.knowledgeRepository

    private val _dueCards = MutableStateFlow<List<ReviewCard>>(emptyList())
    val dueCards: StateFlow<List<ReviewCard>> = _dueCards.asStateFlow()
    private val _allCards = MutableStateFlow<List<ReviewCard>>(emptyList())
    val allCards: StateFlow<List<ReviewCard>> = _allCards.asStateFlow()
    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()
    private val _showAnswer = MutableStateFlow(false)
    val showAnswer: StateFlow<Boolean> = _showAnswer.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _reviewed = MutableStateFlow(0)
    val reviewed: StateFlow<Int> = _reviewed.asStateFlow()
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _loading.value = true
            runCatching {
                _dueCards.value = repository.getReviewCards(dueOnly = true)
                _allCards.value = repository.getReviewCards(dueOnly = false)
                _currentIndex.value = 0
                _showAnswer.value = false
            }.onFailure { _error.value = it.message ?: "读取失败" }
            _loading.value = false
        }
    }

    fun toggleAnswer() {
        _showAnswer.value = !_showAnswer.value
    }

    fun next() {
        _showAnswer.value = false
        if (_currentIndex.value < _dueCards.value.lastIndex) {
            _currentIndex.value += 1
        } else {
            _currentIndex.value = _dueCards.value.size.coerceAtMost(_currentIndex.value + 1)
        }
    }

    fun grade(grade: Int) {
        val cards = _dueCards.value
        val card = cards.getOrNull(_currentIndex.value) ?: return
        viewModelScope.launch {
            runCatching { repository.reviewCard(card, grade) }
                .onSuccess {
                    _reviewed.value += 1
                    GlobalToaster.show(
                        when (grade) {
                            0 -> "10 分钟后再复习"
                            1 -> "已标记为困难"
                            2 -> "复习完成"
                            else -> "太棒了，间隔已延长"
                        }
                    )
                    val updated = repository.getReviewCards(dueOnly = true)
                    _dueCards.value = updated
                    _allCards.value = repository.getReviewCards(dueOnly = false)
                    if (_currentIndex.value > updated.lastIndex) {
                        _currentIndex.value = 0
                    }
                    _showAnswer.value = false
                }
                .onFailure { _error.value = it.message ?: "更新复习记录失败" }
        }
    }

    fun delete(card: ReviewCard) {
        viewModelScope.launch {
            runCatching { repository.deleteReviewCard(card.id) }
                .onSuccess { load() }
                .onFailure { _error.value = it.message ?: "删除失败" }
        }
    }

    fun openSource(card: ReviewCard) {
        val knowledgeId = card.knowledgeItemId
        if (!knowledgeId.isNullOrBlank()) {
            pageNavigation.navigate(KnowledgeDetailPage(knowledgeId))
            return
        }
        val videoId = card.sourceVideoId ?: return
        pageNavigation.navigate(
            VideoDetailPage(
                id = videoId,
                seekPositionMs = card.timestampMs,
            )
        )
    }

    fun openKnowledgeHome() {
        pageNavigation.navigate(KnowledgeHomePage)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewPageContent(viewModel: ReviewViewModel) {
    PageConfig(title = "复习卡片")
    val insets = localContentInsets()
    val dueCards by viewModel.dueCards.collectAsState()
    val allCards by viewModel.allCards.collectAsState()
    val currentIndex by viewModel.currentIndex.collectAsState()
    val showAnswer by viewModel.showAnswer.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val reviewed by viewModel.reviewed.collectAsState()
    val error by viewModel.error.collectAsState()
    var reviewAll by remember { mutableStateOf(false) }
    val cards = if (reviewAll) allCards else dueCards
    val current = cards.getOrNull(currentIndex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(insets.toPaddingValues()),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (reviewAll) "全部卡片" else "今日到期",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${cards.size} 张",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (cards.isNotEmpty()) {
                LinearProgressIndicator(
                    progress = { if (cards.isEmpty()) 0f else (currentIndex.toFloat() / cards.size).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        reviewAll = false
                        viewModel.load()
                    },
                ) { Text("只看到期") }
                OutlinedButton(
                    onClick = {
                        reviewAll = true
                    },
                ) { Text("复习全部") }
                OutlinedButton(onClick = viewModel::load) { Text("刷新") }
            }
            if (reviewed > 0) {
                Text(
                    text = "本次已复习 $reviewed 张",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (loading) {
                Text("正在加载…", style = MaterialTheme.typography.bodySmall)
            }
            if (error.isNotBlank()) {
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (current == null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (allCards.isEmpty()) "还没有复习卡片" else "当前没有到期的复习卡片",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (allCards.isEmpty()) {
                                "在知识条目详情页点击“生成复习卡片”，或先保存一些知识内容。"
                            } else {
                                "可以点击“复习全部”查看所有卡片，或稍后再来。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        OutlinedButton(
                            modifier = Modifier.padding(top = 8.dp),
                            onClick = viewModel::openKnowledgeHome,
                        ) { Text("返回知识库") }
                    }
                }
                return@Column
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "问题",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = current.question,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                    if (showAnswer) {
                        Text(
                            text = "答案",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = current.answer,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    } else {
                        Text(
                            text = "先在心里回答，再显示答案。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!current.sourceVideoTitle.isNullOrBlank()) {
                        Text(
                            text = "来源：${current.sourceVideoTitle}" +
                                (current.timestampMs?.let { " · ${formatKnowledgeTimestamp(it)}" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = { viewModel.openSource(current) }) {
                            Text("打开来源")
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (!showAnswer) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = viewModel::toggleAnswer,
                ) { Text("显示答案") }
            } else {
                Text(
                    text = "记忆程度",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(modifier = Modifier.weight(1f), onClick = { viewModel.grade(0) }) {
                        Text("重来", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(modifier = Modifier.weight(1f), onClick = { viewModel.grade(1) }) {
                        Text("困难")
                    }
                    TextButton(modifier = Modifier.weight(1f), onClick = { viewModel.grade(2) }) {
                        Text("一般")
                    }
                    TextButton(modifier = Modifier.weight(1f), onClick = { viewModel.grade(3) }) {
                        Text("简单")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = viewModel::next) { Text("跳过") }
                TextButton(onClick = { viewModel.delete(current) }) { Text("删除卡片") }
            }
            Spacer(Modifier.height(insets.bottomDp.dp + 10.dp))
        }
    }
}
