package cn.a10miaomiao.bilimiao.compose.pages.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.a10miaomiao.bilimiao.comm.ai.AiServices
import com.a10miaomiao.bilimiao.comm.ai.analysis.AiActionButton
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

@Serializable
object AiActionManagePage : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: AiActionManageViewModel = diViewModel { AiActionManageViewModel(it) }
        AiActionManagePageContent(viewModel)
    }
}

private class AiActionManageViewModel(
    override val di: DI,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val actionRepository = services.actionRepository

    val actions = actionRepository.actions
    private val _loading = kotlinx.coroutines.flow.MutableStateFlow(false)
    val loading = _loading

    init {
        viewModelScope.launch { actionRepository.awaitLoaded() }
    }

    fun openCreate() {
        pageNavigation.navigate(AiActionEditPage(actionId = null))
    }

    fun openEdit(action: AiActionButton) {
        pageNavigation.navigate(AiActionEditPage(actionId = action.id))
    }

    fun delete(action: AiActionButton) {
        viewModelScope.launch {
            runCatching { actionRepository.delete(action.id) }
                .onSuccess { GlobalToaster.show("已删除「${action.name}」") }
                .onFailure { GlobalToaster.show(it.message ?: "删除失败") }
        }
    }

    fun move(action: AiActionButton, delta: Int) {
        viewModelScope.launch {
            runCatching { actionRepository.move(action.id, delta) }
                .onFailure { GlobalToaster.show(it.message ?: "排序失败") }
        }
    }

    fun restoreDefaults() {
        viewModelScope.launch {
            _loading.value = true
            runCatching { actionRepository.restoreDefaultTemplates() }
                .onSuccess {
                    GlobalToaster.show(if (it > 0) "已恢复 $it 个默认模板" else "默认模板已齐全")
                }
                .onFailure { GlobalToaster.show(it.message ?: "恢复失败") }
            _loading.value = false
        }
    }
}

@Composable
private fun AiActionManagePageContent(viewModel: AiActionManageViewModel) {
    PageConfig(title = "AI 操作管理")
    val insets = localContentInsets()
    val actions by viewModel.actions.collectAsState()
    val loading by viewModel.loading.collectAsState()
    var pendingDelete by remember { mutableStateOf<AiActionButton?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = insets.toPaddingValues(),
    ) {
        item("header") {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = "所有 AI 分析都由可配置按钮触发。按钮 ID 稳定唯一，名称可修改，删除默认按钮后不会在重启时自动恢复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = viewModel::openCreate) {
                        Text("新增按钮")
                    }
                    OutlinedButton(
                        enabled = !loading,
                        onClick = viewModel::restoreDefaults,
                    ) {
                        Text(if (loading) "恢复中…" else "恢复缺失默认模板")
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (actions.isEmpty()) {
            item("empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "当前没有 AI 操作按钮",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "你可以新建任意按钮，或点击上方“恢复缺失默认模板”。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        } else {
            items(actions, key = { it.id }) { action ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = action.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "数据来源：${action.sourceScope.label} · 排序 ${action.sortOrder + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (action.isBuiltin) {
                                Text(
                                    text = "默认",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                        Text(
                            text = action.prompt.replace(Regex("\\s+"), " ").take(180),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Row(
                            modifier = Modifier.padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { viewModel.openEdit(action) }) {
                                Text("编辑")
                            }
                            TextButton(onClick = { viewModel.move(action, -1) }) {
                                Text("上移")
                            }
                            TextButton(onClick = { viewModel.move(action, 1) }) {
                                Text("下移")
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { pendingDelete = action }) {
                                Text("删除", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
        item("bottom") {
            Spacer(Modifier.height(insets.bottomDp.dp + 12.dp))
        }
    }

    pendingDelete?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除 AI 操作按钮") },
            text = {
                Text(
                    "确定删除「${action.name}」吗？删除后不会再出现在分析页，重启也不会自动恢复。" +
                        "如需找回，可在管理页使用“恢复缺失默认模板”。"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(action)
                        pendingDelete = null
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}
