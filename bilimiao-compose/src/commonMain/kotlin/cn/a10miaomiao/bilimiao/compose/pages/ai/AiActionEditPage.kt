package cn.a10miaomiao.bilimiao.compose.pages.ai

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.a10miaomiao.bilimiao.compose.base.ComposePage
import cn.a10miaomiao.bilimiao.compose.common.diViewModel
import cn.a10miaomiao.bilimiao.compose.common.localContentInsets
import cn.a10miaomiao.bilimiao.compose.common.mypage.PageConfig
import cn.a10miaomiao.bilimiao.compose.common.navigation.PageNavigation
import cn.a10miaomiao.bilimiao.compose.common.toPaddingValues
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.analysis.AiActionButton
import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope
import com.a10miaomiao.bilimiao.comm.ai.prompt.PromptTemplateEngine
import com.a10miaomiao.bilimiao.comm.ai.prompt.PromptVariables
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

@Serializable
class AiActionEditPage(
    val actionId: String? = null,
) : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: AiActionEditViewModel = diViewModel(
            key = "ai-action-edit-${actionId ?: "new"}",
        ) { AiActionEditViewModel(it, actionId) }
        AiActionEditPageContent(viewModel)
    }
}

private class AiActionEditViewModel(
    override val di: DI,
    private val actionId: String?,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val repository = services.actionRepository

    private val _loading = kotlinx.coroutines.flow.MutableStateFlow(actionId != null)
    val loading = _loading
    private val _initialAction = kotlinx.coroutines.flow.MutableStateFlow<AiActionButton?>(null)
    val initialAction = _initialAction
    private val _saving = kotlinx.coroutines.flow.MutableStateFlow(false)
    val saving = _saving
    private val _error = kotlinx.coroutines.flow.MutableStateFlow("")
    val error = _error
    private val _saved = kotlinx.coroutines.flow.MutableStateFlow(0)
    val saved = _saved
    private val _deleted = kotlinx.coroutines.flow.MutableStateFlow(0)
    val deleted = _deleted

    init {
        if (actionId != null) {
            viewModelScope.launch {
                _initialAction.value = runCatching { repository.getById(actionId) }.getOrNull()
                _loading.value = false
            }
        }
    }

    fun save(name: String, prompt: String, scope: AiSourceScope) {
        viewModelScope.launch {
            _saving.value = true
            _error.value = ""
            runCatching {
                if (actionId == null) {
                    repository.create(name, prompt, scope)
                } else {
                    repository.update(actionId, name, prompt, scope)
                }
            }.onSuccess {
                _saved.value += 1
                GlobalToaster.show("已保存 AI 操作按钮")
            }.onFailure {
                _error.value = it.message ?: "保存失败"
            }
            _saving.value = false
        }
    }

    fun delete() {
        if (actionId == null) return
        viewModelScope.launch {
            runCatching { repository.delete(actionId) }
                .onSuccess {
                    _deleted.value += 1
                    GlobalToaster.show("已删除 AI 操作按钮")
                }
                .onFailure { _error.value = it.message ?: "删除失败" }
        }
    }

    fun close() {
        pageNavigation.popBackStack()
    }

    fun popAfterSave() {
        pageNavigation.popBackStack()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiActionEditPageContent(viewModel: AiActionEditViewModel) {
    val insets = localContentInsets()
    PageConfig(title = if (viewModel.initialAction.collectAsState().value == null) "新建 AI 操作按钮" else "编辑 AI 操作按钮")
    val initialAction by viewModel.initialAction.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val saving by viewModel.saving.collectAsState()
    val error by viewModel.error.collectAsState()
    val saved by viewModel.saved.collectAsState()
    val deleted by viewModel.deleted.collectAsState()

    var name by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf(TextFieldValue("")) }
    var scope by remember { mutableStateOf(AiSourceScope.BOTH) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(initialAction) {
        val action = initialAction ?: return@LaunchedEffect
        name = action.name
        prompt = TextFieldValue(action.prompt, TextRange(action.prompt.length))
        scope = action.sourceScope
    }
    LaunchedEffect(saved) {
        if (saved > 0) viewModel.popAfterSave()
    }
    LaunchedEffect(deleted) {
        if (deleted > 0) viewModel.close()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(insets.toPaddingValues()),
    ) {
        if (loading) {
            Text(
                text = "正在读取按钮配置…",
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("按钮名称") },
                placeholder = { Text("例如：分析争议话题") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !saving,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "数据来源",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiSourceScope.entries.forEach { item ->
                    FilterChip(
                        selected = scope == item,
                        onClick = { scope = item },
                        label = { Text(item.label) },
                        enabled = !saving,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "提示词",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "支持变量；运行时若变量没有真实数据，会明确报错并阻止发送，不会静默填入虚构内容。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 260.dp, max = 520.dp),
                label = { Text("完整提示词") },
                enabled = !saving,
            )
            Row(
                modifier = Modifier.padding(top = 2.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(
                    text = "${prompt.text.length} / 20000 字符",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (prompt.text.length > 20000) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Text(
                text = "插入变量（在光标位置插入）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PromptVariables.all.forEach { variable ->
                    AssistChip(
                        enabled = !saving,
                        onClick = {
                            val token = "{{${variable.key}}}"
                            val text = prompt.text
                            val start = prompt.selection.start.coerceIn(0, text.length)
                            val end = prompt.selection.end.coerceIn(start, text.length)
                            val newText = text.substring(0, start) + token + text.substring(end)
                            prompt = TextFieldValue(
                                text = newText,
                                selection = TextRange(start + token.length),
                            )
                        },
                        label = { Text(variable.key) },
                    )
                }
            }
            Text(
                text = "可用变量：" + PromptVariables.all.joinToString("、") { "{{${it.key}}}" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (error.isNotBlank()) {
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    enabled = !saving && name.isNotBlank() && prompt.text.isNotBlank(),
                    onClick = { viewModel.save(name, prompt.text, scope) },
                ) {
                    Text(if (saving) "保存中…" else "保存")
                }
                OutlinedButton(
                    enabled = !saving,
                    onClick = viewModel::close,
                ) {
                    Text("取消")
                }
                if (initialAction != null) {
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        enabled = !saving,
                        onClick = { showDeleteDialog = true },
                    ) {
                        Text("删除此按钮", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Spacer(Modifier.height(insets.bottomDp.dp + 12.dp))
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除 AI 操作按钮") },
            text = { Text("删除后不会在重启时自动恢复；可稍后从管理页恢复默认模板。确认删除？") },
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
}
