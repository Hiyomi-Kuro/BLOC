package com.a10miaomiao.bilimiao.comm.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.a10miaomiao.bilimiao.comm.db.entity.AiActionEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiAnalysisCacheEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiConversationEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiConversationMessageEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiMetaEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiSearchQueryEntity
import com.a10miaomiao.bilimiao.comm.db.entity.KnowledgeItemEntity
import com.a10miaomiao.bilimiao.comm.db.entity.KnowledgeRelationEntity
import com.a10miaomiao.bilimiao.comm.db.entity.RecommendationFeedbackEntity
import com.a10miaomiao.bilimiao.comm.db.entity.ReviewCardEntity

@Dao
interface AiMetaDao {
    @Query("SELECT value FROM ai_meta WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: AiMetaEntity)
}

@Dao
interface AiActionDao {
    @Query("SELECT * FROM ai_actions ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAll(): List<AiActionEntity>

    @Query("SELECT * FROM ai_actions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AiActionEntity?

    @Query("SELECT * FROM ai_actions WHERE name = :name AND id != :excludeId LIMIT 1")
    suspend fun findByName(name: String, excludeId: String = ""): AiActionEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM ai_actions")
    suspend fun maxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AiActionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AiActionEntity>)

    @Query("DELETE FROM ai_actions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM ai_actions")
    suspend fun deleteAll()
}

@Dao
interface AiKnowledgeDao {
    @Query("SELECT * FROM ai_knowledge_items ORDER BY updatedAt DESC")
    suspend fun getAll(): List<KnowledgeItemEntity>

    @Query("SELECT * FROM ai_knowledge_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): KnowledgeItemEntity?

    @Query("SELECT * FROM ai_knowledge_items WHERE type = :type ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getByType(type: String, limit: Int = 500): List<KnowledgeItemEntity>

    @Query(
        """
        SELECT * FROM ai_knowledge_items
        WHERE (:type = '' OR type = :type)
          AND (:videoId = '' OR sourceVideoId = :videoId)
          AND (:tag = '' OR tags LIKE '%' || :tag || '%')
          AND (
            :query = ''
            OR title LIKE '%' || :query || '%'
            OR content LIKE '%' || :query || '%'
            OR summary LIKE '%' || :query || '%'
            OR tags LIKE '%' || :query || '%'
            OR sourceVideoTitle LIKE '%' || :query || '%'
          )
        ORDER BY updatedAt DESC
        LIMIT :limit
        """
    )
    suspend fun search(
        type: String,
        videoId: String,
        tag: String,
        query: String,
        limit: Int = 300,
    ): List<KnowledgeItemEntity>

    @Query(
        """
        SELECT * FROM ai_knowledge_items
        WHERE type = 'VIDEO' AND sourceVideoId = :videoId
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun getVideoRecord(videoId: String): KnowledgeItemEntity?

    @Query("SELECT * FROM ai_knowledge_items WHERE sourceVideoId = :videoId ORDER BY updatedAt DESC")
    suspend fun getByVideo(videoId: String): List<KnowledgeItemEntity>

    @Query("SELECT * FROM ai_knowledge_items ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<KnowledgeItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: KnowledgeItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<KnowledgeItemEntity>)

    @Query("DELETE FROM ai_knowledge_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM ai_knowledge_items")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM ai_knowledge_items")
    suspend fun count(): Int
}

@Dao
interface AiAnalysisDao {
    @Query("SELECT * FROM ai_analysis_cache WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AiAnalysisCacheEntity?

    @Query("SELECT * FROM ai_analysis_cache WHERE videoId = :videoId ORDER BY updatedAt DESC")
    suspend fun getByVideo(videoId: String): List<AiAnalysisCacheEntity>

    @Query("SELECT * FROM ai_analysis_cache WHERE videoId = :videoId AND actionId = :actionId AND scope = :scope LIMIT 1")
    suspend fun get(videoId: String, actionId: String, scope: String): AiAnalysisCacheEntity?

    @Query("SELECT * FROM ai_analysis_cache ORDER BY updatedAt DESC")
    suspend fun getAll(): List<AiAnalysisCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AiAnalysisCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AiAnalysisCacheEntity>)

    @Query("DELETE FROM ai_analysis_cache WHERE videoId = :videoId")
    suspend fun deleteByVideo(videoId: String)

    @Query("DELETE FROM ai_analysis_cache")
    suspend fun deleteAll()
}

@Dao
interface AiConversationDao {
    @Query("SELECT * FROM ai_conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AiConversationEntity?

    @Query("SELECT * FROM ai_conversations WHERE videoId = :videoId ORDER BY updatedAt DESC")
    suspend fun getByVideo(videoId: String): List<AiConversationEntity>

    @Query("SELECT * FROM ai_conversations ORDER BY updatedAt DESC")
    suspend fun getAll(): List<AiConversationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(entity: AiConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(entities: List<AiConversationMessageEntity>)

    @Query("SELECT * FROM ai_conversation_messages WHERE conversationId = :conversationId ORDER BY id ASC")
    suspend fun getMessages(conversationId: String): List<AiConversationMessageEntity>

    @Query("DELETE FROM ai_conversation_messages WHERE conversationId = :conversationId")
    suspend fun deleteMessages(conversationId: String)

    @Query("DELETE FROM ai_conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("DELETE FROM ai_conversation_messages")
    suspend fun deleteAllMessages()

    @Query("DELETE FROM ai_conversations")
    suspend fun deleteAllConversations()
}

@Dao
interface AiRelationDao {
    @Query(
        """
        SELECT * FROM ai_knowledge_relations
        WHERE fromItemId = :itemId OR toItemId = :itemId
        ORDER BY confirmed DESC, createdAt DESC
        """
    )
    suspend fun getForItem(itemId: String): List<KnowledgeRelationEntity>

    @Query("SELECT * FROM ai_knowledge_relations ORDER BY createdAt DESC")
    suspend fun getAll(): List<KnowledgeRelationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: KnowledgeRelationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<KnowledgeRelationEntity>)

    @Query("DELETE FROM ai_knowledge_relations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM ai_knowledge_relations WHERE fromItemId = :itemId OR toItemId = :itemId")
    suspend fun deleteForItem(itemId: String)

    @Query("DELETE FROM ai_knowledge_relations")
    suspend fun deleteAll()
}

@Dao
interface AiReviewCardDao {
    @Query("SELECT * FROM ai_review_cards ORDER BY dueAt ASC, createdAt DESC")
    suspend fun getAll(): List<ReviewCardEntity>

    @Query("SELECT * FROM ai_review_cards WHERE dueAt <= :now ORDER BY dueAt ASC LIMIT :limit")
    suspend fun getDue(now: Long, limit: Int = 100): List<ReviewCardEntity>

    @Query("SELECT * FROM ai_review_cards WHERE knowledgeItemId = :itemId")
    suspend fun getForItem(itemId: String): List<ReviewCardEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReviewCardEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ReviewCardEntity>)

    @Query("DELETE FROM ai_review_cards WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM ai_review_cards WHERE knowledgeItemId = :itemId")
    suspend fun deleteForItem(itemId: String)

    @Query("DELETE FROM ai_review_cards")
    suspend fun deleteAll()
}

@Dao
interface AiFeedbackDao {
    @Query("SELECT * FROM ai_recommendation_feedback ORDER BY updatedAt DESC")
    suspend fun getAll(): List<RecommendationFeedbackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RecommendationFeedbackEntity)

    @Query("DELETE FROM ai_recommendation_feedback WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM ai_recommendation_feedback")
    suspend fun deleteAll()
}

@Dao
interface AiSearchQueryDao {
    @Query("SELECT * FROM ai_search_queries ORDER BY id DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 30): List<AiSearchQueryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AiSearchQueryEntity)

    @Query("DELETE FROM ai_search_queries")
    suspend fun deleteAll()
}
