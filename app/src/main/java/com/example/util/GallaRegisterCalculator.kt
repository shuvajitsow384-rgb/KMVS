package com.example.util

import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Customer
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
import com.example.data.model.Product
import com.example.data.model.Purchase
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.Supplier
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class GallaVarianceStatus {
    MATCHED,
    EXCESS,
    SHORTAGE
}

enum class GallaCashEntryMode {
    DIRECT_TOTAL,
    DENOMINATIONS
}

enum class GallaCategory {
    CASH_SALES,
    KHATA_CASH,
    CUSTOMER_ADVANCE,
    FLOAT_IN,
    SUPPLIER_REFUND,
    CASH_PURCHASES,
    CASH_REFUNDS,
    UDHAR_GIVEN,
    ADVANCE_RETURNED,
    CASH_EXPENSES,
    PERSONAL_WITHDRAWAL,
    BANK_DEPOSIT,
    CASH_PAYROLL,
    UPI_SALES,
    CREDIT_SALES,
    MANUAL_CREDIT_GOODS,
    UPI_PURCHASES,
    UPI_EXPENSES,
    SHOP2_CASH_OUT
}

data class MissingGallaCreditCandidate(
    val ledgerEntryId: String,
    val customerId: String,
    val customerName: String,
    val amount: Double,
    val datetimeMs: Long,
    val note: String,
    val entryType: String
)

data class ReconcileGallaCreditChoice(
    val candidate: MissingGallaCreditCandidate,
    val isCashGiven: Boolean = false
)

enum class OldRefundSource {
    GALLA_MOVEMENT,
    SUPPLIER_KHATA
}

data class OldSupplierRefundCandidate(
    val id: String,
    val source: OldRefundSource,
    val amount: Double,
    val datetimeMs: Long,
    val title: String,
    val note: String,
    val pocketOrMode: String,
    val reasonEn: String,
    val reasonBn: String,
    val rawId: String = ""
)

enum class BrokenRefundIssueKind {
    WRONG_SIGN_OR_TYPE,
    STALE_SUPPLIER_BALANCE,
    MISSING_MONEY_LEG
}

data class BrokenSupplierRefundCandidate(
    val supplierId: String,
    val supplierName: String,
    val refundEntryIds: List<String>,
    val primaryEntryId: String,
    val refundAmount: Double,
    val datetimeMs: Long,
    val note: String,
    val currentType: String,
    val resolvedPocket: String,
    val currentBalance: Double,
    val correctedBalance: Double,
    val issueKinds: Set<BrokenRefundIssueKind>,
    val needsTypeFix: Boolean,
    val needsMoneyLegFix: Boolean,
    val canCreateMoneyLeg: Boolean,
    val defaultFixMoneyLeg: Boolean
)

data class SupplierRefundRepairSelection(
    val candidate: BrokenSupplierRefundCandidate,
    val applyMoneyLegFix: Boolean
)

data class GallaDrilldownItem(
    val id: String,
    val category: GallaCategory,
    val title: String,
    val subtitle: String,
    val timestampMillis: Long,
    val amount: Double,
    val isPositiveCashImpact: Boolean
)

data class GallaDenominationCount(
    val counts: Map<Int, Int> = emptyMap(),
    val coinsRupees: Double = 0.0,
    val entryMode: GallaCashEntryMode = GallaCashEntryMode.DENOMINATIONS,
    val directTotalRupees: Double = 0.0
) {
    val notesTotal: Double
        get() = INDIA_DENOMINATIONS.sumOf { denom ->
            (counts[denom] ?: 0).coerceAtLeast(0).toDouble() * denom.toDouble()
        }

    val totalCounted: Double
        get() = when (entryMode) {
            GallaCashEntryMode.DIRECT_TOTAL ->
                BillDiscountCalculator.round2(directTotalRupees.coerceAtLeast(0.0))
            GallaCashEntryMode.DENOMINATIONS ->
                BillDiscountCalculator.round2((notesTotal + coinsRupees.coerceAtLeast(0.0)).coerceAtLeast(0.0))
        }

    val totalNoteCount: Int
        get() = INDIA_DENOMINATIONS.sumOf { (counts[it] ?: 0).coerceAtLeast(0) }

    fun toJson(): String {
        val safeDirect = BillDiscountCalculator.round2(directTotalRupees.coerceAtLeast(0.0))
        val safeCoins = if (entryMode == GallaCashEntryMode.DENOMINATIONS) {
            BillDiscountCalculator.round2(coinsRupees.coerceAtLeast(0.0))
        } else {
            0.0
        }
        val notesEntries = if (entryMode == GallaCashEntryMode.DENOMINATIONS) {
            INDIA_DENOMINATIONS.mapNotNull { denom ->
                val count = (counts[denom] ?: 0).coerceAtLeast(0)
                if (count > 0) "\"$denom\":$count" else null
            }.joinToString(",")
        } else {
            ""
        }
        return "{\"entryMode\":\"${entryMode.name}\",\"directTotalRupees\":$safeDirect,\"notes\":{$notesEntries},\"coinsRupees\":$safeCoins}"
    }

    companion object {
        val INDIA_DENOMINATIONS: List<Int> = listOf(500, 200, 100, 50, 20, 10, 5, 2, 1)
        private val ENTRY_MODE_REGEX = Regex("\"entryMode\"\\s*:\\s*\"([A-Z_]+)\"")
        private val DIRECT_TOTAL_REGEX = Regex("\"directTotalRupees\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)")
        private val COINS_REGEX = Regex("\"coinsRupees\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)")
        private val NOTES_BLOCK_REGEX = Regex("\"notes\"\\s*:\\s*\\{([^}]*)\\}")
        private val NOTE_PAIR_REGEX = Regex("\"(\\d+)\"\\s*:\\s*(\\d+)")

        fun fromJson(raw: String?): GallaDenominationCount {
            if (raw.isNullOrBlank()) return GallaDenominationCount()
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return GallaDenominationCount()
            return try {
                val modeStr = ENTRY_MODE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
                    ?: GallaCashEntryMode.DENOMINATIONS.name
                val parsedMode = runCatching { GallaCashEntryMode.valueOf(modeStr) }
                    .getOrDefault(GallaCashEntryMode.DENOMINATIONS)
                val directTotal = DIRECT_TOTAL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
                    ?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val coins = COINS_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
                    ?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val parsedCounts = linkedMapOf<Int, Int>()
                val notesBody = NOTES_BLOCK_REGEX.find(trimmed)?.groupValues?.getOrNull(1).orEmpty()
                if (notesBody.isNotBlank()) {
                    NOTE_PAIR_REGEX.findAll(notesBody).forEach { m ->
                        val denom = m.groupValues[1].toIntOrNull()
                        val count = m.groupValues[2].toIntOrNull() ?: 0
                        if (denom != null && denom in INDIA_DENOMINATIONS && count > 0) {
                            parsedCounts[denom] = count
                        }
                    }
                }
                GallaDenominationCount(
                    counts = parsedCounts,
                    coinsRupees = BillDiscountCalculator.round2(coins),
                    entryMode = parsedMode,
                    directTotalRupees = BillDiscountCalculator.round2(directTotal)
                )
            } catch (_: Exception) {
                GallaDenominationCount()
            }
        }
    }
}

data class GallaLedgerSummary(
    val shiftDate: String,
    val shiftWindowStartMs: Long,
    val shiftWindowEndMs: Long,
    val openingFloat: Double,
    val cashSalesTotal: Double,
    val upiSalesTotal: Double,
    val creditSalesTotal: Double,
    val khataCashCollected: Double,
    val cashRefundsTotal: Double,
    val cashExpensesTotal: Double,
    val cashPurchasesTotal: Double,
    val cashPayrollTotal: Double,
    val cashAddedTotal: Double,
    val cashDroppedTotal: Double,
    val expectedCash: Double,
    val billsCount: Int,
    val returnsCount: Int,
    val movementsInShift: List<CashDrawerMovement>,
    val todayClosingsCount: Int,
    val latestClosingToday: CashRegisterClosing?,
    val categoryItems: Map<GallaCategory, List<GallaDrilldownItem>> = emptyMap(),
    val isContinuousFromPreviousClosing: Boolean = false,
    val previousClosingTimeMs: Long? = null,
    val customerAdvanceCashTotal: Double = 0.0,
    val supplierRefundCashTotal: Double = 0.0,
    val udharGivenTotal: Double = 0.0,
    val advanceReturnedTotal: Double = 0.0,
    val personalWithdrawalTotal: Double = 0.0,
    val bankDepositTotal: Double = 0.0,
    val upiExpensesTotal: Double = 0.0,
    val upiPurchasesTotal: Double = 0.0,
    val manualCreditGoodsTotal: Double = 0.0,
    val shop2CashOutTotal: Double = 0.0
) {
    val totalCashIn: Double
        get() = BillDiscountCalculator.round2(
            cashSalesTotal +
                khataCashCollected +
                customerAdvanceCashTotal +
                cashAddedTotal +
                supplierRefundCashTotal
        )

    val totalCashOut: Double
        get() = BillDiscountCalculator.round2(
            cashPurchasesTotal +
                cashRefundsTotal +
                udharGivenTotal +
                advanceReturnedTotal +
                cashExpensesTotal +
                personalWithdrawalTotal +
                bankDepositTotal +
                cashPayrollTotal +
                shop2CashOutTotal
        )

    val creditGivenTodayTotal: Double
        get() = BillDiscountCalculator.round2(
            creditSalesTotal + manualCreditGoodsTotal + udharGivenTotal
        )

    val isExpectedCashNegative: Boolean
        get() = expectedCash < -0.005

    val hasUnclosedActivity: Boolean
        get() = billsCount > 0 ||
            returnsCount > 0 ||
            movementsInShift.isNotEmpty() ||
            totalCashIn > 0.005 ||
            totalCashOut > 0.005 ||
            manualCreditGoodsTotal > 0.005 ||
            upiPurchasesTotal > 0.005 ||
            upiExpensesTotal > 0.005

    fun itemsFor(category: GallaCategory): List<GallaDrilldownItem> =
        categoryItems[category].orEmpty()
}

enum class GallaRecalcWindowPreset {
    AUTO_CONTINUOUS,
    INCLUDE_PREVIOUS_DAY,
    SAME_CALENDAR_DAY
}

enum class GallaHistoryDateFilter {
    ALL,
    TODAY,
    THIS_MONTH,
    LAST_7_DAYS,
    LAST_30_DAYS,
    OWNER_PAYOUTS,
    VARIANCE_ONLY
}

data class GallaHistorySummaryTotals(
    val count: Int,
    val totalCounted: Double,
    val totalHandedOver: Double,
    val totalRetainedFloat: Double,
    val netVariance: Double
)

object GallaRegisterCalculator {

    // Cash In movement types
    const val MOVEMENT_CASH_ADDED = "CASH_ADDED"
    const val MOVEMENT_BANK_WITHDRAWAL = "BANK_WITHDRAWAL"
    const val MOVEMENT_CUSTOMER_ADVANCE = "CUSTOMER_ADVANCE"
    const val MOVEMENT_SUPPLIER_REFUND = "SUPPLIER_REFUND"
    const val MOVEMENT_FLOAT_IN = "FLOAT_IN"
    const val MOVEMENT_SHOP2_CASH_IN = "SHOP2_CASH_IN"

    // Cash Out movement types
    const val MOVEMENT_PERSONAL_WITHDRAWAL = "PERSONAL_WITHDRAWAL"
    const val MOVEMENT_BANK_DEPOSIT = "BANK_DEPOSIT"
    const val MOVEMENT_CUSTOMER_REFUND = "CUSTOMER_REFUND"
    const val MOVEMENT_UDHAR_GIVEN = "UDHAR_GIVEN"
    const val MOVEMENT_ADVANCE_RETURNED = "ADVANCE_RETURNED"
    const val MOVEMENT_CASH_DROP = "CASH_DROP"
    const val MOVEMENT_OWNER_DRAWING = "OWNER_DRAWING"
    const val MOVEMENT_SHOP2_CASH_OUT = "SHOP2_CASH_OUT"

    // Non-cash Galla movement types (recorded in Galla & Customer Khata, do NOT alter drawer cash)
    const val MOVEMENT_CREDIT_GIVEN = "CREDIT_GIVEN"

    fun isGoodsCreditMovementType(type: String): Boolean =
        type.trim().uppercase(Locale.ROOT) == MOVEMENT_CREDIT_GIVEN

    fun isMovementAffectingDrawerCash(type: String): Boolean =
        !isGoodsCreditMovementType(type)

    fun isCustomerCreditMovementType(type: String): Boolean {
        val norm = type.trim().uppercase(Locale.ROOT)
        return norm == MOVEMENT_CREDIT_GIVEN || norm == MOVEMENT_UDHAR_GIVEN
    }

    fun creditGivenTodayForClosing(closing: CashRegisterClosing): Double =
        BillDiscountCalculator.round2(
            closing.creditSalesTotal + closing.manualCreditGoodsTotal + closing.udharGivenTotal
        )

    fun isPositiveMovementType(type: String): Boolean {
        return when (type.trim().uppercase(Locale.ROOT)) {
            MOVEMENT_FLOAT_IN,
            MOVEMENT_CASH_ADDED,
            MOVEMENT_BANK_WITHDRAWAL,
            MOVEMENT_CUSTOMER_ADVANCE,
            MOVEMENT_SUPPLIER_REFUND,
            MOVEMENT_SHOP2_CASH_IN -> true
            else -> false
        }
    }

    fun movementTypeRequiresCustomer(type: String): Boolean {
        return when (type.trim().uppercase(Locale.ROOT)) {
            MOVEMENT_CREDIT_GIVEN,
            MOVEMENT_CUSTOMER_ADVANCE,
            MOVEMENT_CUSTOMER_REFUND,
            MOVEMENT_UDHAR_GIVEN,
            MOVEMENT_ADVANCE_RETURNED -> true
            else -> false
        }
    }

    fun movementTypeLabel(type: String, isBn: Boolean): String {
        return when (type.trim().uppercase(Locale.ROOT)) {
            MOVEMENT_CREDIT_GIVEN -> if (isBn) "বাকি দেওয়া (মাল / খাতা)" else "Credit Given (Goods)"
            MOVEMENT_CASH_ADDED, MOVEMENT_FLOAT_IN -> if (isBn) "নগদ যোগ (+)" else "Cash Added (+)"
            MOVEMENT_BANK_WITHDRAWAL -> if (isBn) "ব্যাংক থেকে তোলা (+)" else "Bank Withdrawal (+)"
            MOVEMENT_CUSTOMER_ADVANCE -> if (isBn) "কাস্টমার অগ্রিম (+)" else "Customer Advance (+)"
            MOVEMENT_SUPPLIER_REFUND -> if (isBn) "সাপ্লায়ার রিফান্ড (+)" else "Supplier Refund (+)"
            MOVEMENT_PERSONAL_WITHDRAWAL, MOVEMENT_OWNER_DRAWING -> if (isBn) "ব্যক্তিগত তোলা (-)" else "Personal Withdrawal (-)"
            MOVEMENT_BANK_DEPOSIT, MOVEMENT_CASH_DROP -> if (isBn) "ব্যাংকে জমা (-)" else "Bank Deposit (-)"
            MOVEMENT_CUSTOMER_REFUND -> if (isBn) "কাস্টমার রিফান্ড (-)" else "Customer Refund (-)"
            MOVEMENT_UDHAR_GIVEN -> if (isBn) "নগদ ধার দেওয়া (-)" else "Cash Given / Udhar (-)"
            MOVEMENT_ADVANCE_RETURNED -> if (isBn) "অগ্রিম ফেরত (-)" else "Advance Returned (-)"
            MOVEMENT_SHOP2_CASH_IN -> if (isBn) "দোকান ২ নগদ পেমেন্ট (+)" else "Shop 2 Cash Payment (+)"
            MOVEMENT_SHOP2_CASH_OUT -> if (isBn) "দোকান ২ নগদ দেওয়া (-)" else "Shop 2 Cash Given (-)"
            else -> type
        }
    }

    private const val MATCH_TOLERANCE = 0.50

    fun classifyVariance(variance: Double): GallaVarianceStatus = when {
        abs(variance) <= MATCH_TOLERANCE -> GallaVarianceStatus.MATCHED
        variance > MATCH_TOLERANCE -> GallaVarianceStatus.EXCESS
        else -> GallaVarianceStatus.SHORTAGE
    }

    fun resolveHandoverAndRetained(
        countedCash: Double,
        retainedFloatInput: Double
    ): Pair<Double, Double> {
        val safeCounted = BillDiscountCalculator.round2(countedCash.coerceAtLeast(0.0))
        val safeRetained = BillDiscountCalculator.round2(retainedFloatInput.coerceIn(0.0, safeCounted))
        val handedOver = BillDiscountCalculator.round2((safeCounted - safeRetained).coerceAtLeast(0.0))
        return safeRetained to handedOver
    }

    private const val FIRST_CLOSING_LATE_NIGHT_CUTOFF_HOUR = 5
    private const val DAY_MILLIS = 86_400_000L

    private fun hourOfDay(timestampMs: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        return cal.get(Calendar.HOUR_OF_DAY)
    }

    private fun startOfPreviousDayMillis(timestampMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = PnlCalculations.startOfTodayMillis(timestampMs)
            add(Calendar.DAY_OF_MONTH, -1)
        }
        return cal.timeInMillis
    }

    fun isLikelyMidnightCutoffClosing(closing: CashRegisterClosing): Boolean {
        if (closing.isDeleted) return false
        val closedHour = hourOfDay(closing.closedAt)
        val closedDayStart = PnlCalculations.startOfTodayMillis(closing.closedAt)
        val openedSameMorning = closing.openedAt <= 0L || closing.openedAt >= closedDayStart - 1000L
        val largeMismatch = abs(closing.variance) >= 100.0 &&
            classifyVariance(closing.variance) != GallaVarianceStatus.MATCHED
        return closedHour < FIRST_CLOSING_LATE_NIGHT_CUTOFF_HOUR && openedSameMorning && largeMismatch
    }

    fun resolveHistoricalWindowStart(
        targetClosing: CashRegisterClosing,
        allClosings: List<CashRegisterClosing>,
        preset: GallaRecalcWindowPreset
    ): Long {
        val closedDayStart = PnlCalculations.startOfTodayMillis(targetClosing.closedAt)
        val previousDayStart = startOfPreviousDayMillis(targetClosing.closedAt)
        val priorClosing = allClosings
            .filter { !it.isDeleted && it.id != targetClosing.id && it.closedAt < targetClosing.closedAt }
            .maxByOrNull { it.closedAt }

        return when (preset) {
            GallaRecalcWindowPreset.AUTO_CONTINUOUS -> {
                if (priorClosing != null) {
                    priorClosing.closedAt + 1L
                } else if (hourOfDay(targetClosing.closedAt) < FIRST_CLOSING_LATE_NIGHT_CUTOFF_HOUR) {
                    previousDayStart
                } else {
                    closedDayStart
                }
            }
            GallaRecalcWindowPreset.INCLUDE_PREVIOUS_DAY -> {
                if (priorClosing != null && priorClosing.closedAt >= previousDayStart) {
                    priorClosing.closedAt + 1L
                } else {
                    previousDayStart
                }
            }
            GallaRecalcWindowPreset.SAME_CALENDAR_DAY -> {
                if (priorClosing != null && priorClosing.closedAt >= closedDayStart) {
                    priorClosing.closedAt + 1L
                } else {
                    closedDayStart
                }
            }
        }.coerceAtMost(targetClosing.closedAt)
    }

    fun resolveActiveShiftId(closings: List<CashRegisterClosing>): String {
        val latest = closings
            .filter { !it.isDeleted }
            .maxByOrNull { it.closedAt }
        return latest?.let { "shift_${it.closedAt}_${it.id}" } ?: "shift_initial"
    }

    fun calculateLiveSummary(
        sales: List<Sale>,
        saleItems: List<SaleItem>,
        saleReturns: List<SaleReturn>,
        returnItems: List<ReturnItem>,
        products: List<Product>,
        ledgerEntries: List<LedgerEntry>,
        expenses: List<Expense>,
        purchases: List<Purchase>,
        salaryPayments: List<EmployeeSalaryPayment>,
        movements: List<CashDrawerMovement>,
        closings: List<CashRegisterClosing>,
        configuredPaymentModes: List<PaymentModeOption> = emptyList(),
        behaviorHistory: Map<String, String> = emptyMap(),
        customOpeningFloat: Double? = null,
        fallbackRetainedFloat: Double = 0.0,
        nowMillis: Long = System.currentTimeMillis(),
        employeeAdvances: List<EmployeeAdvance> = emptyList(),
        cashLedgerEntries: List<CashLedgerEntry> = emptyList()
    ): GallaLedgerSummary {
        val todayStart = PnlCalculations.startOfTodayMillis(nowMillis)
        val activeClosings = closings
            .filter { !it.isDeleted && it.closedAt <= nowMillis }
            .sortedByDescending { it.closedAt }
        val todayClosings = activeClosings.filter { it.closedAt >= todayStart }
        val latestToday = todayClosings.firstOrNull()
        val latestClosing = activeClosings.firstOrNull()

        // Continuous shift window: always resume immediately after the latest closing so
        // late-night closings (e.g. 1:07 AM) or skipped days never lose unclosed cash bills.
        // For a brand-new store's very first closing during late-night hours (12:00 AM–4:59 AM),
        // automatically include the previous business day from 12:00 AM.
        val isContinuous = latestClosing != null
        val shiftStartMs = when {
            latestClosing != null -> latestClosing.closedAt + 1L
            hourOfDay(nowMillis) < FIRST_CLOSING_LATE_NIGHT_CUTOFF_HOUR -> startOfPreviousDayMillis(nowMillis)
            else -> todayStart
        }
        val shiftEndMs = nowMillis.coerceAtLeast(shiftStartMs)

        // Label shiftDate by the business day if closing past midnight on a single-day continuous shift
        val shiftDateMs = if (hourOfDay(nowMillis) < FIRST_CLOSING_LATE_NIGHT_CUTOFF_HOUR && shiftStartMs < todayStart) {
            startOfPreviousDayMillis(nowMillis)
        } else {
            nowMillis
        }
        val shiftDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(shiftDateMs))

        // Next shift's Opening = "Keep in Drawer for tomorrow" (retainedFloatForNextDay) from the last closing
        val openingFloat = BillDiscountCalculator.round2(
            (customOpeningFloat
                ?: latestClosing?.retainedFloatForNextDay
                ?: fallbackRetainedFloat).coerceAtLeast(0.0)
        )

        return calculateWindowSummary(
            shiftDate = shiftDate,
            shiftStartMs = shiftStartMs,
            shiftEndMs = shiftEndMs,
            openingFloat = openingFloat,
            sales = sales,
            saleItems = saleItems,
            saleReturns = saleReturns,
            returnItems = returnItems,
            products = products,
            ledgerEntries = ledgerEntries,
            expenses = expenses,
            purchases = purchases,
            salaryPayments = salaryPayments,
            movements = movements,
            configuredPaymentModes = configuredPaymentModes,
            behaviorHistory = behaviorHistory,
            todayClosingsCount = todayClosings.size,
            latestClosingToday = latestToday,
            isContinuousFromPreviousClosing = isContinuous,
            previousClosingTimeMs = latestClosing?.closedAt,
            employeeAdvances = employeeAdvances,
            cashLedgerEntries = cashLedgerEntries
        )
    }

    fun calculateWindowSummary(
        shiftDate: String,
        shiftStartMs: Long,
        shiftEndMs: Long,
        openingFloat: Double,
        sales: List<Sale>,
        saleItems: List<SaleItem>,
        saleReturns: List<SaleReturn>,
        returnItems: List<ReturnItem>,
        products: List<Product>,
        ledgerEntries: List<LedgerEntry>,
        expenses: List<Expense>,
        purchases: List<Purchase>,
        salaryPayments: List<EmployeeSalaryPayment>,
        movements: List<CashDrawerMovement>,
        configuredPaymentModes: List<PaymentModeOption> = emptyList(),
        behaviorHistory: Map<String, String> = emptyMap(),
        todayClosingsCount: Int = 0,
        latestClosingToday: CashRegisterClosing? = null,
        isContinuousFromPreviousClosing: Boolean = false,
        previousClosingTimeMs: Long? = null,
        employeeAdvances: List<EmployeeAdvance> = emptyList(),
        cashLedgerEntries: List<CashLedgerEntry> = emptyList()
    ): GallaLedgerSummary {
        val allCompletedSales = sales
            .distinctBy { it.id }
            .filter {
                !it.isDeleted &&
                    !it.isHeld &&
                    !it.paymentMode.equals("HOLD", ignoreCase = true) &&
                    !it.paymentMode.equals("CANCELLED", ignoreCase = true) &&
                    !it.paymentMode.equals("VOID", ignoreCase = true) &&
                    !it.notes.trim().startsWith("[VOID", ignoreCase = true) &&
                    !it.notes.trim().startsWith("[CANCELLED", ignoreCase = true)
            }
        val salesById = allCompletedSales.associateBy { it.id }
        val shiftSales = allCompletedSales
            .filter { it.datetime in shiftStartMs..shiftEndMs }
            .sortedByDescending { it.datetime }
        val shiftReturns = saleReturns
            .distinctBy { it.id }
            .filter { it.datetime in shiftStartMs..shiftEndMs }
            .sortedByDescending { it.datetime }
        val productMap = products.associateBy { it.id }

        val paymentSummary = PaymentModeRegistry.summarizeSales(
            sales = shiftSales,
            configuredModes = configuredPaymentModes,
            behaviorHistory = behaviorHistory,
            saleRevenueResolver = { PnlCalculations.resolveSaleRevenue(it) },
            returnModeAdjustments = emptyMap()
        )
        val returnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(
            periodReturns = shiftReturns,
            allReturnItems = returnItems,
            productMap = productMap,
            allSaleItems = saleItems,
            salesById = salesById
        )

        // Build exact per-sale drilldown items using the same PaymentModeRegistry decomposition
        val cashSaleDrilldowns = mutableListOf<GallaDrilldownItem>()
        val upiSaleDrilldowns = mutableListOf<GallaDrilldownItem>()
        val creditSaleDrilldowns = mutableListOf<GallaDrilldownItem>()

        for (sale in shiftSales) {
            val single = PaymentModeRegistry.summarizeSales(
                sales = listOf(sale),
                configuredModes = configuredPaymentModes,
                behaviorHistory = behaviorHistory,
                saleRevenueResolver = { PnlCalculations.resolveSaleRevenue(it) },
                returnModeAdjustments = emptyMap()
            )
            val party = sale.customerName.trim().ifBlank { "Walk-in Customer" }
            val billTag = "Bill #${sale.id.takeLast(5).uppercase(Locale.ROOT)}"
            if (single.cashLikeTotal > 0.005) {
                cashSaleDrilldowns.add(
                    GallaDrilldownItem(
                        id = "sale_cash_${sale.id}",
                        category = GallaCategory.CASH_SALES,
                        title = party,
                        subtitle = "$billTag • ${sale.paymentMode}",
                        timestampMillis = sale.datetime,
                        amount = BillDiscountCalculator.round2(single.cashLikeTotal),
                        isPositiveCashImpact = true
                    )
                )
            }
            if (single.upiLikeTotal > 0.005) {
                upiSaleDrilldowns.add(
                    GallaDrilldownItem(
                        id = "sale_upi_${sale.id}",
                        category = GallaCategory.UPI_SALES,
                        title = party,
                        subtitle = "$billTag • ${sale.paymentMode}${if (sale.utrLast4.isNotBlank()) " • UTR ${sale.utrLast4}" else ""}",
                        timestampMillis = sale.datetime,
                        amount = BillDiscountCalculator.round2(single.upiLikeTotal),
                        isPositiveCashImpact = true
                    )
                )
            }
            if (single.creditTotal > 0.005) {
                creditSaleDrilldowns.add(
                    GallaDrilldownItem(
                        id = "sale_credit_${sale.id}",
                        category = GallaCategory.CREDIT_SALES,
                        title = party,
                        subtitle = "$billTag • Credit / Khata",
                        timestampMillis = sale.datetime,
                        amount = BillDiscountCalculator.round2(single.creditTotal),
                        isPositiveCashImpact = true
                    )
                )
            }
        }

        // Cash refund & exchange drilldown items
        val cashRefundDrilldowns = mutableListOf<GallaDrilldownItem>()
        for (ret in shiftReturns) {
            val singleAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(
                periodReturns = listOf(ret),
                allReturnItems = returnItems,
                productMap = productMap,
                allSaleItems = saleItems,
                salesById = salesById
            )
            val party = ret.customerName.trim().ifBlank { "Walk-in Customer" }
            val voucherLabel = ret.voucherNumber.ifBlank { "Return #${ret.id.takeLast(4).uppercase(Locale.ROOT)}" }
            if (singleAdj.cashAdjustment < -0.005) {
                cashRefundDrilldowns.add(
                    GallaDrilldownItem(
                        id = "ret_cash_${ret.id}",
                        category = GallaCategory.CASH_REFUNDS,
                        title = party,
                        subtitle = "$voucherLabel • ${ret.note.ifBlank { ret.type }}",
                        timestampMillis = ret.datetime,
                        amount = BillDiscountCalculator.round2(-singleAdj.cashAdjustment),
                        isPositiveCashImpact = false
                    )
                )
            } else if (singleAdj.cashAdjustment > 0.005) {
                cashSaleDrilldowns.add(
                    GallaDrilldownItem(
                        id = "exch_cash_${ret.id}",
                        category = GallaCategory.CASH_SALES,
                        title = party,
                        subtitle = "$voucherLabel • Exchange Extra Cash",
                        timestampMillis = ret.datetime,
                        amount = BillDiscountCalculator.round2(singleAdj.cashAdjustment),
                        isPositiveCashImpact = true
                    )
                )
            }
        }

        // Any positive cash difference from a replacement/exchange adds to cash inflow;
        // cash refunds out appear separately in cashRefundsTotal so row totals always equal drilldown sums.
        val cashExtraFromExchange = BillDiscountCalculator.round2(
            cashSaleDrilldowns.filter { it.id.startsWith("exch_cash_") }.sumOf { it.amount }
        )
        val cashSalesTotal = BillDiscountCalculator.round2(
            (paymentSummary.cashLikeTotal + cashExtraFromExchange).coerceAtLeast(0.0)
        )
        val upiSalesTotal = BillDiscountCalculator.round2(
            (paymentSummary.upiLikeTotal + returnAdj.upiAdjustment).coerceAtLeast(0.0)
        )
        val creditSalesTotal = BillDiscountCalculator.round2(
            (paymentSummary.creditTotal + returnAdj.creditAdjustment).coerceAtLeast(0.0)
        )
        val cashRefundsTotal = BillDiscountCalculator.round2(
            cashRefundDrilldowns.sumOf { it.amount }.coerceAtLeast(0.0)
        )

        val distinctLedgerEntries = ledgerEntries.distinctBy { it.id }
        val distinctPurchases = purchases.distinctBy { it.id }
        val distinctExpenses = expenses.distinctBy { it.id }
        val distinctSalaryPayments = salaryPayments.distinctBy { it.id }
        val distinctAdvances = employeeAdvances.distinctBy { it.id }
        val distinctMovements = movements.distinctBy { it.id }

        // Khata repayments collected in cash (only real CASH payments; exclude UPI/Bank/Cheque/Card,
        // online payment claims, digital sale deposits, and non-cash CREDIT_REDUCED adjustments)
        val khataCashEntries = distinctLedgerEntries
            .filter { entry ->
                !entry.isDeleted &&
                    entry.datetime in shiftStartMs..shiftEndMs &&
                    entry.amount > 0.005 &&
                    isCustomerCashPaymentEntry(
                        entry = entry,
                        salesById = salesById,
                        configuredPaymentModes = configuredPaymentModes,
                        behaviorHistory = behaviorHistory
                    )
            }
            .sortedByDescending { it.datetime }
        val khataCashCollected = BillDiscountCalculator.round2(
            khataCashEntries.sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val khataCashDrilldowns = khataCashEntries.map { entry ->
            GallaDrilldownItem(
                id = "khata_${entry.id}",
                category = GallaCategory.KHATA_CASH,
                title = entry.partyName.trim().ifBlank { "Customer Khata" },
                subtitle = entry.note.trim().ifBlank { "Cash repayment received" },
                timestampMillis = entry.datetime,
                amount = BillDiscountCalculator.round2(entry.amount),
                isPositiveCashImpact = true
            )
        }

        // Supplier payments in shift (Khata supplier ledger payments + unlinked purchases, deduplicated 1-to-1)
        // Separates Cash outflow (CASH_PURCHASES) and UPI/Bank info-only (UPI_PURCHASES).
        val purchasesById = distinctPurchases.associateBy { it.id }
        val allSupplierPaymentEntries = distinctLedgerEntries.filter { entry ->
            !entry.isDeleted &&
                entry.amount > 0.005 &&
                KhataUtils.isSupplierParty(entry) &&
                KhataUtils.isPaymentEntry(entry)
        }
        val purchaseIdsCoveredByLedger = mutableSetOf<String>()
        for (entry in allSupplierPaymentEntries) {
            val linkedPurchase = resolveLinkedPurchase(entry, distinctPurchases, purchasesById)
            if (linkedPurchase != null) {
                purchaseIdsCoveredByLedger.add(linkedPurchase.id)
            }
        }

        data class SupplierPaymentOutflowRecord(
            val ledgerId: String,
            val referenceId: String,
            val linkedPurchaseId: String,
            val partyName: String,
            val totalPaymentAmount: Double,
            val cashDrilldown: GallaDrilldownItem?,
            val upiDrilldown: GallaDrilldownItem?
        )

        val activeCashLedgerByRef = cashLedgerEntries
            .distinctBy { it.id }
            .filter { !it.isDeleted && it.amount > 0.005 && it.sourceRef.isNotBlank() }
            .groupBy { it.sourceRef.trim() }

        fun resolveDrawerOutflowFromCashLedger(vararg refs: String?): Double? {
            val matched = refs
                .mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
                .flatMap { ref -> activeCashLedgerByRef[ref].orEmpty() }
                .distinctBy { it.id }
            if (matched.isEmpty()) return null
            var drawerOut = 0.0
            var ownerAddedOffset = 0.0
            for (row in matched) {
                if (row.pocket.trim().equals("DRAWER", ignoreCase = true)) {
                    if (row.direction.trim().equals("OUT", ignoreCase = true)) {
                        drawerOut += row.amount
                    } else if (row.direction.trim().equals("IN", ignoreCase = true) &&
                        row.type.trim().equals("OWNER_ADDED_CASH", ignoreCase = true)
                    ) {
                        ownerAddedOffset += row.amount
                    }
                }
            }
            return BillDiscountCalculator.round2((drawerOut - ownerAddedOffset).coerceAtLeast(0.0))
        }

        val supplierOutflowRecords = mutableListOf<SupplierPaymentOutflowRecord>()
        for (entry in allSupplierPaymentEntries) {
            if (entry.datetime !in shiftStartMs..shiftEndMs) continue
            val linkedPurchase = resolveLinkedPurchase(entry, distinctPurchases, purchasesById)
            val splitCash = SupplierPaymentModeHelper.resolveSplitCashAmountOrNull(
                totalPaid = entry.amount,
                entry.note,
                linkedPurchase?.paidVia,
                linkedPurchase?.paymentMode
            )
            val ledgerDrawerCash = resolveDrawerOutflowFromCashLedger(
                entry.id,
                linkedPurchase?.id,
                entry.referenceId.takeIf { it.isNotBlank() }
            )
            val cashOutflowAmt: Double
            val nonCashOutflowAmt: Double
            if (splitCash != null) {
                val baseCash = BillDiscountCalculator.round2(splitCash.coerceIn(0.0, entry.amount))
                cashOutflowAmt = ledgerDrawerCash?.coerceAtMost(baseCash) ?: baseCash
                nonCashOutflowAmt = BillDiscountCalculator.round2((entry.amount - baseCash).coerceAtLeast(0.0))
            } else if (isSupplierLedgerPaymentCash(entry, linkedPurchase, configuredPaymentModes, behaviorHistory)) {
                cashOutflowAmt = ledgerDrawerCash?.coerceAtMost(BillDiscountCalculator.round2(entry.amount))
                    ?: BillDiscountCalculator.round2(entry.amount)
                nonCashOutflowAmt = 0.0
            } else {
                cashOutflowAmt = 0.0
                nonCashOutflowAmt = BillDiscountCalculator.round2(entry.amount)
            }

            val partyTitle = entry.partyName.trim()
                .ifBlank { linkedPurchase?.supplierName?.trim().orEmpty() }
                .ifBlank { "Supplier Payment" }

            val cashItem = if (cashOutflowAmt > 0.005) {
                val sub = if (splitCash != null) {
                    val cleanNote = entry.note.trim()
                    if (SupplierPaymentModeHelper.isSplitText(cleanNote)) {
                        cleanNote
                    } else {
                        "Split: Cash ₹${SupplierPaymentModeHelper.formatCompactRupees(cashOutflowAmt)} + UPI ₹${SupplierPaymentModeHelper.formatCompactRupees(nonCashOutflowAmt)}"
                    }
                } else {
                    entry.note.trim().ifBlank {
                        linkedPurchase?.notes?.trim()?.ifBlank { "Cash paid to supplier" } ?: "Payment made via CASH"
                    }
                }
                GallaDrilldownItem(
                    id = "sup_ledger_${entry.id}",
                    category = GallaCategory.CASH_PURCHASES,
                    title = partyTitle,
                    subtitle = sub,
                    timestampMillis = entry.datetime,
                    amount = cashOutflowAmt,
                    isPositiveCashImpact = false
                )
            } else null

            val upiItem = if (nonCashOutflowAmt > 0.005) {
                val modeBadge = extractLedgerPaymentMode(entry.note).ifBlank {
                    linkedPurchase?.paidVia?.ifBlank { linkedPurchase.paymentMode }.orEmpty()
                }.ifBlank { "UPI / Bank" }
                val sub = if (splitCash != null) {
                    "Split digital part • UPI ₹${SupplierPaymentModeHelper.formatCompactRupees(nonCashOutflowAmt)}"
                } else {
                    entry.note.trim().ifBlank { "Paid via $modeBadge (Not in Drawer)" }
                }
                GallaDrilldownItem(
                    id = "sup_upi_ledger_${entry.id}",
                    category = GallaCategory.UPI_PURCHASES,
                    title = partyTitle,
                    subtitle = sub,
                    timestampMillis = entry.datetime,
                    amount = nonCashOutflowAmt,
                    isPositiveCashImpact = false
                )
            } else null

            supplierOutflowRecords.add(
                SupplierPaymentOutflowRecord(
                    ledgerId = entry.id,
                    referenceId = entry.referenceId.trim(),
                    linkedPurchaseId = linkedPurchase?.id.orEmpty(),
                    partyName = partyTitle,
                    totalPaymentAmount = BillDiscountCalculator.round2(entry.amount),
                    cashDrilldown = cashItem,
                    upiDrilldown = upiItem
                )
            )
        }

        // Fallback for walk-in / legacy purchases without a linked supplier ledger payment entry
        for (purchase in distinctPurchases) {
            if (purchase.datetime !in shiftStartMs..shiftEndMs) continue
            if (purchase.amountPaid <= 0.005) continue
            if (purchase.id in purchaseIdsCoveredByLedger) continue
            val modeRaw = purchase.paidVia.ifBlank {
                purchase.paymentMode.takeUnless { it.equals("CREDIT", ignoreCase = true) }.orEmpty()
            }
            val splitCash = SupplierPaymentModeHelper.resolveSplitCashAmountOrNull(
                totalPaid = purchase.amountPaid,
                purchase.paidVia,
                purchase.paymentMode,
                purchase.notes
            )
            val ledgerDrawerCash = resolveDrawerOutflowFromCashLedger(purchase.id)
            val cashOutflowAmt: Double
            val nonCashOutflowAmt: Double
            if (splitCash != null) {
                val baseCash = BillDiscountCalculator.round2(splitCash.coerceIn(0.0, purchase.amountPaid))
                cashOutflowAmt = ledgerDrawerCash?.coerceAtMost(baseCash) ?: baseCash
                nonCashOutflowAmt = BillDiscountCalculator.round2((purchase.amountPaid - baseCash).coerceAtLeast(0.0))
            } else if (isResolvedModeCash(modeRaw, defaultIfBlank = true, configuredPaymentModes, behaviorHistory)) {
                cashOutflowAmt = ledgerDrawerCash?.coerceAtMost(BillDiscountCalculator.round2(purchase.amountPaid))
                    ?: BillDiscountCalculator.round2(purchase.amountPaid)
                nonCashOutflowAmt = 0.0
            } else {
                cashOutflowAmt = 0.0
                nonCashOutflowAmt = BillDiscountCalculator.round2(purchase.amountPaid)
            }

            val partyTitle = purchase.supplierName.trim().ifBlank { "Supplier Payment" }
            val cashItem = if (cashOutflowAmt > 0.005) {
                val sub = purchase.notes.trim().ifBlank {
                    if (splitCash != null) {
                        "Split: Cash ₹${SupplierPaymentModeHelper.formatCompactRupees(cashOutflowAmt)} + UPI ₹${SupplierPaymentModeHelper.formatCompactRupees(nonCashOutflowAmt)}"
                    } else {
                        "Cash paid (${purchase.paidVia.ifBlank { purchase.paymentMode.ifBlank { "CASH" } }})"
                    }
                }
                GallaDrilldownItem(
                    id = "purch_${purchase.id}",
                    category = GallaCategory.CASH_PURCHASES,
                    title = partyTitle,
                    subtitle = sub,
                    timestampMillis = purchase.datetime,
                    amount = cashOutflowAmt,
                    isPositiveCashImpact = false
                )
            } else null

            val upiItem = if (nonCashOutflowAmt > 0.005) {
                val sub = purchase.notes.trim().ifBlank {
                    if (splitCash != null) {
                        "Split digital part • UPI ₹${SupplierPaymentModeHelper.formatCompactRupees(nonCashOutflowAmt)}"
                    } else {
                        "Paid via ${modeRaw.ifBlank { "UPI / Bank" }} (Not in Drawer)"
                    }
                }
                GallaDrilldownItem(
                    id = "purch_upi_${purchase.id}",
                    category = GallaCategory.UPI_PURCHASES,
                    title = partyTitle,
                    subtitle = sub,
                    timestampMillis = purchase.datetime,
                    amount = nonCashOutflowAmt,
                    isPositiveCashImpact = false
                )
            } else null

            supplierOutflowRecords.add(
                SupplierPaymentOutflowRecord(
                    ledgerId = "",
                    referenceId = purchase.id,
                    linkedPurchaseId = purchase.id,
                    partyName = partyTitle,
                    totalPaymentAmount = BillDiscountCalculator.round2(purchase.amountPaid),
                    cashDrilldown = cashItem,
                    upiDrilldown = upiItem
                )
            )
        }

        val purchaseDrilldowns = supplierOutflowRecords
            .mapNotNull { it.cashDrilldown }
            .sortedByDescending { it.timestampMillis }
        val cashPurchasesTotal = BillDiscountCalculator.round2(
            purchaseDrilldowns.sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val upiPurchaseDrilldowns = supplierOutflowRecords
            .mapNotNull { it.upiDrilldown }
            .sortedByDescending { it.timestampMillis }
        val upiPurchasesTotal = BillDiscountCalculator.round2(
            upiPurchaseDrilldowns.sumOf { it.amount.coerceAtLeast(0.0) }
        )

        // Expenses paid out during shift:
        // - Exclude non-cash stock loss and auto stock-out accounting entries
        // - Deduplicate by ID against EmployeeSalaryPayment (sal_exp_*) & EmployeeAdvance (adv_exp_*)
        // - Deduplicate by ID / reference against supplier payments (both cash & non-cash)
        // - Treat blank/legacy paymentMode as CASH; UPI/Bank goes to UPI_EXPENSES (Not in Drawer)
        // - Manual cash Personal Use expenses route to PERSONAL_WITHDRAWAL so they aren't double-counted in Shop Expenses
        val salaryPaymentIds = distinctSalaryPayments.map { it.id }.toSet()
        val employeeAdvanceIds = distinctAdvances.map { it.id }.toSet()
        val expensesById = distinctExpenses.associateBy { it.id }

        val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val startDayStart = PnlCalculations.startOfTodayMillis(shiftStartMs)
        val startDayKey = dayKeyFmt.format(Date(shiftStartMs))
        val endDayKey = dayKeyFmt.format(Date(shiftEndMs))
        val startDayBeganAtMidnight = shiftStartMs <= startDayStart + 1000L

        val rawShiftExpensesWithTs = distinctExpenses.mapNotNull { exp ->
            if (ExpenseDateUtils.isStockLossExpense(exp) ||
                StockOutAccountingHelper.isAutoGeneratedStockOutExpense(exp) ||
                exp.amount <= 0.005
            ) {
                return@mapNotNull null
            }
            if (exp.id.startsWith("sal_exp_") && exp.id.removePrefix("sal_exp_") in salaryPaymentIds) {
                return@mapNotNull null
            }
            if (exp.id.startsWith("adv_exp_") && exp.id.removePrefix("adv_exp_") in employeeAdvanceIds) {
                return@mapNotNull null
            }
            val parsed = ExpenseDateUtils.parseExpenseDate(exp.date) ?: return@mapNotNull null
            val included = if (parsed.hasExplicitTime) {
                parsed.timestampMillis in shiftStartMs..shiftEndMs
            } else {
                val inDaySpan = parsed.dayKey >= startDayKey && parsed.dayKey <= endDayKey
                inDaySpan && (parsed.dayKey != startDayKey || startDayBeganAtMidnight)
            }
            if (!included) return@mapNotNull null
            exp to parsed.timestampMillis
        }.sortedByDescending { it.second }

        val unmatchedSupplierOutflows = supplierOutflowRecords.toMutableList()
        val dedupedExpensesWithTs = rawShiftExpensesWithTs.filter { (exp, _) ->
            val matchIdx = unmatchedSupplierOutflows.indexOfFirst { pay ->
                doesExpenseDuplicateSupplierPayment(
                    expense = exp,
                    ledgerId = pay.ledgerId,
                    referenceId = pay.referenceId,
                    linkedPurchaseId = pay.linkedPurchaseId,
                    partyName = pay.partyName,
                    paymentAmount = pay.cashDrilldown?.amount ?: pay.totalPaymentAmount
                ) || (
                    pay.totalPaymentAmount > 0.005 &&
                        doesExpenseDuplicateSupplierPayment(
                            expense = exp,
                            ledgerId = pay.ledgerId,
                            referenceId = pay.referenceId,
                            linkedPurchaseId = pay.linkedPurchaseId,
                            partyName = pay.partyName,
                            paymentAmount = pay.totalPaymentAmount
                        )
                    )
            }
            if (matchIdx >= 0) {
                unmatchedSupplierOutflows.removeAt(matchIdx)
                false
            } else {
                true
            }
        }

        val cashShopExpenses = mutableListOf<Pair<Expense, Long>>()
        val cashPersonalExpenses = mutableListOf<Pair<Expense, Long>>()
        val upiExpensesList = mutableListOf<Pair<Expense, Long>>()

        for ((exp, ts) in dedupedExpensesWithTs) {
            val isCash = isCashExpenseMode(exp.paymentMode)
            if (!isCash) {
                upiExpensesList.add(exp to ts)
            } else if (ExpenseDateUtils.isPersonalUseExpense(exp)) {
                cashPersonalExpenses.add(exp to ts)
            } else {
                cashShopExpenses.add(exp to ts)
            }
        }

        val cashExpensesTotal = BillDiscountCalculator.round2(
            cashShopExpenses.sumOf { it.first.amount.coerceAtLeast(0.0) }
        )
        val expenseDrilldowns = cashShopExpenses.map { (exp, ts) ->
            GallaDrilldownItem(
                id = "exp_${exp.id}",
                category = GallaCategory.CASH_EXPENSES,
                title = exp.category.trim().ifBlank { "Shop Expense" },
                subtitle = exp.note.trim().ifBlank { exp.date },
                timestampMillis = ts,
                amount = BillDiscountCalculator.round2(exp.amount),
                isPositiveCashImpact = false
            )
        }

        val upiExpenseDrilldowns = upiExpensesList.map { (exp, ts) ->
            val modeLabel = exp.paymentMode.trim().ifBlank { "UPI / Bank" }
            GallaDrilldownItem(
                id = "exp_upi_${exp.id}",
                category = GallaCategory.UPI_EXPENSES,
                title = exp.category.trim().ifBlank { "Shop Expense" },
                subtitle = "${exp.note.trim().ifBlank { exp.date }} • $modeLabel",
                timestampMillis = ts,
                amount = BillDiscountCalculator.round2(exp.amount),
                isPositiveCashImpact = false
            )
        }.toMutableList()

        // Staff cash salary payments & advances in shift
        val shiftCashSalaries = distinctSalaryPayments
            .filter { pay ->
                pay.paymentDate in shiftStartMs..shiftEndMs &&
                    pay.amount > 0.005 &&
                    isCashPaymentMode(pay.paymentMode)
            }
            .sortedByDescending { it.paymentDate }
        val shiftNonCashSalaries = distinctSalaryPayments
            .filter { pay ->
                pay.paymentDate in shiftStartMs..shiftEndMs &&
                    pay.amount > 0.005 &&
                    !isCashPaymentMode(pay.paymentMode)
            }
            .sortedByDescending { it.paymentDate }
        shiftNonCashSalaries.forEach { pay ->
            upiExpenseDrilldowns.add(
                GallaDrilldownItem(
                    id = "pay_upi_${pay.id}",
                    category = GallaCategory.UPI_EXPENSES,
                    title = pay.employeeName.trim().ifBlank { "Staff Salary" },
                    subtitle = "${pay.note.trim().ifBlank { "Salary" }} • ${pay.paymentMode}",
                    timestampMillis = pay.paymentDate,
                    amount = BillDiscountCalculator.round2(pay.amount),
                    isPositiveCashImpact = false
                )
            )
        }

        val shiftCashAdvances = distinctAdvances
            .filter { adv ->
                adv.date in shiftStartMs..shiftEndMs &&
                    adv.amount > 0.005 &&
                    !adv.status.equals("CANCELLED", ignoreCase = true) &&
                    expensesById["adv_exp_${adv.id}"]?.let { isCashExpenseMode(it.paymentMode) } != false
            }
            .sortedByDescending { it.date }
        val shiftNonCashAdvances = distinctAdvances
            .filter { adv ->
                adv.date in shiftStartMs..shiftEndMs &&
                    adv.amount > 0.005 &&
                    !adv.status.equals("CANCELLED", ignoreCase = true) &&
                    expensesById["adv_exp_${adv.id}"]?.let { isCashExpenseMode(it.paymentMode) } == false
            }
            .sortedByDescending { it.date }
        shiftNonCashAdvances.forEach { adv ->
            val modeLabel = expensesById["adv_exp_${adv.id}"]?.paymentMode?.trim().orEmpty().ifBlank { "UPI / Bank" }
            upiExpenseDrilldowns.add(
                GallaDrilldownItem(
                    id = "adv_upi_${adv.id}",
                    category = GallaCategory.UPI_EXPENSES,
                    title = adv.employeeName.trim().ifBlank { "Staff Advance" },
                    subtitle = "${adv.note.trim().ifBlank { "Advance" }} • $modeLabel",
                    timestampMillis = adv.date,
                    amount = BillDiscountCalculator.round2(adv.amount),
                    isPositiveCashImpact = false
                )
            )
        }

        val payrollDrilldowns = (
            shiftCashSalaries.map { pay ->
                GallaDrilldownItem(
                    id = "pay_${pay.id}",
                    category = GallaCategory.CASH_PAYROLL,
                    title = pay.employeeName.trim().ifBlank { "Staff Salary" },
                    subtitle = pay.note.trim().ifBlank { "Cash salary paid" },
                    timestampMillis = pay.paymentDate,
                    amount = BillDiscountCalculator.round2(pay.amount),
                    isPositiveCashImpact = false
                )
            } + shiftCashAdvances.map { adv ->
                GallaDrilldownItem(
                    id = "adv_${adv.id}",
                    category = GallaCategory.CASH_PAYROLL,
                    title = adv.employeeName.trim().ifBlank { "Staff Advance" },
                    subtitle = adv.note.trim().ifBlank { "Cash advance paid" },
                    timestampMillis = adv.date,
                    amount = BillDiscountCalculator.round2(adv.amount),
                    isPositiveCashImpact = false
                )
            }
            ).sortedByDescending { it.timestampMillis }
        val cashPayrollTotal = BillDiscountCalculator.round2(
            payrollDrilldowns.sumOf { it.amount.coerceAtLeast(0.0) }
        )

        val sortedUpiExpenseDrilldowns = upiExpenseDrilldowns.sortedByDescending { it.timestampMillis }
        val upiExpensesTotal = BillDiscountCalculator.round2(
            sortedUpiExpenseDrilldowns.sumOf { it.amount.coerceAtLeast(0.0) }
        )

        // Explicit mid-shift drawer movements (grouped strictly into the Cash In / Cash Out categories)
        val shiftMovements = distinctMovements
            .filter { !it.isDeleted && it.datetime in shiftStartMs..shiftEndMs }
            .sortedByDescending { it.datetime }

        val floatInDrilldowns = mutableListOf<GallaDrilldownItem>()
        val customerAdvanceDrilldowns = mutableListOf<GallaDrilldownItem>()
        val supplierRefundDrilldowns = mutableListOf<GallaDrilldownItem>()
        val udharGivenDrilldowns = mutableListOf<GallaDrilldownItem>()
        val manualCreditGoodsDrilldowns = mutableListOf<GallaDrilldownItem>()
        val advanceReturnedDrilldowns = mutableListOf<GallaDrilldownItem>()
        val personalWithdrawalDrilldowns = mutableListOf<GallaDrilldownItem>()
        val bankDepositDrilldowns = mutableListOf<GallaDrilldownItem>()
        val shop2CashOutDrilldowns = mutableListOf<GallaDrilldownItem>()

        cashPersonalExpenses.forEach { (exp, ts) ->
            personalWithdrawalDrilldowns.add(
                GallaDrilldownItem(
                    id = "exp_personal_${exp.id}",
                    category = GallaCategory.PERSONAL_WITHDRAWAL,
                    title = exp.note.trim().ifBlank { "Personal Use" },
                    subtitle = "Personal expense • ${exp.date}",
                    timestampMillis = ts,
                    amount = BillDiscountCalculator.round2(exp.amount),
                    isPositiveCashImpact = false
                )
            )
        }

        for (mv in shiftMovements) {
            if (mv.amount <= 0.005) continue
            val normType = mv.type.trim().uppercase(Locale.ROOT)
            val mvPocket = mv.pocket.trim().uppercase(Locale.ROOT).ifBlank { "DRAWER" }
            val mvTarget = mv.targetPocket.trim().uppercase(Locale.ROOT).ifBlank { "DRAWER" }
            val affectsDrawer = when (normType) {
                MOVEMENT_BANK_WITHDRAWAL -> mvTarget == "DRAWER"
                MOVEMENT_CASH_ADDED, MOVEMENT_FLOAT_IN -> mvPocket == "DRAWER"
                MOVEMENT_BANK_DEPOSIT, MOVEMENT_CASH_DROP -> mvPocket == "DRAWER"
                else -> mvPocket == "DRAWER"
            }
            if (!affectsDrawer) continue
            val amt = BillDiscountCalculator.round2(mv.amount)
            val custSuffix = mv.customerName.trim().takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
            val staffSuffix = mv.staffName.trim().takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
            when (normType) {
                MOVEMENT_FLOAT_IN, MOVEMENT_CASH_ADDED -> {
                    floatInDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_in_${mv.id}",
                            category = GallaCategory.FLOAT_IN,
                            title = mv.note.trim().ifBlank { "Cash Added" },
                            subtitle = "Owner Cash Added$staffSuffix",
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = true
                        )
                    )
                }
                MOVEMENT_SHOP2_CASH_IN -> {
                    floatInDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_shop2_${mv.id}",
                            category = GallaCategory.FLOAT_IN,
                            title = mv.note.trim().ifBlank { "Shop 2 Cash Payment" },
                            subtitle = "Shop 2 Cash In$staffSuffix",
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = true
                        )
                    )
                }
                MOVEMENT_BANK_WITHDRAWAL -> {
                    floatInDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_in_${mv.id}",
                            category = GallaCategory.FLOAT_IN,
                            title = mv.note.trim().ifBlank { "Bank Cash Withdrawal" },
                            subtitle = "Cash withdrawn from bank$staffSuffix",
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = true
                        )
                    )
                }
                MOVEMENT_CUSTOMER_ADVANCE -> {
                    customerAdvanceDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_adv_in_${mv.id}",
                            category = GallaCategory.CUSTOMER_ADVANCE,
                            title = mv.customerName.trim().ifBlank { mv.note.trim().ifBlank { "Customer Advance" } },
                            subtitle = mv.note.trim().ifBlank { "Cash advance/deposit received" },
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = true
                        )
                    )
                }
                MOVEMENT_SUPPLIER_REFUND -> {
                    supplierRefundDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_sup_ref_${mv.id}",
                            category = GallaCategory.SUPPLIER_REFUND,
                            title = mv.note.trim().ifBlank { "Supplier Cash Refund" },
                            subtitle = "Cash refund from supplier$staffSuffix",
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = true
                        )
                    )
                }
                MOVEMENT_CUSTOMER_REFUND -> {
                    cashRefundDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_cust_ref_${mv.id}",
                            category = GallaCategory.CASH_REFUNDS,
                            title = mv.customerName.trim().ifBlank { mv.note.trim().ifBlank { "Customer Cash Refund" } },
                            subtitle = mv.note.trim().ifBlank { "Cash refund paid" },
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = false
                        )
                    )
                }
                MOVEMENT_UDHAR_GIVEN -> {
                    udharGivenDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_udhar_${mv.id}",
                            category = GallaCategory.UDHAR_GIVEN,
                            title = mv.customerName.trim().ifBlank { mv.note.trim().ifBlank { "Cash Udhar Given" } },
                            subtitle = mv.note.trim().ifBlank { "Cash given as Khata udhar" },
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = false
                        )
                    )
                }
                MOVEMENT_CREDIT_GIVEN -> {
                    manualCreditGoodsDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_credit_goods_${mv.id}",
                            category = GallaCategory.MANUAL_CREDIT_GOODS,
                            title = mv.customerName.trim().ifBlank { mv.note.trim().ifBlank { "Manual Credit (Goods)" } },
                            subtitle = mv.note.trim().ifBlank { "Goods credit in Khata (Not cash out)" },
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = false
                        )
                    )
                }
                MOVEMENT_ADVANCE_RETURNED -> {
                    advanceReturnedDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_adv_ret_${mv.id}",
                            category = GallaCategory.ADVANCE_RETURNED,
                            title = mv.customerName.trim().ifBlank { mv.note.trim().ifBlank { "Advance Returned" } },
                            subtitle = mv.note.trim().ifBlank { "Customer advance returned in cash" },
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = false
                        )
                    )
                }
                MOVEMENT_PERSONAL_WITHDRAWAL, MOVEMENT_OWNER_DRAWING -> {
                    personalWithdrawalDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_personal_${mv.id}",
                            category = GallaCategory.PERSONAL_WITHDRAWAL,
                            title = mv.note.trim().ifBlank { "Personal / Home Withdrawal" },
                            subtitle = "Owner personal withdrawal$custSuffix$staffSuffix",
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = false
                        )
                    )
                }
                MOVEMENT_BANK_DEPOSIT, MOVEMENT_CASH_DROP -> {
                    bankDepositDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_bank_dep_${mv.id}",
                            category = GallaCategory.BANK_DEPOSIT,
                            title = mv.note.trim().ifBlank { "Bank Deposit / Safe Drop" },
                            subtitle = "Cash deposited to bank / safe$staffSuffix",
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = false
                        )
                    )
                }
                MOVEMENT_SHOP2_CASH_OUT -> {
                    shop2CashOutDrilldowns.add(
                        GallaDrilldownItem(
                            id = "mv_shop2_out_${mv.id}",
                            category = GallaCategory.SHOP2_CASH_OUT,
                            title = mv.customerName.trim().ifBlank { "Shop 2 Cash Given" },
                            subtitle = mv.note.trim().ifBlank { "Cash sent to Shop 2 from Drawer$staffSuffix" },
                            timestampMillis = mv.datetime,
                            amount = amt,
                            isPositiveCashImpact = false
                        )
                    )
                }
            }
        }

        val sortedCashRefundDrilldowns = cashRefundDrilldowns.sortedByDescending { it.timestampMillis }
        val totalCashRefundsCombined = BillDiscountCalculator.round2(
            cashRefundsTotal +
                shiftMovements
                    .filter {
                        it.type.trim().equals(MOVEMENT_CUSTOMER_REFUND, ignoreCase = true) &&
                            it.amount > 0.005 &&
                            it.pocket.trim().ifBlank { "DRAWER" }.equals("DRAWER", ignoreCase = true)
                    }
                    .sumOf { it.amount.coerceAtLeast(0.0) }
        )

        val cashAddedTotal = BillDiscountCalculator.round2(floatInDrilldowns.sumOf { it.amount })
        val customerAdvanceCashTotal = BillDiscountCalculator.round2(customerAdvanceDrilldowns.sumOf { it.amount })
        val supplierRefundCashTotal = BillDiscountCalculator.round2(supplierRefundDrilldowns.sumOf { it.amount })
        val udharGivenTotal = BillDiscountCalculator.round2(udharGivenDrilldowns.sumOf { it.amount })
        val manualCreditGoodsTotal = BillDiscountCalculator.round2(manualCreditGoodsDrilldowns.sumOf { it.amount })
        val advanceReturnedTotal = BillDiscountCalculator.round2(advanceReturnedDrilldowns.sumOf { it.amount })
        val personalWithdrawalTotal = BillDiscountCalculator.round2(
            personalWithdrawalDrilldowns.sortedByDescending { it.timestampMillis }.sumOf { it.amount }
        )
        val bankDepositTotal = BillDiscountCalculator.round2(bankDepositDrilldowns.sumOf { it.amount })
        val shop2CashOutTotal = BillDiscountCalculator.round2(shop2CashOutDrilldowns.sumOf { it.amount })
        // Keep cashDroppedTotal as derived sum of Personal Withdrawal + Bank Deposit for backward compat in Z-report/history
        val cashDroppedTotal = BillDiscountCalculator.round2(personalWithdrawalTotal + bankDepositTotal)

        val totalCashInComputed = BillDiscountCalculator.round2(
            cashSalesTotal +
                khataCashCollected +
                customerAdvanceCashTotal +
                cashAddedTotal +
                supplierRefundCashTotal
        )
        val totalCashOutComputed = BillDiscountCalculator.round2(
            cashPurchasesTotal +
                totalCashRefundsCombined +
                udharGivenTotal +
                advanceReturnedTotal +
                cashExpensesTotal +
                personalWithdrawalTotal +
                bankDepositTotal +
                cashPayrollTotal +
                shop2CashOutTotal
        )
        val expectedCash = BillDiscountCalculator.round2(
            openingFloat + totalCashInComputed - totalCashOutComputed
        )

        val categoryItemsMap: Map<GallaCategory, List<GallaDrilldownItem>> = mapOf(
            GallaCategory.CASH_SALES to cashSaleDrilldowns,
            GallaCategory.KHATA_CASH to khataCashDrilldowns,
            GallaCategory.CUSTOMER_ADVANCE to customerAdvanceDrilldowns,
            GallaCategory.FLOAT_IN to floatInDrilldowns,
            GallaCategory.SUPPLIER_REFUND to supplierRefundDrilldowns,
            GallaCategory.CASH_PURCHASES to purchaseDrilldowns,
            GallaCategory.CASH_REFUNDS to sortedCashRefundDrilldowns,
            GallaCategory.UDHAR_GIVEN to udharGivenDrilldowns,
            GallaCategory.ADVANCE_RETURNED to advanceReturnedDrilldowns,
            GallaCategory.CASH_EXPENSES to expenseDrilldowns,
            GallaCategory.PERSONAL_WITHDRAWAL to personalWithdrawalDrilldowns.sortedByDescending { it.timestampMillis },
            GallaCategory.BANK_DEPOSIT to bankDepositDrilldowns,
            GallaCategory.CASH_PAYROLL to payrollDrilldowns,
            GallaCategory.SHOP2_CASH_OUT to shop2CashOutDrilldowns,
            GallaCategory.UPI_SALES to upiSaleDrilldowns,
            GallaCategory.CREDIT_SALES to creditSaleDrilldowns,
            GallaCategory.MANUAL_CREDIT_GOODS to manualCreditGoodsDrilldowns,
            GallaCategory.UPI_PURCHASES to upiPurchaseDrilldowns,
            GallaCategory.UPI_EXPENSES to sortedUpiExpenseDrilldowns
        )

        return GallaLedgerSummary(
            shiftDate = shiftDate,
            shiftWindowStartMs = shiftStartMs,
            shiftWindowEndMs = shiftEndMs,
            openingFloat = openingFloat,
            cashSalesTotal = cashSalesTotal,
            upiSalesTotal = upiSalesTotal,
            creditSalesTotal = creditSalesTotal,
            khataCashCollected = khataCashCollected,
            cashRefundsTotal = totalCashRefundsCombined,
            cashExpensesTotal = cashExpensesTotal,
            cashPurchasesTotal = cashPurchasesTotal,
            cashPayrollTotal = cashPayrollTotal,
            cashAddedTotal = cashAddedTotal,
            cashDroppedTotal = cashDroppedTotal,
            expectedCash = expectedCash,
            billsCount = shiftSales.size,
            returnsCount = shiftReturns.size,
            movementsInShift = shiftMovements,
            todayClosingsCount = todayClosingsCount,
            latestClosingToday = latestClosingToday,
            categoryItems = categoryItemsMap,
            isContinuousFromPreviousClosing = isContinuousFromPreviousClosing,
            previousClosingTimeMs = previousClosingTimeMs,
            customerAdvanceCashTotal = customerAdvanceCashTotal,
            supplierRefundCashTotal = supplierRefundCashTotal,
            udharGivenTotal = udharGivenTotal,
            advanceReturnedTotal = advanceReturnedTotal,
            personalWithdrawalTotal = personalWithdrawalTotal,
            bankDepositTotal = bankDepositTotal,
            upiExpensesTotal = upiExpensesTotal,
            upiPurchasesTotal = upiPurchasesTotal,
            manualCreditGoodsTotal = manualCreditGoodsTotal,
            shop2CashOutTotal = shop2CashOutTotal
        )
    }

    private val BRACKET_MODE_REGEX = Regex("""^\[([^\]]{2,30})\]""")
    private val VIA_MODE_REGEX = Regex("""\bvia\s+([^,()\n]{2,35})""", RegexOption.IGNORE_CASE)
    private val TRAILING_PAREN_MODE_REGEX = Regex("""\(([^()]{2,40})\)\s*$""")
    private val CLAIM_PREFIX_REGEX = Regex("""^claim\s*#""", RegexOption.IGNORE_CASE)

    private fun isNonCashToken(norm: String): Boolean {
        return norm == "UPI" || norm == "BANK" || norm == "BANK TRANSFER" ||
            norm == "CHEQUE" || norm == "CHECK" || norm == "CARD" ||
            norm == "NEFT" || norm == "RTGS" || norm == "IMPS" ||
            norm == "ONLINE" || norm == "CREDIT" || norm == "KHATA" ||
            norm == "OTHER" || norm == "GPAY" || norm == "PHONEPE" ||
            norm == "PAYTM" || norm == "BHIM" || norm == "WALLET" ||
            norm.contains("UPI") || norm.contains("BANK") ||
            norm.contains("NEFT") || norm.contains("RTGS") ||
            norm.contains("IMPS") || norm.contains("CHEQUE")
    }

    private fun isCashPaymentMode(mode: String?): Boolean {
        val norm = mode?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (norm.isBlank() || norm == "CASH" || norm == "COD") return true
        if (isNonCashToken(norm)) return false
        return norm.contains("CASH")
    }

    private fun isCashExpenseMode(mode: String?): Boolean {
        val norm = mode?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (norm.isBlank() || norm == "CASH" || norm == "COD") return true
        return !isNonCashToken(norm)
    }

    private fun isResolvedModeCash(
        rawMode: String?,
        defaultIfBlank: Boolean,
        configuredPaymentModes: List<PaymentModeOption>,
        behaviorHistory: Map<String, String>
    ): Boolean {
        val trimmed = rawMode?.trim().orEmpty()
        if (trimmed.isBlank()) return defaultIfBlank
        val upper = trimmed.uppercase(Locale.ROOT)
        if (isNonCashToken(upper)) {
            return false
        }
        if (SupplierPaymentModeHelper.isSplitText(trimmed)) return false
        if (upper == "CASH" || upper == "COD") return true
        return PaymentModeRegistry.resolveBehavior(
            rawMode = trimmed,
            configuredModes = configuredPaymentModes,
            behaviorHistory = behaviorHistory
        ) == PaymentModeBehavior.CASH_LIKE
    }

    private fun extractLedgerPaymentMode(note: String): String {
        val trimmed = note.trim()
        if (trimmed.isBlank()) return ""

        SupplierPaymentModeHelper.extractSplitTagFromText(trimmed)?.let { return it }

        val bracketMatch = BRACKET_MODE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (!bracketMatch.isNullOrBlank()) {
            return bracketMatch
        }

        if (CLAIM_PREFIX_REGEX.containsMatchIn(trimmed)) {
            return PaymentModeRegistry.ID_UPI
        }

        val parenMatch = TRAILING_PAREN_MODE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (!parenMatch.isNullOrBlank() &&
            !parenMatch.equals("Bill Total", ignoreCase = true) &&
            !parenMatch.equals("Credit", ignoreCase = true) &&
            !parenMatch.equals("Due", ignoreCase = true) &&
            !parenMatch.startsWith("Purchase Invoice", ignoreCase = true)
        ) {
            val viaInsideParen = VIA_MODE_REGEX.find(parenMatch)?.groupValues?.getOrNull(1)?.trim()
            return viaInsideParen?.trimEnd('.', ';', ')')?.trim() ?: parenMatch
        }

        val viaMatch = VIA_MODE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (!viaMatch.isNullOrBlank()) {
            return viaMatch.trimEnd('.', ';', ')').trim()
        }

        val lower = trimmed.lowercase(Locale.ROOT)
        return when {
            "upi" in lower || "gpay" in lower || "phonepe" in lower || "paytm" in lower ||
                "bhim" in lower || "razorpay" in lower || "online payment" in lower -> PaymentModeRegistry.ID_UPI
            "bank" in lower || "neft" in lower || "rtgs" in lower || "imps" in lower -> "BANK TRANSFER"
            "cheque" in lower || "check" in lower -> "CHEQUE"
            "card" in lower -> "CARD"
            "cash" in lower -> PaymentModeRegistry.ID_CASH
            else -> ""
        }
    }

    private fun resolveLinkedPurchase(
        entry: LedgerEntry,
        purchases: List<Purchase>,
        purchasesById: Map<String, Purchase>
    ): Purchase? {
        val ref = entry.referenceId.trim()
        if (ref.startsWith("SUP_PAY_", ignoreCase = true)) return null
        if (entry.id.startsWith("purch_pay_")) {
            val pid = entry.id.removePrefix("purch_pay_")
            purchasesById[pid]?.let { return it }
        }
        if (ref.isNotBlank()) {
            purchasesById[ref]?.let { return it }
        }
        return SupplierKhataHelper.findLinkedPurchaseForEntry(entry, purchases)
    }

    private fun isSupplierLedgerPaymentCash(
        entry: LedgerEntry,
        linkedPurchase: Purchase?,
        configuredPaymentModes: List<PaymentModeOption>,
        behaviorHistory: Map<String, String>
    ): Boolean {
        val noteMode = extractLedgerPaymentMode(entry.note)
        if (noteMode.isNotBlank()) {
            return isResolvedModeCash(noteMode, defaultIfBlank = true, configuredPaymentModes, behaviorHistory)
        }
        if (linkedPurchase != null) {
            val purchaseMode = linkedPurchase.paidVia.ifBlank {
                linkedPurchase.paymentMode.takeUnless { it.equals("CREDIT", ignoreCase = true) }.orEmpty()
            }
            return isResolvedModeCash(purchaseMode, defaultIfBlank = true, configuredPaymentModes, behaviorHistory)
        }
        return true
    }

    private fun isCustomerCashPaymentEntry(
        entry: LedgerEntry,
        salesById: Map<String, Sale>,
        configuredPaymentModes: List<PaymentModeOption>,
        behaviorHistory: Map<String, String>
    ): Boolean {
        if (!KhataUtils.isCustomerParty(entry)) return false
        val normType = entry.type.trim().uppercase(Locale.ROOT)
        // Exclude non-cash manual credit adjustments (CREDIT_REDUCED) and returns/refunds
        if (normType != "PAYMENT_RECEIVED" && normType != "PAYMENT") return false

        val noteMode = extractLedgerPaymentMode(entry.note)
        val refSale = salesById[entry.referenceId]

        if (noteMode.isNotBlank()) {
            return isResolvedModeCash(noteMode, defaultIfBlank = false, configuredPaymentModes, behaviorHistory)
        }

        if (refSale != null) {
            val saleBehavior = PaymentModeRegistry.resolveBehavior(
                rawMode = refSale.paymentMode,
                configuredModes = configuredPaymentModes,
                behaviorHistory = behaviorHistory
            )
            return saleBehavior == PaymentModeBehavior.CASH_LIKE
        }

        return true
    }

    private fun doesExpenseDuplicateSupplierPayment(
        expense: Expense,
        ledgerId: String,
        referenceId: String,
        linkedPurchaseId: String,
        partyName: String,
        paymentAmount: Double
    ): Boolean {
        val expId = expense.id.trim()
        val expMoveId = expense.stockMovementId.trim()
        if (ledgerId.isNotBlank() && (
                expId == "sup_pay_$ledgerId" ||
                    expId == "sup_exp_$ledgerId" ||
                    expMoveId == ledgerId
                )
        ) {
            return true
        }
        if (referenceId.isNotBlank() && (
                expMoveId == referenceId ||
                    expense.note.contains(referenceId, ignoreCase = true)
                )
        ) {
            return true
        }
        if (linkedPurchaseId.isNotBlank() && (
                expId == "purch_exp_$linkedPurchaseId" ||
                    expMoveId == linkedPurchaseId
                )
        ) {
            return true
        }

        if (abs(expense.amount - paymentAmount) > 0.01) return false

        val catLower = expense.category.trim().lowercase(Locale.ROOT)
        val noteLower = expense.note.trim().lowercase(Locale.ROOT)
        val isSupplierCategory = "supplier" in catLower ||
            "mahajan" in catLower ||
            "মহাজন" in catLower ||
            "vendor" in catLower ||
            "সাপ্লায়ার" in catLower ||
            "purchase" in catLower ||
            "পারচেজ" in catLower
        if (isSupplierCategory) {
            return true
        }

        val isExplicitSupplierPaymentNote = "supplier payment" in noteLower ||
            "paid supplier" in noteLower ||
            "payment made" in noteLower ||
            "সাপ্লায়ার" in noteLower ||
            "মহাজন" in noteLower
        if (isExplicitSupplierPaymentNote) {
            return true
        }

        val cleanParty = partyName.trim()
        if (cleanParty.length >= 3 && expense.note.contains(cleanParty, ignoreCase = true)) {
            val paymentCue = "pay" in noteLower ||
                "paid" in noteLower ||
                "cash" in noteLower ||
                "due" in noteLower ||
                "bill" in noteLower ||
                "khata" in noteLower ||
                "নগদ" in noteLower ||
                "পেমেন্ট" in noteLower ||
                catLower == "other" ||
                catLower == "misc" ||
                catLower == "daily misc"
            if (paymentCue) return true
        }
        return false
    }

    fun buildBilingualZReportText(
        closing: CashRegisterClosing,
        isBn: Boolean,
        storeName: String = ""
    ): String {
        val shop = storeName.trim().ifBlank {
            if (isBn) BengaliReceiptTranslator.STORE_NAME_BN else BengaliReceiptTranslator.STORE_NAME_EN
        }
        fun fmt(amt: Double) = BengaliReceiptTranslator.formatCurrency(amt, isBn)
        fun fmtSigned(amt: Double) = BengaliReceiptTranslator.formatSignedCurrency(amt, isBn)
        val closedTime = BengaliReceiptTranslator.formatDateTime(closing.closedAt, isBn)
        val statusText = when (classifyVariance(closing.variance)) {
            GallaVarianceStatus.MATCHED -> if (isBn) "সঠিক মিলেছে" else "MATCHED"
            GallaVarianceStatus.EXCESS -> if (isBn) "বেশি আছে" else "EXCESS"
            GallaVarianceStatus.SHORTAGE -> if (isBn) "ঘাটতি আছে" else "SHORTAGE"
        }

        val sb = StringBuilder()
        sb.appendLine("*$shop*")
        sb.appendLine(if (isBn) "দৈনিক গাল্লা (ক্যাশ রেজিস্টার) Z-রিপোর্ট" else "Daily Galla (Cash Register) Z-Report")
        sb.appendLine("${if (isBn) "তারিখ:" else "Date:"} ${closing.shiftDate} ($closedTime)")
        if (closing.openedAt > 0L && closing.openedAt < closing.closedAt) {
            val openedTime = BengaliReceiptTranslator.formatDateTime(closing.openedAt, isBn)
            sb.appendLine("${if (isBn) "হিসাবের সময়:" else "Shift Window:"} $openedTime → $closedTime")
        }
        if (closing.closedByStaffName.isNotBlank()) {
            sb.appendLine("${if (isBn) "বন্ধ করেছেন:" else "Closed By:"} ${closing.closedByStaffName}")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("${if (isBn) "ওপেনিং ব্যালেন্স:" else "Opening Float:"} ${fmt(closing.openingFloat)}")
        sb.appendLine("${if (isBn) "(+) নগদ বিক্রি:" else "(+) Cash Sales:"} ${fmt(closing.cashSalesTotal)}")
        if (closing.khataCashCollected > 0.005) {
            sb.appendLine("${if (isBn) "(+) খাতা নগদ আদায়:" else "(+) Khata Cash Collected:"} ${fmt(closing.khataCashCollected)}")
        }
        if (closing.customerAdvanceCashTotal > 0.005) {
            sb.appendLine("${if (isBn) "(+) কাস্টমার অগ্রিম:" else "(+) Customer Advance Cash:"} ${fmt(closing.customerAdvanceCashTotal)}")
        }
        if (closing.cashAddedTotal > 0.005) {
            sb.appendLine("${if (isBn) "(+) ড্রয়ারে জমা:" else "(+) Cash Added / Bank Withdrawal:"} ${fmt(closing.cashAddedTotal)}")
        }
        if (closing.supplierRefundCashTotal > 0.005) {
            sb.appendLine("${if (isBn) "(+) সাপ্লায়ার রিফান্ড:" else "(+) Supplier Refund Cash:"} ${fmt(closing.supplierRefundCashTotal)}")
        }
        if (closing.cashPurchasesTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) সাপ্লায়ার পেমেন্ট:" else "(-) Supplier Cash Paid:"} ${fmt(closing.cashPurchasesTotal)}")
        }
        if (closing.cashRefundsTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) নগদ রিফান্ড:" else "(-) Customer Refunds:"} ${fmt(closing.cashRefundsTotal)}")
        }
        if (closing.udharGivenTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) নগদ ধার দেওয়া:" else "(-) Udhar Given:"} ${fmt(closing.udharGivenTotal)}")
        }
        if (closing.advanceReturnedTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) অগ্রিম ফেরত:" else "(-) Advance Returned:"} ${fmt(closing.advanceReturnedTotal)}")
        }
        if (closing.cashExpensesTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) নগদ খরচ:" else "(-) Shop Expenses (Cash):"} ${fmt(closing.cashExpensesTotal)}")
        }
        if (closing.personalWithdrawalTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) ব্যক্তিগত তোলা:" else "(-) Personal Withdrawal:"} ${fmt(closing.personalWithdrawalTotal)}")
        }
        if (closing.bankDepositTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) ব্যাংকে জমা:" else "(-) Bank Deposit:"} ${fmt(closing.bankDepositTotal)}")
        } else if (closing.personalWithdrawalTotal <= 0.005 && closing.cashDroppedTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) ড্রপ / মালিক উত্তোলন:" else "(-) Safe Drops / Drawings:"} ${fmt(closing.cashDroppedTotal)}")
        }
        if (closing.cashPayrollTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) কর্মী বেতন/অগ্রিম (নগদ):" else "(-) Staff Cash Paid:"} ${fmt(closing.cashPayrollTotal)}")
        }
        if (closing.shop2CashOutTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) দোকান ২ নগদ দেওয়া:" else "(-) Shop 2 Cash Given:"} ${fmt(closing.shop2CashOutTotal)}")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("*${if (isBn) "হিসাব অনুযায়ী নগদ:" else "Expected Cash:"} ${fmt(closing.expectedCash)}*")
        sb.appendLine("*${if (isBn) "গোনা নগদ টাকা:" else "Counted Cash:"} ${fmt(closing.countedCash)}*")
        val explainedLabel = explainedSummaryLabel(closing, isBn)
        if (explainedLabel != null) {
            sb.appendLine("*$explainedLabel*")
        } else {
            sb.appendLine("*${if (isBn) "পার্থক্য ($statusText):" else "Variance ($statusText):"} ${fmtSigned(closing.variance)}*")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("${if (isBn) "কালকের জন্য গাল্লায় রাখা:" else "Retained Float (Next Day):"} ${fmt(closing.retainedFloatForNextDay)}")
        if (closing.movedToReserveAmount > 0.005) {
            sb.appendLine("${if (isBn) "রিজার্ভে স্থানান্তর:" else "Moved to Reserve:"} ${fmt(closing.movedToReserveAmount)}")
        }
        sb.appendLine("${if (isBn) "হ্যান্ডওভার / মালিক:" else "Handed Over / Owner:"} ${fmt(closing.handedOverAmount)}")
        sb.appendLine("${if (isBn) "অন্যান্য মাধ্যম — UPI:" else "Not in Drawer — UPI Sales:"} ${fmt(closing.upiSalesTotal)} | ${if (isBn) "বাকি বিল:" else "Credit Bills:"} ${fmt(closing.creditSalesTotal)}")
        val creditGivenToday = creditGivenTodayForClosing(closing)
        sb.appendLine("${if (isBn) "আজ মোট বাকি দেওয়া (Credit Given Today):" else "Credit Given Today:"} ${fmt(creditGivenToday)}")
        if (closing.manualCreditGoodsTotal > 0.005) {
            sb.appendLine("  ${if (isBn) "• মাল বাকি (নগদ নয়):" else "• Manual Goods Credit:"} ${fmt(closing.manualCreditGoodsTotal)}")
        }
        if (closing.upiPurchasesTotal > 0.005 || closing.upiExpensesTotal > 0.005) {
            sb.appendLine("${if (isBn) "UPI/ব্যাংক পেমেন্ট — সাপ্লায়ার:" else "Digital Paid — Suppliers:"} ${fmt(closing.upiPurchasesTotal)} | ${if (isBn) "খরচ:" else "Expenses:"} ${fmt(closing.upiExpensesTotal)}")
        }
        if (closing.notes.isNotBlank()) {
            sb.appendLine("${if (isBn) "নোট:" else "Note:"} ${closing.notes}")
        }
        return sb.toString().trimEnd()
    }

    fun baseExpectedCash(closing: CashRegisterClosing): Double =
        BillDiscountCalculator.round2(
            closing.expectedCash - closing.explainedDifferenceAmount.coerceAtLeast(0.0)
        )

    fun effectiveVariance(closing: CashRegisterClosing): Double =
        BillDiscountCalculator.round2(closing.countedCash - closing.expectedCash)

    fun isExplainedDifference(closing: CashRegisterClosing): Boolean {
        if (closing.explainedDifferenceAmount <= 0.005) return false
        if (abs(effectiveVariance(closing)) > 0.50) return false
        return VarianceReason.fromKeyOrNull(closing.varianceReason)?.isExplainedAsCashIn == true
    }

    fun explainedSummaryLabel(closing: CashRegisterClosing, isBn: Boolean): String? {
        if (!isExplainedDifference(closing)) return null
        val reason = VarianceReason.fromKeyOrNull(closing.varianceReason) ?: return null
        val amtText = formatRupeesClean(closing.explainedDifferenceAmount)
        return if (isBn) {
            "সমন্বিত: ${reason.label(true)} ₹$amtText"
        } else {
            "Explained: ${reason.label(false)} ₹$amtText"
        }
    }

    private fun formatRupeesClean(amount: Double): String {
        val rounded = BillDiscountCalculator.round2(amount)
        val whole = rounded.toLong()
        return if (abs(rounded - whole.toDouble()) < 0.005) {
            whole.toString()
        } else {
            String.format(Locale.US, "%.2f", rounded)
        }
    }

    /**
     * Builds the authoritative Drawer Cash Ledger rows strictly for the **current active shift**.
     * Row 1 is always `"Opening (kept from last closing)"` (`OPENING_BALANCE`), followed by
     * today's / current-shift Drawer Cash In and Cash Out items so the signed sum equals
     * `summary.expectedCash` exactly. Closed-shift entries such as `CLOSING_TO_RESERVE` never appear.
     */
    fun buildCurrentShiftDrawerLedgerEntries(
        summary: GallaLedgerSummary,
        isBn: Boolean = false
    ): List<CashLedgerEntry> {
        val shiftId = "current_${summary.shiftWindowStartMs}"
        val openingEntry = CashLedgerEntry(
            id = "drawer_opening_${summary.shiftWindowStartMs}",
            pocket = CashPocket.DRAWER.key,
            direction = LedgerDirection.IN.key,
            amount = BillDiscountCalculator.round2(summary.openingFloat.coerceAtLeast(0.0)),
            type = "OPENING_BALANCE",
            note = if (isBn) {
                "ওপেনিং (শেষ ক্লোজিং থেকে রাখা)"
            } else {
                "Opening (kept from last closing)"
            },
            shiftId = shiftId,
            createdAt = summary.shiftWindowStartMs,
            createdByName = "",
            sourceRef = "opening",
            pendingBalanceDelta = 0.0,
            updatedAt = summary.shiftWindowStartMs,
            needsSync = false
        )

        val drawerInCategories = listOf(
            GallaCategory.CASH_SALES to "CASH_SALE",
            GallaCategory.KHATA_CASH to "KHATA_CASH",
            GallaCategory.CUSTOMER_ADVANCE to "CUSTOMER_ADVANCE",
            GallaCategory.FLOAT_IN to "CASH_ADDED",
            GallaCategory.SUPPLIER_REFUND to "SUPPLIER_REFUND"
        )
        val drawerOutCategories = listOf(
            GallaCategory.CASH_PURCHASES to "SUPPLIER_PAYMENT",
            GallaCategory.CASH_REFUNDS to "CUSTOMER_REFUND",
            GallaCategory.UDHAR_GIVEN to "UDHAR_GIVEN",
            GallaCategory.ADVANCE_RETURNED to "ADVANCE_RETURNED",
            GallaCategory.CASH_EXPENSES to "SHOP_EXPENSE",
            GallaCategory.PERSONAL_WITHDRAWAL to "PERSONAL_WITHDRAWAL",
            GallaCategory.BANK_DEPOSIT to "BANK_DEPOSIT",
            GallaCategory.CASH_PAYROLL to "STAFF_PAYROLL",
            GallaCategory.SHOP2_CASH_OUT to "SHOP2_CASH_OUT"
        )

        val shiftItems = mutableListOf<CashLedgerEntry>()
        var inSum = 0.0
        var outSum = 0.0

        for ((cat, typeLabel) in drawerInCategories) {
            for (item in summary.itemsFor(cat)) {
                if (item.amount <= 0.005) continue
                val amt = BillDiscountCalculator.round2(item.amount)
                inSum += amt
                val note = listOf(item.title.trim(), item.subtitle.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                shiftItems += CashLedgerEntry(
                    id = "drawer_shift_${cat.name}_${item.id}",
                    pocket = CashPocket.DRAWER.key,
                    direction = LedgerDirection.IN.key,
                    amount = amt,
                    type = typeLabel,
                    note = note,
                    shiftId = shiftId,
                    createdAt = item.timestampMillis,
                    createdByName = "",
                    sourceRef = item.id,
                    pendingBalanceDelta = 0.0,
                    updatedAt = item.timestampMillis,
                    needsSync = false
                )
            }
        }

        for ((cat, typeLabel) in drawerOutCategories) {
            for (item in summary.itemsFor(cat)) {
                if (item.amount <= 0.005) continue
                val amt = BillDiscountCalculator.round2(item.amount)
                outSum += amt
                val note = listOf(item.title.trim(), item.subtitle.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                shiftItems += CashLedgerEntry(
                    id = "drawer_shift_${cat.name}_${item.id}",
                    pocket = CashPocket.DRAWER.key,
                    direction = LedgerDirection.OUT.key,
                    amount = amt,
                    type = typeLabel,
                    note = note,
                    shiftId = shiftId,
                    createdAt = item.timestampMillis,
                    createdByName = "",
                    sourceRef = item.id,
                    pendingBalanceDelta = 0.0,
                    updatedAt = item.timestampMillis,
                    needsSync = false
                )
            }
        }

        val sortedMovements = shiftItems.sortedWith(compareBy<CashLedgerEntry> { it.createdAt }.thenBy { it.id })
        val computedNet = BillDiscountCalculator.round2(openingEntry.amount + inSum - outSum)
        val deltaDiff = BillDiscountCalculator.round2(summary.expectedCash - computedNet)
        val out = mutableListOf(openingEntry)
        out.addAll(sortedMovements)
        if (abs(deltaDiff) > 0.005) {
            out += CashLedgerEntry(
                id = "drawer_shift_round_${summary.shiftWindowStartMs}",
                pocket = CashPocket.DRAWER.key,
                direction = if (deltaDiff >= 0.0) LedgerDirection.IN.key else LedgerDirection.OUT.key,
                amount = BillDiscountCalculator.round2(abs(deltaDiff)),
                type = "ROUNDING_ADJUSTMENT",
                note = if (isBn) "রাউন্ডিং সমন্বয়" else "Rounding adjustment",
                shiftId = shiftId,
                createdAt = summary.shiftWindowEndMs,
                createdByName = "",
                sourceRef = "rounding",
                pendingBalanceDelta = 0.0,
                updatedAt = summary.shiftWindowEndMs,
                needsSync = false
            )
        }
        return out
    }

    fun filterClosingsHistory(
        closings: List<CashRegisterClosing>,
        query: String,
        filter: GallaHistoryDateFilter,
        nowMillis: Long = System.currentTimeMillis()
    ): List<CashRegisterClosing> {
        val todayStart = PnlCalculations.startOfTodayMillis(nowMillis)
        val monthStart = OwnerPayoutCalculator.startOfMonthMillis(nowMillis)
        val sevenDaysStart = todayStart - 6L * 86_400_000L
        val thirtyDaysStart = todayStart - 29L * 86_400_000L
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        val dateFmt = SimpleDateFormat("dd MMM yyyy", Locale.US)

        return closings
            .asSequence()
            .filter { !it.isDeleted }
            .distinctBy { it.id }
            .filter { closing ->
                when (filter) {
                    GallaHistoryDateFilter.ALL -> true
                    GallaHistoryDateFilter.TODAY -> closing.closedAt >= todayStart
                    GallaHistoryDateFilter.THIS_MONTH -> closing.closedAt >= monthStart
                    GallaHistoryDateFilter.LAST_7_DAYS -> closing.closedAt >= sevenDaysStart
                    GallaHistoryDateFilter.LAST_30_DAYS -> closing.closedAt >= thirtyDaysStart
                    GallaHistoryDateFilter.OWNER_PAYOUTS -> closing.handedOverAmount > 0.005
                    GallaHistoryDateFilter.VARIANCE_ONLY ->
                        classifyVariance(effectiveVariance(closing)) != GallaVarianceStatus.MATCHED
                }
            }
            .filter { closing ->
                if (cleanQuery.isBlank()) {
                    true
                } else {
                    val formattedDate = dateFmt.format(Date(closing.closedAt)).lowercase(Locale.ROOT)
                    closing.shiftDate.lowercase(Locale.ROOT).contains(cleanQuery) ||
                        formattedDate.contains(cleanQuery) ||
                        closing.closedByStaffName.lowercase(Locale.ROOT).contains(cleanQuery) ||
                        closing.deviceName.lowercase(Locale.ROOT).contains(cleanQuery) ||
                        closing.notes.lowercase(Locale.ROOT).contains(cleanQuery) ||
                        closing.countedCash.toLong().toString().contains(cleanQuery)
                }
            }
            .sortedByDescending { it.closedAt }
            .toList()
    }

    fun computeHistorySummaryTotals(closings: List<CashRegisterClosing>): GallaHistorySummaryTotals {
        val active = closings.filter { !it.isDeleted }.distinctBy { it.id }
        if (active.isEmpty()) {
            return GallaHistorySummaryTotals(
                count = 0,
                totalCounted = 0.0,
                totalHandedOver = 0.0,
                totalRetainedFloat = 0.0,
                netVariance = 0.0
            )
        }
        return GallaHistorySummaryTotals(
            count = active.size,
            totalCounted = BillDiscountCalculator.round2(active.sumOf { it.countedCash.coerceAtLeast(0.0) }),
            totalHandedOver = BillDiscountCalculator.round2(active.sumOf { it.handedOverAmount.coerceAtLeast(0.0) }),
            totalRetainedFloat = BillDiscountCalculator.round2(active.sumOf { it.retainedFloatForNextDay.coerceAtLeast(0.0) }),
            netVariance = BillDiscountCalculator.round2(active.sumOf { effectiveVariance(it) })
        )
    }

    fun recalculateEditedClosing(
        existing: CashRegisterClosing,
        newDenomCount: GallaDenominationCount,
        newRetainedFloatInput: Double,
        newNotes: String,
        updatedAtMillis: Long = System.currentTimeMillis(),
        newMoveToReserve: Double = existing.movedToReserveAmount,
        newHandToOwner: Double? = null,
        newVarianceReason: String = existing.varianceReason
    ): CashRegisterClosing {
        val newCountedCash = newDenomCount.totalCounted
        val resolvedReserve = BillDiscountCalculator.round2(newMoveToReserve.coerceAtLeast(0.0))
        val (resolvedRetained, resolvedHandedOver) = if (newHandToOwner != null) {
            BillDiscountCalculator.round2(newRetainedFloatInput.coerceAtLeast(0.0)) to
                BillDiscountCalculator.round2(newHandToOwner.coerceAtLeast(0.0))
        } else {
            val cappedKeep = BillDiscountCalculator.round2(
                newRetainedFloatInput.coerceIn(0.0, (newCountedCash - resolvedReserve).coerceAtLeast(0.0))
            )
            val autoOwner = BillDiscountCalculator.round2((newCountedCash - cappedKeep - resolvedReserve).coerceAtLeast(0.0))
            cappedKeep to autoOwner
        }

        val draft = existing.copy(
            countedCash = newCountedCash,
            retainedFloatForNextDay = resolvedRetained,
            movedToReserveAmount = resolvedReserve,
            handedOverAmount = resolvedHandedOver,
            varianceReason = newVarianceReason.trim(),
            denominationsJson = newDenomCount.toJson(),
            notes = newNotes.trim(),
            updatedAt = updatedAtMillis,
            needsSync = true
        )
        return CashPocketEngine.prepareClosingSubmission(
            closing = draft,
            activeShiftId = existing.shiftId,
            nowMs = updatedAtMillis
        ).closing
    }

    fun recalculateHistoricalClosing(
        existing: CashRegisterClosing,
        windowPreset: GallaRecalcWindowPreset,
        sales: List<Sale>,
        saleItems: List<SaleItem>,
        saleReturns: List<SaleReturn>,
        returnItems: List<ReturnItem>,
        products: List<Product>,
        ledgerEntries: List<LedgerEntry>,
        expenses: List<Expense>,
        purchases: List<Purchase>,
        salaryPayments: List<EmployeeSalaryPayment>,
        movements: List<CashDrawerMovement>,
        allClosings: List<CashRegisterClosing>,
        configuredPaymentModes: List<PaymentModeOption> = emptyList(),
        behaviorHistory: Map<String, String> = emptyMap(),
        customOpeningFloat: Double? = null,
        updatedAtMillis: Long = System.currentTimeMillis(),
        employeeAdvances: List<EmployeeAdvance> = emptyList(),
        cashLedgerEntries: List<CashLedgerEntry> = emptyList()
    ): CashRegisterClosing {
        val resolvedStartMs = resolveHistoricalWindowStart(
            targetClosing = existing,
            allClosings = allClosings,
            preset = windowPreset
        )
        val priorClosing = allClosings
            .filter { !it.isDeleted && it.id != existing.id && it.closedAt < existing.closedAt }
            .maxByOrNull { it.closedAt }
        val resolvedOpening = BillDiscountCalculator.round2(
            (customOpeningFloat
                ?: priorClosing?.retainedFloatForNextDay
                ?: existing.openingFloat).coerceAtLeast(0.0)
        )
        val closedDayStart = PnlCalculations.startOfTodayMillis(existing.closedAt)
        val resolvedShiftDateMs = if (
            hourOfDay(existing.closedAt) < FIRST_CLOSING_LATE_NIGHT_CUTOFF_HOUR &&
            resolvedStartMs < closedDayStart
        ) {
            startOfPreviousDayMillis(existing.closedAt)
        } else {
            existing.closedAt
        }
        val resolvedShiftDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(resolvedShiftDateMs))

        val recalculatedSummary = calculateWindowSummary(
            shiftDate = resolvedShiftDate,
            shiftStartMs = resolvedStartMs,
            shiftEndMs = existing.closedAt,
            openingFloat = resolvedOpening,
            sales = sales,
            saleItems = saleItems,
            saleReturns = saleReturns,
            returnItems = returnItems,
            products = products,
            ledgerEntries = ledgerEntries,
            expenses = expenses,
            purchases = purchases,
            salaryPayments = salaryPayments,
            movements = movements,
            configuredPaymentModes = configuredPaymentModes,
            behaviorHistory = behaviorHistory,
            employeeAdvances = employeeAdvances,
            cashLedgerEntries = cashLedgerEntries
        )
        val baseUpdated = existing.copy(
            shiftDate = resolvedShiftDate,
            openedAt = resolvedStartMs,
            openingFloat = recalculatedSummary.openingFloat,
            expectedCash = recalculatedSummary.expectedCash,
            variance = BillDiscountCalculator.round2(existing.countedCash - recalculatedSummary.expectedCash),
            cashSalesTotal = recalculatedSummary.cashSalesTotal,
            upiSalesTotal = recalculatedSummary.upiSalesTotal,
            creditSalesTotal = recalculatedSummary.creditSalesTotal,
            khataCashCollected = recalculatedSummary.khataCashCollected,
            cashRefundsTotal = recalculatedSummary.cashRefundsTotal,
            cashExpensesTotal = recalculatedSummary.cashExpensesTotal,
            cashPurchasesTotal = recalculatedSummary.cashPurchasesTotal,
            cashPayrollTotal = recalculatedSummary.cashPayrollTotal,
            cashAddedTotal = recalculatedSummary.cashAddedTotal,
            cashDroppedTotal = recalculatedSummary.cashDroppedTotal,
            customerAdvanceCashTotal = recalculatedSummary.customerAdvanceCashTotal,
            supplierRefundCashTotal = recalculatedSummary.supplierRefundCashTotal,
            udharGivenTotal = recalculatedSummary.udharGivenTotal,
            advanceReturnedTotal = recalculatedSummary.advanceReturnedTotal,
            personalWithdrawalTotal = recalculatedSummary.personalWithdrawalTotal,
            bankDepositTotal = recalculatedSummary.bankDepositTotal,
            upiExpensesTotal = recalculatedSummary.upiExpensesTotal,
            upiPurchasesTotal = recalculatedSummary.upiPurchasesTotal,
            manualCreditGoodsTotal = recalculatedSummary.manualCreditGoodsTotal,
            shop2CashOutTotal = recalculatedSummary.shop2CashOutTotal,
            explainedDifferenceAmount = 0.0,
            updatedAt = updatedAtMillis,
            needsSync = true
        )
        // Preserve already-explained reclassification if this closing was explicitly explained,
        // without auto-converting old legacy closings that had explainedDifferenceAmount == 0.
        return if (existing.explainedDifferenceAmount > 0.005) {
            CashPocketEngine.prepareClosingSubmission(
                closing = baseUpdated,
                activeShiftId = existing.shiftId,
                nowMs = updatedAtMillis
            ).closing
        } else {
            baseUpdated
        }
    }

    /**
     * Read-only scan that finds existing manual customer credit [LedgerEntry] items that do not have
     * a corresponding active [CashDrawerMovement] in Galla yet. Modifies NOTHING.
     */
    fun findMissingCustomerCreditsForGalla(
        customers: List<Customer>,
        ledgerEntries: List<LedgerEntry>,
        movements: List<CashDrawerMovement>,
        sales: List<Sale> = emptyList()
    ): List<MissingGallaCreditCandidate> {
        val customersById = customers.associateBy { it.id }
        val saleIds = sales.map { it.id }.toSet()
        val activeMovements = movements.filter { !it.isDeleted }
        val movementById = activeMovements.associateBy { it.id }
        val movementByLinkedLedgerId = activeMovements
            .mapNotNull { mv -> mv.linkedLedgerId.trim().takeIf { it.isNotBlank() }?.let { it to mv } }
            .toMap()

        return ledgerEntries
            .asSequence()
            .distinctBy { it.id }
            .filter { entry ->
                if (entry.isDeleted || entry.amount <= 0.005 || entry.partyId.isBlank()) return@filter false
                if (!KhataUtils.isCustomerParty(entry)) return@filter false
                val normType = entry.type.trim().uppercase(Locale.ROOT)
                val refTrim = entry.referenceId.trim()
                if (refTrim.startsWith("SALE", ignoreCase = true) ||
                    refTrim.startsWith("OPENING", ignoreCase = true) ||
                    (refTrim.isNotBlank() && refTrim in saleIds)
                ) {
                    return@filter false
                }
                val isManualCreditEntry = normType == "CREDIT_GIVEN" || normType == "DEBIT"
                if (!isManualCreditEntry) return@filter false
                val srcUpper = entry.cashSource.trim().uppercase(Locale.ROOT)
                if (srcUpper == CustomerCreditCashSource.RESERVE.key ||
                    srcUpper == CustomerCreditCashSource.NONE.key
                ) {
                    return@filter false
                }

                val alreadyInGalla = movementById.containsKey(entry.id) ||
                    movementByLinkedLedgerId.containsKey(entry.id) ||
                    (refTrim.startsWith("GALLA_MV_") && movementById.containsKey(refTrim.removePrefix("GALLA_MV_"))) ||
                    (refTrim.isNotBlank() && movementById.containsKey(refTrim))
                !alreadyInGalla
            }
            .map { entry ->
                val resolvedName = entry.partyName.trim().ifBlank {
                    customersById[entry.partyId]?.name?.trim().orEmpty()
                }.ifBlank { "Customer" }
                MissingGallaCreditCandidate(
                    ledgerEntryId = entry.id,
                    customerId = entry.partyId,
                    customerName = resolvedName,
                    amount = BillDiscountCalculator.round2(entry.amount),
                    datetimeMs = entry.datetime,
                    note = entry.note.trim(),
                    entryType = entry.type.trim().uppercase(Locale.ROOT)
                )
            }
            .sortedByDescending { it.datetimeMs }
            .toList()
    }

    /**
     * Strictly read-only scan for old supplier refund entries that are NOT yet atomically linked:
     * 1) Active `CashDrawerMovement` rows with `type == "SUPPLIER_REFUND"` missing a linked `LedgerEntry`.
     * 2) Active supplier `LedgerEntry` rows mentioning "refund" (or typed `SUPPLIER_REFUND`) missing
     *    a linked `CashLedgerEntry`.
     * Modifies NOTHING.
     */
    fun findOldSupplierRefundCandidates(
        ledgerEntries: List<LedgerEntry>,
        movements: List<CashDrawerMovement>,
        cashLedgerEntries: List<CashLedgerEntry>,
        suppliers: List<Supplier> = emptyList(),
        reviewedCandidateIds: Set<String> = emptySet()
    ): List<OldSupplierRefundCandidate> {
        val cleanReviewedIds = reviewedCandidateIds
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val activeLedgerById = ledgerEntries
            .filter { !it.isDeleted && it.id.isNotBlank() }
            .associateBy { it.id }
        val linkedOldMovementIds = ledgerEntries
            .asSequence()
            .filter {
                !it.isDeleted &&
                    (it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank()) &&
                    it.partyId.isNotBlank() &&
                    it.referenceId.trim().startsWith("SUP_REF_LINKED_", ignoreCase = true)
            }
            .map { it.referenceId.trim().substring(15).trim() } // after "SUP_REF_LINKED_"
            .filter { it.isNotEmpty() }
            .toSet()
        val suppliersById = suppliers.associateBy { it.id }
        val activeCashSourceRefs = cashLedgerEntries
            .asSequence()
            .filter { !it.isDeleted && it.amount > 0.005 && it.sourceRef.isNotBlank() }
            .map { it.sourceRef.trim() }
            .toSet()
        val activeMovementLinkedIds = movements
            .asSequence()
            .filter { !it.isDeleted }
            .flatMap { mv ->
                sequenceOf(mv.id.trim(), mv.linkedLedgerId.trim(), mv.sourceRef.trim())
            }
            .filter { it.isNotBlank() }
            .toSet()

        val results = mutableListOf<OldSupplierRefundCandidate>()

        // 1) Old unlinked Galla SUPPLIER_REFUND movements
        for (mv in movements.distinctBy { it.id }) {
            if (mv.isDeleted || mv.amount <= 0.005) continue
            if (!mv.type.trim().equals(MOVEMENT_SUPPLIER_REFUND, ignoreCase = true)) continue
            val candidateId = "mv_${mv.id}"
            if (candidateId in cleanReviewedIds || mv.id.trim() in cleanReviewedIds) continue
            val linkedId = mv.linkedLedgerId.trim().ifBlank { mv.id.trim() }
            val hasLinkedSupplierLedger = activeLedgerById[linkedId]?.let {
                it.partyType.equals("SUPPLIER", ignoreCase = true) && it.partyId.isNotBlank()
            } == true || activeLedgerById[mv.id.trim()]?.let {
                it.partyType.equals("SUPPLIER", ignoreCase = true) && it.partyId.isNotBlank()
            } == true || mv.id.trim() in linkedOldMovementIds
            if (hasLinkedSupplierLedger) continue

            val pocket = mv.pocket.trim().uppercase(Locale.ROOT).ifBlank { "DRAWER" }
            results += OldSupplierRefundCandidate(
                id = candidateId,
                source = OldRefundSource.GALLA_MOVEMENT,
                amount = BillDiscountCalculator.round2(mv.amount),
                datetimeMs = mv.datetime,
                title = mv.note.trim().ifBlank { "Supplier Refund (Galla)" },
                note = mv.note.trim(),
                pocketOrMode = pocket,
                reasonEn = "No supplier Khata link",
                reasonBn = "সাপ্লায়ার খাতায় যুক্ত নেই",
                rawId = mv.id
            )
        }

        // 2) Old supplier Khata entries mentioning "refund" (or SUPPLIER_REFUND) without cash_ledger link
        for (entry in ledgerEntries.distinctBy { it.id }) {
            if (entry.isDeleted || entry.amount <= 0.005) continue
            val isSupplier = entry.partyType.equals("SUPPLIER", ignoreCase = true) || entry.partyType.isBlank()
            if (!isSupplier) continue
            val candidateId = "led_${entry.id}"
            if (candidateId in cleanReviewedIds || entry.id.trim() in cleanReviewedIds) continue
            val isRefundType = entry.type.trim().equals("SUPPLIER_REFUND", ignoreCase = true)
            val mentionsRefund = entry.note.contains("refund", ignoreCase = true) ||
                entry.note.contains("রিফান্ড", ignoreCase = true)
            if (!isRefundType && !mentionsRefund) continue

            val refTrim = entry.referenceId.trim()
            val hasCashLedger = entry.id in activeCashSourceRefs ||
                (refTrim.isNotBlank() && refTrim in activeCashSourceRefs)
            val hasDrawerMovement = entry.id in activeMovementLinkedIds &&
                entry.cashSource.equals(CashPocket.DRAWER.key, ignoreCase = true)
            val linkedMvId = if (refTrim.startsWith("SUP_REF_LINKED_", ignoreCase = true)) {
                refTrim.substring(15).trim()
            } else {
                ""
            }
            val isBalanceOnlyLinkedOld = linkedMvId.isNotEmpty() &&
                (entry.id in activeMovementLinkedIds || linkedMvId in activeMovementLinkedIds)
            if (hasCashLedger || hasDrawerMovement || isBalanceOnlyLinkedOld) continue

            val supName = entry.partyName.trim().ifBlank {
                suppliersById[entry.partyId]?.name?.trim().orEmpty()
            }.ifBlank { "Supplier" }
            val modeLabel = entry.cashSource.trim().uppercase(Locale.ROOT).ifBlank { "UNKNOWN" }
            results += OldSupplierRefundCandidate(
                id = candidateId,
                source = OldRefundSource.SUPPLIER_KHATA,
                amount = BillDiscountCalculator.round2(entry.amount),
                datetimeMs = entry.datetime,
                title = supName,
                note = entry.note.trim().ifBlank { entry.type },
                pocketOrMode = modeLabel,
                reasonEn = "No money ledger link",
                reasonBn = "টাকার লেজারে যুক্ত নেই",
                rawId = entry.id
            )
        }

        return results.sortedByDescending { it.datetimeMs }
    }

    /**
     * Read-only detector for saved supplier refund records whose Khata entry type, supplier balance,
     * or money pocket link is inconsistent (for example, saved as PAYMENT_MADE instead of SUPPLIER_REFUND,
     * or leaving stored supplier balance stale like Advance ₹8230 instead of ₹7990).
     * Modifies NOTHING.
     */
    fun findBrokenSupplierRefundCandidates(
        suppliers: List<Supplier>,
        ledgerEntries: List<LedgerEntry>,
        movements: List<CashDrawerMovement>,
        cashLedgerEntries: List<CashLedgerEntry>
    ): List<BrokenSupplierRefundCandidate> {
        val activeLedger = ledgerEntries.filter { !it.isDeleted && it.id.isNotBlank() }
        val activeRefundMovementsByLink = HashMap<String, CashDrawerMovement>()
        for (mv in movements) {
            if (mv.isDeleted || !mv.type.trim().equals(MOVEMENT_SUPPLIER_REFUND, ignoreCase = true)) continue
            if (mv.id.isNotBlank()) activeRefundMovementsByLink[mv.id.trim()] = mv
            if (mv.linkedLedgerId.isNotBlank()) activeRefundMovementsByLink[mv.linkedLedgerId.trim()] = mv
            if (mv.sourceRef.isNotBlank()) activeRefundMovementsByLink[mv.sourceRef.trim()] = mv
        }
        val activeRefundCashBySourceRef = HashMap<String, CashLedgerEntry>()
        val anyActiveCashBySourceRef = HashMap<String, CashLedgerEntry>()
        for (cl in cashLedgerEntries) {
            if (cl.isDeleted || cl.amount <= 0.005 || cl.sourceRef.isBlank()) continue
            val src = cl.sourceRef.trim()
            anyActiveCashBySourceRef[src] = cl
            if (cl.type.trim().equals(MOVEMENT_SUPPLIER_REFUND, ignoreCase = true)) {
                activeRefundCashBySourceRef[src] = cl
            }
        }

        fun normalizePocket(raw: String, noteLower: String): String {
            val clean = raw.trim().uppercase(Locale.ROOT)
            if (clean in setOf("DRAWER", "RESERVE", "BANK")) return clean
            return when {
                "upi" in noteLower || "bank" in noteLower || "gpay" in noteLower || "phonepe" in noteLower -> "BANK"
                "reserve" in noteLower || "রিজার্ভ" in noteLower -> "RESERVE"
                "drawer" in noteLower || "ড্রয়ার" in noteLower || "cash" in noteLower -> "DRAWER"
                else -> ""
            }
        }

        fun isRefundLedgerCandidate(entry: LedgerEntry): Boolean {
            if (entry.type.trim().equals("SUPPLIER_REFUND", ignoreCase = true)) return true
            if (entry.referenceId.trim().startsWith("SUP_REF_", ignoreCase = true)) return true
            if (entry.id in activeRefundMovementsByLink || entry.id in activeRefundCashBySourceRef) return true
            val upperType = entry.type.trim().uppercase(Locale.ROOT)
            val isPaymentType = upperType in setOf("PAYMENT_MADE", "PAYMENT", "PURCHASE_EXTRA_PAID")
            val isNotPurchaseRow = !entry.id.startsWith("purch_") &&
                (entry.referenceId.isBlank() || entry.referenceId.trim().startsWith("SUP_PAY_", ignoreCase = true))
            val mentionsRefund = entry.note.contains("refund", ignoreCase = true) ||
                entry.note.contains("রিফান্ড", ignoreCase = true)
            return isPaymentType && isNotPurchaseRow && mentionsRefund
        }

        val results = mutableListOf<BrokenSupplierRefundCandidate>()

        for (supplier in suppliers) {
            if (supplier.id.isBlank()) continue
            val matchedEntries = activeLedger.filter {
                SupplierKhataHelper.matchesSupplierLedgerEntry(supplier, it)
            }
            val refundEntries = matchedEntries.filter { isRefundLedgerCandidate(it) }
            if (refundEntries.isEmpty()) continue

            val typeFixIds = mutableSetOf<String>()
            val moneyMissingIds = mutableSetOf<String>()
            var resolvedPocketForPrimary = ""
            var primaryEntry: LedgerEntry = refundEntries.maxByOrNull { it.datetime } ?: refundEntries.first()

            for (entry in refundEntries) {
                val isSupRefundType = entry.type.trim().equals("SUPPLIER_REFUND", ignoreCase = true)
                val needsTypeFix = !isSupRefundType

                val linkedMv = activeRefundMovementsByLink[entry.id]
                val linkedCl = activeRefundCashBySourceRef[entry.id] ?: anyActiveCashBySourceRef[entry.id]
                val pocket = normalizePocket(
                    entry.cashSource.ifBlank { linkedMv?.pocket.orEmpty() }.ifBlank { linkedCl?.pocket.orEmpty() },
                    entry.note.lowercase(Locale.US)
                )
                val isBalanceOnlyLinked = entry.referenceId.trim().startsWith("SUP_REF_LINKED_", ignoreCase = true)
                val hasMoneyLeg = when {
                    isBalanceOnlyLinked -> linkedMv != null || linkedCl != null
                    pocket == "DRAWER" -> linkedMv != null
                    pocket == "RESERVE" || pocket == "BANK" -> linkedCl != null
                    else -> linkedMv != null || linkedCl != null
                }
                val needsMoneyFix = !isBalanceOnlyLinked && !hasMoneyLeg

                if (needsTypeFix) typeFixIds += entry.id
                if (needsMoneyFix) moneyMissingIds += entry.id
                if (entry.id == primaryEntry.id || needsTypeFix) {
                    if (needsTypeFix) primaryEntry = entry
                    resolvedPocketForPrimary = pocket
                }
            }

            if (resolvedPocketForPrimary.isBlank()) {
                val linkedMv = activeRefundMovementsByLink[primaryEntry.id]
                val linkedCl = activeRefundCashBySourceRef[primaryEntry.id] ?: anyActiveCashBySourceRef[primaryEntry.id]
                resolvedPocketForPrimary = normalizePocket(
                    primaryEntry.cashSource.ifBlank { linkedMv?.pocket.orEmpty() }.ifBlank { linkedCl?.pocket.orEmpty() },
                    primaryEntry.note.lowercase(Locale.US)
                )
            }

            val simulatedCorrected = matchedEntries.map { entry ->
                if (entry.id in typeFixIds) entry.copy(type = "SUPPLIER_REFUND") else entry
            }
            val currentLiveBalance = com.example.utils.LedgerCalculator.calculateSupplierBalanceForEntries(matchedEntries)
            val storedBalance = com.example.utils.LedgerCalculator.roundMoney(supplier.balance)
            val correctedBalance = com.example.utils.LedgerCalculator.calculateSupplierBalanceForEntries(simulatedCorrected)

            val balanceMismatch = abs(currentLiveBalance - correctedBalance) > 0.005 ||
                abs(storedBalance - correctedBalance) > 0.005
            val needsTypeFix = typeFixIds.isNotEmpty()
            val needsMoneyLegFix = moneyMissingIds.isNotEmpty()

            if (!needsTypeFix && !needsMoneyLegFix && !balanceMismatch) continue

            val displayedCurrentBalance = if (abs(currentLiveBalance - correctedBalance) > 0.005) {
                currentLiveBalance
            } else {
                storedBalance
            }
            val issues = linkedSetOf<BrokenRefundIssueKind>()
            if (needsTypeFix) issues += BrokenRefundIssueKind.WRONG_SIGN_OR_TYPE
            if (balanceMismatch) issues += BrokenRefundIssueKind.STALE_SUPPLIER_BALANCE
            if (needsMoneyLegFix) issues += BrokenRefundIssueKind.MISSING_MONEY_LEG

            val canCreateMoneyLeg = needsMoneyLegFix && resolvedPocketForPrimary in setOf("DRAWER", "RESERVE", "BANK")
            val isExplicitSupRef = primaryEntry.referenceId.trim().startsWith("SUP_REF_", ignoreCase = true) &&
                !primaryEntry.referenceId.trim().startsWith("SUP_REF_LINKED_", ignoreCase = true)

            results += BrokenSupplierRefundCandidate(
                supplierId = supplier.id,
                supplierName = supplier.name.trim().ifBlank { primaryEntry.partyName.trim().ifBlank { "Supplier" } },
                refundEntryIds = refundEntries.map { it.id },
                primaryEntryId = primaryEntry.id,
                refundAmount = BillDiscountCalculator.round2(primaryEntry.amount),
                datetimeMs = primaryEntry.datetime,
                note = primaryEntry.note.trim().ifBlank { primaryEntry.type },
                currentType = primaryEntry.type.trim().ifBlank { "PAYMENT_MADE" },
                resolvedPocket = resolvedPocketForPrimary,
                currentBalance = displayedCurrentBalance,
                correctedBalance = correctedBalance,
                issueKinds = issues,
                needsTypeFix = needsTypeFix,
                needsMoneyLegFix = needsMoneyLegFix,
                canCreateMoneyLeg = canCreateMoneyLeg,
                defaultFixMoneyLeg = canCreateMoneyLeg && isExplicitSupRef
            )
        }

        return results.sortedByDescending { it.datetimeMs }
    }
}
