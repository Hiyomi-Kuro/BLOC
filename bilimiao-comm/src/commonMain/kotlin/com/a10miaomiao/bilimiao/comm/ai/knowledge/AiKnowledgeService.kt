package com.a10miaomiao.bilimiao.comm.ai.knowledge

import com.a10miaomiao.bilimiao.comm.ai.core.AiErrorKind
import com.a10miaomiao.bilimiao.comm.ai.core.AiException
import com.a10miaomiao.bilimiao.comm.ai.core.AiFeature
import com.a10miaomiao.bilimiao.comm.ai.core.AiMessage
import com.a10miaomiao.bilimiao.comm.ai.core.AiRepository
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class KnowledgeOrganizationSuggestion(
    val title: String = "",
    val summary: String = "",
    val tags: List<String> = emptyList(),
    val type: KnowledgeType? = null,
)

data class KnowledgeAnswer(
    val answer: String,
    val usedItems: List<KnowledgeItem>,
)

/**
 * 知识库 AI 辅助：自动整理、复习卡片、基于真实条目的问答。
 *
 * 这些能力都是用户主动触发；不会自动覆盖手动标题/标签，也不会凭空生成条目。
 */
class AiKnowledgeService(
    private val aiRepository: AiRepository,
) {

    suspend fun autoOrganize(item: KnowledgeItem): KnowledgeOrganizationSuggestion {
        ensureConsent()
        val issue = aiRepository.configurationIssue(AiFeature.KNOWLEDGE)
        if (issue != null) throw AiException.notConfigured(issue)
        val prompt = buildString {
            appendLine("请为下面这条用户知识库内容生成整理建议。")
            appendLine("不要改写正文，不要添加原文没有的事实。")
            appendLine("标题建议：不超过 40 字。")
            appendLine("摘要：不超过 200 字。")
            appendLine("标签：3-8 个短标签。")
            appendLine("类型只能从以下值中选择一个：VIDEO_SUMMARY, KNOWLEDGE_POINT, NOTE, COMMENT_ANALYSIS, DANMAKU_ANALYSIS, AI_CONVERSATION")
            appendLine("输出 JSON：{\"title\":\"...\",\"summary\":\"...\",\"tags\":[\"...\"],\"type\":\"...\"}")
            appendLine()
            appendLine("标题：${item.title}")
            appendLine("当前类型：${item.type.name}")
            appendLine("现有标签：${item.tags.joinToString("、")}")
            appendLine("正文：")
            appendLine(item.content.take(8000))
        }
        val response = aiRepository.complete(
            feature = AiFeature.KNOWLEDGE,
            messages = listOf(
                AiMessage(
                    AiRole.SYSTEM,
                    "你是 BLOC 个人知识库整理助手。只根据用户提供的正文生成标题、摘要和标签，不得编造正文没有的信息。只输出 JSON。",
                ),
                AiMessage(AiRole.USER, prompt),
            ),
            sessionId = aiRepository.newSessionId("ses_bloc_kb"),
            temperature = 0.2,
            maxTokens = 600,
        )
        val obj = parseObject(response.content)
        val type = KnowledgeType.fromLabelOrName(
            obj["type"]?.jsonPrimitive?.contentOrNull
        )?.takeIf {
            it in setOf(
                KnowledgeType.VIDEO_SUMMARY,
                KnowledgeType.KNOWLEDGE_POINT,
                KnowledgeType.NOTE,
                KnowledgeType.COMMENT_ANALYSIS,
                KnowledgeType.DANMAKU_ANALYSIS,
                KnowledgeType.AI_CONVERSATION,
            )
        }
        return KnowledgeOrganizationSuggestion(
            title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty().take(80),
            summary = obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty().take(500),
            tags = parseTags(obj),
            type = type,
        )
    }

    suspend fun generateReviewCards(
        item: KnowledgeItem,
        count: Int = 5,
    ): List<Pair<String, String>> {
        ensureConsent()
        val issue = aiRepository.configurationIssue(AiFeature.KNOWLEDGE)
        if (issue != null) throw AiException.notConfigured(issue)
        val wanted = count.coerceIn(1, 12)
        val prompt = buildString {
            appendLine("请根据下面的知识库内容生成 $wanted 张问答复习卡片。")
            appendLine("问题要能独立理解，答案要简洁、准确，只使用原文信息。")
            appendLine("如果原文信息不足，就少生成几张，不要编造。")
            appendLine("输出 JSON 数组：[{\"question\":\"...\",\"answer\":\"...\"}]")
            appendLine()
            appendLine("标题：${item.title}")
            appendLine("正文：")
            appendLine(item.content.take(8000))
        }
        val response = aiRepository.complete(
            feature = AiFeature.KNOWLEDGE,
            messages = listOf(
                AiMessage(
                    AiRole.SYSTEM,
                    "你是复习卡片生成助手。只使用提供的正文，不得补充原文没有的事实。只输出 JSON 数组。",
                ),
                AiMessage(AiRole.USER, prompt),
            ),
            sessionId = aiRepository.newSessionId("ses_bloc_cards"),
            temperature = 0.2,
            maxTokens = 1200,
        )
        val array = parseArray(response.content)
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val question = obj["question"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val answer = obj["answer"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            if (question.isBlank() || answer.isBlank()) null else question to answer
        }.take(wanted)
    }

    /**
     * 只基于检索到的真实知识库条目回答。没有命中时直接拒绝，不让模型编造。
     */
    suspend fun answerFromKnowledge(
        query: String,
        hits: List<KnowledgeSearchHit>,
    ): KnowledgeAnswer {
        ensureConsent()
        if (hits.isEmpty()) {
            throw AiException(
                AiErrorKind.INVALID_INPUT,
                "知识库中没有找到与「$query」相关的记录，不会让模型凭空生成答案。",
            )
        }
        val issue = aiRepository.configurationIssue(AiFeature.KNOWLEDGE)
        if (issue != null) throw AiException.notConfigured(issue)
        val context = hits.take(8).joinToString("\n\n") { hit ->
            buildString {
                appendLine("【记录】${hit.item.title}")
                appendLine("类型：${hit.item.type.label}")
                if (!hit.item.sourceVideoTitle.isNullOrBlank()) {
                    appendLine("来源视频：${hit.item.sourceVideoTitle}")
                }
                hit.item.timestampMs?.let {
                    appendLine("时间戳：${formatTime(it)}")
                }
                appendLine("内容：${hit.item.content.take(2500)}")
            }
        }
        val response = aiRepository.complete(
            feature = AiFeature.KNOWLEDGE,
            messages = listOf(
                AiMessage(
                    AiRole.SYSTEM,
                    "你是 BLOC 个人知识库问答助手。只能依据用户知识库中真实检索到的记录回答，" +
                        "不得编造不存在的记录、视频或事实。回答中引用记录标题；如果记录不足以回答，明确说“知识库中没有足够信息”。",
                ),
                AiMessage(
                    AiRole.USER,
                    "用户问题：$query\n\n检索到的真实知识库记录：\n$context\n\n请用中文简洁回答，并在适当位置标注记录标题。",
                ),
            ),
            sessionId = aiRepository.newSessionId("ses_bloc_qa"),
            temperature = 0.2,
            maxTokens = 1200,
        )
        return KnowledgeAnswer(
            answer = response.content.trim(),
            usedItems = hits.take(8).map { it.item },
        )
    }

    private suspend fun ensureConsent() {
        val settings = aiRepository.settingsSnapshot()
        if (!settings.aiDataConsent) {
            throw AiException(
                AiErrorKind.INVALID_INPUT,
                "尚未确认 AI 数据发送授权。请先在设置中阅读并同意隐私说明。",
            )
        }
    }

    private fun parseObject(raw: String): JsonObject {
        val text = extractJson(raw)
        return runCatching { Json.parseToJsonElement(text).jsonObject }.getOrElse {
            throw AiException(AiErrorKind.PARSE, "AI 返回的整理建议不是有效 JSON")
        }
    }

    private fun parseArray(raw: String): JsonArray {
        val text = extractJson(raw)
        return runCatching {
            when (val parsed = Json.parseToJsonElement(text)) {
                is JsonArray -> parsed
                is JsonObject -> parsed["cards"]?.jsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
        }.getOrElse {
            throw AiException(AiErrorKind.PARSE, "AI 返回的复习卡片不是有效 JSON 数组")
        }
    }

    private fun parseTags(obj: JsonObject): List<String> {
        val array = obj["tags"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(10)
    }

    private fun extractJson(raw: String): String {
        val start = raw.indexOfFirst { it == '[' || it == '{' }
        val end = maxOf(raw.lastIndexOf(']'), raw.lastIndexOf('}'))
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000).toInt()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
        else "${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    }
}
