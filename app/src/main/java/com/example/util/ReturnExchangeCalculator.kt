package com.example.util

import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import kotlin.math.abs
import kotlin.math.roundToLong

data class BillReturnProgress(
    val totalSoldQty: Double,
    val totalReturnedQty: Double,
    val remainingQty: Double,
    val isFullyReturned: Boolean,
    val isPartiallyReturned: Boolean
)

data class ReturnSettlementSummary(
    val returnedValue: Double,
    val replacementValue: Double,
    val netDelta: Double, // replacementValue - returnedValue (>0 collect from customer, <0 refund to customer)
    val signedRefundAmount: Double, // returnedValue - replacementValue (>0 net refund, <0 extra collected)
    val isRefundToCustomer: Boolean,
    val isCollectFromCustomer: Boolean,
    val isEvenExchange: Boolean
)

data class KhataReturnEffect(
    val balanceDelta: Double, // negative reduces customer due; positive increases customer due
    val ledgerType: String,   // "RETURN_REFUND" or "REPLACEMENT_DUE"
    val amount: Double        // always positive magnitude for LedgerEntry.amount
)

data class ReturnPnlAdjustment(
    val revenueAdjustment: Double, // added to gross revenue (negative for refunds, positive for extra collected)
    val cogsAdjustment: Double,    // added to gross COGS (negative for restocked items, positive for replacements)
    val cashAdjustment: Double,
    val upiAdjustment: Double,
    val creditAdjustment: Double,
    val netRefundTotal: Double     // positive = net refunded out; negative = net extra collected
)

object ReturnExchangeCalculator {
    const val ACTION_REFUND = "refund"
    const val ACTION_REPLACE = "replace"

    const val TYPE_RETURN = "RETURN"
    const val TYPE_REPLACE = "REPLACE"

    const val MODE_CASH = "CASH"
    const val MODE_UPI = "UPI"
    const val MODE_KHATA = "KHATA"
    const val MODE_EXCHANGE = "EXCHANGE"

    private const val EPS = 0.0005

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun roundQty(value: Double): Double = (value * 1000.0).roundToLong() / 1000.0

    fun isReplacementItem(item: ReturnItem): Boolean =
        item.action.equals(ACTION_REPLACE, ignoreCase = true)

    fun isDecimalUnit(unitType: String): Boolean {
        val u = unitType.trim().lowercase()
        return u in setOf("kg", "kgs", "kilogram", "l", "ltr", "litre", "liter", "litres", "liters", "m", "meter", "metre")
    }

    fun stepForUnit(unitType: String): Double = if (isDecimalUnit(unitType)) 0.25 else 1.0

    fun formatQuantity(qty: Double, unitType: String = ""): String {
        val clean = roundQty(qty.coerceAtLeast(0.0))
        val num = if (abs(clean - clean.roundToLong().toDouble()) < 0.0005) {
            clean.roundToLong().toString()
        } else {
            String.format("%.3f", clean).trimEnd('0').trimEnd('.')
        }
        return if (unitType.isBlank()) num else "$num $unitType"
    }

    private fun itemMatchKey(productId: String, unitType: String): String =
        "${productId.trim()}|${unitType.trim().lowercase()}"

    /**
     * Computes remaining returnable quantity per SaleItem.id for a given sale,
     * subtracting all previously recorded non-replacement return items for that sale.
     */
    fun computeRemainingQuantitiesForSale(
        saleId: String,
        saleItems: List<SaleItem>,
        allReturns: List<SaleReturn>,
        allReturnItems: List<ReturnItem>
    ): Map<String, Double> {
        val saleReturnIds = allReturns
            .asSequence()
            .filter { it.saleId == saleId }
            .map { it.id }
            .toSet()

        if (saleReturnIds.isEmpty()) {
            return saleItems.associate { it.id to roundQty(it.quantity.coerceAtLeast(0.0)) }
        }

        // Group previously returned quantities by (productId, unitType)
        val returnedByKey = mutableMapOf<String, Double>()
        // Fallback bucket by productId alone in case older records have slightly different unit casing/strings
        val returnedByProductOnly = mutableMapOf<String, Double>()

        allReturnItems
            .asSequence()
            .filter { it.returnId in saleReturnIds && !isReplacementItem(it) }
            .forEach { rItem ->
                val qty = rItem.quantity.coerceAtLeast(0.0)
                if (qty > EPS) {
                    val key = itemMatchKey(rItem.productId, rItem.unitType)
                    returnedByKey[key] = roundQty((returnedByKey[key] ?: 0.0) + qty)
                }
            }

        val remainingBySaleItemId = linkedMapOf<String, Double>()
        for (saleItem in saleItems) {
            val soldQty = roundQty(saleItem.quantity.coerceAtLeast(0.0))
            val key = itemMatchKey(saleItem.productId, saleItem.unitType)
            val alreadyReturnedPool = returnedByKey[key] ?: 0.0
            val consumed = minOf(soldQty, alreadyReturnedPool)
            returnedByKey[key] = roundQty((alreadyReturnedPool - consumed).coerceAtLeast(0.0))
            remainingBySaleItemId[saleItem.id] = roundQty((soldQty - consumed).coerceAtLeast(0.0))
        }

        // If any leftover return quantity wasn't matched by exact unitType, match by productId
        for ((key, leftover) in returnedByKey) {
            if (leftover > EPS) {
                val prodId = key.substringBefore("|")
                returnedByProductOnly[prodId] = roundQty((returnedByProductOnly[prodId] ?: 0.0) + leftover)
            }
        }
        if (returnedByProductOnly.isNotEmpty()) {
            for (saleItem in saleItems) {
                val currentRem = remainingBySaleItemId[saleItem.id] ?: 0.0
                val pool = returnedByProductOnly[saleItem.productId.trim()] ?: 0.0
                if (currentRem > EPS && pool > EPS) {
                    val consumed = minOf(currentRem, pool)
                    returnedByProductOnly[saleItem.productId.trim()] = roundQty((pool - consumed).coerceAtLeast(0.0))
                    remainingBySaleItemId[saleItem.id] = roundQty((currentRem - consumed).coerceAtLeast(0.0))
                }
            }
        }

        return remainingBySaleItemId
    }

    fun computeBillReturnProgress(
        saleId: String,
        saleItems: List<SaleItem>,
        allReturns: List<SaleReturn>,
        allReturnItems: List<ReturnItem>
    ): BillReturnProgress {
        val totalSold = roundQty(saleItems.sumOf { it.quantity.coerceAtLeast(0.0) })
        if (totalSold <= EPS) {
            return BillReturnProgress(0.0, 0.0, 0.0, isFullyReturned = false, isPartiallyReturned = false)
        }
        val remainingMap = computeRemainingQuantitiesForSale(saleId, saleItems, allReturns, allReturnItems)
        val remaining = roundQty(remainingMap.values.sum().coerceAtLeast(0.0))
        val returned = roundQty((totalSold - remaining).coerceAtLeast(0.0))
        return BillReturnProgress(
            totalSoldQty = totalSold,
            totalReturnedQty = returned,
            remainingQty = remaining,
            isFullyReturned = remaining <= EPS && returned > EPS,
            isPartiallyReturned = returned > EPS && remaining > EPS
        )
    }

    fun calculateSettlement(
        returnedValue: Double,
        replacementValue: Double
    ): ReturnSettlementSummary {
        val cleanReturned = round2(returnedValue.coerceAtLeast(0.0))
        val cleanReplacement = round2(replacementValue.coerceAtLeast(0.0))
        val netDelta = round2(cleanReplacement - cleanReturned)
        val signedRefund = round2(cleanReturned - cleanReplacement)
        val isCollect = netDelta > 0.005
        val isRefund = netDelta < -0.005
        val isEven = !isCollect && !isRefund
        return ReturnSettlementSummary(
            returnedValue = cleanReturned,
            replacementValue = cleanReplacement,
            netDelta = netDelta,
            signedRefundAmount = if (isEven) 0.0 else signedRefund,
            isRefundToCustomer = isRefund,
            isCollectFromCustomer = isCollect,
            isEvenExchange = isEven
        )
    }

    /**
     * Computes net stock change per productId:
     * +quantity for returned items (always restocked to sellable inventory),
     * -quantity for replacement items given to customer.
     */
    fun computeStockDeltas(returnItems: List<ReturnItem>): Map<String, Double> {
        val deltas = linkedMapOf<String, Double>()
        for (item in returnItems) {
            val pid = item.productId.trim()
            if (pid.isBlank()) continue
            val qty = item.quantity.coerceAtLeast(0.0)
            if (qty <= EPS) continue
            val delta = if (isReplacementItem(item)) -qty else qty
            deltas[pid] = roundQty((deltas[pid] ?: 0.0) + delta)
        }
        return deltas
    }

    /**
     * Resolves whether and how a return/exchange should update customer Khata balance and ledger.
     * Only touches Khata when settlement mode is explicitly KHATA and the bill belongs to a customer.
     */
    fun resolveKhataLedgerEffect(saleReturn: SaleReturn): KhataReturnEffect? {
        if (saleReturn.customerId.isBlank()) return null
        if (!saleReturn.paymentMode.equals(MODE_KHATA, ignoreCase = true)) return null

        val signedRefund = round2(saleReturn.totalRefundAmount)
        return when {
            signedRefund > 0.005 -> KhataReturnEffect(
                balanceDelta = -signedRefund,
                ledgerType = "RETURN_REFUND",
                amount = signedRefund
            )
            signedRefund < -0.005 -> KhataReturnEffect(
                balanceDelta = abs(signedRefund),
                ledgerType = "REPLACEMENT_DUE",
                amount = abs(signedRefund)
            )
            else -> null
        }
    }

    /**
     * Computes period P&L adjustments from returns and exchanges.
     * - Revenue adjusts by -totalRefundAmount (negative for refunds, positive for exchange extra collected)
     * - COGS adjusts by -returnedCost + replacementCost
     */
    fun computePeriodPnlAdjustment(
        periodReturns: List<SaleReturn>,
        allReturnItems: List<ReturnItem>,
        productMap: Map<String, Product>
    ): ReturnPnlAdjustment {
        if (periodReturns.isEmpty()) {
            return ReturnPnlAdjustment(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        }

        val itemsByReturnId = allReturnItems.groupBy { it.returnId }
        var revenueAdj = 0.0
        var cogsAdj = 0.0
        var cashAdj = 0.0
        var upiAdj = 0.0
        var creditAdj = 0.0
        var netRefundTotal = 0.0

        for (ret in periodReturns) {
            val items = itemsByReturnId[ret.id].orEmpty()
            val signedRefund = if (items.isNotEmpty() && items.any { isReplacementItem(it) }) {
                val retVal = items.filterNot { isReplacementItem(it) }.sumOf { it.subtotal }
                val repVal = items.filter { isReplacementItem(it) }.sumOf { it.subtotal }
                round2(retVal - repVal)
            } else {
                round2(ret.totalRefundAmount)
            }

            val revDelta = -signedRefund
            revenueAdj += revDelta
            netRefundTotal += signedRefund

            when {
                ret.paymentMode.equals(MODE_CASH, ignoreCase = true) -> cashAdj += revDelta
                ret.paymentMode.equals(MODE_UPI, ignoreCase = true) ||
                    ret.paymentMode.equals("ONLINE", ignoreCase = true) -> upiAdj += revDelta
                ret.paymentMode.equals(MODE_KHATA, ignoreCase = true) ||
                    ret.paymentMode.equals("CREDIT", ignoreCase = true) -> creditAdj += revDelta
            }

            for (item in items) {
                val prod = productMap[item.productId]
                val unitCost = prod?.costPrice?.coerceAtLeast(0.0) ?: 0.0
                val lineCost = unitCost * item.quantity.coerceAtLeast(0.0)
                if (isReplacementItem(item)) {
                    cogsAdj += lineCost
                } else {
                    cogsAdj -= lineCost
                }
            }
        }

        return ReturnPnlAdjustment(
            revenueAdjustment = round2(revenueAdj),
            cogsAdjustment = round2(cogsAdj),
            cashAdjustment = round2(cashAdj),
            upiAdjustment = round2(upiAdj),
            creditAdjustment = round2(creditAdj),
            netRefundTotal = round2(netRefundTotal)
        )
    }
}
