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

class IncrementalSyncEngineTest {

    @Test
    fun queryPlan_initialSeedRunsOnceThenSwitchesToIncrementalWatermark() {
        val now = 1_765_000_000_000L

        // First install: no watermark, initialSeedDone = false -> initial seed with 30-day sales bound
        val firstInstallProducts = IncrementalSyncWatermarkLogic.buildQueryPlan(
            collection = IncrementalSyncWatermarkLogic.SyncCollection.PRODUCTS,
            storedWatermarkMs = 0L,
            initialSeedDone = false,
            anchoredSalesWindowStartMs = 0L,
            nowMs = now
        )
        assertTrue(firstInstallProducts.requiresInitialSeed)
        assertNull(firstInstallProducts.initialSeedSinceMs)
        assertEquals(0L, firstInstallProducts.storedWatermarkMs)

        val firstInstallSales = IncrementalSyncWatermarkLogic.buildQueryPlan(
            collection = IncrementalSyncWatermarkLogic.SyncCollection.SALES,
            storedWatermarkMs = 0L,
            initialSeedDone = false,
            anchoredSalesWindowStartMs = 0L,
            nowMs = now
        )
        assertTrue(firstInstallSales.requiresInitialSeed)
        assertNotNull(firstInstallSales.initialSeedSinceMs)
        assertTrue((now - firstInstallSales.initialSeedSinceMs!!) >= IncrementalSyncWatermarkLogic.THIRTY_DAYS_MS)

        // Seed watermark uses max observed updatedAt or fallback (now - 60s)
        val seedWmEmpty = IncrementalSyncWatermarkLogic.computeSeedWatermark(now, emptyList())
        assertEquals(now - IncrementalSyncWatermarkLogic.CLOCK_SKEW_GRACE_MS, seedWmEmpty)

        val seedWmObserved = IncrementalSyncWatermarkLogic.computeSeedWatermark(now, listOf(now - 5_000L, now + 2_000L))
        assertEquals(now + 2_000L, seedWmObserved)

        // Subsequent launch: initialSeedDone = true & watermark > 0 -> incremental updatedAt > watermark
        val deltaPlan = IncrementalSyncWatermarkLogic.buildQueryPlan(
            collection = IncrementalSyncWatermarkLogic.SyncCollection.SALES,
            storedWatermarkMs = seedWmObserved,
            initialSeedDone = true,
            anchoredSalesWindowStartMs = firstInstallSales.initialSeedSinceMs!!,
            nowMs = now + 60_000L
        )
        assertFalse(deltaPlan.requiresInitialSeed)
        assertEquals(seedWmObserved, deltaPlan.storedWatermarkMs)

        // Watermark advances monotonically and never moves backwards
        val advanced = IncrementalSyncWatermarkLogic.advanceWatermark(seedWmObserved, listOf(seedWmObserved - 500L, seedWmObserved + 15_000L))
        assertEquals(seedWmObserved + 15_000L, advanced)
        val unchanged = IncrementalSyncWatermarkLogic.advanceWatermark(advanced, listOf(advanced - 1_000L))
        assertEquals(advanced, unchanged)
    }

    @Test
    fun anchoredSalesWindow_staysStableSameDayAndReanchorsNextDay() {
        val dayMs = 24L * 60L * 60L * 1000L
        val morning = dayMs * 20_400L + 9L * 60L * 60L * 1000L
        val eveningSameDay = morning + 10L * 60L * 60L * 1000L
        val nextDay = morning + dayMs

        val (anchorMorning, changedInitial) = IncrementalSyncWatermarkLogic.resolveAnchoredWindowStartMs(0L, morning)
        assertTrue(changedInitial)

        val (anchorEvening, changedSameDay) = IncrementalSyncWatermarkLogic.resolveAnchoredWindowStartMs(anchorMorning, eveningSameDay)
        assertFalse(changedSameDay)
        assertEquals(anchorMorning, anchorEvening)

        val (anchorNextDay, changedNextDay) = IncrementalSyncWatermarkLogic.resolveAnchoredWindowStartMs(anchorMorning, nextDay)
        assertTrue(changedNextDay)
        assertEquals(anchorMorning + dayMs, anchorNextDay)
    }

    @Test
    fun queryPlan_coversHistoricalAndOperationalDeltaCollections() {
        val now = 1_765_000_000_000L
        val deltaCollections = listOf(
            IncrementalSyncWatermarkLogic.SyncCollection.PRODUCT_BATCHES,
            IncrementalSyncWatermarkLogic.SyncCollection.SUPPLIERS,
            IncrementalSyncWatermarkLogic.SyncCollection.EXPENSES,
            IncrementalSyncWatermarkLogic.SyncCollection.PURCHASES,
            IncrementalSyncWatermarkLogic.SyncCollection.SALE_RETURNS,
            IncrementalSyncWatermarkLogic.SyncCollection.STOCK_OUT_ENTRIES,
            IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEES,
            IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEE_ATTENDANCE,
            IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEE_SALARY_DUES,
            IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEE_SALARY_PAYMENTS,
            IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEE_ADVANCES
        )

        for (col in deltaCollections) {
            val initialPlan = IncrementalSyncWatermarkLogic.buildQueryPlan(
                collection = col,
                storedWatermarkMs = 0L,
                initialSeedDone = false,
                anchoredSalesWindowStartMs = 0L,
                nowMs = now
            )
            assertTrue("Expected initial seed for ${col.firestoreName}", initialPlan.requiresInitialSeed)
            assertNull(initialPlan.initialSeedSinceMs)

            val deltaPlan = IncrementalSyncWatermarkLogic.buildQueryPlan(
                collection = col,
                storedWatermarkMs = now - 5_000L,
                initialSeedDone = true,
                anchoredSalesWindowStartMs = 0L,
                nowMs = now
            )
            assertFalse("Expected incremental delta after seed for ${col.firestoreName}", deltaPlan.requiresInitialSeed)
            val queryAfter = IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                storedWatermarkMs = deltaPlan.storedWatermarkMs,
                serverNowMs = now
            )
            assertEquals(now - 5_000L - IncrementalSyncWatermarkLogic.INCREMENTAL_LOOKBACK_MS, queryAfter)
        }
    }

    @Test
    fun salesWatermark_repairsFutureSkewAndAppliesLookbackOverlap() {
        val serverNow = 1_765_000_000_000L
        val skewedStoredWm = serverNow + 10L * 60L * 1000L

        assertTrue(
            IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                storedWatermarkMs = skewedStoredWm,
                serverNowMs = serverNow
            )
        )

        val repaired = IncrementalSyncWatermarkLogic.computeRepairedWatermark(
            serverNowMs = serverNow,
            observedUpdatedAtMs = listOf(serverNow - 15_000L, skewedStoredWm)
        )
        assertEquals(serverNow - 15_000L, repaired)

        val queryAfterRepaired = IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
            storedWatermarkMs = repaired,
            serverNowMs = serverNow
        )
        assertEquals(
            serverNow - 15_000L - IncrementalSyncWatermarkLogic.INCREMENTAL_LOOKBACK_MS,
            queryAfterRepaired
        )

        // Even if stored watermark was skewed when passed straight in, helper clamps to serverNow - lookback
        val queryAfterSkewed = IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
            storedWatermarkMs = skewedStoredWm,
            serverNowMs = serverNow
        )
        assertEquals(
            serverNow - IncrementalSyncWatermarkLogic.INCREMENTAL_LOOKBACK_MS,
            queryAfterSkewed
        )

        // Monotonic advance ignores future-skewed remote timestamps when serverNowMs is provided
        val advanced = IncrementalSyncWatermarkLogic.advanceWatermark(
            currentWatermarkMs = repaired,
            observedUpdatedAtMs = listOf(serverNow - 5_000L, skewedStoredWm),
            serverNowMs = serverNow
        )
        assertEquals(serverNow - 5_000L, advanced)
    }

    @Test
    fun singletonListenerGuard_startsOncePerScopeAndIgnoresScreenChangesAndResume() {
        val guard = SingletonListenerGuard()
        val scopeOwner = "owner@store.com|db-main"
        val scopeOther = "staff@store.com|db-main"

        val d1 = guard.acquire(scopeOwner, isActuallyRunning = false)
        assertTrue(d1 is SingletonListenerGuard.AcquireDecision.StartNew)
        assertEquals(1, (d1 as SingletonListenerGuard.AcquireDecision.StartNew).startCountForScope)

        // Repeated calls across screen navigation / resume / recomposition MUST return AlreadyActive
        repeat(10) {
            val dRepeat = guard.acquire(scopeOwner, isActuallyRunning = true)
            assertTrue(dRepeat is SingletonListenerGuard.AcquireDecision.AlreadyActive)
        }
        assertEquals(1, guard.startCount(scopeOwner))

        // Only explicit forceRestart or auth scope switch starts again
        val dAuthSwitch = guard.acquire(scopeOther, isActuallyRunning = true)
        assertTrue(dAuthSwitch is SingletonListenerGuard.AcquireDecision.StartNew)
        assertEquals(1, guard.startCount(scopeOther))

        val dForce = guard.acquire(scopeOther, isActuallyRunning = true, forceRestart = true)
        assertTrue(dForce is SingletonListenerGuard.AcquireDecision.StartNew)
        assertEquals(2, guard.startCount(scopeOther))
    }

    @Test
    fun incrementalDeltaReconcile_neverPrunesUntouchedSalesAndPropagatesTombstones() = runBlocking {
        val fakeStore = InMemorySaleStore()
        val olderSale = Sale(id = "sale-older-1", datetime = 1_000L, totalAmount = 150.0, finalAmount = 150.0, needsSync = false)
        val activeSale = Sale(id = "sale-active-2", datetime = 2_000L, totalAmount = 80.0, finalAmount = 80.0, needsSync = false)
        val deletedByRemote = Sale(id = "sale-remote-del-3", datetime = 3_000L, totalAmount = 50.0, finalAmount = 50.0, needsSync = false)

        fakeStore.sales[olderSale.id] = olderSale
        fakeStore.sales[activeSale.id] = activeSale
        fakeStore.sales[deletedByRemote.id] = deletedByRemote

        // Incremental delta snapshot arrives with ONLY 1 new sale + 1 soft-delete tombstone (allowPrune = false)
        val deltaSale = Sale(id = "sale-delta-4", datetime = 4_000L, totalAmount = 200.0, finalAmount = 200.0)
        val tombstone = Sale(id = deletedByRemote.id, datetime = 3_000L, isDeleted = true, deletedAt = 5_000L)

        val result = SaleDeletionSyncCoordinator.reconcileRemoteSalesSnapshot(
            local = fakeStore,
            activeRemoteSales = listOf(deltaSale),
            softDeletedSaleIds = setOf(tombstone.id),
            isFromCache = false,
            windowStartMs = null,
            allowPrune = false
        )

        // Untouched olderSale and activeSale MUST remain intact (no wipe on incremental delta!)
        assertTrue(fakeStore.sales.containsKey(olderSale.id))
        assertTrue(fakeStore.sales.containsKey(activeSale.id))
        // New delta sale inserted with needsSync = false
        assertTrue(fakeStore.sales.containsKey(deltaSale.id))
        assertFalse(fakeStore.sales[deltaSale.id]!!.needsSync)
        // Tombstone deleted locally via FromSync
        assertFalse(fakeStore.sales.containsKey(deletedByRemote.id))
        assertTrue(deletedByRemote.id in result.removedViaSyncIds)
    }

    @Test
    fun softDeleteLocally_staysTombstonedOfflineAndPurgesOnlyAfterCloudConfirms() = runBlocking {
        val fakeStore = InMemorySaleStore()
        val sale = Sale(
            id = "sale-offline-del",
            datetime = 10_000L,
            totalAmount = 100.0,
            finalAmount = 100.0,
            paymentMode = "CASH",
            needsSync = false
        )
        fakeStore.sales[sale.id] = sale
        fakeStore.items.add(SaleItem(id = "si-1", saleId = sale.id, productId = "p1", productNameEn = "Item", unitType = "piece", quantity = 2.0, unitPrice = 50.0, subtotal = 100.0))
        fakeStore.products["p1"] = Product(id = "p1", nameEn = "Item", unitType = "piece", costPrice = 30.0, sellingPrice = 50.0, currentStock = 5.0)

        val outcome = SaleDeletionSyncCoordinator.softDeleteLocallyAndReverse(
            local = fakeStore,
            saleId = sale.id,
            deletedAtMs = 12_000L
        )
        assertNotNull(outcome)
        // Stock restored immediately & sale marked soft-deleted tombstone needing sync
        assertEquals(7.0, fakeStore.products["p1"]!!.currentStock, 0.001)
        assertNull(fakeStore.getActiveSale(sale.id))
        val tombstone = fakeStore.getSaleIncludingDeleted(sale.id)!!
        assertTrue(tombstone.isDeleted)
        assertTrue(tombstone.needsSync)

        // Cached listener echo must NOT prematurely wipe local tombstone before server confirmation
        SaleDeletionSyncCoordinator.reconcileRemoteSalesSnapshot(
            local = fakeStore,
            activeRemoteSales = emptyList(),
            softDeletedSaleIds = setOf(sale.id),
            isFromCache = true,
            allowPrune = false
        )
        assertNotNull(fakeStore.getSaleIncludingDeleted(sale.id))

        // Cloud confirms -> tombstone purged locally
        val flushRes = SaleDeletionSyncCoordinator.flushPendingDeletedSales(
            local = fakeStore,
            cloud = object : SaleDeletionCloudGateway {
                override suspend fun deleteSaleRemote(
                    saleId: String,
                    itemIds: List<String>,
                    ledgerEntryIds: List<String>,
                    customerId: String,
                    updatedCustomer: Customer?,
                    publicBillToken: String,
                    isHeld: Boolean
                ): Result<Unit> = Result.success(Unit)
            }
        )
        assertEquals(listOf(sale.id), flushRes.confirmedIds)
        assertNull(fakeStore.getSaleIncludingDeleted(sale.id))
    }

    private class InMemorySaleStore : SaleDeletionLocalStore {
        val sales = linkedMapOf<String, Sale>()
        val items = mutableListOf<SaleItem>()
        val ledger = mutableListOf<LedgerEntry>()
        val products = linkedMapOf<String, Product>()
        val customers = linkedMapOf<String, Customer>()

        override suspend fun getActiveSale(saleId: String): Sale? =
            sales[saleId]?.takeIf { !it.isDeleted }

        override suspend fun getSaleIncludingDeleted(saleId: String): Sale? = sales[saleId]

        override suspend fun getItemsForSaleIncludingDeleted(saleId: String): List<SaleItem> =
            items.filter { it.saleId == saleId }

        override suspend fun getLedgerEntriesByReferenceId(saleId: String): List<LedgerEntry> =
            ledger.filter { it.referenceId == saleId && !it.isDeleted }

        override suspend fun getLedgerEntriesForParty(partyId: String): List<LedgerEntry> =
            ledger.filter { it.partyId == partyId && !it.isDeleted }

        override suspend fun getProductById(productId: String): Product? = products[productId]

        override suspend fun getCustomerById(customerId: String): Customer? = customers[customerId]

        override suspend fun getDeletedSalesNeedingSync(): List<Sale> =
            sales.values.filter { it.isDeleted && it.needsSync }

        override suspend fun getDeletedSaleIds(): Set<String> =
            sales.values.filter { it.isDeleted }.map { it.id }.toSet()

        override suspend fun getSyncedNonHeldSaleIds(windowStartMs: Long?): List<String> =
            sales.values.filter { !it.isDeleted && !it.needsSync && !it.isHeld && (windowStartMs == null || it.datetime >= windowStartMs) }
                .map { it.id }

        override suspend fun getCompletedSalesNeedingSyncIds(): Set<String> =
            sales.values.filter { !it.isDeleted && it.needsSync && !it.isHeld }.map { it.id }.toSet()

        override suspend fun getHeldSaleIds(): Set<String> =
            sales.values.filter { !it.isDeleted && it.isHeld }.map { it.id }.toSet()

        override suspend fun getAllSaleItems(): List<SaleItem> = items.toList()

        override suspend fun upsertProduct(product: Product) {
            products[product.id] = product
        }

        override suspend fun upsertCustomer(customer: Customer) {
            customers[customer.id] = customer
        }

        override suspend fun deleteLedgerEntriesByReferenceId(saleId: String) {
            ledger.removeAll { it.referenceId == saleId }
        }

        override suspend fun softDeleteSale(saleId: String, deletedAt: Long) {
            val cur = sales[saleId] ?: return
            sales[saleId] = cur.copy(isDeleted = true, deletedAt = deletedAt, needsSync = true)
        }

        override suspend fun insertSalesFromSync(sales: List<Sale>) {
            sales.forEach { this.sales[it.id] = it }
        }

        override suspend fun deleteSaleFromSync(saleId: String) {
            sales.remove(saleId)
        }

        override suspend fun deleteSalesByIdsFromSync(saleIds: List<String>) {
            saleIds.forEach { sales.remove(it) }
        }

        override suspend fun deleteItemsForSaleFromSync(saleId: String) {
            items.removeAll { it.saleId == saleId }
        }

        override suspend fun deleteSaleItemsByIdsFromSync(itemIds: List<String>) {
            items.removeAll { it.id in itemIds }
        }

        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }
}
