package com.a10miaomiao.bilimiao.comm.ai.core

import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlin.random.Random
import kotlin.time.Clock

/**
 * AI 会话与取消管理。
 *
 * - 会话 ID 会作为 OpenCode Go 的 `x-opencode-session` 头，保持请求路由与缓存稳定。
 * - 同一会话最多一个活跃流；新请求会取消旧请求，避免旧视频结果写入新视频页面。
 * - 会话历史留在内存中，持久化对话由知识库/分析仓库负责。
 */
class AiSessionManager {
    private val sessions = mutableMapOf<String, MutableList<AiMessage>>()
    private val activeJobs = mutableMapOf<String, Job>()
    private val lock = Any()

    fun createSession(prefix: String = "ses_bloc"): String {
        val now = Clock.System.now().toEpochMilliseconds()
        val random = Random.nextLong().toULong().toString(16).padStart(16, '0')
        return "${prefix}_${now.toString(16)}_$random"
    }

    fun history(sessionId: String): List<AiMessage> = synchronized(lock) {
        sessions[sessionId]?.toList().orEmpty()
    }

    fun append(sessionId: String, message: AiMessage) = synchronized(lock) {
        sessions.getOrPut(sessionId) { mutableListOf() }.add(message)
    }

    fun setHistory(sessionId: String, messages: List<AiMessage>) = synchronized(lock) {
        sessions[sessionId] = messages.toMutableList()
    }

    fun clear(sessionId: String) = synchronized(lock) {
        sessions.remove(sessionId)
        activeJobs.remove(sessionId)?.cancel()
    }

    fun cancel(sessionId: String) {
        val job = synchronized(lock) {
            activeJobs.remove(sessionId)
        }
        job?.cancel()
    }

    fun cancelAll() {
        val jobs = synchronized(lock) {
            activeJobs.values.toList().also { activeJobs.clear() }
        }
        jobs.forEach { it.cancel() }
    }

    fun isActive(sessionId: String): Boolean = synchronized(lock) {
        activeJobs[sessionId]?.isActive == true
    }

    /**
     * 包装 Provider 的流：注册为当前会话的活跃任务，供 UI 的“取消”按钮取消。
     * 流结束（成功/失败/取消）后自动解除注册。
     */
    fun managedStream(
        provider: AiProvider,
        request: AiRequest,
    ): Flow<AiStreamEvent> = channelFlow {
        val sessionId = request.sessionId.ifBlank { createSession() }
        val currentJob = currentCoroutineContext()[Job]
        synchronized(lock) {
            activeJobs.remove(sessionId)?.takeIf { it !== currentJob }?.cancel()
            if (currentJob != null) {
                activeJobs[sessionId] = currentJob
            }
        }
        try {
            provider.generateStream(request.copy(sessionId = sessionId)).collect { event ->
                send(event)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            send(AiStreamEvent.Failed(AiException.fromThrowable(e)))
        } finally {
            synchronized(lock) {
                if (currentJob != null && activeJobs[sessionId] === currentJob) {
                    activeJobs.remove(sessionId)
                }
            }
        }
    }
}
