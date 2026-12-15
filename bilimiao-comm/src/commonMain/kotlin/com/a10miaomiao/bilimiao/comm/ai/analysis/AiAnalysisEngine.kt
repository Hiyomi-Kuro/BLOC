package com.a10miaomiao.bilimiao.comm.ai.analysis

import com.a10miaomiao.bilimiao.comm.ai.context.AiComment
import com.a10miaomiao.bilimiao.comm.ai.context.AiContextBuilder
import com.a10miaomiao.bilimiao.comm.ai.context.AiDanmaku
import com.a10miaomiao.bilimiao.comm.ai.context.AiPreparedSource
import com.a10miaomiao.bilimiao.comm.ai.context.AiPreprocessor
import com.a10miaomiao.bilimiao.comm.ai.context.AiVideoContext
import com.a10miaomiao.bilimiao.comm.ai.core.AiErrorKind
import com.a10miaomiao.bilimiao.comm.ai.core.AiException
import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiMessage
import com.a10miaomiao.bilimiao.comm.ai.core.AiRepository
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope
import com.a10miaomiao.bilimiao.comm.ai.core.AiStreamEvent
import com.a10miaomiao.bilimiao.comm.ai.prompt.PromptTemplateEngine
import com.a10miaomiao.bilimiao.comm.ai.prompt.PromptVariables
import com.a10miaomiao.bilimiao.comm.db.AiDatabase
import com.a10miaomiao.bilimiao.comm.db.entity.AiAnalysisCacheEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiConversationEntity
import com.a10miaomiao.bilimiao.comm.db.entity.AiConversationMessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlin.time.Clock

data class AiAnalysisResult(
    val videoId: String,
    val actionId: String,
    val actionName: String,
    val scope: AiSourceScope,
    val promptSnapshot: String,
    val modelId: String,
    val result: String,
    val sourceSummary: String,
    val dataHash: String,
    val createdAt: Long,
    val fromCache: Boolean = false,
    val validTimestampsMs: Set<Long> = emptySet(),
)

sealed class AiAnalysisEvent {
    data class Progress(val message: String) : AiAnalysisEvent()
    data class Delta(val text: String) : AiAnalysisEvent()
    data class Completed(val result: AiAnalysisResult) : AiAnalysisEvent()
    data class Failed(val error: AiException) : AiAnalysisEvent()
}

/**
 * 弹幕/评论 AI 分析引擎。
 *
 * - 统一预处理 + 上下文限制 + 超长数据分批摘要 + 二次综合分析。
 * - 结果按 (videoId, actionId, scope) 缓存；重新生成时覆盖。
 * - 所有模型调用都通过 AiRepository。
 */
class AiAnalysisEngine(
    private val repository: AiRepository,
    private val db: AiDatabase,
) {
    private val analysisDao = db.analysisDao()
    private val conversationDao = db.conversationDao()

    suspend fun getCached(
        videoId: String,
        actionId: String,
        scope: AiSourceScope,
    ): AiAnalysisResult? {
        val entity = analysisDao.get(videoId, actionId, scope.name) ?: return null
        return entity.toResult(fromCache = true)
    }

    fun analyze(
        video: AiVideoContext,
        action: AiActionButton,
        scope: AiSourceScope,
        comments: List<AiComment>,
        danmaku: List<AiDanmaku>,
        commentPages: Int,
        commentTotal: Int,
        force: Boolean,
        sessionId: String,
    ): Flow<AiAnalysisEvent> = flow {
        emit(AiAnalysisEvent.Progress("正在预处理数据…"))
        val prepared = AiPreprocessor.prepare(
            comments = comments,
            danmaku = danmaku,
            scope = scope,
            commentPages = commentPages,
            commentTotal = commentTotal,
        )
        if (scope.includesComments() && prepared.commentsFetched == 0 && !scope.includesDanmaku()) {
            emit(
                AiAnalysisEvent.Failed(
                    AiException(
                        AiErrorKind.INVALID_INPUT,
                        "当前没有可分析的评论数据。可能是评论为空、接口未返回或内容全部被过滤；可以尝试加载更多评论或切换为弹幕分析。",
                    )
                )
            )
            return@flow
        }
        if (scope.includesDanmaku() && prepared.danmakuParsed == 0 && !scope.includesComments()) {
            emit(
                AiAnalysisEvent.Failed(
                    AiException(
                        AiErrorKind.INVALID_INPUT,
                        "当前视频没有可解析的弹幕数据；可以切换为评论分析。",
                    )
                )
            )
            return@flow
        }
        if (prepared.commentsFetched == 0 && prepared.danmakuParsed == 0) {
            emit(
                AiAnalysisEvent.Failed(
                    AiException(
                        AiErrorKind.INVALID_INPUT,
                        "评论和弹幕数据都为空，无法进行 AI 分析。请先加载数据或切换数据源。",
                    )
                )
            )
            return@flow
        }

        val settings = repository.settingsSnapshot()
        val budget = settings.maxInputChars
        val rawContext = AiContextBuilder.build(video, prepared, 120000)
        val dataTooLong = rawContext.fullDataContext.length > budget

        // 先用未截断的上下文做变量校验，避免变量为空导致误判。
        val initialValues = rawContext.values
        val validation = PromptTemplateEngine.validate(action.prompt, initialValues, scope)
        if (!validation.isValid) {
            emit(
                AiAnalysisEvent.Failed(
                    AiException(
                        AiErrorKind.INVALID_INPUT,
                        validation.errors.joinToString("；"),
                    )
                )
            )
            return@flow
        }

        var finalContext = rawContext
        var sourceSummary = prepared.sourceSummary
        var finalValues = initialValues
        val dataHash = AiPreprocessor.dataHash(
            rawContext.dataHash,
            action.prompt,
            scope.name,
        )

        if (!force) {
            val cached = analysisDao.get(video.aid, action.id, scope.name)
            if (cached != null && cached.dataHash == dataHash && cached.promptSnapshot == action.prompt) {
                emit(
                    AiAnalysisEvent.Completed(
                        cached.toResult(fromCache = true).copy(
                            validTimestampsMs = prepared.validTimestampsMs,
                        )
                    )
                )
                return@flow
            }
        }

        if (dataTooLong) {
            emit(AiAnalysisEvent.Progress("数据较长，正在分批整理后综合…"))
            val chunked = try {
                buildChunkSummaries(video, action, scope, prepared, budget, sessionId)
            } catch (throwable: Throwable) {
                emit(AiAnalysisEvent.Failed(AiException.fromThrowable(throwable, "分批整理")))
                return@flow
            }
            if (chunked == null) {
                emit(
                    AiAnalysisEvent.Failed(
                        AiException(AiErrorKind.UNKNOWN, "分批整理失败，未生成最终分析结果")
                    )
                )
                return@flow
            }
            finalContext = chunked.context
            finalValues = chunked.values
            sourceSummary = chunked.sourceSummary
        }

        val render = PromptTemplateEngine.render(action.prompt, finalValues)
        val usesDataVariables = PromptVariables.COMMENTS in render.usedVariables ||
            PromptVariables.DANMAKU in render.usedVariables
        val userContent = buildString {
            append(render.text.trim())
            appendLine()
            appendLine()
            appendLine("---")
            if (usesDataVariables) {
                appendLine("数据来源与采集状态：")
                appendLine(sourceSummary)
            } else {
                appendLine("以下是真实数据来源与内容，请基于这些数据完成任务：")
                appendLine(finalContext.fullDataContext)
            }
        }
        val messages = listOf(
            AiMessage(role = AiRole.SYSTEM, content = ANALYSIS_SYSTEM_PROMPT),
            AiMessage(role = AiRole.USER, content = userContent),
        )

        val modelId = repository.settingsSnapshot().modelFor(AiFeature.ANALYSIS)
        val fullText = StringBuilder()
        var completed = false
        repository.stream(
            feature = AiFeature.ANALYSIS,
            messages = messages,
            sessionId = sessionId,
        ).collect { event ->
            when (event) {
                is AiStreamEvent.Started -> emit(AiAnalysisEvent.Progress("模型正在分析…"))
                is AiStreamEvent.Delta -> {
                    fullText.append(event.text)
                    emit(AiAnalysisEvent.Delta(event.text))
                }
                is AiStreamEvent.Completed -> {
                    completed = true
                    val finalText = event.fullText.ifBlank { fullText.toString() }
                    if (finalText.isBlank()) {
                        emit(
                            AiAnalysisEvent.Failed(
                                AiException(AiErrorKind.PARSE, "模型没有返回分析内容，请重试或更换模型。")
                            )
                        )
                        return@collect
                    }
                    val now = Clock.System.now().toEpochMilliseconds()
                    val result = AiAnalysisResult(
                        videoId = video.aid,
                        actionId = action.id,
                        actionName = action.name,
                        scope = scope,
                        promptSnapshot = action.prompt,
                        modelId = modelId,
                        result = finalText,
                        sourceSummary = sourceSummary,
                        dataHash = dataHash,
                        createdAt = now,
                        fromCache = false,
                        validTimestampsMs = prepared.validTimestampsMs,
                    )
                    saveCache(result)
                    saveConversation(video, action, scope, result, now)
                    emit(AiAnalysisEvent.Completed(result))
                }
                is AiStreamEvent.UsageEvent -> Unit
                is AiStreamEvent.Failed -> {
                    completed = true
                    emit(AiAnalysisEvent.Failed(event.error))
                }
            }
        }
        if (!completed && fullText.isNotEmpty()) {
            val now = Clock.System.now().toEpochMilliseconds()
            val result = AiAnalysisResult(
                videoId = video.aid,
                actionId = action.id,
                actionName = action.name,
                scope = scope,
                promptSnapshot = action.prompt,
                modelId = modelId,
                result = fullText.toString(),
                sourceSummary = sourceSummary,
                dataHash = dataHash,
                createdAt = now,
                fromCache = false,
                validTimestampsMs = prepared.validTimestampsMs,
            )
            saveCache(result)
            saveConversation(video, action, scope, result, now)
            emit(AiAnalysisEvent.Completed(result))
        }
    }.flowOn(Dispatchers.Default)

    private suspend fun buildChunkSummaries(
        video: AiVideoContext,
        action: AiActionButton,
        scope: AiSourceScope,
        prepared: AiPreparedSource,
        budget: Int,
        sessionId: String,
    ): ChunkedContext? {
        // 将评论和弹幕按预算切成若干块（最多 6 块），逐块生成事实摘要后再综合。
        val chunks = buildContextChunks(prepared, budget.coerceAtLeast(4000) * 2 / 3)
        if (chunks.isEmpty()) return null
        val limited = if (chunks.size > 6) chunks.take(6) else chunks
        val summaries = mutableListOf<String>()
        limited.forEachIndexed { index, chunk ->
            val messages = listOf(
                AiMessage(role = AiRole.SYSTEM, content = CHUNK_SYSTEM_PROMPT),
                AiMessage(
                    role = AiRole.USER,
                    content = buildString {
                        appendLine("视频：${video.title}")
                        appendLine("数据批次：${index + 1}/${limited.size}（${chunk.label}）")
                        appendLine("请只依据以下真实数据做事实型摘要，保留关键观点、争议、知识点和实际时间戳；")
                        appendLine("不要编造数据、数量或时间。")
                        appendLine()
                        appendLine(chunk.text)
                    },
                ),
            )
            val response = repository.complete(
                feature = AiFeature.ANALYSIS,
                messages = messages,
                sessionId = sessionId,
                temperature = 0.2,
                maxTokens = 1200,
            )
            if (response.content.isBlank()) {
                return null
            }
            summaries += "【批次 ${index + 1}（${chunk.label}）摘要】\n${response.content.trim()}"
        }
        // 若原始数据超过 6 块，剩余部分按时间/点赞抽样，明确告知模型。
        val truncatedNote = if (chunks.size > 6) {
            "\n（原始数据量很大，已按时间/点赞代表性抽取 ${limited.size} 批进行摘要，其余未发送给模型。）"
        } else {
            ""
        }
        val summaryText = summaries.joinToString("\n\n") + truncatedNote
        val summarySource = "${prepared.sourceSummary} 原始数据较长，已分 ${limited.size} 批摘要后综合。"
        val context = AiContextBuilder.build(
            video = video,
            source = prepared,
            maxChars = budget,
        ).copy(
            fullDataContext = buildString {
                appendLine("【视频信息】")
                appendLine(AiContextBuilder.buildVideoHeader(video))
                appendLine()
                appendLine("【数据来源】")
                appendLine(summarySource)
                appendLine()
                appendLine("【分批事实摘要】（由模型基于真实数据生成，时间戳/数量请以原始采集说明为准）")
                appendLine(summaryText)
            },
            sourceSummary = summarySource,
            commentBlock = summaryText,
            danmakuBlock = summaryText,
            values = mapOf(
                PromptVariables.VIDEO_TITLE to video.title,
                PromptVariables.VIDEO_DESCRIPTION to AiContextBuilder.stripSimpleHtml(video.description),
                PromptVariables.VIDEO_AUTHOR to video.author,
                PromptVariables.VIDEO_BVID to video.bvid,
                PromptVariables.VIDEO_URL to video.url,
                PromptVariables.COMMENTS to summaryText,
                PromptVariables.DANMAKU to summaryText,
                PromptVariables.VIDEO_DURATION to AiPreprocessor.formatTime(video.durationMs),
                PromptVariables.CURRENT_POSITION to AiPreprocessor.formatTime(video.currentPositionMs),
            ),
        )
        return ChunkedContext(
            context = context,
            values = context.values,
            sourceSummary = summarySource,
        )
    }

    private fun buildContextChunks(prepared: AiPreparedSource, maxChunkChars: Int): List<ContextChunk> {
        val chunks = mutableListOf<ContextChunk>()
        val commentLines = prepared.comments.map { comment ->
            "[评论 | 赞 ${comment.like}] ${comment.text}"
        }
        val danmakuLines = prepared.danmaku.map { item ->
            "[${AiPreprocessor.formatTime(item.timeMs)}] ${item.text}"
        }
        splitLines(commentLines, maxChunkChars).forEachIndexed { index, lines ->
            chunks += ContextChunk("评论批次 ${index + 1}", lines.joinToString("\n"))
        }
        splitLines(danmakuLines, maxChunkChars).forEachIndexed { index, lines ->
            chunks += ContextChunk("弹幕批次 ${index + 1}", lines.joinToString("\n"))
        }
        return chunks
    }

    private fun splitLines(lines: List<String>, maxChars: Int): List<List<String>> {
        if (lines.isEmpty()) return emptyList()
        val chunks = mutableListOf<List<String>>()
        val current = mutableListOf<String>()
        var length = 0
        lines.forEach { line ->
            val safeLine = line.take(maxChars)
            if (current.isNotEmpty() && length + safeLine.length + 1 > maxChars) {
                chunks += current.toList()
                current.clear()
                length = 0
            }
            current += safeLine
            length += safeLine.length + 1
        }
        if (current.isNotEmpty()) chunks += current.toList()
        return chunks
    }

    private suspend fun saveCache(result: AiAnalysisResult) = withContext(Dispatchers.Default) {
        analysisDao.upsert(
            AiAnalysisCacheEntity(
                id = "${result.videoId}_${result.actionId}_${result.scope.name}",
                videoId = result.videoId,
                actionId = result.actionId,
                actionName = result.actionName,
                scope = result.scope.name,
                modelId = result.modelId,
                promptSnapshot = result.promptSnapshot,
                result = result.result,
                dataHash = result.dataHash,
                sourceSummary = result.sourceSummary,
                createdAt = result.createdAt,
                updatedAt = result.createdAt,
            )
        )
    }

    private suspend fun saveConversation(
        video: AiVideoContext,
        action: AiActionButton,
        scope: AiSourceScope,
        result: AiAnalysisResult,
        now: Long,
    ) {
        val conversationId = conversationId(video.aid, action.id, scope)
        runCatching {
            conversationDao.upsertConversation(
                AiConversationEntity(
                    id = conversationId,
                    title = "${action.name} · ${video.title.take(40)}",
                    videoId = video.aid,
                    actionId = action.id,
                    createdAt = now,
                    updatedAt = now,
                )
            )
            conversationDao.deleteMessages(conversationId)
            conversationDao.insertMessages(
                listOf(
                    AiConversationMessageEntity(
                        conversationId = conversationId,
                        role = AiRole.USER.name,
                        content = action.prompt,
                        createdAt = now,
                    ),
                    AiConversationMessageEntity(
                        conversationId = conversationId,
                        role = AiRole.ASSISTANT.name,
                        content = result.result,
                        createdAt = now,
                    ),
                )
            )
        }
    }

    suspend fun appendConversationMessage(
        videoId: String,
        actionId: String,
        scope: AiSourceScope,
        role: AiRole,
        content: String,
    ) {
        val conversationId = conversationId(videoId, actionId, scope)
        val now = Clock.System.now().toEpochMilliseconds()
        runCatching {
            val existing = conversationDao.getById(conversationId)
            if (existing == null) {
                conversationDao.upsertConversation(
                    AiConversationEntity(
                        id = conversationId,
                        title = "AI 分析对话",
                        videoId = videoId,
                        actionId = actionId,
                        createdAt = now,
                        updatedAt = now,
                    )
                )
            } else {
                conversationDao.upsertConversation(existing.copy(updatedAt = now))
            }
            conversationDao.insertMessages(
                listOf(
                    AiConversationMessageEntity(
                        conversationId = conversationId,
                        role = role.name,
                        content = content,
                        createdAt = now,
                    )
                )
            )
        }
    }

    suspend fun getConversationMessages(
        videoId: String,
        actionId: String,
        scope: AiSourceScope,
    ): List<AiConversationMessageEntity> = runCatching {
        conversationDao.getMessages(conversationId(videoId, actionId, scope))
    }.getOrDefault(emptyList())

    fun buildFollowUpMessages(
        video: AiVideoContext,
        action: AiActionButton,
        priorResult: String,
        sourceSummary: String,
        question: String,
        history: List<AiMessage> = emptyList(),
    ): List<AiMessage> = buildList {
        add(AiMessage(role = AiRole.SYSTEM, content = FOLLOW_UP_SYSTEM_PROMPT))
        add(
            AiMessage(
                role = AiRole.USER,
                content = buildString {
                    appendLine("视频：${video.title}（${video.bvid}）")
                    appendLine("原始分析任务：${action.name}")
                    appendLine("数据来源说明：$sourceSummary")
                    appendLine("已有分析结果：")
                    appendLine(priorResult.take(12000))
                    appendLine()
                    appendLine("请只基于已有分析、数据来源说明和视频信息回答后续追问；信息不足时明确说明，不要编造新数据。")
                },
            )
        )
        add(AiMessage(role = AiRole.ASSISTANT, content = priorResult.take(12000)))
        addAll(history.filter { it.role != AiRole.SYSTEM }.takeLast(8))
        add(AiMessage(role = AiRole.USER, content = question))
    }

    private fun conversationId(videoId: String, actionId: String, scope: AiSourceScope): String =
        "conv_${videoId}_${actionId}_${scope.name}"

    private fun AiAnalysisCacheEntity.toResult(fromCache: Boolean) = AiAnalysisResult(
        videoId = videoId,
        actionId = actionId,
        actionName = actionName,
        scope = runCatching { AiSourceScope.valueOf(scope) }.getOrDefault(AiSourceScope.BOTH),
        promptSnapshot = promptSnapshot,
        modelId = modelId,
        result = result,
        sourceSummary = sourceSummary,
        dataHash = dataHash,
        createdAt = updatedAt,
        fromCache = fromCache,
    )

    private data class ContextChunk(val label: String, val text: String)
    private data class ChunkedContext(
        val context: com.a10miaomiao.bilimiao.comm.ai.context.AiPromptData,
        val values: Map<String, String>,
        val sourceSummary: String,
    )

    companion object {
        private const val ANALYSIS_SYSTEM_PROMPT =
            "你是 BLOC 的 AI 视频内容分析助手。你只能依据用户提供的真实视频信息、评论、弹幕与采集说明进行分析。" +
                "不得编造评论、弹幕、播放数据、数量或时间戳；不得把少数人的观点写成全体共识；" +
                "事实、推测、个人经验和主观评价要明确区分；无法确定的内容要标注需要核实。" +
                "请使用清晰的中文 Markdown 输出。"

        private const val CHUNK_SYSTEM_PROMPT =
            "你是严谨的数据整理助手。请只根据给出的真实评论/弹幕批次做事实型摘要：" +
                "保留主要观点、不同立场、争议、知识点、有价值信息和实际时间戳（若数据里有）；" +
                "不要编造数据、数量、用户名或时间戳；不要下未经依据的结论。"

        private const val FOLLOW_UP_SYSTEM_PROMPT =
            "你是 BLOC 的 AI 视频内容分析助手。请基于已有分析结果和真实数据来源说明回答追问。" +
                "不要虚构不存在的评论、弹幕、统计数据或时间戳；如信息不足，请明确指出需要重新分析或补充数据。"
    }
}
