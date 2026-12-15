package com.example.util

import com.example.data.ai.VoiceAliasEntry
import com.example.data.ai.VoiceAliasStore
import com.example.data.model.Customer
import com.example.ui.model.CartItem
import java.util.Locale

sealed interface VoiceBillCommand {
    data class RemoveCartItem(
        val itemQuery: String = "",
        val removeLast: Boolean = false
    ) : VoiceBillCommand

    data class UpdateCartItemQty(
        val itemQuery: String,
        val quantity: Double,
        val unitHint: String = ""
    ) : VoiceBillCommand

    data class ApplyDiscount(
        val value: Double,
        val isPercent: Boolean
    ) : VoiceBillCommand

    data class SelectCustomer(
        val customerQuery: String
    ) : VoiceBillCommand

    data class SetPaymentMode(
        val mode: String // "CASH", "UPI", "CREDIT"
    ) : VoiceBillCommand

    data object HoldBill : VoiceBillCommand
    data object RequestClearBill : VoiceBillCommand
    data object OpenCheckout : VoiceBillCommand
}

data class VoiceUtteranceSplit(
    val commands: List<VoiceBillCommand>,
    val itemClauses: List<String>
) {
    val remainingItemSpeech: String
        get() = itemClauses.joinToString(", ")
}

/**
 * Parses Bengali, Banglish, and English voice bill commands (remove item, change quantity,
 * apply discount, select customer, switch payment mode, hold bill, clear bill, checkout)
 * while preserving normal item-add clauses in mixed utterances.
 */
object VoiceBillCommandParser {

    private val CLAUSE_SPLIT_REGEX = Regex("""[,।;\n|+&]+|\s+(?:and|ar|aar|ebong|এবং|আর)\s+""", RegexOption.IGNORE_CASE)

    private val CLEAR_BILL_PHRASES = listOf(
        "clear bill", "clear cart", "empty bill", "empty cart", "cancel bill", "reset bill",
        "clear all", "delete all items", "remove all items",
        "বিল ক্লিয়ার", "বিল মুছে", "সব বাদ", "সব মুছে", "বিল বাতিল", "বিল খালি", "বিল রিসেট",
        "bill clear", "sob bad", "bill batil"
    )

    private val HOLD_BILL_PHRASES = listOf(
        "hold bill", "park bill", "hold order", "save draft", "hold this bill", "put on hold",
        "বিল হোল্ড", "হোল্ড বিল", "হোল্ড করো", "বিল রাখো", "বিল রেখে দাও", "বিল ধরে রাখো",
        "bill hold", "hold koro"
    )

    private val CHECKOUT_PHRASES = listOf(
        "checkout", "check out", "view bill", "open bill", "show bill", "complete bill",
        "finish bill", "proceed to bill", "go to bill", "print bill", "make bill",
        "বিল দেখাও", "বিল খোলো", "বিল দেখান", "চেকআউট", "বিল কমপ্লিট", "বিল তৈরি", "বিল প্রিন্ট",
        "bill dekhao", "bill kholo", "bill koro"
    )

    private val REMOVE_LAST_PHRASES = listOf(
        "remove last", "delete last", "undo last", "cancel last", "remove previous",
        "শেষেরটা বাদ", "শেষ আইটেম বাদ", "লাস্ট আইটেম বাদ", "লাস্টটা বাদ", "আগেরটা বাদ",
        "last item bad", "sesh item bad", "last ta bad"
    )

    private val DISCOUNT_KEYWORDS = listOf(
        "discount", "off", "less", "rebate", "ছাড়", "ছাড়", "ডিসকাউন্ট", "কম", "char", "chhar", "chhad"
    )

    private val REMOVE_PREFIX_REGEX = Regex(
        """^(?:please\s+)?(?:remove|delete|cancel|drop|hatao|bad\s+dao|baad\s+dao|মুছে\s+দাও|বাদ\s+দাও)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val REMOVE_SUFFIX_REGEX = Regex(
        """^(.+?)\s+(?:remove|delete|cancel|hatao|bad\s+dao|baad\s+dao|bad|baad|বাদ\s+দাও|বাদ\s+দিন|বাদ|মুছে\s+দাও|মুছে\s+ফেলো|ক্যানসেল\s+করো|ক্যানসেল)(?:\s+from\s+(?:bill|cart))?$""",
        RegexOption.IGNORE_CASE
    )

    private val UPDATE_QTY_EN_REGEX = Regex(
        """^(?:make|change|update|set)\s+(.+?)\s+(?:to\s+|quantity\s+to\s+|qty\s+to\s+)?(\d+(?:\.\d+)?)\s*([a-zA-Z\u0980-\u09FF]*)$""",
        RegexOption.IGNORE_CASE
    )
    private val UPDATE_QTY_BN_REGEX = Regex(
        """^(.+?)\s+(\d+(?:\.\d+)?)\s*([a-zA-Z\u0980-\u09FF]*)\s+(?:করে\s+দাও|করো|করুন|করে\s+দিন|kore\s+dao|koro)$""",
        RegexOption.IGNORE_CASE
    )

    private val CUSTOMER_PREFIX_REGEX = Regex(
        """^(?:select\s+|set\s+|assign\s+|add\s+|for\s+)?(?:customer|party|client|buyer|কাস্টমার|গ্রাহক|পার্টি)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val CUSTOMER_SUFFIX_REGEX = Regex(
        """^(.+?)\s+(?:customer|কাস্টমার|গ্রাহক)(?:\s+(?:select|set|সিলেক্ট\s+করো|করো))?$""",
        RegexOption.IGNORE_CASE
    )

    private val NUMBER_EXTRACT_REGEX = Regex("""(\d+(?:\.\d+)?)""")

    fun extractCommandsAndItems(rawSpeech: String): VoiceUtteranceSplit {
        val normalized = VoiceQueryParser.normalizeDigits(rawSpeech)
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (normalized.isBlank()) return VoiceUtteranceSplit(emptyList(), emptyList())

        val segments = CLAUSE_SPLIT_REGEX.split(normalized)
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val commands = mutableListOf<VoiceBillCommand>()
        val itemClauses = mutableListOf<String>()

        for (segment in segments) {
            val cmd = parseSingleCommand(segment)
            if (cmd != null) {
                commands.add(cmd)
            } else {
                itemClauses.add(segment)
            }
        }
        return VoiceUtteranceSplit(commands = commands, itemClauses = itemClauses)
    }

    fun parseSingleCommand(rawClause: String): VoiceBillCommand? {
        val clause = VoiceQueryParser.normalizeDigits(rawClause)
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (clause.length < 2) return null
        val lower = clause.lowercase(Locale.ROOT)

        // 1. Clear bill (requires 2-step confirmation in UI)
        if (CLEAR_BILL_PHRASES.any { lower.contains(it) }) {
            return VoiceBillCommand.RequestClearBill
        }

        // 2. Hold bill
        if (HOLD_BILL_PHRASES.any { lower.contains(it) }) {
            return VoiceBillCommand.HoldBill
        }

        // 3. Checkout / View Bill
        if (CHECKOUT_PHRASES.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") || lower.contains(it) }) {
            // Avoid mistaking "2 kg potato bill" if there are quantity tokens + product words; checkout phrases are short
            if (clause.split(" ").size <= 5) {
                return VoiceBillCommand.OpenCheckout
            }
        }

        // 4. Discount command (percent or flat rupee, or clear discount)
        parseDiscountCommand(clause, lower)?.let { return it }

        // 5. Payment mode switch (Cash / UPI / Khata)
        parsePaymentModeCommand(lower)?.let { return it }

        // 6. Remove last item
        if (REMOVE_LAST_PHRASES.any { lower.contains(it) }) {
            return VoiceBillCommand.RemoveCartItem(itemQuery = "", removeLast = true)
        }

        // 7. Select customer
        parseCustomerCommand(clause)?.let { return it }

        // 8. Update existing item quantity ("make rice 3 kg", "চাল ৩ কেজি করো")
        parseUpdateQtyCommand(clause)?.let { return it }

        // 9. Remove specific item ("remove potato", "আলু বাদ দাও")
        parseRemoveItemCommand(clause)?.let { return it }

        return null
    }

    private fun parseDiscountCommand(clause: String, lower: String): VoiceBillCommand.ApplyDiscount? {
        val hasDiscountWord = DISCOUNT_KEYWORDS.any { lower.contains(it) } ||
            lower.contains("%") ||
            lower.contains("percent") ||
            lower.contains("পার্সেন্ট") ||
            lower.contains("শতাংশ")
        if (!hasDiscountWord) return null

        // "remove discount" / "clear discount" / "no discount" / "ছাড় বাদ"
        if (lower.contains("remove discount") || lower.contains("clear discount") ||
            lower.contains("no discount") || lower.contains("zero discount") ||
            lower.contains("ছাড় বাদ") || lower.contains("ডিসকাউন্ট বাদ")
        ) {
            return VoiceBillCommand.ApplyDiscount(value = 0.0, isPercent = false)
        }

        // Avoid capturing "কম দাম" if there is no number
        val numberMatch = NUMBER_EXTRACT_REGEX.find(lower)
        val numericValue = numberMatch?.groupValues?.get(1)?.toDoubleOrNull()
            ?: extractBengaliOrEnglishWordNumber(lower)
            ?: return null

        val isPercent = lower.contains("%") ||
            lower.contains("percent") ||
            lower.contains("parcent") ||
            lower.contains("পার্সেন্ট") ||
            lower.contains("শতাংশ")

        val bounded = if (isPercent) {
            numericValue.coerceIn(0.0, 100.0)
        } else {
            numericValue.coerceIn(0.0, 100_000.0)
        }
        return VoiceBillCommand.ApplyDiscount(value = bounded, isPercent = isPercent)
    }

    private fun parsePaymentModeCommand(lower: String): VoiceBillCommand.SetPaymentMode? {
        val tokens = lower.split(" ").filter { it.isNotBlank() }
        if (tokens.size > 5) return null

        val hasPaymentIntent = tokens.any {
            it in setOf(
                "payment", "pay", "mode", "bill", "by", "in", "on", "to",
                "করো", "দাও", "পেমেন্ট", "মোড", "koro", "dao"
            )
        } || tokens.size <= 2

        if (!hasPaymentIntent) return null

        return when {
            lower.contains("upi") || lower.contains("ইউপিআই") || lower.contains("online") ||
                lower.contains("অনলাইন") || lower.contains("phonepe") || lower.contains("gpay") ||
                lower.contains("paytm") -> VoiceBillCommand.SetPaymentMode("UPI")

            lower.contains("khata") || lower.contains("credit") || lower.contains("baki") ||
                lower.contains("খাতা") || lower.contains("বাকি") || lower.contains("বাকিতে") ||
                lower.contains("ধার") -> {
                // Only treat as payment mode if no customer name follows ("khata Ramesh" is handled later if longer)
                val stripped = lower
                    .replace(Regex("""\b(payment|pay|mode|bill|in|on|to|koro|dao|khata|credit|baki)\b"""), "")
                    .replace("খাতা", "")
                    .replace("বাকিতে", "")
                    .replace("বাকি", "")
                    .replace("করো", "")
                    .replace("দাও", "")
                    .replace("পেমেন্ট", "")
                    .trim()
                if (stripped.isBlank()) VoiceBillCommand.SetPaymentMode("CREDIT") else null
            }

            lower.contains("cash") || lower.contains("ক্যাশ") || lower.contains("নগদ") ||
                lower.contains("nogod") -> VoiceBillCommand.SetPaymentMode("CASH")

            else -> null
        }
    }

    private fun parseCustomerCommand(clause: String): VoiceBillCommand.SelectCustomer? {
        val prefix = CUSTOMER_PREFIX_REGEX.matchEntire(clause)
        if (prefix != null) {
            val name = cleanEntityTarget(prefix.groupValues[1])
            if (name.length >= 2) return VoiceBillCommand.SelectCustomer(name)
        }
        val suffix = CUSTOMER_SUFFIX_REGEX.matchEntire(clause)
        if (suffix != null) {
            val name = cleanEntityTarget(suffix.groupValues[1])
            if (name.length >= 2) return VoiceBillCommand.SelectCustomer(name)
        }
        return null
    }

    private fun parseUpdateQtyCommand(clause: String): VoiceBillCommand.UpdateCartItemQty? {
        val en = UPDATE_QTY_EN_REGEX.matchEntire(clause)
        if (en != null) {
            val target = cleanEntityTarget(en.groupValues[1])
            val qty = en.groupValues[2].toDoubleOrNull()
            val unit = en.groupValues[3].trim()
            if (target.length >= 2 && qty != null && qty > 0.0) {
                return VoiceBillCommand.UpdateCartItemQty(
                    itemQuery = target,
                    quantity = qty.coerceIn(0.05, 10_000.0),
                    unitHint = unit
                )
            }
        }
        val bn = UPDATE_QTY_BN_REGEX.matchEntire(clause)
        if (bn != null) {
            val target = cleanEntityTarget(bn.groupValues[1])
            val qty = bn.groupValues[2].toDoubleOrNull()
            val unit = bn.groupValues[3].trim()
            if (target.length >= 2 && qty != null && qty > 0.0) {
                return VoiceBillCommand.UpdateCartItemQty(
                    itemQuery = target,
                    quantity = qty.coerceIn(0.05, 10_000.0),
                    unitHint = unit
                )
            }
        }
        return null
    }

    private fun parseRemoveItemCommand(clause: String): VoiceBillCommand.RemoveCartItem? {
        val prefix = REMOVE_PREFIX_REGEX.matchEntire(clause)
        if (prefix != null) {
            val target = cleanEntityTarget(prefix.groupValues[1])
            if (target.isBlank() || target in setOf("last", "item", "last item", "this", "it")) {
                return VoiceBillCommand.RemoveCartItem(itemQuery = "", removeLast = true)
            }
            return VoiceBillCommand.RemoveCartItem(itemQuery = target, removeLast = false)
        }
        val suffix = REMOVE_SUFFIX_REGEX.matchEntire(clause)
        if (suffix != null) {
            val target = cleanEntityTarget(suffix.groupValues[1])
            if (target.isNotBlank()) {
                return VoiceBillCommand.RemoveCartItem(itemQuery = target, removeLast = false)
            }
        }
        return null
    }

    private fun cleanEntityTarget(raw: String): String {
        return raw
            .replace(Regex("""\b(?:from\s+(?:the\s+)?(?:bill|cart)|the|item|product|please|bill|cart)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun extractBengaliOrEnglishWordNumber(lower: String): Double? {
        val map = mapOf(
            "five" to 5.0, "পাঁচ" to 5.0, "pach" to 5.0,
            "ten" to 10.0, "দশ" to 10.0, "dosh" to 10.0,
            "fifteen" to 15.0, "পনেরো" to 15.0,
            "twenty" to 20.0, "কুড়ি" to 20.0, "বিশ" to 20.0, "kuri" to 20.0,
            "twenty five" to 25.0, "পঁচিশ" to 25.0,
            "thirty" to 30.0, "তিরিশ" to 30.0, "ত্রিশ" to 30.0,
            "forty" to 40.0, "চল্লিশ" to 40.0,
            "fifty" to 50.0, "পঞ্চাশ" to 50.0, "ponchash" to 50.0,
            "hundred" to 100.0, "একশো" to 100.0, "একশ" to 100.0
        )
        return map.entries.firstOrNull { lower.contains(it.key) }?.value
    }

    /**
     * Matches a spoken item query against the current cart using learned aliases, exact/phonetic
     * matching, and VoiceQueryParser synonym ranking.
     */
    fun matchCartItem(
        itemQuery: String,
        cartItems: List<CartItem>,
        learnedAliases: Map<String, VoiceAliasEntry> = emptyMap()
    ): CartItem? {
        if (cartItems.isEmpty()) return null
        val cleaned = itemQuery.trim()
        if (cleaned.isBlank()) return cartItems.lastOrNull()

        val alias = VoiceAliasStore.findMatchingAlias(cleaned, learnedAliases)
        if (alias != null) {
            cartItems.firstOrNull { it.product.id == alias.productId }?.let { return it }
        }

        val cartProducts = cartItems.map { it.product }.distinctBy { it.id }
        val ranked = VoiceQueryParser.rankMatchesForClause(
            clause = ParsedVoiceClause(rawClause = cleaned, productQuery = cleaned),
            products = cartProducts,
            limit = 1,
            learnedAliases = learnedAliases
        )
        val bestProductId = ranked.firstOrNull()?.product?.id ?: return null
        return cartItems.lastOrNull { it.product.id == bestProductId }
    }

    /**
     * Fuzzy-matches a spoken customer name or phone number against active store customers.
     */
    fun matchCustomer(
        customerQuery: String,
        customers: List<Customer>
    ): Customer? {
        val query = VoiceQueryParser.normalizeDigits(customerQuery).trim().lowercase(Locale.ROOT)
        if (query.length < 2) return null
        val queryPhon = VoiceQueryParser.phoneticNormalizeLatin(query)
        val queryTokens = query.split(Regex("""\s+""")).filter { it.length >= 2 }

        val active = customers.filter { !it.isDeleted }
        return active.mapNotNull { customer ->
            val nameLower = customer.name.trim().lowercase(Locale.ROOT)
            val namePhon = VoiceQueryParser.phoneticNormalizeLatin(nameLower)
            val phoneClean = customer.phone.filter { it.isDigit() }
            val score = when {
                nameLower == query -> 100
                phoneClean.isNotBlank() && phoneClean.endsWith(query) && query.length >= 4 -> 98
                queryPhon.length >= 3 && namePhon == queryPhon -> 92
                nameLower.startsWith(query) || (queryPhon.length >= 3 && namePhon.startsWith(queryPhon)) -> 85
                nameLower.contains(query) || (queryPhon.length >= 3 && namePhon.contains(queryPhon)) -> 75
                queryTokens.isNotEmpty() && queryTokens.all { tok ->
                    nameLower.contains(tok) || namePhon.contains(VoiceQueryParser.phoneticNormalizeLatin(tok))
                } -> 68
                else -> 0
            }
            if (score > 0) customer to score else null
        }.maxByOrNull { it.second }?.first
    }
}
