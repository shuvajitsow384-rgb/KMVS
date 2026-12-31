package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.ui.components.SupplierDeleteWarningFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupplierKhataHelperTest {

    private val anathSupplier = Supplier(
        id = "sup_anath_1",
        name = "Anath Ghosh",
        phone = "+919732316680",
        balance = 1300.0,
        gstin = "19ABCDE1234F1Z5"
    )

    @Test
    fun filterPurchasesForSupplier_matchesByIdAndCaseInsensitiveNameFallback() {
        val purchases = listOf(
            Purchase(
                id = "p_by_id",
                datetime = 1_000L,
                supplierId = "sup_anath_1",
                supplierName = "Anath Ghosh",
                totalAmount = 2500.0,
                amountPaid = 1200.0,
                dueAmount = 1300.0,
                paymentMode = "CREDIT"
            ),
            Purchase(
                id = "p_legacy_name_only",
                datetime = 2_000L,
                supplierId = "",
                supplierName = "  anath ghosh ",
                totalAmount = 800.0,
                amountPaid = 800.0,
                dueAmount = 0.0,
                paymentMode = "CASH"
            ),
            Purchase(
                id = "p_other_supplier",
                datetime = 3_000L,
                supplierId = "sup_dabur_2",
                supplierName = "Dabur wholesale",
                totalAmount = 5000.0
            )
        )

        val matched = SupplierKhataHelper.filterPurchasesForSupplier(anathSupplier, purchases)
        assertEquals(2, matched.size)
        // Newest first
        assertEquals("p_legacy_name_only", matched[0].id)
        assertEquals("p_by_id", matched[1].id)
    }

    @Test
    fun filterLedgerEntriesAndComputePeriodTotals_separatesCreditsAndPayments() {
        val entries = listOf(
            LedgerEntry(
                id = "e1",
                partyType = "SUPPLIER",
                partyId = "sup_anath_1",
                partyName = "Anath Ghosh",
                type = "PURCHASE_CREDIT",
                amount = 2000.0,
                datetime = 1_000L,
                note = "Bill #101"
            ),
            LedgerEntry(
                id = "e2",
                partyType = "SUPPLIER",
                partyId = "sup_anath_1",
                partyName = "Anath Ghosh",
                type = "PAYMENT_MADE",
                amount = 700.0,
                datetime = 2_000L,
                note = "Paid via Cash"
            ),
            LedgerEntry(
                id = "e_customer_ignored",
                partyType = "CUSTOMER",
                partyId = "sup_anath_1",
                partyName = "Customer Same ID",
                type = "CREDIT_GIVEN",
                amount = 999.0,
                datetime = 3_000L
            )
        )

        val supplierEntries = SupplierKhataHelper.filterLedgerEntriesForSupplier(anathSupplier, entries)
        assertEquals(2, supplierEntries.size)
        assertEquals("e2", supplierEntries[0].id)
        assertEquals("e1", supplierEntries[1].id)

        assertTrue(SupplierKhataHelper.isSupplierDueIncrease(supplierEntries[1]))
        assertFalse(SupplierKhataHelper.isSupplierDueIncrease(supplierEntries[0]))

        val totals = SupplierKhataHelper.computePeriodTotals(supplierEntries)
        assertEquals(2000.0, totals.totalCreditAdded, 0.001)
        assertEquals(700.0, totals.totalPaymentsMade, 0.001)
        assertEquals(2, totals.entryCount)
    }

    @Test
    fun computePurchaseSummary_aggregatesBillsItemsPaidAndDueAccurately() {
        val purchases = listOf(
            Purchase(
                id = "p1",
                supplierId = "sup_anath_1",
                totalAmount = 2000.0,
                amountPaid = 700.0,
                dueAmount = 1300.0,
                paymentMode = "CREDIT"
            ),
            Purchase(
                id = "p2",
                supplierId = "sup_anath_1",
                totalAmount = 500.0,
                amountPaid = 500.0,
                dueAmount = 0.0,
                paymentMode = "CASH"
            )
        )
        val itemsByBill = mapOf(
            "p1" to listOf(
                PurchaseItem(id = "i1", purchaseId = "p1", productName = "Sugar 50kg", quantity = 2.0, unitCost = 1000.0, subtotal = 2000.0)
            ),
            "p2" to listOf(
                PurchaseItem(id = "i2", purchaseId = "p2", productName = "Tea 1kg", quantity = 1.0, unitCost = 300.0, subtotal = 300.0),
                PurchaseItem(id = "i3", purchaseId = "p2", productName = "Biscuit Box", quantity = 1.0, unitCost = 200.0, subtotal = 200.0)
            )
        )

        val summary = SupplierKhataHelper.computePurchaseSummary(purchases, itemsByBill)
        assertEquals(2, summary.billCount)
        assertEquals(3, summary.totalItemsCount)
        assertEquals(2500.0, summary.totalPurchasedAmount, 0.001)
        assertEquals(1200.0, summary.totalPaidOnBills, 0.001)
        assertEquals(1300.0, summary.totalDueOnBills, 0.001)
    }

    @Test
    fun buildShareStatementText_formatsSupplierStatementWithBalanceAndRecentEntries() {
        val entries = listOf(
            LedgerEntry(
                id = "e2",
                partyType = "SUPPLIER",
                partyId = "sup_anath_1",
                partyName = "Anath Ghosh",
                type = "PAYMENT_MADE",
                amount = 700.0,
                datetime = 1_764_500_000_000L,
                note = "Cash Payment"
            ),
            LedgerEntry(
                id = "e1",
                partyType = "SUPPLIER",
                partyId = "sup_anath_1",
                partyName = "Anath Ghosh",
                type = "PURCHASE_CREDIT",
                amount = 2000.0,
                datetime = 1_764_400_000_000L,
                note = "Bill #101"
            )
        )
        val purchases = listOf(
            Purchase(id = "p1", supplierId = "sup_anath_1", totalAmount = 2000.0)
        )

        val enStatement = SupplierKhataHelper.buildShareStatementText(
            supplier = anathSupplier,
            liveBalance = 1300.0,
            supplierEntries = entries,
            supplierPurchases = purchases,
            isBn = false
        )
        assertTrue(enStatement.contains("Anath Ghosh"))
        assertTrue(enStatement.contains("+919732316680"))
        assertTrue(enStatement.contains("1300.00 (Due)"))
        assertTrue(enStatement.contains("Purchase Bills: 1"))
        assertTrue(enStatement.contains("Cash Payment"))
    }

    @Test
    fun deleteSupplierWarningFormatter_omitsWarningsAndCountdownWhenZeroBalanceAndNoBills() {
        val settled = Supplier(
            id = "sup_clean",
            name = "Clean Supplier",
            phone = "9876543210",
            balance = 0.0
        )
        val copy = SupplierDeleteWarningFormatter.buildCopy(
            supplier = settled,
            billsCount = 0,
            paymentHistoryCount = 0
        )
        assertEquals("Delete supplier? / সরবরাহকারী মুছবেন?", copy.title)
        assertEquals(
            "Clean Supplier (Ph: 9876543210) will be permanently deleted. This cannot be undone.",
            copy.baseMessageEn
        )
        assertNull(copy.balanceWarningEn)
        assertNull(copy.billsWarningEn)
        assertFalse(copy.requiresCountdown)
    }

    @Test
    fun deleteSupplierWarningFormatter_addsWarningsAnd3sProtectionForBalanceAndBills() {
        val copy = SupplierDeleteWarningFormatter.buildCopy(
            supplier = anathSupplier,
            billsCount = 3,
            paymentHistoryCount = 2
        )
        assertEquals(
            "⚠ This supplier still has ₹1300 payable balance. Deleting will lose this due record.",
            copy.balanceWarningEn
        )
        assertEquals(
            "⚠ 3 purchase bills and their payment history are linked to this supplier.",
            copy.billsWarningEn
        )
        assertTrue(copy.requiresCountdown)

        val billsOnly = anathSupplier.copy(balance = 0.0)
        val billsOnlyCopy = SupplierDeleteWarningFormatter.buildCopy(
            supplier = billsOnly,
            billsCount = 2,
            paymentHistoryCount = 0
        )
        assertNull(billsOnlyCopy.balanceWarningEn)
        assertEquals(
            "⚠ 2 purchase bills and their payment history are linked to this supplier.",
            billsOnlyCopy.billsWarningEn
        )
        assertTrue(billsOnlyCopy.requiresCountdown)
    }

    @Test
    fun formatUnitCost_formatsUpTo9DecimalsWithoutTrailingZerosOrScientificNotation() {
        assertEquals("0", SupplierKhataHelper.formatUnitCost(0.0))
        assertEquals("0", SupplierKhataHelper.formatUnitCost(-5.0))
        assertEquals("0", SupplierKhataHelper.formatUnitCost(Double.NaN))
        assertEquals("12", SupplierKhataHelper.formatUnitCost(12.0))
        assertEquals("12.5", SupplierKhataHelper.formatUnitCost(12.50))
        assertEquals("14.123456789", SupplierKhataHelper.formatUnitCost(14.123456789))
        assertEquals("0.000000001", SupplierKhataHelper.formatUnitCost(0.000000001))
    }

    @Test
    fun formatUnitCostDisplay_alwaysUsesTwoDecimalsForDisplayOnlyWithoutChangingTotals() {
        assertEquals("0.00", SupplierKhataHelper.formatUnitCostDisplay(0.0))
        assertEquals("0.00", SupplierKhataHelper.formatUnitCostDisplay(-5.0))
        assertEquals("0.00", SupplierKhataHelper.formatUnitCostDisplay(Double.NaN))
        assertEquals("4.17", SupplierKhataHelper.formatUnitCostDisplay(4.166666666))
        assertEquals("12.00", SupplierKhataHelper.formatUnitCostDisplay(12.0))
        assertEquals("12.50", SupplierKhataHelper.formatUnitCostDisplay(12.5))
        // Stored unitCost & subtotal computation remain exact
        assertEquals(50.0, PurchaseBillHelper.computeLineSubtotal(12.0, 4.166666666), 0.0001)
    }

    @Test
    fun formatPurchaseQuantity_removesPointZeroForWholeNumbersAndFormatsUnits() {
        assertEquals("12 pcs", SupplierKhataHelper.formatPurchaseQuantity(12.0, "pcs"))
        assertEquals("2.5 kg", SupplierKhataHelper.formatPurchaseQuantity(2.5, "kg"))
        assertEquals("500 g", SupplierKhataHelper.formatPurchaseQuantity(0.5, "kg"))
        assertEquals("3", SupplierKhataHelper.formatPurchaseQuantity(3.0, ""))
        assertEquals("1.25", SupplierKhataHelper.formatPurchaseQuantity(1.25, ""))
    }

    @Test
    fun findLinkedPurchaseForEntry_linksCreditAndPurchasePaymentRowsAndSkipsStandaloneAndOpening() {
        val bill = Purchase(
            id = "pur_1733000_a96f72",
            datetime = 10_000L,
            supplierId = "sup_anath_1",
            supplierName = "Anath Ghosh",
            totalAmount = 1500.0,
            amountPaid = 500.0,
            paidVia = "CASH",
            dueAmount = 1000.0,
            paymentMode = "CREDIT"
        )
        val creditRow = LedgerEntry(
            id = "l_credit",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "PURCHASE_CREDIT",
            amount = 1500.0,
            datetime = 10_000L,
            referenceId = "pur_1733000_a96f72",
            note = "Purchase Invoice #a96f72, Bill Total"
        )
        val billPaymentRow = LedgerEntry(
            id = "l_bill_pay",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "PAYMENT_MADE",
            amount = 500.0,
            datetime = 10_000L,
            referenceId = "pur_1733000_a96f72",
            note = "Purchase Invoice #a96f72, Paid via CASH"
        )
        val legacyNoteOnlyRow = LedgerEntry(
            id = "l_legacy",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "PURCHASE_CREDIT",
            amount = 1500.0,
            datetime = 10_000L,
            referenceId = "",
            note = "Purchase Invoice #a96f72, Bill Total"
        )
        val standalonePayRow = LedgerEntry(
            id = "l_standalone",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "PAYMENT_MADE",
            amount = 1000.0,
            datetime = 20_000L,
            referenceId = "SUP_PAY_20000",
            note = "Paid for #a96f72 via UPI"
        )
        val openingRow = LedgerEntry(
            id = "l_opening",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "OPENING_BALANCE",
            amount = 500.0,
            datetime = 1_000L,
            referenceId = "",
            note = "Opening Balance"
        )
        val missingBillRow = LedgerEntry(
            id = "l_missing",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "PURCHASE_CREDIT",
            amount = 300.0,
            datetime = 30_000L,
            referenceId = "pur_deleted_999",
            note = "Purchase Invoice #999999"
        )

        val purchases = listOf(bill)
        assertEquals(bill.id, SupplierKhataHelper.findLinkedPurchaseForEntry(creditRow, purchases)?.id)
        assertEquals(bill.id, SupplierKhataHelper.findLinkedPurchaseForEntry(billPaymentRow, purchases)?.id)
        assertEquals(bill.id, SupplierKhataHelper.findLinkedPurchaseForEntry(legacyNoteOnlyRow, purchases)?.id)
        assertNull(SupplierKhataHelper.findLinkedPurchaseForEntry(standalonePayRow, purchases))
        assertNull(SupplierKhataHelper.findLinkedPurchaseForEntry(openingRow, purchases))
        assertNull(SupplierKhataHelper.findLinkedPurchaseForEntry(missingBillRow, purchases))
    }

    @Test
    fun computePurchaseBillBreakdown_derivesExtraChargesAndDiscountAccurately() {
        val freightBill = Purchase(
            id = "pur_a96f72",
            datetime = 10_000L,
            supplierId = "sup_anath_1",
            supplierName = "",
            totalAmount = 1150.0,
            amountPaid = 400.0,
            paidVia = "UPI",
            dueAmount = 750.0,
            paymentMode = "CREDIT"
        )
        val items = listOf(
            PurchaseItem(
                id = "i1",
                purchaseId = "pur_a96f72",
                productName = "Atta 10kg",
                quantity = 2.0,
                unitCost = 500.0,
                subtotal = 1000.0
            )
        )

        val freightBreakdown = SupplierKhataHelper.computePurchaseBillBreakdown(
            purchase = freightBill,
            items = items,
            fallbackSupplierName = "Anath Ghosh"
        )
        assertEquals("Bill #A96F72", freightBreakdown.billNumber)
        assertEquals("Anath Ghosh", freightBreakdown.supplierName)
        assertEquals(1000.0, freightBreakdown.goodsSubtotal, 0.001)
        assertEquals(150.0, freightBreakdown.extraCharges, 0.001)
        assertEquals(0.0, freightBreakdown.discount, 0.001)
        assertEquals(1150.0, freightBreakdown.billTotal, 0.001)
        assertEquals(400.0, freightBreakdown.paidNow, 0.001)
        assertEquals("UPI", freightBreakdown.paidMode)
        assertEquals(750.0, freightBreakdown.dueAdded, 0.001)

        val discountedBill = freightBill.copy(totalAmount = 920.0, amountPaid = 920.0, dueAmount = 0.0, paidVia = "")
        val discountBreakdown = SupplierKhataHelper.computePurchaseBillBreakdown(
            purchase = discountedBill,
            items = items,
            fallbackSupplierName = "Anath Ghosh",
            entryNote = "Purchase Invoice #a96f72, Paid via CASH"
        )
        assertEquals(0.0, discountBreakdown.extraCharges, 0.001)
        assertEquals(80.0, discountBreakdown.discount, 0.001)
        assertEquals("CASH", discountBreakdown.paidMode)
        assertEquals(0.0, discountBreakdown.dueAdded, 0.001)
    }

    @Test
    fun resolveClearedBillsByPaymentEntryId_matchesExplicitRefAndFifoAcrossEarlierUnpaidBills() {
        val bill1 = Purchase(
            id = "pur_111111",
            datetime = 1_000L,
            supplierId = "sup_anath_1",
            totalAmount = 1000.0,
            amountPaid = 200.0,
            dueAmount = 800.0,
            paymentMode = "CREDIT"
        )
        val bill2 = Purchase(
            id = "pur_222222",
            datetime = 2_000L,
            supplierId = "sup_anath_1",
            totalAmount = 600.0,
            amountPaid = 0.0,
            dueAmount = 600.0,
            paymentMode = "CREDIT"
        )
        val bill1InitPay = LedgerEntry(
            id = "e_b1_init",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "PAYMENT_MADE",
            amount = 200.0,
            datetime = 1_000L,
            referenceId = "pur_111111",
            note = "Purchase Invoice #111111, Paid via CASH"
        )
        val standalonePay1 = LedgerEntry(
            id = "e_pay_dues_1",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "PAYMENT_MADE",
            amount = 1000.0,
            datetime = 5_000L,
            referenceId = "SUP_PAY_5000",
            note = "Payment made via UPI"
        )
        val standalonePay2 = LedgerEntry(
            id = "e_pay_dues_2",
            partyType = "SUPPLIER",
            partyId = "sup_anath_1",
            type = "PAYMENT_MADE",
            amount = 400.0,
            datetime = 6_000L,
            referenceId = "SUP_PAY_6000",
            note = "Final settlement #222222 (Bank Transfer)"
        )

        val clearedMap = SupplierKhataHelper.resolveClearedBillsByPaymentEntryId(
            supplierPurchases = listOf(bill1, bill2),
            supplierEntries = listOf(bill1InitPay, standalonePay1, standalonePay2)
        )

        // Purchase-time payment row should not appear as a standalone payment clearing bills
        assertNull(clearedMap["e_b1_init"])

        // Standalone payment 1 (1000) clears Bill #111111 (800, full) + Bill #222222 (200, partial)
        val firstCleared = clearedMap["e_pay_dues_1"].orEmpty()
        assertEquals(2, firstCleared.size)
        assertEquals("Bill #111111", firstCleared[0].billNumber)
        assertEquals(800.0, firstCleared[0].appliedAmount, 0.001)
        assertTrue(firstCleared[0].isFullyCleared)
        assertEquals("Bill #222222", firstCleared[1].billNumber)
        assertEquals(200.0, firstCleared[1].appliedAmount, 0.001)
        assertFalse(firstCleared[1].isFullyCleared)

        // Standalone payment 2 (400) clears remaining 400 of Bill #222222
        val secondCleared = clearedMap["e_pay_dues_2"].orEmpty()
        assertEquals(1, secondCleared.size)
        assertEquals("Bill #222222", secondCleared[0].billNumber)
        assertEquals(400.0, secondCleared[0].appliedAmount, 0.001)
        assertTrue(secondCleared[0].isFullyCleared)

        val details = SupplierKhataHelper.buildStandalonePaymentDetails(standalonePay2, secondCleared)
        assertEquals("Bank Transfer", details.paymentMode)
    }

    @Test
    fun computeLiveSupplierBalance_matchesDetailAndListAndHandlesAdvanceAndDueAdded() {
        val suri = Supplier(
            id = "sup_suri_egg",
            name = "Suri egg wholesale",
            phone = "9876543210",
            balance = -10.0 // stale stored balance before live recalculation
        )
        val advanceOnly = Supplier(
            id = "sup_adv",
            name = "Advance Supplier",
            balance = 50.0 // stale stored balance
        )
        val noEntries = Supplier(
            id = "sup_empty",
            name = "No Ledger Supplier",
            balance = 125.5
        )
        val entries = listOf(
            LedgerEntry(
                id = "e_pay_10",
                partyType = "SUPPLIER",
                partyId = suri.id,
                partyName = suri.name,
                type = "PAYMENT_MADE",
                amount = 10.0,
                datetime = 1_000L,
                note = "Payment made via CASH"
            ),
            LedgerEntry(
                id = "e_due_10",
                partyType = "SUPPLIER",
                partyId = suri.id,
                partyName = suri.name,
                type = "CREDIT_TAKEN",
                amount = 10.0,
                datetime = 2_000L,
                note = "Supplier Due Added"
            ),
            LedgerEntry(
                id = "e_deleted_ignored",
                partyType = "SUPPLIER",
                partyId = suri.id,
                partyName = suri.name,
                type = "CREDIT_TAKEN",
                amount = 500.0,
                datetime = 3_000L,
                isDeleted = true
            ),
            LedgerEntry(
                id = "e_adv_pay",
                partyType = "SUPPLIER",
                partyId = advanceOnly.id,
                partyName = advanceOnly.name,
                type = "PAYMENT_MADE",
                amount = 10.0,
                datetime = 1_500L
            ),
            // Legacy entry with blank partyId matched by name
            LedgerEntry(
                id = "e_legacy_name",
                partyType = "SUPPLIER",
                partyId = "",
                partyName = "  suri egg wholesale ",
                type = "CREDIT_TAKEN",
                amount = 20.0,
                datetime = 4_000L
            )
        )

        // With legacy entry removed, Suri egg wholesale settles to exact 0.00
        val entriesWithoutLegacy = entries.filterNot { it.id == "e_legacy_name" }
        assertEquals(0.0, SupplierKhataHelper.computeLiveSupplierBalance(suri, entriesWithoutLegacy), 0.0)
        val batchSettled = SupplierKhataHelper.computeLiveSupplierBalances(
            listOf(suri, advanceOnly, noEntries),
            entriesWithoutLegacy
        )
        assertEquals(0.0, batchSettled[suri.id]!!, 0.0)
        assertEquals(-10.0, batchSettled[advanceOnly.id]!!, 0.0)
        assertEquals(125.5, batchSettled[noEntries.id]!!, 0.0)

        // With legacy blank-partyId entry included, single and batch functions still match exactly
        val expectedWithLegacy = 20.0
        assertEquals(expectedWithLegacy, SupplierKhataHelper.computeLiveSupplierBalance(suri, entries), 0.0)
        val batchWithLegacy = SupplierKhataHelper.computeLiveSupplierBalances(listOf(suri), entries)
        assertEquals(expectedWithLegacy, batchWithLegacy[suri.id]!!, 0.0)

        // Display formatting never shows "₹-X"
        assertEquals("Advance ₹10.00", SupplierKhataHelper.formatSupplierBalanceDisplay(-10.0))
        assertEquals("₹0.00", SupplierKhataHelper.formatSupplierBalanceDisplay(0.0))
        assertEquals("₹0.00", SupplierKhataHelper.formatSupplierBalanceDisplay(-0.001))
        assertEquals("₹250.00", SupplierKhataHelper.formatSupplierBalanceDisplay(250.0))
    }
}
