package com.example.utils

import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.Supplier
import com.example.util.SupplierKhataHelper
import com.example.util.SupplierPurchaseLedgerRepairer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupplierKhataFormattingAndOrderingTest {

    @Test
    fun formatMoney_alwaysUsesTwoDecimalsWithHalfUpRounding() {
        assertEquals("0.00", LedgerCalculator.formatMoney(0.0))
        assertEquals("0.00", LedgerCalculator.formatMoney(-0.0000001))
        assertEquals("394.80", LedgerCalculator.formatMoney(394.8))
        assertEquals("394.80", LedgerCalculator.formatMoney(394.804))
        assertEquals("394.81", LedgerCalculator.formatMoney(394.805))
        assertEquals("1250.00", LedgerCalculator.formatMoney(1250.0))
    }

    @Test
    fun singleBillPaidInFullWithCash_ordersPurchaseCreditBeforePaymentAndComputesExactTwoDecimalBalances() {
        val supplier = Supplier(id = "sup_1", name = "Mahajan Traders", phone = "9876543210")
        val billTime = 1796468940000L // 05 Dec 2026, 04:39 pm
        val purchase = Purchase(
            id = "pur_39480",
            supplierId = supplier.id,
            supplierName = supplier.name,
            totalAmount = 394.80,
            amountPaid = 394.80,
            dueAmount = 0.0,
            paymentMode = "CASH",
            paidVia = "CASH",
            datetime = billTime
        )

        // Test both newly generated entries (same timestamp) and existing DB entries (+1ms on payment)
        val existingEntriesWithPlusOneMs = listOf(
            LedgerEntry(
                id = "purch_pay_${purchase.id}",
                partyType = "SUPPLIER",
                partyId = supplier.id,
                partyName = supplier.name,
                type = "PAYMENT_MADE",
                amount = 394.80,
                datetime = billTime + 1L,
                note = "Purchase Invoice #_39480 (Paid via CASH)",
                referenceId = purchase.id
            ),
            LedgerEntry(
                id = "purch_credit_${purchase.id}",
                partyType = "SUPPLIER",
                partyId = supplier.id,
                partyName = supplier.name,
                type = "PURCHASE_CREDIT",
                amount = 394.80,
                datetime = billTime,
                note = "Purchase Invoice #_39480 (Bill Total)",
                referenceId = purchase.id
            )
        )

        val newlyBuiltEntries = SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(purchase, supplier)

        for (entries in listOf(existingEntriesWithPlusOneMs, newlyBuiltEntries)) {
            // 1. Display ordering (newest first): Payment Made (final balance) on top (index 0), Purchase Credit below (index 1)
            val displaySorted = SupplierKhataHelper.filterLedgerEntriesForSupplier(supplier, entries)
            assertEquals(2, displaySorted.size)
            assertEquals("PAYMENT_MADE", displaySorted[0].type)
            assertEquals("PURCHASE_CREDIT", displaySorted[1].type)

            // 2. Running balances:
            //    Purchase Credit (+₹394.80): Bal ₹0.00 -> ₹394.80
            //    Payment Made (-₹394.80):    Bal ₹394.80 -> ₹0.00 (shown on top!)
            val snapshots = LedgerCalculator.calculateSupplierRunningBalances(supplier.id, entries)
            val paymentSnap = snapshots[displaySorted[0].id]!!
            val creditSnap = snapshots[displaySorted[1].id]!!

            assertEquals("0.00", LedgerCalculator.formatMoney(creditSnap.balanceBefore))
            assertEquals("394.80", LedgerCalculator.formatMoney(creditSnap.balanceAfter))
            assertEquals("394.80", LedgerCalculator.formatMoney(paymentSnap.balanceBefore))
            assertEquals("0.00", LedgerCalculator.formatMoney(paymentSnap.balanceAfter))

            // 3. Live supplier balance must be exact 0.0 (Settled)
            val liveBalance = LedgerCalculator.calculateSupplierBalance(supplier.id, entries)
            assertEquals(0.0, liveBalance, 0.0)
            assertTrue(LedgerCalculator.isSettled(liveBalance))
        }
    }

    @Test
    fun multiDecimalFloatingPointAdditions_leaveZeroDustWhenSettledAndPreserveOnePaisaDifference() {
        val supplierId = "sup_fp"
        // 0.1 + 0.2 in IEEE-754 float is 0.30000000000000004; paying 0.30 must settle to exact 0.0
        val entries = listOf(
            LedgerEntry(
                id = "e1",
                partyType = "SUPPLIER",
                partyId = supplierId,
                type = "PURCHASE_CREDIT",
                amount = 100.10,
                datetime = 1000L,
                referenceId = "b1"
            ),
            LedgerEntry(
                id = "e2",
                partyType = "SUPPLIER",
                partyId = supplierId,
                type = "PURCHASE_CREDIT",
                amount = 200.20,
                datetime = 2000L,
                referenceId = "b2"
            ),
            LedgerEntry(
                id = "e3",
                partyType = "SUPPLIER",
                partyId = supplierId,
                type = "PAYMENT_MADE",
                amount = 300.30,
                datetime = 2000L,
                referenceId = "b2"
            )
        )

        val settledBalance = LedgerCalculator.calculateSupplierBalance(supplierId, entries)
        assertEquals(0.0, settledBalance, 0.0)
        assertTrue(LedgerCalculator.isSettled(settledBalance))

        // If 1 paisa remains (e.g. paid 300.29 instead of 300.30), it must NOT be marked Settled
        val onePaisaEntries = entries.dropLast(1) + entries.last().copy(amount = 300.29)
        val onePaisaBalance = LedgerCalculator.calculateSupplierBalance(supplierId, onePaisaEntries)
        assertEquals(0.01, onePaisaBalance, 0.0)
        assertFalse(LedgerCalculator.isSettled(onePaisaBalance))
        assertEquals("0.01", LedgerCalculator.formatMoney(onePaisaBalance))
    }
}
