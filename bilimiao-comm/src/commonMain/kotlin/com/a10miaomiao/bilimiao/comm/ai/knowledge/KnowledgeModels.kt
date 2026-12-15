package com.a10miaomiao.bilimiao.comm.ai.knowledge

import com.a10miaomiao.bilimiao.comm.db.entity.KnowledgeItemEntity
import com.a10miaomiao.bilimiao.comm.db.entity.KnowledgeRelationEntity
import com.a10miaomiao.bilimiao.comm.db.entity.ReviewCardEntity
import kotlinx.serialization.Serializable

@Serializable
enum class KnowledgeType(val label: String) {
    VIDEO("视频记录"),
    VIDEO_SUMMARY("AI 视频总结"),
    KNOWLEDGE_POINT("知识点"),
    NOTE("个人笔记"),
    COMMENT_ANALYSIS("评论分析"),
    DANMAKU_ANALYSIS("弹幕分析"),
    AI_CONVERSATION("AI 对话记录"),
    REVIEW_CARD("复习卡片");

    companion object {
        fun fromName(name: String?): KnowledgeType =
            entries.firstOrNull { it.name == name } ?: NOTE

        fun fromLabelOrName(value: String?): KnowledgeType? {
            if (value.isNullOrBlank()) return null
            return entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) || it.label == value
            }
        }
    }
}

data class KnowledgeItem(
    val id: String,
    val type: KnowledgeType,
    val title: String,
    val content: String,
    val summary: String = "",
    val sourceVideoId: String? = null,
    val sourceBvid: String? = null,
    val sourceVideoTitle: String? = null,
    val sourceUrl: String? = null,
    val sourceCover: String? = null,
    val sourceAuthor: String? = null,
    val timestampMs: Long? = null,
    val tags: List<String> = emptyList(),
    val metadataJson: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val displaySummary: String
        get() = summary.ifBlank {
            content.replace(Regex("[#*`>\\-\\[\\]()]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(160)
        }
}

fun KnowledgeItemEntity.toDomain(): KnowledgeItem = KnowledgeItem(
    id = id,
    type = KnowledgeType.fromName(type),
    title = title,
    content = content,
    summary = summary,
    sourceVideoId = sourceVideoId,
    sourceBvid = sourceBvid,
    sourceVideoTitle = sourceVideoTitle,
    sourceUrl = sourceUrl,
    sourceCover = sourceCover,
    sourceAuthor = sourceAuthor,
    timestampMs = timestampMs,
    tags = tags,
    metadataJson = metadataJson,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun KnowledgeItem.toEntity(): KnowledgeItemEntity = KnowledgeItemEntity(
    id = id,
    type = type.name,
    title = title,
    content = content,
    summary = summary,
    sourceVideoId = sourceVideoId,
    sourceBvid = sourceBvid,
    sourceVideoTitle = sourceVideoTitle,
    sourceUrl = sourceUrl,
    sourceCover = sourceCover,
    sourceAuthor = sourceAuthor,
    timestampMs = timestampMs,
    tags = tags,
    metadataJson = metadataJson,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

data class VideoKnowledgeInput(
    val videoId: String,
    val bvid: String = "",
    val title: String,
    val description: String = "",
    val author: String = "",
    val cover: String = "",
    val url: String = "",
    val progressMs: Long = 0,
    val durationMs: Long = 0,
    val personalNote: String = "",
)

@Serializable
enum class RelationType(val label: String, val description: String) {
    RELATED_TOPIC("相关主题", "讨论相近主题"),
    SAME_CONCEPT("相同知识点", "包含相同概念或知识点"),
    SUPPLEMENT("补充知识", "为对方提供补充信息"),
    DIFFERENT_VIEW("不同观点", "对同一问题给出不同视角"),
    CONTRADICTION("潜在矛盾", "存在可能矛盾或需要核实的说法");

    companion object {
        fun fromAny(value: String?): RelationType =
            entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) || it.label == value
            } ?: RELATED_TOPIC
    }
}

data class KnowledgeRelation(
    val id: String,
    val fromItemId: String,
    val toItemId: String,
    val relationType: RelationType,
    val reason: String,
    val confirmed: Boolean,
    val createdAt: Long,
    val otherItemTitle: String = "",
) {
    companion object {
        fun fromEntity(entity: KnowledgeRelationEntity): KnowledgeRelation = KnowledgeRelation(
            id = entity.id,
            fromItemId = entity.fromItemId,
            toItemId = entity.toItemId,
            relationType = RelationType.fromAny(entity.relationType),
            reason = entity.reason,
            confirmed = entity.confirmed,
            createdAt = entity.createdAt,
        )
    }
}

data class RelationSuggestion(
    val toItemId: String,
    val toItemTitle: String,
    val relationType: RelationType,
    val reason: String,
    val score: Double = 0.0,
)

data class RelationSuggestionResult(
    val suggestions: List<RelationSuggestion> = emptyList(),
    val usedAi: Boolean = false,
    val warning: String = "",
)

data class ReviewCard(
    val id: String,
    val knowledgeItemId: String? = null,
    val question: String,
    val answer: String,
    val sourceVideoId: String? = null,
    val sourceVideoTitle: String? = null,
    val timestampMs: Long? = null,
    val tags: List<String> = emptyList(),
    val state: Int = 0,
    val ease: Double = 2.5,
    val intervalDays: Int = 0,
    val dueAt: Long = 0,
    val reviewCount: Int = 0,
    val lastReviewedAt: Long = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

fun ReviewCardEntity.toDomain(): ReviewCard = ReviewCard(
    id = id,
    knowledgeItemId = knowledgeItemId,
    question = question,
    answer = answer,
    sourceVideoId = sourceVideoId,
    sourceVideoTitle = sourceVideoTitle,
    timestampMs = timestampMs,
    tags = tags,
    state = state,
    ease = ease,
    intervalDays = intervalDays,
    dueAt = dueAt,
    reviewCount = reviewCount,
    lastReviewedAt = lastReviewedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun ReviewCard.toEntity(): ReviewCardEntity = ReviewCardEntity(
    id = id,
    knowledgeItemId = knowledgeItemId,
    question = question,
    answer = answer,
    sourceVideoId = sourceVideoId,
    sourceVideoTitle = sourceVideoTitle,
    timestampMs = timestampMs,
    tags = tags,
    state = state,
    ease = ease,
    intervalDays = intervalDays,
    dueAt = dueAt,
    reviewCount = reviewCount,
    lastReviewedAt = lastReviewedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

data class KnowledgeSearchHit(
    val item: KnowledgeItem,
    val score: Double,
    val snippet: String,
    val matchedTerms: List<String>,
)
