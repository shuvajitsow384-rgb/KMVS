package com.example.util

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import java.util.Locale
import java.util.concurrent.TimeUnit

object KhataInterestCalculator {

    data class InterestResult(
        val isExempt: Boolean,
        val effectiveRatePercent: Double,
        val effectiveGraceDays: Int,
        val overdueDays: Long,
        val accruedInterest: Double,
        val oldestDebtDateMillis: Long?
    )

    /**
     * Calculates accrued simple interest for overdue customer balance.
     * Simple Interest = Principal * (Monthly Rate / 100) * (Overdue Days / 30.0)
     */
    fun calculateInterest(
        customer: Customer,
        ledgerEntries: List<LedgerEntry>,
        globalRatePercent: Double,
        globalGraceDays: Int
    ): InterestResult {
        if (customer.interestExempt || customer.balance <= 0.0) {
            return InterestResult(
                isExempt = customer.interestExempt,
                effectiveRatePercent = 0.0,
                effectiveGraceDays = 0,
                overdueDays = 0,
                accruedInterest = 0.0,
                oldestDebtDateMillis = null
            )
        }

        val rate = if (customer.customInterestRate > 0.0) customer.customInterestRate else globalRatePercent
        val graceDays = if (customer.customGracePeriodDays > 0) customer.customGracePeriodDays else globalGraceDays

        val customerEntries = ledgerEntries.filter {
            it.partyId == customer.id && (it.partyType.equals("CUSTOMER", ignoreCase = true) || it.partyType.isBlank())
        }

        val debitEntries = customerEntries.filter { entry ->
            val type = entry.type.uppercase()
            type in listOf("SALE_CREDIT", "CREDIT_GIVEN", "CREDIT", "REPLACEMENT_DUE", "DUE", "OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE", "OPENING_CREDIT", "INTEREST", "DEBIT") ||
                    entry.note.contains("credit", ignoreCase = true) ||
                    entry.note.contains("due", ignoreCase = true) ||
                    entry.note.contains("opening", ignoreCase = true)
        }.sortedBy { it.datetime }

        val oldestDebtTime = debitEntries.firstOrNull()?.datetime ?: System.currentTimeMillis()
        val elapsedMillis = (System.currentTimeMillis() - oldestDebtTime).coerceAtLeast(0L)
        val elapsedDays = TimeUnit.MILLISECONDS.toDays(elapsedMillis)

        val overdueDays = (elapsedDays - graceDays).coerceAtLeast(0L)

        val accruedInterest = if (overdueDays > 0 && rate > 0.0) {
            val monthlyRateFraction = rate / 100.0
            val monthsOverdue = overdueDays / 30.0
            customer.balance * monthlyRateFraction * monthsOverdue
        } else {
            0.0
        }

        val roundedInterest = String.format(Locale.US, "%.2f", accruedInterest).toDoubleOrNull() ?: 0.0

        return InterestResult(
            isExempt = false,
            effectiveRatePercent = rate,
            effectiveGraceDays = graceDays,
            overdueDays = overdueDays,
            accruedInterest = roundedInterest,
            oldestDebtDateMillis = oldestDebtTime
        )
    }
}
