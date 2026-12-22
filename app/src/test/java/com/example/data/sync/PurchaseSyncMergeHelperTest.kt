package com.example.data.sync

import com.example.data.firestore.FirestoreDocMappers
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PurchaseSyncMergeHelperTest {

    private fun samplePurchase(
        id: String = "purch_AEBE98",
        needsSync: Boolean = false
    ) = Purchase(
        id = id,
        datetime = 1_735_000_000_000L,
        supplierId = "sup_1",
        supplierName = "Maa Traders",
        totalAmount = 418.0,
        amountPaid = 418.0,
        paidVia = "CASH",
        dueAmount = 0.0,
        previousBalance = 0.0,
        paymentMode = "CASH",
        notes = "INV-101",
        billPhotosJson = "[]",
        needsSync = needsSync
    )

    private fun sampleItem(
        id: String = "pi_1",
        purchaseId: String = "purch_AEBE98",
        qty: Double = 12.0,
        unitCost: Double = 4.166666666,
        subtotal: Double = 50.0
    ) = PurchaseItem(
        id = id,
        purchaseId = purchaseId,
        productId = "prod_1",
        productName = "Biscuit Pack",
        quantity = qty,
        unitCost = unitCost,
        subtotal = subtotal,
        batchNumber = "B12",
        expiryDate = "2027-06-30"
    )

    @Test
    fun `purchaseToFirestoreMap embeds items when nonEmpty and roundTrips via FirestoreDocMappers`() {
        val purchase = samplePurchase()
        val items = listOf(
            sampleItem(id = "pi_1", qty = 12.0, unitCost = 4.166666666, subtotal = 50.0),
            sampleItem(id = "pi_2", qty = 4.0, unitCost = 92.0, subtotal = 368.0)
        )

        val map = PurchaseSyncMergeHelper.purchaseToFirestoreMap(purchase, items)
        assertTrue(map.containsKey("items"))

        val extracted = FirestoreDocMappers.extractEmbeddedPurchaseItemsFromMap(map, purchase.id)
        assertEquals(2, extracted.size)
        assertEquals("pi_1", extracted[0].id)
        assertEquals(purchase.id, extracted[0].purchaseId)
        assertEquals(4.166666666, extracted[0].unitCost, 1e-9)
        assertEquals(50.0, extracted[0].subtotal, 1e-6)
        assertEquals("B12", extracted[0].batchNumber)
        assertEquals("2027-06-30", extracted[0].expiryDate)
        assertEquals(items, extracted)
    }

    @Test
    fun `purchaseToFirestoreMap omits items key when empty so partial merge never wipes embedded items`() {
        val purchase = samplePurchase()
        val map = PurchaseSyncMergeHelper.purchaseToFirestoreMap(purchase, emptyList())
        assertFalse(map.containsKey("items"))
        assertEquals(418.0, map["totalAmount"])
    }

    @Test
    fun `incoming purchase with missing or empty items never deletes local items`() {
        val localPurchase = samplePurchase(needsSync = false)
        val localItems = listOf(sampleItem(id = "pi_1"), sampleItem(id = "pi_2"))

        val missingAction = PurchaseSyncMergeHelper.planPurchaseItemsSyncForIncomingPurchase(
            localPurchase = localPurchase,
            localItems = localItems,
            embeddedItems = emptyList()
        )
        assertEquals(PurchaseItemsSyncAction.KeepExisting, missingAction)
    }

    @Test
    fun `incoming purchase with edited nonEmpty items replaces local items when already synced`() {
        val localPurchase = samplePurchase(needsSync = false)
        val localItems = listOf(
            sampleItem(id = "pi_1", qty = 12.0, unitCost = 4.166666666, subtotal = 50.0),
            sampleItem(id = "pi_2", qty = 4.0, unitCost = 92.0, subtotal = 368.0)
        )
        val editedIncomingItems = listOf(
            sampleItem(id = "pi_1", qty = 24.0, unitCost = 4.166666666, subtotal = 100.0)
        )

        val action = PurchaseSyncMergeHelper.planPurchaseItemsSyncForIncomingPurchase(
            localPurchase = localPurchase,
            localItems = localItems,
            embeddedItems = editedIncomingItems
        )
        assertEquals(PurchaseItemsSyncAction.ReplaceItems(editedIncomingItems), action)
    }

    @Test
    fun `incoming purchase skips replacing items while local purchase still has pending unsynced edits`() {
        val localPurchase = samplePurchase(needsSync = true)
        val localItems = listOf(sampleItem(id = "pi_local"))
        val incomingItems = listOf(sampleItem(id = "pi_remote"))

        val action = PurchaseSyncMergeHelper.planPurchaseItemsSyncForIncomingPurchase(
            localPurchase = localPurchase,
            localItems = localItems,
            embeddedItems = incomingItems
        )
        assertEquals(PurchaseItemsSyncAction.SkipLocalPending, action)
    }

    @Test
    fun `oneTimeMigration selects only existing synced bills that actually have local items`() {
        val pWithLocalItems = samplePurchase(id = "purch_1", needsSync = false)
        val pWithoutLocalItems = samplePurchase(id = "purch_2", needsSync = false)
        val pAlreadyPending = samplePurchase(id = "purch_3", needsSync = true)

        val localItems = listOf(
            sampleItem(id = "pi_1", purchaseId = "purch_1"),
            sampleItem(id = "pi_2", purchaseId = "purch_3")
        )

        val selected = PurchaseSyncMergeHelper.selectExistingPurchasesForOneTimeEmbedMigration(
            allPurchases = listOf(pWithLocalItems, pWithoutLocalItems, pAlreadyPending),
            allPurchaseItems = localItems
        )

        assertEquals(1, selected.size)
        assertEquals("purch_1", selected[0].id)
        assertTrue(selected[0].needsSync)
        assertEquals(pWithLocalItems.totalAmount, selected[0].totalAmount, 0.0)
        assertEquals(pWithLocalItems.dueAmount, selected[0].dueAmount, 0.0)
    }
}
