package cn.a10miaomiao.bilimiao.compose.pages.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import cn.a10miaomiao.bilimiao.compose.base.ComposePage
import cn.a10miaomiao.bilimiao.compose.common.diViewModel
import cn.a10miaomiao.bilimiao.compose.common.localContentInsets
import cn.a10miaomiao.bilimiao.compose.common.mypage.PageConfig
import cn.a10miaomiao.bilimiao.compose.common.toPaddingValues
import cn.a10miaomiao.bilimiao.compose.pages.ai.components.AiMarkdownText
import cn.a10miaomiao.bilimiao.compose.pages.ai.components.AiTimestampChips
import cn.a10miaomiao.bilimiao.compose.pages.ai.components.formatTimestamp
import cn.a10miaomiao.bilimiao.compose.pages.ai.components.unverifiedTimestampCount
import cn.a10miaomiao.bilimiao.compose.platform.LocalPlatformContext
import com.a10miaomiao.bilimiao.comm.ai.analysis.AiActionButton
import com.a10miaomiao.bilimiao.comm.ai.context.AiVideoContext
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeOrganizationSuggestion
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.serialization.Serializable
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import androidx.compose.runtime.Composable as Compose

@Serializable
class AiAnalysisPage(
    val aid: String,
    val bvid: String,
    val cid: String,
    val title: String,
    val description: String = "",
    val author: String = "",
    val cover: String = "",
    val durationMs: Long = 0,
    val currentPositionMs: Long = 0,
    val url: String = "",
) : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: AiAnalysisViewModel = diViewModel(key = "ai-analysis-$aid") { di ->
            AiAnalysisViewModel(
                di = di,
                video = AiVideoContext(
                    aid = aid,
                    bvid = bvid,
                    cid = cid,
                    title = title,
                    description = description,
                    author = author,
                    cover = cover,
                    durationMs = durationMs,
                    currentPositionMs = currentPositionMs,
                    url = url,
                ),
            )
        }
        AiAnalysisPageContent(viewModel)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiAnalysisPageContent(viewModel: AiAnalysisViewModel) {
    PageConfig(title = "AI 弹幕与评论分析")
    val insets = localContentInsets()
    val platformContext = LocalPlatformContext.current

    val actions by viewModel.actions.collectAsState()
    val actionsLoaded by viewModel.actionsLoaded.collectAsState()
    val sourceScope by viewModel.sourceScope.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val comments by viewModel.comments.collectAsState()
    val commentsLoading by viewModel.commentsLoading.collectAsState()
    val commentsError by viewModel.commentsError.collectAsState()
    val commentPages by viewModel.commentPages.collectAsState()
    val commentTotal by viewModel.commentTotal.collectAsState()
    val commentHasMore by viewModel.commentHasMore.collectAsState()
    val danmaku by viewModel.danmaku.collectAsState()
    val danmakuLoading by viewModel.danmakuLoading.collectAsState()
    val danmakuError by viewModel.danmakuError.collectAsState()
    val selectedActionId by viewModel.selectedActionId.collectAsState()
    val resultText by viewModel.resultText.collectAsState()
    val currentResult by viewModel.currentResult.collectAsState()
    val streaming by viewModel.streaming.collectAsState()
    val progressText by viewModel.progressText.collectAsState()
    val analysisError by viewModel.analysisError.collectAsState()
    val fromCache by viewModel.fromCache.collectAsState()
    val configurationIssue by viewModel.configurationIssue.collectAsState()
    val configured by viewModel.configured.collectAsState()
    val configurationChecked by viewModel.configurationChecked.collectAsState()
    val pendingConsentAction by viewModel.pendingConsentAction.collectAsState()
    val followUpMessages by viewModel.followUpMessages.collectAsState()
    val followUpStreamText by viewModel.followUpStreamText.collectAsState()
    val followUpStreaming by viewModel.followUpStreaming.collectAsState()
    val followUpError by viewModel.followUpError.collectAsState()
    val saving by viewModel.saving.collectAsState()
    val saveSuccess by viewModel.saveSuccess.collectAsState()
    val saveError by viewModel.saveError.collectAsState()
    val organizing by viewModel.organizing.collectAsState()
    val organizeSuggestion by viewModel.organizeSuggestion.collectAsState()

    var showRawData by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var saveTitle by remember { mutableStateOf("") }
    var saveTags by remember { mutableStateOf("") }
    var saveType by remember { mutableStateOf(KnowledgeType.COMMENT_ANALYSIS) }
    var followUpInput by remember { mutableStateOf("") }

    LaunchedEffect(currentResult) {
        if (currentResult != null && saveTitle.isBlank()) {
            saveTitle = "${currentResult?.actionName} · ${viewModel.video.title}"
            saveType = when {
                currentResult?.actionName?.contains("总结") == true -> KnowledgeType.VIDEO_SUMMARY
                currentResult?.scope == AiSourceScope.DANMAKU -> KnowledgeType.DANMAKU_ANALYSIS
                else -> KnowledgeType.COMMENT_ANALYSIS
            }
        }
    }
    LaunchedEffect(organizeSuggestion) {
        val suggestion = organizeSuggestion ?: return@LaunchedEffect
        if (suggestion.title.isNotBlank()) saveTitle = suggestion.title
        if (suggestion.tags.isNotEmpty()) saveTags = suggestion.tags.joinToString("，")
        viewModel.clearOrganizeSuggestion()
    }
    LaunchedEffect(saveSuccess) {
        if (saveSuccess > 0 && showSaveDialog) {
            showSaveDialog = false
            saveError.let { if (it.isNotBlank()) viewModel.clearSaveError() }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = insets.toPaddingValues(),
    ) {
        item("header") {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    ),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = viewModel.video.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (viewModel.video.author.isNotBlank()) {
                            Text(
                                text = "UP 主：${viewModel.video.author}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        Text(
                            text = "数据仅发送必要的视频信息、评论文本与弹幕文本；不发送 B 站 Cookie、buvid 或用户名。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                if (configurationChecked && (!configured || configurationIssue != null)) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "AI 尚未就绪",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Text(
                                    text = configurationIssue ?: "请配置 API Key 和模型",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                            TextButton(onClick = viewModel::openSettings) {
                                Text("去设置")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "1. 选择数据来源",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AiSourceScope.entries.forEach { scope ->
                        FilterChip(
                            selected = sourceScope == scope,
                            onClick = { viewModel.selectScope(scope) },
                            label = { Text(scope.label) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = buildString {
                            if (sourceScope.includesComments()) {
                                append("评论 ${comments.size} 条")
                                if (commentPages > 0) append("（已加载 $commentPages 页")
                                if (commentTotal > 0) append("，总数 $commentTotal")
                                if (commentPages > 0) append("）")
                            }
                            if (sourceScope.includesComments() && sourceScope.includesDanmaku()) append(" · ")
                            if (sourceScope.includesDanmaku()) append("弹幕 ${danmaku.size} 条")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (sourceScope.includesComments()) {
                        TextButton(
                            onClick = {
                                viewModel.setSortOrder(if (sortOrder == 3) 2 else 3)
                            },
                        ) {
                            Text(if (sortOrder == 3) "热度排序" else "时间排序")
                        }
                    }
                }
                if (sourceScope.includesComments()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (commentsLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = when {
                                commentsLoading -> "正在加载评论…"
                                commentsError.isNotBlank() -> "评论加载失败：$commentsError"
                                comments.isEmpty() -> "暂无评论数据"
                                else -> "评论已就绪；可继续分页加载更多"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (commentsError.isNotBlank()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (commentHasMore && !commentsLoading) {
                            TextButton(onClick = viewModel::loadMoreComments) {
                                Text("加载更多")
                            }
                        }
                    }
                }
                if (sourceScope.includesDanmaku()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (danmakuLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = when {
                                danmakuLoading -> "正在解析弹幕…"
                                danmakuError.isNotBlank() -> danmakuError
                                else -> "弹幕时间戳来自真实弹幕数据"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (danmakuError.isNotBlank()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row {
                    TextButton(onClick = viewModel::refreshAllData) {
                        Text("刷新数据")
                    }
                    TextButton(onClick = { showRawData = true }) {
                        Text("查看数据来源")
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "2. 选择 AI 操作按钮",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::openActionManager) {
                        Text("管理按钮")
                    }
                }
                if (!actionsLoaded) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (actions.isEmpty()) {
                    Text(
                        text = "当前没有 AI 操作按钮。你删除或尚未创建按钮，可以进入管理页面新建或恢复默认模板。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        actions.forEach { action ->
                            ActionButtonChip(
                                action = action,
                                selected = action.id == selectedActionId,
                                enabled = !streaming,
                                onClick = { viewModel.requestRun(action) },
                            )
                        }
                    }
                    Text(
                        text = "按钮使用自身配置的数据源；点击后会自动切换上方来源。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            HorizontalDivider()
        }

        item("result") {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = "3. AI 分析结果",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                when {
                    streaming -> {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = progressText.ifBlank { "正在等待模型输出…" },
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = viewModel::cancel) {
                                        Text("取消")
                                    }
                                }
                                if (resultText.isNotBlank()) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                    AiMarkdownText(
                                        markdown = resultText,
                                        onTimestampClick = viewModel::seekTo,
                                        validTimestampsMs = currentResult?.validTimestampsMs.orEmpty(),
                                    )
                                }
                            }
                        }
                    }
                    analysisError.isNotBlank() -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = analysisError,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Row {
                                    TextButton(onClick = viewModel::regenerate) {
                                        Text("重试")
                                    }
                                    TextButton(onClick = viewModel::openSettings) {
                                        Text("检查 AI 设置")
                                    }
                                    TextButton(onClick = viewModel::cancel) {
                                        Text("取消")
                                    }
                                }
                            }
                        }
                    }
                    currentResult != null -> {
                        ResultCard(
                            viewModel = viewModel,
                            onCopy = {
                                platformContext.copyToClipboard(currentResult?.result.orEmpty())
                                GlobalToaster.show("已复制分析结果")
                            },
                            onSave = {
                                saveTitle = "${currentResult?.actionName} · ${viewModel.video.title}"
                                saveTags = ""
                                saveType = when {
                                    currentResult?.actionName?.contains("总结") == true -> KnowledgeType.VIDEO_SUMMARY
                                    currentResult?.scope == AiSourceScope.DANMAKU -> KnowledgeType.DANMAKU_ANALYSIS
                                    else -> KnowledgeType.COMMENT_ANALYSIS
                                }
                                showSaveDialog = true
                            },
                            onRawData = { showRawData = true },
                            fromCache = fromCache,
                        )
                    }
                    else -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = "选择上方按钮开始分析。分析会读取当前视频的真实评论/弹幕；" +
                                    "如果数据为空，可以加载更多评论或切换数据来源。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
                if (currentResult != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = currentResult?.sourceSummary.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (currentResult != null) {
            item("follow-up") {
                HorizontalDivider()
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "继续追问",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            enabled = !saving,
                            onClick = viewModel::saveConversationToKnowledge,
                        ) {
                            Text("保存对话到知识库")
                        }
                    }
                    followUpMessages.forEach { message ->
                        ChatBubble(message)
                    }
                    if (followUpStreaming) {
                        ChatBubble(
                            AiChatMessage(
                                role = AiRole.ASSISTANT,
                                content = followUpStreamText.ifBlank { "正在回答…" },
                            ),
                            streaming = true,
                        )
                    }
                    if (followUpError.isNotBlank()) {
                        Text(
                            text = followUpError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        OutlinedTextField(
                            value = followUpInput,
                            onValueChange = { followUpInput = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("基于本次分析继续提问…") },
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                viewModel.sendFollowUp(followUpInput)
                                followUpInput = ""
                            }),
                        )
                        Spacer(Modifier.width(6.dp))
                        Button(
                            enabled = followUpInput.isNotBlank() && !followUpStreaming,
                            onClick = {
                                viewModel.sendFollowUp(followUpInput)
                                followUpInput = ""
                            },
                        ) {
                            Text("发送")
                        }
                    }
                    if (followUpStreaming) {
                        TextButton(onClick = viewModel::cancelFollowUp) {
                            Text("取消追问")
                        }
                    }
                }
            }
        }

        item("bottom") {
            Spacer(Modifier.height(insets.bottomDp.dp + 12.dp))
        }
    }

    if (pendingConsentAction != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissConsent,
            title = { Text("将必要数据发送给 AI 服务？") },
            text = {
                Text(
                    "本次会发送：视频标题/简介/UP 主、已获取的评论正文与弹幕正文、时间戳和点赞数（如有）。" +
                        "\n\n不会发送：B 站 Cookie、buvid、登录凭据、评论用户名或 UID。" +
                        "\n\nAI 服务可能按其隐私政策保留请求数据；你可以随时在 AI 设置中撤回授权。"
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmConsentAndRun) {
                    Text("同意并分析")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissConsent) {
                    Text("取消")
                }
            },
        )
    }

    if (showRawData) {
        RawDataSourceDialog(
            viewModel = viewModel,
            onDismiss = { showRawData = false },
        )
    }

    if (showSaveDialog) {
        SaveAnalysisDialog(
            initialTitle = saveTitle,
            initialTags = saveTags,
            initialType = saveType,
            saving = saving,
            organizing = organizing,
            error = saveError,
            onTitleChange = { saveTitle = it },
            onTagsChange = { saveTags = it },
            onAutoOrganize = viewModel::requestAutoOrganize,
            onSave = { selectedType ->
                saveType = selectedType
                viewModel.saveAnalysis(
                    title = saveTitle,
                    tags = saveTags.split(',', '，', ' ', '#')
                        .map { it.trim() }
                        .filter { it.isNotBlank() },
                    type = selectedType,
                )
            },
            onDismiss = {
                showSaveDialog = false
                viewModel.clearSaveError()
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionButtonChip(
    action: AiActionButton,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    AssistChip(
        enabled = enabled,
        onClick = onClick,
        label = {
            Column {
                Text(
                    text = action.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = action.sourceScope.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        leadingIcon = if (selected) {
            { Text("●", color = MaterialTheme.colorScheme.primary) }
        } else {
            null
        },
    )
}

@Composable
private fun ResultCard(
    viewModel: AiAnalysisViewModel,
    onCopy: () -> Unit,
    onSave: () -> Unit,
    onRawData: () -> Unit,
    fromCache: Boolean,
) {
    val resultText by viewModel.resultText.collectAsState()
    val currentResult by viewModel.currentResult.collectAsState()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (fromCache) {
                Text(
                    text = "来自本地缓存；如需最新结果请点“重新生成”。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            AiMarkdownText(
                markdown = resultText,
                onTimestampClick = viewModel::seekTo,
                validTimestampsMs = currentResult?.validTimestampsMs.orEmpty(),
            )
            val validTimestamps = currentResult?.validTimestampsMs.orEmpty()
            AiTimestampChips(
                markdown = resultText,
                validTimestampsMs = validTimestamps,
                onSeek = viewModel::seekTo,
            )
            val unverified = unverifiedTimestampCount(resultText, validTimestamps)
            if (unverified > 0) {
                Text(
                    text = "检测到 $unverified 个无法与真实弹幕核对的时间点，未提供跳转。请谨慎对待这些时间信息。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onCopy) { Text("复制") }
                TextButton(onClick = viewModel::regenerate) { Text("重新生成") }
                TextButton(onClick = onSave) { Text("保存到知识库") }
                TextButton(onClick = viewModel::openActionManager) { Text("管理按钮") }
                TextButton(onClick = onRawData) { Text("原始数据") }
            }
        }
    }
}

@Composable
private fun ChatBubble(message: AiChatMessage, streaming: Boolean = false) {
    val isUser = message.role == AiRole.USER
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.85f else 1f),
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = if (isUser) "你" else "AI",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isUser) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    AiMarkdownText(
                        markdown = message.content,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (streaming) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .size(14.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RawDataSourceDialog(
    viewModel: AiAnalysisViewModel,
    onDismiss: () -> Unit,
) {
    val comments by viewModel.comments.collectAsState()
    val danmaku by viewModel.danmaku.collectAsState()
    val commentPages by viewModel.commentPages.collectAsState()
    val commentTotal by viewModel.commentTotal.collectAsState()
    val currentResult by viewModel.currentResult.collectAsState()
    val scrollState = rememberScrollState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("原始数据来源") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(scrollState),
            ) {
                Text(
                    text = currentResult?.sourceSummary
                        ?: "评论 ${comments.size} 条（已加载 $commentPages 页，接口总数 $commentTotal）；弹幕 ${danmaku.size} 条。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = "评论（最多展示 40 条，已匿名化）",
                    style = MaterialTheme.typography.titleSmall,
                )
                comments.take(40).forEach { comment ->
                    Text(
                        text = "[赞 ${comment.like}] ${comment.text.take(300)}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
                if (danmaku.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        text = "弹幕（最多展示 60 条，时间为真实时间戳）",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    danmaku.take(60).forEach { item ->
                        Text(
                            text = "[${formatTimestamp(item.timeMs)}] ${item.text}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 1.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SaveAnalysisDialog(
    initialTitle: String,
    initialTags: String,
    initialType: KnowledgeType,
    saving: Boolean,
    organizing: Boolean,
    error: String,
    onTitleChange: (String) -> Unit,
    onTagsChange: (String) -> Unit,
    onAutoOrganize: () -> Unit,
    onSave: (KnowledgeType) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var tags by remember(initialTags) { mutableStateOf(initialTags) }
    var selectedType by remember(initialType) { mutableStateOf(initialType) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("保存分析到知识库") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        onTitleChange(it)
                    },
                    label = { Text("标题") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tags,
                    onValueChange = {
                        tags = it
                        onTagsChange(it)
                    },
                    label = { Text("标签（逗号分隔）") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "保存类型",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        KnowledgeType.COMMENT_ANALYSIS,
                        KnowledgeType.DANMAKU_ANALYSIS,
                        KnowledgeType.VIDEO_SUMMARY,
                        KnowledgeType.KNOWLEDGE_POINT,
                    ).forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.label) },
                            enabled = !saving,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = !saving && !organizing,
                        onClick = onAutoOrganize,
                    ) {
                        Text(if (organizing) "正在整理…" else "AI 自动整理标题/标签")
                    }
                    if (organizing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
                if (error.isNotBlank()) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    text = "保存内容包含分析结果、数据来源说明、使用的提示词与模型信息；可随时在知识库中编辑。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && !saving,
                onClick = { onSave(selectedType) },
            ) {
                Text(if (saving) "保存中…" else "保存")
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("取消") }
        },
    )
}
