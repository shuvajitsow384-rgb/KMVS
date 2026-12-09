package com.example.util

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataReceiptBalanceTest {

    private fun sampleItem(saleId: String, amount: Double): SaleItem = SaleItem(
        id = "item_$saleId",
        saleId = saleId,
        productId = "p1",
        productNameEn = "Dabur Red",
        productNameBn = "ডাবর রেড",
        unitType = "piece",
        quantity = 1.0,
        unitPrice = amount,
        costPrice = amount * 0.8,
        subtotal = amount,
        totalCost = amount * 0.8
    )

    @Test
    fun freshCreditSaleFromZeroSettledBalance_neverDoubleCountsDueOrUpiQr() {
        // Reproduces exact bug: Customer started at ₹0.00 Settled, bought ₹60 on Credit,
        // and Room immediately updated customer.balance to ₹60.00 before ReceiptModal opened.
        val sale = Sale(
            id = "sale-60-zero",
            datetime = 1733550000000L,
            totalAmount = 60.0,
            discount = 0.0,
            finalAmount = 60.0,
            paymentMode = "CREDIT",
            customerId = "cust_1",
            customerName = "Rahul Mondal",
            receivedAmount = 0.0,
            dueAmount = 60.0,
            previousBalance = 0.0
        )
        val items = listOf(sampleItem(sale.id, 60.0))

        // Even if caller passes post-sale live customer balance (60.0), Previous Due MUST be 0.0 and Current Due MUST be 60.0
        val totalsWithLiveBalance = BengaliReceiptTranslator.calculateTotals(
            sale = sale,
            items = items,
            customerRunningBalance = 60.0
        )
        assertTrue(totalsWithLiveBalance.showKhataBlock)
        assertEquals(0.0, totalsWithLiveBalance.received, 0.001)
        assertEquals(60.0, totalsWithLiveBalance.due, 0.001)
        assertEquals(0.0, totalsWithLiveBalance.previousDue, 0.001)
        assertEquals(60.0, totalsWithLiveBalance.totalDue, 0.001)

        // Snapshot helper also yields exact ₹60.00 post-sale balance
        val snapshotBalance = BengaliReceiptTranslator.resolveBillSnapshotBalance(sale)
        assertEquals(60.0, snapshotBalance!!, 0.001)

        // Dynamic UPI QR on receipt must request Pay ₹60.00 (never ₹120.00)
        val qrBlock = ThermalPrintingService.buildUpiQrBlock(
            sale = sale,
            totals = totalsWithLiveBalance,
            shopName = "Kali Mata Variety Store",
            billNo = "#5792",
            isBengali = false,
            storeProfile = ReceiptStoreProfile(upiVpa = "kmvs@okaxis"),
            includeUpiQr = true
        )
        assertNotNull(qrBlock)
        assertEquals(60.0, qrBlock!!.amount, 0.001)
        assertEquals("Pay ₹60.00", qrBlock.payAmountLine)
    }

    @Test
    fun creditSaleWithExistingPreviousDue_addsBillDueOnceToPreviousDue() {
        val sale = Sale(
            id = "sale-60-prev100",
            datetime = 1733550000000L,
            totalAmount = 60.0,
            finalAmount = 60.0,
            paymentMode = "CREDIT",
            customerId = "cust_1",
            customerName = "Rahul Mondal",
            receivedAmount = 0.0,
            dueAmount = 60.0,
            previousBalance = 100.0
        )
        val items = listOf(sampleItem(sale.id, 60.0))

        val snapshotBalance = BengaliReceiptTranslator.resolveBillSnapshotBalance(sale)
        assertEquals(160.0, snapshotBalance!!, 0.001)

        val totals = BengaliReceiptTranslator.calculateTotals(sale, items, snapshotBalance)
        assertEquals(100.0, totals.previousDue, 0.001)
        assertEquals(60.0, totals.due, 0.001)
        assertEquals(160.0, totals.totalDue, 0.001)
    }

    @Test
    fun historicalCreditBillViewedAfterPartialPayment_keepsExactBillSnapshot() {
        // Customer started at ₹0, took ₹60 on credit, later paid ₹30 (live balance = ₹30).
        // Viewing that ₹60 bill must still show Previous Due = ₹0, Due = ₹60, Current Due = ₹60.
        val sale = Sale(
            id = "sale-60-paid-later",
            datetime = 1733550000000L,
            totalAmount = 60.0,
            finalAmount = 60.0,
            paymentMode = "CREDIT",
            customerId = "cust_1",
            customerName = "Rahul Mondal",
            receivedAmount = 0.0,
            dueAmount = 60.0,
            previousBalance = 0.0
        )
        val items = listOf(sampleItem(sale.id, 60.0))

        val totalsEvenWithLowerLiveBalance = BengaliReceiptTranslator.calculateTotals(
            sale = sale,
            items = items,
            customerRunningBalance = 30.0
        )
        assertEquals(0.0, totalsEvenWithLowerLiveBalance.previousDue, 0.001)
        assertEquals(60.0, totalsEvenWithLowerLiveBalance.totalDue, 0.001)
    }

    @Test
    fun historicalCreditBillReconciledWithLedgerSnapshot_ignoresSubsequentPurchases() {
        // Monday: Customer started at ₹0, bought ₹60 on credit (ledger snapshot 0 -> 60).
        // Tuesday: Customer bought another ₹140 on credit (live balance is now ₹200).
        // Opening Monday's bill from Khata reconciles via ledger snapshot (0 -> 60).
        val legacyMondaySale = Sale(
            id = "sale-monday",
            datetime = 1733550000000L,
            totalAmount = 60.0,
            finalAmount = 60.0,
            paymentMode = "CREDIT",
            customerId = "cust_1",
            customerName = "Rahul Mondal",
            receivedAmount = 0.0,
            dueAmount = 60.0,
            previousBalance = 0.0
        )
        val items = listOf(sampleItem(legacyMondaySale.id, 60.0))

        val (resolvedSale, resolvedBalance) = BengaliReceiptTranslator.resolveSaleWithLedgerSnapshot(
            sale = legacyMondaySale,
            ledgerPreviousBalance = 0.0,
            ledgerRunningBalance = 60.0
        )
        val totals = BengaliReceiptTranslator.calculateTotals(resolvedSale, items, resolvedBalance)
        assertEquals(0.0, totals.previousDue, 0.001)
        assertEquals(60.0, totals.due, 0.001)
        assertEquals(60.0, totals.totalDue, 0.001)
    }
}
