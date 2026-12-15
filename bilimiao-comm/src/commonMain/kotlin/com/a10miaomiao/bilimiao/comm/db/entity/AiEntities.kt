package com.a10miaomiao.bilimiao.comm.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "ai_actions")
data class AiActionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val prompt: String,
    val sourceScope: String,
    val sortOrder: Int = 0,
    val isBuiltin: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
@Entity(tableName = "ai_meta")
data class AiMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Serializable
@Entity(
    tableName = "ai_knowledge_items",
    indices = [
        Index("type"),
        Index("sourceVideoId"),
        Index("updatedAt"),
    ]
)
data class KnowledgeItemEntity(
    @PrimaryKey val id: String,
    val type: String,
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
)

@Serializable
@Entity(
    tableName = "ai_analysis_cache",
    indices = [Index("videoId"), Index("updatedAt")],
)
data class AiAnalysisCacheEntity(
    @PrimaryKey val id: String,
    val videoId: String,
    val actionId: String,
    val actionName: String,
    val scope: String,
    val modelId: String,
    val promptSnapshot: String,
    val result: String,
    val dataHash: String,
    val sourceSummary: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
@Entity(tableName = "ai_conversations", indices = [Index("videoId")])
data class AiConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val videoId: String? = null,
    val actionId: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
@Entity(tableName = "ai_conversation_messages", indices = [Index("conversationId")])
data class AiConversationMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: String,
    val role: String,
    val content: String,
    val createdAt: Long = 0,
)

@Serializable
@Entity(
    tableName = "ai_knowledge_relations",
    indices = [Index("fromItemId"), Index("toItemId")],
)
data class KnowledgeRelationEntity(
    @PrimaryKey val id: String,
    val fromItemId: String,
    val toItemId: String,
    val relationType: String,
    val reason: String,
    val confirmed: Boolean = false,
    val createdAt: Long = 0,
)

@Serializable
@Entity(
    tableName = "ai_review_cards",
    indices = [Index("dueAt"), Index("knowledgeItemId")],
)
data class ReviewCardEntity(
    @PrimaryKey val id: String,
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

@Serializable
@Entity(tableName = "ai_recommendation_feedback")
data class RecommendationFeedbackEntity(
    @PrimaryKey val videoId: String,
    val bvid: String? = null,
    val title: String,
    val cover: String = "",
    val author: String = "",
    val topic: String = "",
    val feedback: String,
    val reason: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
@Entity(tableName = "ai_search_queries")
data class AiSearchQueryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val mode: String,
    val createdAt: Long,
)
