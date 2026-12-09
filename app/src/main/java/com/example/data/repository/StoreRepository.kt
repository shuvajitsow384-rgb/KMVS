package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.room.withTransaction
import com.example.data.database.AppDatabase
import com.example.data.firestore.FirestoreManager
import com.example.data.model.Customer
import com.example.data.model.CustomerAccountLink
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.util.RestoredBackupData
import com.example.data.model.Expense
import com.example.data.model.KhataRequest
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
import com.example.util.CloudServerDiagnostics
import com.example.util.TransferCloudBatchCheckpoint
import com.example.util.TransferCloudCancelHandle
import com.example.util.TransferCloudUploadReport
import com.example.util.TransferProgressUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class StoreRepository private constructor(
    private val context: Context,
    val database: AppDatabase,
    val firestoreManager: FirestoreManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncLock = Any()
    private val syncExecutionMutex = Mutex()
    private val wipeMutex = Mutex()
    private val categoryMutex = Mutex()
    private val mediaCompactionMutex = Mutex()
    private val khataItemsBackfillMutex = Mutex()
    private val _khataItemsBackfillProgress = MutableStateFlow(com.example.util.KhataItemsBackfillProgress())
    val khataItemsBackfillProgress: StateFlow<com.example.util.KhataItemsBackfillProgress> =
        _khataItemsBackfillProgress.asStateFlow()
    private var syncJob: Job? = null
    private var manualSyncJob: Job? = null
    private val listenerJobs = mutableListOf<Job>()
    private val inFlightSaleIds = ConcurrentHashMap.newKeySet<String>()
    private val recentSaleSignatures = ConcurrentHashMap<String, Long>()
    private val lastCatalogStockSyncMs = ConcurrentHashMap<String, Long>()
    private val pendingCatalogMetaIds = ConcurrentHashMap.newKeySet<String>()
    private val lastCreatedLedgerEntryIdByCustomer = ConcurrentHashMap<String, String>()

    fun getLastCreatedLedgerEntryId(customerId: String): String? =
        lastCreatedLedgerEntryIdByCustomer[customerId.trim()]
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
    private val deletedProductIds: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply {
            addAll(com.example.ui.screens.StorePreferences.getDeletedProductIds(context))
        }
    }

    init {
        com.example.util.QuotaCircuitBreaker.init(context)
    }

    private fun currentHistoricalCatchUpKey(): String {
        val uid = com.example.data.auth.AuthManager.getInstance(context).currentUser.value?.uid.orEmpty()
        val dbId = firestoreManager.getConnectedDatabaseId()
        return if (uid.isBlank()) "" else "${uid}_${dbId}"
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

    private val _pendingKhataRequests = MutableStateFlow<List<KhataRequest>>(emptyList())
    val pendingKhataRequests: StateFlow<List<KhataRequest>> = _pendingKhataRequests.asStateFlow()

    private val _rejectedOrRevokedKhataRequests = MutableStateFlow<List<KhataRequest>>(emptyList())
    val rejectedOrRevokedKhataRequests: StateFlow<List<KhataRequest>> = _rejectedOrRevokedKhataRequests.asStateFlow()

    private val _approvedCustomerAccounts = MutableStateFlow<List<CustomerAccountLink>>(emptyList())
    val approvedCustomerAccounts: StateFlow<List<CustomerAccountLink>> = _approvedCustomerAccounts.asStateFlow()

    private val _newPendingOrderAlerts = MutableSharedFlow<OnlineOrder>(extraBufferCapacity = 16)
    val newPendingOrderAlerts: SharedFlow<OnlineOrder> = _newPendingOrderAlerts.asSharedFlow()

    private val _remoteWipeAppliedEvents = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val remoteWipeAppliedEvents: SharedFlow<Long> = _remoteWipeAppliedEvents.asSharedFlow()

    private val onlineOrderAlertTracker = com.example.data.store.OnlineOrderAlertTracker(
        com.example.data.store.DataStoreOnlineOrderAlertStorage(context)
    )

    private val paymentClaimAlertTracker = com.example.data.store.PaymentClaimAlertTracker(
        com.example.data.store.NotificationPreferencesStore.getInstance(context)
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
        com.example.ui.screens.StorePreferences.ensureActiveDatabaseBinding(
            context = context,
            activeDatabaseId = firestoreManager.getConnectedDatabaseId()
        )
        firestoreManager.setOnQuotaTrippedCallback {
            stopSync(keepQuotaErrorStatus = true)
        }
        scope.launch {
            com.example.data.store.StoreInfoManager.loadFromDataStore(context)
        }
        scope.launch(Dispatchers.IO) {
            compactOversizedLocalMediaInRoom()
        }
        // Do NOT auto-seed sample products on startup so wiped or fresh stores remain at 0 items.
        // Do NOT start Firestore sync or snapshot listeners here.
        // MainActivity calls startAuthorizedSync() strictly after Firebase Auth sign-in AND staff authorization.
    }

    /**
     * Advances the local applied `dataWipeEpoch` to at least `max(nowMs, lastSeenRemoteWipeEpoch)`
     * whenever the user intentionally populates local data (JSON restore, backup import, or Force Upload)
     * so an older cloud `dataWipeEpoch` on `store_settings/main_store_profile` never wipes their
     * newly restored data or shows a false "Store data reset synced from Owner" toast.
     */
    private fun acknowledgeLocalDataPopulated(nowMs: Long = System.currentTimeMillis()) {
        val currentLocal = com.example.ui.screens.StorePreferences.getLastAppliedDataWipeEpoch(context)
        val remoteFloor = firestoreManager.lastSeenRemoteWipeEpoch
        val safeEpoch = maxOf(nowMs, currentLocal, remoteFloor)
        com.example.ui.screens.StorePreferences.setLastAppliedDataWipeEpoch(context, safeEpoch)
    }

    /**
     * Compacts oversized inline Base64 photos in SQLite one row at a time so Android's 2 MB CursorWindow
     * and 256 MB heap never hit OutOfMemoryError across 481+ products or historical bills.
     */
    private suspend fun compactOversizedLocalMediaInRoom() = withContext(Dispatchers.IO) {
        mediaCompactionMutex.withLock {
            try {
                val productDao = database.productDao()
                // 1. Pure SQL cleanup for any corrupt >1.2 MB blobs (runs inside SQLite without reading into CursorWindow)
                val hardLimitChars = 1_200_000
                productDao.clearCorruptOversizedProductImages(hardLimitChars)
                database.purchaseDao().clearCorruptOversizedPurchasePhotos(hardLimitChars)
                database.expenseDao().clearCorruptOversizedExpensePhotos(hardLimitChars)
                database.paymentClaimDao().clearCorruptOversizedClaimPhotos(hardLimitChars)

                // 2. Query ONLY product IDs whose inline imageUri exceeds LOCAL_ROOM_MAX_IMAGE_CHARS (48,000 chars)
                val maxRoomChars = com.example.util.PhotoCompressor.LOCAL_ROOM_MAX_IMAGE_CHARS
                val oversizedIds = productDao.getProductIdsWithOversizedImage(maxRoomChars)
                if (oversizedIds.isNotEmpty()) {
                    Log.i(TAG, "Compacting ${oversizedIds.size} oversized product photos in Room...")
                    for (idChunk in oversizedIds.chunked(20)) {
                        val updates = mutableListOf<Pair<String, String>>()
                        for (id in idChunk) {
                            val rawUri = try {
                                productDao.getProductImageUriById(id)
                            } catch (_: Throwable) {
                                // If a single row's imageUri cannot fit in CursorWindow, clear that corrupt blob
                                productDao.updateProductImageUri(id, "")
                                null
                            } ?: continue
                            val compacted = com.example.util.PhotoCompressor.compactInlineBase64ForRoom(rawUri)
                            if (!compacted.isNullOrBlank() && compacted.length < rawUri.length) {
                                updates.add(id to compacted)
                            } else if (rawUri.length > com.example.util.OnlineCatalogPublisher.MAX_INLINE_IMAGE_CHARS) {
                                updates.add(id to "")
                            }
                        }
                        if (updates.isNotEmpty()) {
                            database.withTransaction {
                                for ((id, compactUri) in updates) {
                                    productDao.updateProductImageUri(id, compactUri)
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "compactOversizedLocalMediaInRoom warning: ${e.message}")
            }
        }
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
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val state = com.example.util.QuotaCircuitBreaker.currentState(context)
                val friendly = com.example.util.FirestoreSyncErrorHelper.classifyMessage(
                    state.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
                )
                Log.w(TAG, "Skipping Firestore sync: QuotaCircuitBreaker paused until ${state.pausedUntilMillis}")
                DataSyncManager.recordError(friendly.messageEn)
                return
            }
            if (syncJob?.isActive == true || manualSyncJob?.isActive == true || listenerJobs.any { it.isActive }) {
                return
            }

            syncJob = scope.launch {
                try {
                    compactOversizedLocalMediaInRoom()
                    delay(350)
                    syncExecutionMutex.withLock {
                        if (!canSyncWithFirestore()) {
                            Log.i(TAG, "Aborting deferred sync: auth session ended before sync started.")
                            DataSyncManager.setStatus(SyncStatus.OFFLINE)
                            return@withLock
                        }
                        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            Log.w(TAG, "Aborting deferred sync: QuotaCircuitBreaker is paused.")
                            return@withLock
                        }
                        Log.i(TAG, "Starting authorized Firestore sync...")

                        if (!firestoreManager.isInitialized) {
                            DataSyncManager.setStatus(SyncStatus.OFFLINE)
                            DataSyncManager.recordError(
                                "Awaiting Firebase Configuration",
                                "google-services.json not active yet"
                            )
                            updatePendingSyncCount()
                            return@withLock
                        }

                        DataSyncManager.setStatus(SyncStatus.SYNCING)

                        // Step 1: Verify cloud wipe epoch and push quota-safe mixed batches
                        val pushOk = pushPendingLocalChanges()

                        // If quota circuit breaker tripped during push, do NOT attach listeners
                        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            Log.w(TAG, "QuotaCircuitBreaker tripped during push; pausing listeners until reset.")
                            return@withLock
                        }

                        // Step 2: Start observing prioritized Firestore snapshots & merging into Room.
                        // Do NOT force LIVE_ACTIVE before a server snapshot confirms cloud reachability.
                        if (canSyncWithFirestore()) {
                            launchSnapshotListeners()
                            if (!pushOk && DataSyncManager.lastError.value != null) {
                                DataSyncManager.setStatus(SyncStatus.ERROR)
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "startAuthorizedSync failed: ${e.message}", e)
                    if (com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, e.message)
                    }
                    if (!com.example.util.FirestoreSyncErrorHelper.isCancellationError(e)) {
                        val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
                        DataSyncManager.recordError(friendly.messageEn, e.stackTraceToString(), e)
                    }
                }
            }
        }
    }

    /**
     * Stops all active Firestore sync jobs and detaches every snapshot listener cleanly on sign-out
     * or when the daily quota circuit breaker trips.
     */
    fun stopSync(keepQuotaErrorStatus: Boolean = false) {
        synchronized(syncLock) {
            syncJob?.cancel()
            syncJob = null
            manualSyncJob?.cancel()
            manualSyncJob = null
            listenerJobs.forEach { it.cancel() }
            listenerJobs.clear()
        }
        onlineOrderAlertTracker.resetSession()
        paymentClaimAlertTracker.resetSession()
        _pendingKhataRequests.value = emptyList()
        _rejectedOrRevokedKhataRequests.value = emptyList()
        _approvedCustomerAccounts.value = emptyList()
        firestoreManager.clearApprovedCustomerAccountLinks()
        if (!keepQuotaErrorStatus && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            DataSyncManager.setStatus(SyncStatus.OFFLINE)
        }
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
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return
            // Avoid duplicate listeners if already active
            listenerJobs.forEach { it.cancel() }
            listenerJobs.clear()

            // Priority 1: Store Settings, Products, Batches, Customers, Suppliers, Expenses & Orders
            // Attached first so large historical sales/ledger collections never starve product sync.
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamStoreSettings().collect { profile ->
                        com.example.data.store.StoreInfoManager.updateFromFirestoreProfile(
                            context = context,
                            profile = profile
                        )
                        if (!profile.isFromCache && profile.dataWipeEpoch > 0L) {
                            applyRemoteWipeIfNewer(
                                remoteEpoch = profile.dataWipeEpoch,
                                emitAlertEvent = true
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in store_settings snapshot collection", e)
                    }
                }
            }

            // Stream Products
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamProducts().collect { snapshot ->
                        mergeProductsIntoRoom(snapshot.data, snapshot.isFromCache)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in products snapshot collection", e)
                        DataSyncManager.recordError("Products sync error: ${e.message}")
                    }
                }
            }

            // Stream Batches
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamBatches().collect { snapshot ->
                        mergeBatchesIntoRoom(snapshot.data, snapshot.isFromCache)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in batches snapshot collection", e)
                    }
                }
            }

            // Stream Customers
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamCustomers().collect { snapshot ->
                        mergeCustomersIntoRoom(snapshot.data, snapshot.isFromCache)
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
                    firestoreManager.streamSuppliers().collect { snapshot ->
                        mergeSuppliersIntoRoom(snapshot.data, snapshot.isFromCache)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in suppliers snapshot collection", e)
                    }
                }
            }

            // Stream Expenses
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamExpenses().collect { snapshot ->
                        mergeExpensesIntoRoom(snapshot.data, snapshot.isFromCache)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in expenses snapshot collection", e)
                    }
                }
            }

            // Stream Incoming Online Orders
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamOrders().collect { snapshot ->
                        val remoteOrders = snapshot.data
                        _onlineOrders.value = remoteOrders
                        val unseenPending = onlineOrderAlertTracker.processSnapshot(remoteOrders)
                        unseenPending.forEach { order ->
                            _newPendingOrderAlerts.tryEmit(order)
                            com.example.notifications.AppNotificationHelper.notifyNewOnlineOrderIfAllowed(context, order)
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in orders snapshot collection", e)
                    }
                }
            }

            // Priority 2: Historical & transactional collections (staggered slightly after core catalog)
            listenerJobs += scope.launch {
                delay(650)
                if (!canSyncWithFirestore()) return@launch
                launchSecondarySnapshotListeners()
            }
        }
    }

    private fun launchSecondarySnapshotListeners() {
        synchronized(syncLock) {
            if (!canSyncWithFirestore()) return
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return

            // Keep live snapshot listeners bounded to the last 30 days for high-volume ledgers
            // so opening the app on Phone + Tablet never re-reads thousands of historical bills
            // (cuts Spark daily read consumption by >90%). Older history is pulled ONCE below.
            val recentWindowStartMs = System.currentTimeMillis() - LIVE_HISTORY_WINDOW_MS

            // Stream Recent Purchases (30-day live window)
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamPurchases(sinceMillis = recentWindowStartMs).collect { snapshot ->
                        mergePurchasesIntoRoom(
                            remotePurchases = snapshot.data,
                            isFromCache = snapshot.isFromCache,
                            windowStartMs = recentWindowStartMs
                        )
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in purchases snapshot collection", e)
                    }
                }
            }

            // Stream Recent Sales (30-day live window + embedded items array; fetches legacy sale_items only if missing)
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamSalesWithItems(sinceMillis = recentWindowStartMs).collect { snapshot ->
                        val (remoteSales, embeddedItems) = snapshot.data
                        mergeSalesIntoRoom(
                            remoteSales = remoteSales,
                            isFromCache = snapshot.isFromCache,
                            windowStartMs = recentWindowStartMs
                        )
                        if (embeddedItems.isNotEmpty()) {
                            mergeEmbeddedSaleItemsIntoRoom(embeddedItems)
                        }
                        // Lazy on-demand fetch ONLY for legacy cloud sales inside window that lacked embedded items
                        if (!snapshot.isFromCache && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            val embeddedSaleIds = embeddedItems.map { it.saleId }.toSet()
                            val missingLegacySaleIds = remoteSales
                                .map { it.id }
                                .filter { it !in embeddedSaleIds && it !in deletedSaleIds }
                                .filter { database.saleItemDao().getItemsForSaleSync(it).isEmpty() }
                            if (missingLegacySaleIds.isNotEmpty()) {
                                firestoreManager.fetchSaleItemsForSaleIds(missingLegacySaleIds)
                                    .onSuccess { legacyItems ->
                                        if (legacyItems.isNotEmpty()) {
                                            mergeSaleItemsIntoRoom(legacyItems)
                                        }
                                    }
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in sales snapshot collection", e)
                    }
                }
            }

            // Stream Recent Sale Returns (30-day live window; return_items are only fetched if returns exist)
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamSaleReturns(sinceMillis = recentWindowStartMs).collect { snapshot ->
                        mergeSaleReturnsIntoRoom(
                            remoteReturns = snapshot.data,
                            isFromCache = snapshot.isFromCache,
                            windowStartMs = recentWindowStartMs
                        )
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in sales_returns snapshot collection: ${e.message}")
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

            // Stream Recent Stock-Out, Ledger & Payment Claims (30-day live window on high-volume logs)
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamStockOuts(sinceMillis = recentWindowStartMs).collect { snapshot ->
                        mergeStockOutsIntoRoom(
                            remoteStockOuts = snapshot.data,
                            isFromCache = snapshot.isFromCache,
                            windowStartMs = recentWindowStartMs
                        )
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in stock-out snapshot collection", e)
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamLedgerEntries(sinceMillis = recentWindowStartMs).collect { snapshot ->
                        mergeLedgerEntriesIntoRoom(
                            remoteLedgers = snapshot.data,
                            isFromCache = snapshot.isFromCache,
                            windowStartMs = recentWindowStartMs
                        )
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in ledger snapshot collection", e)
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamPaymentClaims().collect { snapshot ->
                        mergePaymentClaimsIntoRoom(snapshot.data, snapshot.isFromCache)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in payment claims snapshot collection", e)
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamKhataRequests().collect { snapshot ->
                        val all = snapshot.data
                        _pendingKhataRequests.value = all
                            .filter { it.isPending }
                            .sortedByDescending { it.requestedAt }
                        _rejectedOrRevokedKhataRequests.value = all
                            .filter { it.isRejectedOrRevoked }
                            .sortedByDescending { maxOf(it.reviewedAt, it.requestedAt) }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in Khata requests snapshot collection", e)
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamApprovedCustomerAccounts().collect { snapshot ->
                        _approvedCustomerAccounts.value = snapshot.data
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in approved customer accounts snapshot collection", e)
                    }
                }
            }

            // One-time paginated historical catch-up (>30 days old): runs ONCE per account/db
            // and persists a watermark so future app launches never re-read thousands of old bills.
            val catchUpKey = currentHistoricalCatchUpKey()
            if (catchUpKey.isNotBlank() &&
                !com.example.util.QuotaCircuitBreaker.isHistoricalCatchUpDone(context, catchUpKey)
            ) {
                listenerJobs += scope.launch {
                    delay(1500)
                    runOneTimeHistoricalCatchUp(recentWindowStartMs, catchUpKey)
                }
            }
        }
    }

    private suspend fun runOneTimeHistoricalCatchUp(
        cutoffMillis: Long,
        catchUpKey: String
    ) = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore() || com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            return@withContext
        }
        try {
            var allSucceeded = true

            val salesRes = firestoreManager.fetchHistoricalSalesBefore(cutoffMillis) { salesPage, embeddedItems ->
                mergeSalesIntoRoom(
                    remoteSales = salesPage,
                    isFromCache = false,
                    allowPrune = false
                )
                if (embeddedItems.isNotEmpty()) {
                    mergeEmbeddedSaleItemsIntoRoom(embeddedItems)
                }
                val embeddedIds = embeddedItems.map { it.saleId }.toSet()
                val legacyMissing = salesPage
                    .map { it.id }
                    .filter { it !in embeddedIds && it !in deletedSaleIds }
                    .filter { database.saleItemDao().getItemsForSaleSync(it).isEmpty() }
                if (legacyMissing.isNotEmpty() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    firestoreManager.fetchSaleItemsForSaleIds(legacyMissing).onSuccess { legacyItems ->
                        if (legacyItems.isNotEmpty()) mergeSaleItemsIntoRoom(legacyItems)
                    }
                }
            }
            if (salesRes.isFailure) allSucceeded = false

            if (allSucceeded && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val ledgerRes = firestoreManager.fetchHistoricalLedgerBefore(cutoffMillis) { page ->
                    mergeLedgerEntriesIntoRoom(remoteLedgers = page, isFromCache = false, allowPrune = false)
                }
                if (ledgerRes.isFailure) allSucceeded = false
            }

            if (allSucceeded && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val purchRes = firestoreManager.fetchHistoricalPurchasesBefore(cutoffMillis) { page ->
                    mergePurchasesIntoRoom(remotePurchases = page, isFromCache = false, allowPrune = false)
                }
                if (purchRes.isFailure) allSucceeded = false
            }

            if (allSucceeded && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val stockOutRes = firestoreManager.fetchHistoricalStockOutsBefore(cutoffMillis) { page ->
                    mergeStockOutsIntoRoom(remoteStockOuts = page, isFromCache = false, allowPrune = false)
                }
                if (stockOutRes.isFailure) allSucceeded = false
            }

            if (allSucceeded && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val returnsRes = firestoreManager.fetchHistoricalSaleReturnsBefore(cutoffMillis) { page ->
                    mergeSaleReturnsIntoRoom(remoteReturns = page, isFromCache = false, allowPrune = false)
                }
                if (returnsRes.isFailure) allSucceeded = false
            }

            if (allSucceeded && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                com.example.util.QuotaCircuitBreaker.markHistoricalCatchUpDone(context, catchUpKey)
                Log.i(TAG, "One-time paginated historical catch-up completed and watermark saved.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "One-time historical catch-up paused/failed: ${e.message}")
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
     * Completes an online order into a real POS Sale in one atomic Firestore transaction (sale,
     * sale_items, non-negative stock deduction, profit/cost calculation, Credit/Split/Excess-cash
     * ledger + public/private mirrors, orders & order_refs status, and completedOrderCount).
     */
    suspend fun completeOnlineOrderAsSale(
        request: com.example.util.OnlineOrderCompletionRequest
    ): Result<OnlineOrderCompletionResult> {
        if (!canSyncWithFirestore()) {
            return Result.failure(IllegalStateException("Sign in as authorized staff and check internet before completing online orders."))
        }
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
        val result = onlineOrderCompletionProcessor.completeOrder(
            order = request.order,
            paymentMode = request.paymentMode,
            selectedCustomer = request.selectedCustomer,
            staffName = request.staffName,
            discountType = request.discountType,
            discountValue = request.discountValue,
            configuredPaymentModes = configuredModes,
            roundOffPaise = request.roundOffPaise,
            receivedAmountPaise = request.receivedAmountPaise,
            dueAmountPaise = request.dueAmountPaise,
            khataDepositPaise = request.khataDepositPaise,
            discountReason = request.discountReason,
            discountApprovedBy = request.discountApprovedBy,
            utrLast4 = request.utrLast4,
            discountPaiseOverride = request.discountPaise,
            deliveryChargePaise = request.deliveryChargePaise,
            deliveryChargeWaiveReason = request.deliveryChargeWaiveReason,
            staffId = request.staffId
        )
        result.onSuccess { completed ->
            val nowMs = System.currentTimeMillis()
            val normalizedMode = completed.sale.paymentMode
            val paymentStatus = when {
                completed.sale.dueAmount > 0.005 && completed.sale.receivedAmount > 0.005 -> "PARTIAL"
                completed.sale.dueAmount > 0.005 || com.example.data.model.PaymentModeRegistry.isCreditMode(normalizedMode) -> "CREDIT"
                else -> "PAID"
            }
            _onlineOrders.value = _onlineOrders.value.map { existing ->
                if (existing.id == request.order.id) {
                    existing.copy(
                        status = "COMPLETED",
                        paymentStatus = paymentStatus,
                        paymentMode = normalizedMode,
                        discountType = completed.sale.discountType,
                        discountValue = completed.sale.discountValue,
                        discountAmount = completed.sale.discount,
                        deliveryChargePaise = completed.sale.deliveryChargePaise,
                        deliveryChargeWaiveReason = completed.sale.deliveryChargeWaiveReason,
                        roundOffPaise = completed.sale.roundOffPaise,
                        finalTotal = completed.sale.finalAmount,
                        updatedAt = nowMs
                    )
                } else existing
            }
        }
        return result
    }

    /**
     * Ensures a read-only `public_bills/{token}` document exists for [sale] (or rotates it when
     * [forceRegenerate] is true, revoking the old token in the same Firestore batch).
     * Returns the 48-char token and full public URL.
     */
    suspend fun ensureOrRotatePublicBillLink(
        sale: Sale,
        items: List<SaleItem>,
        storeName: String,
        orderId: String? = null,
        forceRegenerate: Boolean = false
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(
                IllegalStateException("Sign in as authorized staff and check internet to create a public bill link.")
            )
        }
        val persistedSale = database.saleDao().getSaleById(sale.id) ?: sale
        val existingToken = persistedSale.publicBillToken.trim()
        if (!forceRegenerate && existingToken.length >= com.example.util.PublicBillHelper.PUBLIC_BILL_TOKEN_LENGTH) {
            return@withContext Result.success(
                existingToken to com.example.util.PublicBillHelper.buildPublicBillUrl(existingToken)
            )
        }
        val newToken = com.example.util.PublicBillHelper.generatePublicBillToken()
        val billNo = com.example.util.BengaliReceiptTranslator.formatBillNumber(persistedSale.id)
        val effectiveItems = items.ifEmpty { database.saleItemDao().getItemsForSaleSync(persistedSale.id) }
        val saveRes = firestoreManager.saveOrRotatePublicBill(
            newToken = newToken,
            previousToken = existingToken.takeIf { it.isNotBlank() },
            storeName = storeName,
            billNo = billNo,
            sale = persistedSale,
            items = effectiveItems,
            orderId = orderId
        )
        if (saveRes.isFailure) {
            return@withContext Result.failure(
                saveRes.exceptionOrNull() ?: Exception("Failed to publish bill link")
            )
        }
        database.saleDao().updatePublicBillMetadata(
            saleId = persistedSale.id,
            token = newToken,
            sharedAtMs = persistedSale.billLinkSharedAtMs
        )
        if (!orderId.isNullOrBlank()) {
            _onlineOrders.value = _onlineOrders.value.map { ord ->
                if (ord.id == orderId) ord.copy(publicBillToken = newToken) else ord
            }
        }
        Result.success(newToken to com.example.util.PublicBillHelper.buildPublicBillUrl(newToken))
    }

    /**
     * Revokes the active `public_bills/{token}` document and clears the token locally and in cloud.
     */
    suspend fun revokePublicBillLink(
        saleId: String,
        token: String,
        orderId: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(
                IllegalStateException("Sign in as authorized staff and check internet to revoke this link.")
            )
        }
        val res = firestoreManager.revokePublicBill(
            token = token,
            saleId = saleId,
            orderId = orderId
        )
        if (res.isSuccess) {
            if (saleId.isNotBlank()) {
                val existing = database.saleDao().getSaleById(saleId)
                database.saleDao().updatePublicBillMetadata(
                    saleId = saleId,
                    token = "",
                    sharedAtMs = existing?.billLinkSharedAtMs ?: 0L
                )
            }
            if (!orderId.isNullOrBlank()) {
                _onlineOrders.value = _onlineOrders.value.map { ord ->
                    if (ord.id == orderId) ord.copy(publicBillToken = "") else ord
                }
            }
        }
        res
    }

    /**
     * Records ONLY that staff tapped the share/copy action (does NOT claim WhatsApp message delivery).
     */
    suspend fun markPublicBillLinkShared(
        saleId: String,
        orderId: String? = null
    ): Result<Long> = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        if (saleId.isNotBlank()) {
            database.saleDao().updateBillLinkSharedAt(saleId, nowMs)
        }
        if (!orderId.isNullOrBlank()) {
            _onlineOrders.value = _onlineOrders.value.map { ord ->
                if (ord.id == orderId) ord.copy(billLinkSharedAtMs = nowMs) else ord
            }
        }
        if (canSyncWithFirestore()) {
            firestoreManager.recordPublicBillLinkShared(
                saleId = saleId,
                orderId = orderId,
                sharedAtMs = nowMs
            )
        }
        Result.success(nowMs)
    }

    /**
     * Loads sales and sale items strictly from the local Room database for the Daily Discount Report.
     * NEVER performs any Firestore reads, writes, or listeners.
     */
    suspend fun loadRoomSalesForDiscountReport(
        dayStartMs: Long,
        dayEndMs: Long,
        baselineStartMs: Long
    ): Triple<List<Sale>, List<Sale>, Map<String, List<SaleItem>>> = withContext(Dispatchers.IO) {
        val daySales = database.saleDao().getCompletedSalesBetweenSync(dayStartMs, dayEndMs)
        val baselineSales = database.saleDao().getCompletedSalesBetweenSync(baselineStartMs, dayEndMs)
        val saleIds = daySales.map { it.id }.distinct()
        val itemsBySale = linkedMapOf<String, MutableList<SaleItem>>()
        for (chunk in saleIds.chunked(400)) {
            if (chunk.isNotEmpty()) {
                val items = database.saleItemDao().getItemsForSaleIdsSync(chunk)
                for (item in items) {
                    itemsBySale.getOrPut(item.saleId) { mutableListOf() }.add(item)
                }
            }
        }
        Triple(daySales, baselineSales, itemsBySale)
    }

    suspend fun completeOnlineOrderAsSale(
        order: OnlineOrder,
        paymentMode: String,
        selectedCustomer: Customer?,
        staffName: String = "",
        discountType: com.example.util.BillDiscountType = com.example.util.BillDiscountType.AMOUNT,
        discountValue: Double = 0.0
    ): Result<OnlineOrderCompletionResult> {
        if (!canSyncWithFirestore()) {
            return Result.failure(IllegalStateException("Sign in as authorized staff and check internet before completing online orders."))
        }
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
        val result = onlineOrderCompletionProcessor.completeOrder(
            order = order,
            paymentMode = paymentMode,
            selectedCustomer = selectedCustomer,
            staffName = staffName,
            discountType = discountType,
            discountValue = discountValue,
            configuredPaymentModes = configuredModes
        )
        result.onSuccess { completed ->
            val nowMs = System.currentTimeMillis()
            val normalizedMode = completed.sale.paymentMode
            val paymentStatus = when {
                completed.sale.dueAmount > 0.005 && completed.sale.receivedAmount > 0.005 -> "PARTIAL"
                completed.sale.dueAmount > 0.005 || com.example.data.model.PaymentModeRegistry.isCreditMode(normalizedMode) -> "CREDIT"
                else -> "PAID"
            }
            _onlineOrders.value = _onlineOrders.value.map { existing ->
                if (existing.id == order.id) {
                    existing.copy(
                        status = "COMPLETED",
                        paymentStatus = paymentStatus,
                        paymentMode = normalizedMode,
                        discountType = completed.sale.discountType,
                        discountValue = completed.sale.discountValue,
                        discountAmount = completed.sale.discount,
                        finalTotal = completed.sale.finalAmount,
                        updatedAt = nowMs
                    )
                } else existing
            }
        }
        return result
    }

    private suspend fun deleteInChunks(
        ids: List<String>,
        deleter: suspend (List<String>) -> Unit
    ) {
        if (ids.isEmpty()) return
        for (chunk in ids.chunked(450)) {
            deleter(chunk)
        }
    }

    /**
     * Merge rule from TRD 3.2 and RULE 4:
     * "Firestore snapshot listeners merge into Room. A local row with needsSync = true wins until it is pushed."
     * When [isFromCache] is false, any synced local row (`needsSync = false`) absent from the server
     * snapshot is pruned so deletions and wipes propagate across every device.
     */
    private suspend fun mergeProductsIntoRoom(
        remoteProducts: List<Product>,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
        val productDao = database.productDao()
        val maxRoomImageChars = com.example.util.PhotoCompressor.LOCAL_ROOM_MAX_IMAGE_CHARS
        val activeRemotes = remoteProducts.filter { it.id.isNotBlank() && it.id !in deletedProductIds }

        // Process in chunks of 40 products so we never hold two full 481-product Base64 lists in RAM simultaneously
        for (chunk in activeRemotes.chunked(40)) {
            val chunkIds = chunk.map { it.id }
            val localById = productDao.getProductsByIds(chunkIds).associateBy { it.id }
            val chunkToInsert = mutableListOf<Product>()

            for (remote in chunk) {
                val local = localById[remote.id]
                if (local != null && local.needsSync) {
                    // Local mutation wins! Do not overwrite.
                    Log.d(TAG, "Local product ${local.id} has needsSync=true; keeping local row")
                    continue
                }
                val resolvedImageUri = when {
                    local != null &&
                        com.example.util.OnlineCatalogPublisher.hasWebReadyPhoto(local) &&
                        !com.example.util.OnlineCatalogPublisher.hasWebReadyPhoto(remote) -> {
                        // Protect locally recovered/compressed photo from being clobbered by a stale remote snapshot
                        local.imageUri
                    }
                    local != null &&
                        local.imageUri.isNotBlank() &&
                        local.imageUri.length <= maxRoomImageChars &&
                        remote.imageUri.length > maxRoomImageChars -> {
                        // Keep already-compacted local thumbnail instead of clobbering with oversized remote base64
                        local.imageUri
                    }
                    remote.imageUri.length > maxRoomImageChars -> {
                        com.example.util.PhotoCompressor.compactInlineBase64ForRoom(remote.imageUri) ?: remote.imageUri
                    }
                    else -> remote.imageUri
                }
                val mergedCandidate = remote.copy(imageUri = resolvedImageUri, needsSync = false)
                if (local != mergedCandidate) {
                    chunkToInsert.add(mergedCandidate)
                }
            }

            if (chunkToInsert.isNotEmpty()) {
                productDao.insertProducts(chunkToInsert)
            }
        }
        if (!isFromCache) {
            val remoteIds = remoteProducts.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = productDao.getSyncedProductIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { chunk ->
                productDao.deleteProductsByIds(chunk)
                chunk.forEach {
                    lastCatalogStockSyncMs.remove(it)
                    pendingCatalogMetaIds.remove(it)
                }
            }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeCustomersIntoRoom(
        remoteCustomers: List<Customer>,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
        val customerDao = database.customerDao()
        val toInsert = mutableListOf<Customer>()

        for (remote in remoteCustomers) {
            val local = customerDao.getCustomerById(remote.id)
            if (local != null && local.needsSync) {
                // Local customer wins until pushed
            } else {
                val mergedDontSend = remote.dontSendSms ||
                    (local?.dontSendSms == true) ||
                    com.example.ui.screens.StorePreferences.isCustomerSmsDisabled(context, remote.id)
                val candidate = remote.copy(dontSendSms = mergedDontSend, needsSync = false)
                if (local != candidate) {
                    toInsert.add(candidate)
                }
            }
        }

        if (toInsert.isNotEmpty()) {
            customerDao.insertCustomers(toInsert)
        }
        if (!isFromCache) {
            val remoteIds = remoteCustomers.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = customerDao.getSyncedCustomerIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { customerDao.deleteCustomersByIds(it) }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeSuppliersIntoRoom(
        remoteSuppliers: List<Supplier>,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
        val supplierDao = database.supplierDao()
        val toInsert = mutableListOf<Supplier>()

        for (remote in remoteSuppliers) {
            val local = supplierDao.getSupplierById(remote.id)
            if (local != null && local.needsSync) {
                // Local supplier wins until pushed
            } else {
                val candidate = remote.copy(needsSync = false)
                if (local != candidate) {
                    toInsert.add(candidate)
                }
            }
        }

        if (toInsert.isNotEmpty()) {
            supplierDao.insertSuppliers(toInsert)
        }
        if (!isFromCache) {
            val remoteIds = remoteSuppliers.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = supplierDao.getSyncedSupplierIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { supplierDao.deleteSuppliersByIds(it) }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergePurchasesIntoRoom(
        remotePurchases: List<Purchase>,
        isFromCache: Boolean,
        windowStartMs: Long? = null,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val purchaseDao = database.purchaseDao()
        val purchaseItemDao = database.purchaseItemDao()
        val toInsert = mutableListOf<Purchase>()

        for (remote in remotePurchases) {
            val local = purchaseDao.getPurchaseById(remote.id)
            if (local != null && local.needsSync) {
                // Local purchase wins until pushed
            } else {
                val candidate = remote.copy(needsSync = false)
                if (local != candidate) {
                    toInsert.add(candidate)
                }
            }
        }

        if (toInsert.isNotEmpty()) {
            purchaseDao.insertPurchases(toInsert)
        }
        if (!isFromCache && allowPrune) {
            val remoteIds = remotePurchases.map { it.id }.toSet()
            val syncedCandidates = if (windowStartMs != null) {
                purchaseDao.getSyncedPurchaseIdsSince(windowStartMs)
            } else {
                purchaseDao.getSyncedPurchaseIds()
            }
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedCandidates,
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { purchaseDao.deletePurchasesByIds(it) }

            if (windowStartMs != null) {
                if (toPrune.isNotEmpty()) {
                    val prunedSet = toPrune.toSet()
                    val orphanItemIds = purchaseItemDao.getAllPurchaseItemsSync()
                        .filter { it.purchaseId in prunedSet }
                        .map { it.id }
                    deleteInChunks(orphanItemIds) { purchaseItemDao.deletePurchaseItemsByIds(it) }
                }
            } else {
                val pendingPurchaseIds = purchaseDao.getPurchasesNeedingSync().map { it.id }.toSet()
                val keepPurchaseIds = remoteIds + pendingPurchaseIds
                val orphanItemIds = purchaseItemDao.getAllPurchaseItemsSync()
                    .filter { it.purchaseId !in keepPurchaseIds }
                    .map { it.id }
                deleteInChunks(orphanItemIds) { purchaseItemDao.deletePurchaseItemsByIds(it) }
            }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeSalesIntoRoom(
        remoteSales: List<Sale>,
        isFromCache: Boolean,
        windowStartMs: Long? = null,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val saleDao = database.saleDao()
        val saleItemDao = database.saleItemDao()
        val toInsert = mutableListOf<Sale>()

        for (remote in remoteSales) {
            if (remote.id in deletedSaleIds) continue
            val local = saleDao.getSaleById(remote.id)
            if (local != null && local.needsSync) {
                // Local sale wins until pushed
            } else {
                val candidate = remote.copy(needsSync = false)
                if (local != candidate) {
                    toInsert.add(candidate)
                }
            }
        }

        if (toInsert.isNotEmpty()) {
            saleDao.insertSales(toInsert)
        }
        if (!isFromCache && allowPrune) {
            val activeRemoteIds = remoteSales.asSequence()
                .map { it.id }
                .filter { it !in deletedSaleIds }
                .toSet()
            val syncedCandidates = if (windowStartMs != null) {
                saleDao.getSyncedNonHeldSaleIdsSince(windowStartMs)
            } else {
                saleDao.getSyncedNonHeldSaleIds()
            }
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedCandidates,
                remoteIds = activeRemoteIds
            )
            deleteInChunks(toPrune) { saleDao.deleteSalesByIds(it) }

            if (windowStartMs != null) {
                if (toPrune.isNotEmpty()) {
                    val prunedSet = toPrune.toSet()
                    val orphanSaleItemIds = saleItemDao.getAllSaleItemsSync()
                        .filter { it.saleId in prunedSet }
                        .map { it.id }
                    deleteInChunks(orphanSaleItemIds) { saleItemDao.deleteSaleItemsByIds(it) }
                }
            } else {
                val pendingSaleIds = saleDao.getSalesNeedingSync().map { it.id }.toSet()
                val heldSaleIds = saleDao.getHeldSaleIdsSync().toSet()
                val keepSaleIds = activeRemoteIds + pendingSaleIds + heldSaleIds
                val orphanSaleItemIds = saleItemDao.getAllSaleItemsSync()
                    .filter { it.saleId !in keepSaleIds }
                    .map { it.id }
                deleteInChunks(orphanSaleItemIds) { saleItemDao.deleteSaleItemsByIds(it) }
            }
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

    private suspend fun mergeExpensesIntoRoom(
        remoteExpenses: List<Expense>,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
        val expenseDao = database.expenseDao()
        val needingSyncIds = expenseDao.getExpensesNeedingSync().map { it.id }.toSet()
        val toInsert = remoteExpenses.filter { it.id !in needingSyncIds }.map { it.copy(needsSync = false) }

        if (toInsert.isNotEmpty()) {
            expenseDao.insertExpenses(toInsert)
        }
        if (!isFromCache) {
            val remoteIds = remoteExpenses.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = expenseDao.getSyncedExpenseIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { expenseDao.deleteExpensesByIds(it) }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeStockOutsIntoRoom(
        remoteStockOuts: List<StockOutEntry>,
        isFromCache: Boolean,
        windowStartMs: Long? = null,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val stockOutDao = database.stockOutDao()
        val needingSyncIds = stockOutDao.getStockOutNeedingSync().map { it.id }.toSet()
        val toInsert = remoteStockOuts.filter { it.id !in needingSyncIds }.map { it.copy(needsSync = false) }

        if (toInsert.isNotEmpty()) {
            stockOutDao.insertStockOuts(toInsert)
        }
        if (!isFromCache && allowPrune) {
            val remoteIds = remoteStockOuts.map { it.id }.toSet()
            val syncedCandidates = if (windowStartMs != null) {
                stockOutDao.getSyncedStockOutIdsSince(windowStartMs)
            } else {
                stockOutDao.getSyncedStockOutIds()
            }
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedCandidates,
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { stockOutDao.deleteStockOutsByIds(it) }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeLedgerEntriesIntoRoom(
        remoteLedgers: List<LedgerEntry>,
        isFromCache: Boolean,
        windowStartMs: Long? = null,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val ledgerDao = database.ledgerDao()
        val needingSyncIds = ledgerDao.getLedgerEntriesNeedingSync().map { it.id }.toSet()
        val toInsert = mutableListOf<LedgerEntry>()
        for (remote in remoteLedgers) {
            if (remote.id in needingSyncIds) continue
            val local = ledgerDao.getLedgerEntryById(remote.id)
            val merged = remote.copy(
                needsSync = false,
                smsStatus = remote.smsStatus.ifBlank { local?.smsStatus.orEmpty() },
                smsSentAt = if (remote.smsSentAt > 0L) remote.smsSentAt else (local?.smsSentAt ?: 0L),
                smsError = remote.smsError.ifBlank { local?.smsError.orEmpty() },
                smsRetryCount = maxOf(remote.smsRetryCount, local?.smsRetryCount ?: 0)
            )
            if (local != merged) {
                toInsert.add(merged)
            }
        }

        if (toInsert.isNotEmpty()) {
            ledgerDao.insertLedgerEntries(toInsert)
        }
        if (!isFromCache && allowPrune) {
            val remoteIds = remoteLedgers.map { it.id }.toSet()
            val syncedCandidates = if (windowStartMs != null) {
                ledgerDao.getSyncedLedgerEntryIdsSince(windowStartMs)
            } else {
                ledgerDao.getSyncedLedgerEntryIds()
            }
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedCandidates,
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { ledgerDao.deleteLedgerEntriesByIds(it) }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeBatchesIntoRoom(
        remoteBatches: List<ProductBatch>,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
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
        if (!isFromCache) {
            val remoteIds = remoteBatches.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = batchDao.getSyncedBatchIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { batchDao.deleteBatchesByIds(it) }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergePaymentClaimsIntoRoom(
        remoteClaims: List<PaymentClaim>,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
        val customerDao = database.customerDao()
        val claimDao = database.paymentClaimDao()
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
        if (enrichedClaims.isNotEmpty()) {
            claimDao.insertClaims(enrichedClaims)
        }
        if (!isFromCache) {
            val remoteIds = remoteClaims.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = claimDao.getAllClaimIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { claimDao.deleteClaimsByIds(it) }
        }
        val unseenPendingClaims = paymentClaimAlertTracker.processSnapshot(enrichedClaims)
        unseenPendingClaims.forEach { claim ->
            com.example.notifications.AppNotificationHelper.notifyNewPaymentClaimIfAllowed(context, claim)
        }
    }

    private suspend fun mergeSaleReturnsIntoRoom(
        remoteReturns: List<SaleReturn>,
        isFromCache: Boolean,
        windowStartMs: Long? = null,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val saleReturnDao = database.saleReturnDao()
        val returnItemDao = database.returnItemDao()
        val pendingIds = saleReturnDao.getReturnsNeedingSync().map { it.id }.toSet()
        val toInsert = remoteReturns.filter { it.id !in pendingIds && it.id !in deletedReturnIds }
        if (toInsert.isNotEmpty()) {
            saleReturnDao.insertReturns(toInsert)
        }
        if (!isFromCache && allowPrune) {
            val activeRemoteIds = remoteReturns.asSequence()
                .map { it.id }
                .filter { it !in deletedReturnIds }
                .toSet()
            val syncedCandidates = if (windowStartMs != null) {
                saleReturnDao.getSyncedReturnIdsSince(windowStartMs)
            } else {
                saleReturnDao.getSyncedReturnIds()
            }
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedCandidates,
                remoteIds = activeRemoteIds
            )
            deleteInChunks(toPrune) { saleReturnDao.deleteReturnsByIds(it) }

            if (windowStartMs != null) {
                if (toPrune.isNotEmpty()) {
                    val prunedSet = toPrune.toSet()
                    val orphanItemIds = returnItemDao.getAllReturnItemsSync()
                        .filter { it.returnId in prunedSet }
                        .map { it.id }
                    deleteInChunks(orphanItemIds) { returnItemDao.deleteReturnItemsByIds(it) }
                }
            } else {
                val keepReturnIds = activeRemoteIds + pendingIds
                val orphanItemIds = returnItemDao.getAllReturnItemsSync()
                    .filter { it.returnId !in keepReturnIds }
                    .map { it.id }
                deleteInChunks(orphanItemIds) { returnItemDao.deleteReturnItemsByIds(it) }
            }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeReturnItemsIntoRoom(
        remoteItems: List<ReturnItem>,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
        val saleReturnDao = database.saleReturnDao()
        val returnItemDao = database.returnItemDao()
        val pendingReturnIds = saleReturnDao.getReturnsNeedingSync().map { it.id }.toSet()
        val toInsert = remoteItems.filter { it.returnId !in deletedReturnIds && it.returnId !in pendingReturnIds }
        if (toInsert.isNotEmpty()) {
            returnItemDao.insertReturnItems(toInsert)
        }
        if (!isFromCache) {
            val remoteItemIds = remoteItems.asSequence()
                .filter { it.returnId !in deletedReturnIds }
                .map { it.id }
                .toSet()
            val allLocal = returnItemDao.getAllReturnItemsSync()
            val protectedIds = allLocal.filter { it.returnId in pendingReturnIds }.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = allLocal.map { it.id },
                remoteIds = remoteItemIds,
                protectedIds = protectedIds
            )
            deleteInChunks(toPrune) { returnItemDao.deleteReturnItemsByIds(it) }
        }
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
        if (localProduct.id.isNotBlank()) {
            deletedProductIds.remove(localProduct.id)
            com.example.ui.screens.StorePreferences.removeDeletedProductId(context, localProduct.id)
        }
        database.productDao().insertProduct(localProduct)
        updatePendingSyncCount()

        val cleanCat = com.example.util.CategoryPolicy.normalizeCategoryName(localProduct.category)
        if (cleanCat.isNotEmpty() && !cleanCat.equals(com.example.util.CategoryPolicy.RESERVED_ALL_ITEMS, ignoreCase = true)) {
            val info = com.example.data.store.StoreInfoManager.state.value
            if (info.categoriesCustomized &&
                info.productCategories.none { it.equals(cleanCat, ignoreCase = true) }
            ) {
                val updatedCats = com.example.util.CategoryPolicy.applyAddCategory(info.productCategories, cleanCat)
                persistManagedCategories(updatedCats, customized = true)
            }
        }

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
                flushProductFullImageForId(localProduct.id)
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

    /**
     * Resolves the full-resolution (~1000px) product photo file for the photo preview dialog.
     * Checks local disk cache first (zero Firestore reads). On cache miss, fetches the single
     * `product_full_images/{productId}` document on demand and caches it to disk.
     * Returns `null` cleanly for legacy products that only have the older thumbnail.
     */
    suspend fun resolveProductFullImageFile(product: Product): java.io.File? = withContext(Dispatchers.IO) {
        val productId = product.id.trim()
        val thumbUri = product.imageUri.trim()
        if (productId.isBlank() || thumbUri.isBlank()) return@withContext null

        // 1. Local disk cache hit (automatically invalidated if thumbnail changed on another device)
        com.example.util.ProductFullImageStore.getLocalFullImageFile(
            context = context,
            productId = productId,
            currentThumbUri = thumbUri
        )?.let { return@withContext it }

        // 2. Legacy product negative cache (avoids repeated Firestore reads in the same session)
        if (com.example.util.ProductFullImageStore.isMarkedMissingRemote(productId, thumbUri)) {
            return@withContext null
        }

        // 3. On-demand single-doc Firestore fetch (only when opening preview dialog)
        if (!canSyncWithFirestore() || !isNetworkConnected()) {
            return@withContext null
        }
        val remoteRes = withTimeoutOrNull(8_000L) {
            firestoreManager.fetchProductFullImage(productId)
        } ?: return@withContext null

        if (remoteRes.isSuccess) {
            val fullData = remoteRes.getOrNull()
            if (!fullData.isNullOrBlank()) {
                return@withContext com.example.util.ProductFullImageStore.saveDownloadedFullImage(
                    context = context,
                    productId = productId,
                    thumbUri = thumbUri,
                    fullBase64 = fullData
                )
            } else {
                com.example.util.ProductFullImageStore.markMissingRemote(productId, thumbUri)
            }
        }
        null
    }

    private suspend fun flushProductFullImageForId(productId: String) {
        if (productId.isBlank() || !canSyncWithFirestore() || !isNetworkConnected()) return
        val payload = com.example.util.ProductFullImageStore.readPendingUploadPayload(context, productId)
        if (payload != null) {
            val pushRes = withTimeoutOrNull(12_000L) {
                firestoreManager.pushProductFullImage(
                    productId = payload.productId,
                    fullImageData = payload.fullImageData,
                    thumbHash = payload.thumbHash,
                    width = payload.width,
                    height = payload.height
                )
            }
            if (pushRes?.isSuccess == true) {
                com.example.util.ProductFullImageStore.markUploadComplete(context, productId)
                com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
            }
            return
        }
        if (productId in com.example.util.ProductFullImageStore.getPendingDeleteIds(context)) {
            val delRes = withTimeoutOrNull(8_000L) {
                firestoreManager.deleteProductFullImage(productId)
            }
            if (delRes?.isSuccess == true) {
                com.example.util.ProductFullImageStore.markDeleteComplete(context, productId)
                com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
            }
        }
    }

    private suspend fun flushPendingProductFullImages() {
        val uploadIds = com.example.util.ProductFullImageStore.getPendingUploadIds(context)
        for (pid in uploadIds) {
            if (com.example.util.QuotaCircuitBreaker.remainingDailyBackgroundWrites(context) < 1) break
            flushProductFullImageForId(pid)
        }
        val deleteIds = com.example.util.ProductFullImageStore.getPendingDeleteIds(context)
        for (pid in deleteIds) {
            if (com.example.util.QuotaCircuitBreaker.remainingDailyBackgroundWrites(context) < 1) break
            flushProductFullImageForId(pid)
        }
    }

    private suspend fun persistManagedCategories(
        categories: List<String>,
        customized: Boolean
    ): Boolean {
        val clean = com.example.util.CategoryPolicy.deduplicateCaseInsensitive(categories)
        com.example.data.store.StoreInfoManager.saveLocalProductCategories(
            context = context,
            categories = clean,
            customized = customized
        )
        com.example.ui.screens.StorePreferences.setCategoriesPendingSync(context, true)
        if (!canSyncWithFirestore() || !isNetworkConnected()) {
            return false
        }
        val pushRes = withTimeoutOrNull(10_000L) {
            firestoreManager.pushProductCategories(clean, customized)
        }
        return if (pushRes?.isSuccess == true) {
            com.example.ui.screens.StorePreferences.setCategoriesPendingSync(context, false)
            true
        } else {
            false
        }
    }

    /**
     * Saves custom payment modes locally in DataStore and syncs them in a single merge write
     * on `store_settings/main_store_profile` so all counter devices stay in sync live.
     */
    suspend fun saveCustomPaymentModes(
        modes: List<com.example.data.model.PaymentModeOption>
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val updatedState = com.example.data.store.StoreInfoManager.saveLocalPaymentModes(
            context = context,
            modes = modes
        )
        if (!canSyncWithFirestore() || !isNetworkConnected()) {
            return@withContext Result.success(false)
        }
        val pushRes = withTimeoutOrNull(10_000L) {
            firestoreManager.pushPaymentModes(
                modes = updatedState.paymentModes,
                behaviorHistory = updatedState.paymentModeBehaviorHistory
            )
        }
        if (pushRes?.isSuccess == true) {
            Result.success(true)
        } else {
            Result.success(false)
        }
    }

    suspend fun addProductCategory(rawName: String): Result<String> = withContext(Dispatchers.IO) {
        categoryMutex.withLock {
            val allProducts = database.productDao().getAllProductsSync()
            val info = com.example.data.store.StoreInfoManager.state.value
            val current = com.example.util.CategoryPolicy.resolveAvailableCategories(
                configuredCategories = info.productCategories,
                categoriesCustomized = info.categoriesCustomized,
                products = allProducts
            )
            when (val validation = com.example.util.CategoryPolicy.validateNewCategory(rawName, current)) {
                is com.example.util.CategoryValidationResult.Empty ->
                    return@withLock Result.failure(IllegalArgumentException("Category name cannot be empty"))
                is com.example.util.CategoryValidationResult.TooLong ->
                    return@withLock Result.failure(
                        IllegalArgumentException("Category name must be ${com.example.util.CategoryPolicy.MAX_CATEGORY_NAME_LENGTH} characters or less")
                    )
                is com.example.util.CategoryValidationResult.Reserved ->
                    return@withLock Result.failure(IllegalArgumentException("'All Items' is reserved"))
                is com.example.util.CategoryValidationResult.Duplicate ->
                    return@withLock Result.failure(
                        IllegalArgumentException("Category '${validation.existingName}' already exists")
                    )
                is com.example.util.CategoryValidationResult.Valid -> {
                    val updatedList = com.example.util.CategoryPolicy.applyAddCategory(
                        current = current,
                        rawNewName = validation.normalizedName
                    )
                    persistManagedCategories(updatedList, customized = true)
                    Result.success(validation.normalizedName)
                }
            }
        }
    }

    suspend fun renameProductCategory(
        oldName: String,
        rawNewName: String
    ): Result<com.example.util.CategoryRenameResult> = withContext(Dispatchers.IO) {
        categoryMutex.withLock {
            val cleanOld = com.example.util.CategoryPolicy.normalizeCategoryName(oldName)
            val allProducts = database.productDao().getAllProductsSync()
            val info = com.example.data.store.StoreInfoManager.state.value
            val current = com.example.util.CategoryPolicy.resolveAvailableCategories(
                configuredCategories = info.productCategories,
                categoriesCustomized = info.categoriesCustomized,
                products = allProducts
            )
            when (val validation = com.example.util.CategoryPolicy.validateRenameCategory(cleanOld, rawNewName, current)) {
                is com.example.util.CategoryValidationResult.Empty ->
                    return@withLock Result.failure(IllegalArgumentException("Category name cannot be empty"))
                is com.example.util.CategoryValidationResult.TooLong ->
                    return@withLock Result.failure(
                        IllegalArgumentException("Category name must be ${com.example.util.CategoryPolicy.MAX_CATEGORY_NAME_LENGTH} characters or less")
                    )
                is com.example.util.CategoryValidationResult.Reserved ->
                    return@withLock Result.failure(IllegalArgumentException("'All Items' is reserved"))
                is com.example.util.CategoryValidationResult.Duplicate ->
                    return@withLock Result.failure(
                        IllegalArgumentException("Category '${validation.existingName}' already exists")
                    )
                is com.example.util.CategoryValidationResult.Valid -> {
                    val newName = validation.normalizedName
                    val affectedProducts = com.example.util.CategoryPolicy.findAffectedProductsForCategory(
                        products = allProducts,
                        targetCategory = cleanOld
                    )
                    val updatedProducts = affectedProducts.map { prod ->
                        prod.copy(category = newName, needsSync = true)
                    }
                    if (updatedProducts.isNotEmpty()) {
                        database.withTransaction {
                            database.productDao().insertProducts(updatedProducts)
                        }
                        updatedProducts.forEach { prod ->
                            if (prod.id.isNotBlank()) pendingCatalogMetaIds.add(prod.id)
                        }
                    }

                    val updatedList = com.example.util.CategoryPolicy.applyRenameCategory(
                        current = current,
                        oldName = cleanOld,
                        newName = newName
                    )
                    var cloudSynced = true
                    if (updatedProducts.isNotEmpty()) {
                        cloudSynced = pushReassignedProductsToCloud(updatedProducts)
                    }
                    val catSynced = persistManagedCategories(updatedList, customized = true)
                    updatePendingSyncCount()

                    Result.success(
                        com.example.util.CategoryRenameResult(
                            oldName = cleanOld,
                            newName = newName,
                            updatedProductsCount = updatedProducts.size,
                            cloudSynced = cloudSynced && catSynced
                        )
                    )
                }
            }
        }
    }

    suspend fun deleteProductCategory(
        targetName: String,
        replacementName: String?
    ): Result<com.example.util.CategoryDeleteResult> = withContext(Dispatchers.IO) {
        categoryMutex.withLock {
            val cleanTarget = com.example.util.CategoryPolicy.normalizeCategoryName(targetName)
            val allProducts = database.productDao().getAllProductsSync()
            val info = com.example.data.store.StoreInfoManager.state.value
            val current = com.example.util.CategoryPolicy.resolveAvailableCategories(
                configuredCategories = info.productCategories,
                categoriesCustomized = info.categoriesCustomized,
                products = allProducts
            )
            val affectedProducts = com.example.util.CategoryPolicy.findAffectedProductsForCategory(
                products = allProducts,
                targetCategory = cleanTarget
            )
            val replacementOptions = com.example.util.CategoryPolicy.buildReplacementOptions(
                categories = current,
                excludingCategory = cleanTarget
            )
            if (current.size <= 1 && replacementOptions.isEmpty()) {
                return@withLock Result.failure(IllegalArgumentException("Keep at least one category"))
            }

            val resolvedReplacement = if (affectedProducts.isNotEmpty()) {
                val candidate = replacementName?.let { com.example.util.CategoryPolicy.normalizeCategoryName(it) }
                    ?.takeIf { it.isNotEmpty() && !it.equals(cleanTarget, ignoreCase = true) }
                candidate ?: replacementOptions.firstOrNull { it.equals("Other", ignoreCase = true) }
                    ?: replacementOptions.firstOrNull()
                    ?: "Other"
            } else {
                null
            }

            val updatedProducts = if (resolvedReplacement != null) {
                affectedProducts.map { prod ->
                    prod.copy(category = resolvedReplacement, needsSync = true)
                }
            } else {
                emptyList()
            }

            if (updatedProducts.isNotEmpty()) {
                database.withTransaction {
                    database.productDao().insertProducts(updatedProducts)
                }
                updatedProducts.forEach { prod ->
                    if (prod.id.isNotBlank()) pendingCatalogMetaIds.add(prod.id)
                }
            }

            val updatedList = com.example.util.CategoryPolicy.applyDeleteCategory(
                current = current,
                targetName = cleanTarget,
                replacementName = resolvedReplacement
            )
            var cloudSynced = true
            if (updatedProducts.isNotEmpty()) {
                cloudSynced = pushReassignedProductsToCloud(updatedProducts)
            }
            val catSynced = persistManagedCategories(updatedList, customized = true)
            updatePendingSyncCount()

            Result.success(
                com.example.util.CategoryDeleteResult(
                    deletedName = cleanTarget,
                    replacementName = resolvedReplacement,
                    reassignedProductsCount = updatedProducts.size,
                    cloudSynced = cloudSynced && catSynced
                )
            )
        }
    }

    suspend fun restoreDefaultCategories(): Result<List<String>> = withContext(Dispatchers.IO) {
        categoryMutex.withLock {
            val allProducts = database.productDao().getAllProductsSync()
            val info = com.example.data.store.StoreInfoManager.state.value
            val current = com.example.util.CategoryPolicy.resolveAvailableCategories(
                configuredCategories = info.productCategories,
                categoriesCustomized = info.categoriesCustomized,
                products = allProducts
            )
            val restored = com.example.util.CategoryPolicy.applyRestoreDefaults(current)
            persistManagedCategories(restored, customized = true)
            Result.success(restored)
        }
    }

    private suspend fun pushReassignedProductsToCloud(updatedProducts: List<Product>): Boolean {
        if (!canSyncWithFirestore() || !isNetworkConnected() || updatedProducts.isEmpty()) {
            return false
        }
        val nowMs = System.currentTimeMillis()
        val mirrorIds = updatedProducts
            .filter { it.isOnlineVisible && it.id.isNotBlank() }
            .map { it.id }
            .toSet()
        val pushRes = withTimeoutOrNull(15_000L) {
            firestoreManager.pushProductsBatch(updatedProducts, mirrorIds)
        }
        return if (pushRes?.isSuccess == true) {
            database.productDao().insertProducts(updatedProducts.map { it.copy(needsSync = false) })
            markCatalogSynced(mirrorIds, nowMs)
            true
        } else {
            false
        }
    }

    suspend fun deleteProduct(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanId = id.trim()
        if (cleanId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Product ID is blank"))
        }

        // 1. Record tombstone and delete immediately from local Room DB so Stock & POS update right away
        deletedProductIds.add(cleanId)
        com.example.ui.screens.StorePreferences.addDeletedProductId(context, cleanId)
        database.productDao().deleteProductById(cleanId)
        database.productBatchDao().deleteBatchesForProduct(cleanId)
        com.example.util.ProductFullImageStore.removeLocalCacheOnly(context, cleanId)
        lastCatalogStockSyncMs.remove(cleanId)
        pendingCatalogMetaIds.remove(cleanId)
        updatePendingSyncCount()

        // 2. Attempt cloud deletion asynchronously when online & within daily quota; otherwise remains queued in deletedProductIds
        if (canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            scope.launch {
                val cloudRes = withTimeoutOrNull(6_000L) {
                    firestoreManager.deleteProduct(cleanId)
                }
                if (cloudRes?.isSuccess == true) {
                    deletedProductIds.remove(cleanId)
                    com.example.ui.screens.StorePreferences.removeDeletedProductId(context, cleanId)
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 2)
                    updatePendingSyncCount()
                } else {
                    val err = cloudRes?.exceptionOrNull()
                    if (err != null && com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err.message)
                    }
                }
            }
        }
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
        com.example.ui.screens.StorePreferences.setCustomerSmsDisabled(context, local.id, local.dontSendSms)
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

    suspend fun approveKhataRequest(
        request: KhataRequest,
        customer: Customer,
        reviewedBy: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!firestoreManager.isInitialized) {
            return@withContext Result.failure(Exception("Cloud sync not connected"))
        }
        val entries = database.ledgerDao().getEntriesForPartySync(customer.id)
        val detailsByEntryId = buildMirrorDetailsMapForEntries(entries)
        firestoreManager.approveKhataRequestAndBackfill(
            request = request,
            customer = customer,
            customerLedgerEntries = entries,
            reviewedBy = reviewedBy,
            mirrorDetailsByEntryId = detailsByEntryId
        )
    }

    suspend fun createCustomerAndApproveKhataRequest(
        request: KhataRequest,
        customerName: String,
        customerPhone: String,
        creditLimit: Double,
        reviewedBy: String
    ): Result<Customer> = withContext(Dispatchers.IO) {
        val newCustomer = Customer(
            id = UUID.randomUUID().toString(),
            name = customerName.trim(),
            phone = customerPhone.trim(),
            balance = 0.0,
            creditLimit = creditLimit.coerceAtLeast(0.0)
        )
        val saveRes = saveCustomer(newCustomer)
        val saved = saveRes.getOrElse { return@withContext Result.failure(it) }
        val approveRes = approveKhataRequest(request, saved, reviewedBy)
        if (approveRes.isFailure) {
            return@withContext Result.failure(
                approveRes.exceptionOrNull() ?: Exception("Customer created, but linking failed")
            )
        }
        Result.success(saved)
    }

    suspend fun rejectKhataRequest(
        uid: String,
        reviewedBy: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!firestoreManager.isInitialized) {
            return@withContext Result.failure(Exception("Cloud sync not connected"))
        }
        firestoreManager.rejectKhataRequest(uid = uid, reviewedBy = reviewedBy)
    }

    suspend fun revokeCustomerKhataAccess(
        link: CustomerAccountLink,
        reviewedBy: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!firestoreManager.isInitialized) {
            return@withContext Result.failure(Exception("Cloud sync not connected"))
        }
        firestoreManager.revokeCustomerKhataAccess(
            uid = link.uid,
            customerId = link.linkedCustomerId,
            reviewedBy = reviewedBy
        )
    }

    suspend fun resetKhataRequest(uid: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!firestoreManager.isInitialized) {
            return@withContext Result.failure(Exception("Cloud sync not connected"))
        }
        firestoreManager.resetKhataRequest(uid = uid)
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

        if (localEntry.partyId.isNotBlank()) {
            lastCreatedLedgerEntryIdByCustomer[localEntry.partyId] = localEntry.id
        }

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
            val mirrorDetails = resolveMirrorDetailsForEntry(localEntry)
            val res = if (updatedCust != null) {
                firestoreManager.commitCustomerLedgerAndBalanceAtomically(updatedCust!!, localEntry, mirrorDetails)
            } else {
                firestoreManager.pushLedgerEntry(localEntry, mirrorDetails)
            }
            if (res.isSuccess) {
                database.withTransaction {
                    val currentRow = database.ledgerDao().getLedgerEntryById(localEntry.id)
                    database.ledgerDao().insertLedgerEntry(
                        localEntry.copy(
                            needsSync = false,
                            smsStatus = currentRow?.smsStatus?.ifBlank { localEntry.smsStatus } ?: localEntry.smsStatus,
                            smsSentAt = if ((currentRow?.smsSentAt ?: 0L) > 0L) currentRow!!.smsSentAt else localEntry.smsSentAt,
                            smsError = currentRow?.smsError?.ifBlank { localEntry.smsError } ?: localEntry.smsError,
                            smsRetryCount = maxOf(currentRow?.smsRetryCount ?: 0, localEntry.smsRetryCount)
                        )
                    )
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
        val existingRow = database.ledgerDao().getLedgerEntryById(updatedEntry.id)
        val localEntry = updatedEntry.copy(
            needsSync = true,
            smsStatus = updatedEntry.smsStatus.ifBlank { existingRow?.smsStatus.orEmpty() },
            smsSentAt = if (updatedEntry.smsSentAt > 0L) updatedEntry.smsSentAt else (existingRow?.smsSentAt ?: 0L),
            smsError = updatedEntry.smsError.ifBlank { existingRow?.smsError.orEmpty() },
            smsRetryCount = maxOf(updatedEntry.smsRetryCount, existingRow?.smsRetryCount ?: 0)
        )
        var updatedCust: Customer? = null
        var updatedSup: Supplier? = null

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
            } else if (localEntry.partyType.equals("SUPPLIER", ignoreCase = true) && localEntry.partyId.isNotBlank()) {
                val supplier = database.supplierDao().getSupplierById(localEntry.partyId)
                if (supplier != null) {
                    val entries = database.ledgerDao().getEntriesForPartySync(supplier.id)
                    val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(supplier.id, entries)
                    updatedSup = supplier.copy(balance = newBal, needsSync = true)
                    database.supplierDao().insertSupplier(updatedSup!!)
                }
            }
        }

        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val mirrorDetails = if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(localEntry)) {
                resolveMirrorDetailsForEntry(localEntry)
            } else null
            val res = when {
                updatedCust != null -> firestoreManager.commitCustomerLedgerAndBalanceAtomically(updatedCust!!, localEntry, mirrorDetails)
                updatedSup != null -> firestoreManager.commitSupplierLedgerAndBalanceAtomically(updatedSup!!, localEntry)
                else -> firestoreManager.pushLedgerEntry(localEntry, mirrorDetails)
            }
            if (res.isSuccess) {
                database.withTransaction {
                    val currentRow = database.ledgerDao().getLedgerEntryById(localEntry.id)
                    database.ledgerDao().insertLedgerEntry(
                        localEntry.copy(
                            needsSync = false,
                            smsStatus = currentRow?.smsStatus?.ifBlank { localEntry.smsStatus } ?: localEntry.smsStatus,
                            smsSentAt = if ((currentRow?.smsSentAt ?: 0L) > 0L) currentRow!!.smsSentAt else localEntry.smsSentAt,
                            smsError = currentRow?.smsError?.ifBlank { localEntry.smsError } ?: localEntry.smsError,
                            smsRetryCount = maxOf(currentRow?.smsRetryCount ?: 0, localEntry.smsRetryCount)
                        )
                    )
                    updatedCust?.let { database.customerDao().insertCustomer(it.copy(needsSync = false)) }
                    updatedSup?.let { database.supplierDao().insertSupplier(it.copy(needsSync = false)) }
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

    suspend fun updateLedgerEntrySmsStatus(
        entryId: String,
        status: String,
        sentAt: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        if (entryId.isBlank()) return@withContext
        database.ledgerDao().updateLedgerEntrySmsStatus(entryId, status, sentAt)
    }

    suspend fun setCustomerDontSendSms(
        customerId: String,
        dontSendSms: Boolean
    ) = withContext(Dispatchers.IO) {
        if (customerId.isBlank()) return@withContext
        com.example.ui.screens.StorePreferences.setCustomerSmsDisabled(context, customerId, dontSendSms)
        database.customerDao().updateCustomerDontSendSms(customerId, dontSendSms)
    }

    // Delete a Khata Ledger Entry and remove its public_ledger mirror in same batch
    suspend fun deleteLedgerEntry(entryId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = database.ledgerDao().getLedgerEntryById(entryId)
            ?: return@withContext Result.failure(IllegalStateException("Ledger entry not found"))

        var updatedCust: Customer? = null
        var updatedSup: Supplier? = null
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
            } else if (existing.partyType.equals("SUPPLIER", ignoreCase = true) && existing.partyId.isNotBlank()) {
                val supplier = database.supplierDao().getSupplierById(existing.partyId)
                if (supplier != null) {
                    val remaining = database.ledgerDao().getEntriesForPartySync(supplier.id)
                    val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(supplier.id, remaining)
                    updatedSup = supplier.copy(balance = newBal, needsSync = true)
                    database.supplierDao().insertSupplier(updatedSup!!)
                }
            }
        }

        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val res = firestoreManager.deleteLedgerEntryAtomically(existing, updatedCust, updatedSup)
            if (res.isSuccess) {
                database.withTransaction {
                    updatedCust?.let { database.customerDao().insertCustomer(it.copy(needsSync = false)) }
                    updatedSup?.let { database.supplierDao().insertSupplier(it.copy(needsSync = false)) }
                }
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
        lastCreatedLedgerEntryIdByCustomer[customer.id] = ledgerEntry.id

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
            val paymentMirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForPayment(
                entry = ledgerEntry,
                rawPaymentMode = paymentMode,
                configuredPaymentModes = com.example.data.store.StoreInfoManager.currentPaymentModes
            )
            val res = firestoreManager.commitCustomerLedgerAndBalanceAtomically(
                updatedCust,
                ledgerEntry,
                paymentMirrorDetails
            )
            if (res.isSuccess) {
                database.withTransaction {
                    val currentRow = database.ledgerDao().getLedgerEntryById(ledgerEntry.id)
                    database.ledgerDao().insertLedgerEntry(
                        ledgerEntry.copy(
                            needsSync = false,
                            smsStatus = currentRow?.smsStatus?.ifBlank { ledgerEntry.smsStatus } ?: ledgerEntry.smsStatus,
                            smsSentAt = if ((currentRow?.smsSentAt ?: 0L) > 0L) currentRow!!.smsSentAt else ledgerEntry.smsSentAt,
                            smsError = currentRow?.smsError?.ifBlank { ledgerEntry.smsError } ?: ledgerEntry.smsError,
                            smsRetryCount = maxOf(currentRow?.smsRetryCount ?: 0, ledgerEntry.smsRetryCount)
                        )
                    )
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
        lastCreatedLedgerEntryIdByCustomer[customer.id] = ledgerEntry.id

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
        paymentClaimAlertTracker.markClaimsSeen(listOf(claim.id))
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
        paymentClaimAlertTracker.markClaimsSeen(listOf(claim.id))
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

        // Supplier Ledger updates (Double-entry: full Bill Total + Payment Made)
        if (localPurchase.supplierId.isNotBlank()) {
            val supplier = database.supplierDao().getSupplierById(localPurchase.supplierId)
            if (supplier != null) {
                val purchaseLedgerEntries = com.example.util.SupplierPurchaseLedgerRepairer
                    .buildPurchaseLedgerEntries(localPurchase, supplier)

                if (purchaseLedgerEntries.isNotEmpty()) {
                    database.ledgerDao().insertLedgerEntries(purchaseLedgerEntries)
                    if (firestoreManager.isInitialized) {
                        scope.launch {
                            for (entry in purchaseLedgerEntries) {
                                val entryRes = firestoreManager.pushLedgerEntry(entry)
                                if (entryRes.isSuccess) {
                                    database.ledgerDao().insertLedgerEntry(entry.copy(needsSync = false))
                                }
                            }
                            updatePendingSyncCount()
                        }
                    }
                }

                val entries = database.ledgerDao().getEntriesForPartySync(supplier.id)
                val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(supplier.id, entries)
                val updatedSupplier = supplier.copy(balance = newBal, needsSync = true)
                database.supplierDao().insertSupplier(updatedSupplier)
                if (firestoreManager.isInitialized) {
                    scope.launch {
                        val supRes = firestoreManager.pushSupplier(updatedSupplier)
                        if (supRes.isSuccess) {
                            database.supplierDao().insertSupplier(updatedSupplier.copy(needsSync = false))
                            updatePendingSyncCount()
                        }
                    }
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
        val existingPurchase = database.purchaseDao().getPurchaseById(purchaseId)
        val linkedLedgerEntries = database.ledgerDao().getEntriesByReferenceId(purchaseId)
            .filter { it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank() }
        var updatedSupplier: Supplier? = null

        database.withTransaction {
            database.purchaseDao().deletePurchaseById(purchaseId)
            database.purchaseItemDao().deleteItemsForPurchase(purchaseId)
            if (linkedLedgerEntries.isNotEmpty()) {
                database.ledgerDao().deleteLedgerEntriesByIds(linkedLedgerEntries.map { it.id })
            }
            val supplierId = existingPurchase?.supplierId?.takeIf { it.isNotBlank() }
                ?: linkedLedgerEntries.firstOrNull()?.partyId?.takeIf { it.isNotBlank() }
            if (supplierId != null) {
                val supplier = database.supplierDao().getSupplierById(supplierId)
                if (supplier != null) {
                    val remaining = database.ledgerDao().getEntriesForPartySync(supplier.id)
                    val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(supplier.id, remaining)
                    updatedSupplier = supplier.copy(balance = newBal, needsSync = true)
                    database.supplierDao().insertSupplier(updatedSupplier!!)
                }
            }
        }

        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val res = firestoreManager.deletePurchaseWithLedgerAtomically(
                purchaseId = purchaseId,
                linkedLedgerEntries = linkedLedgerEntries,
                updatedSupplier = updatedSupplier
            )
            if (res.isSuccess) {
                updatedSupplier?.let {
                    database.supplierDao().insertSupplier(it.copy(needsSync = false))
                    updatePendingSyncCount()
                }
            }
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
        acknowledgeLocalDataPopulated()
        val recentCutoffMs = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
        val quotaSafeSales = data.sales.map { s ->
            s.copy(needsSync = s.datetime >= recentCutoffMs)
        }
        val quotaSafeLedgers = data.ledgerEntries.map { l ->
            l.copy(needsSync = l.datetime >= recentCutoffMs)
        }
        database.withTransaction {
            if (data.products.isNotEmpty()) database.productDao().insertProducts(data.products)
            if (data.productBatches.isNotEmpty()) database.productBatchDao().insertBatches(data.productBatches)
            if (data.customers.isNotEmpty()) database.customerDao().insertCustomers(data.customers)
            if (quotaSafeLedgers.isNotEmpty()) database.ledgerDao().insertLedgerEntries(quotaSafeLedgers)
            if (data.suppliers.isNotEmpty()) database.supplierDao().insertSuppliers(data.suppliers)
            if (data.purchases.isNotEmpty()) database.purchaseDao().insertPurchases(data.purchases)
            if (data.purchaseItems.isNotEmpty()) database.purchaseItemDao().insertPurchaseItems(data.purchaseItems)
            if (quotaSafeSales.isNotEmpty()) database.saleDao().insertSales(quotaSafeSales)
            if (data.saleItems.isNotEmpty()) database.saleItemDao().insertSaleItems(data.saleItems)
            if (data.salesReturns.isNotEmpty()) database.saleReturnDao().insertReturns(data.salesReturns)
            if (data.returnItems.isNotEmpty()) database.returnItemDao().insertReturnItems(data.returnItems)
            if (data.stockOutEntries.isNotEmpty()) database.stockOutDao().insertStockOuts(data.stockOutEntries)
            if (data.expenses.isNotEmpty()) database.expenseDao().insertExpenses(data.expenses)
            data.employees.forEach { emp -> database.employeeDao().insertEmployee(emp) }
        }
        if (data.productCategories.isNotEmpty()) {
            categoryMutex.withLock {
                val existingCats = com.example.data.store.StoreInfoManager.state.value.productCategories
                val mergedCats = (existingCats + data.productCategories).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                com.example.data.store.StoreInfoManager.saveLocalProductCategories(
                    context = context,
                    categories = mergedCats,
                    customized = true
                )
            }
        }
        runCatching { repairBlankAndZeroStockProducts() }
        runCatching { repairUnscaledVariantCosts() }
        runCatching { repairSupplierPurchaseLedgers() }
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
                homeDeliveryEnabled = homeDeliveryEnabled,
                deliveryChargeEnabled = com.example.ui.screens.StorePreferences.isDeliveryChargeEnabled(context),
                deliveryChargePaise = com.example.ui.screens.StorePreferences.getDeliveryChargePaise(context),
                freeDeliveryAbovePaise = com.example.ui.screens.StorePreferences.getFreeDeliveryAbovePaise(context)
            )
        }
    }

    suspend fun pushDeliveryChargeSettingsToCloud(
        deliveryChargeEnabled: Boolean,
        deliveryChargePaise: Long,
        freeDeliveryAbovePaise: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        com.example.ui.screens.StorePreferences.setDeliveryChargeEnabled(context, deliveryChargeEnabled)
        com.example.ui.screens.StorePreferences.setDeliveryChargePaise(context, deliveryChargePaise)
        com.example.ui.screens.StorePreferences.setFreeDeliveryAbovePaise(context, freeDeliveryAbovePaise)
        if (!firestoreManager.isInitialized) {
            return@withContext Result.success(Unit)
        }
        firestoreManager.pushDeliveryChargeSettings(
            deliveryChargeEnabled = deliveryChargeEnabled,
            deliveryChargePaise = deliveryChargePaise,
            freeDeliveryAbovePaise = freeDeliveryAbovePaise
        )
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
        selectedCustomerFallback: Customer? = null,
        depositExtraToKhata: Boolean = true,
        excessAmount: Double = 0.0
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Cannot save a bill with 0 items."))
        }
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
            val resolvedDueDate = if (sale.dueDate.isBlank()) {
                (nowMs + 7L * 24 * 60 * 60 * 1000).toString()
            } else sale.dueDate
            val excess = when {
                excessAmount > 0.005 -> excessAmount
                sale.khataDeposit > 0.005 -> sale.khataDeposit
                else -> (sale.receivedAmount - sale.finalAmount).coerceAtLeast(0.0)
            }
            val depositExtra = depositExtraToKhata && excess > 0.005 && sale.customerId.isNotBlank()
            val persistedKhataDeposit = if (depositExtra) excess else 0.0
            val persistedReceived = if (depositExtra) {
                (sale.finalAmount + persistedKhataDeposit).coerceAtLeast(sale.receivedAmount)
            } else {
                sale.receivedAmount
            }
            val computedSubtotalPaise = com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(
                if (sale.totalAmount > 0.0) sale.totalAmount else normalizedItems.sumOf { it.subtotal }
            ).coerceAtLeast(0L)
            val computedDiscountPaise = if (sale.discountPaise > 0L) {
                sale.discountPaise
            } else {
                com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(sale.discount.coerceAtLeast(0.0))
            }
            val computedDiscountPct = when {
                sale.discountPercent > 0.0 -> sale.discountPercent
                computedSubtotalPaise > 0L && computedDiscountPaise > 0L ->
                    java.math.BigDecimal.valueOf(computedDiscountPaise)
                        .multiply(java.math.BigDecimal.valueOf(100L))
                        .divide(java.math.BigDecimal.valueOf(computedSubtotalPaise), 2, java.math.RoundingMode.HALF_UP)
                        .toDouble()
                else -> 0.0
            }
            val computedRoundOffPaise = if (sale.roundOffPaise != 0L) {
                sale.roundOffPaise
            } else {
                val finalPaise = com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(sale.finalAmount)
                val expectedBeforeRound = (computedSubtotalPaise - computedDiscountPaise + sale.deliveryChargePaise.coerceAtLeast(0L)).coerceAtLeast(0L)
                finalPaise - expectedBeforeRound
            }
            val normalizedApprovedBy = sale.approvedBy?.takeIf { it.isNotBlank() }
                ?: sale.discountApprovedBy.takeIf { it.isNotBlank() }

            var localSale = sale.copy(
                needsSync = true,
                isHeld = false,
                dueDate = resolvedDueDate,
                khataDeposit = persistedKhataDeposit,
                receivedAmount = persistedReceived,
                discountPaise = computedDiscountPaise,
                discountPercent = computedDiscountPct,
                roundOffPaise = computedRoundOffPaise,
                approvedBy = normalizedApprovedBy,
                discountApprovedBy = normalizedApprovedBy.orEmpty()
            )

            // Verify customer exists before mutating anything if this sale creates a Khata due or excess deposit
            val originalCustomer: Customer? = if (localSale.dueAmount > 0.005 || depositExtra) {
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
                    val deductBaseQty = item.quantity * com.example.util.PosCartLogic.toBaseMultiplier(
                        currentProd,
                        item.unitType,
                        item.variantBarcode
                    )
                    val newStock = (currentProd.currentStock - deductBaseQty).coerceAtLeast(0.0)
                    updatedProductsMap[currentProd.id] = currentProd.copy(currentStock = newStock, needsSync = true)
                }
            }
            val updatedProducts = updatedProductsMap.values.toList()
            val originalProducts = originalProductsMap.values.toList()

            // Pre-compute Khata ledger entries & updated customer balance
            var creditLedgerEntry: LedgerEntry? = null
            var paymentLedgerEntry: LedgerEntry? = null
            var updatedCustomer: Customer? = null

            val ledgerEntriesList = mutableListOf<LedgerEntry>()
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
                creditLedgerEntry = entry
                ledgerEntriesList.add(entry)
            }
            if (depositExtra && originalCustomer != null) {
                val entry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = originalCustomer.id,
                    partyName = originalCustomer.name,
                    type = "PAYMENT_RECEIVED",
                    amount = excess,
                    datetime = localSale.datetime,
                    note = "Deposit extra from Sale ${com.example.util.BengaliReceiptTranslator.formatBillNumber(localSale.id)}",
                    referenceId = localSale.id,
                    dueDate = "",
                    needsSync = true
                )
                paymentLedgerEntry = entry
                ledgerEntriesList.add(entry)
            }

            if (ledgerEntriesList.isNotEmpty() && originalCustomer != null) {
                val createdId = (creditLedgerEntry?.id ?: paymentLedgerEntry?.id).orEmpty()
                if (createdId.isNotBlank()) {
                    lastCreatedLedgerEntryIdByCustomer[originalCustomer.id] = createdId
                }
                val existingEntries = database.ledgerDao().getEntriesForPartySync(originalCustomer.id)
                val authoritativePreSaleBalance = if (existingEntries.isNotEmpty()) {
                    com.example.util.LedgerCalculator.calculateCustomerBalance(
                        originalCustomer.id,
                        existingEntries
                    )
                } else {
                    originalCustomer.balance.coerceAtLeast(0.0)
                }
                localSale = localSale.copy(previousBalance = authoritativePreSaleBalance)
                val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(
                    originalCustomer.id,
                    existingEntries + ledgerEntriesList
                )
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
                    if (creditLedgerEntry != null) {
                        database.ledgerDao().insertLedgerEntry(creditLedgerEntry)
                    }
                    if (paymentLedgerEntry != null) {
                        database.ledgerDao().insertLedgerEntry(paymentLedgerEntry)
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

            // 2. Atomic Firestore WriteBatch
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
                            ledgerEntry = creditLedgerEntry,
                            ledgerEntries = listOfNotNull(paymentLedgerEntry),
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
                                    ledgerEntry = creditLedgerEntry,
                                    ledgerEntries = listOfNotNull(paymentLedgerEntry),
                                    catalogMirrorProducts = catalogMirrorProducts
                                )
                                if (retryRes.isSuccess && localSale.id !in deletedSaleIds) {
                                    markSaleBundleSynced(localSale, updatedProducts, updatedCustomer, ledgerEntriesList, catalogMirrorIds)
                                }
                            }
                        }
                        batchResult.isSuccess -> {
                            if (localSale.id !in deletedSaleIds) {
                                markSaleBundleSynced(localSale, updatedProducts, updatedCustomer, ledgerEntriesList, catalogMirrorIds)
                            }
                        }
                        else -> {
                            // Firestore batch rejected: roll back local Room transaction so nothing is saved
                            rollbackLocalSaleTransaction(
                                saleId = localSale.id,
                                originalProducts = originalProducts,
                                originalCustomer = originalCustomer,
                                ledgerEntryIds = ledgerEntriesList.map { it.id }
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
                            ledgerEntry = creditLedgerEntry,
                            ledgerEntries = listOfNotNull(paymentLedgerEntry),
                            catalogMirrorProducts = catalogMirrorProducts
                        )
                        if (offlineRes.isSuccess && localSale.id !in deletedSaleIds) {
                            markSaleBundleSynced(localSale, updatedProducts, updatedCustomer, ledgerEntriesList, catalogMirrorIds)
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
        ledgerEntries: List<LedgerEntry>,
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
            for (entry in ledgerEntries) {
                val currentRow = database.ledgerDao().getLedgerEntryById(entry.id)
                database.ledgerDao().insertLedgerEntry(
                    entry.copy(
                        needsSync = false,
                        smsStatus = currentRow?.smsStatus?.ifBlank { entry.smsStatus } ?: entry.smsStatus,
                        smsSentAt = if ((currentRow?.smsSentAt ?: 0L) > 0L) currentRow!!.smsSentAt else entry.smsSentAt,
                        smsError = currentRow?.smsError?.ifBlank { entry.smsError } ?: entry.smsError,
                        smsRetryCount = maxOf(currentRow?.smsRetryCount ?: 0, entry.smsRetryCount)
                    )
                )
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
        ledgerEntryIds: List<String>
    ) {
        try {
            database.withTransaction {
                database.saleDao().deleteSaleById(saleId)
                database.saleItemDao().deleteItemsForSale(saleId)
                for (prod in originalProducts) {
                    database.productDao().insertProduct(prod)
                }
                for (id in ledgerEntryIds) {
                    database.ledgerDao().deleteLedgerEntryById(id)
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
                val restoreBaseQty = item.quantity * com.example.util.PosCartLogic.toBaseMultiplier(
                    prod,
                    item.unitType,
                    item.variantBarcode
                )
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
     * Checks server `dataWipeEpoch` and atomically clears all local operational tables/caches
     * if the Owner wiped the store from another device.
     */
    private suspend fun applyRemoteWipeIfNewer(
        remoteEpoch: Long,
        emitAlertEvent: Boolean
    ): Boolean = wipeMutex.withLock {
        val localEpoch = com.example.ui.screens.StorePreferences.getLastAppliedDataWipeEpoch(context)
        if (!com.example.util.StoreWipePolicy.shouldApplyRemoteWipe(remoteEpoch, localEpoch)) {
            return@withLock false
        }
        Log.i(TAG, "Applying remote store data wipe (remoteEpoch=$remoteEpoch > localEpoch=$localEpoch)")
        clearLocalOperationalState(newAppliedWipeEpoch = remoteEpoch)
        DataSyncManager.recordSuccess("Synced store reset from Owner")
        if (emitAlertEvent) {
            _remoteWipeAppliedEvents.tryEmit(remoteEpoch)
        }
        true
    }

    /**
     * Pushes pending local rows (needsSync = true) to Firestore and marks them synced.
     * Verifies the server's `dataWipeEpoch` BEFORE pushing so a device reconnecting after
     * an Owner wipe clears stale queued rows instead of re-uploading them to cloud.
     */
    suspend fun pushPendingLocalChanges(): Boolean = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            updatePendingSyncCount()
            return@withContext false
        }

        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            val qState = com.example.util.QuotaCircuitBreaker.currentState(context)
            val friendly = com.example.util.FirestoreSyncErrorHelper.classifyMessage(
                qState.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
            )
            DataSyncManager.recordError(friendly.messageEn)
            updatePendingSyncCount()
            return@withContext false
        }

        // Check cached remote wipe epoch from streamStoreSettings without issuing an extra Source.SERVER read
        val cachedRemoteEpoch = firestoreManager.lastSeenRemoteWipeEpoch
        if (cachedRemoteEpoch > 0L) {
            applyRemoteWipeIfNewer(
                remoteEpoch = cachedRemoteEpoch,
                emitAlertEvent = true
            )
        }

        val productDao = database.productDao()
        val customerDao = database.customerDao()
        val saleDao = database.saleDao()
        val saleItemDao = database.saleItemDao()
        val expenseDao = database.expenseDao()
        val ledgerDao = database.ledgerDao()
        val stockOutDao = database.stockOutDao()
        val batchDao = database.productBatchDao()
        val supplierDao = database.supplierDao()
        val purchaseDao = database.purchaseDao()
        val purchaseItemDao = database.purchaseItemDao()
        val saleReturnDao = database.saleReturnDao()
        val returnItemDao = database.returnItemDao()

        // Normalize pending product photos once before batching
        val rawPendingProducts = productDao.getProductsNeedingSync()
        val pendingProducts = if (rawPendingProducts.isNotEmpty()) {
            val normalized = rawPendingProducts.map { prod ->
                val norm = com.example.util.PhotoCompressor.normalizeForCatalog(context, prod.imageUri)
                if (norm.wasUpgraded) prod.copy(imageUri = norm.resolvedUri) else prod
            }
            val upgradedLocal = normalized.filterIndexed { idx, prod ->
                prod.imageUri != rawPendingProducts[idx].imageUri
            }
            if (upgradedLocal.isNotEmpty()) {
                productDao.insertProducts(upgradedLocal)
            }
            normalized
        } else {
            emptyList()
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

        val pendingBatches = batchDao.getBatchesNeedingSync()
        val pendingCustomers = customerDao.getCustomersNeedingSync()
        val pendingSuppliers = supplierDao.getSuppliersNeedingSync()
        val pendingExpenses = expenseDao.getExpensesNeedingSync()
        val pendingStockOut = stockOutDao.getStockOutNeedingSync()
        val pendingLedger = ledgerDao.getLedgerEntriesNeedingSync()

        val pendingSales = saleDao.getSalesNeedingSync()
        val pendingSalesWithItems = pendingSales.map { sale ->
            val rawItems = saleItemDao.getItemsForSaleSync(sale.id)
            val items = normalizeSaleItemsWithProducts(rawItems)
            if (items != rawItems && items.isNotEmpty()) {
                saleItemDao.insertSaleItems(items)
            }
            sale to items
        }

        val pendingPurchases = purchaseDao.getPurchasesNeedingSync()
        val pendingPurchasesWithItems = pendingPurchases.map { purch ->
            purch to purchaseItemDao.getItemsForPurchaseSync(purch.id)
        }

        val pendingReturns = saleReturnDao.getReturnsNeedingSync().filter { it.id !in deletedReturnIds }
        val pendingReturnsWithItems = pendingReturns.map { ret ->
            ret to returnItemDao.getItemsForReturnSync(ret.id)
        }

        val payload = com.example.data.firestore.PendingSyncPayload(
            products = pendingProducts,
            catalogMirrorIds = mirrorIds,
            batches = pendingBatches,
            customers = pendingCustomers,
            salesWithItems = pendingSalesWithItems,
            expenses = pendingExpenses,
            ledgerEntries = pendingLedger,
            stockOuts = pendingStockOut,
            suppliers = pendingSuppliers,
            purchasesWithItems = pendingPurchasesWithItems,
            returnsWithItems = pendingReturnsWithItems
        )

        val remainingDailyWrites = com.example.util.QuotaCircuitBreaker.remainingDailyBackgroundWrites(context)
        val productsById = pendingProducts.associateBy { it.id }
        val batchesById = pendingBatches.associateBy { it.id }
        val customersById = pendingCustomers.associateBy { it.id }
        val salesById = pendingSales.associateBy { it.id }
        val expensesById = pendingExpenses.associateBy { it.id }
        val ledgerById = pendingLedger.associateBy { it.id }
        val stockOutById = pendingStockOut.associateBy { it.id }
        val suppliersById = pendingSuppliers.associateBy { it.id }
        val purchasesById = pendingPurchases.associateBy { it.id }
        val returnsById = pendingReturns.associateBy { it.id }

        val batchResult = if (payload.totalPendingEntities > 0) {
            firestoreManager.pushPendingRecordsInMixedBatches(
                payload = payload,
                maxWritesBudget = remainingDailyWrites,
                onBatchCommitted = { committed ->
                    if (committed.productIds.isNotEmpty()) {
                        val done = committed.productIds.mapNotNull { productsById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) productDao.insertProducts(done)
                    }
                    if (committed.mirroredCatalogProductIds.isNotEmpty()) {
                        markCatalogSynced(committed.mirroredCatalogProductIds, syncNowMs)
                    }
                    if (committed.batchIds.isNotEmpty()) {
                        val done = committed.batchIds.mapNotNull { batchesById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) batchDao.insertBatches(done)
                    }
                    if (committed.customerIds.isNotEmpty()) {
                        val done = committed.customerIds.mapNotNull { customersById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) customerDao.insertCustomers(done)
                    }
                    if (committed.saleIds.isNotEmpty()) {
                        val done = committed.saleIds.mapNotNull { salesById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) saleDao.insertSales(done)
                    }
                    if (committed.expenseIds.isNotEmpty()) {
                        val done = committed.expenseIds.mapNotNull { expensesById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) expenseDao.insertExpenses(done)
                    }
                    if (committed.ledgerIds.isNotEmpty()) {
                        val done = committed.ledgerIds.mapNotNull { ledgerById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) ledgerDao.insertLedgerEntries(done)
                    }
                    if (committed.stockOutIds.isNotEmpty()) {
                        val done = committed.stockOutIds.mapNotNull { stockOutById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) stockOutDao.insertStockOuts(done)
                    }
                    if (committed.supplierIds.isNotEmpty()) {
                        val done = committed.supplierIds.mapNotNull { suppliersById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) supplierDao.insertSuppliers(done)
                    }
                    if (committed.purchaseIds.isNotEmpty()) {
                        val done = committed.purchaseIds.mapNotNull { purchasesById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) purchaseDao.insertPurchases(done)
                    }
                    if (committed.returnIds.isNotEmpty()) {
                        val done = committed.returnIds
                            .filter { it !in deletedReturnIds }
                            .mapNotNull { returnsById[it]?.copy(needsSync = false) }
                        if (done.isNotEmpty()) saleReturnDao.insertReturns(done)
                    }
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, committed.writeOpsCount)
                }
            )
        } else {
            com.example.data.firestore.PendingBatchSyncResult()
        }

        if (batchResult.quotaExceeded) {
            stopSync()
            updatePendingSyncCount()
            return@withContext false
        }

        var anyFailed = batchResult.failed

        // Flush any queued local product deletions (each deleteProduct uses 2 writes: products + public_catalog)
        if (!anyFailed && !batchResult.budgetReached && deletedProductIds.isNotEmpty()) {
            for (delId in deletedProductIds.toList()) {
                if (com.example.util.QuotaCircuitBreaker.remainingDailyBackgroundWrites(context) < 2) {
                    break
                }
                val delRes = withTimeoutOrNull(8_000L) {
                    firestoreManager.deleteProduct(delId)
                }
                if (delRes?.isSuccess == true) {
                    deletedProductIds.remove(delId)
                    com.example.ui.screens.StorePreferences.removeDeletedProductId(context, delId)
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 2)
                } else {
                    val err = delRes?.exceptionOrNull()
                    if (err != null && com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err.message)
                        stopSync()
                        updatePendingSyncCount()
                        return@withContext false
                    }
                    anyFailed = true
                    break
                }
            }
        }

        if (!anyFailed && !batchResult.budgetReached &&
            com.example.ui.screens.StorePreferences.isCategoriesPendingSync(context)
        ) {
            val info = com.example.data.store.StoreInfoManager.state.value
            val catPushRes = withTimeoutOrNull(10_000L) {
                firestoreManager.pushProductCategories(info.productCategories, info.categoriesCustomized)
            }
            if (catPushRes?.isSuccess == true) {
                com.example.ui.screens.StorePreferences.setCategoriesPendingSync(context, false)
                com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
            } else {
                anyFailed = true
            }
        }

        if (!anyFailed && !batchResult.budgetReached) {
            flushPendingProductFullImages()
        }

        updatePendingSyncCount()
        val remainingPending = DataSyncManager.pendingSyncCount.value

        if (!anyFailed && batchResult.budgetReached && remainingPending > 0) {
            val summary = "Daily quota-safe batch complete (${batchResult.committedEntities} synced today • $remainingPending records remaining for next daily cycle)"
            com.example.util.QuotaCircuitBreaker.recordChunkRunSummary(context, summary, remainingPending)
            DataSyncManager.recordSuccess(summary)
            DataSyncManager.setStatus(SyncStatus.LIVE_ACTIVE)
            return@withContext true
        }

        if (!anyFailed) {
            com.example.util.QuotaCircuitBreaker.recordChunkRunSummary(context, null, remainingPending)
            val msg = if (batchResult.committedEntities > 0) {
                "Synced ${batchResult.committedEntities} local records in quota-safe batches"
            } else {
                "All local changes synced with Firestore"
            }
            DataSyncManager.recordSuccess(msg)
            DataSyncManager.setStatus(SyncStatus.LIVE_ACTIVE)
        }

        !anyFailed
    }

    suspend fun countPendingLocalChanges(): Int = withContext(Dispatchers.IO) {
        val p = database.productDao().countPendingSync()
        val b = database.productBatchDao().countPendingSync()
        val c = database.customerDao().countPendingSync()
        val s = database.saleDao().countPendingSync()
        val r = database.saleReturnDao().countPendingSync()
        val e = database.expenseDao().countPendingSync()
        val l = database.ledgerDao().countPendingSync()
        val so = database.stockOutDao().countPendingSync()
        val sup = database.supplierDao().countPendingSync()
        val pur = database.purchaseDao().countPendingSync()
        val delProd = deletedProductIds.size
        val catPending = if (com.example.ui.screens.StorePreferences.isCategoriesPendingSync(context)) 1 else 0

        val total = p + b + c + s + r + e + l + so + sup + pur + delProd + catPending
        DataSyncManager.setPendingCount(total)
        total
    }

    private suspend fun updatePendingSyncCount() {
        countPendingLocalChanges()
    }

    private suspend fun resolveMirrorDetailsForEntry(
        entry: LedgerEntry,
        rawPaymentMode: String = ""
    ): com.example.util.KhataMirrorDetails? {
        if (!com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) return null
        val refId = entry.referenceId.trim()
        val linkedSale = if (refId.isNotBlank()) database.saleDao().getSaleById(refId) else null
        val saleItems = if (linkedSale != null) database.saleItemDao().getItemsForSaleSync(linkedSale.id) else emptyList()
        return com.example.util.KhataEntryDetailsHelper.buildForEntry(
            entry = entry,
            linkedSale = linkedSale,
            saleItems = saleItems,
            configuredPaymentModes = com.example.data.store.StoreInfoManager.currentPaymentModes,
            rawPaymentMode = rawPaymentMode
        )
    }

    private suspend fun buildMirrorDetailsMapForEntries(
        entries: List<LedgerEntry>
    ): Map<String, com.example.util.KhataMirrorDetails> {
        val customerEntries = entries.filter { com.example.util.KhataLinkHelper.isCustomerLedgerEntry(it) }
        if (customerEntries.isEmpty()) return emptyMap()
        val salesById = database.saleDao().getAllSalesSync().associateBy { it.id }
        val itemsBySaleId = database.saleItemDao().getAllSaleItemsSync().groupBy { it.saleId }
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
        val out = LinkedHashMap<String, com.example.util.KhataMirrorDetails>()
        for (entry in customerEntries) {
            val sale = entry.referenceId.trim().takeIf { it.isNotBlank() }?.let { salesById[it] }
            val items = if (sale != null) itemsBySaleId[sale.id].orEmpty() else emptyList()
            val details = com.example.util.KhataEntryDetailsHelper.buildForEntry(
                entry = entry,
                linkedSale = sale,
                saleItems = items,
                configuredPaymentModes = configuredModes
            )
            if (details != null && details.hasAnyDetail) {
                out[entry.id] = details
            }
        }
        return out
    }

    suspend fun backfillPublicKhataHistory(): Result<com.example.data.firestore.BackfillResult> = withContext(Dispatchers.IO) {
        val entries = database.ledgerDao().getAllLedgerEntriesSync()
        val detailsByEntryId = buildMirrorDetailsMapForEntries(entries)
        firestoreManager.backfillPublicKhataHistory(entries, detailsByEntryId)
    }

    /**
     * Recomputes local progress for the one-time resumable Khata item-details backfill (zero Firestore reads).
     */
    suspend fun refreshKhataItemsBackfillProgress(): com.example.util.KhataItemsBackfillProgress = withContext(Dispatchers.IO) {
        val eligiblePairs = loadEligibleKhataItemBackfillEntries()
        val doneIds = com.example.ui.screens.StorePreferences.getBackfilledKhataItemEntryIds(context)
        val completed = eligiblePairs.count { it.first.id in doneIds }
        val remaining = (eligiblePairs.size - completed).coerceAtLeast(0)
        val (lastRunMs, lastWrites, lastEntries) = com.example.ui.screens.StorePreferences.getKhataItemsBackfillLastStats(context)
        val progress = com.example.util.KhataItemsBackfillProgress(
            eligibleTotal = eligiblePairs.size,
            completedCount = completed,
            remainingCount = remaining,
            lastBatchWrites = lastWrites,
            lastBatchEntries = lastEntries,
            lastRunAtMs = lastRunMs,
            isRunning = _khataItemsBackfillProgress.value.isRunning,
            lastError = _khataItemsBackfillProgress.value.lastError
        )
        _khataItemsBackfillProgress.value = progress
        progress
    }

    /**
     * Resumable quota-safe backfill: copies compact itemized bill details from existing Room Sales/SaleItems
     * onto `customers/{id}/public_ledger/{entryId}` and linked `khata_accounts/{uid}/entries/{entryId}`,
     * capped at ~[maxWritesPerRun] Firestore writes per run so it stays inside the Spark daily quota.
     */
    suspend fun runKhataItemsBackfillBatch(
        maxWritesPerRun: Int = 200
    ): Result<com.example.util.KhataItemsBackfillProgress> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            val msg = if (!firestoreManager.isInitialized) {
                "Firebase is not configured"
            } else {
                "Sign in as authorized staff to backfill Khata items"
            }
            val current = _khataItemsBackfillProgress.value.copy(isRunning = false, lastError = msg)
            _khataItemsBackfillProgress.value = current
            return@withContext Result.failure(IllegalStateException(msg))
        }
        khataItemsBackfillMutex.withLock {
            val budget = maxWritesPerRun.coerceIn(10, 300)
            val eligiblePairs = loadEligibleKhataItemBackfillEntries()
            val doneIds = com.example.ui.screens.StorePreferences.getBackfilledKhataItemEntryIds(context)
            val pending = eligiblePairs.filter { it.first.id !in doneIds }

            if (pending.isEmpty()) {
                val (lastRunMs, lastWrites, lastEntries) =
                    com.example.ui.screens.StorePreferences.getKhataItemsBackfillLastStats(context)
                val doneProgress = com.example.util.KhataItemsBackfillProgress(
                    eligibleTotal = eligiblePairs.size,
                    completedCount = eligiblePairs.size,
                    remainingCount = 0,
                    lastBatchWrites = lastWrites,
                    lastBatchEntries = lastEntries,
                    lastRunAtMs = lastRunMs,
                    isRunning = false,
                    lastError = null
                )
                _khataItemsBackfillProgress.value = doneProgress
                return@withLock Result.success(doneProgress)
            }

            _khataItemsBackfillProgress.value = _khataItemsBackfillProgress.value.copy(
                eligibleTotal = eligiblePairs.size,
                completedCount = eligiblePairs.size - pending.size,
                remainingCount = pending.size,
                isRunning = true,
                lastError = null
            )

            val selected = mutableListOf<Pair<LedgerEntry, com.example.util.KhataMirrorDetails>>()
            var plannedWrites = 0
            for (pair in pending) {
                val writesForEntry = 1 + firestoreManager.linkedKhataUidCount(pair.first.partyId)
                if (selected.isNotEmpty() && plannedWrites + writesForEntry > budget) {
                    break
                }
                selected.add(pair)
                plannedWrites += writesForEntry
            }

            val commitRes = firestoreManager.backfillKhataEntryDetailsBatch(selected)
            if (commitRes.isFailure) {
                val err = commitRes.exceptionOrNull() ?: Exception("Khata items backfill failed")
                val failedProgress = _khataItemsBackfillProgress.value.copy(
                    isRunning = false,
                    lastError = err.message ?: "Backfill failed"
                )
                _khataItemsBackfillProgress.value = failedProgress
                return@withLock Result.failure(err)
            }

            val actualWrites = commitRes.getOrDefault(plannedWrites)
            val nowMs = System.currentTimeMillis()
            val updatedDone = com.example.ui.screens.StorePreferences.recordKhataItemsBackfillBatch(
                context = context,
                newlyCompletedEntryIds = selected.map { it.first.id },
                writesInBatch = actualWrites,
                entriesInBatch = selected.size,
                runAtMs = nowMs
            )
            val completedCount = eligiblePairs.count { it.first.id in updatedDone }
            val remainingCount = (eligiblePairs.size - completedCount).coerceAtLeast(0)
            val updatedProgress = com.example.util.KhataItemsBackfillProgress(
                eligibleTotal = eligiblePairs.size,
                completedCount = completedCount,
                remainingCount = remainingCount,
                lastBatchWrites = actualWrites,
                lastBatchEntries = selected.size,
                lastRunAtMs = nowMs,
                isRunning = false,
                lastError = null
            )
            _khataItemsBackfillProgress.value = updatedProgress
            Result.success(updatedProgress)
        }
    }

    private suspend fun loadEligibleKhataItemBackfillEntries(): List<Pair<LedgerEntry, com.example.util.KhataMirrorDetails>> {
        val entries = database.ledgerDao().getAllLedgerEntriesSync()
            .filter { com.example.util.KhataLinkHelper.isCustomerLedgerEntry(it) }
            .sortedWith(compareBy<LedgerEntry> { it.datetime }.thenBy { it.id })
        if (entries.isEmpty()) return emptyList()

        val salesById = database.saleDao().getAllSalesSync().associateBy { it.id }
        val itemsBySaleId = database.saleItemDao().getAllSaleItemsSync().groupBy { it.saleId }
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes

        val result = mutableListOf<Pair<LedgerEntry, com.example.util.KhataMirrorDetails>>()
        for (entry in entries) {
            if (com.example.util.KhataEntryDetailsHelper.isPaymentLedgerEntry(entry)) continue
            val saleId = entry.referenceId.trim()
            if (saleId.isBlank()) continue
            val sale = salesById[saleId] ?: continue
            val items = itemsBySaleId[sale.id].orEmpty()
            if (items.isEmpty()) continue
            val details = com.example.util.KhataEntryDetailsHelper.buildForSale(
                sale = sale,
                items = items,
                entry = entry,
                configuredPaymentModes = configuredModes
            )
            result.add(entry to details)
        }
        return result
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
        val unreadablePhotoProductNames = mutableListOf<String>()
        var failedPhotoCount = 0

        val normalizedProducts = rawProducts.map { product ->
            val norm = com.example.util.PhotoCompressor.normalizeForCatalog(context, product.imageUri)
            if (norm.hadUnreadableSource) {
                failedPhotoCount++
                unreadablePhotoProductNames.add(
                    product.nameEn.ifBlank { product.nameBn }.ifBlank { product.id }.trim()
                )
            }
            if (norm.wasUpgraded && norm.resolvedUri != product.imageUri) {
                val updated = product.copy(imageUri = norm.resolvedUri, needsSync = true)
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
            updatePendingSyncCount()
        }

        val hiddenNames = com.example.util.OnlineCatalogPublisher.findHiddenProductNames(normalizedProducts)
        val result = firestoreManager.publishOnlineCatalog(
            products = normalizedProducts,
            upgradedProductIds = upgradedIds,
            failedPhotoCount = failedPhotoCount,
            hiddenProductNames = hiddenNames,
            unreadablePhotoProductNames = unreadablePhotoProductNames,
            onProgress = onProgress
        )
        if (result.isSuccess) {
            val summary = result.getOrThrow()
            if (upgradedProducts.isNotEmpty()) {
                database.productDao().insertProducts(upgradedProducts.map { it.copy(needsSync = false) })
                updatePendingSyncCount()
            }
            markCatalogSynced(normalizedProducts.map { it.id }, summary.publishedAtMs)
            com.example.ui.screens.StorePreferences.setLastCatalogPublishedTimestamp(context, summary.publishedAtMs)
        }
        result
    }

    suspend fun makeAllProductsVisibleOnline(
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<com.example.util.PublishCatalogResult> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            val msg = if (!firestoreManager.isInitialized) {
                "Firebase is not configured"
            } else {
                "Sign in as authorized staff to update online visibility"
            }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        val allProducts = database.productDao().getAllProductsSync()
        val hiddenProducts = allProducts.filter { !it.isOnlineVisible }
        if (hiddenProducts.isNotEmpty()) {
            val updatedLocal = hiddenProducts.map { it.copy(isOnlineVisible = true, needsSync = true) }
            database.productDao().insertProducts(updatedLocal)
            updatePendingSyncCount()
            val enableRes = firestoreManager.enableOnlineVisibilityForProducts(updatedLocal)
            if (enableRes.isFailure) {
                return@withContext Result.failure(
                    enableRes.exceptionOrNull() ?: IllegalStateException("Failed to enable online visibility")
                )
            }
            database.productDao().insertProducts(updatedLocal.map { it.copy(needsSync = false) })
            updatePendingSyncCount()
        }
        publishOnlineCatalog(onProgress = onProgress)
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

    data class CloudPullSummary(
        val products: Int = 0,
        val batches: Int = 0,
        val customers: Int = 0,
        val sales: Int = 0,
        val ledgers: Int = 0
    )

    private suspend fun pullCoreCollectionsFromServer(): Result<CloudPullSummary> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
        }
        firestoreManager.ensureNetworkEnabled()

        val productsRes = firestoreManager.fetchProductsFromServer()
        if (productsRes.isFailure) {
            return@withContext Result.failure(
                productsRes.exceptionOrNull() ?: IllegalStateException("Could not fetch products from server.")
            )
        }
        val remoteProducts = productsRes.getOrThrow()
        mergeProductsIntoRoom(remoteProducts, isFromCache = false)

        var batchesCount = 0
        firestoreManager.fetchBatchesFromServer().onSuccess { batches ->
            batchesCount = batches.size
            mergeBatchesIntoRoom(batches, isFromCache = false)
        }
        var customersCount = 0
        firestoreManager.fetchCustomersFromServer().onSuccess { customers ->
            customersCount = customers.size
            mergeCustomersIntoRoom(customers, isFromCache = false)
        }
        firestoreManager.fetchSuppliersFromServer().onSuccess { suppliers ->
            mergeSuppliersIntoRoom(suppliers, isFromCache = false)
        }
        firestoreManager.fetchExpensesFromServer().onSuccess { expenses ->
            mergeExpensesIntoRoom(expenses, isFromCache = false)
        }
        var salesCount = 0
        firestoreManager.fetchSalesWithItemsFromServer().onSuccess { (remoteSales, remoteSaleItems) ->
            salesCount = remoteSales.size
            // Never prune older/unsynced local bills during additive server pull.
            mergeSalesIntoRoom(remoteSales, isFromCache = false, windowStartMs = null, allowPrune = false)
            mergeSaleItemsIntoRoom(remoteSaleItems)
        }
        var ledgersCount = 0
        firestoreManager.fetchLedgerEntriesFromServer().onSuccess { remoteLedgers ->
            ledgersCount = remoteLedgers.size
            mergeLedgerEntriesIntoRoom(remoteLedgers, isFromCache = false, windowStartMs = null, allowPrune = false)
        }
        firestoreManager.fetchStockOutsFromServer().onSuccess { remoteStockOuts ->
            mergeStockOutsIntoRoom(remoteStockOuts, isFromCache = false, windowStartMs = null, allowPrune = false)
        }
        refreshOrders()
        Result.success(
            CloudPullSummary(
                products = remoteProducts.size,
                batches = batchesCount,
                customers = customersCount,
                sales = salesCount,
                ledgers = ledgersCount
            )
        )
    }

    fun getConnectedProjectId(): String = firestoreManager.getConnectedProjectId()

    fun getConnectedDatabaseId(): String = firestoreManager.getConnectedDatabaseId()

    suspend fun verifyCloudServerCounts(
        bypassQuotaPause: Boolean = false
    ): CloudServerDiagnostics = withContext(Dispatchers.IO) {
        val localProducts = database.productDao().getProductCount()
        val localBatches = database.productBatchDao().getBatchCount()
        val localCustomers = database.customerDao().getCustomerCount()
        val localSales = database.saleDao().getSaleCount()
        if (!canSyncWithFirestore()) {
            return@withContext CloudServerDiagnostics(
                projectId = firestoreManager.getConnectedProjectId(),
                databaseId = firestoreManager.getConnectedDatabaseId(),
                localProducts = localProducts,
                localBatches = localBatches,
                localCustomers = localCustomers,
                localSales = localSales,
                errorMessage = if (!firestoreManager.isInitialized) {
                    "Firebase is not configured yet."
                } else {
                    "Sign in as authorized staff to check live cloud counts."
                }
            )
        }
        val diag = firestoreManager.fetchCloudServerDiagnostics(
            localProducts = localProducts,
            localBatches = localBatches,
            localCustomers = localCustomers,
            localSales = localSales,
            bypassQuotaPause = bypassQuotaPause
        )
        if (diag.isCloudReachable) {
            DataSyncManager.recordCloudReachable(
                "Connected to Firebase Cloud (${diag.cloudProducts} products, ${diag.cloudSales} bills)"
            )
        }
        diag
    }

    /**
     * Marks all local operational Room records as needing sync and uploads them to Firestore
     * in quota-safe interleaved batches bounded by the 5,500 daily Spark write budget.
     */
    suspend fun forceUploadLocalDataToCloud(): Result<String> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
        }
        if (!isNetworkConnected()) {
            val msg = "No internet connection. Connect to internet to upload local data."
            DataSyncManager.recordError(msg)
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            val state = com.example.util.QuotaCircuitBreaker.currentState(context)
            val friendly = com.example.util.FirestoreSyncErrorHelper.classifyMessage(
                state.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
            )
            DataSyncManager.recordError(friendly.messageEn)
            return@withContext Result.failure(IllegalStateException(friendly.messageEn))
        }
        return@withContext try {
            syncExecutionMutex.withLock {
                DataSyncManager.clearError()
                DataSyncManager.setStatus(SyncStatus.SYNCING)
                firestoreManager.ensureNetworkEnabled()

                acknowledgeLocalDataPopulated()
                val queuedCount = database.withTransaction {
                    database.productDao().markAllProductsNeedsSync() +
                        database.productBatchDao().markAllBatchesNeedsSync() +
                        database.customerDao().markAllCustomersNeedsSync() +
                        database.supplierDao().markAllSuppliersNeedsSync() +
                        database.saleDao().markAllNonHeldSalesNeedsSync() +
                        database.saleReturnDao().markAllReturnsNeedsSync() +
                        database.stockOutDao().markAllStockOutsNeedsSync() +
                        database.purchaseDao().markAllPurchasesNeedsSync() +
                        database.ledgerDao().markAllLedgerEntriesNeedsSync() +
                        database.expenseDao().markAllExpensesNeedsSync()
                }
                updatePendingSyncCount()

                if (queuedCount == 0) {
                    DataSyncManager.recordSuccess("No local records to upload.")
                    return@withLock Result.success("No local records found to upload.")
                }

                val pushSuccess = pushPendingLocalChanges()
                val remaining = DataSyncManager.pendingSyncCount.value
                val uploadedApprox = (queuedCount - remaining).coerceAtLeast(0)

                val hasHealthyListeners = synchronized(syncLock) { listenerJobs.any { it.isActive } }
                if (!hasHealthyListeners && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    launchSnapshotListeners()
                }

                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    val qState = com.example.util.QuotaCircuitBreaker.currentState(context)
                    val friendly = com.example.util.FirestoreSyncErrorHelper.classifyMessage(
                        qState.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
                    )
                    Result.failure(IllegalStateException(friendly.messageEn))
                } else if (!pushSuccess) {
                    val errText = DataSyncManager.lastError.value
                        ?: "Upload paused after $uploadedApprox records ($remaining remaining)."
                    Result.failure(IllegalStateException(errText))
                } else {
                    val summary = if (remaining > 0) {
                        "Uploaded $uploadedApprox local records today ($remaining remaining for next quota-safe cycle)."
                    } else {
                        "Uploaded all $uploadedApprox local records to Firebase Cloud."
                    }
                    DataSyncManager.recordSuccess(summary)
                    Result.success(summary)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            DataSyncManager.recordError(friendly.messageEn, e.stackTraceToString(), e)
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    /**
     * Pulls authoritative collections (products, batches, customers, suppliers, expenses, sales + items,
     * customer ledgers, stock-outs, and online orders) from Firestore Server into Room without
     * wiping unsynced local rows, clears stale error state, and ensures live listeners are active.
     */
    suspend fun pullAllDataFromCloud(): Result<CloudPullSummary> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
        }
        if (!isNetworkConnected()) {
            val msg = "No internet connection. Connect to internet to pull cloud data."
            DataSyncManager.recordError(msg)
            return@withContext Result.failure(IllegalStateException(msg))
        }
        return@withContext try {
            syncExecutionMutex.withLock {
                DataSyncManager.clearError()
                DataSyncManager.setStatus(SyncStatus.SYNCING)
                firestoreManager.ensureNetworkEnabled()

                val pullRes = pullCoreCollectionsFromServer()
                if (pullRes.isSuccess) {
                    val summary = pullRes.getOrThrow()
                    val hasHealthyListeners = synchronized(syncLock) { listenerJobs.any { it.isActive } }
                    if (!hasHealthyListeners) {
                        launchSnapshotListeners()
                    }
                    com.example.ui.screens.StorePreferences.setLastFullReconciliationTimestamp(
                        context,
                        System.currentTimeMillis()
                    )
                    DataSyncManager.recordSuccess(
                        "Pulled from cloud (${summary.products} products, ${summary.batches} batches, ${summary.customers} customers, ${summary.sales} POS bills)"
                    )
                    Result.success(summary)
                } else {
                    val err = pullRes.exceptionOrNull()
                    if (err is CancellationException) throw err
                    val friendly = com.example.util.FirestoreSyncErrorHelper.classify(err)
                    DataSyncManager.recordError(
                        friendly.messageEn,
                        err?.stackTraceToString().orEmpty(),
                        err
                    )
                    Result.failure(IllegalStateException(friendly.messageEn, err))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            DataSyncManager.recordError(friendly.messageEn, e.stackTraceToString(), e)
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    /**
     * Explicitly clears the persisted Firebase daily quota circuit-breaker pause (e.g. after
     * upgrading to Blaze or after reset) and runs a fresh manual sync.
     */
    fun resumeFromQuotaPauseAndSync() {
        com.example.util.QuotaCircuitBreaker.clearQuotaPause(context)
        DataSyncManager.clearError()
        triggerManualSync(ignoreQuotaPause = true)
    }

    // Manual sync trigger: pushes pending local mutations AND pulls authoritative core collections from server
    fun triggerManualSync(ignoreQuotaPause: Boolean = false) {
        if (!canSyncWithFirestore()) {
            Log.i(TAG, "Manual sync skipped: user is not signed in or authorized.")
            DataSyncManager.setStatus(SyncStatus.OFFLINE)
            return
        }
        if (ignoreQuotaPause) {
            com.example.util.QuotaCircuitBreaker.clearQuotaPause(context)
        } else if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            val state = com.example.util.QuotaCircuitBreaker.currentState(context)
            val friendly = com.example.util.FirestoreSyncErrorHelper.classifyMessage(
                state.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
            )
            DataSyncManager.recordError(friendly.messageEn)
            return
        }
        synchronized(syncLock) {
            if (manualSyncJob?.isActive == true) {
                Log.i(TAG, "Manual sync already running; joining active sync.")
                return
            }
            manualSyncJob = scope.launch {
                try {
                    syncExecutionMutex.withLock {
                        if (!canSyncWithFirestore()) {
                            DataSyncManager.setStatus(SyncStatus.OFFLINE)
                            return@withLock
                        }
                        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            return@withLock
                        }
                        DataSyncManager.setStatus(SyncStatus.SYNCING)
                        firestoreManager.ensureNetworkEnabled()
                        val pushSuccess = pushPendingLocalChanges()
                        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            return@withLock
                        }
                        val pullRes = pullCoreCollectionsFromServer()
                        if (pullRes.isSuccess) {
                            val hasHealthyListeners = synchronized(syncLock) {
                                listenerJobs.any { it.isActive }
                            }
                            if (!hasHealthyListeners) {
                                launchSnapshotListeners()
                            }
                            val pullSummary = pullRes.getOrThrow()
                            val pulledProducts = pullSummary.products
                            val now = System.currentTimeMillis()
                            com.example.ui.screens.StorePreferences.setLastFullReconciliationTimestamp(context, now)
                            val chunkSummary = com.example.util.QuotaCircuitBreaker.currentState(context).lastChunkSummary
                            if (!chunkSummary.isNullOrBlank()) {
                                DataSyncManager.recordSuccess(chunkSummary)
                            } else if (pushSuccess) {
                                DataSyncManager.recordSuccess("Manual sync completed ($pulledProducts cloud products, ${pullSummary.sales} bills synced)")
                            } else {
                                DataSyncManager.recordSuccess("Pulled $pulledProducts cloud products (some local writes queued)")
                            }
                        } else {
                            val err = pullRes.exceptionOrNull()
                            if (err is CancellationException ||
                                com.example.util.FirestoreSyncErrorHelper.isCancellationError(err)
                            ) {
                                return@withLock
                            }
                            if (com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                                com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err?.message)
                                stopSync()
                            }
                            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(err)
                            DataSyncManager.recordError(
                                friendly.messageEn,
                                err?.stackTraceToString().orEmpty(),
                                err
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "triggerManualSync failed: ${e.message}", e)
                    if (com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, e.message)
                        stopSync()
                    }
                    if (!com.example.util.FirestoreSyncErrorHelper.isCancellationError(e)) {
                        val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
                        DataSyncManager.recordError(friendly.messageEn, e.stackTraceToString(), e)
                    }
                }
            }
        }
    }

    /**
     * Clears local Room operational tables and caches on this phone without deleting Firebase Cloud data.
     * Useful when stale/demo data is stuck locally while Firebase Cloud is offline or daily quota is reached.
     */
    suspend fun wipeLocalDeviceDataOnly(
        restartCloudListeners: Boolean = false
    ): Result<WipeStoreDataResult> = withContext(Dispatchers.IO) {
        return@withContext try {
            stopSync()
            wipeMutex.withLock {
                clearLocalOperationalState(newAppliedWipeEpoch = null)
            }
            if (restartCloudListeners && canSyncWithFirestore()) {
                startAuthorizedSync()
            } else {
                DataSyncManager.recordCacheOnly(
                    message = "Cleared local phone data (0 items). Cloud data untouched.",
                    clearError = true
                )
            }
            Result.success(
                WipeStoreDataResult(
                    localCleared = true,
                    cloudDeletedDocs = 0,
                    wipedAtMs = System.currentTimeMillis()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "wipeLocalDeviceDataOnly failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Clears local Room cache on this phone, then fetches fresh authoritative products, batches,
     * customers, suppliers, expenses, sales, ledgers, and restarts Firestore listeners.
     */
    suspend fun clearPhoneCacheAndPullFromCloud(): Result<Int> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
        }
        if (!isNetworkConnected()) {
            val msg = "No internet connection. Connect to internet or use Backup JSON (.json) transfer."
            DataSyncManager.recordError(msg)
            return@withContext Result.failure(IllegalStateException(msg))
        }
        return@withContext try {
            syncExecutionMutex.withLock {
                stopSync()
                DataSyncManager.clearError()
                DataSyncManager.setStatus(SyncStatus.SYNCING)
                wipeMutex.withLock {
                    clearLocalOperationalState(newAppliedWipeEpoch = null)
                }
                firestoreManager.ensureNetworkEnabled()
                val pullRes = pullCoreCollectionsFromServer()
                if (pullRes.isSuccess) {
                    launchSnapshotListeners()
                    val summary = pullRes.getOrThrow()
                    val count = summary.products
                    val now = System.currentTimeMillis()
                    com.example.ui.screens.StorePreferences.setLastFullReconciliationTimestamp(context, now)
                    DataSyncManager.recordSuccess("Refreshed from cloud ($count products, ${summary.sales} bills loaded)")
                    Result.success(count)
                } else {
                    val err = pullRes.exceptionOrNull()
                    if (err is CancellationException) throw err
                    val friendly = com.example.util.FirestoreSyncErrorHelper.classify(err)
                    DataSyncManager.recordError(
                        friendly.messageEn,
                        err?.stackTraceToString().orEmpty(),
                        err
                    )
                    Result.failure(IllegalStateException(friendly.messageEn, err))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            DataSyncManager.recordError(friendly.messageEn, e.stackTraceToString(), e)
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    data class WipeStoreDataResult(
        val localCleared: Boolean,
        val cloudDeletedDocs: Int,
        val wipedAtMs: Long
    )

    private suspend fun clearLocalOperationalState(
        newAppliedWipeEpoch: Long? = null
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            database.productDao().deleteAllProducts()
            database.productBatchDao().deleteAllBatches()
            database.customerDao().deleteAllCustomers()
            database.supplierDao().deleteAllSuppliers()
            database.saleDao().deleteAllSales()
            database.saleItemDao().deleteAllSaleItems()
            database.saleReturnDao().deleteAllReturns()
            database.returnItemDao().deleteAllReturnItems()
            database.stockOutDao().deleteAllStockOuts()
            database.purchaseDao().deleteAllPurchases()
            database.purchaseItemDao().deleteAllPurchaseItems()
            database.ledgerDao().deleteAllLedgerEntries()
            database.expenseDao().deleteAllExpenses()
            database.offerDao().deleteAllOffers()
            database.paymentClaimDao().deleteAllClaims()
        }

        inFlightSaleIds.clear()
        recentSaleSignatures.clear()
        lastCatalogStockSyncMs.clear()
        pendingCatalogMetaIds.clear()
        deletedSaleIds.clear()
        deletedReturnIds.clear()
        deletedProductIds.clear()
        _onlineOrders.value = emptyList()
        onlineOrderAlertTracker.clearAll()
        paymentClaimAlertTracker.clearAll()
        com.example.ui.screens.StorePreferences.clearOperationalBusinessCaches(context)
        com.example.util.QuotaCircuitBreaker.clearHistoricalCatchUpWatermarks(context)
        if (newAppliedWipeEpoch != null && newAppliedWipeEpoch > 0L) {
            com.example.ui.screens.StorePreferences.setLastAppliedDataWipeEpoch(context, newAppliedWipeEpoch)
        }
        DataSyncManager.setPendingCount(0)
    }

    /**
     * Permanently wipes all operational store data from BOTH Firebase cloud (including online catalog,
     * orders, customer khata, bills, stock movements, expenses) and local Room database + caches,
     * and writes a monotonic `dataWipeEpoch` so every other signed-in device clears its local DB.
     *
     * Preserves Store Info, Owner PIN, Staff/User roles, Employees/Attendance/Payroll,
     * Printer/Hardware settings, and saved off-site Cloud Backup Snapshots.
     */
    suspend fun wipeAllBusinessData(
        onProgress: (stage: String, deletedCloudDocs: Int) -> Unit = { _, _ -> }
    ): Result<WipeStoreDataResult> = withContext(Dispatchers.IO) {
        val authManager = com.example.data.auth.AuthManager.getInstance(context)
        val currentUser = authManager.currentUser.value
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(
                IllegalStateException("Sign in as Store Owner with active cloud session before wiping.")
            )
        }
        if (currentUser?.role != com.example.data.auth.UserRole.ADMIN) {
            return@withContext Result.failure(
                IllegalStateException("Only the Store Owner (ADMIN) can wipe store data.")
            )
        }
        if (!isNetworkConnected()) {
            return@withContext Result.failure(
                IllegalStateException("Internet connection is required to wipe Firebase cloud and online store data.")
            )
        }

        stopSync()
        DataSyncManager.setStatus(SyncStatus.SYNCING)

        val localEpoch = com.example.ui.screens.StorePreferences.getLastAppliedDataWipeEpoch(context)
        val cloudResult = firestoreManager.wipeAllBusinessData(
            localAppliedWipeEpoch = localEpoch,
            onProgress = onProgress
        )
        if (cloudResult.isFailure) {
            startAuthorizedSync()
            return@withContext Result.failure(
                cloudResult.exceptionOrNull() ?: IllegalStateException("Cloud data wipe failed")
            )
        }

        val cloudSummary = cloudResult.getOrThrow()
        onProgress("local_database", cloudSummary.totalDeletedDocs)

        try {
            wipeMutex.withLock {
                clearLocalOperationalState(newAppliedWipeEpoch = cloudSummary.wipeEpoch)
            }
            DataSyncManager.recordSuccess("Store wiped cleanly (${cloudSummary.totalDeletedDocs} cloud records removed)")

            startAuthorizedSync()

            Result.success(
                WipeStoreDataResult(
                    localCleared = true,
                    cloudDeletedDocs = cloudSummary.totalDeletedDocs,
                    wipedAtMs = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Local database wipe failed after cloud wipe: ${e.message}", e)
            startAuthorizedSync()
            Result.failure(e)
        }
    }

    suspend fun buildFullStoreExportBundle(storeName: String): com.example.util.FullStoreTransferBundle =
        withContext(Dispatchers.IO) {
            val allProducts = database.productDao().getAllProductsSync()
            val storeInfo = com.example.data.store.StoreInfoManager.state.value
            val resolvedCats = com.example.util.CategoryPolicy.resolveAvailableCategories(
                configuredCategories = storeInfo.productCategories,
                categoriesCustomized = storeInfo.categoriesCustomized,
                products = allProducts
            )
            com.example.util.FullStoreTransferBundle(
                sourceLabel = storeName.ifBlank { "Amar Dukan Store" },
                exportedAtMs = System.currentTimeMillis(),
                formatVersion = 2,
                products = allProducts,
                productBatches = database.productBatchDao().getAllBatchesSync(),
                customers = database.customerDao().getAllCustomersSync(),
                ledgerEntries = database.ledgerDao().getAllLedgerEntriesSync(),
                suppliers = database.supplierDao().getAllSuppliersSync(),
                purchases = database.purchaseDao().getAllPurchasesSync(),
                purchaseItems = database.purchaseItemDao().getAllPurchaseItemsSync(),
                sales = database.saleDao().getAllSalesSync(),
                saleItems = database.saleItemDao().getAllSaleItemsSync(),
                saleReturns = database.saleReturnDao().getAllReturnsSync(),
                returnItems = database.returnItemDao().getAllReturnItemsSync(),
                stockOutEntries = database.stockOutDao().getAllStockOutSync(),
                expenses = database.expenseDao().getAllExpensesSync(),
                employees = database.employeeDao().getAllEmployeesSync(),
                productCategories = resolvedCats
            )
        }

    suspend fun mergeAndSyncTransferredData(
        bundle: com.example.util.FullStoreTransferBundle,
        scopeSelection: com.example.util.TransferScopeSelection,
        policy: com.example.util.MergeConflictPolicy,
        cancelHandle: TransferCloudCancelHandle = TransferCloudCancelHandle(),
        onProgress: (TransferProgressUpdate) -> Unit = {}
    ): Result<com.example.util.MergeSummaryReport> = withContext(Dispatchers.IO) {
        if (!scopeSelection.hasAnySelected) {
            return@withContext Result.failure(
                IllegalArgumentException("Select at least one data section to transfer.")
            )
        }

        val totalSteps = 5
        var authSyncStopped = false
        try {
            wipeMutex.withLock {
                stopSync()
                authSyncStopped = true
                onProgress(
                    TransferProgressUpdate(
                        stage = "snapshot",
                        completedSteps = 1,
                        totalSteps = totalSteps
                    )
                )

                val existingProducts = database.productDao().getAllProductsSync()
                val storeInfo = com.example.data.store.StoreInfoManager.state.value
                val existingCategories = com.example.util.CategoryPolicy.resolveAvailableCategories(
                    configuredCategories = storeInfo.productCategories,
                    categoriesCustomized = storeInfo.categoriesCustomized,
                    products = existingProducts
                )
                val existingSnapshot = com.example.util.ExistingStoreSnapshot(
                    products = existingProducts,
                    productBatches = database.productBatchDao().getAllBatchesSync(),
                    customers = database.customerDao().getAllCustomersSync(),
                    ledgerEntries = database.ledgerDao().getAllLedgerEntriesSync(),
                    suppliers = database.supplierDao().getAllSuppliersSync(),
                    purchases = database.purchaseDao().getAllPurchasesSync(),
                    purchaseItems = database.purchaseItemDao().getAllPurchaseItemsSync(),
                    sales = database.saleDao().getAllSalesSync(),
                    saleItems = database.saleItemDao().getAllSaleItemsSync(),
                    saleReturns = database.saleReturnDao().getAllReturnsSync(),
                    returnItems = database.returnItemDao().getAllReturnItemsSync(),
                    stockOutEntries = database.stockOutDao().getAllStockOutSync(),
                    expenses = database.expenseDao().getAllExpensesSync(),
                    productCategories = existingCategories
                )

                onProgress(
                    TransferProgressUpdate(
                        stage = "merging_local",
                        completedSteps = 2,
                        totalSteps = totalSteps
                    )
                )
                val plan = com.example.util.StoreMergeEngine.buildMergePlan(
                    existing = existingSnapshot,
                    incoming = bundle,
                    scope = scopeSelection,
                    policy = policy
                )

                onProgress(
                    TransferProgressUpdate(
                        stage = "photos",
                        completedSteps = 3,
                        totalSteps = totalSteps
                    )
                )
                val normalizedProducts = plan.productsToUpsert.map { prod ->
                    val norm = com.example.util.PhotoCompressor.normalizeForCatalog(context, prod.imageUri)
                    if (norm.wasUpgraded && norm.resolvedUri != prod.imageUri) {
                        prod.copy(imageUri = norm.resolvedUri, needsSync = true)
                    } else {
                        prod
                    }
                }
                val normalizedPlan = plan.copy(productsToUpsert = normalizedProducts)

                acknowledgeLocalDataPopulated()
                database.withTransaction {
                    if (normalizedPlan.productsToUpsert.isNotEmpty()) {
                        database.productDao().insertProducts(normalizedPlan.productsToUpsert)
                    }
                    if (normalizedPlan.batchesToUpsert.isNotEmpty()) {
                        database.productBatchDao().insertBatches(normalizedPlan.batchesToUpsert)
                    }
                    if (normalizedPlan.customersToUpsert.isNotEmpty()) {
                        database.customerDao().insertCustomers(normalizedPlan.customersToUpsert)
                    }
                    if (normalizedPlan.ledgerEntriesToUpsert.isNotEmpty()) {
                        database.ledgerDao().insertLedgerEntries(normalizedPlan.ledgerEntriesToUpsert)
                    }
                    if (normalizedPlan.suppliersToUpsert.isNotEmpty()) {
                        database.supplierDao().insertSuppliers(normalizedPlan.suppliersToUpsert)
                    }
                    if (normalizedPlan.purchasesToUpsert.isNotEmpty()) {
                        database.purchaseDao().insertPurchases(normalizedPlan.purchasesToUpsert)
                    }
                    if (normalizedPlan.purchaseItemsToUpsert.isNotEmpty()) {
                        database.purchaseItemDao().insertPurchaseItems(normalizedPlan.purchaseItemsToUpsert)
                    }
                    if (normalizedPlan.salesToUpsert.isNotEmpty()) {
                        database.saleDao().insertSales(normalizedPlan.salesToUpsert)
                    }
                    if (normalizedPlan.saleItemsToUpsert.isNotEmpty()) {
                        database.saleItemDao().insertSaleItems(normalizedPlan.saleItemsToUpsert)
                    }
                    if (normalizedPlan.saleReturnsToUpsert.isNotEmpty()) {
                        database.saleReturnDao().insertReturns(normalizedPlan.saleReturnsToUpsert)
                    }
                    if (normalizedPlan.returnItemsToUpsert.isNotEmpty()) {
                        database.returnItemDao().insertReturnItems(normalizedPlan.returnItemsToUpsert)
                    }
                    if (normalizedPlan.stockOutToUpsert.isNotEmpty()) {
                        database.stockOutDao().insertStockOuts(normalizedPlan.stockOutToUpsert)
                    }
                    if (normalizedPlan.expensesToUpsert.isNotEmpty()) {
                        database.expenseDao().insertExpenses(normalizedPlan.expensesToUpsert)
                    }
                }

                if (normalizedPlan.categoriesChanged) {
                    categoryMutex.withLock {
                        com.example.data.store.StoreInfoManager.saveLocalProductCategories(
                            context = context,
                            categories = normalizedPlan.mergedCategories,
                            customized = true
                        )
                        com.example.ui.screens.StorePreferences.setCategoriesPendingSync(context, true)
                    }
                }

                val catalogMirrorIds = normalizedProducts
                    .filter { it.id.isNotBlank() && it.isOnlineVisible }
                    .map { it.id }
                    .toSet()
                pendingCatalogMetaIds.addAll(catalogMirrorIds)
                updatePendingSyncCount()

                // Fast ID lookup maps for incremental per-batch Room checkpointing
                val productsById = normalizedPlan.productsToUpsert.associateBy { it.id }
                val batchesById = normalizedPlan.batchesToUpsert.associateBy { it.id }
                val customersById = normalizedPlan.customersToUpsert.associateBy { it.id }
                val ledgersById = normalizedPlan.ledgerEntriesToUpsert.associateBy { it.id }
                val suppliersById = normalizedPlan.suppliersToUpsert.associateBy { it.id }
                val purchasesById = normalizedPlan.purchasesToUpsert.associateBy { it.id }
                val salesById = normalizedPlan.salesToUpsert.associateBy { it.id }
                val returnsById = normalizedPlan.saleReturnsToUpsert.associateBy { it.id }
                val stockOutsById = normalizedPlan.stockOutToUpsert.associateBy { it.id }
                val expensesById = normalizedPlan.expensesToUpsert.associateBy { it.id }

                suspend fun applyBatchCheckpoint(cp: TransferCloudBatchCheckpoint) {
                    database.withTransaction {
                        if (cp.productIds.isNotEmpty()) {
                            val synced = cp.productIds.mapNotNull { productsById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.productDao().insertProducts(synced)
                        }
                        if (cp.batchIds.isNotEmpty()) {
                            val synced = cp.batchIds.mapNotNull { batchesById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.productBatchDao().insertBatches(synced)
                        }
                        if (cp.customerIds.isNotEmpty()) {
                            val synced = cp.customerIds.mapNotNull { customersById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.customerDao().insertCustomers(synced)
                        }
                        if (cp.ledgerIds.isNotEmpty()) {
                            val synced = cp.ledgerIds.mapNotNull { ledgersById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.ledgerDao().insertLedgerEntries(synced)
                        }
                        if (cp.supplierIds.isNotEmpty()) {
                            val synced = cp.supplierIds.mapNotNull { suppliersById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.supplierDao().insertSuppliers(synced)
                        }
                        if (cp.purchaseIds.isNotEmpty()) {
                            val synced = cp.purchaseIds.mapNotNull { purchasesById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.purchaseDao().insertPurchases(synced)
                        }
                        if (cp.saleIds.isNotEmpty()) {
                            val synced = cp.saleIds.mapNotNull { salesById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.saleDao().insertSales(synced)
                        }
                        if (cp.saleReturnIds.isNotEmpty()) {
                            val synced = cp.saleReturnIds.mapNotNull { returnsById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.saleReturnDao().insertReturns(synced)
                        }
                        if (cp.stockOutIds.isNotEmpty()) {
                            val synced = cp.stockOutIds.mapNotNull { stockOutsById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.stockOutDao().insertStockOuts(synced)
                        }
                        if (cp.expenseIds.isNotEmpty()) {
                            val synced = cp.expenseIds.mapNotNull { expensesById[it]?.copy(needsSync = false) }
                            if (synced.isNotEmpty()) database.expenseDao().insertExpenses(synced)
                        }
                    }
                    if (cp.catalogMirrorIds.isNotEmpty()) {
                        markCatalogSynced(cp.catalogMirrorIds)
                    }
                    if (cp.categoriesCommitted) {
                        com.example.ui.screens.StorePreferences.setCategoriesPendingSync(context, false)
                    }
                    updatePendingSyncCount()
                }

                var cloudReport = TransferCloudUploadReport()
                if (canSyncWithFirestore() && isNetworkConnected()) {
                    onProgress(
                        TransferProgressUpdate(
                            stage = "cloud_upload",
                            completedSteps = 4,
                            totalSteps = totalSteps,
                            canFinishLocally = true
                        )
                    )
                    DataSyncManager.setStatus(SyncStatus.SYNCING)

                    var lastUploadedDocs = 0
                    var lastPlannedDocs = 0

                    cloudReport = try {
                        coroutineScope {
                            val uploadDeferred = async {
                                firestoreManager.pushMergedStoreDataInBatches(
                                    plan = normalizedPlan,
                                    productsForPush = normalizedProducts,
                                    catalogMirrorIds = catalogMirrorIds,
                                    shouldStop = { cancelHandle.isCancelledByUser() },
                                    onProgress = { cloudProg ->
                                        lastUploadedDocs = cloudProg.uploadedDocs
                                        lastPlannedDocs = cloudProg.totalDocs
                                        onProgress(
                                            TransferProgressUpdate(
                                                stage = "cloud_${cloudProg.stage}",
                                                completedSteps = 4,
                                                totalSteps = totalSteps,
                                                processedCount = cloudProg.uploadedDocs,
                                                totalCount = cloudProg.totalDocs,
                                                currentBatch = cloudProg.currentBatch,
                                                totalBatches = cloudProg.totalBatches,
                                                canFinishLocally = true
                                            )
                                        )
                                    },
                                    onBatchCheckpoint = { cp ->
                                        applyBatchCheckpoint(cp)
                                    }
                                )
                            }
                            cancelHandle.attachCloudJob(uploadDeferred)
                            try {
                                uploadDeferred.await()
                            } finally {
                                cancelHandle.clearCloudJob()
                            }
                        }
                    } catch (ce: CancellationException) {
                        if (cancelHandle.isCancelledByUser()) {
                            TransferCloudUploadReport(
                                uploadedDocs = lastUploadedDocs,
                                totalPlannedDocs = lastPlannedDocs,
                                succeeded = false,
                                cancelledByUser = true,
                                failureReason = "Paused by user — remaining records are saved locally and queued for background sync."
                            )
                        } else {
                            throw ce
                        }
                    }

                    if (cloudReport.succeeded) {
                        com.example.ui.screens.StorePreferences.setLastFullReconciliationTimestamp(
                            context,
                            System.currentTimeMillis()
                        )
                    }
                } else {
                    cloudReport = TransferCloudUploadReport(
                        succeeded = false,
                        failureReason = if (!isNetworkConnected()) {
                            "Device is offline — records saved locally and will sync when internet returns."
                        } else {
                            "Not signed in to Firebase Cloud — records saved locally."
                        }
                    )
                }

                onProgress(
                    TransferProgressUpdate(
                        stage = "finalizing",
                        completedSteps = totalSteps,
                        totalSteps = totalSteps,
                        processedCount = cloudReport.uploadedDocs,
                        totalCount = cloudReport.totalPlannedDocs,
                        canFinishLocally = false
                    )
                )

                updatePendingSyncCount()
                Result.success(
                    normalizedPlan.summary.copy(
                        cloudDocsUploaded = cloudReport.uploadedDocs,
                        cloudDocsTotal = cloudReport.totalPlannedDocs,
                        cloudSyncSucceeded = cloudReport.succeeded,
                        cloudTimedOut = cloudReport.timedOut,
                        cloudDeferredByUser = cloudReport.cancelledByUser,
                        cloudStatusNote = cloudReport.failureReason
                    )
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "mergeAndSyncTransferredData failed: ${e.message}", e)
            Result.failure(e)
        } finally {
            cancelHandle.clearCloudJob()
            updatePendingSyncCount()
            if (authSyncStopped) {
                startAuthorizedSync()
            }
        }
    }

    /**
     * Repairs already-saved products whose `nameEn` is blank or whose `currentStock` / `costPrice` /
     * `sellingPrice` are 0.0 by reconciling against existing batches, purchase items, sale items,
     * stock-out logs, and box pricing, then syncs repaired products to active Firebase Cloud.
     */
    suspend fun repairBlankAndZeroStockProducts(): Result<com.example.util.ProductRecoveryReport> =
        withContext(Dispatchers.IO) {
            try {
                wipeMutex.withLock {
                    val products = database.productDao().getAllProductsSync()
                    val batches = database.productBatchDao().getAllBatchesSync()
                    val purchaseItems = database.purchaseItemDao().getAllPurchaseItemsSync()
                    val saleItems = database.saleItemDao().getAllSaleItemsSync()
                    val stockOuts = database.stockOutDao().getAllStockOutSync()

                    val report = com.example.util.ProductRecoveryEngine.reconcileProducts(
                        products = products,
                        batches = batches,
                        purchaseItems = purchaseItems,
                        saleItems = saleItems,
                        stockOutEntries = stockOuts,
                        markNeedsSync = true
                    )

                    if (report.repairedProducts.isEmpty()) {
                        return@withLock Result.success(report)
                    }

                    database.productDao().insertProducts(report.repairedProducts)
                    val mirrorIds = report.repairedProducts
                        .filter { it.id.isNotBlank() && it.isOnlineVisible }
                        .map { it.id }
                        .toSet()
                    pendingCatalogMetaIds.addAll(mirrorIds)
                    updatePendingSyncCount()

                    if (canSyncWithFirestore() && isNetworkConnected()) {
                        DataSyncManager.setStatus(SyncStatus.SYNCING)
                        val pushRes = firestoreManager.pushProductsBatch(
                            products = report.repairedProducts,
                            catalogMirrorIds = mirrorIds
                        )
                        if (pushRes.isSuccess) {
                            database.productDao().insertProducts(
                                report.repairedProducts.map { it.copy(needsSync = false) }
                            )
                            markCatalogSynced(mirrorIds)
                            DataSyncManager.recordSuccess("Synced ${report.repairedProducts.size} repaired products")
                        }
                    }
                    updatePendingSyncCount()
                    Result.success(report)
                }
            } catch (e: Exception) {
                Log.e(TAG, "repairBlankAndZeroStockProducts failed: ${e.message}", e)
                Result.failure(e)
            }
        }

    /**
     * Automatically detects and repairs historical saved barcode variants / tiers whose
     * `costPrice` was left unscaled at the product's 1-unit base cost (e.g. a 0.5 liter pack
     * saved with 1-liter cost), then syncs repaired products to Firestore in batches.
     * Safe and idempotent.
     */
    suspend fun repairUnscaledVariantCosts(): Result<com.example.util.VariantCostRepairReport> =
        withContext(Dispatchers.IO) {
            try {
                wipeMutex.withLock {
                    val products = database.productDao().getAllProductsSync()
                    val report = com.example.util.VariantPackSizeHelper.repairUnscaledVariantCosts(
                        products = products,
                        markNeedsSync = true
                    )
                    if (!report.hasChanges) {
                        return@withLock Result.success(report)
                    }

                    database.productDao().insertProducts(report.repairedProducts)
                    val mirrorIds = report.repairedProducts
                        .filter { it.id.isNotBlank() && it.isOnlineVisible }
                        .map { it.id }
                        .toSet()
                    pendingCatalogMetaIds.addAll(mirrorIds)
                    updatePendingSyncCount()

                    if (canSyncWithFirestore() && isNetworkConnected()) {
                        val pushRes = firestoreManager.pushProductsBatch(
                            products = report.repairedProducts,
                            catalogMirrorIds = mirrorIds
                        )
                        if (pushRes.isSuccess) {
                            database.productDao().insertProducts(
                                report.repairedProducts.map { it.copy(needsSync = false) }
                            )
                            markCatalogSynced(mirrorIds)
                        }
                    }
                    updatePendingSyncCount()
                    Result.success(report)
                }
            } catch (e: Exception) {
                Log.e(TAG, "repairUnscaledVariantCosts failed: ${e.message}", e)
                Result.failure(e)
            }
        }

    /**
     * Automatically detects and repairs historical broken supplier purchase ledger records
     * (missing PURCHASE_CREDIT on paid bills, partial-payment under-credits, and duplicate
     * "Purchase Bill Payment (CASH)" entries), recalculates supplier balances, and syncs
     * all repairs to Firestore in batches. Safe and idempotent.
     */
    suspend fun repairSupplierPurchaseLedgers(): Result<com.example.util.SupplierPurchaseLedgerRepairPlan> =
        withContext(Dispatchers.IO) {
            try {
                wipeMutex.withLock {
                    val suppliers = database.supplierDao().getAllSuppliersSync()
                    val purchases = database.purchaseDao().getAllPurchasesSync()
                    val ledgerEntries = database.ledgerDao().getAllLedgerEntriesSync()

                    val plan = com.example.util.SupplierPurchaseLedgerRepairer.planRepair(
                        suppliers = suppliers,
                        purchases = purchases,
                        ledgerEntries = ledgerEntries
                    )

                    if (!plan.hasChanges) {
                        return@withLock Result.success(plan)
                    }

                    database.withTransaction {
                        if (plan.entriesToDelete.isNotEmpty()) {
                            database.ledgerDao().deleteLedgerEntriesByIds(plan.entriesToDelete.map { it.id })
                        }
                        if (plan.entriesToUpsert.isNotEmpty()) {
                            database.ledgerDao().insertLedgerEntries(plan.entriesToUpsert)
                        }
                        if (plan.updatedSuppliers.isNotEmpty()) {
                            database.supplierDao().insertSuppliers(plan.updatedSuppliers)
                        }
                    }

                    updatePendingSyncCount()

                    if (canSyncWithFirestore() && isNetworkConnected()) {
                        val syncRes = firestoreManager.commitSupplierLedgerRepairBatch(
                            entriesToUpsert = plan.entriesToUpsert,
                            entriesToDelete = plan.entriesToDelete,
                            updatedSuppliers = plan.updatedSuppliers
                        )
                        if (syncRes.isSuccess) {
                            database.withTransaction {
                                if (plan.entriesToUpsert.isNotEmpty()) {
                                    database.ledgerDao().insertLedgerEntries(
                                        plan.entriesToUpsert.map { it.copy(needsSync = false) }
                                    )
                                }
                                if (plan.updatedSuppliers.isNotEmpty()) {
                                    database.supplierDao().insertSuppliers(
                                        plan.updatedSuppliers.map { it.copy(needsSync = false) }
                                    )
                                }
                            }
                            updatePendingSyncCount()
                        }
                    }

                    Result.success(plan)
                }
            } catch (e: Exception) {
                Log.e(TAG, "repairSupplierPurchaseLedgers failed: ${e.message}", e)
                Result.failure(e)
            }
        }

    companion object {
        private const val TAG = "StoreRepository"
        private const val LIVE_HISTORY_WINDOW_MS = 30L * 24L * 60L * 60L * 1000L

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
