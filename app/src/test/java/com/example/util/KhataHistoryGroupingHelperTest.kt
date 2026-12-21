package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.Supplier
import com.example.utils.LedgerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataHistoryGroupingHelperTest {

    @Test
    fun buildDisplayItems_pairsFullCashAndOverpaidBillsIntoSingleCardsWithoutIntermediateBalances() {
        val munna = Supplier(id = "sup_munna", name = "মুন্না")
        val chanachur = Supplier(id = "sup_chanachur", name = "চানাচুর বালা")

        val munnaOpening = LedgerEntry(
            id = "open_munna",
            partyType = "SUPPLIER",
            partyId = munna.id,
            partyName = munna.name,
            type = "OPENING_BALANCE",
            amount = 1389.0,
            datetime = 1_700_000_000_000L
        )
        val chanachurPurchase = Purchase(
            id = "bill_6bc8e7",
            supplierId = chanachur.id,
            supplierName = chanachur.name,
            totalAmount = 410.0,
            amountPaid = 410.0,
            dueAmount = 0.0,
            paymentMode = "CASH",
            paidVia = "CASH",
            datetime = 1_700_100_000_000L
        )
        val munnaPurchase = Purchase(
            id = "bill_14821c",
            supplierId = munna.id,
            supplierName = munna.name,
            totalAmount = 180.0,
            amountPaid = 250.0,
            dueAmount = 0.0,
            paymentMode = "CASH",
            paidVia = "CASH",
            datetime = 1_700_200_000_000L
        )

        val allEntries = listOf(munnaOpening) +
            SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(chanachurPurchase, chanachur) +
            SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(munnaPurchase, munna)

        val balances = LedgerCalculator.calculateAllPartyRunningBalances(allEntries)
        val sortedForDisplay = LedgerCalculator.sortForDisplayDescending(allEntries)

        val items = KhataHistoryGroupingHelper.buildDisplayItems(sortedForDisplay, balances)
        assertEquals(3, items.size)

        // 1. Munna overpaid bill: +180 bill, -250 paid -> single card with -70 net and 1389 -> 1319 transition
        val first = items[0] as KhataHistoryDisplayItem.PairedSupplierPurchaseBill
        assertEquals(munna.id, first.partyId)
        assertEquals(180.0, first.billTotal, 0.001)
        assertEquals(250.0, first.paidAmount, 0.001)
        assertEquals(-70.0, first.netDelta, 0.001)
        assertEquals("CASH", first.paidViaLabel)
        assertEquals(1389.0, first.balanceSnapshot!!.balanceBefore, 0.001)
        assertEquals(1319.0, first.balanceSnapshot!!.balanceAfter, 0.001)

        // 2. Chanachur full cash bill: +410 bill, -410 paid -> single card with 0 net and 0 -> 0 Settled
        val second = items[1] as KhataHistoryDisplayItem.PairedSupplierPurchaseBill
        assertEquals(chanachur.id, second.partyId)
        assertEquals(410.0, second.billTotal, 0.001)
        assertEquals(410.0, second.paidAmount, 0.001)
        assertEquals(0.0, second.netDelta, 0.001)
        assertEquals("CASH", second.paidViaLabel)
        assertEquals(0.0, second.balanceSnapshot!!.balanceBefore, 0.001)
        assertEquals(0.0, second.balanceSnapshot!!.balanceAfter, 0.001)

        // 3. Opening balance remains a SingleEntry
        val third = items[2] as KhataHistoryDisplayItem.SingleEntry
        assertEquals("open_munna", third.entry.id)
    }

    @Test
    fun buildDisplayItems_handlesPartialPaymentSplitNoteAndLeavesUnpairedEntriesSingle() {
        val sup = Supplier(id = "sup_1", name = "Suri Wholesale")
        val partialPurchase = Purchase(
            id = "bill_partial1",
            supplierId = sup.id,
            supplierName = sup.name,
            totalAmount = 1000.0,
            amountPaid = 400.0,
            dueAmount = 600.0,
            paymentMode = "CREDIT",
            paidVia = "SPLIT [Cash ₹150 + UPI ₹250]",
            datetime = 1_700_300_000_000L
        )
        val standalonePay = LedgerEntry(
            id = "sup_pay_1",
            partyType = "SUPPLIER",
            partyId = sup.id,
            partyName = sup.name,
            type = "PAYMENT_MADE",
            amount = 200.0,
            datetime = 1_700_400_000_000L,
            note = "Payment made via UPI",
            referenceId = "SUP_PAY_1"
        )

        val entries = SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(partialPurchase, sup) + standalonePay
        val balances = LedgerCalculator.calculateAllPartyRunningBalances(entries)

        // All entries view -> standalone payment + 1 paired partial bill
        val allItems = KhataHistoryGroupingHelper.buildDisplayItems(
            sortedEntries = LedgerCalculator.sortForDisplayDescending(entries),
            runningBalancesByEntryId = balances
        )
        assertEquals(2, allItems.size)
        assertTrue(allItems[0] is KhataHistoryDisplayItem.SingleEntry)
        val paired = allItems[1] as KhataHistoryDisplayItem.PairedSupplierPurchaseBill
        assertEquals(1000.0, paired.billTotal, 0.001)
        assertEquals(400.0, paired.paidAmount, 0.001)
        assertEquals(600.0, paired.netDelta, 0.001)
        assertEquals("SPLIT [Cash ₹150 + UPI ₹250]", paired.paidViaLabel)
        assertEquals(0.0, paired.balanceSnapshot!!.balanceBefore, 0.001)
        assertEquals(600.0, paired.balanceSnapshot!!.balanceAfter, 0.001)

        // Filtered to Payments only -> should NOT pair, both payments show individually
        val paymentsOnly = entries.filter { KhataUtils.isPaymentEntry(it) }
        val paymentItems = KhataHistoryGroupingHelper.buildDisplayItems(
            sortedEntries = LedgerCalculator.sortForDisplayDescending(paymentsOnly),
            runningBalancesByEntryId = balances
        )
        assertEquals(2, paymentItems.size)
        assertTrue(paymentItems.all { it is KhataHistoryDisplayItem.SingleEntry })
    }
}
