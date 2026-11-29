package com.example.util

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

enum class BillDiscountType(val storageKey: String) {
    AMOUNT("AMOUNT"),
    PERCENT("PERCENT");

    companion object {
        fun fromStorageKey(raw: String?): BillDiscountType {
            return if (raw.equals(PERCENT.storageKey, ignoreCase = true)) PERCENT else AMOUNT
        }
    }
}

enum class ProfitStatus {
    POSITIVE,       // > ₹1.00 (green)
    BREAKEVEN_LOW,  // ₹0.00 to ₹1.00 inclusive (amber)
    NEGATIVE        // < ₹0.00 (red)
}

data class BillDiscountPreset(
    val value: Double,
    val type: BillDiscountType,
    val label: String,
    val testTag: String
)

data class EvaluatedDiscountPreset(
    val preset: BillDiscountPreset,
    val rupeeAmount: Double,
    val isExceedsSubtotal: Boolean,
    val isAboveSafeLimit: Boolean
) {
    val isEnabled: Boolean get() = !isExceedsSubtotal
}

data class SanitizedInputResult(
    val text: String,
    val wasCapped: Boolean,
    val capNotice: String? = null
)

data class BillDiscountEvaluation(
    val subtotal: Double,
    val totalCost: Double,
    val safeDiscountLimit: Double,
    val safeDiscountPercent: Double,
    val mode: BillDiscountType,
    val parsedValue: Double?,
    val discountAmount: Double,
    val newTotal: Double,
    val profitAfterDiscount: Double,
    val profitStatus: ProfitStatus,
    val isAboveSafeLimit: Boolean,
    val isLoss: Boolean,
    val lossAmount: Double,
    val canApply: Boolean,
    val errorMessage: String?
)

data class AppliedBillDiscount(
    val type: BillDiscountType,
    val value: Double,
    val amount: Double
) {
    val isPercent: Boolean get() = type == BillDiscountType.PERCENT
}

/**
 * Pure domain calculator for the "Apply Bill Discount" dialog, bill totals,
 * proportional item discount allocation, returns refunds, and P&L item profit.
 */
object BillDiscountCalculator {

    private val DECIMAL_INPUT_REGEX = Regex("^\\d*\\.?\\d{0,2}$")

    val RUPEE_PRESETS: List<BillDiscountPreset> = listOf(
        BillDiscountPreset(5.0, BillDiscountType.AMOUNT, "₹5", "discount_preset_rs_5"),
        BillDiscountPreset(10.0, BillDiscountType.AMOUNT, "₹10", "discount_preset_rs_10"),
        BillDiscountPreset(20.0, BillDiscountType.AMOUNT, "₹20", "discount_preset_rs_20"),
        BillDiscountPreset(50.0, BillDiscountType.AMOUNT, "₹50", "discount_preset_rs_50"),
        BillDiscountPreset(100.0, BillDiscountType.AMOUNT, "₹100", "discount_preset_rs_100")
    )

    val PERCENT_PRESETS: List<BillDiscountPreset> = listOf(
        BillDiscountPreset(5.0, BillDiscountType.PERCENT, "5%", "discount_preset_pct_5"),
        BillDiscountPreset(10.0, BillDiscountType.PERCENT, "10%", "discount_preset_pct_10"),
        BillDiscountPreset(15.0, BillDiscountType.PERCENT, "15%", "discount_preset_pct_15"),
        BillDiscountPreset(20.0, BillDiscountType.PERCENT, "20%", "discount_preset_pct_20")
    )

    fun round2(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val rounded = round(value * 100.0) / 100.0
        return if (abs(rounded) < 0.0001) 0.0 else rounded
    }

    fun format2(value: Double): String {
        return String.format(Locale.US, "%.2f", round2(value))
    }

    fun formatInputNumber(value: Double): String {
        val rounded = round2(value)
        if (rounded <= 0.0) return "0"
        val formatted = String.format(Locale.US, "%.2f", rounded)
        return when {
            formatted.endsWith(".00") -> formatted.dropLast(3)
            formatted.endsWith("0") -> formatted.dropLast(1)
            else -> formatted
        }
    }

    /**
     * Filters non-numeric / negative characters, enforces at most 2 decimals,
     * and caps % at 100 and ₹ at the bill subtotal.
     */
    fun sanitizeAndCapInput(
        rawInput: String,
        previousInput: String,
        mode: BillDiscountType,
        subtotal: Double,
        isBn: Boolean = false
    ): SanitizedInputResult {
        if (rawInput.isEmpty()) {
            return SanitizedInputResult(text = "", wasCapped = false)
        }
        // Reject negative signs, letters, whitespace, or more than 2 decimals
        if (!DECIMAL_INPUT_REGEX.matches(rawInput)) {
            return SanitizedInputResult(text = previousInput, wasCapped = false)
        }
        val parsed = rawInput.toDoubleOrNull()
            ?: return SanitizedInputResult(text = rawInput, wasCapped = false) // e.g. "."

        val safeSubtotal = round2(subtotal.coerceAtLeast(0.0))
        return when (mode) {
            BillDiscountType.PERCENT -> {
                if (parsed > 100.0) {
                    SanitizedInputResult(
                        text = "100",
                        wasCapped = true,
                        capNotice = if (isBn) "সর্বোচ্চ ১০০% পর্যন্ত সীমাবদ্ধ" else "Capped at 100%"
                    )
                } else {
                    SanitizedInputResult(text = rawInput, wasCapped = false)
                }
            }
            BillDiscountType.AMOUNT -> {
                if (parsed > safeSubtotal) {
                    SanitizedInputResult(
                        text = formatInputNumber(safeSubtotal),
                        wasCapped = true,
                        capNotice = if (isBn) {
                            "বিলের মোট (₹${format2(safeSubtotal)}) পর্যন্ত সীমাবদ্ধ"
                        } else {
                            "Capped at subtotal (₹${format2(safeSubtotal)})"
                        }
                    )
                } else {
                    SanitizedInputResult(text = rawInput, wasCapped = false)
                }
            }
        }
    }

    /**
     * Converts the current discount input when switching between ₹ and % mode
     * so the discount amount stays equivalent instead of keeping the same raw number.
     */
    fun convertModeValue(
        currentInput: String,
        fromMode: BillDiscountType,
        toMode: BillDiscountType,
        subtotal: Double
    ): String {
        if (fromMode == toMode) return currentInput
        val trimmed = currentInput.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = trimmed.toDoubleOrNull() ?: return ""
        if (parsed <= 0.0 || subtotal <= 0.0) return ""

        val safeSubtotal = round2(subtotal.coerceAtLeast(0.0))
        return when {
            fromMode == BillDiscountType.AMOUNT && toMode == BillDiscountType.PERCENT -> {
                val pct = round2(((parsed / safeSubtotal) * 100.0).coerceIn(0.0, 100.0))
                if (pct <= 0.0) "" else formatInputNumber(pct)
            }
            fromMode == BillDiscountType.PERCENT && toMode == BillDiscountType.AMOUNT -> {
                val amt = round2((safeSubtotal * (parsed / 100.0)).coerceIn(0.0, safeSubtotal))
                if (amt <= 0.0) "" else formatInputNumber(amt)
            }
            else -> currentInput
        }
    }

    /**
     * Computes the final bill discount amount in ₹, rounded to 2 decimal places and clamped to [0, subtotal].
     */
    fun computeDiscountAmount(
        subtotal: Double,
        discountType: BillDiscountType,
        discountValue: Double
    ): Double {
        val safeSubtotal = round2(subtotal.coerceAtLeast(0.0))
        if (safeSubtotal <= 0.0 || !discountValue.isFinite() || discountValue <= 0.0) return 0.0
        val raw = when (discountType) {
            BillDiscountType.PERCENT -> safeSubtotal * (discountValue.coerceIn(0.0, 100.0) / 100.0)
            BillDiscountType.AMOUNT -> discountValue.coerceIn(0.0, safeSubtotal)
        }
        return round2(raw).coerceIn(0.0, safeSubtotal)
    }

    fun resolveProfitStatus(profitAfterDiscount: Double): ProfitStatus {
        val rounded = round2(profitAfterDiscount)
        return when {
            rounded < 0.0 -> ProfitStatus.NEGATIVE
            rounded <= 1.0 -> ProfitStatus.BREAKEVEN_LOW
            else -> ProfitStatus.POSITIVE
        }
    }

    /**
     * Evaluates the live bill discount state for summary, validation, preview, and loss protection.
     */
    fun evaluate(
        rawSubtotal: Double,
        rawTotalCost: Double,
        inputText: String,
        mode: BillDiscountType,
        isBn: Boolean = false
    ): BillDiscountEvaluation {
        val subtotal = round2(rawSubtotal.coerceAtLeast(0.0))
        val totalCost = round2(rawTotalCost.coerceAtLeast(0.0))
        val safeDiscountLimit = round2((subtotal - totalCost).coerceAtLeast(0.0))
        val safeDiscountPercent = if (subtotal > 0.0) {
            round2((safeDiscountLimit / subtotal) * 100.0)
        } else {
            0.0
        }

        val trimmed = inputText.trim()
        val parsed = trimmed.toDoubleOrNull()

        var errorMessage: String? = null
        val isValidInput: Boolean = when {
            trimmed.isEmpty() -> false
            parsed == null || !parsed.isFinite() -> {
                errorMessage = if (isBn) "সঠিক সংখ্যা লিখুন" else "Enter a valid number"
                false
            }
            parsed <= 0.0 -> {
                errorMessage = if (isBn) "০-এর চেয়ে বড় মান দিন" else "Discount must be greater than 0"
                false
            }
            mode == BillDiscountType.PERCENT && parsed > 100.0 -> {
                errorMessage = if (isBn) "ছাড় ১০০%-এর বেশি হতে পারে না" else "Discount cannot exceed 100%"
                false
            }
            mode == BillDiscountType.AMOUNT && parsed > subtotal + 0.0001 -> {
                errorMessage = if (isBn) {
                    "ছাড় বিলের মোট (₹${format2(subtotal)}) এর বেশি হতে পারে না"
                } else {
                    "Discount cannot exceed subtotal (₹${format2(subtotal)})"
                }
                false
            }
            subtotal <= 0.0 -> {
                errorMessage = if (isBn) "বিলের মোট ₹০.০০" else "Bill subtotal is ₹0.00"
                false
            }
            else -> true
        }

        val discountAmount = if (isValidInput && parsed != null) {
            computeDiscountAmount(subtotal, mode, parsed)
        } else {
            0.0
        }

        val canApply = isValidInput && discountAmount > 0.0
        val newTotal = round2((subtotal - discountAmount).coerceAtLeast(0.0))
        val profitAfterDiscount = round2(newTotal - totalCost)
        val profitStatus = resolveProfitStatus(profitAfterDiscount)
        val isLoss = canApply && profitAfterDiscount < 0.0
        val lossAmount = if (isLoss) round2(-profitAfterDiscount) else 0.0
        val isAboveSafeLimit = canApply && discountAmount > safeDiscountLimit + 0.0001

        return BillDiscountEvaluation(
            subtotal = subtotal,
            totalCost = totalCost,
            safeDiscountLimit = safeDiscountLimit,
            safeDiscountPercent = safeDiscountPercent,
            mode = mode,
            parsedValue = parsed,
            discountAmount = discountAmount,
            newTotal = newTotal,
            profitAfterDiscount = profitAfterDiscount,
            profitStatus = profitStatus,
            isAboveSafeLimit = isAboveSafeLimit,
            isLoss = isLoss,
            lossAmount = lossAmount,
            canApply = canApply,
            errorMessage = errorMessage
        )
    }

    fun evaluatePresets(
        presets: List<BillDiscountPreset>,
        rawSubtotal: Double,
        rawTotalCost: Double
    ): List<EvaluatedDiscountPreset> {
        val subtotal = round2(rawSubtotal.coerceAtLeast(0.0))
        val totalCost = round2(rawTotalCost.coerceAtLeast(0.0))
        val safeLimit = round2((subtotal - totalCost).coerceAtLeast(0.0))

        return presets.map { preset ->
            val rupeeAmount = when (preset.type) {
                BillDiscountType.AMOUNT -> round2(preset.value)
                BillDiscountType.PERCENT -> round2(subtotal * (preset.value / 100.0))
            }
            val exceedsSubtotal = subtotal <= 0.0 || when (preset.type) {
                BillDiscountType.AMOUNT -> preset.value > subtotal + 0.0001
                BillDiscountType.PERCENT -> preset.value > 100.0 || rupeeAmount > subtotal + 0.0001
            }
            val aboveSafe = !exceedsSubtotal && rupeeAmount > safeLimit + 0.0001
            EvaluatedDiscountPreset(
                preset = preset,
                rupeeAmount = rupeeAmount,
                isExceedsSubtotal = exceedsSubtotal,
                isAboveSafeLimit = aboveSafe
            )
        }
    }

    /**
     * Spreads [billDiscountAmount] proportionally across [items] by each item's subtotal
     * using largest-remainder paise allocation so the shares sum to [billDiscountAmount] exactly.
     * Items with zero/negative subtotal (e.g., free BOGO gifts) receive ₹0.00.
     */
    fun allocateDiscountProportionally(
        items: List<SaleItem>,
        billDiscountAmount: Double
    ): Map<String, Double> {
        if (items.isEmpty()) return emptyMap()

        val itemSubtotals = items.map { item ->
            val lineSub = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
            item.id to lineSub.coerceAtLeast(0.0)
        }
        val totalSubtotal = itemSubtotals.sumOf { it.second }
        val clampedDiscount = round2(billDiscountAmount.coerceIn(0.0, totalSubtotal))
        val totalDiscountPaise = round(clampedDiscount * 100.0).toLong()

        if (totalDiscountPaise <= 0L || totalSubtotal <= 0.0) {
            return items.associate { it.id to 0.0 }
        }

        data class ShareWork(
            val itemId: String,
            val subtotal: Double,
            val maxPaise: Long,
            var paise: Long,
            val remainder: Double
        )

        val work = itemSubtotals.map { (id, sub) ->
            val maxPaise = round(sub * 100.0).toLong().coerceAtLeast(0L)
            if (sub <= 0.0) {
                ShareWork(id, sub, 0L, 0L, 0.0)
            } else {
                val exact = totalDiscountPaise.toDouble() * (sub / totalSubtotal)
                val floored = floor(exact).toLong().coerceAtMost(maxPaise)
                ShareWork(id, sub, maxPaise, floored, exact - floored)
            }
        }

        var remaining = totalDiscountPaise - work.sumOf { it.paise }
        if (remaining > 0L) {
            val candidates = work
                .filter { it.paise < it.maxPaise && it.subtotal > 0.0 }
                .sortedWith(compareByDescending<ShareWork> { it.remainder }.thenByDescending { it.subtotal })
            for (entry in candidates) {
                if (remaining <= 0L) break
                entry.paise += 1L
                remaining -= 1L
            }
        }

        return work.associate { it.itemId to round2(it.paise / 100.0) }
    }

    fun applyProportionalDiscountToSaleItems(
        items: List<SaleItem>,
        billDiscountAmount: Double
    ): List<SaleItem> {
        val shares = allocateDiscountProportionally(items, billDiscountAmount)
        return items.map { item ->
            item.copy(billDiscountShare = shares[item.id] ?: 0.0)
        }
    }

    /**
     * Resolves per-item bill discount shares for a sale. Uses stored [SaleItem.billDiscountShare]
     * when present, and falls back to proportional allocation from [Sale.discount] for legacy bills.
     */
    fun resolveItemDiscountShares(
        sale: Sale?,
        items: List<SaleItem>
    ): Map<String, Double> {
        if (items.isEmpty()) return emptyMap()
        val hasPersistedShares = items.any { it.billDiscountShare > 0.0001 }
        if (hasPersistedShares) {
            return items.associate { it.id to round2(it.billDiscountShare.coerceAtLeast(0.0)) }
        }
        val billDiscount = sale?.discount?.coerceAtLeast(0.0) ?: 0.0
        return if (billDiscount > 0.0001) {
            allocateDiscountProportionally(items, billDiscount)
        } else {
            items.associate { it.id to 0.0 }
        }
    }

    /**
     * Computes the net refundable amount when returning [returnQty] of [item],
     * accounting for [itemDiscountShare] so full returns match the exact discounted paid total.
     */
    fun calculateReturnRefundForItem(
        item: SaleItem,
        returnQty: Double,
        itemDiscountShare: Double
    ): Double {
        if (returnQty <= 0.0 || item.quantity <= 0.0) return 0.0
        val lineSubtotal = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
        val netLineTotal = round2((lineSubtotal - itemDiscountShare.coerceAtLeast(0.0)).coerceAtLeast(0.0))
        val clampedQty = returnQty.coerceIn(0.0, item.quantity)
        return if (abs(clampedQty - item.quantity) < 1e-6) {
            netLineTotal
        } else {
            round2(netLineTotal * (clampedQty / item.quantity))
        }
    }

    /**
     * Computes effective net unit price of a [SaleItem] after its proportional bill discount share.
     */
    fun effectiveNetUnitPrice(item: SaleItem, itemDiscountShare: Double): Double {
        if (item.quantity <= 0.0) return round2(item.unitPrice)
        val lineSubtotal = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
        val netLineTotal = (lineSubtotal - itemDiscountShare.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        return round2(netLineTotal / item.quantity)
    }
}
