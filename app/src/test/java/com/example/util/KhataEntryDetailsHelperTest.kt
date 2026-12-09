package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeOption
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataEntryDetailsHelperTest {

    @Test
    fun formatQuantityWithUnit_handlesWholeNumbersAndFractionalUnits() {
        assertEquals("500 g", KhataEntryDetailsHelper.formatQuantityWithUnit(0.5, "kg"))
        assertEquals("250 g", KhataEntryDetailsHelper.formatQuantityWithUnit(0.25, "kg"))
        assertEquals("500 ml", KhataEntryDetailsHelper.formatQuantityWithUnit(0.5, "L"))
        assertEquals("250 ml", KhataEntryDetailsHelper.formatQuantityWithUnit(0.25, "litre"))
        assertEquals("1 piece", KhataEntryDetailsHelper.formatQuantityWithUnit(1.0, "piece"))
        assertEquals("3 pcs", KhataEntryDetailsHelper.formatQuantityWithUnit(3.0, "pcs"))
        assertEquals("2.5 kg", KhataEntryDetailsHelper.formatQuantityWithUnit(2.5, "kg"))
        assertEquals("1 kg", KhataEntryDetailsHelper.formatQuantityWithUnit(1.0, "kg"))
    }

    @Test
    fun formatAppItemLine_stripsDotZeroAndFormatsTwoDecimals() {
        val item = SaleItem(
            id = "si_1",
            saleId = "sale_1",
            productId = "prod_1",
            productNameEn = "Mustard Oil",
            productNameBn = "সরিষার তেল",
            unitType = "kg",
            quantity = 0.5,
            unitPrice = 140.0,
            costPrice = 110.0,
            subtotal = 70.0,
            totalCost = 55.0
        )

        assertEquals(
            "• Mustard Oil — 500 g × ₹140.00 = ₹70.00",
            KhataEntryDetailsHelper.formatAppItemLine(item, isBn = false)
        )
        assertEquals(
            "• সরিষার তেল — 500 g × ₹140.00 = ₹70.00",
            KhataEntryDetailsHelper.formatAppItemLine(item, isBn = true)
        )

        val pieceItem = item.copy(
            productNameEn = "Soap Bar",
            productNameBn = "",
            unitType = "piece",
            quantity = 1.0,
            unitPrice = 35.0,
            subtotal = 35.0
        )
        assertEquals(
            "• Soap Bar — 1 piece × ₹35.00 = ₹35.00",
            KhataEntryDetailsHelper.formatAppItemLine(pieceItem, isBn = false)
        )
    }

    @Test
    fun buildForSale_capsItemsAt60AndStripsPrivateFields() {
        val sale = Sale(
            id = "d7f32699-abcd-1234",
            datetime = 1733500000000L,
            totalAmount = 400.0,
            discount = 50.0,
            finalAmount = 350.0,
            paymentMode = "CREDIT",
            customerId = "cust_1",
            customerName = "Rana Roy",
            receivedAmount = 100.0,
            dueAmount = 250.0,
            staffId = "staff_secret_id",
            staffName = "Cashier Secret"
        )
        val items = (1..75).map { idx ->
            SaleItem(
                id = "item_internal_$idx",
                saleId = sale.id,
                productId = "prod_internal_$idx",
                productNameEn = "Product $idx",
                productNameBn = if (idx == 1) "পণ্য ১" else if (idx == 2) "Product 2" else "",
                unitType = if (idx == 1) "kg" else "pcs",
                quantity = if (idx == 1) 0.5 else 2.0,
                unitPrice = 16.0,
                costPrice = 10.0,
                subtotal = if (idx == 1) 8.0 else 32.0,
                totalCost = 5.0
            )
        }

        val details = KhataEntryDetailsHelper.buildForSale(sale = sale, items = items)
        val firestoreMap = details.toFirestoreFieldsMap()

        assertEquals(60, details.items.size)
        @Suppress("UNCHECKED_CAST")
        val mappedItems = firestoreMap["items"] as List<Map<String, Any>>
        assertEquals(60, mappedItems.size)

        // First item includes Bengali name and grams formatting
        assertEquals("Product 1", mappedItems[0]["n"])
        assertEquals("পণ্য ১", mappedItems[0]["nb"])
        assertEquals("500 g", mappedItems[0]["q"])
        assertEquals(16.0, mappedItems[0]["r"])
        assertEquals(8.0, mappedItems[0]["a"])

        // Second item omits nb when equal to English name; third omits nb when blank
        assertFalse(mappedItems[1].containsKey("nb"))
        assertFalse(mappedItems[2].containsKey("nb"))

        // Totals & mode
        assertEquals(400.0, firestoreMap["subtotal"])
        assertEquals(50.0, firestoreMap["discount"])
        assertEquals(350.0, firestoreMap["total"])
        assertEquals(100.0, firestoreMap["paidNow"])
        assertEquals(250.0, firestoreMap["dueAdded"])
        assertEquals("Credit (Khata)", firestoreMap["paymentMode"])
        assertTrue((firestoreMap["billNo"] as String).startsWith("#"))

        // Privacy guarantee: NO costPrice, profit, margin, staff names, or internal IDs anywhere
        val forbiddenKeys = setOf(
            "costPrice", "totalCost", "profit", "margin",
            "staffId", "staffName", "productId", "saleId", "id"
        )
        for (key in forbiddenKeys) {
            assertFalse("Top-level map must not contain $key", firestoreMap.containsKey(key))
        }
        mappedItems.forEach { itemMap ->
            assertTrue(itemMap.keys.all { it in setOf("n", "nb", "q", "r", "a") })
            for (key in forbiddenKeys) {
                assertFalse("Item map must not contain $key", itemMap.containsKey(key))
            }
        }
    }

    @Test
    fun buildForSale_onlineOrderUsesOrderNumberAsBillNo() {
        val sale = Sale(
            id = "online_sale_ord_99",
            totalAmount = 160.0,
            discount = 10.0,
            finalAmount = 150.0,
            receivedAmount = 0.0,
            dueAmount = 150.0,
            paymentMode = "CREDIT",
            notes = "Online order #KM-261207-8O3MB"
        )
        val details = KhataEntryDetailsHelper.buildForSale(
            sale = sale,
            items = emptyList(),
            onlineOrderNumber = "KM-261207-8O3MB"
        )
        assertEquals("#KM-261207-8O3MB", details.billNo)
        assertEquals(150.0, details.dueAdded!!, 0.001)
    }

    @Test
    fun buildForPayment_resolvesCustomPaymentModeAndLinkedBillNo() {
        val customModes = listOf(
            PaymentModeOption(
                id = "custom_phonepe",
                nameEn = "PhonePe",
                nameBn = "ফোনপে",
                behavior = PaymentModeBehavior.UPI_LIKE
            )
        )
        val entry = LedgerEntry(
            id = "le_pay_1",
            type = "PAYMENT_RECEIVED",
            amount = 200.0,
            note = "Khata payment via PhonePe for #D7F326"
        )

        val details = KhataEntryDetailsHelper.buildForPayment(
            entry = entry,
            rawPaymentMode = "PhonePe",
            configuredPaymentModes = customModes
        )
        val map = details.toFirestoreFieldsMap()
        assertFalse(map.containsKey("items"))
        assertEquals(200.0, map["paidNow"])
        assertEquals("PhonePe", map["paymentMode"])
        assertEquals("#D7F326", map["billNo"])
    }

    @Test
    fun buildForEntry_manualCreditEntryReturnsNull() {
        val manualEntry = LedgerEntry(
            id = "le_manual_1",
            type = "CREDIT_GIVEN",
            amount = 120.0,
            note = "Manual grocery credit",
            referenceId = ""
        )

        val details = KhataEntryDetailsHelper.buildForEntry(
            entry = manualEntry,
            linkedSale = null,
            saleItems = emptyList()
        )
        assertNull(details)
    }

    @Test
    fun buildForEntry_creditSaleEntryReturnsPopulatedDetails() {
        val sale = Sale(
            id = "sale_abc123",
            totalAmount = 75.0,
            finalAmount = 75.0,
            dueAmount = 75.0,
            paymentMode = "CREDIT"
        )
        val item = SaleItem(
            id = "si_a",
            saleId = sale.id,
            productNameEn = "Potato",
            productNameBn = "আলু",
            unitType = "kg",
            quantity = 3.0,
            unitPrice = 25.0,
            subtotal = 75.0
        )
        val entry = LedgerEntry(
            id = "le_sale_1",
            type = "SALE_CREDIT",
            amount = 75.0,
            note = "Sale Invoice #ABC123 (Credit)",
            referenceId = sale.id
        )

        val details = KhataEntryDetailsHelper.buildForEntry(
            entry = entry,
            linkedSale = sale,
            saleItems = listOf(item)
        )
        assertNotNull(details)
        assertEquals(1, details!!.items.size)
        assertEquals("3 kg", details.items[0].q)
        assertEquals(75.0, details.dueAdded!!, 0.001)
    }
}
