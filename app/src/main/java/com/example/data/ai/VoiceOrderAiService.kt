package com.example.data.ai

import android.util.Log
import com.example.data.model.Product
import com.example.util.ParsedVoiceClause
import com.example.util.StagedVoiceLine
import com.example.util.VoiceBillCommand
import com.example.util.VoiceMatchConfidence
import com.example.util.VoiceProductMatch
import com.example.util.VoiceQueryParser
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import kotlin.math.ceil

data class VoiceOrderAiResolution(
    val items: List<StagedVoiceLine>,
    val commands: List<VoiceBillCommand> = emptyList()
)

sealed interface VoiceAiBoostUiState {
    data object Idle : VoiceAiBoostUiState
    data object Loading : VoiceAiBoostUiState
    data class Success(
        val resolvedCount: Int,
        val commandCount: Int = 0
    ) : VoiceAiBoostUiState

    data class Error(
        val message: String,
        val isAppCheckError: Boolean = false,
        val cooldownUntilMillis: Long = 0L
    ) : VoiceAiBoostUiState {
        fun remainingCooldownSeconds(nowMillis: Long = System.currentTimeMillis()): Int {
            val remainingMs = cooldownUntilMillis - nowMillis
            if (remainingMs <= 0L) return 0
            return ceil(remainingMs / 1000.0).toInt().coerceAtLeast(0)
        }
    }
}

class VoiceAiBoostFailureException(
    val userMessage: String,
    val isAppCheckError: Boolean,
    val cooldownUntilMillis: Long
) : Exception(userMessage)

/**
 * Gemini AI Boost service that resolves messy, slang, or mixed Bengali-English-Banglish
 * multi-item counter voice orders AND spoken bill commands (remove, update qty, discount,
 * customer, payment mode, hold, clear, checkout) against the store's live product catalog
 * and learned shop pronunciation aliases using strict structured JSON output.
 *
 * - Uses the synced free Gemini API key via [DirectGeminiRestClient] when configured.
 * - Falls back automatically to Firebase AI Logic + App Check when no user key is saved.
 */
class VoiceOrderAiService(
    private val cooldownGuard: AiFailureCooldownGuard = AiServiceConfig.sharedCooldownGuard,
    private val userApiKeyProvider: () -> String? = { AiServiceConfig.getUserGeminiApiKey() },
    private val restClient: DirectGeminiRestClient = DirectGeminiRestClient()
) {

    private val voiceOrderSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "productId" to Schema.string(
                            description = "Exact product id from the provided catalog that best matches the spoken item, or empty string if no reasonable catalog match exists"
                        ),
                        "spokenClause" to Schema.string(
                            description = "Short portion of the customer utterance corresponding to this item"
                        ),
                        "quantity" to Schema.double(
                            description = "Numeric quantity requested when specified by count/weight/volume (e.g. 2.0, 0.5, 500.0). Use 1.0 if omitted or if targetRupeeAmount is used."
                        ),
                        "unitHint" to Schema.string(
                            description = "Normalized unit hint if spoken: kg, gm, l, ml, piece, packet, box, bottle, dozen, or empty string"
                        ),
                        "targetRupeeAmount" to Schema.double(
                            description = "Rupee amount when customer asks by budget (e.g. 50.0 for '50 takar chini' or '20 rupees oil'), otherwise 0.0"
                        )
                    ),
                    optionalProperties = listOf("unitHint", "targetRupeeAmount")
                ),
                description = "Ordered list of parsed items to add from the spoken counter order"
            ),
            "commands" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.string(
                            description = "One of: REMOVE_ITEM, UPDATE_QTY, APPLY_DISCOUNT, SELECT_CUSTOMER, SET_PAYMENT_MODE, HOLD_BILL, CLEAR_BILL, OPEN_CHECKOUT"
                        ),
                        "itemQuery" to Schema.string(
                            description = "Target item name for REMOVE_ITEM or UPDATE_QTY"
                        ),
                        "removeLast" to Schema.boolean(
                            description = "True when user says remove last item"
                        ),
                        "quantity" to Schema.double(
                            description = "New numeric quantity for UPDATE_QTY"
                        ),
                        "unitHint" to Schema.string(
                            description = "Unit hint for UPDATE_QTY (kg, gm, l, ml, piece, packet)"
                        ),
                        "discountValue" to Schema.double(
                            description = "Numeric discount value for APPLY_DISCOUNT (0 to clear)"
                        ),
                        "isPercent" to Schema.boolean(
                            description = "True for percent discount (e.g. 10%), false for flat rupee discount (e.g. 20 taka)"
                        ),
                        "customerQuery" to Schema.string(
                            description = "Customer name or phone for SELECT_CUSTOMER"
                        ),
                        "paymentMode" to Schema.string(
                            description = "CASH, UPI, or CREDIT for SET_PAYMENT_MODE"
                        )
                    ),
                    optionalProperties = listOf(
                        "itemQuery",
                        "removeLast",
                        "quantity",
                        "unitHint",
                        "discountValue",
                        "isPercent",
                        "customerQuery",
                        "paymentMode"
                    )
                ),
                description = "Optional bill-level commands spoken by the cashier"
            )
        ),
        optionalProperties = listOf("commands")
    )

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        AiServiceConfig.createGenerativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.1f
                responseMimeType = "application/json"
                responseSchema = voiceOrderSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(SYSTEM_INSTRUCTION)
            }
        )

    private val primaryModel: GenerativeModel by lazy {
        createModel(modelName = AiServiceConfig.PRIMARY_FAST_MODEL, level = ThinkingLevel.MINIMAL)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = AiServiceConfig.FALLBACK_MODEL, level = ThinkingLevel.LOW)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun collectJsonStream(model: GenerativeModel, prompt: String, timeoutMs: Long): String {
        val buffer = StringBuilder()
        withTimeout(timeoutMs) {
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
        }
        return buffer.toString().trim()
    }

    suspend fun resolveVoiceOrder(
        spokenTranscript: String,
        hypotheses: List<String>,
        products: List<Product>,
        isGlobalWholesaleMode: Boolean,
        isBn: Boolean,
        learnedAliases: Map<String, VoiceAliasEntry> = emptyMap(),
        activeCartItemNames: List<String> = emptyList()
    ): Result<List<StagedVoiceLine>> {
        return resolveVoiceOrderAndCommands(
            spokenTranscript = spokenTranscript,
            hypotheses = hypotheses,
            products = products,
            isGlobalWholesaleMode = isGlobalWholesaleMode,
            isBn = isBn,
            learnedAliases = learnedAliases,
            activeCartItemNames = activeCartItemNames
        ).map { it.items }
    }

    /**
     * Resolves [spokenTranscript] (plus any alternate recognizer [hypotheses]) into both staged
     * POS item lines and typed [VoiceBillCommand] actions, leveraging [learnedAliases] and
     * [activeCartItemNames] for high-accuracy Bengali/Banglish counter billing.
     */
    suspend fun resolveVoiceOrderAndCommands(
        spokenTranscript: String,
        hypotheses: List<String>,
        products: List<Product>,
        isGlobalWholesaleMode: Boolean,
        isBn: Boolean,
        learnedAliases: Map<String, VoiceAliasEntry> = emptyMap(),
        activeCartItemNames: List<String> = emptyList()
    ): Result<VoiceOrderAiResolution> {
        val cleanTranscript = spokenTranscript.trim()
        if (cleanTranscript.isBlank()) {
            return Result.success(VoiceOrderAiResolution(emptyList(), emptyList()))
        }

        val activeProducts = products.filter { !it.isDeleted }
        if (activeProducts.isEmpty()) {
            return Result.success(VoiceOrderAiResolution(emptyList(), emptyList()))
        }

        if (cooldownGuard.isCoolingDown()) {
            return Result.failure(
                VoiceAiBoostFailureException(
                    userMessage = AiServiceConfig.voiceUnavailableMessage(isBn),
                    isAppCheckError = false,
                    cooldownUntilMillis = cooldownGuard.cooldownUntilMillis()
                )
            )
        }

        val shortlist = buildCatalogShortlist(
            spokenTranscript = cleanTranscript,
            hypotheses = hypotheses,
            activeProducts = activeProducts,
            learnedAliases = learnedAliases,
            maxItems = MAX_CATALOG_SHORTLIST
        )
        val prompt = buildPrompt(
            spokenTranscript = cleanTranscript,
            hypotheses = hypotheses,
            shortlist = shortlist,
            learnedAliases = learnedAliases,
            activeCartItemNames = activeCartItemNames
        )

        return try {
            val userApiKey = userApiKeyProvider()?.trim()?.takeIf { it.isNotEmpty() }
            val jsonString = if (userApiKey != null) {
                restClient.generateStructuredJson(
                    apiKey = userApiKey,
                    modelName = AiServiceConfig.PRIMARY_FAST_MODEL,
                    systemInstruction = SYSTEM_INSTRUCTION,
                    prompt = prompt,
                    responseSchema = VOICE_ORDER_REST_SCHEMA,
                    maxOutputTokens = 1400,
                    temperature = 0.1,
                    timeoutMs = AiServiceConfig.VOICE_PRIMARY_TIMEOUT_MS
                )
            } else {
                var firebaseJson = try {
                    collectJsonStream(primaryModel, prompt, AiServiceConfig.VOICE_PRIMARY_TIMEOUT_MS)
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "Primary voice AI timed out; falling back to secondary model")
                    collectJsonStream(fallbackModel, prompt, AiServiceConfig.VOICE_FALLBACK_TIMEOUT_MS)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isTransientAiFailure(e)) {
                        throw e
                    }
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "Primary voice AI hit transient error; falling back to secondary model: ${AiServiceConfig.redactForLog(e.message)}")
                    collectJsonStream(fallbackModel, prompt, AiServiceConfig.VOICE_FALLBACK_TIMEOUT_MS)
                }

                if (firebaseJson.isBlank()) {
                    currentCoroutineContext().ensureActive()
                    firebaseJson = collectJsonStream(fallbackModel, prompt, AiServiceConfig.VOICE_FALLBACK_TIMEOUT_MS)
                }
                firebaseJson
            }

            if (jsonString.isBlank()) {
                Log.e(TAG, "Voice AI Boost returned empty response")
                val untilMs = cooldownGuard.recordFailure()
                return Result.failure(
                    VoiceAiBoostFailureException(
                        userMessage = AiServiceConfig.voiceUnavailableMessage(isBn),
                        isAppCheckError = false,
                        cooldownUntilMillis = untilMs
                    )
                )
            }

            val resolution = parseStructuredJsonResolution(
                jsonString = jsonString,
                productsById = activeProducts.associateBy { it.id },
                allProducts = activeProducts,
                isGlobalWholesaleMode = isGlobalWholesaleMode,
                learnedAliases = learnedAliases
            )
            Result.success(resolution)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "Voice AI Boost timed out: ${AiServiceConfig.redactForLog(e.message)}")
            val untilMs = cooldownGuard.recordFailure()
            Result.failure(
                VoiceAiBoostFailureException(
                    userMessage = AiServiceConfig.voiceUnavailableMessage(isBn),
                    isAppCheckError = false,
                    cooldownUntilMillis = untilMs
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Voice AI Boost failed: ${e.javaClass.simpleName}: ${AiServiceConfig.redactForLog(AiServiceConfig.combinedCauseMessage(e))}"
            )
            val untilMs = cooldownGuard.recordFailure()
            Result.failure(
                VoiceAiBoostFailureException(
                    userMessage = AiServiceConfig.voiceUnavailableMessage(isBn),
                    isAppCheckError = e !is GeminiApiHttpException && AiServiceConfig.isAppCheckFailure(e),
                    cooldownUntilMillis = untilMs
                )
            )
        }
    }

    internal fun buildCatalogShortlist(
        spokenTranscript: String,
        hypotheses: List<String>,
        activeProducts: List<Product>,
        learnedAliases: Map<String, VoiceAliasEntry> = emptyMap(),
        maxItems: Int = MAX_CATALOG_SHORTLIST
    ): List<Product> {
        if (activeProducts.size <= maxItems) return activeProducts

        val productsById = activeProducts.associateBy { it.id }
        val picked = LinkedHashMap<String, Product>(maxItems)
        val allInputs = (listOf(spokenTranscript) + hypotheses)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        // Tier 1: Products explicitly matched by learned shop pronunciation aliases
        for (input in allInputs.take(3)) {
            VoiceAliasStore.findMatchingAlias(input, learnedAliases)?.let { alias ->
                productsById[alias.productId]?.let { prod ->
                    picked.putIfAbsent(prod.id, prod)
                }
            }
            for (clause in VoiceQueryParser.parseMulti(input)) {
                VoiceAliasStore.findMatchingAlias(clause.productQuery, learnedAliases)?.let { alias ->
                    productsById[alias.productId]?.let { prod ->
                        picked.putIfAbsent(prod.id, prod)
                    }
                }
            }
        }

        // Tier 2: Local multi-signal ranked matches per clause across EN, BN, phonetic & synonyms
        for (input in allInputs.take(3)) {
            val clauses = VoiceQueryParser.parseMulti(input)
            for (clause in clauses) {
                val ranked = VoiceQueryParser.rankMatchesForClause(
                    clause = clause,
                    products = activeProducts,
                    limit = 16,
                    learnedAliases = learnedAliases
                )
                for (m in ranked) {
                    if (picked.size >= maxItems) break
                    picked.putIfAbsent(m.product.id, m.product)
                }
            }
        }

        // Tier 3: Frequently learned alias products so Gemini has shop-specific favorites ready
        for (alias in learnedAliases.values.sortedByDescending { it.useCount }.take(15)) {
            if (picked.size >= maxItems) break
            productsById[alias.productId]?.let { prod ->
                picked.putIfAbsent(prod.id, prod)
            }
        }

        // Tier 4: Fill remaining slots with in-stock products
        if (picked.size < maxItems) {
            val sortedRest = activeProducts
                .asSequence()
                .filter { !picked.containsKey(it.id) }
                .sortedWith(
                    compareByDescending<Product> { it.currentStock > 0.0 }
                        .thenBy { it.nameEn.lowercase(Locale.ROOT) }
                )
            for (prod in sortedRest) {
                if (picked.size >= maxItems) break
                picked[prod.id] = prod
            }
        }
        return picked.values.toList()
    }

    private fun buildPrompt(
        spokenTranscript: String,
        hypotheses: List<String>,
        shortlist: List<Product>,
        learnedAliases: Map<String, VoiceAliasEntry>,
        activeCartItemNames: List<String>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("Spoken counter input: \"$spokenTranscript\"")
        val altHypotheses = hypotheses.map { it.trim() }
            .filter { it.isNotBlank() && it != spokenTranscript }
            .distinct()
            .take(3)
        if (altHypotheses.isNotEmpty()) {
            sb.appendLine("Alternate speech hypotheses: ${altHypotheses.joinToString(" | ")}")
        }
        if (activeCartItemNames.isNotEmpty()) {
            sb.appendLine("Current bill items: ${activeCartItemNames.take(20).joinToString(", ")}")
        }
        if (learnedAliases.isNotEmpty()) {
            val topAliases = learnedAliases.values
                .sortedByDescending { it.useCount }
                .take(MAX_PROMPT_ALIASES)
            sb.appendLine("Shop learned nicknames (spoken -> productId):")
            for (a in topAliases) {
                sb.appendLine("${a.displayPhrase} -> ${a.productId} (${a.productName})")
            }
        }
        sb.appendLine("Store catalog (id | English | Bengali | category | unit | priceRs):")
        for (p in shortlist) {
            val en = p.nameEn.replace("|", " ").trim()
            val bn = p.nameBn.replace("|", " ").trim()
            val cat = p.category.replace("|", " ").trim()
            sb.appendLine("${p.id} | $en | $bn | $cat | ${p.unitType.ifBlank { "piece" }} | ${p.sellingPrice}")
        }
        return sb.toString()
    }

    private fun parseStructuredJsonResolution(
        jsonString: String,
        productsById: Map<String, Product>,
        allProducts: List<Product>,
        isGlobalWholesaleMode: Boolean,
        learnedAliases: Map<String, VoiceAliasEntry>
    ): VoiceOrderAiResolution {
        val root = JSONObject(jsonString)
        val items = parseItemsFromRoot(root, productsById, allProducts, isGlobalWholesaleMode, learnedAliases)
        val commands = parseCommandsFromRoot(root)
        return VoiceOrderAiResolution(items = items, commands = commands)
    }

    private fun parseItemsFromRoot(
        root: JSONObject,
        productsById: Map<String, Product>,
        allProducts: List<Product>,
        isGlobalWholesaleMode: Boolean,
        learnedAliases: Map<String, VoiceAliasEntry>
    ): List<StagedVoiceLine> {
        val itemsArr = root.optJSONArray("items") ?: return emptyList()
        val staged = mutableListOf<StagedVoiceLine>()

        for (i in 0 until itemsArr.length()) {
            val obj = itemsArr.optJSONObject(i) ?: continue
            val productId = obj.optString("productId", "").trim()
            val spokenClause = obj.optString("spokenClause", "").trim()
            val rawQty = obj.optDouble("quantity", 1.0).takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            val rawUnit = obj.optString("unitHint", "").trim()
            val rawRupees = obj.optDouble("targetRupeeAmount", 0.0)
                .takeIf { it.isFinite() && it > 0.0 }

            val clause = ParsedVoiceClause(
                rawClause = spokenClause.ifBlank { productId },
                quantity = rawQty,
                unitHint = rawUnit,
                targetRupeeAmount = rawRupees,
                productQuery = spokenClause
            )

            val matchedProduct = productsById[productId]
            if (matchedProduct != null) {
                val pricing = VoiceQueryParser.resolvePricingForProduct(clause, matchedProduct, isGlobalWholesaleMode)
                val primaryMatch = VoiceProductMatch(
                    product = matchedProduct,
                    score = 940,
                    suggestedQty = pricing.quantity,
                    suggestedUnit = pricing.unitType,
                    matchedField = "ai_boost",
                    targetRupeeAmount = pricing.targetRupeeAmount,
                    exactSubtotalOverride = pricing.exactSubtotalOverride,
                    estimatedTotal = pricing.estimatedTotal
                )
                val alternates = if (spokenClause.isNotBlank()) {
                    VoiceQueryParser.rankMatchesForClause(
                        clause = clause,
                        products = allProducts,
                        limit = 4,
                        isGlobalWholesaleMode = isGlobalWholesaleMode,
                        learnedAliases = learnedAliases
                    )
                        .filter { it.product.id != matchedProduct.id }
                        .take(3)
                } else emptyList()

                staged.add(
                    StagedVoiceLine(
                        rawClause = clause.rawClause,
                        parsedClause = clause,
                        selectedMatch = primaryMatch,
                        alternateMatches = alternates,
                        quantity = pricing.quantity,
                        unitType = pricing.unitType,
                        targetRupeeAmount = pricing.targetRupeeAmount,
                        exactSubtotalOverride = pricing.exactSubtotalOverride,
                        estimatedTotal = pricing.estimatedTotal,
                        confidence = VoiceMatchConfidence.HIGH,
                        resolvedByAi = true
                    )
                )
            } else if (spokenClause.isNotBlank()) {
                val fallbackMatches = VoiceQueryParser.rankMatchesForClause(
                    clause = clause,
                    products = allProducts,
                    limit = 4,
                    isGlobalWholesaleMode = isGlobalWholesaleMode,
                    learnedAliases = learnedAliases
                )
                val top = fallbackMatches.firstOrNull()
                staged.add(
                    StagedVoiceLine(
                        rawClause = clause.rawClause,
                        parsedClause = clause,
                        selectedMatch = top,
                        alternateMatches = fallbackMatches.drop(1).take(3),
                        quantity = top?.suggestedQty ?: rawQty,
                        unitType = top?.suggestedUnit ?: rawUnit.ifBlank { "piece" },
                        targetRupeeAmount = top?.targetRupeeAmount ?: rawRupees,
                        exactSubtotalOverride = top?.exactSubtotalOverride,
                        estimatedTotal = top?.estimatedTotal ?: 0.0,
                        confidence = if (top != null) VoiceQueryParser.classifyConfidence(top.score) else VoiceMatchConfidence.UNMATCHED,
                        resolvedByAi = top != null
                    )
                )
            }
        }
        return staged
    }

    private fun parseCommandsFromRoot(root: JSONObject): List<VoiceBillCommand> {
        val arr = root.optJSONArray("commands") ?: return emptyList()
        val result = mutableListOf<VoiceBillCommand>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val type = obj.optString("type", "").trim().uppercase(Locale.ROOT)
            when (type) {
                "REMOVE_ITEM" -> {
                    val removeLast = obj.optBoolean("removeLast", false)
                    val query = obj.optString("itemQuery", "").trim()
                    if (removeLast || query.isNotBlank()) {
                        result.add(VoiceBillCommand.RemoveCartItem(itemQuery = query, removeLast = removeLast))
                    }
                }
                "UPDATE_QTY" -> {
                    val query = obj.optString("itemQuery", "").trim()
                    val qty = obj.optDouble("quantity", 0.0)
                    val unit = obj.optString("unitHint", "").trim()
                    if (query.isNotBlank() && qty.isFinite() && qty > 0.0) {
                        result.add(
                            VoiceBillCommand.UpdateCartItemQty(
                                itemQuery = query,
                                quantity = qty.coerceIn(0.05, 10_000.0),
                                unitHint = unit
                            )
                        )
                    }
                }
                "APPLY_DISCOUNT" -> {
                    val value = obj.optDouble("discountValue", -1.0)
                    val isPercent = obj.optBoolean("isPercent", false)
                    if (value.isFinite() && value >= 0.0) {
                        val bounded = if (isPercent) value.coerceIn(0.0, 100.0) else value.coerceIn(0.0, 100_000.0)
                        result.add(VoiceBillCommand.ApplyDiscount(value = bounded, isPercent = isPercent))
                    }
                }
                "SELECT_CUSTOMER" -> {
                    val query = obj.optString("customerQuery", "").trim()
                    if (query.length >= 2) {
                        result.add(VoiceBillCommand.SelectCustomer(query))
                    }
                }
                "SET_PAYMENT_MODE" -> {
                    val mode = obj.optString("paymentMode", "").trim().uppercase(Locale.ROOT)
                    if (mode in setOf("CASH", "UPI", "CREDIT")) {
                        result.add(VoiceBillCommand.SetPaymentMode(mode))
                    }
                }
                "HOLD_BILL" -> result.add(VoiceBillCommand.HoldBill)
                "CLEAR_BILL" -> result.add(VoiceBillCommand.RequestClearBill)
                "OPEN_CHECKOUT" -> result.add(VoiceBillCommand.OpenCheckout)
            }
        }
        return result
    }

    companion object {
        private const val TAG = "VoiceOrderAiService"
        private const val MAX_CATALOG_SHORTLIST = 120
        private const val MAX_PROMPT_ALIASES = 30

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        private val VOICE_ORDER_REST_SCHEMA: Map<String, Any> = mapOf(
            "type" to "OBJECT",
            "properties" to mapOf(
                "items" to mapOf(
                    "type" to "ARRAY",
                    "description" to "Ordered list of parsed items to add from the spoken counter order",
                    "items" to mapOf(
                        "type" to "OBJECT",
                        "properties" to mapOf(
                            "productId" to mapOf(
                                "type" to "STRING",
                                "description" to "Exact product id from the provided catalog that best matches the spoken item, or empty string if no reasonable catalog match exists"
                            ),
                            "spokenClause" to mapOf(
                                "type" to "STRING",
                                "description" to "Short portion of the customer utterance corresponding to this item"
                            ),
                            "quantity" to mapOf(
                                "type" to "NUMBER",
                                "description" to "Numeric quantity requested when specified by count/weight/volume (e.g. 2.0, 0.5, 500.0). Use 1.0 if omitted or if targetRupeeAmount is used."
                            ),
                            "unitHint" to mapOf(
                                "type" to "STRING",
                                "description" to "Normalized unit hint if spoken: kg, gm, l, ml, piece, packet, box, bottle, dozen, or empty string"
                            ),
                            "targetRupeeAmount" to mapOf(
                                "type" to "NUMBER",
                                "description" to "Rupee amount when customer asks by budget (e.g. 50.0 for '50 takar chini' or '20 rupees oil'), otherwise 0.0"
                            )
                        ),
                        "required" to listOf("productId", "spokenClause", "quantity")
                    )
                ),
                "commands" to mapOf(
                    "type" to "ARRAY",
                    "description" to "Optional bill-level commands spoken by the cashier",
                    "items" to mapOf(
                        "type" to "OBJECT",
                        "properties" to mapOf(
                            "type" to mapOf(
                                "type" to "STRING",
                                "description" to "One of: REMOVE_ITEM, UPDATE_QTY, APPLY_DISCOUNT, SELECT_CUSTOMER, SET_PAYMENT_MODE, HOLD_BILL, CLEAR_BILL, OPEN_CHECKOUT"
                            ),
                            "itemQuery" to mapOf("type" to "STRING"),
                            "removeLast" to mapOf("type" to "BOOLEAN"),
                            "quantity" to mapOf("type" to "NUMBER"),
                            "unitHint" to mapOf("type" to "STRING"),
                            "discountValue" to mapOf("type" to "NUMBER"),
                            "isPercent" to mapOf("type" to "BOOLEAN"),
                            "customerQuery" to mapOf("type" to "STRING"),
                            "paymentMode" to mapOf("type" to "STRING")
                        ),
                        "required" to listOf("type")
                    )
                )
            ),
            "required" to listOf("items")
        )

        private const val SYSTEM_INSTRUCTION = """
You parse spoken Bengali, English, or Banglish Indian retail grocery counter utterances into structured JSON with `items` (to add to bill) and optional `commands` (bill actions).
Rules:
1. Split multi-item orders into separate entries in `items`. Do NOT put bill commands inside `items`.
2. Recognize bill commands in Bengali, Banglish, or English and emit them in `commands`:
   - REMOVE_ITEM: "remove potato", "আলু বাদ দাও", "delete last item" (set removeLast=true for last item).
   - UPDATE_QTY: "make rice 3 kg", "চাল ৩ কেজি করো" (set itemQuery, quantity, unitHint).
   - APPLY_DISCOUNT: "10% discount", "২০ টাকা ছাড়", "remove discount" (discountValue=0).
   - SELECT_CUSTOMER: "customer Ramesh", "কাস্টমার সুমন".
   - SET_PAYMENT_MODE: "payment UPI", "খাতা করো" (CREDIT), "নগদ" (CASH).
   - HOLD_BILL: "hold bill", "বিল হোল্ড করো".
   - CLEAR_BILL: "clear bill", "বিল ক্লিয়ার".
   - OPEN_CHECKOUT: "checkout", "view bill", "বিল দেখাও".
3. Always prioritize Shop learned nicknames when a spoken phrase matches one.
4. Handle Bengali/Banglish/Hindi grocery terms accurately (chini=sugar, alu=potato, sorshe tel=mustard oil, peyaj=onion, dim=egg, saban=soap, cha=tea, lobon=salt, chal=rice, dal=lentil, muri=puffed rice, biskut=biscuit, gur=jaggery, posto=poppy seeds).
5. If a rupee budget is spoken ('50 takar chini', '৫০ টাকার চিনি'), set `targetRupeeAmount` to that rupee value and `quantity` to 1.0.
6. Otherwise set `targetRupeeAmount` to 0.0 and set `quantity` + `unitHint`. Convert fractions: half/আধা=0.5, দেড়=1.5, আড়াই=2.5, পোয়া=0.25.
7. Choose `productId` ONLY from the exact IDs in the provided store catalog. If nothing fits, set `productId` to "".
"""
    }
}
