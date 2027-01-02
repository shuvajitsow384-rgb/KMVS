package com.example.util

import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Expense
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class OwnerPayoutPeriod {
    ALL_TIME,
    TODAY,
    THIS_MONTH
}

enum class OwnerPayoutSource {
    CLOSING_HANDOVER,
    PERSONAL_WITHDRAWAL
}

data class OwnerPayoutEntry(
    val id: String,
    val source: OwnerPayoutSource,
    val timestampMillis: Long,
    val amount: Double,
    val title: String,
    val subtitle: String,
    val staffName: String
)

data class OwnerPayoutSummary(
    val period: OwnerPayoutPeriod,
    val closingHandoversTotal: Double,
    val personalWithdrawalsTotal: Double,
    val totalAmount: Double,
    val entries: List<OwnerPayoutEntry>
)

/**
 * Pure Kotlin calculator deriving total "Given to Owner" payouts from existing
 * Galla closing handovers, mid-shift Personal Withdrawal / legacy Owner Drawing
 * drawer movements, and manual cash Personal Use expenses (with deduplication).
 */
object OwnerPayoutCalculator {

    private const val DAY_KEY_PATTERN = "yyyy-MM-dd"

    fun startOfMonthMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun calculate(
        closings: List<CashRegisterClosing>,
        movements: List<CashDrawerMovement>,
        expenses: List<Expense>,
        period: OwnerPayoutPeriod = OwnerPayoutPeriod.ALL_TIME,
        nowMillis: Long = System.currentTimeMillis(),
        isBn: Boolean = false
    ): OwnerPayoutSummary {
        val minTimestamp = when (period) {
            OwnerPayoutPeriod.ALL_TIME -> Long.MIN_VALUE
            OwnerPayoutPeriod.TODAY -> PnlCalculations.startOfTodayMillis(nowMillis)
            OwnerPayoutPeriod.THIS_MONTH -> startOfMonthMillis(nowMillis)
        }
        return calculateInternal(
            closings = closings,
            movements = movements,
            expenses = expenses,
            period = period,
            minTimestampMillis = minTimestamp,
            isBn = isBn
        )
    }

    fun calculateSince(
        closings: List<CashRegisterClosing>,
        movements: List<CashDrawerMovement>,
        expenses: List<Expense>,
        minTimestampMillis: Long,
        isBn: Boolean = false
    ): OwnerPayoutSummary {
        return calculateInternal(
            closings = closings,
            movements = movements,
            expenses = expenses,
            period = OwnerPayoutPeriod.ALL_TIME,
            minTimestampMillis = minTimestampMillis,
            isBn = isBn
        )
    }

    private fun calculateInternal(
        closings: List<CashRegisterClosing>,
        movements: List<CashDrawerMovement>,
        expenses: List<Expense>,
        period: OwnerPayoutPeriod,
        minTimestampMillis: Long,
        isBn: Boolean
    ): OwnerPayoutSummary {
        val dayFmt = SimpleDateFormat(DAY_KEY_PATTERN, Locale.US)
        val entries = mutableListOf<OwnerPayoutEntry>()

        // 1. Galla closing handovers (handedOverAmount > 0)
        val activeClosings = closings.filter { !it.isDeleted }.distinctBy { it.id }
        for (closing in activeClosings) {
            val amt = BillDiscountCalculator.round2(closing.handedOverAmount)
            if (amt <= 0.005) continue
            if (closing.closedAt < minTimestampMillis) continue

            val staffLabel = closing.closedByStaffName.trim()
            val notePart = closing.notes.trim()
            val subtitle = buildList {
                if (closing.shiftDate.isNotBlank()) add(closing.shiftDate.trim())
                if (staffLabel.isNotBlank()) add(staffLabel)
                if (notePart.isNotBlank()) add(notePart)
            }.joinToString(" • ")

            entries.add(
                OwnerPayoutEntry(
                    id = "closing_${closing.id}",
                    source = OwnerPayoutSource.CLOSING_HANDOVER,
                    timestampMillis = closing.closedAt,
                    amount = amt,
                    title = if (isBn) "গাল্লা ক্লোজিং হ্যান্ডওভার" else "Closing Handover",
                    subtitle = subtitle,
                    staffName = staffLabel
                )
            )
        }

        // 2. Mid-shift Personal Withdrawal / legacy Owner Drawing drawer movements
        val activeMovements = movements
            .filter { !it.isDeleted }
            .distinctBy { it.id }
            .filter { mv ->
                val normType = mv.type.trim().uppercase(Locale.ROOT)
                (normType == GallaRegisterCalculator.MOVEMENT_PERSONAL_WITHDRAWAL ||
                    normType == GallaRegisterCalculator.MOVEMENT_OWNER_DRAWING) &&
                    mv.amount > 0.005
            }

        val movementKeysForDedup = mutableListOf<Pair<String, Double>>()
        val movementRefIds = mutableSetOf<String>()

        for (mv in activeMovements) {
            val amt = BillDiscountCalculator.round2(mv.amount)
            val dayKey = dayFmt.format(Date(mv.datetime))
            movementKeysForDedup.add(dayKey to amt)
            if (mv.id.isNotBlank()) movementRefIds.add(mv.id)

            if (mv.datetime < minTimestampMillis) continue

            val title = mv.note.trim().ifBlank {
                if (isBn) "ব্যক্তিগত / মালিকের তোলা" else "Personal Withdrawal"
            }
            val staffLabel = mv.staffName.trim()
            val subtitle = buildList {
                add(if (isBn) "ড্রয়ার থেকে তোলা" else "Drawer withdrawal")
                if (staffLabel.isNotBlank()) add(staffLabel)
            }.joinToString(" • ")

            entries.add(
                OwnerPayoutEntry(
                    id = "mv_${mv.id}",
                    source = OwnerPayoutSource.PERSONAL_WITHDRAWAL,
                    timestampMillis = mv.datetime,
                    amount = amt,
                    title = title,
                    subtitle = subtitle,
                    staffName = staffLabel
                )
            )
        }

        // 3. Manual cash Personal Use expenses (deduped against matching drawer movements)
        val unmatchedMovementKeys = movementKeysForDedup.toMutableList()
        val activeExpenses = expenses.distinctBy { it.id }
        for (exp in activeExpenses) {
            if (exp.amount <= 0.005) continue
            if (!ExpenseDateUtils.isPersonalUseExpense(exp)) continue
            if (ExpenseDateUtils.isStockLossExpense(exp) ||
                StockOutAccountingHelper.isAutoGeneratedStockOutExpense(exp)
            ) {
                continue
            }
            val normMode = exp.paymentMode.trim().uppercase(Locale.ROOT)
            if (normMode.isNotBlank() && normMode != "CASH") continue

            val parsedDate = ExpenseDateUtils.parseExpenseDate(exp.date) ?: continue
            val ts = parsedDate.timestampMillis
            val amt = BillDiscountCalculator.round2(exp.amount)

            if (exp.id in movementRefIds ||
                (exp.id.startsWith("mov_") && exp.id.removePrefix("mov_") in movementRefIds)
            ) {
                continue
            }
            val matchIdx = unmatchedMovementKeys.indexOfFirst { (mvDayKey, mvAmt) ->
                mvDayKey == parsedDate.dayKey && abs(mvAmt - amt) < 0.01
            }
            if (matchIdx >= 0) {
                unmatchedMovementKeys.removeAt(matchIdx)
                continue
            }

            if (ts < minTimestampMillis) continue

            val title = exp.note.trim().ifBlank {
                if (isBn) "ব্যক্তিগত খরচ" else "Personal Use"
            }
            entries.add(
                OwnerPayoutEntry(
                    id = "exp_${exp.id}",
                    source = OwnerPayoutSource.PERSONAL_WITHDRAWAL,
                    timestampMillis = ts,
                    amount = amt,
                    title = title,
                    subtitle = if (isBn) "নগদ ব্যক্তিগত খরচ • ${parsedDate.dayKey}" else "Cash personal expense • ${parsedDate.dayKey}",
                    staffName = ""
                )
            )
        }

        val sortedEntries = entries.sortedByDescending { it.timestampMillis }
        val closingTotal = BillDiscountCalculator.round2(
            sortedEntries
                .filter { it.source == OwnerPayoutSource.CLOSING_HANDOVER }
                .sumOf { it.amount }
        )
        val withdrawalTotal = BillDiscountCalculator.round2(
            sortedEntries
                .filter { it.source == OwnerPayoutSource.PERSONAL_WITHDRAWAL }
                .sumOf { it.amount }
        )

        return OwnerPayoutSummary(
            period = period,
            closingHandoversTotal = closingTotal,
            personalWithdrawalsTotal = withdrawalTotal,
            totalAmount = BillDiscountCalculator.round2(closingTotal + withdrawalTotal),
            entries = sortedEntries
        )
    }
}
