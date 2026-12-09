package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.Supplier
import com.example.utils.LedgerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupplierPurchaseLedgerRepairerTest {

    private val supplierBaba = Supplier(
        id = "sup-baba",
        name = "baba",
        balance = 0.0
    )

    @Test
    fun buildPurchaseLedgerEntries_fullCashBill_producesSettledDoubleEntry() {
        val purchase = Purchase(
            id = "purch-6c49ed",
            datetime = 1_700_000_000_000L,
            supplierId = supplierBaba.id,
            supplierName = supplierBaba.name,
            totalAmount = 1026.0,
            amountPaid = 1026.0,
            dueAmount = 0.0,
            paidVia = "CASH"
        )

        val entries = SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(purchase, supplierBaba)

        assertEquals(2, entries.size)
        val credit = entries[0]
        val payment = entries[1]
        assertEquals("PURCHASE_CREDIT", credit.type)
        assertEquals(1026.0, credit.amount, 0.001)
        assertEquals("PAYMENT_MADE", payment.type)
        assertEquals(1026.0, payment.amount, 0.001)
        assertTrue(payment.datetime > credit.datetime)

        val balance = LedgerCalculator.calculateSupplierBalance(supplierBaba.id, entries)
        assertEquals(0.0, balance, 0.001)

        val snapshots = LedgerCalculator.calculateSupplierRunningBalances(supplierBaba.id, entries)
        assertEquals(0.0, snapshots[credit.id]!!.balanceBefore, 0.001)
        assertEquals(1026.0, snapshots[credit.id]!!.balanceAfter, 0.001)
        assertEquals(1026.0, snapshots[payment.id]!!.balanceBefore, 0.001)
        assertEquals(0.0, snapshots[payment.id]!!.balanceAfter, 0.001)

        val totals = SupplierKhataHelper.computePeriodTotals(entries)
        assertEquals(1026.0, totals.totalCreditAdded, 0.001)
        assertEquals(1026.0, totals.totalPaymentsMade, 0.001)
    }

    @Test
    fun buildPurchaseLedgerEntries_partialPayment_leavesExactDue() {
        val purchase = Purchase(
            id = "purch-partial",
            datetime = 1_700_000_000_000L,
            supplierId = supplierBaba.id,
            supplierName = supplierBaba.name,
            totalAmount = 1000.0,
            amountPaid = 400.0,
            dueAmount = 600.0,
            paidVia = "UPI"
        )

        val entries = SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(purchase, supplierBaba)
        assertEquals(2, entries.size)
        assertEquals(600.0, LedgerCalculator.calculateSupplierBalance(supplierBaba.id, entries), 0.001)
    }

    @Test
    fun buildPurchaseLedgerEntries_overpaymentAgainstPreviousDue_reducesTotalPayableAccurately() {
        val openingEntry = LedgerEntry(
            id = "open-1",
            partyType = "SUPPLIER",
            partyId = supplierBaba.id,
            partyName = supplierBaba.name,
            type = "OPENING_BALANCE",
            amount = 500.0,
            datetime = 1_699_000_000_000L
        )
        val purchase = Purchase(
            id = "purch-overpay",
            datetime = 1_700_000_000_000L,
            supplierId = supplierBaba.id,
            supplierName = supplierBaba.name,
            totalAmount = 1000.0,
            amountPaid = 1200.0,
            dueAmount = 0.0,
            paidVia = "CASH"
        )

        val allEntries = listOf(openingEntry) + SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(purchase, supplierBaba)
        // 500 previous + 1000 bill - 1200 paid = 300 due
        assertEquals(300.0, LedgerCalculator.calculateSupplierBalance(supplierBaba.id, allEntries), 0.001)
    }

    @Test
    fun buildPurchaseLedgerEntries_fullCreditBill_postsOnlyPurchaseCredit() {
        val purchase = Purchase(
            id = "purch-credit",
            datetime = 1_700_000_000_000L,
            supplierId = supplierBaba.id,
            supplierName = supplierBaba.name,
            totalAmount = 1000.0,
            amountPaid = 0.0,
            dueAmount = 1000.0,
            paidVia = "CASH"
        )

        val entries = SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(purchase, supplierBaba)
        assertEquals(1, entries.size)
        assertEquals("PURCHASE_CREDIT", entries[0].type)
        assertEquals(1000.0, LedgerCalculator.calculateSupplierBalance(supplierBaba.id, entries), 0.001)
    }

    @Test
    fun planRepair_fixesScreenshotDuplicatePaymentAndMissingCreditBug_andIsIdempotent() {
        val billTime = 1_796_361_720_000L
        val brokenSupplier = supplierBaba.copy(balance = -2052.0)
        val purchase = Purchase(
            id = "abc-6c49ed",
            datetime = billTime,
            supplierId = brokenSupplier.id,
            supplierName = brokenSupplier.name,
            totalAmount = 1026.0,
            amountPaid = 1026.0,
            dueAmount = 0.0,
            paidVia = "CASH"
        )
        val invoicePayEntry = LedgerEntry(
            id = "old-pay-1",
            partyType = "SUPPLIER",
            partyId = brokenSupplier.id,
            partyName = brokenSupplier.name,
            type = "PAYMENT_MADE",
            amount = 1026.0,
            datetime = billTime,
            note = "Purchase Invoice #6c49ed (Paid via CASH)",
            referenceId = purchase.id
        )
        val duplicateExtraPayEntry = LedgerEntry(
            id = "dup-pay-2",
            partyType = "SUPPLIER",
            partyId = brokenSupplier.id,
            partyName = brokenSupplier.name,
            type = "PAYMENT_MADE",
            amount = 1026.0,
            datetime = billTime + 1_200L,
            note = "Purchase Bill Payment (CASH)",
            referenceId = "SUP_PAY_${billTime + 1_200L}"
        )

        val plan = SupplierPurchaseLedgerRepairer.planRepair(
            suppliers = listOf(brokenSupplier),
            purchases = listOf(purchase),
            ledgerEntries = listOf(invoicePayEntry, duplicateExtraPayEntry)
        )

        assertTrue(plan.hasChanges)
        assertEquals(listOf(duplicateExtraPayEntry.id), plan.entriesToDelete.map { it.id })
        assertTrue(plan.entriesToUpsert.any { it.type == "PURCHASE_CREDIT" && it.amount == 1026.0 && it.referenceId == purchase.id })
        assertEquals(1, plan.updatedSuppliers.size)
        assertEquals(0.0, plan.updatedSuppliers.first().balance, 0.001)

        // Apply plan and confirm second run is a no-op (idempotent)
        val finalEntriesMap = linkedMapOf(
            invoicePayEntry.id to invoicePayEntry,
            duplicateExtraPayEntry.id to duplicateExtraPayEntry
        )
        plan.entriesToDelete.forEach { finalEntriesMap.remove(it.id) }
        plan.entriesToUpsert.forEach { finalEntriesMap[it.id] = it }
        val finalEntries = finalEntriesMap.values.toList()

        assertEquals(2, finalEntries.size)
        assertEquals(0.0, LedgerCalculator.calculateSupplierBalance(brokenSupplier.id, finalEntries), 0.001)

        val secondPlan = SupplierPurchaseLedgerRepairer.planRepair(
            suppliers = plan.updatedSuppliers,
            purchases = listOf(purchase),
            ledgerEntries = finalEntries
        )
        assertFalse(secondPlan.hasChanges)
    }

    @Test
    fun planRepair_fixesLegacyPartialPaymentUnderCreditBug() {
        val billTime = 1_796_361_720_000L
        val brokenSupplier = supplierBaba.copy(balance = 200.0)
        val purchase = Purchase(
            id = "purch-partial-legacy",
            datetime = billTime,
            supplierId = brokenSupplier.id,
            supplierName = brokenSupplier.name,
            totalAmount = 1000.0,
            amountPaid = 400.0,
            dueAmount = 600.0,
            paidVia = "CASH"
        )
        val legacyDueOnlyCredit = LedgerEntry(
            id = "legacy-credit-1",
            partyType = "SUPPLIER",
            partyId = brokenSupplier.id,
            partyName = brokenSupplier.name,
            type = "PURCHASE_CREDIT",
            amount = 600.0,
            datetime = billTime,
            note = "Purchase Invoice #legacy (Due)",
            referenceId = purchase.id
        )
        val payEntry = LedgerEntry(
            id = "legacy-pay-1",
            partyType = "SUPPLIER",
            partyId = brokenSupplier.id,
            partyName = brokenSupplier.name,
            type = "PAYMENT_MADE",
            amount = 400.0,
            datetime = billTime,
            note = "Purchase Invoice #legacy (Paid via CASH)",
            referenceId = purchase.id
        )

        val plan = SupplierPurchaseLedgerRepairer.planRepair(
            suppliers = listOf(brokenSupplier),
            purchases = listOf(purchase),
            ledgerEntries = listOf(legacyDueOnlyCredit, payEntry)
        )

        assertTrue(plan.hasChanges)
        val fixedCredit = plan.entriesToUpsert.first { it.id == legacyDueOnlyCredit.id }
        assertEquals(1000.0, fixedCredit.amount, 0.001)
        assertEquals(600.0, plan.updatedSuppliers.first().balance, 0.001)
    }

    @Test
    fun planRepair_doesNotResurrectManuallyDeletedEntriesOrDeleteUnrelatedPayments() {
        val billTime = 1_796_361_720_000L
        val purchase = Purchase(
            id = "purch-deleted-entries",
            datetime = billTime,
            supplierId = supplierBaba.id,
            supplierName = supplierBaba.name,
            totalAmount = 500.0,
            amountPaid = 500.0,
            dueAmount = 0.0,
            paidVia = "CASH"
        )
        val unrelatedManualPayment = LedgerEntry(
            id = "manual-pay-1",
            partyType = "SUPPLIER",
            partyId = supplierBaba.id,
            partyName = supplierBaba.name,
            type = "PAYMENT_MADE",
            amount = 500.0,
            datetime = billTime + 1_000_000L,
            note = "Manual payment (CASH)",
            referenceId = "SUP_PAY_MANUAL"
        )

        val plan = SupplierPurchaseLedgerRepairer.planRepair(
            suppliers = listOf(supplierBaba.copy(balance = -500.0)),
            purchases = listOf(purchase),
            ledgerEntries = listOf(unrelatedManualPayment)
        )

        assertFalse(plan.hasChanges)
    }
}
