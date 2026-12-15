package com.a10miaomiao.bilimiao.comm.ai.core

import kotlinx.coroutines.flow.Flow

/**
 * 可替换的 AI Provider 统一接口。
 *
 * 三个业务模块只能通过 [AiRepository] 调用，不允许各自实现 HTTP 请求。
 */
interface AiProvider {
    val type: AiProviderType

    suspend fun generate(request: AiRequest): AiResponse

    fun generateStream(request: AiRequest): Flow<AiStreamEvent>

    suspend fun getModels(): List<AiModel>

    /** OpenCode Go 支持查询额度；兼容服务默认不支持，返回 null。 */
    suspend fun getUsage(): AiUsageSnapshot? = null

    suspend fun testConnection(modelId: String? = null): AiConnectionTest
}
