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
import com.a10miaomiao.bilimiao.comm.ai.discovery.RecommendationItem
import com.a10miaomiao.bilimiao.comm.ai.discovery.RecommendationFeedbackType
import com.a10miaomiao.bilimiao.comm.utils.NumberUtil
import kotlinx.serialization.Serializable

@Serializable
object AiRecommendPage : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: AiRecommendViewModel = diViewModel { AiRecommendViewModel(it) }
        AiRecommendPageContent(viewModel)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiRecommendPageContent(viewModel: AiRecommendViewModel) {
    PageConfig(title = "AI 为你推荐")
    val insets = localContentInsets()
    val interests by viewModel.interests.collectAsState()
    val sections by viewModel.sections.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    val warning by viewModel.warning.collectAsState()
    val usedAi by viewModel.usedAi.collectAsState()
    val feedback by viewModel.feedback.collectAsState()

    var interestText by remember { mutableStateOf(interests.joinToString("，")) }
    var showFeedback by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(interests) {
        if (interestText.isBlank() && interests.isNotEmpty()) {
            interestText = interests.joinToString("，")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = insets.toPaddingValues(),
    ) {
        item("header") {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "基于你的知识库、兴趣和真实搜索行为",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "推荐候选全部来自 B 站真实搜索；AI 只负责排序和解释。不会自动点赞、评论、关注或执行任何 B 站账号操作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = interestText,
                    onValueChange = { interestText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    label = { Text("我的兴趣主题（逗号分隔）") },
                    placeholder = { Text("例如：Kotlin，医学科普，肠道菌群") },
                )
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        enabled = !loading,
                        onClick = { viewModel.saveInterests(interestText) },
                    ) { Text("保存兴趣") }
                    Button(
                        enabled = !loading,
                        onClick = { viewModel.generateWithInterests(interestText) },
                    ) { Text(if (loading) "生成中…" else "生成推荐") }
                    OutlinedButton(onClick = viewModel::openKnowledgeHome) { Text("知识库") }
                    OutlinedButton(onClick = viewModel::openSettings) { Text("AI 设置") }
                }
                if (interests.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        interests.forEach { interest ->
                            AssistChip(onClick = {}, label = { Text("#$interest") })
                        }
                    }
                }
                if (feedback.isNotEmpty()) {
                    TextButton(onClick = { showFeedback = true }) {
                        Text("推荐反馈 ${feedback.size} 条")
                    }
                }
                if (loading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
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
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
                Text(
                    text = if (usedAi) {
                        "本次推荐使用了 AI 重排与理由说明；候选来自真实 B 站结果。"
                    } else {
                        "本次推荐未使用 AI 重排（可能未授权/未配置），仅使用本地规则与真实搜索结果。"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            HorizontalDivider()
        }

        if (!loading && sections.isEmpty()) {
            item("empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("还没有推荐结果", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "先设置兴趣主题，或保存一些视频/笔记作为推荐种子，然后点击“生成推荐”。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        sections.forEach { section ->
            item("section_${section.category.name}") {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${section.items.size} 条真实候选",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(section.items, key = { "${section.category.name}_${it.candidate.id}" }) { item ->
                RecommendationCard(
                    item = item,
                    onClick = { viewModel.openVideo(item) },
                    onLike = { viewModel.like(item) },
                    onFavorite = { viewModel.favorite(item) },
                    onNotInterested = { viewModel.notInterested(item) },
                    onWatched = { viewModel.watched(item) },
                    onSave = { viewModel.saveToKnowledge(item) },
                )
            }
        }

        item("bottom") {
            Spacer(Modifier.height(insets.bottomDp.dp + 12.dp))
        }
    }

    if (showFeedback) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showFeedback = false },
            title = { Text("推荐反馈") },
            text = {
                Column {
                    Text("反馈只保存在本地，用于后续推荐排序。")
                    feedback.entries.take(20).forEach { (videoId, feedbackType) ->
                        Text(
                            text = "$videoId：${feedbackType}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 2.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFeedback = false }) { Text("关闭") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.clearFeedbackHistory()
                        showFeedback = false
                    },
                ) {
                    Text("清除反馈", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}

@Composable
private fun RecommendationCard(
    item: RecommendationItem,
    onClick: () -> Unit,
    onLike: () -> Unit,
    onFavorite: () -> Unit,
    onNotInterested: () -> Unit,
    onWatched: () -> Unit,
    onSave: () -> Unit,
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
                title = item.candidate.title,
                pic = item.candidate.cover,
                upperName = item.candidate.author,
                playNum = NumberUtil.converString(item.candidate.playCount.toInt()),
                damukuNum = NumberUtil.converString(item.candidate.danmakuCount.toInt()),
                duration = item.candidate.duration,
                onClick = onClick,
            )
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = item.category.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (item.topic.isNotBlank()) {
                    Text(
                        text = " · ${item.topic}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = item.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
            if (item.association.isNotBlank()) {
                Text(
                    text = "关联：${item.association}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
            FlowRow(
                modifier = Modifier.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TextButton(onClick = onLike) { Text("喜欢") }
                TextButton(onClick = onFavorite) { Text("收藏") }
                TextButton(onClick = onNotInterested) { Text("不感兴趣") }
                TextButton(onClick = onWatched) { Text("已看过") }
                TextButton(onClick = onSave) { Text("加入知识库") }
            }
        }
    }
}
