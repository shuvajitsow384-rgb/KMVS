package com.example.util

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptFormattingTest {

    private fun sampleItem(
        nameEn: String = "Sugar",
        nameBn: String = "চিনি",
        qty: Double = 500.0,
        unit: String = "g",
        rate: Double = 0.05,
        subtotal: Double = 25.0
    ) = SaleItem(
        id = "item-1",
        saleId = "sale-abc-181789",
        productId = "prod-1",
        productNameEn = nameEn,
        productNameBn = nameBn,
        unitType = unit,
        quantity = qty,
        unitPrice = rate,
        costPrice = 0.04,
        subtotal = subtotal,
        totalCost = 20.0
    )

    private fun sampleSale(
        id: String = "550e8400-e29b-41d4-a716-446655ab12cd",
        totalAmount: Double = 100.40,
        discount: Double = 10.0,
        finalAmount: Double = 90.0,
        paymentMode: String = "CASH",
        customerName: String = "Ramesh Das",
        receivedAmount: Double = 100.0,
        dueAmount: Double = 0.0
    ) = Sale(
        id = id,
        datetime = 1_760_000_000_000L,
        totalAmount = totalAmount,
        discount = discount,
        finalAmount = finalAmount,
        paymentMode = paymentMode,
        customerId = "cust-1",
        customerName = customerName,
        receivedAmount = receivedAmount,
        dueAmount = dueAmount
    )

    @Test
    fun billNumberUsesHashAndUppercaseLastSixChars() {
        assertEquals("#AB12CD", BengaliReceiptTranslator.formatBillNumber("550e8400-e29b-41d4-a716-446655ab12cd"))
        assertEquals("#181789", BengaliReceiptTranslator.formatBillNumber("sale-181789"))
    }

    @Test
    fun emptyBillReturnsBlankReceiptText() {
        val sale = sampleSale()
        val text = BengaliReceiptTranslator.buildFormattedReceiptText(
            sale = sale,
            items = emptyList(),
            isBengali = false,
            storeProfile = ReceiptStoreProfile("My Shop", "Main Road", "9999999999")
        )
        assertEquals("", text)
    }

    @Test
    fun emptyStoreProfilePrintsOnlyStoreName() {
        val linesEn = BengaliReceiptTranslator.resolveHeaderLines(ReceiptStoreProfile(), isBengali = false)
        assertEquals(listOf(BengaliReceiptTranslator.STORE_NAME_EN), linesEn)

        val linesBn = BengaliReceiptTranslator.resolveHeaderLines(ReceiptStoreProfile(), isBengali = true)
        assertEquals(listOf(BengaliReceiptTranslator.STORE_NAME_BN), linesBn)
    }

    @Test
    fun storeProfileSkipsEmptyAddressOrPhoneLines() {
        val onlyPhone = BengaliReceiptTranslator.resolveHeaderLines(
            ReceiptStoreProfile(storeName = "Kali Mata Store", address = "   ", phone = "9830011223"),
            isBengali = false
        )
        assertEquals(listOf("Kali Mata Store", "Ph: 9830011223"), onlyPhone)

        val onlyAddress = BengaliReceiptTranslator.resolveHeaderLines(
            ReceiptStoreProfile(storeName = "Kali Mata Store", address = "College Street", phone = ""),
            isBengali = false
        )
        assertEquals(listOf("Kali Mata Store", "College Street"), onlyAddress)
    }

    @Test
    fun receiptTextMatchesExactGstFreeLayoutAndOrder() {
        val sale = sampleSale(
            id = "order-9988-ab12cd",
            totalAmount = 100.40,
            discount = 10.0,
            finalAmount = 90.0,
            paymentMode = "CASH",
            customerName = "Ramesh Das",
            receivedAmount = 100.0,
            dueAmount = 0.0
        )
        val items = listOf(
            sampleItem(nameEn = "Mustard Oil", qty = 2.0, unit = "bottle", rate = 50.20, subtotal = 100.40)
        )
        val profile = ReceiptStoreProfile(
            storeName = "Kali Mata Variety Store",
            address = "Barasat Market",
            phone = "9000012345"
        )

        val text = BengaliReceiptTranslator.buildFormattedReceiptText(
            sale = sale,
            items = items,
            isBengali = false,
            storeProfile = profile
        )

        assertFalse("Receipt must not include GST", text.contains("GST", ignoreCase = true))
        assertFalse("Receipt must not include Tax", text.contains("Tax", ignoreCase = true))
        assertTrue(text.contains("#AB12CD"))
        assertTrue(text.contains("Barasat Market"))
        assertTrue(text.contains("Ph: 9000012345"))
        assertTrue(text.contains("Ramesh Das"))
        assertTrue(text.contains("2 bottle"))
        assertTrue(text.contains("₹50.20"))
        assertTrue(text.contains("₹100.40"))

        val orderedMarkers = listOf(
            "*Kali Mata Variety Store*",
            "Barasat Market",
            "Ph: 9000012345",
            "Bill No: #AB12CD",
            "Date & Time:",
            "Customer: Ramesh Das",
            "Mustard Oil",
            "Subtotal: ₹100.40",
            "Discount: -₹10.00",
            "Round off: -₹0.40",
            "*Net Total: ₹90.00*",
            "Received: ₹100.00",
            "Change: ₹10.00",
            "Payment Mode: CASH",
            "Thank you for shopping with us!"
        )
        var lastIndex = -1
        for (marker in orderedMarkers) {
            val idx = text.indexOf(marker)
            assertTrue("Missing marker '$marker' in:\n$text", idx >= 0)
            assertTrue("Marker '$marker' appeared out of order in:\n$text", idx > lastIndex)
            lastIndex = idx
        }
    }

    @Test
    fun creditSaleShowsDueInsteadOfChangeAndPreservesUppercaseBillNumberInBengali() {
        val sale = sampleSale(
            id = "sale-xyz-181789",
            totalAmount = 250.0,
            discount = 0.0,
            finalAmount = 250.0,
            paymentMode = "CREDIT",
            customerName = "Suman",
            receivedAmount = 0.0,
            dueAmount = 250.0
        )
        val text = BengaliReceiptTranslator.buildFormattedReceiptText(
            sale = sale,
            items = listOf(sampleItem(qty = 1.0, unit = "kg", rate = 250.0, subtotal = 250.0)),
            isBengali = true,
            storeProfile = ReceiptStoreProfile()
        )
        assertTrue("Bengali receipt must preserve exact #181789 bill number", text.contains("#181789"))
        assertTrue(text.contains(BengaliReceiptTranslator.dueAmountLabel(true)))
        assertFalse(text.contains(BengaliReceiptTranslator.changeLabel(true)))
    }
}
