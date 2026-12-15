package com.a10miaomiao.bilimiao.comm.ai.context

import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope
import com.a10miaomiao.bilimiao.comm.utils.CompressionTools
import com.a10miaomiao.bilimiao.comm.miao.MiaoJson
import com.a10miaomiao.bilimiao.comm.network.BiliApiService
import com.a10miaomiao.bilimiao.comm.network.MiaoHttp.Companion.bytes
import com.a10miaomiao.bilimiao.comm.network.MiaoHttp.Companion.json
import cn.a10miaomiao.bilimiao.danmaku.context.DanmakuContext
import cn.a10miaomiao.bilimiao.danmaku.parser.BiliDanmakuParser
import cn.a10miaomiao.bilimiao.danmaku.parser.IDataSource
import cn.a10miaomiao.bilimiao.danmaku.model.IDanmakus
import cn.a10miaomiao.bilimiao.danmaku.model.IDisplayer
import cn.a10miaomiao.bilimiao.danmaku.model.BaseDanmaku
import cn.a10miaomiao.bilimiao.danmaku.platform.DanmakuTypeface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * 视频元信息。只包含 AI 完成任务所需字段，不含用户身份。
 */
data class AiVideoContext(
    val aid: String,
    val bvid: String,
    val cid: String,
    val title: String,
    val description: String = "",
    val author: String = "",
    val cover: String = "",
    val durationMs: Long = 0,
    val currentPositionMs: Long = 0,
    val url: String = "",
)

data class AiComment(
    val id: String,
    val text: String,
    val like: Long = 0,
    val createdAt: Long = 0,
    val replyCount: Long = 0,
    val isReply: Boolean = false,
)

data class AiDanmaku(
    val text: String,
    val timeMs: Long,
    val type: Int = 1,
)

data class AiCommentPage(
    val comments: List<AiComment>,
    val pageNum: Int,
    val pageSize: Int,
    val totalCount: Int,
    val hasMore: Boolean,
)

data class AiDanmakuPage(
    val danmaku: List<AiDanmaku>,
    val totalParsed: Int,
)

data class AiPreparedSource(
    val comments: List<AiComment>,
    val danmaku: List<AiDanmaku>,
    val commentsFetched: Int,
    val commentsRaw: Int,
    val danmakuParsed: Int,
    val commentsFiltered: Int,
    val danmakuFiltered: Int,
    val commentPages: Int,
    val commentTotal: Int,
    val validTimestampsMs: Set<Long>,
    val sourceSummary: String,
)

/**
 * 评论/弹幕采集。复用 BLOC 已有的 CommentApi、PlayerAPI、CompressionTools 和 BiliDanmakuParser，
 * 不重复实现 B 站接口。
 */
class AiVideoDataSource {

    suspend fun fetchComments(
        aid: String,
        pageNum: Int,
        pageSize: Int = 20,
        sort: Int = 3,
    ): AiCommentPage {
        val response = BiliApiService.commentApi
            .mainList(
                aid = aid,
                sort = sort,
                type = 1,
                pageNum = pageNum,
                pageSize = pageSize,
            )
            .awaitCall()
            .json<CommentResponse>()
        if (response.code != 0 || response.data == null) {
            throw Exception(
                "评论接口返回错误（code=${response.code}）：${response.message.ifBlank { "未知错误" }}"
            )
        }
        val data = response.data
        val replies = data.replies.orEmpty()
        val comments = mutableListOf<AiComment>()
        replies.forEach { reply ->
            reply.toAiComment(isReply = false)?.let(comments::add)
            // 只展开每条根评论下的少量回复，避免分页和上下文过度膨胀。
            reply.replies.orEmpty().take(3).forEach { child ->
                child.toAiComment(isReply = true)?.let(comments::add)
            }
        }
        val page = data.page
        return AiCommentPage(
            comments = comments,
            pageNum = pageNum,
            pageSize = pageSize,
            totalCount = page?.count ?: 0,
            hasMore = replies.isNotEmpty() && replies.size >= pageSize,
        )
    }

    suspend fun fetchDanmaku(cid: String): AiDanmakuPage = withContext(Dispatchers.Default) {
        if (cid.isBlank()) return@withContext AiDanmakuPage(emptyList(), 0)
        val response = BiliApiService.playerAPI.getDanmakuList(cid).awaitCall()
        val raw = response.bytes()
        if (raw.isEmpty()) return@withContext AiDanmakuPage(emptyList(), 0)
        val xml = CompressionTools.decompressXML(raw)
        val list = parseDanmakuXml(xml)
        AiDanmakuPage(
            danmaku = list,
            totalParsed = list.size,
        )
    }

    /**
     * 复用 BLOC 的 BiliDanmakuParser 解析弹幕 XML。
     *
     * 解析只需要时间/文本，不需要真实渲染；提供一个不绘制内容的 IDisplayer，
     * 避免引入 Android/Skia 渲染依赖，同时保留原解析器的类型/特殊弹幕处理能力。
     */
    suspend fun parseDanmakuXml(xml: ByteArray): List<AiDanmaku> = withContext(Dispatchers.Default) {
        val dataSource = object : IDataSource<ByteArray> {
            override fun data(): ByteArray = xml
            override fun release() {}
        }
        val displayer = AiDanmakuDisplayer
        val context = DanmakuContext.create()
        context.mDisplayer = displayer
        val parser = BiliDanmakuParser()
            .setConfig(context)
            .setDisplayer(displayer)
            .load(dataSource)
        val danmakus = parser.getDanmakus() ?: return@withContext emptyList()
        val list = mutableListOf<AiDanmaku>()
        danmakus.forEachSync(object : IDanmakus.DefaultConsumer<BaseDanmaku>() {
            override fun accept(t: BaseDanmaku): Int {
                // 7/8/9 是高级/代码/基线弹幕，正文可能是动画 JSON，不适合作为评论文本分析。
                if (t.getType() in 7..9) return 0
                val text = t.text?.toString()?.trim().orEmpty()
                if (text.isNotBlank()) {
                    list += AiDanmaku(
                        text = text,
                        timeMs = t.getTime().coerceAtLeast(0),
                        type = t.getType(),
                    )
                }
                return 0
            }
        })
        list.sortedBy { it.timeMs }
    }

    private fun CommentReplyDto.toAiComment(isReply: Boolean): AiComment? {
        val message = content?.message?.trim().orEmpty()
        if (message.isBlank()) return null
        return AiComment(
            id = rpid?.toString() ?: rpid_str.orEmpty(),
            text = message,
            like = like ?: 0,
            createdAt = ctime ?: 0,
            replyCount = rcount ?: 0,
            isReply = isReply,
        )
    }

    // === 真实评论接口的最小 DTO，只保留分析需要的字段，不解析用户名/头像 ===

    @Serializable
    private data class CommentResponse(
        val code: Int = -1,
        val message: String = "",
        val data: CommentData? = null,
    )

    @Serializable
    private data class CommentData(
        val replies: List<CommentReplyDto>? = null,
        val page: CommentPageDto? = null,
    )

    @Serializable
    private data class CommentPageDto(
        val num: Int = 0,
        val size: Int = 0,
        val count: Int = 0,
    )

    @Serializable
    private data class CommentReplyDto(
        val rpid: Long? = null,
        val rpid_str: String? = null,
        val like: Long? = null,
        val ctime: Long? = null,
        val rcount: Long? = null,
        val content: CommentContentDto? = null,
        val replies: List<CommentReplyDto>? = null,
    )

    @Serializable
    private data class CommentContentDto(
        val message: String = "",
    )
}

/**
 * 仅供离线解析弹幕文本/时间使用的最小显示环境。
 *
 * BiliDanmakuParser 内部创建弹幕对象时需要 displayer 提供视口尺寸；这里不需要绘制，
 * 因此所有绘制/回收方法为空实现，不会启动渲染线程。
 */
private object AiDanmakuDisplayer : IDisplayer {
    override val width: Int = 1920
    override val height: Int = 1080
    override val density: Float = 1f
    override val densityDpi: Int = 160
    override val scaledDensity: Float = 1f
    override val slopPixel: Int = 0
    override val margin: Int = 0
    override val allMarginTop: Int = 0

    override fun draw(danmaku: BaseDanmaku) {}
    override fun recycle(danmaku: BaseDanmaku) {}
    override fun measure(danmaku: BaseDanmaku, fromWorkerThread: Boolean) {}
    override fun resetSlopPixel(factor: Float) {}
    override fun setDensities(density: Float, densityDpi: Int, scaledDensity: Float) {}
    override fun setSize(width: Int, height: Int) {}
    override fun setMargin(m: Int) {}
    override fun setAllMarginTop(m: Int) {}
    override fun clearTextHeightCache() {}
    override fun setTypeFace(typeface: DanmakuTypeface?) {}
    override fun setTransparency(alpha: Int) {}
    override fun setScaleTextSizeFactor(factor: Float) {}
    override fun setFakeBoldText(fakeBold: Boolean) {}
}
