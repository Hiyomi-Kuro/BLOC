package cn.a10miaomiao.bilimiao.compose.pages.knowledge

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import cn.a10miaomiao.bilimiao.compose.pages.ai.AiRecommendPage
import cn.a10miaomiao.bilimiao.compose.pages.ai.AiSearchPage
import cn.a10miaomiao.bilimiao.compose.pages.ai.AiSettingsPage
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeItem
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeSearchEngine
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import kotlin.time.Clock

@Serializable
object KnowledgeHomePage : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: KnowledgeHomeViewModel = diViewModel { KnowledgeHomeViewModel(it) }
        KnowledgeHomePageContent(viewModel)
    }
}

private enum class KnowledgeFilter(val label: String, val type: KnowledgeType?) {
    ALL("全部", null),
    RECENT("最近保存", null),
    RECENT_EDIT("最近编辑", null),
    NOTES("我的笔记", KnowledgeType.NOTE),
    VIDEOS("视频", KnowledgeType.VIDEO),
    SUMMARIES("AI 总结", KnowledgeType.VIDEO_SUMMARY),
    POINTS("知识点", KnowledgeType.KNOWLEDGE_POINT),
    COMMENT("评论分析", KnowledgeType.COMMENT_ANALYSIS),
    DANMAKU("弹幕分析", KnowledgeType.DANMAKU_ANALYSIS),
    CONVERSATIONS("AI 对话", KnowledgeType.AI_CONVERSATION),
}

private class KnowledgeHomeViewModel(
    override val di: DI,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val repository = services.knowledgeRepository

    private val _items = MutableStateFlow<List<KnowledgeItem>>(emptyList())
    val items: StateFlow<List<KnowledgeItem>> = _items.asStateFlow()
    private val _tags = MutableStateFlow<List<Pair<String, Int>>>(emptyList())
    val tags: StateFlow<List<Pair<String, Int>>> = _tags.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()
    private val _dueCount = MutableStateFlow(0)
    val dueCount: StateFlow<Int> = _dueCount.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            repository.changeVersion.drop(1).collect { load() }
        }
    }

    fun load() {
        viewModelScope.launch {
            _loading.value = true
            _error.value = ""
            runCatching {
                _items.value = repository.getAll()
                _tags.value = repository.allTags()
                _dueCount.value = repository.getReviewCards(dueOnly = true).size
            }.onFailure { _error.value = it.message ?: it.toString() }
            _loading.value = false
        }
    }

    fun openDetail(item: KnowledgeItem) {
        pageNavigation.navigate(KnowledgeDetailPage(item.id))
    }

    fun openNewNote() {
        pageNavigation.navigate(KnowledgeNoteEditPage())
    }

    fun openReview() {
        pageNavigation.navigate(ReviewPage)
    }

    fun openSettings() {
        pageNavigation.navigate(AiSettingsPage)
    }

    fun openSearch() {
        pageNavigation.navigate(AiSearchPage())
    }

    fun openRecommend() {
        pageNavigation.navigate(AiRecommendPage)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KnowledgeHomePageContent(viewModel: KnowledgeHomeViewModel) {
    PageConfig(title = "AI 知识库")
    val insets = localContentInsets()
    val items by viewModel.items.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    val dueCount by viewModel.dueCount.collectAsState()

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(KnowledgeFilter.ALL) }
    var tagFilter by remember { mutableStateOf("") }
    var daysFilter by remember { mutableStateOf(0) }
    var videoOnly by remember { mutableStateOf(false) }

    val visibleItems = remember(items, query, filter, tagFilter, daysFilter, videoOnly) {
        val now = Clock.System.now().toEpochMilliseconds()
        val base = when {
            query.isNotBlank() -> KnowledgeSearchEngine.search(
                items = items,
                query = query,
                limit = 200,
            ).map { it.item }
            filter == KnowledgeFilter.RECENT || filter == KnowledgeFilter.ALL ->
                items.sortedByDescending { it.updatedAt }
            else -> items.sortedByDescending { it.updatedAt }
        }
        base.asSequence()
            .filter { filter.type == null || it.type == filter.type }
            .filter { tagFilter.isBlank() || it.tags.any { tag -> tag.equals(tagFilter, true) } }
            .filter { daysFilter <= 0 || it.updatedAt >= now - daysFilter * 86_400_000L }
            .filter { !videoOnly || !it.sourceVideoId.isNullOrBlank() }
            .toList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = insets.toPaddingValues(),
    ) {
        item("header") {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "把视频变成可检索的知识",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "笔记、AI 分析、评论/弹幕洞察与复习卡片默认保存在本地。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = viewModel::openSettings) { Text("AI 设置") }
                }
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(onClick = viewModel::openNewNote) { Text("新建笔记") }
                    OutlinedButton(onClick = viewModel::openSearch) { Text("AI 搜索") }
                    OutlinedButton(onClick = viewModel::openRecommend) { Text("推荐") }
                    OutlinedButton(onClick = viewModel::openReview) {
                        Text(if (dueCount > 0) "复习 ($dueCount)" else "复习卡片")
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    label = { Text("搜索标题、正文、标签或来源视频") },
                    singleLine = true,
                )
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    KnowledgeFilter.entries.forEach { item ->
                        FilterChip(
                            selected = filter == item,
                            onClick = { filter = item },
                            label = { Text(item.label) },
                        )
                    }
                }
                FlowRow(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(0 to "全部时间", 7 to "最近 7 天", 30 to "最近 30 天").forEach { (days, label) ->
                        FilterChip(
                            selected = daysFilter == days,
                            onClick = { daysFilter = days },
                            label = { Text(label) },
                        )
                    }
                    FilterChip(
                        selected = videoOnly,
                        onClick = { videoOnly = !videoOnly },
                        label = { Text("只看视频来源") },
                    )
                }
                if (tags.isNotEmpty()) {
                    Text(
                        text = "标签",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tags.take(20).forEach { (tag, count) ->
                            AssistChip(
                                onClick = {
                                    tagFilter = if (tagFilter == tag) "" else tag
                                },
                                label = { Text("$tag ($count)") },
                            )
                        }
                    }
                }
                if (tagFilter.isNotBlank()) {
                    TextButton(onClick = { tagFilter = "" }) {
                        Text("清除标签筛选：$tagFilter")
                    }
                }
                if (loading) {
                    Text(
                        text = "正在读取本地知识库…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (error.isNotBlank()) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (!loading && visibleItems.isEmpty()) {
            item("empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("知识库还是空的", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "打开视频详情页，点击“保存到知识库”或“AI 弹幕/评论分析”，把有价值的内容沉淀下来。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Button(
                        modifier = Modifier.padding(top = 10.dp),
                        onClick = viewModel::openNewNote,
                    ) {
                        Text("先写一条笔记")
                    }
                }
            }
        }

        items(visibleItems, key = { it.id }) { item ->
            KnowledgeItemCard(
                item = item,
                onClick = { viewModel.openDetail(item) },
            )
        }

        item("bottom") {
            Spacer(Modifier.height(insets.bottomDp.dp + 12.dp))
        }
    }
}

@Composable
private fun KnowledgeItemCard(
    item: KnowledgeItem,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = item.type.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatKnowledgeTime(item.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (item.displaySummary.isNotBlank()) {
                Text(
                    text = item.displaySummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            val source = item.sourceVideoTitle
            if (!source.isNullOrBlank()) {
                Text(
                    text = "来源：$source" +
                        (item.timestampMs?.let { " · ${formatKnowledgeTimestamp(it)}" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.tags.isNotEmpty()) {
                FlowRowTagLine(item.tags)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowTagLine(tags: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tags.take(8).forEach { tag ->
            Text(
                text = "#$tag",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

fun formatKnowledgeTime(epochMs: Long): String {
    if (epochMs <= 0) return ""
    val dateTime = kotlinx.datetime.Instant.fromEpochMilliseconds(epochMs)
        .toLocalDateTime(TimeZone.currentSystemDefault())
    val now = Clock.System.now().toEpochMilliseconds()
    val diff = now - epochMs
    return when {
        diff in 0..60_000 -> "刚刚"
        diff in 0..3_600_000 -> "${diff / 60_000} 分钟前"
        diff in 0..86_400_000 -> "${diff / 3_600_000} 小时前"
        diff in 0..7 * 86_400_000L -> "${diff / 86_400_000} 天前"
        else -> "${dateTime.year}-${dateTime.month.number.toString().padStart(2, '0')}-${dateTime.day.toString().padStart(2, '0')}"
    }
}

fun formatKnowledgeTimestamp(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000).toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    else "${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
}
