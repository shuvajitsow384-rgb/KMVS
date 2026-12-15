package com.example.util

import com.example.data.model.LedgerEntry
import com.example.utils.LedgerCalculator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round

/**
 * Pure, testable live Khata breakdown calculator for the POS Bill screen (phone & tablet).
 *
 * All previous-due calculations read directly from [LedgerCalculator] ledger replay
 * rather than any cached stored Customer.balance field.
 */
data class PosKhataBreakdown(
    val previousDue: Double,
    val netPayable: Double,
    val paidNow: Double,
    val depositExtraToKhata: Boolean,
    val showPreviousDueRow: Boolean,
    val extraPaid: Double,
    val appliedExtraToKhata: Double,
    val changeToReturn: Double,
    val oldDueCleared: Double,
    val advanceAdded: Double,
    val rawProjectedBalance: Double,
    val newTotalDue: Double,
    val newAdvanceBalance: Double,
    val isOverpayWithNoPreviousDue: Boolean
) {
    val hasExcess: Boolean get() = extraPaid > 0.005
    val hasNewDue: Boolean get() = newTotalDue > 0.005
}

object PosKhataBreakdownCalculator {

    private const val EPSILON = 0.005

    /**
     * Computes the live pre-checkout Khata breakdown for a selected customer.
     *
     * Formula:
     * - When [depositExtraToKhata] is true (default):
     *   `rawProjectedBalance = previousDue + netPayable - paidNow`
     *   If `paidNow > netPayable`, the extra first clears [previousDue] (`oldDueCleared`),
     *   and any remaining excess becomes `advanceAdded`.
     * - When [depositExtraToKhata] is false and `paidNow > netPayable`:
     *   Only `netPayable` is applied to the bill (`changeToReturn = paidNow - netPayable`),
     *   so `rawProjectedBalance = previousDue`.
     */
    fun calculate(
        previousDue: Double,
        netPayable: Double,
        paidNow: Double,
        depositExtraToKhata: Boolean = true
    ): PosKhataBreakdown {
        val safePrev = LedgerCalculator.normalizeZero(previousDue)
        val safeNet = BillDiscountCalculator.round2(netPayable.coerceAtLeast(0.0))
        val safePaid = BillDiscountCalculator.round2(paidNow.coerceAtLeast(0.0))

        val showPreviousDueRow = safePrev > EPSILON
        val extraPaid = BillDiscountCalculator.round2((safePaid - safeNet).coerceAtLeast(0.0))
        val hasExcess = extraPaid > EPSILON
        val appliedExtra = if (depositExtraToKhata && hasExcess) extraPaid else 0.0
        val changeToReturn = if (!depositExtraToKhata && hasExcess) extraPaid else 0.0

        val effectiveAppliedPaid = if (depositExtraToKhata) {
            safePaid
        } else {
            min(safePaid, safeNet)
        }

        val positivePrevDue = safePrev.coerceAtLeast(0.0)
        val oldDueCleared = if (appliedExtra > EPSILON && positivePrevDue > EPSILON) {
            BillDiscountCalculator.round2(min(positivePrevDue, appliedExtra))
        } else {
            0.0
        }
        val advanceAdded = if (appliedExtra > EPSILON) {
            BillDiscountCalculator.round2((appliedExtra - oldDueCleared).coerceAtLeast(0.0))
        } else {
            0.0
        }

        val rawProjected = LedgerCalculator.normalizeZero(
            BillDiscountCalculator.round2(safePrev + safeNet - effectiveAppliedPaid)
        )
        val newTotalDue = if (rawProjected > EPSILON) rawProjected else 0.0
        val newAdvanceBalance = if (rawProjected < -EPSILON) abs(rawProjected) else 0.0
        val isOverpayWithNoPreviousDue = depositExtraToKhata && hasExcess && !showPreviousDueRow

        return PosKhataBreakdown(
            previousDue = safePrev,
            netPayable = safeNet,
            paidNow = safePaid,
            depositExtraToKhata = depositExtraToKhata,
            showPreviousDueRow = showPreviousDueRow,
            extraPaid = extraPaid,
            appliedExtraToKhata = appliedExtra,
            changeToReturn = changeToReturn,
            oldDueCleared = oldDueCleared,
            advanceAdded = advanceAdded,
            rawProjectedBalance = rawProjected,
            newTotalDue = newTotalDue,
            newAdvanceBalance = newAdvanceBalance,
            isOverpayWithNoPreviousDue = isOverpayWithNoPreviousDue
        )
    }

    /**
     * End-to-end live calculation directly from [ledgerEntries], cart subtotal, discount,
     * round-off setting, active payment tab, and raw received input.
     */
    fun calculateFromLedger(
        customerId: String,
        ledgerEntries: List<LedgerEntry>,
        rawSubtotal: Double,
        discountType: BillDiscountType = BillDiscountType.AMOUNT,
        discountValue: Double = 0.0,
        isRoundOffEnabled: Boolean = false,
        paymentMode: String = PosCreditSaleLogic.PAYMENT_MODE_CASH,
        rawReceivedInput: String? = null,
        depositExtraToKhata: Boolean = true,
        roundOffMode: RoundOffMode? = null,
        splitCashInput: String? = null,
        splitUpiInput: String? = null
    ): PosKhataBreakdown {
        val livePreviousDue = LedgerCalculator.calculateCustomerBalance(customerId, ledgerEntries)
        val safeSubtotal = BillDiscountCalculator.round2(rawSubtotal.coerceAtLeast(0.0))
        val discountAmount = BillDiscountCalculator.computeDiscountAmount(
            subtotal = safeSubtotal,
            discountType = discountType,
            discountValue = discountValue
        )
        val beforeRoundOff = BillDiscountCalculator.round2((safeSubtotal - discountAmount).coerceAtLeast(0.0))
        val effectiveRoundMode = roundOffMode ?: if (isRoundOffEnabled) RoundOffMode.NEAREST else RoundOffMode.OFF
        val netPayable = RoundOffCalculator.calculate(beforeRoundOff, effectiveRoundMode).finalTotal
        val paidNow = PosCreditSaleLogic.resolveEffectiveReceivedAmount(
            paymentMode = paymentMode,
            rawReceivedInput = rawReceivedInput,
            netPayable = netPayable,
            splitCashInput = splitCashInput,
            splitUpiInput = splitUpiInput
        )
        return calculate(
            previousDue = livePreviousDue,
            netPayable = netPayable,
            paidNow = paidNow,
            depositExtraToKhata = depositExtraToKhata
        )
    }

    /**
     * Formats currency cleanly: drops ".00" for whole numbers ("183", "0"),
     * preserves 2 decimal places when fractional ("93.50").
     */
    fun formatAmount(amount: Double): String {
        val rounded = BillDiscountCalculator.round2(abs(amount))
        val whole = round(rounded)
        return if (abs(rounded - whole) < EPSILON) {
            whole.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", rounded)
        }
    }

    /**
     * Customer selector display text showing previous due next to customer name,
     * e.g. "Akash Bagd · Due ₹183" (EN) or "Akash Bagd · বাকি ₹183" (BN).
     */
    fun formatCustomerSelectorLabel(
        customerName: String,
        liveBalance: Double,
        isBn: Boolean
    ): String {
        val cleanName = customerName.trim()
        val normalized = LedgerCalculator.normalizeZero(liveBalance)
        return when {
            normalized > EPSILON -> {
                val badge = if (isBn) "বাকি" else "Due"
                "$cleanName · $badge ₹${formatAmount(normalized)}"
            }
            normalized < -EPSILON -> {
                val badge = if (isBn) "অগ্রিম" else "Adv"
                "$cleanName · $badge ₹${formatAmount(abs(normalized))}"
            }
            else -> cleanName
        }
    }

    /**
     * Formats the compact due badge suffix alone (used when ellipsizing only the name so
     * the due amount is never clipped on narrow phones).
     */
    fun formatDueSuffix(liveBalance: Double, isBn: Boolean): String? {
        val normalized = LedgerCalculator.normalizeZero(liveBalance)
        return when {
            normalized > EPSILON -> {
                val badge = if (isBn) "বাকি" else "Due"
                " · $badge ₹${formatAmount(normalized)}"
            }
            normalized < -EPSILON -> {
                val badge = if (isBn) "অগ্রিম" else "Adv"
                " · $badge ₹${formatAmount(abs(normalized))}"
            }
            else -> null
        }
    }

    /**
     * Formats the small contextual sub-line shown inside the Khata Summary card.
     */
    fun formatSubLine(breakdown: PosKhataBreakdown, isBn: Boolean): String? {
        return when {
            breakdown.oldDueCleared > EPSILON && breakdown.advanceAdded > EPSILON -> {
                val cleared = formatAmount(breakdown.oldDueCleared)
                val adv = formatAmount(breakdown.advanceAdded)
                if (isBn) "₹$cleared আগের বকেয়া শোধ · ₹$adv অগ্রিম জমা"
                else "₹$cleared of old due cleared · ₹$adv advance"
            }
            breakdown.oldDueCleared > EPSILON -> {
                val cleared = formatAmount(breakdown.oldDueCleared)
                if (isBn) "₹$cleared আগের বকেয়া শোধ হবে"
                else "₹$cleared of old due cleared"
            }
            breakdown.isOverpayWithNoPreviousDue -> {
                val adv = formatAmount(breakdown.advanceAdded)
                if (isBn) "অতিরিক্ত ₹$adv অগ্রিম/খাতায় জমা হবে"
                else "Extra ₹$adv will be added as advance/credit"
            }
            breakdown.changeToReturn > EPSILON -> {
                val change = formatAmount(breakdown.changeToReturn)
                if (isBn) "ফেরত দিতে হবে: ₹$change"
                else "Change to return: ₹$change"
            }
            breakdown.previousDue < -EPSILON -> {
                val prevAdv = formatAmount(abs(breakdown.previousDue))
                if (isBn) "আগের অগ্রিম ₹$prevAdv সমন্বয় হয়েছে"
                else "Previous advance ₹$prevAdv applied"
            }
            else -> null
        }
    }

    /**
     * Small secondary line rendered underneath the "Credit Sale" button label.
     */
    fun formatCreditButtonDueSubLine(newTotalDue: Double, isBn: Boolean): String {
        val formatted = formatAmount(newTotalDue.coerceAtLeast(0.0))
        return if (isBn) {
            "বিক্রির পর মোট বাকি: ₹$formatted"
        } else {
            "Total due after sale: ₹$formatted"
        }
    }
}
