package com.example.data.ai

import com.example.data.model.Customer
import com.example.data.model.Expense
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.ui.screens.pnl.buildCleanShareableAdvice
import com.example.util.PnlCalculations
import com.example.util.PnlTimeRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class AdvisorIntelligenceEngineTest {

    private val dayMs = 24L * 60L * 60L * 1000L

    private fun timeOnDay(dayOffset: Int, hour: Int, minute: Int = 0): Long {
        return Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }.timeInMillis
    }

    @Test
    fun `margin alert uses store own 7-day average baseline rather than fixed 8 percent`() {
        val now = timeOnDay(0, 15, 0)
        // Store naturally runs at ~6% margin (cost 94, sell 100) for the past 7 days, and today is 5.5% (drop = 0.5 pts <= 1.5 pts)
        val lowBaselineProd = Product(id = "p_rice", nameEn = "Rice", unitType = "kg", costPrice = 94.0, sellingPrice = 100.0, currentStock = 50.0, lowStockThreshold = 5.0)
        val salesLow = listOf(
            Sale(id = "s_today", datetime = timeOnDay(0, 11), totalAmount = 1000.0, finalAmount = 1000.0, paymentMode = "CASH"),
            Sale(id = "s_d2", datetime = timeOnDay(-2, 11), totalAmount = 5000.0, finalAmount = 5000.0, paymentMode = "CASH")
        )
        val itemsLow = listOf(
            // Today: 5.5% margin (rev 1000, cost 945 -> profit 55)
            SaleItem(id = "i1", saleId = "s_today", productId = "p_rice", productNameEn = "Rice", unitType = "kg", quantity = 10.0, unitPrice = 100.0, costPrice = 94.5, subtotal = 1000.0, totalCost = 945.0),
            // 2 days ago: 6.0% margin (rev 5000, cost 4700 -> profit 300)
            SaleItem(id = "i2", saleId = "s_d2", productId = "p_rice", productNameEn = "Rice", unitType = "kg", quantity = 50.0, unitPrice = 100.0, costPrice = 94.0, subtotal = 5000.0, totalCost = 4700.0)
        )
        val snapLow = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = salesLow, allSaleItems = itemsLow, products = listOf(lowBaselineProd),
            expenses = emptyList(), stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val reportLow = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapLow, products = listOf(lowBaselineProd), sales = salesLow, allSaleItems = itemsLow,
            isBn = false, nowMillis = now
        )
        assertEquals(6.0, reportLow.last7DayAvgMarginPct ?: 0.0, 0.1)
        assertFalse(
            "Should NOT fire low_margin when today (5.5%) is only 0.5 pts below 7d avg (6.0%)",
            reportLow.anomalies.any { it.id == "low_margin" }
        )

        // Now test a high-margin store (7d avg 14%) dipping to 12% today (drop = 2.0 pts > 1.5 pts) -> MUST alert even though > 8%!
        val itemsDrop = listOf(
            SaleItem(id = "i3", saleId = "s_today", productId = "p_rice", productNameEn = "Rice", unitType = "kg", quantity = 10.0, unitPrice = 100.0, costPrice = 88.0, subtotal = 1000.0, totalCost = 880.0),
            SaleItem(id = "i4", saleId = "s_d2", productId = "p_rice", productNameEn = "Rice", unitType = "kg", quantity = 50.0, unitPrice = 100.0, costPrice = 86.0, subtotal = 5000.0, totalCost = 4300.0)
        )
        val snapDrop = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = salesLow, allSaleItems = itemsDrop, products = listOf(lowBaselineProd),
            expenses = emptyList(), stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val reportDrop = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapDrop, products = listOf(lowBaselineProd), sales = salesLow, allSaleItems = itemsDrop,
            isBn = false, nowMillis = now
        )
        assertEquals(14.0, reportDrop.last7DayAvgMarginPct ?: 0.0, 0.1)
        assertTrue(
            "MUST fire low_margin when today (12%) is 2.0 pts below 7d avg (14%)",
            reportDrop.anomalies.any { it.id == "low_margin" }
        )
    }

    @Test
    fun `fair Today vs Yesterday compares up to same time of day and suppresses morning revenue drop alert`() {
        val prod = Product(id = "p1", nameEn = "Atta", unitType = "kg", costPrice = 35.0, sellingPrice = 40.0, currentStock = 40.0, lowStockThreshold = 5.0)
        val sales = listOf(
            // Today 9:30 AM: ₹400
            Sale(id = "s_today_am", datetime = timeOnDay(0, 9, 30), totalAmount = 400.0, finalAmount = 400.0, paymentMode = "CASH"),
            // Yesterday 9:00 AM: ₹1,000 (within same-time window at 10 AM)
            Sale(id = "s_yest_am", datetime = timeOnDay(-1, 9, 0), totalAmount = 1000.0, finalAmount = 1000.0, paymentMode = "CASH"),
            // Yesterday 7:00 PM: ₹9,000 (OUTSIDE same-time window at 10 AM AND at 2 PM!)
            Sale(id = "s_yest_pm", datetime = timeOnDay(-1, 19, 0), totalAmount = 9000.0, finalAmount = 9000.0, paymentMode = "UPI")
        )
        val items = listOf(
            SaleItem(id = "si1", saleId = "s_today_am", productId = "p1", productNameEn = "Atta", unitType = "kg", quantity = 10.0, unitPrice = 40.0, costPrice = 35.0, subtotal = 400.0, totalCost = 350.0),
            SaleItem(id = "si2", saleId = "s_yest_am", productId = "p1", productNameEn = "Atta", unitType = "kg", quantity = 25.0, unitPrice = 40.0, costPrice = 35.0, subtotal = 1000.0, totalCost = 875.0),
            SaleItem(id = "si3", saleId = "s_yest_pm", productId = "p1", productNameEn = "Atta", unitType = "kg", quantity = 225.0, unitPrice = 40.0, costPrice = 35.0, subtotal = 9000.0, totalCost = 7875.0)
        )

        // Check at 10:00 AM (morning): should compare ONLY against yesterday's ₹1,000 (not ₹10,000), label "so far today", and NEVER fire rev_dip!
        val morningNow = timeOnDay(0, 10, 0)
        val snapMorning = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = sales, allSaleItems = items, products = listOf(prod),
            expenses = emptyList(), stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = morningNow
        )
        val morningReport = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapMorning, products = listOf(prod), sales = sales, allSaleItems = items,
            isBn = false, nowMillis = morningNow
        )
        val morningCmp = morningReport.periodComparison!!
        assertEquals(1000.0, morningCmp.previousRevenue, 0.01)
        assertTrue(morningCmp.comparisonLabel.contains("So far today", ignoreCase = true))
        assertTrue(morningCmp.isMorningPartialDay)
        assertFalse("Morning partial day must NEVER emit rev_dip anomaly", morningReport.anomalies.any { it.id == "rev_dip" })

        // Check at 2:00 PM (afternoon): compares against yesterday up to 2:00 PM (₹1,000), and ₹400 is -60% (< -20%) -> fires rev_dip!
        val afternoonNow = timeOnDay(0, 14, 0)
        val snapAfternoon = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = sales, allSaleItems = items, products = listOf(prod),
            expenses = emptyList(), stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = afternoonNow
        )
        val afternoonReport = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapAfternoon, products = listOf(prod), sales = sales, allSaleItems = items,
            isBn = false, nowMillis = afternoonNow
        )
        assertEquals(1000.0, afternoonReport.periodComparison!!.previousRevenue, 0.01)
        assertTrue("Afternoon >20% drop vs yesterday same-time should fire rev_dip", afternoonReport.anomalies.any { it.id == "rev_dip" })
    }

    @Test
    fun `expense spike alerts only when strictly more than 30 percent above previous period`() {
        val now = timeOnDay(0, 15, 0)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        val yestStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now - dayMs))

        // Exactly +30% (1000 -> 1300) -> NO alert
        val exact30Expenses = listOf(
            Expense(id = "e1", date = todayStr, category = "Misc", amount = 1300.0),
            Expense(id = "e2", date = yestStr, category = "Misc", amount = 1000.0)
        )
        val snap30 = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = emptyList(), allSaleItems = emptyList(), products = emptyList(),
            expenses = exact30Expenses, stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val report30 = AdvisorIntelligenceEngine.buildReport(
            snapshot = snap30, products = emptyList(), sales = emptyList(), allSaleItems = emptyList(),
            expenses = exact30Expenses, isBn = false, nowMillis = now
        )
        assertFalse("Exactly 30% increase should not trigger exp_spike", report30.anomalies.any { it.id == "exp_spike" })

        // +35% (1000 -> 1350) -> MUST alert
        val over30Expenses = listOf(
            Expense(id = "e3", date = todayStr, category = "Misc", amount = 1350.0),
            Expense(id = "e4", date = yestStr, category = "Misc", amount = 1000.0)
        )
        val snap35 = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = emptyList(), allSaleItems = emptyList(), products = emptyList(),
            expenses = over30Expenses, stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val report35 = AdvisorIntelligenceEngine.buildReport(
            snapshot = snap35, products = emptyList(), sales = emptyList(), allSaleItems = emptyList(),
            expenses = over30Expenses, isBn = false, nowMillis = now
        )
        assertTrue("35% increase (>30%) must trigger exp_spike", report35.anomalies.any { it.id == "exp_spike" })
    }

    @Test
    fun `restock math skips 0-sales-30d items, excludes missing cost price from budget, converts packet-piece units, and caps at 60 days`() {
        val now = timeOnDay(0, 15, 0)

        // 1. Low stock but ZERO sales in last 30 days -> MUST be skipped from restockItems!
        val deadLowStock = Product(
            id = "p_dead", nameEn = "Old Candle", unitType = "piece",
            costPrice = 10.0, sellingPrice = 15.0, currentStock = 0.0, lowStockThreshold = 10.0
        )
        // 2. Fast seller with NO cost price (costPrice = 0.0) -> included in restock list with estimatedCost = null, EXCLUDED from budget!
        val noCostProd = Product(
            id = "p_nocost", nameEn = "Loose Hing", unitType = "piece",
            costPrice = 0.0, sellingPrice = 50.0, currentStock = 0.0, lowStockThreshold = 5.0
        )
        // 3. Packet-stocked product (costPrice = ₹100/packet, 10 pieces/packet), sold 30 pieces in 7d (= 3 packets -> 14d cover = 6 packets -> ₹600)
        val pktProd = Product(
            id = "p_biscuit_pkt", nameEn = "Biscuit Pack", unitType = "packet",
            secondaryUnitType = "piece", secondaryUnitRatio = 10.0,
            costPrice = 100.0, sellingPrice = 120.0, currentStock = 0.0, lowStockThreshold = 2.0
        )
        // 4. Piece-stocked product (costPrice = ₹5/piece, 12 pieces/packet), sold 3 packets in 7d (= 36 pieces -> 14d cover = 72 pieces -> ₹360)
        val pieceProd = Product(
            id = "p_pen_pcs", nameEn = "Ball Pen", unitType = "piece",
            secondaryUnitType = "packet", secondaryUnitRatio = 12.0,
            costPrice = 5.0, sellingPrice = 8.0, currentStock = 0.0, lowStockThreshold = 5.0
        )
        // 5. Huge lowStockThreshold (500) on slow seller (sold 3 pcs in 30d = 0.1/day -> 60-day cap = 6 pcs!)
        val cappedProd = Product(
            id = "p_capped", nameEn = "Specialty Spice", unitType = "piece",
            costPrice = 20.0, sellingPrice = 30.0, currentStock = 1.0, lowStockThreshold = 500.0
        )

        val products = listOf(deadLowStock, noCostProd, pktProd, pieceProd, cappedProd)
        val sales = listOf(
            Sale(id = "s_3d", datetime = now - (3L * dayMs), totalAmount = 1000.0, finalAmount = 1000.0, paymentMode = "CASH"),
            Sale(id = "s_20d", datetime = now - (20L * dayMs), totalAmount = 90.0, finalAmount = 90.0, paymentMode = "CASH"),
            Sale(id = "s_45d", datetime = now - (45L * dayMs), totalAmount = 15.0, finalAmount = 15.0, paymentMode = "CASH")
        )
        val items = listOf(
            SaleItem(id = "i1", saleId = "s_3d", productId = "p_nocost", productNameEn = "Loose Hing", unitType = "piece", quantity = 7.0, unitPrice = 50.0, costPrice = 0.0, subtotal = 350.0, totalCost = 0.0),
            SaleItem(id = "i2", saleId = "s_3d", productId = "p_biscuit_pkt", productNameEn = "Biscuit Pack", unitType = "piece", quantity = 30.0, unitPrice = 12.0, costPrice = 10.0, subtotal = 360.0, totalCost = 300.0),
            SaleItem(id = "i3", saleId = "s_3d", productId = "p_pen_pcs", productNameEn = "Ball Pen", unitType = "packet", quantity = 3.0, unitPrice = 96.0, costPrice = 60.0, subtotal = 288.0, totalCost = 180.0),
            SaleItem(id = "i4", saleId = "s_20d", productId = "p_capped", productNameEn = "Specialty Spice", unitType = "piece", quantity = 3.0, unitPrice = 30.0, costPrice = 20.0, subtotal = 90.0, totalCost = 60.0),
            // 45 days ago sale for Old Candle -> outside 30-day window!
            SaleItem(id = "i5", saleId = "s_45d", productId = "p_dead", productNameEn = "Old Candle", unitType = "piece", quantity = 5.0, unitPrice = 15.0, costPrice = 10.0, subtotal = 75.0, totalCost = 50.0)
        )

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = sales, allSaleItems = items, products = products,
            expenses = emptyList(), stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val report = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot, products = products, sales = sales, allSaleItems = items,
            isBn = false, nowMillis = now
        )

        // 1. Dead low-stock item (0 sales in 30d) MUST be skipped
        assertNull("Items with 0 sales in 30d must be skipped", report.restockItems.firstOrNull { it.product.id == "p_dead" })

        // 2. Missing cost price item has null estimatedCost & counted in missingCostPriceCount
        val noCostRec = report.restockItems.firstOrNull { it.product.id == "p_nocost" }
        assertNotNull(noCostRec)
        assertNull("Item with no costPrice must have null estimatedCost (not ₹0)", noCostRec!!.estimatedCost)
        assertFalse(noCostRec.hasCostPrice)
        assertEquals(1, report.missingCostPriceCount)

        // 3. Packet/piece conversions before multiplying by costPrice
        val pktRec = report.restockItems.firstOrNull { it.product.id == "p_biscuit_pkt" }
        assertNotNull(pktRec)
        assertEquals(3.0, pktRec!!.soldLast7Days, 0.01) // 30 pcs / 10 pcs-per-pkt = 3 pkts
        assertEquals(6.0, pktRec.suggestedBuyQty, 0.01) // 14d cover = 6 pkts
        assertEquals(600.0, pktRec.estimatedCost ?: -1.0, 0.01) // 6 pkts * ₹100/pkt
        assertEquals(600.0, AdvisorIntelligenceEngine.estimateRestockCost(pktProd, 60.0, "piece") ?: -1.0, 0.01)

        val pieceRec = report.restockItems.firstOrNull { it.product.id == "p_pen_pcs" }
        assertNotNull(pieceRec)
        assertEquals(36.0, pieceRec!!.soldLast7Days, 0.01) // 3 pkts * 12 pcs/pkt = 36 pcs
        assertEquals(72.0, pieceRec.suggestedBuyQty, 0.01) // 14d cover = 72 pcs
        assertEquals(360.0, pieceRec.estimatedCost ?: -1.0, 0.01) // 72 pcs * ₹5/pc
        assertEquals(360.0, AdvisorIntelligenceEngine.estimateRestockCost(pieceProd, 6.0, "packet") ?: -1.0, 0.01)

        // 4. 60-day stock cap: dailyRate = 3/30 = 0.1/day -> max 60d stock = 6 pcs -> stock 1 -> max buy = 5 pcs (₹100), NOT 999 pcs!
        val cappedRec = report.restockItems.firstOrNull { it.product.id == "p_capped" }
        assertNotNull(cappedRec)
        assertEquals(5.0, cappedRec!!.suggestedBuyQty, 0.01)
        assertEquals(100.0, cappedRec.estimatedCost ?: -1.0, 0.01)

        // Total budget = ₹600 + ₹360 + ₹100 = ₹1,060 (excludes noCostProd completely)
        assertEquals(1060.0, report.totalRestockBudget, 0.01)

        // Offline Q&A explicitly prints "no cost price" for p_nocost
        val offlineRestockAnswer = AdvisorIntelligenceEngine.answerQuestionOffline(
            question = "How is Loose Hing stock?",
            snapshot = snapshot,
            report = report,
            products = products,
            customers = emptyList(),
            isBn = false
        )
        assertTrue("Expected 'no cost price' in answer: $offlineRestockAnswer", offlineRestockAnswer.contains("no cost price"))
    }

    @Test
    fun `Ask AI Gemini prompt omits Khata customer names and phones while offline matcher uses them locally`() {
        val now = timeOnDay(0, 15, 0)
        val customers = listOf(
            Customer(id = "c1", name = "Ramesh Chatterjee", phone = "9876543210", balance = 1850.0),
            Customer(id = "c2", name = "Sita Mondal", phone = "9123456789", balance = 650.0)
        )
        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = emptyList(), allSaleItems = emptyList(), products = emptyList(),
            expenses = emptyList(), stockOutEntries = emptyList(), customers = customers, suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val report = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot, products = emptyList(), sales = emptyList(), allSaleItems = emptyList(),
            customers = customers, isBn = false, nowMillis = now
        )

        val geminiPrompt = AiBusinessAdvisorService().buildChatContextPrompt(
            snapshot = snapshot,
            report = report,
            khataDueCustomerCount = customers.count { it.balance > 0.0 },
            period = PnlTimeRange.TODAY,
            isBn = false
        )
        assertFalse("Gemini prompt must NEVER contain customer name", geminiPrompt.contains("Ramesh"))
        assertFalse("Gemini prompt must NEVER contain customer name", geminiPrompt.contains("Sita"))
        assertFalse("Gemini prompt must NEVER contain phone number", geminiPrompt.contains("9876543210"))
        assertFalse("Gemini prompt must NEVER contain phone number", geminiPrompt.contains("9123456789"))
        assertTrue("Gemini prompt should include aggregate due count", geminiPrompt.contains("2 customers with pending dues"))
        assertTrue("Gemini prompt should include total receivables", geminiPrompt.contains("2500"))

        // Offline matcher still works locally with names
        val offlineKhata = AdvisorIntelligenceEngine.answerQuestionOffline(
            question = "Who owes the most Khata dues?",
            snapshot = snapshot,
            report = report,
            products = emptyList(),
            customers = customers,
            isBn = false
        )
        assertTrue("Offline Q&A should still show local customer name", offlineKhata.contains("Ramesh Chatterjee"))
    }

    @Test
    fun `Share Advice text strips all markdown symbols and starts with (1) Do this today`() {
        val offlineMd = """
            ### (1) Do this today
            * Reorder **Shampoo** - sold 130 pcs in 7 days, **OUT OF STOCK**
            ### (2) Profit Health
            * Revenue ₹2,500, Net Profit ₹300 (`12.0%` margin)
        """.trimIndent()

        val sharedOffline = buildCleanShareableAdvice(
            rawMarkdown = offlineMd,
            offlineBriefingMarkdown = offlineMd,
            isBn = false
        )
        assertTrue("Share text must start with '(1) Do this today', was:\n$sharedOffline", sharedOffline.startsWith("(1) Do this today"))
        assertFalse("Must contain no '#' markdown", sharedOffline.contains("#"))
        assertFalse("Must contain no '*' markdown", sharedOffline.contains("*"))
        assertFalse("Must contain no backtick markdown", sharedOffline.contains("`"))

        // Even when sharing Gemini AI Boost output that opens with Profitability instead of Do this today
        val geminiMd = """
            ### (1) Profitability & Margin Health
            * **Margin**: Strong 12% margin today.
        """.trimIndent()
        val sharedAi = buildCleanShareableAdvice(
            rawMarkdown = geminiMd,
            offlineBriefingMarkdown = offlineMd,
            isBn = false
        )
        assertTrue("Shared AI Boost text must also start with '(1) Do this today', was:\n$sharedAi", sharedAi.startsWith("(1) Do this today"))
        assertFalse("Must contain no '#' markdown", sharedAi.contains("#"))
        assertFalse("Must contain no '*' markdown", sharedAi.contains("*"))
    }

    @Test
    fun `omits period comparison on All Time range`() {
        val now = timeOnDay(0, 15, 0)
        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.ALL_TIME, sales = emptyList(), allSaleItems = emptyList(), products = emptyList(),
            expenses = emptyList(), stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val report = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot, products = emptyList(), sales = emptyList(), allSaleItems = emptyList(),
            isBn = false, nowMillis = now
        )
        assertNull("All Time should not synthesize a previous period comparison", report.periodComparison)
        assertTrue("Should still provide suggested Q&A questions", report.suggestedQuestions.isNotEmpty())
    }

    @Test
    fun `Price Check excludes Yippeei Noodles 9 percent item even with noisy historical SaleItem and includes sub-5 percent item`() {
        val now = timeOnDay(0, 15, 0)
        val yippeei = Product(
            id = "p_yippeei",
            nameEn = "Yippeei Noodles",
            unitType = "piece",
            costPrice = 4.55,
            sellingPrice = 5.00,
            currentStock = 20.0,
            lowStockThreshold = 5.0
        )
        val lowMarginSugar = Product(
            id = "p_sugar",
            nameEn = "Sugar",
            unitType = "kg",
            costPrice = 49.0,
            sellingPrice = 50.0, // 2.0% margin (< 5%)
            currentStock = 20.0,
            lowStockThreshold = 5.0
        )
        val sales = listOf(
            Sale(id = "s1", datetime = timeOnDay(0, 11), totalAmount = 100.0, finalAmount = 80.0, paymentMode = "CASH")
        )
        // Simulate noisy/discounted SaleItem that previously caused -8.3% for Yippeei
        val items = listOf(
            SaleItem(
                id = "si1",
                saleId = "s1",
                productId = "p_yippeei",
                productNameEn = "Yippeei Noodles",
                unitType = "piece",
                quantity = 2.0,
                unitPrice = 4.20,
                costPrice = 4.55,
                subtotal = 8.40,
                totalCost = 9.10
            ),
            SaleItem(
                id = "si2",
                saleId = "s1",
                productId = "p_sugar",
                productNameEn = "Sugar",
                unitType = "kg",
                quantity = 1.0,
                unitPrice = 50.0,
                costPrice = 49.0,
                subtotal = 50.0,
                totalCost = 49.0
            )
        )
        val products = listOf(yippeei, lowMarginSugar)
        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = sales,
            allSaleItems = items,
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
            nowMillis = now
        )
        val report = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot,
            products = products,
            sales = sales,
            allSaleItems = items,
            isBn = false,
            nowMillis = now
        )

        val priceCards = report.actionCards.filter { it.type == AdvisorActionType.PRICE_CHECK }
        assertTrue("Yippeei Noodles (+9.0%) must NOT show up as Price Check", priceCards.none { it.productId == "p_yippeei" })
        assertTrue("Sugar (+2.0%) MUST show up as Price Check", priceCards.any { it.productId == "p_sugar" })
    }

    @Test
    fun `Today vs Yesterday compares gross product profit before shop expenses and separates margin pts from revenue pct`() {
        val now = timeOnDay(0, 15, 0)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        val prod = Product(id = "p1", nameEn = "Dal", unitType = "kg", costPrice = 80.0, sellingPrice = 100.0, currentStock = 50.0)
        val sales = listOf(
            // Today: ₹1,000 rev, ₹800 cost -> ₹200 gross profit (20.0% gross margin)
            Sale(id = "s_today", datetime = timeOnDay(0, 12, 0), totalAmount = 1000.0, finalAmount = 1000.0, paymentMode = "CASH"),
            // Yesterday up to 15:00: ₹500 rev, ₹450 cost -> ₹50 gross profit (10.0% gross margin)
            Sale(id = "s_yest", datetime = timeOnDay(-1, 11, 0), totalAmount = 500.0, finalAmount = 500.0, paymentMode = "CASH")
        )
        val items = listOf(
            SaleItem(id = "i1", saleId = "s_today", productId = "p1", productNameEn = "Dal", unitType = "kg", quantity = 10.0, unitPrice = 100.0, costPrice = 80.0, subtotal = 1000.0, totalCost = 800.0),
            SaleItem(id = "i2", saleId = "s_yest", productId = "p1", productNameEn = "Dal", unitType = "kg", quantity = 5.0, unitPrice = 100.0, costPrice = 90.0, subtotal = 500.0, totalCost = 450.0)
        )
        // Large shop expense today (e.g. rent ₹5,000) should NOT ruin partial-day TODAY gross profit comparison
        val expenses = listOf(Expense(id = "e1", date = todayStr, category = "Rent", amount = 5000.0))

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = sales,
            allSaleItems = items,
            products = listOf(prod),
            expenses = expenses,
            stockOutEntries = emptyList(),
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList(),
            nowMillis = now
        )
        val report = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot,
            products = listOf(prod),
            sales = sales,
            allSaleItems = items,
            expenses = expenses,
            isBn = false,
            nowMillis = now
        )
        val comp = report.periodComparison!!
        assertTrue(comp.isGrossProfitComparison)
        assertTrue(comp.hasMarginDelta)
        assertEquals(100.0, comp.revenueDeltaPct ?: 0.0, 0.1) // 500 -> 1000 = +100%
        assertEquals(10.0, comp.marginDeltaPts, 0.1) // 10.0% -> 20.0% = +10.0 pts
        assertEquals(150.0, comp.profitDelta, 0.1) // ₹200 gross - ₹50 gross = +₹150 (unaffected by ₹5,000 rent)
    }

    @Test
    fun `Ask AI offline replies are concise 3 to 5 lines and never dump the full briefing`() {
        val now = timeOnDay(0, 15, 0)
        val prod = Product(id = "p1", nameEn = "Cooking Oil", unitType = "L", costPrice = 110.0, sellingPrice = 130.0, currentStock = 0.0, lowStockThreshold = 5.0)
        val sales = listOf(Sale(id = "s1", datetime = now - dayMs, totalAmount = 1300.0, finalAmount = 1300.0, paymentMode = "CASH"))
        val items = listOf(SaleItem(id = "i1", saleId = "s1", productId = "p1", productNameEn = "Cooking Oil", unitType = "L", quantity = 10.0, unitPrice = 130.0, costPrice = 110.0, subtotal = 1300.0, totalCost = 1100.0))

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = sales, allSaleItems = items, products = listOf(prod),
            expenses = emptyList(), stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val report = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot, products = listOf(prod), sales = sales, allSaleItems = items,
            isBn = false, nowMillis = now
        )

        val queries = listOf(
            "Top 2 ways to grow profit this week?",
            "Why did margin drop today?",
            "How much cash for restock?",
            "Which slow movers tie up cash?",
            "What is my highest expense?",
            "Who owes the most Khata dues?",
            "Tell me something random"
        )
        queries.forEach { q ->
            val ans = AdvisorIntelligenceEngine.answerQuestionOffline(
                question = q,
                snapshot = snapshot,
                report = report,
                products = listOf(prod),
                customers = emptyList(),
                isBn = false
            )
            val lines = ans.lines().filter { it.isNotBlank() }
            assertTrue("Expected concise reply (<= 5 non-blank lines) for '$q', got ${lines.size}:\n$ans", lines.size in 1..5)
            assertFalse("Must never dump offlineBriefingMarkdown section headers for '$q'", ans.contains("(1) Do this today"))
        }
    }

    @Test
    fun `low stock count reconciles totalLowStockCount with active restock list and never-sold count`() {
        val now = timeOnDay(0, 15, 0)
        val activeLow = Product(id = "p_act", nameEn = "Soap", unitType = "piece", costPrice = 20.0, sellingPrice = 25.0, currentStock = 0.0, lowStockThreshold = 5.0)
        val neverSoldLow = Product(id = "p_never", nameEn = "Dusty Candle", unitType = "piece", costPrice = 10.0, sellingPrice = 15.0, currentStock = 1.0, lowStockThreshold = 5.0)
        val sales = listOf(Sale(id = "s1", datetime = now - (2L * dayMs), totalAmount = 100.0, finalAmount = 100.0, paymentMode = "CASH"))
        val items = listOf(SaleItem(id = "i1", saleId = "s1", productId = "p_act", productNameEn = "Soap", unitType = "piece", quantity = 4.0, unitPrice = 25.0, costPrice = 20.0, subtotal = 100.0, totalCost = 80.0))

        val products = listOf(activeLow, neverSoldLow)
        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY, sales = sales, allSaleItems = items, products = products,
            expenses = emptyList(), stockOutEntries = emptyList(), customers = emptyList(), suppliers = emptyList(),
            ledgerEntries = emptyList(), employees = emptyList(), salaryDues = emptyList(), salaryPayments = emptyList(),
            employeeAdvances = emptyList(), nowMillis = now
        )
        val report = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot, products = products, sales = sales, allSaleItems = items,
            isBn = false, nowMillis = now
        )

        assertEquals(2, report.totalLowStockCount)
        assertEquals(1, report.restockItems.size)
        assertEquals(1, report.lowStockNeverSoldCount)
        assertTrue(report.liveTeaser.isNotBlank())
    }

    @Test
    fun `compact advisor prompt includes only totals top 10 low stock items and top 5 bottom 3 categories`() {
        val now = timeOnDay(0, 15, 0)
        // Create 15 low-stock products across 9 distinct categories + 1 high-stock non-low-stock item
        val lowProducts = (1..15).map { idx ->
            val cat = "Category$idx"
            Product(
                id = "p_$idx",
                nameEn = "LowItem$idx",
                category = cat,
                unitType = "piece",
                costPrice = 10.0,
                sellingPrice = (11 + idx).toDouble(),
                currentStock = 0.0,
                lowStockThreshold = 5.0
            )
        }
        val extraHealthyProd = Product(
            id = "p_healthy",
            nameEn = "HealthyHiddenProductXYZ",
            category = "Snacks",
            unitType = "piece",
            costPrice = 10.0,
            sellingPrice = 20.0,
            currentStock = 200.0,
            lowStockThreshold = 5.0
        )
        val products = lowProducts + extraHealthyProd
        val sales = listOf(
            Sale(id = "s1", datetime = now - dayMs, totalAmount = 5000.0, finalAmount = 5000.0, paymentMode = "CASH")
        )
        // Sell higher quantities of earlier items so restockItems order places LowItem1..LowItem10 at top 10
        val items = lowProducts.mapIndexed { idx, p ->
            val qty = (20 - idx).toDouble()
            SaleItem(
                id = "si_$idx",
                saleId = "s1",
                productId = p.id,
                productNameEn = p.nameEn,
                unitType = "piece",
                quantity = qty,
                unitPrice = p.sellingPrice,
                costPrice = p.costPrice,
                subtotal = qty * p.sellingPrice,
                totalCost = qty * p.costPrice
            )
        } + SaleItem(
            id = "si_healthy",
            saleId = "s1",
            productId = extraHealthyProd.id,
            productNameEn = extraHealthyProd.nameEn,
            unitType = "piece",
            quantity = 1.0,
            unitPrice = 20.0,
            costPrice = 10.0,
            subtotal = 20.0,
            totalCost = 10.0
        )

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.THIS_WEEK,
            sales = sales,
            allSaleItems = items,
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
            nowMillis = now
        )
        val report = AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot,
            products = products,
            sales = sales,
            allSaleItems = items,
            isBn = false,
            nowMillis = now
        )
        assertEquals(5, report.topCategories.size)
        assertEquals(3, report.bottomCategories.size)

        val prompt = AiBusinessAdvisorService().buildAdvisorPrompt(
            snapshot = snapshot,
            period = PnlTimeRange.THIS_WEEK,
            isBn = false,
            report = report
        )
        assertTrue(prompt.contains("TOP 10 LOW-STOCK ITEMS:"))
        assertTrue(prompt.contains("TOP 5 CATEGORIES:"))
        assertTrue(prompt.contains("BOTTOM 3 CATEGORIES:"))
        assertTrue(prompt.contains("LowItem1:"))
        assertTrue(prompt.contains("LowItem10:"))
        assertFalse("Must cap low-stock list at 10 items", prompt.contains("LowItem11:"))
        assertFalse("Must cap low-stock list at 10 items", prompt.contains("LowItem15:"))
        assertFalse("Must NOT dump non-low-stock full product lists", prompt.contains("HealthyHiddenProductXYZ"))
    }
}
