package com.a10miaomiao.bilimiao.comm.ai.discovery

import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiMessage
import com.a10miaomiao.bilimiao.comm.ai.core.AiRepository
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeItem
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeRepository
import com.a10miaomiao.bilimiao.comm.ai.knowledge.VideoKnowledgeInput
import com.a10miaomiao.bilimiao.comm.db.AiDatabase
import com.a10miaomiao.bilimiao.comm.db.entity.RecommendationFeedbackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Clock

enum class RecommendationFeedbackType(val label: String) {
    LIKE("喜欢"),
    FAVORITE("收藏"),
    NOT_INTERESTED("不感兴趣"),
    WATCHED("已看过"),
    SAVED("已加入知识库");
}

enum class RecommendationCategory(val label: String) {
    RECENT_WATCH("与最近观看内容相关"),
    KNOWLEDGE_TOPIC("与知识库主题相关"),
    DEEP_DIVE("相同主题的进阶内容"),
    DIFFERENT_VIEW("不同观点与补充材料"),
    MORE_LIKE("因为你的喜欢"),
    NEW_EXPLORE("新的兴趣探索");

    companion object {
        fun fromAny(value: String?): RecommendationCategory? =
            entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) || it.label == value
            }
    }
}

data class RecommendationUserSignals(
    val interests: List<String> = emptyList(),
    val recentQueries: List<String> = emptyList(),
    val historyTitles: List<String> = emptyList(),
    val watchLaterTitles: List<String> = emptyList(),
    val savedItems: List<KnowledgeItem> = emptyList(),
)

data class RecommendationItem(
    val candidate: BiliVideoCandidate,
    val category: RecommendationCategory,
    val topic: String,
    val reason: String,
    val association: String = "",
    val relevance: Int = 50,
)

data class RecommendationSection(
    val category: RecommendationCategory,
    val title: String,
    val items: List<RecommendationItem>,
)

data class RecommendationResult(
    val sections: List<RecommendationSection> = emptyList(),
    val usedAi: Boolean = false,
    val warning: String = "",
)

/**
 * 规则召回 + AI 重排的推荐实现。
 *
 * - 召回查询来自用户本地数据（最近观看、知识库标签、兴趣、搜索、点赞反馈）。
 * - B 站 API 提供真实候选；AI 只重排/解释，不生成视频。
 * - 用户反馈本地持久化，只影响后续推荐，不执行任何 B 站账号操作。
 */
class AiRecommendationRepository(
    private val aiRepository: AiRepository,
    private val knowledgeRepository: KnowledgeRepository,
    private val db: AiDatabase,
    private val biliSearchClient: BiliSearchClient = BiliSearchClient(),
) {
    private val feedbackDao = db.feedbackDao()

    suspend fun getFeedbackMap(): Map<String, String> = withContext(Dispatchers.Default) {
        feedbackDao.getAll().associate { it.videoId to it.feedback }
    }

    suspend fun generate(
        signals: RecommendationUserSignals,
        allowAi: Boolean = true,
    ): RecommendationResult = withContext(Dispatchers.Default) {
        val feedback = feedbackDao.getAll()
        val feedbackMap = feedback.associate { it.videoId to it.feedback }
        val excluded = feedbackMap.filterValues {
            it == RecommendationFeedbackType.NOT_INTERESTED.name ||
                it == RecommendationFeedbackType.WATCHED.name
        }.keys
        val savedIds = signals.savedItems
            .mapNotNull { it.sourceVideoId }
            .toSet()

        val seeds = buildSeeds(signals, feedback)
        if (seeds.isEmpty()) {
            return@withContext RecommendationResult(
                warning = "还没有足够的个人数据。可以在上方添加兴趣主题，或先保存一些视频/笔记，再生成推荐。",
            )
        }

        val candidates = LinkedHashMap<String, Pair<BiliVideoCandidate, TopicSeed>>()
        seeds.take(5).forEach { seed ->
            runCatching { biliSearchClient.search(seed.query, 20) }
                .getOrDefault(emptyList())
                .forEach { candidate ->
                    if (candidate.id !in excluded && candidate.id !in savedIds) {
                        candidates.putIfAbsent(candidate.id, candidate to seed)
                    }
                }
        }
        if (candidates.isEmpty()) {
            return@withContext RecommendationResult(
                warning = "B 站没有返回可用的真实候选视频。请稍后重试或调整兴趣主题。",
            )
        }

        val settings = aiRepository.settingsSnapshot()
        val canUseAi = allowAi && settings.aiDataConsent &&
            aiRepository.configurationIssue(AiFeature.RECOMMENDATION) == null
        if (canUseAi) {
            val reranked = runCatching {
                rerank(signals, candidates.values.toList())
            }.getOrNull()
            if (!reranked.isNullOrEmpty()) {
                val items = reranked.mapNotNull { ranked ->
                    val pair = candidates[ranked.id] ?: return@mapNotNull null
                    RecommendationItem(
                        candidate = pair.first,
                        category = ranked.category ?: pair.second.category,
                        topic = ranked.topic.ifBlank { pair.second.label },
                        reason = ranked.reason.ifBlank { pair.second.reason },
                        association = ranked.association,
                        relevance = ranked.relevance,
                    )
                }.distinctBy { it.candidate.id }
                if (items.isNotEmpty()) {
                    return@withContext RecommendationResult(
                        sections = buildSections(items),
                        usedAi = true,
                    )
                }
            }
        }

        val fallback = candidates.values.map { (candidate, seed) ->
            RecommendationItem(
                candidate = candidate,
                category = seed.category,
                topic = seed.label,
                reason = seed.reason,
                association = seed.association,
                relevance = 50,
            )
        }.distinctBy { it.candidate.id }
        RecommendationResult(
            sections = buildSections(fallback),
            usedAi = false,
            warning = if (allowAi && !settings.aiDataConsent) {
                "未开启 AI 数据发送授权，当前展示基于本地规则的推荐。"
            } else if (allowAi && aiRepository.configurationIssue(AiFeature.RECOMMENDATION) != null) {
                "AI 未配置，当前展示基于本地规则的推荐。"
            } else {
                ""
            },
        )
    }

    suspend fun setFeedback(
        item: RecommendationItem,
        feedback: RecommendationFeedbackType,
    ) = withContext(Dispatchers.Default) {
        val now = Clock.System.now().toEpochMilliseconds()
        feedbackDao.upsert(
            RecommendationFeedbackEntity(
                videoId = item.candidate.id,
                bvid = item.candidate.bvid,
                title = item.candidate.title,
                cover = item.candidate.cover,
                author = item.candidate.author,
                topic = item.topic,
                feedback = feedback.name,
                reason = item.reason,
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun saveToKnowledge(item: RecommendationItem): KnowledgeItem {
        val knowledge = knowledgeRepository.saveVideo(
            VideoKnowledgeInput(
                videoId = item.candidate.id,
                bvid = item.candidate.bvid.orEmpty(),
                title = item.candidate.title,
                description = item.candidate.description,
                author = item.candidate.author,
                cover = item.candidate.cover,
                url = if (!item.candidate.bvid.isNullOrBlank()) {
                    "https://www.bilibili.com/video/${item.candidate.bvid}"
                } else {
                    item.candidate.uri
                },
                durationMs = parseDurationMs(item.candidate.duration),
                personalNote = "AI 推荐理由：${item.reason}",
            ),
            tags = listOf(item.topic).filter { it.isNotBlank() },
        )
        setFeedback(item, RecommendationFeedbackType.SAVED)
        return knowledge
    }

    suspend fun clearFeedback() = withContext(Dispatchers.Default) {
        feedbackDao.deleteAll()
    }

    private fun buildSeeds(
        signals: RecommendationUserSignals,
        feedback: List<RecommendationFeedbackEntity>,
    ): List<TopicSeed> {
        val seeds = mutableListOf<TopicSeed>()
        fun add(seed: TopicSeed) {
            if (seed.query.isBlank()) return
            if (seeds.none { it.query.equals(seed.query, ignoreCase = true) }) seeds += seed
        }
        val recentTitle = (signals.historyTitles + signals.watchLaterTitles).firstOrNull()
        if (!recentTitle.isNullOrBlank()) {
            add(
                TopicSeed(
                    category = RecommendationCategory.RECENT_WATCH,
                    label = recentTitle.take(30),
                    query = recentTitle.take(30),
                    reason = "因为你最近观看/收藏了《${recentTitle.take(40)}》，推荐相同方向的真实视频。",
                    association = "最近观看",
                )
            )
        }
        val knowledgeVideos = signals.savedItems
            .filter { it.sourceVideoTitle != null }
            .mapNotNull { it.sourceVideoTitle }
        if (knowledgeVideos.isNotEmpty()) {
            val title = knowledgeVideos.first()
            add(
                TopicSeed(
                    category = RecommendationCategory.KNOWLEDGE_TOPIC,
                    label = title.take(30),
                    query = title.take(30),
                    reason = "与知识库中保存的《${title.take(40)}》相关。",
                    association = "知识库来源视频",
                )
            )
        }
        val topTags = signals.savedItems
            .flatMap { it.tags }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(3)
        topTags.forEachIndexed { index, tag ->
            if (index == 0) {
                add(
                    TopicSeed(
                        category = RecommendationCategory.KNOWLEDGE_TOPIC,
                        label = tag,
                        query = tag,
                        reason = "与知识库高频标签「$tag」相关。",
                        association = "知识库标签：$tag",
                    )
                )
            }
            add(
                TopicSeed(
                    category = RecommendationCategory.DEEP_DIVE,
                    label = "$tag 进阶",
                    query = "$tag 进阶",
                    reason = "你保存过「$tag」相关内容，这是同主题的进阶学习候选。",
                    association = "知识库标签：$tag",
                )
            )
        }
        if (topTags.isNotEmpty()) {
            val tag = topTags.first()
            add(
                TopicSeed(
                    category = RecommendationCategory.DIFFERENT_VIEW,
                    label = "$tag 不同观点",
                    query = "$tag 不同观点",
                    reason = "补充「$tag」的不同视角，用于对照你已保存的内容。",
                    association = "知识库标签：$tag",
                )
            )
        }
        signals.interests.forEach { interest ->
            add(
                TopicSeed(
                    category = RecommendationCategory.NEW_EXPLORE,
                    label = interest,
                    query = interest,
                    reason = "你主动设置了兴趣主题「$interest」。",
                    association = "兴趣主题",
                )
            )
        }
        feedback.filter {
            it.feedback == RecommendationFeedbackType.LIKE.name ||
                it.feedback == RecommendationFeedbackType.FAVORITE.name
        }.take(2)
            .forEach { liked ->
                add(
                    TopicSeed(
                        category = RecommendationCategory.MORE_LIKE,
                        label = liked.topic.ifBlank { liked.title.take(24) },
                        query = liked.title.take(30),
                        reason = "你标记喜欢/收藏过《${liked.title.take(40)}》，继续发现相似内容。",
                        association = "喜欢反馈",
                    )
                )
            }
        signals.recentQueries.take(2).forEach { query ->
            add(
                TopicSeed(
                    category = RecommendationCategory.NEW_EXPLORE,
                    label = query.take(24),
                    query = query.take(30),
                    reason = "基于你最近的搜索「${query.take(30)}」。",
                    association = "搜索行为",
                )
            )
        }
        if (seeds.isEmpty() && signals.interests.isEmpty()) {
            add(
                TopicSeed(
                    category = RecommendationCategory.NEW_EXPLORE,
                    label = "知识探索",
                    query = "知识 科普",
                    reason = "你还没有设置兴趣主题，这是通用探索结果；设置兴趣后可获得更个性化的推荐。",
                    association = "通用探索",
                )
            )
        }
        return seeds
    }

    private suspend fun rerank(
        signals: RecommendationUserSignals,
        candidates: List<Pair<BiliVideoCandidate, TopicSeed>>,
    ): List<RerankItem> {
        val prompt = buildString {
            appendLine("用户兴趣与本地信号：")
            appendLine("兴趣主题：${signals.interests.joinToString("、")}")
            appendLine("最近观看：${signals.historyTitles.take(3).joinToString("、")}")
            appendLine("稍后再看：${signals.watchLaterTitles.take(3).joinToString("、")}")
            appendLine("知识库标题：${signals.savedItems.take(6).joinToString("、") { it.title }}")
            appendLine("知识库标签：${signals.savedItems.flatMap { it.tags }.distinct().take(10).joinToString("、")}")
            appendLine()
            appendLine("候选视频（全部来自 B 站真实搜索，不得修改/添加）：")
            candidates.take(40).forEach { (candidate, seed) ->
                appendLine(
                    "- id=${candidate.id} | 标题=${candidate.title} | UP=${candidate.author} | " +
                        "播放=${candidate.playCount} | 简介=${candidate.description.take(160)} | 初步主题=${seed.label}"
                )
            }
            appendLine()
            appendLine("请选择适合该用户的候选并重排，按推荐类别分组。类别只能使用：")
            appendLine(RecommendationCategory.entries.joinToString(", ") { it.name })
            appendLine("输出 JSON 数组：[{\"id\":\"候选 id\",\"category\":\"类别\",\"topic\":\"知识主题\",\"reason\":\"推荐理由\",\"association\":\"与用户知识库/兴趣的关联\",\"relevance\":0-100}]")
            appendLine("推荐理由必须能由用户本地数据或视频真实信息支持；不得编造观看历史、知识库内容或指标。")
        }
        val response = aiRepository.complete(
            feature = AiFeature.RECOMMENDATION,
            messages = listOf(
                AiMessage(
                    AiRole.SYSTEM,
                    "你是 BLOC 个性化视频推荐助手。只能对给定的真实候选排序并解释，" +
                        "不得生成新视频、标题或虚构用户数据。只输出 JSON 数组。",
                ),
                AiMessage(AiRole.USER, prompt),
            ),
            sessionId = aiRepository.newSessionId("ses_bloc_recommend"),
            temperature = 0.3,
            maxTokens = 2200,
        )
        val text = extractJson(response.content)
        val array = runCatching {
            when (val parsed = Json.parseToJsonElement(text)) {
                is JsonArray -> parsed
                is JsonObject -> parsed["items"]?.jsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
        }.getOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            RerankItem(
                id = id,
                category = RecommendationCategory.fromAny(
                    obj["category"]?.jsonPrimitive?.contentOrNull
                ),
                topic = obj["topic"]?.jsonPrimitive?.contentOrNull.orEmpty().take(60),
                reason = obj["reason"]?.jsonPrimitive?.contentOrNull.orEmpty().take(300),
                association = obj["association"]?.jsonPrimitive?.contentOrNull.orEmpty().take(200),
                relevance = obj["relevance"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 50,
            )
        }.distinctBy { it.id }
    }

    private fun buildSections(items: List<RecommendationItem>): List<RecommendationSection> =
        RecommendationCategory.entries.mapNotNull { category ->
            val categoryItems = items.filter { it.category == category }
                .sortedByDescending { it.relevance }
            if (categoryItems.isEmpty()) null
            else RecommendationSection(
                category = category,
                title = category.label,
                items = categoryItems,
            )
        }

    private fun parseDurationMs(duration: String): Long {
        if (duration.isBlank()) return 0
        val parts = duration.split(":").mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0
        }
    }

    private fun extractJson(raw: String): String {
        val start = raw.indexOfFirst { it == '[' || it == '{' }
        val end = maxOf(raw.lastIndexOf(']'), raw.lastIndexOf('}'))
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
    }

    private data class TopicSeed(
        val category: RecommendationCategory,
        val label: String,
        val query: String,
        val reason: String,
        val association: String,
    )

    private data class RerankItem(
        val id: String,
        val category: RecommendationCategory?,
        val topic: String,
        val reason: String,
        val association: String,
        val relevance: Int,
    )
}
