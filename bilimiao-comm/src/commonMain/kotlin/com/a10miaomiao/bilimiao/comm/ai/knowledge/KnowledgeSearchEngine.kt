package com.a10miaomiao.bilimiao.comm.ai.knowledge

import kotlin.math.roundToInt

/**
 * 本地全文检索评分。
 *
 * 第一阶段不部署向量数据库：使用标题/标签/正文/来源视频的词法匹配 + AI 查询扩展词。
 * 所有命中都来自真实本地记录，模型不能生成不存在的条目。
 */
object KnowledgeSearchEngine {
    private val splitRegex = Regex("[\\s,，。.;；:：!！?？、/|()（）\\[\\]【】\"'“”‘’]+")
    private val chineseRunRegex = Regex("[\\u4e00-\\u9fff]+")

    fun tokenize(text: String): List<String> {
        val lower = text.lowercase()
        val tokens = linkedSetOf<String>()
        splitRegex.split(lower).forEach { part ->
            val trimmed = part.trim()
            if (trimmed.length >= 2) tokens += trimmed
            // 中文没有空格：补充二字/三字片段，保证「肠道菌群」能命中「肠道菌群与炎症」。
            chineseRunRegex.findAll(trimmed).forEach { match ->
                val run = match.value
                if (run.length in 2..12) {
                    tokens += run
                    if (run.length >= 4) {
                        for (i in 0..run.length - 2) tokens += run.substring(i, i + 2)
                    }
                }
            }
        }
        return tokens.toList()
    }

    fun search(
        items: List<KnowledgeItem>,
        query: String,
        expandedTerms: List<String> = emptyList(),
        type: KnowledgeType? = null,
        videoId: String? = null,
        tag: String? = null,
        fromTime: Long? = null,
        toTime: Long? = null,
        limit: Int = 50,
    ): List<KnowledgeSearchHit> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank() && expandedTerms.isEmpty() &&
            type == null && videoId == null && tag == null && fromTime == null && toTime == null
        ) {
            return emptyList()
        }
        val queryTokens = (tokenize(trimmedQuery) + expandedTerms.flatMap { tokenize(it) })
            .distinct()
            .filter { it.isNotBlank() }
        val hits = items.asSequence()
            .filter { item -> type == null || item.type == type }
            .filter { item -> videoId.isNullOrBlank() || item.sourceVideoId == videoId }
            .filter { item -> tag.isNullOrBlank() || item.tags.any { it.equals(tag, ignoreCase = true) } }
            .filter { item -> fromTime == null || item.updatedAt >= fromTime }
            .filter { item -> toTime == null || item.updatedAt <= toTime }
            .mapNotNull { item ->
                val title = item.title.lowercase()
                val content = item.content.lowercase()
                val summary = item.summary.lowercase()
                val tags = item.tags.joinToString(" ").lowercase()
                val sourceTitle = item.sourceVideoTitle.orEmpty().lowercase()
                var score = 0.0
                val matched = mutableListOf<String>()
                if (trimmedQuery.isNotBlank()) {
                    if (title.contains(trimmedQuery.lowercase())) score += 14.0
                    if (tags.contains(trimmedQuery.lowercase())) score += 10.0
                    if (content.contains(trimmedQuery.lowercase())) score += 5.0
                }
                queryTokens.forEach { token ->
                    var tokenScore = 0.0
                    if (title.contains(token)) tokenScore += 6.0
                    if (tags.contains(token)) tokenScore += 5.0
                    if (summary.contains(token)) tokenScore += 2.0
                    if (sourceTitle.contains(token)) tokenScore += 3.0
                    if (content.contains(token)) tokenScore += 1.5
                    if (tokenScore > 0) matched += token
                    score += tokenScore
                }
                if (score <= 0.0) return@mapNotNull null
                score += when (item.type) {
                    KnowledgeType.NOTE -> 0.8
                    KnowledgeType.KNOWLEDGE_POINT -> 0.5
                    else -> 0.0
                }
                // 收藏时间较新的内容略微加权，但不覆盖相关性。
                val recencyBoost = ((item.updatedAt / 86_400_000L) % 30).toDouble() / 100.0
                KnowledgeSearchHit(
                    item = item,
                    score = score + recencyBoost,
                    snippet = buildSnippet(item, matched.ifEmpty { queryTokens }, trimmedQuery),
                    matchedTerms = matched.distinct(),
                )
            }
            .sortedWith(
                compareByDescending<KnowledgeSearchHit> { it.score }
                    .thenByDescending { it.item.updatedAt }
            )
            .take(limit)
            .toList()
        return hits
    }

    fun buildSnippet(item: KnowledgeItem, terms: List<String>, rawQuery: String): String {
        val source = item.content.ifBlank { item.summary }
        if (source.isBlank()) return ""
        val lower = source.lowercase()
        val index = terms.asSequence()
            .map { lower.indexOf(it) }
            .filter { it >= 0 }
            .minOrNull()
            ?: rawQuery.takeIf { it.isNotBlank() }?.let { lower.indexOf(it.lowercase()) }?.takeIf { it >= 0 }
            ?: 0
        val start = (index - 50).coerceAtLeast(0)
        val end = (start + 180).coerceAtMost(source.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < source.length) "…" else ""
        return (prefix + source.substring(start, end).replace(Regex("\\s+"), " ") + suffix).trim()
    }
}

/**
 * 简化版 SM-2 调度。第一阶段仅本地记录，避免引入庞大的复习算法依赖。
 */
object ReviewScheduler {
    fun schedule(card: ReviewCard, grade: Int, now: Long): ReviewCard {
        val normalizedGrade = grade.coerceIn(0, 3)
        var ease = card.ease
        var interval = card.intervalDays
        val dueAt: Long
        when (normalizedGrade) {
            0 -> {
                // Again：10 分钟后重来
                ease = (ease - 0.2).coerceAtLeast(1.3)
                interval = 0
                dueAt = now + 10 * 60 * 1000L
            }
            1 -> {
                ease = (ease - 0.15).coerceAtLeast(1.3)
                interval = if (interval <= 0) 1 else interval
                dueAt = now + interval * 86_400_000L
            }
            2 -> {
                interval = if (interval <= 0) 1 else (interval * ease).roundToInt().coerceAtLeast(1)
                dueAt = now + interval * 86_400_000L
            }
            else -> {
                ease = (ease + 0.15).coerceAtMost(3.2)
                interval = if (interval <= 0) 4 else (interval * ease * 1.3).roundToInt().coerceAtLeast(2)
                dueAt = now + interval * 86_400_000L
            }
        }
        return card.copy(
            state = if (normalizedGrade == 0) 1 else 2,
            ease = ease,
            intervalDays = interval,
            dueAt = dueAt,
            reviewCount = card.reviewCount + 1,
            lastReviewedAt = now,
            updatedAt = now,
        )
    }
}
