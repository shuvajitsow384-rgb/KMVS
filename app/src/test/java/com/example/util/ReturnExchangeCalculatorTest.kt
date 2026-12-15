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

    @Test
    fun multiUnitFullReturn_reversesFullMultipackCostAndRestocksBaseUnits() {
        val now = System.currentTimeMillis()
        // Maggi: base unit = packet (cost ₹12, selling ₹14), secondary = multipack (ratio 4 packets, selling ₹52)
        val maggi = Product(
            id = "p_maggi",
            nameEn = "Maggi 2-Minute Noodles",
            unitType = "packet",
            costPrice = 12.0,
            sellingPrice = 14.0,
            secondaryUnitType = "multipack",
            secondaryUnitRatio = 4.0,
            boxPrice = 52.0,
            currentStock = 10.0
        )
        val biscuit = Product(
            id = "p_biscuit",
            nameEn = "Parle-G",
            unitType = "packet",
            costPrice = 8.5,
            sellingPrice = 10.0,
            currentStock = 20.0
        )
        val milk = Product(
            id = "p_milk",
            nameEn = "Amul Taaza Milk",
            unitType = "packet",
            costPrice = 25.0,
            sellingPrice = 27.0,
            currentStock = 10.0
        )

        // Bill: 1 packet Maggi (₹14, cost ₹12) + 1 multipack Maggi (₹52, cost ₹48) + 1 Biscuit (₹10, cost ₹8.50) + 1 Milk (₹27, cost ₹25) = ₹103
        // Total COGS = 12 + 48 + 8.50 + 25 = ₹93.50; Gross Profit = ₹9.50
        val sale = Sale(
            id = "sale_maggi_1",
            finalAmount = 103.0,
            totalAmount = 103.0,
            paymentMode = "UPI",
            receivedAmount = 103.0,
            datetime = now
        )
        val saleItems = listOf(
            SaleItem(id = "si1", saleId = sale.id, productId = maggi.id, unitType = "packet", quantity = 1.0, unitPrice = 14.0, costPrice = 12.0, subtotal = 14.0, totalCost = 12.0),
            SaleItem(id = "si2", saleId = sale.id, productId = maggi.id, unitType = "multipack", quantity = 1.0, unitPrice = 52.0, costPrice = 48.0, subtotal = 52.0, totalCost = 48.0),
            SaleItem(id = "si3", saleId = sale.id, productId = biscuit.id, unitType = "packet", quantity = 1.0, unitPrice = 10.0, costPrice = 8.5, subtotal = 10.0, totalCost = 8.5),
            SaleItem(id = "si4", saleId = sale.id, productId = milk.id, unitType = "packet", quantity = 1.0, unitPrice = 27.0, costPrice = 25.0, subtotal = 27.0, totalCost = 25.0)
        )

        val ret = SaleReturn(
            id = "RET-B3FA2FEB",
            saleId = sale.id,
            type = ReturnExchangeCalculator.TYPE_RETURN,
            totalRefundAmount = 103.0,
            paymentMode = ReturnExchangeCalculator.MODE_UPI,
            datetime = now
        )
        val retItems = listOf(
            ReturnItem(id = "ri1", returnId = ret.id, productId = maggi.id, unitType = "packet", quantity = 1.0, unitPrice = 14.0, subtotal = 14.0, action = ReturnExchangeCalculator.ACTION_REFUND),
            ReturnItem(id = "ri2", returnId = ret.id, productId = maggi.id, unitType = "multipack", quantity = 1.0, unitPrice = 52.0, subtotal = 52.0, action = ReturnExchangeCalculator.ACTION_REFUND),
            ReturnItem(id = "ri3", returnId = ret.id, productId = biscuit.id, unitType = "packet", quantity = 1.0, unitPrice = 10.0, subtotal = 10.0, action = ReturnExchangeCalculator.ACTION_REFUND),
            ReturnItem(id = "ri4", returnId = ret.id, productId = milk.id, unitType = "packet", quantity = 1.0, unitPrice = 27.0, subtotal = 27.0, action = ReturnExchangeCalculator.ACTION_REFUND)
        )

        val prodMap = mapOf(maggi.id to maggi, biscuit.id to biscuit, milk.id to milk)

        // Base-unit stock restock: Maggi = 1 + 4 = +5 packets
        val stockDeltas = ReturnExchangeCalculator.computeStockDeltas(retItems, prodMap)
        assertEquals(5.0, stockDeltas[maggi.id] ?: -1.0, eps)
        assertEquals(1.0, stockDeltas[biscuit.id] ?: -1.0, eps)
        assertEquals(1.0, stockDeltas[milk.id] ?: -1.0, eps)

        // Full return P&L must net to exact 0.00 (never -₹36.00)
        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale),
            allSaleItems = saleItems,
            products = prodMap.values.toList(),
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList(),
            saleReturns = listOf(ret),
            allReturnItems = retItems,
            nowMillis = now
        )
        assertEquals(0.0, snapshot.totalRevenue, eps)
        assertEquals(0.0, snapshot.cogs, eps)
        assertEquals(0.0, snapshot.grossProfit, eps)
        assertEquals(0.0, snapshot.upiSales, eps)

        val billAdjs = ReturnExchangeCalculator.computeBillReturnAdjustments(
            sales = listOf(sale),
            allSaleItems = saleItems,
            allReturns = listOf(ret),
            allReturnItems = retItems,
            productMap = prodMap
        )
        val adj = billAdjs[sale.id]!!
        assertEquals(BillReturnStatus.RETURNED, adj.status)
        assertEquals(0.0, adj.effectiveRevenue, eps)
        assertEquals(0.0, adj.effectiveProfit, eps)
    }

    @Test
    fun computeStockDeltas_handlesMultiUnitBoxAndGramReplacements() {
        val soap = Product(
            id = "p_soap",
            nameEn = "Soap",
            unitType = "piece",
            costPrice = 20.0,
            sellingPrice = 25.0,
            piecesPerBox = 6,
            boxPrice = 140.0
        )
        val sugar = Product(
            id = "p_sugar",
            nameEn = "Sugar",
            unitType = "kg",
            costPrice = 40.0,
            sellingPrice = 50.0,
            secondaryUnitType = "g",
            secondaryUnitRatio = 1000.0
        )
        val prodMap = mapOf(soap.id to soap, sugar.id to sugar)
        val items = listOf(
            ReturnItem(id = "r1", returnId = "ex1", productId = soap.id, unitType = "box", quantity = 1.0, action = ReturnExchangeCalculator.ACTION_REPLACE),
            ReturnItem(id = "r2", returnId = "ex1", productId = sugar.id, unitType = "g", quantity = 500.0, action = ReturnExchangeCalculator.ACTION_REPLACE)
        )

        val deltas = ReturnExchangeCalculator.computeStockDeltas(items, prodMap)
        assertEquals(-6.0, deltas[soap.id] ?: 0.0, eps)
        assertEquals(-0.5, deltas[sugar.id] ?: 0.0, eps)

        // Cost check: 1 box = 6 * 20 = 120; 500g = 0.5 * 40 = 20
        assertEquals(120.0, ReturnExchangeCalculator.resolveReturnItemLineCost(items[0], soap), eps)
        assertEquals(20.0, ReturnExchangeCalculator.resolveReturnItemLineCost(items[1], sugar), eps)
    }

    @Test
    fun bill50695dExchange_computesExactProfitWithAndWithoutEmbeddedReturnItems() {
        val now = System.currentTimeMillis()
        val dishwash = Product(
            id = "p_dishwash",
            nameEn = "Tao Lime Dishwash 500g",
            category = "Cleaning",
            unitType = "piece",
            costPrice = 44.17,
            sellingPrice = 50.0,
            currentStock = 10.0
        )
        val soap = Product(
            id = "p_mini_soap",
            nameEn = "Mini Bar",
            category = "Personal Care",
            unitType = "piece",
            costPrice = 3.65,
            sellingPrice = 5.0,
            currentStock = 20.0
        )
        val bill50695d = Sale(
            id = "bill_50695D",
            datetime = now,
            totalAmount = 50.0,
            finalAmount = 50.0,
            paymentMode = "CASH",
            receivedAmount = 50.0
        )
        val billItems = listOf(
            SaleItem(
                id = "si_dish",
                saleId = bill50695d.id,
                productId = dishwash.id,
                productNameEn = dishwash.nameEn,
                unitType = "piece",
                quantity = 1.0,
                unitPrice = 50.0,
                costPrice = 44.17,
                subtotal = 50.0,
                totalCost = 44.17
            )
        )
        val exchangeReturn = SaleReturn(
            id = "ret_50695D",
            saleId = bill50695d.id,
            type = ReturnExchangeCalculator.TYPE_REPLACE,
            totalRefundAmount = 45.0,
            returnedAmount = 50.0,
            exchangeAmount = 5.0,
            paymentMode = ReturnExchangeCalculator.MODE_CASH,
            datetime = now
        )
        val exchangeItems = listOf(
            ReturnItem(
                id = "ri_ret_dish",
                returnId = exchangeReturn.id,
                productId = dishwash.id,
                productNameEn = dishwash.nameEn,
                unitType = "piece",
                quantity = 1.0,
                unitPrice = 50.0,
                subtotal = 50.0,
                action = ReturnExchangeCalculator.ACTION_REFUND
            ),
            ReturnItem(
                id = "ri_rep_soap",
                returnId = exchangeReturn.id,
                productId = soap.id,
                productNameEn = soap.nameEn,
                unitType = "piece",
                quantity = 1.0,
                unitPrice = 5.0,
                subtotal = 5.0,
                action = ReturnExchangeCalculator.ACTION_REPLACE
            )
        )
        val products = listOf(dishwash, soap)
        val prodMap = products.associateBy { it.id }

        // 1) With full ReturnItems (phone & synced tablet): profit = (5 - 3.65) + (50 - 44.17) - (50 - 44.17) = 1.35
        val fullAdjs = ReturnExchangeCalculator.computeBillReturnAdjustments(
            sales = listOf(bill50695d),
            allSaleItems = billItems,
            allReturns = listOf(exchangeReturn),
            allReturnItems = exchangeItems,
            productMap = prodMap
        )
        val adjFull = fullAdjs[bill50695d.id]!!
        assertEquals(50.0, adjFull.returnedValue, eps)
        assertEquals(5.0, adjFull.replacementValue, eps)
        assertEquals(5.0, adjFull.effectiveRevenue, eps)
        assertEquals(1.35, adjFull.effectiveProfit, eps)
        assertEquals(BillReturnStatus.EXCHANGED, adjFull.status)

        // 2) Legacy record without ReturnItems, only returnedAmount/exchangeAmount:
        //    must still show Returned ₹50 / Exchange ₹5 / Net ₹5 and never collapse to -₹39.17
        val fallbackAdjs = ReturnExchangeCalculator.computeBillReturnAdjustments(
            sales = listOf(bill50695d),
            allSaleItems = billItems,
            allReturns = listOf(exchangeReturn),
            allReturnItems = emptyList(),
            productMap = prodMap
        )
        val adjFallback = fallbackAdjs[bill50695d.id]!!
        assertEquals(50.0, adjFallback.returnedValue, eps)
        assertEquals(5.0, adjFallback.replacementValue, eps)
        assertEquals(5.0, adjFallback.effectiveRevenue, eps)
        assertTrue("Expected non-negative profit without full items, got ${adjFallback.effectiveProfit}", adjFallback.effectiveProfit > 0.0)

        // 3) Even if product catalog costPrice later changes from 44.17 to 55.0, historical sold cost (44.17) is preserved
        val repricedCatalog = mapOf(dishwash.id to dishwash.copy(costPrice = 55.0), soap.id to soap)
        val repricedAdjs = ReturnExchangeCalculator.computeBillReturnAdjustments(
            sales = listOf(bill50695d),
            allSaleItems = billItems,
            allReturns = listOf(exchangeReturn),
            allReturnItems = exchangeItems,
            productMap = repricedCatalog
        )
        assertEquals(1.35, repricedAdjs[bill50695d.id]!!.effectiveProfit, eps)
    }
}
