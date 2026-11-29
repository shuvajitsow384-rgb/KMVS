package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.room.withTransaction
import com.example.data.database.AppDatabase
import com.example.data.firestore.FirestoreManager
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.util.RestoredBackupData
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentClaim
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.StockOutEntry
import com.example.data.model.Supplier
import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncStatus
import com.example.util.PosCreditSaleLogic
import com.example.util.SaleCostCalculator
import com.example.util.StockOutAccountingHelper
import com.example.util.StockOutPlan
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class StoreRepository private constructor(
    private val context: Context,
    val database: AppDatabase,
    val firestoreManager: FirestoreManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncLock = Any()
    private var syncJob: Job? = null
    private val listenerJobs = mutableListOf<Job>()
    private val inFlightSaleIds = ConcurrentHashMap.newKeySet<String>()
    private val recentSaleSignatures = ConcurrentHashMap<String, Long>()
    private val lastCatalogStockSyncMs = ConcurrentHashMap<String, Long>()
    private val pendingCatalogMetaIds = ConcurrentHashMap.newKeySet<String>()
    private val deletedSaleIds: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply {
            addAll(com.example.ui.screens.StorePreferences.getDeletedSaleIds(context))
        }
    }
    private val deletedReturnIds: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply {
            addAll(com.example.ui.screens.StorePreferences.getDeletedReturnIds(context))
        }
    }

    private fun shouldMirrorStockChange(
        productId: String,
        oldStock: Double,
        newStock: Double,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = com.example.util.OnlineCatalogPublisher.shouldSyncStockToCatalog(
        productId = productId,
        oldStock = oldStock,
        newStock = newStock,
        nowMs = nowMs,
        lastSyncedAtMsMap = lastCatalogStockSyncMs
    )

    private fun markCatalogSynced(
        productIds: Iterable<String>,
        syncedAtMs: Long = System.currentTimeMillis()
    ) {
        for (id in productIds) {
            if (id.isNotBlank()) {
                lastCatalogStockSyncMs[id] = syncedAtMs
                pendingCatalogMetaIds.remove(id)
            }
        }
    }

    // Room local data streams (Offline-First)
    val products: Flow<List<Product>> = database.productDao().getAllProducts()
    val lowStockProducts: Flow<List<Product>> = database.productDao().getLowStockProducts()
    val allBatches: Flow<List<ProductBatch>> = database.productBatchDao().getAllBatches()
    val stockOutEntries: Flow<List<StockOutEntry>> = database.stockOutDao().getAllStockOutEntries()
    val customers: Flow<List<Customer>> = database.customerDao().getAllCustomers()
    val suppliers: Flow<List<Supplier>> = database.supplierDao().getAllSuppliers()
    val purchases: Flow<List<Purchase>> = database.purchaseDao().getAllPurchases()
    val allPurchaseItems: Flow<List<PurchaseItem>> = database.purchaseItemDao().getAllPurchaseItems()
    val sales: Flow<List<Sale>> = database.saleDao().getAllSales()
    val heldSales: Flow<List<Sale>> = database.saleDao().getHeldSales()
    val saleReturns: Flow<List<SaleReturn>> = database.saleReturnDao().getAllReturns()
    val allReturnItems: Flow<List<ReturnItem>> = database.returnItemDao().getAllReturnItems()
    val allSaleItems: Flow<List<SaleItem>> = database.saleItemDao().getAllSaleItems()
    val expenses: Flow<List<Expense>> = database.expenseDao().getAllExpenses()
    val ledgerEntries: Flow<List<LedgerEntry>> = database.ledgerDao().getAllLedgerEntries()
    val paymentClaims: Flow<List<PaymentClaim>> = database.paymentClaimDao().getAllClaims()
    val employees: Flow<List<Employee>> = database.employeeDao().getAllEmployees()
    val attendance: Flow<List<EmployeeAttendance>> = database.employeeAttendanceDao().getAllAttendance()
    val salaryDues: Flow<List<EmployeeSalaryDue>> = database.employeeSalaryDao().getAllSalaryDues()
    val salaryPayments: Flow<List<EmployeeSalaryPayment>> = database.employeeSalaryDao().getAllSalaryPayments()
    val employeeAdvances: Flow<List<EmployeeAdvance>> = database.employeeSalaryDao().getAllAdvances()

    private val _onlineOrders = MutableStateFlow<List<OnlineOrder>>(emptyList())
    val onlineOrders: StateFlow<List<OnlineOrder>> = _onlineOrders.asStateFlow()

    private val _newPendingOrderAlerts = MutableSharedFlow<OnlineOrder>(extraBufferCapacity = 16)
    val newPendingOrderAlerts: SharedFlow<OnlineOrder> = _newPendingOrderAlerts.asSharedFlow()

    private val onlineOrderAlertTracker = com.example.data.store.OnlineOrderAlertTracker(
        com.example.data.store.DataStoreOnlineOrderAlertStorage(context)
    )

    private val onlineOrderCompletionProcessor = OnlineOrderCompletionProcessor(
        database = database,
        cloudBatchCommitter = { plan, catalogMirrorProducts ->
            firestoreManager.commitOnlineOrderCompletionAtomically(
                plan = plan,
                catalogMirrorProducts = catalogMirrorProducts
            )
        },
        shouldMirrorStockChange = ::shouldMirrorStockChange,
        onCatalogSynced = { ids, syncedAtMs -> markCatalogSynced(ids, syncedAtMs) },
        onPendingSyncCountChanged = { updatePendingSyncCount() }
    )

    fun getItemsForSale(saleId: String): Flow<List<SaleItem>> =
        database.saleItemDao().getItemsForSale(saleId)

    suspend fun getItemsForSaleSync(saleId: String): List<SaleItem> =
        database.saleItemDao().getItemsForSaleSync(saleId)

    fun getItemsForPurchase(purchaseId: String): Flow<List<PurchaseItem>> =
        database.purchaseItemDao().getItemsForPurchase(purchaseId)

    suspend fun getItemsForPurchaseSync(purchaseId: String): List<PurchaseItem> =
        database.purchaseItemDao().getItemsForPurchaseSync(purchaseId)

    fun getBatchesForProduct(productId: String): Flow<List<ProductBatch>> =
        database.productBatchDao().getBatchesForProduct(productId)

    init {
        scope.launch {
            com.example.data.store.StoreInfoManager.loadFromDataStore(context)
        }
        scope.launch {
            seedSampleProducts(force = false)
        }
        // Do NOT start Firestore sync or snapshot listeners here.
        // MainActivity calls startAuthorizedSync() strictly after Firebase Auth sign-in AND staff authorization.
    }

    private fun canSyncWithFirestore(): Boolean {
        return firestoreManager.isInitialized &&
            com.example.data.auth.AuthManager.getInstance(context).isAuthorizedStaff()
    }

    /**
     * Starts Firestore sync and snapshot listeners strictly after the user is signed in AND authorized staff.
     */
    fun startAuthorizedSync() {
        synchronized(syncLock) {
            if (!canSyncWithFirestore()) {
                Log.i(TAG, "Skipping Firestore sync: user is not signed in or not authorized staff.")
                DataSyncManager.setStatus(SyncStatus.OFFLINE)
                return
            }
            if (syncJob?.isActive == true || listenerJobs.any { it.isActive }) {
                return
            }

            syncJob = scope.launch {
                delay(500)
                if (!canSyncWithFirestore()) {
                    Log.i(TAG, "Aborting deferred sync: auth session ended before sync started.")
                    DataSyncManager.setStatus(SyncStatus.OFFLINE)
                    return@launch
                }
                Log.i(TAG, "Starting authorized Firestore sync...")

                if (!firestoreManager.isInitialized) {
                    DataSyncManager.setStatus(SyncStatus.OFFLINE)
                    DataSyncManager.recordError("Awaiting Firebase Configuration", "google-services.json not active yet")
                    updatePendingSyncCount()
                    return@launch
                }

                DataSyncManager.setStatus(SyncStatus.SYNCING)

                // Step 1: Push any pending local mutations with needsSync = true
                pushPendingLocalChanges()

                // Step 2: Start observing Firestore snapshots & merging into Room
                if (canSyncWithFirestore()) {
                    launchSnapshotListeners()
                }
            }
        }
    }

    /**
     * Stops all active Firestore sync jobs and detaches every snapshot listener cleanly on sign-out.
     */
    fun stopSync() {
        synchronized(syncLock) {
            syncJob?.cancel()
            syncJob = null
            listenerJobs.forEach { it.cancel() }
            listenerJobs.clear()
        }
        onlineOrderAlertTracker.resetSession()
        DataSyncManager.setStatus(SyncStatus.OFFLINE)
        Log.i(TAG, "Stopped all Firestore sync jobs and snapshot listeners.")
    }

    /**
     * Retained for compatibility; always delegates to the auth-gated [startAuthorizedSync].
     */
    fun startDeferredSync() {
        startAuthorizedSync()
    }

    private fun launchSnapshotListeners() {
        synchronized(syncLock) {
            if (!canSyncWithFirestore()) return
            // Avoid duplicate listeners if already active
            listenerJobs.forEach { it.cancel() }
            listenerJobs.clear()

            // Stream Products
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamProducts().collect { remoteProducts ->
                        mergeProductsIntoRoom(remoteProducts)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in products snapshot collection", e)
                        DataSyncManager.recordError("Products sync error: ${e.message}")
                    }
                }
            }

            // Stream Customers
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamCustomers().collect { remoteCustomers ->
                        mergeCustomersIntoRoom(remoteCustomers)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in customers snapshot collection", e)
                        DataSyncManager.recordError("Customers sync error: ${e.message}")
                    }
                }
            }

            // Stream Suppliers
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamSuppliers().collect { remoteSuppliers ->
                        mergeSuppliersIntoRoom(remoteSuppliers)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in suppliers snapshot collection", e)
                    }
                }
            }

            // Stream Purchases
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamPurchases().collect { remotePurchases ->
                        mergePurchasesIntoRoom(remotePurchases)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in purchases snapshot collection", e)
                    }
                }
            }

            // Stream Sales (and any embedded items array on pre-existing Firestore sales)
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamSalesWithItems().collect { (remoteSales, embeddedItems) ->
                        mergeSalesIntoRoom(remoteSales)
                        if (embeddedItems.isNotEmpty()) {
                            mergeEmbeddedSaleItemsIntoRoom(embeddedItems)
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in sales snapshot collection", e)
                    }
                }
            }

            // Stream Sale Items
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamSaleItems().collect { remoteSaleItems ->
                        mergeSaleItemsIntoRoom(remoteSaleItems)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in sale items snapshot collection", e)
                    }
                }
            }

            // Stream Expenses
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamExpenses().collect { remoteExpenses ->
                        mergeExpensesIntoRoom(remoteExpenses)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in expenses snapshot collection", e)
                    }
                }
            }

            // Stream Stock-Out Movements
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamStockOuts().collect { remoteStockOuts ->
                        mergeStockOutsIntoRoom(remoteStockOuts)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in stock-out snapshot collection", e)
                    }
                }
            }

            // Stream Ledger
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamLedgerEntries().collect { remoteLedgers ->
                        database.ledgerDao().insertLedgerEntries(remoteLedgers)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in ledger snapshot collection", e)
                    }
                }
            }

            // Stream Batches
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamBatches().collect { remoteBatches ->
                        mergeBatchesIntoRoom(remoteBatches)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in batches snapshot collection", e)
                    }
                }
            }

            // Stream Payment Claims (collectionGroup customers/{id}/payment_claims)
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamPaymentClaims().collect { remoteClaims ->
                        val customerDao = database.customerDao()
                        val enrichedClaims = remoteClaims.map { claim ->
                            val cust = when {
                                claim.customerId.isNotBlank() -> customerDao.getCustomerById(claim.customerId)
                                claim.shareToken.isNotBlank() -> customerDao.getCustomerByShareToken(claim.shareToken)
                                else -> null
                            }
                            if (cust != null) {
                                claim.copy(
                                    customerId = claim.customerId.ifBlank { cust.id },
                                    customerName = claim.customerName.ifBlank { cust.name },
                                    customerPhone = claim.customerPhone.ifBlank { cust.phone },
                                    shareToken = claim.shareToken.ifBlank { cust.shareToken },
                                    dueBalanceAtClaim = if (claim.dueBalanceAtClaim > 0.0) claim.dueBalanceAtClaim else cust.balance
                                )
                            } else {
                                claim.copy(
                                    customerName = claim.customerName.ifBlank {
                                        if (claim.customerId.isNotBlank()) "Customer (${claim.customerId.takeLast(6)})" else "Customer"
                                    }
                                )
                            }
                        }
                        database.paymentClaimDao().insertClaims(enrichedClaims)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in payment claims snapshot collection", e)
                    }
                }
            }

            // Stream Incoming Online Orders
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamOrders().collect { remoteOrders ->
                        _onlineOrders.value = remoteOrders
                        val unseenPending = onlineOrderAlertTracker.processSnapshot(remoteOrders)
                        unseenPending.forEach { order ->
                            _newPendingOrderAlerts.tryEmit(order)
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in orders snapshot collection", e)
                    }
                }
            }

            // Stream Store Settings profile (`store_settings/main_store_profile`) for receipt headers & UPI VPA
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamStoreSettings().collect { profile ->
                        com.example.data.store.StoreInfoManager.updateFromFirestoreProfile(
                            context = context,
                            profile = profile
                        )
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in store_settings snapshot collection", e)
                    }
                }
            }

            // Stream Staff, Attendance & Payroll collections
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamEmployees().collect { remote ->
                        if (remote.isNotEmpty()) database.employeeDao().insertEmployees(remote)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in employees snapshot collection: ${e.message}")
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamAttendance().collect { remote ->
                        if (remote.isNotEmpty()) database.employeeAttendanceDao().insertAttendances(remote)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in attendance snapshot collection: ${e.message}")
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamSalaryDues().collect { remote ->
                        if (remote.isNotEmpty()) database.employeeSalaryDao().insertSalaryDues(remote)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in salary dues snapshot collection: ${e.message}")
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamSalaryPayments().collect { remote ->
                        if (remote.isNotEmpty()) database.employeeSalaryDao().insertSalaryPayments(remote)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in salary payments snapshot collection: ${e.message}")
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamEmployeeAdvances().collect { remote ->
                        if (remote.isNotEmpty()) database.employeeSalaryDao().insertAdvances(remote)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in employee advances snapshot collection: ${e.message}")
                    }
                }
            }

            // Stream Sale Returns & Return Line Items from Firestore
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamSaleReturns().collect { remote ->
                        if (remote.isNotEmpty()) {
                            val pendingIds = database.saleReturnDao().getReturnsNeedingSync().map { it.id }.toSet()
                            val toInsert = remote.filter { it.id !in pendingIds && it.id !in deletedReturnIds }
                            if (toInsert.isNotEmpty()) {
                                database.saleReturnDao().insertReturns(toInsert)
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in sales_returns snapshot collection: ${e.message}")
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamReturnItems().collect { remote ->
                        if (remote.isNotEmpty()) {
                            val toInsert = remote.filter { it.returnId !in deletedReturnIds }
                            if (toInsert.isNotEmpty()) {
                                database.returnItemDao().insertReturnItems(toInsert)
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in return_items snapshot collection: ${e.message}")
                    }
                }
            }
        }
    }

    suspend fun refreshOrders(): Result<List<OnlineOrder>> {
        if (!canSyncWithFirestore()) {
            return Result.failure(IllegalStateException("Sign in as authorized staff before syncing orders."))
        }
        val result = firestoreManager.fetchOrdersOnce()
        result.onSuccess { fetched ->
            _onlineOrders.value = fetched
        }
        return result
    }

    suspend fun updateOrderStatus(
        order: OnlineOrder,
        newStatus: String,
        reason: String = "",
        paymentStatus: String? = null
    ): Result<Unit> {
        if (!canSyncWithFirestore()) {
            return Result.failure(IllegalStateException("Sign in as authorized staff before updating orders."))
        }
        val normalizedTarget = newStatus.trim().uppercase(java.util.Locale.ROOT)
        // Cancelled / rejected orders must NEVER touch stock and must persist their reason.
        val resolvedReason = if (
            normalizedTarget in setOf("CANCELLED", "REJECTED") && reason.isBlank()
        ) {
            "Cancelled by store"
        } else {
            reason.trim()
        }
        val result = firestoreManager.updateOrderStatus(order, normalizedTarget, resolvedReason, paymentStatus)
        if (result.isSuccess) {
            val nowMs = System.currentTimeMillis()
            _onlineOrders.value = _onlineOrders.value.map { existing ->
                if (existing.id == order.id) {
                    existing.copy(
                        status = normalizedTarget,
                        cancellationReason = if (resolvedReason.isNotBlank()) resolvedReason else existing.cancellationReason,
                        paymentStatus = paymentStatus ?: existing.paymentStatus,
                        updatedAt = nowMs
                    )
                } else existing
            }
        }
        return result
    }

    /**
     * Completes an online order into a real POS Sale in one atomic batch (sale, sale_items, stock deduction,
     * profit/cost calculation, Credit ledger + public_ledger mirror, orders & order_refs status, and
     * customer_accounts.completedOrderCount increment). Idempotent by order ID.
     */
    suspend fun completeOnlineOrderAsSale(
        order: OnlineOrder,
        paymentMode: String,
        selectedCustomer: Customer?,
        staffName: String = ""
    ): Result<OnlineOrderCompletionResult> {
        if (!canSyncWithFirestore()) {
            return Result.failure(IllegalStateException("Sign in as authorized staff and check internet before completing online orders."))
        }
        val result = onlineOrderCompletionProcessor.completeOrder(
            order = order,
            paymentMode = paymentMode,
            selectedCustomer = selectedCustomer,
            staffName = staffName
        )
        result.onSuccess { completed ->
            val nowMs = System.currentTimeMillis()
            val normalizedMode = completed.sale.paymentMode
            val paymentStatus = if (normalizedMode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true)) {
                "CREDIT"
            } else {
                "PAID"
            }
            _onlineOrders.value = _onlineOrders.value.map { existing ->
                if (existing.id == order.id) {
                    existing.copy(
                        status = "COMPLETED",
                        paymentStatus = paymentStatus,
                        paymentMode = normalizedMode,
                        updatedAt = nowMs
                    )
                } else existing
            }
        }
        return result
    }

    /**
     * Merge rule from TRD 3.2 and RULE 4:
     * "Firestore snapshot listeners merge into Room. A local row with needsSync = true wins until it is pushed."
     */
    private suspend fun mergeProductsIntoRoom(remoteProducts: List<Product>) = withContext(Dispatchers.IO) {
        val productDao = database.productDao()
        val toInsert = mutableListOf<Product>()

        for (remote in remoteProducts) {
            val local = productDao.getProductById(remote.id)
            if (local != null && local.needsSync) {
                // Local mutation wins! Do not overwrite.
                Log.d(TAG, "Local product ${local.id} has needsSync=true; keeping local row")
            } else {
                toInsert.add(remote.copy(needsSync = false))
            }
        }

        if (toInsert.isNotEmpty()) {
            productDao.insertProducts(toInsert)
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeCustomersIntoRoom(remoteCustomers: List<Customer>) = withContext(Dispatchers.IO) {
        val customerDao = database.customerDao()
        val toInsert = mutableListOf<Customer>()

        for (remote in remoteCustomers) {
            val local = customerDao.getCustomerById(remote.id)
            if (local != null && local.needsSync) {
                // Local customer wins until pushed
            } else {
                toInsert.add(remote.copy(needsSync = false))
            }
        }

        if (toInsert.isNotEmpty()) {
            customerDao.insertCustomers(toInsert)
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeSuppliersIntoRoom(remoteSuppliers: List<Supplier>) = withContext(Dispatchers.IO) {
        val supplierDao = database.supplierDao()
        val toInsert = mutableListOf<Supplier>()

        for (remote in remoteSuppliers) {
            val local = supplierDao.getSupplierById(remote.id)
            if (local != null && local.needsSync) {
                // Local supplier wins until pushed
            } else {
                toInsert.add(remote.copy(needsSync = false))
            }
        }

        if (toInsert.isNotEmpty()) {
            supplierDao.insertSuppliers(toInsert)
        }
        updatePendingSyncCount()
    }

    private suspend fun mergePurchasesIntoRoom(remotePurchases: List<Purchase>) = withContext(Dispatchers.IO) {
        val purchaseDao = database.purchaseDao()
        val toInsert = mutableListOf<Purchase>()

        for (remote in remotePurchases) {
            val local = purchaseDao.getPurchaseById(remote.id)
            if (local != null && local.needsSync) {
                // Local purchase wins until pushed
            } else {
                toInsert.add(remote.copy(needsSync = false))
            }
        }

        if (toInsert.isNotEmpty()) {
            purchaseDao.insertPurchases(toInsert)
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeSalesIntoRoom(remoteSales: List<Sale>) = withContext(Dispatchers.IO) {
        val saleDao = database.saleDao()
        val toInsert = mutableListOf<Sale>()

        for (remote in remoteSales) {
            if (remote.id in deletedSaleIds) continue
            val local = saleDao.getSaleById(remote.id)
            if (local != null && local.needsSync) {
                // Local sale wins until pushed
            } else {
                toInsert.add(remote.copy(needsSync = false))
            }
        }

        if (toInsert.isNotEmpty()) {
            saleDao.insertSales(toInsert)
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeSaleItemsIntoRoom(remoteItems: List<SaleItem>) = withContext(Dispatchers.IO) {
        if (remoteItems.isEmpty()) return@withContext
        val saleDao = database.saleDao()
        val productDao = database.productDao()
        val pendingSaleIds = saleDao.getSalesNeedingSync().map { it.id }.toSet()
        val toInsert = mutableListOf<SaleItem>()

        for (remote in remoteItems) {
            if (remote.saleId in deletedSaleIds) continue
            if (remote.saleId in pendingSaleIds) continue
            val normalized = if (remote.costPrice <= 0.0 || remote.totalCost <= 0.0 || remote.subtotal <= 0.0) {
                val prod = if (remote.productId.isNotBlank()) productDao.getProductById(remote.productId) else null
                SaleCostCalculator.normalizeSaleItem(remote, prod)
            } else {
                remote
            }
            toInsert.add(normalized)
        }

        if (toInsert.isNotEmpty()) {
            database.saleItemDao().insertSaleItems(toInsert)
        }
    }

    private suspend fun mergeEmbeddedSaleItemsIntoRoom(embeddedItems: List<SaleItem>) = withContext(Dispatchers.IO) {
        if (embeddedItems.isEmpty()) return@withContext
        val saleDao = database.saleDao()
        val saleItemDao = database.saleItemDao()
        val productDao = database.productDao()
        val pendingSaleIds = saleDao.getSalesNeedingSync().map { it.id }.toSet()
        val toInsert = mutableListOf<SaleItem>()

        for ((saleId, itemsForSale) in embeddedItems.groupBy { it.saleId }) {
            if (saleId in deletedSaleIds) continue
            if (saleId in pendingSaleIds) continue
            if (saleItemDao.getItemsForSaleSync(saleId).isNotEmpty()) continue
            for (item in itemsForSale) {
                val prod = if (item.productId.isNotBlank()) productDao.getProductById(item.productId) else null
                toInsert.add(SaleCostCalculator.normalizeSaleItem(item, prod))
            }
        }

        if (toInsert.isNotEmpty()) {
            saleItemDao.insertSaleItems(toInsert)
        }
    }

    private suspend fun mergeExpensesIntoRoom(remoteExpenses: List<Expense>) = withContext(Dispatchers.IO) {
        val expenseDao = database.expenseDao()
        val needingSyncIds = expenseDao.getExpensesNeedingSync().map { it.id }.toSet()
        val toInsert = remoteExpenses.filter { it.id !in needingSyncIds }.map { it.copy(needsSync = false) }

        if (toInsert.isNotEmpty()) {
            expenseDao.insertExpenses(toInsert)
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeStockOutsIntoRoom(remoteStockOuts: List<StockOutEntry>) = withContext(Dispatchers.IO) {
        val stockOutDao = database.stockOutDao()
        val needingSyncIds = stockOutDao.getStockOutNeedingSync().map { it.id }.toSet()
        val toInsert = remoteStockOuts.filter { it.id !in needingSyncIds }.map { it.copy(needsSync = false) }

        if (toInsert.isNotEmpty()) {
            stockOutDao.insertStockOuts(toInsert)
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeBatchesIntoRoom(remoteBatches: List<ProductBatch>) = withContext(Dispatchers.IO) {
        val batchDao = database.productBatchDao()
        val toInsert = mutableListOf<ProductBatch>()

        for (remote in remoteBatches) {
            val local = batchDao.getBatchById(remote.id)
            if (local != null && local.needsSync) {
                // Local batch wins until pushed
            } else {
                toInsert.add(remote.copy(needsSync = false))
            }
        }

        if (toInsert.isNotEmpty()) {
            batchDao.insertBatches(toInsert)
        }
        updatePendingSyncCount()
    }

    // CRUD operations for Products
    suspend fun saveProduct(product: Product): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = database.productDao().getProductById(product.id)
        val normalizedPhoto = com.example.util.PhotoCompressor.normalizeForCatalog(context, product.imageUri)
        val normalizedProduct = if (normalizedPhoto.wasUpgraded) {
            product.copy(imageUri = normalizedPhoto.resolvedUri)
        } else {
            product
        }
        val mutationType = com.example.util.OnlineCatalogPublisher.classifyProductMutation(existing, normalizedProduct)
        val nowMs = System.currentTimeMillis()
        val shouldMirrorCatalog = when (mutationType) {
            com.example.util.CatalogMutationType.FULL_METADATA -> true
            com.example.util.CatalogMutationType.STOCK_ONLY -> shouldMirrorStockChange(
                productId = normalizedProduct.id,
                oldStock = existing?.currentStock ?: 0.0,
                newStock = normalizedProduct.currentStock,
                nowMs = nowMs
            )
            com.example.util.CatalogMutationType.NONE -> false
        }
        if (mutationType == com.example.util.CatalogMutationType.FULL_METADATA && normalizedProduct.id.isNotBlank()) {
            pendingCatalogMetaIds.add(normalizedProduct.id)
        }

        val localProduct = normalizedProduct.copy(needsSync = true)
        database.productDao().insertProduct(localProduct)
        updatePendingSyncCount()

        if (firestoreManager.isInitialized) {
            if (!canSyncWithFirestore()) {
                return@withContext Result.failure(
                    Exception("Saved locally; sign in as authorized staff to sync to cloud")
                )
            }
            val res = firestoreManager.pushProduct(localProduct, mirrorCatalog = shouldMirrorCatalog)
            if (res.isSuccess) {
                database.productDao().insertProduct(localProduct.copy(needsSync = false))
                if (shouldMirrorCatalog) {
                    markCatalogSynced(listOf(localProduct.id), nowMs)
                }
                updatePendingSyncCount()
                return@withContext Result.success(Unit)
            } else {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Saved locally; failed to sync product to cloud")
                )
            }
        }
        Result.success(Unit)
    }

    suspend fun deleteProduct(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (firestoreManager.isInitialized) {
            if (!canSyncWithFirestore()) {
                return@withContext Result.failure(
                    Exception("Sign in as authorized staff to delete product from cloud")
                )
            }
            val cloudRes = firestoreManager.deleteProduct(id)
            if (cloudRes.isFailure) {
                return@withContext Result.failure(
                    cloudRes.exceptionOrNull() ?: Exception("Failed to delete product from cloud")
                )
            }
        }
        database.productDao().deleteProductById(id)
        lastCatalogStockSyncMs.remove(id)
        pendingCatalogMetaIds.remove(id)
        updatePendingSyncCount()
        Result.success(Unit)
    }

    // CRUD operations for Batches
    suspend fun saveBatch(batch: ProductBatch) = withContext(Dispatchers.IO) {
        val localBatch = batch.copy(needsSync = true)
        database.productBatchDao().insertBatch(localBatch)
        updatePendingSyncCount()

        if (firestoreManager.isInitialized) {
            val res = firestoreManager.pushBatch(localBatch)
            if (res.isSuccess) {
                database.productBatchDao().insertBatch(localBatch.copy(needsSync = false))
                updatePendingSyncCount()
            }
        }
    }

    suspend fun deleteBatch(id: String) = withContext(Dispatchers.IO) {
        database.productBatchDao().deleteBatchById(id)
        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            firestoreManager.deleteBatch(id)
        }
    }

    suspend fun seedSampleProducts(force: Boolean = false) = withContext(Dispatchers.IO) {
        val existingProducts = database.productDao().getAllProductsSync()
        val existingBarcodes = existingProducts.map { it.barcode.trim() }.filter { it.isNotBlank() }.toSet()
        val existingNames = existingProducts.map { it.nameBn.trim() }.toSet() + existingProducts.map { it.nameEn.trim() }.toSet()

        val sampleProducts = listOf(
            Product(
                id = "prod_saheb_bidi",
                nameEn = "Saheb Bidi",
                nameBn = "সাহেব বিড়ি",
                category = "Tobacco",
                unitType = "piece",
                costPrice = 8.0,
                sellingPrice = 10.0,
                mrp = 10.0,
                currentStock = 185.0,
                lowStockThreshold = 20.0,
                secondaryUnitType = "packet",
                secondaryUnitRatio = 20.0,
                boxPrice = 183.0,
                barcode = "8901234567890",
                needsSync = true
            ),
            Product(
                id = "prod_gold_flake",
                nameEn = "Gold Flake Cigarette",
                nameBn = "সিগারেট",
                category = "Tobacco",
                unitType = "piece",
                costPrice = 9.0,
                sellingPrice = 10.0,
                mrp = 10.0,
                currentStock = 60.0,
                lowStockThreshold = 10.0,
                secondaryUnitType = "packet",
                secondaryUnitRatio = 10.0,
                boxPrice = 95.0,
                barcode = "8901030000012",
                needsSync = true
            ),
            Product(
                id = "prod_amul_taaza",
                nameEn = "Amul Taaza Milk (500ml)",
                nameBn = "আমুল তাজা দুধ (৫০০ মি.লি.)",
                category = "Dairy",
                unitType = "packet",
                costPrice = 25.0,
                sellingPrice = 27.0,
                mrp = 27.0,
                currentStock = 45.0,
                lowStockThreshold = 10.0,
                barcode = "8901262010051",
                needsSync = true
            ),
            Product(
                id = "prod_fortune_oil",
                nameEn = "Fortune Mustard Oil (1L)",
                nameBn = "ফরচুন সরিষার তেল (১ লিটার)",
                category = "Staples",
                unitType = "bottle",
                costPrice = 132.0,
                sellingPrice = 145.0,
                mrp = 155.0,
                currentStock = 32.0,
                lowStockThreshold = 5.0,
                wholesalePrice = 138.0,
                wholesaleMinQty = 5.0,
                barcode = "8906007280014",
                needsSync = true
            ),
            Product(
                id = "prod_tata_salt",
                nameEn = "Tata Salt (1kg)",
                nameBn = "টাটা লবণ (১ কেজি)",
                category = "Staples",
                unitType = "kg",
                costPrice = 24.0,
                sellingPrice = 28.0,
                mrp = 30.0,
                currentStock = 65.0,
                lowStockThreshold = 10.0,
                barcode = "8904043901007",
                needsSync = true
            ),
            Product(
                id = "prod_lux_soap",
                nameEn = "Lux Beauty Soap (100g)",
                nameBn = "লাক্স সাবান (১০০ গ্রাম)",
                category = "Personal Care",
                unitType = "piece",
                costPrice = 32.0,
                sellingPrice = 38.0,
                mrp = 40.0,
                currentStock = 48.0,
                lowStockThreshold = 10.0,
                secondaryUnitType = "pack",
                secondaryUnitRatio = 4.0,
                boxPrice = 142.0,
                barcode = "8901030383450",
                needsSync = true
            ),
            Product(
                id = "prod_parle_g",
                nameEn = "Parle-G Glucose Biscuit",
                nameBn = "পার্লে-জি বিস্কুট",
                category = "Snacks",
                unitType = "packet",
                costPrice = 8.5,
                sellingPrice = 10.0,
                mrp = 10.0,
                currentStock = 120.0,
                lowStockThreshold = 15.0,
                secondaryUnitType = "box",
                secondaryUnitRatio = 24.0,
                boxPrice = 220.0,
                barcode = "8901719101039",
                needsSync = true
            ),
            Product(
                id = "prod_thums_up",
                nameEn = "Thums Up (500ml)",
                nameBn = "থামস আপ (৫০০ মি.লি.)",
                category = "Beverages",
                unitType = "bottle",
                costPrice = 34.0,
                sellingPrice = 40.0,
                mrp = 40.0,
                currentStock = 35.0,
                lowStockThreshold = 8.0,
                barcode = "8901764012236",
                needsSync = true
            ),
            Product(
                id = "prod_red_label",
                nameEn = "Brooke Bond Red Label Tea (250g)",
                nameBn = "রেড লেবেল চা (২৫০ গ্রাম)",
                category = "Beverages",
                unitType = "pack",
                costPrice = 118.0,
                sellingPrice = 130.0,
                mrp = 140.0,
                currentStock = 25.0,
                lowStockThreshold = 5.0,
                barcode = "8901030012343",
                needsSync = true
            ),
            Product(
                id = "prod_maggi",
                nameEn = "Maggi 2-Minute Noodles",
                nameBn = "ম্যাগি ২-মিনিট নুডলস",
                category = "Snacks",
                unitType = "packet",
                costPrice = 12.0,
                sellingPrice = 14.0,
                mrp = 14.0,
                currentStock = 90.0,
                lowStockThreshold = 15.0,
                secondaryUnitType = "multipack",
                secondaryUnitRatio = 4.0,
                boxPrice = 52.0,
                barcode = "8901058852365",
                needsSync = true
            )
        )

        val toAdd = if (force) {
            sampleProducts
        } else {
            sampleProducts.filter { sample ->
                sample.barcode !in existingBarcodes &&
                sample.nameBn !in existingNames &&
                sample.nameEn !in existingNames
            }
        }

        if (toAdd.isNotEmpty()) {
            database.productDao().insertProducts(toAdd)
            pendingCatalogMetaIds.addAll(toAdd.map { it.id })
            updatePendingSyncCount()
            if (canSyncWithFirestore()) {
                val mirrorIds = toAdd.map { it.id }.toSet()
                val res = firestoreManager.pushProductsBatch(toAdd, mirrorIds)
                if (res.isSuccess) {
                    database.productDao().insertProducts(toAdd.map { it.copy(needsSync = false) })
                    markCatalogSynced(mirrorIds)
                    updatePendingSyncCount()
                }
            }
            Log.i(TAG, "Seeded ${toAdd.size} sample retail products into inventory")
        }
    }

    // Stock-Out / Damage Entry (Atomic Firestore batch + Room transaction)
    suspend fun recordStockOut(plan: StockOutPlan): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val product = database.productDao().getProductById(plan.stockOutEntry.productId)
                ?: return@withContext Result.failure(IllegalStateException("Product not found"))

            val qty = plan.stockOutEntry.quantity
            if (qty <= 0.0) {
                return@withContext Result.failure(IllegalArgumentException("Quantity must be greater than 0"))
            }
            if (qty > product.currentStock + 1e-6) {
                return@withContext Result.failure(
                    IllegalArgumentException("Only ${StockOutAccountingHelper.formatCleanQty(product.currentStock)} in stock")
                )
            }

            val updatedStock = kotlin.math.round((product.currentStock - qty).coerceAtLeast(0.0) * 1000.0) / 1000.0
            val finalProduct = product.copy(currentStock = updatedStock, needsSync = false)
            val finalEntry = plan.stockOutEntry.copy(needsSync = false)
            val finalExpense = plan.linkedExpense?.copy(needsSync = false)
            val nowMs = System.currentTimeMillis()
            val mirrorCatalog = shouldMirrorStockChange(
                productId = product.id,
                oldStock = product.currentStock,
                newStock = updatedStock,
                nowMs = nowMs
            )

            // Commit atomically to Firestore FIRST so if any step fails, nothing is saved locally
            if (firestoreManager.isInitialized) {
                val cloudRes = firestoreManager.commitStockOutAtomically(
                    updatedProduct = finalProduct,
                    entry = finalEntry,
                    linkedExpense = finalExpense,
                    mirrorCatalog = mirrorCatalog
                )
                if (cloudRes.isFailure) {
                    return@withContext Result.failure(
                        cloudRes.exceptionOrNull() ?: Exception("Failed to save stock-out to cloud")
                    )
                }
                if (mirrorCatalog) {
                    markCatalogSynced(listOf(finalProduct.id), nowMs)
                }
            }

            // Commit atomically to local Room database
            database.withTransaction {
                database.productDao().insertProduct(finalProduct)
                database.stockOutDao().insertStockOut(finalEntry)
                if (finalExpense != null) {
                    database.expenseDao().insertExpense(finalExpense)
                }
            }

            updatePendingSyncCount()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Atomic recordStockOut failed", e)
            Result.failure(e)
        }
    }

    // Reverses an auto-generated Stock-OUT expense: restores stock + deletes stock movement + deletes expense in one batch
    suspend fun undoStockOutFromExpense(expense: Expense): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (!StockOutAccountingHelper.isAutoGeneratedStockOutExpense(expense)) {
                return@withContext Result.failure(IllegalArgumentException("Not a stock-out expense"))
            }
            val movementId = expense.stockMovementId.ifBlank { expense.id.removePrefix("stockout_") }
            val stockOutEntry = if (movementId.isNotBlank()) {
                database.stockOutDao().getStockOutById(movementId)
            } else null

            val productId = stockOutEntry?.productId?.ifBlank { expense.productId } ?: expense.productId
            val qtyToRestore = stockOutEntry?.quantity?.takeIf { it > 0.0 } ?: expense.quantity
            val product = if (productId.isNotBlank()) {
                database.productDao().getProductById(productId)
            } else null

            val restoredProduct = product?.let {
                val newStock = kotlin.math.round((it.currentStock + qtyToRestore) * 1000.0) / 1000.0
                it.copy(currentStock = newStock, needsSync = false)
            }
            val nowMs = System.currentTimeMillis()
            val mirrorCatalog = if (product != null && restoredProduct != null) {
                shouldMirrorStockChange(
                    productId = product.id,
                    oldStock = product.currentStock,
                    newStock = restoredProduct.currentStock,
                    nowMs = nowMs
                )
            } else false

            // Commit atomic undo batch to Firestore FIRST so partial failures never corrupt local data
            if (firestoreManager.isInitialized) {
                val cloudRes = firestoreManager.undoStockOutAtomically(
                    restoredProduct = restoredProduct,
                    stockMovementId = movementId,
                    expenseId = expense.id,
                    mirrorCatalog = mirrorCatalog
                )
                if (cloudRes.isFailure) {
                    return@withContext Result.failure(
                        cloudRes.exceptionOrNull() ?: Exception("Failed to undo stock-out in cloud")
                    )
                }
                if (mirrorCatalog && restoredProduct != null) {
                    markCatalogSynced(listOf(restoredProduct.id), nowMs)
                }
            }

            // Commit atomic undo to local Room database
            database.withTransaction {
                if (restoredProduct != null) {
                    database.productDao().insertProduct(restoredProduct)
                }
                if (movementId.isNotBlank()) {
                    database.stockOutDao().deleteStockOutById(movementId)
                }
                database.expenseDao().deleteExpenseById(expense.id)
            }

            updatePendingSyncCount()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Atomic undoStockOutFromExpense failed", e)
            Result.failure(e)
        }
    }

    // CRUD for Customer
    suspend fun saveCustomer(customer: Customer): Result<Customer> = withContext(Dispatchers.IO) {
        val existing = database.customerDao().getCustomerById(customer.id)
        val oldToken = existing?.shareToken?.trim().orEmpty()
        val finalToken = if (customer.shareToken.isBlank()) {
            com.example.util.KhataLinkHelper.generateShareToken()
        } else {
            customer.shareToken.trim()
        }
        val tokenChanged = oldToken != finalToken
        val cleanName = customer.name.trim()
        val cleanPhone = customer.phone.trim()
        val nameChanged = existing != null && existing.name != cleanName

        val local = customer.copy(
            name = cleanName,
            phone = cleanPhone,
            shareToken = finalToken,
            needsSync = true
        )
        database.customerDao().insertCustomer(local)
        updatePendingSyncCount()

        if (firestoreManager.isInitialized) {
            val res = firestoreManager.saveCustomerWithShareLink(
                customer = local,
                oldShareToken = oldToken,
                customerNameChanged = nameChanged,
                createOrRegenerateShareLink = (existing == null || tokenChanged)
            )
            if (res.isSuccess) {
                val synced = local.copy(needsSync = false)
                database.customerDao().insertCustomer(synced)
                updatePendingSyncCount()
                return@withContext Result.success(synced)
            } else {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Failed to sync customer to cloud")
                )
            }
        }
        Result.success(local)
    }

    /**
     * Ensures a customer has a 32+ char share token and synced `shareLinks/{token}` document
     * (or regenerates the token and revokes the previous `shareLinks` document in the same batch).
     */
    suspend fun ensureCustomerShareLink(
        customerId: String,
        regenerate: Boolean = false
    ): Result<Customer> = withContext(Dispatchers.IO) {
        val existing = database.customerDao().getCustomerById(customerId)
            ?: return@withContext Result.failure(IllegalStateException("Customer not found"))

        if (!firestoreManager.isInitialized) {
            return@withContext Result.failure(
                IllegalStateException("Cloud sync is not ready. Please check your connection and sign in.")
            )
        }

        val shouldGenerate = com.example.util.KhataLinkHelper.shouldGenerateShareToken(existing, regenerate)
        val newToken = if (shouldGenerate) {
            com.example.util.KhataLinkHelper.generateShareToken()
        } else {
            existing.shareToken.trim()
        }
        val oldToken = if (shouldGenerate && existing.shareToken.isNotBlank() && existing.shareToken != newToken) {
            existing.shareToken.trim()
        } else {
            ""
        }

        val updated = existing.copy(shareToken = newToken, needsSync = true)
        val res = firestoreManager.saveCustomerWithShareLink(
            customer = updated,
            oldShareToken = oldToken,
            customerNameChanged = true,
            createOrRegenerateShareLink = true
        )
        if (res.isFailure) {
            return@withContext Result.failure(
                res.exceptionOrNull() ?: Exception("Failed to create share link in Firestore")
            )
        }

        val synced = updated.copy(needsSync = false)
        database.customerDao().insertCustomer(synced)
        updatePendingSyncCount()
        Result.success(synced)
    }

    suspend fun deleteCustomer(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = database.customerDao().getCustomerById(id)
        if (firestoreManager.isInitialized) {
            val res = firestoreManager.deleteCustomer(id, existing?.shareToken.orEmpty())
            if (res.isFailure) {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Failed to delete customer from Firestore")
                )
            }
        }
        database.customerDao().deleteCustomerById(id)
        updatePendingSyncCount()
        Result.success(Unit)
    }

    // Customer / Supplier Khata Ledger Entry
    suspend fun addLedgerEntry(entry: LedgerEntry): Result<Unit> = withContext(Dispatchers.IO) {
        val localEntry = entry.copy(needsSync = true)
        var updatedCust: Customer? = null

        database.withTransaction {
            database.ledgerDao().insertLedgerEntry(localEntry)
            if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(localEntry)) {
                val customer = database.customerDao().getCustomerById(localEntry.partyId)
                if (customer != null) {
                    val entries = database.ledgerDao().getEntriesForPartySync(customer.id)
                    val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, entries)
                    updatedCust = customer.copy(balance = newBal, needsSync = true)
                    database.customerDao().insertCustomer(updatedCust!!)
                }
            }
        }

        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val res = if (updatedCust != null) {
                firestoreManager.commitCustomerLedgerAndBalanceAtomically(updatedCust!!, localEntry)
            } else {
                firestoreManager.pushLedgerEntry(localEntry)
            }
            if (res.isSuccess) {
                database.withTransaction {
                    database.ledgerDao().insertLedgerEntry(localEntry.copy(needsSync = false))
                    updatedCust?.let { database.customerDao().insertCustomer(it.copy(needsSync = false)) }
                }
                updatePendingSyncCount()
                return@withContext Result.success(Unit)
            } else {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Failed to sync ledger entry to cloud")
                )
            }
        }
        Result.success(Unit)
    }

    // Update existing Khata Ledger Entry and mirror customer edits to public_ledger in same batch
    suspend fun updateLedgerEntry(updatedEntry: LedgerEntry): Result<Unit> = withContext(Dispatchers.IO) {
        val localEntry = updatedEntry.copy(needsSync = true)
        var updatedCust: Customer? = null

        database.withTransaction {
            database.ledgerDao().insertLedgerEntry(localEntry)
            if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(localEntry)) {
                val customer = database.customerDao().getCustomerById(localEntry.partyId)
                if (customer != null) {
                    val entries = database.ledgerDao().getEntriesForPartySync(customer.id)
                    val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, entries)
                    updatedCust = customer.copy(balance = newBal, needsSync = true)
                    database.customerDao().insertCustomer(updatedCust!!)
                }
            }
        }

        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val res = if (updatedCust != null) {
                firestoreManager.commitCustomerLedgerAndBalanceAtomically(updatedCust!!, localEntry)
            } else {
                firestoreManager.pushLedgerEntry(localEntry)
            }
            if (res.isSuccess) {
                database.withTransaction {
                    database.ledgerDao().insertLedgerEntry(localEntry.copy(needsSync = false))
                    updatedCust?.let { database.customerDao().insertCustomer(it.copy(needsSync = false)) }
                }
                updatePendingSyncCount()
                return@withContext Result.success(Unit)
            } else {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Failed to update ledger entry in cloud")
                )
            }
        }
        Result.success(Unit)
    }

    // Delete a Khata Ledger Entry and remove its public_ledger mirror in same batch
    suspend fun deleteLedgerEntry(entryId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = database.ledgerDao().getLedgerEntryById(entryId)
            ?: return@withContext Result.failure(IllegalStateException("Ledger entry not found"))

        var updatedCust: Customer? = null
        database.withTransaction {
            database.ledgerDao().deleteLedgerEntryById(entryId)
            if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(existing)) {
                val customer = database.customerDao().getCustomerById(existing.partyId)
                if (customer != null) {
                    val remaining = database.ledgerDao().getEntriesForPartySync(customer.id)
                    val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, remaining)
                    updatedCust = customer.copy(balance = newBal, needsSync = true)
                    database.customerDao().insertCustomer(updatedCust!!)
                }
            }
        }

        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val res = firestoreManager.deleteLedgerEntryAtomically(existing, updatedCust)
            if (res.isSuccess) {
                updatedCust?.let { database.customerDao().insertCustomer(it.copy(needsSync = false)) }
                updatePendingSyncCount()
                return@withContext Result.success(Unit)
            } else {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Failed to delete ledger entry from cloud")
                )
            }
        }
        Result.success(Unit)
    }

    // Customer Payment Collection
    suspend fun recordCustomerPayment(
        customerId: String,
        amount: Double,
        paymentMode: String,
        note: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val customer = database.customerDao().getCustomerById(customerId)
            ?: return@withContext Result.failure(IllegalStateException("Customer not found"))

        val ledgerEntry = LedgerEntry(
            id = java.util.UUID.randomUUID().toString(),
            partyType = "CUSTOMER",
            partyId = customer.id,
            partyName = customer.name,
            type = "PAYMENT",
            amount = amount,
            datetime = System.currentTimeMillis(),
            note = if (note.isBlank()) "Payment received via $paymentMode" else "$note ($paymentMode)",
            referenceId = "PAY_${System.currentTimeMillis()}",
            needsSync = true
        )

        lateinit var updatedCust: Customer
        database.withTransaction {
            database.ledgerDao().insertLedgerEntry(ledgerEntry)
            val entries = database.ledgerDao().getEntriesForPartySync(customer.id)
            val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, entries)
            updatedCust = customer.copy(balance = newBal, needsSync = true)
            database.customerDao().insertCustomer(updatedCust)
        }

        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val res = firestoreManager.commitCustomerLedgerAndBalanceAtomically(updatedCust, ledgerEntry)
            if (res.isSuccess) {
                database.withTransaction {
                    database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                    database.customerDao().insertCustomer(updatedCust.copy(needsSync = false))
                }
                updatePendingSyncCount()
                return@withContext Result.success(Unit)
            } else {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Saved locally, failed to sync payment to cloud")
                )
            }
        }
        Result.success(Unit)
    }

    // Approve Payment Claim in ONE batch: status -> approved, ledger entry + public_ledger mirror + customer balance
    suspend fun approvePaymentClaim(claim: PaymentClaim, confirmedBy: String): Result<Unit> = withContext(Dispatchers.IO) {
        val customer = when {
            claim.customerId.isNotBlank() -> database.customerDao().getCustomerById(claim.customerId)
            claim.shareToken.isNotBlank() -> database.customerDao().getCustomerByShareToken(claim.shareToken)
            else -> null
        } ?: return@withContext Result.failure(IllegalStateException("Customer account not found for claim"))

        val now = System.currentTimeMillis()
        val ledgerEntry = LedgerEntry(
            id = java.util.UUID.randomUUID().toString(),
            partyType = "CUSTOMER",
            partyId = customer.id,
            partyName = customer.name,
            type = "PAYMENT",
            amount = claim.claimedAmount,
            datetime = now,
            note = "Claim #${claim.id.takeLast(6)} approved: ${claim.note.ifBlank { "Online payment" }}",
            referenceId = claim.id,
            needsSync = false
        )

        val existingEntries = database.ledgerDao().getEntriesForPartySync(customer.id)
        val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, existingEntries + ledgerEntry)
        val updatedCust = customer.copy(balance = newBal, needsSync = false)
        val updatedClaim = claim.copy(
            customerId = customer.id,
            customerName = claim.customerName.ifBlank { customer.name },
            customerPhone = claim.customerPhone.ifBlank { customer.phone },
            shareToken = claim.shareToken.ifBlank { customer.shareToken },
            status = "approved",
            confirmedAt = now,
            confirmedBy = confirmedBy
        )

        if (firestoreManager.isInitialized) {
            val res = firestoreManager.approvePaymentClaimAtomically(
                claim = updatedClaim,
                confirmedBy = confirmedBy,
                ledgerEntry = ledgerEntry,
                updatedCustomer = updatedCust
            )
            if (res.isFailure) {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Failed to approve claim in Firestore")
                )
            }
        }

        database.withTransaction {
            database.paymentClaimDao().insertClaim(updatedClaim)
            database.ledgerDao().insertLedgerEntry(ledgerEntry)
            database.customerDao().insertCustomer(updatedCust)
        }
        updatePendingSyncCount()
        Result.success(Unit)
    }

    // Reject Payment Claim with optional reason
    suspend fun rejectPaymentClaim(claim: PaymentClaim, reason: String, rejectedBy: String): Result<Unit> = withContext(Dispatchers.IO) {
        val customerId = claim.customerId.ifBlank {
            if (claim.shareToken.isNotBlank()) database.customerDao().getCustomerByShareToken(claim.shareToken)?.id.orEmpty() else ""
        }
        if (customerId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Customer ID missing on claim"))
        }

        val now = System.currentTimeMillis()
        val cleanReason = reason.trim()
        val updatedClaim = claim.copy(
            customerId = customerId,
            status = "rejected",
            rejectionReason = cleanReason,
            rejectedAt = now,
            rejectedBy = rejectedBy
        )

        if (firestoreManager.isInitialized) {
            val res = firestoreManager.rejectPaymentClaim(
                claim = updatedClaim,
                reason = cleanReason,
                rejectedBy = rejectedBy,
                rejectedAt = now
            )
            if (res.isFailure) {
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Failed to reject claim in Firestore")
                )
            }
        }

        database.paymentClaimDao().insertClaim(updatedClaim)
        Result.success(Unit)
    }

    // Expense Management
    suspend fun recordExpense(expense: Expense) = withContext(Dispatchers.IO) {
        val existing = database.expenseDao().getExpenseById(expense.id)
        if (existing != null && StockOutAccountingHelper.isAutoGeneratedStockOutExpense(existing)) {
            return@withContext
        }
        val localExpense = expense.copy(needsSync = true)
        database.expenseDao().insertExpense(localExpense)
        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val res = firestoreManager.pushExpense(localExpense)
            if (res.isSuccess) {
                database.expenseDao().insertExpense(localExpense.copy(needsSync = false))
                updatePendingSyncCount()
            }
        }
    }

    suspend fun deleteExpense(id: String) = withContext(Dispatchers.IO) {
        val existing = database.expenseDao().getExpenseById(id)
        if (existing != null && StockOutAccountingHelper.isAutoGeneratedStockOutExpense(existing)) {
            return@withContext
        }
        database.expenseDao().deleteExpenseById(id)
        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            firestoreManager.deleteExpense(id)
        }
    }

    // Supplier Management
    suspend fun saveSupplier(supplier: Supplier) = withContext(Dispatchers.IO) {
        val local = supplier.copy(needsSync = true)
        database.supplierDao().insertSupplier(local)
        updatePendingSyncCount()

        if (firestoreManager.isInitialized) {
            val res = firestoreManager.pushSupplier(local)
            if (res.isSuccess) {
                database.supplierDao().insertSupplier(local.copy(needsSync = false))
                updatePendingSyncCount()
            }
        }
    }

    suspend fun deleteSupplier(id: String) = withContext(Dispatchers.IO) {
        database.supplierDao().deleteSupplierById(id)
        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            firestoreManager.deleteSupplier(id)
        }
    }

    suspend fun recordSupplierPayment(
        supplierId: String,
        amount: Double,
        paidVia: String,
        note: String
    ) = withContext(Dispatchers.IO) {
        val supplier = database.supplierDao().getSupplierById(supplierId) ?: return@withContext
        val entry = LedgerEntry(
            id = UUID.randomUUID().toString(),
            partyType = "SUPPLIER",
            partyId = supplier.id,
            partyName = supplier.name,
            type = "PAYMENT_MADE",
            amount = amount,
            datetime = System.currentTimeMillis(),
            note = if (note.isBlank()) "Payment made via $paidVia" else "$note ($paidVia)",
            referenceId = "SUP_PAY_${System.currentTimeMillis()}",
            needsSync = true
        )
        database.ledgerDao().insertLedgerEntry(entry)

        val entries = database.ledgerDao().getEntriesForPartySync(supplier.id)
        val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(supplier.id, entries)
        val updatedSupplier = supplier.copy(balance = newBal, needsSync = true)
        database.supplierDao().insertSupplier(updatedSupplier)

        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            scope.launch {
                firestoreManager.pushSupplier(updatedSupplier)
                firestoreManager.pushLedgerEntry(entry)
            }
        }
    }

    // Purchase Management
    suspend fun recordPurchase(
        purchase: Purchase,
        items: List<PurchaseItem>,
        priceUpdates: Map<String, com.example.util.ProductPriceUpdate> = emptyMap()
    ) = withContext(Dispatchers.IO) {
        val localPurchase = purchase.copy(needsSync = true)
        database.purchaseDao().insertPurchase(localPurchase)
        database.purchaseItemDao().insertPurchaseItems(items)

        // Increment stock for each item (Decimal strictly preserved! e.g. 169 stays 169.0)
        val purchaseProductsForCloud = mutableListOf<Product>()
        val catalogMirrorIds = mutableSetOf<String>()
        val nowMs = System.currentTimeMillis()
        for (item in items) {
            val priceUpdate = priceUpdates[item.productId]
            val existingProd = if (item.productId.isNotBlank()) {
                database.productDao().getProductById(item.productId)
            } else null

            if (existingProd != null) {
                val newStock = existingProd.currentStock + item.quantity
                val updatedMrp = priceUpdate?.newMrp?.takeIf { it > 0.0 } ?: existingProd.mrp
                val updatedSellingPrice = priceUpdate?.newSellingPrice?.takeIf { it > 0.0 } ?: existingProd.sellingPrice
                val updatedExpiry = priceUpdate?.expiryDate?.trim()?.takeIf { it.isNotBlank() }
                    ?: item.expiryDate.trim().takeIf { it.isNotBlank() }
                    ?: existingProd.expiryDate
                val updatedProd = existingProd.copy(
                    currentStock = newStock,
                    costPrice = if (item.unitCost > 0) item.unitCost else existingProd.costPrice,
                    mrp = updatedMrp,
                    sellingPrice = updatedSellingPrice,
                    expiryDate = updatedExpiry,
                    needsSync = true
                )
                database.productDao().insertProduct(updatedProd)
                purchaseProductsForCloud.add(updatedProd)

                val mutationType = com.example.util.OnlineCatalogPublisher.classifyProductMutation(existingProd, updatedProd)
                if (mutationType == com.example.util.CatalogMutationType.FULL_METADATA ||
                    shouldMirrorStockChange(existingProd.id, existingProd.currentStock, newStock, nowMs)
                ) {
                    catalogMirrorIds.add(existingProd.id)
                }
            }

            // If batch or MFG date specified, create or update batch
            val mfgDateClean = priceUpdate?.mfgDate?.trim().orEmpty()
            if (item.batchNumber.isNotBlank() || mfgDateClean.isNotBlank()) {
                val resolvedBatchNo = item.batchNumber.trim().ifBlank {
                    "BATCH-${System.currentTimeMillis().toString().takeLast(6)}"
                }
                val batch = com.example.data.model.ProductBatch(
                    id = UUID.randomUUID().toString(),
                    productId = item.productId,
                    batchNumber = resolvedBatchNo,
                    expiryDate = item.expiryDate,
                    costPrice = item.unitCost,
                    sellingPrice = priceUpdate?.newSellingPrice?.takeIf { it > 0.0 } ?: existingProd?.sellingPrice ?: 0.0,
                    quantity = item.quantity,
                    mfgDate = mfgDateClean,
                    needsSync = true
                )
                database.productBatchDao().insertBatch(batch)
                if (firestoreManager.isInitialized) {
                    scope.launch { firestoreManager.pushBatch(batch) }
                }
            }
        }
        if (firestoreManager.isInitialized && purchaseProductsForCloud.isNotEmpty()) {
            scope.launch {
                val prodPushRes = firestoreManager.pushProductsBatch(purchaseProductsForCloud, catalogMirrorIds)
                if (prodPushRes.isSuccess) {
                    database.productDao().insertProducts(purchaseProductsForCloud.map { it.copy(needsSync = false) })
                    markCatalogSynced(catalogMirrorIds, nowMs)
                    updatePendingSyncCount()
                }
            }
        }

        // Supplier Ledger updates
        if (localPurchase.supplierId.isNotBlank()) {
            val supplier = database.supplierDao().getSupplierById(localPurchase.supplierId)
            if (supplier != null) {
                // If there is due amount on the purchase, record PURCHASE_CREDIT
                if (localPurchase.dueAmount > 0) {
                    val creditEntry = LedgerEntry(
                        id = UUID.randomUUID().toString(),
                        partyType = "SUPPLIER",
                        partyId = supplier.id,
                        partyName = supplier.name,
                        type = "PURCHASE_CREDIT",
                        amount = localPurchase.dueAmount,
                        datetime = localPurchase.datetime,
                        note = "Purchase Invoice #${localPurchase.id.takeLast(6)} (Due)",
                        referenceId = localPurchase.id,
                        needsSync = true
                    )
                    database.ledgerDao().insertLedgerEntry(creditEntry)
                    if (firestoreManager.isInitialized) {
                        scope.launch { firestoreManager.pushLedgerEntry(creditEntry) }
                    }
                }

                // If paid amount > 0, record PAYMENT_MADE
                if (localPurchase.amountPaid > 0) {
                    val payEntry = LedgerEntry(
                        id = UUID.randomUUID().toString(),
                        partyType = "SUPPLIER",
                        partyId = supplier.id,
                        partyName = supplier.name,
                        type = "PAYMENT_MADE",
                        amount = localPurchase.amountPaid,
                        datetime = localPurchase.datetime,
                        note = "Purchase Invoice #${localPurchase.id.takeLast(6)} (Paid via ${localPurchase.paidVia})",
                        referenceId = localPurchase.id,
                        needsSync = true
                    )
                    database.ledgerDao().insertLedgerEntry(payEntry)
                    if (firestoreManager.isInitialized) {
                        scope.launch { firestoreManager.pushLedgerEntry(payEntry) }
                    }
                }

                val entries = database.ledgerDao().getEntriesForPartySync(supplier.id)
                val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(supplier.id, entries)
                val updatedSupplier = supplier.copy(balance = newBal, needsSync = true)
                database.supplierDao().insertSupplier(updatedSupplier)
                if (firestoreManager.isInitialized) {
                    scope.launch { firestoreManager.pushSupplier(updatedSupplier) }
                }
            }
        }

        updatePendingSyncCount()

        if (firestoreManager.isInitialized) {
            val res = firestoreManager.pushPurchase(localPurchase, items)
            if (res.isSuccess) {
                database.purchaseDao().insertPurchase(localPurchase.copy(needsSync = false))
                updatePendingSyncCount()
            }
        }
    }

    suspend fun deletePurchase(purchaseId: String) = withContext(Dispatchers.IO) {
        database.purchaseDao().deletePurchaseById(purchaseId)
        database.purchaseItemDao().deleteItemsForPurchase(purchaseId)
        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            firestoreManager.deletePurchase(purchaseId)
        }
    }

    // Employee Management & Cloud Sync
    suspend fun saveEmployee(employee: Employee) = withContext(Dispatchers.IO) {
        val local = employee.copy(needsSync = true)
        database.employeeDao().insertEmployee(local)
        if (canSyncWithFirestore()) {
            val res = firestoreManager.pushEmployee(local)
            if (res.isSuccess) {
                database.employeeDao().insertEmployee(local.copy(needsSync = false))
            }
        }
    }

    suspend fun deleteEmployee(id: String) = withContext(Dispatchers.IO) {
        database.employeeDao().deleteEmployeeById(id)
        if (canSyncWithFirestore()) {
            firestoreManager.deleteEmployee(id)
        }
    }

    suspend fun recordAttendance(entry: EmployeeAttendance) = withContext(Dispatchers.IO) {
        val local = entry.copy(needsSync = true)
        database.employeeAttendanceDao().insertAttendance(local)
        if (canSyncWithFirestore()) {
            val res = firestoreManager.pushAttendance(local)
            if (res.isSuccess) {
                database.employeeAttendanceDao().insertAttendance(local.copy(needsSync = false))
            }
        }
    }

    suspend fun recordSalaryDue(due: EmployeeSalaryDue) = withContext(Dispatchers.IO) {
        val local = due.copy(needsSync = true)
        database.employeeSalaryDao().insertSalaryDue(local)
        if (canSyncWithFirestore()) {
            val res = firestoreManager.pushSalaryDue(local)
            if (res.isSuccess) {
                database.employeeSalaryDao().insertSalaryDue(local.copy(needsSync = false))
            }
        }
    }

    suspend fun recordSalaryPayment(payment: EmployeeSalaryPayment) = withContext(Dispatchers.IO) {
        val local = payment.copy(needsSync = true)
        database.employeeSalaryDao().insertSalaryPayment(local)
        if (canSyncWithFirestore()) {
            val res = firestoreManager.pushSalaryPayment(local)
            if (res.isSuccess) {
                database.employeeSalaryDao().insertSalaryPayment(local.copy(needsSync = false))
            }
        }
    }

    suspend fun recordEmployeeAdvance(advance: EmployeeAdvance) = withContext(Dispatchers.IO) {
        val local = advance.copy(needsSync = true)
        database.employeeSalaryDao().insertAdvance(local)
        if (canSyncWithFirestore()) {
            val res = firestoreManager.pushEmployeeAdvance(local)
            if (res.isSuccess) {
                database.employeeSalaryDao().insertAdvance(local.copy(needsSync = false))
            }
        }
    }

    /**
     * Disburses staff salary:
     * 1. Upserts the month's EmployeeSalaryDue with accurate PAID / PARTIAL status.
     * 2. Records EmployeeSalaryPayment.
     * 3. Optionally marks all PENDING advances for this employee as DEDUCTED.
     * 4. Logs a corresponding Store Expense ("Staff Salary") so Expenses & P&L stay accurate.
     */
    suspend fun disburseSalaryWithExpense(
        employee: Employee,
        monthYear: String,
        grossEarnedForMonth: Double,
        alreadyPaidBefore: Double,
        payoutAmount: Double,
        deductPendingAdvances: Boolean,
        pendingAdvancesAmount: Double,
        paymentMode: String = "CASH",
        note: String = ""
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val todayDate = com.example.util.StaffPayrollCalculator.formatDate(now)
        val effectiveSettled = alreadyPaidBefore + payoutAmount + if (deductPendingAdvances) pendingAdvancesAmount else 0.0
        val dueStatus = if (effectiveSettled + 0.01 >= grossEarnedForMonth && grossEarnedForMonth > 0.0) {
            "PAID"
        } else {
            "PARTIAL"
        }

        val due = EmployeeSalaryDue(
            id = "${employee.id}_$monthYear",
            employeeId = employee.id,
            employeeName = employee.name,
            monthYear = monthYear,
            amount = grossEarnedForMonth.coerceAtLeast(payoutAmount),
            calculatedDate = now,
            status = dueStatus,
            needsSync = true
        )
        recordSalaryDue(due)

        val paymentNote = buildString {
            append(note.trim().ifBlank { "Salary ($monthYear)" })
            if (deductPendingAdvances && pendingAdvancesAmount > 0.0) {
                append(" • Deducted Adv ₹${"%.0f".format(pendingAdvancesAmount)}")
            }
        }
        val payment = EmployeeSalaryPayment(
            id = UUID.randomUUID().toString(),
            employeeId = employee.id,
            employeeName = employee.name,
            amount = payoutAmount,
            paymentDate = now,
            paymentMode = paymentMode,
            note = paymentNote,
            needsSync = true
        )
        recordSalaryPayment(payment)

        if (deductPendingAdvances) {
            val pendingList = database.employeeSalaryDao().getPendingAdvancesForEmployeeSync(employee.id)
            pendingList.forEach { adv ->
                recordEmployeeAdvance(adv.copy(status = "DEDUCTED", needsSync = true))
            }
        }

        if (payoutAmount > 0.0) {
            val expense = Expense(
                id = "sal_exp_${payment.id}",
                date = todayDate,
                category = "Staff Salary",
                amount = payoutAmount,
                note = "${employee.name} ($monthYear) — $paymentNote",
                needsSync = true
            )
            recordExpense(expense)
        }
    }

    /**
     * Issues a staff advance and logs a matching Store Expense ("Staff Advance").
     */
    suspend fun issueAdvanceWithExpense(
        employee: Employee,
        amount: Double,
        note: String = ""
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val todayDate = com.example.util.StaffPayrollCalculator.formatDate(now)
        val advance = EmployeeAdvance(
            id = UUID.randomUUID().toString(),
            employeeId = employee.id,
            employeeName = employee.name,
            amount = amount,
            date = now,
            note = note.trim().ifBlank { "Salary Advance" },
            status = "PENDING",
            needsSync = true
        )
        recordEmployeeAdvance(advance)

        if (amount > 0.0) {
            val expense = Expense(
                id = "adv_exp_${advance.id}",
                date = todayDate,
                category = "Staff Advance",
                amount = amount,
                note = "${employee.name} — ${advance.note}",
                needsSync = true
            )
            recordExpense(expense)
        }
    }

    suspend fun restoreBackup(data: RestoredBackupData) = withContext(Dispatchers.IO) {
        if (data.products.isNotEmpty()) database.productDao().insertProducts(data.products)
        if (data.customers.isNotEmpty()) database.customerDao().insertCustomers(data.customers)
        if (data.suppliers.isNotEmpty()) database.supplierDao().insertSuppliers(data.suppliers)
        if (data.expenses.isNotEmpty()) database.expenseDao().insertExpenses(data.expenses)
        data.employees.forEach { emp -> database.employeeDao().insertEmployee(emp) }
        updatePendingSyncCount()
    }

    suspend fun pushStoreSettingsToCloud(
        storeName: String,
        proprietor: String,
        phone: String,
        address: String,
        upiId: String,
        onlineOrderingEnabled: Boolean,
        homeDeliveryEnabled: Boolean
    ) = withContext(Dispatchers.IO) {
        com.example.ui.screens.StorePreferences.saveCloudStoreProfile(
            context = context,
            storeName = storeName,
            address = address,
            phone = phone
        )
        if (firestoreManager.isInitialized) {
            firestoreManager.pushStoreSettings(
                storeName = storeName,
                proprietor = proprietor,
                phone = phone,
                address = address,
                upiId = upiId,
                onlineOrderingEnabled = onlineOrderingEnabled,
                homeDeliveryEnabled = homeDeliveryEnabled
            )
        }
    }

    private suspend fun normalizeSaleItemsWithProducts(items: List<SaleItem>): List<SaleItem> {
        val productDao = database.productDao()
        return items.map { item ->
            val prod = if (item.productId.isNotBlank()) productDao.getProductById(item.productId) else null
            SaleCostCalculator.normalizeSaleItem(item, prod)
        }
    }

    private fun isNetworkConnected(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    // Record POS Sale atomically (Room transaction + single Firestore WriteBatch).
    // Validates Credit customer invariant upfront; if online atomic Firestore commit fails,
    // rolls back local Room changes so partial writes are never persisted.
    suspend fun recordSale(
        sale: Sale,
        items: List<SaleItem>,
        selectedCustomerFallback: Customer? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (sale.isHeld || sale.paymentMode == "HOLD") {
            holdSale(sale, items)
            return@withContext Result.success(Unit)
        }

        val validation = PosCreditSaleLogic.validateRepositorySale(sale)
        if (validation.isFailure) {
            return@withContext validation
        }

        if (!inFlightSaleIds.add(sale.id)) {
            Log.w(TAG, "Ignoring duplicate in-flight sale ${sale.id}")
            return@withContext Result.success(Unit)
        }
        var burstSignature: String? = null
        try {
            val existingSale = database.saleDao().getSaleById(sale.id)
            if (existingSale != null && !existingSale.isHeld) {
                Log.w(TAG, "Ignoring already-recorded sale ${sale.id}")
                return@withContext Result.success(Unit)
            }

            val itemSignature = items.joinToString("|") {
                "${it.productId}:${it.unitType}:${"%.3f".format(it.quantity)}:${"%.2f".format(it.unitPrice)}:${it.variantBarcode}"
            }
            val computedBurstSignature = "${sale.paymentMode.uppercase()}|${sale.customerId}|${"%.2f".format(sale.finalAmount)}|$itemSignature"
            val nowMs = System.currentTimeMillis()
            val lastSeenMs = recentSaleSignatures[computedBurstSignature]
            if (lastSeenMs != null && (nowMs - lastSeenMs) in 0L..2000L) {
                Log.w(TAG, "Ignoring accidental double-tap duplicate sale within 2s window")
                return@withContext Result.success(Unit)
            }

            val normalizedItems = normalizeSaleItemsWithProducts(items)
            val localSale = sale.copy(needsSync = true, isHeld = false)

            // Verify customer exists before mutating anything if this sale creates a Khata due
            val originalCustomer: Customer? = if (localSale.dueAmount > 0.005) {
                if (localSale.customerId.isBlank()) {
                    return@withContext Result.failure(
                        IllegalArgumentException(PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN)
                    )
                }
                database.customerDao().getCustomerById(localSale.customerId)
                    ?: selectedCustomerFallback?.takeIf { it.id == localSale.customerId }
                    ?: return@withContext Result.failure(
                        IllegalStateException(PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN)
                    )
            } else null

            // Pre-compute cumulative stock deductions per productId and keep originals for rollback
            val originalProductsMap = linkedMapOf<String, Product>()
            val updatedProductsMap = linkedMapOf<String, Product>()
            for (item in normalizedItems) {
                val currentProd = updatedProductsMap[item.productId]
                    ?: database.productDao().getProductById(item.productId)?.also {
                        originalProductsMap[it.id] = it
                    }
                if (currentProd != null) {
                    val deductBaseQty = item.quantity * com.example.util.PosCartLogic.toBaseMultiplier(currentProd, item.unitType)
                    val newStock = (currentProd.currentStock - deductBaseQty).coerceAtLeast(0.0)
                    updatedProductsMap[currentProd.id] = currentProd.copy(currentStock = newStock, needsSync = true)
                }
            }
            val updatedProducts = updatedProductsMap.values.toList()
            val originalProducts = originalProductsMap.values.toList()

            // Pre-compute Khata ledger entry & updated customer balance when dueAmount > 0
            var ledgerEntry: LedgerEntry? = null
            var updatedCustomer: Customer? = null
            if (localSale.dueAmount > 0.005 && originalCustomer != null) {
                val entry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = originalCustomer.id,
                    partyName = originalCustomer.name,
                    type = "SALE_CREDIT",
                    amount = localSale.dueAmount,
                    datetime = localSale.datetime,
                    note = "Sale Invoice ${com.example.util.BengaliReceiptTranslator.formatBillNumber(localSale.id)} (Credit)",
                    referenceId = localSale.id,
                    dueDate = localSale.dueDate,
                    needsSync = true
                )
                val existingEntries = database.ledgerDao().getEntriesForPartySync(originalCustomer.id)
                val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(
                    originalCustomer.id,
                    existingEntries + entry
                )
                ledgerEntry = entry
                updatedCustomer = originalCustomer.copy(balance = newBal, needsSync = true)
            }

            recentSaleSignatures[computedBurstSignature] = nowMs
            burstSignature = computedBurstSignature
            if (recentSaleSignatures.size > 32) {
                recentSaleSignatures.entries.removeIf { nowMs - it.value > 10_000L }
            }

            // 1. Atomic local Room transaction (all-or-nothing)
            try {
                database.withTransaction {
                    database.saleDao().insertSale(localSale)
                    database.saleItemDao().insertSaleItems(normalizedItems)
                    for (prod in updatedProducts) {
                        database.productDao().insertProduct(prod)
                    }
                    if (ledgerEntry != null) {
                        database.ledgerDao().insertLedgerEntry(ledgerEntry)
                    }
                    if (updatedCustomer != null) {
                        database.customerDao().insertCustomer(updatedCustomer)
                    }
                }
            } catch (e: Exception) {
                burstSignature?.let { recentSaleSignatures.remove(it) }
                Log.e(TAG, "Atomic local Room sale transaction failed", e)
                return@withContext Result.failure(e)
            }

            updatePendingSyncCount()

            // 2. Atomic Firestore WriteBatch (single batch for sale, items, stock, throttled catalog mirror, customer, ledger)
            val catalogMirrorProducts = updatedProducts.filter { newP ->
                val orig = originalProductsMap[newP.id]
                orig != null && shouldMirrorStockChange(
                    productId = newP.id,
                    oldStock = orig.currentStock,
                    newStock = newP.currentStock,
                    nowMs = nowMs
                )
            }
            val catalogMirrorIds = catalogMirrorProducts.map { it.id }

            if (firestoreManager.isInitialized) {
                if (isNetworkConnected()) {
                    val batchResult = withTimeoutOrNull(10_000L) {
                        firestoreManager.commitSaleAtomically(
                            sale = localSale,
                            items = normalizedItems,
                            updatedProducts = updatedProducts,
                            updatedCustomer = updatedCustomer,
                            ledgerEntry = ledgerEntry,
                            catalogMirrorProducts = catalogMirrorProducts
                        )
                    }

                    when {
                        batchResult == null -> {
                            // Network stalled/dropped mid-commit: keep offline-first local transaction (needsSync = true)
                            scope.launch {
                                val retryRes = firestoreManager.commitSaleAtomically(
                                    sale = localSale,
                                    items = normalizedItems,
                                    updatedProducts = updatedProducts,
                                    updatedCustomer = updatedCustomer,
                                    ledgerEntry = ledgerEntry,
                                    catalogMirrorProducts = catalogMirrorProducts
                                )
                                if (retryRes.isSuccess && localSale.id !in deletedSaleIds) {
                                    markSaleBundleSynced(localSale, updatedProducts, updatedCustomer, ledgerEntry, catalogMirrorIds)
                                }
                            }
                        }
                        batchResult.isSuccess -> {
                            if (localSale.id !in deletedSaleIds) {
                                markSaleBundleSynced(localSale, updatedProducts, updatedCustomer, ledgerEntry, catalogMirrorIds)
                            }
                        }
                        else -> {
                            // Firestore batch rejected: roll back local Room transaction so nothing is saved
                            rollbackLocalSaleTransaction(
                                saleId = localSale.id,
                                originalProducts = originalProducts,
                                originalCustomer = originalCustomer,
                                ledgerEntryId = ledgerEntry?.id
                            )
                            burstSignature?.let { recentSaleSignatures.remove(it) }
                            updatePendingSyncCount()
                            return@withContext Result.failure(
                                batchResult.exceptionOrNull() ?: Exception("Failed to save sale to cloud")
                            )
                        }
                    }
                } else {
                    // Offline-first: local Room transaction already committed atomically with needsSync = true.
                    // Queue single atomic Firestore WriteBatch for when connectivity returns.
                    scope.launch {
                        val offlineRes = firestoreManager.commitSaleAtomically(
                            sale = localSale,
                            items = normalizedItems,
                            updatedProducts = updatedProducts,
                            updatedCustomer = updatedCustomer,
                            ledgerEntry = ledgerEntry,
                            catalogMirrorProducts = catalogMirrorProducts
                        )
                        if (offlineRes.isSuccess && localSale.id !in deletedSaleIds) {
                            markSaleBundleSynced(localSale, updatedProducts, updatedCustomer, ledgerEntry, catalogMirrorIds)
                        }
                    }
                }
            }

            Result.success(Unit)
        } finally {
            inFlightSaleIds.remove(sale.id)
        }
    }

    private suspend fun markSaleBundleSynced(
        localSale: Sale,
        updatedProducts: List<Product>,
        updatedCustomer: Customer?,
        ledgerEntry: LedgerEntry?,
        catalogMirrorIds: List<String> = emptyList()
    ) {
        database.withTransaction {
            database.saleDao().insertSale(localSale.copy(needsSync = false))
            for (prod in updatedProducts) {
                database.productDao().insertProduct(prod.copy(needsSync = false))
            }
            if (updatedCustomer != null) {
                database.customerDao().insertCustomer(updatedCustomer.copy(needsSync = false))
            }
            if (ledgerEntry != null) {
                database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
            }
        }
        if (catalogMirrorIds.isNotEmpty()) {
            markCatalogSynced(catalogMirrorIds)
        }
        updatePendingSyncCount()
    }

    private suspend fun rollbackLocalSaleTransaction(
        saleId: String,
        originalProducts: List<Product>,
        originalCustomer: Customer?,
        ledgerEntryId: String?
    ) {
        try {
            database.withTransaction {
                database.saleDao().deleteSaleById(saleId)
                database.saleItemDao().deleteItemsForSale(saleId)
                for (prod in originalProducts) {
                    database.productDao().insertProduct(prod)
                }
                if (ledgerEntryId != null) {
                    database.ledgerDao().deleteLedgerEntryById(ledgerEntryId)
                }
                if (originalCustomer != null) {
                    database.customerDao().insertCustomer(originalCustomer)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to roll back local sale transaction $saleId", e)
        }
    }

    // Hold Sale
    suspend fun holdSale(sale: Sale, items: List<SaleItem>) = withContext(Dispatchers.IO) {
        val normalizedItems = normalizeSaleItemsWithProducts(items)
        val heldSale = sale.copy(isHeld = true, paymentMode = "HOLD", needsSync = false)
        database.saleDao().insertSale(heldSale)
        database.saleItemDao().insertSaleItems(normalizedItems)
    }

    // Delete Held Sale
    suspend fun deleteHeldSale(saleId: String) = withContext(Dispatchers.IO) {
        database.saleDao().deleteSaleById(saleId)
        database.saleItemDao().deleteItemsForSale(saleId)
    }

    // Delete Completed Sale (with stock restoration, customer Khata reversal & Firestore cleanup)
    suspend fun deleteSale(saleId: String) = withContext(Dispatchers.IO) {
        val sale = database.saleDao().getSaleById(saleId) ?: return@withContext
        val items = database.saleItemDao().getItemsForSaleSync(saleId)
        val linkedLedgerEntries = database.ledgerDao().getEntriesByReferenceId(saleId)

        deletedSaleIds.add(saleId)
        com.example.ui.screens.StorePreferences.addDeletedSaleId(context, saleId)

        val wasCompletedSale = !sale.isHeld && !sale.paymentMode.equals("HOLD", ignoreCase = true)
        if (wasCompletedSale) {
            // 1. Restore product stock in base units
            val restoredProducts = mutableListOf<Product>()
            val catalogMirrorIds = mutableSetOf<String>()
            val nowMs = System.currentTimeMillis()
            for (item in items) {
                if (item.productId.isBlank()) continue
                val prod = database.productDao().getProductById(item.productId) ?: continue
                val restoreBaseQty = item.quantity * com.example.util.PosCartLogic.toBaseMultiplier(prod, item.unitType)
                val newStock = (prod.currentStock + restoreBaseQty).coerceAtLeast(0.0)
                val updatedProd = prod.copy(
                    currentStock = newStock,
                    needsSync = true
                )
                database.productDao().insertProduct(updatedProd)
                restoredProducts.add(updatedProd)
                if (shouldMirrorStockChange(prod.id, prod.currentStock, newStock, nowMs)) {
                    catalogMirrorIds.add(prod.id)
                }
            }
            if (firestoreManager.isInitialized && restoredProducts.isNotEmpty()) {
                scope.launch {
                    val res = firestoreManager.pushProductsBatch(restoredProducts, catalogMirrorIds)
                    if (res.isSuccess) {
                        database.productDao().insertProducts(restoredProducts.map { it.copy(needsSync = false) })
                        markCatalogSynced(catalogMirrorIds, nowMs)
                        updatePendingSyncCount()
                    }
                }
            }

            // 2. Remove linked credit ledger entries & recalculate customer Khata balance
            if (linkedLedgerEntries.isNotEmpty()) {
                database.ledgerDao().deleteEntriesByReferenceId(saleId)
            }
            var updatedCustomerForDelete: Customer? = null
            if (sale.customerId.isNotBlank() && (sale.dueAmount > 0.0 || linkedLedgerEntries.isNotEmpty())) {
                val customer = database.customerDao().getCustomerById(sale.customerId)
                if (customer != null) {
                    val remainingEntries = database.ledgerDao().getEntriesForPartySync(customer.id)
                    val recalculatedBalance = if (remainingEntries.isNotEmpty() || linkedLedgerEntries.isNotEmpty()) {
                        com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, remainingEntries)
                    } else {
                        (customer.balance - sale.dueAmount).coerceAtLeast(0.0)
                    }
                    val updatedCust = customer.copy(balance = recalculatedBalance, needsSync = true)
                    database.customerDao().insertCustomer(updatedCust)
                    updatedCustomerForDelete = updatedCust
                }
            }

            // 3. Remove sale and line items locally
            database.saleDao().deleteSaleById(saleId)
            database.saleItemDao().deleteItemsForSale(saleId)
            updatePendingSyncCount()

            // 4. Delete from Firestore (sales, sale_items, ledger_entries, public_ledger mirror, and update customer balance)
            if (firestoreManager.isInitialized) {
                val itemIds = items.map { it.id }
                val ledgerIds = linkedLedgerEntries.map { it.id }
                val custTarget = updatedCustomerForDelete
                scope.launch {
                    val deleteRes = firestoreManager.deleteSale(
                        saleId = saleId,
                        itemIds = itemIds,
                        ledgerEntryIds = ledgerIds,
                        customerId = sale.customerId,
                        updatedCustomer = custTarget
                    )
                    if (deleteRes.isSuccess && custTarget != null) {
                        database.customerDao().insertCustomer(custTarget.copy(needsSync = false))
                        updatePendingSyncCount()
                    }
                }
            }
            return@withContext
        }

        // 3. Remove held sale and line items locally
        database.saleDao().deleteSaleById(saleId)
        database.saleItemDao().deleteItemsForSale(saleId)
        updatePendingSyncCount()

        // 4. Delete from Firestore in background
        if (firestoreManager.isInitialized) {
            val itemIds = items.map { it.id }
            val ledgerIds = linkedLedgerEntries.map { it.id }
            scope.launch {
                firestoreManager.deleteSale(
                    saleId = saleId,
                    itemIds = itemIds,
                    ledgerEntryIds = ledgerIds,
                    customerId = sale.customerId
                )
            }
        }
    }

    // Record Sale Return or Replacement / Exchange
    suspend fun recordSaleReturn(saleReturn: SaleReturn, returnItems: List<ReturnItem>) = withContext(Dispatchers.IO) {
        val localReturn = saleReturn.copy(
            voucherNumber = saleReturn.voucherNumber.ifBlank { saleReturn.id },
            needsSync = true
        )
        val normalizedItems = returnItems.map { item ->
            item.copy(
                id = item.id.ifBlank { UUID.randomUUID().toString() },
                returnId = localReturn.id
            )
        }

        database.withTransaction {
            database.saleReturnDao().insertReturn(localReturn)
            database.returnItemDao().insertReturnItems(normalizedItems)
        }

        // Apply net inventory adjustments in base units: +baseQty for returned items, -baseQty for replacement items
        val productMap = database.productDao().getAllProductsSync().associateBy { it.id }
        val stockDeltas = com.example.util.ReturnExchangeCalculator.computeStockDeltas(normalizedItems, productMap)
        val updatedProducts = mutableListOf<Product>()
        val catalogMirrorIds = mutableSetOf<String>()
        val nowMs = System.currentTimeMillis()
        for ((productId, delta) in stockDeltas) {
            if (kotlin.math.abs(delta) < 0.0005) continue
            val prod = productMap[productId] ?: database.productDao().getProductById(productId)
            if (prod != null) {
                val newStock = com.example.util.ReturnExchangeCalculator.roundQty(
                    (prod.currentStock + delta).coerceAtLeast(0.0)
                )
                val updatedProd = prod.copy(
                    currentStock = newStock,
                    needsSync = true
                )
                database.productDao().insertProduct(updatedProd)
                updatedProducts.add(updatedProd)
                if (shouldMirrorStockChange(prod.id, prod.currentStock, newStock, nowMs)) {
                    catalogMirrorIds.add(prod.id)
                }
            }
        }
        if (firestoreManager.isInitialized && updatedProducts.isNotEmpty()) {
            scope.launch {
                val prodPushRes = firestoreManager.pushProductsBatch(updatedProducts, catalogMirrorIds)
                if (prodPushRes.isSuccess) {
                    database.productDao().insertProducts(updatedProducts.map { it.copy(needsSync = false) })
                    markCatalogSynced(catalogMirrorIds, nowMs)
                    updatePendingSyncCount()
                }
            }
        }

        // Adjust customer Khata balance ONLY when settlement mode is explicitly KHATA
        val khataEffect = com.example.util.ReturnExchangeCalculator.resolveKhataLedgerEffect(localReturn)
        if (khataEffect != null) {
            val customer = database.customerDao().getCustomerById(localReturn.customerId)
            if (customer != null) {
                val newBalance = com.example.util.ReturnExchangeCalculator.round2(
                    customer.balance + khataEffect.balanceDelta
                )
                val updatedCust = customer.copy(
                    balance = newBalance,
                    needsSync = true
                )
                val notePrefix = if (khataEffect.ledgerType == "REPLACEMENT_DUE") {
                    "Exchange Difference • Voucher #${localReturn.voucherNumber}"
                } else {
                    "Return Refund • Voucher #${localReturn.voucherNumber}"
                }
                val ledgerNote = if (localReturn.note.isNotBlank()) "$notePrefix (${localReturn.note})" else notePrefix
                val ledgerEntry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = customer.id,
                    partyName = customer.name,
                    type = khataEffect.ledgerType,
                    amount = khataEffect.amount,
                    datetime = localReturn.datetime,
                    note = ledgerNote,
                    referenceId = localReturn.id,
                    needsSync = true
                )
                database.withTransaction {
                    database.customerDao().insertCustomer(updatedCust)
                    database.ledgerDao().insertLedgerEntry(ledgerEntry)
                }

                if (firestoreManager.isInitialized) {
                    scope.launch {
                        val res = firestoreManager.commitCustomerLedgerAndBalanceAtomically(updatedCust, ledgerEntry)
                        if (res.isSuccess) {
                            database.withTransaction {
                                database.customerDao().insertCustomer(updatedCust.copy(needsSync = false))
                                database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                            }
                            updatePendingSyncCount()
                        }
                    }
                }
            }
        }

        updatePendingSyncCount()

        if (firestoreManager.isInitialized) {
            val res = firestoreManager.pushSaleReturn(localReturn, normalizedItems)
            if (res.isSuccess && localReturn.id !in deletedReturnIds) {
                database.saleReturnDao().insertReturn(localReturn.copy(needsSync = false))
                updatePendingSyncCount()
            }
        }
    }

    // Undo / Delete Return or Replacement Voucher (reverses base-unit stock, removes Khata ledger & deletes locally + Firestore)
    suspend fun deleteSaleReturn(returnId: String) = withContext(Dispatchers.IO) {
        val saleReturn = database.saleReturnDao().getReturnById(returnId) ?: return@withContext
        val items = database.returnItemDao().getItemsForReturnSync(returnId)
        val linkedLedgerEntries = database.ledgerDao().getEntriesByReferenceId(returnId)

        deletedReturnIds.add(returnId)
        com.example.ui.screens.StorePreferences.addDeletedReturnId(context, returnId)

        // 1. Reverse net inventory adjustments applied by this voucher
        val productMap = database.productDao().getAllProductsSync().associateBy { it.id }
        val forwardDeltas = com.example.util.ReturnExchangeCalculator.computeStockDeltas(items, productMap)
        val reversedProducts = mutableListOf<Product>()
        val catalogMirrorIds = mutableSetOf<String>()
        val nowMs = System.currentTimeMillis()
        for ((productId, forwardDelta) in forwardDeltas) {
            if (kotlin.math.abs(forwardDelta) < 0.0005) continue
            val prod = productMap[productId] ?: database.productDao().getProductById(productId) ?: continue
            val newStock = com.example.util.ReturnExchangeCalculator.roundQty(
                (prod.currentStock - forwardDelta).coerceAtLeast(0.0)
            )
            val updatedProd = prod.copy(
                currentStock = newStock,
                needsSync = true
            )
            database.productDao().insertProduct(updatedProd)
            reversedProducts.add(updatedProd)
            if (shouldMirrorStockChange(prod.id, prod.currentStock, newStock, nowMs)) {
                catalogMirrorIds.add(prod.id)
            }
        }
        if (firestoreManager.isInitialized && reversedProducts.isNotEmpty()) {
            scope.launch {
                val res = firestoreManager.pushProductsBatch(reversedProducts, catalogMirrorIds)
                if (res.isSuccess) {
                    database.productDao().insertProducts(reversedProducts.map { it.copy(needsSync = false) })
                    markCatalogSynced(catalogMirrorIds, nowMs)
                    updatePendingSyncCount()
                }
            }
        }

        // 2. Remove linked Khata ledger entries & recalculate customer balance
        if (linkedLedgerEntries.isNotEmpty()) {
            database.ledgerDao().deleteEntriesByReferenceId(returnId)
        }
        val khataEffect = com.example.util.ReturnExchangeCalculator.resolveKhataLedgerEffect(saleReturn)
        var updatedCustomerForDelete: Customer? = null
        if (saleReturn.customerId.isNotBlank() && (khataEffect != null || linkedLedgerEntries.isNotEmpty())) {
            val customer = database.customerDao().getCustomerById(saleReturn.customerId)
            if (customer != null) {
                val remainingEntries = database.ledgerDao().getEntriesForPartySync(customer.id)
                val recalculatedBalance = if (remainingEntries.isNotEmpty() || linkedLedgerEntries.isNotEmpty()) {
                    com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, remainingEntries)
                } else {
                    com.example.util.ReturnExchangeCalculator.round2(
                        customer.balance - (khataEffect?.balanceDelta ?: 0.0)
                    )
                }
                val updatedCust = customer.copy(balance = recalculatedBalance, needsSync = true)
                database.customerDao().insertCustomer(updatedCust)
                updatedCustomerForDelete = updatedCust
            }
        }

        // 3. Delete voucher and line items locally
        database.withTransaction {
            database.saleReturnDao().deleteReturnById(returnId)
            database.returnItemDao().deleteItemsForReturn(returnId)
        }
        updatePendingSyncCount()

        // 4. Delete from Firestore (sales_returns, return_items, ledger_entries, public_ledger, customer balance)
        if (firestoreManager.isInitialized) {
            val itemIds = items.map { it.id }
            val ledgerIds = linkedLedgerEntries.map { it.id }
            val custTarget = updatedCustomerForDelete
            scope.launch {
                val deleteRes = firestoreManager.deleteSaleReturn(
                    returnId = returnId,
                    itemIds = itemIds,
                    ledgerEntryIds = ledgerIds,
                    customerId = saleReturn.customerId,
                    updatedCustomer = custTarget
                )
                if (deleteRes.isSuccess && custTarget != null) {
                    database.customerDao().insertCustomer(custTarget.copy(needsSync = false))
                    updatePendingSyncCount()
                }
            }
        }
    }

    /**
     * Pushes pending local rows (needsSync = true) to Firestore and marks them synced.
     */
    suspend fun pushPendingLocalChanges(): Boolean = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            updatePendingSyncCount()
            return@withContext false
        }

        var anyFailed = false
        val productDao = database.productDao()
        val customerDao = database.customerDao()
        val saleDao = database.saleDao()
        val saleItemDao = database.saleItemDao()
        val expenseDao = database.expenseDao()
        val ledgerDao = database.ledgerDao()
        val stockOutDao = database.stockOutDao()
        val batchDao = database.productBatchDao()

        // 1. Pending Products (batched, normalizing local/oversized photos and mirroring public_catalog)
        val rawPendingProducts = productDao.getProductsNeedingSync()
        if (rawPendingProducts.isNotEmpty()) {
            val pendingProducts = rawPendingProducts.map { prod ->
                val norm = com.example.util.PhotoCompressor.normalizeForCatalog(context, prod.imageUri)
                if (norm.wasUpgraded) prod.copy(imageUri = norm.resolvedUri) else prod
            }
            val upgradedLocal = pendingProducts.filterIndexed { idx, prod ->
                prod.imageUri != rawPendingProducts[idx].imageUri
            }
            if (upgradedLocal.isNotEmpty()) {
                productDao.insertProducts(upgradedLocal)
            }
            val syncNowMs = System.currentTimeMillis()
            val mirrorIds = pendingProducts.filter { prod ->
                prod.id in pendingCatalogMetaIds ||
                    shouldMirrorStockChange(
                        productId = prod.id,
                        oldStock = prod.currentStock,
                        newStock = prod.currentStock,
                        nowMs = syncNowMs
                    )
            }.map { it.id }.toSet()

            val result = firestoreManager.pushProductsBatch(pendingProducts, mirrorIds)
            if (result.isSuccess) {
                productDao.insertProducts(pendingProducts.map { it.copy(needsSync = false) })
                markCatalogSynced(mirrorIds, syncNowMs)
            } else {
                anyFailed = true
            }
        }

        // 2. Pending Batches
        val pendingBatches = batchDao.getBatchesNeedingSync()
        for (batch in pendingBatches) {
            val result = firestoreManager.pushBatch(batch)
            if (result.isSuccess) {
                batchDao.insertBatch(batch.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        // 3. Pending Customers
        val pendingCustomers = customerDao.getCustomersNeedingSync()
        for (cust in pendingCustomers) {
            val result = firestoreManager.saveCustomerWithShareLink(
                customer = cust,
                customerNameChanged = true,
                createOrRegenerateShareLink = cust.shareToken.isNotBlank()
            )
            if (result.isSuccess) {
                customerDao.insertCustomer(cust.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        // 4. Pending Sales
        val pendingSales = saleDao.getSalesNeedingSync()
        for (sale in pendingSales) {
            val rawItems = saleItemDao.getItemsForSaleSync(sale.id)
            val items = normalizeSaleItemsWithProducts(rawItems)
            if (items != rawItems && items.isNotEmpty()) {
                saleItemDao.insertSaleItems(items)
            }
            val result = firestoreManager.pushSale(sale, items)
            if (result.isSuccess) {
                saleDao.insertSale(sale.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        // 5. Pending Expenses
        val pendingExpenses = expenseDao.getExpensesNeedingSync()
        for (exp in pendingExpenses) {
            val result = firestoreManager.pushExpense(exp)
            if (result.isSuccess) {
                expenseDao.insertExpense(exp.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        // 6. Pending Ledger
        val pendingLedger = ledgerDao.getLedgerEntriesNeedingSync()
        for (entry in pendingLedger) {
            val result = firestoreManager.pushLedgerEntry(entry)
            if (result.isSuccess) {
                ledgerDao.insertLedgerEntry(entry.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        // 7. Pending Stock Out
        val pendingStockOut = stockOutDao.getStockOutNeedingSync()
        for (so in pendingStockOut) {
            val result = firestoreManager.pushStockOut(so)
            if (result.isSuccess) {
                stockOutDao.insertStockOut(so.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        // 8. Pending Suppliers
        val supplierDao = database.supplierDao()
        val pendingSuppliers = supplierDao.getSuppliersNeedingSync()
        for (sup in pendingSuppliers) {
            val result = firestoreManager.pushSupplier(sup)
            if (result.isSuccess) {
                supplierDao.insertSupplier(sup.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        // 9. Pending Purchases
        val purchaseDao = database.purchaseDao()
        val purchaseItemDao = database.purchaseItemDao()
        val pendingPurchases = purchaseDao.getPurchasesNeedingSync()
        for (purch in pendingPurchases) {
            val items = purchaseItemDao.getItemsForPurchaseSync(purch.id)
            val result = firestoreManager.pushPurchase(purch, items)
            if (result.isSuccess) {
                purchaseDao.insertPurchase(purch.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        // 10. Pending Sale Returns & Replacements
        val saleReturnDao = database.saleReturnDao()
        val returnItemDao = database.returnItemDao()
        val pendingReturns = saleReturnDao.getReturnsNeedingSync()
        for (ret in pendingReturns) {
            if (ret.id in deletedReturnIds) continue
            val items = returnItemDao.getItemsForReturnSync(ret.id)
            val result = firestoreManager.pushSaleReturn(ret, items)
            if (result.isSuccess && ret.id !in deletedReturnIds) {
                saleReturnDao.insertReturn(ret.copy(needsSync = false))
            } else {
                anyFailed = true
            }
        }

        updatePendingSyncCount()

        if (!anyFailed) {
            DataSyncManager.recordSuccess("Pushed all local changes to Firestore")
            DataSyncManager.setStatus(SyncStatus.LIVE_ACTIVE)
        }

        !anyFailed
    }

    private suspend fun updatePendingSyncCount() = withContext(Dispatchers.IO) {
        val p = database.productDao().getProductsNeedingSync().size
        val b = database.productBatchDao().getBatchesNeedingSync().size
        val c = database.customerDao().getCustomersNeedingSync().size
        val s = database.saleDao().getSalesNeedingSync().size
        val r = database.saleReturnDao().getReturnsNeedingSync().size
        val e = database.expenseDao().getExpensesNeedingSync().size
        val l = database.ledgerDao().getLedgerEntriesNeedingSync().size
        val so = database.stockOutDao().getStockOutNeedingSync().size
        val sup = database.supplierDao().getSuppliersNeedingSync().size
        val pur = database.purchaseDao().getPurchasesNeedingSync().size

        val total = p + b + c + s + r + e + l + so + sup + pur
        DataSyncManager.setPendingCount(total)
    }

    suspend fun backfillPublicKhataHistory(): Result<com.example.data.firestore.BackfillResult> = withContext(Dispatchers.IO) {
        val entries = database.ledgerDao().getAllLedgerEntriesSync()
        firestoreManager.backfillPublicKhataHistory(entries)
    }

    suspend fun publishOnlineCatalog(
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<com.example.util.PublishCatalogResult> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            val msg = if (!firestoreManager.isInitialized) {
                "Firebase is not configured"
            } else {
                "Sign in as authorized staff to publish online catalog"
            }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        val rawProducts = database.productDao().getAllProductsSync()
        val upgradedProducts = mutableListOf<Product>()
        val upgradedIds = mutableSetOf<String>()
        var failedPhotoCount = 0

        val normalizedProducts = rawProducts.map { product ->
            val norm = com.example.util.PhotoCompressor.normalizeForCatalog(context, product.imageUri)
            if (norm.hadUnreadableSource) {
                failedPhotoCount++
            }
            if (norm.wasUpgraded && norm.resolvedUri != product.imageUri) {
                val updated = product.copy(imageUri = norm.resolvedUri)
                upgradedProducts.add(updated)
                if (updated.id.isNotBlank()) {
                    upgradedIds.add(updated.id)
                }
                updated
            } else {
                product
            }
        }

        if (upgradedProducts.isNotEmpty()) {
            database.productDao().insertProducts(upgradedProducts)
        }

        val result = firestoreManager.publishOnlineCatalog(
            products = normalizedProducts,
            upgradedProductIds = upgradedIds,
            failedPhotoCount = failedPhotoCount,
            onProgress = onProgress
        )
        if (result.isSuccess) {
            val summary = result.getOrThrow()
            markCatalogSynced(normalizedProducts.map { it.id }, summary.publishedAtMs)
            com.example.ui.screens.StorePreferences.setLastCatalogPublishedTimestamp(context, summary.publishedAtMs)
        }
        result
    }

    suspend fun uploadCloudBackupSnapshot(
        backupId: String,
        storeName: String,
        accountEmail: String,
        folderName: String,
        payloadJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        firestoreManager.pushCloudBackupSnapshot(
            backupId = backupId,
            storeName = storeName,
            accountEmail = accountEmail,
            folderName = folderName,
            payloadJson = payloadJson
        )
    }

    suspend fun fetchCloudBackupSnapshots(): Result<List<com.example.data.firestore.CloudBackupSnapshotInfo>> =
        withContext(Dispatchers.IO) {
            firestoreManager.fetchCloudBackupSnapshots()
        }

    // Manual sync trigger
    fun triggerManualSync() {
        if (!canSyncWithFirestore()) {
            Log.i(TAG, "Manual sync skipped: user is not signed in or authorized.")
            DataSyncManager.setStatus(SyncStatus.OFFLINE)
            return
        }
        scope.launch {
            DataSyncManager.setStatus(SyncStatus.SYNCING)
            val success = pushPendingLocalChanges()
            if (success) {
                val now = System.currentTimeMillis()
                com.example.ui.screens.StorePreferences.setLastFullReconciliationTimestamp(context, now)
                DataSyncManager.recordSuccess("Manual sync completed")
            }
        }
    }

    companion object {
        private const val TAG = "StoreRepository"

        @Volatile
        private var INSTANCE: StoreRepository? = null

        fun getInstance(context: Context): StoreRepository {
            return INSTANCE ?: synchronized(this) {
                val db = AppDatabase.getDatabase(context)
                val firestore = FirestoreManager.getInstance(context)
                val instance = StoreRepository(context.applicationContext, db, firestore)
                INSTANCE = instance
                instance
            }
        }

        fun stopSyncIfInitialized() {
            INSTANCE?.stopSync()
        }
    }
}
