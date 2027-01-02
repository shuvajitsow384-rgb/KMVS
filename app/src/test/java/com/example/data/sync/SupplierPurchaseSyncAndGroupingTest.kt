package com.example.data.sync

import com.example.data.model.LedgerEntry
import com.example.util.KhataHistoryDisplayItem
import com.example.util.KhataHistoryGroupingHelper
import com.example.util.SupplierKhataHelper
import com.example.utils.LedgerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupplierPurchaseSyncAndGroupingTest {

    private fun entry(
        id: String,
        partyId: String,
        partyName: String,
        type: String,
        amount: Double,
        datetime: Long,
        referenceId: String = "",
        note: String = "",
        partyType: String = "SUPPLIER",
        isDeleted: Boolean = false
    ) = LedgerEntry(
        id = id,
        partyId = partyId,
        partyName = partyName,
        partyType = partyType,
        type = type,
        amount = amount,
        datetime = datetime,
        referenceId = referenceId,
        note = note,
        isDeleted = isDeleted
    )

    @Test
    fun `missing purchase detector finds dabur bill a343a3 and skips non-bill or deleted entries`() {
        val entries = listOf(
            entry("purch_credit_bill_a343a3", "s_dabur", "Dabur wholesale", "PURCHASE_CREDIT", 1493.0, 3000L, referenceId = "bill_a343a3", note = "Purchase Invoice #a343a3 (Bill Total)"),
            entry("purch_pay_bill_a343a3", "s_dabur", "Dabur wholesale", "PAYMENT_MADE", 1493.0, 3001L, referenceId = "bill_a343a3", note = "Purchase Invoice #a343a3 (Paid via CASH)"),
            entry("purch_credit_bill_4d8a7b", "s_dabur", "Dabur wholesale", "PURCHASE_CREDIT", 531.0, 2000L, referenceId = "bill_4d8a7b"),
            entry("pay_1", "s_dabur", "Dabur wholesale", "PAYMENT_MADE", 200.0, 4000L, referenceId = "SUP_PAY_123"),
            entry("ref_1", "s_dabur", "Dabur wholesale", "SUPPLIER_REFUND", 100.0, 4100L, referenceId = "SUP_REF_456"),
            entry("open_1", "s_dabur", "Dabur wholesale", "OPENING_BALANCE", 500.0, 500L, referenceId = "OPENING"),
            entry("purch_credit_deleted", "s_dabur", "Dabur wholesale", "PURCHASE_CREDIT", 99.0, 100L, referenceId = "bill_deleted", isDeleted = true),
            entry("cust_1", "c_1", "Rajesh", "SALE_CREDIT", 108.0, 5000L, referenceId = "sale_1", partyType = "CUSTOMER")
        )

        val missing = PurchaseSyncMergeHelper.findMissingPurchaseIdsForSupplierLedgers(
            ledgerEntries = entries,
            existingPurchaseIds = setOf("bill_4d8a7b")
        )
        assertEquals(listOf("bill_a343a3"), missing)
    }

    @Test
    fun `dabur wholesale 3 paid bills group from 6 rows into 3 combined cards with exact totals`() {
        val entries = listOf(
            entry("purch_credit_bill_1", "s_dabur", "Dabur wholesale", "PURCHASE_CREDIT", 346.0, 1000L, referenceId = "bill_1", note = "Purchase Invoice #bill01 (Bill Total)"),
            entry("purch_pay_bill_1", "s_dabur", "Dabur wholesale", "PAYMENT_MADE", 346.0, 1001L, referenceId = "bill_1", note = "Purchase Invoice #bill01 (Paid via CASH)"),
            entry("purch_credit_bill_2", "s_dabur", "Dabur wholesale", "PURCHASE_CREDIT", 531.0, 2000L, referenceId = "bill_2", note = "Purchase Invoice #4d8a7b (Bill Total)"),
            entry("purch_pay_bill_2", "s_dabur", "Dabur wholesale", "PAYMENT_MADE", 531.0, 2001L, referenceId = "bill_2", note = "Purchase Invoice #4d8a7b (Paid via CASH)"),
            entry("purch_credit_bill_3", "s_dabur", "Dabur wholesale", "PURCHASE_CREDIT", 1493.0, 3000L, referenceId = "bill_3", note = "Purchase Invoice #a343a3 (Bill Total)"),
            entry("purch_pay_bill_3", "s_dabur", "Dabur wholesale", "PAYMENT_MADE", 1493.0, 3001L, referenceId = "bill_3", note = "Purchase Invoice #a343a3 (Paid via CASH)")
        )

        val sorted = LedgerCalculator.sortForDisplayDescending(entries)
        val running = LedgerCalculator.calculateSupplierRunningBalances("s_dabur", entries)
        val displayItems = KhataHistoryGroupingHelper.buildDisplayItems(sorted, running)

        assertEquals(3, displayItems.size)
        assertTrue(displayItems.all { it is KhataHistoryDisplayItem.PairedSupplierPurchaseBill })

        val latest = displayItems.first() as KhataHistoryDisplayItem.PairedSupplierPurchaseBill
        assertEquals("bill_3", latest.purchaseId)
        assertEquals(1493.0, latest.billTotal, 0.001)
        assertEquals(1493.0, latest.paidAmount, 0.001)
        assertEquals(0.0, latest.netDelta, 0.001)
        assertEquals("CASH", latest.paidViaLabel)
        assertEquals(0.0, latest.balanceSnapshot?.balanceBefore ?: -1.0, 0.001)
        assertEquals(0.0, latest.balanceSnapshot?.balanceAfter ?: -1.0, 0.001)

        val totals = SupplierKhataHelper.computePeriodTotals(entries)
        assertEquals(2370.0, totals.totalCreditAdded, 0.001)
        assertEquals(2370.0, totals.totalPaymentsMade, 0.001)
    }

    @Test
    fun `partial purchase groups accurately and refund with SUP_REF never pairs`() {
        val entries = listOf(
            entry("purch_credit_p1", "s1", "Metro", "PURCHASE_CREDIT", 1000.0, 1000L, referenceId = "p1", note = "Purchase Invoice #p1 (Bill Total)"),
            entry("purch_pay_p1", "s1", "Metro", "PAYMENT_MADE", 400.0, 1001L, referenceId = "p1", note = "Purchase Invoice #p1 (Paid via UPI)"),
            entry("ref_1", "s1", "Metro", "SUPPLIER_REFUND", 100.0, 2000L, referenceId = "SUP_REF_1", note = "Refund for damaged item")
        )

        val sorted = LedgerCalculator.sortForDisplayDescending(entries)
        val running = LedgerCalculator.calculateSupplierRunningBalances("s1", entries)
        val displayItems = KhataHistoryGroupingHelper.buildDisplayItems(sorted, running)

        assertEquals(2, displayItems.size)
        assertTrue(displayItems[0] is KhataHistoryDisplayItem.SingleEntry)
        assertTrue(displayItems[1] is KhataHistoryDisplayItem.PairedSupplierPurchaseBill)

        val paired = displayItems[1] as KhataHistoryDisplayItem.PairedSupplierPurchaseBill
        assertEquals(1000.0, paired.billTotal, 0.001)
        assertEquals(400.0, paired.paidAmount, 0.001)
        assertEquals(600.0, paired.netDelta, 0.001)
        assertEquals("UPI", paired.paidViaLabel)
        assertEquals(0.0, paired.balanceSnapshot?.balanceBefore ?: -1.0, 0.001)
        assertEquals(600.0, paired.balanceSnapshot?.balanceAfter ?: -1.0, 0.001)
    }
}
