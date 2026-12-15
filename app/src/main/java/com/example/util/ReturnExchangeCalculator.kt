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
    val netRefundTotal: Double,    // positive = net refunded out; negative = net extra collected
    val modeAdjustments: Map<String, Double> = emptyMap()
)

enum class BillReturnStatus {
    NONE,
    PARTIAL,
    RETURNED,
    EXCHANGED
}

data class BillReturnAdjustment(
    val status: BillReturnStatus,
    val returnsCount: Int,
    val returnedValue: Double,
    val replacementValue: Double,
    val netRevenueDelta: Double,
    val netCogsDelta: Double,
    val effectiveRevenue: Double,
    val effectiveProfit: Double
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
     * Computes net stock change per productId in base inventory units:
     * +baseQty for returned items (restocked to sellable inventory),
     * -baseQty for replacement items given to customer.
     */
    fun computeStockDeltas(
        returnItems: List<ReturnItem>,
        productMap: Map<String, Product> = emptyMap()
    ): Map<String, Double> {
        val deltas = linkedMapOf<String, Double>()
        for (item in returnItems) {
            val pid = item.productId.trim()
            if (pid.isBlank()) continue
            val qty = item.quantity.coerceAtLeast(0.0)
            if (qty <= EPS) continue
            val prod = productMap[pid]
            val baseMultiplier = if (prod != null) {
                PosCartLogic.toBaseMultiplier(prod, item.unitType)
            } else {
                1.0
            }
            val baseQty = qty * baseMultiplier
            val delta = if (isReplacementItem(item)) -baseQty else baseQty
            deltas[pid] = roundQty((deltas[pid] ?: 0.0) + delta)
        }
        return deltas
    }

    /**
     * Resolves unit cost for a ReturnItem accounting for multi-unit packs, boxes, grams/kg, etc.
     */
    fun resolveReturnItemUnitCost(
        item: ReturnItem,
        product: Product?
    ): Double {
        if (product == null) return 0.0
        return SaleCostCalculator.resolveUnitCost(product, item.unitType).coerceAtLeast(0.0)
    }

    /**
     * Resolves total COGS for a ReturnItem line (unit cost * quantity).
     */
    fun resolveReturnItemLineCost(
        item: ReturnItem,
        product: Product?
    ): Double {
        val qty = item.quantity.coerceAtLeast(0.0)
        if (qty <= EPS) return 0.0
        return resolveReturnItemUnitCost(item, product) * qty
    }

    /**
     * Resolves original COGS for a returned item using the sold [SaleItem] cost recorded at checkout
     * (preserving variant/historical cost even if the product catalog was later edited or deleted),
     * falling back to [resolveReturnItemLineCost].
     */
    fun resolveReturnedItemLineCost(
        item: ReturnItem,
        saleItemsForBill: List<SaleItem>,
        product: Product?
    ): Double {
        val qty = item.quantity.coerceAtLeast(0.0)
        if (qty <= EPS) return 0.0

        val exactMatch = saleItemsForBill.firstOrNull {
            it.productId == item.productId &&
                it.unitType.equals(item.unitType, ignoreCase = true) &&
                (it.totalCost > 0.0 || it.costPrice > 0.0)
        }
        if (exactMatch != null) {
            val unitCost = if (exactMatch.totalCost > 0.0 && exactMatch.quantity > EPS) {
                exactMatch.totalCost / exactMatch.quantity
            } else {
                exactMatch.costPrice
            }
            if (unitCost > 0.0) return unitCost * qty
        }

        val productMatch = saleItemsForBill.firstOrNull {
            it.productId == item.productId && (it.totalCost > 0.0 || it.costPrice > 0.0)
        }
        if (productMatch != null) {
            val matchedUnitCost = if (productMatch.totalCost > 0.0 && productMatch.quantity > EPS) {
                productMatch.totalCost / productMatch.quantity
            } else {
                productMatch.costPrice
            }
            if (matchedUnitCost > 0.0) {
                return if (product != null) {
                    val matchedMult = PosCartLogic.toBaseMultiplier(product, productMatch.unitType).coerceAtLeast(EPS)
                    val itemMult = PosCartLogic.toBaseMultiplier(product, item.unitType).coerceAtLeast(EPS)
                    (matchedUnitCost / matchedMult) * itemMult * qty
                } else {
                    matchedUnitCost * qty
                }
            }
        }

        return resolveReturnItemLineCost(item, product)
    }

    fun resolveReturnItemCogsDelta(
        item: ReturnItem,
        saleItemsForBill: List<SaleItem>,
        product: Product?
    ): Double {
        return if (isReplacementItem(item)) {
            resolveReturnItemLineCost(item, product)
        } else {
            -resolveReturnedItemLineCost(item, saleItemsForBill, product)
        }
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

    fun resolveSignedRefundForReturn(
        ret: SaleReturn,
        items: List<ReturnItem>
    ): Double {
        return when {
            items.isNotEmpty() -> {
                val retVal = items.filterNot { isReplacementItem(it) }.sumOf { it.subtotal }
                val repVal = items.filter { isReplacementItem(it) }.sumOf { it.subtotal }
                round2(retVal - repVal)
            }
            ret.returnedAmount > 0.005 || ret.exchangeAmount > 0.005 -> {
                round2(ret.returnedAmount - ret.exchangeAmount)
            }
            else -> round2(ret.totalRefundAmount)
        }
    }

    internal fun computeSingleReturnCogsDelta(
        ret: SaleReturn,
        items: List<ReturnItem>,
        saleItemsForBill: List<SaleItem>,
        origProductRevenue: Double,
        productMap: Map<String, Product>
    ): Double {
        if (items.isNotEmpty()) {
            return items.sumOf { item ->
                resolveReturnItemCogsDelta(item, saleItemsForBill, productMap[item.productId])
            }
        }
        val origCost = saleItemsForBill.sumOf { PnlCalculations.resolveSaleItemCost(it, productMap) }
        if (origCost <= 0.005 || origProductRevenue <= 0.005) return 0.0

        val isRetExchange = ret.type.equals(TYPE_REPLACE, ignoreCase = true) || ret.exchangeAmount > 0.005
        val signedRefund = resolveSignedRefundForReturn(ret, items)
        val returnedVal = when {
            ret.returnedAmount > 0.005 -> ret.returnedAmount
            !isRetExchange && ret.totalRefundAmount > 0.005 -> ret.totalRefundAmount
            else -> 0.0
        }
        return when {
            !isRetExchange && abs(signedRefund - origProductRevenue) <= 0.05 -> -origCost
            returnedVal > 0.005 -> -(origCost * (returnedVal / origProductRevenue).coerceIn(0.0, 1.0))
            else -> 0.0
        }
    }

    /**
     * Computes period P&L adjustments from returns and exchanges.
     * - Revenue adjusts by -signedRefund (negative for refunds, positive for exchange extra collected)
     * - COGS adjusts by -returnedCost + replacementCost (unit-aware, original SaleItem cost preferred)
     */
    fun computePeriodPnlAdjustment(
        periodReturns: List<SaleReturn>,
        allReturnItems: List<ReturnItem>,
        productMap: Map<String, Product>,
        allSaleItems: List<SaleItem> = emptyList(),
        salesById: Map<String, com.example.data.model.Sale> = emptyMap()
    ): ReturnPnlAdjustment {
        if (periodReturns.isEmpty()) {
            return ReturnPnlAdjustment(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        }

        val itemsByReturnId = allReturnItems.groupBy { it.returnId }
        val saleItemsBySaleId = allSaleItems.groupBy { it.saleId }
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
        val behaviorHistory = com.example.data.store.StoreInfoManager.currentPaymentModeBehaviorHistory
        val modeAdjustments = linkedMapOf<String, Double>()
        var revenueAdj = 0.0
        var cogsAdj = 0.0
        var cashAdj = 0.0
        var upiAdj = 0.0
        var creditAdj = 0.0
        var netRefundTotal = 0.0

        for (ret in periodReturns) {
            val items = itemsByReturnId[ret.id].orEmpty()
            val signedRefund = resolveSignedRefundForReturn(ret, items)

            val revDelta = -signedRefund
            revenueAdj += revDelta
            netRefundTotal += signedRefund

            val canonicalMode = com.example.data.model.PaymentModeRegistry.canonicalStorageKey(
                rawMode = ret.paymentMode,
                configuredModes = configuredModes
            )
            val behavior = com.example.data.model.PaymentModeRegistry.resolveBehavior(
                rawMode = canonicalMode,
                configuredModes = configuredModes,
                behaviorHistory = behaviorHistory
            )
            when (behavior) {
                com.example.data.model.PaymentModeBehavior.CASH_LIKE -> cashAdj += revDelta
                com.example.data.model.PaymentModeBehavior.UPI_LIKE -> upiAdj += revDelta
                com.example.data.model.PaymentModeBehavior.CREDIT -> creditAdj += revDelta
            }
            modeAdjustments[canonicalMode] = round2((modeAdjustments[canonicalMode] ?: 0.0) + revDelta)

            val saleItemsForBill = saleItemsBySaleId[ret.saleId].orEmpty()
            val origRev = salesById[ret.saleId]?.let { PnlCalculations.resolveSaleProductRevenue(it) } ?: 0.0
            cogsAdj += computeSingleReturnCogsDelta(
                ret = ret,
                items = items,
                saleItemsForBill = saleItemsForBill,
                origProductRevenue = origRev,
                productMap = productMap
            )
        }

        return ReturnPnlAdjustment(
            revenueAdjustment = round2(revenueAdj),
            cogsAdjustment = round2(cogsAdj),
            cashAdjustment = round2(cashAdj),
            upiAdjustment = round2(upiAdj),
            creditAdjustment = round2(creditAdj),
            netRefundTotal = round2(netRefundTotal),
            modeAdjustments = modeAdjustments
        )
    }

    /**
     * Computes per-bill net revenue, net profit, and return/exchange status across completed sales.
     */
    fun computeBillReturnAdjustments(
        sales: List<com.example.data.model.Sale>,
        allSaleItems: List<SaleItem>,
        allReturns: List<SaleReturn>,
        allReturnItems: List<ReturnItem>,
        productMap: Map<String, Product>
    ): Map<String, BillReturnAdjustment> {
        val saleItemsBySaleId = allSaleItems.groupBy { it.saleId }
        val returnsBySaleId = allReturns.groupBy { it.saleId }
        val returnItemsByReturnId = allReturnItems.groupBy { it.returnId }

        return sales.associate { sale ->
            val itemsForSale = saleItemsBySaleId[sale.id].orEmpty()
            val originalRevenue = PnlCalculations.resolveSaleRevenue(sale)
            val origProductRevenue = PnlCalculations.resolveSaleProductRevenue(sale)
            val originalProfit = PnlCalculations.calculateBillProfit(sale, itemsForSale, productMap)
            val returnsForSale = returnsBySaleId[sale.id].orEmpty()

            if (returnsForSale.isEmpty()) {
                sale.id to BillReturnAdjustment(
                    status = BillReturnStatus.NONE,
                    returnsCount = 0,
                    returnedValue = 0.0,
                    replacementValue = 0.0,
                    netRevenueDelta = 0.0,
                    netCogsDelta = 0.0,
                    effectiveRevenue = round2(originalRevenue),
                    effectiveProfit = round2(originalProfit)
                )
            } else {
                var retVal = 0.0
                var repVal = 0.0
                var netRevDelta = 0.0
                var netCogsDelta = 0.0
                var hasExchange = false
                val itemsForReturns = mutableListOf<ReturnItem>()

                for (ret in returnsForSale) {
                    val items = returnItemsByReturnId[ret.id].orEmpty()
                    itemsForReturns.addAll(items)
                    val retItems = items.filterNot { isReplacementItem(it) }
                    val repItems = items.filter { isReplacementItem(it) }
                    val isRetExchange = ret.type.equals(TYPE_REPLACE, ignoreCase = true) ||
                        repItems.isNotEmpty() ||
                        ret.exchangeAmount > 0.005
                    if (isRetExchange) {
                        hasExchange = true
                    }
                    val retSum = when {
                        retItems.isNotEmpty() -> retItems.sumOf { it.subtotal }
                        ret.returnedAmount > 0.005 -> ret.returnedAmount
                        !isRetExchange && ret.totalRefundAmount > 0.0 -> ret.totalRefundAmount
                        else -> 0.0
                    }
                    val repSum = when {
                        repItems.isNotEmpty() -> repItems.sumOf { it.subtotal }
                        ret.exchangeAmount > 0.005 -> ret.exchangeAmount
                        else -> 0.0
                    }
                    retVal += retSum
                    repVal += repSum
                    netRevDelta += -resolveSignedRefundForReturn(ret, items)
                    netCogsDelta += computeSingleReturnCogsDelta(
                        ret = ret,
                        items = items,
                        saleItemsForBill = itemsForSale,
                        origProductRevenue = origProductRevenue,
                        productMap = productMap
                    )
                }

                val progress = computeBillReturnProgress(
                    saleId = sale.id,
                    saleItems = itemsForSale,
                    allReturns = returnsForSale,
                    allReturnItems = itemsForReturns
                )
                val status = when {
                    hasExchange -> BillReturnStatus.EXCHANGED
                    progress.isFullyReturned -> BillReturnStatus.RETURNED
                    else -> BillReturnStatus.PARTIAL
                }
                val effRev = round2(originalRevenue + netRevDelta)
                val effProfit = round2(originalProfit + netRevDelta - netCogsDelta)
                sale.id to BillReturnAdjustment(
                    status = status,
                    returnsCount = returnsForSale.size,
                    returnedValue = round2(retVal),
                    replacementValue = round2(repVal),
                    netRevenueDelta = round2(netRevDelta),
                    netCogsDelta = round2(netCogsDelta),
                    effectiveRevenue = effRev,
                    effectiveProfit = effProfit
                )
            }
        }
    }
}
