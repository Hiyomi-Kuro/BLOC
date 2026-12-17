package cn.a10miaomiao.bilimiao.compose.pages.ai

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import cn.a10miaomiao.bilimiao.compose.base.ComposePage
import cn.a10miaomiao.bilimiao.compose.common.diViewModel
import cn.a10miaomiao.bilimiao.compose.common.localContentInsets
import cn.a10miaomiao.bilimiao.compose.common.mypage.PageConfig
import cn.a10miaomiao.bilimiao.compose.common.toPaddingValues
import cn.a10miaomiao.bilimiao.compose.components.video.VideoItemBox
import cn.a10miaomiao.bilimiao.compose.pages.ai.components.AiMarkdownText
import com.a10miaomiao.bilimiao.comm.ai.discovery.AiSearchMode
import com.a10miaomiao.bilimiao.comm.ai.discovery.AiSearchVideoResult
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeSearchHit
import com.a10miaomiao.bilimiao.comm.utils.NumberUtil
import kotlinx.serialization.Serializable

@Serializable
class AiSearchPage(
    val initialQuery: String = "",
) : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: AiSearchViewModel = diViewModel { AiSearchViewModel(it) }
        AiSearchPageContent(viewModel, initialQuery)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSearchPageContent(viewModel: AiSearchViewModel, initialQuery: String) {
    PageConfig(title = "AI 智能搜索")
    val insets = localContentInsets()
    val mode by viewModel.mode.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val videos by viewModel.videos.collectAsState()
    val localHits by viewModel.localHits.collectAsState()
    val intent by viewModel.intent.collectAsState()
    val warning by viewModel.warning.collectAsState()
    val error by viewModel.error.collectAsState()
    val usedAi by viewModel.usedAi.collectAsState()
    val recentQueries by viewModel.recentQueries.collectAsState()
    val answer by viewModel.answer.collectAsState()
    val answerLoading by viewModel.answerLoading.collectAsState()

    var query by remember { mutableStateOf(initialQuery) }
    var searched by remember { mutableStateOf(false) }

    fun doSearch() {
        if (query.isBlank()) return
        searched = true
        viewModel.search(query)
    }
    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) {
            query = initialQuery
            searched = true
            viewModel.search(initialQuery)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = insets.toPaddingValues(),
    ) {
        item("search") {
            Column(modifier = Modifier.padding(12.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("用自然语言描述你想找什么") },
                    placeholder = { Text("例如：找一些讲解肠道菌群与炎症性肠病关系的视频") },
                    maxLines = 3,
                )
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AiSearchMode.entries.forEach { searchMode ->
                        FilterChip(
                            selected = mode == searchMode,
                            onClick = { viewModel.setMode(searchMode) },
                            label = { Text(searchMode.label) },
                        )
                    }
                }
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Button(enabled = !loading && query.isNotBlank(), onClick = ::doSearch) {
                        Text(if (loading) "搜索中…" else "搜索")
                    }
                    OutlinedButton(onClick = viewModel::openSettings) { Text("AI 设置") }
                    OutlinedButton(onClick = viewModel::openRecommend) { Text("AI 推荐") }
                }
                if (recentQueries.isNotEmpty()) {
                    Text(
                        text = "最近搜索",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        recentQueries.take(8).forEach { recent ->
                            AssistChip(
                                onClick = {
                                    query = recent
                                    viewModel.useRecent(recent)
                                },
                                label = { Text(recent.take(24), maxLines = 1) },
                            )
                        }
                    }
                }
                if (loading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                }
                if (error.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = error,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = viewModel::clearError) { Text("关闭") }
                        }
                    }
                }
                if (warning.isNotBlank()) {
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (intent != null) {
                    IntentCard(
                        intent = intent!!,
                        usedAi = usedAi,
                    )
                }
                Text(
                    text = "规则：B 站视频必须来自真实搜索 API；个人知识库结果必须来自本地真实记录。AI 只做意图扩展、排序和理由说明。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            HorizontalDivider()
        }

        if (searched && !loading && videos.isEmpty() && localHits.isEmpty() && error.isBlank()) {
            item("empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("没有找到结果", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "可以换一种表述，或切换搜索模式。AI 不会为了凑结果而编造视频。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        if (localHits.isNotEmpty()) {
            item("local_header") {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "个人知识库 · ${localHits.size} 条",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "以下内容来自你本地保存的真实记录，不是 AI 生成。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        modifier = Modifier.padding(top = 4.dp),
                        enabled = !answerLoading,
                        onClick = viewModel::askKnowledge,
                    ) {
                        Text(if (answerLoading) "正在基于记录回答…" else "让 AI 基于这些记录回答")
                    }
                }
            }
            items(localHits, key = { "local_${it.item.id}" }) { hit ->
                KnowledgeHitCard(hit = hit, onClick = { viewModel.openKnowledge(hit.item.id) })
            }
            if (answer.isNotBlank()) {
                item("local_answer") {
                    Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "AI 基于知识库的回答",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            AiMarkdownText(
                                markdown = answer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                            )
                            Text(
                                text = "回答仅基于上方检索到的真实记录；请以原始笔记为准。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (videos.isNotEmpty()) {
            item("video_header") {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "B 站真实视频 · ${videos.size} 条",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "视频信息来自 B 站搜索接口；AI 理由只解释相关性，不改变真实标题/数据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(videos, key = { "video_${it.candidate.id}" }) { result ->
                VideoResultCard(result = result, onClick = { viewModel.openVideo(result.candidate) })
            }
        }

        item("bottom") {
            Spacer(Modifier.height(insets.bottomDp.dp + 12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntentCard(
    intent: com.a10miaomiao.bilimiao.comm.ai.discovery.AiSearchIntent,
    usedAi: Boolean,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = if (usedAi) "AI 已理解搜索意图" else "本地关键词解析",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (intent.summary.isNotBlank()) {
                Text(
                    text = intent.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (intent.keywords + intent.synonyms + intent.relatedConcepts).distinct().take(12).forEach {
                    Text(
                        text = "#$it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (intent.difficulty.isNotBlank()) {
                Text(
                    text = "难度偏好：${intent.difficulty}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VideoResultCard(
    result: AiSearchVideoResult,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Column(modifier = Modifier.padding(bottom = 8.dp)) {
            VideoItemBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                title = result.candidate.title,
                pic = result.candidate.cover,
                upperName = result.candidate.author,
                playNum = NumberUtil.converString(result.candidate.playCount.toInt()),
                damukuNum = NumberUtil.converString(result.candidate.danmakuCount.toInt()),
                duration = result.candidate.duration,
                onClick = onClick,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = "相关性 ${result.relevance}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = result.candidate.sourceQuery.take(30),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = result.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun KnowledgeHitCard(
    hit: KnowledgeSearchHit,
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
                Text(
                    text = hit.item.type.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "相关度 ${hit.score.toInt()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = hit.item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hit.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
            if (!hit.item.sourceVideoTitle.isNullOrBlank()) {
                Text(
                    text = "来源：${hit.item.sourceVideoTitle}" +
                        (hit.item.timestampMs?.let {
                            " · " + cn.a10miaomiao.bilimiao.compose.pages.knowledge.formatKnowledgeTimestamp(it)
                        } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hit.item.tags.isNotEmpty()) {
                Text(
                    text = hit.item.tags.joinToString(" ") { "#$it" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
