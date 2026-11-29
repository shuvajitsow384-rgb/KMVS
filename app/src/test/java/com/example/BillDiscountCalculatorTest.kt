package com.example

import com.example.data.model.Customer
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.util.BengaliReceiptTranslator
import com.example.util.BillDiscountCalculator
import com.example.util.BillDiscountType
import com.example.util.PnlCalculations
import com.example.util.PnlTimeRange
import com.example.util.PosCreditSaleLogic
import com.example.util.ProfitStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BillDiscountCalculatorTest {

    // 1. SUMMARY & PROFIT STATUS THRESHOLDS

    @Test
    fun summary_calculatesSafeDiscountLimitAndLiveProfitStatusColors() {
        // Subtotal = ₹27.00, Cost = ₹21.00 -> Safe limit = ₹6.00 (22.22%)
        val positiveEval = BillDiscountCalculator.evaluate(
            rawSubtotal = 27.0,
            rawTotalCost = 21.0,
            inputText = "4",
            mode = BillDiscountType.PERCENT
        )
        assertEquals(27.0, positiveEval.subtotal, 0.001)
        assertEquals(21.0, positiveEval.totalCost, 0.001)
        assertEquals(6.0, positiveEval.safeDiscountLimit, 0.001)
        assertEquals(22.22, positiveEval.safeDiscountPercent, 0.01)
        assertEquals(1.08, positiveEval.discountAmount, 0.001)
        assertEquals(25.92, positiveEval.newTotal, 0.001)
        assertEquals(4.92, positiveEval.profitAfterDiscount, 0.001)
        assertEquals(ProfitStatus.POSITIVE, positiveEval.profitStatus)
        assertFalse(positiveEval.isAboveSafeLimit)
        assertFalse(positiveEval.isLoss)
        assertTrue(positiveEval.canApply)

        // Amber zone: profit == ₹1.00 (inclusive upper bound)
        val amberAtOne = BillDiscountCalculator.evaluate(
            rawSubtotal = 27.0,
            rawTotalCost = 21.0,
            inputText = "5",
            mode = BillDiscountType.AMOUNT
        )
        assertEquals(1.0, amberAtOne.profitAfterDiscount, 0.001)
        assertEquals(ProfitStatus.BREAKEVEN_LOW, amberAtOne.profitStatus)
        assertFalse(amberAtOne.isLoss)

        // Amber zone: profit == ₹0.00 (exact breakeven / safe limit)
        val amberAtZero = BillDiscountCalculator.evaluate(
            rawSubtotal = 27.0,
            rawTotalCost = 21.0,
            inputText = "6",
            mode = BillDiscountType.AMOUNT
        )
        assertEquals(0.0, amberAtZero.profitAfterDiscount, 0.001)
        assertEquals(ProfitStatus.BREAKEVEN_LOW, amberAtZero.profitStatus)
        assertFalse(amberAtZero.isAboveSafeLimit)
        assertFalse(amberAtZero.isLoss)

        // Red zone: profit < ₹0.00 (loss)
        val redLoss = BillDiscountCalculator.evaluate(
            rawSubtotal = 27.0,
            rawTotalCost = 21.0,
            inputText = "8",
            mode = BillDiscountType.AMOUNT
        )
        assertEquals(-2.0, redLoss.profitAfterDiscount, 0.001)
        assertEquals(ProfitStatus.NEGATIVE, redLoss.profitStatus)
        assertTrue(redLoss.isAboveSafeLimit)
        assertTrue(redLoss.isLoss)
        assertEquals(2.0, redLoss.lossAmount, 0.001)
        // Loss does NOT block Apply (handled via 2-tap confirmation in dialog)
        assertTrue(redLoss.canApply)
    }

    // 2. PRESETS EVALUATION (₹ & %)

    @Test
    fun presets_disableAboveSubtotalAndFlagAboveSafeLimitWithAmber() {
        // Subtotal = ₹27.00, Total Cost = ₹21.00, Safe limit = ₹6.00
        val rupeePresets = BillDiscountCalculator.evaluatePresets(
            presets = BillDiscountCalculator.RUPEE_PRESETS,
            rawSubtotal = 27.0,
            rawTotalCost = 21.0
        )
        val byLabel = rupeePresets.associateBy { it.preset.label }

        // ₹5: enabled, within safe limit
        assertTrue(byLabel["₹5"]!!.isEnabled)
        assertFalse(byLabel["₹5"]!!.isAboveSafeLimit)

        // ₹10 and ₹20: enabled (<= ₹27) but above safe limit (₹6) -> amber outline, still tappable
        assertTrue(byLabel["₹10"]!!.isEnabled)
        assertTrue(byLabel["₹10"]!!.isAboveSafeLimit)
        assertTrue(byLabel["₹20"]!!.isEnabled)
        assertTrue(byLabel["₹20"]!!.isAboveSafeLimit)

        // ₹50 and ₹100: exceed subtotal ₹27 -> disabled & greyed out
        assertFalse(byLabel["₹50"]!!.isEnabled)
        assertTrue(byLabel["₹50"]!!.isExceedsSubtotal)
        assertFalse(byLabel["₹100"]!!.isEnabled)
        assertTrue(byLabel["₹100"]!!.isExceedsSubtotal)

        // Percent presets: 5%, 10%, 15%, 20% on Subtotal ₹100, Cost ₹88 (Safe limit ₹12)
        val pctPresets = BillDiscountCalculator.evaluatePresets(
            presets = BillDiscountCalculator.PERCENT_PRESETS,
            rawSubtotal = 100.0,
            rawTotalCost = 88.0
        ).associateBy { it.preset.label }

        assertTrue(pctPresets["5%"]!!.isEnabled)
        assertFalse(pctPresets["5%"]!!.isAboveSafeLimit)
        assertTrue(pctPresets["10%"]!!.isEnabled)
        assertFalse(pctPresets["10%"]!!.isAboveSafeLimit)

        // 15% = ₹15 > ₹12 safe limit -> amber outline, still tappable
        assertTrue(pctPresets["15%"]!!.isEnabled)
        assertTrue(pctPresets["15%"]!!.isAboveSafeLimit)
        assertEquals(15.0, pctPresets["15%"]!!.rupeeAmount, 0.001)

        // 20% = ₹20 > ₹12 safe limit -> amber outline, still tappable
        assertTrue(pctPresets["20%"]!!.isEnabled)
        assertTrue(pctPresets["20%"]!!.isAboveSafeLimit)
        assertEquals(20.0, pctPresets["20%"]!!.rupeeAmount, 0.001)
    }

    // 3. MODE TOGGLE CONVERSION

    @Test
    fun modeToggle_convertsValueBetweenRupeesAndPercent() {
        // ₹25 on ₹250 -> 10%
        assertEquals(
            "10",
            BillDiscountCalculator.convertModeValue(
                currentInput = "25",
                fromMode = BillDiscountType.AMOUNT,
                toMode = BillDiscountType.PERCENT,
                subtotal = 250.0
            )
        )
        // 10% on ₹250 -> ₹25
        assertEquals(
            "25",
            BillDiscountCalculator.convertModeValue(
                currentInput = "10",
                fromMode = BillDiscountType.PERCENT,
                toMode = BillDiscountType.AMOUNT,
                subtotal = 250.0
            )
        )
        // 4% on ₹27.00 -> ₹1.08, and back ₹1.08 on ₹27.00 -> 4%
        assertEquals(
            "1.08",
            BillDiscountCalculator.convertModeValue(
                currentInput = "4",
                fromMode = BillDiscountType.PERCENT,
                toMode = BillDiscountType.AMOUNT,
                subtotal = 27.0
            )
        )
        assertEquals(
            "4",
            BillDiscountCalculator.convertModeValue(
                currentInput = "1.08",
                fromMode = BillDiscountType.AMOUNT,
                toMode = BillDiscountType.PERCENT,
                subtotal = 27.0
            )
        )
        // Empty stays empty
        assertEquals(
            "",
            BillDiscountCalculator.convertModeValue(
                currentInput = "",
                fromMode = BillDiscountType.AMOUNT,
                toMode = BillDiscountType.PERCENT,
                subtotal = 250.0
            )
        )
    }

    // 4. INPUT SANITIZATION, CAPPING, VALIDATION, AND 2-DECIMAL ROUNDING

    @Test
    fun inputSanitization_capsPercentAt100AndAmountAtSubtotalAndBlocksInvalidChars() {
        // Cap % at 100
        val cappedPct = BillDiscountCalculator.sanitizeAndCapInput(
            rawInput = "125",
            previousInput = "12",
            mode = BillDiscountType.PERCENT,
            subtotal = 500.0
        )
        assertEquals("100", cappedPct.text)
        assertTrue(cappedPct.wasCapped)
        assertNotNull(cappedPct.capNotice)

        // Cap ₹ at subtotal
        val cappedAmt = BillDiscountCalculator.sanitizeAndCapInput(
            rawInput = "80",
            previousInput = "8",
            mode = BillDiscountType.AMOUNT,
            subtotal = 27.0
        )
        assertEquals("27", cappedAmt.text)
        assertTrue(cappedAmt.wasCapped)
        assertNotNull(cappedAmt.capNotice)

        // Reject negative sign, letters, > 2 decimal places
        val negative = BillDiscountCalculator.sanitizeAndCapInput("-5", "5", BillDiscountType.AMOUNT, 100.0)
        assertEquals("5", negative.text)
        assertFalse(negative.wasCapped)

        val alpha = BillDiscountCalculator.sanitizeAndCapInput("12a", "12", BillDiscountType.AMOUNT, 100.0)
        assertEquals("12", alpha.text)

        val threeDecimals = BillDiscountCalculator.sanitizeAndCapInput("1.234", "1.23", BillDiscountType.AMOUNT, 100.0)
        assertEquals("1.23", threeDecimals.text)
    }

    @Test
    fun evaluation_blocksEmptyZeroNegativeAndNonNumericAndRoundsToTwoDecimals() {
        val emptyEval = BillDiscountCalculator.evaluate(100.0, 70.0, "", BillDiscountType.AMOUNT)
        assertFalse(emptyEval.canApply)
        assertNull(emptyEval.errorMessage)

        val zeroEval = BillDiscountCalculator.evaluate(100.0, 70.0, "0", BillDiscountType.AMOUNT)
        assertFalse(zeroEval.canApply)
        assertNotNull(zeroEval.errorMessage)

        val negEval = BillDiscountCalculator.evaluate(100.0, 70.0, "-10", BillDiscountType.AMOUNT)
        assertFalse(negEval.canApply)
        assertNotNull(negEval.errorMessage)

        val nonNumericEval = BillDiscountCalculator.evaluate(100.0, 70.0, "abc", BillDiscountType.PERCENT)
        assertFalse(nonNumericEval.canApply)
        assertNotNull(nonNumericEval.errorMessage)

        // 7.5% of ₹33.33 = 2.49975 -> rounds to ₹2.50, newTotal = ₹30.83
        val roundedEval = BillDiscountCalculator.evaluate(33.33, 20.0, "7.5", BillDiscountType.PERCENT)
        assertTrue(roundedEval.canApply)
        assertEquals(2.50, roundedEval.discountAmount, 0.0001)
        assertEquals(30.83, roundedEval.newTotal, 0.0001)
    }

    // 5. PROPORTIONAL ITEM DISCOUNT ALLOCATION & RETURNS

    @Test
    fun proportionalAllocation_sumsExactlyToBillDiscountAndSkipsFreeItems() {
        val items = listOf(
            SaleItem(id = "i1", saleId = "s1", productId = "p1", productNameEn = "Item A", quantity = 1.0, unitPrice = 10.0, costPrice = 7.0, subtotal = 10.0, totalCost = 7.0),
            SaleItem(id = "i2", saleId = "s1", productId = "p2", productNameEn = "Item B", quantity = 1.0, unitPrice = 10.0, costPrice = 7.0, subtotal = 10.0, totalCost = 7.0),
            SaleItem(id = "i3", saleId = "s1", productId = "p3", productNameEn = "Item C", quantity = 1.0, unitPrice = 10.0, costPrice = 7.0, subtotal = 10.0, totalCost = 7.0),
            SaleItem(id = "i4", saleId = "s1", productId = "p4", productNameEn = "Free Gift", quantity = 1.0, unitPrice = 0.0, costPrice = 2.0, subtotal = 0.0, totalCost = 2.0)
        )

        // ₹1.00 spread across 3 equal ₹10 items = ₹0.34, ₹0.33, ₹0.33 (exact sum = ₹1.00) and ₹0.00 for free gift
        val updated = BillDiscountCalculator.applyProportionalDiscountToSaleItems(items, 1.00)
        val totalAllocated = BillDiscountCalculator.round2(updated.sumOf { it.billDiscountShare })
        assertEquals(1.00, totalAllocated, 0.0001)
        assertEquals(0.0, updated.first { it.id == "i4" }.billDiscountShare, 0.0001)
        val paidShares = updated.filter { it.id != "i4" }.map { it.billDiscountShare }.sorted()
        assertEquals(listOf(0.33, 0.33, 0.34), paidShares)
    }

    @Test
    fun returnsRefund_respectsProportionalBillDiscountForPartialAndFullReturns() {
        // Bill of ₹200 (Item A: 2x₹50 = ₹100; Item B: 1x₹100 = ₹100) with ₹20 (10%) discount -> Net paid ₹180
        val rawItems = listOf(
            SaleItem(id = "i1", saleId = "s1", productId = "p1", productNameEn = "Soap", quantity = 2.0, unitPrice = 50.0, costPrice = 35.0, subtotal = 100.0, totalCost = 70.0),
            SaleItem(id = "i2", saleId = "s1", productId = "p2", productNameEn = "Oil", quantity = 1.0, unitPrice = 100.0, costPrice = 80.0, subtotal = 100.0, totalCost = 80.0)
        )
        val items = BillDiscountCalculator.applyProportionalDiscountToSaleItems(rawItems, 20.0)
        val sale = Sale(
            id = "s1",
            totalAmount = 200.0,
            discount = 20.0,
            discountType = BillDiscountType.PERCENT.storageKey,
            discountValue = 10.0,
            finalAmount = 180.0,
            paymentMode = "CASH",
            receivedAmount = 180.0
        )

        val shares = BillDiscountCalculator.resolveItemDiscountShares(sale, items)
        assertEquals(10.0, shares["i1"]!!, 0.001)
        assertEquals(10.0, shares["i2"]!!, 0.001)

        // Returning 1 of 2 Soap -> ₹45.00 (effective discounted unit rate), NOT ₹50.00
        assertEquals(45.0, BillDiscountCalculator.calculateReturnRefundForItem(items[0], 1.0, shares["i1"]!!), 0.001)
        // Returning all items -> ₹90 + ₹90 = ₹180.00 (exact net payable)
        val fullRefund = BillDiscountCalculator.calculateReturnRefundForItem(items[0], 2.0, shares["i1"]!!) +
            BillDiscountCalculator.calculateReturnRefundForItem(items[1], 1.0, shares["i2"]!!)
        assertEquals(180.0, fullRefund, 0.001)

        // Legacy bill (billDiscountShare == 0 on items, discount == 20 on Sale) falls back seamlessly
        val legacyShares = BillDiscountCalculator.resolveItemDiscountShares(sale, rawItems)
        assertEquals(10.0, legacyShares["i1"]!!, 0.001)
        assertEquals(10.0, legacyShares["i2"]!!, 0.001)
    }

    // 6. DOWNSTREAM ACCOUNTING: RECEIPT, P&L (BILL + PRODUCT BI), AND CREDIT DUE

    @Test
    fun downstreamAccounting_updatesCreditDuePnlProfitAndReceiptLabel() {
        val now = System.currentTimeMillis()
        // Subtotal = ₹100, Cost = ₹70, 10% bill discount = ₹10 -> Net Payable = ₹90, Profit = ₹20
        val rawItems = listOf(
            SaleItem(id = "i1", saleId = "sale123456", productId = "p1", productNameEn = "Rice", quantity = 1.0, unitPrice = 60.0, costPrice = 42.0, subtotal = 60.0, totalCost = 42.0),
            SaleItem(id = "i2", saleId = "sale123456", productId = "p2", productNameEn = "Dal", quantity = 1.0, unitPrice = 40.0, costPrice = 28.0, subtotal = 40.0, totalCost = 28.0)
        )
        val items = BillDiscountCalculator.applyProportionalDiscountToSaleItems(rawItems, 10.0)
        val customer = Customer(id = "c1", name = "Asha", balance = 0.0, creditLimit = 500.0)

        // Credit sale with ₹30 paid upfront on ₹90 net payable -> Due must be ₹60 (not ₹70)
        val validation = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = customer,
            rawReceivedInput = "30",
            netPayable = 90.0
        )
        assertTrue(validation is PosCreditSaleLogic.PayValidationResult.Valid)
        val resolved = (validation as PosCreditSaleLogic.PayValidationResult.Valid).resolvedPayment
        assertEquals(30.0, resolved.receivedAmount, 0.001)
        assertEquals(60.0, resolved.dueAmount, 0.001)

        val sale = Sale(
            id = "sale123456",
            datetime = now,
            totalAmount = 100.0,
            discount = 10.0,
            discountType = BillDiscountType.PERCENT.storageKey,
            discountValue = 10.0,
            finalAmount = 90.0,
            paymentMode = resolved.effectivePaymentMode,
            customerId = customer.id,
            customerName = customer.name,
            receivedAmount = resolved.receivedAmount,
            dueAmount = resolved.dueAmount
        )

        // P&L: Bill revenue = ₹90, COGS = ₹70, Gross & Net Profit = ₹20; Product BI revenues = ₹54 and ₹36
        val products = listOf(
            Product(id = "p1", nameEn = "Rice", costPrice = 42.0, sellingPrice = 60.0, currentStock = 10.0),
            Product(id = "p2", nameEn = "Dal", costPrice = 28.0, sellingPrice = 40.0, currentStock = 10.0)
        )
        val pnl = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale),
            allSaleItems = items,
            products = products,
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            customers = listOf(customer),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList(),
            nowMillis = now
        )
        assertEquals(90.0, pnl.totalRevenue, 0.01)
        assertEquals(70.0, pnl.cogs, 0.01)
        assertEquals(20.0, pnl.grossProfit, 0.01)
        assertEquals(20.0, pnl.netProfit, 0.01)

        val riceBi = pnl.biSummary.productAnalytics.first { it.productId == "p1" }
        val dalBi = pnl.biSummary.productAnalytics.first { it.productId == "p2" }
        assertEquals(54.0, riceBi.revenue, 0.01)
        assertEquals(12.0, riceBi.grossProfit, 0.01)
        assertEquals(36.0, dalBi.revenue, 0.01)
        assertEquals(8.0, dalBi.grossProfit, 0.01)

        // Receipt totals and percentage discount labels (EN & BN, standard & thermal)
        val receiptTotals = BengaliReceiptTranslator.calculateTotals(sale, items)
        assertEquals(100.0, receiptTotals.subtotal, 0.001)
        assertEquals(10.0, receiptTotals.discount, 0.001)
        assertEquals(90.0, receiptTotals.netTotal, 0.001)
        assertEquals(30.0, receiptTotals.received, 0.001)
        assertEquals(60.0, receiptTotals.due, 0.001)

        assertEquals("Discount (10%):", BengaliReceiptTranslator.discountLabel(sale, isBengali = false))
        assertEquals("ছাড় (১০%):", BengaliReceiptTranslator.discountLabel(sale, isBengali = true))
        assertEquals("Discount (10%)", BengaliReceiptTranslator.thermalDiscountLabel(sale, isBengali = false))
        assertEquals("ছাড় (১০%)", BengaliReceiptTranslator.thermalDiscountLabel(sale, isBengali = true))

        val formattedText = BengaliReceiptTranslator.buildFormattedReceiptText(sale, items, isBengali = false)
        assertTrue(formattedText.contains("Discount (10%): -₹10.00"))
        assertTrue(formattedText.contains("Net Total: ₹90.00"))
        assertTrue(formattedText.contains("Due: ₹60.00"))
    }
}
