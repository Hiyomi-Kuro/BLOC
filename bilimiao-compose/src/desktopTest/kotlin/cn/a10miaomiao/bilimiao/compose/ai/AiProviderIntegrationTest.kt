package cn.a10miaomiao.bilimiao.compose.ai

import com.a10miaomiao.bilimiao.comm.ai.core.AiHttpClient
import com.a10miaomiao.bilimiao.comm.ai.core.AiMessage
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderConfig
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderType
import com.a10miaomiao.bilimiao.comm.ai.core.AiRequest
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import com.a10miaomiao.bilimiao.comm.ai.core.AiStreamEvent
import com.a10miaomiao.bilimiao.comm.ai.provider.OpenCodeGoProvider
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 用本地假服务验证 Provider 的真实 HTTP/SSE 行为。
 * 不依赖外部 API Key，也不把任何密钥写入仓库。
 */
class AiProviderIntegrationTest {
    private lateinit var server: HttpServer
    private var port: Int = 0
    private var lastSessionHeader = ""
    private var lastAuthHeader = ""
    private var lastPath = ""

    @BeforeTest
    fun setup() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            lastPath = exchange.requestURI.path
            lastSessionHeader = exchange.requestHeaders.getFirst("x-opencode-session").orEmpty()
            lastAuthHeader = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val body = exchange.requestBody.readBytes().decodeToString()
            when {
                exchange.requestURI.path.endsWith("/models") -> respondJson(
                    exchange,
                    """{"object":"list","data":[{"id":"mock-model","name":"Mock Model","context_window":8192,"max_output_tokens":1024}]}""",
                )
                exchange.requestURI.path.endsWith("/usage") -> respondJson(
                    exchange,
                    """{"usage":{"rolling":{"status":"ok","percent":20,"resetsAt":"2026-01-01T00:00:00Z"},"weekly":{"status":"ok","percent":40,"resetsAt":"2026-01-02T00:00:00Z"},"monthly":{"status":"ok","percent":60,"resetsAt":"2026-02-01T00:00:00Z"}}}""",
                )
                body.contains("\"stream\":true") -> respondSse(exchange)
                exchange.requestHeaders.getFirst("X-Test-Unauthorized") == "1" -> respondJson(
                    exchange,
                    """{"error":{"message":"invalid key"}}""",
                    status = 401,
                )
                else -> respondJson(
                    exchange,
                    """{"model":"mock-model","choices":[{"message":{"content":"非流式回答"},"finish_reason":"stop"}],"usage":{"prompt_tokens":4,"completion_tokens":3,"total_tokens":7}}""",
                )
            }
        }
        server.start()
        port = server.address.port
    }

    @AfterTest
    fun tearDown() {
        server.stop(0)
    }

    private fun provider() = OpenCodeGoProvider(
        config = AiProviderConfig(
            type = AiProviderType.OPENCODE_GO,
            baseUrl = "http://127.0.0.1:$port",
            apiKey = "test-key",
            userAgent = "BLOC-AI-Test/1.0",
            sessionId = "ses_test_123",
            timeoutSeconds = 20,
            retryCount = 1,
        ),
        http = AiHttpClient(),
    )

    @Test
    fun openCodeGoProviderUsesDocumentedPathsHeadersAndStreaming() = runBlocking {
        val events = provider().generateStream(
            AiRequest(
                model = "mock-model",
                messages = listOf(AiMessage(AiRole.USER, "你好")),
                sessionId = "ses_test_123",
                stream = true,
            )
        ).toList()
        assertEquals("/openai/v1/chat/completions", lastPath)
        assertEquals("Bearer test-key", lastAuthHeader)
        assertEquals("ses_test_123", lastSessionHeader)
        val text = events.filterIsInstance<AiStreamEvent.Delta>().joinToString("") { it.text }
        assertEquals("你好", text)
        val completed = events.filterIsInstance<AiStreamEvent.Completed>().single()
        assertEquals("你好", completed.fullText)
        assertEquals(3L, completed.usage.totalTokens)
    }

    @Test
    fun modelsAndUsageEndpointsAreParsed() = runBlocking {
        val provider = provider()
        val models = provider.getModels()
        assertEquals("mock-model", models.single().id)
        assertEquals(8192, models.single().contextTokens)
        assertEquals("/v1/models", lastPath)

        val usage = provider.getUsage()
        assertEquals(20, usage?.rolling?.percent)
        assertEquals(60, usage?.monthly?.percent)
        assertEquals("/v1/usage", lastPath)
    }

    @Test
    fun nonStreamingResponseIsParsed() = runBlocking {
        val response = provider().generate(
            AiRequest(
                model = "mock-model",
                messages = listOf(AiMessage(AiRole.USER, "你好")),
                sessionId = "ses_test_123",
            )
        )
        assertEquals("非流式回答", response.content)
        assertEquals(7L, response.usage.totalTokens)
    }

    @Test
    fun http401IsMappedToAuthError() = runBlocking {
        // 用独立 server 返回 401，确保错误分类不依赖真实外部服务。
        val errorServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        errorServer.createContext("/") { exchange ->
            respondJson(exchange, """{"error":{"message":"invalid key"}}""", status = 401)
        }
        errorServer.start()
        try {
            val errorProvider = OpenCodeGoProvider(
                config = AiProviderConfig(
                    type = AiProviderType.OPENCODE_GO,
                    baseUrl = "http://127.0.0.1:${errorServer.address.port}",
                    apiKey = "bad-key",
                    userAgent = "BLOC-AI-Test/1.0",
                    sessionId = "ses_test_error",
                    timeoutSeconds = 10,
                    retryCount = 0,
                ),
                http = AiHttpClient(),
            )
            val events = errorProvider.generateStream(
                AiRequest(
                    model = "mock-model",
                    messages = listOf(AiMessage(AiRole.USER, "hi")),
                    sessionId = "ses_test_error",
                    stream = true,
                )
            ).toList()
            val failure = events.filterIsInstance<AiStreamEvent.Failed>().single()
            assertEquals("AUTH", failure.error.kind.name)
        } finally {
            errorServer.stop(0)
        }
    }

    private fun respondJson(exchange: HttpExchange, body: String, status: Int = 200) {
        val bytes = body.encodeToByteArray()
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun respondSse(exchange: HttpExchange) {
        exchange.responseHeaders.add("Content-Type", "text/event-stream")
        exchange.sendResponseHeaders(200, 0)
        exchange.responseBody.use { output ->
            output.write(
                """
                data: {"choices":[{"delta":{"content":"你"}}]}

                data: {"choices":[{"delta":{"content":"好"}}]}

                data: {"usage":{"prompt_tokens":1,"completion_tokens":2,"total_tokens":3}}

                data: [DONE]

                """.trimIndent().encodeToByteArray()
            )
            output.flush()
        }
    }
}
