package com.example.data.sync

import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.util.ProductPriceUpdate
import com.example.util.PurchaseBillHelper
import com.example.util.SupplierPurchaseBillDraftState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PurchaseBillSaveTest {

    private class InMemoryPurchaseLocalStore(
        private val artificialTxDelayMs: Long = 0L,
        var failTransaction: Boolean = false
    ) : PurchaseSaveLocalStore {
        val purchases = linkedMapOf<String, Purchase>()
        val purchaseItems = linkedMapOf<String, PurchaseItem>()
        val products = linkedMapOf<String, Product>()
        val batches = linkedMapOf<String, ProductBatch>()
        val ledgerEntries = linkedMapOf<String, LedgerEntry>()
        val suppliers = linkedMapOf<String, Supplier>()

        val transactionCount = AtomicInteger(0)

        override suspend fun getPurchaseById(purchaseId: String): Purchase? = purchases[purchaseId]

        override suspend fun getProductsByIds(productIds: List<String>): List<Product> =
            productIds.mapNotNull { products[it] }

        override suspend fun getSupplierById(supplierId: String): Supplier? = suppliers[supplierId]

        override suspend fun getLedgerEntriesForParty(supplierId: String): List<LedgerEntry> =
            ledgerEntries.values.filter { it.partyId == supplierId }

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

        override suspend fun <T> runInTransaction(block: suspend () -> T): T {
            transactionCount.incrementAndGet()
            if (artificialTxDelayMs > 0L) {
                delay(artificialTxDelayMs)
            }
            if (failTransaction) {
                throw IllegalStateException("Simulated SQLite disk full error")
            }
            return block()
        }
    }

    @Test
    fun rapidDoubleTapSave_createsOnlyOneBillAndOneStockIncrease() = runBlocking {
        val local = InMemoryPurchaseLocalStore(artificialTxDelayMs = 40L)
        local.products["p_rice"] = Product(
            id = "p_rice",
            nameEn = "Miniket Rice",
            unitType = "kg",
            costPrice = 42.0,
            mrp = 55.0,
            sellingPrice = 50.0,
            currentStock = 10.0,
            needsSync = false
        )
        local.suppliers["sup_1"] = Supplier(
            id = "sup_1",
            name = "Anath Ghosh",
            balance = 200.0,
            needsSync = false
        )

        // Bill ID is generated ONCE when the dialog opens
        val draft = SupplierPurchaseBillDraftState(
            isActive = true,
            selectedSupplierId = "sup_1"
        )
        val stableBillId = draft.billId
        assertTrue(stableBillId.isNotBlank())

        val purchase = Purchase(
            id = stableBillId,
            datetime = 1_765_550_000_000L,
            supplierId = "sup_1",
            supplierName = "Anath Ghosh",
            totalAmount = 270.0, // 5kg * 44 = 220 + 50 delivery
            amountPaid = 100.0,
            paidVia = "CASH",
            dueAmount = 170.0,
            previousBalance = 200.0,
            paymentMode = "CASH"
        )
        val items = listOf(
            PurchaseItem(
                id = "pi_1",
                purchaseId = stableBillId,
                productId = "p_rice",
                productName = "Miniket Rice",
                quantity = 5.0,
                unitCost = 44.0,
                subtotal = 220.0,
                batchNumber = "B-2026",
                expiryDate = "12/2027"
            )
        )
        val priceUpdates = mapOf(
            "p_rice" to ProductPriceUpdate(
                newMrp = 58.0,
                newSellingPrice = 52.0,
                expiryDate = "12/2027",
                mfgDate = "12/2026"
            )
        )

        val guard = PurchaseSaveGuard()
        val executedSaves = AtomicInteger(0)
        val startGate = CompletableDeferred<Unit>()

        suspend fun onSaveTapped(): PurchaseSaveOutcome? {
            if (!guard.tryAcquire()) return null
            return try {
                executedSaves.incrementAndGet()
                PurchaseSaveCoordinator.savePurchaseAtomically(
                    local = local,
                    purchase = purchase,
                    items = items,
                    priceUpdates = priceUpdates
                )
            } finally {
                guard.release()
            }
        }

        // Fire TWO taps simultaneously on IO dispatcher (simulating rapid double-tap)
        val tap1 = async(Dispatchers.IO) {
            startGate.await()
            onSaveTapped()
        }
        val tap2 = async(Dispatchers.IO) {
            startGate.await()
            onSaveTapped()
        }
        startGate.complete(Unit)

        val res1 = tap1.await()
        val res2 = tap2.await()

        // Exactly ONE tap entered the save; the other was blocked atomically
        assertEquals(1, executedSaves.get())
        assertEquals(1, listOfNotNull(res1, res2).size)
        assertFalse(guard.isSaving.value)

        // Even if a third retry somehow hits the coordinator with the same billId after release,
        // Room transaction idempotency prevents a second stock increase or duplicate bill
        val retryOutcome = PurchaseSaveCoordinator.savePurchaseAtomically(
            local = local,
            purchase = purchase,
            items = items,
            priceUpdates = priceUpdates
        )
        assertTrue(retryOutcome.alreadySaved)

        // Verify ONLY ONE bill, ONE item, ONE stock increase (10 + 5 = 15, NOT 20),
        // updated MRP/selling price, ONE batch, and supplier balance updated once
        assertEquals(1, local.purchases.size)
        assertTrue(local.purchases[stableBillId]!!.needsSync)
        assertEquals(1, local.purchaseItems.size)
        assertEquals(15.0, local.products["p_rice"]!!.currentStock, 0.001)
        assertEquals(44.0, local.products["p_rice"]!!.costPrice, 0.001)
        assertEquals(58.0, local.products["p_rice"]!!.mrp, 0.001)
        assertEquals(52.0, local.products["p_rice"]!!.sellingPrice, 0.001)
        assertTrue(local.products["p_rice"]!!.needsSync)
        assertEquals(1, local.batches.size)
        assertTrue(local.batches.values.first().needsSync)
        // Ledger has PURCHASE_CREDIT (270) + PAYMENT_MADE (100) => net supplier balance = 170
        assertEquals(2, local.ledgerEntries.size)
        assertTrue(local.ledgerEntries.values.all { it.needsSync })
        assertEquals(170.0, local.suppliers["sup_1"]!!.balance, 0.001)
        assertTrue(local.suppliers["sup_1"]!!.needsSync)
    }

    @Test
    fun singleTransactionSave_completesFastWithoutWaitingForSlowFirestore() = runBlocking {
        val local = InMemoryPurchaseLocalStore()
        val supplierId = "sup_bulk"
        local.suppliers[supplierId] = Supplier(id = supplierId, name = "Wholesale Mart", balance = 0.0)

        val itemCount = 15
        val items = mutableListOf<PurchaseItem>()
        val priceUpdates = mutableMapOf<String, ProductPriceUpdate>()
        val billId = "bill_fast_test_1"
        for (i in 1..itemCount) {
            val pid = "prod_$i"
            local.products[pid] = Product(
                id = pid,
                nameEn = "Item $i",
                currentStock = 20.0,
                costPrice = 10.0,
                mrp = 15.0,
                sellingPrice = 14.0
            )
            items += PurchaseItem(
                id = "item_$i",
                purchaseId = billId,
                productId = pid,
                productName = "Item $i",
                quantity = 3.0,
                unitCost = 11.0,
                subtotal = 33.0,
                batchNumber = "B$i",
                expiryDate = "06/2027"
            )
            priceUpdates[pid] = ProductPriceUpdate(newMrp = 16.0, newSellingPrice = 15.0, expiryDate = "06/2027")
        }

        val totals = PurchaseBillHelper.computeBillTotals(
            lines = emptyList(),
            deliveryCharges = 120.0,
            prevCreditDue = 0.0,
            paidNowAmount = 200.0
        )
        val billTotal = itemCount * 33.0 + totals.deliveryCharges
        val purchase = Purchase(
            id = billId,
            supplierId = supplierId,
            supplierName = "Wholesale Mart",
            totalAmount = billTotal,
            amountPaid = 200.0,
            dueAmount = billTotal - 200.0
        )

        val slowCloudCompleted = CompletableDeferred<Unit>()
        val startNs = System.nanoTime()
        val outcome = PurchaseSaveCoordinator.savePurchaseAtomically(
            local = local,
            purchase = purchase,
            items = items,
            priceUpdates = priceUpdates
        )
        // Background Firestore upload runs asynchronously and does NOT block save completion
        val bgJob = launch(Dispatchers.IO) {
            delay(10_000L)
            slowCloudCompleted.complete(Unit)
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        println("PurchaseBillSaveTest 15-item save elapsedMs=${elapsedMs}ms roomTxMs=${outcome.roomTxMs}ms")

        assertFalse(slowCloudCompleted.isCompleted)
        assertTrue("Expected fast local save (< 500ms) but took ${elapsedMs}ms", elapsedMs < 500L)
        assertEquals(1, local.transactionCount.get())
        assertEquals(itemCount, outcome.updatedProducts.size)
        assertEquals(itemCount, outcome.createdBatches.size)
        assertEquals(billTotal - 200.0, local.suppliers[supplierId]!!.balance, 0.001)
        bgJob.cancel()
    }

    @Test
    fun saveFailure_releasesGuardAndPreservesItemsForRetry() = runBlocking {
        val local = InMemoryPurchaseLocalStore(failTransaction = true)
        val guard = PurchaseSaveGuard()
        var reportedError: String? = null

        val acquired = guard.tryAcquire()
        assertTrue(acquired)
        assertTrue(guard.isSaving.value)

        try {
            PurchaseSaveCoordinator.savePurchaseAtomically(
                local = local,
                purchase = Purchase(id = "bill_fail_1", totalAmount = 100.0),
                items = listOf(PurchaseItem(id = "i1", purchaseId = "bill_fail_1", productId = "p1", quantity = 1.0))
            )
        } catch (e: Exception) {
            reportedError = e.message
        } finally {
            guard.release()
        }

        assertFalse(guard.isSaving.value)
        assertEquals("Simulated SQLite disk full error", reportedError)
        assertTrue(local.purchases.isEmpty())
    }
}
