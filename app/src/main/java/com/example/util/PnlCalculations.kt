package com.example.util

import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.StockOutEntry
import com.example.data.model.Supplier
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class PnlTimeRange(val key: String, val enLabel: String, val bnLabel: String) {
    TODAY("TODAY", "Today", "আজ"),
    THIS_WEEK("THIS_WEEK", "This Week", "এই সপ্তাহ"),
    THIS_MONTH("THIS_MONTH", "This Month", "এই মাস"),
    ALL_TIME("ALL_TIME", "All Time", "সর্বমোট")
}

enum class MonthlyTrendSpan(val months: Int, val enLabel: String, val bnLabel: String) {
    SIX_MONTHS(6, "6 Months", "৬ মাস"),
    TWELVE_MONTHS(12, "12 Months", "১২ মাস")
}

enum class SalesTrendSpan(val key: String, val enLabel: String, val bnLabel: String) {
    SEVEN_DAYS("7D", "7D", "৭ দিন"),
    FOUR_WEEKS("4W", "4W", "৪ সপ্তাহ")
}

enum class ChartStyleMode { LINE, BAR }

data class MonthlyPnlPoint(
    val yearMonthKey: String,
    val shortLabel: String,
    val fullLabel: String,
    val revenue: Double,
    val cogs: Double,
    val expenses: Double,
    val stockLoss: Double,
    val personalUseExpense: Double,
    val personalUseWithdrawal: Double,
    val transportExpense: Double,
    val netProfit: Double,
    val ordersCount: Int,
    val marginPct: Double
)

data class MonthlyTrendResult(
    val points: List<MonthlyPnlPoint>,
    val periodNetProfit: Double,
    val avgMonthlyProfit: Double,
    val peakShortLabel: String,
    val peakNetProfit: Double
)

data class SalesTrendPoint(
    val label: String,
    val revenue: Double,
    val profit: Double,
    val ordersCount: Int
)

data class SalesTrendSummary(
    val totalRevenue: Double,
    val previousPeriodRevenue: Double,
    val growthPct: Double,
    val averageRevenue: Double,
    val totalOrders: Int,
    val peakLabel: String,
    val peakRevenue: Double,
    val points: List<SalesTrendPoint>
)

data class ProductBiStat(
    val productId: String,
    val name: String,
    val category: String,
    val unitType: String,
    val qtySold: Double,
    val revenue: Double,
    val cogs: Double,
    val grossProfit: Double,
    val stockOutLoss: Double,
    val netProfit: Double,
    val marginPct: Double,
    val currentStock: Double,
    val stockValueCost: Double,
    val velocityTag: String
)

data class BiInsightsSummary(
    val topProfitProduct: ProductBiStat?,
    val mostLossProduct: ProductBiStat?,
    val fastMovingCount: Int,
    val slowMovingCount: Int,
    val productAnalytics: List<ProductBiStat>
)

data class PnlSnapshot(
    val period: PnlTimeRange,
    val totalRevenue: Double,
    val cogs: Double,
    val grossProfit: Double,
    val grossMarginPct: Double,
    val deliveryIncome: Double = 0.0,
    val deliveryIncomePaise: Long = 0L,
    val shopExpensesTotal: Double,
    val shopExpenseRecordsCount: Int,
    val personalUseExpenseTotal: Double,
    val stockLossTotal: Double,
    val shopExpenseStockOutTotal: Double = 0.0,
    val personalUseStockOutTotal: Double,
    val ownersDrawingTotal: Double,
    val combinedStockRemovedTotal: Double,
    val netProfit: Double,
    val netMarginPct: Double,
    val onlineOrdersCount: Int,
    val onlineRevenue: Double,
    val onlineGrossProfit: Double,
    val walkInOrdersCount: Int,
    val walkInRevenue: Double,
    val walkInGrossProfit: Double,
    val onlineSharePct: Double,
    val cashSales: Double,
    val upiSales: Double,
    val creditSales: Double,
    val khataRepaidInPeriod: Double,
    val khataRepaidCountInPeriod: Int,
    val completedSalesCount: Int,
    val todayRepaidAmount: Double,
    val todayRepaidCount: Int,
    val weekRepaidAmount: Double,
    val weekRepaidCount: Int,
    val monthRepaidAmount: Double,
    val monthRepaidCount: Int,
    val todayCreditGiven: Double,
    val netKhataInflowToday: Double,
    val totalOutstandingCustomerDues: Double,
    val todayRepaymentEntries: List<LedgerEntry>,
    val periodRepaymentEntries: List<LedgerEntry>,
    val inventoryCostValuation: Double,
    val inventoryRetailValuation: Double,
    val customerReceivables: Double,
    val supplierPayables: Double,
    val committedMonthlyPayroll: Double,
    val totalSalaryDuesAccrued: Double,
    val totalSalaryDisbursed: Double,
    val outstandingSalaryOwed: Double,
    val outstandingStaffAdvances: Double,
    val filteredExpenses: List<Expense>,
    val shopOperatingExpenses: List<Expense>,
    val filteredStockOutEntries: List<StockOutEntry>,
    val filteredSales: List<Sale>,
    val biSummary: BiInsightsSummary,
    val lowStockTotalCount: Int,
    val outOfStockCount: Int,
    val estReorderCost: Double,
    val lowStockPreviewNames: List<String>,
    val periodReturnsCount: Int = 0,
    val periodNetRefunds: Double = 0.0,
    val paymentModeSummary: com.example.data.model.PaymentModeGroupSummary =
        com.example.data.model.PaymentModeGroupSummary(
            cashLikeTotal = cashSales,
            upiLikeTotal = upiSales,
            creditTotal = creditSales,
            grandTotal = cashSales + upiSales + creditSales,
            entries = emptyList(),
            cashLikeEntries = emptyList(),
            upiLikeEntries = emptyList(),
            creditEntries = emptyList()
        )
)

object PnlCalculations {

    fun isOnlineSale(sale: Sale): Boolean {
        val idLower = sale.id.lowercase(Locale.ROOT)
        val notesLower = sale.notes.lowercase(Locale.ROOT)
        val staffLower = sale.staffId.lowercase(Locale.ROOT)
        return idLower.startsWith("online_") ||
            notesLower.contains("[online]") ||
            notesLower.contains("online order") ||
            notesLower.contains("online store") ||
            staffLower == "online" ||
            staffLower == "online_store"
    }

    fun isPersonalUseStockOut(entry: StockOutEntry): Boolean {
        val reason = entry.reason.lowercase(Locale.ROOT)
        return reason.contains("personal") || reason.contains("owner")
    }

    fun isShopExpenseStockOut(entry: StockOutEntry): Boolean {
        return StockOutReasonType.fromIdOrLabel(entry.reason) == StockOutReasonType.SHOP_EXPENSE
    }

    fun isCustomerRepayment(entry: LedgerEntry): Boolean {
        val isCustomerParty = entry.partyType.equals("CUSTOMER", ignoreCase = true) || entry.partyType.isBlank()
        if (!isCustomerParty) return false
        val t = entry.type.uppercase(Locale.ROOT)
        return t in setOf("PAYMENT_RECEIVED", "PAYMENT", "CREDIT_REDUCED")
    }

    fun isCustomerCreditGiven(entry: LedgerEntry): Boolean {
        val isCustomerParty = entry.partyType.equals("CUSTOMER", ignoreCase = true) || entry.partyType.isBlank()
        if (!isCustomerParty) return false
        val t = entry.type.uppercase(Locale.ROOT)
        return t in setOf("SALE_CREDIT", "CREDIT_GIVEN", "CREDIT", "DUE", "REPLACEMENT_DUE")
    }

    fun startOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun startOfWeekMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun startOfMonthMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun resolveSaleRevenue(sale: Sale): Double =
        if (sale.finalAmount > 0.0 || sale.discount > 0.0 || sale.totalAmount <= 0.0) sale.finalAmount else sale.totalAmount

    fun resolveSaleDeliveryCharge(sale: Sale): Double =
        CompleteOrderCheckoutLogic.paiseToRupees(sale.deliveryChargePaise.coerceAtLeast(0L))

    fun resolveSaleProductRevenue(sale: Sale): Double =
        (resolveSaleRevenue(sale) - resolveSaleDeliveryCharge(sale)).coerceAtLeast(0.0)

    fun resolveSaleItemCost(item: SaleItem, productMap: Map<String, Product>): Double {
        if (item.totalCost > 0.0) return item.totalCost
        val unitCost = if (item.costPrice > 0.0) {
            item.costPrice
        } else {
            productMap[item.productId]?.let { prod ->
                SaleCostCalculator.resolveUnitCost(prod, item.unitType, item.variantBarcode)
            } ?: 0.0
        }
        return unitCost * item.quantity
    }

    fun resolveSaleItemNetRevenue(item: SaleItem, itemDiscountShare: Double): Double {
        val grossLine = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
        return BillDiscountCalculator.round2((grossLine - itemDiscountShare.coerceAtLeast(0.0)).coerceAtLeast(0.0))
    }

    fun calculateBillProfit(
        sale: Sale,
        itemsForSale: List<SaleItem>,
        productMap: Map<String, Product> = emptyMap()
    ): Double {
        return resolveSaleRevenue(sale) - itemsForSale.sumOf { resolveSaleItemCost(it, productMap) }
    }

    fun resolveStockOutValue(entry: StockOutEntry, productMap: Map<String, Product>): Double {
        if (entry.costValue > 0.0) return entry.costValue
        val cost = if (entry.costPrice > 0.0) entry.costPrice else (productMap[entry.productId]?.costPrice ?: 0.0)
        return cost * entry.quantity
    }

    private fun extractLinkedMovementIds(periodExpenses: List<Expense>): Set<String> {
        return periodExpenses.mapNotNull { exp ->
            when {
                exp.stockMovementId.isNotBlank() -> exp.stockMovementId
                exp.id.startsWith("stockout_") -> exp.id.removePrefix("stockout_")
                else -> null
            }
        }.toSet()
    }

    fun computePeriodStockLoss(
        periodExpenses: List<Expense>,
        periodStockOuts: List<StockOutEntry>,
        productMap: Map<String, Product>
    ): Double {
        val stockLossExpenses = periodExpenses.filter { ExpenseDateUtils.isStockLossExpense(it) }
        val linkedMovementIds = extractLinkedMovementIds(periodExpenses)
        val unlinkedLossStockOuts = periodStockOuts.filter { entry ->
            !isPersonalUseStockOut(entry) &&
                !isShopExpenseStockOut(entry) &&
                entry.countAsExpense &&
                entry.id !in linkedMovementIds
        }
        return stockLossExpenses.sumOf { it.amount } +
            unlinkedLossStockOuts.sumOf { resolveStockOutValue(it, productMap) }
    }

    fun computePeriodShopExpenseStockOut(
        periodExpenses: List<Expense>,
        periodStockOuts: List<StockOutEntry>,
        productMap: Map<String, Product>
    ): Double {
        val linkedShopUseExpenses = periodExpenses.filter {
            ExpenseDateUtils.isShopUseExpense(it) && StockOutAccountingHelper.isAutoGeneratedStockOutExpense(it)
        }
        val linkedMovementIds = extractLinkedMovementIds(periodExpenses)
        val unlinkedShopExpenseStockOuts = periodStockOuts.filter { entry ->
            isShopExpenseStockOut(entry) && entry.id !in linkedMovementIds
        }
        return linkedShopUseExpenses.sumOf { it.amount } +
            unlinkedShopExpenseStockOuts.sumOf { resolveStockOutValue(it, productMap) }
    }

    fun computePeriodOwnersDrawing(
        periodExpenses: List<Expense>,
        periodStockOuts: List<StockOutEntry>,
        productMap: Map<String, Product>
    ): Double {
        val personalExpenses = periodExpenses.filter { ExpenseDateUtils.isPersonalUseExpense(it) }
        val linkedMovementIds = extractLinkedMovementIds(periodExpenses)
        val unlinkedPersonalStockOuts = periodStockOuts.filter { entry ->
            isPersonalUseStockOut(entry) && entry.id !in linkedMovementIds
        }
        return personalExpenses.sumOf { it.amount } +
            unlinkedPersonalStockOuts.sumOf { resolveStockOutValue(it, productMap) }
    }

    fun calculateTodayDashboardProfit(
        sales: List<Sale>,
        allSaleItems: List<SaleItem>,
        products: List<Product>,
        expenses: List<Expense>,
        stockOutEntries: List<StockOutEntry>,
        saleReturns: List<SaleReturn> = emptyList(),
        allReturnItems: List<ReturnItem> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): Double {
        val todayStart = startOfTodayMillis(nowMillis)
        val todayDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(todayStart))
        val productMap = products.associateBy { it.id }
        val itemsBySaleId = allSaleItems.groupBy { it.saleId }

        val todayGrossProfit = sales
            .filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) && it.datetime >= todayStart }
            .sumOf { sale -> calculateBillProfit(sale, itemsBySaleId[sale.id].orEmpty(), productMap) }

        val todayReturns = saleReturns.filter { it.datetime >= todayStart }
        val todayReturnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(todayReturns, allReturnItems, productMap)

        val todayExpenses = expenses.filter { it.date.startsWith(todayDateStr) }
        val todayStockOuts = stockOutEntries.filter { it.datetime >= todayStart }
        val todayStockLoss = computePeriodStockLoss(todayExpenses, todayStockOuts, productMap)

        return todayGrossProfit + (todayReturnAdj.revenueAdjustment - todayReturnAdj.cogsAdjustment) - todayStockLoss
    }

    fun buildSnapshot(
        period: PnlTimeRange,
        sales: List<Sale>,
        allSaleItems: List<SaleItem>,
        products: List<Product>,
        expenses: List<Expense>,
        stockOutEntries: List<StockOutEntry>,
        customers: List<Customer>,
        suppliers: List<Supplier>,
        ledgerEntries: List<LedgerEntry>,
        employees: List<Employee>,
        salaryDues: List<EmployeeSalaryDue>,
        salaryPayments: List<EmployeeSalaryPayment>,
        employeeAdvances: List<EmployeeAdvance>,
        saleReturns: List<SaleReturn> = emptyList(),
        allReturnItems: List<ReturnItem> = emptyList(),
        isBn: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): PnlSnapshot {
        val todayStart = startOfTodayMillis(nowMillis)
        val weekStart = startOfWeekMillis(nowMillis)
        val monthStart = startOfMonthMillis(nowMillis)

        val completedSales = sales.filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) }
        val filteredSales = completedSales.filter { sale ->
            when (period) {
                PnlTimeRange.TODAY -> sale.datetime >= todayStart
                PnlTimeRange.THIS_WEEK -> sale.datetime >= weekStart
                PnlTimeRange.THIS_MONTH -> sale.datetime >= monthStart
                PnlTimeRange.ALL_TIME -> true
            }
        }

        val filteredSaleIds = filteredSales.map { it.id }.toSet()
        val itemsBySaleId = allSaleItems.groupBy { it.saleId }
        val filteredItems = allSaleItems.filter { it.saleId in filteredSaleIds }
        val productMap = products.associateBy { it.id }

        val sdfDay = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayDateStr = sdfDay.format(Date(todayStart))
        val monthPrefix = SimpleDateFormat("yyyy-MM", Locale.US).format(Date(monthStart))

        val filteredExpenses = expenses.filter { exp ->
            when (period) {
                PnlTimeRange.TODAY -> exp.date.startsWith(todayDateStr)
                PnlTimeRange.THIS_WEEK -> {
                    val millis = ExpenseDateUtils.parseExpenseDate(exp.date)?.timestampMillis ?: 0L
                    millis in weekStart..nowMillis || (millis == 0L && exp.date.startsWith(todayDateStr))
                }
                PnlTimeRange.THIS_MONTH -> exp.date.startsWith(monthPrefix)
                PnlTimeRange.ALL_TIME -> true
            }
        }

        val shopOperatingExpenses = filteredExpenses.filterNot {
            ExpenseDateUtils.isPersonalUseExpense(it) || ExpenseDateUtils.isStockLossExpense(it)
        }
        val personalUseExpenses = filteredExpenses.filter { ExpenseDateUtils.isPersonalUseExpense(it) }
        val personalUseExpenseTotal = personalUseExpenses.sumOf { it.amount }

        val filteredStockOut = stockOutEntries.filter { entry ->
            when (period) {
                PnlTimeRange.TODAY -> entry.datetime >= todayStart
                PnlTimeRange.THIS_WEEK -> entry.datetime >= weekStart
                PnlTimeRange.THIS_MONTH -> entry.datetime >= monthStart
                PnlTimeRange.ALL_TIME -> true
            }
        }

        val linkedExpenseMovementIds = extractLinkedMovementIds(filteredExpenses)
        val unlinkedShopExpenseStockOutTotal = filteredStockOut
            .filter { isShopExpenseStockOut(it) && it.id !in linkedExpenseMovementIds }
            .sumOf { resolveStockOutValue(it, productMap) }
        val shopExpensesTotal = shopOperatingExpenses.sumOf { it.amount } + unlinkedShopExpenseStockOutTotal

        val genuineLossEntries = filteredStockOut.filter {
            !isPersonalUseStockOut(it) && !isShopExpenseStockOut(it) && it.countAsExpense
        }
        val personalStockOutEntries = filteredStockOut.filter { isPersonalUseStockOut(it) }
        val stockLossTotal = computePeriodStockLoss(filteredExpenses, filteredStockOut, productMap)
        val shopExpenseStockOutTotal = computePeriodShopExpenseStockOut(filteredExpenses, filteredStockOut, productMap)
        val personalUseStockOutTotal = personalStockOutEntries.sumOf { resolveStockOutValue(it, productMap) }
        val ownersDrawingTotal = computePeriodOwnersDrawing(filteredExpenses, filteredStockOut, productMap)
        val combinedStockRemovedTotal = stockLossTotal + shopExpenseStockOutTotal + personalUseStockOutTotal

        val filteredReturns = saleReturns.filter { ret ->
            when (period) {
                PnlTimeRange.TODAY -> ret.datetime >= todayStart
                PnlTimeRange.THIS_WEEK -> ret.datetime >= weekStart
                PnlTimeRange.THIS_MONTH -> ret.datetime >= monthStart
                PnlTimeRange.ALL_TIME -> true
            }
        }
        val returnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(
            periodReturns = filteredReturns,
            allReturnItems = allReturnItems,
            productMap = productMap
        )

        val deliveryIncomePaise = filteredSales.sumOf { it.deliveryChargePaise.coerceAtLeast(0L) }
        val deliveryIncome = CompleteOrderCheckoutLogic.paiseToRupees(deliveryIncomePaise)

        // Exclude delivery charge from product revenue & product gross margin.
        val totalRevenue = filteredSales.sumOf { resolveSaleProductRevenue(it) } + returnAdj.revenueAdjustment
        val cogs = (filteredItems.sumOf { resolveSaleItemCost(it, productMap) } + returnAdj.cogsAdjustment).coerceAtLeast(0.0)
        val grossProfit = totalRevenue - cogs
        val grossMarginPct = if (totalRevenue > 0.0) (grossProfit / totalRevenue) * 100.0 else 0.0

        val netProfit = grossProfit + deliveryIncome - shopExpensesTotal - stockLossTotal
        val totalIncomeForNetMargin = totalRevenue + deliveryIncome
        val netMarginPct = if (totalIncomeForNetMargin > 0.0) (netProfit / totalIncomeForNetMargin) * 100.0 else 0.0

        // Channel breakdown (adjusted for returns & replacements linked to each channel)
        val completedSalesById = completedSales.associateBy { it.id }
        val onlineReturns = filteredReturns.filter { ret ->
            completedSalesById[ret.saleId]?.let { isOnlineSale(it) } == true
        }
        val walkInReturns = filteredReturns.filterNot { ret ->
            completedSalesById[ret.saleId]?.let { isOnlineSale(it) } == true
        }
        val onlineReturnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(
            periodReturns = onlineReturns,
            allReturnItems = allReturnItems,
            productMap = productMap
        )
        val walkInReturnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(
            periodReturns = walkInReturns,
            allReturnItems = allReturnItems,
            productMap = productMap
        )

        val onlineSalesList = filteredSales.filter { isOnlineSale(it) }
        val walkInSalesList = filteredSales.filterNot { isOnlineSale(it) }

        val onlineRevenue = onlineSalesList.sumOf { resolveSaleProductRevenue(it) } + onlineReturnAdj.revenueAdjustment
        val onlineCogs = (onlineSalesList.sumOf { sale ->
            (itemsBySaleId[sale.id] ?: emptyList()).sumOf { resolveSaleItemCost(it, productMap) }
        } + onlineReturnAdj.cogsAdjustment).coerceAtLeast(0.0)
        val onlineGrossProfit = onlineRevenue - onlineCogs

        val walkInRevenue = walkInSalesList.sumOf { resolveSaleProductRevenue(it) } + walkInReturnAdj.revenueAdjustment
        val walkInCogs = (walkInSalesList.sumOf { sale ->
            (itemsBySaleId[sale.id] ?: emptyList()).sumOf { resolveSaleItemCost(it, productMap) }
        } + walkInReturnAdj.cogsAdjustment).coerceAtLeast(0.0)
        val walkInGrossProfit = walkInRevenue - walkInCogs
        val onlineSharePct = if (totalRevenue > 0.0) ((onlineRevenue / totalRevenue) * 100.0).coerceIn(0.0, 100.0) else 0.0

        // Payment Breakdown grouped by behavior type (Cash-like, Bank/UPI-like, Credit)
        // Guarantees cashSales + upiSales + creditSales == totalRevenue across built-in, custom, and split payments.
        val paymentSummary = com.example.data.model.PaymentModeRegistry.summarizeSales(
            sales = filteredSales,
            configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes,
            behaviorHistory = com.example.data.store.StoreInfoManager.currentPaymentModeBehaviorHistory,
            saleRevenueResolver = { resolveSaleRevenue(it) },
            returnModeAdjustments = returnAdj.modeAdjustments
        )
        val cashSales = paymentSummary.cashLikeTotal
        val upiSales = paymentSummary.upiLikeTotal
        val creditSales = paymentSummary.creditTotal

        // Khata repayments & credit flows
        val allRepayments = ledgerEntries.filter { isCustomerRepayment(it) }.sortedByDescending { it.datetime }
        val periodRepayments = allRepayments.filter { entry ->
            when (period) {
                PnlTimeRange.TODAY -> entry.datetime >= todayStart
                PnlTimeRange.THIS_WEEK -> entry.datetime >= weekStart
                PnlTimeRange.THIS_MONTH -> entry.datetime >= monthStart
                PnlTimeRange.ALL_TIME -> true
            }
        }
        val todayRepayments = allRepayments.filter { it.datetime >= todayStart }
        val weekRepayments = allRepayments.filter { it.datetime >= weekStart }
        val monthRepayments = allRepayments.filter { it.datetime >= monthStart }

        val todayCreditGiven = ledgerEntries
            .filter { isCustomerCreditGiven(it) && it.datetime >= todayStart }
            .sumOf { it.amount }
        val todayRepaidAmount = todayRepayments.sumOf { it.amount }
        val netKhataInflowToday = todayRepaidAmount - todayCreditGiven

        val totalOutstandingCustomerDues = customers.sumOf { it.balance.coerceAtLeast(0.0) }
        val supplierPayables = suppliers.sumOf { it.balance.coerceAtLeast(0.0) }
        val inventoryCostValuation = products.sumOf { it.costPrice * it.currentStock.coerceAtLeast(0.0) }
        val inventoryRetailValuation = products.sumOf { it.sellingPrice * it.currentStock.coerceAtLeast(0.0) }

        // Payroll summary
        val committedMonthlyPayroll = employees.filter { it.isActive }.sumOf { it.baseSalary }
        val totalSalaryDuesAccrued = salaryDues.sumOf { it.amount }
        val totalSalaryDisbursed = salaryPayments.sumOf { it.amount }
        val outstandingSalaryOwed = (totalSalaryDuesAccrued - totalSalaryDisbursed).coerceAtLeast(0.0)
        val outstandingStaffAdvances = employeeAdvances
            .filter { !it.status.equals("SETTLED", ignoreCase = true) && !it.status.equals("REPAID", ignoreCase = true) }
            .sumOf { it.amount }

        // BI Summary across period items + returns/replacements + genuine stock-outs
        val biSummary = buildBiInsights(
            products = products,
            periodSales = filteredSales,
            periodItems = filteredItems,
            periodReturns = filteredReturns,
            allReturnItems = allReturnItems,
            periodStockOuts = genuineLossEntries,
            isBn = isBn
        )

        // Low stock alert data
        val lowStockList = products.filter { it.currentStock <= it.lowStockThreshold }
            .sortedBy { it.currentStock - it.lowStockThreshold }
        val outOfStockCount = lowStockList.count { it.currentStock <= 0.0 }
        val estReorderCost = lowStockList.sumOf { p ->
            val suggested = ((p.lowStockThreshold * 2.0) - p.currentStock).coerceAtLeast(1.0)
            suggested * p.costPrice
        }
        val lowStockPreviewNames = lowStockList.map { p ->
            val baseName = if (isBn && p.nameBn.isNotBlank()) p.nameBn else p.nameEn.ifBlank { p.nameBn }
            val qtyStr = if (p.currentStock % 1.0 == 0.0) p.currentStock.toInt().toString() else "%.1f".format(p.currentStock)
            "$baseName ($qtyStr ${p.unitType})"
        }

        return PnlSnapshot(
            period = period,
            totalRevenue = totalRevenue,
            cogs = cogs,
            grossProfit = grossProfit,
            grossMarginPct = grossMarginPct,
            deliveryIncome = deliveryIncome,
            deliveryIncomePaise = deliveryIncomePaise,
            shopExpensesTotal = shopExpensesTotal,
            shopExpenseRecordsCount = shopOperatingExpenses.size,
            personalUseExpenseTotal = personalUseExpenseTotal,
            stockLossTotal = stockLossTotal,
            shopExpenseStockOutTotal = shopExpenseStockOutTotal,
            personalUseStockOutTotal = personalUseStockOutTotal,
            ownersDrawingTotal = ownersDrawingTotal,
            combinedStockRemovedTotal = combinedStockRemovedTotal,
            netProfit = netProfit,
            netMarginPct = netMarginPct,
            onlineOrdersCount = onlineSalesList.size,
            onlineRevenue = onlineRevenue,
            onlineGrossProfit = onlineGrossProfit,
            walkInOrdersCount = walkInSalesList.size,
            walkInRevenue = walkInRevenue,
            walkInGrossProfit = walkInGrossProfit,
            onlineSharePct = onlineSharePct,
            cashSales = cashSales,
            upiSales = upiSales,
            creditSales = creditSales,
            paymentModeSummary = paymentSummary,
            khataRepaidInPeriod = periodRepayments.sumOf { it.amount },
            khataRepaidCountInPeriod = periodRepayments.size,
            completedSalesCount = filteredSales.size,
            todayRepaidAmount = todayRepaidAmount,
            todayRepaidCount = todayRepayments.size,
            weekRepaidAmount = weekRepayments.sumOf { it.amount },
            weekRepaidCount = weekRepayments.size,
            monthRepaidAmount = monthRepayments.sumOf { it.amount },
            monthRepaidCount = monthRepayments.size,
            todayCreditGiven = todayCreditGiven,
            netKhataInflowToday = netKhataInflowToday,
            totalOutstandingCustomerDues = totalOutstandingCustomerDues,
            todayRepaymentEntries = todayRepayments,
            periodRepaymentEntries = periodRepayments,
            inventoryCostValuation = inventoryCostValuation,
            inventoryRetailValuation = inventoryRetailValuation,
            customerReceivables = totalOutstandingCustomerDues,
            supplierPayables = supplierPayables,
            committedMonthlyPayroll = committedMonthlyPayroll,
            totalSalaryDuesAccrued = totalSalaryDuesAccrued,
            totalSalaryDisbursed = totalSalaryDisbursed,
            outstandingSalaryOwed = outstandingSalaryOwed,
            outstandingStaffAdvances = outstandingStaffAdvances,
            filteredExpenses = filteredExpenses,
            shopOperatingExpenses = shopOperatingExpenses,
            filteredStockOutEntries = filteredStockOut,
            filteredSales = filteredSales,
            biSummary = biSummary,
            lowStockTotalCount = lowStockList.size,
            outOfStockCount = outOfStockCount,
            estReorderCost = estReorderCost,
            lowStockPreviewNames = lowStockPreviewNames,
            periodReturnsCount = filteredReturns.size,
            periodNetRefunds = returnAdj.netRefundTotal
        )
    }

    private fun buildBiInsights(
        products: List<Product>,
        periodSales: List<Sale>,
        periodItems: List<SaleItem>,
        periodReturns: List<SaleReturn>,
        allReturnItems: List<ReturnItem>,
        periodStockOuts: List<StockOutEntry>,
        isBn: Boolean
    ): BiInsightsSummary {
        val productMap = products.associateBy { it.id }
        val salesById = periodSales.associateBy { it.id }
        val itemsBySaleId = periodItems.groupBy { it.saleId }
        val itemDiscountShares = buildMap<String, Double> {
            itemsBySaleId.forEach { (saleId, saleItems) ->
                putAll(BillDiscountCalculator.resolveItemDiscountShares(salesById[saleId], saleItems))
            }
        }
        val periodReturnIds = periodReturns.map { it.id }.toSet()
        val periodReturnItems = allReturnItems.filter { it.returnId in periodReturnIds }
        val returnItemsByProduct = periodReturnItems.groupBy { it.productId }

        val itemsByProduct = periodItems.groupBy { it.productId }
        val stockOutsByProduct = periodStockOuts.groupBy { it.productId }

        val allIds = (productMap.keys + itemsByProduct.keys + returnItemsByProduct.keys + stockOutsByProduct.keys).distinct()
        val stats = allIds.map { id ->
            val product = productMap[id]
            val items = itemsByProduct[id].orEmpty()
            val retItemsForProd = returnItemsByProduct[id].orEmpty()
            val outs = stockOutsByProduct[id].orEmpty()

            val retReturned = retItemsForProd.filterNot { ReturnExchangeCalculator.isReplacementItem(it) }
            val retReplaced = retItemsForProd.filter { ReturnExchangeCalculator.isReplacementItem(it) }

            val soldQty = items.sumOf { item ->
                val factor = if (product != null) PosCartLogic.toBaseMultiplier(product, item.unitType) else 1.0
                item.quantity * factor
            }
            val returnedQty = retReturned.sumOf { item ->
                val factor = if (product != null) PosCartLogic.toBaseMultiplier(product, item.unitType) else 1.0
                item.quantity * factor
            }
            val replacedQty = retReplaced.sumOf { item ->
                val factor = if (product != null) PosCartLogic.toBaseMultiplier(product, item.unitType) else 1.0
                item.quantity * factor
            }
            val qtySold = ReturnExchangeCalculator.roundQty((soldQty - returnedQty + replacedQty).coerceAtLeast(0.0))

            val soldRevenue = items.sumOf { item ->
                resolveSaleItemNetRevenue(item, itemDiscountShares[item.id] ?: 0.0)
            }
            val retRevenueDelta = retReplaced.sumOf { it.subtotal } - retReturned.sumOf { it.subtotal }
            val revenue = ReturnExchangeCalculator.round2(soldRevenue + retRevenueDelta)

            val soldCogs = items.sumOf { resolveSaleItemCost(it, productMap) }
            val retCogsDelta = retReplaced.sumOf { ReturnExchangeCalculator.resolveReturnItemLineCost(it, product) } -
                retReturned.sumOf { ReturnExchangeCalculator.resolveReturnItemLineCost(it, product) }
            val cogs = (soldCogs + retCogsDelta).coerceAtLeast(0.0)
            val gross = revenue - cogs
            val loss = outs.sumOf { resolveStockOutValue(it, productMap) }
            val net = gross - loss
            val marginPct = if (revenue > 0.0) (gross / revenue) * 100.0 else 0.0

            val fallbackItemName = items.firstOrNull()?.let {
                if (isBn && it.productNameBn.isNotBlank()) it.productNameBn else it.productNameEn
            } ?: retItemsForProd.firstOrNull()?.let {
                if (isBn && it.productNameBn.isNotBlank()) it.productNameBn else it.productNameEn
            } ?: outs.firstOrNull()?.productName.orEmpty()
            val name = product?.let {
                if (isBn && it.nameBn.isNotBlank()) it.nameBn else it.nameEn.ifBlank { it.nameBn }
            }?.takeIf { it.isNotBlank() } ?: fallbackItemName.ifBlank { "Item" }

            val velocity = when {
                qtySold >= 15.0 -> "Fast Moving"
                qtySold > 0.0 -> "Steady"
                else -> "Slow / Idle"
            }

            ProductBiStat(
                productId = id,
                name = name,
                category = product?.category ?: "",
                unitType = product?.unitType ?: items.firstOrNull()?.unitType ?: "piece",
                qtySold = qtySold,
                revenue = revenue,
                cogs = cogs,
                grossProfit = gross,
                stockOutLoss = loss,
                netProfit = net,
                marginPct = marginPct,
                currentStock = product?.currentStock ?: 0.0,
                stockValueCost = (product?.currentStock ?: 0.0) * (product?.costPrice ?: 0.0),
                velocityTag = velocity
            )
        }.sortedByDescending { it.netProfit }

        val topProfit = stats.firstOrNull { it.revenue > 0.0 || it.netProfit > 0.0 }
        val mostLoss = stats.filter { it.stockOutLoss > 0.0 || it.netProfit < 0.0 }
            .maxByOrNull { it.stockOutLoss + (-it.netProfit).coerceAtLeast(0.0) }
        val fastCount = stats.count { it.velocityTag == "Fast Moving" }
        val slowCount = stats.count { it.velocityTag == "Slow / Idle" && it.currentStock > 0.0 }

        return BiInsightsSummary(
            topProfitProduct = topProfit,
            mostLossProduct = mostLoss,
            fastMovingCount = fastCount,
            slowMovingCount = slowCount,
            productAnalytics = stats
        )
    }

    fun calculateMonthlyTrend(
        span: MonthlyTrendSpan,
        sales: List<Sale>,
        allSaleItems: List<SaleItem>,
        products: List<Product>,
        expenses: List<Expense>,
        stockOutEntries: List<StockOutEntry>,
        saleReturns: List<SaleReturn> = emptyList(),
        allReturnItems: List<ReturnItem> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): MonthlyTrendResult {
        val monthKeyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val shortFmt = SimpleDateFormat("MMM", Locale.US)
        val fullFmt = SimpleDateFormat("MMMM yyyy", Locale.US)
        val productMap = products.associateBy { it.id }
        val completedSales = sales.filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) }
        val itemsBySale = allSaleItems.groupBy { it.saleId }

        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -(span.months - 1))
        }

        val points = mutableListOf<MonthlyPnlPoint>()
        for (i in 0 until span.months) {
            val monthStart = cal.timeInMillis
            val nextCal = (cal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
            val monthEnd = nextCal.timeInMillis

            val ymKey = monthKeyFmt.format(Date(monthStart))
            val shortLabel = shortFmt.format(Date(monthStart))
            val fullLabel = fullFmt.format(Date(monthStart))

            val monthSales = completedSales.filter { it.datetime in monthStart until monthEnd }
            val monthReturns = saleReturns.filter { it.datetime in monthStart until monthEnd }
            val monthReturnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(monthReturns, allReturnItems, productMap)
            val revenue = monthSales.sumOf { resolveSaleRevenue(it) } + monthReturnAdj.revenueAdjustment
            val cogs = (monthSales.sumOf { sale ->
                (itemsBySale[sale.id] ?: emptyList()).sumOf { resolveSaleItemCost(it, productMap) }
            } + monthReturnAdj.cogsAdjustment).coerceAtLeast(0.0)

            val monthExpenses = expenses.filter { it.date.startsWith(ymKey) }
            val monthStockOuts = stockOutEntries.filter { it.datetime in monthStart until monthEnd }
            val monthLinkedMovementIds = extractLinkedMovementIds(monthExpenses)
            val unlinkedMonthShopUse = monthStockOuts
                .filter { isShopExpenseStockOut(it) && it.id !in monthLinkedMovementIds }
                .sumOf { resolveStockOutValue(it, productMap) }
            val shopExp = monthExpenses.filterNot {
                ExpenseDateUtils.isPersonalUseExpense(it) || ExpenseDateUtils.isStockLossExpense(it)
            }.sumOf { it.amount } + unlinkedMonthShopUse
            val personalExp = monthExpenses.filter {
                ExpenseDateUtils.isPersonalUseExpense(it) && !StockOutAccountingHelper.isAutoGeneratedStockOutExpense(it)
            }.sumOf { it.amount }
            val transportExp = monthExpenses.filter {
                !ExpenseDateUtils.isPersonalUseExpense(it) &&
                    !ExpenseDateUtils.isStockLossExpense(it) &&
                    it.category.equals("TRANSPORT", ignoreCase = true)
            }.sumOf { it.amount }

            val stockLoss = computePeriodStockLoss(monthExpenses, monthStockOuts, productMap)
            val personalWithdrawal = monthStockOuts.filter { isPersonalUseStockOut(it) }
                .sumOf { resolveStockOutValue(it, productMap) }

            val net = revenue - cogs - shopExp - stockLoss
            val marginPct = if (revenue > 0.0) (net / revenue) * 100.0 else 0.0

            points.add(
                MonthlyPnlPoint(
                    yearMonthKey = ymKey,
                    shortLabel = shortLabel,
                    fullLabel = fullLabel,
                    revenue = revenue,
                    cogs = cogs,
                    expenses = shopExp,
                    stockLoss = stockLoss,
                    personalUseExpense = personalExp,
                    personalUseWithdrawal = personalWithdrawal,
                    transportExpense = transportExp,
                    netProfit = net,
                    ordersCount = monthSales.size,
                    marginPct = marginPct
                )
            )
            cal.add(Calendar.MONTH, 1)
        }

        val periodNet = points.sumOf { it.netProfit }
        val avgNet = if (points.isNotEmpty()) periodNet / points.size else 0.0
        val peak = points.maxByOrNull { it.netProfit }
        return MonthlyTrendResult(
            points = points,
            periodNetProfit = periodNet,
            avgMonthlyProfit = avgNet,
            peakShortLabel = peak?.shortLabel ?: "-",
            peakNetProfit = peak?.netProfit ?: 0.0
        )
    }

    fun calculateSalesTrend(
        span: SalesTrendSpan,
        sales: List<Sale>,
        allSaleItems: List<SaleItem>,
        products: List<Product>,
        saleReturns: List<SaleReturn> = emptyList(),
        allReturnItems: List<ReturnItem> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): SalesTrendSummary {
        val productMap = products.associateBy { it.id }
        val completedSales = sales.filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) }
        val itemsBySale = allSaleItems.groupBy { it.saleId }

        val points = mutableListOf<SalesTrendPoint>()
        val previousTotalRevenue: Double

        if (span == SalesTrendSpan.SEVEN_DAYS) {
            val dayFmt = SimpleDateFormat("EEE", Locale.US)
            val todayStart = startOfTodayMillis(nowMillis)
            val windowStart = todayStart - 6L * 86_400_000L
            val prevWindowStart = windowStart - 7L * 86_400_000L

            val prevReturns = saleReturns.filter { it.datetime in prevWindowStart until windowStart }
            val prevReturnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(prevReturns, allReturnItems, productMap)
            previousTotalRevenue = completedSales
                .filter { it.datetime in prevWindowStart until windowStart }
                .sumOf { resolveSaleRevenue(it) } + prevReturnAdj.revenueAdjustment

            for (offset in 6 downTo 0) {
                val dayStart = todayStart - offset * 86_400_000L
                val dayEnd = dayStart + 86_400_000L
                val daySales = completedSales.filter { it.datetime in dayStart until dayEnd }
                val dayReturns = saleReturns.filter { it.datetime in dayStart until dayEnd }
                val dayReturnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(dayReturns, allReturnItems, productMap)
                val rev = daySales.sumOf { resolveSaleRevenue(it) } + dayReturnAdj.revenueAdjustment
                val cost = (daySales.sumOf { s ->
                    (itemsBySale[s.id] ?: emptyList()).sumOf { resolveSaleItemCost(it, productMap) }
                } + dayReturnAdj.cogsAdjustment).coerceAtLeast(0.0)
                val label = if (offset == 0) "Today" else dayFmt.format(Date(dayStart))
                points.add(
                    SalesTrendPoint(
                        label = label,
                        revenue = rev,
                        profit = rev - cost,
                        ordersCount = daySales.size
                    )
                )
            }
        } else {
            val todayStart = startOfTodayMillis(nowMillis)
            val weekMillis = 7L * 86_400_000L
            val currentEnd = todayStart + 86_400_000L
            val windowStart = currentEnd - 4L * weekMillis
            val prevWindowStart = windowStart - 4L * weekMillis

            val prevReturns = saleReturns.filter { it.datetime in prevWindowStart until windowStart }
            val prevReturnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(prevReturns, allReturnItems, productMap)
            previousTotalRevenue = completedSales
                .filter { it.datetime in prevWindowStart until windowStart }
                .sumOf { resolveSaleRevenue(it) } + prevReturnAdj.revenueAdjustment

            for (wk in 0 until 4) {
                val wkStart = windowStart + wk * weekMillis
                val wkEnd = wkStart + weekMillis
                val wkSales = completedSales.filter { it.datetime in wkStart until wkEnd }
                val wkReturns = saleReturns.filter { it.datetime in wkStart until wkEnd }
                val wkReturnAdj = ReturnExchangeCalculator.computePeriodPnlAdjustment(wkReturns, allReturnItems, productMap)
                val rev = wkSales.sumOf { resolveSaleRevenue(it) } + wkReturnAdj.revenueAdjustment
                val cost = (wkSales.sumOf { s ->
                    (itemsBySale[s.id] ?: emptyList()).sumOf { resolveSaleItemCost(it, productMap) }
                } + wkReturnAdj.cogsAdjustment).coerceAtLeast(0.0)
                val label = if (wk == 3) "This Wk" else "Wk ${wk + 1}"
                points.add(
                    SalesTrendPoint(
                        label = label,
                        revenue = rev,
                        profit = rev - cost,
                        ordersCount = wkSales.size
                    )
                )
            }
        }

        val totalRev = points.sumOf { it.revenue }
        val totalOrders = points.sumOf { it.ordersCount }
        val avgRev = if (points.isNotEmpty()) totalRev / points.size else 0.0
        val growthPct = when {
            previousTotalRevenue > 0.0 -> ((totalRev - previousTotalRevenue) / previousTotalRevenue) * 100.0
            totalRev > 0.0 -> 100.0
            else -> 0.0
        }
        val peak = points.maxByOrNull { it.revenue }

        return SalesTrendSummary(
            totalRevenue = totalRev,
            previousPeriodRevenue = previousTotalRevenue,
            growthPct = growthPct,
            averageRevenue = avgRev,
            totalOrders = totalOrders,
            peakLabel = peak?.label ?: "-",
            peakRevenue = peak?.revenue ?: 0.0,
            points = points
        )
    }

    fun formatInr(amount: Double, decimals: Int = 2): String {
        val pattern = if (decimals == 0) "%,.0f" else "%,.${decimals}f"
        val absStr = String.format(Locale.US, pattern, kotlin.math.abs(amount))
        return if (amount < -0.005) "-₹$absStr" else "₹$absStr"
    }

    fun formatCompactInr(amount: Double): String {
        val rounded = amount.roundToInt()
        val absStr = String.format(Locale.US, "%,d", kotlin.math.abs(rounded))
        return if (rounded < 0) "-₹$absStr" else "₹$absStr"
    }
}
