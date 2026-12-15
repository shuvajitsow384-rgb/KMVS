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

    const val DEFAULT_DUPLICATE_WINDOW_MS: Long = 5_000L

    private fun buildDuplicateSignature(
        sale: Sale,
        itemsBySaleId: Map<String, List<SaleItem>>
    ): String {
        val cust = if (sale.customerId.isNotBlank()) {
            "id:${sale.customerId.trim()}"
        } else {
            val cleanName = sale.customerName.trim().lowercase().ifBlank { "walk-in customer" }
            "walkin:$cleanName"
        }
        val mode = sale.paymentMode.trim().uppercase()
        val amount = String.format(java.util.Locale.US, "%.2f", sale.finalAmount)
        val staff = "${sale.staffId.trim().lowercase()}|${sale.staffName.trim().lowercase()}"
        val deviceId = sale.createdByDeviceId.trim().lowercase()
        val deviceNameFallback = if (deviceId.isBlank()) sale.createdByDeviceName.trim().lowercase() else ""
        val device = "$deviceId|$deviceNameFallback"
        val items = itemsBySaleId[sale.id].orEmpty()
            .sortedBy {
                "${it.productId.trim()}:${it.unitType.trim().lowercase()}:${it.variantBarcode.trim()}:${it.quantity}:${it.unitPrice}"
            }
            .joinToString(",") {
                "${it.productId.trim()}:${it.unitType.trim().lowercase()}:${it.variantBarcode.trim()}:" +
                    "${String.format(java.util.Locale.US, "%.3f", it.quantity)}:" +
                    String.format(java.util.Locale.US, "%.2f", it.unitPrice)
            }
        return "$cust|$mode|$amount|$staff|$device|$items"
    }

    /**
     * Flags completed, non-dismissed sales ONLY when ALL of the following match within 5 seconds:
     * same items & quantities, same total, same payment method, same customer, same staff, and same device.
     */
    fun findSuspectedDuplicateSaleIds(
        sales: List<Sale>,
        itemsBySaleId: Map<String, List<SaleItem>>,
        windowMillis: Long = DEFAULT_DUPLICATE_WINDOW_MS
    ): Set<String> {
        if (windowMillis < 0L) return emptySet()
        val completed = completedSalesOnly(sales).filterNot { it.duplicateDismissed }
        if (completed.size < 2) return emptySet()

        val duplicateIds = mutableSetOf<String>()
        val bySignature = completed.groupBy { buildDuplicateSignature(it, itemsBySaleId) }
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

    /**
     * Finds the closest matching duplicate counterpart bill for side-by-side delete confirmation.
     */
    fun findCounterpartDuplicateSale(
        targetSale: Sale,
        sales: List<Sale>,
        itemsBySaleId: Map<String, List<SaleItem>>,
        windowMillis: Long = DEFAULT_DUPLICATE_WINDOW_MS
    ): Sale? {
        if (windowMillis < 0L || targetSale.duplicateDismissed) return null
        if (targetSale.isHeld || targetSale.paymentMode.equals("HOLD", ignoreCase = true)) return null
        val targetSig = buildDuplicateSignature(targetSale, itemsBySaleId)
        return completedSalesOnly(sales)
            .asSequence()
            .filter { candidate ->
                candidate.id != targetSale.id &&
                    !candidate.duplicateDismissed &&
                    abs(candidate.datetime - targetSale.datetime) <= windowMillis &&
                    buildDuplicateSignature(candidate, itemsBySaleId) == targetSig
            }
            .minByOrNull { abs(it.datetime - targetSale.datetime) }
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
                val isSplitSale = sale.paymentMode.trim().equals(SplitPaymentLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)
                val splitParsed = if (isSplitSale) SplitPaymentLogic.parseSplitAmounts(sale.notes) else null
                when (paymentFilter) {
                    SalesHistoryPaymentFilter.ALL -> Unit
                    SalesHistoryPaymentFilter.CASH -> {
                        val hasCash = if (isSplitSale) {
                            (splitParsed?.cashAmount ?: 0.0) > 0.005 || splitParsed == null
                        } else {
                            behavior == com.example.data.model.PaymentModeBehavior.CASH_LIKE
                        }
                        if (!hasCash) return@filter false
                    }
                    SalesHistoryPaymentFilter.UPI -> {
                        val hasUpi = if (isSplitSale) {
                            (splitParsed?.upiAmount ?: 0.0) > 0.005
                        } else {
                            behavior == com.example.data.model.PaymentModeBehavior.UPI_LIKE
                        }
                        if (!hasUpi) return@filter false
                    }
                    SalesHistoryPaymentFilter.CREDIT -> {
                        val hasDue = behavior == com.example.data.model.PaymentModeBehavior.CREDIT ||
                            sale.dueAmount > 0.005
                        if (!hasDue) return@filter false
                    }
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
                val visibleNotes = SplitPaymentLogic.stripInternalTags(sale.notes).lowercase()
                val matchesSaleMeta = sale.customerName.lowercase().contains(query) ||
                    sale.id.lowercase().contains(query) ||
                    sale.paymentMode.lowercase().contains(query) ||
                    modeDisplayEn.contains(query) ||
                    modeDisplayBn.contains(query) ||
                    sale.staffName.lowercase().contains(query) ||
                    visibleNotes.contains(query)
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
