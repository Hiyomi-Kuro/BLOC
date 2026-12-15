package com.a10miaomiao.bilimiao.comm.ai.context

import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope

object AiPreprocessor {
    private const val MAX_COMMENTS = 400
    private const val MAX_DANMAKU = 2000

    private val spamPatterns = listOf(
        "加群", "加微信", "微信", "vx", "qq群", "私信我", "私聊", "代看", "代做",
        "接单", "刷单", "兼职", "日赚", "返利", "优惠券", "推广", "广告合作",
        "淘宝", "拼多多", "http://", "https://", "www.",
    )
    private val atUserRegex = Regex("@[^\\s@]{1,24}")
    private val urlRegex = Regex("https?://\\S+|www\\.\\S+")
    private val whitespaceRegex = Regex("\\s+")
    private val meaninglessRegex = Regex("^[\\p{P}\\p{S}\\d\\s]+$")
    private val repeatedCharRegex = Regex("(.)\\1{7,}")

    fun prepare(
        comments: List<AiComment>,
        danmaku: List<AiDanmaku>,
        scope: AiSourceScope,
        commentPages: Int,
        commentTotal: Int,
    ): AiPreparedSource {
        val useComments = scope.includesComments()
        val useDanmaku = scope.includesDanmaku()

        val rawComments = if (useComments) comments else emptyList()
        val cleanedComments = cleanComments(rawComments)
        val rawDanmaku = if (useDanmaku) danmaku else emptyList()
        val cleanedDanmakuAll = cleanDanmaku(rawDanmaku)
        val sampledDanmaku = sampleEvenly(cleanedDanmakuAll, MAX_DANMAKU)

        val commentsFinal = cleanedComments.take(MAX_COMMENTS)
        val validTimestamps = sampledDanmaku.map { (it.timeMs / 1000L) * 1000L }.toSet()
        val summary = buildSourceSummary(
            commentUsed = commentsFinal.size,
            commentRaw = rawComments.size,
            commentFiltered = rawComments.size - cleanedComments.size,
            commentPages = commentPages,
            commentTotal = commentTotal,
            danmakuUsed = sampledDanmaku.size,
            danmakuRaw = rawDanmaku.size,
            danmakuFiltered = rawDanmaku.size - cleanedDanmakuAll.size,
            danmakuSampled = cleanedDanmakuAll.size > sampledDanmaku.size,
            danmaku = sampledDanmaku,
            scope = scope,
        )
        return AiPreparedSource(
            comments = commentsFinal,
            danmaku = sampledDanmaku,
            commentsFetched = commentsFinal.size,
            commentsRaw = rawComments.size,
            danmakuParsed = sampledDanmaku.size,
            commentsFiltered = rawComments.size - cleanedComments.size,
            danmakuFiltered = rawDanmaku.size - cleanedDanmakuAll.size,
            commentPages = commentPages,
            commentTotal = commentTotal,
            validTimestampsMs = validTimestamps,
            sourceSummary = summary,
        )
    }

    fun cleanComments(comments: List<AiComment>): List<AiComment> {
        val byText = LinkedHashMap<String, AiComment>()
        comments.forEach { comment ->
            val text = normalize(comment.text)
            if (!isUseful(text)) return@forEach
            val existing = byText[text]
            if (existing == null || comment.like > existing.like) {
                byText[text] = comment.copy(text = text)
            }
        }
        return byText.values.sortedWith(
            compareByDescending<AiComment> { it.like }
                .thenByDescending { it.createdAt }
        )
    }

    fun cleanDanmaku(danmaku: List<AiDanmaku>): List<AiDanmaku> {
        val seen = HashSet<String>()
        val result = mutableListOf<AiDanmaku>()
        danmaku.sortedBy { it.timeMs }.forEach { item ->
            val text = normalize(item.text)
            if (!isUseful(text)) return@forEach
            if (!seen.add(text)) return@forEach
            result += item.copy(text = text)
        }
        return result
    }

    fun normalize(text: String): String {
        var value = text
            .replace("\u200B", "")
            .replace("\uFEFF", "")
            .replace('\u00A0', ' ')
        value = atUserRegex.replace(value, "@用户")
        value = urlRegex.replace(value, "[链接已移除]")
        value = whitespaceRegex.replace(value, " ").trim()
        if (value.length > 500) value = value.take(500) + "…"
        return value
    }

    fun isUseful(text: String): Boolean {
        if (text.length < 2) return false
        if (meaninglessRegex.matches(text)) return false
        if (repeatedCharRegex.containsMatchIn(text)) return false
        val lower = text.lowercase()
        if (spamPatterns.any { it in lower }) return false
        return true
    }

    fun formatTime(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0) / 1000).toInt()
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
        } else {
            "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
        }
    }

    fun dataHash(vararg parts: String): String {
        var hash = 1469598103934665603L // FNV-1a 64-bit
        parts.forEach { part ->
            part.encodeToByteArray().forEach { byte ->
                hash = hash xor (byte.toLong() and 0xFF)
                hash *= 1099511628211L
            }
            hash = hash xor 0x0A
            hash *= 1099511628211L
        }
        return hash.toULong().toString(16)
    }

    private fun sampleEvenly(list: List<AiDanmaku>, limit: Int): List<AiDanmaku> {
        if (list.size <= limit) return list
        if (limit <= 0) return emptyList()
        val step = list.size.toDouble() / limit
        return buildList {
            for (index in 0 until limit) {
                add(list[(index * step).toInt().coerceIn(list.indices)])
            }
        }.distinctBy { it.timeMs to it.text }.sortedBy { it.timeMs }
    }

    private fun buildSourceSummary(
        commentUsed: Int,
        commentRaw: Int,
        commentFiltered: Int,
        commentPages: Int,
        commentTotal: Int,
        danmakuUsed: Int,
        danmakuRaw: Int,
        danmakuFiltered: Int,
        danmakuSampled: Boolean,
        danmaku: List<AiDanmaku>,
        scope: AiSourceScope,
    ): String = buildString {
        append("数据来源：")
        append(scope.label)
        append("。")
        if (scope.includesComments()) {
            append("实际获取评论 ")
            append(commentRaw)
            append(" 条，过滤重复/广告/无意义内容 ")
            append(commentFiltered.coerceAtLeast(0))
            append(" 条，用于分析 ")
            append(commentUsed)
            append(" 条；已加载 ")
            append(commentPages)
            append(" 页")
            if (commentTotal > 0) {
                append("，接口显示评论总数 ")
                append(commentTotal)
            }
            append("。")
        }
        if (scope.includesDanmaku()) {
            append("实际解析弹幕 ")
            append(danmakuRaw)
            append(" 条，过滤 ")
            append(danmakuFiltered.coerceAtLeast(0))
            append(" 条，用于分析 ")
            append(danmakuUsed)
            append(" 条")
            if (danmakuSampled) append("（已按时间均匀抽样）")
            if (danmaku.isNotEmpty()) {
                append("，时间范围 ")
                append(formatTime(danmaku.first().timeMs))
                append("–")
                append(formatTime(danmaku.last().timeMs))
            }
            append("。")
        }
        append("评论文本已去除用户名、UID、@提及与链接；不要把个别观点描述为全体共识，也不要把模型推断当作真实统计。")
    }
}
