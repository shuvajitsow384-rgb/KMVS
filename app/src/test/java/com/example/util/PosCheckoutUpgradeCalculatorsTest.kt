package com.example.util

import com.example.data.model.Customer
import com.example.data.model.PaymentModeRegistry
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.ui.model.CartItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosCheckoutUpgradeCalculatorsTest {

    private val sampleCustomer = Customer(
        id = "cust-101",
        name = "Bikas Mondal",
        phone = "9876543210",
        balance = 120.0,
        creditLimit = 2000.0
    )

    @Test
    fun smartCashChips_smallBill23_excludesDiscontinued2000AndShowsRelevantNotes() {
        val chips = SmartCashChipCalculator.generateChips(
            netPayable = 23.0,
            isCreditMode = false,
            isBn = false
        )

        assertTrue(chips.first().isExact)
        assertEquals(23.0, chips.first().amount, 0.001)

        val amounts = chips.drop(1).map { it.amount }
        assertFalse("Discontinued ₹2000 note must not be suggested", 2000.0 in amounts)
        assertTrue("All quick notes must be strictly above bill total ₹23", amounts.all { it > 23.0 })
        assertTrue("Small bill ₹23 should include ₹25 or ₹30", 25.0 in amounts || 30.0 in amounts)
        assertTrue("Small bill ₹23 should include ₹50 and ₹100", 50.0 in amounts && 100.0 in amounts)
        assertEquals(amounts.distinct(), amounts)
        assertEquals(amounts.sorted(), amounts)
    }

    @Test
    fun smartCashChips_mediumAndLargeBills_scaleDynamicallyWithout2000() {
        val chips237 = SmartCashChipCalculator.generateChips(netPayable = 237.0, isCreditMode = false)
        val notes237 = chips237.drop(1).map { it.amount }
        assertTrue(notes237.containsAll(listOf(240.0, 250.0, 300.0, 500.0)))
        assertFalse(2000.0 in notes237)

        val chips1240 = SmartCashChipCalculator.generateChips(netPayable = 1240.0, isCreditMode = false)
        val notes1240 = chips1240.drop(1).map { it.amount }
        assertTrue(1250.0 in notes1240 || 1300.0 in notes1240)
        assertTrue(1500.0 in notes1240)
        assertFalse(2000.0 in notes1240)

        val creditChips = SmartCashChipCalculator.generateChips(netPayable = 350.0, isCreditMode = true)
        assertEquals(0.0, creditChips.first().amount, 0.001)
        assertTrue(creditChips.drop(1).all { it.amount < 350.0 })
    }

    @Test
    fun roundOffCalculator_supportsOffNearestFloorAndInference() {
        val off = RoundOffCalculator.calculate(124.75, RoundOffMode.OFF)
        assertEquals(124.75, off.finalTotal, 0.001)
        assertEquals(0.0, off.delta, 0.001)
        assertEquals(0L, off.deltaPaise)
        assertEquals(0.0, off.downwardSavings, 0.001)

        val nearestUp = RoundOffCalculator.calculate(124.75, RoundOffMode.NEAREST)
        assertEquals(125.0, nearestUp.finalTotal, 0.001)
        assertEquals(0.25, nearestUp.delta, 0.001)
        assertEquals(25L, nearestUp.deltaPaise)
        assertEquals(0.0, nearestUp.downwardSavings, 0.001)

        val nearestDown = RoundOffCalculator.calculate(124.30, RoundOffMode.NEAREST)
        assertEquals(124.0, nearestDown.finalTotal, 0.001)
        assertEquals(-0.30, nearestDown.delta, 0.001)
        assertEquals(-30L, nearestDown.deltaPaise)
        assertEquals(0.30, nearestDown.downwardSavings, 0.001)

        val floor = RoundOffCalculator.calculate(124.85, RoundOffMode.FLOOR)
        assertEquals(124.0, floor.finalTotal, 0.001)
        assertEquals(-0.85, floor.delta, 0.001)
        assertEquals(-85L, floor.deltaPaise)
        assertEquals(0.85, floor.downwardSavings, 0.001)

        assertEquals(RoundOffMode.FLOOR, RoundOffCalculator.inferModeFromPaise(124.85, -85L))
        assertEquals(RoundOffMode.NEAREST, RoundOffCalculator.inferModeFromPaise(124.75, 25L))
    }

    @Test
    fun savingsCalculator_countsWholesaleDiffEvenWithZeroMrpAndAvoidsDoubleCounting() {
        val wholesaleNoMrpProduct = Product(
            id = "p-ws-nomrp",
            nameEn = "Kolai Bori",
            unitType = "packet",
            sellingPrice = 25.0,
            wholesalePrice = 23.0,
            mrp = 0.0
        )
        val wholesaleWithMrpProduct = Product(
            id = "p-ws-mrp",
            nameEn = "Tea Pack",
            unitType = "pack",
            sellingPrice = 100.0,
            wholesalePrice = 90.0,
            mrp = 120.0
        )
        val items = listOf(
            CartItem(
                id = "c1",
                product = wholesaleNoMrpProduct,
                unitType = "packet",
                quantity = 2.0,
                unitPrice = 23.0,
                costPrice = 20.0,
                mrp = 0.0,
                isWholesaleApplied = true
            ),
            CartItem(
                id = "c2",
                product = wholesaleWithMrpProduct,
                unitType = "pack",
                quantity = 1.0,
                unitPrice = 90.0,
                costPrice = 80.0,
                mrp = 120.0,
                isWholesaleApplied = true
            )
        )
        // c1: wholesale = (25 - 23) * 2 = 4.0, mrp = 0.0
        // c2: wholesale = (100 - 90) * 1 = 10.0, mrp = (120 - 100) * 1 = 20.0 (no double count!)
        // Bill discount = 5.50 -> subtotal after discount = 136 - 5.50 = 130.50 -> FLOOR saves 0.50
        val roundOff = RoundOffCalculator.calculate(130.50, RoundOffMode.FLOOR)
        val breakdown = PosSavingsCalculator.calculate(
            cartItems = items,
            calculatedDiscount = 5.50,
            roundOffResult = roundOff
        )

        assertEquals(14.0, breakdown.wholesaleSavings, 0.001)
        assertEquals(20.0, breakdown.mrpSavings, 0.001)
        assertEquals(5.50, breakdown.billDiscountSavings, 0.001)
        assertEquals(0.50, breakdown.roundOffSavings, 0.001)
        assertEquals(40.0, breakdown.totalSaved, 0.001)
    }

    @Test
    fun splitPaymentAndPartialKhataAutoLink_workAcrossValidationAndPnl() {
        // Partial split without customer is blocked cleanly
        val missingCust = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "SPLIT",
            selectedCustomer = null,
            rawReceivedInput = null,
            netPayable = 500.0,
            splitCashInput = "200",
            splitUpiInput = "150"
        )
        assertTrue(missingCust is PosCreditSaleLogic.PayValidationResult.MissingCustomerForCredit)

        // Partial split with customer auto-links ₹150 remaining to Khata due
        val partialSplit = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "SPLIT",
            selectedCustomer = sampleCustomer,
            rawReceivedInput = null,
            netPayable = 500.0,
            splitCashInput = "200",
            splitUpiInput = "150"
        )
        assertTrue(partialSplit is PosCreditSaleLogic.PayValidationResult.Valid)
        val resolvedPartial = (partialSplit as PosCreditSaleLogic.PayValidationResult.Valid).resolvedPayment
        assertEquals("SPLIT", resolvedPartial.effectivePaymentMode)
        assertEquals(350.0, resolvedPartial.receivedAmount, 0.001)
        assertEquals(150.0, resolvedPartial.dueAmount, 0.001)

        // Full split with cash overpay change (Cash ₹300 + UPI ₹250 on ₹500 bill -> Cash applied ₹250, UPI ₹250, Change ₹50)
        val overpaySettlement = SplitPaymentLogic.resolveSplitSettlement(
            cashInput = "300",
            upiInput = "250",
            netPayable = 500.0
        )
        assertEquals(250.0, overpaySettlement.upiAppliedToSale, 0.001)
        assertEquals(250.0, overpaySettlement.cashAppliedToSale, 0.001)
        assertEquals(50.0, overpaySettlement.changeToReturn, 0.001)
        assertEquals(0.0, overpaySettlement.dueToKhata, 0.001)

        // Check P&L bucket summary preserves cash + upi + credit == grandTotal
        val partialSaleNotes = SplitPaymentLogic.encodeSplitNotes("", cashApplied = 200.0, upiApplied = 150.0)
        val partialSplitSale = Sale(
            id = "s-split-1",
            datetime = 1000L,
            totalAmount = 500.0,
            finalAmount = 500.0,
            paymentMode = "SPLIT",
            customerId = sampleCustomer.id,
            customerName = sampleCustomer.name,
            notes = partialSaleNotes,
            receivedAmount = 350.0,
            dueAmount = 150.0
        )
        val summary = PaymentModeRegistry.summarizeSales(
            sales = listOf(partialSplitSale),
            configuredModes = emptyList()
        )
        assertEquals(200.0, summary.cashLikeTotal, 0.001)
        assertEquals(150.0, summary.upiLikeTotal, 0.001)
        assertEquals(150.0, summary.creditTotal, 0.001)
        assertEquals(500.0, summary.grandTotal, 0.001)
        assertEquals(
            summary.grandTotal,
            summary.cashLikeTotal + summary.upiLikeTotal + summary.creditTotal,
            0.001
        )

        // Receipt label & held bill roundtrip
        val receiptLabel = BengaliReceiptTranslator.translateSalePaymentMode(partialSplitSale, isBengali = false)
        assertEquals("Split (Cash ₹200 + UPI ₹150)", receiptLabel)

        val heldNotes = PosCreditSaleLogic.encodeHeldBillNotes("SPLIT", splitCashAmount = 120.0, splitUpiAmount = 80.0)
        val heldSale = Sale(id = "hold-1", paymentMode = "HOLD", isHeld = true, notes = heldNotes)
        assertEquals("SPLIT", PosCreditSaleLogic.extractHeldPaymentMode(heldSale))
        val parsedHeldSplit = SplitPaymentLogic.parseSplitAmounts(heldSale.notes)
        assertNotNull(parsedHeldSplit)
        assertEquals(120.0, parsedHeldSplit!!.cashAmount, 0.001)
        assertEquals(80.0, parsedHeldSplit.upiAmount, 0.001)

        // Sanitized note search ignores internal [SPLIT:...] tags
        assertEquals("", SplitPaymentLogic.stripInternalTags(partialSaleNotes))
        val filteredUpi = SalesHistoryHelper.filterSales(
            sales = listOf(partialSplitSale),
            itemsBySaleId = emptyMap(),
            period = SalesHistoryPeriod.ALL_TIME,
            paymentFilter = SalesHistoryPaymentFilter.UPI,
            searchQuery = ""
        )
        assertEquals(listOf("s-split-1"), filteredUpi.map { it.id })
    }

    @Test
    fun roundOffCalculator_halfUpOn50Paise_andCeilMode() {
        // 3 × Egg @ ₹7.50 = ₹22.50: Nearest ₹1 MUST round UP (+₹0.50 -> ₹23), while Floor rounds DOWN (-₹0.50 -> ₹22)
        val off2250 = RoundOffCalculator.calculate(22.50, RoundOffMode.OFF)
        assertEquals(22.50, off2250.finalTotal, 0.001)
        assertEquals(0L, off2250.deltaPaise)

        val nearest2250 = RoundOffCalculator.calculate(22.50, RoundOffMode.NEAREST)
        assertEquals(23.00, nearest2250.finalTotal, 0.001)
        assertEquals(0.50, nearest2250.delta, 0.001)
        assertEquals(50L, nearest2250.deltaPaise)
        assertEquals(0.0, nearest2250.downwardSavings, 0.001)

        val floor2250 = RoundOffCalculator.calculate(22.50, RoundOffMode.FLOOR)
        assertEquals(22.00, floor2250.finalTotal, 0.001)
        assertEquals(-0.50, floor2250.delta, 0.001)
        assertEquals(-50L, floor2250.deltaPaise)
        assertEquals(0.50, floor2250.downwardSavings, 0.001)

        val ceil2210 = RoundOffCalculator.calculate(22.10, RoundOffMode.CEIL)
        assertEquals(23.00, ceil2210.finalTotal, 0.001)
        assertEquals(0.90, ceil2210.delta, 0.001)
        assertEquals(90L, ceil2210.deltaPaise)
        assertEquals(RoundOffMode.CEIL, RoundOffCalculator.inferModeFromPaise(22.10, 90L))
    }

    @Test
    fun billDiscountCalculator_includesActiveRoundOffInProfitAndLossPreview() {
        // Subtotal ₹22.50, Cost ₹21.25, Discount ₹1.00 -> unrounded newTotal = ₹21.50 (unrounded profit = +₹0.25)
        val evalOff = BillDiscountCalculator.evaluate(
            rawSubtotal = 22.50,
            rawTotalCost = 21.25,
            inputText = "1",
            mode = BillDiscountType.AMOUNT,
            roundOffMode = RoundOffMode.OFF
        )
        assertEquals(21.50, evalOff.finalTotalAfterRoundOff, 0.001)
        assertEquals(0.25, evalOff.profitAfterDiscount, 0.001)
        assertFalse(evalOff.isLoss)

        // Under NEAREST (+₹0.50 -> ₹22.00), profit after discount & round-off rises to +₹0.75
        val evalNearest = BillDiscountCalculator.evaluate(
            rawSubtotal = 22.50,
            rawTotalCost = 21.25,
            inputText = "1",
            mode = BillDiscountType.AMOUNT,
            roundOffMode = RoundOffMode.NEAREST
        )
        assertEquals(22.00, evalNearest.finalTotalAfterRoundOff, 0.001)
        assertEquals(0.50, evalNearest.roundOffDelta, 0.001)
        assertEquals(0.25, evalNearest.unroundedProfitAfterDiscount, 0.001)
        assertEquals(0.75, evalNearest.profitAfterDiscount, 0.001)
        assertFalse(evalNearest.isLoss)

        // Under FLOOR (-₹0.50 -> ₹21.00), final payable drops below ₹21.25 cost -> ₹0.25 loss detected!
        val evalFloor = BillDiscountCalculator.evaluate(
            rawSubtotal = 22.50,
            rawTotalCost = 21.25,
            inputText = "1",
            mode = BillDiscountType.AMOUNT,
            roundOffMode = RoundOffMode.FLOOR
        )
        assertEquals(21.00, evalFloor.finalTotalAfterRoundOff, 0.001)
        assertEquals(-0.50, evalFloor.roundOffDelta, 0.001)
        assertEquals(0.25, evalFloor.unroundedProfitAfterDiscount, 0.001)
        assertEquals(-0.25, evalFloor.profitAfterDiscount, 0.001)
        assertTrue(evalFloor.isLoss)
        assertEquals(0.25, evalFloor.lossAmount, 0.001)
    }

    @Test
    fun pnlSnapshotAndProductBi_reconcileProportionalRoundOffProfitAdjustments() {
        val now = 1_700_000_000_000L
        val prodEgg = Product(
            id = "p-egg",
            nameEn = "Egg",
            category = "Dairy & Eggs",
            unitType = "piece",
            sellingPrice = 7.50,
            costPrice = 6.00,
            currentStock = 100.0
        )
        val prodBread = Product(
            id = "p-bread",
            nameEn = "Bread",
            category = "Bakery",
            unitType = "packet",
            sellingPrice = 15.00,
            costPrice = 12.00,
            currentStock = 50.0
        )
        // Sale 1: 3 Eggs (₹22.50) + 1 Bread (₹15.00) = ₹37.50, Nearest Round-Off +50p -> finalAmount ₹38.00
        val sale1 = Sale(
            id = "sale-1",
            datetime = now,
            totalAmount = 37.50,
            discount = 0.0,
            finalAmount = 38.00,
            paymentMode = "CASH",
            receivedAmount = 38.00,
            roundOffPaise = 50L
        )
        val items = listOf(
            com.example.data.model.SaleItem(
                id = "si-1",
                saleId = "sale-1",
                productId = "p-egg",
                productNameEn = "Egg",
                unitType = "piece",
                quantity = 3.0,
                unitPrice = 7.50,
                costPrice = 6.00,
                totalCost = 18.00,
                subtotal = 22.50
            ),
            com.example.data.model.SaleItem(
                id = "si-2",
                saleId = "sale-1",
                productId = "p-bread",
                productNameEn = "Bread",
                unitType = "packet",
                quantity = 1.0,
                unitPrice = 15.00,
                costPrice = 12.00,
                totalCost = 12.00,
                subtotal = 15.00
            )
        )

        val roundShares = BillDiscountCalculator.resolveItemRoundOffShares(sale1, items)
        assertEquals(0.50, roundShares.values.sum(), 0.001)
        assertEquals(0.30, roundShares["si-1"] ?: 0.0, 0.001)
        assertEquals(0.20, roundShares["si-2"] ?: 0.0, 0.001)

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale1),
            allSaleItems = items,
            products = listOf(prodEgg, prodBread),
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

        assertEquals(38.00, snapshot.totalRevenue, 0.001)
        assertEquals(30.00, snapshot.cogs, 0.001)
        assertEquals(8.00, snapshot.grossProfit, 0.001)
        assertEquals(0.50, snapshot.roundOffAdjustment, 0.001)
        assertEquals(50L, snapshot.roundOffAdjustmentPaise)
        assertEquals(37.50, snapshot.productRevenueBeforeRoundOff, 0.001)
        assertEquals(7.50, snapshot.productGrossProfitBeforeRoundOff, 0.001)

        // Product BI revenue and gross profit sum to P&L totalRevenue and grossProfit
        val biProducts = snapshot.biSummary.productAnalytics
        assertEquals(snapshot.totalRevenue, biProducts.sumOf { it.revenue }, 0.001)
        assertEquals(snapshot.grossProfit, biProducts.sumOf { it.grossProfit }, 0.001)
        assertEquals(snapshot.roundOffAdjustment, biProducts.sumOf { it.roundOffAdjustment }, 0.001)
    }

    @Test
    fun heldBills_areCompletelyExcludedFromPnlAndSalesHistoryTotals() {
        val now = 1_700_000_000_000L
        val prodPotato = Product(
            id = "p-potato",
            nameEn = "Potato",
            category = "Vegetables",
            unitType = "kg",
            sellingPrice = 12.0,
            costPrice = 9.0,
            currentStock = 50.0
        )
        val heldSale = Sale(
            id = "hold-potato-1",
            datetime = now,
            totalAmount = 60.0,
            finalAmount = 60.0,
            paymentMode = "HOLD",
            customerName = "Walk-in Customer",
            isHeld = true,
            heldByDeviceId = "dev-tab",
            heldByDeviceName = "Tablet"
        )
        val heldItems = listOf(
            com.example.data.model.SaleItem(
                id = "si-held-1",
                saleId = "hold-potato-1",
                productId = "p-potato",
                productNameEn = "Potato",
                unitType = "kg",
                quantity = 5.0,
                unitPrice = 12.0,
                costPrice = 9.0,
                totalCost = 45.0,
                subtotal = 60.0
            )
        )

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(heldSale),
            allSaleItems = heldItems,
            products = listOf(prodPotato),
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

        assertEquals(0.0, snapshot.totalRevenue, 0.001)
        assertEquals(0.0, snapshot.cogs, 0.001)
        assertEquals(0.0, snapshot.grossProfit, 0.001)
        assertEquals(0, snapshot.completedSalesCount)

        val historySales = SalesHistoryHelper.filterSales(
            sales = listOf(heldSale),
            itemsBySaleId = mapOf(heldSale.id to heldItems),
            period = SalesHistoryPeriod.ALL_TIME,
            paymentFilter = SalesHistoryPaymentFilter.ALL,
            searchQuery = ""
        )
        assertTrue(historySales.isEmpty())
    }
}
