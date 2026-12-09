package com.example.util

import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToLong

data class DiscountedSaleDetail(
    val saleId: String,
    val billNo: String,
    val datetime: Long,
    val staffId: String,
    val staffName: String,
    val itemTotalPaise: Long,
    val discountPaise: Long,
    val discountPercent: Double,
    val discountReason: String,
    val approvedBy: String?,
    val roundOffPaise: Long,
    val deliveryChargePaise: Long,
    val payablePaise: Long,
    val totalCostPaise: Long,
    val isBelowCost: Boolean,
    val neededApproval: Boolean
)

data class StaffDiscountSummary(
    val staffId: String,
    val staffName: String,
    val discountedSalesCount: Int,
    val totalDiscountPaise: Long,
    val averageDiscountPercent: Double,
    val highestDiscountPercent: Double,
    val needingApprovalCount: Int,
    val reasonBreakdown: Map<String, Int>,
    val hasBelowCostSale: Boolean,
    val isDiscountTotalAbove30DayAvg: Boolean,
    val isHighestPctAbove30DayAvg: Boolean,
    val isFlaggedAmber: Boolean,
    val sales: List<DiscountedSaleDetail>
)

data class DailyDiscountReport(
    val dayStartMs: Long,
    val dayEndMs: Long,
    val totalCompletedSalesCount: Int,
    val totalDiscountedSalesCount: Int,
    val totalDiscountPaise: Long,
    val totalRoundOffPaise: Long,
    val store30DayAvgStaffDiscountPaise: Long,
    val store30DayAvgHighestPct: Double,
    val staffSummaries: List<StaffDiscountSummary>
)

/**
 * Pure Kotlin/JVM-testable engine for the Owner/Admin-only "Discounts by Staff" daily report.
 *
 * Design guarantees:
 * - Strictly Owner/Admin only (`canAccessDailyDiscountReport`).
 * - All monetary totals computed strictly in integer paise (`Long`).
 * - `totalRoundOffPaise` is always tracked and reported separately from `totalDiscountPaise`.
 * - Operates exclusively on local Room data passed in (ZERO Firestore access).
 */
object DailyDiscountReportEngine {

    const val THIRTY_DAYS_MS: Long = 30L * 24L * 60L * 60L * 1000L
    const val AMBER_THRESHOLD_MULTIPLIER_PCT: Long = 150L // > 1.5x store 30-day average triggers amber flag
    const val AMBER_PCT_MULTIPLIER: Double = 1.5

    /**
     * Staff role must NEVER be allowed to open or view the Daily Discount Report.
     */
    fun canAccessDailyDiscountReport(isOwnerOrAdmin: Boolean): Boolean = isOwnerOrAdmin

    /**
     * Computes `[dayStartMs, dayEndMs)` and `baselineStartMs` (30 days before `dayStartMs`)
     * for a given `dayOffsetFromToday` (0 = Today, -1 = Yesterday, etc.).
     */
    fun resolveDayWindow(
        dayOffsetFromToday: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Triple<Long, Long, Long> {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, dayOffsetFromToday.coerceAtMost(0))
        }
        val dayStartMs = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val dayEndMs = cal.timeInMillis
        val baselineStartMs = dayStartMs - THIRTY_DAYS_MS
        return Triple(dayStartMs, dayEndMs, baselineStartMs)
    }

    /**
     * Builds the Daily Discount Report from local Room sales, sale items, and product costs.
     */
    fun buildReport(
        dayStartMs: Long,
        dayEndMs: Long,
        daySales: List<Sale>,
        baselineSales: List<Sale>,
        saleItemsBySaleId: Map<String, List<SaleItem>>,
        productsById: Map<String, Product> = emptyMap(),
        maxDiscountWithoutApprovalPct: Int = CompleteOrderCheckoutLogic.DEFAULT_MAX_DISCOUNT_WITHOUT_APPROVAL_PCT,
        timeZone: TimeZone = TimeZone.getDefault()
    ): DailyDiscountReport {
        val completedDaySales = daySales.filter { sale ->
            !sale.isHeld &&
                !sale.paymentMode.equals("HOLD", ignoreCase = true) &&
                sale.datetime in dayStartMs until dayEndMs
        }

        // Round-off total across ALL completed sales of the day (kept strictly separate from discount)
        val totalRoundOffPaise = completedDaySales.sumOf { it.roundOffPaise }

        // Build 30-day store baseline across historical discounted sales strictly before dayStartMs
        // (falling back to baselineSales in [dayStartMs - 30d, dayStartMs))
        val baselineWindowStart = dayStartMs - THIRTY_DAYS_MS
        val historicalDiscounted = baselineSales.filter { sale ->
            !sale.isHeld &&
                !sale.paymentMode.equals("HOLD", ignoreCase = true) &&
                sale.datetime in baselineWindowStart until dayStartMs &&
                resolveDiscountPaise(sale) > 0L
        }

        val (avgStaffDiscountPaise, avgHighestPct) = compute30DayBaseline(
            historicalDiscounted = historicalDiscounted,
            timeZone = timeZone
        )

        val discountedDetails = completedDaySales.mapNotNull { sale ->
            val discountPaise = resolveDiscountPaise(sale)
            if (discountPaise <= 0L) return@mapNotNull null

            val itemTotalPaise = CompleteOrderCheckoutLogic.rupeesToPaise(sale.totalAmount).coerceAtLeast(0L)
            val discountPct = resolveDiscountPercent(sale, itemTotalPaise, discountPaise)
            val deliveryPaise = sale.deliveryChargePaise.coerceAtLeast(0L)
            val payablePaise = CompleteOrderCheckoutLogic.rupeesToPaise(sale.finalAmount).coerceAtLeast(0L)
            val items = saleItemsBySaleId[sale.id].orEmpty()
            val totalCostPaise = computeSaleCostPaise(items, productsById)
            val productRevenuePaise = (payablePaise - deliveryPaise).coerceAtLeast(0L)
            val isBelowCost = totalCostPaise > 0L && productRevenuePaise < totalCostPaise

            val approvedByClean = sale.approvedBy?.trim()?.takeIf { it.isNotBlank() }
                ?: sale.discountApprovedBy.trim().takeIf { it.isNotBlank() }
            val neededApproval = approvedByClean != null ||
                discountPct > maxDiscountWithoutApprovalPct.toDouble()

            val staffKey = sale.staffId.trim().ifBlank {
                sale.staffName.trim().ifBlank { "owner" }
            }
            val staffLabel = sale.staffName.trim().ifBlank {
                if (staffKey == StaffAccessEngine.OWNER_PROFILE_ID || staffKey == "owner") "Owner" else staffKey
            }

            DiscountedSaleDetail(
                saleId = sale.id,
                billNo = BengaliReceiptTranslator.formatBillNumber(sale.id),
                datetime = sale.datetime,
                staffId = staffKey,
                staffName = staffLabel,
                itemTotalPaise = itemTotalPaise,
                discountPaise = discountPaise,
                discountPercent = discountPct,
                discountReason = sale.discountReason.trim(),
                approvedBy = approvedByClean,
                roundOffPaise = sale.roundOffPaise,
                deliveryChargePaise = deliveryPaise,
                payablePaise = payablePaise,
                totalCostPaise = totalCostPaise,
                isBelowCost = isBelowCost,
                neededApproval = neededApproval
            )
        }.sortedByDescending { it.datetime }

        val totalDiscountPaise = discountedDetails.sumOf { it.discountPaise }

        val staffSummaries = discountedDetails
            .groupBy { it.staffId }
            .map { (staffId, staffSales) ->
                val staffName = staffSales.firstOrNull { it.staffName.isNotBlank() }?.staffName ?: staffId
                val staffTotalDiscount = staffSales.sumOf { it.discountPaise }
                val avgPct = roundTwoDecimals(staffSales.map { it.discountPercent }.average())
                val highestPct = roundTwoDecimals(staffSales.maxOfOrNull { it.discountPercent } ?: 0.0)
                val approvalsCount = staffSales.count { it.neededApproval }
                val hasBelowCost = staffSales.any { it.isBelowCost }

                val reasonCounts = linkedMapOf<String, Int>()
                for (sale in staffSales) {
                    val key = sale.discountReason.ifBlank { "Unspecified" }
                    reasonCounts[key] = (reasonCounts[key] ?: 0) + 1
                }

                val totalAboveAvg = avgStaffDiscountPaise > 0L &&
                    staffTotalDiscount > (avgStaffDiscountPaise * AMBER_THRESHOLD_MULTIPLIER_PCT) / 100L
                val highestAboveAvg = avgHighestPct > 0.0 &&
                    highestPct > (avgHighestPct * AMBER_PCT_MULTIPLIER)
                val flaggedAmber = hasBelowCost || totalAboveAvg || highestAboveAvg

                StaffDiscountSummary(
                    staffId = staffId,
                    staffName = staffName,
                    discountedSalesCount = staffSales.size,
                    totalDiscountPaise = staffTotalDiscount,
                    averageDiscountPercent = avgPct,
                    highestDiscountPercent = highestPct,
                    needingApprovalCount = approvalsCount,
                    reasonBreakdown = reasonCounts,
                    hasBelowCostSale = hasBelowCost,
                    isDiscountTotalAbove30DayAvg = totalAboveAvg,
                    isHighestPctAbove30DayAvg = highestAboveAvg,
                    isFlaggedAmber = flaggedAmber,
                    sales = staffSales
                )
            }
            .sortedWith(
                compareByDescending<StaffDiscountSummary> { it.isFlaggedAmber }
                    .thenByDescending { it.totalDiscountPaise }
                    .thenBy { it.staffName.lowercase() }
            )

        return DailyDiscountReport(
            dayStartMs = dayStartMs,
            dayEndMs = dayEndMs,
            totalCompletedSalesCount = completedDaySales.size,
            totalDiscountedSalesCount = discountedDetails.size,
            totalDiscountPaise = totalDiscountPaise,
            totalRoundOffPaise = totalRoundOffPaise,
            store30DayAvgStaffDiscountPaise = avgStaffDiscountPaise,
            store30DayAvgHighestPct = avgHighestPct,
            staffSummaries = staffSummaries
        )
    }

    private fun compute30DayBaseline(
        historicalDiscounted: List<Sale>,
        timeZone: TimeZone
    ): Pair<Long, Double> {
        if (historicalDiscounted.isEmpty()) return 0L to 0.0
        val cal = Calendar.getInstance(timeZone)
        val perStaffDayTotals = linkedMapOf<String, Long>()
        val perStaffDayHighestPct = linkedMapOf<String, Double>()

        for (sale in historicalDiscounted) {
            cal.timeInMillis = sale.datetime
            val dayKey = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
            val staffKey = sale.staffId.trim().ifBlank { sale.staffName.trim().ifBlank { "owner" } }
            val bucket = "$dayKey|$staffKey"

            val discPaise = resolveDiscountPaise(sale)
            val itemTotalPaise = CompleteOrderCheckoutLogic.rupeesToPaise(sale.totalAmount).coerceAtLeast(0L)
            val pct = resolveDiscountPercent(sale, itemTotalPaise, discPaise)

            perStaffDayTotals[bucket] = (perStaffDayTotals[bucket] ?: 0L) + discPaise
            val existingMax = perStaffDayHighestPct[bucket] ?: 0.0
            if (pct > existingMax) {
                perStaffDayHighestPct[bucket] = pct
            }
        }

        val count = perStaffDayTotals.size
        if (count == 0) return 0L to 0.0
        val avgDiscountPaise = perStaffDayTotals.values.sum() / count.toLong()
        val avgHighestPct = roundTwoDecimals(perStaffDayHighestPct.values.average())
        return avgDiscountPaise to avgHighestPct
    }

    private fun resolveDiscountPaise(sale: Sale): Long {
        return if (sale.discountPaise > 0L) {
            sale.discountPaise
        } else {
            CompleteOrderCheckoutLogic.rupeesToPaise(sale.discount).coerceAtLeast(0L)
        }
    }

    private fun resolveDiscountPercent(
        sale: Sale,
        itemTotalPaise: Long,
        discountPaise: Long
    ): Double {
        if (sale.discountPercent > 0.0) {
            return roundTwoDecimals(sale.discountPercent)
        }
        if (itemTotalPaise <= 0L || discountPaise <= 0L) return 0.0
        return roundTwoDecimals((discountPaise.toDouble() * 100.0) / itemTotalPaise.toDouble())
    }

    private fun computeSaleCostPaise(
        items: List<SaleItem>,
        productsById: Map<String, Product>
    ): Long {
        if (items.isEmpty()) return 0L
        var totalCost = 0L
        for (item in items) {
            val unitCost = when {
                item.costPrice > 0.0 -> item.costPrice
                else -> productsById[item.productId]?.costPrice ?: 0.0
            }
            if (unitCost > 0.0 && item.quantity > 0.0) {
                totalCost += (unitCost * item.quantity * 100.0).roundToLong().coerceAtLeast(0L)
            }
        }
        return totalCost
    }

    private fun roundTwoDecimals(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return (value * 100.0).roundToLong() / 100.0
    }
}
