package com.example.data.sync

import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.util.ProductPriceUpdate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PurchaseBillUpdateTest {

    private class InMemoryPurchaseUpdateStore : PurchaseUpdateLocalStore {
        val purchases = linkedMapOf<String, Purchase>()
        val purchaseItems = linkedMapOf<String, PurchaseItem>()
        val products = linkedMapOf<String, Product>()
        val batches = linkedMapOf<String, ProductBatch>()
        val ledgerEntries = linkedMapOf<String, LedgerEntry>()
        val suppliers = linkedMapOf<String, Supplier>()

        override suspend fun getPurchaseById(purchaseId: String): Purchase? = purchases[purchaseId]

        override suspend fun getProductsByIds(productIds: List<String>): List<Product> =
            productIds.mapNotNull { products[it] }

        override suspend fun getSupplierById(supplierId: String): Supplier? = suppliers[supplierId]

        override suspend fun getLedgerEntriesForParty(supplierId: String): List<LedgerEntry> =
            ledgerEntries.values.filter { it.partyId == supplierId && !it.isDeleted }

        override suspend fun insertPurchase(purchase: Purchase) {
            purchases[purchase.id] = purchase
        }

        override suspend fun insertPurchaseItems(items: List<PurchaseItem>) {
            items.forEach { purchaseItems[it.id] = it }
        }

        override suspend fun insertProducts(products: List<Product>) {
            products.forEach { this.products[it.id] = it }
        }

        override suspend fun insertBatches(batches: List<ProductBatch>) {
            batches.forEach { this.batches[it.id] = it }
        }

        override suspend fun insertLedgerEntries(entries: List<LedgerEntry>) {
            entries.forEach { ledgerEntries[it.id] = it }
        }

        override suspend fun insertSupplier(supplier: Supplier) {
            suppliers[supplier.id] = supplier
        }

        override suspend fun getItemsForPurchaseSync(purchaseId: String): List<PurchaseItem> =
            purchaseItems.values.filter { it.purchaseId == purchaseId }

        override suspend fun deleteItemsForPurchase(purchaseId: String) {
            val keys = purchaseItems.values.filter { it.purchaseId == purchaseId }.map { it.id }
            keys.forEach { purchaseItems.remove(it) }
        }

        override suspend fun getBatchesByIdPrefix(prefix: String): List<ProductBatch> =
            batches.values.filter { it.id.startsWith(prefix) }

        override suspend fun deleteBatchesByIds(ids: List<String>) {
            ids.forEach { batches.remove(it) }
        }

        override suspend fun getEntriesByReferenceId(referenceId: String): List<LedgerEntry> =
            ledgerEntries.values.filter { it.referenceId == referenceId }

        override suspend fun getLedgerEntryById(entryId: String): LedgerEntry? =
            ledgerEntries[entryId]

        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }

    @Test
    fun updatePurchase_adjustsStockDeltaUpdatesPricesReconcilesBatchesWithSoldCount() = runBlocking {
        val store = InMemoryPurchaseUpdateStore()
        val billId = "bill_14821C"
        store.suppliers["sup_1"] = Supplier(id = "sup_1", name = "Munna", balance = 0.0)
        store.products["p_dal"] = Product(
            id = "p_dal",
            nameEn = "Mussoorie Dal",
            costPrice = 90.0,
            mrp = 110.0,
            sellingPrice = 100.0,
            currentStock = 10.0 // 8 prior + 2 from bill
        )
        store.products["p_oil"] = Product(
            id = "p_oil",
            nameEn = "Mustard Oil",
            costPrice = 140.0,
            mrp = 170.0,
            sellingPrice = 160.0,
            currentStock = 3.0 // less than old bill qty 5, verifying clamp at 0
        )
        store.products["p_sugar"] = Product(
            id = "p_sugar",
            nameEn = "Sugar",
            costPrice = 40.0,
            mrp = 50.0,
            sellingPrice = 46.0,
            currentStock = 4.0
        )

        val initialPurchase = Purchase(
            id = billId,
            datetime = 1_700_000_000_000L,
            supplierId = "sup_1",
            supplierName = "Munna",
            totalAmount = 880.0,
            amountPaid = 880.0,
            paidVia = "CASH",
            dueAmount = 0.0,
            paymentMode = "CASH"
        )
        val initialItems = listOf(
            PurchaseItem(
                id = "pi_dal",
                purchaseId = billId,
                productId = "p_dal",
                productName = "Mussoorie Dal",
                quantity = 2.0,
                unitCost = 90.0,
                subtotal = 180.0,
                batchNumber = "B1",
                expiryDate = "12/2027"
            ),
            PurchaseItem(
                id = "pi_oil",
                purchaseId = billId,
                productId = "p_oil",
                productName = "Mustard Oil",
                quantity = 5.0,
                unitCost = 140.0,
                subtotal = 700.0,
                batchNumber = "B2",
                expiryDate = "08/2027"
            )
        )
        PurchaseSaveCoordinator.savePurchaseAtomically(
            local = store,
            purchase = initialPurchase,
            items = initialItems,
            nowMs = 1_700_000_000_000L
        )
        // Reset currentStock after initial save and simulate 1.0 unit already sold from dal batch
        store.products["p_dal"] = store.products["p_dal"]!!.copy(currentStock = 10.0)
        store.products["p_oil"] = store.products["p_oil"]!!.copy(currentStock = 3.0)
        store.batches["batch_${billId}_pi_dal"] = store.batches["batch_${billId}_pi_dal"]!!.copy(quantity = 1.0)

        // Edit bill: Dal 2 -> 6 (+4), Oil removed (-5 clamped at 0), Sugar added (+3)
        val editedPurchase = initialPurchase.copy(
            datetime = 1_700_050_000_000L,
            totalAmount = 705.0,
            amountPaid = 400.0,
            paidVia = "SPLIT [Cash ₹150 + UPI ₹250]",
            dueAmount = 305.0,
            paymentMode = "CREDIT",
            notes = "Updated invoice"
        )
        val editedItems = listOf(
            PurchaseItem(
                id = "pi_dal",
                purchaseId = billId,
                productId = "p_dal",
                productName = "Mussoorie Dal",
                quantity = 6.0,
                unitCost = 95.0,
                subtotal = 570.0,
                batchNumber = "B1-NEW",
                expiryDate = "03/2028"
            ),
            PurchaseItem(
                id = "pi_sugar",
                purchaseId = billId,
                productId = "p_sugar",
                productName = "Sugar",
                quantity = 3.0,
                unitCost = 45.0,
                subtotal = 135.0,
                batchNumber = "BS-1",
                expiryDate = "06/2028"
            )
        )
        val priceUpdates = mapOf(
            "p_dal" to ProductPriceUpdate(newMrp = 115.0, newSellingPrice = 108.0, expiryDate = "03/2028", mfgDate = "12/2026"),
            "p_sugar" to ProductPriceUpdate(newMrp = 54.0, newSellingPrice = 50.0, expiryDate = "06/2028")
        )

        val outcome = PurchaseSaveCoordinator.updatePurchaseAtomically(
            local = store,
            purchase = editedPurchase,
            items = editedItems,
            priceUpdates = priceUpdates,
            nowMs = 1_700_050_000_000L
        )

        // Stock delta checks
        assertEquals(14.0, store.products["p_dal"]!!.currentStock, 0.001) // 10 + (6 - 2)
        assertEquals(95.0, store.products["p_dal"]!!.costPrice, 0.001)
        assertEquals(115.0, store.products["p_dal"]!!.mrp, 0.001)
        assertEquals(108.0, store.products["p_dal"]!!.sellingPrice, 0.001)
        assertEquals("03/2028", store.products["p_dal"]!!.expiryDate)

        // Removed product clamped at 0.0 (3 - 5 -> 0), cost preserved
        assertEquals(0.0, store.products["p_oil"]!!.currentStock, 0.001)
        assertEquals(140.0, store.products["p_oil"]!!.costPrice, 0.001)

        // Newly added product stock increased + price updated
        assertEquals(7.0, store.products["p_sugar"]!!.currentStock, 0.001) // 4 + 3
        assertEquals(45.0, store.products["p_sugar"]!!.costPrice, 0.001)

        // Batch reconciliation: dal preserved 1.0 sold -> 6.0 - 1.0 = 5.0; oil batch deleted; sugar batch created
        assertEquals(5.0, store.batches["batch_${billId}_pi_dal"]!!.quantity, 0.001)
        assertEquals("B1-NEW", store.batches["batch_${billId}_pi_dal"]!!.batchNumber)
        assertNull(store.batches["batch_${billId}_pi_oil"])
        assertEquals(3.0, store.batches["batch_${billId}_pi_sugar"]!!.quantity, 0.001)
        assertTrue(outcome.deletedBatchIds.contains("batch_${billId}_pi_oil"))
        assertTrue(outcome.deletedPurchaseItemIds.contains("pi_oil"))

        // Supplier ledger & balance checks
        assertEquals(305.0, store.suppliers["sup_1"]!!.balance, 0.001)
        val payEntry = store.ledgerEntries["purch_pay_$billId"]!!
        assertEquals(400.0, payEntry.amount, 0.001)
        assertEquals(1_700_050_000_001L, payEntry.datetime)
        assertTrue(payEntry.note.contains("SPLIT [Cash ₹150 + UPI ₹250]"))
    }

    @Test
    fun updatePurchase_switchesSupplierAndDropsPaymentEntryWhenChangedToPureCredit() = runBlocking {
        val store = InMemoryPurchaseUpdateStore()
        val billId = "bill_switch_sup"
        store.suppliers["sup_old"] = Supplier(id = "sup_old", name = "Old Supplier", balance = 100.0)
        store.suppliers["sup_new"] = Supplier(id = "sup_new", name = "New Supplier", balance = 50.0)
        // Pre-existing opening entry on both suppliers so recalculation matches initial balances
        store.ledgerEntries["open_old"] = LedgerEntry(
            id = "open_old",
            partyType = "SUPPLIER",
            partyId = "sup_old",
            partyName = "Old Supplier",
            type = "OPENING_BALANCE",
            amount = 100.0,
            datetime = 1_690_000_000_000L
        )
        store.ledgerEntries["open_new"] = LedgerEntry(
            id = "open_new",
            partyType = "SUPPLIER",
            partyId = "sup_new",
            partyName = "New Supplier",
            type = "OPENING_BALANCE",
            amount = 50.0,
            datetime = 1_690_000_000_000L
        )
        store.products["p1"] = Product(id = "p1", nameEn = "Tea", currentStock = 5.0, costPrice = 100.0)

        val initialPurchase = Purchase(
            id = billId,
            datetime = 1_700_000_000_000L,
            supplierId = "sup_old",
            supplierName = "Old Supplier",
            totalAmount = 500.0,
            amountPaid = 200.0,
            paidVia = "CASH",
            dueAmount = 300.0,
            paymentMode = "CREDIT"
        )
        val items = listOf(
            PurchaseItem(
                id = "pi_1",
                purchaseId = billId,
                productId = "p1",
                productName = "Tea",
                quantity = 5.0,
                unitCost = 100.0,
                subtotal = 500.0
            )
        )
        PurchaseSaveCoordinator.savePurchaseAtomically(store, initialPurchase, items)
        assertEquals(400.0, store.suppliers["sup_old"]!!.balance, 0.001)

        // Move bill to sup_new and switch to 100% unpaid Credit (amountPaid = 0.0)
        val editedPurchase = initialPurchase.copy(
            supplierId = "sup_new",
            supplierName = "New Supplier",
            totalAmount = 500.0,
            amountPaid = 0.0,
            paidVia = "CREDIT",
            dueAmount = 500.0,
            paymentMode = "CREDIT"
        )
        val outcome = PurchaseSaveCoordinator.updatePurchaseAtomically(store, editedPurchase, items)

        // Old supplier goes back to opening balance 100.0, new supplier becomes 50 + 500 = 550.0
        assertEquals(100.0, store.suppliers["sup_old"]!!.balance, 0.001)
        assertEquals(550.0, store.suppliers["sup_new"]!!.balance, 0.001)
        assertEquals(2, outcome.updatedSuppliers.size)

        // Old payment ledger entry was soft-deleted
        assertTrue(store.ledgerEntries["purch_pay_$billId"]!!.isDeleted)
        assertTrue(outcome.deletedLedgerEntries.any { it.id == "purch_pay_$billId" && it.isDeleted })
        assertFalse(store.ledgerEntries["purch_credit_$billId"]!!.isDeleted)
        assertEquals("sup_new", store.ledgerEntries["purch_credit_$billId"]!!.partyId)
    }
}
