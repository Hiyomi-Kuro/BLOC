package cn.a10miaomiao.bilimiao.compose.ai

import com.a10miaomiao.bilimiao.comm.ai.analysis.AiActionRepository
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeRepository
import com.a10miaomiao.bilimiao.comm.ai.knowledge.KnowledgeType
import com.a10miaomiao.bilimiao.comm.ai.knowledge.VideoKnowledgeInput
import com.a10miaomiao.bilimiao.comm.db.createAiDatabase
import com.a10miaomiao.bilimiao.comm.platform.PlatformContext
import com.a10miaomiao.bilimiao.comm.platform.PlatformProviders
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiDatabaseIntegrationTest {
    private lateinit var root: File

    @BeforeTest
    fun setup() {
        root = Files.createTempDirectory("bloc-ai-db-test").toFile()
        PlatformProviders.context = object : PlatformContext {
            override val filesDirPath: String = root.absolutePath
            override val cacheDirPath: String = File(root, "cache").apply { mkdirs() }.absolutePath
            override val appName: String = "BLOC-Test"
            override val platformContext: Any get() = this

            override fun readFileText(relativePath: String): String? =
                File(root, relativePath).takeIf { it.exists() }?.readText()

            override fun writeFileText(relativePath: String, content: String) {
                val file = File(root, relativePath)
                file.parentFile?.mkdirs()
                file.writeText(content)
            }

            override fun readFileBytes(relativePath: String): ByteArray? =
                File(root, relativePath).takeIf { it.exists() }?.readBytes()

            override fun writeFileBytes(relativePath: String, bytes: ByteArray) {
                val file = File(root, relativePath)
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
            }

            override fun deleteFile(relativePath: String): Boolean =
                File(root, relativePath).delete()
        }
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun defaultActionsInitializeOnlyOnceAndCanBeRestored() = runBlocking {
        val db = createAiDatabase()
        try {
            val first = AiActionRepository(db)
            val actions = first.awaitLoaded()
            assertEquals(7, actions.size)
            assertTrue(actions.all { it.isBuiltin })

            val deleted = actions.first()
            first.delete(deleted.id)
            assertEquals(6, first.awaitLoaded().size)

            // 模拟重启：新的仓库实例不会重新生成被删除的默认按钮。
            val second = AiActionRepository(db)
            assertEquals(6, second.awaitLoaded().size)
            assertFalse(second.awaitLoaded().any { it.id == deleted.id })

            val restored = second.restoreDefaultTemplates()
            assertEquals(1, restored)
            assertEquals(7, second.awaitLoaded().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun knowledgeSaveDeduplicatesVideoAndSearchWorks() = runBlocking {
        val db = createAiDatabase()
        try {
            val repo = KnowledgeRepository(db)
            val input = VideoKnowledgeInput(
                videoId = "12345",
                bvid = "BV1test",
                title = "肠道菌群与炎症性肠病",
                description = "一个测试视频",
                author = "测试UP",
                progressMs = 330_000,
            )
            val first = repo.saveVideo(input, tags = listOf("医学", "肠道"))
            val second = repo.saveVideo(input.copy(personalNote = "补充笔记"), tags = emptyList())
            assertEquals(first.id, second.id)
            assertEquals(1, repo.getByVideo("12345").count { it.type == KnowledgeType.VIDEO })
            assertTrue(second.content.contains("补充笔记"))

            val note = repo.createItem(
                type = KnowledgeType.NOTE,
                title = "治疗笔记",
                content = "关于炎症性肠病治疗的记录",
                sourceVideoId = "12345",
                sourceVideoTitle = input.title,
                timestampMs = 330_000,
                tags = listOf("医学"),
            )
            val hits = repo.searchScored("炎症性肠病治疗")
            assertTrue(hits.any { it.item.id == note.id })

            val cards = repo.createReviewCards(note, listOf("Q1" to "A1", "Q2" to "A2"))
            assertEquals(2, cards.size)
            val reviewed = repo.reviewCard(cards.first(), grade = 2)
            assertEquals(1, reviewed.reviewCount)
            assertTrue(repo.getReviewCards(dueOnly = false).any { it.id == reviewed.id })

            val backup = repo.createBackupJson()
            assertTrue(backup.contains("bloc-ai-backup"))
            val backupPath = repo.saveBackupToFile()
            assertTrue(repo.readExportFile(backupPath)!!.contains(input.title))
            val markdownPath = repo.saveMarkdownToFile()
            assertTrue(repo.readExportFile(markdownPath)!!.contains("治疗笔记"))
        } finally {
            db.close()
        }
    }
}
