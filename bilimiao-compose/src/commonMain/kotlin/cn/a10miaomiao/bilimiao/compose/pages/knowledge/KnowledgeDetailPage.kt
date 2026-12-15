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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import cn.a10miaomiao.bilimiao.compose.base.ComposePage
import cn.a10miaomiao.bilimiao.compose.common.diViewModel
import cn.a10miaomiao.bilimiao.compose.common.localContentInsets
import cn.a10miaomiao.bilimiao.compose.common.mypage.PageConfig
import cn.a10miaomiao.bilimiao.compose.common.toPaddingValues
import cn.a10miaomiao.bilimiao.compose.pages.ai.components.AiMarkdownText
import cn.a10miaomiao.bilimiao.compose.platform.LocalPlatformContext
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeItem
import com.a10miaomiao.bilimiao.comm.ai.knowledge.RelationSuggestion
import com.a10miaomiao.bilimiao.comm.ai.knowledge.ReviewCard
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
class KnowledgeDetailPage(
    val id: String,
) : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: KnowledgeDetailViewModel = diViewModel(key = "knowledge-detail-$id") {
            KnowledgeDetailViewModel(it, id)
        }
        KnowledgeDetailPageContent(viewModel)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KnowledgeDetailPageContent(viewModel: KnowledgeDetailViewModel) {
    PageConfig(title = "知识详情")
    val insets = localContentInsets()
    val platform = LocalPlatformContext.current
    val item by viewModel.item.collectAsState()
    val relations by viewModel.relations.collectAsState()
    val cards by viewModel.cards.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val operation by viewModel.operation.collectAsState()
    val error by viewModel.error.collectAsState()
    val organization by viewModel.organization.collectAsState()
    val suggestions by viewModel.relationSuggestions.collectAsState()
    val relationWarning by viewModel.relationWarning.collectAsState()

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showPrompt by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = insets.toPaddingValues(),
    ) {
        item("header") {
            Column(modifier = Modifier.padding(12.dp)) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.height(24.dp))
                }
                val current = item
                if (current == null) {
                    if (!loading) Text("知识条目不存在或已被删除")
                    return@Column
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = current.type.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "更新于 ${formatKnowledgeTime(current.updatedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (current.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        current.tags.forEach { tag ->
                            AssistChip(onClick = {}, label = { Text("#$tag") })
                        }
                    }
                }
                if (!current.sourceVideoTitle.isNullOrBlank()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clickable { viewModel.openVideo() },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "来源视频：${current.sourceVideoTitle}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        current.sourceAuthor?.takeIf { it.isNotBlank() }?.let { append("UP：$it · ") }
                                        current.timestampMs?.let { append("时间戳 ${formatKnowledgeTimestamp(it)} · ") }
                                        append("点击回到视频")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text("打开", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (operation.isNotBlank()) {
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.height(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = " $operation…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                            modifier = Modifier.padding(8.dp),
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
                FlowRow(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(onClick = viewModel::openEdit) { Text("编辑") }
                    OutlinedButton(onClick = viewModel::requestAutoOrganize) { Text("AI 整理") }
                    OutlinedButton(onClick = viewModel::generateCards) { Text("生成复习卡片") }
                    OutlinedButton(onClick = viewModel::suggestRelations) { Text("发现关联") }
                    OutlinedButton(
                        onClick = {
                            viewModel.copyContent(current.content) { platform.copyToClipboard(it) }
                        },
                    ) { Text("复制") }
                    OutlinedButton(onClick = { showDeleteDialog = true }) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            HorizontalDivider()
        }

        item("content") {
            val current = item
            if (current != null) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (current.summary.isNotBlank() &&
                        !current.content.contains(current.summary)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = current.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    AiMarkdownText(
                        markdown = current.content,
                        modifier = Modifier.fillMaxWidth(),
                        onTimestampClick = { viewModel.openVideoAt(it) },
                        validTimestampsMs = emptySet(),
                    )
                    MetadataBox(
                        metadataJson = current.metadataJson,
                        showPrompt = showPrompt,
                        onTogglePrompt = { showPrompt = !showPrompt },
                    )
                }
                HorizontalDivider()
            }
        }

        item("relations") {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "知识关联",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::suggestRelations) {
                        Text("发现关联")
                    }
                }
                if (relations.isEmpty()) {
                    Text(
                        text = "还没有确认的知识关联。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    relations.forEach { relation ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.openRelation(relation) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = relation.otherItemTitle.ifBlank { "相关条目" },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "${relation.relationType.label}：${relation.reason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(onClick = { viewModel.deleteRelation(relation.id) }) {
                                Text("移除")
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }

        item("cards") {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "复习卡片",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::openReview) { Text("去复习") }
                }
                if (cards.isEmpty()) {
                    Text(
                        text = "还没有复习卡片。可点击「生成复习卡片」（需要 AI 配置）或手动复习。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    cards.forEach { card -> ReviewCardRow(card, onDelete = { viewModel.deleteCard(card) }) }
                }
            }
        }

        item("bottom") {
            Spacer(Modifier.height(insets.bottomDp.dp + 12.dp))
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除知识条目") },
            text = { Text("删除后无法恢复，相关知识与复习卡片会一并删除。确定吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.delete()
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
            },
        )
    }

    organization?.let { suggestion ->
        OrganizationDialog(
            suggestion = suggestion,
            onApply = viewModel::applyOrganization,
            onDismiss = viewModel::clearOrganization,
        )
    }

    if (suggestions.isNotEmpty()) {
        RelationSuggestionDialog(
            suggestions = suggestions,
            warning = relationWarning,
            onConfirm = viewModel::confirmRelations,
            onDismiss = viewModel::clearRelationSuggestions,
        )
    }
}

@Composable
private fun MetadataBox(
    metadataJson: String,
    showPrompt: Boolean,
    onTogglePrompt: () -> Unit,
) {
    if (metadataJson.isBlank()) return
    val meta = remember(metadataJson) {
        runCatching { Json.parseToJsonElement(metadataJson) as? JsonObject }.getOrNull()
    } ?: return
    val actionName = meta["actionName"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val modelId = meta["modelId"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val sourceSummary = meta["sourceSummary"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val prompt = meta["prompt"]?.jsonPrimitive?.contentOrNull.orEmpty()
    if (actionName.isBlank() && prompt.isBlank() && sourceSummary.isBlank()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        Text(
            text = "分析信息",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (actionName.isNotBlank()) {
            Text("操作按钮：$actionName", style = MaterialTheme.typography.bodySmall)
        }
        if (modelId.isNotBlank()) {
            Text("模型：$modelId", style = MaterialTheme.typography.bodySmall)
        }
        if (sourceSummary.isNotBlank()) {
            Text(
                text = sourceSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (prompt.isNotBlank()) {
            TextButton(onClick = onTogglePrompt) {
                Text(if (showPrompt) "收起使用的提示词" else "查看使用的提示词")
            }
            if (showPrompt) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        ),
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewCardRow(card: ReviewCard, onDelete: () -> Unit) {
    var showAnswer by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = "Q：${card.question}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            TextButton(onClick = { showAnswer = !showAnswer }) {
                Text(if (showAnswer) "收起答案" else "显示答案")
            }
            if (showAnswer) {
                Text("A：${card.answer}", style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "复习 ${card.reviewCount} 次 · 下次 ${formatKnowledgeTime(card.dueAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDelete) { Text("删除") }
            }
        }
    }
}

@Composable
private fun OrganizationDialog(
    suggestion: com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeOrganizationSuggestion,
    onApply: (String, String, List<String>, com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType?) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(suggestion.title) }
    var summary by remember { mutableStateOf(suggestion.summary) }
    var tags by remember { mutableStateOf(suggestion.tags.joinToString("，")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI 整理建议") },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp)) {
                Text(
                    text = "AI 只提供建议，不会自动覆盖你手动设置的内容；确认后才保存。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("标题") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("摘要") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("标签（逗号分隔）") },
                    modifier = Modifier.fillMaxWidth(),
                )
                val suggestedType = suggestion.type
                if (suggestedType != null) {
                    Text(
                        text = "建议类型：${suggestedType.label}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onApply(
                        title,
                        summary,
                        tags.split(',', '，', ' ').map { it.trim() }.filter { it.isNotBlank() },
                        suggestion.type,
                    )
                },
            ) { Text("应用建议") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun RelationSuggestionDialog(
    suggestions: List<RelationSuggestion>,
    warning: String,
    onConfirm: (List<RelationSuggestion>) -> Unit,
    onDismiss: () -> Unit,
) {
    val selected = remember { mutableStateListOf<String>().apply { addAll(suggestions.map { it.toItemId }) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("发现知识关联") },
        text = {
            Column(modifier = Modifier.heightIn(max = 440.dp)) {
                if (warning.isNotBlank()) {
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                suggestions.forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (suggestion.toItemId in selected) selected.remove(suggestion.toItemId)
                                else selected.add(suggestion.toItemId)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Checkbox(
                            checked = suggestion.toItemId in selected,
                            onCheckedChange = {
                                if (it) selected.add(suggestion.toItemId) else selected.remove(suggestion.toItemId)
                            },
                        )
                        Column(modifier = Modifier.padding(top = 8.dp)) {
                            Text(
                                text = suggestion.toItemTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${suggestion.relationType.label}：${suggestion.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = {
                    onConfirm(suggestions.filter { it.toItemId in selected })
                },
            ) { Text("确认关联") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
