package cn.a10miaomiao.bilimiao.compose.ai

import com.a10miaomiao.bilimiao.comm.ai.context.AiComment
import com.a10miaomiao.bilimiao.comm.ai.context.AiDanmaku
import com.a10miaomiao.bilimiao.comm.ai.context.AiPreprocessor
import com.a10miaomiao.bilimiao.comm.ai.core.AiErrorKind
import com.a10miaomiao.bilimiao.comm.ai.core.AiException
import com.a10miaomiao.bilimiao.comm.ai.core.AiSourceScope
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeItem
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeSearchEngine
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType
import com.a10miaomiao.bilimiao.comm.ai.knowledge.ReviewCard
import com.a10miaomiao.bilimiao.comm.ai.knowledge.ReviewScheduler
import com.a10miaomiao.bilimiao.comm.ai.prompt.PromptTemplateEngine
import com.a10miaomiao.bilimiao.comm.ai.prompt.PromptVariables
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiLogicTest {

    @Test
    fun promptVariablesAreRenderedAndMissingAreReported() {
        val prompt = "标题：{{video_title}}，评论：{{comments}}"
        val validation = PromptTemplateEngine.validate(
            prompt = prompt,
            values = mapOf(
                PromptVariables.VIDEO_TITLE to "测试视频",
                PromptVariables.COMMENTS to "",
            ),
            scope = AiSourceScope.COMMENTS,
        )
        assertFalse(validation.isValid)
        assertTrue(validation.errors.any { "comments" in it })

        val rendered = PromptTemplateEngine.render(
            "{{video_title}} / {{unknown}}",
            mapOf(PromptVariables.VIDEO_TITLE to "标题"),
        )
        assertEquals("标题 / {{unknown}}", rendered.text)
        assertEquals(setOf("unknown"), rendered.unknownVariables)
    }

    @Test
    fun promptScopeMismatchIsRejected() {
        val validation = PromptTemplateEngine.validate(
            prompt = "{{danmaku}}",
            values = mapOf(PromptVariables.DANMAKU to "00:01 hello"),
            scope = AiSourceScope.COMMENTS,
        )
        assertFalse(validation.isValid)
        assertTrue(validation.errors.any { "弹幕" in it })
    }

    @Test
    fun preprocessorDeduplicatesAndFiltersSpam() {
        val comments = listOf(
            AiComment("1", "这是一个有价值的观点", like = 5),
            AiComment("2", "这是一个有价值的观点", like = 10),
            AiComment("3", "加群领取福利 http://spam.example", like = 100),
            AiComment("4", "？？？", like = 1),
            AiComment("5", "@某位用户 这个说法需要核实", like = 2),
        )
        val cleaned = AiPreprocessor.cleanComments(comments)
        assertEquals(2, cleaned.size)
        assertEquals("这是一个有价值的观点", cleaned[0].text)
        assertEquals(10, cleaned[0].like)
        assertTrue(cleaned.any { "@用户" in it.text })
    }

    @Test
    fun preprocessorBuildsRealTimestampIndex() {
        val result = AiPreprocessor.prepare(
            comments = listOf(AiComment("1", "一条评论", like = 1)),
            danmaku = listOf(
                AiDanmaku("第一次", 1_500),
                AiDanmaku("第二次", 2_000),
                AiDanmaku("第一次", 3_000),
            ),
            scope = AiSourceScope.BOTH,
            commentPages = 1,
            commentTotal = 100,
        )
        assertEquals(2, result.danmakuParsed)
        assertTrue(1000L in result.validTimestampsMs)
        assertTrue(2000L in result.validTimestampsMs)
        assertTrue(result.sourceSummary.contains("实际获取评论 1 条"))
    }

    @Test
    fun realDanmakuParserExtractsTextAndTimestamps() {
        val xml = """
            <i>
              <d p="1.5,1,25,16777215,1422201084,0,057075e9,757076900">第一条弹幕</d>
              <d p="12.0,1,25,16777215,1422201084,0,057075e9,757076901">第二条弹幕</d>
            </i>
        """.trimIndent().encodeToByteArray()
        runBlocking {
            val parsed = com.a10miaomiao.bilimiao.comm.ai.context.AiVideoDataSource().parseDanmakuXml(xml)
            assertEquals(2, parsed.size)
            assertEquals("第一条弹幕", parsed[0].text)
            assertEquals(1_500L, parsed[0].timeMs)
            assertEquals(12_000L, parsed[1].timeMs)
        }
    }

    @Test
    fun knowledgeSearchFindsChinesePartialTerms() {
        val items = listOf(
            KnowledgeItem(
                id = "1",
                type = KnowledgeType.NOTE,
                title = "肠道菌群与炎症性肠病",
                content = "饮食、免疫和治疗方案的笔记",
                tags = listOf("医学", "肠道"),
                updatedAt = 100,
            ),
            KnowledgeItem(
                id = "2",
                type = KnowledgeType.VIDEO_SUMMARY,
                title = "Kotlin Multiplatform 入门",
                content = "Compose Multiplatform 与共享业务逻辑",
                tags = listOf("Kotlin"),
                updatedAt = 200,
            ),
        )
        val hits = KnowledgeSearchEngine.search(items, "炎症性肠病治疗")
        assertTrue(hits.isNotEmpty())
        assertEquals("1", hits.first().item.id)
        assertTrue(hits.first().matchedTerms.isNotEmpty())

        val kotlinHits = KnowledgeSearchEngine.search(items, "Kotlin 共享逻辑")
        assertTrue(kotlinHits.any { it.item.id == "2" })
    }

    @Test
    fun reviewSchedulerGrowsGoodInterval() {
        val card = ReviewCard(
            id = "c1",
            question = "Q",
            answer = "A",
            ease = 2.5,
            intervalDays = 4,
            reviewCount = 2,
        )
        val good = ReviewScheduler.schedule(card, grade = 2, now = 1_000_000)
        assertTrue(good.intervalDays >= 4)
        assertTrue(good.dueAt > 1_000_000)
        assertEquals(3, good.reviewCount)

        val again = ReviewScheduler.schedule(card, grade = 0, now = 1_000_000)
        assertEquals(0, again.intervalDays)
        assertEquals(1_000_000 + 10 * 60 * 1000L, again.dueAt)
        assertTrue(again.ease < card.ease)
    }

    @Test
    fun httpErrorsMapToReadableKinds() {
        assertEquals(
            AiErrorKind.AUTH,
            AiException.fromHttpStatus(401, "{\"error\":{\"message\":\"invalid key\"}}").kind,
        )
        assertEquals(
            AiErrorKind.RATE_LIMIT,
            AiException.fromHttpStatus(429, "{}").kind,
        )
        assertTrue(AiException.fromHttpStatus(400, "maximum context length exceeded").retryable.not())
    }
}
