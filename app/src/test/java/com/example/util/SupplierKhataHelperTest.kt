package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
