package com.a10miaomiao.bilimiao.comm.ai.context

import com.a10miaomiao.bilimiao.comm.ai.prompt.PromptVariables

data class AiPromptData(
    val values: Map<String, String>,
    val fullDataContext: String,
    val sourceSummary: String,
    val validTimestampsMs: Set<Long>,
    val dataHash: String,
    val commentBlock: String,
    val danmakuBlock: String,
)

/**
 * 将真实视频信息、评论、弹幕转换成有长度上限的提示词上下文。
 *
 * 不在上下文中放用户名、UID、Cookie 或 buvid；点赞数/评论数来自真实接口并明确标注。
 */
object AiContextBuilder {

    fun build(
        video: AiVideoContext,
        source: AiPreparedSource,
        maxChars: Int,
    ): AiPromptData {
        val safeMax = maxChars.coerceIn(4000, 120000)
        val commentBudget = (safeMax * 0.55).toInt()
        val danmakuBudget = (safeMax * 0.40).toInt()

        val commentBlock = buildCommentBlock(source.comments, commentBudget)
        val danmakuBlock = buildDanmakuBlock(source.danmaku, danmakuBudget)
        val videoHeader = buildVideoHeader(video)
        val density = buildDanmakuDensity(source.danmaku)

        val fullData = buildString {
            appendLine("【视频信息】")
            appendLine(videoHeader)
            appendLine()
            appendLine("【数据来源与采集状态】")
            appendLine(source.sourceSummary)
            if (source.comments.isNotEmpty()) {
                appendLine()
                appendLine("【评论数据】（按点赞数排序，点赞数来自真实接口）")
                appendLine(commentBlock)
            }
            if (source.danmaku.isNotEmpty()) {
                appendLine()
                appendLine("【弹幕时间分布】（按真实时间戳统计）")
                appendLine(density)
                appendLine()
                appendLine("【弹幕数据】（[时间] 文本，时间为真实弹幕时间戳）")
                appendLine(danmakuBlock)
            }
            appendLine()
            appendLine("【重要约束】")
            appendLine("- 只能使用上方真实数据；不得编造评论、弹幕、数量、点赞数或时间戳。")
            appendLine("- 弹幕时间戳只能使用上方出现过的真实时间；无法确定时明确说“无法确定”。")
            appendLine("- 区分事实、用户观点、推测和模型推断；不要把多数意见当作事实。")
            appendLine("- 评论和弹幕已匿名化；不要尝试推断或描述具体用户身份。")
        }.trim()

        val values = mapOf(
            PromptVariables.VIDEO_TITLE to video.title,
            PromptVariables.VIDEO_DESCRIPTION to stripSimpleHtml(video.description),
            PromptVariables.VIDEO_AUTHOR to video.author,
            PromptVariables.VIDEO_BVID to video.bvid,
            PromptVariables.VIDEO_URL to video.url.ifBlank {
                if (video.bvid.isNotBlank()) "https://www.bilibili.com/video/${video.bvid}" else ""
            },
            PromptVariables.COMMENTS to commentBlock,
            PromptVariables.DANMAKU to danmakuBlock,
            PromptVariables.VIDEO_DURATION to AiPreprocessor.formatTime(video.durationMs),
            PromptVariables.CURRENT_POSITION to AiPreprocessor.formatTime(video.currentPositionMs),
        )

        val hash = AiPreprocessor.dataHash(
            video.aid,
            video.bvid,
            video.title,
            source.commentPages.toString(),
            source.comments.joinToString("|") { "${it.like}:${it.text}" },
            source.danmaku.joinToString("|") { "${it.timeMs}:${it.text}" },
        )

        return AiPromptData(
            values = values,
            fullDataContext = fullData,
            sourceSummary = source.sourceSummary,
            validTimestampsMs = source.validTimestampsMs,
            dataHash = hash,
            commentBlock = commentBlock,
            danmakuBlock = danmakuBlock,
        )
    }

    fun buildVideoHeader(video: AiVideoContext): String = buildString {
        appendLine("标题：${video.title}")
        if (video.author.isNotBlank()) appendLine("UP 主：${video.author}")
        if (video.bvid.isNotBlank()) appendLine("BV 号：${video.bvid}")
        if (video.durationMs > 0) appendLine("时长：${AiPreprocessor.formatTime(video.durationMs)}")
        if (video.currentPositionMs > 0) {
            appendLine("创建分析时播放位置：${AiPreprocessor.formatTime(video.currentPositionMs)}")
        }
        val desc = stripSimpleHtml(video.description)
        if (desc.isNotBlank()) appendLine("简介：${desc.take(1200)}")
    }.trim()

    private fun buildCommentBlock(comments: List<AiComment>, budget: Int): String {
        if (comments.isEmpty()) return ""
        val builder = StringBuilder()
        comments.forEachIndexed { index, comment ->
            val prefix = if (comment.isReply) "回复" else "评论"
            val line = "[$prefix #${index + 1} | 赞 ${comment.like}] ${comment.text}"
            if (builder.length + line.length + 1 > budget) return@forEachIndexed
            builder.appendLine(line)
        }
        return builder.toString().trim()
    }

    private fun buildDanmakuBlock(danmaku: List<AiDanmaku>, budget: Int): String {
        if (danmaku.isEmpty()) return ""
        val builder = StringBuilder()
        for (item in danmaku) {
            val line = "[${AiPreprocessor.formatTime(item.timeMs)}] ${item.text}"
            if (builder.length + line.length + 1 > budget) break
            builder.appendLine(line)
        }
        return builder.toString().trim()
    }

    private fun buildDanmakuDensity(danmaku: List<AiDanmaku>): String {
        if (danmaku.isEmpty()) return ""
        val buckets = danmaku.groupBy { it.timeMs / 30_000L }
        return buckets.entries
            .sortedByDescending { it.value.size }
            .take(15)
            .joinToString("\n") { (bucket, items) ->
                val start = bucket * 30_000L
                val end = start + 30_000L
                "${AiPreprocessor.formatTime(start)}–${AiPreprocessor.formatTime(end)}：${items.size} 条"
            }
            .ifBlank { "无" }
    }

    fun stripSimpleHtml(input: String): String {
        if (input.isBlank()) return ""
        return input
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .trim()
    }
}
