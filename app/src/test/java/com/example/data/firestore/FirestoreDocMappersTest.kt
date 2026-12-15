package com.example.data.firestore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class FirestoreDocMappersTest {

    private val eps = 0.001

    @Test
    fun mapToSaleReturn_andExtractEmbeddedReturnItems_parseAllExchangeFields() {
        val rawMap = mapOf<String, Any?>(
            "id" to "ret_50695D",
            "saleId" to "50695D",
            "voucherNumber" to "EX-50695D",
            "datetime" to 1765419720000L,
            "customerId" to "",
            "customerName" to "Walk-in Customer",
            "totalRefundAmount" to 45.0,
            "returnedAmount" to 50.0,
            "exchangeAmount" to 5.0,
            "paymentMode" to "CASH",
            "type" to "REPLACE",
            "items" to listOf(
                mapOf(
                    "id" to "ri_1",
                    "returnId" to "ret_50695D",
                    "productId" to "p_dish",
                    "productNameEn" to "Tao Lime Dishwash 500g",
                    "unitType" to "piece",
                    "quantity" to 1.0,
                    "unitPrice" to 50.0,
                    "subtotal" to 50.0,
                    "action" to "refund"
                ),
                mapOf(
                    "productId" to "p_soap",
                    "productNameEn" to "Mini Bar",
                    "quantity" to 1,
                    "unitPrice" to 5,
                    "action" to "replace"
                )
            )
        )

        val saleReturn = FirestoreDocMappers.mapToSaleReturn("ret_50695D", rawMap)
        assertNotNull(saleReturn)
        assertEquals("50695D", saleReturn!!.saleId)
        assertEquals(45.0, saleReturn.totalRefundAmount, eps)
        assertEquals(50.0, saleReturn.returnedAmount, eps)
        assertEquals(5.0, saleReturn.exchangeAmount, eps)
        assertEquals("REPLACE", saleReturn.type)

        val embeddedItems = FirestoreDocMappers.extractEmbeddedReturnItemsFromMap(rawMap, "ret_50695D")
        assertEquals(2, embeddedItems.size)
        assertEquals("ri_1", embeddedItems[0].id)
        assertEquals("refund", embeddedItems[0].action)
        assertEquals(50.0, embeddedItems[0].subtotal, eps)

        // Second item tests fallback ID, fallback returnId, integer coercion, and subtotal derivation
        assertEquals("ret_50695D_ri_1", embeddedItems[1].id)
        assertEquals("ret_50695D", embeddedItems[1].returnId)
        assertEquals("replace", embeddedItems[1].action)
        assertEquals(5.0, embeddedItems[1].subtotal, eps)
    }

    @Test
    fun mapToHeldBillWithItems_parsesDeviceInfoDiscountsRoundOffAndEmbeddedItems() {
        val rawMap = mapOf<String, Any?>(
            "id" to "hold_tablet_01",
            "datetime" to 1765420000000L,
            "totalAmount" to 65.0,
            "discount" to 5.0,
            "discountType" to "AMOUNT",
            "discountValue" to 5.0,
            "discountPaise" to 500L,
            "discountPercent" to 0.0,
            "roundOffPaise" to -50L,
            "finalAmount" to 59.5,
            "paymentMode" to "HOLD",
            "customerId" to "cust_walkin",
            "customerName" to "Walk-in Customer",
            "isHeld" to true,
            "notes" to "[HELD_MODE:CASH] Call customer",
            "previousBalance" to 0.0,
            "staffId" to "staff_1",
            "staffName" to "Raju",
            "heldByDeviceId" to "dev-tablet-123",
            "heldByDeviceName" to "Samsung Galaxy Tab A9",
            "items" to listOf(
                mapOf(
                    "id" to "si_potato",
                    "productId" to "prod_potato",
                    "productNameEn" to "Potato",
                    "productNameBn" to "আলু",
                    "unitType" to "kg",
                    "quantity" to 5.0,
                    "unitPrice" to 12.0,
                    "costPrice" to 9.0,
                    "subtotal" to 60.0,
                    "totalCost" to 45.0,
                    "mrp" to 15.0
                ),
                mapOf(
                    "productId" to "prod_bag",
                    "nameEn" to "Carry Bag",
                    "quantity" to 1,
                    "price" to 5,
                    "costPrice" to 2
                )
            )
        )

        val result = FirestoreDocMappers.mapToHeldBillWithItems("hold_tablet_01", rawMap)
        assertNotNull(result)
        val (sale, items) = result!!

        assertEquals("hold_tablet_01", sale.id)
        assertEquals(1765420000000L, sale.datetime)
        assertEquals(65.0, sale.totalAmount, eps)
        assertEquals(5.0, sale.discount, eps)
        assertEquals("AMOUNT", sale.discountType)
        assertEquals(500L, sale.discountPaise)
        assertEquals(-50L, sale.roundOffPaise)
        assertEquals(59.5, sale.finalAmount, eps)
        assertEquals("HOLD", sale.paymentMode)
        assertEquals(true, sale.isHeld)
        assertEquals("Walk-in Customer", sale.customerName)
        assertEquals("[HELD_MODE:CASH] Call customer", sale.notes)
        assertEquals("dev-tablet-123", sale.heldByDeviceId)
        assertEquals("Samsung Galaxy Tab A9", sale.heldByDeviceName)
        assertEquals(false, sale.needsSync)

        assertEquals(2, items.size)
        assertEquals("si_potato", items[0].id)
        assertEquals("hold_tablet_01", items[0].saleId)
        assertEquals("Potato", items[0].productNameEn)
        assertEquals(5.0, items[0].quantity, eps)
        assertEquals(60.0, items[0].subtotal, eps)
        assertEquals(45.0, items[0].totalCost, eps)

        // Second item tests fallback ID, fallback saleId, integer coercion, and subtotal/cost derivation
        assertEquals("hold_tablet_01_item_1", items[1].id)
        assertEquals("hold_tablet_01", items[1].saleId)
        assertEquals("Carry Bag", items[1].productNameEn)
        assertEquals(5.0, items[1].subtotal, eps)
        assertEquals(2.0, items[1].totalCost, eps)
    }

    @Test
    fun mapToHeldBillWithItems_returnsNullWhenIdIsBlank() {
        val result = FirestoreDocMappers.mapToHeldBillWithItems("   ", mapOf("totalAmount" to 10.0))
        assertEquals(null, result)
    }

    @Test
    fun mapToSale_parsesDeviceAttributionAndDuplicateDismissed() {
        val rawMap = mapOf<String, Any?>(
            "id" to "sale_abc123",
            "datetime" to 1765421000000L,
            "totalAmount" to 100.0,
            "discount" to 0.0,
            "finalAmount" to 100.0,
            "paymentMode" to "CASH",
            "customerName" to "Walk-in Customer",
            "staffId" to "staff_1",
            "staffName" to "Raju",
            "createdByDeviceId" to "dev_phone_xyz",
            "createdByDeviceName" to "Redmi Note 13",
            "duplicateDismissed" to true
        )

        val sale = FirestoreDocMappers.mapToSale("sale_abc123", rawMap)
        assertNotNull(sale)
        assertEquals("dev_phone_xyz", sale!!.createdByDeviceId)
        assertEquals("Redmi Note 13", sale.createdByDeviceName)
        assertEquals(true, sale.duplicateDismissed)
        assertEquals(false, sale.isDeleted)
        assertEquals(0L, sale.deletedAt)
        assertEquals(true, sale.needsSync)
    }

    @Test
    fun mapToSale_parsesSoftDeleteFields() {
        val rawMap = mapOf<String, Any?>(
            "id" to "sale_deleted_1",
            "datetime" to 1765421000000L,
            "totalAmount" to 50.0,
            "finalAmount" to 50.0,
            "paymentMode" to "CASH",
            "isDeleted" to true,
            "deletedAt" to 1765422000000L
        )

        val sale = FirestoreDocMappers.mapToSale("sale_deleted_1", rawMap)
        assertNotNull(sale)
        assertEquals(true, sale!!.isDeleted)
        assertEquals(1765422000000L, sale.deletedAt)
    }
}
