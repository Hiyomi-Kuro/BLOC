package com.a10miaomiao.bilimiao.comm.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.a10miaomiao.bilimiao.comm.db.dao.AiActionDao
import com.a10miaomiao.bilimiao.comm.db.dao.AiAnalysisDao
import com.a10miaomiao.bilimiao.comm.db.dao.AiConversationDao
import com.a10miaomiao.bilimiao.comm.db.dao.AiFeedbackDao
import com.a10miaomiao.bilimiao.comm.db.dao.AiKnowledgeDao
import com.a10miaomiao.bilimiao.comm.db.dao.AiMetaDao
import com.a10miaomiao.bilimiao.comm.db.dao.AiRelationDao
import com.a10miaomiao.bilimiao.comm.db.dao.AiReviewCardDao
import com.a10miaomiao.bilimiao.comm.db.dao.AiSearchQueryDao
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

/**
 * AI 分析、知识库、推荐反馈共用的本地数据库。
 *
 * 沿用项目现有 Room + KSP + expect/actual 创建方式，不引入第二套持久化框架。
 * 版本 1 为初始结构；后续字段变更必须新增 Migration，不允许用破坏性迁移
 * 清空用户知识库。
 */
@Database(
    entities = [
        AiActionEntity::class,
        AiMetaEntity::class,
        KnowledgeItemEntity::class,
        AiAnalysisCacheEntity::class,
        AiConversationEntity::class,
        AiConversationMessageEntity::class,
        KnowledgeRelationEntity::class,
        ReviewCardEntity::class,
        RecommendationFeedbackEntity::class,
        AiSearchQueryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(AiConverters::class)
abstract class AiDatabase : RoomDatabase() {
    abstract fun metaDao(): AiMetaDao
    abstract fun actionDao(): AiActionDao
    abstract fun knowledgeDao(): AiKnowledgeDao
    abstract fun analysisDao(): AiAnalysisDao
    abstract fun conversationDao(): AiConversationDao
    abstract fun relationDao(): AiRelationDao
    abstract fun reviewCardDao(): AiReviewCardDao
    abstract fun feedbackDao(): AiFeedbackDao
    abstract fun searchQueryDao(): AiSearchQueryDao
}

expect fun createAiDatabase(): AiDatabase
