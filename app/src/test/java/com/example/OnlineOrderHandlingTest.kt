package com.example

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.repository.OnlineOrderCloudBatchCommitter
import com.example.data.repository.OnlineOrderCompletionProcessor
import com.example.data.repository.OnlineOrderLocalStore
import com.example.data.store.DataStoreOnlineOrderAlertStorage
import com.example.data.store.OnlineOrderAlertTracker
import com.example.util.BengaliReceiptTranslator
import com.example.util.KhataLinkHelper
import com.example.util.OnlineOrderAlertNotifier
import com.example.util.OnlineOrderCompletionPlan
import com.example.util.OnlineOrderSaleHelper
import com.example.util.PnlCalculations
import com.example.util.PosCreditSaleLogic
import com.example.util.ThermalPrintingService
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OnlineOrderHandlingTest {

    private class InMemoryOnlineOrderLocalStore : OnlineOrderLocalStore {
        val sales = ConcurrentHashMap<String, Sale>()
        val saleItems = ConcurrentHashMap<String, MutableList<SaleItem>>()
        val products = ConcurrentHashMap<String, Product>()
        val customers = ConcurrentHashMap<String, Customer>()
        val ledgerEntries = ConcurrentHashMap<String, LedgerEntry>()

        override suspend fun getSaleById(saleId: String): Sale? = sales[saleId]

        override suspend fun getItemsForSaleSync(saleId: String): List<SaleItem> =
            saleItems[saleId]?.toList().orEmpty()

        override suspend fun getProductById(productId: String): Product? = products[productId]

        override suspend fun getCustomerById(customerId: String): Customer? = customers[customerId]

        override suspend fun getLedgerEntriesForPartySync(partyId: String): List<LedgerEntry> =
            ledgerEntries.values.filter { it.partyId == partyId }

        override suspend fun commitPlanLocally(plan: OnlineOrderCompletionPlan) {
            sales[plan.sale.id] = plan.sale
            saleItems[plan.sale.id] = plan.saleItems.toMutableList()
            plan.updatedProducts.forEach { products[it.id] = it }
            plan.ledgerEntry?.let { ledgerEntries[it.id] = it }
            plan.updatedCustomer?.let { customers[it.id] = it }
        }

        override suspend fun markPlanSynced(plan: OnlineOrderCompletionPlan) {
            sales[plan.sale.id] = plan.sale.copy(needsSync = false)
            plan.updatedProducts.forEach { products[it.id] = it.copy(needsSync = false) }
            plan.ledgerEntry?.let { ledgerEntries[it.id] = it.copy(needsSync = false) }
            plan.updatedCustomer?.let { customers[it.id] = it.copy(needsSync = false) }
        }

        override suspend fun rollbackPlanLocally(plan: OnlineOrderCompletionPlan) {
            sales.remove(plan.sale.id)
            saleItems.remove(plan.sale.id)
            plan.originalProducts.forEach { products[it.id] = it }
            plan.ledgerEntry?.let { ledgerEntries.remove(it.id) }
            plan.originalCustomer?.let { customers[it.id] = it }
        }
    }

    private lateinit var store: InMemoryOnlineOrderLocalStore

    @Before
    fun setUp() {
        store = InMemoryOnlineOrderLocalStore()
    }

    private fun sampleBiscuitProduct(stock: Double = 100.0): Product = Product(
        id = "prod_parle_g",
        nameEn = "Parle-G Biscuit",
        nameBn = "পার্লে-জি বিস্কুট",
        category = "Snacks",
        unitType = "packet",
        costPrice = 8.0,
        sellingPrice = 10.0,
        mrp = 10.0,
        currentStock = stock,
        secondaryUnitType = "box",
        secondaryUnitRatio = 24.0,
        boxPrice = 220.0,
        boxMrp = 240.0,
        isOnlineVisible = true
    )

    private fun sampleSugarProduct(stockKg: Double = 10.0): Product = Product(
        id = "prod_sugar",
        nameEn = "Loose Sugar",
        nameBn = "চিনি",
        category = "Staples",
        unitType = "kg",
        costPrice = 40.0,
        sellingPrice = 48.0,
        mrp = 50.0,
        currentStock = stockKg,
        isOnlineVisible = true
    )

    private fun sampleOrder(
        id: String = "ord_101",
        orderNumber: String = "KMVS-101",
        status: String = "ACCEPTED",
        customerId: String = "web_uid_1",
        items: List<OnlineOrderItem> = listOf(
            OnlineOrderItem(
                productId = "prod_parle_g",
                nameEn = "Parle-G Biscuit",
                nameBn = "পার্লে-জি বিস্কুট",
                unitType = "box",
                quantity = 2.0,
                unitPrice = 220.0,
                subtotal = 440.0
            ),
            OnlineOrderItem(
                productId = "prod_sugar",
                nameEn = "Loose Sugar",
                nameBn = "চিনি",
                unitType = "g",
                quantity = 500.0,
                unitPrice = 0.048,
                subtotal = 24.0
            )
        ),
        totalAmount: Double = 464.0
    ): OnlineOrder = OnlineOrder(
        id = id,
        orderNumber = orderNumber,
        customerId = customerId,
        customerName = "Ramesh Das",
        customerPhone = "9876543210",
        status = status,
        orderType = "PICKUP",
        paymentMode = "CASH",
        paymentStatus = "PENDING",
        totalAmount = totalAmount,
        items = items,
        createdAt = 1_700_000_000_000L
    )

    @Test
    fun completeOrder_deductsStockOnceWithPackAndGramConversion_andCalculatesProfit(): Unit = runBlocking {
        val biscuit = sampleBiscuitProduct(100.0)
        val sugar = sampleSugarProduct(10.0)
        store.products[biscuit.id] = biscuit
        store.products[sugar.id] = sugar

        val capturedPlans = mutableListOf<OnlineOrderCompletionPlan>()
        val processor = OnlineOrderCompletionProcessor(
            localStore = store,
            cloudBatchCommitter = OnlineOrderCloudBatchCommitter { plan, _ ->
                capturedPlans.add(plan)
                Result.success(Unit)
            }
        )

        val order = sampleOrder()
        val result = processor.completeOrder(
            order = order,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CASH,
            selectedCustomer = null,
            staffName = "Counter Staff",
            nowMs = 1_700_000_500_000L
        )

        assertTrue("Completion should succeed", result.isSuccess)
        val completed = result.getOrThrow()
        assertFalse(completed.alreadyCompleted)

        // Stock deducted honoring pack/unit conversion:
        // 2 box * 24 packet/box = 48 packets -> 100 - 48 = 52 packets
        // 500 g = 0.5 kg -> 10 - 0.5 = 9.5 kg
        assertEquals(52.0, store.products["prod_parle_g"]!!.currentStock, 0.001)
        assertEquals(9.5, store.products["prod_sugar"]!!.currentStock, 0.001)

        // Profit & Cost calculation:
        // Biscuit cost: 2 boxes * (8.0 * 24) = 384.0
        // Sugar cost: 500 g * (40.0 / 1000) = 20.0 -> totalCost = 404.0, grossProfit = 464 - 404 = 60.0
        assertEquals(404.0, completed.totalCost, 0.01)
        assertEquals(60.0, completed.grossProfit, 0.01)

        // Sale & SaleItems persisted as normal POS sale tagged "Online order #KMVS-101"
        val savedSale = store.sales[OnlineOrderSaleHelper.deterministicSaleId(order.id)]
        assertNotNull(savedSale)
        assertEquals("Online order #KMVS-101", savedSale!!.notes)
        assertTrue(PnlCalculations.isOnlineSale(savedSale))
        assertEquals("CASH", savedSale.paymentMode)
        assertEquals(464.0, savedSale.finalAmount, 0.01)
        assertEquals(464.0, savedSale.receivedAmount, 0.01)
        assertEquals(0.0, savedSale.dueAmount, 0.01)
        assertFalse(savedSale.needsSync)

        val savedItems = store.saleItems[savedSale.id].orEmpty()
        assertEquals(2, savedItems.size)

        // Single atomic cloud batch invoked once with order_refs & completedOrderCount increment
        assertEquals(1, capturedPlans.size)
        assertEquals("KMVS-101", capturedPlans.single().orderRefId)
        assertEquals("PAID", capturedPlans.single().orderPaymentStatus)
        assertTrue(capturedPlans.single().shouldIncrementCompletedOrderCount)
    }

    @Test
    fun completeOrder_isIdempotentByOrderId_acrossConcurrentAndSequentialDoubleTaps(): Unit = runBlocking {
        val biscuit = sampleBiscuitProduct(100.0)
        val sugar = sampleSugarProduct(10.0)
        store.products[biscuit.id] = biscuit
        store.products[sugar.id] = sugar

        val cloudCommitCount = AtomicInteger(0)
        val processor = OnlineOrderCompletionProcessor(
            localStore = store,
            cloudBatchCommitter = OnlineOrderCloudBatchCommitter { _, _ ->
                delay(60)
                cloudCommitCount.incrementAndGet()
                Result.success(Unit)
            }
        )

        val order = sampleOrder(id = "ord_double_tap", orderNumber = "KMVS-202")

        // Simulate concurrent double-tap
        val concurrentResults = listOf(
            async { processor.completeOrder(order, PosCreditSaleLogic.PAYMENT_MODE_UPI, null) },
            async { processor.completeOrder(order, PosCreditSaleLogic.PAYMENT_MODE_UPI, null) }
        ).awaitAll()

        assertEquals(1, cloudCommitCount.get())
        assertTrue(concurrentResults.any { it.isSuccess && !it.getOrThrow().alreadyCompleted })

        // Simulate subsequent retry tap after completion finished
        val secondTap = processor.completeOrder(order, PosCreditSaleLogic.PAYMENT_MODE_UPI, null)
        assertTrue(secondTap.isSuccess)
        assertTrue(secondTap.getOrThrow().alreadyCompleted)

        // Stock still deducted only ONCE, cloud batch committed only ONCE, only 1 Sale row
        assertEquals(1, cloudCommitCount.get())
        assertEquals(52.0, store.products["prod_parle_g"]!!.currentStock, 0.001)
        assertEquals(9.5, store.products["prod_sugar"]!!.currentStock, 0.001)
        val saleId = OnlineOrderSaleHelper.deterministicSaleId(order.id)
        assertEquals(1, store.sales.size)
        assertNotNull(store.sales[saleId])
        assertEquals(2, store.saleItems[saleId].orEmpty().size)
    }

    @Test
    fun completeOrder_onCredit_createsLedgerEntryUpdatesBalanceAndPublicLedgerMirror(): Unit = runBlocking {
        val biscuit = sampleBiscuitProduct(50.0)
        store.products[biscuit.id] = biscuit
        val existingCustomer = Customer(
            id = "cust_ramesh",
            name = "Ramesh Das",
            phone = "9876543210",
            balance = 150.0,
            creditLimit = 2000.0
        )
        store.customers[existingCustomer.id] = existingCustomer
        store.ledgerEntries["prior_credit_1"] = LedgerEntry(
            id = "prior_credit_1",
            partyType = "CUSTOMER",
            partyId = existingCustomer.id,
            partyName = existingCustomer.name,
            type = "SALE_CREDIT",
            amount = 150.0,
            datetime = 1_699_000_000_000L,
            note = "Earlier bill"
        )

        var committedPlan: OnlineOrderCompletionPlan? = null
        val processor = OnlineOrderCompletionProcessor(
            localStore = store,
            cloudBatchCommitter = OnlineOrderCloudBatchCommitter { plan, _ ->
                committedPlan = plan
                Result.success(Unit)
            }
        )

        val creditOrder = sampleOrder(
            id = "ord_credit_1",
            orderNumber = "KMVS-303",
            items = listOf(
                OnlineOrderItem(
                    productId = "prod_parle_g",
                    nameEn = "Parle-G Biscuit",
                    nameBn = "পার্লে-জি বিস্কুট",
                    unitType = "packet",
                    quantity = 5.0,
                    unitPrice = 10.0,
                    subtotal = 50.0
                )
            ),
            totalAmount = 50.0
        )

        // Attempting Credit without a Khata customer must fail without touching stock
        val missingCustomerRes = processor.completeOrder(
            order = creditOrder,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT,
            selectedCustomer = null
        )
        assertTrue(missingCustomerRes.isFailure)
        assertEquals(50.0, store.products["prod_parle_g"]!!.currentStock, 0.001)
        assertNull(store.sales[OnlineOrderSaleHelper.deterministicSaleId(creditOrder.id)])

        // Completing Credit with Khata customer succeeds atomically
        val res = processor.completeOrder(
            order = creditOrder,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT,
            selectedCustomer = existingCustomer
        )
        assertTrue(res.isSuccess)

        val plan = committedPlan!!
        assertNotNull(plan.ledgerEntry)
        assertEquals("SALE_CREDIT", plan.ledgerEntry!!.type)
        assertEquals("CUSTOMER", plan.ledgerEntry!!.partyType)
        assertEquals(existingCustomer.id, plan.ledgerEntry!!.partyId)
        assertEquals(50.0, plan.ledgerEntry!!.amount, 0.01)
        assertEquals(OnlineOrderSaleHelper.deterministicSaleId(creditOrder.id), plan.ledgerEntry!!.referenceId)
        assertTrue(
            "Credit ledger entry must qualify for customers/{id}/public_ledger mirror",
            KhataLinkHelper.isCustomerLedgerEntry(plan.ledgerEntry!!)
        )
        assertEquals("CREDIT", plan.orderPaymentStatus)
        assertEquals("CREDIT", plan.orderPaymentMode)

        // Customer balance & ledger entry updated: 150 + 50 = 200
        assertEquals(200.0, store.customers[existingCustomer.id]!!.balance, 0.01)
        val storedLedger = store.ledgerEntries[OnlineOrderSaleHelper.deterministicLedgerId(creditOrder.id)]
        assertNotNull(storedLedger)
        assertEquals(50.0, storedLedger!!.amount, 0.01)
        assertFalse(storedLedger.needsSync)

        // Stock deducted by 5 packets -> 45
        assertEquals(45.0, store.products["prod_parle_g"]!!.currentStock, 0.001)
    }

    @Test
    fun completeOrder_rollsBackLocalState_whenCloudAtomicBatchFails(): Unit = runBlocking {
        val biscuit = sampleBiscuitProduct(40.0)
        store.products[biscuit.id] = biscuit
        val customer = Customer(id = "cust_rb", name = "Suman", phone = "9000011111", balance = 100.0)
        store.customers[customer.id] = customer

        val processor = OnlineOrderCompletionProcessor(
            localStore = store,
            cloudBatchCommitter = OnlineOrderCloudBatchCommitter { _, _ ->
                Result.failure(RuntimeException("Simulated Firestore batch failure"))
            }
        )

        val order = sampleOrder(
            id = "ord_fail_1",
            orderNumber = "KMVS-404",
            items = listOf(
                OnlineOrderItem(
                    productId = "prod_parle_g",
                    nameEn = "Parle-G Biscuit",
                    unitType = "packet",
                    quantity = 4.0,
                    unitPrice = 10.0,
                    subtotal = 40.0
                )
            ),
            totalAmount = 40.0
        )

        val res = processor.completeOrder(order, PosCreditSaleLogic.PAYMENT_MODE_CREDIT, customer)
        assertTrue(res.isFailure)

        // Full rollback verified
        assertNull(store.sales[OnlineOrderSaleHelper.deterministicSaleId(order.id)])
        assertTrue(store.saleItems[OnlineOrderSaleHelper.deterministicSaleId(order.id)].orEmpty().isEmpty())
        assertEquals(40.0, store.products["prod_parle_g"]!!.currentStock, 0.001)
        assertEquals(100.0, store.customers[customer.id]!!.balance, 0.01)
        assertTrue(store.ledgerEntries.isEmpty())
    }

    @Test
    fun cancelledOrRejectedOrders_cannotBeCompleted_andNeverTouchStock(): Unit = runBlocking {
        val biscuit = sampleBiscuitProduct(30.0)
        store.products[biscuit.id] = biscuit
        val cloudCommits = AtomicInteger(0)
        val processor = OnlineOrderCompletionProcessor(
            localStore = store,
            cloudBatchCommitter = OnlineOrderCloudBatchCommitter { _, _ ->
                cloudCommits.incrementAndGet()
                Result.success(Unit)
            }
        )

        val cancelledOrder = sampleOrder(
            id = "ord_cancelled",
            orderNumber = "KMVS-505",
            status = "CANCELLED"
        ).copy(cancellationReason = "Out of stock")

        val rejectedOrder = sampleOrder(
            id = "ord_rejected",
            orderNumber = "KMVS-506",
            status = "REJECTED"
        ).copy(cancellationReason = "Shop closed")

        assertTrue(processor.completeOrder(cancelledOrder, PosCreditSaleLogic.PAYMENT_MODE_CASH, null).isFailure)
        assertTrue(processor.completeOrder(rejectedOrder, PosCreditSaleLogic.PAYMENT_MODE_CASH, null).isFailure)
        assertEquals(0, cloudCommits.get())
        assertEquals(30.0, store.products["prod_parle_g"]!!.currentStock, 0.001)
        assertEquals("Out of stock", cancelledOrder.cancellationReason)
    }

    @Test
    fun reviewOrder_flagsTamperedPriceAndOutOfStock_withoutAutoRejecting() {
        val biscuit = sampleBiscuitProduct(stock = 20.0) // 20 packets < 1 box (24 packets)
        val sugar = sampleSugarProduct(stockKg = 5.0)
        val productMap = mapOf(biscuit.id to biscuit, sugar.id to sugar)

        val tamperedOrder = sampleOrder(
            id = "ord_tampered",
            orderNumber = "KMVS-606",
            status = "PENDING",
            items = listOf(
                OnlineOrderItem(
                    productId = biscuit.id,
                    nameEn = biscuit.nameEn,
                    unitType = "box",
                    quantity = 1.0, // requires 24 packets > 20 available -> Out of stock
                    unitPrice = 180.0, // tampered down from ₹220 boxPrice -> Price changed
                    subtotal = 180.0
                ),
                OnlineOrderItem(
                    productId = sugar.id,
                    nameEn = sugar.nameEn,
                    unitType = "kg",
                    quantity = 2.0,
                    unitPrice = 48.0, // matches current selling price
                    subtotal = 96.0
                )
            ),
            totalAmount = 276.0
        )

        val review = OnlineOrderSaleHelper.reviewOrder(tamperedOrder, productMap)
        assertTrue(review.hasAnyWarning)
        assertTrue(review.hasPriceChanged)
        assertTrue(review.hasOutOfStock)
        assertEquals("Price changed / Out of stock", review.warningBadgeText)
        assertEquals(220.0, review.items[0].currentCatalogUnitPrice!!, 0.01)
        assertTrue(review.items[0].isPriceChanged)
        assertTrue(review.items[0].isOutOfStock)
        assertFalse(review.items[1].hasIssue)
        // Review never mutates/auto-rejects order status
        assertEquals("PENDING", tamperedOrder.status)
    }

    @Test
    fun alertTracker_skipsFirstLoad_persistsSeenIdsInDataStore_andAlertsOncePerNewOrder(): Unit = runBlocking {
        val tempDir = Files.createTempDirectory("online_order_alerts_test").toFile()
        val testStoreFile = tempDir.resolve("alerts_${UUID.randomUUID()}.preferences_pb")
        try {
            val dataStore = PreferenceDataStoreFactory.create { testStoreFile }
            val storage = DataStoreOnlineOrderAlertStorage(dataStore)
            val tracker = OnlineOrderAlertTracker(storage)

            val initialPending = sampleOrder(id = "ord_old_1", orderNumber = "1001", status = "PENDING", totalAmount = 250.0)
            // 1. Initial load must NOT alert
            val onFirstLoad = tracker.processSnapshot(listOf(initialPending))
            assertTrue("Initial load must not trigger alerts", onFirstLoad.isEmpty())

            // 2. New PENDING order arrives -> alerts once with expected snackbar copy
            val newlyArrived = sampleOrder(id = "ord_new_2", orderNumber = "1002", status = "PENDING", totalAmount = 464.0)
            val onSecondSnapshot = tracker.processSnapshot(listOf(initialPending, newlyArrived))
            assertEquals(listOf("ord_new_2"), onSecondSnapshot.map { it.id })
            assertEquals("New online order #1002 - ₹464", OnlineOrderAlertNotifier.formatSnackbarMessage(newlyArrived))

            // 3. Repeated snapshot does not re-alert
            val onThirdSnapshot = tracker.processSnapshot(listOf(initialPending, newlyArrived))
            assertTrue(onThirdSnapshot.isEmpty())

            // 4. Restarting tracker backed by the same DataStore remembers already-seen IDs
            val restartedTracker = OnlineOrderAlertTracker(storage)
            assertTrue(restartedTracker.processSnapshot(emptyList()).isEmpty())
            val afterRestartWithOldOrders = restartedTracker.processSnapshot(listOf(initialPending, newlyArrived))
            assertTrue("Already-seen orders must not alert after restart", afterRestartWithOldOrders.isEmpty())

            // 5. Brand-new order after restart still alerts
            val brandNew = sampleOrder(id = "ord_new_3", orderNumber = "1003", status = "PENDING", totalAmount = 99.5)
            val afterRestartWithNew = restartedTracker.processSnapshot(listOf(initialPending, newlyArrived, brandNew))
            assertEquals(listOf("ord_new_3"), afterRestartWithNew.map { it.id })
            assertEquals("New online order #1003 - ₹99.50", OnlineOrderAlertNotifier.formatSnackbarMessage(brandNew))
        } finally {
            testStoreFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun receiptOutputs_includeOnlineOrderLabel_onlyForOnlineOrderSales() {
        val item = SaleItem(
            id = "si_1",
            saleId = "online_sale_ord_9",
            productId = "prod_parle_g",
            productNameEn = "Parle-G Biscuit",
            productNameBn = "পার্লে-জি বিস্কুট",
            unitType = "packet",
            quantity = 2.0,
            unitPrice = 10.0,
            costPrice = 8.0,
            subtotal = 20.0,
            totalCost = 16.0
        )
        val onlineSale = Sale(
            id = "online_sale_ord_9",
            datetime = 1_700_000_000_000L,
            totalAmount = 20.0,
            discount = 0.0,
            finalAmount = 20.0,
            paymentMode = "CASH",
            customerName = "Ramesh Das",
            notes = "Online order #KMVS-909",
            receivedAmount = 20.0,
            dueAmount = 0.0,
            staffId = OnlineOrderSaleHelper.ONLINE_STORE_STAFF_ID
        )
        val regularPosSale = onlineSale.copy(id = "pos_sale_1", notes = "", staffId = "cashier_1")

        val onlineText = BengaliReceiptTranslator.buildFormattedReceiptText(onlineSale, listOf(item), isBengali = false)
        assertTrue(onlineText.contains("Online order #KMVS-909"))

        val regularText = BengaliReceiptTranslator.buildFormattedReceiptText(regularPosSale, listOf(item), isBengali = false)
        assertFalse(regularText.contains("Online order #"))

        val onlineDoc = ThermalPrintingService.buildReceiptDocument(onlineSale, listOf(item), isBengali = false)
        assertEquals("Online order #KMVS-909", onlineDoc.onlineOrderLine)

        val regularDoc = ThermalPrintingService.buildReceiptDocument(regularPosSale, listOf(item), isBengali = false)
        assertNull(regularDoc.onlineOrderLine)
    }
}
