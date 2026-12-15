package com.example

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
import com.example.util.MonthlyTrendSpan
import com.example.util.PnlCalculations
import com.example.util.PnlTimeRange
import com.example.util.SalesTrendSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PnlCalculationsTest {

    @Test
    fun buildSnapshot_excludesPersonalUseFromShopExpensesAndStockLoss() {
        val now = System.currentTimeMillis()
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

        val products = listOf(
            Product(id = "p1", nameEn = "Tea", costPrice = 80.0, sellingPrice = 100.0, currentStock = 10.0, lowStockThreshold = 5.0),
            Product(id = "p2", nameEn = "Biscuit", costPrice = 10.0, sellingPrice = 15.0, currentStock = 2.0, lowStockThreshold = 5.0)
        )
        val sales = listOf(
            Sale(id = "s1", datetime = now, totalAmount = 200.0, finalAmount = 200.0, paymentMode = "CASH", receivedAmount = 200.0),
            Sale(id = "online_s2", datetime = now, totalAmount = 150.0, finalAmount = 150.0, paymentMode = "UPI", receivedAmount = 150.0, notes = "[ONLINE] Order")
        )
        val items = listOf(
            SaleItem(id = "i1", saleId = "s1", productId = "p1", quantity = 2.0, unitPrice = 100.0, costPrice = 80.0, subtotal = 200.0, totalCost = 160.0),
            SaleItem(id = "i2", saleId = "online_s2", productId = "p2", quantity = 10.0, unitPrice = 15.0, costPrice = 10.0, subtotal = 150.0, totalCost = 100.0)
        )
        val expenses = listOf(
            Expense(id = "e1", date = "$todayStr 10:00", category = "ELECTRICITY", amount = 40.0, note = "Bill"),
            Expense(id = "e2", date = "$todayStr 11:00", category = "PERSONAL_USE", amount = 500.0, note = "Personal use: Home")
        )
        val stockOuts = listOf(
            StockOutEntry(id = "so1", productId = "p2", productName = "Biscuit", quantity = 1.0, reason = "Damaged", datetime = now, costPrice = 10.0),
            StockOutEntry(id = "so2", productId = "p1", productName = "Tea", quantity = 1.0, reason = "Personal Use", datetime = now, costPrice = 80.0)
        )

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = sales,
            allSaleItems = items,
            products = products,
            expenses = expenses,
            stockOutEntries = stockOuts,
            customers = listOf(Customer(id = "c1", name = "Ram", balance = 350.0)),
            suppliers = listOf(Supplier(id = "sup1", name = "Wholesale", balance = 120.0)),
            ledgerEntries = listOf(
                LedgerEntry(id = "l1", partyType = "CUSTOMER", partyId = "c1", partyName = "Ram", type = "PAYMENT", amount = 100.0, datetime = now),
                LedgerEntry(id = "l2", partyType = "CUSTOMER", partyId = "c1", partyName = "Ram", type = "SALE_CREDIT", amount = 50.0, datetime = now)
            ),
            employees = listOf(Employee(id = "emp1", name = "Ajay", baseSalary = 6000.0, isActive = true)),
            salaryDues = listOf(EmployeeSalaryDue(id = "d1", employeeId = "emp1", amount = 6000.0)),
            salaryPayments = listOf(EmployeeSalaryPayment(id = "sp1", employeeId = "emp1", amount = 2500.0)),
            employeeAdvances = listOf(EmployeeAdvance(id = "adv1", employeeId = "emp1", amount = 500.0, status = "PENDING")),
            nowMillis = now
        )

        // Revenue = 200 + 150 = 350; COGS = 160 + 100 = 260; Gross = 90
        assertEquals(350.0, snapshot.totalRevenue, 0.01)
        assertEquals(260.0, snapshot.cogs, 0.01)
        assertEquals(90.0, snapshot.grossProfit, 0.01)

        // Shop expense = 40 (personal 500 excluded); Genuine stock loss = 10 (personal 80 excluded)
        assertEquals(40.0, snapshot.shopExpensesTotal, 0.01)
        assertEquals(500.0, snapshot.personalUseExpenseTotal, 0.01)
        assertEquals(10.0, snapshot.stockLossTotal, 0.01)
        assertEquals(80.0, snapshot.personalUseStockOutTotal, 0.01)
        assertEquals(90.0, snapshot.combinedStockRemovedTotal, 0.01)

        // Net profit = 90 - 40 - 10 = 40
        assertEquals(40.0, snapshot.netProfit, 0.01)

        // Channels
        assertEquals(1, snapshot.onlineOrdersCount)
        assertEquals(150.0, snapshot.onlineRevenue, 0.01)
        assertEquals(1, snapshot.walkInOrdersCount)
        assertEquals(200.0, snapshot.walkInRevenue, 0.01)

        // Khata & Payroll
        assertEquals(100.0, snapshot.todayRepaidAmount, 0.01)
        assertEquals(50.0, snapshot.todayCreditGiven, 0.01)
        assertEquals(50.0, snapshot.netKhataInflowToday, 0.01)
        assertEquals(6000.0, snapshot.committedMonthlyPayroll, 0.01)
        assertEquals(3500.0, snapshot.outstandingSalaryOwed, 0.01)
        assertEquals(500.0, snapshot.outstandingStaffAdvances, 0.01)

        // Low stock
        assertEquals(1, snapshot.lowStockTotalCount)
        assertEquals(0, snapshot.outOfStockCount)
    }

    @Test
    fun calculateMonthlyAndWeeklyTrends_returnsRequestedBuckets() {
        val now = System.currentTimeMillis()
        val sales = listOf(
            Sale(id = "s1", datetime = now, totalAmount = 500.0, finalAmount = 500.0, paymentMode = "CASH", receivedAmount = 500.0)
        )
        val items = listOf(
            SaleItem(id = "i1", saleId = "s1", productId = "p1", quantity = 5.0, costPrice = 60.0, subtotal = 500.0, totalCost = 300.0)
        )

        val monthly6 = PnlCalculations.calculateMonthlyTrend(
            span = MonthlyTrendSpan.SIX_MONTHS,
            sales = sales,
            allSaleItems = items,
            products = emptyList(),
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            nowMillis = now
        )
        assertEquals(6, monthly6.points.size)
        assertEquals(200.0, monthly6.points.last().netProfit, 0.01)

        val weekly7 = PnlCalculations.calculateSalesTrend(
            span = SalesTrendSpan.SEVEN_DAYS,
            sales = sales,
            allSaleItems = items,
            products = emptyList(),
            nowMillis = now
        )
        assertEquals(7, weekly7.points.size)
        assertEquals(500.0, weekly7.totalRevenue, 0.01)
        assertTrue(weekly7.points.last().label == "Today")
    }

    @Test
    fun buildSnapshot_deduplicatesLinkedStockLossAndKeepsOwnersDrawingOutsideNetProfit() {
        val now = System.currentTimeMillis()
        val prod = Product(id = "p1", nameEn = "Sugar", unitType = "kg", costPrice = 40.0, sellingPrice = 50.0, currentStock = 20.0)
        val sale = Sale(id = "s1", datetime = now, totalAmount = 500.0, finalAmount = 500.0, paymentMode = "CASH", receivedAmount = 500.0)
        val saleItem = SaleItem(id = "si1", saleId = "s1", productId = "p1", quantity = 10.0, unitPrice = 50.0, costPrice = 40.0, subtotal = 500.0, totalCost = 400.0)

        val damagedPlan = com.example.util.StockOutAccountingHelper.buildStockOutPlan(
            product = prod,
            quantity = 1.5, // ₹60 cost loss
            reasonType = com.example.util.StockOutReasonType.DAMAGED,
            notes = "Burst bag",
            nowMillis = now,
            stockMovementId = "mov_dmg"
        )
        val personalPlan = com.example.util.StockOutAccountingHelper.buildStockOutPlan(
            product = prod,
            quantity = 1.0, // ₹40 owner's drawing (outside net profit)
            reasonType = com.example.util.StockOutReasonType.PERSONAL,
            notes = "Home use",
            nowMillis = now,
            stockMovementId = "mov_pers"
        )
        val otherOffPlan = com.example.util.StockOutAccountingHelper.buildStockOutPlan(
            product = prod,
            quantity = 2.0, // ₹80 cost, NOT counted as expense
            reasonType = com.example.util.StockOutReasonType.OTHER,
            countAsShopExpenseForOther = false,
            notes = "Audit",
            nowMillis = now,
            stockMovementId = "mov_other_off"
        )

        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        val manualExpense = Expense(id = "e_rent", date = "$todayStr 09:00:00", category = "ELECTRICITY", amount = 15.0, note = "Lights")

        val allExpenses = listOfNotNull(manualExpense, damagedPlan.linkedExpense, personalPlan.linkedExpense, otherOffPlan.linkedExpense)
        val allStockOuts = listOf(damagedPlan.stockOutEntry, personalPlan.stockOutEntry, otherOffPlan.stockOutEntry)

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale),
            allSaleItems = listOf(saleItem),
            products = listOf(prod),
            expenses = allExpenses,
            stockOutEntries = allStockOuts,
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList(),
            nowMillis = now
        )

        // Gross Profit = 500 - 400 = 100
        assertEquals(100.0, snapshot.grossProfit, 0.01)
        // Shop operating expenses excludes both Stock Loss (60) and Owner's Drawing (40)
        assertEquals(15.0, snapshot.shopExpensesTotal, 0.01)
        // Stock Loss counted ONCE (60 from damagedPlan, 0 from personal, 0 from otherOff)
        assertEquals(60.0, snapshot.stockLossTotal, 0.01)
        // Owner's Drawing counted ONCE (40) and kept outside net profit
        assertEquals(40.0, snapshot.ownersDrawingTotal, 0.01)
        // Net Profit = 100 - 15 - 60 = 25 (NOT reduced by Owner's Drawing 40 or Other-OFF 80)
        assertEquals(25.0, snapshot.netProfit, 0.01)

        // Dashboard Profit includes today's Stock Loss (60), ignores Owner's Drawing & Other(OFF)
        // Today Gross Bill Profit (100) - Today Stock Loss (60) = 40
        val dashboardProfit = PnlCalculations.calculateTodayDashboardProfit(
            sales = listOf(sale),
            allSaleItems = listOf(saleItem),
            products = listOf(prod),
            expenses = allExpenses,
            stockOutEntries = allStockOuts,
            nowMillis = now
        )
        assertEquals(40.0, dashboardProfit, 0.01)
    }

    @Test
    fun undoStockOutRestoresProfitAndRemovesStockLoss() {
        val now = System.currentTimeMillis()
        val prod = Product(id = "p1", nameEn = "Milk", unitType = "packet", costPrice = 25.0, sellingPrice = 30.0, currentStock = 10.0)
        val sale = Sale(id = "s1", datetime = now, totalAmount = 150.0, finalAmount = 150.0, paymentMode = "CASH", receivedAmount = 150.0)
        val saleItem = SaleItem(id = "si1", saleId = "s1", productId = "p1", quantity = 5.0, unitPrice = 30.0, costPrice = 25.0, subtotal = 150.0, totalCost = 125.0)

        val expiredPlan = com.example.util.StockOutAccountingHelper.buildStockOutPlan(
            product = prod,
            quantity = 2.0, // ₹50 cost loss
            reasonType = com.example.util.StockOutReasonType.EXPIRED,
            nowMillis = now,
            stockMovementId = "mov_exp"
        )

        // Before undo: Gross Profit 25 - Stock Loss 50 = -25
        val beforeUndo = PnlCalculations.calculateTodayDashboardProfit(
            sales = listOf(sale),
            allSaleItems = listOf(saleItem),
            products = listOf(expiredPlan.updatedProduct),
            expenses = listOfNotNull(expiredPlan.linkedExpense),
            stockOutEntries = listOf(expiredPlan.stockOutEntry),
            nowMillis = now
        )
        assertEquals(-25.0, beforeUndo, 0.01)

        // After undo (linked expense + stock movement deleted): profit returns to +25
        val afterUndo = PnlCalculations.calculateTodayDashboardProfit(
            sales = listOf(sale),
            allSaleItems = listOf(saleItem),
            products = listOf(prod),
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            nowMillis = now
        )
        assertEquals(25.0, afterUndo, 0.01)
    }

    @Test
    fun buildSnapshot_adjustsOnlineAndWalkInChannelsAndProductBiForReturnsAndExchanges() {
        val now = System.currentTimeMillis()
        val prodA = Product(
            id = "p_tea",
            nameEn = "Tea",
            category = "Beverages",
            unitType = "packet",
            costPrice = 40.0,
            sellingPrice = 50.0,
            currentStock = 10.0
        )
        val prodB = Product(
            id = "p_coffee",
            nameEn = "Coffee",
            category = "Beverages",
            unitType = "packet",
            costPrice = 80.0,
            sellingPrice = 100.0,
            currentStock = 5.0
        )

        val onlineSale = Sale(
            id = "online_s1",
            datetime = now,
            totalAmount = 150.0,
            finalAmount = 150.0,
            paymentMode = "UPI",
            receivedAmount = 150.0,
            notes = "[ONLINE] Order #1"
        )
        val walkInSale = Sale(
            id = "walk_s2",
            datetime = now,
            totalAmount = 100.0,
            finalAmount = 100.0,
            paymentMode = "CASH",
            receivedAmount = 100.0
        )
        val saleItems = listOf(
            SaleItem(id = "si_on", saleId = onlineSale.id, productId = prodA.id, unitType = "packet", quantity = 3.0, unitPrice = 50.0, costPrice = 40.0, subtotal = 150.0, totalCost = 120.0),
            SaleItem(id = "si_wk", saleId = walkInSale.id, productId = prodA.id, unitType = "packet", quantity = 2.0, unitPrice = 50.0, costPrice = 40.0, subtotal = 100.0, totalCost = 80.0)
        )

        // Return 1 packet Tea (₹50) from online sale (refund ₹50 UPI)
        val onlineRet = SaleReturn(
            id = "ret_on",
            saleId = onlineSale.id,
            type = "RETURN",
            totalRefundAmount = 50.0,
            paymentMode = "UPI",
            datetime = now
        )
        // Return 1 packet Tea (₹50) from walk-in sale & replace with 1 packet Coffee (₹100) -> +₹50 CASH
        val walkInEx = SaleReturn(
            id = "ret_wk_ex",
            saleId = walkInSale.id,
            type = "REPLACE",
            totalRefundAmount = -50.0,
            paymentMode = "CASH",
            datetime = now
        )
        val returnItems = listOf(
            ReturnItem(id = "ri_on_1", returnId = onlineRet.id, productId = prodA.id, unitType = "packet", quantity = 1.0, unitPrice = 50.0, subtotal = 50.0, action = "refund"),
            ReturnItem(id = "ri_wk_1", returnId = walkInEx.id, productId = prodA.id, unitType = "packet", quantity = 1.0, unitPrice = 50.0, subtotal = 50.0, action = "refund"),
            ReturnItem(id = "ri_wk_2", returnId = walkInEx.id, productId = prodB.id, unitType = "packet", quantity = 1.0, unitPrice = 100.0, subtotal = 100.0, action = "replace")
        )

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(onlineSale, walkInSale),
            allSaleItems = saleItems,
            products = listOf(prodA, prodB),
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList(),
            saleReturns = listOf(onlineRet, walkInEx),
            allReturnItems = returnItems,
            nowMillis = now
        )

        // Online channel: 150 - 50 = 100 rev, 120 - 40 = 80 cogs -> 20 gross profit
        assertEquals(100.0, snapshot.onlineRevenue, 0.01)
        assertEquals(20.0, snapshot.onlineGrossProfit, 0.01)
        // Walk-in channel: 100 + 50 = 150 rev, 80 - 40 + 80 = 120 cogs -> 30 gross profit
        assertEquals(150.0, snapshot.walkInRevenue, 0.01)
        assertEquals(30.0, snapshot.walkInGrossProfit, 0.01)

        // Product BI: Tea sold 5 - 2 = 3 pkts (rev 150, cogs 120, profit 30); Coffee = 1 pkt (rev 100, cogs 80, profit 20)
        val teaStat = snapshot.biSummary.productAnalytics.first { it.productId == prodA.id }
        val coffeeStat = snapshot.biSummary.productAnalytics.first { it.productId == prodB.id }
        assertEquals(3.0, teaStat.qtySold, 0.001)
        assertEquals(150.0, teaStat.revenue, 0.01)
        assertEquals(120.0, teaStat.cogs, 0.01)
        assertEquals(30.0, teaStat.grossProfit, 0.01)

        assertEquals(1.0, coffeeStat.qtySold, 0.001)
        assertEquals(100.0, coffeeStat.revenue, 0.01)
        assertEquals(80.0, coffeeStat.cogs, 0.01)
        assertEquals(20.0, coffeeStat.grossProfit, 0.01)
    }

    @Test
    fun buildSnapshot_andMonthlyTrend_countShopExpenseUseOnceInShopExpensesAndNotInStockLoss() {
        val now = System.currentTimeMillis()
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        val prod = Product(id = "p_tea", nameEn = "Tea Pack", unitType = "packet", costPrice = 50.0, sellingPrice = 70.0, currentStock = 30.0)
        val sale = Sale(id = "s1", datetime = now, totalAmount = 700.0, finalAmount = 700.0, paymentMode = "CASH", receivedAmount = 700.0)
        val saleItem = SaleItem(id = "si1", saleId = "s1", productId = prod.id, quantity = 10.0, unitPrice = 70.0, costPrice = 50.0, subtotal = 700.0, totalCost = 500.0)

        // 1) Shop Expense Use: 1 packet = ₹50 cost -> Shop Expense once, NOT Stock Loss
        val shopUsePlan = com.example.util.StockOutAccountingHelper.buildStockOutPlan(
            product = prod,
            quantity = 1.0,
            reasonType = com.example.util.StockOutReasonType.SHOP_EXPENSE,
            notes = "Staff tea",
            nowMillis = now,
            stockMovementId = "mov_shop_use"
        )
        // 2) Damaged: 1 packet = ₹50 cost -> Stock Loss once
        val damagedPlan = com.example.util.StockOutAccountingHelper.buildStockOutPlan(
            product = prod,
            quantity = 1.0,
            reasonType = com.example.util.StockOutReasonType.DAMAGED,
            notes = "Torn pack",
            nowMillis = now,
            stockMovementId = "mov_damaged"
        )
        // 3) Personal Use: 1 packet = ₹50 cost -> Owner's Drawing (excluded from P&L)
        val personalPlan = com.example.util.StockOutAccountingHelper.buildStockOutPlan(
            product = prod,
            quantity = 1.0,
            reasonType = com.example.util.StockOutReasonType.PERSONAL,
            notes = "Home use",
            nowMillis = now,
            stockMovementId = "mov_personal"
        )
        // Manual operating expense: ₹20
        val manualExpense = Expense(id = "e_clean", date = "$todayStr 10:00:00", category = "DAILY_MISC", amount = 20.0, note = "Broom")

        val allExpenses = listOfNotNull(manualExpense, shopUsePlan.linkedExpense, damagedPlan.linkedExpense, personalPlan.linkedExpense)
        val allStockOuts = listOf(shopUsePlan.stockOutEntry, damagedPlan.stockOutEntry, personalPlan.stockOutEntry)

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale),
            allSaleItems = listOf(saleItem),
            products = listOf(prod),
            expenses = allExpenses,
            stockOutEntries = allStockOuts,
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList(),
            nowMillis = now
        )

        // Gross Profit = 700 - 500 = 200
        assertEquals(200.0, snapshot.grossProfit, 0.01)
        // Shop Expenses = ₹20 (manual) + ₹50 (Shop Use linked expense, counted ONCE, not double-counted) = ₹70
        assertEquals(70.0, snapshot.shopExpensesTotal, 0.01)
        // Stock Loss = ₹50 (Damaged ONLY — Shop Use is NOT in Stock Loss)
        assertEquals(50.0, snapshot.stockLossTotal, 0.01)
        // Dedicated Stock-Out report line for Shop Expense Use = ₹50
        assertEquals(50.0, snapshot.shopExpenseStockOutTotal, 0.01)
        // Owner's Drawing = ₹50 (excluded from Net Profit)
        assertEquals(50.0, snapshot.personalUseStockOutTotal, 0.01)
        assertEquals(50.0, snapshot.ownersDrawingTotal, 0.01)
        // Combined Stock Removed = 50 (Loss) + 50 (Shop Use) + 50 (Personal) = 150
        assertEquals(150.0, snapshot.combinedStockRemovedTotal, 0.01)
        // Net Profit = 200 - 70 (Shop Exp incl. Shop Use once) - 50 (Stock Loss) = 80
        assertEquals(80.0, snapshot.netProfit, 0.01)

        // Monthly trend also counts Shop Expense Use ONCE in expenses (70), NOT in stockLoss (50)
        val monthly = PnlCalculations.calculateMonthlyTrend(
            span = MonthlyTrendSpan.SIX_MONTHS,
            sales = listOf(sale),
            allSaleItems = listOf(saleItem),
            products = listOf(prod),
            expenses = allExpenses,
            stockOutEntries = allStockOuts,
            nowMillis = now
        )
        val currentMonth = monthly.points.last()
        assertEquals(70.0, currentMonth.expenses, 0.01)
        assertEquals(50.0, currentMonth.stockLoss, 0.01)
        assertEquals(80.0, currentMonth.netProfit, 0.01)
    }

    @Test
    fun crossScreenParity_categoryNettingAndSummaryAndSnapshotAgreeAfterReturnAndExchange() {
        val now = System.currentTimeMillis()
        val dishwash = Product(
            id = "p_dish",
            nameEn = "Tao Lime Dishwash",
            category = "Cleaning",
            unitType = "piece",
            costPrice = 44.17,
            sellingPrice = 50.0,
            currentStock = 10.0
        )
        val soap = Product(
            id = "p_soap",
            nameEn = "Small Soap",
            category = "Personal Care",
            unitType = "piece",
            costPrice = 3.65,
            sellingPrice = 5.0,
            currentStock = 20.0
        )
        val snack = Product(
            id = "p_snack",
            nameEn = "Chips",
            category = "Snacks",
            unitType = "piece",
            costPrice = 15.0,
            sellingPrice = 20.0,
            currentStock = 15.0
        )

        val sale1 = Sale(id = "50695D", datetime = now, totalAmount = 50.0, finalAmount = 50.0, paymentMode = "CASH", receivedAmount = 50.0)
        val sale2 = Sale(id = "FA2F53", datetime = now, totalAmount = 20.0, finalAmount = 20.0, paymentMode = "CASH", receivedAmount = 20.0)
        val saleItems = listOf(
            SaleItem(id = "si1", saleId = sale1.id, productId = dishwash.id, quantity = 1.0, unitPrice = 50.0, costPrice = 44.17, subtotal = 50.0, totalCost = 44.17),
            SaleItem(id = "si2", saleId = sale2.id, productId = snack.id, quantity = 1.0, unitPrice = 20.0, costPrice = 15.0, subtotal = 20.0, totalCost = 15.0)
        )
        val exchange = SaleReturn(
            id = "ret_ex_1",
            saleId = sale1.id,
            type = "REPLACE",
            totalRefundAmount = 45.0,
            returnedAmount = 50.0,
            exchangeAmount = 5.0,
            paymentMode = "CASH",
            datetime = now
        )
        val returnItems = listOf(
            ReturnItem(id = "ri1", returnId = exchange.id, productId = dishwash.id, quantity = 1.0, unitPrice = 50.0, subtotal = 50.0, action = "refund"),
            ReturnItem(id = "ri2", returnId = exchange.id, productId = soap.id, quantity = 1.0, unitPrice = 5.0, subtotal = 5.0, action = "replace")
        )
        val products = listOf(dishwash, soap, snack)

        val summary = PnlCalculations.calculatePeriodSalesSummary(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale1, sale2),
            allSaleItems = saleItems,
            products = products,
            saleReturns = listOf(exchange),
            allReturnItems = returnItems,
            nowMillis = now
        )
        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale1, sale2),
            allSaleItems = saleItems,
            products = products,
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList(),
            saleReturns = listOf(exchange),
            allReturnItems = returnItems,
            nowMillis = now
        )
        val categoryStats = PnlCalculations.computeCategoryMarginStats(
            filteredSales = listOf(sale1, sale2),
            allSaleItems = saleItems,
            filteredReturns = listOf(exchange),
            allReturnItems = returnItems,
            products = products,
            isBn = false,
            allSalesById = mapOf(sale1.id to sale1, sale2.id to sale2)
        )
        val billAdjs = com.example.util.ReturnExchangeCalculator.computeBillReturnAdjustments(
            sales = listOf(sale1, sale2),
            allSaleItems = saleItems,
            allReturns = listOf(exchange),
            allReturnItems = returnItems,
            productMap = products.associateBy { it.id }
        )

        // Net revenue = 70 - 50 + 5 = 25.00; Gross profit = (50 - 44.17 - (50 - 44.17)) + (5 - 3.65) + (20 - 15) = 6.35
        assertEquals(25.0, summary.totalBilledRevenue, 0.01)
        assertEquals(6.35, summary.grossBilledProfit, 0.01)
        assertEquals(summary.totalBilledRevenue, snapshot.totalRevenue, 0.01)
        assertEquals(summary.grossBilledProfit, snapshot.grossProfit, 0.01)

        val billSumProfit = billAdjs[sale1.id]!!.effectiveProfit + PnlCalculations.calculateBillProfit(sale2, listOf(saleItems[1]), products.associateBy { it.id })
        assertEquals(6.35, billSumProfit, 0.01)

        // Category Cleaning fully returned & netted to 0; Personal Care (5.0 sales, 1.35 profit, 20% share); Snacks (20.0 sales, 5.0 profit, 80% share)
        assertTrue(categoryStats.none { it.name == "Cleaning" })
        val totalCatSales = categoryStats.sumOf { it.sales }
        val totalCatProfit = categoryStats.sumOf { it.profit }
        val totalCatShare = categoryStats.sumOf { it.salesSharePct }
        assertEquals(25.0, totalCatSales, 0.01)
        assertEquals(6.35, totalCatProfit, 0.01)
        assertEquals(100.0, totalCatShare, 0.01)
        assertEquals(20.0, categoryStats.first { it.name == "Personal Care" }.salesSharePct, 0.01)
        assertEquals(80.0, categoryStats.first { it.name == "Snacks" }.salesSharePct, 0.01)

        val widgetSnap = com.example.ui.screens.settings.computeTodayWidgetSnapshot(
            sales = listOf(sale1, sale2),
            saleItems = saleItems,
            products = products,
            lowStockProducts = emptyList(),
            dailyGoal = 1000,
            nowMillis = now,
            saleReturns = listOf(exchange),
            allReturnItems = returnItems
        )
        assertEquals(25.0, widgetSnap.todaySalesTotal, 0.01)
        assertEquals(6.35, widgetSnap.profitAmount, 0.01)
        assertEquals(25.0, widgetSnap.cashTotal, 0.01)
    }
}
