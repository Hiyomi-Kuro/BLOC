package com.a10miaomiao.bilimiao.comm.ai.prompt

import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope

/**
 * 提示词模板变量白名单。
 *
 * 只有这里列出的变量会被替换；未知变量不会被静默当成空字符串。
 */
object PromptVariables {
    const val VIDEO_TITLE = "video_title"
    const val VIDEO_DESCRIPTION = "video_description"
    const val VIDEO_AUTHOR = "video_author"
    const val VIDEO_BVID = "video_bvid"
    const val VIDEO_URL = "video_url"
    const val COMMENTS = "comments"
    const val DANMAKU = "danmaku"
    const val VIDEO_DURATION = "video_duration"
    const val CURRENT_POSITION = "current_position"

    val all: List<PromptVariable> = listOf(
        PromptVariable(VIDEO_TITLE, "视频标题", "视频标题"),
        PromptVariable(VIDEO_DESCRIPTION, "视频简介", "视频简介（可能为空）"),
        PromptVariable(VIDEO_AUTHOR, "UP 主", "UP 主名称"),
        PromptVariable(VIDEO_BVID, "BV 号", "视频 BV 号"),
        PromptVariable(VIDEO_URL, "视频链接", "视频完整链接"),
        PromptVariable(COMMENTS, "评论数据", "已抓取并预处理的评论文本"),
        PromptVariable(DANMAKU, "弹幕数据", "已抓取并按时间整理的弹幕文本"),
        PromptVariable(VIDEO_DURATION, "视频时长", "格式化后的视频时长"),
        PromptVariable(CURRENT_POSITION, "当前播放位置", "创建分析时的播放位置"),
    )

    val names: Set<String> = all.map { it.key }.toSet()
}

data class PromptVariable(
    val key: String,
    val label: String,
    val description: String,
)

data class PromptValidation(
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val usedVariables: Set<String> = emptySet(),
    val unknownVariables: Set<String> = emptySet(),
) {
    val isValid: Boolean get() = errors.isEmpty()
}

data class PromptRenderResult(
    val text: String,
    val usedVariables: Set<String>,
    val unknownVariables: Set<String>,
    val missingVariables: Set<String>,
)

object PromptTemplateEngine {
    private val variableRegex = Regex("""\{\{\s*([A-Za-z0-9_]+)\s*\}\}""")

    fun usedVariables(prompt: String): Set<String> =
        variableRegex.findAll(prompt).map { it.groupValues[1] }.toSet()

    fun validate(
        prompt: String,
        values: Map<String, String>,
        scope: AiSourceScope? = null,
    ): PromptValidation {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        if (prompt.isBlank()) {
            errors += "提示词不能为空"
        }
        val used = usedVariables(prompt)
        val unknown = used - PromptVariables.names
        if (unknown.isNotEmpty()) {
            errors += "提示词包含未知变量：${unknown.joinToString("、") { "{{$it}}" }}"
        }
        val missing = used.intersect(PromptVariables.names).filter { key ->
            !values.containsKey(key)
        }.toSet()
        if (missing.isNotEmpty()) {
            errors += "提示词使用了当前没有数据的变量：${missing.joinToString("、") { "{{$it}}" }}"
        }
        if (PromptVariables.COMMENTS in used && values[PromptVariables.COMMENTS].isNullOrBlank()) {
            errors += "变量 {{comments}} 没有可用评论数据"
        }
        if (PromptVariables.DANMAKU in used && values[PromptVariables.DANMAKU].isNullOrBlank()) {
            errors += "变量 {{danmaku}} 没有可用弹幕数据"
        }
        if (PromptVariables.VIDEO_DESCRIPTION in used &&
            values[PromptVariables.VIDEO_DESCRIPTION].isNullOrBlank()
        ) {
            warnings += "视频简介为空，{{video_description}} 会替换为空文本"
        }
        if (PromptVariables.CURRENT_POSITION in used &&
            values[PromptVariables.CURRENT_POSITION].isNullOrBlank()
        ) {
            warnings += "当前播放位置未知，{{current_position}} 会替换为 00:00"
        }
        if (scope != null) {
            if (PromptVariables.COMMENTS in used && !scope.includesComments()) {
                errors += "当前按钮数据来源不含评论，但提示词使用了 {{comments}}"
            }
            if (PromptVariables.DANMAKU in used && !scope.includesDanmaku()) {
                errors += "当前按钮数据来源不含弹幕，但提示词使用了 {{danmaku}}"
            }
        }
        return PromptValidation(
            errors = errors,
            warnings = warnings,
            usedVariables = used,
            unknownVariables = unknown,
        )
    }

    fun render(prompt: String, values: Map<String, String>): PromptRenderResult {
        val used = usedVariables(prompt)
        val unknown = used - PromptVariables.names
        val missing = used.intersect(PromptVariables.names).filter { !values.containsKey(it) }.toSet()
        val text = variableRegex.replace(prompt) { match ->
            val key = match.groupValues[1]
            if (key in PromptVariables.names) {
                values[key].orEmpty()
            } else {
                match.value
            }
        }
        return PromptRenderResult(
            text = text,
            usedVariables = used,
            unknownVariables = unknown,
            missingVariables = missing,
        )
    }

    fun insertVariable(prompt: String, key: String, selectionStart: Int): Pair<String, Int> {
        val token = "{{${key}}}"
        val safeStart = selectionStart.coerceIn(0, prompt.length)
        val newText = prompt.substring(0, safeStart) + token + prompt.substring(safeStart)
        return newText to (safeStart + token.length)
    }
}
