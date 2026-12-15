package com.a10miaomiao.bilimiao.comm.ai.analysis

import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random
import kotlin.time.Clock

data class AiActionButton(
    val id: String,
    val name: String,
    val prompt: String,
    val sourceScope: AiSourceScope,
    val sortOrder: Int,
    val isBuiltin: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

object DefaultAiActions {
    const val ID_COMMENT_MAIN_POINTS = "builtin_comment_main_points"
    const val ID_HIGH_QUALITY_COMMENTS = "builtin_high_quality_comments"
    const val ID_CONTROVERSY_ANALYSIS = "builtin_controversy_analysis"
    const val ID_DANMAKU_TIMELINE = "builtin_danmaku_timeline"
    const val ID_KNOWLEDGE_POINTS = "builtin_knowledge_points"
    const val ID_MISINFORMATION_CHECK = "builtin_misinformation_check"
    const val ID_DISCUSSION_SUMMARY = "builtin_discussion_summary"

    val templates: List<AiActionButton> = listOf(
        AiActionButton(
            id = ID_COMMENT_MAIN_POINTS,
            name = "总结评论区主要观点",
            prompt = """
                请分析当前视频的评论区。

                任务：
                1. 提取评论区最主要的观点。
                2. 将相似观点合并。
                3. 区分支持、反对和中立观点。
                4. 提取讨论最集中的问题。
                5. 总结评论区整体讨论倾向。
                6. 提取有代表性的评论。

                请使用结构化格式输出：
                - 核心观点
                - 主要支持理由
                - 主要反对理由
                - 争议问题
                - 评论区整体总结

                不要将个别用户观点错误地描述为全体用户共识。
            """.trimIndent(),
            sourceScope = AiSourceScope.COMMENTS,
            sortOrder = 0,
            isBuiltin = true,
        ),
        AiActionButton(
            id = ID_HIGH_QUALITY_COMMENTS,
            name = "提取高质量评论",
            prompt = """
                请从当前视频评论中提取真正有价值的评论。

                优先选择：
                1. 包含专业知识的评论。
                2. 有事实、数据或参考依据的评论。
                3. 对视频内容进行深入补充的评论。
                4. 提出有意义质疑的评论。
                5. 能提供不同视角的评论。

                为每条评论说明：
                - 评论核心内容
                - 价值所在
                - 对视频内容的补充
                - 是否需要进一步核实

                不要单纯根据点赞数判断评论质量。
            """.trimIndent(),
            sourceScope = AiSourceScope.COMMENTS,
            sortOrder = 1,
            isBuiltin = true,
        ),
        AiActionButton(
            id = ID_CONTROVERSY_ANALYSIS,
            name = "分析争议话题",
            prompt = """
                请分析当前视频弹幕和评论中的争议话题。

                要求：
                1. 找出主要争议问题。
                2. 整理不同立场。
                3. 提取各方主要论据。
                4. 判断争议来自事实差异、价值观差异还是理解差异。
                5. 标记尚未得到充分证实的观点。
                6. 给出中立、客观的总结。

                不得把多数人的意见直接当作事实。
            """.trimIndent(),
            sourceScope = AiSourceScope.BOTH,
            sortOrder = 2,
            isBuiltin = true,
        ),
        AiActionButton(
            id = ID_DANMAKU_TIMELINE,
            name = "弹幕时间轴分析",
            prompt = """
                请根据弹幕及其时间戳分析视频内容。

                要求：
                1. 找出弹幕密集的时间段。
                2. 总结每个时间段的主要讨论。
                3. 识别用户反应明显的内容。
                4. 提取有意义的知识点和讨论主题。
                5. 将分析结果按照视频时间顺序排列。

                输出：
                时间点、讨论主题、弹幕主要观点、用户反应。

                时间戳必须来自实际数据，不得自行编造。
            """.trimIndent(),
            sourceScope = AiSourceScope.DANMAKU,
            sortOrder = 3,
            isBuiltin = true,
        ),
        AiActionButton(
            id = ID_KNOWLEDGE_POINTS,
            name = "提取知识点",
            prompt = """
                请从视频评论和弹幕中提取具有学习价值的知识点。

                要求：
                1. 找出专业知识和重要概念。
                2. 提取评论对视频内容的补充解释。
                3. 整理相关概念之间的联系。
                4. 识别可能存在的知识错误。
                5. 将需要核实的内容单独标记。

                输出适合保存到个人知识库的结构化内容。
            """.trimIndent(),
            sourceScope = AiSourceScope.BOTH,
            sortOrder = 4,
            isBuiltin = true,
        ),
        AiActionButton(
            id = ID_MISINFORMATION_CHECK,
            name = "查找评论中的错误信息",
            prompt = """
                请检查评论和弹幕中的事实性陈述。

                要求：
                1. 提取可以核查的事实性主张。
                2. 找出相互矛盾的陈述。
                3. 区分事实、推测、个人经验和主观评价。
                4. 标记缺乏依据的内容。
                5. 说明哪些内容需要外部可靠资料进一步验证。

                如果没有可靠证据，不要直接判定为错误。
            """.trimIndent(),
            sourceScope = AiSourceScope.BOTH,
            sortOrder = 5,
            isBuiltin = true,
        ),
        AiActionButton(
            id = ID_DISCUSSION_SUMMARY,
            name = "生成视频讨论总结",
            prompt = """
                请综合视频评论和弹幕，生成一份完整的讨论总结。

                包括：
                - 讨论主题
                - 主要观点
                - 用户关注的问题
                - 有价值的补充信息
                - 争议内容
                - 值得进一步研究的问题
                - 最终总结

                要求逻辑清晰、内容准确、尽量减少重复信息。
            """.trimIndent(),
            sourceScope = AiSourceScope.BOTH,
            sortOrder = 6,
            isBuiltin = true,
        ),
    )
}

class AiActionRepository(
    private val db: com.a10miaomiao.bilimiao.comm.db.AiDatabase,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val actionDao = db.actionDao()
    private val metaDao = db.metaDao()
    private val mutex = Mutex()

    private val _actions = MutableStateFlow<List<AiActionButton>>(emptyList())
    val actions: StateFlow<List<AiActionButton>> = _actions.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    init {
        scope.launch {
            runCatching {
                ensureDefaultsInitialized()
                reload()
            }
        }
    }

    /**
     * 默认模板只在首次初始化时写入一次。
     * 用户删除全部默认按钮后，元数据标记仍然保留，不会在下次启动时重新生成。
     */
    private suspend fun ensureDefaultsInitialized() = mutex.withLock {
        if (metaDao.get(META_DEFAULTS_INITIALIZED) == "1") return@withLock
        val now = Clock.System.now().toEpochMilliseconds()
        val templates = DefaultAiActions.templates.mapIndexed { index, template ->
            template.copy(
                sortOrder = index,
                createdAt = now,
                updatedAt = now,
            )
        }
        actionDao.upsertAll(templates.map { it.toEntity() })
        metaDao.put(
            com.a10miaomiao.bilimiao.comm.db.entity.AiMetaEntity(
                key = META_DEFAULTS_INITIALIZED,
                value = "1",
            )
        )
    }

    suspend fun awaitLoaded(): List<AiActionButton> {
        if (!_loaded.value) {
            runCatching {
                ensureDefaultsInitialized()
                reloadInternal()
            }
        }
        return _actions.value
    }

    suspend fun reload(): List<AiActionButton> {
        reloadInternal()
        return _actions.value
    }

    private suspend fun reloadInternal() {
        val list = actionDao.getAll().map { entity ->
            AiActionButton(
                id = entity.id,
                name = entity.name,
                prompt = entity.prompt,
                sourceScope = runCatching { AiSourceScope.valueOf(entity.sourceScope) }
                    .getOrDefault(AiSourceScope.BOTH),
                sortOrder = entity.sortOrder,
                isBuiltin = entity.isBuiltin,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
            )
        }
        _actions.value = list
        _loaded.value = true
    }

    suspend fun getById(id: String): AiActionButton? {
        awaitLoaded()
        return _actions.value.firstOrNull { it.id == id }
    }

    suspend fun create(
        name: String,
        prompt: String,
        sourceScope: AiSourceScope,
    ): AiActionButton {
        val cleanName = name.trim()
        val cleanPrompt = prompt.trim()
        validate(cleanName, cleanPrompt, null)
        val now = Clock.System.now().toEpochMilliseconds()
        val maxOrder = actionDao.maxSortOrder()
        val action = AiActionButton(
            id = newActionId(),
            name = cleanName,
            prompt = cleanPrompt,
            sourceScope = sourceScope,
            sortOrder = maxOrder + 1,
            isBuiltin = false,
            createdAt = now,
            updatedAt = now,
        )
        actionDao.upsert(action.toEntity())
        reloadInternal()
        return action
    }

    suspend fun update(
        id: String,
        name: String,
        prompt: String,
        sourceScope: AiSourceScope,
    ): AiActionButton {
        val existing = awaitLoaded().firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("按钮不存在或已被删除")
        val cleanName = name.trim()
        val cleanPrompt = prompt.trim()
        validate(cleanName, cleanPrompt, id)
        val now = Clock.System.now().toEpochMilliseconds()
        val updated = existing.copy(
            name = cleanName,
            prompt = cleanPrompt,
            sourceScope = sourceScope,
            updatedAt = now,
        )
        actionDao.upsert(updated.toEntity())
        reloadInternal()
        return updated
    }

    suspend fun delete(id: String) {
        actionDao.deleteById(id)
        reloadInternal()
    }

    /**
     * 上移/下移排序。
     */
    suspend fun move(id: String, delta: Int) {
        val list = awaitLoaded().toMutableList()
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return
        val target = index + delta
        if (target !in list.indices) return
        val moved = list.removeAt(index)
        list.add(target, moved)
        val now = Clock.System.now().toEpochMilliseconds()
        val reordered = list.mapIndexed { order, action ->
            action.copy(
                sortOrder = order,
                updatedAt = if (action.id == id) now else action.updatedAt,
            )
        }
        actionDao.upsertAll(reordered.map { it.toEntity() })
        _actions.value = reordered
    }

    suspend fun reorder(ids: List<String>) {
        val current = awaitLoaded()
        val byId = current.associateBy { it.id }
        val ordered = ids.mapNotNull { byId[it] }
        if (ordered.isEmpty()) return
        val rest = current.filter { it.id !in ordered.map { item -> item.id } }
        val finalList = (ordered + rest).mapIndexed { index, action -> action.copy(sortOrder = index) }
        actionDao.upsertAll(finalList.map { it.toEntity() })
        _actions.value = finalList
    }

    /**
     * 显式恢复缺失的默认模板（用户主动操作才执行）。
     */
    suspend fun restoreDefaultTemplates(): Int {
        val current = awaitLoaded()
        val existingIds = current.map { it.id }.toSet()
        val existingNames = current.map { it.name.lowercase() }.toMutableSet()
        val now = Clock.System.now().toEpochMilliseconds()
        var nextOrder = (current.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val toAdd = mutableListOf<AiActionButton>()
        DefaultAiActions.templates.forEachIndexed { index, template ->
            if (template.id in existingIds) return@forEachIndexed
            var name = template.name
            if (name.lowercase() in existingNames) {
                name = "${template.name}（默认）"
            }
            existingNames.add(name.lowercase())
            toAdd += template.copy(
                name = name,
                sortOrder = nextOrder++,
                createdAt = now,
                updatedAt = now,
            )
        }
        if (toAdd.isNotEmpty()) {
            actionDao.upsertAll(toAdd.map { it.toEntity() })
            reloadInternal()
        }
        return toAdd.size
    }

    private suspend fun validate(name: String, prompt: String, excludeId: String?) {
        if (name.isBlank()) throw IllegalArgumentException("按钮名称不能为空")
        if (name.length > 80) throw IllegalArgumentException("按钮名称不能超过 80 个字符")
        if (prompt.isBlank()) throw IllegalArgumentException("提示词不能为空")
        if (prompt.length > 20000) throw IllegalArgumentException("提示词不能超过 20000 个字符")
        val duplicate = actionDao.findByName(name, excludeId.orEmpty())
        if (duplicate != null) {
            throw IllegalArgumentException("已存在同名按钮「${duplicate.name}」，请换一个名称")
        }
    }

    private fun AiActionButton.toEntity() = com.a10miaomiao.bilimiao.comm.db.entity.AiActionEntity(
        id = id,
        name = name,
        prompt = prompt,
        sourceScope = sourceScope.name,
        sortOrder = sortOrder,
        isBuiltin = isBuiltin,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun newActionId(): String {
        val now = Clock.System.now().toEpochMilliseconds()
        val random = Random.nextLong().toULong().toString(16).padStart(16, '0')
        return "act_${now.toString(16)}_$random"
    }

    companion object {
        private const val META_DEFAULTS_INITIALIZED = "default_actions_initialized_v1"
    }
}
