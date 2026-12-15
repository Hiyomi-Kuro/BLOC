package com.a10miaomiao.bilimiao.comm.ai.provider

import com.a10miaomiao.bilimiao.comm.ai.core.AiConnectionTest
import com.a10miaomiao.bilimiao.comm.ai.core.AiErrorKind
import com.a10miaomiao.bilimiao.comm.ai.core.AiException
import com.a10miaomiao.bilimiao.comm.ai.core.AiHttpClient
import com.a10miaomiao.bilimiao.comm.ai.core.AiModel
import com.a10miaomiao.bilimiao.comm.ai.core.AiProvider
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderConfig
import com.a10miaomiao.bilimiao.comm.ai.core.AiProviderType
import com.a10miaomiao.bilimiao.comm.ai.core.AiRequest
import com.a10miaomiao.bilimiao.comm.ai.core.AiResponse
import com.a10miaomiao.bilimiao.comm.ai.core.AiRole
import com.a10miaomiao.bilimiao.comm.ai.core.AiStreamEvent
import com.a10miaomiao.bilimiao.comm.ai.core.AiUsage
import com.a10miaomiao.bilimiao.comm.ai.core.AiUsageMeter
import com.a10miaomiao.bilimiao.comm.ai.core.AiUsageSnapshot
import com.a10miaomiao.bilimiao.comm.ai.core.isRetryableHttpStatus
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * OpenAI Chat Completions 兼容实现。
 *
 * OpenCode Go 和普通 OpenAI 兼容服务共用请求/流式解析逻辑，只有 URL 与额外请求头不同。
 */
abstract class BaseOpenAiProvider(
    protected val config: AiProviderConfig,
    private val http: AiHttpClient,
) : AiProvider {

    protected open val extraHeaders: Map<String, String> = emptyMap()

    abstract override val type: AiProviderType

    protected abstract fun chatUrl(): String
    protected abstract fun modelsUrl(): String
    protected open fun usageUrl(): String? = null

    protected fun requireUsableKey() {
        if (config.apiKey.isBlank() && !isLocalEndpoint(config.baseUrl)) {
            throw AiException.notConfigured(
                "请先在「设置 → AI 设置」填写 API Key（本地 localhost 服务可为空）"
            )
        }
    }

    protected fun headers(): Map<String, String> = buildMap {
        if (config.apiKey.isNotBlank()) {
            put(HttpHeaders.Authorization, "Bearer ${config.apiKey}")
        }
        put(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        put(HttpHeaders.Accept, "application/json")
        put(HttpHeaders.UserAgent, config.userAgent.ifBlank { AiHttpClient.USER_AGENT })
        putAll(extraHeaders)
    }

    protected fun requestBody(request: AiRequest, stream: Boolean): String = buildJsonObject {
        put("model", request.model)
        put(
            "messages",
            buildJsonArray {
                request.messages.forEach { message ->
                    add(
                        buildJsonObject {
                            put("role", message.role.wireName)
                            put("content", message.content)
                        }
                    )
                }
            }
        )
        request.temperature?.let { put("temperature", it) }
        request.maxTokens?.let { put("max_tokens", it) }
        put("stream", stream)
        if (stream) {
            put(
                "stream_options",
                buildJsonObject { put("include_usage", true) }
            )
        }
        request.extraBody.forEach { (key, value) ->
            put(key, value)
        }
    }.toString()

    override suspend fun generate(request: AiRequest): AiResponse {
        requireUsableKey()
        var lastError: AiException? = null
        val attempts = config.retryCount.coerceIn(0, 4) + 1
        repeat(attempts) { attempt ->
            try {
                return generateOnce(request)
            } catch (e: CancellationException) {
                throw e
            } catch (throwable: Throwable) {
                val error = if (throwable is AiException) throwable
                else AiException.fromThrowable(throwable, "AI 请求")
                lastError = error
                val canRetry = error.retryable && attempt < attempts - 1
                if (!canRetry) throw error
                delay(900L * (attempt + 1))
            }
        }
        throw lastError ?: AiException(AiErrorKind.UNKNOWN, "AI 请求失败")
    }

    private suspend fun generateOnce(request: AiRequest): AiResponse {
        val response = http.client.post(chatUrl()) {
            headers().forEach { (key, value) -> header(key, value) }
            contentType(ContentType.Application.Json)
            setBody(requestBody(request, stream = false))
            timeout {
                requestTimeoutMillis = config.timeoutSeconds * 1000L
                connectTimeoutMillis = 30_000
                socketTimeoutMillis = config.timeoutSeconds * 1000L
            }
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw AiException.fromHttpStatus(response.status.value, text)
        }
        val root = parseJsonObject(text)
        val content = extractCompletionContent(root)
        val usage = extractUsage(root)
        val finishReason = extractFinishReason(root)
        if (content.isBlank() && root["error"] != null) {
            throw AiException(AiErrorKind.SERVER, sanitizeErrorMessage(root))
        }
        return AiResponse(
            content = content,
            model = root.string("model") ?: request.model,
            usage = usage,
            finishReason = finishReason,
        )
    }

    override fun generateStream(request: AiRequest): Flow<AiStreamEvent> = flow {
        requireUsableKey()
        val attempts = config.retryCount.coerceIn(0, 4) + 1
        var lastError: AiException? = null
        repeat(attempts) { attempt ->
            var emittedDelta = false
            var fullText = StringBuilder()
            var usage = AiUsage()
            try {
                emit(AiStreamEvent.Started(request.model))
                var finished = false
                http.client.preparePost(chatUrl()) {
                    headers().forEach { (key, value) -> header(key, value) }
                    contentType(ContentType.Application.Json)
                    setBody(requestBody(request, stream = true))
                    timeout {
                        requestTimeoutMillis = config.timeoutSeconds * 1000L
                        connectTimeoutMillis = 30_000
                        socketTimeoutMillis = config.timeoutSeconds * 1000L
                    }
                }.execute { response ->
                    if (response.status.value !in 200..299) {
                        val body = response.bodyAsText()
                        throw AiException.fromHttpStatus(response.status.value, body)
                    }
                    val contentType = response.headers[HttpHeaders.ContentType].orEmpty()
                    if ("text/event-stream" !in contentType.lowercase()) {
                        // 某些兼容服务忽略 stream 参数，直接返回普通 JSON。
                        val body = response.bodyAsText()
                        val root = parseJsonObject(body)
                        val content = extractCompletionContent(root)
                        if (content.isNotEmpty()) {
                            fullText.append(content)
                            emittedDelta = true
                            emit(AiStreamEvent.Delta(content))
                        }
                        usage = extractUsage(root)
                        emit(AiStreamEvent.UsageEvent(usage))
                        return@execute
                    }
                    val channel = response.bodyAsChannel()
                    while (true) {
                        val line = channel.readUTF8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val payload = line.removePrefix("data:").trim()
                        if (payload.isBlank()) continue
                        if (payload == "[DONE]") {
                            finished = true
                            break
                        }
                        val root = runCatching { parseJsonObject(payload) }.getOrNull()
                            ?: continue
                        if (root["error"] != null) {
                            val message = sanitizeErrorMessage(root)
                            throw AiException(
                                kind = when {
                                    "context" in message.lowercase() -> AiErrorKind.CONTEXT_TOO_LONG
                                    "rate" in message.lowercase() || "quota" in message.lowercase() ->
                                        AiErrorKind.RATE_LIMIT
                                    else -> AiErrorKind.SERVER
                                },
                                message = message,
                                retryable = "rate" in message.lowercase(),
                            )
                        }
                        val delta = extractDeltaContent(root)
                        if (delta.isNotEmpty()) {
                            emittedDelta = true
                            fullText.append(delta)
                            emit(AiStreamEvent.Delta(delta))
                        }
                        val parsedUsage = extractUsage(root)
                        if (!parsedUsage.isZero) {
                            usage = parsedUsage
                        }
                        if (finished) break
                    }
                }
                emit(
                    AiStreamEvent.Completed(
                        fullText = fullText.toString(),
                        usage = usage,
                    )
                )
                return@flow
            } catch (e: CancellationException) {
                throw e
            } catch (throwable: Throwable) {
                val error = if (throwable is AiException) throwable
                else AiException.fromThrowable(throwable, "AI 流式请求")
                lastError = error
                val canRetry = error.retryable && !emittedDelta && attempt < attempts - 1
                if (!canRetry) {
                    emit(AiStreamEvent.Failed(error))
                    return@flow
                }
                delay(900L * (attempt + 1))
            }
        }
        lastError?.let { emit(AiStreamEvent.Failed(it)) }
    }

    override suspend fun getModels(): List<AiModel> = fetchModels()

    protected suspend fun fetchModels(method: String = "GET"): List<AiModel> {
        requireUsableKey()
        val response = http.client.request(modelsUrl()) {
            this.method = io.ktor.http.HttpMethod.parse(method)
            headers().forEach { (key, value) -> header(key, value) }
            timeout {
                requestTimeoutMillis = config.timeoutSeconds * 1000L
                connectTimeoutMillis = 30_000
                socketTimeoutMillis = config.timeoutSeconds * 1000L
            }
        }
        val body = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw AiException.fromHttpStatus(response.status.value, body, "获取模型列表")
        }
        return parseModels(body)
    }

    override suspend fun getUsage(): AiUsageSnapshot? {
        val url = usageUrl() ?: return null
        requireUsableKey()
        val response = http.client.request(url) {
            this.method = io.ktor.http.HttpMethod.Get
            headers().forEach { (key, value) -> header(key, value) }
            timeout {
                requestTimeoutMillis = config.timeoutSeconds * 1000L
                connectTimeoutMillis = 30_000
                socketTimeoutMillis = config.timeoutSeconds * 1000L
            }
        }
        val body = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw AiException.fromHttpStatus(response.status.value, body, "查询用量")
        }
        return runCatching {
            val root = Json.parseToJsonElement(body).jsonObject
            val usage = root["usage"]?.jsonObject ?: return null
            AiUsageSnapshot(
                rolling = parseUsageMeter(usage["rolling"]),
                weekly = parseUsageMeter(usage["weekly"]),
                monthly = parseUsageMeter(usage["monthly"]),
            )
        }.getOrNull()
    }

    override suspend fun testConnection(modelId: String?): AiConnectionTest {
        val models = fetchModels()
        val selected = modelId?.takeIf { it.isNotBlank() }
            ?: models.firstOrNull()?.id
        var reply: String? = null
        var usage: AiUsage? = null
        if (selected != null) {
            val response = generate(
                AiRequest(
                    model = selected,
                    messages = listOf(
                        com.a10miaomiao.bilimiao.comm.ai.core.AiMessage(
                            role = AiRole.USER,
                            content = "请只回复四个字：连接成功",
                        )
                    ),
                    sessionId = config.sessionId,
                    temperature = 0.0,
                    maxTokens = 32,
                )
            )
            reply = response.content
            usage = response.usage
        }
        return AiConnectionTest(
            models = models,
            modelReply = reply,
            usage = usage,
            message = if (selected == null) {
                "连接成功，但服务没有返回可选模型"
            } else {
                "连接成功，模型 ${selected} 已返回响应"
            },
        )
    }

    // === 解析辅助 ===

    protected fun parseJsonObject(text: String): JsonObject {
        return try {
            Json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            throw AiException(
                AiErrorKind.PARSE,
                "服务返回的不是有效 JSON（前 120 字符）：${text.take(120)}",
                cause = e,
            )
        }
    }

    private fun extractCompletionContent(root: JsonObject): String {
        val choices = root["choices"] as? JsonArray ?: return ""
        val first = choices.firstOrNull()?.let { it as? JsonObject } ?: return ""
        val message = first["message"] as? JsonObject
        if (message != null) {
            return contentToString(message["content"])
        }
        val delta = first["delta"] as? JsonObject ?: return ""
        return contentToString(delta["content"])
    }

    private fun extractDeltaContent(root: JsonObject): String {
        val choices = root["choices"] as? JsonArray ?: return ""
        val first = choices.firstOrNull()?.let { it as? JsonObject } ?: return ""
        val delta = first["delta"] as? JsonObject ?: first["message"] as? JsonObject ?: return ""
        return contentToString(delta["content"])
    }

    private fun contentToString(value: JsonElement?): String = when (value) {
        null -> ""
        is JsonPrimitive -> value.contentOrNull.orEmpty()
        is JsonArray -> value.joinToString("") { item ->
            when (item) {
                is JsonPrimitive -> item.contentOrNull.orEmpty()
                is JsonObject -> item.string("text").orEmpty()
                else -> ""
            }
        }
        else -> ""
    }

    private fun extractFinishReason(root: JsonObject): String? {
        val choices = root["choices"] as? JsonArray ?: return null
        return (choices.firstOrNull() as? JsonObject)?.string("finish_reason")
    }

    private fun extractUsage(root: JsonObject): AiUsage {
        val usage = root["usage"] as? JsonObject ?: return AiUsage()
        val input = usage.long("prompt_tokens") ?: usage.long("input_tokens") ?: 0L
        val output = usage.long("completion_tokens") ?: usage.long("output_tokens") ?: 0L
        val total = usage.long("total_tokens") ?: (input + output)
        val cost = usage.double("cost") ?: root.double("cost")
        val allowance = (root["opencode"] as? JsonObject)
            ?.let { it["allowance"] as? JsonObject }
            ?.int("percent")
        return AiUsage(
            inputTokens = input,
            outputTokens = output,
            totalTokens = total,
            cost = cost,
            allowancePercent = allowance,
        )
    }

    private fun parseModels(body: String): List<AiModel> {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull()
        val array = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] as? JsonArray)
                ?: (root["models"] as? JsonArray)
                ?: (root["items"] as? JsonArray)
                ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val id = obj.string("id") ?: obj.string("model") ?: obj.string("name") ?: return@mapNotNull null
            val limit = obj["limit"] as? JsonObject
            val topProvider = obj["top_provider"] as? JsonObject
            AiModel(
                id = id,
                name = obj.string("name") ?: obj.string("display_name") ?: id,
                contextTokens = obj.int("context_length")
                    ?: obj.int("context_window")
                    ?: obj.int("context")
                    ?: limit?.int("context"),
                maxOutputTokens = obj.int("max_output_tokens")
                    ?: obj.int("max_completion_tokens")
                    ?: limit?.int("output")
                    ?: topProvider?.int("max_completion_tokens"),
                description = obj.string("description").orEmpty(),
                supportsStreaming = obj.boolean("supports_streaming") ?: true,
            )
        }.distinctBy { it.id }
    }

    private fun parseUsageMeter(value: JsonElement?): AiUsageMeter? {
        val obj = value as? JsonObject ?: return null
        return AiUsageMeter(
            status = obj.string("status").orEmpty(),
            percent = obj.int("percent") ?: 0,
            resetsAt = obj.string("resetsAt").orEmpty(),
        )
    }

    private fun sanitizeErrorMessage(root: JsonObject): String {
        val error = root["error"]
        val raw = when (error) {
            is JsonObject -> error.string("message").orEmpty()
            is JsonPrimitive -> error.contentOrNull.orEmpty()
            null -> root.string("message").orEmpty()
            else -> error.toString()
        }
        return com.a10miaomiao.bilimiao.comm.ai.core.sanitizeAiErrorText(raw)
            .ifBlank { "服务返回错误" }
    }

    private fun isLocalEndpoint(url: String): Boolean {
        val lower = url.lowercase()
        return "localhost" in lower || "127.0.0.1" in lower || "10.0.2.2" in lower
    }
}

// === JSON 小工具 ===

internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.long(key: String): Long? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()

internal fun JsonObject.double(key: String): Double? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()

internal fun JsonObject.boolean(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
