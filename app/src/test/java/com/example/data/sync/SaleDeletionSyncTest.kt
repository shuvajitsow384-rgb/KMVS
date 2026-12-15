package com.example.data.sync

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Multi-device synchronization tests for sale deletion:
 * - Soft-delete tombstone (isDeleted + deletedAt + needsSync) hiding rows from active queries
 * - Stock restoration and customer Khata balance reversal
 * - Firestore deletion of sales, sale_items, ledger_entries, public_ledger, and public_bills
 * - Local purge ONLY after Firestore confirms
 * - Device B download snapshot handling of DocumentChange.Type.REMOVED and isDeleted = true via FromSync DAO (no re-upload)
 * - Offline delete queueing and flush on reconnect
 */
class SaleDeletionSyncTest {

    private class InMemoryDeviceStore : SaleDeletionLocalStore {
        val sales = linkedMapOf<String, Sale>()
        val saleItems = linkedMapOf<String, SaleItem>()
        val ledgerEntries = linkedMapOf<String, LedgerEntry>()
        val products = linkedMapOf<String, Product>()
        val customers = linkedMapOf<String, Customer>()

        var fromSyncSaleDeleteCalls = 0
        var fromSyncItemDeleteCalls = 0
        var softDeleteCalls = 0

        fun getActiveSales(): List<Sale> =
            sales.values.filter { !it.isDeleted }.sortedByDescending { it.datetime }

        fun getActiveSaleItems(): List<SaleItem> {
            val deletedSaleIds = sales.values.filter { it.isDeleted }.map { it.id }.toSet()
            return saleItems.values.filter { it.saleId !in deletedSaleIds }
        }

        override suspend fun getActiveSale(saleId: String): Sale? =
            sales[saleId]?.takeIf { !it.isDeleted }

        override suspend fun getSaleIncludingDeleted(saleId: String): Sale? = sales[saleId]

        override suspend fun getItemsForSaleIncludingDeleted(saleId: String): List<SaleItem> =
            saleItems.values.filter { it.saleId == saleId }

        override suspend fun getLedgerEntriesByReferenceId(saleId: String): List<LedgerEntry> =
            ledgerEntries.values.filter { it.referenceId == saleId }

        override suspend fun getLedgerEntriesForParty(partyId: String): List<LedgerEntry> =
            ledgerEntries.values.filter { it.partyId == partyId }

        override suspend fun getProductById(productId: String): Product? = products[productId]

        override suspend fun getCustomerById(customerId: String): Customer? = customers[customerId]

        override suspend fun getDeletedSalesNeedingSync(): List<Sale> =
            sales.values.filter { it.isDeleted && it.needsSync }.sortedBy { it.deletedAt }

        override suspend fun getDeletedSaleIds(): Set<String> =
            sales.values.filter { it.isDeleted }.map { it.id }.toSet()

        override suspend fun getSyncedNonHeldSaleIds(windowStartMs: Long?): List<String> =
            sales.values.filter {
                !it.isDeleted &&
                    !it.needsSync &&
                    !it.isHeld &&
                    !it.paymentMode.equals("HOLD", ignoreCase = true) &&
                    (windowStartMs == null || it.datetime >= windowStartMs)
            }.map { it.id }

        override suspend fun getCompletedSalesNeedingSyncIds(): Set<String> =
            sales.values.filter {
                !it.isDeleted &&
                    it.needsSync &&
                    !it.isHeld &&
                    !it.paymentMode.equals("HOLD", ignoreCase = true)
            }.map { it.id }.toSet()

        override suspend fun getHeldSaleIds(): Set<String> =
            sales.values.filter {
                !it.isDeleted && (it.isHeld || it.paymentMode.equals("HOLD", ignoreCase = true))
            }.map { it.id }.toSet()

        override suspend fun getAllSaleItems(): List<SaleItem> = getActiveSaleItems()

        override suspend fun upsertProduct(product: Product) {
            products[product.id] = product
        }

        override suspend fun upsertCustomer(customer: Customer) {
            customers[customer.id] = customer
        }

        override suspend fun deleteLedgerEntriesByReferenceId(saleId: String) {
            val ids = ledgerEntries.values.filter { it.referenceId == saleId }.map { it.id }
            ids.forEach { ledgerEntries.remove(it) }
        }

        override suspend fun softDeleteSale(saleId: String, deletedAt: Long) {
            softDeleteCalls++
            val existing = sales[saleId] ?: return
            sales[saleId] = existing.copy(isDeleted = true, deletedAt = deletedAt, needsSync = true)
        }

        override suspend fun insertSalesFromSync(sales: List<Sale>) {
            sales.forEach { this.sales[it.id] = it }
        }

        override suspend fun deleteSaleFromSync(saleId: String) {
            fromSyncSaleDeleteCalls++
            sales.remove(saleId)
        }

        override suspend fun deleteSalesByIdsFromSync(saleIds: List<String>) {
            fromSyncSaleDeleteCalls += saleIds.size
            saleIds.forEach { sales.remove(it) }
        }

        override suspend fun deleteItemsForSaleFromSync(saleId: String) {
            fromSyncItemDeleteCalls++
            val ids = saleItems.values.filter { it.saleId == saleId }.map { it.id }
            ids.forEach { saleItems.remove(it) }
        }

        override suspend fun deleteSaleItemsByIdsFromSync(itemIds: List<String>) {
            fromSyncItemDeleteCalls += itemIds.size
            itemIds.forEach { saleItems.remove(it) }
        }

        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }

    private class FakeFirestoreCloud {
        val sales = linkedMapOf<String, Sale>()
        val saleItems = linkedMapOf<String, SaleItem>()
        val ledgerEntries = linkedMapOf<String, LedgerEntry>()
        val publicLedger = linkedMapOf<String, MutableMap<String, LedgerEntry>>() // customerId -> (entryId -> entry)
        val publicBills = linkedMapOf<String, String>() // token -> saleId
        val products = linkedMapOf<String, Product>()
        val customers = linkedMapOf<String, Customer>()

        var failNextDelete: Boolean = false
        var remoteDeleteCallCount: Int = 0

        private val listeners = mutableListOf<suspend (activeSales: List<Sale>, removedIds: Set<String>, softDeletedIds: Set<String>) -> Unit>()

        fun registerSalesListener(
            listener: suspend (activeSales: List<Sale>, removedIds: Set<String>, softDeletedIds: Set<String>) -> Unit
        ) {
            listeners.add(listener)
        }

        fun gatewayForDevice(isOnline: () -> Boolean): SaleDeletionCloudGateway = object : SaleDeletionCloudGateway {
            override suspend fun deleteSaleRemote(
                saleId: String,
                itemIds: List<String>,
                ledgerEntryIds: List<String>,
                customerId: String,
                updatedCustomer: Customer?,
                publicBillToken: String,
                isHeld: Boolean
            ): Result<Unit> {
                if (!isOnline() || failNextDelete) {
                    return Result.failure(IllegalStateException("Offline or Firestore delete timeout"))
                }
                remoteDeleteCallCount++
                sales.remove(saleId)
                val itemIdsToDelete = (itemIds + saleItems.values.filter { it.saleId == saleId }.map { it.id }).toSet()
                itemIdsToDelete.forEach { saleItems.remove(it) }

                val ledgerIdsToDelete = (ledgerEntryIds + ledgerEntries.values.filter { it.referenceId == saleId }.map { it.id }).toSet()
                ledgerIdsToDelete.forEach { ledgerEntries.remove(it) }

                if (customerId.isNotBlank()) {
                    val mirror = publicLedger[customerId]
                    if (mirror != null) {
                        val mirrorIds = (ledgerIdsToDelete + mirror.values.filter { it.referenceId == saleId }.map { it.id }).toSet()
                        mirrorIds.forEach { mirror.remove(it) }
                    }
                }
                if (publicBillToken.isNotBlank()) {
                    publicBills.remove(publicBillToken)
                }
                if (updatedCustomer != null) {
                    customers[updatedCustomer.id] = updatedCustomer.copy(needsSync = false)
                }

                broadcastSalesSnapshot(removedIds = setOf(saleId))
                return Result.success(Unit)
            }
        }

        suspend fun broadcastSalesSnapshot(
            removedIds: Set<String> = emptySet(),
            softDeletedIds: Set<String> = emptySet()
        ) {
            val active = sales.values.filter { !it.isDeleted }
            val softDeleted = softDeletedIds + sales.values.filter { it.isDeleted }.map { it.id }
            for (listener in listeners) {
                listener(active, removedIds, softDeleted)
            }
        }
    }

    private fun seedSharedSale(
        cloud: FakeFirestoreCloud,
        deviceA: InMemoryDeviceStore,
        deviceB: InMemoryDeviceStore,
        saleId: String,
        token: String = "tok_$saleId"
    ) {
        val product = Product(
            id = "prod_rice",
            nameEn = "Miniket Rice",
            unitType = "kg",
            costPrice = 40.0,
            sellingPrice = 50.0,
            currentStock = 8.0, // 2 kg already deducted by sale
            needsSync = false
        )
        val customer = Customer(
            id = "cust_1",
            name = "Ramesh",
            phone = "9876543210",
            balance = 60.0, // ₹60 credit due from this sale
            needsSync = false
        )
        val sale = Sale(
            id = saleId,
            datetime = 1_765_500_000_000L,
            totalAmount = 100.0,
            finalAmount = 100.0,
            paymentMode = "CREDIT",
            customerId = customer.id,
            customerName = customer.name,
            receivedAmount = 40.0,
            dueAmount = 60.0,
            publicBillToken = token,
            needsSync = false
        )
        val item = SaleItem(
            id = "si_$saleId",
            saleId = saleId,
            productId = product.id,
            productNameEn = product.nameEn,
            unitType = "kg",
            quantity = 2.0,
            unitPrice = 50.0,
            costPrice = 40.0,
            subtotal = 100.0,
            totalCost = 80.0
        )
        val ledgerEntry = LedgerEntry(
            id = "le_$saleId",
            partyType = "CUSTOMER",
            partyId = customer.id,
            partyName = customer.name,
            type = "CREDIT",
            amount = 60.0,
            datetime = sale.datetime,
            note = "POS Bill $saleId",
            referenceId = saleId,
            needsSync = false
        )

        cloud.products[product.id] = product
        cloud.customers[customer.id] = customer
        cloud.sales[sale.id] = sale
        cloud.saleItems[item.id] = item
        cloud.ledgerEntries[ledgerEntry.id] = ledgerEntry
        cloud.publicLedger.getOrPut(customer.id) { linkedMapOf() }[ledgerEntry.id] = ledgerEntry
        cloud.publicBills[token] = saleId

        listOf(deviceA, deviceB).forEach { dev ->
            dev.products[product.id] = product
            dev.customers[customer.id] = customer
            dev.sales[sale.id] = sale
            dev.saleItems[item.id] = item
            dev.ledgerEntries[ledgerEntry.id] = ledgerEntry
        }
    }

    @Test
    fun deleteOnDeviceA_syncsToFirestoreAndRemovesFromDeviceB_reversingStockKhataAndPublicLedger() = runBlocking {
        val cloud = FakeFirestoreCloud()
        val deviceA = InMemoryDeviceStore()
        val deviceB = InMemoryDeviceStore()
        val saleId = "sale_multi_101"

        seedSharedSale(cloud, deviceA, deviceB, saleId)

        // Device B listens to live Firestore sales snapshots
        cloud.registerSalesListener { activeSales, removedIds, softDeletedIds ->
            SaleDeletionSyncCoordinator.reconcileRemoteSalesSnapshot(
                local = deviceB,
                activeRemoteSales = activeSales,
                removedSaleIds = removedIds,
                softDeletedSaleIds = softDeletedIds,
                isFromCache = false,
                windowStartMs = null,
                allowPrune = true
            )
        }

        // Pre-condition: Device B shows the sale
        assertEquals(1, deviceB.getActiveSales().size)
        assertEquals(1, deviceB.getActiveSaleItems().size)

        // Device A deletes the sale locally (soft-delete tombstone + stock/Khata reversal)
        val outcome = SaleDeletionSyncCoordinator.softDeleteLocallyAndReverse(
            local = deviceA,
            saleId = saleId,
            deletedAtMs = 1_765_500_050_000L
        )
        assertNotNull(outcome)
        // Hidden immediately from active queries on Device A, yet preserved as tombstone until cloud confirms
        assertTrue(deviceA.getActiveSales().isEmpty())
        assertTrue(deviceA.getActiveSaleItems().isEmpty())
        val tombstone = deviceA.getSaleIncludingDeleted(saleId)
        assertNotNull(tombstone)
        assertTrue(tombstone!!.isDeleted)
        assertEquals(1_765_500_050_000L, tombstone.deletedAt)
        assertTrue(tombstone.needsSync)

        // Stock restored (8 + 2 = 10 kg) and Customer Khata reversed (60 -> 0)
        assertEquals(10.0, deviceA.products["prod_rice"]!!.currentStock, 0.001)
        assertTrue(deviceA.products["prod_rice"]!!.needsSync)
        assertEquals(0.0, deviceA.customers["cust_1"]!!.balance, 0.001)
        assertTrue(deviceA.customers["cust_1"]!!.needsSync)
        assertTrue(deviceA.ledgerEntries.isEmpty())

        // Device A uploads deletion to Firestore
        val pushRes = SaleDeletionSyncCoordinator.pushSoftDeletedSaleAndConfirm(
            local = deviceA,
            cloud = cloud.gatewayForDevice { true },
            sale = outcome!!.sale,
            precomputedItemIds = outcome.itemIds,
            precomputedLedgerIds = outcome.ledgerEntryIds,
            precomputedUpdatedCustomer = outcome.updatedCustomer
        )
        assertTrue(pushRes.isSuccess)

        // Firestore docs (sale, sale_items, ledger_entries, public_ledger, public_bills) are gone and customer balance synced
        assertFalse(cloud.sales.containsKey(saleId))
        assertTrue(cloud.saleItems.isEmpty())
        assertTrue(cloud.ledgerEntries.isEmpty())
        assertTrue(cloud.publicLedger["cust_1"].orEmpty().isEmpty())
        assertTrue(cloud.publicBills.isEmpty())
        assertEquals(0.0, cloud.customers["cust_1"]!!.balance, 0.001)

        // Device A purged its tombstone ONLY after confirmation
        assertNull(deviceA.getSaleIncludingDeleted(saleId))
        assertTrue(deviceA.saleItems.isEmpty())
        assertFalse(deviceA.customers["cust_1"]!!.needsSync)

        // Device B no longer shows the deleted sale or its items, and did NOT re-upload or queue soft-deletes
        assertTrue(deviceB.getActiveSales().isEmpty())
        assertNull(deviceB.getSaleIncludingDeleted(saleId))
        assertTrue(deviceB.saleItems.isEmpty())
        assertEquals(0, deviceB.softDeleteCalls)
        assertTrue(deviceB.getDeletedSalesNeedingSync().isEmpty())
        assertTrue(deviceB.fromSyncSaleDeleteCalls > 0)
        assertEquals(1, cloud.remoteDeleteCallCount)
    }

    @Test
    fun deviceB_removesSaleWhenRemoteDocHasIsDeletedTrue_withoutReuploading() = runBlocking {
        val cloud = FakeFirestoreCloud()
        val deviceA = InMemoryDeviceStore()
        val deviceB = InMemoryDeviceStore()
        val saleId = "sale_soft_flag_202"

        seedSharedSale(cloud, deviceA, deviceB, saleId)

        // Simulate remote doc carrying isDeleted = true
        val remoteDeleted = cloud.sales[saleId]!!.copy(isDeleted = true, deletedAt = 1_765_500_099_000L)
        cloud.sales[saleId] = remoteDeleted

        val result = SaleDeletionSyncCoordinator.reconcileRemoteSalesSnapshot(
            local = deviceB,
            activeRemoteSales = emptyList(),
            removedSaleIds = emptySet(),
            softDeletedSaleIds = setOf(saleId),
            isFromCache = false,
            windowStartMs = null,
            allowPrune = true
        )

        assertTrue(saleId in result.removedViaSyncIds)
        assertNull(deviceB.getSaleIncludingDeleted(saleId))
        assertTrue(deviceB.getActiveSales().isEmpty())
        assertTrue(deviceB.saleItems.isEmpty())
        assertEquals(0, deviceB.softDeleteCalls)
        assertTrue(deviceB.getDeletedSalesNeedingSync().isEmpty())
    }

    @Test
    fun deleteOfflineOnDeviceA_queuesTombstoneAndSyncsOnReconnect_removingFromDeviceB() = runBlocking {
        val cloud = FakeFirestoreCloud()
        val deviceA = InMemoryDeviceStore()
        val deviceB = InMemoryDeviceStore()
        val saleId = "sale_offline_303"
        var deviceAOnline = false

        seedSharedSale(cloud, deviceA, deviceB, saleId)

        cloud.registerSalesListener { activeSales, removedIds, softDeletedIds ->
            SaleDeletionSyncCoordinator.reconcileRemoteSalesSnapshot(
                local = deviceB,
                activeRemoteSales = activeSales,
                removedSaleIds = removedIds,
                softDeletedSaleIds = softDeletedIds,
                isFromCache = false,
                windowStartMs = null,
                allowPrune = true
            )
        }

        // 1. Device A deletes while OFFLINE
        val outcome = SaleDeletionSyncCoordinator.softDeleteLocallyAndReverse(
            local = deviceA,
            saleId = saleId,
            deletedAtMs = 1_765_500_120_000L
        )
        assertNotNull(outcome)

        // Attempt upload while offline -> must fail and preserve tombstone in Room
        val offlineRes = SaleDeletionSyncCoordinator.flushPendingDeletedSales(
            local = deviceA,
            cloud = cloud.gatewayForDevice { deviceAOnline }
        )
        assertEquals(saleId, offlineRes.failedSaleId)
        assertNotNull(deviceA.getSaleIncludingDeleted(saleId))
        assertTrue(deviceA.getSaleIncludingDeleted(saleId)!!.isDeleted)
        assertTrue(deviceA.getSaleIncludingDeleted(saleId)!!.needsSync)
        assertTrue(deviceA.getActiveSales().isEmpty())

        // Stale cache snapshot while offline must NOT resurrect the deleted sale or drop tombstone
        SaleDeletionSyncCoordinator.reconcileRemoteSalesSnapshot(
            local = deviceA,
            activeRemoteSales = cloud.sales.values.toList(),
            removedSaleIds = emptySet(),
            softDeletedSaleIds = emptySet(),
            isFromCache = true,
            windowStartMs = null,
            allowPrune = true
        )
        assertTrue(deviceA.getActiveSales().isEmpty())
        assertTrue(deviceA.getSaleIncludingDeleted(saleId)!!.isDeleted)
        assertTrue(deviceA.getSaleIncludingDeleted(saleId)!!.needsSync)
        // Device B still shows it until Device A comes back online
        assertEquals(1, deviceB.getActiveSales().size)

        // 2. Device A reconnects and flushes pending deletions
        deviceAOnline = true
        val reconnectRes = SaleDeletionSyncCoordinator.flushPendingDeletedSales(
            local = deviceA,
            cloud = cloud.gatewayForDevice { deviceAOnline }
        )
        assertNull(reconnectRes.failure)
        assertEquals(listOf(saleId), reconnectRes.confirmedIds)

        // Local tombstone purged on Device A, cloud cleaned up, Device B no longer shows sale
        assertNull(deviceA.getSaleIncludingDeleted(saleId))
        assertFalse(cloud.sales.containsKey(saleId))
        assertTrue(cloud.publicLedger["cust_1"].orEmpty().isEmpty())
        assertTrue(deviceB.getActiveSales().isEmpty())
        assertNull(deviceB.getSaleIncludingDeleted(saleId))
        assertTrue(deviceB.saleItems.isEmpty())
        assertEquals(0, deviceB.softDeleteCalls)
    }

    @Test
    fun firestoreDeleteFailure_preservesLocalTombstoneUntilNextRetrySucceeds() = runBlocking {
        val cloud = FakeFirestoreCloud()
        val deviceA = InMemoryDeviceStore()
        val deviceB = InMemoryDeviceStore()
        val saleId = "sale_retry_404"

        seedSharedSale(cloud, deviceA, deviceB, saleId)
        cloud.failNextDelete = true

        SaleDeletionSyncCoordinator.softDeleteLocallyAndReverse(
            local = deviceA,
            saleId = saleId,
            deletedAtMs = 1_765_500_200_000L
        )

        val firstAttempt = SaleDeletionSyncCoordinator.flushPendingDeletedSales(
            local = deviceA,
            cloud = cloud.gatewayForDevice { true }
        )
        assertNotNull(firstAttempt.failure)
        assertNotNull(deviceA.getSaleIncludingDeleted(saleId))
        assertTrue(deviceA.getSaleIncludingDeleted(saleId)!!.needsSync)

        // Retry after transient failure recovers
        cloud.failNextDelete = false
        val secondAttempt = SaleDeletionSyncCoordinator.flushPendingDeletedSales(
            local = deviceA,
            cloud = cloud.gatewayForDevice { true }
        )
        assertNull(secondAttempt.failure)
        assertEquals(listOf(saleId), secondAttempt.confirmedIds)
        assertNull(deviceA.getSaleIncludingDeleted(saleId))
        assertFalse(cloud.sales.containsKey(saleId))
    }
}
