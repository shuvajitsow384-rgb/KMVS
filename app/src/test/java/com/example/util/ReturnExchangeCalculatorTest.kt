package com.example.util

import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReturnExchangeCalculatorTest {

    private val eps = 0.001

    @Test
    fun remainingQuantities_tracksPartialDecimalAndBlocksOverReturns() {
        val saleId = "sale_1"
        val saleItems = listOf(
            SaleItem(
                id = "si_rice",
                saleId = saleId,
                productId = "p_rice",
                productNameEn = "Basmati Rice",
                unitType = "kg",
                quantity = 2.5,
                unitPrice = 80.0,
                subtotal = 200.0
            ),
            SaleItem(
                id = "si_oil",
                saleId = saleId,
                productId = "p_oil",
                productNameEn = "Mustard Oil",
                unitType = "piece",
                quantity = 3.0,
                unitPrice = 150.0,
                subtotal = 450.0
            )
        )

        val ret1 = SaleReturn(id = "ret_1", saleId = saleId, type = "RETURN", totalRefundAmount = 100.0)
        val ret2 = SaleReturn(id = "ret_2", saleId = saleId, type = "REPLACE", totalRefundAmount = 0.0)
        val otherSaleRet = SaleReturn(id = "ret_other", saleId = "sale_99", type = "RETURN", totalRefundAmount = 150.0)

        val returnItems = listOf(
            // Returned 1.25 kg rice in first return
            ReturnItem(
                id = "ri_1",
                returnId = "ret_1",
                productId = "p_rice",
                productNameEn = "Basmati Rice",
                unitType = "kg",
                quantity = 1.25,
                unitPrice = 80.0,
                subtotal = 100.0,
                action = ReturnExchangeCalculator.ACTION_REFUND
            ),
            // Returned 3 pieces oil in second return (exchange)
            ReturnItem(
                id = "ri_2",
                returnId = "ret_2",
                productId = "p_oil",
                productNameEn = "Mustard Oil",
                unitType = "piece",
                quantity = 3.0,
                unitPrice = 150.0,
                subtotal = 450.0,
                action = ReturnExchangeCalculator.ACTION_REFUND
            ),
            // Replacement item given to customer must NOT reduce returnable qty of original bill
            ReturnItem(
                id = "ri_3",
                returnId = "ret_2",
                productId = "p_rice",
                productNameEn = "Basmati Rice",
                unitType = "kg",
                quantity = 1.0,
                unitPrice = 80.0,
                subtotal = 80.0,
                action = ReturnExchangeCalculator.ACTION_REPLACE
            ),
            // Return from a different sale must be ignored
            ReturnItem(
                id = "ri_other",
                returnId = "ret_other",
                productId = "p_rice",
                productNameEn = "Basmati Rice",
                unitType = "kg",
                quantity = 2.0,
                unitPrice = 80.0,
                subtotal = 160.0,
                action = ReturnExchangeCalculator.ACTION_REFUND
            )
        )

        val remaining = ReturnExchangeCalculator.computeRemainingQuantitiesForSale(
            saleId = saleId,
            saleItems = saleItems,
            allReturns = listOf(ret1, ret2, otherSaleRet),
            allReturnItems = returnItems
        )

        assertEquals(1.25, remaining["si_rice"] ?: -1.0, eps)
        assertEquals(0.0, remaining["si_oil"] ?: -1.0, eps)

        val partialProgress = ReturnExchangeCalculator.computeBillReturnProgress(
            saleId = saleId,
            saleItems = saleItems,
            allReturns = listOf(ret1, ret2, otherSaleRet),
            allReturnItems = returnItems
        )
        assertTrue(partialProgress.isPartiallyReturned)
        assertFalse(partialProgress.isFullyReturned)
        assertEquals(1.25, partialProgress.remainingQty, eps)

        // Now return remaining 1.25 kg rice -> bill becomes fully returned
        val ret3 = SaleReturn(id = "ret_3", saleId = saleId, type = "RETURN", totalRefundAmount = 100.0)
        val fullItems = returnItems + ReturnItem(
            id = "ri_4",
            returnId = "ret_3",
            productId = "p_rice",
            productNameEn = "Basmati Rice",
            unitType = "kg",
            quantity = 1.25,
            unitPrice = 80.0,
            subtotal = 100.0,
            action = ReturnExchangeCalculator.ACTION_REFUND
        )
        val fullProgress = ReturnExchangeCalculator.computeBillReturnProgress(
            saleId = saleId,
            saleItems = saleItems,
            allReturns = listOf(ret1, ret2, ret3),
            allReturnItems = fullItems
        )
        assertTrue(fullProgress.isFullyReturned)
        assertFalse(fullProgress.isPartiallyReturned)
        assertEquals(0.0, fullProgress.remainingQty, eps)
    }

    @Test
    fun calculateSettlement_handlesRefundCollectAndEvenExchange() {
        // Return only: ₹240 returned, ₹0 replaced -> refund ₹240
        val returnOnly = ReturnExchangeCalculator.calculateSettlement(240.0, 0.0)
        assertTrue(returnOnly.isRefundToCustomer)
        assertFalse(returnOnly.isCollectFromCustomer)
        assertFalse(returnOnly.isEvenExchange)
        assertEquals(-240.0, returnOnly.netDelta, eps)
        assertEquals(240.0, returnOnly.signedRefundAmount, eps)

        // Exchange for pricier item: ₹200 returned, ₹325 replaced -> collect ₹125
        val upgrade = ReturnExchangeCalculator.calculateSettlement(200.0, 325.0)
        assertTrue(upgrade.isCollectFromCustomer)
        assertFalse(upgrade.isRefundToCustomer)
        assertEquals(125.0, upgrade.netDelta, eps)
        assertEquals(-125.0, upgrade.signedRefundAmount, eps)

        // Exchange for cheaper item: ₹200 returned, ₹140 replaced -> refund ₹60
        val downgrade = ReturnExchangeCalculator.calculateSettlement(200.0, 140.0)
        assertTrue(downgrade.isRefundToCustomer)
        assertEquals(-60.0, downgrade.netDelta, eps)
        assertEquals(60.0, downgrade.signedRefundAmount, eps)

        // Even exchange: ₹150 returned, ₹150 replaced -> ₹0
        val even = ReturnExchangeCalculator.calculateSettlement(150.0, 150.0)
        assertTrue(even.isEvenExchange)
        assertFalse(even.isRefundToCustomer)
        assertFalse(even.isCollectFromCustomer)
        assertEquals(0.0, even.signedRefundAmount, eps)
    }

    @Test
    fun computeStockDeltas_restocksReturnedAndDeductsReplacement() {
        val items = listOf(
            ReturnItem(
                id = "r1",
                returnId = "ret_1",
                productId = "prod_a",
                quantity = 2.0,
                action = ReturnExchangeCalculator.ACTION_REFUND
            ),
            ReturnItem(
                id = "r2",
                returnId = "ret_1",
                productId = "prod_b",
                quantity = 1.5,
                action = ReturnExchangeCalculator.ACTION_REPLACE
            ),
            // Returning 1 and replacing 1 of same product nets to 0
            ReturnItem(
                id = "r3",
                returnId = "ret_1",
                productId = "prod_c",
                quantity = 1.0,
                action = ReturnExchangeCalculator.ACTION_REFUND
            ),
            ReturnItem(
                id = "r4",
                returnId = "ret_1",
                productId = "prod_c",
                quantity = 1.0,
                action = ReturnExchangeCalculator.ACTION_REPLACE
            )
        )

        val deltas = ReturnExchangeCalculator.computeStockDeltas(items)
        assertEquals(2.0, deltas["prod_a"] ?: 0.0, eps)
        assertEquals(-1.5, deltas["prod_b"] ?: 0.0, eps)
        assertEquals(0.0, deltas["prod_c"] ?: -99.0, eps)
    }

    @Test
    fun resolveKhataLedgerEffect_onlyTouchesKhataWhenModeIsKhataAndCustomerLinked() {
        // Cash refund for registered customer -> must NOT touch Khata
        val cashRefund = SaleReturn(
            id = "ret_cash",
            customerId = "cust_1",
            paymentMode = ReturnExchangeCalculator.MODE_CASH,
            totalRefundAmount = 120.0
        )
        assertNull(ReturnExchangeCalculator.resolveKhataLedgerEffect(cashRefund))

        // UPI exchange extra due for registered customer -> must NOT touch Khata
        val upiCollect = SaleReturn(
            id = "ret_upi",
            customerId = "cust_1",
            paymentMode = ReturnExchangeCalculator.MODE_UPI,
            totalRefundAmount = -80.0
        )
        assertNull(ReturnExchangeCalculator.resolveKhataLedgerEffect(upiCollect))

        // Walk-in customer even if mode says KHATA -> null
        val walkIn = SaleReturn(
            id = "ret_walkin",
            customerId = "",
            paymentMode = ReturnExchangeCalculator.MODE_KHATA,
            totalRefundAmount = 50.0
        )
        assertNull(ReturnExchangeCalculator.resolveKhataLedgerEffect(walkIn))

        // Khata refund -> RETURN_REFUND with negative balanceDelta (reduces customer due)
        val khataRefund = SaleReturn(
            id = "ret_khata_ref",
            customerId = "cust_1",
            paymentMode = ReturnExchangeCalculator.MODE_KHATA,
            totalRefundAmount = 120.0
        )
        val refundEffect = ReturnExchangeCalculator.resolveKhataLedgerEffect(khataRefund)
        assertNotNull(refundEffect)
        assertEquals(-120.0, refundEffect!!.balanceDelta, eps)
        assertEquals("RETURN_REFUND", refundEffect.ledgerType)
        assertEquals(120.0, refundEffect.amount, eps)

        // Khata exchange extra due -> REPLACEMENT_DUE with positive balanceDelta (adds to customer due)
        val khataExtra = SaleReturn(
            id = "ret_khata_due",
            customerId = "cust_1",
            paymentMode = ReturnExchangeCalculator.MODE_KHATA,
            totalRefundAmount = -75.0
        )
        val extraEffect = ReturnExchangeCalculator.resolveKhataLedgerEffect(khataExtra)
        assertNotNull(extraEffect)
        assertEquals(75.0, extraEffect!!.balanceDelta, eps)
        assertEquals("REPLACEMENT_DUE", extraEffect.ledgerType)
        assertEquals(75.0, extraEffect.amount, eps)

        // Even exchange -> null
        val even = SaleReturn(
            id = "ret_even",
            customerId = "cust_1",
            paymentMode = ReturnExchangeCalculator.MODE_KHATA,
            totalRefundAmount = 0.0
        )
        assertNull(ReturnExchangeCalculator.resolveKhataLedgerEffect(even))
    }

    @Test
    fun pnlSnapshot_deductsReturnRevenueAndCogsAndReflectsExchangeUpgrade() {
        val now = System.currentTimeMillis()
        val prodA = Product(id = "pA", nameEn = "Item A", costPrice = 60.0, sellingPrice = 100.0, currentStock = 10.0)
        val prodB = Product(id = "pB", nameEn = "Item B", costPrice = 110.0, sellingPrice = 160.0, currentStock = 10.0)

        // Original sale: 2 x Item A = ₹200 revenue, ₹120 COGS -> ₹80 profit (CASH)
        val sale = Sale(
            id = "s1",
            finalAmount = 200.0,
            totalAmount = 200.0,
            paymentMode = "CASH",
            receivedAmount = 200.0,
            datetime = now
        )
        val saleItem = SaleItem(
            id = "si1",
            saleId = "s1",
            productId = "pA",
            quantity = 2.0,
            unitPrice = 100.0,
            costPrice = 60.0,
            subtotal = 200.0,
            totalCost = 120.0
        )

        // Return 1 x Item A (₹100) and replace with 1 x Item B (₹160) -> collect +₹60 UPI
        val exchange = SaleReturn(
            id = "ret_ex",
            saleId = "s1",
            type = ReturnExchangeCalculator.TYPE_REPLACE,
            totalRefundAmount = -60.0,
            paymentMode = ReturnExchangeCalculator.MODE_UPI,
            datetime = now
        )
        val exchangeItems = listOf(
            ReturnItem(
                id = "ri_ret",
                returnId = "ret_ex",
                productId = "pA",
                quantity = 1.0,
                unitPrice = 100.0,
                subtotal = 100.0,
                action = ReturnExchangeCalculator.ACTION_REFUND
            ),
            ReturnItem(
                id = "ri_rep",
                returnId = "ret_ex",
                productId = "pB",
                quantity = 1.0,
                unitPrice = 160.0,
                subtotal = 160.0,
                action = ReturnExchangeCalculator.ACTION_REPLACE
            )
        )

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale),
            allSaleItems = listOf(saleItem),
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
            saleReturns = listOf(exchange),
            allReturnItems = exchangeItems,
            nowMillis = now
        )

        // Net revenue = 200 + 60 = 260
        assertEquals(260.0, snapshot.totalRevenue, eps)
        // Net COGS = 120 - 60 (returned A) + 110 (replaced B) = 170
        assertEquals(170.0, snapshot.cogs, eps)
        // Net gross profit = 260 - 170 = 90
        assertEquals(90.0, snapshot.grossProfit, eps)
        assertEquals(200.0, snapshot.cashSales, eps)
        assertEquals(60.0, snapshot.upiSales, eps)
        assertEquals(1, snapshot.periodReturnsCount)
        assertEquals(-60.0, snapshot.periodNetRefunds, eps)
    }
}
