package com.example.data.ai

import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.util.CategoryMarginStat
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import com.example.util.PnlTimeRange
import com.example.util.PosCartLogic
import com.example.util.ProductMarginCalculator
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Deterministic, zero-network local rule-based business advisor used when Gemini
 * fails (billing, quota, offline, or auth/no-key). Produces markdown formatted for
 * [com.example.ui.screens.pnl.AiAdvisorMarkdownContent].
 */
object LocalBusinessAdvisorGenerator {

    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val LOW_MARGIN_THRESHOLD_PCT = 8.0
    private const val PRICE_CHECK_MARGIN_THRESHOLD_PCT = 5.0
    private const val MAX_LIST_ITEMS = 5
    private const val MAX_ACTION_BULLETS = 3

    private val OFFLINE_FALLBACK_MESSAGE_PHRASES = listOf(
        "billing",
        "quota",
        "credit",
        "payment",
        "402",
        "free tier",
        "plan",
        "api key",
        "key problem",
        "offline",
        "no internet",
        "too many requests"
    )

    fun shouldUseOfflineSmartSummary(error: AiAdvisorUiState.Error): Boolean {
        return when (error.kind) {
            AiAdvisorErrorKind.QUOTA_OR_BILLING,
            AiAdvisorErrorKind.RATE_LIMIT,
            AiAdvisorErrorKind.AUTH,
            AiAdvisorErrorKind.APP_CHECK,
            AiAdvisorErrorKind.NETWORK,
            AiAdvisorErrorKind.TIMEOUT,
            AiAdvisorErrorKind.SERVICE_CONFIG -> true
            AiAdvisorErrorKind.HIGH_DEMAND,
            AiAdvisorErrorKind.MODEL_NOT_FOUND,
            AiAdvisorErrorKind.GENERAL -> {
                val lower = error.message.lowercase(Locale.ROOT)
                OFFLINE_FALLBACK_MESSAGE_PHRASES.any { it in lower } || "resting" in lower || "বিশ্রামে" in error.message
            }
        }
    }

    /**
     * Converts raw stored unit names to plural-safe short labels ("pcs", "kg", "pkt", etc.).
     */
    fun normalizeShortUnit(rawUnit: String?): String {
        val trimmed = rawUnit?.trim().orEmpty()
        if (trimmed.isEmpty()) return "pcs"
        return when (trimmed.lowercase(Locale.ROOT)) {
            "piece", "pieces", "pc", "pcs", "unit", "units", "পিস", "টা", "টি" -> "pcs"
            "kg", "kgs", "kilogram", "kilograms", "কেজি" -> "kg"
            "g", "gm", "gms", "gram", "grams", "গ্রাম" -> "g"
            "pkt", "pkts", "packet", "packets", "pack", "packs", "প্যাকেট" -> "pkt"
            "l", "lt", "ltr", "ltrs", "liter", "liters", "litre", "litres", "লিটার" -> "L"
            "ml", "milliliter", "millilitre", "মিলি" -> "ml"
            "box", "boxes", "বক্স" -> "box"
            "btl", "bottle", "bottles", "বোতল" -> "btl"
            "jar", "jars" -> "jar"
            "bag", "bags" -> "bag"
            "doz", "dozen", "ডজন" -> "doz"
            else -> trimmed
        }
    }

    /**
     * Rounds kg/L to 1 decimal place and discrete units (pcs, pkt, etc.) to whole numbers.
     */
    fun formatQtyForUnit(qty: Double, shortUnit: String): String {
        val clean = qty.coerceAtLeast(0.0)
        return when (shortUnit) {
            "kg", "L" -> String.format(Locale.US, "%.1f", clean)
            else -> clean.roundToInt().toString()
        }
    }

    private data class LowStockSpeedItem(
        val product: Product,
        val displayName: String,
        val shortUnit: String,
        val soldLast7Days: Double
    )

    private data class SlowMoverItem(
        val product: Product,
        val displayName: String,
        val shortUnit: String,
        val tiedValue: Double
    )

    private data class LowMarginCandidate(
        val name: String,
        val marginPct: Double
    )

    fun generate(
        snapshot: PnlSnapshot,
        products: List<Product>,
        sales: List<Sale>,
        allSaleItems: List<SaleItem>,
        saleReturns: List<SaleReturn> = emptyList(),
        allReturnItems: List<ReturnItem> = emptyList(),
        isBn: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val activeProducts = products.filter { !it.isDeleted }
        val productById = activeProducts.associateBy { it.id }

        val completedSales = sales.filter { sale ->
            !sale.isDeleted &&
                !sale.isHeld &&
                !sale.paymentMode.equals("HOLD", ignoreCase = true)
        }
        val completedSalesById = completedSales.associateBy { it.id }

        val periodStartMs = when (snapshot.period) {
            PnlTimeRange.TODAY -> PnlCalculations.startOfTodayMillis(nowMillis)
            PnlTimeRange.THIS_WEEK -> PnlCalculations.startOfWeekMillis(nowMillis)
            PnlTimeRange.THIS_MONTH -> PnlCalculations.startOfMonthMillis(nowMillis)
            PnlTimeRange.ALL_TIME -> Long.MIN_VALUE
        }
        val filteredReturns = saleReturns.filter { it.datetime >= periodStartMs }

        val categoryStats = PnlCalculations.computeCategoryMarginStats(
            filteredSales = snapshot.filteredSales,
            allSaleItems = allSaleItems,
            filteredReturns = filteredReturns,
            allReturnItems = allReturnItems,
            products = activeProducts,
            isBn = isBn,
            allSalesById = completedSalesById
        ).filter { it.sales > 0.0 }

        // 7-day sales speed per product (base units)
        val sevenDaysAgo = nowMillis - (7L * DAY_MS)
        val saleIds7d = completedSales
            .asSequence()
            .filter { it.datetime >= sevenDaysAgo }
            .map { it.id }
            .toHashSet()

        val soldQty7dByProduct = HashMap<String, Double>()
        for (item in allSaleItems) {
            if (item.saleId in saleIds7d && item.quantity > 0.0) {
                val prod = productById[item.productId]
                val baseQty = item.quantity * (prod?.let { PosCartLogic.toBaseMultiplier(it, item.unitType) } ?: 1.0)
                soldQty7dByProduct[item.productId] = (soldQty7dByProduct[item.productId] ?: 0.0) + baseQty
            }
        }

        // All low-stock items sorted by 7-day sales speed descending
        val allLowStock = activeProducts
            .asSequence()
            .filter { com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(it) }
            .map { prod ->
                LowStockSpeedItem(
                    product = prod,
                    displayName = displayNameOf(prod, isBn),
                    shortUnit = normalizeShortUnit(prod.unitType),
                    soldLast7Days = soldQty7dByProduct[prod.id] ?: 0.0
                )
            }
            .sortedWith(
                compareByDescending<LowStockSpeedItem> { it.soldLast7Days }
                    .thenBy { it.product.currentStock }
                    .thenBy { it.displayName.lowercase(Locale.ROOT) }
            )
            .toList()

        val outOfStockSold7d = allLowStock.filter { it.product.currentStock <= 0.0 && it.soldLast7Days > 0.0 }

        // 30-day slow movers: stocked products with zero sales in last 30 days
        val thirtyDaysAgo = nowMillis - (30L * DAY_MS)
        val saleIds30d = completedSales
            .asSequence()
            .filter { it.datetime >= thirtyDaysAgo }
            .map { it.id }
            .toHashSet()

        val soldProductIds30d = HashSet<String>()
        for (item in allSaleItems) {
            if (item.saleId in saleIds30d && item.quantity > 0.0) {
                soldProductIds30d.add(item.productId)
            }
        }

        val allSlowMovers = activeProducts
            .asSequence()
            .filter { it.currentStock > 0.0 && it.id !in soldProductIds30d }
            .map { prod ->
                val unitVal = if (prod.costPrice > 0.0) prod.costPrice else prod.sellingPrice.coerceAtLeast(0.0)
                SlowMoverItem(
                    product = prod,
                    displayName = displayNameOf(prod, isBn),
                    shortUnit = normalizeShortUnit(prod.unitType),
                    tiedValue = prod.currentStock * unitVal
                )
            }
            .sortedWith(
                compareByDescending<SlowMoverItem> { it.tiedValue }
                    .thenByDescending { it.product.currentStock }
                    .thenBy { it.displayName.lowercase(Locale.ROOT) }
            )
            .toList()

        val priceCheckCandidate = findLowMarginCandidate(
            snapshot = snapshot,
            categoryStats = categoryStats,
            activeProducts = activeProducts,
            isBn = isBn
        )

        val sb = StringBuilder()

        // 1) Do this today (max 3 bullets, action list first)
        appendDoThisTodaySection(
            sb = sb,
            outOfStockSold7d = outOfStockSold7d,
            topLowStockFallback = allLowStock.firstOrNull(),
            priceCheckCandidate = priceCheckCandidate,
            biggestSlowMover = allSlowMovers.firstOrNull(),
            isBn = isBn
        )

        // 2) Profit health
        sb.appendLine()
        appendProfitHealthSection(
            sb = sb,
            snapshot = snapshot,
            categoryStats = categoryStats,
            activeProducts = activeProducts,
            isBn = isBn
        )

        // 3) Low stock (max 5 items + "+N more")
        sb.appendLine()
        appendLowStockSection(
            sb = sb,
            allLowStock = allLowStock,
            isBn = isBn
        )

        // 4) Slow movers (max 5 items + "+N more")
        sb.appendLine()
        appendSlowMoversSection(
            sb = sb,
            allSlowMovers = allSlowMovers,
            isBn = isBn
        )

        return sb.toString().trim()
    }

    private fun appendDoThisTodaySection(
        sb: StringBuilder,
        outOfStockSold7d: List<LowStockSpeedItem>,
        topLowStockFallback: LowStockSpeedItem?,
        priceCheckCandidate: LowMarginCandidate?,
        biggestSlowMover: SlowMoverItem?,
        isBn: Boolean
    ) {
        sb.appendLine(if (isBn) "### (১) আজ করণীয়" else "### (1) Do this today")

        val reorderBullets = mutableListOf<String>()
        val otherBullets = mutableListOf<String>()

        if (priceCheckCandidate != null) {
            val pct = formatPct(priceCheckCandidate.marginPct)
            otherBullets.add(
                if (isBn) "* ${priceCheckCandidate.name}-এর দাম যাচাই করুন - মার্জিন মাত্র $pct%"
                else "* Check price of ${priceCheckCandidate.name} - margin only $pct%"
            )
        }

        if (biggestSlowMover != null) {
            val valText = formatInr(biggestSlowMover.tiedValue)
            otherBullets.add(
                if (isBn) "* ${biggestSlowMover.displayName} আর অর্ডার করবেন না - $valText আটকে আছে, ৩০ দিনে বিক্রি নেই"
                else "* Don't reorder ${biggestSlowMover.displayName} - $valText tied up, no sales in 30 days"
            )
        }

        val reorderSlots = (MAX_ACTION_BULLETS - otherBullets.size).coerceAtLeast(1)
        for (item in outOfStockSold7d.take(reorderSlots)) {
            val soldStr = "${formatQtyForUnit(item.soldLast7Days, item.shortUnit)} ${item.shortUnit}"
            reorderBullets.add(
                if (isBn) "* ${item.displayName} রিঅর্ডার করুন - ৭ দিনে বিক্রি $soldStr, স্টক 0"
                else "* Reorder ${item.displayName} - sold $soldStr in 7 days, stock 0"
            )
        }

        val combined = (reorderBullets + otherBullets).take(MAX_ACTION_BULLETS).toMutableList()

        if (combined.isEmpty()) {
            if (topLowStockFallback != null) {
                val leftStr = if (topLowStockFallback.product.currentStock <= 0.0) {
                    if (isBn) "স্টক 0" else "stock 0"
                } else {
                    val qty = formatQtyForUnit(topLowStockFallback.product.currentStock, topLowStockFallback.shortUnit)
                    if (isBn) "$qty ${topLowStockFallback.shortUnit} বাকি" else "$qty ${topLowStockFallback.shortUnit} left"
                }
                val soldStr = "${formatQtyForUnit(topLowStockFallback.soldLast7Days, topLowStockFallback.shortUnit)} ${topLowStockFallback.shortUnit}"
                combined.add(
                    if (isBn) "* ${topLowStockFallback.displayName} রিঅর্ডার করুন - ৭ দিনে বিক্রি $soldStr, $leftStr"
                    else "* Reorder ${topLowStockFallback.displayName} - sold $soldStr in 7 days, $leftStr"
                )
            } else {
                combined.add(
                    if (isBn) "* দোকান ভালো চলছে - আজ জরুরি স্টক বা মার্জিন সতর্কতা নেই।"
                    else "* Store looks healthy - no urgent stock or margin alerts today."
                )
            }
        }

        for (bullet in combined) {
            sb.appendLine(bullet)
        }
    }

    private fun appendProfitHealthSection(
        sb: StringBuilder,
        snapshot: PnlSnapshot,
        categoryStats: List<CategoryMarginStat>,
        activeProducts: List<Product>,
        isBn: Boolean
    ) {
        sb.appendLine(if (isBn) "### (২) লাভের স্বাস্থ্য" else "### (2) Profit Health")

        val revText = formatInr(snapshot.totalRevenue)
        val profitText = formatInr(snapshot.netProfit)
        val marginText = formatPct(snapshot.netMarginPct)
        val hasActivity = snapshot.totalRevenue > 0.0 || snapshot.completedSalesCount > 0

        if (isBn) {
            val baseLine = "* সারাংশ: বিক্রি $revText, নিট লাভ $profitText, মার্জিন $marginText% (${snapshot.completedSalesCount} বিল)।"
            if (hasActivity && snapshot.netMarginPct < LOW_MARGIN_THRESHOLD_PCT) {
                sb.appendLine("$baseLine আজকের মার্জিন কম।")
            } else {
                sb.appendLine(baseLine)
            }
        } else {
            val baseLine = "* Overview: Revenue $revText, Net Profit $profitText, Margin $marginText% (${snapshot.completedSalesCount} bills)."
            if (hasActivity && snapshot.netMarginPct < LOW_MARGIN_THRESHOLD_PCT) {
                sb.appendLine("$baseLine Margin is low today.")
            } else {
                sb.appendLine(baseLine)
            }
        }

        val resolvedCategories = categoryStats.ifEmpty {
            computeCatalogCategoryMargins(activeProducts, isBn)
        }
        val fromCatalogFallback = categoryStats.isEmpty() && resolvedCategories.isNotEmpty()

        if (resolvedCategories.isNotEmpty()) {
            val best = resolvedCategories.maxByOrNull { it.marginPct }!!
            val worst = resolvedCategories.minByOrNull { it.marginPct }!!
            if (resolvedCategories.size >= 2 && best.name != worst.name) {
                if (isBn) {
                    val label = if (fromCatalogFallback) "ক্যাটাগরি মার্জিন (ক্যাটালগ)" else "ক্যাটাগরি মার্জিন"
                    sb.appendLine("* $label: সেরা ${best.name} (${formatPct(best.marginPct)}%), সবচেয়ে কম ${worst.name} (${formatPct(worst.marginPct)}%)।")
                } else {
                    val label = if (fromCatalogFallback) "Category Margins (Catalog)" else "Category Margins"
                    sb.appendLine("* $label: Best is ${best.name} (${formatPct(best.marginPct)}%), worst is ${worst.name} (${formatPct(worst.marginPct)}%).")
                }
            } else {
                if (isBn) {
                    sb.appendLine("* ক্যাটাগরি মার্জিন: ${best.name} (${formatPct(best.marginPct)}%)।")
                } else {
                    sb.appendLine("* Category Margin: ${best.name} (${formatPct(best.marginPct)}%).")
                }
            }
        } else {
            sb.appendLine(
                if (isBn) "* ক্যাটাগরি মার্জিন: এই সময়ের কোনো ক্যাটাগরি বিক্রির তথ্য নেই।"
                else "* Category Margins: No category sales recorded for this period yet."
            )
        }
    }

    private fun appendLowStockSection(
        sb: StringBuilder,
        allLowStock: List<LowStockSpeedItem>,
        isBn: Boolean
    ) {
        sb.appendLine(if (isBn) "### (৩) কম স্টক" else "### (3) Low Stock")
        if (allLowStock.isEmpty()) {
            sb.appendLine(
                if (isBn) "* স্টক ভালো আছে: বর্তমানে কোনো পণ্য কম স্টকের সীমার নিচে নেই।"
                else "* Stock healthy: No items are currently below their low-stock threshold."
            )
            return
        }
        val top5 = allLowStock.take(MAX_LIST_ITEMS)
        for (entry in top5) {
            val unit = entry.shortUnit
            val soldStr = "${formatQtyForUnit(entry.soldLast7Days, unit)} $unit"
            if (entry.product.currentStock <= 0.0) {
                if (isBn) {
                    sb.appendLine("* ${entry.displayName}: **OUT OF STOCK** (৭ দিনে বিক্রি $soldStr)")
                } else {
                    sb.appendLine("* ${entry.displayName}: **OUT OF STOCK** (sold $soldStr in 7 days)")
                }
            } else {
                val stockQty = formatQtyForUnit(entry.product.currentStock, unit)
                if (isBn) {
                    sb.appendLine("* ${entry.displayName}: $stockQty $unit বাকি (৭ দিনে বিক্রি $soldStr)")
                } else {
                    sb.appendLine("* ${entry.displayName}: $stockQty $unit left (sold $soldStr in 7 days)")
                }
            }
        }
        val extraCount = allLowStock.size - top5.size
        if (extraCount > 0) {
            sb.appendLine(if (isBn) "+$extraCount আরও" else "+$extraCount more")
        }
    }

    private fun appendSlowMoversSection(
        sb: StringBuilder,
        allSlowMovers: List<SlowMoverItem>,
        isBn: Boolean
    ) {
        sb.appendLine(if (isBn) "### (৪) ধীরগতির পণ্য" else "### (4) Slow Movers")
        if (allSlowMovers.isEmpty()) {
            sb.appendLine(
                if (isBn) "* ভালো ঘূর্ণন: স্টকে থাকা সব পণ্যের গত ৩০ দিনে বিক্রি হয়েছে।"
                else "* Good turnover: All stocked items had sales in the last 30 days."
            )
            return
        }
        val top5 = allSlowMovers.take(MAX_LIST_ITEMS)
        for (item in top5) {
            val qtyStr = "${formatQtyForUnit(item.product.currentStock, item.shortUnit)} ${item.shortUnit}"
            if (item.tiedValue > 0.0) {
                val valStr = formatInr(item.tiedValue)
                if (isBn) {
                    sb.appendLine("* ${item.displayName}: স্টকে $qtyStr ($valStr আটকে আছে)")
                } else {
                    sb.appendLine("* ${item.displayName}: $qtyStr in stock ($valStr tied up)")
                }
            } else {
                if (isBn) {
                    sb.appendLine("* ${item.displayName}: স্টকে $qtyStr")
                } else {
                    sb.appendLine("* ${item.displayName}: $qtyStr in stock")
                }
            }
        }
        val extraCount = allSlowMovers.size - top5.size
        if (extraCount > 0) {
            sb.appendLine(if (isBn) "+$extraCount আরও" else "+$extraCount more")
        }
    }

    private fun findLowMarginCandidate(
        snapshot: PnlSnapshot,
        categoryStats: List<CategoryMarginStat>,
        activeProducts: List<Product>,
        isBn: Boolean
    ): LowMarginCandidate? {
        val productById = activeProducts.associateBy { it.id }

        // Evaluate actual normalized catalog product margins for items sold in the period first
        val soldProductCandidates = snapshot.biSummary.productAnalytics
            .asSequence()
            .filter { it.qtySold > 0.0 && it.revenue > 0.0 }
            .mapNotNull { stat ->
                val prod = productById[stat.productId]
                if (prod != null) {
                    val res = ProductMarginCalculator.calculateProductMargin(prod, logNegative = true) ?: return@mapNotNull null
                    if (res.marginPercent < PRICE_CHECK_MARGIN_THRESHOLD_PCT) {
                        LowMarginCandidate(name = displayNameOf(prod, isBn), marginPct = res.marginPercent)
                    } else null
                } else if (stat.marginPct < PRICE_CHECK_MARGIN_THRESHOLD_PCT) {
                    LowMarginCandidate(name = stat.name, marginPct = stat.marginPct)
                } else null
            }

        val lowMarginCategories = categoryStats
            .asSequence()
            .filter { it.sales > 0.0 && it.marginPct < PRICE_CHECK_MARGIN_THRESHOLD_PCT }
            .map { LowMarginCandidate(name = it.name, marginPct = it.marginPct) }

        val periodCandidate = (soldProductCandidates + lowMarginCategories)
            .minByOrNull { it.marginPct }
        if (periodCandidate != null) {
            return periodCandidate
        }

        // Fallback to active catalog products priced with corrected margin < 5%
        return activeProducts
            .asSequence()
            .mapNotNull { prod ->
                val res = ProductMarginCalculator.calculateProductMargin(prod, logNegative = true) ?: return@mapNotNull null
                LowMarginCandidate(
                    name = displayNameOf(prod, isBn),
                    marginPct = res.marginPercent
                )
            }
            .filter { it.marginPct < PRICE_CHECK_MARGIN_THRESHOLD_PCT }
            .minByOrNull { it.marginPct }
    }

    internal fun computeCatalogCategoryMargins(
        activeProducts: List<Product>,
        isBn: Boolean
    ): List<CategoryMarginStat> {
        val uncategorized = if (isBn) "অন্যান্য" else "Uncategorized"
        val priced = activeProducts.mapNotNull { prod ->
            ProductMarginCalculator.calculateProductMargin(prod)?.let { prod to it }
        }
        if (priced.isEmpty()) return emptyList()

        return priced
            .groupBy { it.first.category.trim().ifBlank { uncategorized } }
            .map { (catName, items) ->
                val totalSelling = items.sumOf { it.second.normalizedPricePerBaseUnit }
                val totalCost = items.sumOf { it.second.normalizedCostPerBaseUnit }
                val profit = totalSelling - totalCost
                val marginPct = ProductMarginCalculator.calculateMarginFromTotals(totalSelling, totalCost)
                CategoryMarginStat(
                    name = catName,
                    sales = totalSelling,
                    cost = totalCost,
                    profit = profit,
                    marginPct = marginPct,
                    salesSharePct = 0.0,
                    qty = items.size.toDouble()
                )
            }
    }

    private fun displayNameOf(product: Product, isBn: Boolean): String =
        if (isBn && product.nameBn.isNotBlank()) product.nameBn
        else product.nameEn.ifBlank { product.nameBn.ifBlank { product.id } }

    private fun formatInr(amount: Double): String {
        val sign = if (amount < 0.0) "-" else ""
        val absVal = kotlin.math.abs(amount)
        return if (absVal >= 100.0) {
            "${sign}₹${String.format(Locale.US, "%,.0f", absVal)}"
        } else {
            "${sign}₹${String.format(Locale.US, "%.2f", absVal)}"
        }
    }

    private fun formatPct(pct: Double): String = String.format(Locale.US, "%.1f", pct)
}
