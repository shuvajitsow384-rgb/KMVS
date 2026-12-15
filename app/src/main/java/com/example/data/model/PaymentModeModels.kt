package com.example.data.model

import com.example.util.BillDiscountCalculator
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Accounting & settlement behavior for a payment mode.
 * Built-in modes map 1:1 to CASH_LIKE, UPI_LIKE, CREDIT.
 * Custom modes created in Settings choose CASH_LIKE or UPI_LIKE (both treated as paid at checkout).
 */
enum class PaymentModeBehavior(
    val key: String,
    val labelEn: String,
    val labelBn: String,
    val groupTitleEn: String,
    val groupTitleBn: String
) {
    CASH_LIKE(
        key = "CASH_LIKE",
        labelEn = "Cash-like (paid)",
        labelBn = "নগদ-ধরনের (পরিশোধিত)",
        groupTitleEn = "Cash & Cash-like",
        groupTitleBn = "নগদ ও নগদ-ধরনের"
    ),
    UPI_LIKE(
        key = "UPI_LIKE",
        labelEn = "Bank/UPI-like (paid)",
        labelBn = "ব্যাংক/UPI-ধরনের (পরিশোধিত)",
        groupTitleEn = "Bank / UPI & Digital",
        groupTitleBn = "ব্যাংক / UPI ও ডিজিটাল"
    ),
    CREDIT(
        key = "CREDIT",
        labelEn = "Credit (Khata)",
        labelBn = "বাকি (খাতা)",
        groupTitleEn = "Credit (Khata)",
        groupTitleBn = "বাকি (খাতা)"
    );

    companion object {
        fun fromKey(raw: String?): PaymentModeBehavior {
            return when (raw?.trim()?.uppercase(Locale.ROOT)) {
                "CASH_LIKE", "CASH" -> CASH_LIKE
                "UPI_LIKE", "BANK_UPI_LIKE", "UPI", "BANK" -> UPI_LIKE
                "CREDIT", "KHATA" -> CREDIT
                else -> UPI_LIKE
            }
        }
    }
}

data class PaymentModeOption(
    val id: String,
    val nameEn: String,
    val nameBn: String = "",
    val behavior: PaymentModeBehavior,
    val isBuiltIn: Boolean = false,
    val isHidden: Boolean = false,
    val sortOrder: Int = 0
) {
    /**
     * Exact value saved in Sale.paymentMode / OnlineOrder.paymentMode.
     * Built-in modes always use canonical keys ("CASH", "UPI", "CREDIT").
     * Custom modes store their English name directly so deleting/hiding the mode later
     * never breaks or obscures historical records, receipts, or reports.
     */
    val storageKey: String
        get() = if (isBuiltIn) id else nameEn.trim()

    fun displayLabel(isBn: Boolean): String {
        return if (isBn && nameBn.isNotBlank()) nameBn.trim() else nameEn.trim()
    }
}

data class PaymentModeBreakdownEntry(
    val modeKey: String,
    val displayNameEn: String,
    val displayNameBn: String,
    val behavior: PaymentModeBehavior,
    val amount: Double,
    val billCount: Int,
    val isBuiltIn: Boolean = false
) {
    fun displayLabel(isBn: Boolean): String =
        if (isBn && displayNameBn.isNotBlank()) displayNameBn else displayNameEn
}

data class PaymentModeGroupSummary(
    val cashLikeTotal: Double,
    val upiLikeTotal: Double,
    val creditTotal: Double,
    val grandTotal: Double,
    val entries: List<PaymentModeBreakdownEntry>,
    val cashLikeEntries: List<PaymentModeBreakdownEntry>,
    val upiLikeEntries: List<PaymentModeBreakdownEntry>,
    val creditEntries: List<PaymentModeBreakdownEntry>
) {
    val hasCustomModesWithSales: Boolean
        get() = entries.any { !it.isBuiltIn && kotlin.math.abs(it.amount) > 0.005 }
}

object PaymentModeRegistry {
    const val ID_CASH = "CASH"
    const val ID_UPI = "UPI"
    const val ID_CREDIT = "CREDIT"
    const val ID_SPLIT = "SPLIT"

    val BUILT_IN_MODES: List<PaymentModeOption> = listOf(
        PaymentModeOption(
            id = ID_CASH,
            nameEn = "Cash",
            nameBn = "নগদ",
            behavior = PaymentModeBehavior.CASH_LIKE,
            isBuiltIn = true,
            isHidden = false,
            sortOrder = 0
        ),
        PaymentModeOption(
            id = ID_UPI,
            nameEn = "UPI",
            nameBn = "ইউপিআই",
            behavior = PaymentModeBehavior.UPI_LIKE,
            isBuiltIn = true,
            isHidden = false,
            sortOrder = 1
        ),
        PaymentModeOption(
            id = ID_CREDIT,
            nameEn = "Credit (Khata)",
            nameBn = "বাকি (খাতা)",
            behavior = PaymentModeBehavior.CREDIT,
            isBuiltIn = true,
            isHidden = false,
            sortOrder = 2
        )
    )

    private val RESERVED_BUILTIN_KEYS = setOf("cash", "upi", "credit", "khata", "credit (khata)", "split", "cash + upi", "hold")

    fun createCustomMode(
        nameEn: String,
        nameBn: String,
        behavior: PaymentModeBehavior,
        sortOrder: Int
    ): PaymentModeOption {
        val safeBehavior = if (behavior == PaymentModeBehavior.CREDIT) {
            PaymentModeBehavior.UPI_LIKE
        } else {
            behavior
        }
        return PaymentModeOption(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            nameEn = nameEn.trim(),
            nameBn = nameBn.trim(),
            behavior = safeBehavior,
            isBuiltIn = false,
            isHidden = false,
            sortOrder = sortOrder
        )
    }

    fun isReservedBuiltInName(rawName: String): Boolean {
        return rawName.trim().lowercase(Locale.ROOT) in RESERVED_BUILTIN_KEYS
    }

    fun isBuiltInKey(rawMode: String?): Boolean {
        return when (rawMode?.trim()?.uppercase(Locale.ROOT)) {
            ID_CASH, ID_UPI, ID_CREDIT, ID_SPLIT -> true
            else -> false
        }
    }

    fun isCreditMode(rawMode: String?): Boolean {
        val norm = rawMode?.trim()?.uppercase(Locale.ROOT).orEmpty()
        return norm == ID_CREDIT || norm == "KHATA"
    }

    /**
     * Normalizes a list of payment modes so the 3 built-in modes (Cash, UPI, Credit)
     * are always present, never hidden, and never deleted, followed/interleaved cleanly
     * with unique custom modes.
     */
    fun normalizeModes(rawModes: List<PaymentModeOption>): List<PaymentModeOption> {
        val builtInById = BUILT_IN_MODES.associateBy { it.id }
        val customSeenNames = mutableSetOf<String>()
        val customSeenIds = mutableSetOf<String>()
        val normalizedCustom = mutableListOf<PaymentModeOption>()

        val rawCustom = rawModes
            .filter { !it.isBuiltIn && it.id.uppercase(Locale.ROOT) !in builtInById.keys }
            .sortedBy { it.sortOrder }

        for (item in rawCustom) {
            val cleanEn = item.nameEn.trim()
            if (cleanEn.isBlank()) continue
            val lower = cleanEn.lowercase(Locale.ROOT)
            if (lower in RESERVED_BUILTIN_KEYS) continue
            if (!customSeenNames.add(lower)) continue
            val cleanId = item.id.trim().takeIf { it.isNotBlank() && customSeenIds.add(it) }
                ?: "custom_${UUID.randomUUID().toString().take(8)}".also { customSeenIds.add(it) }
            val safeBehavior = if (item.behavior == PaymentModeBehavior.CREDIT) {
                PaymentModeBehavior.UPI_LIKE
            } else {
                item.behavior
            }
            normalizedCustom += item.copy(
                id = cleanId,
                nameEn = cleanEn,
                nameBn = item.nameBn.trim(),
                behavior = safeBehavior,
                isBuiltIn = false
            )
        }

        // Preserve relative order of built-ins (always first by default, or sorted if custom sortOrders exist)
        val builtIns = BUILT_IN_MODES.mapIndexed { idx, base ->
            base.copy(sortOrder = idx, isBuiltIn = true, isHidden = false)
        }
        val customsIndexed = normalizedCustom.mapIndexed { idx, custom ->
            custom.copy(sortOrder = builtIns.size + idx)
        }
        return builtIns + customsIndexed
    }

    /**
     * Returns only visible modes for POS checkout and Online Order completion.
     */
    fun visibleModes(modes: List<PaymentModeOption>): List<PaymentModeOption> {
        return normalizeModes(modes).filter { it.isBuiltIn || !it.isHidden }
    }

    /**
     * Extracts only custom modes (for compact storage in Firestore store_settings/main_store_profile).
     */
    fun customModesOnly(modes: List<PaymentModeOption>): List<PaymentModeOption> {
        return normalizeModes(modes).filter { !it.isBuiltIn }
    }

    /**
     * Normalizes a raw payment mode string into the canonical value stored in Sale / OnlineOrder.
     * Built-ins normalize to "CASH", "UPI", "CREDIT".
     * Custom modes preserve their configured display name (e.g., "PhonePe", "Cheque").
     */
    fun canonicalStorageKey(
        rawMode: String?,
        configuredModes: List<PaymentModeOption> = emptyList()
    ): String {
        val trimmed = rawMode?.trim().orEmpty()
        if (trimmed.isBlank()) return ID_CASH
        return when (trimmed.uppercase(Locale.ROOT)) {
            ID_CASH -> ID_CASH
            ID_UPI, "ONLINE" -> ID_UPI
            ID_CREDIT, "KHATA" -> ID_CREDIT
            ID_SPLIT -> ID_SPLIT
            "HOLD" -> "HOLD"
            else -> {
                val matched = configuredModes.firstOrNull {
                    it.id.equals(trimmed, ignoreCase = true) ||
                        it.nameEn.equals(trimmed, ignoreCase = true) ||
                        (it.nameBn.isNotBlank() && it.nameBn.equals(trimmed, ignoreCase = true))
                }
                matched?.storageKey ?: trimmed
            }
        }
    }

    fun findMode(
        rawMode: String?,
        configuredModes: List<PaymentModeOption>
    ): PaymentModeOption? {
        val trimmed = rawMode?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val normalized = normalizeModes(configuredModes)
        return normalized.firstOrNull {
            it.id.equals(trimmed, ignoreCase = true) ||
                it.storageKey.equals(trimmed, ignoreCase = true) ||
                it.nameEn.equals(trimmed, ignoreCase = true) ||
                (it.nameBn.isNotBlank() && it.nameBn.equals(trimmed, ignoreCase = true))
        }
    }

    /**
     * Resolves the accounting behavior group (CASH_LIKE, UPI_LIKE, or CREDIT) for any payment mode,
     * including currently hidden or previously deleted historical modes.
     */
    fun resolveBehavior(
        rawMode: String?,
        configuredModes: List<PaymentModeOption>,
        behaviorHistory: Map<String, String> = emptyMap()
    ): PaymentModeBehavior {
        val trimmed = rawMode?.trim().orEmpty()
        val upper = trimmed.uppercase(Locale.ROOT)
        when (upper) {
            ID_CASH, "COD" -> return PaymentModeBehavior.CASH_LIKE
            ID_UPI, "ONLINE" -> return PaymentModeBehavior.UPI_LIKE
            ID_CREDIT, "KHATA" -> return PaymentModeBehavior.CREDIT
        }
        val matched = findMode(trimmed, configuredModes)
        if (matched != null) return matched.behavior

        val historyKey = trimmed.lowercase(Locale.ROOT)
        val historical = behaviorHistory[historyKey]
        if (!historical.isNullOrBlank()) {
            return PaymentModeBehavior.fromKey(historical)
        }

        // Safe fallback heuristic for legacy/deleted modes without history entry
        return when {
            historyKey.contains("credit") || historyKey.contains("khata") -> PaymentModeBehavior.CREDIT
            historyKey.contains("cash") || historyKey.contains("cod") -> PaymentModeBehavior.CASH_LIKE
            else -> PaymentModeBehavior.UPI_LIKE
        }
    }

    fun resolveDisplayLabel(
        rawMode: String,
        isBn: Boolean,
        configuredModes: List<PaymentModeOption>
    ): String {
        val trimmed = rawMode.trim()
        if (trimmed.isBlank()) return if (isBn) "নগদ" else "Cash"
        val matched = findMode(trimmed, configuredModes)
        if (matched != null) return matched.displayLabel(isBn)
        return when (trimmed.uppercase(Locale.ROOT)) {
            ID_CASH -> if (isBn) "নগদ" else "Cash"
            ID_UPI, "ONLINE" -> if (isBn) "ইউপিআই" else "UPI"
            ID_CREDIT, "KHATA" -> if (isBn) "বাকি (খাতা)" else "Credit (Khata)"
            ID_SPLIT -> if (isBn) "নগদ + UPI" else "Split (Cash + UPI)"
            "HOLD" -> if (isBn) "হোল্ড" else "Hold"
            else -> trimmed
        }
    }

    fun resolveReceiptLabel(
        rawMode: String,
        isBn: Boolean,
        dualLanguage: Boolean,
        configuredModes: List<PaymentModeOption>
    ): String {
        val trimmed = rawMode.trim()
        return when (trimmed.uppercase(Locale.ROOT)) {
            ID_CASH -> when {
                isBn && dualLanguage -> "নগদ (CASH)"
                isBn -> "নগদ"
                else -> "CASH"
            }
            ID_UPI, "ONLINE" -> when {
                isBn && dualLanguage -> "ইউপিআই (UPI)"
                isBn -> "ইউপিআই"
                else -> "UPI"
            }
            ID_CREDIT, "KHATA" -> when {
                isBn && dualLanguage -> "বাকি খাতা (CREDIT)"
                isBn -> "বাকি (খাতা)"
                else -> if (dualLanguage) "CREDIT (KHATA)" else "CREDIT"
            }
            ID_SPLIT -> when {
                isBn && dualLanguage -> "নগদ + UPI (SPLIT)"
                isBn -> "নগদ + UPI"
                else -> "SPLIT (Cash + UPI)"
            }
            "HOLD" -> when {
                isBn && dualLanguage -> "হোল্ড (HOLD)"
                isBn -> "হোল্ড"
                else -> "HOLD"
            }
            else -> {
                val matched = findMode(trimmed, configuredModes)
                if (matched != null && isBn && matched.nameBn.isNotBlank()) {
                    if (dualLanguage && !matched.nameBn.equals(matched.nameEn, ignoreCase = true)) {
                        "${matched.nameBn} (${matched.nameEn})"
                    } else {
                        matched.nameBn
                    }
                } else {
                    matched?.nameEn ?: trimmed
                }
            }
        }
    }

    /**
     * Merges current custom mode names -> behaviors into the historical map so that
     * renaming or deleting a custom mode never loses its behavior grouping for older bills.
     */
    fun buildUpdatedBehaviorHistory(
        existing: Map<String, String>,
        modes: List<PaymentModeOption>
    ): Map<String, String> {
        val merged = linkedMapOf<String, String>()
        existing.forEach { (k, v) ->
            val cleanKey = k.trim().lowercase(Locale.ROOT)
            if (cleanKey.isNotBlank() && v.isNotBlank()) {
                merged[cleanKey] = PaymentModeBehavior.fromKey(v).key
            }
        }
        customModesOnly(modes).forEach { mode ->
            val key = mode.nameEn.trim().lowercase(Locale.ROOT)
            if (key.isNotBlank()) {
                merged[key] = mode.behavior.key
            }
        }
        return merged
    }

    /**
     * Computes exact payment mode totals grouped by behavior type (CASH_LIKE, UPI_LIKE, CREDIT)
     * across sales + optional return adjustments.
     *
     * Invariant: cashLikeTotal + upiLikeTotal + creditTotal == sum(saleRevenue) + sum(returnAdjustments).
     * Partial payments (paid part via Cash/UPI/Custom + due part on Credit) split cleanly between
     * the paid mode and Credit so zero rupees are ever hidden or double-counted.
     */
    fun summarizeSales(
        sales: List<Sale>,
        configuredModes: List<PaymentModeOption>,
        behaviorHistory: Map<String, String> = emptyMap(),
        saleRevenueResolver: (Sale) -> Double = { s ->
            if (s.finalAmount > 0.0 || s.totalAmount <= 0.0) s.finalAmount
            else (s.totalAmount - s.discount).coerceAtLeast(0.0)
        },
        returnModeAdjustments: Map<String, Double> = emptyMap()
    ): PaymentModeGroupSummary {
        data class ModeAccum(
            val modeKey: String,
            val displayNameEn: String,
            val displayNameBn: String,
            val behavior: PaymentModeBehavior,
            val isBuiltIn: Boolean,
            var amount: Double = 0.0,
            var billCount: Int = 0
        )

        val accums = linkedMapOf<String, ModeAccum>()

        fun getOrCreateAccum(rawKey: String): ModeAccum {
            val canonical = canonicalStorageKey(rawKey, configuredModes)
            val mapKey = canonical.lowercase(Locale.ROOT)
            return accums.getOrPut(mapKey) {
                val matched = findMode(canonical, configuredModes)
                val behavior = resolveBehavior(canonical, configuredModes, behaviorHistory)
                val isBuiltIn = isBuiltInKey(canonical)
                val nameEn = when {
                    matched != null -> matched.nameEn
                    canonical == ID_CASH -> "Cash"
                    canonical == ID_UPI -> "UPI"
                    canonical == ID_CREDIT -> "Credit (Khata)"
                    else -> canonical
                }
                val nameBn = when {
                    matched != null -> matched.nameBn
                    canonical == ID_CASH -> "নগদ"
                    canonical == ID_UPI -> "ইউপিআই"
                    canonical == ID_CREDIT -> "বাকি (খাতা)"
                    else -> ""
                }
                ModeAccum(
                    modeKey = canonical,
                    displayNameEn = nameEn,
                    displayNameBn = nameBn,
                    behavior = behavior,
                    isBuiltIn = isBuiltIn
                )
            }
        }

        // Seed built-ins in canonical order so built-in rows always appear predictably
        getOrCreateAccum(ID_CASH)
        getOrCreateAccum(ID_UPI)
        getOrCreateAccum(ID_CREDIT)

        for (sale in sales) {
            if (sale.isHeld) continue
            val rev = saleRevenueResolver(sale).coerceAtLeast(0.0)
            if (rev <= 0.0001) continue

            val canonicalMode = canonicalStorageKey(sale.paymentMode, configuredModes)
            val behavior = resolveBehavior(canonicalMode, configuredModes, behaviorHistory)

            if (canonicalMode == ID_SPLIT) {
                val duePart = if (sale.dueAmount > 0.005) sale.dueAmount.coerceIn(0.0, rev) else 0.0
                val paidPart = (rev - duePart).coerceAtLeast(0.0)
                val splitAlloc = com.example.util.SplitPaymentLogic.resolveSaleSplitAllocation(sale, paidPart)
                if (splitAlloc != null) {
                    if (splitAlloc.cashAmount > 0.005) {
                        val cashAcc = getOrCreateAccum(ID_CASH)
                        cashAcc.amount += splitAlloc.cashAmount
                        cashAcc.billCount += 1
                    }
                    if (splitAlloc.upiAmount > 0.005) {
                        val upiAcc = getOrCreateAccum(ID_UPI)
                        upiAcc.amount += splitAlloc.upiAmount
                        if (splitAlloc.cashAmount <= 0.005) upiAcc.billCount += 1
                    }
                } else if (paidPart > 0.005) {
                    val cashAcc = getOrCreateAccum(ID_CASH)
                    cashAcc.amount += paidPart
                    cashAcc.billCount += 1
                }
                if (duePart > 0.005) {
                    val creditAcc = getOrCreateAccum(ID_CREDIT)
                    creditAcc.amount += duePart
                    if (paidPart <= 0.005) creditAcc.billCount += 1
                }
            } else if (behavior == PaymentModeBehavior.CREDIT) {
                val duePart = when {
                    sale.dueAmount > 0.005 -> sale.dueAmount.coerceIn(0.0, rev)
                    sale.receivedAmount > 0.005 -> (rev - sale.receivedAmount).coerceAtLeast(0.0)
                    else -> rev
                }
                val paidPart = (rev - duePart).coerceAtLeast(0.0)
                if (duePart > 0.005) {
                    val creditAcc = getOrCreateAccum(ID_CREDIT)
                    creditAcc.amount += duePart
                    creditAcc.billCount += 1
                }
                if (paidPart > 0.005) {
                    val cashAcc = getOrCreateAccum(ID_CASH)
                    cashAcc.amount += paidPart
                    if (duePart <= 0.005) cashAcc.billCount += 1
                }
            } else {
                val duePart = if (sale.dueAmount > 0.005) sale.dueAmount.coerceIn(0.0, rev) else 0.0
                val paidPart = (rev - duePart).coerceAtLeast(0.0)
                if (paidPart > 0.005) {
                    val paidAcc = getOrCreateAccum(canonicalMode)
                    paidAcc.amount += paidPart
                    paidAcc.billCount += 1
                }
                if (duePart > 0.005) {
                    val creditAcc = getOrCreateAccum(ID_CREDIT)
                    creditAcc.amount += duePart
                    if (paidPart <= 0.005) creditAcc.billCount += 1
                }
            }
        }

        // Apply return/exchange settlement adjustments to their exact payment modes
        returnModeAdjustments.forEach { (rawMode, delta) ->
            if (kotlin.math.abs(delta) > 0.0001) {
                val acc = getOrCreateAccum(rawMode)
                acc.amount += delta
            }
        }

        val allEntries = accums.values.map { acc ->
            PaymentModeBreakdownEntry(
                modeKey = acc.modeKey,
                displayNameEn = acc.displayNameEn,
                displayNameBn = acc.displayNameBn,
                behavior = acc.behavior,
                amount = BillDiscountCalculator.round2(acc.amount),
                billCount = acc.billCount,
                isBuiltIn = acc.isBuiltIn
            )
        }

        val cashEntries = allEntries.filter { it.behavior == PaymentModeBehavior.CASH_LIKE }
        val upiEntries = allEntries.filter { it.behavior == PaymentModeBehavior.UPI_LIKE }
        val creditEntries = allEntries.filter { it.behavior == PaymentModeBehavior.CREDIT }

        val cashTotal = BillDiscountCalculator.round2(cashEntries.sumOf { it.amount })
        val upiTotal = BillDiscountCalculator.round2(upiEntries.sumOf { it.amount })
        val creditTotal = BillDiscountCalculator.round2(creditEntries.sumOf { it.amount })
        val grandTotal = BillDiscountCalculator.round2(cashTotal + upiTotal + creditTotal)

        return PaymentModeGroupSummary(
            cashLikeTotal = cashTotal,
            upiLikeTotal = upiTotal,
            creditTotal = creditTotal,
            grandTotal = grandTotal,
            entries = allEntries,
            cashLikeEntries = cashEntries,
            upiLikeEntries = upiEntries,
            creditEntries = creditEntries
        )
    }

    // ---- Serialization helpers (DataStore JSON & Firestore Maps) ----

    fun encodeModesJson(modes: List<PaymentModeOption>): String {
        val arr = JSONArray()
        customModesOnly(modes).forEach { mode ->
            val obj = JSONObject()
            obj.put("id", mode.id)
            obj.put("nameEn", mode.nameEn)
            obj.put("nameBn", mode.nameBn)
            obj.put("behavior", mode.behavior.key)
            obj.put("isHidden", mode.isHidden)
            obj.put("sortOrder", mode.sortOrder)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeModesJson(raw: String?): List<PaymentModeOption> {
        if (raw.isNullOrBlank()) return BUILT_IN_MODES
        return try {
            val arr = JSONArray(raw)
            val parsed = mutableListOf<PaymentModeOption>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val nameEn = obj.optString("nameEn", "").trim()
                if (nameEn.isBlank()) continue
                parsed += PaymentModeOption(
                    id = obj.optString("id", "").trim(),
                    nameEn = nameEn,
                    nameBn = obj.optString("nameBn", "").trim(),
                    behavior = PaymentModeBehavior.fromKey(obj.optString("behavior", "UPI_LIKE")),
                    isBuiltIn = false,
                    isHidden = obj.optBoolean("isHidden", false),
                    sortOrder = obj.optInt("sortOrder", i + BUILT_IN_MODES.size)
                )
            }
            normalizeModes(parsed)
        } catch (_: Exception) {
            BUILT_IN_MODES
        }
    }

    fun encodeBehaviorHistoryJson(history: Map<String, String>): String {
        val obj = JSONObject()
        history.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) obj.put(k, v)
        }
        return obj.toString()
    }

    fun decodeBehaviorHistoryJson(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "").trim()
                if (k.isNotBlank() && v.isNotBlank()) {
                    out[k.lowercase(Locale.ROOT)] = PaymentModeBehavior.fromKey(v).key
                }
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun toFirestoreCustomList(modes: List<PaymentModeOption>): List<Map<String, Any>> {
        return customModesOnly(modes).mapIndexed { idx, mode ->
            mapOf(
                "id" to mode.id,
                "nameEn" to mode.nameEn.trim(),
                "nameBn" to mode.nameBn.trim(),
                "behavior" to mode.behavior.key,
                "isHidden" to mode.isHidden,
                "sortOrder" to (BUILT_IN_MODES.size + idx)
            )
        }
    }

    fun fromFirestoreCustomList(rawList: List<*>?): List<PaymentModeOption> {
        if (rawList.isNullOrEmpty()) return BUILT_IN_MODES
        val parsed = rawList.mapIndexedNotNull { idx, entry ->
            val map = entry as? Map<*, *> ?: return@mapIndexedNotNull null
            val nameEn = map["nameEn"]?.toString()?.trim().orEmpty()
            if (nameEn.isBlank()) return@mapIndexedNotNull null
            PaymentModeOption(
                id = map["id"]?.toString()?.trim().orEmpty(),
                nameEn = nameEn,
                nameBn = map["nameBn"]?.toString()?.trim().orEmpty(),
                behavior = PaymentModeBehavior.fromKey(map["behavior"]?.toString()),
                isBuiltIn = false,
                isHidden = map["isHidden"] as? Boolean ?: false,
                sortOrder = (map["sortOrder"] as? Number)?.toInt() ?: (BUILT_IN_MODES.size + idx)
            )
        }
        return normalizeModes(parsed)
    }

    fun fromFirestoreBehaviorHistory(rawMap: Any?): Map<String, String> {
        val map = rawMap as? Map<*, *> ?: return emptyMap()
        val out = linkedMapOf<String, String>()
        map.forEach { (k, v) ->
            val key = k?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val value = v?.toString()?.trim().orEmpty()
            if (key.isNotBlank() && value.isNotBlank()) {
                out[key] = PaymentModeBehavior.fromKey(value).key
            }
        }
        return out
    }
}
