package com.a10miaomiao.bilimiao.comm.ai.discovery

import bilibili.pagination.Pagination
import bilibili.polymer.app.search.v1.Item
import bilibili.polymer.app.search.v1.SearchAllRequest
import bilibili.polymer.app.search.v1.SearchGRPC
import com.a10miaomiao.bilimiao.comm.ai.context.AiContextBuilder
import com.a10miaomiao.bilimiao.comm.network.BiliGRPCHttp
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable
data class BiliVideoCandidate(
    val id: String,
    val bvid: String? = null,
    val aid: String? = null,
    val title: String,
    val author: String = "",
    val cover: String = "",
    val duration: String = "",
    val playCount: Long = 0,
    val danmakuCount: Long = 0,
    val description: String = "",
    val uri: String = "",
    val sourceQuery: String = "",
)

/**
 * 真实 B 站搜索客户端。复用项目已有 gRPC SearchGRPC.searchAll（搜索页同款接口）。
 *
 * AI 只处理这里返回的真实候选，不允许生成视频 ID。
 */
class BiliSearchClient {
    suspend fun search(
        query: String,
        pageSize: Int = 20,
    ): List<BiliVideoCandidate> {
        if (query.isBlank()) return emptyList()
        val response = BiliGRPCHttp.request {
            SearchGRPC.searchAll(
                SearchAllRequest(
                    keyword = query.trim(),
                    order = 0,
                    pagination = Pagination(
                        pageSize = pageSize,
                        next = "",
                    ),
                )
            )
        }.awaitCall()
        return response.item.mapNotNull { item ->
            val card = item.cardItem as? Item.CardItem.Av ?: return@mapNotNull null
            val av = card.value
            val id = extractVideoId(item.param, item.uri)
                ?: extractVideoId(av.title, av.author)
                ?: return@mapNotNull null
            val bvid = Regex("BV[0-9A-Za-z]{10}").find(id)?.value
            BiliVideoCandidate(
                id = id,
                bvid = bvid,
                aid = id.takeIf { it.all(Char::isDigit) },
                title = AiContextBuilder.stripSimpleHtml(av.title).ifBlank { "未命名视频" },
                author = AiContextBuilder.stripSimpleHtml(av.author),
                cover = normalizeCover(av.cover),
                duration = av.duration,
                playCount = av.play.toLong().coerceAtLeast(0),
                danmakuCount = av.danmaku.coerceAtLeast(0).toLong(),
                description = AiContextBuilder.stripSimpleHtml(av.desc),
                uri = item.uri,
                sourceQuery = query,
            )
        }.distinctBy { it.id }
    }

    suspend fun searchMultiple(
        queries: List<String>,
        perQueryPageSize: Int = 20,
    ): List<BiliVideoCandidate> {
        val result = LinkedHashMap<String, BiliVideoCandidate>()
        queries.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)
            .forEach { query ->
                runCatching { search(query, perQueryPageSize) }
                    .getOrDefault(emptyList())
                    .forEach { candidate ->
                        result.putIfAbsent(candidate.id, candidate)
                    }
                delay(100)
            }
        return result.values.toList()
    }

    private fun extractVideoId(vararg values: String?): String? {
        values.filterNotNull().forEach { value ->
            Regex("BV[0-9A-Za-z]{10}").find(value)?.let { return it.value }
            Regex("av(\\d+)", RegexOption.IGNORE_CASE).find(value)?.let { return it.groupValues[1] }
            if (value.all(Char::isDigit) && value.isNotBlank()) return value
        }
        return null
    }

    private fun normalizeCover(url: String): String = when {
        url.isBlank() -> ""
        url.startsWith("//") -> "https:$url"
        url.startsWith("http://") -> url.replaceFirst("http://", "https://")
        else -> url
    }
}
