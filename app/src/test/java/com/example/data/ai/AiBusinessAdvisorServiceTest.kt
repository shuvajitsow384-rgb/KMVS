package com.example.data.ai

import com.example.data.model.Product
import com.example.util.PnlCalculations
import com.example.util.PnlTimeRange
import com.google.firebase.ai.type.ThinkingLevel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AiBusinessAdvisorServiceTest {

    @After
    fun tearDown() {
        AiServiceConfig.setUserGeminiApiKeyForTest(null)
    }

    private fun emptyTodaySnapshot() = PnlCalculations.buildSnapshot(
        period = PnlTimeRange.TODAY,
        sales = emptyList(),
        allSaleItems = emptyList(),
        products = emptyList(),
        expenses = emptyList(),
        stockOutEntries = emptyList(),
        customers = emptyList(),
        suppliers = emptyList(),
        ledgerEntries = emptyList(),
        employees = emptyList(),
        salaryDues = emptyList(),
        salaryPayments = emptyList(),
        employeeAdvances = emptyList(),
        nowMillis = 1_700_000_000_000L
    )

    @Test
    fun `extractRetryAfterSeconds parses fractional seconds and rounds up`() {
        val raw429 = """
            You exceeded your current quota, please check your plan and billing details. For more information on this error, head to: https://ai.google.dev/gemini-api/docs/rate-limits. To monitor your current usage, head to: https://ai.dev/rate-limit.
            * Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 5, model: gemini-3.8-flash
            Please retry in 12.905677702s.
        """.trimIndent()

        assertEquals(13, AiBusinessAdvisorService.extractRetryAfterSeconds(raw429))
    }

    @Test
    fun `extractRetryAfterSeconds clamps extreme values to 60s max and returns null when absent`() {
        assertEquals(3, AiBusinessAdvisorService.extractRetryAfterSeconds("Please retry in 0.4s."))
        assertEquals(60, AiBusinessAdvisorService.extractRetryAfterSeconds("retryAfter: 240s"))
        assertNull(AiBusinessAdvisorService.extractRetryAfterSeconds("This model is currently experiencing high demand."))
        assertNull(AiBusinessAdvisorService.extractRetryAfterSeconds(null))
    }

    @Test
    fun `classifyAiFailure maps prepayment credit billing and 429 quota errors to friendly bilingual line with redacted technicalDetails`() {
        val billingError = RuntimeException("Your prepayment credits are depleted. Visit https://console.cloud.google.com/billing")
        val enBilling = AiBusinessAdvisorService.classifyAiFailure(
            e = billingError,
            isBn = false,
            hasSavedAdvice = true,
            nowMillis = 1_000L
        )
        assertEquals(AiAdvisorErrorKind.QUOTA_OR_BILLING, enBilling.kind)
        assertEquals(0, enBilling.retryAfterSeconds)
        assertTrue(enBilling.message.contains("AI is resting, showing offline summary"))
        assertTrue(enBilling.message.contains("বিশ্রামে"))
        assertFalse(enBilling.message.contains("prepayment", ignoreCase = true))
        assertFalse(enBilling.message.contains("depleted", ignoreCase = true))
        assertTrue(enBilling.technicalDetails.contains("prepayment", ignoreCase = true))

        val http429 = GeminiApiHttpException(
            httpCode = 429,
            apiStatus = "RESOURCE_EXHAUSTED",
            apiMessage = "Quota exceeded for key=AIzaSyTestLeak99999999999999",
            modelName = AiServiceConfig.PRIMARY_FAST_MODEL
        )
        val bnQuota = AiBusinessAdvisorService.classifyAiFailure(
            e = http429,
            isBn = true,
            hasSavedAdvice = false,
            nowMillis = 1_000L,
            secretKeyToRedact = "AIzaSyTestLeak99999999999999"
        )
        assertEquals(AiAdvisorErrorKind.QUOTA_OR_BILLING, bnQuota.kind)
        assertEquals(0, bnQuota.retryAfterSeconds)
        assertTrue(bnQuota.message.contains("AI is resting, showing offline summary"))
        assertTrue(bnQuota.message.contains("বিশ্রামে"))
        assertFalse(bnQuota.message.contains("429"))
        assertTrue(bnQuota.technicalDetails.contains("HTTP 429"))
        assertTrue(bnQuota.technicalDetails.contains("RESOURCE_EXHAUSTED"))
        assertFalse(bnQuota.technicalDetails.contains("AIzaSyTestLeak"))
    }

    @Test
    fun `classifyAiFailure maps HTTP 404 model not found and includes model name in technicalDetails`() {
        val modelEx = GeminiApiHttpException(
            httpCode = 404,
            apiStatus = "NOT_FOUND",
            apiMessage = "models/gemini-bad-name is not found for API version v1beta",
            modelName = "gemini-bad-name"
        )
        val modelError = AiBusinessAdvisorService.classifyAiFailure(
            e = modelEx,
            isBn = false,
            hasSavedAdvice = false,
            nowMillis = 2_000L
        )
        assertEquals(AiAdvisorErrorKind.MODEL_NOT_FOUND, modelError.kind)
        assertEquals(0, modelError.retryAfterSeconds)
        assertTrue(modelError.message.contains("AI is resting, showing offline summary"))
        assertTrue(modelError.technicalDetails.contains("HTTP 404"))
        assertTrue(modelError.technicalDetails.contains("Model not found: gemini-bad-name"))
    }

    @Test
    fun `classifyAiFailure maps App Check 403 errors with App Check hint in technicalDetails`() {
        val appCheckEx = RuntimeException("HTTP 403 Firebase App Check attestation failed (placeholder token)")
        val appCheckError = AiBusinessAdvisorService.classifyAiFailure(
            e = appCheckEx,
            isBn = false,
            hasSavedAdvice = false,
            nowMillis = 3_000L
        )
        assertEquals(AiAdvisorErrorKind.APP_CHECK, appCheckError.kind)
        assertEquals(0, appCheckError.retryAfterSeconds)
        assertTrue(appCheckError.message.contains("AI is resting, showing offline summary"))
        assertTrue(appCheckError.technicalDetails.contains("HTTP 403"))
        assertTrue(appCheckError.technicalDetails.contains("App Check", ignoreCase = true))
    }

    @Test
    fun `classifyAiFailure maps auth errors and redacts active user key and arbitrary secrets`() {
        val secret = "custom-secret-token-987654"
        AiServiceConfig.setUserGeminiApiKeyForTest(secret)
        val authError = AiBusinessAdvisorService.classifyAiFailure(
            e = RuntimeException("HTTP 401 Unauthorized: invalid token $secret"),
            isBn = false,
            hasSavedAdvice = false,
            nowMillis = 3_000L
        )
        assertEquals(AiAdvisorErrorKind.AUTH, authError.kind)
        assertEquals(0, authError.retryAfterSeconds)
        assertFalse(authError.message.contains(secret))
        assertFalse(authError.technicalDetails.contains(secret))
        assertTrue(authError.technicalDetails.contains("[REDACTED_KEY]"))
    }

    @Test
    fun `classifyAiFailure maps network and timeout errors cleanly with zero cooldown`() {
        val wrappedNetwork = RuntimeException(
            "Request failed",
            java.net.UnknownHostException("Unable to resolve host generativelanguage.googleapis.com")
        )
        val networkError = AiBusinessAdvisorService.classifyAiFailure(
            e = wrappedNetwork,
            isBn = false,
            hasSavedAdvice = false,
            nowMillis = 4_000L
        )
        assertEquals(AiAdvisorErrorKind.NETWORK, networkError.kind)
        assertEquals(0, networkError.retryAfterSeconds)
        assertTrue(networkError.message.contains("No internet connection"))
        assertTrue(networkError.technicalDetails.contains("UnknownHostException") || networkError.technicalDetails.contains("generativelanguage"))

        val timeoutError = AiBusinessAdvisorService.classifyAiFailure(
            e = java.net.SocketTimeoutException("Read timed out"),
            isBn = false,
            hasSavedAdvice = false,
            nowMillis = 4_000L
        )
        assertEquals(AiAdvisorErrorKind.TIMEOUT, timeoutError.kind)
        assertEquals(0, timeoutError.retryAfterSeconds)
        assertTrue(timeoutError.message.contains("No internet connection"))
    }

    @Test
    fun `DirectGeminiRestClient streams SSE chunks via x-goog-api-key header and skips thought parts`() = runTest {
        val callCount = AtomicInteger(0)
        var capturedUrl = ""
        var capturedHeaderKey: String? = null
        val fakeKey = "AIzaSyDirectTestKey1234567890"

        val sseBody = """
            data: {"candidates":[{"content":{"parts":[{"text":"Internal thought","thought":true},{"text":"Hello "}]}}]}

            data: {"candidates":[{"content":{"parts":[{"text":"shop owner!"}]}}]}

        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                callCount.incrementAndGet()
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedHeaderKey = req.header("x-goog-api-key")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .addHeader("Content-Type", "text/event-stream")
                    .body(sseBody.toResponseBody("text/event-stream".toMediaType()))
                    .build()
            }
            .build()

        val restClient = DirectGeminiRestClient(httpClient = client)
        val chunks = restClient.streamGenerateContent(
            apiKey = fakeKey,
            modelName = AiServiceConfig.PRIMARY_FAST_MODEL,
            systemInstruction = "Be concise",
            contents = listOf(mapOf("role" to "user", "parts" to listOf(mapOf("text" to "Hi")))),
            maxOutputTokens = 128
        ).toList()

        assertEquals(1, callCount.get())
        assertTrue(capturedUrl.contains("generativelanguage.googleapis.com/v1beta/models/${AiServiceConfig.PRIMARY_FAST_MODEL}:streamGenerateContent"))
        assertFalse("API key must NOT appear in URL", capturedUrl.contains(fakeKey))
        assertEquals(fakeKey, capturedHeaderKey)
        assertEquals(listOf("Hello ", "shop owner!"), chunks)
    }

    @Test
    fun `DirectGeminiRestClient testApiKey returns Success on 200 and redacted Failure on 429 without retry`() = runTest {
        val callCount = AtomicInteger(0)
        val fakeKey = "AIzaSyTestPingSecret123456789"

        val okClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                callCount.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"candidates":[{"content":{"parts":[{"text":"OK"}]}}]}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val okResult = DirectGeminiRestClient(okClient).testApiKey(fakeKey)
        assertTrue(okResult is GeminiKeyTestResult.Success)
        assertEquals(1, callCount.get())

        val failCalls = AtomicInteger(0)
        val failClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                failCalls.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(429)
                    .message("Too Many Requests")
                    .body("""{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota hit for $fakeKey"}}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val failResult = DirectGeminiRestClient(failClient).testApiKey(fakeKey) as GeminiKeyTestResult.Failure
        assertEquals(1, failCalls.get())
        assertEquals(429, failResult.httpCode)
        assertFalse(failResult.technicalDetails.contains(fakeKey))
        assertTrue(failResult.technicalDetails.contains("[REDACTED_KEY]"))
    }

    @Test
    fun `DirectGeminiRestClient generateStructuredJson sends responseSchema and x-goog-api-key header in a single attempt`() = runTest {
        val callCount = AtomicInteger(0)
        var capturedUrl = ""
        var capturedHeaderKey: String? = null
        var capturedRequestBody = ""
        val fakeKey = "AIzaSyVoiceFreeKey1234567890"
        val escapedJson = "{\\\"items\\\":[{\\\"productId\\\":\\\"p_sugar\\\",\\\"spokenClause\\\":\\\"2 kg chini\\\",\\\"quantity\\\":2.0}]}"
        val apiResponse = """{"candidates":[{"content":{"parts":[{"text":"$escapedJson"}]}}]}"""

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                callCount.incrementAndGet()
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedHeaderKey = req.header("x-goog-api-key")
                val sink = okio.Buffer()
                req.body?.writeTo(sink)
                capturedRequestBody = sink.readUtf8()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(apiResponse.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val restClient = DirectGeminiRestClient(client)
        val rawJson = restClient.generateStructuredJson(
            apiKey = fakeKey,
            modelName = AiServiceConfig.PRIMARY_FAST_MODEL,
            systemInstruction = "Parse voice order to JSON",
            prompt = "2 kg chini",
            responseSchema = mapOf("type" to "OBJECT")
        )

        assertEquals(1, callCount.get())
        assertTrue(capturedUrl.endsWith("/${AiServiceConfig.PRIMARY_FAST_MODEL}:generateContent"))
        assertFalse("API key must NOT be in URL", capturedUrl.contains(fakeKey))
        assertEquals(fakeKey, capturedHeaderKey)
        assertTrue(capturedRequestBody.contains("\"responseMimeType\":\"application/json\""))
        assertTrue(capturedRequestBody.contains("\"responseSchema\""))
        assertTrue(rawJson.contains("p_sugar"))
    }

    @Test
    fun `streamAdvice streams chunks skipping null thought-only chunks in a single attempt`() = runTest {
        val callCount = AtomicInteger(0)
        var capturedPrompt = ""
        val fakeBackend = object : AdvisorAiStreamBackend {
            override fun streamPrompt(prompt: String): Flow<String?> = flow {
                callCount.incrementAndGet()
                capturedPrompt = prompt
                emit(null)
                emit("")
                emit("Hello ")
                emit("shop owner!")
            }

            override fun streamChat(history: List<Pair<String, String>>, question: String): Flow<String?> =
                error("Unexpected chat call")
        }

        val service = AiBusinessAdvisorService(
            modelName = AiServiceConfig.PRIMARY_FAST_MODEL,
            backend = fakeBackend
        )

        val states = service.streamAdvice(
            snapshot = emptyTodaySnapshot(),
            period = PnlTimeRange.TODAY,
            isBn = false
        ).toList()

        assertEquals(1, callCount.get())
        assertTrue(capturedPrompt.contains("TOTALS:"))
        assertTrue(capturedPrompt.contains("TOP 10 LOW-STOCK ITEMS:"))
        assertEquals(AiAdvisorUiState.Loading, states.first())
        val streamingStates = states.filterIsInstance<AiAdvisorUiState.Streaming>()
        assertEquals(listOf("Hello ", "Hello shop owner!"), streamingStates.map { it.partialText })
        val finalState = states.last() as AiAdvisorUiState.Success
        assertEquals("Hello shop owner!", finalState.adviceText)
    }

    @Test
    fun `HTTP 429 quota error does not retry and returns friendly message plus redacted technicalDetails`() = runTest {
        val callCount = AtomicInteger(0)
        val fakeBackend = object : AdvisorAiStreamBackend {
            override fun streamPrompt(prompt: String): Flow<String?> = flow {
                callCount.incrementAndGet()
                throw GeminiApiHttpException(
                    httpCode = 429,
                    apiStatus = "RESOURCE_EXHAUSTED",
                    apiMessage = "Free tier quota exceeded token=secret_abc_999",
                    modelName = AiServiceConfig.PRIMARY_FAST_MODEL
                )
            }

            override fun streamChat(history: List<Pair<String, String>>, question: String): Flow<String?> =
                error("Unexpected chat call")
        }

        val service = AiBusinessAdvisorService(
            modelName = AiServiceConfig.PRIMARY_FAST_MODEL,
            backend = fakeBackend
        )

        val states = service.streamAdvice(
            snapshot = emptyTodaySnapshot(),
            period = PnlTimeRange.TODAY,
            isBn = false
        ).toList()

        assertEquals("Must NOT retry on HTTP 429", 1, callCount.get())
        val err = states.last() as AiAdvisorUiState.Error
        assertEquals(AiAdvisorErrorKind.QUOTA_OR_BILLING, err.kind)
        assertEquals(0, err.retryAfterSeconds)
        assertTrue(err.message.contains("AI is resting, showing offline summary"))
        assertTrue(err.technicalDetails.contains("HTTP 429"))
        assertTrue(err.technicalDetails.contains(AiServiceConfig.PRIMARY_FAST_MODEL))
        assertFalse("Technical details must redact tokens", err.technicalDetails.contains("secret_abc_999"))
    }

    @Test
    fun `sanitizeUserApiKey and maskApiKeyForPreview handle placeholders whitespace and masking`() {
        assertNull(AiServiceConfig.sanitizeUserApiKey(""))
        assertNull(AiServiceConfig.sanitizeUserApiKey("   \n  "))
        assertNull(AiServiceConfig.sanitizeUserApiKey("GEMINI_API_KEY_DEFAULT_VALUE"))
        assertEquals("AIzaSyRealKey1234567890", AiServiceConfig.sanitizeUserApiKey("  AIzaSyRealKey1234567890\n"))
        assertEquals("AIzaSy••••7890", AiServiceConfig.maskApiKeyForPreview("AIzaSyRealKey1234567890"))
    }

    @Test
    fun `recommendedFastThinkingLevel matches model capabilities to avoid HTTP 400`() {
        assertEquals(ThinkingLevel.MINIMAL, AiServiceConfig.recommendedFastThinkingLevel("gemini-3.5-flash-lite"))
        assertEquals(ThinkingLevel.LOW, AiServiceConfig.recommendedFastThinkingLevel("gemini-4-hydrogen"))
        assertEquals(ThinkingLevel.LOW, AiServiceConfig.recommendedFastThinkingLevel("gemini-3.8-flash"))
        assertEquals(ThinkingLevel.LOW, AiServiceConfig.recommendedFastThinkingLevel("gemini-4-argon"))
    }

    @Test
    fun `advisor model uses Flash-Lite and tight token and 30-minute cache constants`() {
        assertEquals("gemini-3.5-flash-lite", AiServiceConfig.PRIMARY_FAST_MODEL)
        assertEquals(AiServiceConfig.PRIMARY_FAST_MODEL, AiBusinessAdvisorService.PRIMARY_MODEL_NAME)
        assertEquals(AiServiceConfig.FALLBACK_MODEL, AiBusinessAdvisorService.FALLBACK_MODEL_NAME)
        assertEquals(30, AiBusinessAdvisorService.ADVISOR_CACHE_TTL_MINUTES)
        assertEquals(30L * 60L * 1000L, AiBusinessAdvisorService.ADVISOR_CACHE_TTL_MS)
        assertTrue(AiBusinessAdvisorService.ADVISOR_MAX_OUTPUT_TOKENS <= 1024)
        assertTrue(AiBusinessAdvisorService.CHAT_MAX_OUTPUT_TOKENS <= 512)
    }

    @Test
    fun `checkCacheThrottle enforces 30 minute rate limit per period unless bypassed`() {
        val generatedAt = 10_000_000L
        val tenMinLater = generatedAt + (10L * 60L * 1000L)
        val freshState = AiBusinessAdvisorService.checkCacheThrottle(
            generatedAtMillis = generatedAt,
            adviceText = "Cached advice",
            nowMillis = tenMinLater
        )
        assertTrue(freshState.hasFreshCache)
        assertFalse(freshState.canAutoCall)
        assertEquals(20, freshState.remainingMinutes)

        val thirtyMinLater = generatedAt + (30L * 60L * 1000L)
        val expiredState = AiBusinessAdvisorService.checkCacheThrottle(
            generatedAtMillis = generatedAt,
            adviceText = "Cached advice",
            nowMillis = thirtyMinLater
        )
        assertFalse(expiredState.hasFreshCache)
        assertTrue(expiredState.canAutoCall)
        assertEquals(0, expiredState.remainingMinutes)
    }

    @Test
    fun `AiServiceConfig detects App Check errors accurately and redacts secrets from logs`() {
        assertTrue(AiServiceConfig.isAppCheckFailure(RuntimeException("App attestation failed (403)")))
        assertFalse(AiServiceConfig.isAppCheckFailure(RuntimeException("Quota exceeded (429)")))
        assertFalse(AiServiceConfig.isAppCheckFailure(java.net.UnknownHostException("offline")))

        val voiceMsg = AiServiceConfig.voiceUnavailableMessage(isBn = false)
        assertEquals("AI is unavailable right now, using basic matching.", voiceMsg)

        val redacted = AiServiceConfig.redactForLog(
            "Request failed for https://example.com?key=AIzaSyDummySecretValue1234567890&token=abc123"
        )
        assertFalse(redacted.contains("AIzaSyDummySecretValue1234567890"))
        assertFalse(redacted.contains("abc123"))
        assertTrue(redacted.contains("[REDACTED"))
    }

    @Test
    fun `formatShortTimestamp and formatTimeHHmm format expected strings`() {
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 12, 14, 5, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        assertEquals("12 Dec, 2:05 pm", com.example.ui.screens.StorePreferences.formatShortTimestamp(cal.timeInMillis))
        assertEquals("14:05", com.example.ui.screens.StorePreferences.formatTimeHHmm(cal.timeInMillis))
        assertEquals("", com.example.ui.screens.StorePreferences.formatTimeHHmm(0L))
    }

    @Test
    fun `validateUserApiKeyForCloudSync accepts AIza and AQ formats and rejects invalid lengths`() {
        assertEquals(
            "AIzaSyValidFreeKey1234567890",
            AiServiceConfig.validateUserApiKeyForCloudSync("  AIzaSyValidFreeKey1234567890 \n ")
        )
        assertEquals(
            "AQ.Ab8RN6SampleValidKey123456ruKQ",
            AiServiceConfig.validateUserApiKeyForCloudSync("AQ.Ab8RN6SampleValidKey123456ruKQ")
        )
        assertNull(AiServiceConfig.validateUserApiKeyForCloudSync("short_key"))
        assertNull(AiServiceConfig.validateUserApiKeyForCloudSync("A".repeat(257)))
        assertNull(AiServiceConfig.validateUserApiKeyForCloudSync("YOUR_GEMINI_API_KEY"))

        val redactedAq = AiServiceConfig.redactForLog("Failed using AQ.Ab8RN6SampleSecretKey123456ruKQ on server")
        assertFalse(redactedAq.contains("AQ.Ab8RN6SampleSecretKey123456ruKQ"))
        assertTrue(redactedAq.contains("[REDACTED_KEY]"))
    }

    @Test
    fun `GeminiKeyCloudSyncManager buildCloudPayload enforces exact Firestore schema keys`() {
        val sentinelTs = "SERVER_TS_SENTINEL"
        val full = GeminiKeyCloudSyncManager.buildCloudPayload(
            rawKey = "  AQ.Ab8RN6ValidKeyForSync1234ruKQ  ",
            updatedByEmail = "  ShuvajitSow384@GMAIL.com ",
            updatedByName = "  Store Owner  ",
            updatedAtValue = sentinelTs
        )
        assertEquals(
            setOf("geminiApiKey", "updatedAt", "updatedByEmail", "updatedByName"),
            full.keys
        )
        assertEquals("AQ.Ab8RN6ValidKeyForSync1234ruKQ", full["geminiApiKey"])
        assertEquals("shuvajitsow384@gmail.com", full["updatedByEmail"])
        assertEquals("Store Owner", full["updatedByName"])
        assertEquals(sentinelTs, full["updatedAt"])

        // Blank optional fields are omitted (never written as null)
        val minimal = GeminiKeyCloudSyncManager.buildCloudPayload(
            rawKey = "AIzaSyMinimalPayload1234567890",
            updatedByEmail = "   ",
            updatedByName = null,
            updatedAtValue = sentinelTs
        )
        assertEquals(setOf("geminiApiKey", "updatedAt"), minimal.keys)
    }

    @Test
    fun `GeminiKeyCloudSyncManager decideRemoteSnapshotAction handles live sync, one-time Admin migration, offline cache, and remote clear`() {
        val localKey = "AQ.Ab8RN6PhoneLocalKey12345678ruKQ"
        val cloudKey = "AIzaSyCloudSyncedKey1234567890ABCD"

        // 1. Incoming cloud document applies to both Admin and Staff
        val applyAction = GeminiKeyCloudSyncManager.decideRemoteSnapshotAction(
            snapshot = RemoteGeminiKeySnapshot(
                exists = true,
                apiKey = cloudKey,
                updatedByEmail = "owner@example.com",
                updatedByName = "Owner",
                updatedAtMs = 1_700_000_000_000L,
                isFromCache = false
            ),
            currentState = GeminiKeyState(),
            isAdminOrOwner = false
        )
        assertTrue(applyAction is RemoteSnapshotAction.ApplyCloudKey)
        assertEquals(cloudKey, (applyAction as RemoteSnapshotAction.ApplyCloudKey).apiKey)

        // 2. Empty cache-only snapshot is NoOp (offline resilience)
        val cacheEmptyAction = GeminiKeyCloudSyncManager.decideRemoteSnapshotAction(
            snapshot = RemoteGeminiKeySnapshot(exists = false, isFromCache = true),
            currentState = GeminiKeyState(activeKey = cloudKey, source = GeminiKeySource.CLOUD_SYNCED),
            isAdminOrOwner = false
        )
        assertEquals(RemoteSnapshotAction.NoOp, cacheEmptyAction)

        // 3. Authoritative empty server snapshot on Admin with pre-existing local key triggers one-time migration
        val migrateAction = GeminiKeyCloudSyncManager.decideRemoteSnapshotAction(
            snapshot = RemoteGeminiKeySnapshot(exists = false, isFromCache = false),
            currentState = GeminiKeyState(activeKey = localKey, source = GeminiKeySource.LOCAL_ONLY),
            isAdminOrOwner = true,
            alreadyAutoMigratedKey = null
        )
        assertEquals(RemoteSnapshotAction.AutoMigrateLocalKey(localKey), migrateAction)

        // 4. Does not re-trigger migration for the same key once already attempted
        val noRepeatAction = GeminiKeyCloudSyncManager.decideRemoteSnapshotAction(
            snapshot = RemoteGeminiKeySnapshot(exists = false, isFromCache = false),
            currentState = GeminiKeyState(activeKey = localKey, source = GeminiKeySource.LOCAL_ONLY),
            isAdminOrOwner = true,
            alreadyAutoMigratedKey = localKey
        )
        assertEquals(RemoteSnapshotAction.NoOp, noRepeatAction)

        // 5. Authoritative empty server snapshot clears previously CLOUD_SYNCED key on Tablet
        val clearSyncedAction = GeminiKeyCloudSyncManager.decideRemoteSnapshotAction(
            snapshot = RemoteGeminiKeySnapshot(exists = false, isFromCache = false),
            currentState = GeminiKeyState(activeKey = cloudKey, source = GeminiKeySource.CLOUD_SYNCED),
            isAdminOrOwner = true
        )
        assertEquals(RemoteSnapshotAction.ClearLocalSyncedKey, clearSyncedAction)

        // 6. Non-admin Staff never auto-migrates and clears local key if server doc is absent
        val staffClearAction = GeminiKeyCloudSyncManager.decideRemoteSnapshotAction(
            snapshot = RemoteGeminiKeySnapshot(exists = false, isFromCache = false),
            currentState = GeminiKeyState(activeKey = localKey, source = GeminiKeySource.LOCAL_ONLY),
            isAdminOrOwner = false
        )
        assertEquals(RemoteSnapshotAction.ClearLocalSyncedKey, staffClearAction)
    }
}

