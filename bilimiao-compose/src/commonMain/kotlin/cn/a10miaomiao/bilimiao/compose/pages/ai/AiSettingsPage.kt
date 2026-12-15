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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.a10miaomiao.bilimiao.compose.base.ComposePage
import cn.a10miaomiao.bilimiao.compose.common.diViewModel
import cn.a10miaomiao.bilimiao.compose.common.localContentInsets
import cn.a10miaomiao.bilimiao.compose.common.mypage.PageConfig
import cn.a10miaomiao.bilimiao.compose.common.toPaddingValues
import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiModel
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderType
import com.a10miaomiao.bilimiao.comm.ai.core.AiUsageMeter
import com.a10miaomiao.bilimiao.comm.ai.settings.AiSettings
import kotlinx.serialization.Serializable

@Serializable
object AiSettingsPage : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: AiSettingsViewModel = diViewModel { AiSettingsViewModel(it) }
        AiSettingsPageContent(viewModel)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSettingsPageContent(viewModel: AiSettingsViewModel) {
    PageConfig(title = "AI 设置")
    val insets = localContentInsets()
    val settings by viewModel.settings.collectAsState()
    val usage by viewModel.usage.collectAsState()
    val loaded by viewModel.loaded.collectAsState()
    val keyPresent by viewModel.keyPresent.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val error by viewModel.error.collectAsState()
    val message by viewModel.message.collectAsState()
    val models by viewModel.models.collectAsState()
    val goUsage by viewModel.goUsage.collectAsState()
    val backupPath by viewModel.backupPath.collectAsState()
    val markdownPath by viewModel.markdownPath.collectAsState()

    var initialized by remember { mutableStateOf(false) }
    var provider by remember { mutableStateOf(AiProviderType.OPENCODE_GO) }
    var baseUrl by remember { mutableStateOf(AiSettings.DEFAULT_OPENCODE_GO_BASE_URL) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var temperature by remember { mutableStateOf("0.4") }
    var maxTokens by remember { mutableStateOf("2048") }
    var timeoutSeconds by remember { mutableStateOf("120") }
    var retryCount by remember { mutableStateOf("2") }
    var maxInputChars by remember { mutableStateOf("24000") }
    var enableStreaming by remember { mutableStateOf(true) }
    var consent by remember { mutableStateOf(false) }
    var modelDialogFeature by remember { mutableStateOf<AiFeature?>(null) }
    var showAllModelsDialog by remember { mutableStateOf(false) }
    var overrideModelId by remember { mutableStateOf("") }
    var overrideTemperature by remember { mutableStateOf("") }
    var overrideMaxTokens by remember { mutableStateOf("") }
    var restorePath by remember { mutableStateOf("") }
    var restoreDialogVisible by remember { mutableStateOf(false) }
    var restoreReplace by remember { mutableStateOf(false) }
    var pendingClear by remember { mutableStateOf("") }

    LaunchedEffect(loaded, settings) {
        if (loaded && !initialized) {
            provider = settings.providerType
            baseUrl = settings.baseUrl
            temperature = settings.temperature.toString()
            maxTokens = settings.maxTokens.toString()
            timeoutSeconds = settings.timeoutSeconds.toString()
            retryCount = settings.retryCount.toString()
            maxInputChars = settings.maxInputChars.toString()
            enableStreaming = settings.enableStreaming
            consent = settings.aiDataConsent
            overrideModelId = settings.modelFor(AiFeature.ANALYSIS).ifBlank {
                settings.selectedModels.firstOrNull()?.id.orEmpty()
            }
            initialized = true
        }
    }
    LaunchedEffect(provider) {
        viewModel.refreshKeyState(provider)
    }
    LaunchedEffect(backupPath) {
        if (backupPath.isNotBlank()) restorePath = backupPath
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = insets.toPaddingValues(),
    ) {
        item("notice") {
            Card(
                modifier = Modifier.padding(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                ),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "AI 服务与隐私",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "OpenCode Go 主要面向 OpenCode 等 coding agent 流量，有 5 小时/周/月额度，并非为普通消费类生产服务设计。BLOC 把它作为一个可替换的 Provider；你也可以填写任意 OpenAI Chat Completions 兼容服务。" +
                            "\n\nAPI Key 使用 Android Keystore 加密保存，不写入普通设置、日志或知识库备份。请求只发送完成任务所需的视频信息、评论/弹幕文本，不发送 B 站 Cookie、buvid 或登录凭据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        item("provider") {
            SettingsSection(title = "1. Provider 与连接") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProviderType.entries.forEach { type ->
                        FilterChip(
                            selected = provider == type,
                            onClick = {
                                val oldDefault = when (provider) {
                                    AiProviderType.OPENCODE_GO -> AiSettings.DEFAULT_OPENCODE_GO_BASE_URL
                                    AiProviderType.OPENAI_COMPATIBLE -> AiSettings.DEFAULT_OPENAI_COMPATIBLE_BASE_URL
                                }
                                provider = type
                                if (baseUrl.isBlank() || baseUrl == oldDefault) {
                                    baseUrl = when (type) {
                                        AiProviderType.OPENCODE_GO -> AiSettings.DEFAULT_OPENCODE_GO_BASE_URL
                                        AiProviderType.OPENAI_COMPATIBLE -> AiSettings.DEFAULT_OPENAI_COMPATIBLE_BASE_URL
                                    }
                                }
                            },
                            label = { Text(type.label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    supportingText = {
                        Text(
                            when (provider) {
                                AiProviderType.OPENCODE_GO -> "默认 https://opencode.ai/inference/go；会自动拼接 /openai/v1/chat/completions 与 /v1/models"
                                AiProviderType.OPENAI_COMPATIBLE -> "例如 https://api.example.com/v1；也支持填写完整的 /chat/completions 地址"
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy.isBlank(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    label = { Text("API Key（留空表示不修改已保存的 Key）") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy.isBlank(),
                    supportingText = {
                        Text(
                            if (keyPresent) {
                                "当前 Provider 已保存 API Key（出于安全不显示原值）"
                            } else {
                                "尚未保存 API Key；必须填写后才能调用远程模型"
                            }
                        )
                    },
                )
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TextButton(
                        enabled = apiKeyDraft.isNotBlank() && busy.isBlank(),
                        onClick = {
                            viewModel.saveApiKey(provider, apiKeyDraft)
                            apiKeyDraft = ""
                        },
                    ) {
                        Text("保存 Key")
                    }
                    OutlinedButton(
                        enabled = keyPresent && busy.isBlank(),
                        onClick = { viewModel.clearApiKey(provider) },
                    ) {
                        Text("清除 Key")
                    }
                }
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        enabled = busy.isBlank(),
                        onClick = { viewModel.fetchModels(provider, baseUrl, apiKeyDraft) },
                    ) {
                        Text("获取模型列表")
                    }
                    OutlinedButton(
                        enabled = busy.isBlank(),
                        onClick = {
                            viewModel.testConnection(
                                providerType = provider,
                                baseUrl = baseUrl,
                                apiKeyDraft = apiKeyDraft,
                                modelId = settings.modelFor(AiFeature.ANALYSIS)
                                    .ifBlank { models.firstOrNull()?.id },
                            )
                        },
                    ) {
                        Text("测试连接与模型调用")
                    }
                }
                if (busy.isNotBlank()) {
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.height(16.dp).padding(end = 6.dp), strokeWidth = 2.dp)
                        Text(busy, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (error.isNotBlank()) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (message.isNotBlank()) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        item("features") {
            SettingsSection(title = "2. 功能模型选择") {
                Text(
                    text = "模型列表：${if (models.isEmpty()) "尚未获取" else "${models.size} 个"}" +
                        if (settings.selectedModels.isEmpty()) {
                            "。请先点击上方“获取模型列表”。"
                        } else {
                            "。每个功能可以独立选择模型。"
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (models.isNotEmpty()) {
                    TextButton(onClick = { showAllModelsDialog = true }) {
                        Text("全部功能使用同一模型")
                    }
                }
                AiFeature.entries.forEach { feature ->
                    val selected = settings.modelFor(feature)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = models.isNotEmpty()) {
                                modelDialogFeature = feature
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(feature.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = selected.ifBlank { "未选择" },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected.isBlank()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "更换",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    HorizontalDivider()
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "单模型参数覆盖（可选）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "不同模型可覆盖 temperature / max_tokens；留空表示使用全局值，填写后保存。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = overrideModelId,
                    onValueChange = { overrideModelId = it },
                    label = { Text("模型 ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = overrideTemperature,
                        onValueChange = { overrideTemperature = it },
                        label = { Text("temperature") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = overrideMaxTokens,
                        onValueChange = { overrideMaxTokens = it },
                        label = { Text("max_tokens") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                }
                TextButton(
                    enabled = overrideModelId.isNotBlank(),
                    onClick = {
                        viewModel.setModelParameters(
                            modelId = overrideModelId.trim(),
                            temperature = overrideTemperature.toDoubleOrNull(),
                            maxTokens = overrideMaxTokens.toIntOrNull(),
                        )
                    },
                ) {
                    Text("保存模型参数覆盖")
                }
            }
        }

        item("params") {
            SettingsSection(title = "3. 调用参数与授权") {
                OutlinedTextField(
                    value = temperature,
                    onValueChange = { temperature = it },
                    label = { Text("全局 temperature（0-2）") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = maxTokens,
                        onValueChange = { maxTokens = it },
                        label = { Text("max_tokens") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = timeoutSeconds,
                        onValueChange = { timeoutSeconds = it },
                        label = { Text("超时（秒）") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = retryCount,
                        onValueChange = { retryCount = it },
                        label = { Text("重试次数") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = maxInputChars,
                        onValueChange = { maxInputChars = it },
                        label = { Text("最大输入字符") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("流式输出", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "逐段显示模型输出；关闭后仍可正常分析，但等待时间更长。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enableStreaming, onCheckedChange = { enableStreaming = it })
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("允许发送必要数据给 AI 服务", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "关闭后不会发起任何 AI 请求；知识库本地搜索、规则推荐仍可用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = consent,
                        onCheckedChange = {
                            consent = it
                            viewModel.setConsent(it)
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    enabled = busy.isBlank(),
                    onClick = {
                        viewModel.saveSettings(
                            providerType = provider,
                            baseUrl = baseUrl,
                            temperature = temperature.toDoubleOrNull() ?: 0.4,
                            maxTokens = maxTokens.toIntOrNull() ?: 2048,
                            timeoutSeconds = timeoutSeconds.toIntOrNull() ?: 120,
                            retryCount = retryCount.toIntOrNull() ?: 2,
                            maxInputChars = maxInputChars.toIntOrNull() ?: 24000,
                            enableStreaming = enableStreaming,
                            consent = consent,
                        )
                    },
                ) {
                    Text("保存 AI 设置")
                }
            }
        }

        item("usage") {
            SettingsSection(title = "4. 使用情况") {
                Text(
                    text = "本地统计（只记录计数，不记录提示词或用户数据）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "请求 ${usage.totalRequests} · 成功 ${usage.successRequests} · 失败 ${usage.failedRequests}\n" +
                        "输入 token ${usage.inputTokens} · 输出 token ${usage.outputTokens}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                if (usage.lastError.isNotBlank()) {
                    Text(
                        text = "最近错误：${usage.lastError}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (provider == AiProviderType.OPENCODE_GO) {
                    OutlinedButton(
                        enabled = busy.isBlank(),
                        onClick = viewModel::queryGoUsage,
                    ) {
                        Text("查询 OpenCode Go 用量")
                    }
                    goUsage?.let { snapshot ->
                        Column(modifier = Modifier.padding(top = 6.dp)) {
                            UsageMeterLine("5 小时", snapshot.rolling)
                            UsageMeterLine("本周", snapshot.weekly)
                            UsageMeterLine("本月", snapshot.monthly)
                        }
                    }
                }
                TextButton(onClick = viewModel::resetUsage) {
                    Text("重置本地用量统计")
                }
            }
        }

        item("data") {
            SettingsSection(title = "5. 数据管理") {
                Text(
                    text = "知识库默认本地保存。备份文件保存在应用私有目录，不会自动上传；你可以复制路径后自行导出。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        enabled = busy.isBlank(),
                        onClick = viewModel::createBackup,
                    ) {
                        Text("生成 JSON 备份")
                    }
                    OutlinedButton(
                        enabled = busy.isBlank(),
                        onClick = viewModel::createMarkdown,
                    ) {
                        Text("导出 Markdown")
                    }
                }
                if (backupPath.isNotBlank()) {
                    Text(
                        text = "备份路径：$backupPath",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (markdownPath.isNotBlank()) {
                    Text(
                        text = "Markdown 路径：$markdownPath",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    value = restorePath,
                    onValueChange = { restorePath = it },
                    label = { Text("备份文件相对路径") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    supportingText = { Text("例如 ai_exports/backup-....json") },
                )
                OutlinedButton(
                    enabled = restorePath.isNotBlank() && busy.isBlank(),
                    onClick = { restoreDialogVisible = true },
                ) {
                    Text("从备份恢复")
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { pendingClear = "cache" }) { Text("清除分析缓存") }
                TextButton(onClick = { pendingClear = "conversations" }) { Text("清除 AI 对话记录") }
                TextButton(onClick = { pendingClear = "feedback" }) { Text("清除搜索历史与推荐反馈") }
                TextButton(onClick = viewModel::openKnowledge) { Text("打开 AI 知识库") }
            }
        }

        item("bottom") {
            Spacer(Modifier.height(insets.bottomDp.dp + 16.dp))
        }
    }

    // === 模型选择弹窗 ===
    if (modelDialogFeature != null || showAllModelsDialog) {
        val feature = modelDialogFeature
        AlertDialog(
            onDismissRequest = {
                modelDialogFeature = null
                showAllModelsDialog = false
            },
            title = {
                Text(
                    if (feature != null) "为「${feature.label}」选择模型" else "全部功能使用模型"
                )
            },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(models, key = { it.id }) { model ->
                        ModelRow(
                            model = model,
                            selected = if (feature != null) {
                                settings.modelFor(feature) == model.id
                            } else {
                                settings.featureModels.values.toSet() == setOf(model.id)
                            },
                            onClick = {
                                if (feature != null) {
                                    viewModel.setFeatureModel(feature, model.id)
                                } else {
                                    viewModel.setAllFeatureModels(model.id)
                                }
                                modelDialogFeature = null
                                showAllModelsDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        modelDialogFeature = null
                        showAllModelsDialog = false
                    },
                ) { Text("关闭") }
            },
        )
    }

    if (restoreDialogVisible) {
        AlertDialog(
            onDismissRequest = { restoreDialogVisible = false },
            title = { Text("恢复知识库备份") },
            text = {
                Column {
                    Text("将从：$restorePath\n\n读取 BLOC AI 备份并合并到本地数据库。")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { restoreReplace = !restoreReplace },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = restoreReplace, onCheckedChange = { restoreReplace = it })
                        Text("覆盖现有知识库（会先清空知识条目/关联/复习卡片）")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.restoreBackup(restorePath, restoreReplace)
                        restoreDialogVisible = false
                        restoreReplace = false
                    },
                ) {
                    Text("开始恢复")
                }
            },
            dismissButton = {
                TextButton(onClick = { restoreDialogVisible = false }) { Text("取消") }
            },
        )
    }

    if (pendingClear.isNotBlank()) {
        val clearLabel = when (pendingClear) {
            "cache" -> "分析缓存"
            "conversations" -> "AI 对话记录"
            else -> "搜索历史与推荐反馈"
        }
        AlertDialog(
            onDismissRequest = { pendingClear = "" },
            title = { Text("清除$clearLabel") },
            text = { Text("此操作不可撤销，确定继续吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (pendingClear) {
                            "cache" -> viewModel.clearAnalysisCache()
                            "conversations" -> viewModel.clearConversations()
                            "feedback" -> viewModel.clearFeedbackAndSearch()
                        }
                        pendingClear = ""
                    },
                ) {
                    Text("清除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClear = "" }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            content()
        }
    }
}

@Composable
private fun ModelRow(
    model: AiModel,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model.displayName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                text = model.id,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Text("已选择", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun UsageMeterLine(label: String, meter: AiUsageMeter?) {
    if (meter == null) return
    Text(
        text = "$label：${meter.percent}%（${meter.status}）" +
            if (meter.resetsAt.isNotBlank()) "，重置：${meter.resetsAt}" else "",
        style = MaterialTheme.typography.bodySmall,
        color = if (meter.status == "rate-limited") {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}
