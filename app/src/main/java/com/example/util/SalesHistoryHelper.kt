package com.example.util

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import java.util.Calendar
import kotlin.math.abs

enum class SalesHistoryPeriod(val enLabel: String, val bnLabel: String) {
    TODAY("Today", "আজ"),
    YESTERDAY("Yesterday", "গতকাল"),
    THIS_WEEK("This Week", "এই সপ্তাহ"),
    THIS_MONTH("This Month", "এই মাস"),
    ALL_TIME("All Time", "সব সময়"),
    CUSTOM_DATE("Pick Date", "তারিখ বাছুন")
}

enum class SalesHistoryPaymentFilter(val enLabel: String, val bnLabel: String) {
    ALL("All", "সব"),
    CASH("Cash", "নগদ"),
    UPI("UPI / Bank", "UPI / ব্যাংক"),
    CREDIT("Credit", "বাকি")
}

object SalesHistoryHelper {

    fun completedSalesOnly(sales: List<Sale>): List<Sale> {
        return sales
            .filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) }
            .sortedByDescending { it.datetime }
    }

    /**
     * Flags completed sales that match another completed sale on customer, payment mode,
     * final amount, close timestamps (within 2 minutes), and item signature (when items exist).
     */
    fun findSuspectedDuplicateSaleIds(
        sales: List<Sale>,
        itemsBySaleId: Map<String, List<SaleItem>>,
        windowMillis: Long = 120_000L
    ): Set<String> {
        val completed = completedSalesOnly(sales)
        if (completed.size < 2) return emptySet()

        fun saleSignature(sale: Sale): String {
            val cust = if (sale.customerId.isNotBlank()) {
                "id:${sale.customerId.trim()}"
            } else {
                "walkin:${sale.customerName.trim().lowercase()}"
            }
            val mode = sale.paymentMode.trim().uppercase()
            val amount = "%.2f".format(sale.finalAmount)
            val items = itemsBySaleId[sale.id].orEmpty()
                .sortedBy { "${it.productId}:${it.unitType}:${it.variantBarcode}" }
                .joinToString(",") {
                    "${it.productId}:${it.unitType}:${"%.3f".format(it.quantity)}:${"%.2f".format(it.unitPrice)}"
                }
            return "$cust|$mode|$amount|$items"
        }

        val duplicateIds = mutableSetOf<String>()
        val bySignature = completed.groupBy { saleSignature(it) }
        for ((_, group) in bySignature) {
            if (group.size < 2) continue
            val sorted = group.sortedBy { it.datetime }
            for (i in 0 until sorted.size - 1) {
                val first = sorted[i]
                val second = sorted[i + 1]
                if (abs(second.datetime - first.datetime) <= windowMillis) {
                    duplicateIds.add(first.id)
                    duplicateIds.add(second.id)
                }
            }
        }
        return duplicateIds
    }

    fun filterSales(
        sales: List<Sale>,
        itemsBySaleId: Map<String, List<SaleItem>>,
        period: SalesHistoryPeriod,
        paymentFilter: SalesHistoryPaymentFilter,
        searchQuery: String,
        customDateMillis: Long? = null,
        duplicatesOnly: Boolean = false,
        suspectedDuplicateIds: Set<String> = emptySet(),
        nowMillis: Long = System.currentTimeMillis(),
        customModeFilter: String? = null
    ): List<Sale> {
        val (startMillis, endMillis) = resolvePeriodBounds(period, customDateMillis, nowMillis)
        val query = searchQuery.trim().lowercase()
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
        val behaviorHistory = com.example.data.store.StoreInfoManager.currentPaymentModeBehaviorHistory

        return completedSalesOnly(sales).filter { sale ->
            if (startMillis != null && sale.datetime < startMillis) return@filter false
            if (endMillis != null && sale.datetime > endMillis) return@filter false

            if (!customModeFilter.isNullOrBlank()) {
                val saleCanonical = com.example.data.model.PaymentModeRegistry.canonicalStorageKey(
                    sale.paymentMode,
                    configuredModes
                )
                if (!saleCanonical.equals(customModeFilter.trim(), ignoreCase = true)) {
                    return@filter false
                }
            } else {
                val behavior = com.example.data.model.PaymentModeRegistry.resolveBehavior(
                    rawMode = sale.paymentMode,
                    configuredModes = configuredModes,
                    behaviorHistory = behaviorHistory
                )
                when (paymentFilter) {
                    SalesHistoryPaymentFilter.ALL -> Unit
                    SalesHistoryPaymentFilter.CASH -> if (behavior != com.example.data.model.PaymentModeBehavior.CASH_LIKE) return@filter false
                    SalesHistoryPaymentFilter.UPI -> if (behavior != com.example.data.model.PaymentModeBehavior.UPI_LIKE) return@filter false
                    SalesHistoryPaymentFilter.CREDIT -> if (behavior != com.example.data.model.PaymentModeBehavior.CREDIT) return@filter false
                }
            }

            if (duplicatesOnly && sale.id !in suspectedDuplicateIds) return@filter false

            if (query.isNotBlank()) {
                val items = itemsBySaleId[sale.id].orEmpty()
                val modeDisplayEn = com.example.data.model.PaymentModeRegistry.resolveDisplayLabel(
                    sale.paymentMode,
                    isBn = false,
                    configuredModes = configuredModes
                ).lowercase()
                val modeDisplayBn = com.example.data.model.PaymentModeRegistry.resolveDisplayLabel(
                    sale.paymentMode,
                    isBn = true,
                    configuredModes = configuredModes
                ).lowercase()
                val matchesSaleMeta = sale.customerName.lowercase().contains(query) ||
                    sale.id.lowercase().contains(query) ||
                    sale.paymentMode.lowercase().contains(query) ||
                    modeDisplayEn.contains(query) ||
                    modeDisplayBn.contains(query) ||
                    sale.staffName.lowercase().contains(query) ||
                    sale.notes.lowercase().contains(query)
                val matchesItem = items.any { item ->
                    item.productNameEn.lowercase().contains(query) ||
                        item.productNameBn.lowercase().contains(query) ||
                        item.variantBarcode.lowercase().contains(query)
                }
                if (!matchesSaleMeta && !matchesItem) return@filter false
            }

            true
        }
    }

    fun resolvePeriodBounds(
        period: SalesHistoryPeriod,
        customDateMillis: Long?,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Long?, Long?> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayStart = cal.timeInMillis

        return when (period) {
            SalesHistoryPeriod.TODAY -> todayStart to null
            SalesHistoryPeriod.YESTERDAY -> {
                val yesterdayStart = (cal.clone() as Calendar).apply {
                    add(Calendar.DAY_OF_YEAR, -1)
                }.timeInMillis
                yesterdayStart to (todayStart - 1L)
            }
            SalesHistoryPeriod.THIS_WEEK -> {
                val weekCal = (cal.clone() as Calendar).apply {
                    firstDayOfWeek = Calendar.MONDAY
                    set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                    if (timeInMillis > todayStart) {
                        add(Calendar.WEEK_OF_YEAR, -1)
                    }
                }
                weekCal.timeInMillis to null
            }
            SalesHistoryPeriod.THIS_MONTH -> {
                val monthCal = (cal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                monthCal.timeInMillis to null
            }
            SalesHistoryPeriod.ALL_TIME -> null to null
            SalesHistoryPeriod.CUSTOM_DATE -> {
                if (customDateMillis == null) {
                    todayStart to null
                } else {
                    val start = Calendar.getInstance().apply {
                        timeInMillis = customDateMillis
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    val end = Calendar.getInstance().apply {
                        timeInMillis = start
                        add(Calendar.DAY_OF_YEAR, 1)
                    }.timeInMillis - 1L
                    start to end
                }
            }
        }
    }

    /**
     * Computes the round-off adjustment between `(grossSubtotal - discount)` and `finalBillAmount`.
     * Returns `0.0` when the difference is less than half a paisa (`< 0.005`).
     */
    fun calculateBillRoundOff(
        grossSubtotal: Double,
        discount: Double,
        finalBillAmount: Double
    ): Double {
        if (!grossSubtotal.isFinite() || !discount.isFinite() || !finalBillAmount.isFinite()) {
            return 0.0
        }
        val expectedNet = grossSubtotal - discount.coerceAtLeast(0.0)
        val diff = BillDiscountCalculator.round2(finalBillAmount - expectedNet)
        return if (abs(diff) >= 0.005) diff else 0.0
    }

    /**
     * Formats a non-zero round-off value with explicit sign (`+₹0.01` or `-₹0.25`).
     */
    fun formatSignedRoundOff(roundOff: Double): String {
        val rounded = BillDiscountCalculator.round2(roundOff)
        val sign = if (rounded >= 0.0) "+" else "-"
        return "${sign}₹${String.format(java.util.Locale.US, "%.2f", abs(rounded))}"
    }

    /**
     * Formats a sold item's quantity with its unit, appending a human-friendly weight/volume
     * breakdown in parentheses for loose items when informative (e.g., `3.57 kg (3 kg 570 g)`,
     * `0.5 kg (500 g)`), while avoiding redundant duplicates like `2 kg (2 kg)`.
     */
    fun formatItemQuantityWithReadableWeight(quantity: Double, unitType: String): String {
        val cleanUnit = unitType.trim().ifBlank { "piece" }
        val qtyFormatted = if (quantity % 1.0 == 0.0) {
            "${quantity.toLong()}"
        } else {
            String.format(java.util.Locale.US, "%.3f", quantity).trimEnd('0').trimEnd('.')
        }
        val base = "$qtyFormatted $cleanUnit"
        val readable = PosCartLogic.formatReadableWeightOrVolume(quantity, cleanUnit)
        return if (readable != null && !readable.equals(base, ignoreCase = true)) {
            "$base ($readable)"
        } else {
            base
        }
    }
}
