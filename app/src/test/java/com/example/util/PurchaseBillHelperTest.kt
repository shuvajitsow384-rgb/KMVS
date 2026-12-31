package com.example.util

import com.example.data.model.Product
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PurchaseBillHelperTest {

    @Test
    fun sanitizeDecimalInput_allowsUpTo7IntegerDigitsAnd2Decimals() {
        assertEquals("1234567.89", PurchaseBillHelper.sanitizeDecimalInput("1234567.89"))
        assertEquals("9999999.99", PurchaseBillHelper.sanitizeDecimalInput("9999999.99"))
        assertEquals("9999999", PurchaseBillHelper.sanitizeDecimalInput("9999999"))
        assertEquals("1234567", PurchaseBillHelper.sanitizeDecimalInput("12345678"))
        assertEquals("1234567.89", PurchaseBillHelper.sanitizeDecimalInput("12345678.999"))
        assertEquals("12345.67", PurchaseBillHelper.sanitizeDecimalInput("12,345.678"))
    }

    @Test
    fun sanitizeDecimalInput_preservesInProgressTypingWithoutCrashing() {
        assertEquals("12.", PurchaseBillHelper.sanitizeDecimalInput("12."))
        assertEquals(".", PurchaseBillHelper.sanitizeDecimalInput("."))
        assertEquals("", PurchaseBillHelper.sanitizeDecimalInput(""))
        assertEquals(12.0, PurchaseBillHelper.parseDecimalOrNull("12.")!!, 0.0001)
        assertNull(PurchaseBillHelper.parseDecimalOrNull("."))
        assertNull(PurchaseBillHelper.parseDecimalOrNull(""))
        assertEquals(0.0, PurchaseBillHelper.parseDecimalOrZero("."), 0.0001)
    }

    @Test
    fun sanitizeQuantityInput_enforcesUnitAwareDecimalsAnd7IntegerDigits() {
        // Decimal-allowed units (kg, g, litre, ml)
        assertEquals("1234567.895", PurchaseBillHelper.sanitizeQuantityInput("1234567.8959", "kg"))
        assertEquals("250.5", PurchaseBillHelper.sanitizeQuantityInput("250.5", "litre"))
        assertEquals("100.25", PurchaseBillHelper.sanitizeQuantityInput("100.25", "ml"))

        // Whole-number units (piece, packet, bottle, box)
        assertEquals("1234567", PurchaseBillHelper.sanitizeQuantityInput("12345678", "piece"))
        assertEquals("125", PurchaseBillHelper.sanitizeQuantityInput("12.5", "piece"))
        assertEquals("12", PurchaseBillHelper.sanitizeQuantityInput("12.", "packet"))
        assertEquals("48", PurchaseBillHelper.sanitizeQuantityInput("48.75", "bottle"))
        assertEquals("10", PurchaseBillHelper.sanitizeQuantityInput("10.5", "box"))
    }

    @Test
    fun computeLineSubtotalAndTotals_accurateForLargeAmounts() {
        val subtotal = PurchaseBillHelper.computeLineSubtotal(5.0, 1234567.89)
        assertEquals(6172839.45, subtotal, 0.001)

        val line = PurchaseBillLineDraft(
            purchaseItem = PurchaseItem(
                id = "li_1",
                purchaseId = "",
                productId = "p1",
                productName = "Gold Bar",
                quantity = 5.0,
                unitCost = 1234567.89,
                subtotal = subtotal
            ),
            unitType = "piece",
            newMrp = 1500000.0,
            newSellingPrice = 1400000.0
        )

        val totals = PurchaseBillHelper.computeBillTotals(
            lines = listOf(line),
            deliveryCharges = 12345.67,
            prevCreditDue = 500000.00,
            paidNowAmount = 1000000.00
        )

        assertEquals(6172839.45, totals.goodsSubtotal, 0.001)
        assertEquals(12345.67, totals.deliveryCharges, 0.001)
        assertEquals(6185185.12, totals.todayBillTotal, 0.001)
        assertEquals(500000.00, totals.prevCreditDue, 0.001)
        assertEquals(6685185.12, totals.totalPayableOutstanding, 0.001)
        assertEquals(5685185.12, totals.remainingSupplierDue, 0.001)
        assertEquals(5185185.12, totals.billDueAmount, 0.001)
    }

    @Test
    fun formatInputNumber_formatsLargePricesWithoutScientificNotation() {
        assertEquals("1234567.89", PurchaseBillHelper.formatInputNumber(1234567.89))
        assertEquals("9999999", PurchaseBillHelper.formatInputNumber(9999999.0))
        assertEquals("1234567.89", PurchaseBillHelper.formatCurrency(1234567.89))
    }

    @Test
    fun applyCreatedProductToDraft_preservesEntireBillAndAutoSelectsNewProduct() {
        val supplier = Supplier(id = "sup_1", name = "Mahajan Traders", phone = "9876543210", balance = 400.0)
        val existingLine = PurchaseBillLineDraft(
            purchaseItem = PurchaseItem(
                id = "line_1",
                purchaseId = "",
                productId = "prod_old",
                productName = "Existing Item",
                quantity = 2.0,
                unitCost = 150.0,
                subtotal = 300.0
            ),
            unitType = "piece",
            newMrp = 200.0,
            newSellingPrice = 180.0
        )

        val draftWithBillData = SupplierPurchaseBillDraftState(
            isActive = true,
            selectedSupplierId = supplier.id,
            selectedSupplierFallback = supplier,
            billLines = listOf(existingLine),
            deliveryChargesInput = "50.00",
            paidNowInput = "200.00",
            invoiceNoInput = "INV-998",
            billPhotos = listOf("photo_uri_1"),
            billDateMillis = 1_700_000_000_000L,
            pendingNewProductDraft = Product(nameEn = "New Tea Pack")
        )

        val createdProduct = Product(
            id = "prod_new_1",
            nameEn = "New Tea Pack",
            unitType = "packet",
            costPrice = 120.50,
            mrp = 150.0,
            sellingPrice = 140.0
        )

        val updated = PurchaseBillHelper.applyCreatedProductToDraft(draftWithBillData, createdProduct)

        // Existing bill state is completely preserved
        assertEquals("sup_1", updated.selectedSupplierId)
        assertEquals(1, updated.billLines.size)
        assertEquals("Existing Item", updated.billLines[0].purchaseItem.productName)
        assertEquals("50.00", updated.deliveryChargesInput)
        assertEquals("200.00", updated.paidNowInput)
        assertEquals("INV-998", updated.invoiceNoInput)
        assertEquals(listOf("photo_uri_1"), updated.billPhotos)
        assertEquals(1_700_000_000_000L, updated.billDateMillis)

        // Newly created product is auto-selected and ready for Qty/Cost entry
        assertNull(updated.pendingNewProductDraft)
        assertEquals("prod_new_1", updated.selectedProductId)
        assertEquals("New Tea Pack", updated.productSearchQuery)
        assertFalse(updated.isSearchOpen)
        assertEquals("1", updated.itemQtyInput)
        assertEquals("120.5", updated.itemCostInput)
        assertEquals("150", updated.itemMrpInput)
        assertEquals("140", updated.itemSellingPriceInput)
    }

    @Test
    fun hasUnsavedChanges_detectsEmptyVsDirtyDraft() {
        val clean = SupplierPurchaseBillDraftState(
            isActive = true,
            selectedSupplierId = "sup_1"
        )
        assertFalse(clean.hasUnsavedChanges())

        assertTrue(clean.copy(itemCostInput = "120").hasUnsavedChanges())
        assertTrue(clean.copy(deliveryChargesInput = "25").hasUnsavedChanges())
        assertTrue(clean.copy(invoiceNoInput = "BILL-1").hasUnsavedChanges())
        assertTrue(clean.copy(productSearchQuery = "Rice").hasUnsavedChanges())
        assertTrue(
            clean.copy(
                billLines = listOf(
                    PurchaseBillLineDraft(
                        purchaseItem = PurchaseItem(id = "1", purchaseId = "", productId = "p1", productName = "Sugar"),
                        unitType = "kg",
                        newMrp = 50.0,
                        newSellingPrice = 48.0
                    )
                )
            ).hasUnsavedChanges()
        )
    }

    @Test
    fun buildEditDraftState_hydratesLinesDeliverySplitPaymentAndBaselineDue() {
        val purchaseId = "bill_edit_1"
        val purchase = com.example.data.model.Purchase(
            id = purchaseId,
            datetime = 1_765_000_000_000L,
            supplierId = "sup_1",
            supplierName = "Munna",
            totalAmount = 550.0, // 500 goods + 50 delivery
            amountPaid = 300.0,
            paidVia = "SPLIT [Cash ₹120 + UPI ₹180]",
            dueAmount = 250.0,
            paymentMode = "CREDIT",
            notes = "INV-44"
        )
        val items = listOf(
            PurchaseItem(
                id = "pi_1",
                purchaseId = purchaseId,
                productId = "p1",
                productName = "Mussoorie Dal",
                quantity = 5.0,
                unitCost = 100.0,
                subtotal = 500.0,
                batchNumber = "B1",
                expiryDate = "12/2027"
            )
        )
        val products = listOf(
            Product(
                id = "p1",
                nameEn = "Mussoorie Dal",
                unitType = "kg",
                costPrice = 95.0,
                mrp = 130.0,
                sellingPrice = 120.0
            )
        )
        val suppliers = listOf(
            Supplier(id = "sup_1", name = "Munna", balance = 750.0)
        )
        val batches = listOf(
            com.example.data.model.ProductBatch(
                id = "batch_${purchaseId}_pi_1",
                productId = "p1",
                batchNumber = "B1",
                mfgDate = "11/2026",
                expiryDate = "12/2027",
                sellingPrice = 122.0
            )
        )

        val draft = PurchaseBillHelper.buildEditDraftState(
            purchase = purchase,
            items = items,
            products = products,
            suppliers = suppliers,
            batches = batches
        )

        assertTrue(draft.isActive)
        assertTrue(draft.isEditMode)
        assertEquals(purchaseId, draft.billId)
        assertEquals("sup_1", draft.selectedSupplierId)
        assertEquals("sup_1", draft.editingOriginalSupplierId)
        assertEquals(250.0, draft.editingOriginalBillNetDue, 0.001)
        assertEquals("50", draft.deliveryChargesInput)
        assertEquals("300", draft.paidNowInput)
        assertEquals(SupplierPaymentModeHelper.MODE_SPLIT, draft.paidVia)
        assertEquals("120", draft.splitCashInput)
        assertEquals("INV-44", draft.invoiceNoInput)
        assertEquals(1_765_000_000_000L, draft.billDateMillis)
        assertEquals(1, draft.billLines.size)
        assertEquals("pi_1", draft.billLines[0].purchaseItem.id)
        assertEquals("11/2026", draft.billLines[0].mfgDate)
        assertEquals(122.0, draft.billLines[0].newSellingPrice, 0.001)
        assertEquals("100", draft.billLines[0].unitCostInput)
    }

    @Test
    fun buildEditDraftState_preservesSavedCashPocketAndAddBackFromLedger() {
        val purchaseId = "bill_cash_1"
        val purchase = com.example.data.model.Purchase(
            id = purchaseId,
            datetime = 1_765_000_000_000L,
            supplierId = "sup_1",
            supplierName = "Munna",
            totalAmount = 1000.0,
            amountPaid = 800.0,
            paidVia = "SPLIT (Cash ₹300 + UPI ₹500)",
            dueAmount = 200.0,
            paymentMode = "CREDIT",
            cashPocket = "RESERVE"
        )
        val cashRows = listOf(
            com.example.data.model.CashLedgerEntry(
                id = "purch_pay_${purchaseId}_reserve",
                pocket = "RESERVE",
                direction = "OUT",
                amount = 300.0,
                type = "SUPPLIER_PAYMENT",
                shiftId = "shift_1",
                sourceRef = purchaseId
            ),
            com.example.data.model.CashLedgerEntry(
                id = "purch_pay_${purchaseId}_bank",
                pocket = "BANK",
                direction = "OUT",
                amount = 500.0,
                type = "SUPPLIER_PAYMENT",
                shiftId = "shift_1",
                sourceRef = purchaseId
            )
        )
        val draft = PurchaseBillHelper.buildEditDraftState(
            purchase = purchase,
            items = emptyList(),
            products = emptyList(),
            suppliers = listOf(Supplier(id = "sup_1", name = "Munna", balance = 200.0)),
            cashLedgerEntries = cashRows,
            activeShiftId = "shift_1"
        )
        assertEquals("RESERVE", draft.editingOriginalCashPocket)
        assertEquals("RESERVE", draft.editingOriginalCashPocketFromLedger)
        assertEquals(0.0, draft.editingOriginalDrawerAddBack, 0.001)
        assertEquals(300.0, draft.editingOriginalReserveAddBack, 0.001)
    }
}
