package com.example.util

import com.example.data.model.Sale
import com.example.ui.model.CartItem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.round

enum class RoundOffMode(val key: String) {
    OFF("OFF"),
    NEAREST("NEAREST"),
    FLOOR("FLOOR"),
    CEIL("CEIL");

    fun label(isBn: Boolean): String = when (this) {
        OFF -> if (isBn) "বন্ধ" else "Off"
        NEAREST -> if (isBn) "নিকটতম ₹১" else "Nearest ₹1"
        FLOOR -> if (isBn) "নিচে (Floor)" else "Floor (Down)"
        CEIL -> if (isBn) "উপরে (Ceil)" else "Ceil (Up)"
    }

    companion object {
        fun fromKey(raw: String?): RoundOffMode {
            return entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: OFF
        }
    }
}

data class RoundOffResult(
    val mode: RoundOffMode,
    val amountBeforeRoundOff: Double,
    val finalTotal: Double,
    val delta: Double,
    val deltaPaise: Long,
    val downwardSavings: Double
) {
    val isActive: Boolean get() = mode != RoundOffMode.OFF
    val hasNonZeroDelta: Boolean get() = abs(delta) >= 0.005
}

object RoundOffCalculator {

    fun calculate(amountBeforeRoundOff: Double, mode: RoundOffMode): RoundOffResult {
        val safeBefore = BillDiscountCalculator.round2(amountBeforeRoundOff.coerceAtLeast(0.0))
        val beforePaise = CompleteOrderCheckoutLogic.rupeesToPaise(safeBefore).coerceAtLeast(0L)
        val rem = beforePaise % 100L
        val deltaPaise = when (mode) {
            RoundOffMode.OFF -> 0L
            RoundOffMode.NEAREST -> when {
                rem == 0L -> 0L
                rem >= 50L -> 100L - rem
                else -> -rem
            }
            RoundOffMode.FLOOR -> if (rem == 0L) 0L else -rem
            RoundOffMode.CEIL -> if (rem == 0L) 0L else 100L - rem
        }
        val finalPaise = (beforePaise + deltaPaise).coerceAtLeast(0L)
        val cleanFinal = CompleteOrderCheckoutLogic.paiseToRupees(finalPaise)
        val delta = CompleteOrderCheckoutLogic.paiseToRupees(deltaPaise)
        val downwardSavings = if (deltaPaise < 0L) CompleteOrderCheckoutLogic.paiseToRupees(-deltaPaise) else 0.0
        return RoundOffResult(
            mode = mode,
            amountBeforeRoundOff = CompleteOrderCheckoutLogic.paiseToRupees(beforePaise),
            finalTotal = cleanFinal,
            delta = delta,
            deltaPaise = deltaPaise,
            downwardSavings = downwardSavings
        )
    }

    fun formatSignedDelta(delta: Double, isBn: Boolean = false): String {
        val absDelta = abs(delta)
        if (absDelta < 0.005) return if (isBn) "₹০" else "₹0"
        val plain = String.format(Locale.US, "₹%.2f", absDelta)
        val localized = if (isBn) BengaliReceiptTranslator.toBengaliDigits(plain) else plain
        return if (delta > 0) "+$localized" else "-$localized"
    }

    fun inferModeFromPaise(amountBeforeRoundOff: Double, roundOffPaise: Long): RoundOffMode {
        if (roundOffPaise == 0L) return RoundOffMode.OFF
        val nearest = calculate(amountBeforeRoundOff, RoundOffMode.NEAREST)
        if (nearest.deltaPaise == roundOffPaise) return RoundOffMode.NEAREST
        val floored = calculate(amountBeforeRoundOff, RoundOffMode.FLOOR)
        if (floored.deltaPaise == roundOffPaise) return RoundOffMode.FLOOR
        val ceiled = calculate(amountBeforeRoundOff, RoundOffMode.CEIL)
        if (ceiled.deltaPaise == roundOffPaise) return RoundOffMode.CEIL
        return if (roundOffPaise < 0L) RoundOffMode.FLOOR else RoundOffMode.CEIL
    }
}

data class CashChipOption(
    val label: String,
    val amount: Double,
    val isExact: Boolean = false
)

object SmartCashChipCalculator {

    // Active Indian denominations (omits discontinued ₹2000 note).
    private val STANDARD_NOTES = listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 5000.0)
    private val CREDIT_PARTIAL_STEPS = listOf(10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 5000.0)

    private fun ceilToStep(value: Double, step: Double): Double {
        if (value <= 0.0) return step
        val units = ceil((value + 0.01) / step)
        return units * step
    }

    fun generateChips(
        netPayable: Double,
        isCreditMode: Boolean,
        isBn: Boolean = false,
        maxNoteChips: Int = 5
    ): List<CashChipOption> {
        val safeNet = BillDiscountCalculator.round2(netPayable.coerceAtLeast(0.0))

        if (isCreditMode) {
            val result = mutableListOf(
                CashChipOption(
                    label = if (isBn) "সম্পূর্ণ বাকি (₹০)" else "Full Credit (₹0)",
                    amount = 0.0,
                    isExact = true
                )
            )
            val usable = CREDIT_PARTIAL_STEPS
                .filter { it < safeNet - 0.01 }
                .takeLast(maxNoteChips.coerceAtMost(4))
            for (amt in usable) {
                val label = if (isBn) {
                    "₹${BengaliReceiptTranslator.toBengaliDigits(amt.toInt().toString())} জমা"
                } else {
                    "₹${amt.toInt()} Paid"
                }
                result.add(CashChipOption(label = label, amount = amt, isExact = false))
            }
            return result
        }

        val exactText = PosKhataBreakdownCalculator.formatAmount(safeNet)
        val exactLabel = if (isBn) {
            "সঠিক ₹${BengaliReceiptTranslator.toBengaliDigits(exactText)}"
        } else {
            "Exact ₹$exactText"
        }
        val chips = mutableListOf(
            CashChipOption(label = exactLabel, amount = safeNet, isExact = true)
        )

        val candidates = linkedSetOf<Long>()
        if (safeNet > 0.005) {
            if (safeNet < 50.0) {
                candidates.add(ceilToStep(safeNet, 5.0).toLong())
            }
            candidates.add(ceilToStep(safeNet, 10.0).toLong())
            if (safeNet < 200.0) {
                candidates.add(ceilToStep(safeNet, 20.0).toLong())
            }
            candidates.add(ceilToStep(safeNet, 50.0).toLong())
            candidates.add(ceilToStep(safeNet, 100.0).toLong())
            candidates.add(ceilToStep(safeNet, 500.0).toLong())
            if (safeNet >= 500.0) {
                candidates.add(ceilToStep(safeNet, 1000.0).toLong())
            }
        }
        for (note in STANDARD_NOTES) {
            if (note > safeNet + 0.01) {
                candidates.add(note.toLong())
            }
        }

        val sortedNotes = candidates
            .filter { it != 2000L && it.toDouble() > safeNet + 0.01 }
            .sorted()
            .take(maxNoteChips.coerceAtLeast(1))

        for (noteRupees in sortedNotes) {
            val display = if (isBn) {
                "₹${BengaliReceiptTranslator.toBengaliDigits(noteRupees.toString())}"
            } else {
                "₹$noteRupees"
            }
            chips.add(
                CashChipOption(
                    label = display,
                    amount = noteRupees.toDouble(),
                    isExact = false
                )
            )
        }
        return chips
    }
}

data class PosSavingsBreakdown(
    val mrpSavings: Double,
    val wholesaleSavings: Double,
    val billDiscountSavings: Double,
    val roundOffSavings: Double,
    val totalSaved: Double
) {
    val itemAndWholesaleSavings: Double
        get() = BillDiscountCalculator.round2(mrpSavings + wholesaleSavings)
}

object PosSavingsCalculator {

    fun calculate(
        cartItems: List<CartItem>,
        calculatedDiscount: Double,
        roundOffResult: RoundOffResult
    ): PosSavingsBreakdown {
        var mrpSavingsTotal = 0.0
        var wholesaleSavingsTotal = 0.0

        for (item in cartItems) {
            if (item.quantity <= 0.0) continue

            val effectiveMrp = when {
                item.mrp > item.unitPrice -> item.mrp
                item.unitType == item.product.secondaryUnitType && item.product.boxMrp > item.unitPrice ->
                    item.product.boxMrp
                item.product.mrp > item.unitPrice -> item.product.mrp
                else -> 0.0
            }

            val retailUnitRate = if (item.variantBarcode.isBlank() && !PosCartLogic.isFreeGiftLine(item)) {
                PosCartLogic.resolveRetailUnitPrice(item.product, item.unitType)
            } else {
                item.unitPrice
            }

            val lineWholesaleDiff = if (PosCartLogic.isFreeGiftLine(item)) {
                0.0
            } else {
                (retailUnitRate - item.unitPrice).coerceAtLeast(0.0) * item.quantity
            }
            val effectiveFloorForMrp = maxOf(retailUnitRate, item.unitPrice)
            val lineMrpDiff = if (effectiveMrp > effectiveFloorForMrp) {
                (effectiveMrp - effectiveFloorForMrp) * item.quantity
            } else {
                0.0
            }

            wholesaleSavingsTotal += lineWholesaleDiff
            mrpSavingsTotal += lineMrpDiff
        }

        val cleanMrp = BillDiscountCalculator.round2(mrpSavingsTotal)
        val cleanWholesale = BillDiscountCalculator.round2(wholesaleSavingsTotal)
        val cleanDiscount = BillDiscountCalculator.round2(calculatedDiscount.coerceAtLeast(0.0))
        val cleanRoundOff = BillDiscountCalculator.round2(roundOffResult.downwardSavings.coerceAtLeast(0.0))
        val total = BillDiscountCalculator.round2(cleanMrp + cleanWholesale + cleanDiscount + cleanRoundOff)

        return PosSavingsBreakdown(
            mrpSavings = cleanMrp,
            wholesaleSavings = cleanWholesale,
            billDiscountSavings = cleanDiscount,
            roundOffSavings = cleanRoundOff,
            totalSaved = total
        )
    }
}

data class SplitAmounts(
    val cashAmount: Double,
    val upiAmount: Double
) {
    val totalPaid: Double get() = BillDiscountCalculator.round2(cashAmount + upiAmount)
}

data class SplitSettlement(
    val cashEntered: Double,
    val upiEntered: Double,
    val totalEntered: Double,
    val netPayable: Double,
    val cashAppliedToSale: Double,
    val upiAppliedToSale: Double,
    val changeToReturn: Double,
    val dueToKhata: Double
) {
    val hasChangeToReturn: Boolean get() = changeToReturn > 0.005
    val hasDueToKhata: Boolean get() = dueToKhata > 0.005
}

object SplitPaymentLogic {

    const val PAYMENT_MODE_SPLIT = "SPLIT"
    private const val EPSILON = 0.005

    private val SPLIT_TAG_REGEX = Regex(
        """\[SPLIT:CASH=([0-9]+(?:\.[0-9]+)?)\|UPI=([0-9]+(?:\.[0-9]+)?)]""",
        RegexOption.IGNORE_CASE
    )
    private val HELD_MODE_TAG_REGEX = Regex("""\[MODE:([^\]]+)]""", RegexOption.IGNORE_CASE)

    fun resolveSplitSettlement(
        cashInput: String?,
        upiInput: String?,
        netPayable: Double
    ): SplitSettlement {
        val safeNet = BillDiscountCalculator.round2(netPayable.coerceAtLeast(0.0))
        val cashEntered = BillDiscountCalculator.round2(
            (cashInput?.trim()?.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        )
        val upiEntered = BillDiscountCalculator.round2(
            (upiInput?.trim()?.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        )
        val totalEntered = BillDiscountCalculator.round2(cashEntered + upiEntered)
        val changeToReturn = BillDiscountCalculator.round2((totalEntered - safeNet).coerceAtLeast(0.0))
        val dueToKhata = BillDiscountCalculator.round2((safeNet - totalEntered).coerceAtLeast(0.0))

        // Allocate applied revenue for the bill: UPI is digital exact transfer first, Cash covers remainder (capped by cashEntered)
        val upiApplied = BillDiscountCalculator.round2(min(upiEntered, safeNet))
        val remainingForCash = BillDiscountCalculator.round2((safeNet - upiApplied).coerceAtLeast(0.0))
        val cashApplied = BillDiscountCalculator.round2(min(cashEntered, remainingForCash))

        return SplitSettlement(
            cashEntered = cashEntered,
            upiEntered = upiEntered,
            totalEntered = totalEntered,
            netPayable = safeNet,
            cashAppliedToSale = cashApplied,
            upiAppliedToSale = upiApplied,
            changeToReturn = changeToReturn,
            dueToKhata = dueToKhata
        )
    }

    /**
     * Suggests the complementary UPI amount when the cashier types a Cash leg amount.
     */
    fun suggestComplementaryUpi(cashInput: String, netPayable: Double): Double {
        val cash = (cashInput.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        return BillDiscountCalculator.round2((netPayable.coerceAtLeast(0.0) - cash).coerceAtLeast(0.0))
    }

    /**
     * Suggests the complementary Cash amount when the cashier types a UPI leg amount.
     */
    fun suggestComplementaryCash(upiInput: String, netPayable: Double): Double {
        val upi = (upiInput.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        return BillDiscountCalculator.round2((netPayable.coerceAtLeast(0.0) - upi).coerceAtLeast(0.0))
    }

    fun formatSplitInputValue(amount: Double): String {
        val rounded = BillDiscountCalculator.round2(amount.coerceAtLeast(0.0))
        if (rounded <= EPSILON) return "0"
        val whole = round(rounded)
        return if (abs(rounded - whole) < EPSILON) {
            whole.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", rounded)
        }
    }

    fun encodeSplitNotes(
        existingNotes: String,
        cashApplied: Double,
        upiApplied: Double
    ): String {
        val cleanBase = existingNotes.replace(SPLIT_TAG_REGEX, "").trim()
        val tag = String.format(
            Locale.US,
            "[SPLIT:CASH=%.2f|UPI=%.2f]",
            cashApplied.coerceAtLeast(0.0),
            upiApplied.coerceAtLeast(0.0)
        )
        return if (cleanBase.isBlank()) tag else "$cleanBase $tag"
    }

    fun parseSplitAmounts(notes: String?): SplitAmounts? {
        if (notes.isNullOrBlank()) return null
        val match = SPLIT_TAG_REGEX.find(notes) ?: return null
        val cash = match.groupValues[1].toDoubleOrNull()?.coerceAtLeast(0.0) ?: return null
        val upi = match.groupValues[2].toDoubleOrNull()?.coerceAtLeast(0.0) ?: return null
        return SplitAmounts(
            cashAmount = BillDiscountCalculator.round2(cash),
            upiAmount = BillDiscountCalculator.round2(upi)
        )
    }

    /**
     * Strips internal tags ([SPLIT:...], [MODE:...]) from notes before showing to users.
     */
    fun stripInternalTags(notes: String?): String {
        if (notes.isNullOrBlank()) return ""
        return notes
            .replace(SPLIT_TAG_REGEX, "")
            .replace(HELD_MODE_TAG_REGEX, "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    fun resolveSaleSplitAllocation(
        sale: Sale,
        paidRevenue: Double
    ): SplitAmounts? {
        val safePaid = BillDiscountCalculator.round2(paidRevenue.coerceAtLeast(0.0))
        val parsed = parseSplitAmounts(sale.notes) ?: return null
        val parsedTotal = parsed.totalPaid
        if (parsedTotal <= EPSILON) return null
        if (abs(parsedTotal - safePaid) <= 0.02) {
            // Reconcile tiny rounding drift onto cash leg so cash + upi == safePaid exactly
            val upi = min(parsed.upiAmount, safePaid)
            val cash = BillDiscountCalculator.round2((safePaid - upi).coerceAtLeast(0.0))
            return SplitAmounts(cashAmount = cash, upiAmount = upi)
        }
        val upiRatio = (parsed.upiAmount / parsedTotal).coerceIn(0.0, 1.0)
        val upi = BillDiscountCalculator.round2(safePaid * upiRatio)
        val cash = BillDiscountCalculator.round2((safePaid - upi).coerceAtLeast(0.0))
        return SplitAmounts(cashAmount = cash, upiAmount = upi)
    }

    fun formatSplitReceiptLabel(
        sale: Sale,
        isBn: Boolean,
        dualLanguage: Boolean
    ): String {
        val parsed = parseSplitAmounts(sale.notes)
        return if (parsed != null) {
            val cashFmt = PosKhataBreakdownCalculator.formatAmount(parsed.cashAmount)
            val upiFmt = PosKhataBreakdownCalculator.formatAmount(parsed.upiAmount)
            if (isBn) {
                val cBn = BengaliReceiptTranslator.toBengaliDigits(cashFmt)
                val uBn = BengaliReceiptTranslator.toBengaliDigits(upiFmt)
                if (dualLanguage) "নগদ ₹$cBn + UPI ₹$uBn (SPLIT)" else "নগদ ₹$cBn + UPI ₹$uBn"
            } else {
                "Split (Cash ₹$cashFmt + UPI ₹$upiFmt)"
            }
        } else {
            when {
                isBn && dualLanguage -> "নগদ + UPI (SPLIT)"
                isBn -> "নগদ + UPI"
                else -> "SPLIT (Cash + UPI)"
            }
        }
    }
}
