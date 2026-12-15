package cn.a10miaomiao.bilimiao.compose.pages.ai.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

private val timestampRegex = Regex("(?<![0-9])([0-9]{1,2}):([0-5][0-9])(?::([0-5][0-9]))?(?![0-9])")
private val linkRegex = Regex("\\[([^\\]]{1,120})]\\((https?://[^)\\s]{1,500})\\)")

/**
 * 轻量 Markdown 渲染器（不引入额外大型依赖）。
 *
 * 支持标题、段落、粗体/斜体、行内代码、代码块、引用、无序/有序列表、分割线、
 * 链接和真实弹幕时间戳。流式输出时只重组当前文本。
 */
@Composable
fun AiMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    onTimestampClick: ((Long) -> Unit)? = null,
    validTimestampsMs: Set<Long> = emptySet(),
) {
    val uriHandler = LocalUriHandler.current
    val lines = remember(markdown) { markdown.replace("\r\n", "\n").split('\n') }
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier) {
        SelectionContainer {
            Column {
                var inCode = false
                val codeBuffer = StringBuilder()
                lines.forEach { rawLine ->
                    val line = rawLine.trimEnd()
                    if (line.trimStart().startsWith("```")) {
                        if (inCode) {
                            CodeBlock(codeBuffer.toString())
                            codeBuffer.clear()
                            inCode = false
                        } else {
                            inCode = true
                        }
                        return@forEach
                    }
                    if (inCode) {
                        codeBuffer.appendLine(rawLine)
                        return@forEach
                    }
                    when {
                        line.isBlank() -> Spacer(Modifier.height(6.dp))
                        line.trim() == "---" || line.trim() == "***" -> HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                        line.startsWith("#") -> {
                            val level = line.takeWhile { it == '#' }.length.coerceIn(1, 4)
                            val text = line.drop(level).trim()
                            if (text.isNotEmpty()) {
                                Text(
                                    text = inlineMarkdown(
                                        text = text,
                                        uriHandler = uriHandler,
                                        onTimestampClick = onTimestampClick,
                                        validTimestampsMs = validTimestampsMs,
                                    ),
                                    style = when (level) {
                                        1 -> MaterialTheme.typography.headlineSmall
                                        2 -> MaterialTheme.typography.titleLarge
                                        3 -> MaterialTheme.typography.titleMedium
                                        else -> MaterialTheme.typography.titleSmall
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                                )
                            }
                        }
                        line.trimStart().startsWith(">") -> {
                            val text = line.trimStart().removePrefix(">").trimStart()
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Spacer(
                                    Modifier
                                        .width(3.dp)
                                        .height(20.dp)
                                        .background(colors.primary.copy(alpha = 0.6f))
                                )
                                Text(
                                    text = inlineMarkdown(
                                        text = text,
                                        uriHandler = uriHandler,
                                        onTimestampClick = onTimestampClick,
                                        validTimestampsMs = validTimestampsMs,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp),
                                )
                            }
                        }
                        line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") -> {
                            val text = line.trimStart().substring(2)
                            BulletLine(text, uriHandler, onTimestampClick, validTimestampsMs)
                        }
                        Regex("^\\s*\\d+[.)]\\s+").containsMatchIn(line) -> {
                            val match = Regex("^\\s*(\\d+)[.)]\\s+(.*)$").find(line)
                            if (match != null) {
                                NumberedLine(
                                    number = match.groupValues[1],
                                    text = match.groupValues[2],
                                    uriHandler = uriHandler,
                                    onTimestampClick = onTimestampClick,
                                    validTimestampsMs = validTimestampsMs,
                                )
                            }
                        }
                        else -> {
                            Text(
                                text = inlineMarkdown(
                                    text = line,
                                    uriHandler = uriHandler,
                                    onTimestampClick = onTimestampClick,
                                    validTimestampsMs = validTimestampsMs,
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurface,
                                modifier = Modifier.padding(vertical = 1.dp),
                            )
                        }
                    }
                }
                if (inCode && codeBuffer.isNotEmpty()) {
                    CodeBlock(codeBuffer.toString())
                }
            }
        }
    }
}

@Composable
private fun BulletLine(
    text: String,
    uriHandler: androidx.compose.ui.platform.UriHandler,
    onTimestampClick: ((Long) -> Unit)?,
    validTimestampsMs: Set<Long>,
) {
    Row(
        modifier = Modifier.padding(vertical = 1.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "•",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 8.dp),
        )
        Text(
            text = inlineMarkdown(text, uriHandler, onTimestampClick, validTimestampsMs),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun NumberedLine(
    number: String,
    text: String,
    uriHandler: androidx.compose.ui.platform.UriHandler,
    onTimestampClick: ((Long) -> Unit)?,
    validTimestampsMs: Set<Long>,
) {
    Row(
        modifier = Modifier.padding(vertical = 1.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "$number.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 8.dp),
        )
        Text(
            text = inlineMarkdown(text, uriHandler, onTimestampClick, validTimestampsMs),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CodeBlock(code: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = code,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(10.dp),
        )
    }
}

@Composable
private fun inlineMarkdown(
    text: String,
    uriHandler: androidx.compose.ui.platform.UriHandler,
    onTimestampClick: ((Long) -> Unit)?,
    validTimestampsMs: Set<Long>,
): AnnotatedString {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant
    val validSeconds = remember(validTimestampsMs) {
        validTimestampsMs.map { (it / 1000L) }.toSet()
    }
    return remember(text, primary, secondary, onTimestampClick, validSeconds) {
        buildAnnotatedString {
            var index = 0
            while (index < text.length) {
                when {
                    text.startsWith("**", index) -> {
                        val end = text.indexOf("**", index + 2)
                        if (end > index + 2) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append(text.substring(index + 2, end))
                            }
                            index = end + 2
                        } else {
                            append(text[index])
                            index++
                        }
                    }
                    text[index] == '`' -> {
                        val end = text.indexOf('`', index + 1)
                        if (end > index + 1) {
                            withStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    background = codeBackground,
                                )
                            ) {
                                append(text.substring(index + 1, end))
                            }
                            index = end + 1
                        } else {
                            append(text[index])
                            index++
                        }
                    }
                    text[index] == '[' -> {
                        val match = linkRegex.matchAt(text, index)
                        if (match != null) {
                            val label = match.groupValues[1]
                            val url = match.groupValues[2]
                            withLink(
                                LinkAnnotation.Url(
                                    url = url,
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = primary,
                                            textDecoration = TextDecoration.Underline,
                                        )
                                    ),
                                )
                            ) {
                                append(label)
                            }
                            index = match.range.last + 1
                        } else {
                            append(text[index])
                            index++
                        }
                    }
                    else -> {
                        val match = timestampRegex.find(text, index)
                        if (match != null && match.range.first == index) {
                            val seconds = parseTimestampSeconds(match.value)
                            val valid = validSeconds.isEmpty() || seconds in validSeconds
                            val style = SpanStyle(
                                color = if (valid) primary else secondary,
                                fontWeight = if (valid) FontWeight.Medium else FontWeight.Normal,
                            )
                            withStyle(style) { append(match.value) }
                            index = match.range.last + 1
                        } else {
                            append(text[index])
                            index++
                        }
                    }
                }
            }
        }
    }
}

private fun parseTimestampSeconds(value: String): Long {
    val parts = value.split(":").mapNotNull { it.toLongOrNull() }
    return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> -1
    }
}

/**
 * 只展示能在真实弹幕时间戳集合中找到的跳转按钮。
 * 模型编造的时间点不会被渲染成可点击链接。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiTimestampChips(
    markdown: String,
    validTimestampsMs: Set<Long>,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val validSeconds = remember(validTimestampsMs) {
        validTimestampsMs.map { it / 1000L }.toSet()
    }
    val timestamps = remember(markdown, validSeconds) {
        if (validSeconds.isEmpty()) {
            emptyList()
        } else {
            timestampRegex.findAll(markdown)
                .mapNotNull { match ->
                    val seconds = parseTimestampSeconds(match.value)
                    if (seconds in validSeconds) seconds else null
                }
                .distinct()
                .sorted()
                .toList()
        }
    }
    if (timestamps.isEmpty()) return
    Column(modifier = modifier) {
        Text(
            text = "真实弹幕时间点（点击跳转播放位置）",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            timestamps.forEach { seconds ->
                AssistChip(
                    onClick = { onSeek(seconds * 1000L) },
                    label = {
                        Text(
                            text = formatTimestamp(seconds * 1000L),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                )
            }
        }
    }
}

/**
 * 统计 AI 文本中无法在真实弹幕时间戳集合中核对的时间点数量。
 * 这些时间点不会被渲染成跳转按钮，并在界面上明确提示。
 */
fun unverifiedTimestampCount(markdown: String, validTimestampsMs: Set<Long>): Int {
    if (validTimestampsMs.isEmpty()) return 0
    val validSeconds = validTimestampsMs.map { it / 1000L }.toSet()
    return timestampRegex.findAll(markdown)
        .mapNotNull { match ->
            val seconds = parseTimestampSeconds(match.value)
            if (seconds in validSeconds) null else seconds
        }
        .distinct()
        .count()
}

fun formatTimestamp(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000).toInt()
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        "${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    }
}
