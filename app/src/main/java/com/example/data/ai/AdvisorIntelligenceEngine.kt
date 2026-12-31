package com.example.data.ai

import com.example.data.model.Customer
import com.example.data.model.Expense
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.StockOutEntry
import com.example.util.CategoryMarginStat
import com.example.util.ExpenseDateUtils
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import com.example.util.PnlTimeRange
import com.example.util.PosCartLogic
import com.example.util.ProductMarginCalculator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class AnomalySeverity { INFO, WARNING, CRITICAL }

enum class AdvisorActionType { RESTOCK, PRICE_CHECK, CLEAR_SLOW_MOVER }

data class PeriodComparisonDelta(
    val comparisonLabel: String,
    val previousRevenue: Double,
    val previousNetProfit: Double,
    val previousMarginPct: Double,
    val previousExpenses: Double,
    val revenueDeltaPct: Double?,
    val profitDelta: Double,
    val marginDeltaPts: Double,
    val expenseDelta: Double,
    val hasPreviousData: Boolean,
    val isPartialDay: Boolean = false,
    val isMorningPartialDay: Boolean = false,
    val currentComparableProfit: Double = 0.0,
    val isGrossProfitComparison: Boolean = false,
    val hasMarginDelta: Boolean = true
)

data class AdvisorAnomaly(
    val id: String,
    val title: String,
    val detail: String,
    val severity: AnomalySeverity
)

data class AdvisorActionItem(
    val id: String,
    val type: AdvisorActionType,
    val productId: String?,
    val product: Product?,
    val title: String,
    val detail: String,
    val actionLabel: String,
    val badgeText: String,
    val isUrgent: Boolean
)

data class RestockRecommendation(
    val product: Product,
    val displayName: String,
    val shortUnit: String,
    val currentStock: Double,
    val isOutOfStock: Boolean,
    val soldLast7Days: Double,
    val soldLast30Days: Double,
    val suggestedBuyQty: Double,
    val estimatedCost: Double?
) {
    val hasCostPrice: Boolean get() = estimatedCost != null
}

data class SlowMoverInsight(
    val product: Product,
    val displayName: String,
    val shortUnit: String,
    val currentStock: Double,
    val tiedCapital: Double
)

data class AdvisorChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val isOfflineFallback: Boolean = false,
    val fallbackNote: String? = null,
    val technicalDetails: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class AdvisorIntelligenceReport(
    val periodComparison: PeriodComparisonDelta?,
    val last7DayAvgMarginPct: Double?,
    val anomalies: List<AdvisorAnomaly>,
    val actionCards: List<AdvisorActionItem>,
    val bestCategory: CategoryMarginStat?,
    val worstCategory: CategoryMarginStat?,
    val restockItems: List<RestockRecommendation>,
    val totalRestockBudget: Double,
    val missingCostPriceCount: Int,
    val outOfStockFastCount: Int,
    val slowMovers: List<SlowMoverInsight>,
    val totalSlowMoverCapital: Double,
    val suggestedQuestions: List<String>,
    val offlineBriefingMarkdown: String,
    val totalLowStockCount: Int = restockItems.size,
    val lowStockNeverSoldCount: Int = 0,
    val liveTeaser: String = "",
    val topCategories: List<CategoryMarginStat> = emptyList(),
    val bottomCategories: List<CategoryMarginStat> = emptyList()
)

/**
 * Pure local intelligence engine backing the upgraded AI Business Advisor:
 * - Fair period-over-period comparisons (same time of day) & store-baseline anomaly alerts
 * - Actionable "Do This Today" cards with direct product bindings
 * - Velocity-based restock quantities (capped at 60d cover, unit-converted cost) & ₹ budget estimator
 * - Instant offline Q&A matcher when Gemini is offline or rate-limited
 */
object AdvisorIntelligenceEngine {

    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val RESTOCK_COVER_DAYS = 14.0
    private const val MAX_RESTOCK_COVER_DAYS = 60.0
    private const val MARGIN_DROP_BELOW_7D_PTS = 1.5
    private const val REVENUE_DIP_THRESHOLD_PCT = 20.0
    private const val EXPENSE_SPIKE_THRESHOLD_RATIO = 0.30
    private const val PRICE_CHECK_MARGIN_PCT = 5.0
    private const val MORNING_CUTOFF_HOUR = 12

    fun buildReport(
        snapshot: PnlSnapshot,
        products: List<Product>,
        sales: List<Sale>,
        allSaleItems: List<SaleItem>,
        saleReturns: List<SaleReturn> = emptyList(),
        allReturnItems: List<ReturnItem> = emptyList(),
        expenses: List<Expense> = emptyList(),
        stockOutEntries: List<StockOutEntry> = emptyList(),
        customers: List<Customer> = emptyList(),
        isBn: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): AdvisorIntelligenceReport {
        val activeProducts = products.filter { !it.isDeleted }
        val productById = activeProducts.associateBy { it.id }

        val completedSales = sales.filter { sale ->
            !sale.isDeleted &&
                !sale.isHeld &&
                !sale.paymentMode.equals("HOLD", ignoreCase = true)
        }
        val completedSalesById = completedSales.associateBy { it.id }

        // 1. Fair period-over-period comparison (up to same time of day)
        val periodComparison = computePeriodComparison(
            snapshot = snapshot,
            completedSales = completedSales,
            completedSalesById = completedSalesById,
            allSaleItems = allSaleItems,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            products = activeProducts,
            expenses = expenses,
            stockOutEntries = stockOutEntries,
            isBn = isBn,
            nowMillis = nowMillis
        )

        // 1b. Store's own last-7-day average margin baseline (prior 7 full days before today)
        val last7DayAvgMarginPct = computeLast7DayAverageMargin(
            completedSales = completedSales,
            completedSalesById = completedSalesById,
            allSaleItems = allSaleItems,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            products = activeProducts,
            expenses = expenses,
            stockOutEntries = stockOutEntries,
            nowMillis = nowMillis
        )

        // 2. Category margins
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

        val resolvedCategories = categoryStats.ifEmpty {
            LocalBusinessAdvisorGenerator.computeCatalogCategoryMargins(activeProducts, isBn)
        }
        val bestCategory = resolvedCategories.maxByOrNull { it.marginPct }
        val worstCategory = resolvedCategories.minByOrNull { it.marginPct }
            ?.takeIf { bestCategory == null || it.name != bestCategory.name }

        val topCategories = resolvedCategories
            .sortedWith(
                compareByDescending<CategoryMarginStat> { it.sales }
                    .thenByDescending { it.profit }
                    .thenByDescending { it.marginPct }
            )
            .take(5)
        val topCategoryNames = topCategories.map { it.name }.toHashSet()
        val bottomCategories = resolvedCategories
            .sortedWith(
                compareBy<CategoryMarginStat> { it.marginPct }
                    .thenBy { it.profit }
                    .thenBy { it.sales }
            )
            .let { sortedBottom ->
                val distinctBottom = sortedBottom.filter { it.name !in topCategoryNames }
                (if (distinctBottom.isNotEmpty()) distinctBottom else sortedBottom).take(3)
            }

        // 3. 7-day & 30-day product sales velocity (converted cleanly to product's base unit)
        val sevenDaysAgo = nowMillis - (7L * DAY_MS)
        val thirtyDaysAgo = nowMillis - (30L * DAY_MS)
        val saleIds7d = HashSet<String>()
        val saleIds30d = HashSet<String>()
        for (sale in completedSales) {
            if (sale.datetime >= thirtyDaysAgo) {
                saleIds30d.add(sale.id)
                if (sale.datetime >= sevenDaysAgo) {
                    saleIds7d.add(sale.id)
                }
            }
        }

        val sold7dByProduct = HashMap<String, Double>()
        val sold30dByProduct = HashMap<String, Double>()
        for (item in allSaleItems) {
            if (item.quantity <= 0.0) continue
            if (item.saleId !in saleIds30d) continue
            val prod = productById[item.productId]
            val baseQty = item.quantity * (prod?.let { unitToBaseMultiplier(it, item.unitType) } ?: 1.0)
            sold30dByProduct[item.productId] = (sold30dByProduct[item.productId] ?: 0.0) + baseQty
            if (item.saleId in saleIds7d) {
                sold7dByProduct[item.productId] = (sold7dByProduct[item.productId] ?: 0.0) + baseQty
            }
        }

        // 4. Velocity-based Restock Recommendations & Budget
        //    - Skip items with zero sales in the last 30 days
        //    - Cap target cover at 60 days of stock
        //    - Exclude missing costPrice items from ₹ budget (estimatedCost = null, never ₹0)
        val restockItems = activeProducts
            .asSequence()
            .filter { prod ->
                com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(prod) &&
                    (sold30dByProduct[prod.id] ?: 0.0) > 0.0
            }
            .mapNotNull { prod ->
                val shortUnit = LocalBusinessAdvisorGenerator.normalizeShortUnit(prod.unitType)
                val sold7d = sold7dByProduct[prod.id] ?: 0.0
                val sold30d = sold30dByProduct[prod.id] ?: 0.0
                val suggestedQty = computeSuggestedBuyQty(
                    product = prod,
                    shortUnit = shortUnit,
                    sold7d = sold7d,
                    sold30d = sold30d
                )
                if (suggestedQty <= 0.0) return@mapNotNull null

                val estimatedCost = estimateRestockCost(
                    product = prod,
                    qty = suggestedQty,
                    qtyUnit = prod.unitType
                )
                RestockRecommendation(
                    product = prod,
                    displayName = displayNameOf(prod, isBn),
                    shortUnit = shortUnit,
                    currentStock = prod.currentStock.coerceAtLeast(0.0),
                    isOutOfStock = prod.currentStock <= 0.0,
                    soldLast7Days = sold7d,
                    soldLast30Days = sold30d,
                    suggestedBuyQty = suggestedQty,
                    estimatedCost = estimatedCost
                )
            }
            .sortedWith(
                compareByDescending<RestockRecommendation> { it.isOutOfStock && it.soldLast7Days > 0.0 }
                    .thenByDescending { it.soldLast7Days }
                    .thenByDescending { it.soldLast30Days }
                    .thenBy { it.currentStock }
                    .thenBy { it.displayName.lowercase(Locale.ROOT) }
            )
            .toList()

        val totalRestockBudget = restockItems.mapNotNull { it.estimatedCost }.sum()
        val missingCostPriceCount = restockItems.count { it.estimatedCost == null }
        val outOfStockFastCount = restockItems.count { it.isOutOfStock && it.soldLast7Days > 0.0 }
        val totalLowStockCount = activeProducts.count { com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(it) }
        val lowStockNeverSoldCount = (totalLowStockCount - restockItems.size).coerceAtLeast(0)

        // 5. 30-day Slow Movers
        val slowMovers = activeProducts
            .asSequence()
            .filter { it.currentStock > 0.0 && (sold30dByProduct[it.id] ?: 0.0) <= 0.0 }
            .map { prod ->
                val unitVal = if (prod.costPrice > 0.0) prod.costPrice else prod.sellingPrice.coerceAtLeast(0.0)
                SlowMoverInsight(
                    product = prod,
                    displayName = displayNameOf(prod, isBn),
                    shortUnit = LocalBusinessAdvisorGenerator.normalizeShortUnit(prod.unitType),
                    currentStock = prod.currentStock,
                    tiedCapital = prod.currentStock * unitVal
                )
            }
            .sortedWith(
                compareByDescending<SlowMoverInsight> { it.tiedCapital }
                    .thenByDescending { it.currentStock }
                    .thenBy { it.displayName.lowercase(Locale.ROOT) }
            )
            .toList()

        val totalSlowMoverCapital = slowMovers.sumOf { it.tiedCapital }

        // 6. Anomalies (store-baseline 7d margin, >20% rev dip with morning guard, >30% expense spike)
        val anomalies = buildAnomalies(
            snapshot = snapshot,
            comparison = periodComparison,
            last7DayAvgMarginPct = last7DayAvgMarginPct,
            outOfStockFastCount = outOfStockFastCount,
            isBn = isBn
        )

        // 7. Interactive Action Cards (Top 3)
        val actionCards = buildActionCards(
            snapshot = snapshot,
            activeProducts = activeProducts,
            productById = productById,
            restockItems = restockItems,
            slowMovers = slowMovers,
            isBn = isBn
        )

        // 8. Contextual Suggested Q&A Prompts
        val suggestedQuestions = buildSuggestedQuestions(
            snapshot = snapshot,
            anomalies = anomalies,
            totalRestockBudget = totalRestockBudget,
            customers = customers,
            isBn = isBn
        )

        // 9. Clean local briefing markdown (used for Share Advice when no AI Boost active)
        val offlineBriefingMarkdown = LocalBusinessAdvisorGenerator.generate(
            snapshot = snapshot,
            products = activeProducts,
            sales = sales,
            allSaleItems = allSaleItems,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            isBn = isBn,
            nowMillis = nowMillis
        )

        val liveTeaser = buildLiveTeaser(
            snapshot = snapshot,
            actionCards = actionCards,
            restockItems = restockItems,
            outOfStockFastCount = outOfStockFastCount,
            totalRestockBudget = totalRestockBudget,
            slowMovers = slowMovers,
            totalSlowMoverCapital = totalSlowMoverCapital,
            isBn = isBn
        )

        return AdvisorIntelligenceReport(
            periodComparison = periodComparison,
            last7DayAvgMarginPct = last7DayAvgMarginPct,
            anomalies = anomalies,
            actionCards = actionCards,
            bestCategory = bestCategory,
            worstCategory = worstCategory,
            restockItems = restockItems,
            totalRestockBudget = totalRestockBudget,
            missingCostPriceCount = missingCostPriceCount,
            outOfStockFastCount = outOfStockFastCount,
            slowMovers = slowMovers,
            totalSlowMoverCapital = totalSlowMoverCapital,
            suggestedQuestions = suggestedQuestions,
            offlineBriefingMarkdown = offlineBriefingMarkdown,
            totalLowStockCount = totalLowStockCount,
            lowStockNeverSoldCount = lowStockNeverSoldCount,
            liveTeaser = liveTeaser,
            topCategories = topCategories,
            bottomCategories = bottomCategories
        )
    }

    /**
     * Converts a quantity expressed in [rawUnit] into the product's base stock/cost unit
     * ([Product.unitType]). Delegates to [ProductMarginCalculator.unitToBaseMultiplier].
     */
    fun unitToBaseMultiplier(product: Product, rawUnit: String?): Double =
        ProductMarginCalculator.unitToBaseMultiplier(product, rawUnit)

    /**
     * Estimates restock cost by converting [qty] from [qtyUnit] into [product.unitType] (the unit
     * of [Product.costPrice]) before multiplying. Returns `null` when the product has no cost price
     * (`costPrice <= 0.0`) so callers exclude it from the ₹ budget instead of treating it as ₹0.
     */
    fun estimateRestockCost(
        product: Product,
        qty: Double,
        qtyUnit: String = product.unitType
    ): Double? {
        if (product.costPrice <= 0.0 || qty <= 0.0) return null
        val baseQty = qty * unitToBaseMultiplier(product, qtyUnit)
        return baseQty * product.costPrice
    }

    /**
     * Computes velocity-based restock quantity in [product.unitType] targeting 14-day stock cover,
     * skipping zero-velocity items (`sold30d <= 0.0`) and capping total stock cover at 60 days.
     */
    fun computeSuggestedBuyQty(
        product: Product,
        shortUnit: String,
        sold7d: Double,
        sold30d: Double
    ): Double {
        if (sold30d <= 0.0 && sold7d <= 0.0) return 0.0
        val dailyRate = maxOf(sold7d / 7.0, sold30d / 30.0)
        if (dailyRate <= 0.0) return 0.0

        val currentStock = product.currentStock.coerceAtLeast(0.0)
        val maxStock60d = dailyRate * MAX_RESTOCK_COVER_DAYS
        val maxBuyAllowed = (maxStock60d - currentStock).coerceAtLeast(0.0)
        if (maxBuyAllowed <= 0.0) return 0.0

        val desiredTarget = maxOf(dailyRate * RESTOCK_COVER_DAYS, product.lowStockThreshold * 2.0)
        val cappedTarget = minOf(desiredTarget, maxStock60d)
        val rawNeeded = (cappedTarget - currentStock).coerceAtLeast(0.0).coerceAtMost(maxBuyAllowed)
        if (rawNeeded <= 0.0) return 0.0

        return when (shortUnit) {
            "kg", "L" -> {
                val rounded = (ceil(rawNeeded * 2.0) / 2.0).coerceAtLeast(0.5)
                val maxRounded = kotlin.math.floor(maxBuyAllowed * 2.0) / 2.0
                if (maxRounded >= 0.5) minOf(rounded, maxRounded) else maxBuyAllowed
            }
            else -> {
                val rounded = ceil(rawNeeded).coerceAtLeast(1.0)
                val maxWhole = kotlin.math.floor(maxBuyAllowed)
                if (maxWhole >= 1.0) minOf(rounded, maxWhole) else 1.0.coerceAtMost(ceil(maxBuyAllowed))
            }
        }
    }

    private fun computeLast7DayAverageMargin(
        completedSales: List<Sale>,
        completedSalesById: Map<String, Sale>,
        allSaleItems: List<SaleItem>,
        saleReturns: List<SaleReturn>,
        allReturnItems: List<ReturnItem>,
        products: List<Product>,
        expenses: List<Expense>,
        stockOutEntries: List<StockOutEntry>,
        nowMillis: Long
    ): Double? {
        val todayStart = PnlCalculations.startOfTodayMillis(nowMillis)
        val sevenDaysStart = Calendar.getInstance().apply {
            timeInMillis = todayStart
            add(Calendar.DAY_OF_YEAR, -7)
        }.timeInMillis
        val sevenDaysEnd = todayStart - 1L

        val prior7Sales = completedSales.filter { it.datetime in sevenDaysStart..sevenDaysEnd }
        if (prior7Sales.isEmpty()) return null

        val prior7Returns = saleReturns.filter { it.datetime in sevenDaysStart..sevenDaysEnd }
        val prior7StockOuts = stockOutEntries.filter { it.datetime in sevenDaysStart..sevenDaysEnd }
        val prior7Expenses = expenses.filter { exp ->
            val millis = ExpenseDateUtils.parseExpenseDate(exp.date)?.timestampMillis ?: return@filter false
            millis in sevenDaysStart..sevenDaysEnd
        }

        val summary = PnlCalculations.calculateSummaryFromFiltered(
            filteredSales = prior7Sales,
            filteredReturns = prior7Returns,
            allSaleItems = allSaleItems,
            allReturnItems = allReturnItems,
            products = products,
            filteredExpenses = prior7Expenses,
            filteredStockOutEntries = prior7StockOuts,
            allCompletedSalesById = completedSalesById
        )
        if (summary.totalBilledRevenue <= 0.0) return null
        return (summary.netBilledProfit / summary.totalBilledRevenue) * 100.0
    }

    private fun computePeriodComparison(
        snapshot: PnlSnapshot,
        completedSales: List<Sale>,
        completedSalesById: Map<String, Sale>,
        allSaleItems: List<SaleItem>,
        saleReturns: List<SaleReturn>,
        allReturnItems: List<ReturnItem>,
        products: List<Product>,
        expenses: List<Expense>,
        stockOutEntries: List<StockOutEntry>,
        isBn: Boolean,
        nowMillis: Long
    ): PeriodComparisonDelta? {
        if (snapshot.period == PnlTimeRange.ALL_TIME) return null

        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val hourOfDay = nowCal.get(Calendar.HOUR_OF_DAY)
        var isPartialDay = false
        var isMorningPartialDay = false

        val (prevStart, prevEnd, label) = when (snapshot.period) {
            PnlTimeRange.TODAY -> {
                val todayStart = PnlCalculations.startOfTodayMillis(nowMillis)
                val elapsedTodayMs = (nowMillis - todayStart).coerceAtLeast(0L)
                val yesterdayStart = Calendar.getInstance().apply {
                    timeInMillis = todayStart
                    add(Calendar.DAY_OF_YEAR, -1)
                }.timeInMillis
                // Compare against yesterday up to the same time of day!
                val yesterdaySameTimeEnd = (yesterdayStart + elapsedTodayMs).coerceAtMost(todayStart - 1L)
                isPartialDay = true
                isMorningPartialDay = hourOfDay < MORNING_CUTOFF_HOUR
                Triple(
                    yesterdayStart,
                    yesterdaySameTimeEnd,
                    if (isBn) "এখন পর্যন্ত • গতকালের একই সময়" else "So far today • vs Yesterday"
                )
            }
            PnlTimeRange.THIS_WEEK -> {
                val weekStart = PnlCalculations.startOfWeekMillis(nowMillis)
                val elapsedWeekMs = (nowMillis - weekStart).coerceAtLeast(0L)
                val lastWeekStart = Calendar.getInstance().apply {
                    timeInMillis = weekStart
                    add(Calendar.DAY_OF_YEAR, -7)
                }.timeInMillis
                val lastWeekSamePointEnd = (lastWeekStart + elapsedWeekMs).coerceAtMost(weekStart - 1L)
                Triple(
                    lastWeekStart,
                    lastWeekSamePointEnd,
                    if (isBn) "গত সপ্তাহের একই সময়ের তুলনায়" else "vs Last Week (same point)"
                )
            }
            PnlTimeRange.THIS_MONTH -> {
                val monthStart = PnlCalculations.startOfMonthMillis(nowMillis)
                val elapsedMonthMs = (nowMillis - monthStart).coerceAtLeast(0L)
                val prevMonthStart = Calendar.getInstance().apply {
                    timeInMillis = monthStart
                    add(Calendar.MONTH, -1)
                }.timeInMillis
                val prevMonthSamePointEnd = (prevMonthStart + elapsedMonthMs).coerceAtMost(monthStart - 1L)
                Triple(
                    prevMonthStart,
                    prevMonthSamePointEnd,
                    if (isBn) "গত মাসের একই সময়ের তুলনায়" else "vs Last Month (same point)"
                )
            }
            PnlTimeRange.ALL_TIME -> return null
        }

        val prevSales = completedSales.filter { it.datetime in prevStart..prevEnd }
        val prevReturns = saleReturns.filter { it.datetime in prevStart..prevEnd }
        val prevStockOuts = stockOutEntries.filter { it.datetime in prevStart..prevEnd }

        val sdfDay = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val prevDayStr = sdfDay.format(Date(prevStart))
        val prevExpenses = expenses.filter { exp ->
            when (snapshot.period) {
                PnlTimeRange.TODAY -> exp.date.startsWith(prevDayStr)
                PnlTimeRange.THIS_WEEK,
                PnlTimeRange.THIS_MONTH -> {
                    val millis = ExpenseDateUtils.parseExpenseDate(exp.date)?.timestampMillis ?: 0L
                    millis in prevStart..prevEnd
                }
                PnlTimeRange.ALL_TIME -> false
            }
        }

        val prevSummary = PnlCalculations.calculateSummaryFromFiltered(
            filteredSales = prevSales,
            filteredReturns = prevReturns,
            allSaleItems = allSaleItems,
            allReturnItems = allReturnItems,
            products = products,
            filteredExpenses = prevExpenses,
            filteredStockOutEntries = prevStockOuts,
            allCompletedSalesById = completedSalesById
        )

        val prevRev = prevSummary.productRevenue
        // For "So far today vs Yesterday", compare product gross profit (before shop expenses)
        // so partial days are never penalized by subtracting a full day of expenses.
        val isGrossComparison = snapshot.period == PnlTimeRange.TODAY
        val currProfit = if (isGrossComparison) snapshot.grossProfit else snapshot.netProfit
        val prevProfit = if (isGrossComparison) prevSummary.grossProductProfit else prevSummary.netProductProfit
        val currMargin = if (isGrossComparison) snapshot.grossMarginPct else snapshot.netMarginPct
        val prevMargin = if (prevRev > 0.0) (prevProfit / prevRev) * 100.0 else 0.0
        val prevExp = prevSummary.shopOperatingExpensesTotal
        val hasPrev = prevSales.isNotEmpty() || prevExp > 0.0
        val hasMarginDelta = snapshot.totalRevenue > 0.0 && prevRev > 0.0

        val revDeltaPct = if (prevRev > 0.0) {
            ((snapshot.totalRevenue - prevRev) / prevRev) * 100.0
        } else null

        return PeriodComparisonDelta(
            comparisonLabel = label,
            previousRevenue = prevRev,
            previousNetProfit = prevProfit,
            previousMarginPct = prevMargin,
            previousExpenses = prevExp,
            revenueDeltaPct = revDeltaPct,
            profitDelta = currProfit - prevProfit,
            marginDeltaPts = if (hasMarginDelta) currMargin - prevMargin else 0.0,
            expenseDelta = snapshot.shopExpensesTotal - prevExp,
            hasPreviousData = hasPrev,
            isPartialDay = isPartialDay,
            isMorningPartialDay = isMorningPartialDay,
            currentComparableProfit = currProfit,
            isGrossProfitComparison = isGrossComparison,
            hasMarginDelta = hasMarginDelta
        )
    }

    private fun buildAnomalies(
        snapshot: PnlSnapshot,
        comparison: PeriodComparisonDelta?,
        last7DayAvgMarginPct: Double?,
        outOfStockFastCount: Int,
        isBn: Boolean
    ): List<AdvisorAnomaly> {
        val list = mutableListOf<AdvisorAnomaly>()

        if (outOfStockFastCount > 0) {
            list.add(
                AdvisorAnomaly(
                    id = "oos_fast",
                    title = if (isBn) "${outOfStockFastCount}টি দ্রুত বিক্রিত পণ্য শেষ" else "$outOfStockFastCount fast sellers OUT OF STOCK",
                    detail = if (isBn) "গত ৭ দিনে বিক্রি হয়েছে কিন্তু এখন স্টক ০" else "Sold in the last 7 days with 0 stock left",
                    severity = AnomalySeverity.CRITICAL
                )
            )
        }

        // Compare to store's own last-7-day average margin (alert ONLY if > 1.5 pts below)
        if (last7DayAvgMarginPct != null &&
            (snapshot.totalRevenue > 0.0 || snapshot.completedSalesCount > 0)
        ) {
            val dropPts = last7DayAvgMarginPct - snapshot.netMarginPct
            if (dropPts > MARGIN_DROP_BELOW_7D_PTS) {
                list.add(
                    AdvisorAnomaly(
                        id = "low_margin",
                        title = if (isBn) {
                            "মার্জিন ৭ দিনের গড়ের চেয়ে ${fmtPct(dropPts)}% কম"
                        } else {
                            "Margin ${fmtPct(dropPts)} pts below 7d avg"
                        },
                        detail = if (isBn) {
                            "এখন ${fmtPct(snapshot.netMarginPct)}% (৭ দিনের গড় ${fmtPct(last7DayAvgMarginPct)}%)"
                        } else {
                            "Now ${fmtPct(snapshot.netMarginPct)}% vs 7-day avg ${fmtPct(last7DayAvgMarginPct)}%"
                        },
                        severity = AnomalySeverity.WARNING
                    )
                )
            }
        }

        if (comparison != null && comparison.hasPreviousData) {
            val revPct = comparison.revenueDeltaPct
            // Revenue dip: strictly > 20% below same period before, NEVER in morning partial day
            if (revPct != null &&
                revPct < -REVENUE_DIP_THRESHOLD_PCT &&
                !comparison.isMorningPartialDay &&
                comparison.previousRevenue > 0.0
            ) {
                list.add(
                    AdvisorAnomaly(
                        id = "rev_dip",
                        title = if (isBn) "বিক্রি ${fmtPct(abs(revPct))}% কমেছে" else "Revenue down ${fmtPct(abs(revPct))}%",
                        detail = "${comparison.comparisonLabel} (${fmtInr(comparison.previousRevenue)} → ${fmtInr(snapshot.totalRevenue)})",
                        severity = AnomalySeverity.WARNING
                    )
                )
            } else if (revPct != null && revPct >= 15.0 && snapshot.totalRevenue >= 500.0) {
                list.add(
                    AdvisorAnomaly(
                        id = "rev_surge",
                        title = if (isBn) "বিক্রি +${fmtPct(revPct)}% বেড়েছে" else "Revenue up +${fmtPct(revPct)}%",
                        detail = "${comparison.comparisonLabel} (${fmtInr(comparison.previousRevenue)} → ${fmtInr(snapshot.totalRevenue)})",
                        severity = AnomalySeverity.INFO
                    )
                )
            }

            // Expense spike: strictly > 30% above same period before
            if (comparison.previousExpenses > 0.0 &&
                comparison.expenseDelta > 0.0 &&
                (comparison.expenseDelta / comparison.previousExpenses) > EXPENSE_SPIKE_THRESHOLD_RATIO
            ) {
                list.add(
                    AdvisorAnomaly(
                        id = "exp_spike",
                        title = if (isBn) "খরচ +${fmtInr(comparison.expenseDelta)} বেড়েছে" else "Expenses jumped +${fmtInr(comparison.expenseDelta)}",
                        detail = "${comparison.comparisonLabel} (${fmtInr(comparison.previousExpenses)} → ${fmtInr(snapshot.shopExpensesTotal)})",
                        severity = AnomalySeverity.WARNING
                    )
                )
            }
        }

        return list.take(3)
    }

    private fun buildActionCards(
        snapshot: PnlSnapshot,
        activeProducts: List<Product>,
        productById: Map<String, Product>,
        restockItems: List<RestockRecommendation>,
        slowMovers: List<SlowMoverInsight>,
        isBn: Boolean
    ): List<AdvisorActionItem> {
        val cards = mutableListOf<AdvisorActionItem>()

        // 1. Reorder fastest OOS (or lowest-stock active seller)
        val topOos = restockItems.firstOrNull { it.isOutOfStock && it.soldLast7Days > 0.0 }
            ?: restockItems.firstOrNull()
        if (topOos != null) {
            val soldStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(topOos.soldLast7Days, topOos.shortUnit)} ${topOos.shortUnit}"
            val buyStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(topOos.suggestedBuyQty, topOos.shortUnit)} ${topOos.shortUnit}"
            val costTag = topOos.estimatedCost?.let { fmtInr(it) }
                ?: if (isBn) "কেনা দাম নেই" else "no cost price"
            val detail = if (topOos.isOutOfStock) {
                if (isBn) "৭ দিনে বিক্রি $soldStr, স্টক 0 • সাজেস্টেড +$buyStr ($costTag)"
                else "Sold $soldStr in 7 days, stock 0 • Buy ~$buyStr ($costTag)"
            } else {
                val leftStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(topOos.currentStock, topOos.shortUnit)} ${topOos.shortUnit}"
                if (isBn) "$leftStr বাকি, ৭ দিনে বিক্রি $soldStr • সাজেস্টেড +$buyStr ($costTag)"
                else "$leftStr left, sold $soldStr in 7 days • Buy ~$buyStr ($costTag)"
            }
            cards.add(
                AdvisorActionItem(
                    id = "action_reorder_${topOos.product.id}",
                    type = AdvisorActionType.RESTOCK,
                    productId = topOos.product.id,
                    product = topOos.product,
                    title = if (isBn) "${topOos.displayName} রিঅর্ডার করুন" else "Reorder ${topOos.displayName}",
                    detail = detail,
                    actionLabel = if (isBn) "স্টক যোগ" else "Restock",
                    badgeText = if (topOos.isOutOfStock) "OUT OF STOCK" else (if (isBn) "কম স্টক" else "LOW STOCK"),
                    isUrgent = topOos.isOutOfStock
                )
            )
        }

        // 2. Price Check (<5% corrected product margin via shared ProductMarginCalculator)
        val soldProductIds = snapshot.biSummary.productAnalytics
            .asSequence()
            .filter { it.qtySold > 0.0 && it.revenue > 0.0 }
            .map { it.productId }
            .toHashSet()

        val allNormalizedLowMargin = activeProducts
            .asSequence()
            .mapNotNull { prod ->
                val res = ProductMarginCalculator.calculateProductMargin(prod, logNegative = true) ?: return@mapNotNull null
                if (res.marginPercent < PRICE_CHECK_MARGIN_PCT) prod to res else null
            }
            .toList()

        val lowMarginChoice = allNormalizedLowMargin
            .filter { it.first.id in soldProductIds }
            .minByOrNull { it.second.marginPercent }
            ?: allNormalizedLowMargin.minByOrNull { it.second.marginPercent }

        if (lowMarginChoice != null) {
            val (prod, marginRes) = lowMarginChoice
            val marginPct = marginRes.marginPercent
            val name = displayNameOf(prod, isBn)
            cards.add(
                AdvisorActionItem(
                    id = "action_price_${prod.id}",
                    type = AdvisorActionType.PRICE_CHECK,
                    productId = prod.id,
                    product = prod,
                    title = if (isBn) "$name-এর দাম যাচাই করুন" else "Check price of $name",
                    detail = if (isBn) {
                        "মার্জিন মাত্র ${fmtPct(marginPct)}% (ক্রয় ${fmtInr(marginRes.normalizedCostPerBaseUnit)}, বিক্রয় ${fmtInr(marginRes.normalizedPricePerBaseUnit)})"
                    } else {
                        "Margin only ${fmtPct(marginPct)}% (Cost ${fmtInr(marginRes.normalizedCostPerBaseUnit)}, Sell ${fmtInr(marginRes.normalizedPricePerBaseUnit)})"
                    },
                    actionLabel = if (isBn) "দাম বদলান" else "Update Price",
                    badgeText = "${fmtPct(marginPct)}% MARGIN",
                    isUrgent = marginPct <= 0.0
                )
            )
        }

        // 3. Slow Mover (biggest capital tied up with zero 30-day sales)
        val topSlow = slowMovers.firstOrNull()
        if (topSlow != null) {
            val qtyStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(topSlow.currentStock, topSlow.shortUnit)} ${topSlow.shortUnit}"
            cards.add(
                AdvisorActionItem(
                    id = "action_slow_${topSlow.product.id}",
                    type = AdvisorActionType.CLEAR_SLOW_MOVER,
                    productId = topSlow.product.id,
                    product = topSlow.product,
                    title = if (isBn) "${topSlow.displayName} আর অর্ডার করবেন না" else "Don't reorder ${topSlow.displayName}",
                    detail = if (isBn) {
                        "${fmtInr(topSlow.tiedCapital)} আটকে আছে ($qtyStr), গত ৩০ দিনে বিক্রি নেই"
                    } else {
                        "${fmtInr(topSlow.tiedCapital)} tied up ($qtyStr), no sales in 30 days"
                    },
                    actionLabel = if (isBn) "ছাড় দিন" else "Adjust Price",
                    badgeText = if (isBn) "৩০ দিনে বিক্রি নেই" else "30D NO SALES",
                    isUrgent = false
                )
            )
        }

        return cards.take(3)
    }

    private fun buildSuggestedQuestions(
        snapshot: PnlSnapshot,
        anomalies: List<AdvisorAnomaly>,
        totalRestockBudget: Double,
        customers: List<Customer>,
        isBn: Boolean
    ): List<String> {
        val prompts = mutableListOf<String>()
        if (anomalies.any { it.id == "low_margin" || it.id == "margin_drop" }) {
            prompts.add(if (isBn) "আজকের মার্জিন কম কেন?" else "Why is margin low today?")
        } else {
            prompts.add(if (isBn) "কোন পণ্য থেকে সবচেয়ে বেশি লাভ হয়েছে?" else "Which items earned the most profit?")
        }
        if (totalRestockBudget > 0.0) {
            prompts.add(if (isBn) "স্টক তুলতে কত টাকা লাগবে?" else "How much cash do I need to restock?")
        } else {
            prompts.add(if (isBn) "কোন ক্যাটাগরিতে মার্জিন সবচেয়ে ভালো?" else "Which category has the best margin?")
        }
        if (customers.any { it.balance > 0.0 } || snapshot.customerReceivables > 0.0) {
            prompts.add(if (isBn) "কার কাছে সবচেয়ে বেশি বাকি আছে?" else "Who owes the most Khata dues?")
        } else {
            prompts.add(if (isBn) "৩০ দিনে বিক্রি হয়নি কোন পণ্য?" else "Which items had no sales in 30 days?")
        }
        prompts.add(if (isBn) "লাভ বাড়ানোর সেরা ২টি উপায় কী?" else "Top 2 ways to grow profit this week?")
        return prompts.take(4)
    }

    /**
     * Deterministic offline Q&A responder used when Gemini is unavailable, offline, or rate-limited.
     * Answers are strictly concise (3-5 lines) and tailored only to the specific question asked.
     */
    fun answerQuestionOffline(
        question: String,
        snapshot: PnlSnapshot,
        report: AdvisorIntelligenceReport,
        products: List<Product>,
        customers: List<Customer>,
        isBn: Boolean
    ): String {
        val q = question.trim().lowercase(Locale.ROOT)
        val activeProducts = products.filter { !it.isDeleted }

        // 1. Direct product mention
        val matchedProduct = activeProducts.firstOrNull { prod ->
            val en = prod.nameEn.trim().lowercase(Locale.ROOT)
            val bn = prod.nameBn.trim().lowercase(Locale.ROOT)
            (en.length >= 3 && en in q) || (bn.length >= 2 && bn in q)
        }
        if (matchedProduct != null) {
            val name = displayNameOf(matchedProduct, isBn)
            val unit = LocalBusinessAdvisorGenerator.normalizeShortUnit(matchedProduct.unitType)
            val stockQty = LocalBusinessAdvisorGenerator.formatQtyForUnit(matchedProduct.currentStock, unit)
            val marginRes = ProductMarginCalculator.calculateProductMargin(matchedProduct, logNegative = true)
            val marginStr = marginRes?.let { "${fmtPct(it.marginPercent)}%" }
                ?: if (isBn) "কেনা দাম নেই" else "no cost price"
            val costStr = if (matchedProduct.costPrice > 0.0) fmtInr(matchedProduct.costPrice)
            else if (isBn) "নেই" else "not set"
            val restockRec = report.restockItems.firstOrNull { it.product.id == matchedProduct.id }
            val lines = mutableListOf(
                "**$name**",
                if (isBn) "• স্টক: ${if (matchedProduct.currentStock <= 0.0) "OUT OF STOCK" else "$stockQty $unit"}"
                else "• Stock: ${if (matchedProduct.currentStock <= 0.0) "OUT OF STOCK" else "$stockQty $unit left"}",
                if (isBn) "• দাম: ক্রয় $costStr, বিক্রয় ${fmtInr(matchedProduct.sellingPrice)} (মার্জিন $marginStr)"
                else "• Price: Cost $costStr, Sell ${fmtInr(matchedProduct.sellingPrice)} ($marginStr margin)"
            )
            if (restockRec != null) {
                val buyQty = LocalBusinessAdvisorGenerator.formatQtyForUnit(restockRec.suggestedBuyQty, unit)
                val estStr = restockRec.estimatedCost?.let { fmtInr(it) }
                    ?: if (isBn) "কেনা দাম নেই" else "no cost price"
                lines.add(
                    if (isBn) "• রিঅর্ডার পরামর্শ: ~$buyQty $unit ($estStr)"
                    else "• Suggested reorder: ~$buyQty $unit ($estStr)"
                )
            }
            return lines.take(5).joinToString("\n")
        }

        // 2. Khata / customer dues
        if (listOf("khata", "due", "owe", "credit", "receivable", "বাকি", "পাওনা", "গ্রাহক").any { it in q }) {
            val topOwing = customers.filter { !it.isDeleted && it.balance > 0.0 }
                .sortedByDescending { it.balance }
                .take(3)
            val lines = mutableListOf<String>()
            lines.add(
                if (isBn) "**বাকি খাতা**: মোট পাওনা ${fmtInr(snapshot.customerReceivables)} (আজ আদায় ${fmtInr(snapshot.todayRepaidAmount)})"
                else "**Khata Dues**: Total ${fmtInr(snapshot.customerReceivables)} (repaid today ${fmtInr(snapshot.todayRepaidAmount)})"
            )
            if (topOwing.isEmpty()) {
                lines.add(if (isBn) "• কোনো গ্রাহকের কাছে বকেয়া নেই।" else "• No pending customer dues right now.")
                lines.add(if (isBn) "• সব হিসাব পরিষ্কার আছে।" else "• All customer balances are clear.")
            } else {
                topOwing.forEach { c ->
                    lines.add("• ${c.name.ifBlank { c.phone }}: ${fmtInr(c.balance)}")
                }
            }
            return lines.take(5).joinToString("\n")
        }

        // 3. Restock / low stock / budget
        if (listOf("restock", "reorder", "stock", "budget", "cash", "buy", "order", "স্টক", "রিঅর্ডার", "টাকা", "কিন").any { it in q }) {
            val missingNote = if (report.missingCostPriceCount > 0) {
                if (isBn) " (${report.missingCostPriceCount}টিতে কেনা দাম নেই)"
                else " (${report.missingCostPriceCount} without cost price excluded)"
            } else ""
            val lines = mutableListOf<String>()
            lines.add(
                if (isBn) "**রিঅর্ডার বাজেট**: ${fmtInr(report.totalRestockBudget)} (${report.restockItems.size} পণ্য)$missingNote"
                else "**Restock Budget**: ${fmtInr(report.totalRestockBudget)} for ${report.restockItems.size} active items$missingNote"
            )
            if (report.restockItems.isEmpty()) {
                lines.add(if (isBn) "• এই মুহূর্তে জরুরি কোনো রিঅর্ডার বাকি নেই।" else "• No active low-stock items need restocking right now.")
                if (report.lowStockNeverSoldCount > 0) {
                    lines.add(
                        if (isBn) "• ${report.lowStockNeverSoldCount}টি কম স্টক পণ্য ৩০ দিনে বিক্রি হয়নি।"
                        else "• ${report.lowStockNeverSoldCount} low-stock item(s) had no sales in 30 days."
                    )
                }
            } else {
                report.restockItems.take(3).forEach { item ->
                    val buyStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(item.suggestedBuyQty, item.shortUnit)} ${item.shortUnit}"
                    val status = if (item.isOutOfStock) "OUT OF STOCK"
                    else "${LocalBusinessAdvisorGenerator.formatQtyForUnit(item.currentStock, item.shortUnit)} ${item.shortUnit} left"
                    val costTag = item.estimatedCost?.let { "~${fmtInr(it)}" }
                        ?: if (isBn) "কেনা দাম নেই" else "no cost price"
                    lines.add("• ${item.displayName}: $status — buy $buyStr ($costTag)")
                }
            }
            return lines.take(5).joinToString("\n")
        }

        // 4. Slow movers / dead stock
        if (listOf("slow", "dead", "unsold", "30 day", "ধীর", "বিক্রি হয়নি", "অবিক্রিত").any { it in q }) {
            val lines = mutableListOf<String>()
            lines.add(
                if (isBn) "**ধীরগতির পণ্য**: ${report.slowMovers.size}টি পণ্যে ${fmtInr(report.totalSlowMoverCapital)} আটকে আছে"
                else "**Slow Movers**: ${fmtInr(report.totalSlowMoverCapital)} tied up across ${report.slowMovers.size} items (0 sales in 30d)"
            )
            if (report.slowMovers.isEmpty()) {
                lines.add(if (isBn) "• গত ৩০ দিনে স্টকের সব পণ্য বিক্রি হয়েছে।" else "• Every stocked item had sales in the last 30 days.")
                lines.add(if (isBn) "• কোনো ডেড স্টক পাওয়া যায়নি।" else "• No idle stock capital detected.")
            } else {
                report.slowMovers.take(3).forEach { s ->
                    val qtyStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(s.currentStock, s.shortUnit)} ${s.shortUnit}"
                    lines.add("• ${s.displayName}: $qtyStr (${fmtInr(s.tiedCapital)} tied up)")
                }
            }
            return lines.take(5).joinToString("\n")
        }

        // 5. Expenses
        if (listOf("expense", "spend", "cost", "খরচ", "ব্যয়").any { it in q }) {
            val comp = report.periodComparison
            val deltaNote = if (comp != null && comp.hasPreviousData) {
                val sign = if (comp.expenseDelta >= 0) "+" else "-"
                " (${sign}${fmtInr(abs(comp.expenseDelta))} vs prev)"
            } else ""
            return listOf(
                if (isBn) "**খরচের হিসাব** (${snapshot.period.bnLabel})" else "**Expense Breakdown** (${snapshot.period.enLabel})",
                if (isBn) "• দোকানের খরচ: ${fmtInr(snapshot.shopExpensesTotal)}$deltaNote (${snapshot.shopExpenseRecordsCount} রেকর্ড)"
                else "• Operating expenses: ${fmtInr(snapshot.shopExpensesTotal)}$deltaNote (${snapshot.shopExpenseRecordsCount} records)",
                if (isBn) "• স্টক ক্ষতি (নষ্ট/মেয়াদোত্তীর্ণ): ${fmtInr(snapshot.stockLossTotal)}"
                else "• Stock wastage/loss: ${fmtInr(snapshot.stockLossTotal)}"
            ).joinToString("\n")
        }

        // 6. Growth hacks / ways to grow profit
        if (listOf("grow", "increase", "way", "tip", "boost", "improve", "বাড়া", "উপায়", "পরামর্শ").any { it in q }) {
            val lines = mutableListOf<String>()
            lines.add(if (isBn) "**লাভ বাড়ানোর সেরা উপায়**" else "**Top Ways to Grow Profit**")
            val topOos = report.restockItems.firstOrNull { it.isOutOfStock } ?: report.restockItems.firstOrNull()
            if (topOos != null) {
                lines.add(
                    if (isBn) "• স্টক ফিরিয়ে আনুন: ${topOos.displayName} (৭ দিনে বিক্রি ${LocalBusinessAdvisorGenerator.formatQtyForUnit(topOos.soldLast7Days, topOos.shortUnit)} ${topOos.shortUnit})"
                    else "• Restock fast seller ${topOos.displayName} (sold ${LocalBusinessAdvisorGenerator.formatQtyForUnit(topOos.soldLast7Days, topOos.shortUnit)} ${topOos.shortUnit} in 7d)"
                )
            }
            val priceCard = report.actionCards.firstOrNull { it.type == AdvisorActionType.PRICE_CHECK }
            if (priceCard != null) {
                lines.add("• ${priceCard.title} (${priceCard.badgeText})")
            } else {
                report.bestCategory?.let { best ->
                    lines.add(
                        if (isBn) "• উচ্চ মার্জিন পণ্য বাড়ান: ${best.name} (${fmtPct(best.marginPct)}% মার্জিন)"
                        else "• Promote ${best.name} category (${fmtPct(best.marginPct)}% margin)"
                    )
                }
            }
            val topSlow = report.slowMovers.firstOrNull()
            if (topSlow != null) {
                lines.add(
                    if (isBn) "• আটকে থাকা টাকা ছাড়ান: ${topSlow.displayName} (${fmtInr(topSlow.tiedCapital)})"
                    else "• Clear slow mover ${topSlow.displayName} to free ${fmtInr(topSlow.tiedCapital)}"
                )
            } else if (snapshot.customerReceivables > 0.0) {
                lines.add(
                    if (isBn) "• বাকি আদায়ে জোর দিন: ${fmtInr(snapshot.customerReceivables)} পাওনা"
                    else "• Follow up on ${fmtInr(snapshot.customerReceivables)} Khata dues"
                )
            }
            return lines.take(5).joinToString("\n")
        }

        // 7. Top selling / best profit items
        if (listOf("top", "best", "profit", "winner", "earn", "লাভ", "সেরা", "বেশি").any { it in q } &&
            !listOf("why", "low", "drop", "কম কেন").any { it in q }
        ) {
            val topWinners = snapshot.biSummary.productAnalytics
                .filter { it.revenue > 0.0 }
                .sortedByDescending { it.netProfit }
                .take(3)
            val lines = mutableListOf<String>()
            lines.add(if (isBn) "**সর্বোচ্চ লাভজনক পণ্য**" else "**Top Profitable Items**")
            if (topWinners.isEmpty()) {
                lines.add(if (isBn) "• এই সময়ে এখনও কোনো বিক্রি রেকর্ড হয়নি।" else "• No sales recorded in this period yet.")
            } else {
                topWinners.forEach { w ->
                    lines.add("• ${w.name}: ${fmtInr(w.netProfit)} (${fmtPct(w.marginPct)}% margin)")
                }
            }
            report.bestCategory?.let {
                lines.add(
                    if (isBn) "• সেরা ক্যাটাগরি: ${it.name} (${fmtPct(it.marginPct)}% মার্জিন)"
                    else "• Best category: ${it.name} (${fmtPct(it.marginPct)}% margin)"
                )
            }
            return lines.take(5).joinToString("\n")
        }

        // 8. Margin / why drop / comparison
        if (listOf("margin", "drop", "low", "why", "category", "মার্জিন", "কম", "ক্যাটাগরি").any { it in q }) {
            val lines = mutableListOf<String>()
            val marginPct = if (snapshot.period == PnlTimeRange.TODAY) snapshot.grossMarginPct else snapshot.netMarginPct
            val profitVal = if (snapshot.period == PnlTimeRange.TODAY) snapshot.grossProfit else snapshot.netProfit
            val profitLabel = if (snapshot.period == PnlTimeRange.TODAY) {
                if (isBn) "মোট লাভ" else "Gross profit"
            } else {
                if (isBn) "নিট লাভ" else "Net profit"
            }
            lines.add(
                if (isBn) "**মার্জিন বিশ্লেষণ**: বিক্রি ${fmtInr(snapshot.totalRevenue)}, $profitLabel ${fmtInr(profitVal)} (${fmtPct(marginPct)}%)"
                else "**Margin Check**: Revenue ${fmtInr(snapshot.totalRevenue)}, $profitLabel ${fmtInr(profitVal)} (${fmtPct(marginPct)}%)"
            )
            report.periodComparison?.takeIf { it.hasPreviousData && it.hasMarginDelta }?.let { c ->
                val sign = if (c.marginDeltaPts >= 0.0) "+" else ""
                lines.add(
                    if (isBn) "• পরিবর্তন (${c.comparisonLabel}): $sign${fmtPct(c.marginDeltaPts)} pts (আগে ${fmtPct(c.previousMarginPct)}%)"
                    else "• Delta (${c.comparisonLabel}): $sign${fmtPct(c.marginDeltaPts)} pts (was ${fmtPct(c.previousMarginPct)}%)"
                )
            }
            report.worstCategory?.let {
                lines.add(
                    if (isBn) "• কম মার্জিন ক্যাটাগরি: ${it.name} (${fmtPct(it.marginPct)}%)"
                    else "• Lowest category margin: ${it.name} (${fmtPct(it.marginPct)}%)"
                )
            }
            if (snapshot.shopExpensesTotal > 0.0) {
                lines.add(
                    if (isBn) "• দোকানের খরচ: ${fmtInr(snapshot.shopExpensesTotal)}"
                    else "• Shop expenses in period: ${fmtInr(snapshot.shopExpensesTotal)}"
                )
            }
            return lines.take(5).joinToString("\n")
        }

        // 9. Concise general snapshot fallback (NEVER pastes the whole briefing)
        val lines = mutableListOf<String>()
        lines.add(
            if (isBn) "**${snapshot.period.bnLabel} সারাংশ**: বিক্রি ${fmtInr(snapshot.totalRevenue)}, নিট লাভ ${fmtInr(snapshot.netProfit)} (${fmtPct(snapshot.netMarginPct)}%)"
            else "**${snapshot.period.enLabel} Snapshot**: Revenue ${fmtInr(snapshot.totalRevenue)}, Net Profit ${fmtInr(snapshot.netProfit)} (${fmtPct(snapshot.netMarginPct)}%)"
        )
        if (report.outOfStockFastCount > 0) {
            lines.add(
                if (isBn) "• জরুরি: ${report.outOfStockFastCount}টি দ্রুত বিক্রিত পণ্য স্টক শেষ (বাজেট ${fmtInr(report.totalRestockBudget)})"
                else "• Urgent: ${report.outOfStockFastCount} fast sellers out of stock (budget ${fmtInr(report.totalRestockBudget)})"
            )
        } else if (report.restockItems.isNotEmpty()) {
            lines.add(
                if (isBn) "• কম স্টক: ${report.restockItems.size}টি পণ্য রিঅর্ডার প্রয়োজন (${fmtInr(report.totalRestockBudget)})"
                else "• Restock: ${report.restockItems.size} low-stock items (~${fmtInr(report.totalRestockBudget)})"
            )
        }
        if (snapshot.customerReceivables > 0.0) {
            lines.add(
                if (isBn) "• বাকি খাতা: ${fmtInr(snapshot.customerReceivables)} পাওনা"
                else "• Khata due: ${fmtInr(snapshot.customerReceivables)} receivable"
            )
        } else {
            lines.add(
                if (isBn) "• নির্দিষ্ট পণ্যের নাম, স্টক, মার্জিন বা খরচ নিয়ে প্রশ্ন করুন।"
                else "• Ask about a specific product, restock budget, margin, or Khata dues."
            )
        }
        return lines.take(5).joinToString("\n")
    }

    private fun buildLiveTeaser(
        snapshot: PnlSnapshot,
        actionCards: List<AdvisorActionItem>,
        restockItems: List<RestockRecommendation>,
        outOfStockFastCount: Int,
        totalRestockBudget: Double,
        slowMovers: List<SlowMoverInsight>,
        totalSlowMoverCapital: Double,
        isBn: Boolean
    ): String {
        if (outOfStockFastCount > 0) {
            return if (isBn) {
                "${outOfStockFastCount}টি দ্রুত বিক্রিত পণ্য শেষ — স্টক যোগ করতে ট্যাপ করুন"
            } else {
                val noun = if (outOfStockFastCount == 1) "fast seller" else "fast sellers"
                "$outOfStockFastCount $noun out of stock - tap to restock"
            }
        }
        if (restockItems.isNotEmpty()) {
            val budgetStr = fmtInr(totalRestockBudget)
            return if (isBn) {
                "${restockItems.size}টি কম স্টক পণ্য রিঅর্ডার প্রয়োজন (~$budgetStr) - ট্যাপ করুন"
            } else {
                val noun = if (restockItems.size == 1) "item needs" else "items need"
                "${restockItems.size} low-stock $noun restock (~$budgetStr) - tap to view"
            }
        }
        val priceCard = actionCards.firstOrNull { it.type == AdvisorActionType.PRICE_CHECK }
        if (priceCard != null) {
            return if (isBn) {
                "${priceCard.title} (${priceCard.badgeText}) - ট্যাপ করুন"
            } else {
                "${priceCard.title} (${priceCard.badgeText}) - tap to update"
            }
        }
        if (slowMovers.isNotEmpty()) {
            val capStr = fmtInr(totalSlowMoverCapital)
            return if (isBn) {
                "${slowMovers.size}টি ধীর পণ্যে $capStr আটকে আছে - দেখতে ট্যাপ করুন"
            } else {
                "${slowMovers.size} slow movers ($capStr tied up) - tap to review"
            }
        }
        if (snapshot.totalRevenue > 0.0) {
            return if (isBn) {
                "বিক্রি ${fmtInr(snapshot.totalRevenue)}, মার্জিন ${fmtPct(snapshot.netMarginPct)}% - বিস্তারিত দেখুন"
            } else {
                "Revenue ${fmtInr(snapshot.totalRevenue)}, ${fmtPct(snapshot.netMarginPct)}% margin - tap for insights"
            }
        }
        return if (isBn) {
            "তাৎক্ষণিক স্টোর বিশ্লেষণ প্রস্তুত - দেখতে ট্যাপ করুন"
        } else {
            "Instant store summary ready - tap to explore"
        }
    }

    private fun displayNameOf(product: Product, isBn: Boolean): String =
        if (isBn && product.nameBn.isNotBlank()) product.nameBn
        else product.nameEn.ifBlank { product.nameBn.ifBlank { product.id } }

    private fun fmtInr(amount: Double): String {
        val sign = if (amount < 0.0) "-" else ""
        val absVal = abs(amount)
        return if (absVal >= 100.0) {
            "${sign}₹${String.format(Locale.US, "%,.0f", absVal)}"
        } else {
            "${sign}₹${String.format(Locale.US, "%.2f", absVal)}"
        }
    }

    private fun fmtPct(pct: Double): String = String.format(Locale.US, "%.1f", pct)
}
