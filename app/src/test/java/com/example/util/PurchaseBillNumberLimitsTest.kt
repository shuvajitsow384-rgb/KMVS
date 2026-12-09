package com.example.util

import com.example.data.model.Product
import com.example.data.model.PurchaseItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PurchaseBillNumberLimitsTest {

    @Test
    fun `sanitizeCostInput allows up to 7 integer digits and 9 decimal digits`() {
        assertEquals("1234567.123456789", PurchaseBillHelper.sanitizeCostInput("1234567.123456789"))
        assertEquals("1.123456789", PurchaseBillHelper.sanitizeCostInput("1.123456789"))
        assertEquals("9999999", PurchaseBillHelper.sanitizeCostInput("9999999"))
        // Clamps extra integer and decimal digits without altering valid prefix
        assertEquals("1234567.123456789", PurchaseBillHelper.sanitizeCostInput("123456789.123456789012"))
    }

    @Test
    fun `sanitizeCostInput allows in-progress typing without crashing or blocking`() {
        assertEquals("", PurchaseBillHelper.sanitizeCostInput(""))
        assertEquals("1.", PurchaseBillHelper.sanitizeCostInput("1."))
        assertEquals(".5", PurchaseBillHelper.sanitizeCostInput(".5"))
        assertEquals(".", PurchaseBillHelper.sanitizeCostInput("."))
        assertEquals("1234567.", PurchaseBillHelper.sanitizeCostInput("1234567."))
        assertEquals("1.52", PurchaseBillHelper.sanitizeCostInput("1.5.2"))

        assertNull(PurchaseBillHelper.parseDecimalOrNull(""))
        assertNull(PurchaseBillHelper.parseDecimalOrNull("."))
        assertEquals(1.0, PurchaseBillHelper.parseDecimalOrZero("1."), 1e-9)
        assertEquals(0.5, PurchaseBillHelper.parseDecimalOrZero(".5"), 1e-9)
    }

    @Test
    fun `sanitizeDecimalInput allows up to 7 integer digits and 2 decimal digits for MRP and selling price`() {
        assertEquals("9999999.99", PurchaseBillHelper.sanitizeDecimalInput("9999999.99"))
        assertEquals("1234567.12", PurchaseBillHelper.sanitizeDecimalInput("12345678.1234"))
        assertEquals("1.", PurchaseBillHelper.sanitizeDecimalInput("1."))
        assertEquals(".5", PurchaseBillHelper.sanitizeDecimalInput(".5"))
    }

    @Test
    fun `sanitizeQuantityInput allows up to 7 digits and decimals only for weight or volume units`() {
        assertEquals("9999999", PurchaseBillHelper.sanitizeQuantityInput("99999998", "pcs"))
        assertEquals("125", PurchaseBillHelper.sanitizeQuantityInput("12.5", "piece"))
        assertEquals("12.5", PurchaseBillHelper.sanitizeQuantityInput("12.5", "kg"))
        assertEquals("1234567.125", PurchaseBillHelper.sanitizeQuantityInput("12345678.1259", "litre"))
        assertEquals("500.25", PurchaseBillHelper.sanitizeQuantityInput("500.25", "gram"))
    }

    @Test
    fun `formatCostNumber and applySelectedProductToDraft preserve up to 9 decimals without trailing zeros`() {
        assertEquals("1.123456789", PurchaseBillHelper.formatCostNumber(1.123456789))
        assertEquals("1234567.123456789", PurchaseBillHelper.formatCostNumber(1234567.123456789))
        assertEquals("27.81", PurchaseBillHelper.formatCostNumber(27.81))
        assertEquals("20", PurchaseBillHelper.formatCostNumber(20.0))
        assertEquals("1.123456789", ProductFormValidator.formatCostCleanNumber(1.123456789))

        val product = Product(
            id = "p1",
            nameEn = "Bulk Sachet",
            unitType = "piece",
            costPrice = 1.123456789,
            mrp = 2.5,
            sellingPrice = 2.0
        )
        val draft = PurchaseBillHelper.applySelectedProductToDraft(SupplierPurchaseBillDraftState(), product)
        assertEquals("1.123456789", draft.itemCostInput)
        assertEquals("2.5", draft.itemMrpInput)
        assertEquals("2", draft.itemSellingPriceInput)
    }

    @Test
    fun `computeLineSubtotal and computeBillTotals use BigDecimal with 2-decimal HALF_UP rounding`() {
        // 1000 * 1.123456789 = 1123.456789 -> rounds HALF_UP to 1123.46
        val lineSub = PurchaseBillHelper.computeLineSubtotal("1000", "1.123456789")
        assertEquals(1123.46, lineSub, 1e-6)

        // 3 * 0.335 = 1.005 -> rounds HALF_UP to 1.01
        val lineSub2 = PurchaseBillHelper.computeLineSubtotal("3", "0.335")
        assertEquals(1.01, lineSub2, 1e-6)

        val lineDraft = PurchaseBillLineDraft(
            purchaseItem = PurchaseItem(
                id = "li1",
                purchaseId = "b1",
                productId = "p1",
                productName = "Bulk Sachet",
                quantity = 1000.0,
                unitCost = 1.123456789,
                subtotal = lineSub
            ),
            unitType = "piece",
            newMrp = 2.5,
            newSellingPrice = 2.0,
            unitCostInput = "1.123456789"
        )
        val totals = PurchaseBillHelper.computeBillTotals(
            lines = listOf(lineDraft),
            deliveryCharges = 50.0,
            prevCreditDue = 100.0,
            paidNowAmount = 500.0
        )
        assertEquals(1123.46, totals.goodsSubtotal, 1e-6)
        assertEquals(1173.46, totals.todayBillTotal, 1e-6)
        assertEquals(1273.46, totals.totalPayableOutstanding, 1e-6)
        assertEquals(773.46, totals.remainingSupplierDue, 1e-6)
    }
}
