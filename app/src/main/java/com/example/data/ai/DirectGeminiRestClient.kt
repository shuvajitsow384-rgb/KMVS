package com.example.data.ai

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

class GeminiApiHttpException(
    val httpCode: Int,
    val apiStatus: String?,
    val apiMessage: String,
    val modelName: String
) : Exception(
    buildString {
        append("HTTP ").append(httpCode)
        if (!apiStatus.isNullOrBlank()) append(" (").append(apiStatus).append(")")
        if (apiMessage.isNotBlank()) append(": ").append(apiMessage)
    }
)

sealed interface GeminiKeyTestResult {
    data class Success(val modelName: String, val latencyMs: Long) : GeminiKeyTestResult
    data class Failure(
        val httpCode: Int?,
        val summary: String,
        val technicalDetails: String
    ) : GeminiKeyTestResult
}

private data class GeminiPartDto(
    val text: String? = null,
    val thought: Boolean? = null
)

private data class GeminiContentDto(
    val role: String? = null,
    val parts: List<GeminiPartDto>? = null
)

private data class GeminiCandidateDto(
    val content: GeminiContentDto? = null,
    val finishReason: String? = null
)

private data class GeminiApiErrorBodyDto(
    val code: Int? = null,
    val message: String? = null,
    val status: String? = null
)

private data class GeminiResponseDto(
    val candidates: List<GeminiCandidateDto>? = null,
    val error: GeminiApiErrorBodyDto? = null
)

/**
 * Shared direct Gemini Developer API (`generativelanguage.googleapis.com`) client used ONLY when
 * the shop owner saves a free-tier API key in Settings → App & System.
 *
 * Security & quota guarantees:
 * - Sends API key strictly via the `x-goog-api-key` HTTP header (never in URL query params).
 * - Dedicated [OkHttpClient] with NO logging interceptor and `retryOnConnectionFailure(false)`.
 * - Single attempt per call — zero automatic retries on HTTP 429 or any other failure.
 * - Redacts the API key from all error messages and technical details.
 */
class DirectGeminiRestClient(
    private val httpClient: OkHttpClient = defaultHttpClient
) {

    fun streamGenerateContent(
        apiKey: String,
        modelName: String,
        systemInstruction: String,
        contents: List<Map<String, Any>>,
        maxOutputTokens: Int,
        temperature: Double = 0.25
    ): Flow<String> = flow {
        val payload = buildRequestJson(
            systemInstruction = systemInstruction,
            contents = contents,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            modelName = modelName
        )
        val url = "${AiServiceConfig.GEMINI_API_BASE_URL}/${modelName}:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .addHeader("Accept", "text/event-stream")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val rawErr = response.body?.string().orEmpty().take(4096)
                    val (status, message) = parseApiErrorBody(rawErr, apiKey)
                    throw GeminiApiHttpException(
                        httpCode = response.code,
                        apiStatus = status,
                        apiMessage = message,
                        modelName = modelName
                    )
                }

                val body = response.body ?: throw IOException("Empty response body from Gemini API")
                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (contentType.contains("event-stream")) {
                    body.charStream().buffered().use { reader ->
                        readSseStream(reader) { chunkJson ->
                            currentCoroutineContext().ensureActive()
                            val delta = extractTextFromResponseJson(chunkJson)
                            if (delta.isNotEmpty()) {
                                emit(delta)
                            }
                        }
                    }
                } else {
                    val fullJson = body.string()
                    val text = extractTextFromResponseJson(fullJson)
                    if (text.isNotEmpty()) {
                        emit(text)
                    }
                }
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        }
    }.flowOn(Dispatchers.IO)

    suspend fun generateStructuredJson(
        apiKey: String,
        modelName: String,
        systemInstruction: String,
        prompt: String,
        responseSchema: Map<String, Any>,
        maxOutputTokens: Int = 1024,
        temperature: Double = 0.1,
        timeoutMs: Long = AiServiceConfig.VOICE_PRIMARY_TIMEOUT_MS
    ): String = withContext(Dispatchers.IO) {
        val contents = listOf(
            mapOf(
                "role" to "user",
                "parts" to listOf(mapOf("text" to prompt))
            )
        )
        val payload = buildRequestJson(
            systemInstruction = systemInstruction,
            contents = contents,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature,
            modelName = modelName,
            responseMimeType = "application/json",
            responseSchema = responseSchema
        )
        val url = "${AiServiceConfig.GEMINI_API_BASE_URL}/${modelName}:generateContent"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        withTimeout(timeoutMs) {
            val call = httpClient.newCall(request)
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val rawErr = response.body?.string().orEmpty().take(4096)
                        val (status, message) = parseApiErrorBody(rawErr, apiKey)
                        throw GeminiApiHttpException(
                            httpCode = response.code,
                            apiStatus = status,
                            apiMessage = message,
                            modelName = modelName
                        )
                    }
                    val bodyStr = response.body?.string().orEmpty()
                    extractTextFromResponseJson(bodyStr).trim()
                }
            } catch (ce: CancellationException) {
                call.cancel()
                throw ce
            }
        }
    }

    /**
     * Sends a tiny 1-token ping (`"Reply OK"`) to verify that the user's pasted API key is valid
     * and has quota on [modelName]. Never retries automatically; always redacts the key.
     */
    suspend fun testApiKey(
        rawKey: String,
        modelName: String = AiServiceConfig.PRIMARY_FAST_MODEL,
        timeoutMs: Long = 15_000L
    ): GeminiKeyTestResult = withContext(Dispatchers.IO) {
        val apiKey = AiServiceConfig.sanitizeUserApiKey(rawKey)
            ?: return@withContext GeminiKeyTestResult.Failure(
                httpCode = null,
                summary = "Please paste a valid Gemini API key first.",
                technicalDetails = "Empty or placeholder API key"
            )

        val startMs = System.currentTimeMillis()
        val payload = buildRequestJson(
            systemInstruction = "Reply with OK only.",
            contents = listOf(
                mapOf(
                    "role" to "user",
                    "parts" to listOf(mapOf("text" to "OK"))
                )
            ),
            maxOutputTokens = 16,
            temperature = 0.0,
            modelName = modelName
        )
        val url = "${AiServiceConfig.GEMINI_API_BASE_URL}/${modelName}:generateContent"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            withTimeout(timeoutMs) {
                val call = httpClient.newCall(request)
                try {
                    call.execute().use { response ->
                        val latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        if (!response.isSuccessful) {
                            val rawErr = response.body?.string().orEmpty().take(2048)
                            val (status, message) = parseApiErrorBody(rawErr, apiKey)
                            val summary = when (response.code) {
                                400, 401, 403 -> "Invalid or restricted API key (HTTP ${response.code})."
                                404 -> "Model not found: $modelName (HTTP 404)."
                                429 -> "Free-tier rate limit or quota reached (HTTP 429)."
                                else -> "Connection failed (HTTP ${response.code})."
                            }
                            val detail = buildString {
                                append("HTTP ").append(response.code)
                                if (!status.isNullOrBlank()) append(" (").append(status).append(")")
                                append(" • Model: ").append(modelName)
                                if (message.isNotBlank()) append("\n").append(message)
                            }
                            return@withTimeout GeminiKeyTestResult.Failure(
                                httpCode = response.code,
                                summary = summary,
                                technicalDetails = AiServiceConfig.redactForLog(detail, apiKey)
                            )
                        }
                        GeminiKeyTestResult.Success(modelName = modelName, latencyMs = latencyMs)
                    }
                } catch (ce: CancellationException) {
                    call.cancel()
                    throw ce
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val detail = AiServiceConfig.redactForLog(
                "${e.javaClass.simpleName}: ${AiServiceConfig.combinedCauseMessage(e)}",
                apiKey
            )
            GeminiKeyTestResult.Failure(
                httpCode = null,
                summary = "Network or timeout error while testing key.",
                technicalDetails = detail
            )
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val moshi: Moshi by lazy {
            Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
        }

        private val mapAdapter: JsonAdapter<Map<String, Any>> by lazy {
            val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
            moshi.adapter(type)
        }

        private val responseAdapter: JsonAdapter<GeminiResponseDto> by lazy {
            moshi.adapter(GeminiResponseDto::class.java)
        }

        // Dedicated OkHttpClient with NO logging interceptor and retryOnConnectionFailure = false
        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build()
        }

        internal fun buildRequestJson(
            systemInstruction: String,
            contents: List<Map<String, Any>>,
            maxOutputTokens: Int,
            temperature: Double,
            modelName: String,
            responseMimeType: String? = null,
            responseSchema: Map<String, Any>? = null
        ): String {
            val genConfig = LinkedHashMap<String, Any>().apply {
                put("temperature", temperature)
                put("maxOutputTokens", maxOutputTokens)
                if (!responseMimeType.isNullOrBlank()) {
                    put("responseMimeType", responseMimeType)
                }
                if (responseSchema != null) {
                    put("responseSchema", responseSchema)
                }
                val lowerModel = modelName.lowercase(Locale.ROOT)
                when {
                    lowerModel.contains("flash-lite") && lowerModel.contains("gemini-3") -> {
                        put("thinkingConfig", mapOf("thinkingLevel" to "MINIMAL"))
                    }
                    lowerModel.contains("gemini-3") || lowerModel.contains("gemini-4") -> {
                        put("thinkingConfig", mapOf("thinkingLevel" to "LOW"))
                    }
                }
            }
            val payload = LinkedHashMap<String, Any>().apply {
                if (systemInstruction.isNotBlank()) {
                    put(
                        "systemInstruction",
                        mapOf("parts" to listOf(mapOf("text" to systemInstruction)))
                    )
                }
                put("contents", contents)
                put("generationConfig", genConfig)
            }
            return mapAdapter.toJson(payload)
        }

        internal suspend fun readSseStream(
            reader: BufferedReader,
            onDataJson: suspend (String) -> Unit
        ) {
            val eventBuffer = StringBuilder()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) {
                    if (eventBuffer.isNotEmpty()) {
                        val payload = eventBuffer.toString().trim()
                        eventBuffer.setLength(0)
                        if (payload.isNotEmpty() && payload != "[DONE]") {
                            onDataJson(payload)
                        }
                    }
                } else if (line.startsWith("data:")) {
                    val data = line.removePrefix("data:").trim()
                    if (eventBuffer.isNotEmpty()) eventBuffer.append('\n')
                    eventBuffer.append(data)
                }
            }
            if (eventBuffer.isNotEmpty()) {
                val payload = eventBuffer.toString().trim()
                if (payload.isNotEmpty() && payload != "[DONE]") {
                    onDataJson(payload)
                }
            }
        }

        internal fun extractTextFromResponseJson(rawJson: String): String {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return ""
            return try {
                val parsed = responseAdapter.fromJson(trimmed) ?: return ""
                val parts = parsed.candidates?.firstOrNull()?.content?.parts.orEmpty()
                buildString {
                    for (part in parts) {
                        if (part.thought == true) continue
                        val text = part.text
                        if (!text.isNullOrEmpty()) append(text)
                    }
                }
            } catch (_: Exception) {
                ""
            }
        }

        internal fun parseApiErrorBody(
            rawBody: String,
            secretKeyToRedact: String? = null
        ): Pair<String?, String> {
            val trimmed = rawBody.trim()
            if (trimmed.isEmpty()) return null to "Empty error body"
            return try {
                val parsed = responseAdapter.fromJson(trimmed)
                val err = parsed?.error
                val status = err?.status?.trim()?.takeIf { it.isNotEmpty() }
                val message = AiServiceConfig.redactForLog(
                    err?.message?.trim()?.takeIf { it.isNotEmpty() } ?: trimmed,
                    secretKeyToRedact
                ).take(320)
                status to message
            } catch (_: Exception) {
                null to AiServiceConfig.redactForLog(trimmed, secretKeyToRedact).take(320)
            }
        }
    }
}
