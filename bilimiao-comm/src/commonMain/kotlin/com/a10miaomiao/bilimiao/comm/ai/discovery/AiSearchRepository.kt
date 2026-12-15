package com.a10miaomiao.bilimiao.comm.ai.discovery

import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiMessage
import com.a10miaomiao.bilimiao.comm.ai.core.AiRepository
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeRepository
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeSearchHit
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeSearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class AiSearchIntent(
    val summary: String = "",
    val keywords: List<String> = emptyList(),
    val synonyms: List<String> = emptyList(),
    val relatedConcepts: List<String> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val contentTypes: List<String> = emptyList(),
    val difficulty: String = "",
    val localTerms: List<String> = emptyList(),
    val usedAi: Boolean = false,
    val warning: String = "",
) {
    val allTerms: List<String>
        get() = (keywords + synonyms + relatedConcepts + localTerms)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
}

data class AiSearchVideoResult(
    val candidate: BiliVideoCandidate,
    val reason: String,
    val relevance: Int,
    val matchedQuery: String = "",
)

data class AiVideoSearchResult(
    val intent: AiSearchIntent,
    val videos: List<AiSearchVideoResult> = emptyList(),
    val usedAiRerank: Boolean = false,
    val warning: String = "",
)

data class AiLocalSearchResult(
    val intent: AiSearchIntent,
    val hits: List<KnowledgeSearchHit> = emptyList(),
    val warning: String = "",
)

data class AiMixedSearchResult(
    val intent: AiSearchIntent,
    val videos: List<AiSearchVideoResult> = emptyList(),
    val localHits: List<KnowledgeSearchHit> = emptyList(),
    val warning: String = "",
    val usedAiRerank: Boolean = false,
)

enum class AiSearchMode(val label: String) {
    BILIBILI("B站视频"),
    KNOWLEDGE("个人知识库"),
    MIXED("混合搜索");
}

/**
 * AI 智能搜索：
 * - AI 只做意图解析、查询扩展、真实候选重排与理由说明；
 * - 视频列表全部来自 BiliSearchClient；
 * - 知识库结果全部来自 Room 中的真实记录。
 */
class AiSearchRepository(
    private val aiRepository: AiRepository,
    private val knowledgeRepository: KnowledgeRepository,
    private val biliSearchClient: BiliSearchClient = BiliSearchClient(),
) {

    suspend fun parseIntent(query: String, allowAi: Boolean = true): AiSearchIntent =
        withContext(Dispatchers.Default) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@withContext AiSearchIntent(summary = "")
            val settings = aiRepository.settingsSnapshot()
            if (!allowAi) {
                return@withContext fallbackIntent(trimmed, "使用本地关键词解析。")
            }
            if (!settings.aiDataConsent) {
                return@withContext fallbackIntent(trimmed, "未开启 AI 数据发送授权，使用本地关键词解析。")
            }
            val issue = aiRepository.configurationIssue(AiFeature.SEARCH)
            if (issue != null) {
                return@withContext fallbackIntent(trimmed, "AI 未配置（$issue），使用本地关键词解析。")
            }
            val prompt = buildString {
                appendLine("用户想通过 B 站视频搜索满足以下需求：")
                appendLine(trimmed)
                appendLine()
                appendLine("请理解意图，输出 JSON：")
                appendLine("{")
                appendLine("  \"summary\": \"一句话概括用户需求\",")
                appendLine("  \"keywords\": [\"核心关键词\"],")
                appendLine("  \"synonyms\": [\"同义词\"],")
                appendLine("  \"relatedConcepts\": [\"相关概念\"],")
                appendLine("  \"searchQueries\": [\"用于 B 站搜索的 1-3 个具体查询\"],")
                appendLine("  \"contentTypes\": [\"教程/科普/评测/访谈等\"],")
                appendLine("  \"difficulty\": \"入门/进阶/不限\",")
                appendLine("  \"localTerms\": [\"用于检索个人知识库的词\"]")
                appendLine("}")
                appendLine("只输出 JSON，不要输出视频结果；不能编造视频。")
            }
            val response = runCatching {
                aiRepository.complete(
                    feature = AiFeature.SEARCH,
                    messages = listOf(
                        AiMessage(
                            AiRole.SYSTEM,
                            "你是 B 站视频搜索意图解析助手。只输出 JSON，不生成任何视频 ID、标题或统计数字。",
                        ),
                        AiMessage(AiRole.USER, prompt),
                    ),
                    sessionId = aiRepository.newSessionId("ses_bloc_search"),
                    temperature = 0.2,
                    maxTokens = 800,
                ).content
            }.getOrElse { error ->
                return@withContext fallbackIntent(
                    trimmed,
                    "AI 意图解析失败（${error.message?.take(120) ?: "未知错误"}），使用本地关键词解析。",
                )
            }
            val parsed = parseIntentJson(response)
            if (parsed == null) {
                fallbackIntent(trimmed, "AI 返回的意图格式无效，使用本地关键词解析。")
            } else {
                parsed.copy(usedAi = true)
            }
        }

    suspend fun searchBili(
        query: String,
        allowAi: Boolean = true,
    ): AiVideoSearchResult = withContext(Dispatchers.Default) {
        if (query.isBlank()) return@withContext AiVideoSearchResult(intent = AiSearchIntent())
        val intent = parseIntent(query, allowAi)
        val queries = intent.searchQueries
            .ifEmpty { intent.keywords }
            .ifEmpty { listOf(query.trim()) }
            .take(3)
        val candidates = runCatching {
            biliSearchClient.searchMultiple(queries)
        }.getOrElse { error ->
            return@withContext AiVideoSearchResult(
                intent = intent,
                warning = "B 站搜索请求失败：${error.message ?: "未知错误"}",
            )
        }
        if (candidates.isEmpty()) {
            return@withContext AiVideoSearchResult(
                intent = intent,
                warning = "B 站没有返回真实视频结果。可以换一个关键词或稍后重试。",
            )
        }
        var warning = intent.warning
        var usedAiRerank = false
        val settings = aiRepository.settingsSnapshot()
        val canRerank = allowAi && settings.aiDataConsent &&
            aiRepository.configurationIssue(AiFeature.SEARCH) == null
        if (canRerank) {
            val reranked = runCatching {
                rerankCandidates(query, intent, candidates)
            }.getOrNull()
            val byId = candidates.associateBy { it.id }
            val validReranked = reranked.orEmpty().filter { byId.containsKey(it.id) }
            if (validReranked.isNotEmpty()) {
                usedAiRerank = true
                val seen = HashSet<String>()
                val ordered = mutableListOf<AiSearchVideoResult>()
                validReranked.forEach { item ->
                    val candidate = byId[item.id] ?: return@forEach
                    if (seen.add(candidate.id)) {
                        ordered += AiSearchVideoResult(
                            candidate = candidate,
                            reason = item.reason,
                            relevance = item.relevance,
                            matchedQuery = candidate.sourceQuery,
                        )
                    }
                }
                candidates.filter { it.id !in seen }.forEach { candidate ->
                    ordered += AiSearchVideoResult(
                        candidate = candidate,
                        reason = fallbackReason(candidate, intent),
                        relevance = fallbackRelevance(candidate, intent),
                        matchedQuery = candidate.sourceQuery,
                    )
                }
                return@withContext AiVideoSearchResult(
                    intent = intent,
                    videos = ordered,
                    usedAiRerank = true,
                    warning = warning,
                )
            } else {
                warning = listOf(warning, "AI 重排未返回有效结果，已按真实标题/简介匹配排序。")
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            }
        } else if (allowAi && !settings.aiDataConsent) {
            warning = listOf(warning, "未开启 AI 数据发送授权，未进行 AI 重排。")
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }
        val sorted = candidates.sortedWith(
            compareByDescending<BiliVideoCandidate> { fallbackRelevance(it, intent) }
                .thenByDescending { it.playCount }
        ).map { candidate ->
            AiSearchVideoResult(
                candidate = candidate,
                reason = fallbackReason(candidate, intent),
                relevance = fallbackRelevance(candidate, intent),
                matchedQuery = candidate.sourceQuery,
            )
        }
        AiVideoSearchResult(
            intent = intent,
            videos = sorted,
            usedAiRerank = usedAiRerank,
            warning = warning,
        )
    }

    suspend fun searchLocal(
        query: String,
        allowAi: Boolean = true,
        type: com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType? = null,
        tag: String? = null,
    ): AiLocalSearchResult = withContext(Dispatchers.Default) {
        val intent = parseIntent(query, allowAi)
        val hits = knowledgeRepository.searchScored(
            query = query,
            expandedTerms = intent.allTerms,
            type = type,
            tag = tag,
            limit = 50,
        )
        AiLocalSearchResult(
            intent = intent,
            hits = hits,
            warning = if (hits.isEmpty()) {
                "本地知识库中没有匹配记录。AI 不会凭空生成不存在的知识条目。"
            } else {
                intent.warning
            },
        )
    }

    suspend fun searchMixed(
        query: String,
        allowAi: Boolean = true,
    ): AiMixedSearchResult = withContext(Dispatchers.Default) {
        val intent = parseIntent(query, allowAi)
        val local = runCatching {
            knowledgeRepository.searchScored(
                query = query,
                expandedTerms = intent.allTerms,
                limit = 30,
            )
        }.getOrDefault(emptyList())
        val bili = runCatching { searchBili(query, allowAi) }
            .getOrElse {
                AiVideoSearchResult(
                    intent = intent,
                    warning = "B 站搜索失败：${it.message ?: "未知错误"}",
                )
            }
        AiMixedSearchResult(
            intent = intent.copy(warning = ""),
            videos = bili.videos,
            localHits = local,
            warning = listOf(intent.warning, bili.warning)
                .filter { it.isNotBlank() }
                .joinToString(" "),
            usedAiRerank = bili.usedAiRerank,
        )
    }

    suspend fun recordQuery(query: String, mode: AiSearchMode) {
        knowledgeRepository.recordSearchQuery(query, mode.name)
    }

    suspend fun recentQueries(): List<String> = knowledgeRepository.getRecentSearchQueries()

    private suspend fun rerankCandidates(
        query: String,
        intent: AiSearchIntent,
        candidates: List<BiliVideoCandidate>,
    ): List<RerankItem> {
        val prompt = buildString {
            appendLine("用户需求：$query")
            appendLine("意图摘要：${intent.summary}")
            appendLine("关键词：${intent.keywords.joinToString("、")}")
            appendLine("同义词：${intent.synonyms.joinToString("、")}")
            appendLine("相关概念：${intent.relatedConcepts.joinToString("、")}")
            appendLine("难度偏好：${intent.difficulty.ifBlank { "不限" }}")
            appendLine()
            appendLine("以下是 B 站真实搜索 API 返回的候选视频（不得修改、添加或编造视频）：")
            candidates.take(30).forEach { candidate ->
                appendLine(
                    "- id=${candidate.id} | 标题=${candidate.title} | UP主=${candidate.author} | " +
                        "时长=${candidate.duration} | 播放=${candidate.playCount} | 弹幕=${candidate.danmakuCount} | " +
                        "简介=${candidate.description.take(180)}"
                )
            }
            appendLine()
            appendLine("请按与用户需求的相关性重排，并给出基于真实标题/简介的简短理由。")
            appendLine("输出 JSON 数组：[{\"id\":\"候选 id\",\"relevance\":0-100,\"reason\":\"为什么相关，不得编造指标\"}]")
            appendLine("只使用上面出现的 id；不要输出不存在的视频。")
        }
        val response = aiRepository.complete(
            feature = AiFeature.SEARCH,
            messages = listOf(
                AiMessage(
                    AiRole.SYSTEM,
                    "你是 B 站视频搜索结果重排助手。只能对给定的真实候选 ID 排序和解释，" +
                        "不得生成新视频、标题、播放量或任何虚构指标。只输出 JSON 数组。",
                ),
                AiMessage(AiRole.USER, prompt),
            ),
            sessionId = aiRepository.newSessionId("ses_bloc_rank"),
            temperature = 0.2,
            maxTokens = 1600,
        )
        return parseRerankJson(response.content)
    }

    private fun parseIntentJson(raw: String): AiSearchIntent? {
        val obj = parseObjectOrNull(raw) ?: return null
        fun strings(key: String): List<String> =
            (obj[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
                ?.filter { it.isNotBlank() }
                .orEmpty()
                .distinct()
                .take(10)
        val summary = obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty().take(500)
        val keywords = strings("keywords")
        val queries = strings("searchQueries")
        if (summary.isBlank() && keywords.isEmpty() && queries.isEmpty()) return null
        return AiSearchIntent(
            summary = summary,
            keywords = keywords,
            synonyms = strings("synonyms"),
            relatedConcepts = strings("relatedConcepts"),
            searchQueries = queries,
            contentTypes = strings("contentTypes"),
            difficulty = obj["difficulty"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            localTerms = strings("localTerms"),
        )
    }

    private fun parseRerankJson(raw: String): List<RerankItem> {
        val text = extractJson(raw)
        val array = runCatching {
            when (val parsed = Json.parseToJsonElement(text)) {
                is JsonArray -> parsed
                is JsonObject -> parsed["results"]?.jsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
        }.getOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            RerankItem(
                id = id,
                relevance = obj["relevance"]?.jsonPrimitive?.intOrNull ?: 50,
                reason = obj["reason"]?.jsonPrimitive?.contentOrNull.orEmpty().take(300),
            )
        }.distinctBy { it.id }
    }

    private fun fallbackIntent(query: String, warning: String): AiSearchIntent {
        val tokens = KnowledgeSearchEngine.tokenize(query)
            .filter { it.length >= 2 }
            .distinct()
        val keywords = tokens.take(6).ifEmpty { listOf(query.take(40)) }
        return AiSearchIntent(
            summary = query,
            keywords = keywords,
            searchQueries = listOf(query.trim()).filter { it.isNotBlank() },
            localTerms = keywords,
            usedAi = false,
            warning = warning,
        )
    }

    private fun fallbackRelevance(candidate: BiliVideoCandidate, intent: AiSearchIntent): Int {
        val text = (candidate.title + " " + candidate.author + " " + candidate.description).lowercase()
        val terms = intent.allTerms.ifEmpty { intent.keywords }
        var score = 0
        terms.forEach { term ->
            val lower = term.lowercase()
            if (lower.isNotBlank() && lower in text) score += 18
        }
        val query = intent.summary.trim().lowercase()
        if (query.isNotBlank() && query in candidate.title.lowercase()) score += 10
        if (score == 0) score = 30
        return score.coerceIn(1, 99)
    }

    private fun fallbackReason(candidate: BiliVideoCandidate, intent: AiSearchIntent): String {
        val hit = intent.allTerms.firstOrNull {
            it.isNotBlank() && it.lowercase() in
                (candidate.title + " " + candidate.description).lowercase()
        }
        return if (hit != null) {
            "真实 B 站搜索结果，标题/简介包含「$hit」；相关度按关键词匹配排序。"
        } else {
            "真实 B 站搜索结果；AI 未参与排序，展示接口原始候选。"
        }
    }

    private fun parseObjectOrNull(raw: String): JsonObject? {
        val text = extractJson(raw)
        return runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
    }

    private fun extractJson(raw: String): String {
        val start = raw.indexOfFirst { it == '[' || it == '{' }
        val end = maxOf(raw.lastIndexOf(']'), raw.lastIndexOf('}'))
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
    }

    private data class RerankItem(
        val id: String,
        val relevance: Int,
        val reason: String,
    )
}
