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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeItem
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType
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
class KnowledgeEditPage(
    val id: String,
) : ComposePage {
    @Composable
    override fun Content() {
        val viewModel: KnowledgeEditViewModel = diViewModel(key = "knowledge-edit-$id") {
            KnowledgeEditViewModel(it, id)
        }
        KnowledgeEditPageContent(viewModel)
    }
}

private class KnowledgeEditViewModel(
    override val di: DI,
    private val id: String,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val repository = services.knowledgeRepository

    private val _item = MutableStateFlow<KnowledgeItem?>(null)
    val item: StateFlow<KnowledgeItem?> = _item.asStateFlow()
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()
    private val _saved = MutableStateFlow(0)
    val saved: StateFlow<Int> = _saved.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _loading.value = true
            runCatching { repository.getById(id) }
                .onSuccess { _item.value = it }
                .onFailure { _error.value = it.message ?: "读取失败" }
            _loading.value = false
        }
    }

    fun save(title: String, content: String, summary: String, tags: List<String>, type: KnowledgeType) {
        val current = _item.value ?: return
        viewModelScope.launch {
            _saving.value = true
            _error.value = ""
            runCatching {
                repository.updateItem(
                    current.copy(
                        title = title,
                        content = content,
                        summary = summary,
                        tags = tags,
                        type = type,
                    )
                )
            }.onSuccess {
                _saved.value += 1
                GlobalToaster.show("知识条目已保存")
                pageNavigation.popBackStack()
            }.onFailure { _error.value = it.message ?: "保存失败" }
            _saving.value = false
        }
    }

    fun close() {
        pageNavigation.popBackStack()
    }
}

@Serializable
class KnowledgeNoteEditPage(
    val videoId: String? = null,
    val bvid: String? = null,
    val videoTitle: String? = null,
    val author: String? = null,
    val cover: String? = null,
    val timestampMs: Long? = null,
) : ComposePage {
    @Composable
    override fun Content() {
        val viewModel: KnowledgeNoteEditViewModel = diViewModel {
            KnowledgeNoteEditViewModel(
                di = it,
                videoId = videoId,
                bvid = bvid,
                videoTitle = videoTitle,
                author = author,
                cover = cover,
                timestampMs = timestampMs,
            )
        }
        KnowledgeNoteEditPageContent(viewModel)
    }
}

private class KnowledgeNoteEditViewModel(
    override val di: DI,
    private val videoId: String?,
    private val bvid: String?,
    val videoTitle: String?,
    private val author: String?,
    private val cover: String?,
    val timestampMs: Long?,
) : ViewModel(), DIAware {
    private val services: AiServices by instance()
    private val pageNavigation: PageNavigation by instance()
    private val repository = services.knowledgeRepository

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()
    private val _saved = MutableStateFlow(0)
    val saved: StateFlow<Int> = _saved.asStateFlow()

    val defaultTitle: String = if (!videoTitle.isNullOrBlank() && timestampMs != null) {
        "${videoTitle.take(40)} · ${formatKnowledgeTimestamp(timestampMs)}"
    } else {
        "新笔记"
    }

    fun save(title: String, content: String, tags: List<String>) {
        if (title.isBlank()) {
            _error.value = "笔记标题不能为空"
            return
        }
        if (content.isBlank()) {
            _error.value = "笔记内容不能为空"
            return
        }
        viewModelScope.launch {
            _saving.value = true
            _error.value = ""
            runCatching {
                repository.createItem(
                    type = KnowledgeType.NOTE,
                    title = title,
                    content = content,
                    summary = content.take(180),
                    sourceVideoId = videoId,
                    sourceBvid = bvid,
                    sourceVideoTitle = videoTitle,
                    sourceAuthor = author,
                    sourceCover = cover,
                    timestampMs = timestampMs,
                    tags = tags,
                    metadataJson = if (videoTitle != null) {
                        com.a10miaomiao.bilimiao.comm.miao.MiaoJson.toJson(
                            mapOf(
                                "videoId" to videoId.orEmpty(),
                                "bvid" to bvid.orEmpty(),
                                "timestampMs" to (timestampMs?.toString() ?: ""),
                            )
                        )
                    } else "",
                )
            }.onSuccess {
                _saved.value += 1
                GlobalToaster.show("笔记已保存到知识库")
                pageNavigation.popBackStack()
            }.onFailure { _error.value = it.message ?: "保存失败" }
            _saving.value = false
        }
    }

    fun close() {
        pageNavigation.popBackStack()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KnowledgeEditPageContent(viewModel: KnowledgeEditViewModel) {
    PageConfig(title = "编辑知识条目")
    val insets = localContentInsets()
    val item by viewModel.item.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val saving by viewModel.saving.collectAsState()
    val error by viewModel.error.collectAsState()

    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(KnowledgeType.NOTE) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(item) {
        val current = item ?: return@LaunchedEffect
        if (!initialized) {
            title = current.title
            content = current.content
            summary = current.summary
            tags = current.tags.joinToString("，")
            type = current.type
            initialized = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(insets.toPaddingValues()),
    ) {
        if (loading) {
            Text("正在读取…", modifier = Modifier.padding(16.dp))
            return@Column
        }
        val current = item
        if (current == null) {
            Text("知识条目不存在", modifier = Modifier.padding(16.dp))
            return@Column
        }
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    text = "类型",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(end = 8.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    KnowledgeType.entries.forEach { knowledgeType ->
                        FilterChip(
                            selected = type == knowledgeType,
                            onClick = { type = knowledgeType },
                            label = { Text(knowledgeType.label) },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("标题") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("正文（Markdown）") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 260.dp, max = 600.dp),
                supportingText = {
                    Text("支持 Markdown、列表、代码块、引用和链接。图片请使用 Markdown 外链；当前版本未接入本地图片选择器。")
                },
            )
            OutlinedTextField(
                value = summary,
                onValueChange = { summary = it },
                label = { Text("摘要（可选）") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = tags,
                onValueChange = { tags = it },
                label = { Text("标签（逗号分隔）") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (!current.sourceVideoTitle.isNullOrBlank()) {
                Text(
                    text = "关联视频：${current.sourceVideoTitle}" +
                        (current.timestampMs?.let { " · ${formatKnowledgeTimestamp(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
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
                    enabled = !saving && title.isNotBlank(),
                    onClick = {
                        viewModel.save(
                            title = title,
                            content = content,
                            summary = summary,
                            tags = tags.split(',', '，', ' ').map { it.trim() }.filter { it.isNotBlank() },
                            type = type,
                        )
                    },
                ) { Text(if (saving) "保存中…" else "保存") }
                OutlinedButton(enabled = !saving, onClick = viewModel::close) {
                    Text("取消")
                }
            }
            Spacer(Modifier.height(insets.bottomDp.dp + 10.dp))
        }
    }
}

@Composable
private fun KnowledgeNoteEditPageContent(viewModel: KnowledgeNoteEditViewModel) {
    PageConfig(title = "新建笔记")
    val insets = localContentInsets()
    val saving by viewModel.saving.collectAsState()
    val error by viewModel.error.collectAsState()
    var title by remember { mutableStateOf(viewModel.defaultTitle) }
    var content by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(insets.toPaddingValues()),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "个人笔记",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (!viewModel.videoTitle.isNullOrBlank()) {
                Text(
                    text = "关联视频：${viewModel.videoTitle}" +
                        (viewModel.timestampMs?.let { " · ${formatKnowledgeTimestamp(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                )
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("标题") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("笔记内容（Markdown）") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 280.dp, max = 600.dp),
                placeholder = { Text("记录你的想法、时间戳、引用或待办…") },
            )
            OutlinedTextField(
                value = tags,
                onValueChange = { tags = it },
                label = { Text("标签（逗号分隔）") },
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
                    enabled = !saving && title.isNotBlank() && content.isNotBlank(),
                    onClick = {
                        viewModel.save(
                            title = title,
                            content = content,
                            tags = tags.split(',', '，', ' ').map { it.trim() }.filter { it.isNotBlank() },
                        )
                    },
                ) { Text(if (saving) "保存中…" else "保存笔记") }
                OutlinedButton(enabled = !saving, onClick = viewModel::close) { Text("取消") }
            }
            Spacer(Modifier.height(insets.bottomDp.dp + 10.dp))
        }
    }
}
