package com.a10miaomiao.bilimiao.comm.ai

import com.a10miaomiao.bilimiao.comm.ai.analysis.AiActionRepository
import com.a10miaomiao.bilimiao.comm.ai.analysis.AiAnalysisEngine
import com.a10miaomiao.bilimiao.comm.ai.context.AiVideoDataSource
import com.a10miaomiao.bilimiao.comm.ai.core.AiRepository
import com.a10miaomiao.bilimiao.comm.ai.core.AiSessionManager
import com.a10miaomiao.bilimiao.comm.ai.discovery.AiRecommendationRepository
import com.a10miaomiao.bilimiao.comm.ai.discovery.AiSearchRepository
import com.a10miaomiao.bilimiao.comm.ai.discovery.BiliSearchClient
import com.a10miaomiao.bilimiao.comm.ai.knowledge.AiKnowledgeService
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeRepository
import com.a10miaomiao.bilimiao.comm.ai.settings.AiSettingsRepository
import com.a10miaomiao.bilimiao.comm.db.createAiDatabase

/**
 * AI 业务聚合入口。
 *
 * 在 app / desktop-app 的 DI 容器中注册一次，页面 ViewModel 通过 Kodein 获取，
 * 避免每个模块各自创建数据库、HTTP 客户端或设置仓库。
 */
class AiServices {
    private val database by lazy { createAiDatabase() }

    val settingsRepository: AiSettingsRepository by lazy { AiSettingsRepository() }

    private val sessionManager: AiSessionManager by lazy { AiSessionManager() }

    val repository: AiRepository by lazy {
        AiRepository(
            settingsRepository = settingsRepository,
            sessionManager = sessionManager,
        )
    }

    val actionRepository: AiActionRepository by lazy {
        AiActionRepository(database)
    }

    val knowledgeRepository: KnowledgeRepository by lazy {
        KnowledgeRepository(database)
    }

    val knowledgeService: AiKnowledgeService by lazy {
        AiKnowledgeService(repository)
    }

    val analysisDataSource: AiVideoDataSource by lazy { AiVideoDataSource() }

    val analysisEngine: AiAnalysisEngine by lazy {
        AiAnalysisEngine(repository, database)
    }

    val searchRepository: AiSearchRepository by lazy {
        AiSearchRepository(
            aiRepository = repository,
            knowledgeRepository = knowledgeRepository,
            biliSearchClient = BiliSearchClient(),
        )
    }

    val recommendationRepository: AiRecommendationRepository by lazy {
        AiRecommendationRepository(
            aiRepository = repository,
            knowledgeRepository = knowledgeRepository,
            db = database,
            biliSearchClient = BiliSearchClient(),
        )
    }

    fun newSession(prefix: String = "ses_bloc"): String = repository.newSessionId(prefix)
}
