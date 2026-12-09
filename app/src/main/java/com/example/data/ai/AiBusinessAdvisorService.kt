package com.example.data.ai

import android.util.Log
import com.example.util.PnlSnapshot
import com.example.util.PnlTimeRange
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlin.math.ceil

enum class AiAdvisorErrorKind {
    RATE_LIMIT,
    HIGH_DEMAND,
    TIMEOUT,
    GENERAL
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
        val failedAtMillis: Long = System.currentTimeMillis()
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

class AiBusinessAdvisorService {

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 1400
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(SYSTEM_INSTRUCTION_TEXT)
            }
        )

    // Fastest primary model per user preference: Gemini 3.5 Flash-Lite with MINIMAL thinking
    private val primaryModel: GenerativeModel by lazy {
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    // Automatic failover model if primary hits transient 429/503 or timeout
    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    fun streamAdvice(
        snapshot: PnlSnapshot,
        period: PnlTimeRange,
        isBn: Boolean
    ): Flow<AiAdvisorUiState> = flow {
        emit(AiAdvisorUiState.Loading)
        val prompt = buildAdvisorPrompt(snapshot, period, isBn)

        suspend fun collectFromModel(model: GenerativeModel, timeoutMs: Long): String {
            val builder = StringBuilder()
            withTimeout(timeoutMs) {
                model.generateContentStream(prompt).collect { chunk ->
                    val chunkText = chunk.text
                    if (!chunkText.isNullOrEmpty()) {
                        builder.append(chunkText)
                        emit(AiAdvisorUiState.Streaming(builder.toString()))
                    }
                }
            }
            return builder.toString().trim()
        }

        try {
            val finalOutput = try {
                collectFromModel(primaryModel, PRIMARY_TIMEOUT_MS)
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model ($PRIMARY_MODEL_NAME) timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL_NAME", e)
                collectFromModel(fallbackModel, FALLBACK_TIMEOUT_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    throw e
                }
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model ($PRIMARY_MODEL_NAME) hit transient error; failing over to $FALLBACK_MODEL_NAME", e)
                collectFromModel(fallbackModel, FALLBACK_TIMEOUT_MS)
            }

            if (finalOutput.isBlank()) {
                emit(
                    AiAdvisorUiState.Error(
                        message = if (isBn) {
                            "AI থেকে কোনো উত্তর পাওয়া যায়নি। অনুগ্রহ করে আবার চেষ্টা করুন।"
                        } else {
                            "AI returned an empty response. Please tap Retry to try again."
                        },
                        kind = AiAdvisorErrorKind.GENERAL
                    )
                )
            } else {
                emit(AiAdvisorUiState.Success(finalOutput, System.currentTimeMillis()))
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "AI Business Advisor timed out after fallback attempt", e)
            emit(classifyAiFailure(e, isBn = isBn))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "AI Business Advisor failed", e)
            emit(classifyAiFailure(e, isBn = isBn))
        }
    }

    private fun buildAdvisorPrompt(
        snapshot: PnlSnapshot,
        period: PnlTimeRange,
        isBn: Boolean
    ): String {
        val topWinners = snapshot.biSummary.productAnalytics
            .sortedByDescending { it.netProfit }
            .take(5)
            .joinToString("\n") {
                "- ${it.name}: Sold ${"%.1f".format(it.qtySold)}, Revenue ₹${"%.0f".format(it.revenue)}, " +
                    "Net Profit ₹${"%.0f".format(it.netProfit)} (${"%.1f".format(it.marginPct)}% margin), Stock ${"%.1f".format(it.currentStock)}"
            }.ifBlank { "- None recorded in this period" }

        val slowOrLossItems = snapshot.biSummary.productAnalytics
            .filter { it.stockOutLoss > 0.0 || it.netProfit < 0.0 || (it.qtySold == 0.0 && it.currentStock > 0.0) }
            .sortedByDescending { it.stockOutLoss - it.netProfit }
            .take(5)
            .joinToString("\n") {
                "- ${it.name}: Sold ${"%.1f".format(it.qtySold)}, Stock Loss ₹${"%.0f".format(it.stockOutLoss)}, " +
                    "Net ₹${"%.0f".format(it.netProfit)}, Stock ${"%.1f".format(it.currentStock)}"
            }.ifBlank { "- No wastage or negative-margin products detected" }

        val lowStockList = snapshot.lowStockPreviewNames.take(6).joinToString(", ").ifBlank { "None" }
        val langNote = if (isBn) "Write the response in natural, clear Bengali (বাংলা) with ₹ amounts."
        else "Write the response in clear, crisp English with ₹ amounts."

        return """
            Analyze the live P&L & Inventory telemetry for period: ${period.enLabel}.
            $langNote

            FINANCIAL SUMMARY:
            - Total Sales Revenue: ₹${"%.2f".format(snapshot.totalRevenue)} (${snapshot.completedSalesCount} bills)
            - Cost of Goods Sold (COGS): ₹${"%.2f".format(snapshot.cogs)}
            - Gross Profit: ₹${"%.2f".format(snapshot.grossProfit)} (${"%.1f".format(snapshot.grossMarginPct)}% margin)
            - Shop Operating Expenses (excl. personal use): ₹${"%.2f".format(snapshot.shopExpensesTotal)} (${snapshot.shopExpenseRecordsCount} records)
            - Genuine Stock Loss (Damaged/Expired/Wastage): ₹${"%.2f".format(snapshot.stockLossTotal)}
            - Owner Personal Use (Drawings, not in P&L loss): ₹${"%.2f".format(snapshot.personalUseExpenseTotal + snapshot.personalUseStockOutTotal)}
            - NET PROFIT: ₹${"%.2f".format(snapshot.netProfit)} (${"%.1f".format(snapshot.netMarginPct)}% net margin)

            CHANNELS & PAYMENTS:
            - Online Store: ${snapshot.onlineOrdersCount} orders, ₹${"%.2f".format(snapshot.onlineRevenue)}
            - Walk-in / POS: ${snapshot.walkInOrdersCount} orders, ₹${"%.2f".format(snapshot.walkInRevenue)}
            - Cash Sales: ₹${"%.2f".format(snapshot.cashSales)} | UPI Digital: ₹${"%.2f".format(snapshot.upiSales)} | Credit Given: ₹${"%.2f".format(snapshot.creditSales)}
            - Khata Debt Repaid (this period): ₹${"%.2f".format(snapshot.khataRepaidInPeriod)}
            - Total Customer Receivables (Due): ₹${"%.2f".format(snapshot.customerReceivables)}
            - Total Supplier Payables: ₹${"%.2f".format(snapshot.supplierPayables)}

            INVENTORY & PAYROLL:
            - Inventory Valuation (Cost): ₹${"%.2f".format(snapshot.inventoryCostValuation)}
            - Low / Out of Stock Items (${snapshot.lowStockTotalCount} total, ${snapshot.outOfStockCount} out): $lowStockList (Est. Reorder Cost ₹${"%.2f".format(snapshot.estReorderCost)})
            - Monthly Staff Payroll Committed: ₹${"%.2f".format(snapshot.committedMonthlyPayroll)} | Outstanding Salary Owed: ₹${"%.2f".format(snapshot.outstandingSalaryOwed)}

            TOP PERFORMING PRODUCTS:
            $topWinners

            WASTAGE / SLOW MOVERS / NEGATIVE MARGIN:
            $slowOrLossItems
        """.trimIndent()
    }

    companion object {
        private const val TAG = "AiBusinessAdvisor"
        const val PRIMARY_MODEL_NAME = "gemini-3.5-flash-lite"
        const val FALLBACK_MODEL_NAME = "gemini-4-hydrogen"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L

        const val DEFAULT_RATE_LIMIT_COOLDOWN_SEC = 15
        const val DEFAULT_HIGH_DEMAND_COOLDOWN_SEC = 8
        const val MIN_COOLDOWN_SEC = 3
        const val MAX_COOLDOWN_SEC = 90

        private const val SYSTEM_INSTRUCTION_TEXT =
            "You are an expert retail shop profitability and inventory strategy advisor " +
                "for an Indian kirana / variety store (Kali Mata Variety Store). " +
                "Always give concise, numbers-backed, actionable bullet points covering: " +
                "(1) Profitability & Margin Health, (2) Priority Stock Reorders & Slow-Moving/Loss Control, " +
                "(3) Khata Credit & Cashflow Discipline, and (4) Top 2 Immediate Growth Hacks. " +
                "Reference the actual ₹ figures and product names provided in the prompt. " +
                "Do not invent products or numbers not present in the input."

        private val RETRY_IN_SECONDS_REGEX = Regex(
            pattern = """(?:retry\s+in|retry[-_]?after\s*[:=]?)\s*(\d+(?:\.\d+)?)\s*s?""",
            option = RegexOption.IGNORE_CASE
        )
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("""\b(?:429|503|504)\b""")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("""\b(?:400|401|403)\b""")
        private val RATE_LIMIT_PHRASES = listOf(
            "quota",
            "rate limit",
            "rate-limit",
            "resource exhausted",
            "resource_exhausted",
            "too many requests",
            "generativelanguage.googleapis.com"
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

        fun isTransientAiFailure(e: Throwable): Boolean {
            if (e is TimeoutCancellationException || e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            if (e is ServerException || TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return true
            }
            return RATE_LIMIT_PHRASES.any { it in message } ||
                HIGH_DEMAND_PHRASES.any { it in message } ||
                TIMEOUT_PHRASES.any { it in message }
        }

        /**
         * Extracts the recommended retry wait time in seconds from an AI exception message
         * (e.g., "Please retry in 12.905677702s." -> 13), clamped to [MIN_COOLDOWN_SEC..MAX_COOLDOWN_SEC].
         */
        fun extractRetryAfterSeconds(rawMessage: String?): Int? {
            if (rawMessage.isNullOrBlank()) return null
            val match = RETRY_IN_SECONDS_REGEX.find(rawMessage) ?: return null
            val parsed = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: return null
            if (!parsed.isFinite() || parsed <= 0.0) return null
            return ceil(parsed).toInt().coerceIn(MIN_COOLDOWN_SEC, MAX_COOLDOWN_SEC)
        }

        /**
         * Maps raw Firebase AI / network exceptions into clean, user-friendly bilingual messages
         * with an appropriate retry countdown—never exposing raw quota URLs or stack traces.
         */
        fun classifyAiFailure(
            e: Throwable,
            isBn: Boolean,
            nowMillis: Long = System.currentTimeMillis()
        ): AiAdvisorUiState.Error {
            val raw = e.message.orEmpty()
            val lower = raw.lowercase()
            val extractedWait = extractRetryAfterSeconds(raw)

            val isRateLimit = e is QuotaExceededException ||
                Regex("""\b429\b""").containsMatchIn(lower) ||
                RATE_LIMIT_PHRASES.any { it in lower }

            if (isRateLimit) {
                val waitSec = extractedWait ?: DEFAULT_RATE_LIMIT_COOLDOWN_SEC
                val cleanMsg = if (isBn) {
                    "ফ্রি-টিয়ার AI অনুরোধের সীমা পূর্ণ হয়েছে। অনুগ্রহ করে ${waitSec} সেকেন্ড অপেক্ষা করে আবার চেষ্টা করুন।"
                } else {
                    "AI request limit reached (Free Tier quota). Please wait ${waitSec}s and try again."
                }
                return AiAdvisorUiState.Error(
                    message = cleanMsg,
                    kind = AiAdvisorErrorKind.RATE_LIMIT,
                    retryAfterSeconds = waitSec,
                    failedAtMillis = nowMillis
                )
            }

            val isHighDemand = Regex("""\b503\b""").containsMatchIn(lower) ||
                HIGH_DEMAND_PHRASES.any { it in lower }

            if (isHighDemand) {
                val waitSec = extractedWait ?: DEFAULT_HIGH_DEMAND_COOLDOWN_SEC
                val cleanMsg = if (isBn) {
                    "AI সার্ভার এখন ব্যস্ত আছে। অনুগ্রহ করে কয়েক সেকেন্ড পর আবার চেষ্টা করুন।"
                } else {
                    "AI service is currently busy due to high demand. Please retry in a few seconds."
                }
                return AiAdvisorUiState.Error(
                    message = cleanMsg,
                    kind = AiAdvisorErrorKind.HIGH_DEMAND,
                    retryAfterSeconds = waitSec,
                    failedAtMillis = nowMillis
                )
            }

            val isTimeout = e is TimeoutCancellationException ||
                e is RequestTimeoutException ||
                Regex("""\b504\b""").containsMatchIn(lower) ||
                TIMEOUT_PHRASES.any { it in lower }

            if (isTimeout) {
                val cleanMsg = if (isBn) {
                    "AI বিশ্লেষণের সময়সীমা শেষ হয়েছে। আপনার ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"
                } else {
                    "AI analysis timed out. Please check your connection and try again."
                }
                return AiAdvisorUiState.Error(
                    message = cleanMsg,
                    kind = AiAdvisorErrorKind.TIMEOUT,
                    retryAfterSeconds = 0,
                    failedAtMillis = nowMillis
                )
            }

            val cleanMsg = if (isBn) {
                "এই মুহূর্তে AI পরামর্শ লোড করা যায়নি। ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"
            } else {
                "Unable to load new AI advice right now. Please check your connection and retry."
            }
            return AiAdvisorUiState.Error(
                message = cleanMsg,
                kind = AiAdvisorErrorKind.GENERAL,
                retryAfterSeconds = 0,
                failedAtMillis = nowMillis
            )
        }
    }
}
