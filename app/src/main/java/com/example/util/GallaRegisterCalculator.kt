package com.example.util

import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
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
import java.text.SimpleDateFormat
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
    FLOAT_IN,
    CASH_REFUNDS,
    CASH_EXPENSES,
    CASH_PURCHASES,
    CASH_PAYROLL,
    CASH_DROPS,
    UPI_SALES,
    CREDIT_SALES
}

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
    val categoryItems: Map<GallaCategory, List<GallaDrilldownItem>> = emptyMap()
) {
    fun itemsFor(category: GallaCategory): List<GallaDrilldownItem> =
        categoryItems[category].orEmpty()
}

enum class GallaHistoryDateFilter {
    ALL,
    LAST_7_DAYS,
    LAST_30_DAYS,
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

    const val MOVEMENT_FLOAT_IN = "FLOAT_IN"
    const val MOVEMENT_CASH_DROP = "CASH_DROP"
    const val MOVEMENT_OWNER_DRAWING = "OWNER_DRAWING"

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
        nowMillis: Long = System.currentTimeMillis()
    ): GallaLedgerSummary {
        val todayStart = PnlCalculations.startOfTodayMillis(nowMillis)
        val shiftDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))

        val activeClosings = closings.filter { !it.isDeleted }.sortedByDescending { it.closedAt }
        val todayClosings = activeClosings.filter { it.closedAt >= todayStart }
        val latestToday = todayClosings.firstOrNull()
        val previousClosingBeforeToday = activeClosings.firstOrNull { it.closedAt < todayStart }

        val shiftStartMs = latestToday?.let { it.closedAt + 1L } ?: todayStart
        val shiftEndMs = nowMillis.coerceAtLeast(shiftStartMs)

        val openingFloat = BillDiscountCalculator.round2(
            (customOpeningFloat
                ?: latestToday?.retainedFloatForNextDay
                ?: previousClosingBeforeToday?.retainedFloatForNextDay
                ?: fallbackRetainedFloat).coerceAtLeast(0.0)
        )

        val allCompletedSales = sales.filter {
            !it.isDeleted && !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true)
        }
        val salesById = allCompletedSales.associateBy { it.id }
        val shiftSales = allCompletedSales
            .filter { it.datetime in shiftStartMs..shiftEndMs }
            .sortedByDescending { it.datetime }
        val shiftReturns = saleReturns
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
        // net cash refunds out appear separately in cashRefundsTotal.
        val cashExtraFromExchange = returnAdj.cashAdjustment.coerceAtLeast(0.0)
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
            (-returnAdj.cashAdjustment).coerceAtLeast(0.0)
        )

        // Khata repayments collected in cash (only real CASH payments; exclude UPI/Bank/Cheque/Card,
        // online payment claims, digital sale deposits, and non-cash CREDIT_REDUCED adjustments)
        val khataCashEntries = ledgerEntries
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

        // Supplier cash payments in shift (Khata supplier ledger CASH payments + unlinked cash purchases, deduplicated 1-to-1)
        val purchasesById = purchases.associateBy { it.id }
        val allSupplierPaymentEntries = ledgerEntries.filter { entry ->
            !entry.isDeleted &&
                entry.amount > 0.005 &&
                KhataUtils.isSupplierParty(entry) &&
                KhataUtils.isPaymentEntry(entry)
        }
        val purchaseIdsCoveredByLedger = mutableSetOf<String>()
        for (entry in allSupplierPaymentEntries) {
            val linkedPurchase = resolveLinkedPurchase(entry, purchases, purchasesById)
            if (linkedPurchase != null) {
                purchaseIdsCoveredByLedger.add(linkedPurchase.id)
            }
        }

        data class SupplierCashOutflowRecord(
            val drilldown: GallaDrilldownItem,
            val ledgerId: String,
            val referenceId: String,
            val linkedPurchaseId: String,
            val partyName: String
        )

        val supplierCashRecords = mutableListOf<SupplierCashOutflowRecord>()
        for (entry in allSupplierPaymentEntries) {
            if (entry.datetime !in shiftStartMs..shiftEndMs) continue
            val linkedPurchase = resolveLinkedPurchase(entry, purchases, purchasesById)
            if (!isSupplierLedgerPaymentCash(entry, linkedPurchase, configuredPaymentModes, behaviorHistory)) {
                continue
            }
            val roundedAmt = BillDiscountCalculator.round2(entry.amount)
            val partyTitle = entry.partyName.trim()
                .ifBlank { linkedPurchase?.supplierName?.trim().orEmpty() }
                .ifBlank { "Supplier Payment" }
            val sub = entry.note.trim().ifBlank {
                linkedPurchase?.notes?.trim()?.ifBlank { "Cash paid to supplier" } ?: "Payment made via CASH"
            }
            supplierCashRecords.add(
                SupplierCashOutflowRecord(
                    drilldown = GallaDrilldownItem(
                        id = "sup_ledger_${entry.id}",
                        category = GallaCategory.CASH_PURCHASES,
                        title = partyTitle,
                        subtitle = sub,
                        timestampMillis = entry.datetime,
                        amount = roundedAmt,
                        isPositiveCashImpact = false
                    ),
                    ledgerId = entry.id,
                    referenceId = entry.referenceId.trim(),
                    linkedPurchaseId = linkedPurchase?.id.orEmpty(),
                    partyName = partyTitle
                )
            )
        }

        // Fallback for walk-in / legacy cash purchases without a linked supplier ledger payment entry
        for (purchase in purchases) {
            if (purchase.datetime !in shiftStartMs..shiftEndMs) continue
            if (purchase.amountPaid <= 0.005) continue
            if (purchase.id in purchaseIdsCoveredByLedger) continue
            val modeRaw = purchase.paidVia.ifBlank {
                purchase.paymentMode.takeUnless { it.equals("CREDIT", ignoreCase = true) }.orEmpty()
            }
            if (!isResolvedModeCash(modeRaw, defaultIfBlank = true, configuredPaymentModes, behaviorHistory)) {
                continue
            }
            val roundedAmt = BillDiscountCalculator.round2(purchase.amountPaid)
            val partyTitle = purchase.supplierName.trim().ifBlank { "Supplier Payment" }
            val sub = purchase.notes.trim().ifBlank {
                "Cash paid (${purchase.paidVia.ifBlank { purchase.paymentMode.ifBlank { "CASH" } }})"
            }
            supplierCashRecords.add(
                SupplierCashOutflowRecord(
                    drilldown = GallaDrilldownItem(
                        id = "purch_${purchase.id}",
                        category = GallaCategory.CASH_PURCHASES,
                        title = partyTitle,
                        subtitle = sub,
                        timestampMillis = purchase.datetime,
                        amount = roundedAmt,
                        isPositiveCashImpact = false
                    ),
                    ledgerId = "",
                    referenceId = purchase.id,
                    linkedPurchaseId = purchase.id,
                    partyName = partyTitle
                )
            )
        }

        val sortedSupplierCashRecords = supplierCashRecords.sortedByDescending { it.drilldown.timestampMillis }
        val cashPurchasesTotal = BillDiscountCalculator.round2(
            sortedSupplierCashRecords.sumOf { it.drilldown.amount.coerceAtLeast(0.0) }
        )
        val purchaseDrilldowns = sortedSupplierCashRecords.map { it.drilldown }

        // Expenses paid out during shift (exclude non-cash stock loss, auto stock-out accounting entries,
        // and any expense duplicating an already-counted supplier cash payment)
        val includeDateOnlyExpenses = shiftStartMs <= todayStart + 1000L
        val rawShiftExpensesWithTs = expenses.mapNotNull { exp ->
            if (ExpenseDateUtils.isStockLossExpense(exp) ||
                StockOutAccountingHelper.isAutoGeneratedStockOutExpense(exp) ||
                exp.amount <= 0.005
            ) {
                return@mapNotNull null
            }
            val parsed = ExpenseDateUtils.parseExpenseDate(exp.date) ?: return@mapNotNull null
            val included = if (parsed.hasExplicitTime) {
                parsed.timestampMillis in shiftStartMs..shiftEndMs
            } else {
                includeDateOnlyExpenses && parsed.dayKey == shiftDate
            }
            if (!included) return@mapNotNull null
            exp to parsed.timestampMillis
        }.sortedByDescending { it.second }

        val unmatchedSupplierCash = sortedSupplierCashRecords.toMutableList()
        val shiftExpensesWithTs = rawShiftExpensesWithTs.filter { (exp, _) ->
            val matchIdx = unmatchedSupplierCash.indexOfFirst { pay ->
                doesExpenseDuplicateSupplierPayment(
                    expense = exp,
                    ledgerId = pay.ledgerId,
                    referenceId = pay.referenceId,
                    linkedPurchaseId = pay.linkedPurchaseId,
                    partyName = pay.partyName,
                    paymentAmount = pay.drilldown.amount
                )
            }
            if (matchIdx >= 0) {
                unmatchedSupplierCash.removeAt(matchIdx)
                false
            } else {
                true
            }
        }

        val cashExpensesTotal = BillDiscountCalculator.round2(
            shiftExpensesWithTs.sumOf { it.first.amount.coerceAtLeast(0.0) }
        )
        val expenseDrilldowns = shiftExpensesWithTs.map { (exp, ts) ->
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

        // Staff cash salary payments in shift
        val shiftCashPayroll = salaryPayments
            .filter { pay ->
                pay.paymentDate in shiftStartMs..shiftEndMs &&
                    pay.amount > 0.005 &&
                    isCashPaymentMode(pay.paymentMode)
            }
            .sortedByDescending { it.paymentDate }
        val cashPayrollTotal = BillDiscountCalculator.round2(
            shiftCashPayroll.sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val payrollDrilldowns = shiftCashPayroll.map { pay ->
            GallaDrilldownItem(
                id = "pay_${pay.id}",
                category = GallaCategory.CASH_PAYROLL,
                title = pay.employeeName.trim().ifBlank { "Staff Salary" },
                subtitle = pay.note.trim().ifBlank { "Cash salary paid" },
                timestampMillis = pay.paymentDate,
                amount = BillDiscountCalculator.round2(pay.amount),
                isPositiveCashImpact = false
            )
        }

        // Explicit mid-shift drawer movements
        val shiftMovements = movements
            .filter { !it.isDeleted && it.datetime in shiftStartMs..shiftEndMs }
            .sortedByDescending { it.datetime }
        val floatInMovements = shiftMovements.filter {
            it.type.equals(MOVEMENT_FLOAT_IN, ignoreCase = true) && it.amount > 0.005
        }
        val dropMovements = shiftMovements.filter {
            (it.type.equals(MOVEMENT_CASH_DROP, ignoreCase = true) ||
                it.type.equals(MOVEMENT_OWNER_DRAWING, ignoreCase = true)) && it.amount > 0.005
        }
        val cashAddedTotal = BillDiscountCalculator.round2(
            floatInMovements.sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val cashDroppedTotal = BillDiscountCalculator.round2(
            dropMovements.sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val floatInDrilldowns = floatInMovements.map { mv ->
            GallaDrilldownItem(
                id = "mv_in_${mv.id}",
                category = GallaCategory.FLOAT_IN,
                title = mv.note.trim().ifBlank { "Drawer Float In" },
                subtitle = mv.staffName.trim().ifBlank { "Cash added to drawer" },
                timestampMillis = mv.datetime,
                amount = BillDiscountCalculator.round2(mv.amount),
                isPositiveCashImpact = true
            )
        }
        val cashDropDrilldowns = dropMovements.map { mv ->
            val defaultLabel = if (mv.type.equals(MOVEMENT_OWNER_DRAWING, ignoreCase = true)) {
                "Owner Drawing"
            } else {
                "Safe Cash Drop"
            }
            GallaDrilldownItem(
                id = "mv_out_${mv.id}",
                category = GallaCategory.CASH_DROPS,
                title = mv.note.trim().ifBlank { defaultLabel },
                subtitle = "$defaultLabel${if (mv.staffName.isNotBlank()) " • ${mv.staffName}" else ""}",
                timestampMillis = mv.datetime,
                amount = BillDiscountCalculator.round2(mv.amount),
                isPositiveCashImpact = false
            )
        }

        val expectedCash = BillDiscountCalculator.round2(
            openingFloat +
                cashSalesTotal +
                khataCashCollected +
                cashAddedTotal -
                cashRefundsTotal -
                cashExpensesTotal -
                cashPurchasesTotal -
                cashPayrollTotal -
                cashDroppedTotal
        )

        val categoryItemsMap: Map<GallaCategory, List<GallaDrilldownItem>> = mapOf(
            GallaCategory.CASH_SALES to cashSaleDrilldowns,
            GallaCategory.KHATA_CASH to khataCashDrilldowns,
            GallaCategory.FLOAT_IN to floatInDrilldowns,
            GallaCategory.CASH_REFUNDS to cashRefundDrilldowns,
            GallaCategory.CASH_EXPENSES to expenseDrilldowns,
            GallaCategory.CASH_PURCHASES to purchaseDrilldowns,
            GallaCategory.CASH_PAYROLL to payrollDrilldowns,
            GallaCategory.CASH_DROPS to cashDropDrilldowns,
            GallaCategory.UPI_SALES to upiSaleDrilldowns,
            GallaCategory.CREDIT_SALES to creditSaleDrilldowns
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
            cashRefundsTotal = cashRefundsTotal,
            cashExpensesTotal = cashExpensesTotal,
            cashPurchasesTotal = cashPurchasesTotal,
            cashPayrollTotal = cashPayrollTotal,
            cashAddedTotal = cashAddedTotal,
            cashDroppedTotal = cashDroppedTotal,
            expectedCash = expectedCash,
            billsCount = shiftSales.size,
            returnsCount = shiftReturns.size,
            movementsInShift = shiftMovements,
            todayClosingsCount = todayClosings.size,
            latestClosingToday = latestToday,
            categoryItems = categoryItemsMap
        )
    }

    private val BRACKET_MODE_REGEX = Regex("""^\[([^\]]{2,30})\]""")
    private val VIA_MODE_REGEX = Regex("""\bvia\s+([^,()\n]{2,35})""", RegexOption.IGNORE_CASE)
    private val TRAILING_PAREN_MODE_REGEX = Regex("""\(([^()]{2,40})\)\s*$""")
    private val CLAIM_PREFIX_REGEX = Regex("""^claim\s*#""", RegexOption.IGNORE_CASE)

    private fun isCashPaymentMode(mode: String?): Boolean {
        val norm = mode?.trim()?.uppercase(Locale.ROOT).orEmpty()
        return norm.isBlank() || norm == "CASH" || norm == "COD" || norm.contains("CASH")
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
        if (upper == "OTHER" || upper == "CHEQUE" || upper == "CHECK" ||
            upper == "BANK" || upper == "BANK TRANSFER" || upper == "CARD" ||
            upper == "NEFT" || upper == "RTGS" || upper == "IMPS" ||
            upper == "ONLINE" || upper == "CREDIT" || upper == "KHATA"
        ) {
            return false
        }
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
        if (closing.closedByStaffName.isNotBlank()) {
            sb.appendLine("${if (isBn) "বন্ধ করেছেন:" else "Closed By:"} ${closing.closedByStaffName}")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("${if (isBn) "ওপেনিং ব্যালেন্স:" else "Opening Float:"} ${fmt(closing.openingFloat)}")
        sb.appendLine("${if (isBn) "(+) নগদ বিক্রি:" else "(+) Cash Sales:"} ${fmt(closing.cashSalesTotal)}")
        if (closing.khataCashCollected > 0.005) {
            sb.appendLine("${if (isBn) "(+) খাতা নগদ আদায়:" else "(+) Khata Cash Collected:"} ${fmt(closing.khataCashCollected)}")
        }
        if (closing.cashAddedTotal > 0.005) {
            sb.appendLine("${if (isBn) "(+) ড্রয়ারে জমা:" else "(+) Float Added:"} ${fmt(closing.cashAddedTotal)}")
        }
        if (closing.cashRefundsTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) নগদ রিফান্ড:" else "(-) Cash Refunds:"} ${fmt(closing.cashRefundsTotal)}")
        }
        if (closing.cashExpensesTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) নগদ খরচ:" else "(-) Cash Expenses:"} ${fmt(closing.cashExpensesTotal)}")
        }
        if (closing.cashPurchasesTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) সাপ্লায়ার পেমেন্ট:" else "(-) Supplier Cash Paid:"} ${fmt(closing.cashPurchasesTotal)}")
        }
        if (closing.cashPayrollTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) কর্মী বেতন (নগদ):" else "(-) Staff Cash Paid:"} ${fmt(closing.cashPayrollTotal)}")
        }
        if (closing.cashDroppedTotal > 0.005) {
            sb.appendLine("${if (isBn) "(-) ড্রপ / মালিক উত্তোলন:" else "(-) Safe Drops / Drawings:"} ${fmt(closing.cashDroppedTotal)}")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("*${if (isBn) "হিসাব অনুযায়ী নগদ:" else "Expected Cash:"} ${fmt(closing.expectedCash)}*")
        sb.appendLine("*${if (isBn) "গোনা নগদ টাকা:" else "Counted Cash:"} ${fmt(closing.countedCash)}*")
        sb.appendLine("*${if (isBn) "পার্থক্য ($statusText):" else "Variance ($statusText):"} ${fmtSigned(closing.variance)}*")
        sb.appendLine("--------------------------------")
        sb.appendLine("${if (isBn) "কালকের জন্য গাল্লায় রাখা:" else "Retained Float (Next Day):"} ${fmt(closing.retainedFloatForNextDay)}")
        sb.appendLine("${if (isBn) "হ্যান্ডওভার / ব্যাংক জমা:" else "Handed Over / Banked:"} ${fmt(closing.handedOverAmount)}")
        sb.appendLine("${if (isBn) "অন্যান্য মাধ্যম — UPI:" else "Other Modes — UPI:"} ${fmt(closing.upiSalesTotal)} | ${if (isBn) "বাকি:" else "Credit:"} ${fmt(closing.creditSalesTotal)}")
        if (closing.notes.isNotBlank()) {
            sb.appendLine("${if (isBn) "নোট:" else "Note:"} ${closing.notes}")
        }
        return sb.toString().trimEnd()
    }

    fun filterClosingsHistory(
        closings: List<CashRegisterClosing>,
        query: String,
        filter: GallaHistoryDateFilter,
        nowMillis: Long = System.currentTimeMillis()
    ): List<CashRegisterClosing> {
        val todayStart = PnlCalculations.startOfTodayMillis(nowMillis)
        val sevenDaysStart = todayStart - 6L * 86_400_000L
        val thirtyDaysStart = todayStart - 29L * 86_400_000L
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        val dateFmt = SimpleDateFormat("dd MMM yyyy", Locale.US)

        return closings
            .asSequence()
            .filter { !it.isDeleted }
            .filter { closing ->
                when (filter) {
                    GallaHistoryDateFilter.ALL -> true
                    GallaHistoryDateFilter.LAST_7_DAYS -> closing.closedAt >= sevenDaysStart
                    GallaHistoryDateFilter.LAST_30_DAYS -> closing.closedAt >= thirtyDaysStart
                    GallaHistoryDateFilter.VARIANCE_ONLY ->
                        classifyVariance(closing.variance) != GallaVarianceStatus.MATCHED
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
        val active = closings.filter { !it.isDeleted }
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
            netVariance = BillDiscountCalculator.round2(active.sumOf { it.variance })
        )
    }

    fun recalculateEditedClosing(
        existing: CashRegisterClosing,
        newDenomCount: GallaDenominationCount,
        newRetainedFloatInput: Double,
        newNotes: String,
        updatedAtMillis: Long = System.currentTimeMillis()
    ): CashRegisterClosing {
        val newCountedCash = newDenomCount.totalCounted
        val newVariance = BillDiscountCalculator.round2(newCountedCash - existing.expectedCash)
        val (resolvedRetained, resolvedHandedOver) = resolveHandoverAndRetained(
            countedCash = newCountedCash,
            retainedFloatInput = newRetainedFloatInput
        )
        return existing.copy(
            countedCash = newCountedCash,
            variance = newVariance,
            retainedFloatForNextDay = resolvedRetained,
            handedOverAmount = resolvedHandedOver,
            denominationsJson = newDenomCount.toJson(),
            notes = newNotes.trim(),
            updatedAt = updatedAtMillis,
            needsSync = true
        )
    }
}
