package com.example.data.ai

import android.util.Log
import com.example.util.PnlSnapshot
import com.example.util.PnlTimeRange
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import kotlin.math.ceil

enum class AiAdvisorErrorKind {
    QUOTA_OR_BILLING,
    RATE_LIMIT,
    MODEL_NOT_FOUND,
    AUTH,
    HIGH_DEMAND,
    TIMEOUT,
    APP_CHECK,
    NETWORK,
    SERVICE_CONFIG,
    GENERAL
}

data class AdvisorCacheThrottleState(
    val hasFreshCache: Boolean,
    val remainingMinutes: Int,
    val generatedAtMillis: Long
) {
    val canAutoCall: Boolean get() = !hasFreshCache
}

sealed interface AiAdvisorUiState {
    data object Idle : AiAdvisorUiState
    data object Loading : AiAdvisorUiState
    data class Streaming(val partialText: String) : AiAdvisorUiState
    data class Success(val adviceText: String, val generatedAtMillis: Long) : AiAdvisorUiState
    data class Error(
        val message: String,
        val kind: AiAdvisorErrorKind = AiAdvisorErrorKind.GENERAL,
        val retryAfterSeconds: Int = 0,
        val failedAtMillis: Long = System.currentTimeMillis(),
        val technicalDetails: String = ""
    ) : AiAdvisorUiState {
        fun remainingCooldownSeconds(nowMillis: Long = System.currentTimeMillis()): Int {
            if (retryAfterSeconds <= 0) return 0
            val elapsedMillis = (nowMillis - failedAtMillis).coerceAtLeast(0L)
            val remainingMillis = (retryAfterSeconds * 1000L) - elapsedMillis
            if (remainingMillis <= 0L) return 0
            return ceil(remainingMillis / 1000.0).toInt().coerceAtLeast(0)
        }
    }
}

/**
 * Abstraction for streaming text chunks from Firebase AI Logic so [AiBusinessAdvisorService]
 * can be unit-tested cleanly on the JVM while using `Firebase.ai` in production.
 */
internal interface AdvisorAiStreamBackend {
    fun streamPrompt(prompt: String): Flow<String?>
    fun streamChat(history: List<Pair<String, String>>, question: String): Flow<String?>
}

private class HybridAdvisorAiStreamBackend(
    private val modelName: String,
    private val systemInstructionText: String,
    private val advisorMaxOutputTokens: Int,
    private val chatMaxOutputTokens: Int,
    private val userApiKeyProvider: () -> String? = { AiServiceConfig.getUserGeminiApiKey() },
    private val restClient: DirectGeminiRestClient = DirectGeminiRestClient()
) : AdvisorAiStreamBackend {

    private fun buildModel(maxTokens: Int): GenerativeModel =
        AiServiceConfig.createGenerativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.25f
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    thinkingLevel = AiServiceConfig.recommendedFastThinkingLevel(modelName)
                }
            },
            systemInstruction = content {
                text(systemInstructionText)
            }
        )

    // Lazily initialized so Firebase.ai is never evaluated at class construction time.
    private val advisorModel: GenerativeModel by lazy { buildModel(advisorMaxOutputTokens) }
    private val chatModel: GenerativeModel by lazy { buildModel(chatMaxOutputTokens) }

    override fun streamPrompt(prompt: String): Flow<String?> = flow {
        val userKey = userApiKeyProvider()
        if (!userKey.isNullOrBlank()) {
            val contents = listOf(
                mapOf(
                    "role" to "user",
                    "parts" to listOf(mapOf("text" to prompt))
                )
            )
            restClient.streamGenerateContent(
                apiKey = userKey,
                modelName = modelName,
                systemInstruction = systemInstructionText,
                contents = contents,
                maxOutputTokens = advisorMaxOutputTokens,
                temperature = 0.25
            ).collect { chunk ->
                emit(chunk)
            }
        } else {
            advisorModel.generateContentStream(prompt).collect { chunk ->
                emit(chunk.text)
            }
        }
    }

    override fun streamChat(history: List<Pair<String, String>>, question: String): Flow<String?> = flow {
        val userKey = userApiKeyProvider()
        if (!userKey.isNullOrBlank()) {
            val contents = buildList<Map<String, Any>> {
                history.forEach { (role, text) ->
                    add(
                        mapOf(
                            "role" to role,
                            "parts" to listOf(mapOf("text" to text))
                        )
                    )
                }
                add(
                    mapOf(
                        "role" to "user",
                        "parts" to listOf(mapOf("text" to question))
                    )
                )
            }
            restClient.streamGenerateContent(
                apiKey = userKey,
                modelName = modelName,
                systemInstruction = systemInstructionText,
                contents = contents,
                maxOutputTokens = chatMaxOutputTokens,
                temperature = 0.25
            ).collect { chunk ->
                emit(chunk)
            }
        } else {
            val chatHistory: List<Content> = history.map { (role, text) ->
                content(role = role) { text(text) }
            }
            val chat = chatModel.startChat(history = chatHistory)
            chat.sendMessageStream(question).collect { chunk ->
                emit(chunk.text)
            }
        }
    }
}

/**
 * Streams AI Business Advisor strategy and Ask AI follow-up chat.
 *
 * - When the shop owner saves a free-tier Gemini API key in Settings → App & System, routes
 *   directly through [DirectGeminiRestClient] (`x-goog-api-key` header, single attempt, zero
 *   auto-retries).
 * - Otherwise routes through **Firebase AI Logic** (`Firebase.ai`) + App Check.
 *
 * Uses one single default model constant ([AiServiceConfig.PRIMARY_FAST_MODEL]), compact prompts,
 * and tight output token caps.
 */
class AiBusinessAdvisorService internal constructor(
    private val modelName: String = AiServiceConfig.PRIMARY_FAST_MODEL,
    private val backend: AdvisorAiStreamBackend = HybridAdvisorAiStreamBackend(
        modelName = modelName,
        systemInstructionText = SYSTEM_INSTRUCTION_TEXT,
        advisorMaxOutputTokens = ADVISOR_MAX_OUTPUT_TOKENS,
        chatMaxOutputTokens = CHAT_MAX_OUTPUT_TOKENS
    )
) {
    constructor() : this(modelName = AiServiceConfig.PRIMARY_FAST_MODEL)

    /**
     * Runs a single Firebase AI Logic request when explicitly triggered by the user tapping
     * "AI Boost" (or "Refresh anyway"). Never retries automatically on failure (including 429).
     */
    fun streamAdvice(
        snapshot: PnlSnapshot,
        period: PnlTimeRange,
        isBn: Boolean,
        hasSavedAdvice: Boolean = false,
        report: AdvisorIntelligenceReport? = null
    ): Flow<AiAdvisorUiState> = flow {
        emit(AiAdvisorUiState.Loading)
        val prompt = buildAdvisorPrompt(
            snapshot = snapshot,
            period = period,
            isBn = isBn,
            report = report
        )
        executeSingleAttemptStream(
            isBn = isBn,
            hasSavedAdvice = hasSavedAdvice,
            chunkFlowProvider = { backend.streamPrompt(prompt) },
            onState = { emit(it) }
        )
    }.flowOn(Dispatchers.IO)

    /**
     * Multi-turn follow-up Q&A chat grounded ONLY in compact store totals, top 10 low-stock items,
     * and top 5 / bottom 3 categories. Routes through Firebase AI Logic with single-attempt
     * execution (zero auto-retries).
     *
     * Privacy: Never sends Khata customer names, phone numbers, or addresses to Gemini —
     * only aggregate counts and ₹ totals.
     */
    fun streamChatReply(
        question: String,
        history: List<AdvisorChatMessage>,
        snapshot: PnlSnapshot,
        report: AdvisorIntelligenceReport,
        khataDueCustomerCount: Int,
        period: PnlTimeRange,
        isBn: Boolean
    ): Flow<AiAdvisorUiState> = flow {
        emit(AiAdvisorUiState.Loading)

        val contextPrompt = buildChatContextPrompt(
            snapshot = snapshot,
            report = report,
            khataDueCustomerCount = khataDueCustomerCount,
            period = period,
            isBn = isBn
        )
        val chatHistory = buildList<Pair<String, String>> {
            add("user" to contextPrompt)
            add("model" to "Ready. I will answer concisely using only the provided compact store numbers.")
            history.takeLast(6).forEach { msg ->
                if (msg.text.isNotBlank() && !msg.isStreaming) {
                    val role = if (msg.isUser) "user" else "model"
                    add(role to msg.text)
                }
            }
        }

        executeSingleAttemptStream(
            isBn = isBn,
            hasSavedAdvice = false,
            chunkFlowProvider = { backend.streamChat(chatHistory, question) },
            onState = { emit(it) }
        )
    }.flowOn(Dispatchers.IO)

    private suspend fun executeSingleAttemptStream(
        isBn: Boolean,
        hasSavedAdvice: Boolean,
        chunkFlowProvider: () -> Flow<String?>,
        onState: suspend (AiAdvisorUiState) -> Unit
    ) {
        try {
            val builder = StringBuilder()
            withTimeout(AiServiceConfig.ADVISOR_PRIMARY_TIMEOUT_MS) {
                chunkFlowProvider().collect { delta ->
                    currentCoroutineContext().ensureActive()
                    if (!delta.isNullOrEmpty()) {
                        builder.append(delta)
                        onState(AiAdvisorUiState.Streaming(builder.toString()))
                    }
                }
            }

            val finalOutput = builder.toString().trim()
            if (finalOutput.isBlank()) {
                safeLogError("Firebase AI returned empty response [model=$modelName]", null)
                onState(
                    AiAdvisorUiState.Error(
                        message = restingSummaryMessage(isBn),
                        kind = AiAdvisorErrorKind.GENERAL,
                        retryAfterSeconds = 0,
                        failedAtMillis = System.currentTimeMillis(),
                        technicalDetails = "Empty response • Model: $modelName"
                    )
                )
            } else {
                onState(AiAdvisorUiState.Success(finalOutput, System.currentTimeMillis()))
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            val rawBody = AiServiceConfig.redactForLog(AiServiceConfig.combinedCauseMessage(e))
            safeLogError("Firebase AI timed out [model=$modelName]: $rawBody", null)
            onState(
                classifyAiFailure(
                    e = e,
                    isBn = isBn,
                    hasSavedAdvice = hasSavedAdvice,
                    modelName = modelName
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val rawBody = AiServiceConfig.redactForLog(AiServiceConfig.combinedCauseMessage(e))
            val statusCode = extractHttpStatusCode(rawBody)
            safeLogError(
                "Firebase AI failed [status=${statusCode ?: "unknown"}, model=$modelName] ${e.javaClass.simpleName}: $rawBody",
                null
            )
            onState(
                classifyAiFailure(
                    e = e,
                    isBn = isBn,
                    hasSavedAdvice = hasSavedAdvice,
                    modelName = modelName
                )
            )
        }
    }

    internal fun buildChatContextPrompt(
        snapshot: PnlSnapshot,
        report: AdvisorIntelligenceReport,
        khataDueCustomerCount: Int,
        period: PnlTimeRange,
        isBn: Boolean
    ): String {
        val baseContext = buildAdvisorPrompt(
            snapshot = snapshot,
            period = period,
            isBn = isBn,
            report = report
        )
        val compText = report.periodComparison?.takeIf { it.hasPreviousData }?.let { c ->
            "PERIOD COMPARISON (${c.comparisonLabel}): Prev Rev ₹${"%.0f".format(c.previousRevenue)}, " +
                "Prev Profit ₹${"%.0f".format(c.previousNetProfit)}, Prev Margin ${"%.1f".format(c.previousMarginPct)}%, " +
                "Prev Exp ₹${"%.0f".format(c.previousExpenses)}"
        } ?: "PERIOD COMPARISON: N/A"

        return """
            $baseContext

            $compText
            KHATA RECEIVABLES AGGREGATE (privacy-redacted, no customer PII): $khataDueCustomerCount customers with pending dues, total due ₹${"%.0f".format(snapshot.customerReceivables)}, repaid in period ₹${"%.0f".format(snapshot.khataRepaidInPeriod)}.

            Answer the shop owner's follow-up question in 3-5 short, numbers-backed lines. Never invent products, customer names, or numbers.
        """.trimIndent()
    }

    /**
     * Compact prompt containing ONLY:
     * 1. Period financial & inventory totals
     * 2. Top 10 low-stock items
     * 3. Top 5 and bottom 3 categories
     * Never sends full product catalogs, bill lists, or Khata PII.
     */
    internal fun buildAdvisorPrompt(
        snapshot: PnlSnapshot,
        period: PnlTimeRange,
        isBn: Boolean,
        report: AdvisorIntelligenceReport? = null
    ): String {
        val lowStockLines = if (report != null && report.restockItems.isNotEmpty()) {
            report.restockItems.take(MAX_LOW_STOCK_IN_PROMPT).joinToString("\n") { r ->
                val costStr = r.estimatedCost?.let { "est ₹${"%.0f".format(it)}" } ?: "no cost"
                "- ${r.displayName}: stock ${LocalBusinessAdvisorGenerator.formatQtyForUnit(r.currentStock, r.shortUnit)} ${r.shortUnit}, " +
                    "7d sold ${LocalBusinessAdvisorGenerator.formatQtyForUnit(r.soldLast7Days, r.shortUnit)}, " +
                    "buy ${LocalBusinessAdvisorGenerator.formatQtyForUnit(r.suggestedBuyQty, r.shortUnit)} ($costStr)"
            }
        } else {
            val preview = snapshot.lowStockPreviewNames.take(MAX_LOW_STOCK_IN_PROMPT)
            if (preview.isEmpty()) "- None" else preview.joinToString("\n") { "- $it" }
        }

        val topCatLines = report?.topCategories?.take(MAX_TOP_CATEGORIES_IN_PROMPT).orEmpty().let { list ->
            if (list.isEmpty()) "- None"
            else list.joinToString("\n") { c ->
                "- ${c.name}: Rev ₹${"%.0f".format(c.sales)}, Profit ₹${"%.0f".format(c.profit)}, Margin ${"%.1f".format(c.marginPct)}%"
            }
        }

        val bottomCatLines = report?.bottomCategories?.take(MAX_BOTTOM_CATEGORIES_IN_PROMPT).orEmpty().let { list ->
            if (list.isEmpty()) "- None"
            else list.joinToString("\n") { c ->
                "- ${c.name}: Rev ₹${"%.0f".format(c.sales)}, Profit ₹${"%.0f".format(c.profit)}, Margin ${"%.1f".format(c.marginPct)}%"
            }
        }

        val estBudget = report?.totalRestockBudget ?: snapshot.estReorderCost
        val langNote = if (isBn) "Reply concisely in Bengali (বাংলা) with ₹ numbers."
        else "Reply concisely in crisp English with ₹ numbers."

        return """
            Compact Store Summary (${period.enLabel}). $langNote

            TOTALS:
            - Revenue: ₹${"%.0f".format(snapshot.totalRevenue)} (${snapshot.completedSalesCount} bills) | COGS: ₹${"%.0f".format(snapshot.cogs)}
            - Gross Profit: ₹${"%.0f".format(snapshot.grossProfit)} (${"%.1f".format(snapshot.grossMarginPct)}%) | Shop Expenses: ₹${"%.0f".format(snapshot.shopExpensesTotal)}
            - Stock Loss: ₹${"%.0f".format(snapshot.stockLossTotal)} | Net Profit: ₹${"%.0f".format(snapshot.netProfit)} (${"%.1f".format(snapshot.netMarginPct)}%)
            - Payments: Cash ₹${"%.0f".format(snapshot.cashSales)}, UPI ₹${"%.0f".format(snapshot.upiSales)}, Credit ₹${"%.0f".format(snapshot.creditSales)}, Khata Repaid ₹${"%.0f".format(snapshot.khataRepaidInPeriod)}
            - Balances: Receivables ₹${"%.0f".format(snapshot.customerReceivables)}, Payables ₹${"%.0f".format(snapshot.supplierPayables)}
            - Inventory Cost Value: ₹${"%.0f".format(snapshot.inventoryCostValuation)} | Low Stock: ${snapshot.lowStockTotalCount} (${snapshot.outOfStockCount} out) | Est. Restock Budget: ₹${"%.0f".format(estBudget)}

            TOP 10 LOW-STOCK ITEMS:
            $lowStockLines

            TOP 5 CATEGORIES:
            $topCatLines

            BOTTOM 3 CATEGORIES:
            $bottomCatLines
        """.trimIndent()
    }

    companion object {
        private const val TAG = "AIAdvisor"
        const val PRIMARY_MODEL_NAME = AiServiceConfig.PRIMARY_FAST_MODEL
        const val FALLBACK_MODEL_NAME = AiServiceConfig.FALLBACK_MODEL
        const val PRIMARY_TIMEOUT_MS = AiServiceConfig.ADVISOR_PRIMARY_TIMEOUT_MS
        const val FALLBACK_TIMEOUT_MS = AiServiceConfig.ADVISOR_FALLBACK_TIMEOUT_MS

        // Modest token ceiling shared with MINIMAL thinking tokens so Bengali/English bullets never clip.
        const val ADVISOR_MAX_OUTPUT_TOKENS = 640
        const val CHAT_MAX_OUTPUT_TOKENS = 450

        const val MAX_LOW_STOCK_IN_PROMPT = 10
        const val MAX_TOP_CATEGORIES_IN_PROMPT = 5
        const val MAX_BOTTOM_CATEGORIES_IN_PROMPT = 3

        const val ADVISOR_CACHE_TTL_MINUTES = 30
        const val ADVISOR_CACHE_TTL_MS = ADVISOR_CACHE_TTL_MINUTES * 60L * 1000L

        const val ADVISOR_SUCCESS_COOLDOWN_SEC = 20
        const val ADVISOR_RATE_LIMIT_DEFAULT_SEC = 30
        const val MIN_COOLDOWN_SEC = 3
        const val MAX_COOLDOWN_SEC = 60

        private const val SYSTEM_INSTRUCTION_TEXT =
            "You are a concise retail shop profitability advisor for an Indian kirana / variety store. " +
                "Give short, numbers-backed bullets using ONLY the provided totals, top low-stock items, and categories. " +
                "Never invent products or numbers."

        private val RETRY_IN_SECONDS_REGEX = Regex(
            pattern = """(?:retry\s+in|retry[-_]?after\s*[:=]?)\s*(\d+(?:\.\d+)?)\s*s?""",
            option = RegexOption.IGNORE_CASE
        )
        private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
        private val WHITESPACE_REGEX = Regex("""\s+""")
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("""\b(?:429|500|503|504)\b""")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("""\b(?:400|401|402|403|404)\b""")
        private val QUOTA_OR_BILLING_PHRASES = listOf(
            "prepayment",
            "credit",
            "credits",
            "depleted",
            "billing",
            "payment required",
            "pay-as-you-go",
            "pay as you go",
            "insufficient balance",
            "free tier",
            "plan and billing",
            "quota",
            "rate limit",
            "rate-limit",
            "resource exhausted",
            "resource_exhausted",
            "too many requests"
        )
        private val HIGH_DEMAND_PHRASES = listOf(
            "high demand",
            "overloaded",
            "unavailable",
            "temporarily busy",
            "try again later"
        )
        private val TIMEOUT_PHRASES = listOf(
            "deadline exceeded",
            "timed out",
            "timeout"
        )
        private val APP_CHECK_PHRASES = listOf(
            "app check",
            "appcheck",
            "attestation",
            "app attestation",
            "placeholder token",
            "invalid app check",
            "firebase app check"
        )
        private val HTTP_STATUS_REGEX = Regex("""\b(400|401|402|403|404|429|500|502|503|504)\b""")
        private val MODEL_NOT_FOUND_PHRASES = listOf(
            "model is not found",
            "model not found",
            "not found for api version",
            "is not supported for generatecontent",
            "requested entity was not found",
            "not_found"
        )
        private val AUTH_PHRASES = listOf(
            "api key",
            "api_key",
            "invalid key",
            "api_key_invalid",
            "unauthenticated",
            "unauthorized",
            "permission_denied",
            "permission denied"
        )
        private val SERVICE_CONFIG_PHRASES = listOf(
            "has not been used in project",
            "api not enabled",
            "service_disabled",
            "permission_denied",
            "permission denied",
            "model is not found",
            "is not found for api version",
            "invalid argument"
        )
        private val NETWORK_PHRASES = listOf(
            "unable to resolve host",
            "no address associated with hostname",
            "failed to connect",
            "network is unreachable",
            "software caused connection abort",
            "connection reset",
            "connection refused",
            "no internet",
            "offline"
        )

        private fun safeLogError(message: String, throwable: Throwable?) {
            try {
                if (throwable != null) Log.e(TAG, message, throwable) else Log.e(TAG, message)
            } catch (_: RuntimeException) {
                // android.util.Log is unmocked in pure JVM unit tests
            }
        }

        /**
         * Friendly single-line bilingual message shown on quota, credit, billing, or general AI pause
         * without exposing raw API error details.
         */
        fun restingSummaryMessage(isBn: Boolean): String = if (isBn) {
            "AI এখন বিশ্রামে আছে, অফলাইন সারাংশ দেখাচ্ছে • AI is resting, showing offline summary"
        } else {
            "AI is resting, showing offline summary • AI এখন বিশ্রামে আছে, অফলাইন সারাংশ দেখাচ্ছে"
        }

        /**
         * Checks whether a period's cached AI analysis is still within the 30-minute rate limit window.
         */
        fun checkCacheThrottle(
            generatedAtMillis: Long,
            adviceText: String,
            nowMillis: Long = System.currentTimeMillis()
        ): AdvisorCacheThrottleState {
            if (adviceText.isBlank() || generatedAtMillis <= 0L) {
                return AdvisorCacheThrottleState(
                    hasFreshCache = false,
                    remainingMinutes = 0,
                    generatedAtMillis = 0L
                )
            }
            val elapsedMs = (nowMillis - generatedAtMillis).coerceAtLeast(0L)
            if (elapsedMs >= ADVISOR_CACHE_TTL_MS) {
                return AdvisorCacheThrottleState(
                    hasFreshCache = false,
                    remainingMinutes = 0,
                    generatedAtMillis = generatedAtMillis
                )
            }
            val remainingMin = ceil((ADVISOR_CACHE_TTL_MS - elapsedMs) / 60_000.0)
                .toInt()
                .coerceIn(1, ADVISOR_CACHE_TTL_MINUTES)
            return AdvisorCacheThrottleState(
                hasFreshCache = true,
                remainingMinutes = remainingMin,
                generatedAtMillis = generatedAtMillis
            )
        }

        fun extractHttpStatusCode(rawMessage: String?): Int? {
            if (rawMessage.isNullOrBlank()) return null
            return HTTP_STATUS_REGEX.find(rawMessage)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

        private fun collectCausalChain(e: Throwable): List<Throwable> {
            val chain = mutableListOf<Throwable>()
            var current: Throwable? = e
            var depth = 0
            while (current != null && depth < 8) {
                chain.add(current)
                current = current.cause
                depth++
            }
            return chain
        }

        private fun combinedCauseMessage(e: Throwable): String {
            return collectCausalChain(e)
                .mapNotNull { it.message?.trim()?.takeIf { msg -> msg.isNotEmpty() } }
                .distinct()
                .joinToString(" | ")
        }

        fun sanitizeErrorDetail(rawMessage: String?): String? {
            if (rawMessage.isNullOrBlank()) return null
            val stripped = rawMessage
                .replace(URL_REGEX, "")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
                .trimEnd('.', ':', ';', '-', '|')
                .trim()
            if (stripped.isBlank()) return null
            return if (stripped.length > 180) "${stripped.take(177)}..." else stripped
        }

        fun isTransientAiFailure(e: Throwable): Boolean {
            if (e is TimeoutCancellationException || e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            val message = combinedCauseMessage(e).lowercase(Locale.ROOT)
            if (APP_CHECK_PHRASES.any { it in message } ||
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                SERVICE_CONFIG_PHRASES.any { it in message } ||
                "prepayment" in message ||
                "depleted" in message ||
                "billing" in message
            ) {
                return false
            }
            if (TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return true
            }
            return QUOTA_OR_BILLING_PHRASES.any { it in message } ||
                HIGH_DEMAND_PHRASES.any { it in message } ||
                TIMEOUT_PHRASES.any { it in message }
        }

        fun extractRetryAfterSeconds(rawMessage: String?): Int? {
            if (rawMessage.isNullOrBlank()) return null
            val match = RETRY_IN_SECONDS_REGEX.find(rawMessage) ?: return null
            val parsed = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: return null
            if (!parsed.isFinite() || parsed <= 0.0) return null
            return ceil(parsed).toInt().coerceIn(MIN_COOLDOWN_SEC, MAX_COOLDOWN_SEC)
        }

        private fun buildTechnicalDetails(
            httpCode: Int?,
            errorTypeLabel: String,
            modelName: String,
            isModelNotFound: Boolean,
            redactedRaw: String,
            extraHint: String? = null
        ): String {
            val header = buildString {
                if (httpCode != null) {
                    append("HTTP ").append(httpCode)
                    if (errorTypeLabel.isNotBlank()) {
                        append(" (").append(errorTypeLabel).append(")")
                    }
                } else {
                    append(errorTypeLabel.ifBlank { "FirebaseAI" })
                }
                append(" • ")
                if (isModelNotFound) {
                    append("Model not found: ").append(modelName)
                } else {
                    append("Model: ").append(modelName)
                }
            }
            val detail = redactedRaw
                .replace(WHITESPACE_REGEX, " ")
                .trim()
                .take(360)
            return buildString {
                append(header)
                if (detail.isNotBlank()) {
                    append("\n").append(detail)
                }
                if (!extraHint.isNullOrBlank()) {
                    append("\n").append(extraHint)
                }
            }
        }

        /**
         * Maps Firebase AI Logic / network exceptions into friendly, non-technical bilingual
         * messages while attaching key-redacted [AiAdvisorUiState.Error.technicalDetails] for
         * the collapsed "Technical details" expander. Always sets `retryAfterSeconds = 0` so
         * there is no artificial cooldown or automatic retry.
         */
        fun classifyAiFailure(
            e: Throwable,
            isBn: Boolean,
            hasSavedAdvice: Boolean = true,
            nowMillis: Long = System.currentTimeMillis(),
            modelName: String = PRIMARY_MODEL_NAME,
            secretKeyToRedact: String? = null
        ): AiAdvisorUiState.Error {
            val chain = AiServiceConfig.collectCausalChain(e)
            val httpEx = chain.filterIsInstance<GeminiApiHttpException>().firstOrNull()
            val resolvedModel = httpEx?.modelName ?: modelName
            val raw = AiServiceConfig.combinedCauseMessage(e)
            val redactedRaw = AiServiceConfig.redactForLog(raw, secretKeyToRedact)
            val lower = raw.lowercase(Locale.ROOT)
            val statusCode = httpEx?.httpCode ?: extractHttpStatusCode(raw) ?: when {
                chain.any { it is QuotaExceededException } -> 429
                chain.any { it is RequestTimeoutException } -> 504
                else -> null
            }

            val isQuotaException = chain.any { it is QuotaExceededException }
            val isServerException = chain.any { it is ServerException }
            val errorTypeLabel = when {
                !httpEx?.apiStatus.isNullOrBlank() -> httpEx!!.apiStatus!!
                isQuotaException -> "RESOURCE_EXHAUSTED"
                chain.any { it is RequestTimeoutException } -> "DEADLINE_EXCEEDED"
                isServerException -> "FirebaseAI ServerException"
                else -> e.javaClass.simpleName
            }

            val isModelNotFound = statusCode == 404 ||
                httpEx?.apiStatus.equals("NOT_FOUND", ignoreCase = true) ||
                MODEL_NOT_FOUND_PHRASES.any { it in lower }

            val isAppCheck = httpEx == null && (
                APP_CHECK_PHRASES.any { it in lower } ||
                    (statusCode == 403 && !isModelNotFound)
                )

            val appCheckHint = if (isAppCheck) {
                "Firebase App Check attestation rejected this device/build."
            } else {
                null
            }

            val techDetails = buildTechnicalDetails(
                httpCode = statusCode,
                errorTypeLabel = errorTypeLabel,
                modelName = resolvedModel,
                isModelNotFound = isModelNotFound,
                redactedRaw = redactedRaw,
                extraHint = appCheckHint
            )

            val isQuotaOrBilling = isQuotaException ||
                statusCode == 402 ||
                statusCode == 429 ||
                httpEx?.apiStatus.equals("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                QUOTA_OR_BILLING_PHRASES.any { it in lower }

            if (isQuotaOrBilling) {
                return AiAdvisorUiState.Error(
                    message = restingSummaryMessage(isBn),
                    kind = AiAdvisorErrorKind.QUOTA_OR_BILLING,
                    retryAfterSeconds = 0,
                    failedAtMillis = nowMillis,
                    technicalDetails = techDetails
                )
            }

            if (isModelNotFound) {
                return AiAdvisorUiState.Error(
                    message = restingSummaryMessage(isBn),
                    kind = AiAdvisorErrorKind.MODEL_NOT_FOUND,
                    retryAfterSeconds = 0,
                    failedAtMillis = nowMillis,
                    technicalDetails = techDetails
                )
            }

            val isTimeout = chain.any {
                it is TimeoutCancellationException ||
                    it is RequestTimeoutException ||
                    it is SocketTimeoutException
            } || statusCode == 504 || TIMEOUT_PHRASES.any { it in lower }

            val isNetwork = chain.any {
                it is UnknownHostException ||
                    it is ConnectException ||
                    (it is IOException && it !is SocketTimeoutException)
            } || NETWORK_PHRASES.any { it in lower }

            if (isNetwork || isTimeout) {
                val msg = if (isBn) {
                    "ইন্টারনেট সংযোগ নেই — অফলাইন সারাংশ দেখাচ্ছে • Offline — showing offline summary"
                } else {
                    "No internet connection — showing offline summary • অফলাইন সারাংশ দেখাচ্ছে"
                }
                return AiAdvisorUiState.Error(
                    message = msg,
                    kind = if (isTimeout) AiAdvisorErrorKind.TIMEOUT else AiAdvisorErrorKind.NETWORK,
                    retryAfterSeconds = 0,
                    failedAtMillis = nowMillis,
                    technicalDetails = techDetails
                )
            }

            val isAuthError = statusCode == 401 ||
                statusCode == 403 ||
                AUTH_PHRASES.any { it in lower }
            if (isAppCheck || isAuthError) {
                return AiAdvisorUiState.Error(
                    message = restingSummaryMessage(isBn),
                    kind = if (isAppCheck) AiAdvisorErrorKind.APP_CHECK else AiAdvisorErrorKind.AUTH,
                    retryAfterSeconds = 0,
                    failedAtMillis = nowMillis,
                    technicalDetails = techDetails
                )
            }

            val kind = if (statusCode == 503 || HIGH_DEMAND_PHRASES.any { it in lower }) {
                AiAdvisorErrorKind.HIGH_DEMAND
            } else {
                AiAdvisorErrorKind.GENERAL
            }
            return AiAdvisorUiState.Error(
                message = restingSummaryMessage(isBn),
                kind = kind,
                retryAfterSeconds = 0,
                failedAtMillis = nowMillis,
                technicalDetails = techDetails
            )
        }
    }
}
