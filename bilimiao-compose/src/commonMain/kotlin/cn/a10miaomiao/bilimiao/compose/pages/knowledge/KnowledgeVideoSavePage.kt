package cn.a10miaomiao.bilimiao.compose.pages.knowledge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.a10miaomiao.bilimiao.comm.ai.knowledge.VideoKnowledgeInput
import com.a10miaomiao.bilimiao.comm.toast.GlobalToaster
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

@Serializable
class KnowledgeVideoSavePage(
    val videoId: String,
    val bvid: String = "",
    val title: String,
    val description: String = "",
    val author: String = "",
    val cover: String = "",
    val url: String = "",
    val progressMs: Long = 0,
    val durationMs: Long = 0,
) : ComposePage {

    @Composable
    override fun Content() {
        val viewModel: KnowledgeVideoSaveViewModel = diViewModel(
            key = "knowledge-video-save-$videoId",
        ) {
            KnowledgeVideoSaveViewModel(
                di = it,
                input = VideoKnowledgeInput(
                    videoId = videoId,
                    bvid = bvid,
                    title = title,
                    description = description,
                    author = author,
                    cover = cover,
                    url = url,
                    progressMs = progressMs,
                    durationMs = durationMs,
                ),
            )
        }
        KnowledgeVideoSavePageContent(viewModel)
    }
}

private class KnowledgeVideoSaveViewModel(
    override val di: DI,
    private val input: VideoKnowledgeInput,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val repository = services.knowledgeRepository

    val videoTitle: String get() = input.title
    val author: String get() = input.author
    val progressMs: Long get() = input.progressMs

    private val _existing = MutableStateFlow<Boolean?>(null)
    val existing = _existing.asStateFlow()
    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()
    private val _error = MutableStateFlow("")
    val error = _error.asStateFlow()

    init {
        viewModelScope.launch {
            _existing.value = runCatching { repository.findVideoRecord(input.videoId) != null }
                .getOrDefault(false)
        }
    }

    fun save(note: String, tags: List<String>) {
        viewModelScope.launch {
            _saving.value = true
            _error.value = ""
            runCatching {
                repository.saveVideo(
                    input = input.copy(personalNote = note),
                    tags = tags,
                )
            }.onSuccess {
                GlobalToaster.show(if (_existing.value == true) "已补充到知识库" else "已保存到知识库")
                pageNavigation.popBackStack()
            }.onFailure { _error.value = it.message ?: "保存失败" }
            _saving.value = false
        }
    }

    fun close() {
        pageNavigation.popBackStack()
    }
}

@Composable
private fun KnowledgeVideoSavePageContent(viewModel: KnowledgeVideoSaveViewModel) {
    PageConfig(title = "保存到知识库")
    val insets = localContentInsets()
    val existing by viewModel.existing.collectAsState()
    val saving by viewModel.saving.collectAsState()
    val error by viewModel.error.collectAsState()
    var note by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(insets.toPaddingValues()),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                ),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = viewModel.videoTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "UP 主：${viewModel.author.ifBlank { "未知" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (viewModel.progressMs > 0) {
                        Text(
                            text = "当前观看位置：${formatKnowledgeTimestamp(viewModel.progressMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = when (existing) {
                            true -> "检测到该视频已有视频记录，本次会补充个人备注，不会重复创建。"
                            false -> "将保存视频基本信息、简介、封面、链接与当前观看进度。"
                            null -> "正在检查是否已保存…"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("我的笔记（可选）") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 300.dp),
                supportingText = { Text("会附带当前观看位置；之后可在知识库继续编辑。") },
            )
            OutlinedTextField(
                value = tags,
                onValueChange = { tags = it },
                label = { Text("标签（逗号分隔，可选）") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (error.isNotBlank()) {
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Row(
                modifier = Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    enabled = !saving && viewModel.videoTitle.isNotBlank(),
                    onClick = {
                        viewModel.save(
                            note = note,
                            tags = tags.split(',', '，', ' ').map { it.trim() }.filter { it.isNotBlank() },
                        )
                    },
                ) {
                    Text(if (saving) "保存中…" else "保存到知识库")
                }
                OutlinedButton(enabled = !saving, onClick = viewModel::close) {
                    Text("取消")
                }
            }
            Spacer(Modifier.height(insets.bottomDp.dp + 10.dp))
        }
    }
}
