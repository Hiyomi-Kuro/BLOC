package cn.a10miaomiao.bilimiao.compose.components.start

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cn.a10miaomiao.bilimiao.compose.components.miao.MiaoOutlinedCard

/**
 * 抽屉里的 AI 学习入口。沿用现有卡片样式，不重建主导航。
 */
@Composable
fun StartAiCard(
    modifier: Modifier = Modifier,
    onKnowledgeClick: () -> Unit,
    onSearchClick: () -> Unit,
    onRecommendClick: () -> Unit,
) {
    MiaoOutlinedCard(modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = "AI 学习与发现",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "把视频讨论沉淀为知识，并从真实内容中继续发现。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AiEntryText(
                    modifier = Modifier.weight(1f),
                    text = "知识库",
                    onClick = onKnowledgeClick,
                )
                HorizontalDivider(
                    modifier = Modifier.height(20.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                )
                AiEntryText(
                    modifier = Modifier.weight(1f),
                    text = "AI 搜索",
                    onClick = onSearchClick,
                )
                HorizontalDivider(
                    modifier = Modifier.height(20.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                )
                AiEntryText(
                    modifier = Modifier.weight(1f),
                    text = "推荐",
                    onClick = onRecommendClick,
                )
            }
        }
    }
}

@Composable
private fun AiEntryText(
    modifier: Modifier,
    text: String,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
}
