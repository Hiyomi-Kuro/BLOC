package com.a10miaomiao.bilimiao.comm.ai.knowledge

import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiMessage
import com.a10miaomiao.bilimiao.comm.ai.core.AiRepository
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope
import com.a10miaomiao.bilimiao.comm.db.AiDatabase
import com.a10miaomiao.bilimiao.comm.db.entity.AiActionEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiAnalysisCacheEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiConversationEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiConversationMessageEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiSearchQueryEntity
import com.a10miaomiao.bilimiao.comm.db.entity.KnowledgeRelationEntity
import com.a10miaomiao.bilimiao.comm.db.entity.RecommendationFeedbackEntity
import com.a10miaomiao.bilimiao.comm.db.entity.ReviewCardEntity
import com.a10miaomiao.bilimiao.comm.miao.MiaoJson
import com.a10miaomiao.bilimiao.comm.platform.PlatformContext
import com.a10miaomiao.bilimiao.comm.platform.PlatformProviders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.random.Random
import kotlin.time.Clock

@Serializable
data class AiBackupData(
    val format: String = "bloc-ai-backup",
    val version: Int = 1,
    val exportedAt: Long = 0,
    val actions: List<AiActionEntity> = emptyList(),
    val knowledgeItems: List<com.a10miaomiao.bilimiao.comm.db.entity.KnowledgeItemEntity> = emptyList(),
    val analysisCache: List<AiAnalysisCacheEntity> = emptyList(),
    val conversations: List<AiConversationEntity> = emptyList(),
    val conversationMessages: List<AiConversationMessageEntity> = emptyList(),
    val relations: List<KnowledgeRelationEntity> = emptyList(),
    val reviewCards: List<ReviewCardEntity> = emptyList(),
    val feedback: List<RecommendationFeedbackEntity> = emptyList(),
    val searchQueries: List<AiSearchQueryEntity> = emptyList(),
)

data class AiRestoreResult(
    val knowledgeItems: Int = 0,
    val actions: Int = 0,
    val reviewCards: Int = 0,
    val relations: Int = 0,
    val message: String = "",
)

/**
 * 个人知识库仓库。默认只写本地 Room 数据库，不自动上传。
 */
class KnowledgeRepository(
    private val db: AiDatabase,
    private val platform: PlatformContext = PlatformProviders.context,
) {
    private val knowledgeDao = db.knowledgeDao()
    private val relationDao = db.relationDao()
    private val reviewDao = db.reviewCardDao()
    private val analysisDao = db.analysisDao()
    private val conversationDao = db.conversationDao()
    private val actionDao = db.actionDao()
    private val feedbackDao = db.feedbackDao()
    private val searchQueryDao = db.searchQueryDao()
    private val mutex = Mutex()

    private val _changeVersion = kotlinx.coroutines.flow.MutableStateFlow(0)
    val changeVersion: kotlinx.coroutines.flow.StateFlow<Int> = _changeVersion

    private fun markChanged() {
        _changeVersion.value += 1
    }

    suspend fun getAll(): List<KnowledgeItem> = withContext(Dispatchers.Default) {
        knowledgeDao.getAll().map { it.toDomain() }
    }

    suspend fun getById(id: String): KnowledgeItem? = withContext(Dispatchers.Default) {
        knowledgeDao.getById(id)?.toDomain()
    }

    suspend fun getRecent(limit: Int = 20): List<KnowledgeItem> = withContext(Dispatchers.Default) {
        knowledgeDao.getRecent(limit).map { it.toDomain() }
    }

    suspend fun getByType(type: KnowledgeType, limit: Int = 200): List<KnowledgeItem> =
        withContext(Dispatchers.Default) {
            knowledgeDao.getByType(type.name, limit).map { it.toDomain() }
        }

    suspend fun getByVideo(videoId: String): List<KnowledgeItem> = withContext(Dispatchers.Default) {
        knowledgeDao.getByVideo(videoId).map { it.toDomain() }
    }

    suspend fun findVideoRecord(videoId: String): KnowledgeItem? = withContext(Dispatchers.Default) {
        knowledgeDao.getVideoRecord(videoId)?.toDomain()
    }

    suspend fun search(
        query: String,
        type: KnowledgeType? = null,
        videoId: String? = null,
        tag: String? = null,
        limit: Int = 100,
    ): List<KnowledgeItem> = withContext(Dispatchers.Default) {
        knowledgeDao.search(
            type = type?.name.orEmpty(),
            videoId = videoId.orEmpty(),
            tag = tag.orEmpty(),
            query = query.trim(),
            limit = limit,
        ).map { it.toDomain() }
    }

    suspend fun searchScored(
        query: String,
        expandedTerms: List<String> = emptyList(),
        type: KnowledgeType? = null,
        videoId: String? = null,
        tag: String? = null,
        fromTime: Long? = null,
        toTime: Long? = null,
        limit: Int = 50,
    ): List<KnowledgeSearchHit> = withContext(Dispatchers.Default) {
        val all = knowledgeDao.getAll().map { it.toDomain() }
        KnowledgeSearchEngine.search(
            items = all,
            query = query,
            expandedTerms = expandedTerms,
            type = type,
            videoId = videoId,
            tag = tag,
            fromTime = fromTime,
            toTime = toTime,
            limit = limit,
        )
    }

    suspend fun allTags(): List<Pair<String, Int>> = withContext(Dispatchers.Default) {
        knowledgeDao.getAll()
            .flatMap { it.tags }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    suspend fun saveVideo(input: VideoKnowledgeInput, tags: List<String> = emptyList()): KnowledgeItem =
        mutex.withLock {
            withContext(Dispatchers.Default) {
                val now = Clock.System.now().toEpochMilliseconds()
                val existing = knowledgeDao.getVideoRecord(input.videoId)?.toDomain()
                val note = input.personalNote.trim()
                val baseContent = if (existing != null) {
                    existing.content
                } else {
                    AiContextBuilderBridge.strip(input.description)
                }
                val content = if (note.isNotBlank()) {
                    val stamp = if (input.progressMs > 0) formatTimestamp(input.progressMs) else ""
                    val noteLine = if (stamp.isNotBlank()) "- $stamp $note" else "- $note"
                    if (baseContent.contains(note)) baseContent else
                        listOf(baseContent, "## 个人备注", noteLine)
                            .filter { it.isNotBlank() }
                            .joinToString("\n\n")
                } else {
                    baseContent
                }
                val tagList = if (existing != null) {
                    existing.tags.ifEmpty { normalizeTags(tags) }
                } else {
                    normalizeTags(tags)
                }
                val item = KnowledgeItem(
                    id = existing?.id ?: newId("kb"),
                    type = KnowledgeType.VIDEO,
                    title = input.title.ifBlank { existing?.title ?: "未命名视频" },
                    content = content,
                    summary = AiContextBuilderBridge.strip(input.description).take(200),
                    sourceVideoId = input.videoId,
                    sourceBvid = input.bvid.ifBlank { existing?.sourceBvid.orEmpty() },
                    sourceVideoTitle = input.title,
                    sourceUrl = input.url,
                    sourceCover = input.cover,
                    sourceAuthor = input.author,
                    timestampMs = input.progressMs.takeIf { it > 0 },
                    tags = tagList,
                    metadataJson = MiaoJson.toJson(
                        mapOf(
                            "progressMs" to input.progressMs.toString(),
                            "durationMs" to input.durationMs.toString(),
                            "description" to input.description,
                        )
                    ),
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                )
                knowledgeDao.upsert(item.toEntity())
                markChanged()
                item
            }
        }

    suspend fun createItem(
        type: KnowledgeType,
        title: String,
        content: String,
        summary: String = "",
        sourceVideoId: String? = null,
        sourceBvid: String? = null,
        sourceVideoTitle: String? = null,
        sourceUrl: String? = null,
        sourceCover: String? = null,
        sourceAuthor: String? = null,
        timestampMs: Long? = null,
        tags: List<String> = emptyList(),
        metadataJson: String = "",
    ): KnowledgeItem = mutex.withLock {
        withContext(Dispatchers.Default) {
            val now = Clock.System.now().toEpochMilliseconds()
            val item = KnowledgeItem(
                id = newId("kb"),
                type = type,
                title = title.trim().ifBlank { defaultTitle(type) },
                content = content.trim(),
                summary = summary.trim().ifBlank { content.take(180) },
                sourceVideoId = sourceVideoId,
                sourceBvid = sourceBvid,
                sourceVideoTitle = sourceVideoTitle,
                sourceUrl = sourceUrl,
                sourceCover = sourceCover,
                sourceAuthor = sourceAuthor,
                timestampMs = timestampMs,
                tags = normalizeTags(tags),
                metadataJson = metadataJson,
                createdAt = now,
                updatedAt = now,
            )
            knowledgeDao.upsert(item.toEntity())
            markChanged()
            item
        }
    }

    suspend fun updateItem(item: KnowledgeItem): KnowledgeItem = mutex.withLock {
        withContext(Dispatchers.Default) {
            val existing = knowledgeDao.getById(item.id)?.toDomain()
                ?: throw IllegalArgumentException("知识条目不存在或已被删除")
            val now = Clock.System.now().toEpochMilliseconds()
            val updated = item.copy(
                title = item.title.trim().ifBlank { existing.title },
                content = item.content,
                tags = normalizeTags(item.tags),
                createdAt = existing.createdAt,
                updatedAt = now,
            )
            knowledgeDao.upsert(updated.toEntity())
            markChanged()
            updated
        }
    }

    suspend fun deleteItem(id: String) = mutex.withLock {
        withContext(Dispatchers.Default) {
            relationDao.deleteForItem(id)
            reviewDao.deleteForItem(id)
            knowledgeDao.deleteById(id)
            markChanged()
        }
    }

    suspend fun deleteAllKnowledge() = mutex.withLock {
        withContext(Dispatchers.Default) {
            relationDao.deleteAll()
            reviewDao.deleteAll()
            knowledgeDao.deleteAll()
            conversationDao.deleteAllMessages()
            conversationDao.deleteAllConversations()
            analysisDao.deleteAll()
            markChanged()
        }
    }

    // === 复习卡片 ===

    suspend fun getReviewCards(dueOnly: Boolean = false): List<ReviewCard> =
        withContext(Dispatchers.Default) {
            val now = Clock.System.now().toEpochMilliseconds()
            val list = if (dueOnly) reviewDao.getDue(now) else reviewDao.getAll()
            list.map { it.toDomain() }
        }

    suspend fun getCardsForItem(itemId: String): List<ReviewCard> = withContext(Dispatchers.Default) {
        reviewDao.getForItem(itemId).map { it.toDomain() }
    }

    suspend fun createReviewCards(
        item: KnowledgeItem,
        drafts: List<Pair<String, String>>,
    ): List<ReviewCard> = mutex.withLock {
        withContext(Dispatchers.Default) {
            val now = Clock.System.now().toEpochMilliseconds()
            val cards = drafts
                .filter { it.first.isNotBlank() && it.second.isNotBlank() }
                .map { (question, answer) ->
                    ReviewCard(
                        id = newId("card"),
                        knowledgeItemId = item.id,
                        question = question.trim(),
                        answer = answer.trim(),
                        sourceVideoId = item.sourceVideoId,
                        sourceVideoTitle = item.sourceVideoTitle,
                        timestampMs = item.timestampMs,
                        tags = item.tags,
                        dueAt = now,
                        createdAt = now,
                        updatedAt = now,
                    )
                }
            if (cards.isNotEmpty()) reviewDao.upsertAll(cards.map { it.toEntity() })
            markChanged()
            cards
        }
    }

    suspend fun reviewCard(card: ReviewCard, grade: Int): ReviewCard = mutex.withLock {
        withContext(Dispatchers.Default) {
            val now = Clock.System.now().toEpochMilliseconds()
            val scheduled = ReviewScheduler.schedule(card, grade, now)
            reviewDao.upsert(scheduled.toEntity())
            markChanged()
            scheduled
        }
    }

    suspend fun deleteReviewCard(id: String) = withContext(Dispatchers.Default) {
        reviewDao.deleteById(id)
        markChanged()
    }

    // === 关联 ===

    suspend fun getRelations(itemId: String): List<KnowledgeRelation> = withContext(Dispatchers.Default) {
        val relations = relationDao.getForItem(itemId)
        val titles = knowledgeDao.getAll().associate { it.id to it.title }
        relations.map { entity ->
            val otherId = if (entity.fromItemId == itemId) entity.toItemId else entity.fromItemId
            KnowledgeRelation.fromEntity(entity).copy(
                otherItemTitle = titles[otherId].orEmpty(),
            )
        }
    }

    suspend fun confirmRelations(fromItemId: String, suggestions: List<RelationSuggestion>) =
        mutex.withLock {
            withContext(Dispatchers.Default) {
                val now = Clock.System.now().toEpochMilliseconds()
                val entities = suggestions.map { suggestion ->
                    KnowledgeRelationEntity(
                        id = "rel_${fromItemId}_${suggestion.toItemId}_${suggestion.relationType.name}",
                        fromItemId = fromItemId,
                        toItemId = suggestion.toItemId,
                        relationType = suggestion.relationType.name,
                        reason = suggestion.reason,
                        confirmed = true,
                        createdAt = now,
                    )
                }
                relationDao.upsertAll(entities)
                markChanged()
            }
        }

    suspend fun deleteRelation(id: String) = withContext(Dispatchers.Default) {
        relationDao.deleteById(id)
        markChanged()
    }

    /**
     * 规则召回 + 可选 AI 分类。AI 不可用/未同意/失败时仍然返回真实本地候选。
     */
    suspend fun suggestRelations(
        itemId: String,
        aiRepository: AiRepository? = null,
    ): RelationSuggestionResult = withContext(Dispatchers.Default) {
        val item = knowledgeDao.getById(itemId)?.toDomain() ?: return@withContext RelationSuggestionResult()
        val all = knowledgeDao.getAll().map { it.toDomain() }.filter { it.id != itemId }
        val ruleCandidates = ruleBasedCandidates(item, all)
        val settings = aiRepository?.settingsSnapshot()
        if (aiRepository == null || settings == null) {
            return@withContext RelationSuggestionResult(
                suggestions = ruleCandidates,
                usedAi = false,
                warning = "",
            )
        }
        if (!settings.aiDataConsent) {
            return@withContext RelationSuggestionResult(
                suggestions = ruleCandidates,
                usedAi = false,
                warning = "未开启 AI 数据发送授权，当前仅使用本地标题/标签/正文匹配。",
            )
        }
        val issue = aiRepository.configurationIssue(AiFeature.KNOWLEDGE)
        if (issue != null) {
            return@withContext RelationSuggestionResult(
                suggestions = ruleCandidates,
                usedAi = false,
                warning = "AI 未配置（$issue），当前仅使用本地匹配。",
            )
        }
        val candidates = ruleCandidates.take(12).ifEmpty {
            all.take(12).map { candidate ->
                RelationSuggestion(
                    toItemId = candidate.id,
                    toItemTitle = candidate.title,
                    relationType = RelationType.RELATED_TOPIC,
                    reason = "",
                )
            }
        }
        if (candidates.isEmpty()) {
            return@withContext RelationSuggestionResult(
                suggestions = emptyList(),
                usedAi = false,
                warning = "知识库中还没有其他条目，先保存一些内容再建立关联。",
            )
        }
        val prompt = buildRelationPrompt(item, candidates)
        val aiResult = runCatching {
            aiRepository.complete(
                feature = AiFeature.KNOWLEDGE,
                messages = listOf(
                    AiMessage(
                        AiRole.SYSTEM,
                        "你是知识关联分析助手。只能从给定的候选条目 ID 中选择，绝对不能编造 ID 或条目；只输出 JSON 数组。",
                    ),
                    AiMessage(AiRole.USER, prompt),
                ),
                sessionId = aiRepository.newSessionId("ses_bloc_relation"),
                temperature = 0.2,
            ).content
        }.getOrNull()
        val parsed = aiResult?.let { parseRelationSuggestions(it, candidates) }.orEmpty()
        if (parsed.isEmpty()) {
            RelationSuggestionResult(
                suggestions = ruleCandidates,
                usedAi = false,
                warning = "AI 关联分析未返回有效结果，已回退为本地匹配。",
            )
        } else {
            RelationSuggestionResult(suggestions = parsed, usedAi = true)
        }
    }

    private fun ruleBasedCandidates(item: KnowledgeItem, all: List<KnowledgeItem>): List<RelationSuggestion> {
        val itemTags = item.tags.map { it.lowercase() }.toSet()
        val itemTokens = KnowledgeSearchEngine.tokenize(item.title + " " + item.content.take(4000)).toSet()
        return all.mapNotNull { candidate ->
            val sharedTags = candidate.tags.map { it.lowercase() }.filter { it in itemTags }
            val candidateTokens = KnowledgeSearchEngine.tokenize(
                candidate.title + " " + candidate.content.take(4000)
            ).toSet()
            val sharedTokens = itemTokens.intersect(candidateTokens)
            val score = sharedTags.size * 3.0 + sharedTokens.size * 1.0
            if (score <= 0.0) return@mapNotNull null
            val relationType = when {
                sharedTags.isNotEmpty() -> RelationType.SAME_CONCEPT
                item.type == KnowledgeType.NOTE -> RelationType.SUPPLEMENT
                else -> RelationType.RELATED_TOPIC
            }
            val reason = buildString {
                if (sharedTags.isNotEmpty()) append("共享标签：${sharedTags.joinToString("、")}。")
                if (sharedTokens.isNotEmpty()) {
                    append("标题/正文共有词：${sharedTokens.take(6).joinToString("、")}。")
                }
                append("该建议来自本地真实条目匹配，需由你确认。")
            }
            RelationSuggestion(
                toItemId = candidate.id,
                toItemTitle = candidate.title,
                relationType = relationType,
                reason = reason,
                score = score,
            )
        }.sortedByDescending { it.score }
            .take(10)
    }

    private fun buildRelationPrompt(item: KnowledgeItem, candidates: List<RelationSuggestion>): String = buildString {
        appendLine("源条目：")
        appendLine("标题：${item.title}")
        appendLine("类型：${item.type.label}")
        appendLine("标签：${item.tags.joinToString("、")}")
        appendLine("内容摘要：${item.content.take(3000)}")
        appendLine()
        appendLine("候选条目（只能使用以下 id）：")
        candidates.forEach { candidate ->
            appendLine("- id=${candidate.toItemId} | 标题=${candidate.toItemTitle} | 类型=${candidate.relationType.label}")
        }
        appendLine()
        appendLine("请从候选中选择真正相关的条目，判断关系类型：")
        appendLine("RELATED_TOPIC, SAME_CONCEPT, SUPPLEMENT, DIFFERENT_VIEW, CONTRADICTION")
        appendLine("输出 JSON 数组，每项：{\"toItemId\":\"候选 id\",\"relationType\":\"类型\",\"reason\":\"一句话理由\"}")
        appendLine("没有把握就不要选。只输出 JSON。")
    }

    private fun parseRelationSuggestions(
        raw: String,
        candidates: List<RelationSuggestion>,
    ): List<RelationSuggestion> {
        val text = extractJson(raw)
        val array = runCatching {
            when (val parsed = Json.parseToJsonElement(text)) {
                is JsonArray -> parsed
                is JsonObject -> parsed["suggestions"]?.jsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
        }.getOrNull() ?: return emptyList()
        val byId = candidates.associateBy { it.toItemId }
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["toItemId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val target = byId[id] ?: return@mapNotNull null
            target.copy(
                relationType = RelationType.fromAny(obj["relationType"]?.jsonPrimitive?.contentOrNull),
                reason = obj["reason"]?.jsonPrimitive?.contentOrNull.orEmpty().take(300),
            )
        }.distinctBy { it.toItemId }.take(8)
    }

    // === 备份 / 导出 ===

    suspend fun createBackupData(): AiBackupData = withContext(Dispatchers.Default) {
        AiBackupData(
            exportedAt = Clock.System.now().toEpochMilliseconds(),
            actions = actionDao.getAll(),
            knowledgeItems = knowledgeDao.getAll(),
            analysisCache = analysisDao.getAll(),
            conversations = conversationDao.getAll(),
            conversationMessages = conversationDao.getAll().flatMap {
                conversationDao.getMessages(it.id)
            },
            relations = relationDao.getAll(),
            reviewCards = reviewDao.getAll(),
            feedback = feedbackDao.getAll(),
            searchQueries = searchQueryDao.getRecent(100),
        )
    }

    suspend fun createBackupJson(): String {
        // 备份文件需要显式写出 format/version 等默认字段，方便用户与其他工具识别。
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        return json.encodeToString(AiBackupData.serializer(), createBackupData())
    }

    suspend fun saveBackupToFile(): String = withContext(Dispatchers.Default) {
        val timestamp = Clock.System.now().toEpochMilliseconds()
        val relativePath = "ai_exports/backup-$timestamp.json"
        platform.writeFileText(relativePath, createBackupJson())
        relativePath
    }

    suspend fun createMarkdownExport(): String = withContext(Dispatchers.Default) {
        val items = knowledgeDao.getAll().map { it.toDomain() }
        val cards = reviewDao.getAll().map { it.toDomain() }
        buildString {
            appendLine("# BLOC AI 知识库导出")
            appendLine()
            appendLine("导出时间：${Clock.System.now().toEpochMilliseconds()}")
            appendLine("条目数：${items.size}")
            appendLine()
            items.groupBy { it.type }.forEach { (type, list) ->
                appendLine("## ${type.label}")
                appendLine()
                list.forEach { item ->
                    appendLine("### ${item.title}")
                    appendLine()
                    if (item.sourceVideoTitle != null) {
                        appendLine(
                            "- 来源视频：${item.sourceVideoTitle}" +
                                (item.sourceBvid?.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: "")
                        )
                    }
                    item.timestampMs?.let { appendLine("- 时间戳：${formatTimestamp(it)}") }
                    if (item.tags.isNotEmpty()) appendLine("- 标签：${item.tags.joinToString("、")}")
                    appendLine()
                    appendLine(item.content)
                    appendLine()
                }
            }
            if (cards.isNotEmpty()) {
                appendLine("## 复习卡片")
                appendLine()
                cards.forEach { card ->
                    appendLine("- 问题：${card.question}")
                    appendLine("  答案：${card.answer}")
                }
            }
        }
    }

    suspend fun saveMarkdownToFile(): String = withContext(Dispatchers.Default) {
        val timestamp = Clock.System.now().toEpochMilliseconds()
        val relativePath = "ai_exports/knowledge-$timestamp.md"
        platform.writeFileText(relativePath, createMarkdownExport())
        relativePath
    }

    suspend fun readExportFile(relativePath: String): String? = withContext(Dispatchers.Default) {
        platform.readFileText(relativePath)
    }

    suspend fun restoreBackupJson(json: String, replaceExisting: Boolean = false): AiRestoreResult =
        mutex.withLock {
            withContext(Dispatchers.Default) {
                val backup = MiaoJson.fromJson<AiBackupData>(json)
                if (backup.format != "bloc-ai-backup") {
                    throw IllegalArgumentException("不是 BLOC AI 知识库备份文件")
                }
                if (replaceExisting) {
                    knowledgeDao.deleteAll()
                    relationDao.deleteAll()
                    reviewDao.deleteAll()
                }
                if (backup.actions.isNotEmpty()) actionDao.upsertAll(backup.actions)
                if (backup.knowledgeItems.isNotEmpty()) knowledgeDao.upsertAll(backup.knowledgeItems)
                if (backup.analysisCache.isNotEmpty()) analysisDao.upsertAll(backup.analysisCache)
                if (backup.conversations.isNotEmpty()) {
                    backup.conversations.forEach { conversationDao.upsertConversation(it) }
                }
                if (backup.conversationMessages.isNotEmpty()) {
                    conversationDao.insertMessages(backup.conversationMessages)
                }
                if (backup.relations.isNotEmpty()) relationDao.upsertAll(backup.relations)
                if (backup.reviewCards.isNotEmpty()) reviewDao.upsertAll(backup.reviewCards)
                backup.feedback.forEach { feedbackDao.upsert(it) }
                backup.searchQueries.forEach { searchQueryDao.insert(it) }
                // 恢复后不要自动补默认按钮：备份代表用户当时的选择状态。
                runCatching {
                    db.metaDao().put(
                        com.a10miaomiao.bilimiao.comm.db.entity.AiMetaEntity(
                            key = "default_actions_initialized_v1",
                            value = "1",
                        )
                    )
                }
                AiRestoreResult(
                    knowledgeItems = backup.knowledgeItems.size,
                    actions = backup.actions.size,
                    reviewCards = backup.reviewCards.size,
                    relations = backup.relations.size,
                    message = "恢复完成：知识条目 ${backup.knowledgeItems.size} 条，复习卡片 ${backup.reviewCards.size} 张",
                ).also { markChanged() }
            }
        }

    suspend fun clearAnalysisCache() = withContext(Dispatchers.Default) { analysisDao.deleteAll() }

    suspend fun clearConversations() = withContext(Dispatchers.Default) {
        conversationDao.deleteAllMessages()
        conversationDao.deleteAllConversations()
    }

    suspend fun clearFeedbackAndSearchHistory() = withContext(Dispatchers.Default) {
        feedbackDao.deleteAll()
        searchQueryDao.deleteAll()
    }

    suspend fun recordSearchQuery(query: String, mode: String) = withContext(Dispatchers.Default) {
        if (query.isBlank()) return@withContext
        searchQueryDao.insert(
            AiSearchQueryEntity(
                query = query.trim(),
                mode = mode,
                createdAt = Clock.System.now().toEpochMilliseconds(),
            )
        )
    }

    suspend fun getRecentSearchQueries(limit: Int = 20): List<String> = withContext(Dispatchers.Default) {
        searchQueryDao.getRecent(limit).map { it.query }.distinct()
    }

    fun newId(prefix: String): String {
        val now = Clock.System.now().toEpochMilliseconds()
        val random = Random.nextLong().toULong().toString(16).padStart(16, '0')
        return "${prefix}_${now.toString(16)}_$random"
    }

    fun formatTimestamp(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000).toInt()
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        return if (hours > 0) {
            "${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
        } else {
            "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
        }
    }

    private fun normalizeTags(tags: List<String>): List<String> =
        tags.map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(20)

    private fun defaultTitle(type: KnowledgeType): String = when (type) {
        KnowledgeType.NOTE -> "未命名笔记"
        KnowledgeType.VIDEO_SUMMARY -> "视频总结"
        KnowledgeType.KNOWLEDGE_POINT -> "知识点"
        else -> type.label
    }

    private fun extractJson(raw: String): String {
        val start = raw.indexOfFirst { it == '[' || it == '{' }
        val endArray = raw.lastIndexOf(']')
        val endObject = raw.lastIndexOf('}')
        val end = maxOf(endArray, endObject)
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
    }

    /**
     * 避免 knowledge 包依赖 compose 层；复用 comm 里的简单去标签逻辑。
     */
    private object AiContextBuilderBridge {
        fun strip(input: String): String =
            com.a10miaomiao.bilimiao.comm.ai.context.AiContextBuilder.stripSimpleHtml(input)
    }
}
