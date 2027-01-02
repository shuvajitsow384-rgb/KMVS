package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import androidx.room.withTransaction
import com.example.data.database.AppDatabase
import com.example.data.firestore.FirestoreManager
import com.example.data.model.CashBalancesEntity
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.CashRegisterClosing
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
import com.example.data.model.LoyaltyTransaction
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentClaim
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.RewardCoupon
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockOutEntry
import com.example.data.model.StockTransfer
import com.example.data.model.Supplier
import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncStatus
import com.example.util.PosCreditSaleLogic
import com.example.util.SaleCostCalculator
import com.example.util.Shop2PaymentKind
import com.example.util.Shop2PaymentMode
import com.example.util.Shop2ReceivePaymentOption
import com.example.util.Shop2ShortageResolution
import com.example.util.StockOutAccountingHelper
import com.example.util.StockOutPlan
import com.example.util.StockTransferEngine
import com.example.util.StockTransferItemLine
import com.example.util.StockTransferStatus
import kotlinx.coroutines.flow.combine
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import com.example.util.CloudServerDiagnostics
import com.example.util.FirestoreReadTelemetry
import com.example.util.ListenerRestartReason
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface HeldBillResumeResult {
    data class Claimed(val sale: Sale, val items: List<SaleItem>) : HeldBillResumeResult
    data object AlreadyResumed : HeldBillResumeResult
    data object AlreadyInProgress : HeldBillResumeResult
    data class Failed(val message: String) : HeldBillResumeResult
}

data class LowStockDismissSyncResult(
    val updatedCount: Int,
    val syncedToCloud: Boolean,
    val statusMessage: String? = null
)

class StoreRepository private constructor(
    private val context: Context,
    val database: AppDatabase,
    val firestoreManager: FirestoreManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncLock = Any()
    private val syncExecutionMutex = Mutex()
    private val cashPocketMutex = Mutex()
    private val shop2Mutex = Mutex()
    private val wipeMutex = Mutex()
    private val categoryMutex = Mutex()
    private val mediaCompactionMutex = Mutex()
    private val khataItemsBackfillMutex = Mutex()
    private val publicKhataMutexes = ConcurrentHashMap<String, Mutex>()
    private val inFlightAutoPublicKhataCustomers = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var lastServerCashBalances: CashBalancesEntity? = null
    private val _khataItemsBackfillProgress = MutableStateFlow(com.example.util.KhataItemsBackfillProgress())
    val khataItemsBackfillProgress: StateFlow<com.example.util.KhataItemsBackfillProgress> =
        _khataItemsBackfillProgress.asStateFlow()
    private var syncJob: Job? = null
    private var manualSyncJob: Job? = null
    private val listenerJobs = mutableListOf<Job>()
    @Volatile
    private var stoppedDueToQuotaError = false
    @Volatile
    private var stoppedDueToAuthChange = false
    @Volatile
    private var lastSyncedAuthUid: String? = null
    @Volatile
    private var hasStartedListenersInProcess = false
    @Volatile
    private var wasNetworkLost = false
    private var networkCallbackRegistered = false
    private val inFlightSaleIds = ConcurrentHashMap.newKeySet<String>()
    private val inFlightHeldResumeIds = ConcurrentHashMap.newKeySet<String>()
    private val lastCatalogStockSyncMs = ConcurrentHashMap<String, Long>()
    private val pendingCatalogMetaIds = ConcurrentHashMap.newKeySet<String>()
    private val recentProductRecoveryWriteMs = ConcurrentHashMap<String, Long>()
    private val recentBatchRecoveryWriteMs = ConcurrentHashMap<String, Long>()
    private val _dismissedProductRecovery = MutableStateFlow(
        com.example.ui.screens.StorePreferences.getDismissedProductRecoveryMap(context)
    )
    val dismissedProductRecovery: StateFlow<Map<String, String>> = _dismissedProductRecovery.asStateFlow()
    private val lastCreatedLedgerEntryIdByCustomer = ConcurrentHashMap<String, String>()

    fun getLastCreatedLedgerEntryId(customerId: String): String? =
        lastCreatedLedgerEntryIdByCustomer[customerId.trim()]
    private val deletedSaleIds: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply {
            addAll(com.example.ui.screens.StorePreferences.getDeletedSaleIds(context))
        }
    }
    private val pendingSaleDeleteIds: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply {
            addAll(com.example.ui.screens.StorePreferences.getPendingSaleDeleteIds(context))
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
    private val deletedHeldSaleIds: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply {
            addAll(com.example.ui.screens.StorePreferences.getDeletedHeldSaleIds(context))
        }
    }
    private val pendingHeldDeleteIds: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply {
            addAll(com.example.ui.screens.StorePreferences.getPendingHeldDeleteIds(context))
        }
    }

    private val listenerGuard = com.example.data.sync.SingletonListenerGuard()
    private val watermarkStore = com.example.data.sync.SyncWatermarkStore.getInstance(context)
    private val customerBalanceRepairMutex = Mutex()
    @Volatile
    private var lastCustomerBalanceRepairAtMs: Long = 0L
    private val CUSTOMER_BALANCE_REPAIR_COOLDOWN_MS = 5 * 60 * 1000L
    private val missingPurchasesFetchMutex = Mutex()
    @Volatile
    private var lastMissingPurchasesFetchAtMs: Long = 0L
    private val MISSING_PURCHASES_FETCH_COOLDOWN_MS = 2 * 60 * 1000L

    init {
        com.example.util.QuotaCircuitBreaker.init(context)
    }

    private fun currentSyncScopeKey(): Pair<String, String> {
        val uid = com.example.data.auth.AuthManager.getInstance(context).currentUser.value?.uid.orEmpty()
        val dbId = firestoreManager.getConnectedDatabaseId()
        return uid.ifBlank { "staff" } to dbId
    }

    private fun currentScopeIdentifier(): String {
        val (uid, dbId) = currentSyncScopeKey()
        return "${uid}_${dbId}"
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
    val cashRegisterClosings: Flow<List<CashRegisterClosing>> = database.cashRegisterClosingDao().getAllClosings()
    val cashDrawerMovements: Flow<List<CashDrawerMovement>> = database.cashDrawerMovementDao().getAllMovements()
    val cashLedgerEntries: Flow<List<CashLedgerEntry>> = database.cashLedgerDao().getAllEntries()
    val cashBalances: Flow<CashBalancesEntity?> = database.cashBalancesDao().observeMainBalances()
    val rewardCoupons: Flow<List<RewardCoupon>> = database.rewardCouponDao().getAllCoupons()
    val loyaltyTransactions: Flow<List<LoyaltyTransaction>> = database.loyaltyTransactionDao().getAllLoyaltyTransactions()
    val stockTransfers: Flow<List<StockTransfer>> = database.stockTransferDao().getAllTransfers()
    val shop2Payments: Flow<List<Shop2Payment>> = database.shop2PaymentDao().getAllPayments()
    val shop2Shortages: Flow<List<Shop2ShortageItem>> = database.shop2ShortageDao().getAllShortages()
    val shop2Charges: Flow<List<Shop2Charge>> = database.shop2ChargeDao().getAllCharges()
    val shop2AccountSummary: Flow<com.example.util.Shop2AccountSummary> = combine(
        stockTransfers,
        shop2Payments,
        shop2Shortages,
        shop2Charges
    ) { transfers, payments, shortages, charges ->
        StockTransferEngine.computeShop2AccountSummary(
            transfers = transfers,
            payments = payments,
            shortages = shortages,
            charges = charges
        )
    }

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

    data class DefaultDbMigrationProgress(
        val isMigrationPending: Boolean = false,
        val isMigrationCompleted: Boolean = false,
        val isUploading: Boolean = false,
        val isTabletDevice: Boolean = true,
        val isUserStarted: Boolean = false,
        val preflightTested: Boolean = false,
        val preflightPassed: Boolean = false,
        val isBillingRequired: Boolean = false,
        val isPreflightRunning: Boolean = false,
        val preflightMessage: String? = null,
        val localSnapshotRecords: Int = 0,
        val totalRecords: Int = 0,
        val remainingRecords: Int = 0,
        val uploadedRecords: Int = 0,
        val currentStageLabel: String = "",
        val isPausedForQuota: Boolean = false,
        val lastError: String? = null,
        val isCheckingTabletFlag: Boolean = false,
        val tabletFlagStatusMessage: String? = null
    ) {
        val fraction: Float
            get() = when {
                totalRecords > 0 -> (uploadedRecords.toFloat() / totalRecords.toFloat()).coerceIn(0f, 1f)
                isMigrationCompleted -> 1f
                else -> 0f
            }
    }

    private val _defaultDbMigrationProgress = MutableStateFlow(
        DefaultDbMigrationProgress(isTabletDevice = com.example.util.DeviceRoleHelper.isTabletDevice(context))
    )
    val defaultDbMigrationProgress: StateFlow<DefaultDbMigrationProgress> = _defaultDbMigrationProgress.asStateFlow()
    private val migrationPrepMutex = kotlinx.coroutines.sync.Mutex()

    private val _missingBillsReport = MutableStateFlow(
        com.example.data.sync.MissingSalesReconciler.MissingBillsReport()
    )
    val missingBillsReport: StateFlow<com.example.data.sync.MissingSalesReconciler.MissingBillsReport> =
        _missingBillsReport.asStateFlow()

    private val _khataSyncReport = MutableStateFlow(
        com.example.data.sync.KhataSyncReconciler.KhataSyncReport()
    )
    val khataSyncReport: StateFlow<com.example.data.sync.KhataSyncReconciler.KhataSyncReport> =
        _khataSyncReport.asStateFlow()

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
        FirestoreReadTelemetry.init(context)
        firestoreManager.setOnQuotaTrippedCallback {
            stoppedDueToQuotaError = true
            stopSync(keepQuotaErrorStatus = true)
        }
        registerNetworkReconnectObserver()
        scope.launch {
            com.example.data.store.StoreInfoManager.loadFromDataStore(context)
        }
        scope.launch(Dispatchers.IO) {
            compactOversizedLocalMediaInRoom()
            inspectDefaultDbMigrationState()
        }
        // Do NOT auto-seed sample products on startup so wiped or fresh stores remain at 0 items.
        // Do NOT start Firestore sync or snapshot listeners here.
        // MainActivity calls startAuthorizedSync() strictly after Firebase Auth sign-in AND staff authorization.
    }

    private fun registerNetworkReconnectObserver() {
        if (networkCallbackRegistered) return
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (!wasNetworkLost) return
                    wasNetworkLost = false
                    if (canSyncWithFirestore() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                        val hasActiveListenersOrJob = synchronized(syncLock) {
                            listenerJobs.any { it.isActive } || syncJob?.isActive == true
                        }
                        if (!hasActiveListenersOrJob) {
                            Log.i(TAG, "Network reconnected; restarting Firestore listeners.")
                            startAuthorizedSync(ListenerRestartReason.RECONNECT)
                        } else {
                            val currentStatus = DataSyncManager.syncStatus.value
                            if (currentStatus == SyncStatus.OFFLINE || currentStatus == SyncStatus.ERROR) {
                                triggerManualSync(restartReason = ListenerRestartReason.RECONNECT)
                            } else {
                                // Listeners stayed active across a brief offline window — flush queued mutations and refresh back-office deltas.
                                refreshHistoricalDeltasIfStale(minIntervalMs = 30_000L)
                            }
                        }
                    }
                }

                override fun onLost(network: Network) {
                    if (!isNetworkConnected()) {
                        wasNetworkLost = true
                    }
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            networkCallbackRegistered = true
        }.onFailure { err ->
            Log.w(TAG, "Could not register NetworkCallback for reconnect telemetry: ${err.message}")
        }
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
    fun startAuthorizedSync(reason: ListenerRestartReason? = null) {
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
            val currentUid = com.example.data.auth.AuthManager.getInstance(context).currentUser.value?.uid
            val scopeKey = currentScopeIdentifier()
            val uidChanged = lastSyncedAuthUid != null &&
                !currentUid.isNullOrBlank() &&
                lastSyncedAuthUid != currentUid
            if (uidChanged) {
                syncJob?.cancel()
                syncJob = null
                manualSyncJob?.cancel()
                manualSyncJob = null
                listenerJobs.forEach { it.cancel() }
                listenerJobs.clear()
                listenerGuard.resetScope()
                stoppedDueToAuthChange = true
            } else {
                val isActuallyRunning = syncJob?.isActive == true ||
                    manualSyncJob?.isActive == true ||
                    listenerJobs.any { it.isActive }
                when (listenerGuard.acquire(scopeKey, isActuallyRunning = isActuallyRunning)) {
                    is com.example.data.sync.SingletonListenerGuard.AcquireDecision.AlreadyActive -> return
                    is com.example.data.sync.SingletonListenerGuard.AcquireDecision.StartNew -> Unit
                }
            }
            if (uidChanged) {
                listenerGuard.acquire(scopeKey, isActuallyRunning = false, forceRestart = true)
            }

            val resolvedReason = when {
                uidChanged -> ListenerRestartReason.AUTH_CHANGE
                reason != null -> reason
                stoppedDueToQuotaError -> ListenerRestartReason.QUOTA_ERROR_RETRY
                stoppedDueToAuthChange -> ListenerRestartReason.AUTH_CHANGE
                hasStartedListenersInProcess -> ListenerRestartReason.RECONNECT
                else -> ListenerRestartReason.APP_START
            }
            lastSyncedAuthUid = currentUid
            stoppedDueToQuotaError = false
            stoppedDueToAuthChange = false

            syncJob = scope.launch {
                try {
                    compactOversizedLocalMediaInRoom()
                    delay(350)
                    syncExecutionMutex.withLock {
                        if (!canSyncWithFirestore()) {
                            Log.i(TAG, "Aborting deferred sync: auth session ended before sync started.")
                            listenerGuard.release(scopeKey)
                            DataSyncManager.setStatus(SyncStatus.OFFLINE)
                            return@withLock
                        }
                        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            stoppedDueToQuotaError = true
                            listenerGuard.release(scopeKey)
                            Log.w(TAG, "Aborting deferred sync: QuotaCircuitBreaker is paused.")
                            return@withLock
                        }
                        Log.i(TAG, "Starting authorized Firestore sync (reason=${resolvedReason.label})...")

                        if (!firestoreManager.isInitialized) {
                            listenerGuard.release(scopeKey)
                            DataSyncManager.setStatus(SyncStatus.OFFLINE)
                            DataSyncManager.recordError(
                                "Awaiting Firebase Configuration",
                                "google-services.json not active yet"
                            )
                            updatePendingSyncCount()
                            return@withLock
                        }

                        DataSyncManager.setStatus(SyncStatus.SYNCING)

                        // Step 0: Inspect migration state cleanly without marking or auto-uploading local records
                        inspectDefaultDbMigrationState()
                        if (com.example.util.DeviceRoleHelper.isTabletDevice(context)) {
                            publishDefaultDbMigrationCompletedIfTablet()
                        } else if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context) &&
                            isNetworkConnected()
                        ) {
                            checkTabletMigrationStatusFromCloud()
                        }

                        // Step 1: Never auto-upload during pending (default) migration unless tablet user explicitly pressed Start
                        val pushOk = if (isAutomaticBackgroundPushAllowed()) {
                            pushPendingLocalChanges()
                        } else {
                            Log.i(TAG, "Automatic upload skipped: awaiting manual tablet Start on (default) migration.")
                            true
                        }

                        // If quota circuit breaker tripped during push, do NOT attach listeners
                        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            stoppedDueToQuotaError = true
                            listenerGuard.release(scopeKey)
                            Log.w(TAG, "QuotaCircuitBreaker tripped during push; pausing listeners until reset.")
                            return@withLock
                        }

                        // Step 2: Start observing singleton incremental Firestore snapshots & merging into Room.
                        if (canSyncWithFirestore()) {
                            launchSnapshotListeners(resolvedReason)
                            if (!pushOk && DataSyncManager.lastError.value != null) {
                                DataSyncManager.setStatus(SyncStatus.ERROR)
                            }
                        } else {
                            listenerGuard.release(scopeKey)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "startAuthorizedSync failed: ${e.message}", e)
                    if (synchronized(syncLock) { listenerJobs.none { it.isActive } }) {
                        listenerGuard.release(scopeKey)
                    }
                    if (com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                        stoppedDueToQuotaError = true
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, e.message)
                    }
                    if (!com.example.util.FirestoreSyncErrorHelper.isCancellationError(e)) {
                        val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
                        DataSyncManager.recordError(
                            errorMsg = rawMsg,
                            details = e.stackTraceToString(),
                            error = e,
                            operation = "start_authorized_sync"
                        )
                    }
                }
            }
        }
    }

    /**
     * Stops all active Firestore sync jobs and detaches every snapshot listener cleanly on sign-out
     * or when the daily quota circuit breaker trips.
     */
    fun stopSync(
        keepQuotaErrorStatus: Boolean = false,
        stoppedForAuthChange: Boolean = false
    ) {
        if (keepQuotaErrorStatus) {
            stoppedDueToQuotaError = true
        }
        if (stoppedForAuthChange) {
            stoppedDueToAuthChange = true
        }
        synchronized(syncLock) {
            syncJob?.cancel()
            syncJob = null
            manualSyncJob?.cancel()
            manualSyncJob = null
            listenerJobs.forEach { it.cancel() }
            listenerJobs.clear()
            if (stoppedForAuthChange) {
                listenerGuard.resetScope()
            } else {
                listenerGuard.release()
            }
        }
        onlineOrderAlertTracker.resetSession()
        paymentClaimAlertTracker.resetSession()
        _pendingKhataRequests.value = emptyList()
        _rejectedOrRevokedKhataRequests.value = emptyList()
        _approvedCustomerAccounts.value = emptyList()
        firestoreManager.clearApprovedCustomerAccountLinks()
        if (stoppedForAuthChange) {
            lastServerCashBalances = null
            com.example.data.ai.AiServiceConfig.clearCloudSyncedKeyOnSignOut(context)
            com.example.data.ai.VoiceAliasStore.clearSessionOnSignOut(context)
        } else {
            com.example.data.ai.AiServiceConfig.setCloudListenerActive(false)
        }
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

    private fun launchSnapshotListeners(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START,
        forceRestart: Boolean = false
    ) {
        synchronized(syncLock) {
            if (!canSyncWithFirestore()) return
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return
            val scopeKey = currentScopeIdentifier()
            // Avoid restarting already-active singleton listeners for the same session unless forced
            if (!forceRestart && listenerJobs.any { it.isActive } && listenerGuard.activeScope() == scopeKey) {
                return
            }
            listenerJobs.forEach { it.cancel() }
            listenerJobs.clear()
            listenerGuard.acquire(scopeKey, isActuallyRunning = false, forceRestart = true)
            hasStartedListenersInProcess = true

            // Priority 1: Store Settings, Products, Batches, Customers, Suppliers, Expenses & Orders
            // Attached first so large historical sales/ledger collections never starve product sync.
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamStoreSettings(restartReason = restartReason).collect { profile ->
                        com.example.data.store.StoreInfoManager.updateFromFirestoreProfile(
                            context = context,
                            profile = profile
                        )
                        if (!profile.isFromCache && profile.defaultDbMigrationCompleted) {
                            onRemoteDefaultDbMigrationCompletedDetected()
                        } else if (!profile.isFromCache &&
                            !profile.defaultDbMigrationCompleted &&
                            com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
                            com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompleted(context) &&
                            !com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompletionPublished(context)
                        ) {
                            scope.launch { publishDefaultDbMigrationCompletedIfTablet() }
                        }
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

            // Priority 1b: Private store Gemini API key sync (private_ai_config/gemini).
            // Readable by all authorized staff; writable/deletable strictly by Admin & Owner.
            listenerJobs += scope.launch {
                try {
                    com.example.data.ai.GeminiKeyCloudSyncManager
                        .streamGeminiKeyConfig(context)
                        .collect { snapshot ->
                            val isAdminOrOwner = com.example.data.auth.AuthManager
                                .getInstance(context)
                                .isOwnerOrAdminDevice()
                            com.example.data.ai.GeminiKeyCloudSyncManager.applyRemoteSnapshot(
                                context = context,
                                snapshot = snapshot,
                                isAdminOrOwner = isAdminOrOwner
                            )
                        }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in private_ai_config/gemini listener: ${com.example.data.ai.AiServiceConfig.redactForLog(e.message)}")
                    }
                }
            }

            // Priority 1c: Learned shop pronunciation aliases (voice_aliases) synced live across staff devices.
            listenerJobs += scope.launch {
                try {
                    com.example.data.ai.VoiceAliasStore
                        .streamVoiceAliases(context)
                        .collect { remoteAliases ->
                            com.example.data.ai.VoiceAliasStore.applyRemoteAliases(
                                context = context,
                                remote = remoteAliases
                            )
                        }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in voice_aliases snapshot listener: ${e.message}")
                    }
                }
            }

            // Stream Products incrementally (initial server seed once per install, future-watermark self-healing, and lookback)
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.PRODUCTS
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val baseWatermarkMs = if (plan.requiresInitialSeed || skewedWatermark) {
                        val seed = firestoreManager.fetchProductsInitialSeed().getOrThrow()
                        mergeProductsIntoRoom(
                            remoteProducts = seed.active,
                            isFromCache = false,
                            softDeletedIds = seed.deletedIds,
                            allowPrune = skewedWatermark &&
                                !com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context),
                            allowOverwriteStaleGuarded = true
                        )
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val repairedWm = com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                            serverNowMs = serverNowAfterSeed,
                            observedUpdatedAtMs = seed.observedUpdatedAtMs
                        )
                        if (skewedWatermark) {
                            Log.w(
                                TAG,
                                "Detected future-skewed product watermark (${plan.storedWatermarkMs} > $serverNowAfterSeed); repaired to $repairedWm"
                            )
                            watermarkStore.repairWatermark(uid, dbId, col, repairedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, repairedWm)
                        }
                        repairedWm
                    } else {
                        plan.storedWatermarkMs
                    }

                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )
                    firestoreManager.streamProductsIncremental(
                        afterUpdatedAtMs = streamAfterMs,
                        restartReason = restartReason
                    ).collect { snapshot ->
                        val batch = snapshot.data
                        mergeProductsIntoRoom(
                            remoteProducts = batch.active,
                            isFromCache = snapshot.isFromCache,
                            softDeletedIds = batch.deletedIds,
                            allowPrune = false,
                            allowOverwriteStaleGuarded = !snapshot.isFromCache
                        )
                        if (!snapshot.isFromCache && batch.observedUpdatedAtMs.isNotEmpty()) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = batch.observedUpdatedAtMs,
                                serverNowMs = serverNow
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in products incremental snapshot collection", e)
                        DataSyncManager.recordError(
                            errorMsg = e.message ?: "Products sync error",
                            details = e.stackTraceToString(),
                            error = e,
                            collectionName = "products",
                            operation = "snapshot_listener"
                        )
                    }
                }
            }

            // Stream Batches incrementally (initial server seed once per install, then updatedAt > watermark)
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.PRODUCT_BATCHES
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val baseWatermarkMs = if (plan.requiresInitialSeed || skewedWatermark) {
                        val seedStartMs = System.currentTimeMillis()
                        val seed = firestoreManager.fetchBatchesInitialSeed().getOrThrow()
                        mergeBatchesIntoRoom(
                            remoteBatches = seed.active,
                            isFromCache = false,
                            allowPrune = false,
                            allowOverwriteStaleGuarded = true
                        )
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val repairedWm = if (skewedWatermark) {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNowAfterSeed,
                                observedUpdatedAtMs = seed.observedUpdatedAtMs
                            )
                        } else {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                                seedStartedAtMs = seedStartMs,
                                observedUpdatedAtMs = seed.observedUpdatedAtMs
                            )
                        }
                        if (skewedWatermark) {
                            watermarkStore.repairWatermark(uid, dbId, col, repairedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, repairedWm)
                        }
                        repairedWm
                    } else {
                        plan.storedWatermarkMs
                    }
                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )
                    firestoreManager.streamBatchesIncremental(
                        afterUpdatedAtMs = streamAfterMs,
                        restartReason = restartReason
                    ).collect { snapshot ->
                        val batch = snapshot.data
                        mergeBatchesIntoRoom(
                            remoteBatches = batch.active,
                            isFromCache = snapshot.isFromCache,
                            allowPrune = false,
                            allowOverwriteStaleGuarded = !snapshot.isFromCache
                        )
                        if (!snapshot.isFromCache && batch.observedUpdatedAtMs.isNotEmpty()) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = batch.observedUpdatedAtMs,
                                serverNowMs = serverNow
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in batches incremental snapshot collection", e)
                    }
                }
            }

            // Stream Customers incrementally (initial server seed once per install, clock-calibrated skew repair & lookback)
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.CUSTOMERS
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val baseWatermarkMs = if (plan.requiresInitialSeed || skewedWatermark) {
                        val seedStartMs = System.currentTimeMillis()
                        val seed = firestoreManager.fetchCustomersInitialSeed().getOrThrow()
                        mergeCustomersIntoRoom(
                            remoteCustomers = seed.active,
                            isFromCache = false,
                            softDeletedIds = seed.deletedIds,
                            allowPrune = false
                        )
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val seedObserved = seed.observedUpdatedAtMs.ifEmpty {
                            listOfNotNull(seed.maxUpdatedAtMs.takeIf { it > 0L })
                        }
                        val seedWm = if (skewedWatermark) {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNowAfterSeed,
                                observedUpdatedAtMs = seedObserved
                            )
                        } else {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                                seedStartedAtMs = seedStartMs,
                                observedUpdatedAtMs = seedObserved
                            )
                        }
                        if (skewedWatermark) {
                            watermarkStore.repairWatermark(uid, dbId, col, seedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, seedWm)
                        }
                        seedWm
                    } else {
                        plan.storedWatermarkMs
                    }
                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )

                    firestoreManager.streamCustomersIncremental(
                        afterUpdatedAtMs = streamAfterMs,
                        restartReason = restartReason
                    ).collect { snapshot ->
                        val batch = snapshot.data
                        mergeCustomersIntoRoom(
                            remoteCustomers = batch.active,
                            isFromCache = snapshot.isFromCache,
                            softDeletedIds = batch.deletedIds,
                            allowPrune = false
                        )
                        if (!snapshot.isFromCache && batch.maxUpdatedAtMs > 0L) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val observed = batch.observedUpdatedAtMs.ifEmpty {
                                listOf(batch.maxUpdatedAtMs)
                            }
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = observed,
                                serverNowMs = serverNow
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in customers incremental snapshot collection", e)
                        DataSyncManager.recordError(
                            errorMsg = e.message ?: "Customers sync error",
                            details = e.stackTraceToString(),
                            error = e,
                            collectionName = "customers",
                            operation = "snapshot_listener"
                        )
                    }
                }
            }

            // Stream Suppliers incrementally (initial server seed once per install, then updatedAt > watermark)
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SUPPLIERS
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val baseWatermarkMs = if (plan.requiresInitialSeed || skewedWatermark) {
                        val seedStartMs = System.currentTimeMillis()
                        val seed = firestoreManager.fetchSuppliersInitialSeed().getOrThrow()
                        val activeSupIds = activePostSnapshotSupplierIdsLocal()
                        mergeSuppliersIntoRoom(
                            remoteSuppliers = seed.active,
                            isFromCache = false,
                            allowPrune = false,
                            allowOverwriteStaleGuarded = true,
                            activePhoneSupplierIds = activeSupIds
                        )
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val repairedWm = if (skewedWatermark) {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNowAfterSeed,
                                observedUpdatedAtMs = seed.observedUpdatedAtMs
                            )
                        } else {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                                seedStartedAtMs = seedStartMs,
                                observedUpdatedAtMs = seed.observedUpdatedAtMs
                            )
                        }
                        if (skewedWatermark) {
                            watermarkStore.repairWatermark(uid, dbId, col, repairedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, repairedWm)
                        }
                        repairedWm
                    } else {
                        plan.storedWatermarkMs
                    }
                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )
                    firestoreManager.streamSuppliersIncremental(
                        afterUpdatedAtMs = streamAfterMs,
                        restartReason = restartReason
                    ).collect { snapshot ->
                        val batch = snapshot.data
                        val activeSupIds = activePostSnapshotSupplierIdsLocal()
                        mergeSuppliersIntoRoom(
                            remoteSuppliers = batch.active,
                            isFromCache = snapshot.isFromCache,
                            allowPrune = false,
                            allowOverwriteStaleGuarded = !snapshot.isFromCache,
                            activePhoneSupplierIds = activeSupIds
                        )
                        if (!snapshot.isFromCache && batch.observedUpdatedAtMs.isNotEmpty()) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = batch.observedUpdatedAtMs,
                                serverNowMs = serverNow
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in suppliers incremental snapshot collection", e)
                    }
                }
            }

            // Stream Incoming Online Orders
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamOrders(restartReason = restartReason).collect { snapshot ->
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

            // Priority 2: Historical & transactional collections (brief stagger after core catalog)
            listenerJobs += scope.launch {
                delay(150)
                if (!canSyncWithFirestore()) return@launch
                val (uid, dbId) = currentSyncScopeKey()
                val anchoredWindowStartMs = watermarkStore.getOrAnchorRecentWindowStartMs(uid, dbId)
                launchSecondarySnapshotListeners(
                    restartReason = restartReason,
                    recentWindowStartMs = anchoredWindowStartMs
                )
            }
        }
    }

    private fun launchSecondarySnapshotListeners(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START,
        recentWindowStartMs: Long = com.example.data.sync.IncrementalSyncWatermarkLogic.computeDayAlignedWindowStartMs()
    ) {
        synchronized(syncLock) {
            if (!canSyncWithFirestore()) return
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return

            // Historical back-office & HR collections run as one-shot timestamp-delta fetches instead of
            // permanent snapshot listeners so startup listener count stays lean (~18 essential live listeners).
            listenerJobs += scope.launch {
                syncHistoricalCollectionsDeltaOnce()
            }

            // Stream Sales incrementally: first install pulls last 30 days once, then updatedAt > watermark.
            // Sales older than 30 days are fetched strictly on demand in Sales History (or full Pull from Cloud).
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SALES
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val (initialSeedSinceMs, baseWatermarkMs) = if (plan.requiresInitialSeed || skewedWatermark) {
                        val sinceMs = plan.initialSeedSinceMs ?: recentWindowStartMs
                        val seedStartMs = System.currentTimeMillis()
                        val seed = firestoreManager.fetchSalesWithItemsInitialSeed(sinceMs).getOrThrow()
                        mergeSalesIntoRoom(
                            remoteSales = seed.activeSales,
                            isFromCache = false,
                            windowStartMs = sinceMs,
                            allowPrune = false,
                            removedSaleIds = seed.removedSaleIds,
                            softDeletedSaleIds = seed.softDeletedSaleIds
                        )
                        if (seed.embeddedItems.isNotEmpty()) {
                            mergeEmbeddedSaleItemsIntoRoom(seed.embeddedItems)
                        }
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val seedObserved = seed.observedUpdatedAtMs.ifEmpty {
                            listOfNotNull(seed.maxUpdatedAtMs.takeIf { it > 0L })
                        }
                        val seedWm = if (skewedWatermark) {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNowAfterSeed,
                                observedUpdatedAtMs = seedObserved
                            )
                        } else {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                                seedStartedAtMs = seedStartMs,
                                observedUpdatedAtMs = seedObserved
                            )
                        }
                        if (skewedWatermark) {
                            watermarkStore.repairWatermark(uid, dbId, col, seedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, seedWm)
                        }
                        sinceMs to seedWm
                    } else {
                        recentWindowStartMs to plan.storedWatermarkMs
                    }
                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )

                    firestoreManager.streamSalesWithItemsIncremental(
                        afterUpdatedAtMs = streamAfterMs,
                        restartReason = restartReason
                    ).collect { snapshot ->
                        val streamData = snapshot.data
                        mergeSalesIntoRoom(
                            remoteSales = streamData.activeSales,
                            isFromCache = snapshot.isFromCache,
                            windowStartMs = initialSeedSinceMs,
                            allowPrune = false,
                            removedSaleIds = streamData.removedSaleIds,
                            softDeletedSaleIds = streamData.softDeletedSaleIds
                        )
                        if (streamData.embeddedItems.isNotEmpty()) {
                            mergeEmbeddedSaleItemsIntoRoom(streamData.embeddedItems)
                        }
                        if (!snapshot.isFromCache && streamData.maxUpdatedAtMs > 0L) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val observed = streamData.observedUpdatedAtMs.ifEmpty {
                                listOf(streamData.maxUpdatedAtMs)
                            }
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = observed,
                                serverNowMs = serverNow
                            )
                        }
                        // Lazy on-demand fetch ONLY for legacy cloud sales inside incremental batch that lacked embedded items
                        if (!snapshot.isFromCache && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            val localDeletedIds = database.saleDao().getDeletedSaleIdsSync().toSet()
                            val embeddedSaleIds = streamData.embeddedItems.map { it.saleId }.toSet()
                            val missingLegacySaleIds = streamData.activeSales
                                .filter { !it.isDeleted }
                                .map { it.id }
                                .filter {
                                    it !in embeddedSaleIds &&
                                        it !in deletedSaleIds &&
                                        it !in localDeletedIds &&
                                        it !in streamData.removedSaleIds &&
                                        it !in streamData.softDeletedSaleIds
                                }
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
                        Log.e(TAG, "Error in sales incremental snapshot collection", e)
                    }
                }
            }

            // Stream Held Bills live across devices (MetadataChanges.EXCLUDE)
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamHeldBillsWithItems(
                        restartReason = restartReason
                    ).collect { snapshot ->
                        mergeHeldBillsIntoRoom(
                            remoteHeldBills = snapshot.data,
                            isFromCache = snapshot.isFromCache,
                            allowPrune = true
                        )
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in held_bills snapshot collection: ${e.message}")
                    }
                }
            }

            // Stream Ledger Entries, Payment Claims, Khata Requests & Customer Accounts live
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.LEDGER_ENTRIES
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val baseWatermarkMs = if (plan.requiresInitialSeed || skewedWatermark) {
                        val seedStartMs = System.currentTimeMillis()
                        val seed = firestoreManager.fetchLedgerEntriesInitialSeed().getOrThrow()
                        mergeLedgerEntriesIntoRoom(
                            remoteLedgers = seed.active,
                            isFromCache = false,
                            softDeletedIds = seed.deletedIds,
                            allowPrune = false
                        )
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val seedObserved = seed.observedUpdatedAtMs.ifEmpty {
                            listOfNotNull(seed.maxUpdatedAtMs.takeIf { it > 0L })
                        }
                        val seedWm = if (skewedWatermark) {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNowAfterSeed,
                                observedUpdatedAtMs = seedObserved
                            )
                        } else {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                                seedStartedAtMs = seedStartMs,
                                observedUpdatedAtMs = seedObserved
                            )
                        }
                        if (skewedWatermark) {
                            watermarkStore.repairWatermark(uid, dbId, col, seedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, seedWm)
                        }
                        scope.launch(Dispatchers.IO) {
                            reconcileAndRepairCustomerBalancesIfSafe()
                        }
                        seedWm
                    } else {
                        plan.storedWatermarkMs
                    }
                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )

                    firestoreManager.streamLedgerEntriesIncremental(
                        afterUpdatedAtMs = streamAfterMs,
                        restartReason = restartReason
                    ).collect { snapshot ->
                        val batch = snapshot.data
                        mergeLedgerEntriesIntoRoom(
                            remoteLedgers = batch.active,
                            isFromCache = snapshot.isFromCache,
                            softDeletedIds = batch.deletedIds,
                            allowPrune = false
                        )
                        if (!snapshot.isFromCache && batch.maxUpdatedAtMs > 0L) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val observed = batch.observedUpdatedAtMs.ifEmpty {
                                listOf(batch.maxUpdatedAtMs)
                            }
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = observed,
                                serverNowMs = serverNow
                            )
                        }
                        if (!snapshot.isFromCache && (batch.active.isNotEmpty() || batch.deletedIds.isNotEmpty())) {
                            scope.launch(Dispatchers.IO) {
                                reconcileAndRepairCustomerBalancesIfSafe()
                            }
                            if (batch.active.any { it.partyType.equals("SUPPLIER", ignoreCase = true) }) {
                                scope.launch(Dispatchers.IO) {
                                    fetchMissingPurchasesForSupplierLedgersIfSafe()
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in ledger incremental snapshot collection", e)
                    }
                }
            }
            // Stream Purchases (with embedded items) live across phone & tablet using incremental watermark
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.PURCHASES
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val baseWatermarkMs = if (plan.requiresInitialSeed || skewedWatermark) {
                        val seedStartMs = System.currentTimeMillis()
                        val seed = firestoreManager.fetchPurchasesWithItemsDelta(null).getOrThrow()
                        mergePurchasesIntoRoom(
                            remotePurchases = seed.activePurchases,
                            embeddedItems = seed.embeddedItems,
                            isFromCache = false,
                            allowPrune = false
                        )
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val seedObserved = seed.observedUpdatedAtMs.ifEmpty {
                            listOfNotNull(seed.maxUpdatedAtMs.takeIf { it > 0L })
                        }
                        val seedWm = if (skewedWatermark) {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNowAfterSeed,
                                observedUpdatedAtMs = seedObserved
                            )
                        } else {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                                seedStartedAtMs = seedStartMs,
                                observedUpdatedAtMs = seedObserved
                            )
                        }
                        if (skewedWatermark) {
                            watermarkStore.repairWatermark(uid, dbId, col, seedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, seedWm)
                        }
                        seedWm
                    } else {
                        plan.storedWatermarkMs
                    }
                    scope.launch(Dispatchers.IO) {
                        fetchMissingPurchasesForSupplierLedgersIfSafe()
                    }
                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )
                    firestoreManager.streamPurchasesWithItemsIncremental(
                        afterUpdatedAtMs = streamAfterMs,
                        restartReason = restartReason
                    ).collect { snapshot ->
                        val batch = snapshot.data
                        mergePurchasesIntoRoom(
                            remotePurchases = batch.activePurchases,
                            embeddedItems = batch.embeddedItems,
                            isFromCache = snapshot.isFromCache,
                            allowPrune = false
                        )
                        if (!snapshot.isFromCache && batch.maxUpdatedAtMs > 0L) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val observed = batch.observedUpdatedAtMs.ifEmpty {
                                listOf(batch.maxUpdatedAtMs)
                            }
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = observed,
                                serverNowMs = serverNow
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in purchases incremental snapshot collection", e)
                    }
                }
            }
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamPaymentClaims(restartReason = restartReason).collect { snapshot ->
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
                    firestoreManager.streamKhataRequests(restartReason = restartReason).collect { snapshot ->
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
                    firestoreManager.streamApprovedCustomerAccounts(restartReason = restartReason).collect { snapshot ->
                        _approvedCustomerAccounts.value = snapshot.data
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.e(TAG, "Error in approved customer accounts snapshot collection", e)
                    }
                }
            }

            // Stream Daily Cash Register (Galla) Closings incrementally
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.CASH_REGISTER_CLOSINGS
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val baseWatermarkMs = if (plan.requiresInitialSeed || skewedWatermark) {
                        val seedStartMs = System.currentTimeMillis()
                        val seed = firestoreManager.fetchCashRegisterClosingsInitialSeed().getOrThrow()
                        mergeCashRegisterClosingsIntoRoom(seed.active, isFromCache = false, softDeletedIds = seed.deletedIds)
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val seedObserved = seed.observedUpdatedAtMs.ifEmpty {
                            listOfNotNull(seed.maxUpdatedAtMs.takeIf { it > 0L })
                        }
                        val seedWm = if (skewedWatermark) {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNowAfterSeed,
                                observedUpdatedAtMs = seedObserved
                            )
                        } else {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                                seedStartedAtMs = seedStartMs,
                                observedUpdatedAtMs = seedObserved
                            )
                        }
                        if (skewedWatermark) {
                            watermarkStore.repairWatermark(uid, dbId, col, seedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, seedWm)
                        }
                        seedWm
                    } else {
                        plan.storedWatermarkMs
                    }
                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )
                    firestoreManager.streamCashRegisterClosingsIncremental(streamAfterMs, restartReason).collect { snapshot ->
                        val batch = snapshot.data
                        mergeCashRegisterClosingsIntoRoom(batch.active, snapshot.isFromCache, batch.deletedIds)
                        if (!snapshot.isFromCache && batch.maxUpdatedAtMs > 0L) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val observed = batch.observedUpdatedAtMs.ifEmpty {
                                listOf(batch.maxUpdatedAtMs)
                            }
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = observed,
                                serverNowMs = serverNow
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in cash_register_closings sync: ${e.message}")
                    }
                }
            }

            // Stream Cash Drawer Movements incrementally
            listenerJobs += scope.launch {
                try {
                    val (uid, dbId) = currentSyncScopeKey()
                    val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.CASH_DRAWER_MOVEMENTS
                    val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()
                    val plan = watermarkStore.getPlan(uid, dbId, col)
                    val skewedWatermark = !plan.requiresInitialSeed &&
                        com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                            storedWatermarkMs = plan.storedWatermarkMs,
                            serverNowMs = calibratedNowMs
                        )
                    val baseWatermarkMs = if (plan.requiresInitialSeed || skewedWatermark) {
                        val seedStartMs = System.currentTimeMillis()
                        val seed = firestoreManager.fetchCashDrawerMovementsInitialSeed().getOrThrow()
                        mergeCashDrawerMovementsIntoRoom(seed.active, isFromCache = false, softDeletedIds = seed.deletedIds)
                        val serverNowAfterSeed = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                        val seedObserved = seed.observedUpdatedAtMs.ifEmpty {
                            listOfNotNull(seed.maxUpdatedAtMs.takeIf { it > 0L })
                        }
                        val seedWm = if (skewedWatermark) {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNowAfterSeed,
                                observedUpdatedAtMs = seedObserved
                            )
                        } else {
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                                seedStartedAtMs = seedStartMs,
                                observedUpdatedAtMs = seedObserved
                            )
                        }
                        if (skewedWatermark) {
                            watermarkStore.repairWatermark(uid, dbId, col, seedWm)
                        } else {
                            watermarkStore.markInitialSeedCompleted(uid, dbId, col, seedWm)
                        }
                        seedWm
                    } else {
                        plan.storedWatermarkMs
                    }
                    val streamAfterMs = com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                        storedWatermarkMs = baseWatermarkMs,
                        serverNowMs = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    )
                    firestoreManager.streamCashDrawerMovementsIncremental(streamAfterMs, restartReason).collect { snapshot ->
                        val batch = snapshot.data
                        mergeCashDrawerMovementsIntoRoom(batch.active, snapshot.isFromCache, batch.deletedIds)
                        if (!snapshot.isFromCache && batch.maxUpdatedAtMs > 0L) {
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val observed = batch.observedUpdatedAtMs.ifEmpty {
                                listOf(batch.maxUpdatedAtMs)
                            }
                            watermarkStore.advanceWatermark(
                                uid = uid,
                                databaseId = dbId,
                                collection = col,
                                observedUpdatedAtMs = observed,
                                serverNowMs = serverNow
                            )
                        }
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in cash_drawer_movements sync: ${e.message}")
                    }
                }
            }

            // Stream single cash_balances/main doc (MetadataChanges.EXCLUDE)
            listenerJobs += scope.launch {
                try {
                    firestoreManager.streamMainCashBalances(restartReason = restartReason).collect { snapshot ->
                        mergeCashBalancesIntoRoom(snapshot.data, snapshot.isFromCache)
                    }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in cash_balances sync: ${e.message}")
                    }
                }
            }

            // Stream cash_ledger scoped strictly to the active shift (Spark quota-safe; auto-switches when shift closes)
            @Suppress("OPT_IN_USAGE")
            listenerJobs += scope.launch {
                try {
                    database.cashRegisterClosingDao()
                        .getAllClosings()
                        .map { com.example.util.GallaRegisterCalculator.resolveActiveShiftId(it) }
                        .distinctUntilChanged()
                        .flatMapLatest { activeShiftId ->
                            firestoreManager.streamCashLedgerForShift(
                                shiftId = activeShiftId,
                                restartReason = restartReason
                            )
                        }
                        .collect { snapshot ->
                            mergeCashLedgerIntoRoom(snapshot.data, snapshot.isFromCache)
                        }
                } catch (e: Exception) {
                    if (e !is kotlinx.coroutines.CancellationException) {
                        Log.w(TAG, "Error in shift-scoped cash_ledger sync: ${e.message}")
                    }
                }
            }

        }
    }

    private val historicalDeltaSyncMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile
    private var lastHistoricalDeltaRefreshAtMs: Long = 0L

    /**
     * Lightweight cooldown-gated foreground/reconnect catch-up for pending local uploads
     * and delta-only back-office collections (expenses, purchases, returns, stock-out, etc.).
     */
    fun refreshHistoricalDeltasIfStale(minIntervalMs: Long = 2 * 60_000L) {
        if (!canSyncWithFirestore() || com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return
        if (!isNetworkConnected()) return
        val status = DataSyncManager.syncStatus.value
        val hasActiveListeners = synchronized(syncLock) { listenerJobs.any { it.isActive } }
        if (status == SyncStatus.OFFLINE || !hasActiveListeners) {
            Log.i(TAG, "Foreground catch-up: reconnecting from Local/Offline to Live sync.")
            startAuthorizedSync(ListenerRestartReason.RECONNECT)
            return
        }
        scope.launch(Dispatchers.IO) {
            if (isAutomaticBackgroundPushAllowed() && countPendingLocalChanges() > 0) {
                Log.i(TAG, "Foreground/reconnect catch-up: pushing pending local changes.")
                pushPendingLocalChanges()
            }
            val now = System.currentTimeMillis()
            if (now - lastHistoricalDeltaRefreshAtMs >= minIntervalMs) {
                syncHistoricalCollectionsDeltaOnce()
            }
        }
    }

    private suspend fun <T> syncDeltaDocCollection(
        uid: String,
        dbId: String,
        collection: com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection,
        calibratedNowMs: Long,
        fetchDelta: suspend (afterUpdatedAtMs: Long?) -> Result<com.example.data.firestore.IncrementalDocBatch<T>>,
        mergeBatch: suspend (batch: com.example.data.firestore.IncrementalDocBatch<T>) -> Unit
    ) {
        if (!canSyncWithFirestore() || com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return
        val plan = watermarkStore.getPlan(uid, dbId, collection)
        val skewed = !plan.requiresInitialSeed &&
            com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                storedWatermarkMs = plan.storedWatermarkMs,
                serverNowMs = calibratedNowMs
            )
        val afterMs = if (plan.requiresInitialSeed || skewed) {
            null
        } else {
            com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
                storedWatermarkMs = plan.storedWatermarkMs,
                serverNowMs = calibratedNowMs
            )
        }
        val seedStartMs = System.currentTimeMillis()
        val res = fetchDelta(afterMs)
        val batch = res.getOrElse { err ->
            Log.w(TAG, "Delta sync failed for ${collection.firestoreName}: ${err.message}")
            return
        }
        mergeBatch(batch)
        val serverNowAfter = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
        val observed = when {
            batch.observedUpdatedAtMs.isNotEmpty() -> batch.observedUpdatedAtMs
            batch.maxUpdatedAtMs > 0L -> listOf(batch.maxUpdatedAtMs)
            else -> emptyList()
        }
        when {
            skewed -> {
                val repaired = com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                    serverNowMs = serverNowAfter,
                    observedUpdatedAtMs = observed
                )
                watermarkStore.repairWatermark(uid, dbId, collection, repaired)
            }
            plan.requiresInitialSeed -> {
                val seedWm = com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(
                    seedStartedAtMs = seedStartMs,
                    observedUpdatedAtMs = observed
                )
                watermarkStore.markInitialSeedCompleted(uid, dbId, collection, seedWm)
            }
            observed.isNotEmpty() -> {
                watermarkStore.advanceWatermark(
                    uid = uid,
                    databaseId = dbId,
                    collection = collection,
                    observedUpdatedAtMs = observed,
                    serverNowMs = serverNowAfter
                )
            }
        }
    }

    private suspend fun syncHistoricalCollectionsDeltaOnce() = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore() || com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return@withContext
        historicalDeltaSyncMutex.withLock {
            if (!canSyncWithFirestore() || com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return@withLock
            lastHistoricalDeltaRefreshAtMs = System.currentTimeMillis()
            val (uid, dbId) = currentSyncScopeKey()
            val calibratedNowMs = firestoreManager.ensureServerClockCalibrated()

            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.EXPENSES,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchExpensesDelta(it) },
                mergeBatch = { batch -> mergeExpensesIntoRoom(batch.active, isFromCache = false, allowPrune = false) }
            )

            // Purchases + embedded items delta sync
            if (canSyncWithFirestore() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.PURCHASES
                val plan = watermarkStore.getPlan(uid, dbId, col)
                val skewed = !plan.requiresInitialSeed &&
                    com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(plan.storedWatermarkMs, calibratedNowMs)
                val afterMs = if (plan.requiresInitialSeed || skewed) null else {
                    com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(plan.storedWatermarkMs, calibratedNowMs)
                }
                val seedStartMs = System.currentTimeMillis()
                firestoreManager.fetchPurchasesWithItemsDelta(afterMs).onSuccess { batch ->
                    mergePurchasesIntoRoom(
                        remotePurchases = batch.activePurchases,
                        embeddedItems = batch.embeddedItems,
                        isFromCache = false,
                        allowPrune = false
                    )
                    val serverNowAfter = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    val observed = batch.observedUpdatedAtMs.ifEmpty {
                        if (batch.maxUpdatedAtMs > 0L) listOf(batch.maxUpdatedAtMs) else emptyList()
                    }
                    when {
                        skewed -> watermarkStore.repairWatermark(
                            uid, dbId, col,
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(serverNowAfter, observed)
                        )
                        plan.requiresInitialSeed -> watermarkStore.markInitialSeedCompleted(
                            uid, dbId, col,
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(seedStartMs, observed)
                        )
                        observed.isNotEmpty() -> watermarkStore.advanceWatermark(uid, dbId, col, observed, serverNowAfter)
                    }
                }.onFailure { err ->
                    Log.w(TAG, "Delta sync failed for purchases: ${err.message}")
                }
            }

            // Sale returns + embedded/legacy items delta sync
            if (canSyncWithFirestore() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SALE_RETURNS
                val plan = watermarkStore.getPlan(uid, dbId, col)
                val skewed = !plan.requiresInitialSeed &&
                    com.example.data.sync.IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(plan.storedWatermarkMs, calibratedNowMs)
                val afterMs = if (plan.requiresInitialSeed || skewed) null else {
                    com.example.data.sync.IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(plan.storedWatermarkMs, calibratedNowMs)
                }
                val seedStartMs = System.currentTimeMillis()
                firestoreManager.fetchSaleReturnsWithItemsDelta(afterMs).onSuccess { batch ->
                    mergeSaleReturnsIntoRoom(
                        remoteReturns = batch.activeReturns,
                        isFromCache = false,
                        allowPrune = false
                    )
                    if (batch.embeddedItems.isNotEmpty()) {
                        mergeEmbeddedReturnItemsIntoRoom(batch.embeddedItems)
                    }
                    if (!com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                        val embeddedReturnIds = batch.embeddedItems.map { it.returnId }.toSet()
                        val missingLegacyReturnIds = batch.activeReturns
                            .map { it.id }
                            .filter { it !in embeddedReturnIds && it !in deletedReturnIds }
                            .filter { database.returnItemDao().getItemsForReturnSync(it).isEmpty() }
                        if (missingLegacyReturnIds.isNotEmpty()) {
                            firestoreManager.fetchReturnItemsForReturnIds(missingLegacyReturnIds)
                                .onSuccess { legacyItems ->
                                    if (legacyItems.isNotEmpty()) mergeEmbeddedReturnItemsIntoRoom(legacyItems)
                                }
                        }
                    }
                    val serverNowAfter = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                    val observed = batch.observedUpdatedAtMs.ifEmpty {
                        if (batch.maxUpdatedAtMs > 0L) listOf(batch.maxUpdatedAtMs) else emptyList()
                    }
                    when {
                        skewed -> watermarkStore.repairWatermark(
                            uid, dbId, col,
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(serverNowAfter, observed)
                        )
                        plan.requiresInitialSeed -> watermarkStore.markInitialSeedCompleted(
                            uid, dbId, col,
                            com.example.data.sync.IncrementalSyncWatermarkLogic.computeSeedWatermark(seedStartMs, observed)
                        )
                        observed.isNotEmpty() -> watermarkStore.advanceWatermark(uid, dbId, col, observed, serverNowAfter)
                    }
                }.onFailure { err ->
                    Log.w(TAG, "Delta sync failed for sales_returns: ${err.message}")
                }
            }

            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.STOCK_OUT_ENTRIES,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchStockOutsDelta(it) },
                mergeBatch = { batch -> mergeStockOutsIntoRoom(batch.active, isFromCache = false, allowPrune = false) }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.REWARD_COUPONS,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchRewardCouponsDelta(it) },
                mergeBatch = { batch -> mergeRewardCouponsIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds) }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.LOYALTY_TRANSACTIONS,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchLoyaltyTransactionsDelta(it) },
                mergeBatch = { batch -> mergeLoyaltyTransactionsIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds) }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.STOCK_TRANSFERS,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchStockTransfersDelta(it) },
                mergeBatch = { batch -> mergeStockTransfersIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds) }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SHOP2_PAYMENTS,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchShop2PaymentsDelta(it) },
                mergeBatch = { batch -> mergeShop2PaymentsIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds) }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SHOP2_SHORTAGES,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchShop2ShortagesDelta(it) },
                mergeBatch = { batch -> mergeShop2ShortagesIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds) }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SHOP2_CHARGES,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchShop2ChargesDelta(it) },
                mergeBatch = { batch -> mergeShop2ChargesIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds) }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEES,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchEmployeesDelta(it) },
                mergeBatch = { batch ->
                    val pendingIds = database.employeeDao().getEmployeesNeedingSync().map { e -> e.id }.toSet()
                    val toInsert = batch.active.filter { e -> e.id !in pendingIds }.map { e -> e.copy(needsSync = false) }
                    if (toInsert.isNotEmpty()) {
                        database.employeeDao().insertEmployees(toInsert)
                        updatePendingSyncCount()
                    }
                }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEE_ATTENDANCE,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchAttendanceDelta(it) },
                mergeBatch = { batch ->
                    val pendingIds = database.employeeAttendanceDao().getAttendanceNeedingSync().map { a -> a.id }.toSet()
                    val toInsert = batch.active.filter { a -> a.id !in pendingIds }.map { a -> a.copy(needsSync = false) }
                    if (toInsert.isNotEmpty()) {
                        database.employeeAttendanceDao().insertAttendances(toInsert)
                        updatePendingSyncCount()
                    }
                }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEE_SALARY_DUES,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchSalaryDuesDelta(it) },
                mergeBatch = { batch ->
                    val pendingIds = database.employeeSalaryDao().getSalaryDuesNeedingSync().map { d -> d.id }.toSet()
                    val toInsert = batch.active.filter { d -> d.id !in pendingIds }.map { d -> d.copy(needsSync = false) }
                    if (toInsert.isNotEmpty()) {
                        database.employeeSalaryDao().insertSalaryDues(toInsert)
                        updatePendingSyncCount()
                    }
                }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEE_SALARY_PAYMENTS,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchSalaryPaymentsDelta(it) },
                mergeBatch = { batch ->
                    val pendingIds = database.employeeSalaryDao().getSalaryPaymentsNeedingSync().map { p -> p.id }.toSet()
                    val toInsert = batch.active.filter { p -> p.id !in pendingIds }.map { p -> p.copy(needsSync = false) }
                    if (toInsert.isNotEmpty()) {
                        database.employeeSalaryDao().insertSalaryPayments(toInsert)
                        updatePendingSyncCount()
                    }
                }
            )
            syncDeltaDocCollection(
                uid = uid,
                dbId = dbId,
                collection = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.EMPLOYEE_ADVANCES,
                calibratedNowMs = calibratedNowMs,
                fetchDelta = { firestoreManager.fetchEmployeeAdvancesDelta(it) },
                mergeBatch = { batch ->
                    val pendingIds = database.employeeSalaryDao().getAdvancesNeedingSync().map { adv -> adv.id }.toSet()
                    val toInsert = batch.active.filter { adv -> adv.id !in pendingIds }.map { adv -> adv.copy(needsSync = false) }
                    if (toInsert.isNotEmpty()) {
                        database.employeeSalaryDao().insertAdvances(toInsert)
                        updatePendingSyncCount()
                    }
                }
            )
        }
    }

    suspend fun getAnchoredRecentWindowStartMs(): Long {
        val (uid, dbId) = currentSyncScopeKey()
        return watermarkStore.getOrAnchorRecentWindowStartMs(uid, dbId)
    }

    /**
     * On-demand loader for POS sales (>30 days old) triggered strictly from Sales History UI.
     */
    suspend fun loadOlderSalesHistoryBefore(cutoffMillis: Long): Result<Int> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff to load older bills."))
        }
        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            return@withContext Result.failure(IllegalStateException("Paused: Firebase daily quota exceeded"))
        }
        val salesRes = firestoreManager.fetchHistoricalSalesBefore(cutoffMillis) { salesPage, embeddedItems ->
            mergeSalesIntoRoom(
                remoteSales = salesPage,
                isFromCache = false,
                allowPrune = false
            )
            if (embeddedItems.isNotEmpty()) {
                mergeEmbeddedSaleItemsIntoRoom(embeddedItems)
            }
            val localDeletedIds = database.saleDao().getDeletedSaleIdsSync().toSet()
            val embeddedIds = embeddedItems.map { it.saleId }.toSet()
            val legacyMissing = salesPage
                .filter { !it.isDeleted }
                .map { it.id }
                .filter { it !in embeddedIds && it !in deletedSaleIds && it !in localDeletedIds }
                .filter { database.saleItemDao().getItemsForSaleSync(it).isEmpty() }
            if (legacyMissing.isNotEmpty() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                firestoreManager.fetchSaleItemsForSaleIds(legacyMissing).onSuccess { legacyItems ->
                    if (legacyItems.isNotEmpty()) mergeSaleItemsIntoRoom(legacyItems)
                }
            }
        }
        if (salesRes.isSuccess && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            firestoreManager.fetchHistoricalSaleReturnsWithItemsBefore(cutoffMillis) { returnsPage, embeddedItems ->
                mergeSaleReturnsIntoRoom(remoteReturns = returnsPage, isFromCache = false, allowPrune = false)
                if (embeddedItems.isNotEmpty()) {
                    mergeEmbeddedReturnItemsIntoRoom(embeddedItems)
                }
                val embeddedIds = embeddedItems.map { it.returnId }.toSet()
                val legacyMissing = returnsPage
                    .map { it.id }
                    .filter { it !in embeddedIds && it !in deletedReturnIds }
                    .filter { database.returnItemDao().getItemsForReturnSync(it).isEmpty() }
                if (legacyMissing.isNotEmpty() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    firestoreManager.fetchReturnItemsForReturnIds(legacyMissing).onSuccess { legacyItems ->
                        if (legacyItems.isNotEmpty()) {
                            mergeEmbeddedReturnItemsIntoRoom(legacyItems)
                        }
                    }
                }
            }
        }
        salesRes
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

    suspend fun saveEditedOnlineOrder(
        updatedOrder: OnlineOrder
    ): Result<OnlineOrder> {
        if (!canSyncWithFirestore()) {
            return Result.failure(IllegalStateException("Sign in as authorized staff before editing orders."))
        }
        if (updatedOrder.items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cannot save an empty order. Use Reject instead."))
        }
        val result = firestoreManager.saveEditedOnlineOrder(updatedOrder)
        return result.fold(
            onSuccess = {
                _onlineOrders.value = _onlineOrders.value.map { existing ->
                    if (existing.id == updatedOrder.id) updatedOrder else existing
                }
                Result.success(updatedOrder)
            },
            onFailure = { err -> Result.failure(err) }
        )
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
            if (!completed.alreadyCompleted && completed.items.isNotEmpty()) {
                scope.launch(Dispatchers.IO) {
                    applyFefoDeductionForSaleItems(completed.items)
                }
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
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet(),
        allowPrune: Boolean = false,
        allowOverwriteStaleGuarded: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        val productDao = database.productDao()
        val maxRoomImageChars = com.example.util.PhotoCompressor.LOCAL_ROOM_MAX_IMAGE_CHARS
        val isPhoneGuardActive = allowOverwriteStaleGuarded &&
            !com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        var refreshedGuardedCount = 0

        val remoteDeletedIds = linkedSetOf<String>()
        remoteDeletedIds.addAll(softDeletedIds)
        for (prod in remoteProducts) {
            if (prod.isDeleted) remoteDeletedIds.add(prod.id)
        }
        val toPurgeFromSync = mutableListOf<String>()
        for (delId in remoteDeletedIds) {
            val cleanId = delId.trim()
            if (cleanId.isBlank()) continue
            val local = productDao.getProductByIdIncludingDeleted(cleanId)
            if (local != null && local.isDeleted && local.needsSync && isFromCache) {
                continue
            }
            if (local != null) {
                toPurgeFromSync.add(cleanId)
            }
            database.productBatchDao().deleteBatchesForProduct(cleanId)
            com.example.util.ProductFullImageStore.removeLocalCacheOnly(context, cleanId)
            lastCatalogStockSyncMs.remove(cleanId)
            pendingCatalogMetaIds.remove(cleanId)
            if (!isFromCache) {
                if (deletedProductIds.remove(cleanId)) {
                    com.example.ui.screens.StorePreferences.removeDeletedProductId(context, cleanId)
                }
            }
        }
        deleteInChunks(toPurgeFromSync) { productDao.deleteProductsByIdsFromSync(it) }

        val localDeletedIds = productDao.getDeletedProductIdsSync().toSet()
        val blockedIds = deletedProductIds + localDeletedIds + remoteDeletedIds
        val activeRemotes = remoteProducts.filter {
            it.id.isNotBlank() && !it.isDeleted && it.id !in blockedIds
        }

        // Process in chunks of 40 products so we never hold two full 481-product Base64 lists in RAM simultaneously
        for (chunk in activeRemotes.chunked(40)) {
            val chunkIds = chunk.map { it.id }
            val localById = productDao.getProductsByIds(chunkIds).associateBy { it.id }
            val chunkToInsert = mutableListOf<Product>()

            for (remote in chunk) {
                val local = localById[remote.id]
                val isGuarded = isPhoneGuardActive &&
                    com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, "products", remote.id)
                val canOverwrite = local == null ||
                    com.example.data.sync.StockSyncReconciler.shouldOverwriteStockRowFromServer(
                        localNeedsSync = local.needsSync,
                        localIsDeleted = local.isDeleted,
                        isFromCache = isFromCache,
                        isBlockedByPhoneGuard = isGuarded,
                        allowOverwriteStaleGuarded = allowOverwriteStaleGuarded
                    )
                if (!canOverwrite) {
                    // Genuine unblocked local edit or pending soft-delete wins! Do not overwrite.
                    Log.d(TAG, "Local product ${local?.id} has active needsSync=true; keeping local row")
                    continue
                }
                if (local != null && local.needsSync && isGuarded) {
                    refreshedGuardedCount++
                }
                val recentWriteMs = recentProductRecoveryWriteMs[remote.id]
                if (isFromCache && recentWriteMs != null && (System.currentTimeMillis() - recentWriteMs) < 20_000L) {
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
                val mergedCandidate = remote.copy(
                    imageUri = resolvedImageUri,
                    isDeleted = false,
                    deletedAt = 0L,
                    needsSync = false
                )
                if (local != mergedCandidate) {
                    chunkToInsert.add(mergedCandidate)
                }
            }

            if (chunkToInsert.isNotEmpty()) {
                productDao.insertProducts(chunkToInsert)
            }
        }
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
            val remoteIds = activeRemotes.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = productDao.getSyncedProductIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { chunk ->
                productDao.deleteProductsByIdsFromSync(chunk)
                chunk.forEach {
                    lastCatalogStockSyncMs.remove(it)
                    pendingCatalogMetaIds.remove(it)
                }
            }
        }
        updatePendingSyncCount()
        if (refreshedGuardedCount > 0) {
            DataSyncManager.recordSuccess(
                "Auto-refreshed $refreshedGuardedCount stuck guarded product(s) from cloud"
            )
        }
        refreshedGuardedCount
    }

    private suspend fun mergeCustomersIntoRoom(
        remoteCustomers: List<Customer>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet(),
        allowPrune: Boolean = false,
        allowOverwriteStaleGuarded: Boolean = false,
        activePhoneCustomerIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val customerDao = database.customerDao()

        val remoteDeletedIds = linkedSetOf<String>()
        remoteDeletedIds.addAll(softDeletedIds)
        for (cust in remoteCustomers) {
            if (cust.isDeleted) remoteDeletedIds.add(cust.id)
        }
        val toPurgeFromSync = mutableListOf<String>()
        for (delId in remoteDeletedIds) {
            val cleanId = delId.trim()
            if (cleanId.isBlank()) continue
            val local = customerDao.getCustomerByIdIncludingDeleted(cleanId)
            if (local != null && local.isDeleted && local.needsSync && isFromCache) {
                continue
            }
            if (local != null) {
                toPurgeFromSync.add(cleanId)
            }
        }
        deleteInChunks(toPurgeFromSync) { customerDao.deleteCustomersByIdsFromSync(it) }

        val localDeletedIds = customerDao.getDeletedCustomerIdsSync().toSet()
        val blockedIds = localDeletedIds + remoteDeletedIds
        val activeRemotes = remoteCustomers.filter {
            it.id.isNotBlank() && !it.isDeleted && it.id !in blockedIds
        }
        val isPhoneGuardActive = allowOverwriteStaleGuarded &&
            !com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        val toInsert = mutableListOf<Customer>()

        for (remote in activeRemotes) {
            val local = customerDao.getCustomerByIdIncludingDeleted(remote.id)
            val isGuarded = isPhoneGuardActive &&
                com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, "customers", remote.id)
            val canOverwrite = local == null ||
                com.example.data.sync.KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                    localNeedsSync = local.needsSync,
                    localIsDeleted = local.isDeleted,
                    isFromCache = isFromCache,
                    isBlockedByPhoneGuard = isGuarded,
                    hasActiveNewLocalEntry = remote.id in activePhoneCustomerIds
                )
            if (!canOverwrite) {
                // Keep real unsynced local customer edits or pending phone-entered payments
            } else {
                val mergedDontSend = remote.dontSendSms ||
                    (local?.dontSendSms == true) ||
                    com.example.ui.screens.StorePreferences.isCustomerSmsDisabled(context, remote.id)
                val candidate = remote.copy(
                    dontSendSms = mergedDontSend,
                    isDeleted = false,
                    deletedAt = 0L,
                    needsSync = false
                )
                if (local != candidate) {
                    toInsert.add(candidate)
                }
            }
        }

        if (toInsert.isNotEmpty()) {
            customerDao.insertCustomers(toInsert)
        }
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
            val remoteIds = activeRemotes.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = customerDao.getSyncedCustomerIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { customerDao.deleteCustomersByIdsFromSync(it) }
        }
        updatePendingSyncCount()
        if (!isFromCache && activeRemotes.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                reconcileAndRepairCustomerBalancesIfSafe()
            }
        }
    }

    /**
     * Automatically repairs stale stored customer balances in both Firestore (including private
     * `khata_accounts` mirror summaries via [FirestoreManager.pushCustomer]) and Room once the
     * full cloud ledger history has been seeded. Guarded by mutex, cooldown, quota breaker,
     * and skips customers with pending unsynced edits or entries or zero active ledger entries.
     */
    suspend fun reconcileAndRepairCustomerBalancesIfSafe(force: Boolean = false): Int = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore() || !isNetworkConnected() || !isAutomaticBackgroundPushAllowed()) {
            return@withContext 0
        }
        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            return@withContext 0
        }
        val (uid, dbId) = currentSyncScopeKey()
        val ledgerPlan = watermarkStore.getPlan(
            uid,
            dbId,
            com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.LEDGER_ENTRIES
        )
        if (ledgerPlan.requiresInitialSeed) {
            return@withContext 0
        }
        if (!customerBalanceRepairMutex.tryLock()) {
            return@withContext 0
        }
        try {
            val nowMs = System.currentTimeMillis()
            if (!force && lastCustomerBalanceRepairAtMs > 0L &&
                nowMs - lastCustomerBalanceRepairAtMs < CUSTOMER_BALANCE_REPAIR_COOLDOWN_MS
            ) {
                return@withContext 0
            }
            val allCustomers = database.customerDao().getAllCustomersSync()
            val allLedgers = database.ledgerDao().getAllLedgerEntriesSync()
            if (allCustomers.isEmpty() || allLedgers.isEmpty()) {
                lastCustomerBalanceRepairAtMs = nowMs
                return@withContext 0
            }
            val unsyncedLedgerPartyIds = allLedgers.asSequence()
                .filter { !it.isDeleted && it.needsSync && it.partyId.isNotBlank() }
                .map { it.partyId }
                .toSet()
            val driftedCustomers = com.example.utils.LedgerCalculator.findDriftedCustomerBalances(
                customers = allCustomers,
                allLedgerEntries = allLedgers,
                tolerance = 0.01
            )
            var repairedCount = 0
            for (drifted in driftedCustomers) {
                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
                if (!canSyncWithFirestore() || !isNetworkConnected()) break
                if (drifted.id in unsyncedLedgerPartyIds) continue
                val latestLocal = database.customerDao().getCustomerById(drifted.id) ?: continue
                if (latestLocal.needsSync) continue
                val repaired = latestLocal.copy(
                    balance = drifted.balance,
                    needsSync = false
                )
                val pushRes = firestoreManager.pushCustomer(repaired)
                if (pushRes.isSuccess) {
                    database.customerDao().insertCustomer(repaired)
                    repairedCount++
                } else {
                    Log.w(TAG, "Customer balance repair push skipped for ${drifted.id}: ${pushRes.exceptionOrNull()?.message}")
                }
                delay(40L)
            }
            lastCustomerBalanceRepairAtMs = System.currentTimeMillis()
            if (repairedCount > 0) {
                DataSyncManager.recordSuccess("Repaired $repairedCount customer balance(s) in cloud")
            }
            repairedCount
        } finally {
            customerBalanceRepairMutex.unlock()
        }
    }

    private suspend fun activePostSnapshotSupplierIdsLocal(): Set<String> = withContext(Dispatchers.IO) {
        if (com.example.util.DeviceRoleHelper.isTabletDevice(context)) return@withContext emptySet()
        val blockedLedgers = if (com.example.util.PhoneOldRecordGuard.hasSnapshot(context)) {
            com.example.util.PhoneOldRecordGuard.loadSnapshot(context).idsByTable["ledger_entries"].orEmpty()
        } else {
            emptySet()
        }
        val pendingLedgers = database.ledgerDao().getLedgerEntriesNeedingSync()
        com.example.data.sync.KhataSyncReconciler
            .findActivePostSnapshotPartyIds(pendingLedgers, blockedLedgers)
            .supplierIds
    }

    private suspend fun mergeSuppliersIntoRoom(
        remoteSuppliers: List<Supplier>,
        isFromCache: Boolean,
        allowPrune: Boolean = true,
        allowOverwriteStaleGuarded: Boolean = false,
        activePhoneSupplierIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val supplierDao = database.supplierDao()
        val isPhoneGuardActive = allowOverwriteStaleGuarded &&
            !com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        val toInsert = mutableListOf<Supplier>()

        for (remote in remoteSuppliers) {
            val local = supplierDao.getSupplierById(remote.id)
            val isGuarded = isPhoneGuardActive &&
                com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, "suppliers", remote.id)
            val canOverwrite = local == null ||
                com.example.data.sync.KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                    localNeedsSync = local.needsSync,
                    localIsDeleted = false,
                    isFromCache = isFromCache,
                    isBlockedByPhoneGuard = isGuarded,
                    hasActiveNewLocalEntry = remote.id in activePhoneSupplierIds
                )
            if (!canOverwrite) {
                // Keep real unsynced local supplier edits or pending phone-entered payments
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
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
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
        embeddedItems: List<PurchaseItem> = emptyList(),
        isFromCache: Boolean,
        windowStartMs: Long? = null,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val purchaseDao = database.purchaseDao()
        val purchaseItemDao = database.purchaseItemDao()
        val embeddedByPurchaseId = embeddedItems.groupBy { it.purchaseId }
        val toInsert = mutableListOf<Purchase>()
        val itemsToReplace = mutableListOf<Pair<String, List<PurchaseItem>>>()

        for (remote in remotePurchases) {
            val local = purchaseDao.getPurchaseById(remote.id)
            if (local != null && local.needsSync) {
                // Local purchase (and its local items) wins until pushed
                continue
            }
            val candidate = remote.copy(needsSync = false)
            if (local != candidate) {
                toInsert.add(candidate)
            }
            val incomingItems = embeddedByPurchaseId[remote.id].orEmpty()
            if (incomingItems.isNotEmpty()) {
                val existingItems = purchaseItemDao.getItemsForPurchaseSync(remote.id)
                val action = com.example.data.sync.PurchaseSyncMergeHelper.planPurchaseItemsSyncForIncomingPurchase(
                    localPurchase = local,
                    localItems = existingItems,
                    embeddedItems = incomingItems
                )
                if (action is com.example.data.sync.PurchaseItemsSyncAction.ReplaceItems) {
                    itemsToReplace.add(remote.id to action.items)
                }
            }
        }

        val toPrune: List<String>
        val orphanItemIds: List<String>
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
            val remoteIds = remotePurchases.map { it.id }.toSet()
            val syncedCandidates = if (windowStartMs != null) {
                purchaseDao.getSyncedPurchaseIdsSince(windowStartMs)
            } else {
                purchaseDao.getSyncedPurchaseIds()
            }
            toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedCandidates,
                remoteIds = remoteIds
            )
            orphanItemIds = if (windowStartMs != null) {
                if (toPrune.isNotEmpty()) {
                    val prunedSet = toPrune.toSet()
                    purchaseItemDao.getAllPurchaseItemsSync()
                        .filter { it.purchaseId in prunedSet }
                        .map { it.id }
                } else {
                    emptyList()
                }
            } else {
                val pendingPurchaseIds = purchaseDao.getPurchasesNeedingSync().map { it.id }.toSet()
                val keepPurchaseIds = remoteIds + pendingPurchaseIds
                purchaseItemDao.getAllPurchaseItemsSync()
                    .filter { it.purchaseId !in keepPurchaseIds }
                    .map { it.id }
            }
        } else {
            toPrune = emptyList()
            orphanItemIds = emptyList()
        }

        if (toInsert.isNotEmpty() || itemsToReplace.isNotEmpty() || toPrune.isNotEmpty() || orphanItemIds.isNotEmpty()) {
            database.withTransaction {
                if (toInsert.isNotEmpty()) {
                    purchaseDao.insertPurchases(toInsert)
                }
                for ((purchaseId, newItems) in itemsToReplace) {
                    // Replace only when incoming items are non-empty; empty/missing incoming never deletes local items.
                    if (newItems.isNotEmpty()) {
                        purchaseItemDao.deleteItemsForPurchase(purchaseId)
                        purchaseItemDao.insertPurchaseItems(newItems)
                    }
                }
                if (toPrune.isNotEmpty()) {
                    deleteInChunks(toPrune) { purchaseDao.deletePurchasesByIds(it) }
                }
                if (orphanItemIds.isNotEmpty()) {
                    deleteInChunks(orphanItemIds) { purchaseItemDao.deletePurchaseItemsByIds(it) }
                }
            }
        }
        updatePendingSyncCount()
    }

    /**
     * Detects active supplier ledger entries whose linked purchase bill document is missing
     * locally (e.g. ledger synced before the bill itself) and fetches only those missing bills
     * with their embedded items from the server. Guarded by connectivity, quota breaker, mutex,
     * and cooldown so repeated snapshots cannot cause read storms.
     */
    suspend fun fetchMissingPurchasesForSupplierLedgersIfSafe(force: Boolean = false): Int = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore() || !isNetworkConnected()) {
            return@withContext 0
        }
        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            return@withContext 0
        }
        if (!missingPurchasesFetchMutex.tryLock()) {
            return@withContext 0
        }
        try {
            val nowMs = System.currentTimeMillis()
            if (!force && lastMissingPurchasesFetchAtMs > 0L &&
                nowMs - lastMissingPurchasesFetchAtMs < MISSING_PURCHASES_FETCH_COOLDOWN_MS
            ) {
                return@withContext 0
            }
            val allLedgers = database.ledgerDao().getAllLedgerEntriesSync()
            if (allLedgers.isEmpty()) {
                lastMissingPurchasesFetchAtMs = nowMs
                return@withContext 0
            }
            val existingPurchaseIds = database.purchaseDao().getAllPurchaseIdsSync().toSet()
            val missingIds = com.example.data.sync.PurchaseSyncMergeHelper.findMissingPurchaseIdsForSupplierLedgers(
                ledgerEntries = allLedgers,
                existingPurchaseIds = existingPurchaseIds
            )
            if (missingIds.isEmpty()) {
                lastMissingPurchasesFetchAtMs = nowMs
                return@withContext 0
            }
            val res = firestoreManager.fetchPurchasesWithItemsByIds(missingIds)
            var fetchedCount = 0
            res.onSuccess { batch ->
                if (batch.activePurchases.isNotEmpty()) {
                    mergePurchasesIntoRoom(
                        remotePurchases = batch.activePurchases,
                        embeddedItems = batch.embeddedItems,
                        isFromCache = false,
                        allowPrune = false
                    )
                    fetchedCount = batch.activePurchases.size
                    DataSyncManager.recordSuccess("Fetched $fetchedCount missing supplier bill(s)")
                }
            }.onFailure { err ->
                Log.w(TAG, "Missing purchase bill fetch failed: ${err.message}")
            }
            lastMissingPurchasesFetchAtMs = System.currentTimeMillis()
            fetchedCount
        } finally {
            missingPurchasesFetchMutex.unlock()
        }
    }

    private val saleDeletionLocalStore = object : com.example.data.sync.SaleDeletionLocalStore {
        override suspend fun getActiveSale(saleId: String): Sale? = database.saleDao().getSaleById(saleId)
        override suspend fun getSaleIncludingDeleted(saleId: String): Sale? = database.saleDao().getSaleByIdIncludingDeleted(saleId)
        override suspend fun getItemsForSaleIncludingDeleted(saleId: String): List<SaleItem> =
            database.saleItemDao().getItemsForSaleIncludingDeletedSync(saleId)
        override suspend fun getLedgerEntriesByReferenceId(saleId: String): List<LedgerEntry> =
            database.ledgerDao().getEntriesByReferenceId(saleId)
        override suspend fun getLedgerEntriesForParty(partyId: String): List<LedgerEntry> =
            database.ledgerDao().getEntriesForPartySync(partyId)
        override suspend fun getProductById(productId: String): Product? = database.productDao().getProductById(productId)
        override suspend fun getCustomerById(customerId: String): Customer? = database.customerDao().getCustomerById(customerId)
        override suspend fun getDeletedSalesNeedingSync(): List<Sale> = database.saleDao().getDeletedSalesNeedingSync()
        override suspend fun getDeletedSaleIds(): Set<String> = database.saleDao().getDeletedSaleIdsSync().toSet()
        override suspend fun getSyncedNonHeldSaleIds(windowStartMs: Long?): List<String> =
            if (windowStartMs != null) {
                database.saleDao().getSyncedNonHeldSaleIdsSince(windowStartMs)
            } else {
                database.saleDao().getSyncedNonHeldSaleIds()
            }
        override suspend fun getCompletedSalesNeedingSyncIds(): Set<String> =
            database.saleDao().getCompletedSalesNeedingSync().map { it.id }.toSet()
        override suspend fun getHeldSaleIds(): Set<String> = database.saleDao().getHeldSaleIdsSync().toSet()
        override suspend fun getAllSaleItems(): List<SaleItem> = database.saleItemDao().getAllSaleItemsSync()
        override suspend fun upsertProduct(product: Product) = database.productDao().insertProduct(product)
        override suspend fun upsertCustomer(customer: Customer) = database.customerDao().insertCustomer(customer)
        override suspend fun deleteLedgerEntriesByReferenceId(saleId: String) =
            database.ledgerDao().deleteEntriesByReferenceId(saleId)
        override suspend fun softDeleteSale(saleId: String, deletedAt: Long) =
            database.saleDao().softDeleteSale(saleId, deletedAt)
        override suspend fun insertSalesFromSync(sales: List<Sale>) = database.saleDao().insertSales(sales)
        override suspend fun deleteSaleFromSync(saleId: String) = database.saleDao().deleteSaleFromSync(saleId)
        override suspend fun deleteSalesByIdsFromSync(saleIds: List<String>) =
            database.saleDao().deleteSalesByIdsFromSync(saleIds)
        override suspend fun deleteItemsForSaleFromSync(saleId: String) =
            database.saleItemDao().deleteItemsForSaleFromSync(saleId)
        override suspend fun deleteSaleItemsByIdsFromSync(itemIds: List<String>) =
            database.saleItemDao().deleteSaleItemsByIds(itemIds)
        override suspend fun insertLoyaltyTransaction(tx: LoyaltyTransaction) =
            database.loyaltyTransactionDao().insertTransaction(tx)
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = database.withTransaction { block() }
    }

    private val saleDeletionCloudGateway = object : com.example.data.sync.SaleDeletionCloudGateway {
        override suspend fun deleteSaleRemote(
            saleId: String,
            itemIds: List<String>,
            ledgerEntryIds: List<String>,
            customerId: String,
            updatedCustomer: Customer?,
            publicBillToken: String,
            isHeld: Boolean
        ): Result<Unit> {
            val cashReversals = database.cashLedgerDao().getDeletedEntriesNeedingSync()
                .filter { it.sourceRef == saleId }
            val res = firestoreManager.deleteSale(
                saleId = saleId,
                itemIds = itemIds,
                ledgerEntryIds = ledgerEntryIds,
                customerId = customerId,
                updatedCustomer = updatedCustomer,
                publicBillToken = publicBillToken,
                cashLedgerReversals = cashReversals
            )
            if (res.isSuccess) {
                if (cashReversals.isNotEmpty()) {
                    database.withTransaction {
                        markCashLedgerEntriesSyncedInTx(cashReversals)
                    }
                }
                if (isHeld) {
                    firestoreManager.deleteHeldBill(saleId)
                }
            }
            return res
        }
    }

    private suspend fun mergeSalesIntoRoom(
        remoteSales: List<Sale>,
        isFromCache: Boolean,
        windowStartMs: Long? = null,
        allowPrune: Boolean = true,
        removedSaleIds: Set<String> = emptySet(),
        softDeletedSaleIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val effectiveAllowPrune = isCloudPruneAllowed(allowPrune)
        com.example.data.sync.SaleDeletionSyncCoordinator.reconcileRemoteSalesSnapshot(
            local = saleDeletionLocalStore,
            activeRemoteSales = remoteSales,
            removedSaleIds = removedSaleIds,
            softDeletedSaleIds = softDeletedSaleIds,
            isFromCache = isFromCache,
            windowStartMs = windowStartMs,
            allowPrune = effectiveAllowPrune,
            extraDeletedGuardIds = deletedSaleIds,
            onRemoteDeleteConfirmed = { confirmedId ->
                if (pendingSaleDeleteIds.remove(confirmedId)) {
                    com.example.ui.screens.StorePreferences.removePendingSaleDeleteId(context, confirmedId)
                }
            }
        )
        updatePendingSyncCount()
    }

    private suspend fun mergeHeldBillsIntoRoom(
        remoteHeldBills: List<Pair<Sale, List<SaleItem>>>,
        isFromCache: Boolean,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val saleDao = database.saleDao()
        val saleItemDao = database.saleItemDao()
        val productDao = database.productDao()

        val salesToUpsert = mutableListOf<Sale>()
        val itemsToReplace = mutableMapOf<String, List<SaleItem>>()

        for ((remoteSale, remoteItems) in remoteHeldBills) {
            if (remoteSale.id in deletedHeldSaleIds ||
                remoteSale.id in pendingHeldDeleteIds ||
                remoteSale.id in inFlightHeldResumeIds
            ) {
                continue
            }
            val local = saleDao.getSaleById(remoteSale.id)
            if (local != null && local.needsSync) {
                // Local pending held bill wins until pushed
                continue
            }
            val candidateSale = remoteSale.copy(
                isHeld = true,
                paymentMode = "HOLD",
                needsSync = false
            )
            if (local != candidateSale) {
                salesToUpsert.add(candidateSale)
            }
            val normalizedRemoteItems = remoteItems.map { item ->
                val prod = if (item.productId.isNotBlank()) productDao.getProductById(item.productId) else null
                SaleCostCalculator.normalizeSaleItem(item, prod)
            }
            val existingItems = saleItemDao.getItemsForSaleSync(candidateSale.id)
            if (existingItems != normalizedRemoteItems) {
                itemsToReplace[candidateSale.id] = normalizedRemoteItems
            }
        }

        val prunedIds = if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
            val activeRemoteIds = remoteHeldBills.asSequence()
                .map { it.first.id }
                .filter {
                    it !in deletedHeldSaleIds &&
                        it !in pendingHeldDeleteIds &&
                        it !in inFlightHeldResumeIds
                }
                .toSet()
            val syncedHeldIds = saleDao.getSyncedHeldSaleIds()
            com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedHeldIds,
                remoteIds = activeRemoteIds
            )
        } else {
            emptyList()
        }

        if (salesToUpsert.isNotEmpty() || itemsToReplace.isNotEmpty() || prunedIds.isNotEmpty()) {
            database.withTransaction {
                if (salesToUpsert.isNotEmpty()) {
                    saleDao.insertSales(salesToUpsert)
                }
                for ((saleId, newItems) in itemsToReplace) {
                    saleItemDao.deleteItemsForSale(saleId)
                    if (newItems.isNotEmpty()) {
                        saleItemDao.insertSaleItems(newItems)
                    }
                }
                if (prunedIds.isNotEmpty()) {
                    deleteInChunks(prunedIds) { saleDao.deleteSalesByIdsFromSync(it) }
                    for (prunedId in prunedIds) {
                        saleItemDao.deleteItemsForSaleFromSync(prunedId)
                    }
                }
            }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeSaleItemsIntoRoom(remoteItems: List<SaleItem>) = withContext(Dispatchers.IO) {
        if (remoteItems.isEmpty()) return@withContext
        val saleDao = database.saleDao()
        val productDao = database.productDao()
        val protectedSaleIds = saleDao.getCompletedSalesNeedingSync().map { it.id }.toSet() +
            saleDao.getHeldSaleIdsSync().toSet() +
            saleDao.getDeletedSaleIdsSync().toSet()
        val toInsert = mutableListOf<SaleItem>()

        for (remote in remoteItems) {
            if (remote.saleId in deletedSaleIds) continue
            if (remote.saleId in protectedSaleIds) continue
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
        val protectedSaleIds = saleDao.getCompletedSalesNeedingSync().map { it.id }.toSet() +
            saleDao.getHeldSaleIdsSync().toSet() +
            saleDao.getDeletedSaleIdsSync().toSet()
        val toInsert = mutableListOf<SaleItem>()

        for ((saleId, itemsForSale) in embeddedItems.groupBy { it.saleId }) {
            if (saleId in deletedSaleIds) continue
            if (saleId in protectedSaleIds) continue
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
        isFromCache: Boolean,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val expenseDao = database.expenseDao()
        val needingSyncIds = expenseDao.getExpensesNeedingSync().map { it.id }.toSet()
        val toInsert = remoteExpenses.filter { it.id !in needingSyncIds }.map { it.copy(needsSync = false) }

        if (toInsert.isNotEmpty()) {
            expenseDao.insertExpenses(toInsert)
        }
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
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
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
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
        allowPrune: Boolean = false,
        softDeletedIds: Set<String> = emptySet(),
        allowOverwriteStaleGuarded: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val ledgerDao = database.ledgerDao()

        val remoteDeletedIds = linkedSetOf<String>()
        remoteDeletedIds.addAll(softDeletedIds)
        for (entry in remoteLedgers) {
            if (entry.isDeleted) remoteDeletedIds.add(entry.id)
        }
        val toPurgeFromSync = mutableListOf<String>()
        for (delId in remoteDeletedIds) {
            val cleanId = delId.trim()
            if (cleanId.isBlank()) continue
            val local = ledgerDao.getLedgerEntryByIdIncludingDeleted(cleanId)
            if (local != null && local.isDeleted && local.needsSync && isFromCache) {
                continue
            }
            if (local != null) {
                toPurgeFromSync.add(cleanId)
            }
        }
        deleteInChunks(toPurgeFromSync) { ledgerDao.deleteLedgerEntriesByIdsFromSync(it) }

        val isPhoneGuardActive = allowOverwriteStaleGuarded &&
            !com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        val needingSyncIds = ledgerDao.getLedgerEntriesNeedingSync()
            .filter {
                !(isPhoneGuardActive &&
                    com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, "ledger_entries", it.id))
            }
            .map { it.id }
            .toSet()
        val localDeletedIds = ledgerDao.getDeletedLedgerEntryIdsSync().toSet()
        val blockedIds = needingSyncIds + localDeletedIds + remoteDeletedIds
        val activeRemotes = remoteLedgers.filter {
            it.id.isNotBlank() && !it.isDeleted && it.id !in blockedIds &&
                !(it.referenceId.isNotBlank() && it.referenceId in deletedSaleIds)
        }
        val toInsert = mutableListOf<LedgerEntry>()
        for (remote in activeRemotes) {
            val local = ledgerDao.getLedgerEntryByIdIncludingDeleted(remote.id)
            val isGuarded = isPhoneGuardActive &&
                com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, "ledger_entries", remote.id)
            val canOverwrite = local == null ||
                com.example.data.sync.KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                    localNeedsSync = local.needsSync,
                    localIsDeleted = local.isDeleted,
                    isFromCache = isFromCache,
                    isBlockedByPhoneGuard = isGuarded,
                    hasActiveNewLocalEntry = false
                )
            if (!canOverwrite) continue
            val merged = remote.copy(
                isDeleted = false,
                deletedAt = 0L,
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
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
            val remoteIds = activeRemotes.map { it.id }.toSet()
            val syncedCandidates = if (windowStartMs != null) {
                ledgerDao.getSyncedLedgerEntryIdsSince(windowStartMs)
            } else {
                ledgerDao.getSyncedLedgerEntryIds()
            }
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedCandidates,
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { ledgerDao.deleteLedgerEntriesByIdsFromSync(it) }
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeBatchesIntoRoom(
        remoteBatches: List<ProductBatch>,
        isFromCache: Boolean,
        allowPrune: Boolean = true,
        allowOverwriteStaleGuarded: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        val batchDao = database.productBatchDao()
        val isPhoneGuardActive = allowOverwriteStaleGuarded &&
            !com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        val toInsert = mutableListOf<ProductBatch>()
        var refreshedGuardedCount = 0

        for (remote in remoteBatches) {
            val local = batchDao.getBatchById(remote.id)
            val recentWriteMs = recentBatchRecoveryWriteMs[remote.id]
            val isGuarded = isPhoneGuardActive &&
                com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, "product_batches", remote.id)
            val canOverwrite = local == null ||
                com.example.data.sync.StockSyncReconciler.shouldOverwriteStockRowFromServer(
                    localNeedsSync = local.needsSync,
                    localIsDeleted = false,
                    isFromCache = isFromCache,
                    isBlockedByPhoneGuard = isGuarded,
                    allowOverwriteStaleGuarded = allowOverwriteStaleGuarded
                )
            if (!canOverwrite) {
                // Genuine unblocked local batch edit wins until pushed
            } else if (isFromCache && recentWriteMs != null && (System.currentTimeMillis() - recentWriteMs) < 20_000L) {
                // Guard freshly cleared/updated batch against stale Firestore cache snapshot
            } else {
                if (local != null && local.needsSync && isGuarded) {
                    refreshedGuardedCount++
                }
                toInsert.add(remote.copy(needsSync = false))
            }
        }

        if (toInsert.isNotEmpty()) {
            batchDao.insertBatches(toInsert)
        }
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
            val remoteIds = remoteBatches.map { it.id }.toSet()
            val toPrune = com.example.util.StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = batchDao.getSyncedBatchIds(),
                remoteIds = remoteIds
            )
            deleteInChunks(toPrune) { batchDao.deleteBatchesByIds(it) }
        }
        updatePendingSyncCount()
        if (refreshedGuardedCount > 0) {
            DataSyncManager.recordSuccess(
                "Auto-refreshed $refreshedGuardedCount stuck guarded batch(es) from cloud"
            )
        }
        refreshedGuardedCount
    }

    private suspend fun mergePaymentClaimsIntoRoom(
        remoteClaims: List<PaymentClaim>,
        isFromCache: Boolean,
        allowPrune: Boolean = true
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
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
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
        val toInsert = remoteReturns
            .filter { it.id !in pendingIds && it.id !in deletedReturnIds }
            .map { it.copy(needsSync = false) }
        if (toInsert.isNotEmpty()) {
            saleReturnDao.insertReturns(toInsert)
        }
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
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
        isFromCache: Boolean,
        allowPrune: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val saleReturnDao = database.saleReturnDao()
        val returnItemDao = database.returnItemDao()
        val pendingReturnIds = saleReturnDao.getReturnsNeedingSync().map { it.id }.toSet()
        val toInsert = remoteItems.filter { it.returnId !in deletedReturnIds && it.returnId !in pendingReturnIds }
        if (toInsert.isNotEmpty()) {
            returnItemDao.insertReturnItems(toInsert)
        }
        if (!isFromCache && isCloudPruneAllowed(allowPrune)) {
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

    private suspend fun mergeEmbeddedReturnItemsIntoRoom(embeddedItems: List<ReturnItem>) = withContext(Dispatchers.IO) {
        if (embeddedItems.isEmpty()) return@withContext
        val saleReturnDao = database.saleReturnDao()
        val returnItemDao = database.returnItemDao()
        val pendingReturnIds = saleReturnDao.getReturnsNeedingSync().map { it.id }.toSet()
        val toInsert = mutableListOf<ReturnItem>()

        for ((returnId, itemsForReturn) in embeddedItems.groupBy { it.returnId }) {
            if (returnId.isBlank()) continue
            if (returnId in deletedReturnIds) continue
            if (returnId in pendingReturnIds) continue
            if (returnItemDao.getItemsForReturnSync(returnId).isNotEmpty()) continue
            toInsert.addAll(itemsForReturn)
        }

        if (toInsert.isNotEmpty()) {
            returnItemDao.insertReturnItems(toInsert)
        }
    }

    // CRUD operations for Products
    suspend fun saveProduct(product: Product): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = database.productDao().getProductById(product.id)
        val normalizedPhoto = com.example.util.PhotoCompressor.normalizeForCatalog(context, product.imageUri)
        val photoNormalized = if (normalizedPhoto.wasUpgraded) {
            product.copy(imageUri = normalizedPhoto.resolvedUri)
        } else {
            product
        }
        val resolvedDismissed = com.example.util.LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
            existingDismissed = photoNormalized.lowStockDismissed,
            newStock = photoNormalized.currentStock,
            threshold = photoNormalized.lowStockThreshold
        )
        val normalizedProduct = if (resolvedDismissed != photoNormalized.lowStockDismissed) {
            photoNormalized.copy(lowStockDismissed = resolvedDismissed)
        } else {
            photoNormalized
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
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                return@withContext Result.failure(
                    res.exceptionOrNull() ?: Exception("Saved locally; failed to sync product to cloud")
                )
            }
        }
        Result.success(Unit)
    }

    /**
     * Dismisses or restores low-stock alerts for ONLY the specified [productIds],
     * persisting locally in Room and sparsely patching ONLY `lowStockDismissed` + calibrated
     * timestamps in Firestore so concurrent stock/price edits on other devices are preserved.
     */
    suspend fun setLowStockDismissed(
        productIds: List<String>,
        dismissed: Boolean
    ): Result<LowStockDismissSyncResult> = withContext(Dispatchers.IO) {
        val cleanIds = productIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) {
            return@withContext Result.success(LowStockDismissSyncResult(updatedCount = 0, syncedToCloud = true))
        }

        val changedProducts = cleanIds
            .chunked(200)
            .flatMap { chunk -> database.productDao().getProductsByIds(chunk) }
            .filter { it.lowStockDismissed != dismissed }
            .map { it.copy(lowStockDismissed = dismissed, needsSync = true) }

        if (changedProducts.isEmpty()) {
            return@withContext Result.success(LowStockDismissSyncResult(updatedCount = 0, syncedToCloud = true))
        }

        database.withTransaction {
            database.productDao().insertProducts(changedProducts)
        }
        updatePendingSyncCount()

        if (!firestoreManager.isInitialized) {
            return@withContext Result.success(
                LowStockDismissSyncResult(
                    updatedCount = changedProducts.size,
                    syncedToCloud = false,
                    statusMessage = "Cloud sync not configured"
                )
            )
        }
        if (!canSyncWithFirestore()) {
            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            return@withContext Result.success(
                LowStockDismissSyncResult(
                    updatedCount = changedProducts.size,
                    syncedToCloud = false,
                    statusMessage = "Sign in as staff to sync"
                )
            )
        }
        if (!isNetworkConnected()) {
            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            return@withContext Result.success(
                LowStockDismissSyncResult(
                    updatedCount = changedProducts.size,
                    syncedToCloud = false,
                    statusMessage = "Device is offline"
                )
            )
        }
        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            return@withContext Result.success(
                LowStockDismissSyncResult(
                    updatedCount = changedProducts.size,
                    syncedToCloud = false,
                    statusMessage = "Cloud sync paused due to daily quota"
                )
            )
        }

        firestoreManager.ensureServerClockCalibrated()
        val patchRes = firestoreManager.patchProductsLowStockDismissed(
            changedProducts.map { it.id to dismissed }
        )
        if (patchRes.isFailure) {
            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            updatePendingSyncCount()
            return@withContext Result.success(
                LowStockDismissSyncResult(
                    updatedCount = changedProducts.size,
                    syncedToCloud = false,
                    statusMessage = patchRes.exceptionOrNull()?.message ?: "Cloud upload failed"
                )
            )
        }

        val missingIds = patchRes.getOrThrow()
        var syncedIds = changedProducts.map { it.id }.toSet()
        var partialErrorMessage: String? = null
        if (missingIds.isNotEmpty()) {
            val missingProducts = changedProducts.filter { it.id in missingIds }
            val fallbackRes = firestoreManager.pushProductsBatch(missingProducts, emptySet())
            if (fallbackRes.isFailure) {
                syncedIds = syncedIds - missingIds
                partialErrorMessage = fallbackRes.exceptionOrNull()?.message ?: "New items queued for upload"
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            }
        }

        if (syncedIds.isNotEmpty()) {
            database.withTransaction {
                val latestRows = syncedIds.toList()
                    .chunked(200)
                    .flatMap { chunk -> database.productDao().getProductsByIds(chunk) }
                    .filter { it.lowStockDismissed == dismissed && it.needsSync }
                    .map { it.copy(needsSync = false) }
                if (latestRows.isNotEmpty()) {
                    database.productDao().insertProducts(latestRows)
                }
            }
        }
        updatePendingSyncCount()
        Result.success(
            LowStockDismissSyncResult(
                updatedCount = changedProducts.size,
                syncedToCloud = partialErrorMessage == null,
                statusMessage = partialErrorMessage
            )
        )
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

    private suspend fun flushPendingProductFullImages(
        onStep: (suspend () -> Unit)? = null
    ) {
        val uploadIds = com.example.util.ProductFullImageStore.getPendingUploadIds(context)
        for (pid in uploadIds) {
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
            flushProductFullImageForId(pid)
            onStep?.invoke()
        }
        val deleteIds = com.example.util.ProductFullImageStore.getPendingDeleteIds(context)
        for (pid in deleteIds) {
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
            flushProductFullImageForId(pid)
            onStep?.invoke()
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

        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = database.productDao().getProductByIdIncludingDeleted(cleanId)
            if (existing != null) {
                database.productDao().softDeleteProduct(cleanId, now)
            } else {
                deletedProductIds.add(cleanId)
                com.example.ui.screens.StorePreferences.addDeletedProductId(context, cleanId)
            }
            database.productBatchDao().deleteBatchesForProduct(cleanId)
        }
        com.example.util.ProductFullImageStore.removeLocalCacheOnly(context, cleanId)
        lastCatalogStockSyncMs.remove(cleanId)
        pendingCatalogMetaIds.remove(cleanId)
        updatePendingSyncCount()

        if (canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            scope.launch {
                val cloudRes = withTimeoutOrNull(6_000L) {
                    firestoreManager.deleteProduct(cleanId)
                }
                if (cloudRes?.isSuccess == true) {
                    database.productDao().deleteProductFromSync(cleanId)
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
        syncProductExpiryFromBatchesInternal(localBatch.productId)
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
        val existing = database.productBatchDao().getBatchById(id)
        database.productBatchDao().deleteBatchById(id)
        if (existing != null) {
            syncProductExpiryFromBatchesInternal(existing.productId)
        }
        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            firestoreManager.deleteBatch(id)
        }
    }

    private suspend fun syncProductExpiryFromBatchesInternal(productId: String) {
        val product = database.productDao().getProductById(productId) ?: return
        val productBatches = database.productBatchDao().getBatchesForProductSync(productId)
        val syncedExpiry = com.example.util.ExpiryBatchFefoEngine.resolveSyncedProductExpiryDate(
            product = product,
            productBatches = productBatches
        )
        if (syncedExpiry != product.expiryDate) {
            val updatedProduct = product.copy(expiryDate = syncedExpiry, needsSync = true)
            database.productDao().insertProduct(updatedProduct)
            if (firestoreManager.isInitialized && isNetworkConnected()) {
                val res = firestoreManager.pushProduct(updatedProduct)
                if (res.isSuccess) {
                    database.productDao().insertProduct(updatedProduct.copy(needsSync = false))
                }
            }
        }
    }

    private suspend fun pushUpdatedBatchesToCloud(batches: List<ProductBatch>) {
        if (batches.isEmpty() || !firestoreManager.isInitialized || !isNetworkConnected()) return
        val synced = mutableListOf<ProductBatch>()
        for (batch in batches) {
            val res = runCatching { firestoreManager.pushBatch(batch) }.getOrNull()
            if (res != null && res.isSuccess) {
                synced.add(batch.copy(needsSync = false))
            }
        }
        if (synced.isNotEmpty()) {
            database.productBatchDao().insertBatches(synced)
            updatePendingSyncCount()
        }
    }

    private suspend fun applyFefoDeductionForSaleItems(saleItems: List<SaleItem>) {
        val qtyByProductId = linkedMapOf<String, Double>()
        val productCache = linkedMapOf<String, Product>()
        for (item in saleItems) {
            val pid = item.productId.trim()
            if (pid.isEmpty()) continue
            val prod = productCache[pid] ?: database.productDao().getProductById(pid)?.also {
                productCache[pid] = it
            } ?: continue
            val baseQty = item.quantity * com.example.util.PosCartLogic.toBaseMultiplier(
                prod,
                item.unitType,
                item.variantBarcode
            )
            qtyByProductId[pid] = (qtyByProductId[pid] ?: 0.0) + baseQty
        }
        val batchesToPersist = mutableListOf<ProductBatch>()
        val productsToPersist = mutableListOf<Product>()
        for ((pid, deductQty) in qtyByProductId) {
            if (deductQty <= 0.0005) continue
            val existingBatches = database.productBatchDao().getBatchesForProductSync(pid)
            if (existingBatches.isEmpty()) continue
            val fefo = com.example.util.ExpiryBatchFefoEngine.deductFromBatches(
                batches = existingBatches,
                deductQty = deductQty
            )
            if (fefo.updatedBatches.isNotEmpty()) {
                batchesToPersist.addAll(fefo.updatedBatches)
                val prod = productCache[pid]
                val nextExp = fefo.nextActiveExpiryDate
                if (prod != null && !nextExp.isNullOrBlank() && nextExp != prod.expiryDate.trim()) {
                    productsToPersist.add(prod.copy(expiryDate = nextExp, needsSync = true))
                }
            }
        }
        if (batchesToPersist.isEmpty() && productsToPersist.isEmpty()) return
        database.withTransaction {
            if (batchesToPersist.isNotEmpty()) {
                database.productBatchDao().insertBatches(batchesToPersist)
            }
            if (productsToPersist.isNotEmpty()) {
                database.productDao().insertProducts(productsToPersist)
            }
        }
        updatePendingSyncCount()
        pushUpdatedBatchesToCloud(batchesToPersist)
        if (productsToPersist.isNotEmpty() && firestoreManager.isInitialized && isNetworkConnected()) {
            val prodRes = firestoreManager.pushProductsBatch(productsToPersist, emptySet())
            if (prodRes.isSuccess) {
                database.productDao().insertProducts(productsToPersist.map { it.copy(needsSync = false) })
                updatePendingSyncCount()
            }
        }
    }

    suspend fun reconcileStuckBatches(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val allProducts = database.productDao().getAllProductsSync()
            val allBatches = database.productBatchDao().getAllBatchesSync()
            val plan = com.example.util.ExpiryBatchFefoEngine.buildStuckBatchReconcilePlan(
                products = allProducts,
                allBatches = allBatches
            )
            if (!plan.hasDrift) {
                return@withContext Result.success(0)
            }
            database.withTransaction {
                if (plan.batchesToUpdate.isNotEmpty()) {
                    database.productBatchDao().insertBatches(plan.batchesToUpdate)
                }
                if (plan.productsToUpdate.isNotEmpty()) {
                    database.productDao().insertProducts(plan.productsToUpdate)
                }
            }
            updatePendingSyncCount()
            scope.launch(Dispatchers.IO) {
                pushUpdatedBatchesToCloud(plan.batchesToUpdate)
                if (plan.productsToUpdate.isNotEmpty() && firestoreManager.isInitialized && isNetworkConnected()) {
                    val prodRes = firestoreManager.pushProductsBatch(plan.productsToUpdate, emptySet())
                    if (prodRes.isSuccess) {
                        database.productDao().insertProducts(plan.productsToUpdate.map { it.copy(needsSync = false) })
                        updatePendingSyncCount()
                    }
                }
            }
            Result.success(plan.driftedProducts.size)
        } catch (e: Exception) {
            Log.e(TAG, "reconcileStuckBatches failed", e)
            Result.failure(e)
        }
    }

    suspend fun updateQuickExpiry(
        productId: String,
        batchId: String?,
        newExpiryDate: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanDate = newExpiryDate.trim()
            if (!batchId.isNullOrBlank()) {
                val batch = database.productBatchDao().getBatchById(batchId)
                    ?: return@withContext Result.failure(IllegalStateException("Batch not found"))
                saveBatch(batch.copy(expiryDate = cleanDate, needsSync = true))
                Result.success(Unit)
            } else {
                val product = database.productDao().getProductById(productId)
                    ?: return@withContext Result.failure(IllegalStateException("Product not found"))
                saveProduct(product.copy(expiryDate = cleanDate, needsSync = true))
            }
        } catch (e: Exception) {
            Log.e(TAG, "updateQuickExpiry failed", e)
            Result.failure(e)
        }
    }

    suspend fun clearSoldOutExpiryDates(productIds: List<String>? = null): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val targetSet = productIds?.toSet()
            val allProducts = database.productDao().getAllProductsSync()
            val toClear = allProducts.filter { prod ->
                prod.currentStock <= 0.0005 &&
                    prod.expiryDate.isNotBlank() &&
                    (targetSet == null || prod.id in targetSet)
            }.map { it.copy(expiryDate = "", needsSync = true) }

            if (toClear.isEmpty()) {
                return@withContext Result.success(0)
            }

            database.withTransaction {
                database.productDao().insertProducts(toClear)
            }
            updatePendingSyncCount()

            scope.launch(Dispatchers.IO) {
                if (firestoreManager.isInitialized && isNetworkConnected()) {
                    val pushRes = firestoreManager.pushProductsBatch(toClear, emptySet())
                    if (pushRes.isSuccess) {
                        database.productDao().insertProducts(toClear.map { it.copy(needsSync = false) })
                        updatePendingSyncCount()
                    }
                }
            }
            Result.success(toClear.size)
        } catch (e: Exception) {
            Log.e(TAG, "clearSoldOutExpiryDates failed", e)
            Result.failure(e)
        }
    }

    suspend fun applyClearancePrice(
        productId: String,
        batchId: String?,
        newSellingPrice: Double
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanPrice = kotlin.math.round(newSellingPrice.coerceAtLeast(0.01) * 100.0) / 100.0
            val product = database.productDao().getProductById(productId)
                ?: return@withContext Result.failure(IllegalStateException("Product not found"))
            val updatedMrp = if (product.mrp > 0.0) product.mrp else product.sellingPrice
            val updatedProduct = product.copy(
                sellingPrice = cleanPrice,
                mrp = maxOf(updatedMrp, cleanPrice),
                needsSync = true
            )
            val saveRes = saveProduct(updatedProduct)
            if (saveRes.isFailure) return@withContext saveRes

            if (!batchId.isNullOrBlank()) {
                val batch = database.productBatchDao().getBatchById(batchId)
                if (batch != null) {
                    saveBatch(batch.copy(sellingPrice = cleanPrice, needsSync = true))
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "applyClearancePrice failed", e)
            Result.failure(e)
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

    // Stock-Out / Damage Entry (Atomic Firestore batch + Room transaction + FEFO batch deduction)
    suspend fun recordStockOut(
        plan: StockOutPlan,
        targetBatchId: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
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

            val nowMs = System.currentTimeMillis()
            val updatedStock = kotlin.math.round((product.currentStock - qty).coerceAtLeast(0.0) * 1000.0) / 1000.0
            val existingBatches = database.productBatchDao().getBatchesForProductSync(product.id)
            val fefoDeduction = com.example.util.ExpiryBatchFefoEngine.deductFromBatches(
                batches = existingBatches,
                deductQty = qty,
                targetBatchId = targetBatchId,
                nowMillis = nowMs
            )
            val syncedExpiryDate = fefoDeduction.nextActiveExpiryDate ?: product.expiryDate
            val finalProduct = product.copy(
                currentStock = updatedStock,
                expiryDate = syncedExpiryDate,
                needsSync = false
            )
            val finalEntry = plan.stockOutEntry.copy(needsSync = false)
            val finalExpense = plan.linkedExpense?.copy(needsSync = false)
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
                if (fefoDeduction.updatedBatches.isNotEmpty()) {
                    database.productBatchDao().insertBatches(fefoDeduction.updatedBatches)
                }
            }

            if (fefoDeduction.updatedBatches.isNotEmpty()) {
                scope.launch(Dispatchers.IO) {
                    pushUpdatedBatchesToCloud(fefoDeduction.updatedBatches)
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
                it.copy(
                    currentStock = newStock,
                    lowStockDismissed = com.example.util.LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                        existingDismissed = it.lowStockDismissed,
                        newStock = newStock,
                        threshold = it.lowStockThreshold
                    ),
                    needsSync = false
                )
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

    /**
     * Atomically creates a new customer and, when [openingDue] > 0, inserts a single
     * OPENING_BALANCE ledger entry (with optional note and proof photo) inside one Room
     * transaction, recalculates balance strictly from ledger entries, and syncs to Firestore.
     *
     * Auto-enables SMS opt-out when the customer has no mobile number.
     */
    suspend fun createCustomerWithOpeningDue(
        customer: Customer,
        openingDue: Double = 0.0,
        openingDueNote: String = "",
        proofPhotoUri: String = ""
    ): Result<Customer> = withContext(Dispatchers.IO) {
        val cleanName = customer.name.trim()
        val cleanPhone = customer.phone.trim()
        val safeDue = if (openingDue.isNaN() || openingDue.isInfinite() || openingDue < 0.0) 0.0 else openingDue
        val finalToken = if (customer.shareToken.isBlank()) {
            com.example.util.KhataLinkHelper.generateShareToken()
        } else {
            customer.shareToken.trim()
        }
        val effectiveDontSendSms = if (cleanPhone.isBlank()) true else customer.dontSendSms
        val now = System.currentTimeMillis()
        val cleanProof = proofPhotoUri.trim()

        var localCustomer = customer.copy(
            name = cleanName,
            phone = cleanPhone,
            balance = 0.0,
            shareToken = finalToken,
            dontSendSms = effectiveDontSendSms,
            needsSync = true
        )
        var openingEntry: LedgerEntry? = null

        database.withTransaction {
            database.customerDao().insertCustomer(localCustomer)
            if (safeDue > 0.005) {
                val resolvedNote = openingDueNote.trim().ifBlank { "Opening Due" }
                val entry = LedgerEntry(
                    id = java.util.UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = localCustomer.id,
                    partyName = localCustomer.name,
                    type = "OPENING_BALANCE",
                    amount = safeDue,
                    datetime = now,
                    note = resolvedNote,
                    referenceId = "OPENING",
                    proofPhotoUri = cleanProof,
                    needsSync = true
                )
                openingEntry = entry
                database.ledgerDao().insertLedgerEntry(entry)
                val entries = database.ledgerDao().getEntriesForPartySync(localCustomer.id)
                val recalculatedBal = com.example.util.LedgerCalculator.calculateCustomerBalance(localCustomer.id, entries)
                localCustomer = localCustomer.copy(balance = recalculatedBal, needsSync = true)
                database.customerDao().insertCustomer(localCustomer)
            }
        }

        if (openingEntry != null) {
            lastCreatedLedgerEntryIdByCustomer[localCustomer.id] = openingEntry!!.id
        }
        com.example.ui.screens.StorePreferences.setCustomerSmsDisabled(context, localCustomer.id, localCustomer.dontSendSms)
        updatePendingSyncCount()

        if (firestoreManager.isInitialized) {
            val custRes = firestoreManager.saveCustomerWithShareLink(
                customer = localCustomer,
                oldShareToken = "",
                customerNameChanged = false,
                createOrRegenerateShareLink = true
            )
            if (custRes.isSuccess) {
                val entry = openingEntry
                if (entry != null) {
                    val mirrorDetails = resolveMirrorDetailsForEntry(entry)
                    val entryRes = firestoreManager.commitCustomerLedgerAndBalanceAtomically(localCustomer, entry, mirrorDetails)
                    if (entryRes.isSuccess) {
                        val syncedCust = localCustomer.copy(needsSync = false)
                        val syncedEntry = entry.copy(needsSync = false)
                        database.withTransaction {
                            database.customerDao().insertCustomer(syncedCust)
                            database.ledgerDao().insertLedgerEntry(syncedEntry)
                        }
                        updatePendingSyncCount()
                        return@withContext Result.success(syncedCust)
                    } else {
                        Log.w(TAG, "Opening due entry saved locally, pending sync: ${entryRes.exceptionOrNull()?.message}")
                    }
                } else {
                    val syncedCust = localCustomer.copy(needsSync = false)
                    database.customerDao().insertCustomer(syncedCust)
                    updatePendingSyncCount()
                    return@withContext Result.success(syncedCust)
                }
            } else {
                Log.w(TAG, "Customer saved locally, pending sync: ${custRes.exceptionOrNull()?.message}")
            }
        }

        Result.success(localCustomer)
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
        if (canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            reconcileCustomerPublicKhata(synced.id)
        }
        val latestSynced = database.customerDao().getCustomerById(synced.id) ?: synced
        Result.success(latestSynced)
    }

    suspend fun deleteCustomer(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanId = id.trim()
        if (cleanId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Customer ID is blank"))
        }
        val existing = database.customerDao().getCustomerById(cleanId)
        val now = System.currentTimeMillis()
        database.customerDao().softDeleteCustomer(cleanId, now)
        updatePendingSyncCount()

        if (canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            scope.launch {
                val res = withTimeoutOrNull(8_000L) {
                    firestoreManager.deleteCustomer(cleanId, existing?.shareToken.orEmpty())
                }
                if (res?.isSuccess == true) {
                    database.customerDao().deleteCustomerFromSync(cleanId)
                    updatePendingSyncCount()
                }
            }
        }
        Result.success(Unit)
    }

    // Customer / Supplier Khata Ledger Entry
    suspend fun addLedgerEntry(entry: LedgerEntry): Result<Unit> = withContext(Dispatchers.IO) {
        if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry) &&
            entry.type.equals("CREDIT_GIVEN", ignoreCase = true) &&
            com.example.util.CustomerCreditCashSource.fromKeyOrNull(entry.cashSource) != null
        ) {
            return@withContext cashPocketMutex.withLock {
                saveCustomerCreditWithCashSourceLocked(
                    entry = entry,
                    now = System.currentTimeMillis()
                )
            }
        }
        val localEntry = entry.copy(needsSync = true)
        var updatedCust: Customer? = null
        var updatedSup: Supplier? = null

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
            val mirrorDetails = resolveMirrorDetailsForEntry(localEntry)
            val res = when {
                updatedCust != null -> firestoreManager.commitCustomerLedgerAndBalanceAtomically(updatedCust!!, localEntry, mirrorDetails)
                updatedSup != null -> firestoreManager.commitSupplierLedgerAndBalanceAtomically(
                    updatedSupplier = updatedSup!!,
                    entry = localEntry
                )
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
                    updatedSup?.let { sup ->
                        val latest = database.supplierDao().getSupplierById(sup.id)
                        if (latest != null && latest.needsSync && kotlin.math.abs(latest.balance - sup.balance) < 0.0001) {
                            database.supplierDao().insertSupplier(latest.copy(needsSync = false))
                        }
                    }
                }
                updatePendingSyncCount()
                if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(localEntry)) {
                    triggerAutoPublicKhataSyncForCustomer(localEntry.partyId)
                }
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
        if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(localEntry) &&
            (localEntry.type.equals("CREDIT_GIVEN", ignoreCase = true) ||
                existingRow?.type.equals("CREDIT_GIVEN", ignoreCase = true))
        ) {
            val linkedMv = findLinkedCustomerCreditMovement(existingRow ?: localEntry)
            val hasExplicitSource =
                com.example.util.CustomerCreditCashSource.fromKeyOrNull(localEntry.cashSource) != null ||
                    com.example.util.CustomerCreditCashSource.fromKeyOrNull(existingRow?.cashSource) != null
            val hasLinkedCashRows = database.cashLedgerDao()
                .getEntriesBySourceRefSync(localEntry.id)
                .any { !it.isDeleted }
            if (hasExplicitSource || linkedMv != null || hasLinkedCashRows) {
                val targetSource =
                    com.example.util.CustomerCreditCashSource.fromKeyOrNull(localEntry.cashSource)
                        ?: com.example.util.CustomerCreditCashSource.fromKeyOrNull(existingRow?.cashSource)
                        ?: if (linkedMv != null) {
                            if (com.example.util.GallaRegisterCalculator.isGoodsCreditMovementType(linkedMv.type)) {
                                com.example.util.CustomerCreditCashSource.NONE
                            } else {
                                com.example.util.CustomerCreditCashSource.DRAWER
                            }
                        } else {
                            com.example.util.CustomerCreditCashSource.NONE
                        }
                return@withContext cashPocketMutex.withLock {
                    saveCustomerCreditWithCashSourceLocked(
                        entry = localEntry.copy(cashSource = targetSource.key),
                        now = System.currentTimeMillis()
                    )
                }
            }
        }
        var updatedCust: Customer? = null
        var updatedSup: Supplier? = null
        var updatedLinkedPurchase: Purchase? = null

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
                val linkedPurchaseId = when {
                    localEntry.id.startsWith("purch_pay_") -> localEntry.id.removePrefix("purch_pay_")
                    localEntry.id.startsWith("purch_credit_") -> localEntry.id.removePrefix("purch_credit_")
                    else -> localEntry.referenceId.trim().takeIf {
                        it.isNotBlank() &&
                            !it.startsWith("SUP_PAY_", ignoreCase = true) &&
                            !it.startsWith("SUP_REF_", ignoreCase = true)
                    }
                }
                val linkedPurchase = linkedPurchaseId?.let { database.purchaseDao().getPurchaseById(it) }
                if (linkedPurchase != null) {
                    val isDueIncrease = com.example.util.SupplierKhataHelper.isSupplierDueIncrease(localEntry)
                    updatedLinkedPurchase = if (isDueIncrease) {
                        val newTotal = com.example.utils.LedgerCalculator.roundMoney(localEntry.amount.coerceAtLeast(0.0))
                        val newDue = com.example.utils.LedgerCalculator.roundMoney((newTotal - linkedPurchase.amountPaid).coerceAtLeast(0.0))
                        val fallbackMode = linkedPurchase.paidVia.ifBlank { linkedPurchase.paymentMode }
                        val newPaymentMode = if (newDue > 0.005) {
                            com.example.util.SupplierPaymentModeHelper.MODE_CREDIT
                        } else {
                            com.example.util.SupplierPaymentModeHelper.normalizeCanonicalMode(fallbackMode)
                        }
                        linkedPurchase.copy(
                            totalAmount = newTotal,
                            dueAmount = newDue,
                            paymentMode = newPaymentMode,
                            needsSync = true
                        )
                    } else {
                        val newPaid = com.example.utils.LedgerCalculator.roundMoney(localEntry.amount.coerceAtLeast(0.0))
                        val extractedPaidVia = com.example.util.SupplierPaymentModeHelper.extractPaidViaFromLedgerNote(
                            note = localEntry.note,
                            totalPaid = newPaid,
                            fallbackMode = linkedPurchase.paidVia.ifBlank { linkedPurchase.paymentMode }
                        )
                        val newDue = com.example.utils.LedgerCalculator.roundMoney((linkedPurchase.totalAmount - newPaid).coerceAtLeast(0.0))
                        val newPaymentMode = if (newDue > 0.005) {
                            com.example.util.SupplierPaymentModeHelper.MODE_CREDIT
                        } else {
                            com.example.util.SupplierPaymentModeHelper.normalizeCanonicalMode(extractedPaidVia)
                        }
                        linkedPurchase.copy(
                            amountPaid = newPaid,
                            paidVia = extractedPaidVia,
                            dueAmount = newDue,
                            paymentMode = newPaymentMode,
                            needsSync = true
                        )
                    }
                    updatedLinkedPurchase?.let { database.purchaseDao().insertPurchase(it) }
                }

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
                updatedSup != null -> firestoreManager.commitSupplierLedgerAndBalanceAtomically(
                    updatedSupplier = updatedSup!!,
                    entry = localEntry,
                    linkedPurchase = updatedLinkedPurchase
                )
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
                    updatedLinkedPurchase?.let { database.purchaseDao().insertPurchase(it.copy(needsSync = false)) }
                }
                updatePendingSyncCount()
                if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(localEntry)) {
                    triggerAutoPublicKhataSyncForCustomer(localEntry.partyId)
                }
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

    // Soft-delete a Khata Ledger Entry locally, adjust balance, and push tombstone to Firestore
    suspend fun deleteLedgerEntry(entryId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = database.ledgerDao().getLedgerEntryById(entryId)
            ?: return@withContext Result.failure(IllegalStateException("Ledger entry not found"))

        if (com.example.util.SupplierKhataHelper.isSupplierRefundEntry(existing)) {
            return@withContext deleteSupplierRefund(existing.id)
        }

        if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(existing)) {
            val candidateMv = findLinkedCustomerCreditMovement(existing)
            if (candidateMv != null) {
                return@withContext deleteCashDrawerMovement(candidateMv.id)
            }
            val linkedCashRows = database.cashLedgerDao()
                .getEntriesBySourceRefSync(existing.id)
                .filter { !it.isDeleted }
            if (linkedCashRows.isNotEmpty() ||
                existing.cashSource.equals(com.example.util.CustomerCreditCashSource.RESERVE.key, ignoreCase = true)
            ) {
                return@withContext cashPocketMutex.withLock {
                    val now = System.currentTimeMillis()
                    val reversalsToSync = linkedCashRows.map { row ->
                        val oldSigned = if (row.direction.equals("OUT", true)) -row.amount else row.amount
                        val delta = when (row.pocket.trim().uppercase(java.util.Locale.ROOT)) {
                            "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                            else -> 0.0
                        }
                        row.copy(
                            isDeleted = true,
                            deletedAt = now,
                            updatedAt = now,
                            pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(row.pendingBalanceDelta + delta),
                            needsSync = true
                        )
                    }
                    if (firestoreManager.isInitialized) {
                        if (!canSyncWithFirestore() ||
                            !isNetworkConnected() ||
                            com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
                        ) {
                            return@withLock Result.failure(
                                IllegalStateException("Internet and cloud sync are required to delete linked Khata & cash pocket entries together.")
                            )
                        }
                        val delRes = firestoreManager.deleteManualCreditFromGallaAtomically(
                            movement = null,
                            ledgerEntry = existing,
                            cashLedgerReversals = reversalsToSync,
                            updatedByName = ""
                        )
                        if (delRes.isFailure) {
                            return@withLock Result.failure(
                                delRes.exceptionOrNull() ?: IllegalStateException("Failed to delete customer credit entry atomically")
                            )
                        }
                        val commitResult = delRes.getOrThrow()
                        database.withTransaction {
                            database.ledgerDao().deleteLedgerEntryFromSync(existing.id)
                            val cust = database.customerDao().getCustomerById(existing.partyId)
                            if (cust != null) {
                                database.customerDao().insertCustomer(
                                    cust.copy(balance = commitResult.customerBalance, needsSync = false)
                                )
                            }
                            val persistedRev = reverseCashLedgerEntriesInTx(linkedCashRows, now)
                            markCashLedgerEntriesSyncedInTx(persistedRev, commitResult.cashBalances)
                        }
                        updatePendingSyncCount()
                        triggerAutoPublicKhataSyncForCustomer(existing.partyId)
                        return@withLock Result.success(Unit)
                    } else {
                        database.withTransaction {
                            database.ledgerDao().deleteLedgerEntryFromSync(existing.id)
                            val cust = database.customerDao().getCustomerById(existing.partyId)
                            if (cust != null) {
                                val remaining = database.ledgerDao().getEntriesForPartySync(cust.id)
                                val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(cust.id, remaining)
                                database.customerDao().insertCustomer(cust.copy(balance = newBal, needsSync = false))
                            }
                            reverseCashLedgerEntriesInTx(linkedCashRows, now)
                        }
                        updatePendingSyncCount()
                        return@withLock Result.success(Unit)
                    }
                }
            }
        }

        val now = System.currentTimeMillis()
        var updatedCust: Customer? = null
        var updatedSup: Supplier? = null
        database.withTransaction {
            database.ledgerDao().softDeleteLedgerEntry(entryId, now)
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
        if (canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            scope.launch {
                val res = withTimeoutOrNull(8_000L) {
                    firestoreManager.deleteLedgerEntryAtomically(existing, updatedCust, updatedSup)
                }
                if (res?.isSuccess == true) {
                    database.withTransaction {
                        database.ledgerDao().deleteLedgerEntryFromSync(entryId)
                        updatedCust?.let { cust ->
                            val latest = database.customerDao().getCustomerById(cust.id)
                            if (latest != null && latest.needsSync && kotlin.math.abs(latest.balance - cust.balance) < 0.0001) {
                                database.customerDao().insertCustomer(latest.copy(needsSync = false))
                            }
                        }
                        updatedSup?.let { sup ->
                            val latest = database.supplierDao().getSupplierById(sup.id)
                            if (latest != null && latest.needsSync && kotlin.math.abs(latest.balance - sup.balance) < 0.0001) {
                                database.supplierDao().insertSupplier(latest.copy(needsSync = false))
                            }
                        }
                    }
                    updatePendingSyncCount()
                    if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(existing)) {
                        triggerAutoPublicKhataSyncForCustomer(existing.partyId)
                    }
                }
            }
        }
        Result.success(Unit)
    }

    // Customer Payment Collection
    suspend fun recordCustomerPayment(
        customerId: String,
        amount: Double,
        paymentMode: String,
        note: String,
        proofPhotoUri: String = ""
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
            proofPhotoUri = proofPhotoUri.trim(),
            needsSync = true
        )
        lastCreatedLedgerEntryIdByCustomer[customer.id] = ledgerEntry.id

        val nowMs = ledgerEntry.datetime
        val cashLedgerForPayment = buildCustomerPaymentCashLedger(
            ledgerEntryId = ledgerEntry.id,
            amount = amount,
            paymentMode = paymentMode,
            customerName = customer.name,
            shiftId = currentActiveShiftIdSync(),
            createdAtMs = nowMs
        )

        lateinit var updatedCust: Customer
        var persistedCashEntries: List<CashLedgerEntry> = emptyList()
        database.withTransaction {
            database.ledgerDao().insertLedgerEntry(ledgerEntry)
            val entries = database.ledgerDao().getEntriesForPartySync(customer.id)
            val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, entries)
            updatedCust = customer.copy(balance = newBal, needsSync = true)
            database.customerDao().insertCustomer(updatedCust)
            persistedCashEntries = persistCashLedgerEntriesInTx(cashLedgerForPayment)
        }

        updatePendingSyncCount()
        refreshKhataSyncReport()
        if (canSyncWithFirestore() && isNetworkConnected()) {
            val paymentMirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForPayment(
                entry = ledgerEntry,
                rawPaymentMode = paymentMode,
                configuredPaymentModes = com.example.data.store.StoreInfoManager.currentPaymentModes
            )
            val res = firestoreManager.commitCustomerLedgerAndBalanceAtomically(
                updatedCustomer = updatedCust,
                entry = ledgerEntry,
                mirrorDetails = paymentMirrorDetails,
                cashLedgerEntries = persistedCashEntries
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
                    markCashLedgerEntriesSyncedInTx(persistedCashEntries)
                }
                updatePendingSyncCount()
                refreshKhataSyncReport()
                triggerAutoPublicKhataSyncForCustomer(customer.id)
                return@withContext Result.success(Unit)
            } else {
                val err = res.exceptionOrNull()
                val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(
                    err,
                    "Saved locally, failed to sync payment to cloud"
                )
                DataSyncManager.recordError(
                    errorMsg = rawMsg,
                    details = err?.stackTraceToString().orEmpty(),
                    error = err,
                    collectionName = "ledger_entries, customers",
                    operation = "record_customer_payment"
                )
                return@withContext Result.failure(err ?: Exception(rawMsg))
            }
        }
        Result.success(Unit)
    }

    // Approve Payment Claim in ONE batch: status -> approved, ledger entry + public_ledger mirror + customer balance + BANK cash_ledger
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

        val claimCashLedger = if (claim.claimedAmount > 0.005) {
            listOf(
                CashLedgerEntry(
                    id = com.example.util.CashLedgerIds.claimUpi(claim.id),
                    pocket = com.example.util.CashPocket.BANK.key,
                    direction = com.example.util.LedgerDirection.IN.key,
                    amount = com.example.util.BillDiscountCalculator.round2(claim.claimedAmount),
                    type = "PAYMENT_CLAIM",
                    note = "UPI claim from ${customer.name}",
                    shiftId = currentActiveShiftIdSync(),
                    createdAt = now,
                    createdByName = confirmedBy,
                    sourceRef = claim.id,
                    pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(claim.claimedAmount),
                    updatedAt = now,
                    needsSync = true
                )
            )
        } else {
            emptyList()
        }

        var committedServerBalances: CashBalancesEntity? = null
        if (firestoreManager.isInitialized) {
            val res = firestoreManager.approvePaymentClaimAtomically(
                claim = updatedClaim,
                confirmedBy = confirmedBy,
                ledgerEntry = ledgerEntry,
                updatedCustomer = updatedCust,
                cashLedgerEntries = claimCashLedger,
                onCashBalancesCommitted = { committedServerBalances = it }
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
            if (firestoreManager.isInitialized) {
                if (claimCashLedger.isNotEmpty()) {
                    database.cashLedgerDao().insertEntries(
                        claimCashLedger.map { it.copy(needsSync = false, pendingBalanceDelta = 0.0) }
                    )
                }
                if (committedServerBalances != null) {
                    reconcileLocalCashBalancesInTx(committedServerBalances)
                }
            } else if (claimCashLedger.isNotEmpty()) {
                persistCashLedgerEntriesInTx(claimCashLedger)
            }
        }
        paymentClaimAlertTracker.markClaimsSeen(listOf(claim.id))
        updatePendingSyncCount()
        triggerAutoPublicKhataSyncForCustomer(customer.id)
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
        val shiftId = currentActiveShiftIdSync()
        val nowMs = System.currentTimeMillis()
        val cashLedgerEntries = buildExpenseCashLedger(localExpense, shiftId, nowMs)
        var persistedCashEntries: List<CashLedgerEntry> = emptyList()
        database.withTransaction {
            database.expenseDao().insertExpense(localExpense)
            persistedCashEntries = persistCashLedgerEntriesInTx(cashLedgerEntries)
        }
        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val res = firestoreManager.pushExpense(
                expense = localExpense,
                cashLedgerEntries = persistedCashEntries
            )
            if (res.isSuccess) {
                database.withTransaction {
                    database.expenseDao().insertExpense(localExpense.copy(needsSync = false))
                    markCashLedgerEntriesSyncedInTx(persistedCashEntries)
                }
                updatePendingSyncCount()
            }
        }
    }

    suspend fun deleteExpense(id: String) = withContext(Dispatchers.IO) {
        val existing = database.expenseDao().getExpenseById(id)
        if (existing != null && StockOutAccountingHelper.isAutoGeneratedStockOutExpense(existing)) {
            return@withContext
        }
        val nowMs = System.currentTimeMillis()
        val linkedCashEntries = database.cashLedgerDao().getEntriesBySourceRefSync(id)
        var persistedReversals: List<CashLedgerEntry> = emptyList()
        database.withTransaction {
            database.expenseDao().deleteExpenseById(id)
            if (linkedCashEntries.isNotEmpty()) {
                persistedReversals = reverseCashLedgerEntriesInTx(linkedCashEntries, nowMs)
            }
        }
        updatePendingSyncCount()
        if (firestoreManager.isInitialized) {
            val delRes = firestoreManager.deleteExpense(id, persistedReversals)
            if (delRes.isSuccess && persistedReversals.isNotEmpty()) {
                database.withTransaction {
                    markCashLedgerEntriesSyncedInTx(persistedReversals)
                }
                updatePendingSyncCount()
            }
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
        note: String,
        cashSourcePlan: com.example.util.SupplierCashPaymentPlan? = null,
        includeOwnerAddedCash: Boolean = false,
        createdByName: String = "",
        proofPhotoUri: String = ""
    ) = withContext(Dispatchers.IO) {
        val supplier = database.supplierDao().getSupplierById(supplierId) ?: return@withContext
        val nowMs = System.currentTimeMillis()
        val entry = LedgerEntry(
            id = UUID.randomUUID().toString(),
            partyType = "SUPPLIER",
            partyId = supplier.id,
            partyName = supplier.name,
            type = "PAYMENT_MADE",
            amount = amount,
            datetime = nowMs,
            note = if (note.isBlank()) "Payment made via $paidVia" else "$note ($paidVia)",
            referenceId = "SUP_PAY_${nowMs}",
            proofPhotoUri = proofPhotoUri.trim(),
            needsSync = true
        )
        val shiftId = currentActiveShiftIdSync()
        val cashLedgerEntries = buildSupplierPaymentCashLedger(
            paymentKey = entry.id,
            isPurchaseBill = false,
            totalPaid = amount,
            paidVia = paidVia,
            note = note,
            supplierName = supplier.name,
            shiftId = shiftId,
            createdAtMs = nowMs,
            createdByName = createdByName,
            sourceRef = entry.id,
            cashSourcePlan = cashSourcePlan,
            includeOwnerAddedCash = includeOwnerAddedCash
        )

        lateinit var updatedSupplier: Supplier
        var persistedCashEntries: List<CashLedgerEntry> = emptyList()
        database.withTransaction {
            database.ledgerDao().insertLedgerEntry(entry)
            val entries = database.ledgerDao().getEntriesForPartySync(supplier.id)
            val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(supplier.id, entries)
            updatedSupplier = supplier.copy(balance = newBal, needsSync = true)
            database.supplierDao().insertSupplier(updatedSupplier)
            persistedCashEntries = persistCashLedgerEntriesInTx(cashLedgerEntries)
        }

        updatePendingSyncCount()
        refreshKhataSyncReport()
        if (canSyncWithFirestore() && isNetworkConnected()) {
            scope.launch {
                var committedBalances: CashBalancesEntity? = null
                val pushRes = firestoreManager.pushSupplierPaymentAndLedgerAtomically(
                    ledgerEntry = entry,
                    updatedSupplier = updatedSupplier,
                    cashLedgerEntries = persistedCashEntries,
                    updatedByName = createdByName,
                    onCashBalancesCommitted = { committedBalances = it }
                )
                if (pushRes.isSuccess) {
                    database.withTransaction {
                        database.ledgerDao().insertLedgerEntry(entry.copy(needsSync = false))
                        database.supplierDao().insertSupplier(updatedSupplier.copy(needsSync = false))
                        markCashLedgerEntriesSyncedInTx(persistedCashEntries, committedBalances)
                    }
                    updatePendingSyncCount()
                    refreshKhataSyncReport()
                } else {
                    val err = pushRes.exceptionOrNull()
                    val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(
                        err,
                        "Supplier payment saved locally; failed to sync to cloud"
                    )
                    DataSyncManager.recordError(
                        errorMsg = rawMsg,
                        details = err?.stackTraceToString().orEmpty(),
                        error = err,
                        collectionName = "ledger_entries, suppliers",
                        operation = "record_supplier_payment"
                    )
                }
            }
        }
    }

    private val purchaseSaveLocalStore = object : com.example.data.sync.PurchaseUpdateLocalStore {
        override suspend fun getPurchaseById(purchaseId: String): Purchase? =
            database.purchaseDao().getPurchaseById(purchaseId)
        override suspend fun getProductsByIds(productIds: List<String>): List<Product> =
            database.productDao().getProductsByIds(productIds)
        override suspend fun getSupplierById(supplierId: String): Supplier? =
            database.supplierDao().getSupplierById(supplierId)
        override suspend fun getLedgerEntriesForParty(supplierId: String): List<LedgerEntry> =
            database.ledgerDao().getEntriesForPartySync(supplierId)
        override suspend fun insertPurchase(purchase: Purchase) =
            database.purchaseDao().insertPurchase(purchase)
        override suspend fun insertPurchaseItems(items: List<PurchaseItem>) =
            database.purchaseItemDao().insertPurchaseItems(items)
        override suspend fun insertProducts(products: List<Product>) =
            database.productDao().insertProducts(products)
        override suspend fun insertBatches(batches: List<ProductBatch>) =
            database.productBatchDao().insertBatches(batches)
        override suspend fun insertLedgerEntries(entries: List<LedgerEntry>) =
            database.ledgerDao().insertLedgerEntries(entries)
        override suspend fun insertSupplier(supplier: Supplier) =
            database.supplierDao().insertSupplier(supplier)
        override suspend fun getItemsForPurchaseSync(purchaseId: String): List<PurchaseItem> =
            database.purchaseItemDao().getItemsForPurchaseSync(purchaseId)
        override suspend fun deleteItemsForPurchase(purchaseId: String) =
            database.purchaseItemDao().deleteItemsForPurchase(purchaseId)
        override suspend fun getBatchesByIdPrefix(prefix: String): List<ProductBatch> =
            database.productBatchDao().getBatchesByIdPrefix(prefix)
        override suspend fun deleteBatchesByIds(ids: List<String>) =
            database.productBatchDao().deleteBatchesByIds(ids)
        override suspend fun getEntriesByReferenceId(referenceId: String): List<LedgerEntry> =
            database.ledgerDao().getEntriesByReferenceId(referenceId)
        override suspend fun getLedgerEntryById(entryId: String): LedgerEntry? =
            database.ledgerDao().getLedgerEntryById(entryId)
        override suspend fun <T> runInTransaction(block: suspend () -> T): T =
            database.withTransaction { block() }
    }

    // Purchase Management: ONE Room transaction on Dispatchers.IO; zero Firestore blocking in save path.
    suspend fun recordPurchase(
        purchase: Purchase,
        items: List<PurchaseItem>,
        priceUpdates: Map<String, com.example.util.ProductPriceUpdate> = emptyMap(),
        cashSourcePlan: com.example.util.SupplierCashPaymentPlan? = null,
        includeOwnerAddedCash: Boolean = false,
        createdByName: String = ""
    ): com.example.data.sync.PurchaseSaveOutcome = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val resolvedCashPocket = com.example.util.CashPocketEngine.resolvePrimaryCashPocketKey(
            paidVia = purchase.paidVia.ifBlank { purchase.paymentMode },
            amountPaid = purchase.amountPaid,
            plan = cashSourcePlan,
            selectedSource = com.example.util.SupplierCashSource.fromKeyOrNull(purchase.cashPocket)
                ?: com.example.util.SupplierCashSource.DRAWER
        )
        val purchaseWithPocket = if (purchase.cashPocket == resolvedCashPocket) {
            purchase
        } else {
            purchase.copy(cashPocket = resolvedCashPocket)
        }
        val outcome = com.example.data.sync.PurchaseSaveCoordinator.savePurchaseAtomically(
            local = purchaseSaveLocalStore,
            purchase = purchaseWithPocket,
            items = items,
            priceUpdates = priceUpdates,
            nowMs = nowMs
        )

        Log.i(
            TAG,
            "PurchaseBillSave: id=${outcome.purchase.id} alreadySaved=${outcome.alreadySaved} " +
                "items=${outcome.items.size} products=${outcome.updatedProducts.size} " +
                "batches=${outcome.createdBatches.size} roomTxMs=${outcome.roomTxMs}ms totalMs=${outcome.totalMs}ms"
        )

        if (outcome.alreadySaved) {
            return@withContext outcome
        }

        val shiftId = currentActiveShiftIdSync()
        val purchaseCashEntries = if (outcome.purchase.amountPaid > 0.005) {
            buildSupplierPaymentCashLedger(
                paymentKey = outcome.purchase.id,
                isPurchaseBill = true,
                totalPaid = outcome.purchase.amountPaid,
                paidVia = outcome.purchase.paidVia.ifBlank { outcome.purchase.paymentMode },
                note = outcome.purchase.notes,
                supplierName = outcome.purchase.supplierName,
                shiftId = shiftId,
                createdAtMs = outcome.purchase.datetime.takeIf { it > 0L } ?: nowMs,
                createdByName = createdByName,
                sourceRef = outcome.purchase.id,
                cashSourcePlan = cashSourcePlan,
                includeOwnerAddedCash = includeOwnerAddedCash
            )
        } else {
            emptyList()
        }
        val persistedCashEntries = if (purchaseCashEntries.isNotEmpty()) {
            database.withTransaction {
                persistCashLedgerEntriesInTx(purchaseCashEntries)
            }
        } else {
            emptyList()
        }

        // Compute which updated products should mirror to public_catalog in background
        val catalogMirrorIds = outcome.stockDeltas
            .filter { delta ->
                val mutationType = com.example.util.OnlineCatalogPublisher.classifyProductMutation(
                    delta.previousProduct,
                    delta.updatedProduct
                )
                mutationType == com.example.util.CatalogMutationType.FULL_METADATA ||
                    shouldMirrorStockChange(
                        delta.productId,
                        delta.previousProduct.currentStock,
                        delta.updatedProduct.currentStock,
                        nowMs
                    )
            }
            .map { it.productId }
            .toSet()

        // Completely non-blocking background sync: ONE WriteBatch (or queued needsSync via SyncWorker when offline)
        scope.launch(Dispatchers.IO) {
            updatePendingSyncCount()
            val canPushNow = canSyncWithFirestore() &&
                isNetworkConnected() &&
                !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

            if (!canPushNow) {
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                return@launch
            }

            val bgStartNs = System.nanoTime()
            val pushRes = firestoreManager.pushPurchaseBundleAtomically(
                purchase = outcome.purchase,
                items = outcome.items,
                updatedProducts = outcome.updatedProducts,
                catalogMirrorIds = catalogMirrorIds,
                batches = outcome.createdBatches,
                ledgerEntries = outcome.ledgerEntries,
                updatedSupplier = outcome.updatedSupplier,
                cashLedgerEntries = persistedCashEntries,
                updatedByName = createdByName
            )
            val bgMs = (System.nanoTime() - bgStartNs) / 1_000_000L

            if (pushRes.isSuccess) {
                database.withTransaction {
                    database.purchaseDao().insertPurchase(outcome.purchase.copy(needsSync = false))
                    if (outcome.updatedProducts.isNotEmpty()) {
                        database.productDao().insertProducts(outcome.updatedProducts.map { it.copy(needsSync = false) })
                    }
                    if (outcome.createdBatches.isNotEmpty()) {
                        database.productBatchDao().insertBatches(outcome.createdBatches.map { it.copy(needsSync = false) })
                    }
                    if (outcome.ledgerEntries.isNotEmpty()) {
                        database.ledgerDao().insertLedgerEntries(outcome.ledgerEntries.map { it.copy(needsSync = false) })
                    }
                    outcome.updatedSupplier?.let { sup ->
                        database.supplierDao().insertSupplier(sup.copy(needsSync = false))
                    }
                    if (persistedCashEntries.isNotEmpty()) {
                        markCashLedgerEntriesSyncedInTx(persistedCashEntries)
                    }
                }
                if (catalogMirrorIds.isNotEmpty()) {
                    markCatalogSynced(catalogMirrorIds, nowMs)
                }
                Log.i(TAG, "PurchaseBillSave background WriteBatch synced id=${outcome.purchase.id} in ${bgMs}ms")
            } else {
                Log.w(TAG, "PurchaseBillSave background WriteBatch deferred for id=${outcome.purchase.id} after ${bgMs}ms: ${pushRes.exceptionOrNull()?.message}")
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            }
            updatePendingSyncCount()
        }

        outcome
    }

    suspend fun updatePurchase(
        purchase: Purchase,
        items: List<PurchaseItem>,
        priceUpdates: Map<String, com.example.util.ProductPriceUpdate> = emptyMap(),
        cashSourcePlan: com.example.util.SupplierCashPaymentPlan? = null,
        includeOwnerAddedCash: Boolean = false,
        createdByName: String = ""
    ): com.example.data.sync.PurchaseUpdateOutcome = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val fallbackShiftId = currentActiveShiftIdSync()
        val resolvedCashPocket = com.example.util.CashPocketEngine.resolvePrimaryCashPocketKey(
            paidVia = purchase.paidVia.ifBlank { purchase.paymentMode },
            amountPaid = purchase.amountPaid,
            plan = cashSourcePlan,
            selectedSource = com.example.util.SupplierCashSource.fromKeyOrNull(purchase.cashPocket)
                ?: com.example.util.SupplierCashSource.DRAWER
        )
        val purchaseWithPocket = if (purchase.cashPocket == resolvedCashPocket) {
            purchase
        } else {
            purchase.copy(cashPocket = resolvedCashPocket)
        }
        val outcome = com.example.data.sync.PurchaseSaveCoordinator.updatePurchaseAtomically(
            local = purchaseSaveLocalStore,
            purchase = purchaseWithPocket,
            items = items,
            priceUpdates = priceUpdates,
            nowMs = nowMs,
            onReconcileCashLedgerInTx = { updatedPurchase ->
                val existingCashRows = database.cashLedgerDao().getEntriesBySourceRefSync(updatedPurchase.id)
                val targetShiftId = existingCashRows
                    .firstOrNull { !it.isDeleted && it.shiftId.isNotBlank() }
                    ?.shiftId
                    ?: fallbackShiftId
                val desiredCashEntries = if (updatedPurchase.amountPaid > 0.005) {
                    buildSupplierPaymentCashLedger(
                        paymentKey = updatedPurchase.id,
                        isPurchaseBill = true,
                        totalPaid = updatedPurchase.amountPaid,
                        paidVia = updatedPurchase.paidVia.ifBlank { updatedPurchase.paymentMode },
                        note = updatedPurchase.notes,
                        supplierName = updatedPurchase.supplierName,
                        shiftId = targetShiftId,
                        createdAtMs = updatedPurchase.datetime.takeIf { it > 0L } ?: nowMs,
                        createdByName = createdByName,
                        sourceRef = updatedPurchase.id,
                        cashSourcePlan = cashSourcePlan,
                        includeOwnerAddedCash = includeOwnerAddedCash
                    )
                } else {
                    emptyList()
                }
                reconcileCashLedgerEntriesForSourceRefInTx(
                    sourceRef = updatedPurchase.id,
                    desiredEntries = desiredCashEntries,
                    nowMs = nowMs
                )
            }
        )

        Log.i(
            TAG,
            "PurchaseBillUpdate: id=${outcome.purchase.id} items=${outcome.items.size} " +
                "products=${outcome.updatedProducts.size} batches=${outcome.upsertedBatches.size} " +
                "delItems=${outcome.deletedPurchaseItemIds.size} delBatches=${outcome.deletedBatchIds.size} " +
                "cashLegs=${outcome.cashLedgerEntries.size} roomTxMs=${outcome.roomTxMs}ms totalMs=${outcome.totalMs}ms"
        )

        val catalogMirrorIds = outcome.stockDeltas
            .filter { delta ->
                val mutationType = com.example.util.OnlineCatalogPublisher.classifyProductMutation(
                    delta.previousProduct,
                    delta.updatedProduct
                )
                mutationType == com.example.util.CatalogMutationType.FULL_METADATA ||
                    shouldMirrorStockChange(
                        delta.productId,
                        delta.previousProduct.currentStock,
                        delta.updatedProduct.currentStock,
                        nowMs
                    )
            }
            .map { it.productId }
            .toSet()

        scope.launch(Dispatchers.IO) {
            updatePendingSyncCount()
            val canPushNow = canSyncWithFirestore() &&
                isNetworkConnected() &&
                !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

            if (!canPushNow) {
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                return@launch
            }

            val pushRes = firestoreManager.pushPurchaseBundleAtomically(
                purchase = outcome.purchase,
                items = outcome.items,
                updatedProducts = outcome.updatedProducts,
                catalogMirrorIds = catalogMirrorIds,
                batches = outcome.upsertedBatches,
                ledgerEntries = outcome.upsertedLedgerEntries,
                updatedSuppliers = outcome.updatedSuppliers,
                deletedPurchaseItemIds = outcome.deletedPurchaseItemIds,
                deletedBatchIds = outcome.deletedBatchIds,
                deletedLedgerEntries = outcome.deletedLedgerEntries,
                cashLedgerEntries = outcome.cashLedgerEntries,
                updatedByName = createdByName
            )

            if (pushRes.isSuccess) {
                database.withTransaction {
                    database.purchaseDao().insertPurchase(outcome.purchase.copy(needsSync = false))
                    if (outcome.updatedProducts.isNotEmpty()) {
                        database.productDao().insertProducts(outcome.updatedProducts.map { it.copy(needsSync = false) })
                    }
                    if (outcome.upsertedBatches.isNotEmpty()) {
                        database.productBatchDao().insertBatches(outcome.upsertedBatches.map { it.copy(needsSync = false) })
                    }
                    if (outcome.upsertedLedgerEntries.isNotEmpty()) {
                        database.ledgerDao().insertLedgerEntries(outcome.upsertedLedgerEntries.map { it.copy(needsSync = false) })
                    }
                    outcome.deletedLedgerEntries.forEach { delEntry ->
                        database.ledgerDao().deleteLedgerEntryFromSync(delEntry.id)
                    }
                    if (outcome.updatedSuppliers.isNotEmpty()) {
                        outcome.updatedSuppliers.forEach { sup ->
                            database.supplierDao().insertSupplier(sup.copy(needsSync = false))
                        }
                    }
                    if (outcome.cashLedgerEntries.isNotEmpty()) {
                        markCashLedgerEntriesSyncedInTx(outcome.cashLedgerEntries)
                    }
                }
                if (catalogMirrorIds.isNotEmpty()) {
                    markCatalogSynced(catalogMirrorIds, nowMs)
                }
            } else {
                Log.w(TAG, "PurchaseBillUpdate background WriteBatch deferred for id=${outcome.purchase.id}: ${pushRes.exceptionOrNull()?.message}")
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            }
            updatePendingSyncCount()
        }

        outcome
    }

    suspend fun deletePurchase(purchaseId: String) = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val existingPurchase = database.purchaseDao().getPurchaseById(purchaseId)
        val localItemIds = database.purchaseItemDao().getItemsForPurchaseSync(purchaseId).map { it.id }
        val linkedLedgerEntries = database.ledgerDao().getEntriesByReferenceId(purchaseId)
            .filter { it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank() }
        val linkedCashEntries = database.cashLedgerDao().getEntriesBySourceRefSync(purchaseId)
        var updatedSupplier: Supplier? = null
        var persistedCashReversals: List<CashLedgerEntry> = emptyList()

        database.withTransaction {
            database.purchaseDao().deletePurchaseById(purchaseId)
            database.purchaseItemDao().deleteItemsForPurchase(purchaseId)
            if (linkedLedgerEntries.isNotEmpty()) {
                database.ledgerDao().softDeleteLedgerEntriesByReferenceId(purchaseId, nowMs)
            }
            if (linkedCashEntries.isNotEmpty()) {
                persistedCashReversals = reverseCashLedgerEntriesInTx(linkedCashEntries, nowMs)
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
        if (firestoreManager.isInitialized && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            val res = firestoreManager.deletePurchaseWithLedgerAtomically(
                purchaseId = purchaseId,
                linkedLedgerEntries = linkedLedgerEntries,
                updatedSupplier = updatedSupplier,
                cashLedgerReversals = persistedCashReversals,
                deletedPurchaseItemIds = localItemIds
            )
            if (res.isSuccess) {
                database.withTransaction {
                    linkedLedgerEntries.forEach { database.ledgerDao().deleteLedgerEntryFromSync(it.id) }
                    updatedSupplier?.let {
                        database.supplierDao().insertSupplier(it.copy(needsSync = false))
                    }
                    if (persistedCashReversals.isNotEmpty()) {
                        markCashLedgerEntriesSyncedInTx(persistedCashReversals)
                    }
                }
                updatePendingSyncCount()
            } else {
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            }
        } else if (persistedCashReversals.isNotEmpty()) {
            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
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
        updatePendingSyncCount()
    }

    suspend fun deleteEmployee(id: String) = withContext(Dispatchers.IO) {
        database.employeeDao().deleteEmployeeById(id)
        if (canSyncWithFirestore()) {
            firestoreManager.deleteEmployee(id)
        }
        updatePendingSyncCount()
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
        updatePendingSyncCount()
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
        updatePendingSyncCount()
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
        updatePendingSyncCount()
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
        updatePendingSyncCount()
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
                paymentMode = paymentMode.ifBlank { "CASH" },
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
                paymentMode = "CASH",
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
        try {
            val existingSale = database.saleDao().getSaleByIdIncludingDeleted(sale.id)
            if (existingSale != null && !existingSale.isHeld) {
                Log.w(TAG, "Ignoring already-recorded sale ${sale.id}")
                return@withContext Result.success(Unit)
            }

            val nowMs = System.currentTimeMillis()
            val resolvedDeviceId = sale.createdByDeviceId.ifBlank {
                com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
            }
            val resolvedDeviceName = sale.createdByDeviceName.ifBlank {
                com.example.ui.screens.StorePreferences.getDeviceDisplayName()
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
                val couponPaise = com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(sale.couponDiscountAmount.coerceAtLeast(0.0))
                val loyaltyPaise = com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(sale.loyaltyDiscountAmount.coerceAtLeast(0.0))
                val expectedBeforeRound = (computedSubtotalPaise - computedDiscountPaise - couponPaise - loyaltyPaise + sale.deliveryChargePaise.coerceAtLeast(0L)).coerceAtLeast(0L)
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
                discountApprovedBy = normalizedApprovedBy.orEmpty(),
                createdByDeviceId = resolvedDeviceId,
                createdByDeviceName = resolvedDeviceName
            )

            // Verify customer exists before mutating anything if this sale creates a Khata due or excess deposit;
            // also look up registered customer on Cash/UPI bills so loyalty points & lastPurchaseAt update.
            val requiresKhataCustomer = localSale.dueAmount > 0.005 || depositExtra
            val originalCustomer: Customer? = when {
                requiresKhataCustomer -> {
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
                }
                localSale.customerId.isNotBlank() -> {
                    database.customerDao().getCustomerById(localSale.customerId)
                        ?: selectedCustomerFallback?.takeIf { it.id == localSale.customerId }
                }
                else -> null
            }

            // Pre-compute cumulative stock deductions per productId and FEFO batch deductions
            val originalProductsMap = linkedMapOf<String, Product>()
            val updatedProductsMap = linkedMapOf<String, Product>()
            val deductedQtyByProductId = linkedMapOf<String, Double>()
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
                    deductedQtyByProductId[currentProd.id] =
                        (deductedQtyByProductId[currentProd.id] ?: 0.0) + deductBaseQty
                    val newStock = (currentProd.currentStock - deductBaseQty).coerceAtLeast(0.0)
                    updatedProductsMap[currentProd.id] = currentProd.copy(currentStock = newStock, needsSync = true)
                }
            }

            val fefoUpdatedBatches = mutableListOf<ProductBatch>()
            for ((pid, deductQty) in deductedQtyByProductId) {
                if (deductQty <= 0.0005) continue
                val existingBatches = database.productBatchDao().getBatchesForProductSync(pid)
                if (existingBatches.isEmpty()) continue
                val fefo = com.example.util.ExpiryBatchFefoEngine.deductFromBatches(
                    batches = existingBatches,
                    deductQty = deductQty,
                    nowMillis = nowMs
                )
                if (fefo.updatedBatches.isNotEmpty()) {
                    fefoUpdatedBatches.addAll(fefo.updatedBatches)
                    val nextExp = fefo.nextActiveExpiryDate
                    val cur = updatedProductsMap[pid]
                    if (cur != null && !nextExp.isNullOrBlank() && nextExp != cur.expiryDate.trim()) {
                        updatedProductsMap[pid] = cur.copy(expiryDate = nextExp, needsSync = true)
                    }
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

            // Reward Coupon usage increment (if applied)
            var originalCoupon: RewardCoupon? = null
            var updatedCoupon: RewardCoupon? = null
            if (localSale.appliedCouponCode.isNotBlank()) {
                val foundCoupon = database.rewardCouponDao().getCouponByCode(localSale.appliedCouponCode.trim())
                if (foundCoupon != null && !foundCoupon.isDeleted) {
                    originalCoupon = foundCoupon
                    updatedCoupon = foundCoupon.copy(
                        usedCount = foundCoupon.usedCount + 1,
                        updatedAt = nowMs,
                        needsSync = true
                    )
                }
            }

            // Loyalty points redeem + earn ledger updates for registered customers
            val loyaltyTransactionsList = mutableListOf<LoyaltyTransaction>()
            if (originalCustomer != null) {
                val loyaltyCfg = com.example.ui.screens.StorePreferences.getLoyaltyConfig(context)
                val baseCustomer = updatedCustomer ?: originalCustomer
                val actualRedeemed = localSale.loyaltyPointsRedeemed
                    .coerceIn(0.0, baseCustomer.loyaltyPoints.coerceAtLeast(0.0))
                val earnedPoints = if (localSale.loyaltyPointsEarned > 0.0) {
                    localSale.loyaltyPointsEarned
                } else {
                    com.example.util.LoyaltyCouponCalculator.calculatePointsEarned(
                        netPayable = localSale.finalAmount,
                        dueAmount = localSale.dueAmount,
                        config = loyaltyCfg
                    )
                }
                if (kotlin.math.abs(actualRedeemed - localSale.loyaltyPointsRedeemed) > 0.001 ||
                    kotlin.math.abs(earnedPoints - localSale.loyaltyPointsEarned) > 0.001
                ) {
                    localSale = localSale.copy(
                        loyaltyPointsRedeemed = actualRedeemed,
                        loyaltyPointsEarned = earnedPoints
                    )
                }
                val nextPointsBalance = com.example.util.BillDiscountCalculator.round2(
                    (baseCustomer.loyaltyPoints - actualRedeemed + earnedPoints).coerceAtLeast(0.0)
                )
                val nextLifetimePoints = com.example.util.BillDiscountCalculator.round2(
                    (baseCustomer.lifetimeLoyaltyPoints + earnedPoints).coerceAtLeast(0.0)
                )
                updatedCustomer = baseCustomer.copy(
                    loyaltyPoints = nextPointsBalance,
                    lifetimeLoyaltyPoints = nextLifetimePoints,
                    lastPurchaseAt = maxOf(baseCustomer.lastPurchaseAt, localSale.datetime),
                    needsSync = true
                )
                val billLabel = com.example.util.BengaliReceiptTranslator.formatBillNumber(localSale.id)
                if (actualRedeemed > 0.001) {
                    loyaltyTransactionsList.add(
                        LoyaltyTransaction(
                            id = UUID.randomUUID().toString(),
                            customerId = originalCustomer.id,
                            customerName = originalCustomer.name,
                            saleId = localSale.id,
                            type = com.example.util.LoyaltyCouponCalculator.TYPE_REDEEM,
                            pointsDelta = -actualRedeemed,
                            rupeeValue = localSale.loyaltyDiscountAmount,
                            datetime = localSale.datetime,
                            note = "Redeemed on Bill $billLabel",
                            staffId = localSale.staffId,
                            staffName = localSale.staffName,
                            updatedAt = nowMs,
                            isDeleted = false,
                            deletedAt = 0L,
                            needsSync = true
                        )
                    )
                }
                if (earnedPoints > 0.001) {
                    loyaltyTransactionsList.add(
                        LoyaltyTransaction(
                            id = UUID.randomUUID().toString(),
                            customerId = originalCustomer.id,
                            customerName = originalCustomer.name,
                            saleId = localSale.id,
                            type = com.example.util.LoyaltyCouponCalculator.TYPE_EARN,
                            pointsDelta = earnedPoints,
                            rupeeValue = com.example.util.LoyaltyCouponCalculator.pointsToRupees(earnedPoints, loyaltyCfg),
                            datetime = localSale.datetime,
                            note = "Earned on Bill $billLabel",
                            staffId = localSale.staffId,
                            staffName = localSale.staffName,
                            updatedAt = nowMs,
                            isDeleted = false,
                            deletedAt = 0L,
                            needsSync = true
                        )
                    )
                }
            }

            val saleCashLedgerEntries = buildSaleCashLedgerEntries(
                sale = localSale,
                shiftId = currentActiveShiftIdSync()
            )
            var persistedSaleCashEntries: List<CashLedgerEntry> = emptyList()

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
                    if (updatedCoupon != null) {
                        database.rewardCouponDao().insertCoupon(updatedCoupon)
                    }
                    if (loyaltyTransactionsList.isNotEmpty()) {
                        database.loyaltyTransactionDao().insertTransactions(loyaltyTransactionsList)
                    }
                    if (fefoUpdatedBatches.isNotEmpty()) {
                        database.productBatchDao().insertBatches(fefoUpdatedBatches)
                    }
                    if (saleCashLedgerEntries.isNotEmpty()) {
                        persistedSaleCashEntries = persistCashLedgerEntriesInTx(saleCashLedgerEntries)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Atomic local Room sale transaction failed", e)
                return@withContext Result.failure(e)
            }

            if (fefoUpdatedBatches.isNotEmpty() && isAutomaticBackgroundPushAllowed()) {
                scope.launch(Dispatchers.IO) {
                    pushUpdatedBatchesToCloud(fefoUpdatedBatches)
                }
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
                if (!isAutomaticBackgroundPushAllowed()) {
                    // Strict download-only phone mode while tablet (default) migration is pending:
                    // keep the sale safely committed in local Room with needsSync = true (never fail or roll back).
                    Log.i(TAG, "Sale ${localSale.id} saved locally in download-only mode until tablet migration finishes.")
                    refreshOfflineMissingBillsSummary()
                    return@withContext Result.success(Unit)
                }
                if (isNetworkConnected()) {
                    var committedBalances: CashBalancesEntity? = null
                    val batchResult = withTimeoutOrNull(10_000L) {
                        firestoreManager.commitSaleAtomically(
                            sale = localSale,
                            items = normalizedItems,
                            updatedProducts = updatedProducts,
                            updatedCustomer = updatedCustomer,
                            ledgerEntry = creditLedgerEntry,
                            ledgerEntries = listOfNotNull(paymentLedgerEntry),
                            catalogMirrorProducts = catalogMirrorProducts,
                            updatedCoupon = updatedCoupon,
                            loyaltyTransactions = loyaltyTransactionsList,
                            cashLedgerEntries = persistedSaleCashEntries,
                            updatedByName = localSale.staffName,
                            onCashBalancesCommitted = { committedBalances = it }
                        )
                    }

                    when {
                        batchResult == null -> {
                            // Network stalled/dropped mid-commit: keep offline-first local transaction (needsSync = true)
                            scope.launch {
                                var retryCommittedBalances: CashBalancesEntity? = null
                                val retryRes = firestoreManager.commitSaleAtomically(
                                    sale = localSale,
                                    items = normalizedItems,
                                    updatedProducts = updatedProducts,
                                    updatedCustomer = updatedCustomer,
                                    ledgerEntry = creditLedgerEntry,
                                    ledgerEntries = listOfNotNull(paymentLedgerEntry),
                                    catalogMirrorProducts = catalogMirrorProducts,
                                    updatedCoupon = updatedCoupon,
                                    loyaltyTransactions = loyaltyTransactionsList,
                                    cashLedgerEntries = persistedSaleCashEntries,
                                    updatedByName = localSale.staffName,
                                    onCashBalancesCommitted = { retryCommittedBalances = it }
                                )
                                if (retryRes.isSuccess && localSale.id !in deletedSaleIds) {
                                    markSaleBundleSynced(
                                        localSale = localSale,
                                        updatedProducts = updatedProducts,
                                        updatedCustomer = updatedCustomer,
                                        ledgerEntries = ledgerEntriesList,
                                        catalogMirrorIds = catalogMirrorIds,
                                        updatedCoupon = updatedCoupon,
                                        loyaltyTransactions = loyaltyTransactionsList,
                                        cashLedgerEntries = persistedSaleCashEntries,
                                        serverCashBalances = retryCommittedBalances
                                    )
                                }
                            }
                        }
                        batchResult.isSuccess -> {
                            if (localSale.id !in deletedSaleIds) {
                                markSaleBundleSynced(
                                    localSale = localSale,
                                    updatedProducts = updatedProducts,
                                    updatedCustomer = updatedCustomer,
                                    ledgerEntries = ledgerEntriesList,
                                    catalogMirrorIds = catalogMirrorIds,
                                    updatedCoupon = updatedCoupon,
                                    loyaltyTransactions = loyaltyTransactionsList,
                                    cashLedgerEntries = persistedSaleCashEntries,
                                    serverCashBalances = committedBalances
                                )
                            }
                        }
                        else -> {
                            // Firestore batch rejected: roll back local Room transaction so nothing is saved
                            rollbackLocalSaleTransaction(
                                saleId = localSale.id,
                                originalProducts = originalProducts,
                                originalCustomer = originalCustomer,
                                ledgerEntryIds = ledgerEntriesList.map { it.id },
                                originalCoupon = originalCoupon,
                                loyaltyTransactionIds = loyaltyTransactionsList.map { it.id },
                                cashLedgerEntries = persistedSaleCashEntries
                            )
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
                        var offlineCommittedBalances: CashBalancesEntity? = null
                        val offlineRes = firestoreManager.commitSaleAtomically(
                            sale = localSale,
                            items = normalizedItems,
                            updatedProducts = updatedProducts,
                            updatedCustomer = updatedCustomer,
                            ledgerEntry = creditLedgerEntry,
                            ledgerEntries = listOfNotNull(paymentLedgerEntry),
                            catalogMirrorProducts = catalogMirrorProducts,
                            updatedCoupon = updatedCoupon,
                            loyaltyTransactions = loyaltyTransactionsList,
                            cashLedgerEntries = persistedSaleCashEntries,
                            updatedByName = localSale.staffName,
                            onCashBalancesCommitted = { offlineCommittedBalances = it }
                        )
                        if (offlineRes.isSuccess && localSale.id !in deletedSaleIds) {
                            markSaleBundleSynced(
                                localSale = localSale,
                                updatedProducts = updatedProducts,
                                updatedCustomer = updatedCustomer,
                                ledgerEntries = ledgerEntriesList,
                                catalogMirrorIds = catalogMirrorIds,
                                updatedCoupon = updatedCoupon,
                                loyaltyTransactions = loyaltyTransactionsList,
                                cashLedgerEntries = persistedSaleCashEntries,
                                serverCashBalances = offlineCommittedBalances
                            )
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
        catalogMirrorIds: List<String> = emptyList(),
        updatedCoupon: RewardCoupon? = null,
        loyaltyTransactions: List<LoyaltyTransaction> = emptyList(),
        cashLedgerEntries: List<CashLedgerEntry> = emptyList(),
        serverCashBalances: CashBalancesEntity? = null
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
            if (updatedCoupon != null) {
                database.rewardCouponDao().insertCoupon(updatedCoupon.copy(needsSync = false))
            }
            if (loyaltyTransactions.isNotEmpty()) {
                database.loyaltyTransactionDao().insertTransactions(
                    loyaltyTransactions.map { it.copy(needsSync = false) }
                )
            }
            if (cashLedgerEntries.isNotEmpty()) {
                markCashLedgerEntriesSyncedInTx(cashLedgerEntries, serverCashBalances)
            }
        }
        if (catalogMirrorIds.isNotEmpty()) {
            markCatalogSynced(catalogMirrorIds)
        }
        updatePendingSyncCount()
        val touchedCustomerIds = buildSet {
            updatedCustomer?.id?.takeIf { it.isNotBlank() }?.let { add(it) }
            for (entry in ledgerEntries) {
                if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                    add(entry.partyId)
                }
            }
        }
        for (custId in touchedCustomerIds) {
            triggerAutoPublicKhataSyncForCustomer(custId)
        }
    }

    private suspend fun rollbackLocalSaleTransaction(
        saleId: String,
        originalProducts: List<Product>,
        originalCustomer: Customer?,
        ledgerEntryIds: List<String>,
        originalCoupon: RewardCoupon? = null,
        loyaltyTransactionIds: List<String> = emptyList(),
        cashLedgerEntries: List<CashLedgerEntry> = emptyList()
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
                if (originalCoupon != null) {
                    database.rewardCouponDao().insertCoupon(originalCoupon)
                }
                if (loyaltyTransactionIds.isNotEmpty()) {
                    database.loyaltyTransactionDao().deleteTransactionsByIdsFromSync(loyaltyTransactionIds)
                }
                if (cashLedgerEntries.isNotEmpty()) {
                    val (revReserve, revBank) = com.example.util.CashPocketEngine.computeBalanceDeltas(
                        cashLedgerEntries.map {
                            it.copy(direction = if (it.direction == "IN") "OUT" else "IN")
                        }
                    )
                    adjustLocalBalancesInTx(revReserve, revBank)
                    database.cashLedgerDao().deleteEntriesByIdsFromSync(cashLedgerEntries.map { it.id })
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to roll back local sale transaction $saleId", e)
        }
    }

    // Hold Sale (never alters product stock or Khata; syncs live to Firestore /held_bills)
    suspend fun holdSale(sale: Sale, items: List<SaleItem>) = withContext(Dispatchers.IO) {
        val normalizedItems = normalizeSaleItemsWithProducts(items)
        val deviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
        val deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()
        val heldSale = sale.copy(
            isHeld = true,
            paymentMode = "HOLD",
            heldByDeviceId = sale.heldByDeviceId.ifBlank { deviceId },
            heldByDeviceName = sale.heldByDeviceName.ifBlank { deviceName },
            needsSync = true
        )
        deletedHeldSaleIds.remove(heldSale.id)
        pendingHeldDeleteIds.remove(heldSale.id)
        com.example.ui.screens.StorePreferences.removeDeletedHeldSaleId(context, heldSale.id)
        com.example.ui.screens.StorePreferences.removePendingHeldDeleteId(context, heldSale.id)

        database.withTransaction {
            database.saleDao().insertSale(heldSale)
            database.saleItemDao().deleteItemsForSale(heldSale.id)
            if (normalizedItems.isNotEmpty()) {
                database.saleItemDao().insertSaleItems(normalizedItems)
            }
        }
        updatePendingSyncCount()

        if (canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            val pushRes = withTimeoutOrNull(8_000L) {
                firestoreManager.pushHeldBill(heldSale, normalizedItems)
            }
            if (pushRes?.isSuccess == true &&
                heldSale.id !in deletedHeldSaleIds &&
                heldSale.id !in pendingHeldDeleteIds
            ) {
                database.saleDao().insertSale(heldSale.copy(needsSync = false))
                updatePendingSyncCount()
            }
        }
    }

    // Delete Held Sale (local + Firestore /held_bills)
    suspend fun deleteHeldSale(saleId: String) = withContext(Dispatchers.IO) {
        val cleanId = saleId.trim()
        if (cleanId.isBlank()) return@withContext
        deletedHeldSaleIds.add(cleanId)
        com.example.ui.screens.StorePreferences.addDeletedHeldSaleId(context, cleanId)
        pendingHeldDeleteIds.add(cleanId)
        com.example.ui.screens.StorePreferences.addPendingHeldDeleteId(context, cleanId)

        database.withTransaction {
            database.saleDao().deleteSaleById(cleanId)
            database.saleItemDao().deleteItemsForSale(cleanId)
        }
        updatePendingSyncCount()

        if (canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            scope.launch {
                val res = withTimeoutOrNull(8_000L) {
                    firestoreManager.deleteHeldBill(cleanId)
                }
                if (res?.isSuccess == true) {
                    pendingHeldDeleteIds.remove(cleanId)
                    com.example.ui.screens.StorePreferences.removePendingHeldDeleteId(context, cleanId)
                    updatePendingSyncCount()
                }
            }
        }
    }

    /**
     * Atomically claims a held bill on Firestore so only the first device receives it.
     * Removes the local Room held bill row upon claim or when another device already claimed it.
     */
    suspend fun resumeHeldBill(
        sale: Sale,
        fallbackItems: List<SaleItem>
    ): HeldBillResumeResult = withContext(Dispatchers.IO) {
        val billId = sale.id.trim()
        if (billId.isBlank()) return@withContext HeldBillResumeResult.AlreadyResumed
        if (!inFlightHeldResumeIds.add(billId)) {
            return@withContext HeldBillResumeResult.AlreadyInProgress
        }
        try {
            val localSale = database.saleDao().getSaleById(billId)
            val localItems = database.saleItemDao().getItemsForSaleSync(billId).ifEmpty { fallbackItems }

            val canAttemptCloudClaim = canSyncWithFirestore() &&
                isNetworkConnected() &&
                !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

            if (canAttemptCloudClaim) {
                when (val claim = firestoreManager.claimAndDeleteHeldBillAtomically(billId)) {
                    is com.example.data.firestore.HeldBillClaimResult.Claimed -> {
                        deletedHeldSaleIds.add(billId)
                        com.example.ui.screens.StorePreferences.addDeletedHeldSaleId(context, billId)
                        pendingHeldDeleteIds.remove(billId)
                        com.example.ui.screens.StorePreferences.removePendingHeldDeleteId(context, billId)
                        database.withTransaction {
                            database.saleDao().deleteSaleById(billId)
                            database.saleItemDao().deleteItemsForSale(billId)
                        }
                        updatePendingSyncCount()
                        val resolvedItems = normalizeSaleItemsWithProducts(
                            claim.items.ifEmpty { localItems }
                        )
                        HeldBillResumeResult.Claimed(claim.sale, resolvedItems)
                    }
                    is com.example.data.firestore.HeldBillClaimResult.AlreadyResumed -> {
                        deletedHeldSaleIds.add(billId)
                        com.example.ui.screens.StorePreferences.addDeletedHeldSaleId(context, billId)
                        pendingHeldDeleteIds.remove(billId)
                        com.example.ui.screens.StorePreferences.removePendingHeldDeleteId(context, billId)
                        database.withTransaction {
                            database.saleDao().deleteSaleById(billId)
                            database.saleItemDao().deleteItemsForSale(billId)
                        }
                        updatePendingSyncCount()
                        if (localSale != null && localSale.needsSync) {
                            // Unsynced offline held bill created only on this device
                            HeldBillResumeResult.Claimed(
                                localSale,
                                normalizeSaleItemsWithProducts(localItems)
                            )
                        } else {
                            HeldBillResumeResult.AlreadyResumed
                        }
                    }
                    is com.example.data.firestore.HeldBillClaimResult.Failed -> {
                        if (!isNetworkConnected() && localSale != null) {
                            deletedHeldSaleIds.add(billId)
                            com.example.ui.screens.StorePreferences.addDeletedHeldSaleId(context, billId)
                            if (!localSale.needsSync) {
                                pendingHeldDeleteIds.add(billId)
                                com.example.ui.screens.StorePreferences.addPendingHeldDeleteId(context, billId)
                            }
                            database.withTransaction {
                                database.saleDao().deleteSaleById(billId)
                                database.saleItemDao().deleteItemsForSale(billId)
                            }
                            updatePendingSyncCount()
                            HeldBillResumeResult.Claimed(
                                localSale,
                                normalizeSaleItemsWithProducts(localItems)
                            )
                        } else {
                            HeldBillResumeResult.Failed(claim.errorMessage)
                        }
                    }
                }
            } else {
                // Offline fallback: resume locally and queue cloud deletion if it was previously synced
                if (localSale == null) {
                    return@withContext HeldBillResumeResult.AlreadyResumed
                }
                deletedHeldSaleIds.add(billId)
                com.example.ui.screens.StorePreferences.addDeletedHeldSaleId(context, billId)
                if (!localSale.needsSync) {
                    pendingHeldDeleteIds.add(billId)
                    com.example.ui.screens.StorePreferences.addPendingHeldDeleteId(context, billId)
                }
                database.withTransaction {
                    database.saleDao().deleteSaleById(billId)
                    database.saleItemDao().deleteItemsForSale(billId)
                }
                updatePendingSyncCount()
                HeldBillResumeResult.Claimed(
                    localSale,
                    normalizeSaleItemsWithProducts(localItems)
                )
            }
        } finally {
            inFlightHeldResumeIds.remove(billId)
        }
    }

    suspend fun dismissDuplicateWarning(saleId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanId = saleId.trim()
        if (cleanId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Blank saleId"))
        val existing = database.saleDao().getSaleById(cleanId)
            ?: return@withContext Result.failure(IllegalStateException("Sale not found"))
        if (existing.duplicateDismissed) {
            return@withContext Result.success(Unit)
        }
        database.saleDao().updateDuplicateDismissed(cleanId, true)
        updatePendingSyncCount()

        if (canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            val res = withTimeoutOrNull(8_000L) {
                firestoreManager.updateSaleDuplicateDismissed(cleanId, true)
            }
            if (res?.isSuccess == true) {
                database.saleDao().markSaleSynced(cleanId)
                updatePendingSyncCount()
            }
        }
        Result.success(Unit)
    }

    // Soft-delete Sale locally (isDeleted = 1, deletedAt, needsSync = 1), atomically reverse
    // product stock and customer Khata balance, then delete in Firestore (sales, sale_items,
    // ledger_entries, public_ledger & khata_accounts mirrors, public_bills) and purge the local
    // row ONLY after Firestore confirms. When offline, stays queued in Room and syncs on reconnect.
    suspend fun deleteSale(saleId: String) = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val outcome = com.example.data.sync.SaleDeletionSyncCoordinator.softDeleteLocallyAndReverse(
            local = saleDeletionLocalStore,
            saleId = saleId,
            deletedAtMs = nowMs
        ) ?: return@withContext

        val linkedCashEntries = database.cashLedgerDao().getEntriesBySourceRefSync(saleId)
        if (linkedCashEntries.isNotEmpty()) {
            database.withTransaction {
                reverseCashLedgerEntriesInTx(linkedCashEntries, nowMs)
            }
        }

        deletedSaleIds.add(saleId)
        com.example.ui.screens.StorePreferences.addDeletedSaleId(context, saleId)
        updatePendingSyncCount()

        val catalogMirrorIds = outcome.stockChanges
            .filter { (prodId, oldStock, newStock) ->
                shouldMirrorStockChange(prodId, oldStock, newStock, nowMs)
            }
            .map { it.first }
            .toSet()

        val canSyncNow = canSyncWithFirestore() &&
            isNetworkConnected() &&
            !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

        if (canSyncNow) {
            scope.launch {
                var allConfirmed = true
                if (outcome.restoredProducts.isNotEmpty()) {
                    val prodRes = firestoreManager.pushProductsBatch(outcome.restoredProducts, catalogMirrorIds)
                    if (prodRes.isSuccess) {
                        database.productDao().insertProducts(
                            outcome.restoredProducts.map { it.copy(needsSync = false) }
                        )
                        markCatalogSynced(catalogMirrorIds, nowMs)
                    } else {
                        allConfirmed = false
                    }
                }

                val deleteRes = com.example.data.sync.SaleDeletionSyncCoordinator.pushSoftDeletedSaleAndConfirm(
                    local = saleDeletionLocalStore,
                    cloud = saleDeletionCloudGateway,
                    sale = outcome.sale,
                    precomputedItemIds = outcome.itemIds,
                    precomputedLedgerIds = outcome.ledgerEntryIds,
                    precomputedUpdatedCustomer = outcome.updatedCustomer
                )
                if (deleteRes.isSuccess) {
                    if (pendingSaleDeleteIds.remove(saleId)) {
                        com.example.ui.screens.StorePreferences.removePendingSaleDeleteId(context, saleId)
                    }
                    val revTx = outcome.loyaltyReversalTx
                    if (revTx != null) {
                        val pushTxRes = firestoreManager.pushPendingRecordsInMixedBatches(
                            payload = com.example.data.firestore.PendingSyncPayload(
                                loyaltyTransactions = listOf(revTx)
                            ),
                            maxWritesBudget = 2,
                            onBatchCommitted = {
                                database.loyaltyTransactionDao().insertTransaction(revTx.copy(needsSync = false))
                            }
                        )
                        if (pushTxRes.failed) {
                            allConfirmed = false
                        }
                    }
                } else {
                    allConfirmed = false
                }

                if (!allConfirmed) {
                    com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                }
                updatePendingSyncCount()
            }
        } else {
            // Offline or quota-paused: tombstone + restored stock + updated customer stay in Room
            // with needsSync = 1 and flush automatically once connectivity returns.
            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
        }
    }

    // Record Sale Return or Replacement / Exchange
    suspend fun recordSaleReturn(saleReturn: SaleReturn, returnItems: List<ReturnItem>) = withContext(Dispatchers.IO) {
        val normalizedItems = returnItems.map { item ->
            item.copy(
                id = item.id.ifBlank { UUID.randomUUID().toString() },
                returnId = saleReturn.id
            )
        }
        val computedReturnedAmount = if (saleReturn.returnedAmount > 0.0) {
            saleReturn.returnedAmount
        } else {
            com.example.util.ReturnExchangeCalculator.round2(
                normalizedItems
                    .filterNot { com.example.util.ReturnExchangeCalculator.isReplacementItem(it) }
                    .sumOf { it.subtotal }
            )
        }
        val computedExchangeAmount = if (saleReturn.exchangeAmount > 0.0) {
            saleReturn.exchangeAmount
        } else {
            com.example.util.ReturnExchangeCalculator.round2(
                normalizedItems
                    .filter { com.example.util.ReturnExchangeCalculator.isReplacementItem(it) }
                    .sumOf { it.subtotal }
            )
        }
        val localReturn = saleReturn.copy(
            voucherNumber = saleReturn.voucherNumber.ifBlank { saleReturn.id },
            returnedAmount = computedReturnedAmount,
            exchangeAmount = computedExchangeAmount,
            needsSync = true
        )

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
                    lowStockDismissed = com.example.util.LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                        existingDismissed = prod.lowStockDismissed,
                        newStock = newStock,
                        threshold = prod.lowStockThreshold
                    ),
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
                lateinit var updatedCust: Customer
                database.withTransaction {
                    database.ledgerDao().insertLedgerEntry(ledgerEntry)
                    val partyEntries = database.ledgerDao().getEntriesForPartySync(customer.id)
                    val newBalance = com.example.util.LedgerCalculator.calculateCustomerBalance(customer.id, partyEntries)
                    updatedCust = customer.copy(
                        balance = newBalance,
                        needsSync = true
                    )
                    database.customerDao().insertCustomer(updatedCust)
                }

                if (firestoreManager.isInitialized && isAutomaticBackgroundPushAllowed()) {
                    scope.launch {
                        val mirrorDetails = resolveMirrorDetailsForEntry(ledgerEntry)
                        val res = firestoreManager.commitCustomerLedgerAndBalanceAtomically(
                            updatedCustomer = updatedCust,
                            entry = ledgerEntry,
                            mirrorDetails = mirrorDetails
                        )
                        if (res.isSuccess) {
                            database.withTransaction {
                                database.customerDao().insertCustomer(updatedCust.copy(needsSync = false))
                                database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                            }
                            updatePendingSyncCount()
                            triggerAutoPublicKhataSyncForCustomer(customer.id)
                        }
                    }
                }
            }
        }

        updatePendingSyncCount()

        if (firestoreManager.isInitialized && isAutomaticBackgroundPushAllowed()) {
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
                lowStockDismissed = com.example.util.LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                    existingDismissed = prod.lowStockDismissed,
                    newStock = newStock,
                    threshold = prod.lowStockThreshold
                ),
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
    private suspend fun applyCommittedMixedBatchToLocal(
        committed: com.example.data.firestore.CommittedPendingBatch,
        payload: com.example.data.firestore.PendingSyncPayload,
        syncNowMs: Long
    ) {
        val productDao = database.productDao()
        val batchDao = database.productBatchDao()
        val customerDao = database.customerDao()
        val saleDao = database.saleDao()
        val expenseDao = database.expenseDao()
        val ledgerDao = database.ledgerDao()
        val stockOutDao = database.stockOutDao()
        val supplierDao = database.supplierDao()
        val purchaseDao = database.purchaseDao()
        val saleReturnDao = database.saleReturnDao()
        val cashClosingDao = database.cashRegisterClosingDao()
        val cashMovementDao = database.cashDrawerMovementDao()
        val cashLedgerDao = database.cashLedgerDao()
        val rewardCouponDao = database.rewardCouponDao()
        val loyaltyTxDao = database.loyaltyTransactionDao()
        val stockTransferDao = database.stockTransferDao()
        val shop2PaymentDao = database.shop2PaymentDao()
        val shop2ShortageDao = database.shop2ShortageDao()

        if (committed.productIds.isNotEmpty()) {
            val byId = payload.products.associateBy { it.id }
            val done = committed.productIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) productDao.insertProducts(done)
        }
        if (committed.mirroredCatalogProductIds.isNotEmpty()) {
            markCatalogSynced(committed.mirroredCatalogProductIds, syncNowMs)
        }
        if (committed.batchIds.isNotEmpty()) {
            val byId = payload.batches.associateBy { it.id }
            val done = committed.batchIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) batchDao.insertBatches(done)
        }
        if (committed.customerIds.isNotEmpty()) {
            val byId = payload.customers.associateBy { it.id }
            val done = committed.customerIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) customerDao.insertCustomers(done)
        }
        if (committed.saleIds.isNotEmpty()) {
            val byId = payload.salesWithItems.associateBy({ it.first.id }, { it.first })
            val locallyDeletedNow = saleDao.getDeletedSaleIdsSync().toSet()
            val done = committed.saleIds
                .filter { it !in deletedSaleIds && it !in locallyDeletedNow }
                .mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) saleDao.insertSales(done)
        }
        if (committed.heldBillIds.isNotEmpty()) {
            val byId = payload.heldBillsWithItems.associateBy({ it.first.id }, { it.first })
            val done = committed.heldBillIds
                .filter { it !in deletedHeldSaleIds && it !in pendingHeldDeleteIds }
                .mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) saleDao.insertSales(done)
        }
        if (committed.expenseIds.isNotEmpty()) {
            val byId = payload.expenses.associateBy { it.id }
            val done = committed.expenseIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) expenseDao.insertExpenses(done)
        }
        if (committed.ledgerIds.isNotEmpty()) {
            val byId = payload.ledgerEntries.associateBy { it.id }
            val done = committed.ledgerIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) ledgerDao.insertLedgerEntries(done)
        }
        if (committed.stockOutIds.isNotEmpty()) {
            val byId = payload.stockOuts.associateBy { it.id }
            val done = committed.stockOutIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) stockOutDao.insertStockOuts(done)
        }
        if (committed.supplierIds.isNotEmpty()) {
            val byId = payload.suppliers.associateBy { it.id }
            val done = committed.supplierIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) supplierDao.insertSuppliers(done)
        }
        if (committed.purchaseIds.isNotEmpty()) {
            val byId = payload.purchasesWithItems.associateBy({ it.first.id }, { it.first })
            val done = committed.purchaseIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) purchaseDao.insertPurchases(done)
        }
        if (committed.returnIds.isNotEmpty()) {
            val byId = payload.returnsWithItems.associateBy({ it.first.id }, { it.first })
            val done = committed.returnIds
                .filter { it !in deletedReturnIds }
                .mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) saleReturnDao.insertReturns(done)
        }
        if (committed.cashClosingIds.isNotEmpty()) {
            val byId = payload.cashClosings.associateBy { it.id }
            val toUpsert = mutableListOf<CashRegisterClosing>()
            val toPurge = mutableListOf<String>()
            committed.cashClosingIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) toPurge.add(id) else toUpsert.add(row.copy(needsSync = false))
            }
            if (toUpsert.isNotEmpty()) cashClosingDao.insertClosings(toUpsert)
            deleteInChunks(toPurge) { cashClosingDao.deleteClosingsByIdsFromSync(it) }
        }
        if (committed.cashMovementIds.isNotEmpty()) {
            val byId = payload.cashMovements.associateBy { it.id }
            val toUpsert = mutableListOf<CashDrawerMovement>()
            val toPurge = mutableListOf<String>()
            committed.cashMovementIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) toPurge.add(id) else toUpsert.add(row.copy(needsSync = false))
            }
            if (toUpsert.isNotEmpty()) cashMovementDao.insertMovements(toUpsert)
            deleteInChunks(toPurge) { cashMovementDao.deleteMovementsByIdsFromSync(it) }
        }
        if (committed.cashLedgerIds.isNotEmpty()) {
            val byId = payload.cashLedgers.associateBy { it.id }
            val toUpsert = mutableListOf<CashLedgerEntry>()
            val toPurge = mutableListOf<String>()
            committed.cashLedgerIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) {
                    toPurge.add(id)
                } else {
                    toUpsert.add(row.copy(needsSync = false, pendingBalanceDelta = 0.0))
                }
            }
            if (toUpsert.isNotEmpty()) cashLedgerDao.insertEntries(toUpsert)
            deleteInChunks(toPurge) { cashLedgerDao.deleteEntriesByIdsFromSync(it) }
            val localBal = database.cashBalancesDao().getMainBalancesSync()
            if (!shouldDeferRemoteCashBalanceOverwrite(localBal, committed.committedCashBalances?.updatedAt ?: 0L)) {
                reconcileLocalCashBalancesInTx(committed.committedCashBalances)
            }
        } else if (committed.committedCashBalances != null) {
            val localBal = database.cashBalancesDao().getMainBalancesSync()
            if (!shouldDeferRemoteCashBalanceOverwrite(localBal, committed.committedCashBalances.updatedAt)) {
                reconcileLocalCashBalancesInTx(committed.committedCashBalances)
            }
        }
        if (committed.rewardCouponIds.isNotEmpty()) {
            val byId = payload.rewardCoupons.associateBy { it.id }
            val toUpsert = mutableListOf<RewardCoupon>()
            val toPurge = mutableListOf<String>()
            committed.rewardCouponIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) toPurge.add(id) else toUpsert.add(row.copy(needsSync = false))
            }
            if (toUpsert.isNotEmpty()) rewardCouponDao.insertCoupons(toUpsert)
            deleteInChunks(toPurge) { rewardCouponDao.deleteCouponsByIdsFromSync(it) }
        }
        if (committed.loyaltyTransactionIds.isNotEmpty()) {
            val byId = payload.loyaltyTransactions.associateBy { it.id }
            val toUpsert = mutableListOf<LoyaltyTransaction>()
            val toPurge = mutableListOf<String>()
            committed.loyaltyTransactionIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) toPurge.add(id) else toUpsert.add(row.copy(needsSync = false))
            }
            if (toUpsert.isNotEmpty()) loyaltyTxDao.insertTransactions(toUpsert)
            deleteInChunks(toPurge) { loyaltyTxDao.deleteTransactionsByIdsFromSync(it) }
        }
        if (committed.stockTransferIds.isNotEmpty()) {
            val byId = payload.stockTransfers.associateBy { it.id }
            val toUpsert = mutableListOf<StockTransfer>()
            val toPurge = mutableListOf<String>()
            committed.stockTransferIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) toPurge.add(id) else toUpsert.add(row.copy(needsSync = false))
            }
            if (toUpsert.isNotEmpty()) stockTransferDao.insertTransfers(toUpsert)
            deleteInChunks(toPurge) { stockTransferDao.deleteTransfersByIdsFromSync(it) }
        }
        if (committed.shop2PaymentIds.isNotEmpty()) {
            val byId = payload.shop2Payments.associateBy { it.id }
            val toUpsert = mutableListOf<Shop2Payment>()
            val toPurge = mutableListOf<String>()
            committed.shop2PaymentIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) toPurge.add(id) else toUpsert.add(row.copy(needsSync = false))
            }
            if (toUpsert.isNotEmpty()) shop2PaymentDao.insertPayments(toUpsert)
            deleteInChunks(toPurge) { shop2PaymentDao.deletePaymentsByIdsFromSync(it) }
        }
        if (committed.shop2ShortageIds.isNotEmpty()) {
            val byId = payload.shop2Shortages.associateBy { it.id }
            val toUpsert = mutableListOf<Shop2ShortageItem>()
            val toPurge = mutableListOf<String>()
            committed.shop2ShortageIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) toPurge.add(id) else toUpsert.add(row.copy(needsSync = false))
            }
            if (toUpsert.isNotEmpty()) shop2ShortageDao.insertShortages(toUpsert)
            deleteInChunks(toPurge) { shop2ShortageDao.deleteShortagesByIdsFromSync(it) }
        }
        if (committed.shop2ChargeIds.isNotEmpty()) {
            val shop2ChargeDao = database.shop2ChargeDao()
            val byId = payload.shop2Charges.associateBy { it.id }
            val toUpsert = mutableListOf<Shop2Charge>()
            val toPurge = mutableListOf<String>()
            committed.shop2ChargeIds.forEach { id ->
                val row = byId[id] ?: return@forEach
                if (row.isDeleted) toPurge.add(id) else toUpsert.add(row.copy(needsSync = false))
            }
            if (toUpsert.isNotEmpty()) shop2ChargeDao.insertCharges(toUpsert)
            deleteInChunks(toPurge) { shop2ChargeDao.deleteChargesByIdsFromSync(it) }
        }
        if (committed.employeeIds.isNotEmpty()) {
            val byId = payload.employees.associateBy { it.id }
            val done = committed.employeeIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) database.employeeDao().insertEmployees(done)
        }
        if (committed.employeeAttendanceIds.isNotEmpty()) {
            val byId = payload.employeeAttendances.associateBy { it.id }
            val done = committed.employeeAttendanceIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) database.employeeAttendanceDao().insertAttendances(done)
        }
        if (committed.employeeSalaryDueIds.isNotEmpty()) {
            val byId = payload.employeeSalaryDues.associateBy { it.id }
            val done = committed.employeeSalaryDueIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) database.employeeSalaryDao().insertSalaryDues(done)
        }
        if (committed.employeeSalaryPaymentIds.isNotEmpty()) {
            val byId = payload.employeeSalaryPayments.associateBy { it.id }
            val done = committed.employeeSalaryPaymentIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) database.employeeSalaryDao().insertSalaryPayments(done)
        }
        if (committed.employeeAdvanceIds.isNotEmpty()) {
            val byId = payload.employeeAdvances.associateBy { it.id }
            val done = committed.employeeAdvanceIds.mapNotNull { byId[it]?.copy(needsSync = false) }
            if (done.isNotEmpty()) database.employeeSalaryDao().insertAdvances(done)
        }
        com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, committed.writeOpsCount)
    }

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

        val syncNowMs = System.currentTimeMillis()
        val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
        val isMigrationActive = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)
        val isUserStarted = com.example.ui.screens.StorePreferences.isDefaultDbMigrationUserStarted(context)
        if (firestoreManager.getConnectedDatabaseId() == com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID &&
            isMigrationActive &&
            (!isTablet || !isUserStarted)
        ) {
            Log.i(TAG, "pushPendingLocalChanges blocked: manual tablet Start is required before uploading to (default).")
            updatePendingSyncCount()
            refreshDefaultDbMigrationProgress(isUploading = false)
            return@withContext true
        }
        val payload = buildPendingSyncPayload(syncNowMs = syncNowMs, isMigrationActive = isMigrationActive)

        refreshDefaultDbMigrationProgress(
            isUploading = payload.totalPendingEntities > 0,
            stageLabel = if (isMigrationActive) "Uploading Room batches to (default)..." else ""
        )

        val batchResult = if (payload.totalPendingEntities > 0) {
            firestoreManager.pushPendingRecordsInMixedBatches(
                payload = payload,
                maxWritesBudget = Int.MAX_VALUE,
                onBatchCommitted = { committed ->
                    applyCommittedMixedBatchToLocal(
                        committed = committed,
                        payload = payload,
                        syncNowMs = syncNowMs
                    )
                    updatePendingSyncCount()
                    refreshDefaultDbMigrationProgress(
                        isUploading = true,
                        stageLabel = if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)) {
                            "Uploading records to (default)..."
                        } else {
                            ""
                        }
                    )
                }
            )
        } else {
            com.example.data.firestore.PendingBatchSyncResult()
        }

        if (batchResult.quotaExceeded) {
            stopSync()
            updatePendingSyncCount()
            refreshDefaultDbMigrationProgress(
                isUploading = false,
                stageLabel = "Paused for cloud quota",
                lastError = batchResult.errorMessage
            )
            return@withContext false
        }

        val (anyFailed, abortedForQuota) = flushPendingDeletionsAndAuxiliaryStores(batchResult)
        if (abortedForQuota) {
            return@withContext false
        }

        updatePendingSyncCount()
        val remainingPending = DataSyncManager.pendingSyncCount.value
        val migrationStillPending = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)

        if (!anyFailed && remainingPending == 0 && migrationStillPending) {
            com.example.ui.screens.StorePreferences.setDefaultDbMigrationPending(context, false)
            com.example.ui.screens.StorePreferences.setDefaultDbMigrationCompleted(context, true)
            publishDefaultDbMigrationCompletedIfTablet()
        }

        val migrationActiveNow = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)

        refreshDefaultDbMigrationProgress(
            isUploading = false,
            stageLabel = when {
                remainingPending == 0 && !anyFailed -> "All local data uploaded to (default)"
                anyFailed -> "Upload stopped — tap Resume to continue"
                migrationActiveNow && remainingPending > 0 -> "Upload paused ($remainingPending remaining)"
                else -> ""
            },
            lastError = if (anyFailed) (batchResult.errorMessage ?: DataSyncManager.lastError.value) else null
        )

        if (!anyFailed && migrationActiveNow && remainingPending > 0) {
            val summary = "Uploaded ${batchResult.committedEntities} records • $remainingPending remaining for (default) migration"
            com.example.util.QuotaCircuitBreaker.recordChunkRunSummary(context, summary, remainingPending)
            DataSyncManager.setStatus(SyncStatus.OFFLINE)
            return@withContext false
        }

        if (!anyFailed && remainingPending == 0) {
            com.example.util.QuotaCircuitBreaker.recordChunkRunSummary(context, null, 0)
            val msg = if (batchResult.committedEntities > 0) {
                "Synced ${batchResult.committedEntities} local records in paced batches"
            } else {
                "All local changes synced with Firestore"
            }
            DataSyncManager.recordSuccess(msg)
            DataSyncManager.setStatus(SyncStatus.LIVE_ACTIVE)
        } else if (!anyFailed) {
            DataSyncManager.setStatus(SyncStatus.OFFLINE)
        } else {
            DataSyncManager.setStatus(SyncStatus.ERROR)
        }

        !anyFailed
    }

    private suspend fun buildPendingSyncPayload(
        syncNowMs: Long,
        isMigrationActive: Boolean
    ): com.example.data.firestore.PendingSyncPayload {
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

        val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
        val allowLegacyDataBackfill = isTablet && (
            !isMigrationActive ||
                com.example.ui.screens.StorePreferences.isDefaultDbMigrationUserStarted(context)
            )
        val phoneGuardActive = !isTablet && com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        fun <T> guardList(table: String, items: List<T>, idSelector: (T) -> String): List<T> {
            if (!phoneGuardActive) return items
            return items.filter { !com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, table, idSelector(it)) }
        }

        val rawPendingProducts = guardList("products", productDao.getProductsNeedingSync()) { it.id }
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

        val mirrorIds = pendingProducts.filter { prod ->
            !prod.isDeleted && (
                isMigrationActive ||
                    prod.id in pendingCatalogMetaIds ||
                    shouldMirrorStockChange(
                        productId = prod.id,
                        oldStock = prod.currentStock,
                        newStock = prod.currentStock,
                        nowMs = syncNowMs
                    )
                )
        }.map { it.id }.toSet()

        if (allowLegacyDataBackfill && !com.example.ui.screens.StorePreferences.isHeldBillsMigrationDone(context)) {
            val deviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
            val deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()
            database.withTransaction {
                val legacyHeld = saleDao.getAllHeldSalesSync().filter {
                    !it.needsSync &&
                        it.id !in deletedHeldSaleIds &&
                        it.id !in pendingHeldDeleteIds
                }
                if (legacyHeld.isNotEmpty()) {
                    val migrated = legacyHeld.map { held ->
                        held.copy(
                            isHeld = true,
                            paymentMode = "HOLD",
                            heldByDeviceId = held.heldByDeviceId.ifBlank { deviceId },
                            heldByDeviceName = held.heldByDeviceName.ifBlank { deviceName },
                            needsSync = true
                        )
                    }
                    saleDao.insertSales(migrated)
                }
            }
            com.example.ui.screens.StorePreferences.setHeldBillsMigrationDone(context, true)
        }

        val pendingSalesWithItems = guardList("sales", saleDao.getCompletedSalesNeedingSync()) { it.id }.map { sale ->
            val rawItems = saleItemDao.getItemsForSaleSync(sale.id)
            val items = normalizeSaleItemsWithProducts(rawItems)
            if (items != rawItems && items.isNotEmpty()) {
                saleItemDao.insertSaleItems(items)
            }
            sale to items
        }

        val pendingHeldSalesWithItems = guardList("sales", saleDao.getHeldSalesNeedingSync()) { it.id }.filter {
            it.id !in deletedHeldSaleIds && it.id !in pendingHeldDeleteIds
        }.map { held ->
            val rawItems = saleItemDao.getItemsForSaleSync(held.id)
            val items = normalizeSaleItemsWithProducts(rawItems)
            if (items != rawItems && items.isNotEmpty()) {
                saleItemDao.insertSaleItems(items)
            }
            held to items
        }

        if (allowLegacyDataBackfill && !com.example.ui.screens.StorePreferences.isPurchaseItemsEmbedMigrationDone(context)) {
            database.withTransaction {
                val migratedPurchases = com.example.data.sync.PurchaseSyncMergeHelper
                    .selectExistingPurchasesForOneTimeEmbedMigration(
                        allPurchases = purchaseDao.getAllPurchasesSync(),
                        allPurchaseItems = purchaseItemDao.getAllPurchaseItemsSync()
                    )
                if (migratedPurchases.isNotEmpty()) {
                    purchaseDao.insertPurchases(migratedPurchases)
                }
            }
            com.example.ui.screens.StorePreferences.setPurchaseItemsEmbedMigrationDone(context, true)
        }

        val pendingPurchasesWithItems = guardList("purchases", purchaseDao.getPurchasesNeedingSync()) { it.id }.map { purch ->
            purch to purchaseItemDao.getItemsForPurchaseSync(purch.id)
        }
        val pendingReturnsWithItems = guardList("sale_returns", saleReturnDao.getReturnsNeedingSync()) { it.id }
            .filter { it.id !in deletedReturnIds }
            .map { ret -> ret to returnItemDao.getItemsForReturnSync(ret.id) }

        val cashClosingDao = database.cashRegisterClosingDao()
        val cashMovementDao = database.cashDrawerMovementDao()
        val cashLedgerDao = database.cashLedgerDao()
        val rewardCouponDao = database.rewardCouponDao()
        val loyaltyTxDao = database.loyaltyTransactionDao()
        val stockTransferDao = database.stockTransferDao()
        val shop2PaymentDao = database.shop2PaymentDao()
        val shop2ShortageDao = database.shop2ShortageDao()
        val shop2ChargeDao = database.shop2ChargeDao()
        val employeeDao = database.employeeDao()
        val employeeAttendanceDao = database.employeeAttendanceDao()
        val employeeSalaryDao = database.employeeSalaryDao()

        // Surgically allow guarded existing customer/supplier balance updates to upload ONLY when
        // they have a brand-new (unblocked, post-snapshot) local ledger entry waiting to sync.
        val allPendingLedgers = ledgerDao.getLedgerEntriesNeedingSync()
        val blockedLedgerIds = if (phoneGuardActive) {
            com.example.util.PhoneOldRecordGuard.loadSnapshot(context).idsByTable["ledger_entries"].orEmpty()
        } else {
            emptySet()
        }
        val blockedCustomerIds = if (phoneGuardActive) {
            com.example.util.PhoneOldRecordGuard.loadSnapshot(context).idsByTable["customers"].orEmpty()
        } else {
            emptySet()
        }
        val blockedSupplierIds = if (phoneGuardActive) {
            com.example.util.PhoneOldRecordGuard.loadSnapshot(context).idsByTable["suppliers"].orEmpty()
        } else {
            emptySet()
        }
        val activePartyIds = com.example.data.sync.KhataSyncReconciler.findActivePostSnapshotPartyIds(
            pendingLedgerEntries = allPendingLedgers,
            blockedLedgerIds = blockedLedgerIds
        )
        val pendingCustomersToPush = com.example.data.sync.KhataSyncReconciler.filterCustomersForUpload(
            pendingCustomers = customerDao.getCustomersNeedingSync(),
            blockedCustomerIds = blockedCustomerIds,
            activeCustomerIds = activePartyIds.customerIds
        )
        val pendingSuppliersToPush = com.example.data.sync.KhataSyncReconciler.filterSuppliersForUpload(
            pendingSuppliers = supplierDao.getSuppliersNeedingSync(),
            blockedSupplierIds = blockedSupplierIds,
            activeSupplierIds = activePartyIds.supplierIds
        )
        val pendingLedgersToPush = guardList("ledger_entries", allPendingLedgers) { it.id }
        val ledgerMirrorDetailsByEntryId = buildMirrorDetailsMapForEntries(pendingLedgersToPush)

        return com.example.data.firestore.PendingSyncPayload(
            products = pendingProducts,
            catalogMirrorIds = mirrorIds,
            batches = guardList("product_batches", batchDao.getBatchesNeedingSync()) { it.id },
            customers = pendingCustomersToPush,
            salesWithItems = pendingSalesWithItems,
            heldBillsWithItems = pendingHeldSalesWithItems,
            expenses = guardList("expenses", expenseDao.getExpensesNeedingSync()) { it.id },
            ledgerEntries = pendingLedgersToPush,
            ledgerMirrorDetailsByEntryId = ledgerMirrorDetailsByEntryId,
            stockOuts = guardList("stock_out_entries", stockOutDao.getStockOutNeedingSync()) { it.id },
            suppliers = pendingSuppliersToPush,
            purchasesWithItems = pendingPurchasesWithItems,
            returnsWithItems = pendingReturnsWithItems,
            cashClosings = guardList("cash_register_closings", cashClosingDao.getClosingsNeedingSync() + cashClosingDao.getDeletedClosingsNeedingSync()) { it.id },
            cashMovements = guardList("cash_drawer_movements", cashMovementDao.getMovementsNeedingSync() + cashMovementDao.getDeletedMovementsNeedingSync()) { it.id },
            cashLedgers = guardList("cash_ledger", cashLedgerDao.getEntriesNeedingSync() + cashLedgerDao.getDeletedEntriesNeedingSync()) { it.id },
            rewardCoupons = guardList("reward_coupons", rewardCouponDao.getCouponsNeedingSync() + rewardCouponDao.getDeletedCouponsNeedingSync()) { it.id },
            loyaltyTransactions = guardList("loyalty_transactions", loyaltyTxDao.getLoyaltyTransactionsNeedingSync() + loyaltyTxDao.getDeletedLoyaltyTransactionsNeedingSync()) { it.id },
            stockTransfers = guardList("stock_transfers", stockTransferDao.getTransfersNeedingSync() + stockTransferDao.getDeletedTransfersNeedingSync()) { it.id },
            shop2Payments = guardList("shop2_payments", shop2PaymentDao.getPaymentsNeedingSync() + shop2PaymentDao.getDeletedPaymentsNeedingSync()) { it.id },
            shop2Shortages = guardList("shop2_shortage_items", shop2ShortageDao.getShortagesNeedingSync() + shop2ShortageDao.getDeletedShortagesNeedingSync()) { it.id },
            shop2Charges = guardList("shop2_charges", shop2ChargeDao.getChargesNeedingSync() + shop2ChargeDao.getDeletedChargesNeedingSync()) { it.id },
            employees = guardList("employees", employeeDao.getEmployeesNeedingSync()) { it.id },
            employeeAttendances = guardList("employee_attendance", employeeAttendanceDao.getAttendanceNeedingSync()) { it.id },
            employeeSalaryDues = guardList("employee_salary_dues", employeeSalaryDao.getSalaryDuesNeedingSync()) { it.id },
            employeeSalaryPayments = guardList("employee_salary_payments", employeeSalaryDao.getSalaryPaymentsNeedingSync()) { it.id },
            employeeAdvances = guardList("employee_advances", employeeSalaryDao.getAdvancesNeedingSync()) { it.id }
        )
    }

    private suspend fun flushPendingDeletionsAndAuxiliaryStores(
        batchResult: com.example.data.firestore.PendingBatchSyncResult
    ): Pair<Boolean, Boolean> {
        val productDao = database.productDao()
        val customerDao = database.customerDao()
        val saleDao = database.saleDao()
        val ledgerDao = database.ledgerDao()
        val cashLedgerDao = database.cashLedgerDao()
        val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
        val phoneGuardActive = !isTablet && com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        var anyFailed = batchResult.failed

        val pendingDeletedProducts = productDao.getDeletedProductsNeedingSync().filter {
            !phoneGuardActive || !com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, "products", it.id)
        }
        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) && pendingDeletedProducts.isNotEmpty()) {
            for (delProd in pendingDeletedProducts) {
                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
                val delRes = withTimeoutOrNull(8_000L) { firestoreManager.deleteProduct(delProd.id) }
                if (delRes?.isSuccess == true) {
                    productDao.deleteProductFromSync(delProd.id)
                    deletedProductIds.remove(delProd.id)
                    com.example.ui.screens.StorePreferences.removeDeletedProductId(context, delProd.id)
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 2)
                } else {
                    val err = delRes?.exceptionOrNull()
                    if (err != null && com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err.message)
                        stopSync()
                        updatePendingSyncCount()
                        return true to true
                    }
                    anyFailed = true
                    break
                }
            }
        }

        val localDeletedProductIds = productDao.getDeletedProductIdsSync().toSet()
        val legacyDeletedProductIds = deletedProductIds.filter { it !in localDeletedProductIds }
        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) && legacyDeletedProductIds.isNotEmpty()) {
            for (delId in legacyDeletedProductIds) {
                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
                val delRes = withTimeoutOrNull(8_000L) { firestoreManager.deleteProduct(delId) }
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
                        return true to true
                    }
                    anyFailed = true
                    break
                }
            }
        }

        val pendingDeletedCustomers = customerDao.getDeletedCustomersNeedingSync()
        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) && pendingDeletedCustomers.isNotEmpty()) {
            for (delCust in pendingDeletedCustomers) {
                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
                val delRes = withTimeoutOrNull(8_000L) {
                    firestoreManager.deleteCustomer(delCust.id, delCust.shareToken)
                }
                if (delRes?.isSuccess == true) {
                    customerDao.deleteCustomerFromSync(delCust.id)
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
                } else {
                    val err = delRes?.exceptionOrNull()
                    if (err != null && com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err.message)
                        stopSync()
                        updatePendingSyncCount()
                        return true to true
                    }
                    anyFailed = true
                    break
                }
            }
        }

        val pendingDeletedLedgers = ledgerDao.getDeletedLedgerEntriesNeedingSync()
        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) && pendingDeletedLedgers.isNotEmpty()) {
            for (delLedger in pendingDeletedLedgers) {
                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
                val delRes = withTimeoutOrNull(8_000L) {
                    firestoreManager.deleteLedgerEntryAtomically(delLedger, null, null)
                }
                if (delRes?.isSuccess == true) {
                    ledgerDao.deleteLedgerEntryFromSync(delLedger.id)
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
                    if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(delLedger)) {
                        triggerAutoPublicKhataSyncForCustomer(delLedger.partyId)
                    }
                } else {
                    val err = delRes?.exceptionOrNull()
                    if (err != null && com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err.message)
                        stopSync()
                        updatePendingSyncCount()
                        return true to true
                    }
                    anyFailed = true
                    break
                }
            }
        }

        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) && pendingHeldDeleteIds.isNotEmpty()) {
            for (delHeldId in pendingHeldDeleteIds.toList()) {
                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
                val delRes = withTimeoutOrNull(8_000L) { firestoreManager.deleteHeldBill(delHeldId) }
                if (delRes?.isSuccess == true) {
                    pendingHeldDeleteIds.remove(delHeldId)
                    com.example.ui.screens.StorePreferences.removePendingHeldDeleteId(context, delHeldId)
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
                } else {
                    val err = delRes?.exceptionOrNull()
                    if (err != null && com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err.message)
                        stopSync()
                        updatePendingSyncCount()
                        return true to true
                    }
                    anyFailed = true
                    break
                }
            }
        }

        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            val flushRes = com.example.data.sync.SaleDeletionSyncCoordinator.flushPendingDeletedSales(
                local = saleDeletionLocalStore,
                cloud = saleDeletionCloudGateway,
                canContinue = { !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) },
                onDeletedConfirmed = { deletedSale ->
                    if (pendingSaleDeleteIds.remove(deletedSale.id)) {
                        com.example.ui.screens.StorePreferences.removePendingSaleDeleteId(context, deletedSale.id)
                    }
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
                }
            )
            val flushErr = flushRes.failure
            if (flushErr != null) {
                if (com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(flushErr)) {
                    com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, flushErr.message)
                    stopSync()
                    updatePendingSyncCount()
                    return true to true
                }
                anyFailed = true
            }
        }

        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) && pendingSaleDeleteIds.isNotEmpty()) {
            val localDeletedTombstoneIds = saleDao.getDeletedSaleIdsSync().toSet()
            for (delSaleId in pendingSaleDeleteIds.toList()) {
                if (delSaleId in localDeletedTombstoneIds) continue
                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
                val delRes = withTimeoutOrNull(15_000L) { firestoreManager.deleteSale(saleId = delSaleId) }
                if (delRes?.isSuccess == true) {
                    pendingSaleDeleteIds.remove(delSaleId)
                    com.example.ui.screens.StorePreferences.removePendingSaleDeleteId(context, delSaleId)
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
                } else {
                    val err = delRes?.exceptionOrNull()
                    if (err != null && com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err.message)
                        stopSync()
                        updatePendingSyncCount()
                        return true to true
                    }
                    anyFailed = true
                    break
                }
            }
        }

        val localMainBalances = database.cashBalancesDao().getMainBalancesSync()
        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) &&
            !phoneGuardActive &&
            localMainBalances?.needsSync == true &&
            cashLedgerDao.countPendingSync() == 0
        ) {
            refreshDefaultDbMigrationProgress(
                isUploading = true,
                stageLabel = "Reconciling Reserve & Bank balances..."
            )
            val recRes = withTimeoutOrNull(10_000L) {
                firestoreManager.reconcileCashBalancesForMigration(localMainBalances)
            }
            if (recRes?.isSuccess == true) {
                val syncedBalances = recRes.getOrThrow().copy(needsSync = false)
                database.cashBalancesDao().upsertMainBalances(syncedBalances)
                com.example.ui.screens.StorePreferences.setDefaultDbMigrationCashReconciled(context, true)
                com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
            } else {
                anyFailed = true
            }
        }

        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) &&
            !phoneGuardActive &&
            com.example.ui.screens.StorePreferences.isStoreSettingsPendingSync(context)
        ) {
            refreshDefaultDbMigrationProgress(
                isUploading = true,
                stageLabel = "Uploading store profile & settings..."
            )
            val info = com.example.data.store.StoreInfoManager.state.value
            val profile = com.example.data.store.StoreInfoManager.getReceiptStoreProfile(context)
            val settingsRes = withTimeoutOrNull(12_000L) {
                firestoreManager.pushStoreSettings(
                    storeName = profile.storeName.ifBlank { com.example.ui.screens.StorePreferences.getStoreName(context) },
                    proprietor = com.example.ui.screens.StorePreferences.getProprietor(context),
                    phone = profile.phone.ifBlank { com.example.ui.screens.StorePreferences.getPhone(context) },
                    address = profile.address.ifBlank { com.example.ui.screens.StorePreferences.getAddress(context) },
                    upiId = profile.upiVpa,
                    onlineOrderingEnabled = com.example.ui.screens.StorePreferences.isOnlineOrderingEnabled(context),
                    homeDeliveryEnabled = com.example.ui.screens.StorePreferences.isHomeDeliveryEnabled(context),
                    deliveryChargeEnabled = com.example.ui.screens.StorePreferences.isDeliveryChargeEnabled(context),
                    deliveryChargePaise = com.example.ui.screens.StorePreferences.getDeliveryChargePaise(context),
                    freeDeliveryAbovePaise = com.example.ui.screens.StorePreferences.getFreeDeliveryAbovePaise(context),
                    storeNameBn = profile.storeNameBn
                )
            }
            val modesRes = withTimeoutOrNull(10_000L) {
                firestoreManager.pushPaymentModes(modes = info.paymentModes, behaviorHistory = info.paymentModeBehaviorHistory)
            }
            val shop2Res = if (info.shop2Name.isNotBlank() || info.shop2Phone.isNotBlank()) {
                withTimeoutOrNull(10_000L) { firestoreManager.pushShop2Profile(info.shop2Name, info.shop2Phone) }
            } else Result.success(Unit)
            val reviewedRes = if (info.reviewedOldSupplierRefundIds.isNotEmpty()) {
                withTimeoutOrNull(10_000L) { firestoreManager.pushReviewedOldSupplierRefundIds(info.reviewedOldSupplierRefundIds) }
            } else Result.success(Unit)

            if (settingsRes?.isSuccess == true && modesRes?.isSuccess == true &&
                shop2Res?.isSuccess == true && reviewedRes?.isSuccess == true
            ) {
                com.example.ui.screens.StorePreferences.setStoreSettingsPendingSync(context, false)
                com.example.data.store.StoreInfoManager.markReviewedOldSupplierRefundIdsSynced(context, info.reviewedOldSupplierRefundIds)
                com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 4)
            } else {
                anyFailed = true
            }
        }

        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) &&
            !phoneGuardActive &&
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

        val pendingReviewedRefunds = com.example.data.store.StoreInfoManager.state.value.pendingReviewedOldSupplierRefundIds
        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) && !phoneGuardActive && pendingReviewedRefunds.isNotEmpty()) {
            val revPushRes = withTimeoutOrNull(10_000L) {
                firestoreManager.pushReviewedOldSupplierRefundIds(pendingReviewedRefunds)
            }
            if (revPushRes?.isSuccess == true) {
                com.example.data.store.StoreInfoManager.markReviewedOldSupplierRefundIdsSynced(context, pendingReviewedRefunds)
                com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
            } else {
                anyFailed = true
            }
        }

        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) &&
            !phoneGuardActive &&
            com.example.ui.screens.StorePreferences.isVoiceAliasesPendingSync(context)
        ) {
            refreshDefaultDbMigrationProgress(isUploading = true, stageLabel = "Uploading learned voice aliases...")
            val aliasRes = com.example.data.ai.VoiceAliasStore.repushAllLocalAliasesToCloud(context)
            if (aliasRes.isSuccess) {
                val uploadedAliases = aliasRes.getOrDefault(0)
                if (uploadedAliases > 0) {
                    com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, (uploadedAliases + 149) / 150)
                }
                com.example.ui.screens.StorePreferences.setVoiceAliasesPendingSync(context, false)
            } else {
                anyFailed = true
            }
        }

        if (!anyFailed && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context) && !phoneGuardActive) {
            flushPendingProductFullImages(
                onStep = {
                    updatePendingSyncCount()
                    refreshDefaultDbMigrationProgress(isUploading = true, stageLabel = "Uploading product photos...")
                }
            )
        }

        return anyFailed to false
    }

    private suspend fun isCloudPruneAllowed(requestedAllowPrune: Boolean): Boolean {
        if (!requestedAllowPrune) return false
        if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)) return false
        if (DataSyncManager.pendingSyncCount.value > 0) return false
        return !hasAnyPendingSyncRowsInRoom()
    }

    private suspend fun hasAnyPendingSyncRowsInRoom(): Boolean {
        if (database.productDao().countPendingSync() > 0) return true
        if (database.productBatchDao().countPendingSync() > 0) return true
        if (database.customerDao().countPendingSync() > 0) return true
        if (database.supplierDao().countPendingSync() > 0) return true
        if (database.saleDao().countPendingSync() > 0) return true
        if (database.saleReturnDao().countPendingSync() > 0) return true
        if (database.expenseDao().countPendingSync() > 0) return true
        if (database.ledgerDao().countPendingSync() > 0) return true
        if (database.stockOutDao().countPendingSync() > 0) return true
        if (database.purchaseDao().countPendingSync() > 0) return true
        if (database.cashRegisterClosingDao().countPendingSync() > 0) return true
        if (database.cashDrawerMovementDao().countPendingSync() > 0) return true
        if (database.cashLedgerDao().countPendingSync() > 0) return true
        if (database.cashBalancesDao().getMainBalancesSync()?.needsSync == true) return true
        if (database.rewardCouponDao().countPendingSync() > 0) return true
        if (database.loyaltyTransactionDao().countPendingSync() > 0) return true
        if (database.stockTransferDao().countPendingSync() > 0) return true
        if (database.shop2PaymentDao().countPendingSync() > 0) return true
        if (database.shop2ShortageDao().countPendingSync() > 0) return true
        if (database.shop2ChargeDao().countPendingSync() > 0) return true
        if (database.employeeDao().countPendingSync() > 0) return true
        if (database.employeeAttendanceDao().countPendingSync() > 0) return true
        val salaryDao = database.employeeSalaryDao()
        if (salaryDao.countSalaryDuesPendingSync() > 0) return true
        if (salaryDao.countSalaryPaymentsPendingSync() > 0) return true
        if (salaryDao.countAdvancesPendingSync() > 0) return true
        return false
    }

    private suspend fun hasAnyLocalDataForMigration(): Boolean {
        if (database.productDao().getProductCount() > 0) return true
        if (database.productBatchDao().getBatchCount() > 0) return true
        if (database.customerDao().getCustomerCount() > 0) return true
        if (database.supplierDao().getAllSuppliersSync().isNotEmpty()) return true
        if (database.saleDao().getSaleCount() > 0) return true
        if (database.saleDao().getHeldSaleIdsSync().isNotEmpty()) return true
        if (database.saleReturnDao().getAllReturnsSync().isNotEmpty()) return true
        if (database.stockOutDao().getAllStockOutSync().isNotEmpty()) return true
        if (database.purchaseDao().getAllPurchasesSync().isNotEmpty()) return true
        if (database.ledgerDao().getAllLedgerEntriesSync().isNotEmpty()) return true
        if (database.expenseDao().getAllExpensesSync().isNotEmpty()) return true
        if (database.cashRegisterClosingDao().getAllClosingsSync().isNotEmpty()) return true
        if (database.cashDrawerMovementDao().getAllMovementsSync().isNotEmpty()) return true
        if (database.cashLedgerDao().getAllEntriesSync().isNotEmpty()) return true
        if (database.cashBalancesDao().getMainBalancesSync() != null) return true
        if (database.rewardCouponDao().getAllCouponsSync().isNotEmpty()) return true
        if (database.loyaltyTransactionDao().getAllLoyaltyTransactionsSync().isNotEmpty()) return true
        if (database.stockTransferDao().getAllTransfersSync().isNotEmpty()) return true
        if (database.shop2PaymentDao().getAllPaymentsSync().isNotEmpty()) return true
        if (database.shop2ShortageDao().getAllShortagesSync().isNotEmpty()) return true
        if (database.shop2ChargeDao().getAllChargesSync().isNotEmpty()) return true
        if (database.employeeDao().getAllEmployeesSync().isNotEmpty()) return true
        val info = com.example.data.store.StoreInfoManager.state.value
        if (info.cloudSynced || info.upiVpa.isNotBlank() || info.productCategories.isNotEmpty()) return true
        return false
    }

    fun isAutomaticBackgroundPushAllowed(): Boolean {
        if (firestoreManager.getConnectedDatabaseId() != com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID) {
            return true
        }
        val pending = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)
        if (!pending) return true
        return com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.ui.screens.StorePreferences.isDefaultDbMigrationUserStarted(context)
    }

    private suspend fun countTotalLocalRecordsForMigrationSnapshot(): Int {
        val p = database.productDao().getProductCount()
        val b = database.productBatchDao().getBatchCount()
        val c = database.customerDao().getCustomerCount()
        val sup = database.supplierDao().getAllSuppliersSync().size
        val s = database.saleDao().getSaleCount()
        val h = database.saleDao().getHeldSaleIdsSync().size
        val r = database.saleReturnDao().getAllReturnsSync().size
        val so = database.stockOutDao().getAllStockOutSync().size
        val pur = database.purchaseDao().getAllPurchasesSync().size
        val l = database.ledgerDao().getAllLedgerEntriesSync().size
        val e = database.expenseDao().getAllExpensesSync().size
        val cc = database.cashRegisterClosingDao().getAllClosingsSync().size
        val cm = database.cashDrawerMovementDao().getAllMovementsSync().size
        val cl = database.cashLedgerDao().getAllEntriesSync().size
        val cb = if (database.cashBalancesDao().getMainBalancesSync() != null) 1 else 0
        val rc = database.rewardCouponDao().getAllCouponsSync().size
        val lt = database.loyaltyTransactionDao().getAllLoyaltyTransactionsSync().size
        val st = database.stockTransferDao().getAllTransfersSync().size
        val sp = database.shop2PaymentDao().getAllPaymentsSync().size
        val ss = database.shop2ShortageDao().getAllShortagesSync().size
        val sc = database.shop2ChargeDao().getAllChargesSync().size
        val emp = database.employeeDao().getAllEmployeesSync().size
        val att = database.employeeAttendanceDao().getAllAttendanceSync().size
        val dues = database.employeeSalaryDao().getAllSalaryDuesSync().size
        val pays = database.employeeSalaryDao().getAllSalaryPaymentsSync().size
        val adv = database.employeeSalaryDao().getAllAdvancesSync().size
        return p + b + c + sup + s + h + r + so + pur + l + e + cc + cm + cl + cb + rc + lt + st + sp + ss + sc + emp + att + dues + pays + adv
    }

    private suspend fun capturePhoneOldRecordSnapshotIfNeeded() {
        if (com.example.util.DeviceRoleHelper.isTabletDevice(context)) return
        if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompleted(context)) return
        if (com.example.util.PhoneOldRecordGuard.hasSnapshot(context)) return
        val idsMap = LinkedHashMap<String, Set<String>>()
        idsMap["products"] = database.productDao().getAllProductsSync().map { it.id }.toSet() +
            database.productDao().getDeletedProductIdsSync().toSet()
        idsMap["product_batches"] = database.productBatchDao().getAllBatchesSync().map { it.id }.toSet()
        idsMap["customers"] = database.customerDao().getAllCustomersSync().map { it.id }.toSet()
        idsMap["suppliers"] = database.supplierDao().getAllSuppliersSync().map { it.id }.toSet()
        idsMap["sales"] = (database.saleDao().getAllSalesSync().map { it.id } +
            database.saleDao().getHeldSaleIdsSync() +
            database.saleDao().getDeletedSaleIdsSync()).toSet()
        idsMap["sale_returns"] = database.saleReturnDao().getAllReturnsSync().map { it.id }.toSet()
        idsMap["stock_out_entries"] = database.stockOutDao().getAllStockOutSync().map { it.id }.toSet()
        idsMap["purchases"] = database.purchaseDao().getAllPurchasesSync().map { it.id }.toSet()
        idsMap["ledger_entries"] = (database.ledgerDao().getAllLedgerEntriesSync().map { it.id } +
            database.ledgerDao().getDeletedLedgerEntryIdsSync()).toSet()
        idsMap["expenses"] = database.expenseDao().getAllExpensesSync().map { it.id }.toSet()
        idsMap["cash_register_closings"] = (database.cashRegisterClosingDao().getAllClosingsSync().map { it.id } +
            database.cashRegisterClosingDao().getDeletedClosingIdsSync()).toSet()
        idsMap["cash_drawer_movements"] = (database.cashDrawerMovementDao().getAllMovementsSync().map { it.id } +
            database.cashDrawerMovementDao().getDeletedMovementIdsSync()).toSet()
        idsMap["cash_ledger"] = (database.cashLedgerDao().getAllEntriesSync().map { it.id } +
            database.cashLedgerDao().getDeletedEntryIdsSync()).toSet()
        idsMap["reward_coupons"] = database.rewardCouponDao().getAllCouponsSync().map { it.id }.toSet()
        idsMap["loyalty_transactions"] = database.loyaltyTransactionDao().getAllLoyaltyTransactionsSync().map { it.id }.toSet()
        idsMap["stock_transfers"] = database.stockTransferDao().getAllTransfersSync().map { it.id }.toSet()
        idsMap["shop2_payments"] = database.shop2PaymentDao().getAllPaymentsSync().map { it.id }.toSet()
        idsMap["shop2_shortage_items"] = database.shop2ShortageDao().getAllShortagesSync().map { it.id }.toSet()
        idsMap["shop2_charges"] = database.shop2ChargeDao().getAllChargesSync().map { it.id }.toSet()
        idsMap["employees"] = database.employeeDao().getAllEmployeesSync().map { it.id }.toSet()
        idsMap["employee_attendance"] = database.employeeAttendanceDao().getAllAttendanceSync().map { it.id }.toSet()
        idsMap["employee_salary_dues"] = database.employeeSalaryDao().getAllSalaryDuesSync().map { it.id }.toSet()
        idsMap["employee_salary_payments"] = database.employeeSalaryDao().getAllSalaryPaymentsSync().map { it.id }.toSet()
        idsMap["employee_advances"] = database.employeeSalaryDao().getAllAdvancesSync().map { it.id }.toSet()
        com.example.util.PhoneOldRecordGuard.saveSnapshotIfAbsent(context, idsMap)
    }

    /**
     * Inspects local migration state WITHOUT automatically marking `needsSync = true` or uploading.
     * Bulk marking happens strictly on a tablet after the user taps Start and preflight succeeds.
     */
    suspend fun inspectDefaultDbMigrationState(): Boolean = withContext(Dispatchers.IO) {
        migrationPrepMutex.withLock {
            val activeDb = firestoreManager.getConnectedDatabaseId()
            if (activeDb != com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID) {
                refreshDefaultDbMigrationProgress(isUploading = false)
                return@withLock false
            }
            if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompleted(context)) {
                publishDefaultDbMigrationCompletedIfTablet()
                refreshDefaultDbMigrationProgress(isUploading = false)
                return@withLock false
            }
            val localCount = countTotalLocalRecordsForMigrationSnapshot()
            if (!com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)) {
                if (localCount > 0 || hasAnyLocalDataForMigration()) {
                    com.example.ui.screens.StorePreferences.setDefaultDbMigrationPending(context, true)
                    com.example.ui.screens.StorePreferences.setDefaultDbSwitchedAtMsIfAbsent(context)
                } else {
                    com.example.ui.screens.StorePreferences.setDefaultDbMigrationPending(context, false)
                    com.example.ui.screens.StorePreferences.setDefaultDbMigrationCompleted(context, true)
                    refreshDefaultDbMigrationProgress(isUploading = false, localSnapshotOverride = 0)
                    return@withLock false
                }
            } else {
                com.example.ui.screens.StorePreferences.setDefaultDbSwitchedAtMsIfAbsent(context)
            }
            if (!com.example.util.DeviceRoleHelper.isTabletDevice(context)) {
                capturePhoneOldRecordSnapshotIfNeeded()
            }
            countPendingLocalChanges()
            refreshDefaultDbMigrationProgress(isUploading = false, localSnapshotOverride = localCount)
            refreshOfflineMissingBillsSummary()
            refreshKhataSyncReport()
            true
        }
    }

    private suspend fun publishDefaultDbMigrationCompletedIfTablet() {
        if (!com.example.util.DeviceRoleHelper.isTabletDevice(context)) return
        if (firestoreManager.getConnectedDatabaseId() != com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID) {
            return
        }
        if (!com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompleted(context)) return
        if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompletionPublished(context)) return
        if (!canSyncWithFirestore() || com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return
        firestoreManager.pushDefaultDbMigrationCompleted()
            .onSuccess {
                com.example.ui.screens.StorePreferences.setDefaultDbMigrationCompletionPublished(context, true)
                Log.i(TAG, "Published defaultDbMigrationCompleted flag to store_settings/main_store_profile.")
            }
            .onFailure { err ->
                Log.w(TAG, "Could not publish defaultDbMigrationCompleted flag: ${err.message}")
            }
    }

    private suspend fun onRemoteDefaultDbMigrationCompletedDetected() {
        if (firestoreManager.getConnectedDatabaseId() != com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID) {
            return
        }
        if (com.example.util.DeviceRoleHelper.isTabletDevice(context)) return
        val wasPending = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)
        if (!wasPending && com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompleted(context)) {
            return
        }
        // Keep PhoneOldRecordGuard snapshot intact so old pre-migration IDs on phones are never uploaded.
        com.example.ui.screens.StorePreferences.setDefaultDbMigrationPending(context, false)
        com.example.ui.screens.StorePreferences.setDefaultDbMigrationCompleted(context, true)
        refreshDefaultDbMigrationProgress(isUploading = false)
        Log.i(TAG, "Phone unlocked live sync after tablet completed (default) migration.")

        // Immediately reconcile authoritative cloud cash balances (fixes Money pill mismatch right away).
        val cachedBal = lastServerCashBalances
        if (cachedBal != null) {
            mergeCashBalancesIntoRoom(cachedBal, isFromCache = false)
        } else if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            firestoreManager.fetchMainCashBalancesServer().onSuccess { serverBal ->
                mergeCashBalancesIntoRoom(serverBal, isFromCache = false)
            }
        }

        // Unlocking live sync keeps PhoneOldRecordGuard intact for all 6,400+ old records.
        // Refresh missing-bills summary so any pre-completion phone bills (e.g., Yesterday's 17 bills)
        // can be reviewed and safely uploaded by exact ID check with zero duplicates.
        refreshOfflineMissingBillsSummary()
        refreshKhataSyncReport()
        if (wasPending && canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            scope.launch {
                if (countPendingLocalChanges() > 0) {
                    pushPendingLocalChanges()
                }
                checkMissingLocalBillsAgainstCloud()
                checkKhataSyncAgainstCloud()
            }
        }
    }

    /**
     * Performs a lightweight 1-read check against `store_settings/main_store_profile`
     * on companion phones to see whether the store tablet has finished `(default)` migration.
     * Auto-unlocks the phone while keeping `PhoneOldRecordGuard` intact if `true`.
     */
    suspend fun checkTabletMigrationStatusFromCloud(): Result<Boolean> = withContext(Dispatchers.IO) {
        if (com.example.util.DeviceRoleHelper.isTabletDevice(context)) {
            publishDefaultDbMigrationCompletedIfTablet()
            return@withContext Result.success(
                com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompleted(context)
            )
        }
        if (!canSyncWithFirestore()) {
            val msg = "Sign in as authorized staff first."
            refreshDefaultDbMigrationProgress(
                isUploading = false,
                isCheckingTabletFlag = false,
                tabletFlagStatusMessage = msg
            )
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (!isNetworkConnected()) {
            val msg = "No internet connection to check tablet status."
            refreshDefaultDbMigrationProgress(
                isUploading = false,
                isCheckingTabletFlag = false,
                tabletFlagStatusMessage = msg
            )
            return@withContext Result.failure(IllegalStateException(msg))
        }
        refreshDefaultDbMigrationProgress(
            isUploading = false,
            isCheckingTabletFlag = true,
            tabletFlagStatusMessage = "Checking (default) for tablet completion flag..."
        )
        val res = firestoreManager.fetchDefaultDbMigrationCompletedFlag()
        return@withContext res.fold(
            onSuccess = { completed ->
                if (completed) {
                    onRemoteDefaultDbMigrationCompletedDetected()
                    refreshDefaultDbMigrationProgress(
                        isUploading = false,
                        isCheckingTabletFlag = false,
                        tabletFlagStatusMessage = "Tablet migration confirmed! Phone unlocked safely."
                    )
                } else {
                    refreshDefaultDbMigrationProgress(
                        isUploading = false,
                        isCheckingTabletFlag = false,
                        tabletFlagStatusMessage = "Tablet completion flag not found in (default) yet. Open the store tablet, tap Sync Now, or tap Unlock Phone if 6,404 already finished."
                    )
                }
                Result.success(completed)
            },
            onFailure = { err ->
                val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(err)
                refreshDefaultDbMigrationProgress(
                    isUploading = false,
                    isCheckingTabletFlag = false,
                    tabletFlagStatusMessage = "Could not check tablet status: $rawMsg"
                )
                Result.failure(err)
            }
        )
    }

    /**
     * Manually unlocks a companion phone after the owner confirms the tablet has finished
     * uploading to `(default)`. Always preserves/captures `PhoneOldRecordGuard` so old
     * pre-migration records on this phone are never blindly re-uploaded.
     */
    suspend fun unlockPhoneAfterTabletMigration(): Result<String> = withContext(Dispatchers.IO) {
        if (com.example.util.DeviceRoleHelper.isTabletDevice(context)) {
            return@withContext Result.failure(
                IllegalStateException("This action is only for companion phones.")
            )
        }
        if (firestoreManager.getConnectedDatabaseId() != com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID) {
            return@withContext Result.failure(
                IllegalStateException("Not connected to (default) database.")
            )
        }
        // Guarantee old pre-migration IDs stay blocked before clearing the download-only lock.
        capturePhoneOldRecordSnapshotIfNeeded()
        onRemoteDefaultDbMigrationCompletedDetected()
        refreshDefaultDbMigrationProgress(
            isUploading = false,
            isCheckingTabletFlag = false,
            tabletFlagStatusMessage = "Phone unlocked. Old records stay protected by PhoneOldRecordGuard."
        )
        Result.success(
            "Phone unlocked safely. Old records remain blocked from re-uploading; missing bills check started."
        )
    }

    suspend fun refreshOfflineMissingBillsSummary() = withContext(Dispatchers.IO) {
        val localSales = database.saleDao().getAllSalesSync()
        val existing = _missingBillsReport.value
        val updated = if (existing.isCloudComparisonDone) {
            existing.copy(
                localYesterdayCount = localSales.count {
                    com.example.data.sync.MissingSalesReconciler.isCompletedActiveSale(it) &&
                        com.example.data.sync.MissingSalesReconciler.classifyBucket(it.datetime, System.currentTimeMillis()) ==
                        com.example.data.sync.MissingSalesReconciler.MissingBillBucket.YESTERDAY
                },
                localTodayCount = localSales.count {
                    com.example.data.sync.MissingSalesReconciler.isCompletedActiveSale(it) &&
                        com.example.data.sync.MissingSalesReconciler.classifyBucket(it.datetime, System.currentTimeMillis()) ==
                        com.example.data.sync.MissingSalesReconciler.MissingBillBucket.TODAY
                }
            )
        } else {
            com.example.data.sync.MissingSalesReconciler.computeMissingBillsReport(
                localSales = localSales,
                cloudSaleTimestampsById = null,
                isCloudComparisonDone = false
            )
        }
        _missingBillsReport.value = updated
    }

    suspend fun checkMissingLocalBillsAgainstCloud(
        daysBack: Int = 2
    ): Result<com.example.data.sync.MissingSalesReconciler.MissingBillsReport> = withContext(Dispatchers.IO) {
        val localSales = database.saleDao().getAllSalesSync()
        val nowMs = System.currentTimeMillis()
        if (!canSyncWithFirestore() || !isNetworkConnected()) {
            val offlineReport = com.example.data.sync.MissingSalesReconciler.computeMissingBillsReport(
                localSales = localSales,
                cloudSaleTimestampsById = null,
                nowMs = nowMs,
                isCloudComparisonDone = false,
                errorMessage = if (!isNetworkConnected()) "Offline — showing local unsynced bills only" else "Sign in as authorized staff first"
            )
            _missingBillsReport.value = offlineReport
            return@withContext Result.failure(IllegalStateException(offlineReport.errorMessage ?: "Offline"))
        }
        val sinceMs = if (daysBack > 0) {
            com.example.data.sync.MissingSalesReconciler.dayStartMs(nowMs, -daysBack)
        } else {
            null
        }
        val idsRes = firestoreManager.fetchSaleIdsAndTimestampsFromServer(sinceMillis = sinceMs)
        return@withContext idsRes.fold(
            onSuccess = { (cloudActiveMap, cloudDeletedIds) ->
                val report = com.example.data.sync.MissingSalesReconciler.computeMissingBillsReport(
                    localSales = localSales,
                    cloudSaleTimestampsById = cloudActiveMap,
                    cloudDeletedSaleIds = cloudDeletedIds,
                    nowMs = nowMs,
                    isCloudComparisonDone = true
                )
                _missingBillsReport.value = report
                Result.success(report)
            },
            onFailure = { err ->
                val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(err)
                val fallback = com.example.data.sync.MissingSalesReconciler.computeMissingBillsReport(
                    localSales = localSales,
                    cloudSaleTimestampsById = null,
                    nowMs = nowMs,
                    isCloudComparisonDone = false,
                    errorMessage = rawMsg
                )
                _missingBillsReport.value = fallback
                DataSyncManager.recordError(
                    errorMsg = rawMsg,
                    details = err.stackTraceToString(),
                    error = err,
                    collectionName = "sales",
                    operation = "compare_missing_bills"
                )
                Result.failure(err)
            }
        )
    }

    /**
     * Uploads strictly user-confirmed missing completed bills (verified absent by exact doc ID
     * on `(default)`). Refuses to run on a phone while the tablet `(default)` migration is still
     * pending, and leaves `PhoneOldRecordGuard` intact for all other pre-migration records.
     */
    suspend fun uploadVerifiedMissingBills(
        requestedSaleIds: List<String>
    ): Result<String> = withContext(Dispatchers.IO) {
        val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
        if (!isTablet && com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)) {
            val msg = "Phone is download-only until the tablet finishes (default) migration."
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
        }
        if (!isNetworkConnected()) {
            return@withContext Result.failure(IllegalStateException("No internet connection."))
        }
        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            val qMsg = com.example.util.QuotaCircuitBreaker.currentState(context).lastQuotaError
                ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
            return@withContext Result.failure(IllegalStateException(qMsg))
        }

        val localSales = database.saleDao().getAllSalesSync()
        val idsRes = firestoreManager.fetchSaleIdsAndTimestampsFromServer(sinceMillis = null)
        if (idsRes.isFailure) {
            return@withContext Result.failure(idsRes.exceptionOrNull() ?: IllegalStateException("Could not verify cloud bill IDs."))
        }
        val (cloudActiveMap, cloudDeletedIds) = idsRes.getOrThrow()
        val safeToUpload = com.example.data.sync.MissingSalesReconciler.selectSafeSalesToUpload(
            requestedSaleIds = requestedSaleIds,
            localSales = localSales,
            cloudActiveSaleIds = cloudActiveMap.keys,
            cloudDeletedSaleIds = cloudDeletedIds
        )
        if (safeToUpload.isEmpty()) {
            checkMissingLocalBillsAgainstCloud()
            return@withContext Result.success("All selected bills are already in (default) cloud (0 duplicates uploaded).")
        }

        var uploadedCount = 0
        var skippedCount = 0
        val failedIds = mutableListOf<String>()
        var lastErr: Throwable? = null

        val touchedCustomerIds = linkedSetOf<String>()
        for (sale in safeToUpload) {
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                failedIds.add(sale.id)
                break
            }
            val items = normalizeSaleItemsWithProducts(database.saleItemDao().getItemsForSaleSync(sale.id))
            val linkedLedgers = database.ledgerDao().getEntriesByReferenceId(sale.id).filter { !it.isDeleted }
            val linkedCashLedgers = database.cashLedgerDao().getAllEntriesSync()
                .filter { !it.isDeleted && it.type.equals("SALE", ignoreCase = true) && it.sourceRef == sale.id }
            val primaryCustId = linkedLedgers
                .firstOrNull { com.example.util.KhataLinkHelper.isCustomerLedgerEntry(it) }
                ?.partyId
                ?.trim()
                .orEmpty()
            val updatedCustomer = if (primaryCustId.isNotBlank()) {
                database.customerDao().getCustomerById(primaryCustId)?.let { cust ->
                    val custEntries = database.ledgerDao().getEntriesForPartySync(cust.id)
                    val recalcBal = com.example.util.LedgerCalculator.calculateCustomerBalance(cust.id, custEntries)
                    cust.copy(balance = recalcBal, needsSync = false)
                }
            } else null
            val res = firestoreManager.pushVerifiedMissingSaleBundle(
                sale = sale,
                items = items,
                ledgerEntries = linkedLedgers,
                cashLedgerEntries = linkedCashLedgers,
                updatedCustomer = updatedCustomer
            )
            res.fold(
                onSuccess = { didUpload ->
                    if (didUpload) uploadedCount++ else skippedCount++
                    for (entry in linkedLedgers) {
                        if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                            touchedCustomerIds.add(entry.partyId)
                        }
                    }
                    database.withTransaction {
                        database.saleDao().insertSale(sale.copy(needsSync = false))
                        if (updatedCustomer != null) {
                            database.customerDao().insertCustomer(updatedCustomer)
                        }
                    }
                },
                onFailure = { err ->
                    failedIds.add(sale.id)
                    lastErr = err
                }
            )
            if (safeToUpload.size > 5) {
                kotlinx.coroutines.delay(40L)
            }
        }
        for (custId in touchedCustomerIds) {
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
            reconcileCustomerPublicKhata(custId)
        }

        updatePendingSyncCount()
        checkMissingLocalBillsAgainstCloud()

        return@withContext if (failedIds.isNotEmpty()) {
            val rawErr = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(
                lastErr,
                "Uploaded $uploadedCount bills; ${failedIds.size} failed."
            )
            DataSyncManager.recordError(
                errorMsg = rawErr,
                details = lastErr?.stackTraceToString().orEmpty(),
                error = lastErr,
                collectionName = "sales",
                operation = "upload_missing_bills"
            )
            Result.failure(IllegalStateException("Uploaded $uploadedCount, skipped $skippedCount, failed ${failedIds.size}: $rawErr", lastErr))
        } else {
            val msg = "Uploaded $uploadedCount missing bills to (default)" +
                if (skippedCount > 0) " ($skippedCount already on server, skipped)" else ""
            DataSyncManager.recordSuccess(msg)
            Result.success(msg)
        }
    }

    private suspend fun markAllLocalRecordsNeedsSyncForMigration(): Int {
        acknowledgeLocalDataPopulated()
        val roomMarked = database.withTransaction {
            database.productDao().markAllProductsNeedsSync() +
                database.productBatchDao().markAllBatchesNeedsSync() +
                database.customerDao().markAllCustomersNeedsSync() +
                database.supplierDao().markAllSuppliersNeedsSync() +
                database.saleDao().markAllNonHeldSalesNeedsSync() +
                database.saleDao().markAllHeldSalesNeedsSync() +
                database.saleReturnDao().markAllReturnsNeedsSync() +
                database.stockOutDao().markAllStockOutsNeedsSync() +
                database.purchaseDao().markAllPurchasesNeedsSync() +
                database.ledgerDao().markAllLedgerEntriesNeedsSync() +
                database.expenseDao().markAllExpensesNeedsSync() +
                database.cashRegisterClosingDao().markAllClosingsNeedsSync() +
                database.cashDrawerMovementDao().markAllMovementsNeedsSync() +
                database.cashLedgerDao().markAllEntriesNeedsSync() +
                database.cashBalancesDao().markMainBalancesNeedsSync() +
                database.rewardCouponDao().markAllCouponsNeedsSync() +
                database.loyaltyTransactionDao().markAllLoyaltyTransactionsNeedsSync() +
                database.stockTransferDao().markAllTransfersNeedsSync() +
                database.shop2PaymentDao().markAllPaymentsNeedsSync() +
                database.shop2ShortageDao().markAllShortagesNeedsSync() +
                database.shop2ChargeDao().markAllChargesNeedsSync() +
                database.employeeDao().markAllEmployeesNeedsSync() +
                database.employeeAttendanceDao().markAllAttendanceNeedsSync() +
                database.employeeSalaryDao().markAllSalaryDuesNeedsSync() +
                database.employeeSalaryDao().markAllSalaryPaymentsNeedsSync() +
                database.employeeSalaryDao().markAllAdvancesNeedsSync()
        }
        val allProductIds = database.productDao().getAllProductsSync().map { it.id }
        pendingCatalogMetaIds.addAll(allProductIds)
        com.example.util.ProductFullImageStore.requeueAllCachedImagesForMigrationUpload(
            context = context,
            knownProductIds = allProductIds
        )
        com.example.ui.screens.StorePreferences.setStoreSettingsPendingSync(context, true)
        com.example.ui.screens.StorePreferences.setCategoriesPendingSync(context, true)
        com.example.ui.screens.StorePreferences.setVoiceAliasesPendingSync(context, true)
        val total = countPendingLocalChanges()
        com.example.ui.screens.StorePreferences.setDefaultDbMigrationTotal(context, maxOf(total, roomMarked))
        return total
    }

    suspend fun prepareLocalDataForDefaultDbMigrationIfNeeded(): Boolean = withContext(Dispatchers.IO) {
        if (!com.example.util.DeviceRoleHelper.isTabletDevice(context) ||
            !com.example.ui.screens.StorePreferences.isDefaultDbMigrationUserStarted(context) ||
            !com.example.ui.screens.StorePreferences.isDefaultDbPreflightPassed(context)
        ) {
            return@withContext inspectDefaultDbMigrationState()
        }
        migrationPrepMutex.withLock {
            val activeDb = firestoreManager.getConnectedDatabaseId()
            if (activeDb != com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID) {
                return@withLock false
            }
            if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompleted(context)) {
                refreshDefaultDbMigrationProgress(isUploading = false)
                return@withLock false
            }
            if (!com.example.ui.screens.StorePreferences.isDefaultDbMigrationPrepared(context)) {
                markAllLocalRecordsNeedsSyncForMigration()
                com.example.ui.screens.StorePreferences.setDefaultDbMigrationPrepared(context, true)
            } else {
                countPendingLocalChanges()
            }
            refreshDefaultDbMigrationProgress(isUploading = false)
            true
        }
    }

    private suspend fun refreshDefaultDbMigrationProgress(
        isUploading: Boolean,
        stageLabel: String = "",
        lastError: String? = null,
        isPreflightRunning: Boolean = false,
        localSnapshotOverride: Int? = null,
        isCheckingTabletFlag: Boolean? = null,
        tabletFlagStatusMessage: String? = null
    ) {
        val prev = _defaultDbMigrationProgress.value
        val pending = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)
        val completed = com.example.ui.screens.StorePreferences.isDefaultDbMigrationCompleted(context)
        val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
        val userStarted = com.example.ui.screens.StorePreferences.isDefaultDbMigrationUserStarted(context)
        val prepared = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPrepared(context)
        val preflightTested = com.example.ui.screens.StorePreferences.isDefaultDbPreflightTested(context)
        val preflightPassed = com.example.ui.screens.StorePreferences.isDefaultDbPreflightPassed(context)
        val billingRequired = com.example.ui.screens.StorePreferences.isDefaultDbPreflightBillingBlocked(context)
        val preflightMsg = com.example.ui.screens.StorePreferences.getDefaultDbPreflightMessage(context)
        val snapshotCount = localSnapshotOverride
            ?: prev.localSnapshotRecords.takeIf { it > 0 }
            ?: countTotalLocalRecordsForMigrationSnapshot()
        val remaining = DataSyncManager.pendingSyncCount.value.coerceAtLeast(0)
        val storedTotal = com.example.ui.screens.StorePreferences.getDefaultDbMigrationTotal(context)
        val total = if (prepared || userStarted) {
            maxOf(storedTotal, remaining)
        } else {
            snapshotCount
        }
        if ((prepared || userStarted) && total > storedTotal) {
            com.example.ui.screens.StorePreferences.setDefaultDbMigrationTotal(context, total)
        }
        val uploaded = if (prepared || userStarted) {
            (total - remaining).coerceAtLeast(0)
        } else {
            0
        }
        val quotaPaused = com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        _defaultDbMigrationProgress.value = DefaultDbMigrationProgress(
            isMigrationPending = pending,
            isMigrationCompleted = completed,
            isUploading = isUploading,
            isTabletDevice = isTablet,
            isUserStarted = userStarted,
            preflightTested = preflightTested,
            preflightPassed = preflightPassed,
            isBillingRequired = billingRequired,
            isPreflightRunning = isPreflightRunning,
            preflightMessage = preflightMsg,
            localSnapshotRecords = snapshotCount,
            totalRecords = total,
            remainingRecords = if (prepared || userStarted) remaining else snapshotCount,
            uploadedRecords = uploaded,
            currentStageLabel = stageLabel,
            isPausedForQuota = quotaPaused,
            lastError = lastError,
            isCheckingTabletFlag = isCheckingTabletFlag ?: prev.isCheckingTabletFlag,
            tabletFlagStatusMessage = tabletFlagStatusMessage ?: prev.tabletFlagStatusMessage
        )
    }

    /**
     * Streams all 30 local Room tables, store settings, and voice aliases to an external SAF URI
     * without touching Firestore or mutating any `needsSync` or migration flags.
     */
    suspend fun exportFullLocalDatabaseToUri(
        uri: android.net.Uri,
        storeName: String = ""
    ): Result<com.example.util.FullLocalExportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedStoreName = storeName.trim()
                .ifBlank { com.example.data.store.StoreInfoManager.currentStoreName }
                .ifBlank { com.example.ui.screens.StorePreferences.getStoreName(context) }
            com.example.util.FullLocalDatabaseExporter.exportToUri(
                context = context,
                database = database,
                uri = uri,
                storeName = resolvedStoreName
            )
        }
    }

    /**
     * Tests exactly 1 write and 1 read on `(default)` before any bulk marking or migration upload.
     * Stops immediately and records billing-required state if Firestore requests billing or errors out.
     */
    suspend fun testDefaultDbWriteAndRead(): Result<com.example.data.firestore.DefaultDbPreflightResult> =
        withContext(Dispatchers.IO) {
            if (!canSyncWithFirestore()) {
                val msg = "Sign in as authorized staff first."
                com.example.ui.screens.StorePreferences.setDefaultDbPreflightOutcome(
                    context = context,
                    tested = true,
                    passed = false,
                    billingBlocked = false,
                    message = msg
                )
                refreshDefaultDbMigrationProgress(isUploading = false, stageLabel = msg, lastError = msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }
            if (!isNetworkConnected()) {
                val msg = "No internet connection. Connect to internet before testing (default)."
                com.example.ui.screens.StorePreferences.setDefaultDbPreflightOutcome(
                    context = context,
                    tested = true,
                    passed = false,
                    billingBlocked = false,
                    message = msg
                )
                refreshDefaultDbMigrationProgress(isUploading = false, stageLabel = "Offline", lastError = msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }
            refreshDefaultDbMigrationProgress(
                isUploading = false,
                isPreflightRunning = true,
                stageLabel = "Testing 1 write & 1 read on (default)..."
            )
            val result = firestoreManager.testDefaultDbWriteAndReadProbe(
                deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName(),
                isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
            )
            val formattedMessage = when {
                result.passed -> "Preflight passed: 1 write & 1 server read succeeded on ${result.databaseId}."
                result.isBillingRequired -> "STOPPED — Billing Required on ${result.databaseId} (${result.errorCode}): ${result.rawMessage}"
                else -> "STOPPED — Preflight failed (${result.errorCode}): ${result.rawMessage}"
            }
            com.example.ui.screens.StorePreferences.setDefaultDbPreflightOutcome(
                context = context,
                tested = true,
                passed = result.passed,
                billingBlocked = result.isBillingRequired,
                message = formattedMessage
            )
            refreshDefaultDbMigrationProgress(
                isUploading = false,
                isPreflightRunning = false,
                stageLabel = if (result.passed) {
                    "Preflight passed (1 write + 1 read)"
                } else if (result.isBillingRequired) {
                    "STOPPED — Billing required on (default)"
                } else {
                    "STOPPED — Write/read test failed"
                },
                lastError = if (result.passed) null else formattedMessage
            )
            if (result.passed) {
                Result.success(result)
            } else {
                Result.failure(IllegalStateException(formattedMessage))
            }
        }

    suspend fun startOrResumeDefaultDbMigrationUpload(): Result<String> = withContext(Dispatchers.IO) {
        if (!com.example.util.DeviceRoleHelper.isTabletDevice(context)) {
            val msg = "Only the store tablet can start uploading to (default). This device cannot upload old records."
            DataSyncManager.recordError(msg)
            refreshDefaultDbMigrationProgress(isUploading = false, stageLabel = "Tablet required", lastError = msg)
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
        }
        if (!isNetworkConnected()) {
            val msg = "No internet connection. Connect to internet to resume uploading to (default)."
            DataSyncManager.recordError(msg)
            refreshDefaultDbMigrationProgress(isUploading = false, stageLabel = "Offline", lastError = msg)
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            val state = com.example.util.QuotaCircuitBreaker.currentState(context)
            val friendly = com.example.util.FirestoreSyncErrorHelper.classifyMessage(
                state.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
            )
            DataSyncManager.recordError(friendly.messageEn)
            refreshDefaultDbMigrationProgress(isUploading = false, stageLabel = "Quota limit paused", lastError = friendly.messageEn)
            return@withContext Result.failure(IllegalStateException(friendly.messageEn))
        }
        return@withContext try {
            syncExecutionMutex.withLock {
                DataSyncManager.clearError()
                DataSyncManager.setStatus(SyncStatus.SYNCING)
                firestoreManager.ensureNetworkEnabled()

                // Always test 1 write & 1 read on (default) first before marking or uploading any records
                val needPreflight = !com.example.ui.screens.StorePreferences.isDefaultDbPreflightPassed(context) ||
                    com.example.ui.screens.StorePreferences.isDefaultDbPreflightBillingBlocked(context) ||
                    !com.example.ui.screens.StorePreferences.isDefaultDbMigrationUserStarted(context)
                if (needPreflight) {
                    val preflightRes = testDefaultDbWriteAndRead()
                    if (preflightRes.isFailure) {
                        val errMsg = preflightRes.exceptionOrNull()?.message
                            ?: "Preflight 1-write/1-read test failed on (default). Stopped without marking or uploading records."
                        DataSyncManager.setStatus(SyncStatus.ERROR)
                        return@withLock Result.failure(IllegalStateException(errMsg))
                    }
                }

                com.example.ui.screens.StorePreferences.setDefaultDbMigrationPending(context, true)
                com.example.ui.screens.StorePreferences.setDefaultDbMigrationUserStarted(context, true)
                prepareLocalDataForDefaultDbMigrationIfNeeded()
                val beforeRemaining = countPendingLocalChanges()
                val totalTarget = maxOf(
                    com.example.ui.screens.StorePreferences.getDefaultDbMigrationTotal(context),
                    beforeRemaining
                )
                refreshDefaultDbMigrationProgress(
                    isUploading = true,
                    stageLabel = "Uploading local records to (default)..."
                )

                val pushSuccess = pushPendingLocalChanges()
                val remaining = DataSyncManager.pendingSyncCount.value
                val uploadedTotal = (totalTarget - remaining).coerceAtLeast(0)

                val hasHealthyListeners = synchronized(syncLock) { listenerJobs.any { it.isActive } }
                if (!hasHealthyListeners && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    launchSnapshotListeners(ListenerRestartReason.MANUAL_SYNC)
                }

                if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    val qState = com.example.util.QuotaCircuitBreaker.currentState(context)
                    val friendly = com.example.util.FirestoreSyncErrorHelper.classifyMessage(
                        qState.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
                    )
                    refreshDefaultDbMigrationProgress(
                        isUploading = false,
                        stageLabel = "Paused for cloud quota / rate limit",
                        lastError = friendly.messageEn
                    )
                    Result.failure(IllegalStateException(friendly.messageEn))
                } else if (!pushSuccess || remaining > 0) {
                    val errText = DataSyncManager.lastError.value
                        ?: "Upload stopped ($uploadedTotal / $totalTarget uploaded, $remaining remaining)."
                    if (com.example.data.firestore.DefaultDbPreflightResult.isBillingErrorMessage("", errText)) {
                        com.example.ui.screens.StorePreferences.setDefaultDbPreflightOutcome(
                            context = context,
                            tested = true,
                            passed = false,
                            billingBlocked = true,
                            message = errText
                        )
                    }
                    refreshDefaultDbMigrationProgress(
                        isUploading = false,
                        stageLabel = if (uploadedTotal == 0) "Stopped — 0 records uploaded" else "Paused — tap Resume ($remaining left)",
                        lastError = errText
                    )
                    Result.failure(IllegalStateException(errText))
                } else {
                    val summary = "Migration complete: all $totalTarget local records uploaded to (default)."
                    DataSyncManager.recordSuccess(summary)
                    DataSyncManager.setStatus(SyncStatus.LIVE_ACTIVE)
                    Result.success(summary)
                }
            }
        } catch (e: CancellationException) {
            refreshDefaultDbMigrationProgress(isUploading = false)
            throw e
        } catch (e: Exception) {
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            DataSyncManager.recordError(
                errorMsg = rawMsg,
                details = e.stackTraceToString(),
                error = e,
                operation = "default_db_migration"
            )
            refreshDefaultDbMigrationProgress(isUploading = false, lastError = rawMsg)
            Result.failure(IllegalStateException(rawMsg, e))
        }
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
        val closingsPending = database.cashRegisterClosingDao().countPendingSync()
        val movementsPending = database.cashDrawerMovementDao().countPendingSync()
        val cashLedgersPending = database.cashLedgerDao().countPendingSync()
        val cashBalancesPending = if (database.cashBalancesDao().getMainBalancesSync()?.needsSync == true) 1 else 0
        val couponsPending = database.rewardCouponDao().countPendingSync()
        val loyaltyPending = database.loyaltyTransactionDao().countPendingSync()
        val shop2TransfersPending = database.stockTransferDao().countPendingSync()
        val shop2PaymentsPending = database.shop2PaymentDao().countPendingSync()
        val shop2ShortagesPending = database.shop2ShortageDao().countPendingSync()
        val shop2ChargesPending = database.shop2ChargeDao().countPendingSync()
        val employeesPending = database.employeeDao().countPendingSync()
        val attendancePending = database.employeeAttendanceDao().countPendingSync()
        val salaryDuesPending = database.employeeSalaryDao().countSalaryDuesPendingSync()
        val salaryPaymentsPending = database.employeeSalaryDao().countSalaryPaymentsPendingSync()
        val advancesPending = database.employeeSalaryDao().countAdvancesPendingSync()
        val localDeletedProductIds = database.productDao().getDeletedProductIdsSync().toSet()
        val delProd = deletedProductIds.count { it !in localDeletedProductIds }
        val delHeld = pendingHeldDeleteIds.size
        val localTombstoneIds = database.saleDao().getDeletedSaleIdsSync().toSet()
        val delSale = pendingSaleDeleteIds.count { it !in localTombstoneIds }
        val catPending = if (com.example.ui.screens.StorePreferences.isCategoriesPendingSync(context)) 1 else 0
        val settingsPending = if (com.example.ui.screens.StorePreferences.isStoreSettingsPendingSync(context)) 1 else 0
        val voiceAliasesPending = if (com.example.ui.screens.StorePreferences.isVoiceAliasesPendingSync(context)) 1 else 0
        val fullImagesPending = com.example.util.ProductFullImageStore.getPendingUploadIds(context).size +
            com.example.util.ProductFullImageStore.getPendingDeleteIds(context).size
        val reviewedRefundPending = if (
            com.example.data.store.StoreInfoManager.state.value.pendingReviewedOldSupplierRefundIds.isNotEmpty()
        ) 1 else 0

        val total = p + b + c + s + r + e + l + so + sup + pur +
            closingsPending + movementsPending + cashLedgersPending + cashBalancesPending +
            couponsPending + loyaltyPending +
            shop2TransfersPending + shop2PaymentsPending + shop2ShortagesPending + shop2ChargesPending +
            employeesPending + attendancePending + salaryDuesPending + salaryPaymentsPending + advancesPending +
            delProd + delHeld + delSale + catPending + settingsPending + voiceAliasesPending +
            fullImagesPending + reviewedRefundPending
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

    private fun publicKhataMutexFor(customerId: String): Mutex =
        publicKhataMutexes.computeIfAbsent(customerId) { Mutex() }

    /**
     * Reconciles a single customer's complete local ledger against `customers/{id}/public_ledger`
     * on Firestore server: upserts missing/stale/non-enriched entries, deletes only locally
     * soft-deleted tombstones, and aligns cached customer balance if drifted.
     */
    suspend fun reconcileCustomerPublicKhata(customerId: String): Result<Int> = withContext(Dispatchers.IO) {
        val cleanId = customerId.trim()
        if (cleanId.isBlank()) return@withContext Result.success(0)
        if (!canSyncWithFirestore() ||
            !isNetworkConnected() ||
            com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            return@withContext Result.failure(IllegalStateException("Cloud sync unavailable"))
        }
        publicKhataMutexFor(cleanId).withLock {
            val customer = database.customerDao().getCustomerById(cleanId)
                ?: return@withLock Result.success(0)
            val allLocalEntries = database.ledgerDao().getAllEntriesForPartyIncludingDeletedSync(cleanId)
            val activeLocalEntries = allLocalEntries.filter {
                !it.isDeleted && com.example.util.PublicKhataReconciler.isCustomerEntryForId(it, cleanId)
            }
            val mirrorDetailsByEntryId = buildMirrorDetailsMapForEntries(activeLocalEntries)
            val cloudRes = firestoreManager.fetchCustomerPublicLedgerDocsFromServer(cleanId)
            if (cloudRes.isFailure) {
                return@withLock Result.failure(
                    cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to fetch public Khata")
                )
            }
            val cloudDocs = cloudRes.getOrThrow()
            val plan = com.example.util.PublicKhataReconciler.computeReconcilePlan(
                customerId = cleanId,
                currentCustomerBalance = customer.balance,
                allLocalCustomerEntries = allLocalEntries,
                cloudPublicDocsById = cloudDocs,
                mirrorDetailsByEntryId = mirrorDetailsByEntryId
            )
            if (!plan.hasMutations) {
                return@withLock Result.success(0)
            }
            val shouldSyncCustomerDoc = plan.shouldUpdateCustomerBalance ||
                plan.entriesToUpsert.isNotEmpty() ||
                plan.entryIdsToDelete.isNotEmpty()
            val updatedCustomerForCloud = if (shouldSyncCustomerDoc) {
                customer.copy(balance = plan.recomputedBalance, needsSync = false)
            } else {
                null
            }
            val applyRes = firestoreManager.applyCustomerPublicKhataReconcileBatch(
                customerId = cleanId,
                updatedCustomerForBalance = updatedCustomerForCloud,
                entriesToUpsert = plan.entriesToUpsert,
                mirrorDetailsByEntryId = mirrorDetailsByEntryId,
                entryIdsToDelete = plan.entryIdsToDelete
            )
            if (applyRes.isSuccess) {
                if (plan.shouldUpdateCustomerBalance) {
                    val latest = database.customerDao().getCustomerById(cleanId)
                    if (latest != null && kotlin.math.abs(latest.balance - plan.recomputedBalance) > 0.005) {
                        database.customerDao().insertCustomer(
                            latest.copy(balance = plan.recomputedBalance)
                        )
                    }
                }
                val touched = plan.entriesToUpsert.size + plan.entryIdsToDelete.size
                Log.d(TAG, "reconcileCustomerPublicKhata($cleanId): synced $touched public_ledger change(s)")
            }
            applyRes
        }
    }

    fun triggerAutoPublicKhataSyncForCustomer(customerId: String) {
        val cleanId = customerId.trim()
        if (cleanId.isBlank()) return
        if (!isAutomaticBackgroundPushAllowed() ||
            !isNetworkConnected() ||
            com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            return
        }
        if (!inFlightAutoPublicKhataCustomers.add(cleanId)) return
        scope.launch {
            try {
                delay(150L)
                reconcileCustomerPublicKhata(cleanId)
            } finally {
                inFlightAutoPublicKhataCustomers.remove(cleanId)
            }
        }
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
        val suppliers: Int = 0,
        val sales: Int = 0,
        val ledgers: Int = 0
    )

    private suspend fun pullCoreCollectionsFromServer(): Result<CloudPullSummary> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
        }
        firestoreManager.ensureNetworkEnabled()
        val pullStartMs = System.currentTimeMillis()
        val (uid, dbId) = currentSyncScopeKey()

        if (!com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)
        ) {
            firestoreManager.fetchDefaultDbMigrationCompletedFlag().onSuccess { completedRemotely ->
                if (completedRemotely) {
                    onRemoteDefaultDbMigrationCompletedDetected()
                }
            }
        }

        val succeededWatermarks = linkedMapOf<com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection, List<Long>>()

        val productsRes = firestoreManager.fetchProductsFromServer()
        if (productsRes.isFailure) {
            return@withContext Result.failure(
                productsRes.exceptionOrNull() ?: IllegalStateException("Could not fetch products from server.")
            )
        }
        val remoteProducts = productsRes.getOrThrow()
        val refreshedProducts = mergeProductsIntoRoom(
            remoteProducts = remoteProducts,
            isFromCache = false,
            allowPrune = true,
            allowOverwriteStaleGuarded = true
        )
        succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.PRODUCTS] = emptyList()

        var batchesCount = 0
        var refreshedBatches = 0
        firestoreManager.fetchBatchesFromServer().onSuccess { batches ->
            batchesCount = batches.size
            refreshedBatches = mergeBatchesIntoRoom(
                remoteBatches = batches,
                isFromCache = false,
                allowPrune = true,
                allowOverwriteStaleGuarded = true
            )
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.PRODUCT_BATCHES] = emptyList()
        }
        if (refreshedProducts > 0 || refreshedBatches > 0) {
            DataSyncManager.recordSuccess(
                "Stock reconciled: refreshed $refreshedProducts stuck product(s) & $refreshedBatches batch(es) from cloud"
            )
        }
        val phoneSnap = if (!com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        ) {
            com.example.util.PhoneOldRecordGuard.loadSnapshot(context)
        } else {
            null
        }
        val activePartyIdsBeforePull = com.example.data.sync.KhataSyncReconciler.findActivePostSnapshotPartyIds(
            pendingLedgerEntries = database.ledgerDao().getLedgerEntriesNeedingSync(),
            blockedLedgerIds = phoneSnap?.idsByTable?.get("ledger_entries").orEmpty()
        )

        val customersRes = firestoreManager.fetchCustomersFromServer()
        if (customersRes.isFailure) {
            val err = customersRes.exceptionOrNull()
                ?: IllegalStateException("Could not fetch customers from server.")
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(err, "Failed to pull customers from cloud")
            DataSyncManager.recordError(rawMsg, err.stackTraceToString(), err, "customers", "server_fetch")
            return@withContext Result.failure(err)
        }
        val remoteCustomers = customersRes.getOrThrow()
        val customersCount = remoteCustomers.size
        mergeCustomersIntoRoom(
            remoteCustomers = remoteCustomers,
            isFromCache = false,
            allowPrune = true,
            allowOverwriteStaleGuarded = true,
            activePhoneCustomerIds = activePartyIdsBeforePull.customerIds
        )
        succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.CUSTOMERS] = emptyList()

        val suppliersRes = firestoreManager.fetchSuppliersFromServer()
        if (suppliersRes.isFailure) {
            val err = suppliersRes.exceptionOrNull()
                ?: IllegalStateException("Could not fetch suppliers from server.")
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(err, "Failed to pull suppliers from cloud")
            DataSyncManager.recordError(rawMsg, err.stackTraceToString(), err, "suppliers", "server_fetch")
            return@withContext Result.failure(err)
        }
        val remoteSuppliers = suppliersRes.getOrThrow()
        val suppliersCount = remoteSuppliers.size
        mergeSuppliersIntoRoom(
            remoteSuppliers = remoteSuppliers,
            isFromCache = false,
            allowOverwriteStaleGuarded = true,
            activePhoneSupplierIds = activePartyIdsBeforePull.supplierIds
        )
        succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SUPPLIERS] = emptyList()

        firestoreManager.fetchExpensesFromServer().onSuccess { expenses ->
            mergeExpensesIntoRoom(expenses, isFromCache = false)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.EXPENSES] = emptyList()
        }
        var salesCount = 0
        val salesPullRes = firestoreManager.fetchAllSalesWithItemsFromServer()
        if (salesPullRes.isFailure) {
            val err = salesPullRes.exceptionOrNull()
                ?: IllegalStateException("Could not fetch sales from server.")
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(
                err,
                "Failed to pull sales from cloud"
            )
            DataSyncManager.recordError(
                errorMsg = rawMsg,
                details = err.stackTraceToString(),
                error = err,
                collectionName = "sales",
                operation = "server_fetch"
            )
            return@withContext Result.failure(err)
        }
        val pullResult = salesPullRes.getOrThrow()
        salesCount = pullResult.sales.size
        // Never prune older/unsynced local bills during additive server pull.
        mergeSalesIntoRoom(pullResult.sales, isFromCache = false, windowStartMs = null, allowPrune = false)
        if (pullResult.items.isNotEmpty()) {
            mergeSaleItemsIntoRoom(pullResult.items)
        }
        if (pullResult.isComplete) {
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SALES] =
                pullResult.observedUpdatedAtMs
        }
        firestoreManager.fetchHeldBillsWithItemsFromServer().onSuccess { remoteHeldBills ->
            mergeHeldBillsIntoRoom(remoteHeldBills, isFromCache = false, allowPrune = true)
        }
        firestoreManager.fetchSaleReturnsWithItemsFromServer().onSuccess { (remoteReturns, remoteReturnItems) ->
            mergeSaleReturnsIntoRoom(remoteReturns, isFromCache = false, windowStartMs = null, allowPrune = false)
            mergeEmbeddedReturnItemsIntoRoom(remoteReturnItems)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SALE_RETURNS] = emptyList()
        }
        val ledgerPullRes = firestoreManager.fetchAllLedgerEntriesWithDeletionsFromServer()
        if (ledgerPullRes.isFailure) {
            val err = ledgerPullRes.exceptionOrNull()
                ?: IllegalStateException("Could not fetch ledger entries from server.")
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(err, "Failed to pull ledger entries from cloud")
            DataSyncManager.recordError(rawMsg, err.stackTraceToString(), err, "ledger_entries", "server_fetch")
            return@withContext Result.failure(err)
        }
        val ledgerPull = ledgerPullRes.getOrThrow()
        val ledgersCount = ledgerPull.active.size
        mergeLedgerEntriesIntoRoom(
            remoteLedgers = ledgerPull.active,
            isFromCache = false,
            windowStartMs = null,
            allowPrune = false,
            softDeletedIds = ledgerPull.deletedIds,
            allowOverwriteStaleGuarded = true
        )
        if (ledgerPull.isComplete) {
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.LEDGER_ENTRIES] =
                ledgerPull.observedUpdatedAtMs
        }
        firestoreManager.fetchStockOutsFromServer().onSuccess { remoteStockOuts ->
            mergeStockOutsIntoRoom(remoteStockOuts, isFromCache = false, windowStartMs = null, allowPrune = false)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.STOCK_OUT_ENTRIES] = emptyList()
        }
        firestoreManager.fetchCashRegisterClosingsInitialSeed().onSuccess { batch ->
            mergeCashRegisterClosingsIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.CASH_REGISTER_CLOSINGS] =
                listOfNotNull(batch.maxUpdatedAtMs.takeIf { it > 0L })
        }
        firestoreManager.fetchCashDrawerMovementsInitialSeed().onSuccess { batch ->
            mergeCashDrawerMovementsIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.CASH_DRAWER_MOVEMENTS] =
                listOfNotNull(batch.maxUpdatedAtMs.takeIf { it > 0L })
        }
        firestoreManager.fetchMainCashBalancesServer().onSuccess { serverBalances ->
            mergeCashBalancesIntoRoom(serverBalances, isFromCache = false)
        }
        firestoreManager.fetchRewardCouponsInitialSeed().onSuccess { batch ->
            mergeRewardCouponsIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.REWARD_COUPONS] =
                listOfNotNull(batch.maxUpdatedAtMs.takeIf { it > 0L })
        }
        firestoreManager.fetchLoyaltyTransactionsInitialSeed().onSuccess { batch ->
            mergeLoyaltyTransactionsIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.LOYALTY_TRANSACTIONS] =
                listOfNotNull(batch.maxUpdatedAtMs.takeIf { it > 0L })
        }
        firestoreManager.fetchStockTransfersInitialSeed().onSuccess { batch ->
            mergeStockTransfersIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.STOCK_TRANSFERS] =
                listOfNotNull(batch.maxUpdatedAtMs.takeIf { it > 0L })
        }
        firestoreManager.fetchShop2PaymentsInitialSeed().onSuccess { batch ->
            mergeShop2PaymentsIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SHOP2_PAYMENTS] =
                listOfNotNull(batch.maxUpdatedAtMs.takeIf { it > 0L })
        }
        firestoreManager.fetchShop2ShortagesInitialSeed().onSuccess { batch ->
            mergeShop2ShortagesIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SHOP2_SHORTAGES] =
                listOfNotNull(batch.maxUpdatedAtMs.takeIf { it > 0L })
        }
        firestoreManager.fetchShop2ChargesInitialSeed().onSuccess { batch ->
            mergeShop2ChargesIntoRoom(batch.active, isFromCache = false, softDeletedIds = batch.deletedIds)
            succeededWatermarks[com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SHOP2_CHARGES] =
                listOfNotNull(batch.maxUpdatedAtMs.takeIf { it > 0L })
        }
        refreshOrders()

        val serverNowMs = firestoreManager.ensureServerClockCalibrated()
        succeededWatermarks.forEach { (col, observed) ->
            val safeWatermark = com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                serverNowMs = serverNowMs,
                observedUpdatedAtMs = observed
            )
            watermarkStore.repairWatermark(uid, dbId, col, safeWatermark)
        }

        refreshOfflineMissingBillsSummary()
        refreshKhataSyncReport()

        Result.success(
            CloudPullSummary(
                products = remoteProducts.size,
                batches = batchesCount,
                customers = customersCount,
                suppliers = suppliersCount,
                sales = salesCount,
                ledgers = ledgersCount
            )
        )
    }

    /**
     * Fast local/offline refresh of pending unblocked Customer Khata & Supplier payment entries.
     */
    suspend fun refreshKhataSyncReport() = withContext(Dispatchers.IO) {
        val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
        val snap = if (!isTablet && com.example.util.PhoneOldRecordGuard.hasSnapshot(context)) {
            com.example.util.PhoneOldRecordGuard.loadSnapshot(context)
        } else {
            null
        }
        val pendingLedgers = database.ledgerDao().getLedgerEntriesNeedingSync()
        val pendingCustomers = database.customerDao().getCustomersNeedingSync()
        val pendingSuppliers = database.supplierDao().getSuppliersNeedingSync()
        val customersById = database.customerDao().getAllCustomersSync().associateBy { it.id }
        val suppliersById = database.supplierDao().getAllSuppliersSync().associateBy { it.id }
        val existing = _khataSyncReport.value
        val updated = com.example.data.sync.KhataSyncReconciler.buildKhataSyncReport(
            localPendingLedgers = pendingLedgers,
            customersById = customersById,
            suppliersById = suppliersById,
            blockedLedgerIds = snap?.idsByTable?.get("ledger_entries").orEmpty(),
            blockedCustomerIds = snap?.idsByTable?.get("customers").orEmpty(),
            blockedSupplierIds = snap?.idsByTable?.get("suppliers").orEmpty(),
            localPendingCustomers = pendingCustomers,
            localPendingSuppliers = pendingSuppliers,
            isCloudCheckDone = false,
            errorMessage = existing.errorMessage
        )
        _khataSyncReport.value = updated
    }

    /**
     * Verifies pending unblocked phone-entered Customer Khata and Supplier entries against
     * `(default)` Firestore by exact document ID (1 read per waiting entry).
     */
    suspend fun checkKhataSyncAgainstCloud(): Result<com.example.data.sync.KhataSyncReconciler.KhataSyncReport> =
        withContext(Dispatchers.IO) {
            val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
            val snap = if (!isTablet && com.example.util.PhoneOldRecordGuard.hasSnapshot(context)) {
                com.example.util.PhoneOldRecordGuard.loadSnapshot(context)
            } else {
                null
            }
            val blockedLedgers = snap?.idsByTable?.get("ledger_entries").orEmpty()
            val blockedCustomers = snap?.idsByTable?.get("customers").orEmpty()
            val blockedSuppliers = snap?.idsByTable?.get("suppliers").orEmpty()

            val pendingLedgers = database.ledgerDao().getLedgerEntriesNeedingSync()
            val pendingCustomers = database.customerDao().getCustomersNeedingSync()
            val pendingSuppliers = database.supplierDao().getSuppliersNeedingSync()
            val allLocalLedgers = database.ledgerDao().getAllLedgerEntriesSync()
            val customersById = database.customerDao().getAllCustomersSync().associateBy { it.id }
            val suppliersById = database.supplierDao().getAllSuppliersSync().associateBy { it.id }

            if (!canSyncWithFirestore() || !isNetworkConnected()) {
                val msg = if (!isNetworkConnected()) {
                    "Offline — showing local pending Khata & Supplier entries"
                } else {
                    "Sign in as authorized staff first"
                }
                val offlineReport = com.example.data.sync.KhataSyncReconciler.buildKhataSyncReport(
                    localPendingLedgers = pendingLedgers,
                    customersById = customersById,
                    suppliersById = suppliersById,
                    blockedLedgerIds = blockedLedgers,
                    blockedCustomerIds = blockedCustomers,
                    blockedSupplierIds = blockedSuppliers,
                    localPendingCustomers = pendingCustomers,
                    localPendingSuppliers = pendingSuppliers,
                    cloudActiveLedgerIds = null,
                    isCloudCheckDone = false,
                    errorMessage = msg
                )
                _khataSyncReport.value = offlineReport
                return@withContext Result.failure(IllegalStateException(msg))
            }

            // True Phone-vs-Cloud comparison: fetch ALL server ledger IDs (active + soft-deleted)
            // so even missing entries marked needsSync=false or trapped in PhoneOldRecordGuard are caught.
            val idsRes = firestoreManager.fetchAllLedgerEntryIdsFromServer()
            return@withContext idsRes.fold(
                onSuccess = { (cloudActive, cloudDeleted) ->
                    val report = com.example.data.sync.KhataSyncReconciler.buildFullServerDiffReport(
                        allLocalLedgers = allLocalLedgers,
                        customersById = customersById,
                        suppliersById = suppliersById,
                        blockedLedgerIds = blockedLedgers,
                        cloudActiveLedgerIds = cloudActive,
                        cloudDeletedLedgerIds = cloudDeleted
                    )
                    _khataSyncReport.value = report
                    Result.success(report)
                },
                onFailure = { err ->
                    val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(err)
                    val fallback = com.example.data.sync.KhataSyncReconciler.buildKhataSyncReport(
                        localPendingLedgers = pendingLedgers,
                        customersById = customersById,
                        suppliersById = suppliersById,
                        blockedLedgerIds = blockedLedgers,
                        blockedCustomerIds = blockedCustomers,
                        blockedSupplierIds = blockedSuppliers,
                        localPendingCustomers = pendingCustomers,
                        localPendingSuppliers = pendingSuppliers,
                        cloudActiveLedgerIds = null,
                        isCloudCheckDone = false,
                        errorMessage = rawMsg
                    )
                    _khataSyncReport.value = fallback
                    Result.failure(err)
                }
            )
        }

    /**
     * Safely uploads verified-missing post-snapshot Customer Khata and Supplier payment entries
     * together with recalculated parent balances — even if the parent party ID predates migration.
     */
    suspend fun uploadVerifiedKhataEntries(
        requestedEntryIds: List<String>
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore()) {
            return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
        }
        if (!isNetworkConnected()) {
            return@withContext Result.failure(IllegalStateException("No internet connection."))
        }
        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            return@withContext Result.failure(
                IllegalStateException(
                    com.example.util.QuotaCircuitBreaker.currentState(context).lastQuotaError
                        ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
                )
            )
        }
        val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
        val blockedLedgers = if (!isTablet && com.example.util.PhoneOldRecordGuard.hasSnapshot(context)) {
            com.example.util.PhoneOldRecordGuard.loadSnapshot(context).idsByTable["ledger_entries"].orEmpty()
        } else {
            emptySet()
        }
        val idsRes = firestoreManager.checkLedgerEntryIdsOnServer(requestedEntryIds)
        if (idsRes.isFailure) {
            return@withContext Result.failure(idsRes.exceptionOrNull() ?: IllegalStateException("Cloud check failed"))
        }
        val (cloudActive, cloudDeleted) = idsRes.getOrThrow()
        val allLocalLedgers = database.ledgerDao().getAllLedgerEntriesSync()
        val toUpload = com.example.data.sync.KhataSyncReconciler.selectSafeLedgerEntriesToUpload(
            requestedEntryIds = requestedEntryIds,
            localLedgers = allLocalLedgers,
            blockedLedgerIds = blockedLedgers,
            cloudActiveLedgerIds = cloudActive,
            cloudDeletedLedgerIds = cloudDeleted,
            allowVerifiedMissingGuarded = true
        )
        if (toUpload.isEmpty()) {
            // Clear dirty flag for entries already confirmed present on cloud
            val alreadySynced = allLocalLedgers.filter { it.id in cloudActive && it.needsSync }
            if (alreadySynced.isNotEmpty()) {
                database.ledgerDao().insertLedgerEntries(alreadySynced.map { it.copy(needsSync = false) })
                updatePendingSyncCount()
            }
            refreshKhataSyncReport()
            return@withContext Result.success("All selected Khata & Supplier entries are already in cloud.")
        }

        var uploadedCount = 0
        var lastError: Throwable? = null
        val touchedCustomerIds = linkedSetOf<String>()
        for (entry in toUpload) {
            val isSupplier = com.example.data.sync.KhataSyncReconciler.isSupplierEntry(entry)
            var updatedCust: Customer? = null
            var updatedSup: Supplier? = null
            var mirrorDetails: com.example.util.KhataMirrorDetails? = null
            if (isSupplier) {
                val sup = database.supplierDao().getSupplierById(entry.partyId)
                if (sup != null) {
                    val entries = database.ledgerDao().getEntriesForPartySync(sup.id)
                    val recalcBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(sup.id, entries)
                    updatedSup = sup.copy(balance = recalcBal, needsSync = false)
                }
            } else {
                val cust = database.customerDao().getCustomerById(entry.partyId)
                if (cust != null) {
                    val entries = database.ledgerDao().getEntriesForPartySync(cust.id)
                    val recalcBal = com.example.utils.LedgerCalculator.calculateCustomerBalance(cust.id, entries)
                    updatedCust = cust.copy(balance = recalcBal, needsSync = false)
                    mirrorDetails = resolveMirrorDetailsForEntry(entry)
                }
            }

            val pushRes = firestoreManager.pushVerifiedKhataLedgerBundle(
                entry = entry,
                updatedCustomer = updatedCust,
                updatedSupplier = updatedSup,
                mirrorDetails = mirrorDetails
            )
            if (pushRes.isSuccess) {
                val uploaded = pushRes.getOrThrow()
                if (uploaded) uploadedCount++
                if (!isSupplier && entry.partyId.isNotBlank()) {
                    touchedCustomerIds.add(entry.partyId)
                }
                database.withTransaction {
                    database.ledgerDao().insertLedgerEntry(entry.copy(needsSync = false))
                    updatedCust?.let { database.customerDao().insertCustomer(it) }
                    updatedSup?.let { database.supplierDao().insertSupplier(it) }
                }
            } else {
                lastError = pushRes.exceptionOrNull()
                break
            }
            delay(60L)
        }
        for (custId in touchedCustomerIds) {
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) break
            reconcileCustomerPublicKhata(custId)
        }
        updatePendingSyncCount()
        checkKhataSyncAgainstCloud()
        return@withContext if (lastError != null && uploadedCount == 0) {
            Result.failure(lastError)
        } else {
            val msg = if (lastError != null) {
                "Uploaded $uploadedCount entry(ies) before stopping: ${lastError.message}"
            } else {
                "Uploaded $uploadedCount Khata/Supplier entry(ies) to (default) cloud."
            }
            Result.success(msg)
        }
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
        if (!com.example.util.DeviceRoleHelper.isTabletDevice(context)) {
            if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)) {
                val msg = "Phone migration is still waiting on tablet confirmation. Unlock phone or check tablet status first."
                DataSyncManager.recordError(msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }
            if (!canSyncWithFirestore()) {
                return@withContext Result.failure(IllegalStateException("Sign in as authorized staff first."))
            }
            if (!isNetworkConnected()) {
                val msg = "No internet connection. Connect to internet to upload missing phone entries."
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
                DataSyncManager.clearError()
                DataSyncManager.setStatus(SyncStatus.SYNCING)
                val pushedOk = pushPendingLocalChanges()
                val diffRes = checkKhataSyncAgainstCloud()
                val missingIds = diffRes.getOrNull()?.waitingEntries?.map { it.entry.id }.orEmpty()
                val khataSummary = if (missingIds.isNotEmpty()) {
                    uploadVerifiedKhataEntries(missingIds).getOrElse { it.message ?: "Khata upload failed" }
                } else {
                    ""
                }
                DataSyncManager.setStatus(if (pushedOk) SyncStatus.LIVE_ACTIVE else SyncStatus.ERROR)
                val summaryMsg = when {
                    missingIds.isNotEmpty() && khataSummary.isNotBlank() -> khataSummary
                    pushedOk -> "Phone changes uploaded safely. All Khata & Supplier entries match cloud."
                    else -> DataSyncManager.lastError.value ?: "Some phone changes could not be uploaded."
                }
                if (pushedOk || missingIds.isNotEmpty()) {
                    Result.success(summaryMsg)
                } else {
                    Result.failure(IllegalStateException(summaryMsg))
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
                DataSyncManager.recordError(rawMsg)
                DataSyncManager.setStatus(SyncStatus.ERROR)
                Result.failure(e)
            }
        }
        if (firestoreManager.getConnectedDatabaseId() == com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID) {
            return@withContext startOrResumeDefaultDbMigrationUpload()
        }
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

                com.example.ui.screens.StorePreferences.setDefaultDbMigrationPending(context, true)
                com.example.ui.screens.StorePreferences.setDefaultDbMigrationUserStarted(context, true)
                com.example.ui.screens.StorePreferences.setDefaultDbMigrationPrepared(context, true)
                com.example.ui.screens.StorePreferences.setDefaultDbMigrationCashReconciled(context, false)
                val queuedCount = markAllLocalRecordsNeedsSyncForMigration()

                if (queuedCount == 0) {
                    DataSyncManager.recordSuccess("No local records to upload.")
                    refreshDefaultDbMigrationProgress(isUploading = false)
                    return@withLock Result.success("No local records found to upload.")
                }

                val pushSuccess = pushPendingLocalChanges()
                val remaining = DataSyncManager.pendingSyncCount.value
                val uploadedApprox = (queuedCount - remaining).coerceAtLeast(0)

                val hasHealthyListeners = synchronized(syncLock) { listenerJobs.any { it.isActive } }
                if (!hasHealthyListeners && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    val uploadStartReason = if (stoppedDueToQuotaError) {
                        ListenerRestartReason.QUOTA_ERROR_RETRY
                    } else {
                        ListenerRestartReason.MANUAL_SYNC
                    }
                    stoppedDueToQuotaError = false
                    launchSnapshotListeners(uploadStartReason)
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
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            DataSyncManager.recordError(
                errorMsg = rawMsg,
                details = e.stackTraceToString(),
                error = e,
                operation = "force_upload"
            )
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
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
                        launchSnapshotListeners(ListenerRestartReason.PULL_FROM_CLOUD)
                    }
                    com.example.ui.screens.StorePreferences.setLastFullReconciliationTimestamp(
                        context,
                        System.currentTimeMillis()
                    )
                    DataSyncManager.recordSuccess(
                        "Pulled from cloud (${summary.products} products, ${summary.batches} batches, ${summary.customers} customers, ${summary.suppliers} suppliers, ${summary.sales} POS bills, ${summary.ledgers} ledgers)"
                    )
                    Result.success(summary)
                } else {
                    val err = pullRes.exceptionOrNull()
                    if (err is CancellationException) throw err
                    val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(err)
                    DataSyncManager.recordError(
                        errorMsg = rawMsg,
                        details = err?.stackTraceToString().orEmpty(),
                        error = err,
                        operation = "pull_all_from_cloud"
                    )
                    val friendly = com.example.util.FirestoreSyncErrorHelper.classify(err)
                    Result.failure(IllegalStateException(friendly.messageEn, err))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            DataSyncManager.recordError(
                errorMsg = rawMsg,
                details = e.stackTraceToString(),
                error = e,
                operation = "pull_all_from_cloud"
            )
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    /**
     * Explicitly clears the persisted Firebase daily quota circuit-breaker pause (e.g. after
     * upgrading to Blaze or after reset) and runs a fresh manual sync.
     */
    fun resumeFromQuotaPauseAndSync() {
        com.example.util.QuotaCircuitBreaker.clearQuotaPause(context)
        stoppedDueToQuotaError = false
        DataSyncManager.clearError()
        triggerManualSync(
            ignoreQuotaPause = true,
            restartReason = ListenerRestartReason.RESUME_SYNC
        )
    }

    // Manual sync trigger: calibrates server clock, pushes pending local mutations,
    // reconciles authoritative server products, repairs skewed watermarks, and refreshes listeners.
    fun triggerManualSync(
        ignoreQuotaPause: Boolean = false,
        restartReason: ListenerRestartReason? = null
    ) {
        if (!canSyncWithFirestore()) {
            Log.i(TAG, "Manual sync skipped: user is not signed in or authorized.")
            DataSyncManager.setStatus(SyncStatus.OFFLINE)
            return
        }
        val wasQuotaPaused = com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        val recoveredFromQuota = ignoreQuotaPause || stoppedDueToQuotaError || wasQuotaPaused
        val resolvedReason = restartReason ?: when {
            recoveredFromQuota -> ListenerRestartReason.QUOTA_ERROR_RETRY
            stoppedDueToAuthChange -> ListenerRestartReason.AUTH_CHANGE
            else -> ListenerRestartReason.MANUAL_SYNC
        }
        if (ignoreQuotaPause) {
            com.example.util.QuotaCircuitBreaker.clearQuotaPause(context)
            stoppedDueToQuotaError = false
        } else if (wasQuotaPaused) {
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
                        if (!isNetworkConnected()) {
                            DataSyncManager.recordCacheOnly("Offline — awaiting network connection", clearError = true)
                            return@withLock
                        }
                        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            stoppedDueToQuotaError = true
                            return@withLock
                        }
                        DataSyncManager.setStatus(SyncStatus.SYNCING)
                        firestoreManager.ensureNetworkEnabled()
                        firestoreManager.ensureServerClockCalibrated(forceProbe = true)

                        if (com.example.util.DeviceRoleHelper.isTabletDevice(context)) {
                            publishDefaultDbMigrationCompletedIfTablet()
                        } else if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)) {
                            checkTabletMigrationStatusFromCloud()
                        }

                        val pushSuccess = if (isAutomaticBackgroundPushAllowed()) {
                            pushPendingLocalChanges()
                        } else {
                            Log.i(TAG, "Manual sync skipped upload step: awaiting manual tablet Start on (default) migration.")
                            true
                        }
                        if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                            stoppedDueToQuotaError = true
                            return@withLock
                        }

                        // Pull authoritative server products so Sync Now reconciles two-way even if
                        // a prior incremental watermark missed or skipped another device's edit.
                        var watermarkShiftedBackward = false
                        val productsSeedRes = firestoreManager.fetchProductsInitialSeed()
                        if (productsSeedRes.isSuccess) {
                            val seed = productsSeedRes.getOrThrow()
                            mergeProductsIntoRoom(
                                remoteProducts = seed.active,
                                isFromCache = false,
                                softDeletedIds = seed.deletedIds,
                                allowPrune = true,
                                allowOverwriteStaleGuarded = true
                            )
                            firestoreManager.fetchBatchesInitialSeed().onSuccess { batchSeed ->
                                mergeBatchesIntoRoom(
                                    remoteBatches = batchSeed.active,
                                    isFromCache = false,
                                    allowPrune = true,
                                    allowOverwriteStaleGuarded = true
                                )
                            }
                            val (uid, dbId) = currentSyncScopeKey()
                            val col = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.PRODUCTS
                            val prevPlan = watermarkStore.getPlan(uid, dbId, col)
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val repairedWm = com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNow,
                                observedUpdatedAtMs = seed.observedUpdatedAtMs
                            )
                            watermarkShiftedBackward = prevPlan.storedWatermarkMs > (repairedWm + 1_000L)
                            watermarkStore.repairWatermark(uid, dbId, col, repairedWm)
                        } else {
                            val err = productsSeedRes.exceptionOrNull()
                            if (err != null && com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(err)) {
                                com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, err.message)
                                stopSync(keepQuotaErrorStatus = true)
                                return@withLock
                            }
                            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(
                                err,
                                "Failed to pull latest products from cloud"
                            )
                            DataSyncManager.recordError(
                                errorMsg = rawMsg,
                                details = err?.stackTraceToString().orEmpty(),
                                error = err,
                                collectionName = "products",
                                operation = "server_fetch"
                            )
                            return@withLock
                        }

                        // Reconcile authoritative customers & cash balances during Sync Now so
                        // Udhar to Collect and UPI/Reserve balances never stay drifted.
                        firestoreManager.fetchCustomersInitialSeed().onSuccess { custSeed ->
                            mergeCustomersIntoRoom(
                                remoteCustomers = custSeed.active,
                                isFromCache = false,
                                softDeletedIds = custSeed.deletedIds,
                                allowPrune = false
                            )
                            val (uid, dbId) = currentSyncScopeKey()
                            val custCol = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.CUSTOMERS
                            val prevCustPlan = watermarkStore.getPlan(uid, dbId, custCol)
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val repairedCustWm = com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNow,
                                observedUpdatedAtMs = custSeed.observedUpdatedAtMs
                            )
                            if (prevCustPlan.storedWatermarkMs > (repairedCustWm + 1_000L)) {
                                watermarkShiftedBackward = true
                            }
                            watermarkStore.repairWatermark(uid, dbId, custCol, repairedCustWm)
                        }
                        firestoreManager.fetchSuppliersInitialSeed().onSuccess { supSeed ->
                            mergeSuppliersIntoRoom(
                                remoteSuppliers = supSeed.active,
                                isFromCache = false,
                                allowPrune = false
                            )
                            val (uid, dbId) = currentSyncScopeKey()
                            val supCol = com.example.data.sync.IncrementalSyncWatermarkLogic.SyncCollection.SUPPLIERS
                            val prevSupPlan = watermarkStore.getPlan(uid, dbId, supCol)
                            val serverNow = com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
                            val repairedSupWm = com.example.data.sync.IncrementalSyncWatermarkLogic.computeRepairedWatermark(
                                serverNowMs = serverNow,
                                observedUpdatedAtMs = supSeed.observedUpdatedAtMs
                            )
                            if (prevSupPlan.storedWatermarkMs > (repairedSupWm + 1_000L)) {
                                watermarkShiftedBackward = true
                            }
                            watermarkStore.repairWatermark(uid, dbId, supCol, repairedSupWm)
                        }
                        firestoreManager.fetchMainCashBalancesServer().onSuccess { serverBalances ->
                            mergeCashBalancesIntoRoom(serverBalances, isFromCache = false)
                        }

                        syncHistoricalCollectionsDeltaOnce()
                        refreshKhataSyncReport()

                        val hasHealthyListeners = synchronized(syncLock) {
                            listenerJobs.any { it.isActive }
                        }
                        if (!hasHealthyListeners || watermarkShiftedBackward) {
                            launchSnapshotListeners(
                                restartReason = resolvedReason,
                                forceRestart = watermarkShiftedBackward
                            )
                        }
                        stoppedDueToQuotaError = false
                        stoppedDueToAuthChange = false
                        val chunkSummary = com.example.util.QuotaCircuitBreaker.currentState(context).lastChunkSummary
                        if (!chunkSummary.isNullOrBlank()) {
                            DataSyncManager.recordSuccess(chunkSummary)
                        } else if (pushSuccess) {
                            DataSyncManager.recordSuccess("Two-way cloud sync complete (${productsSeedRes.getOrNull()?.active?.size ?: 0} products)")
                        } else if (DataSyncManager.lastError.value.isNullOrBlank()) {
                            DataSyncManager.recordError(
                                errorMsg = "Cloud pull complete; some local changes remain queued",
                                operation = "manual_sync"
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "triggerManualSync failed: ${e.message}", e)
                    if (com.example.util.QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                        com.example.util.QuotaCircuitBreaker.tripOnQuotaError(context, e.message)
                        stopSync(keepQuotaErrorStatus = true)
                    }
                    if (!com.example.util.FirestoreSyncErrorHelper.isCancellationError(e)) {
                        val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
                        DataSyncManager.recordError(
                            errorMsg = rawMsg,
                            details = e.stackTraceToString(),
                            error = e,
                            operation = "manual_sync"
                        )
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
                startAuthorizedSync(ListenerRestartReason.DATA_WIPE)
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
                    launchSnapshotListeners(ListenerRestartReason.PULL_FROM_CLOUD)
                    val summary = pullRes.getOrThrow()
                    val count = summary.products
                    val now = System.currentTimeMillis()
                    com.example.ui.screens.StorePreferences.setLastFullReconciliationTimestamp(context, now)
                    DataSyncManager.recordSuccess("Refreshed from cloud ($count products, ${summary.sales} bills loaded)")
                    Result.success(count)
                } else {
                    val err = pullRes.exceptionOrNull()
                    if (err is CancellationException) throw err
                    val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(err)
                    DataSyncManager.recordError(
                        errorMsg = rawMsg,
                        details = err?.stackTraceToString().orEmpty(),
                        error = err,
                        operation = "clear_cache_and_pull"
                    )
                    val friendly = com.example.util.FirestoreSyncErrorHelper.classify(err)
                    Result.failure(IllegalStateException(friendly.messageEn, err))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            DataSyncManager.recordError(
                errorMsg = rawMsg,
                details = e.stackTraceToString(),
                error = e,
                operation = "clear_cache_and_pull"
            )
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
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
            database.cashRegisterClosingDao().deleteAllClosings()
            database.cashDrawerMovementDao().deleteAllMovements()
            database.cashLedgerDao().deleteAllEntries()
            database.cashBalancesDao().deleteAllBalances()
            database.rewardCouponDao().deleteAllCoupons()
            database.loyaltyTransactionDao().deleteAllLoyaltyTransactions()
            database.stockTransferDao().deleteAllTransfers()
            database.shop2PaymentDao().deleteAllPayments()
            database.shop2ShortageDao().deleteAllShortages()
            database.shop2ChargeDao().deleteAllCharges()
        }

        lastServerCashBalances = null
        inFlightSaleIds.clear()
        inFlightHeldResumeIds.clear()
        lastCatalogStockSyncMs.clear()
        pendingCatalogMetaIds.clear()
        deletedSaleIds.clear()
        pendingSaleDeleteIds.clear()
        deletedReturnIds.clear()
        deletedProductIds.clear()
        deletedHeldSaleIds.clear()
        pendingHeldDeleteIds.clear()
        _onlineOrders.value = emptyList()
        onlineOrderAlertTracker.clearAll()
        paymentClaimAlertTracker.clearAll()
        com.example.ui.screens.StorePreferences.clearOperationalBusinessCaches(context)
        com.example.util.QuotaCircuitBreaker.clearHistoricalCatchUpWatermarks(context)
        watermarkStore.clearAll()
        listenerGuard.resetScope()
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
            startAuthorizedSync(ListenerRestartReason.DATA_WIPE)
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

            startAuthorizedSync(ListenerRestartReason.DATA_WIPE)

            Result.success(
                WipeStoreDataResult(
                    localCleared = true,
                    cloudDeletedDocs = cloudSummary.totalDeletedDocs,
                    wipedAtMs = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Local database wipe failed after cloud wipe: ${e.message}", e)
            startAuthorizedSync(ListenerRestartReason.DATA_WIPE)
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
                startAuthorizedSync(ListenerRestartReason.DATA_TRANSFER)
            }
        }
    }

    fun dismissProductRecovery(productId: String, signature: String) {
        _dismissedProductRecovery.value =
            com.example.ui.screens.StorePreferences.dismissProductRecovery(context, productId, signature)
    }

    fun dismissAllProductRecoveries(entries: Map<String, String>) {
        _dismissedProductRecovery.value =
            com.example.ui.screens.StorePreferences.dismissProductRecoveries(context, entries)
    }

    fun undismissProductRecovery(productId: String) {
        _dismissedProductRecovery.value =
            com.example.ui.screens.StorePreferences.undismissProductRecovery(context, productId)
    }

    fun clearDismissedProductRecoveries() {
        _dismissedProductRecovery.value =
            com.example.ui.screens.StorePreferences.clearDismissedProductRecoveries(context)
    }

    /**
     * Applies a specific reviewed recovery fix for a single product (e.g. restoring name/cost/price
     * or explicitly restoring stock from active batches), optionally clearing any stale positive batches
     * when keeping the product at zero stock.
     */
    suspend fun applyProductRecoveryFix(
        updatedProduct: Product,
        clearStaleBatches: Boolean = false
    ): Result<Product> = withContext(Dispatchers.IO) {
        try {
            wipeMutex.withLock {
                val nowMs = System.currentTimeMillis()
                val localProduct = updatedProduct.copy(needsSync = true)
                if (localProduct.id.isNotBlank()) {
                    recentProductRecoveryWriteMs[localProduct.id] = nowMs
                }

                val batchesToZero = if (clearStaleBatches && localProduct.id.isNotBlank()) {
                    database.productBatchDao().getBatchesForProductSync(localProduct.id)
                        .filter { it.quantity > 0.0005 }
                        .map {
                            recentBatchRecoveryWriteMs[it.id] = nowMs
                            it.copy(quantity = 0.0, needsSync = true)
                        }
                } else {
                    emptyList()
                }

                database.withTransaction {
                    database.productDao().insertProduct(localProduct)
                    if (batchesToZero.isNotEmpty()) {
                        database.productBatchDao().insertBatches(batchesToZero)
                    }
                }
                _dismissedProductRecovery.value =
                    com.example.ui.screens.StorePreferences.undismissProductRecovery(context, localProduct.id)

                val mirrorIds = if (localProduct.id.isNotBlank() && localProduct.isOnlineVisible) {
                    setOf(localProduct.id)
                } else {
                    emptySet()
                }
                pendingCatalogMetaIds.addAll(mirrorIds)
                updatePendingSyncCount()

                if (canSyncWithFirestore() && isNetworkConnected()) {
                    DataSyncManager.setStatus(SyncStatus.SYNCING)
                    val pushProdRes = firestoreManager.pushProductsBatch(
                        products = listOf(localProduct),
                        catalogMirrorIds = mirrorIds
                    )
                    if (pushProdRes.isSuccess) {
                        recentProductRecoveryWriteMs[localProduct.id] = System.currentTimeMillis()
                        database.productDao().insertProduct(localProduct.copy(needsSync = false))
                        markCatalogSynced(mirrorIds)
                    }
                    if (batchesToZero.isNotEmpty()) {
                        pushUpdatedBatchesToCloud(batchesToZero)
                    }
                    if (pushProdRes.isSuccess) {
                        DataSyncManager.recordSuccess("Synced recovered product ${localProduct.nameEn.ifBlank { localProduct.id }}")
                    }
                }
                updatePendingSyncCount()
                Result.success(localProduct)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "applyProductRecoveryFix failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Keeps a product at 0.0 stock and zeroes out its leftover positive batches in Room + Firestore
     * so it stops reappearing as a stock/batch mismatch.
     */
    suspend fun clearZeroStockStaleBatches(productId: String): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val cleanId = productId.trim()
            if (cleanId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Product ID is blank"))
            }
            wipeMutex.withLock {
                val nowMs = System.currentTimeMillis()
                val staleBatches = database.productBatchDao().getBatchesForProductSync(cleanId)
                    .filter { it.quantity > 0.0005 }
                    .map {
                        recentBatchRecoveryWriteMs[it.id] = nowMs
                        it.copy(quantity = 0.0, needsSync = true)
                    }
                if (staleBatches.isEmpty()) {
                    _dismissedProductRecovery.value =
                        com.example.ui.screens.StorePreferences.undismissProductRecovery(context, cleanId)
                    return@withLock Result.success(0)
                }

                database.withTransaction {
                    database.productBatchDao().insertBatches(staleBatches)
                }
                _dismissedProductRecovery.value =
                    com.example.ui.screens.StorePreferences.undismissProductRecovery(context, cleanId)
                updatePendingSyncCount()

                if (canSyncWithFirestore() && isNetworkConnected()) {
                    pushUpdatedBatchesToCloud(staleBatches)
                }
                updatePendingSyncCount()
                Result.success(staleBatches.size)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "clearZeroStockStaleBatches failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Repairs only safe missing product metadata (blank names, 0.0 costPrice, 0.0 sellingPrice, catalog fields)
     * WITHOUT modifying `currentStock` from leftover batches on sold-out products.
     */
    suspend fun repairSafeProductMetadata(
        productIds: Set<String>? = null
    ): Result<com.example.util.ProductRecoveryReport> = withContext(Dispatchers.IO) {
        try {
            wipeMutex.withLock {
                val products = database.productDao().getAllProductsSync()
                val batches = database.productBatchDao().getAllBatchesSync()
                val purchaseItems = database.purchaseItemDao().getAllPurchaseItemsSync()
                val saleItems = database.saleItemDao().getAllSaleItemsSync()
                val stockOuts = database.stockOutDao().getAllStockOutSync()
                val targetProducts = if (productIds == null) {
                    products
                } else {
                    products.filter { it.id in productIds }
                }

                val report = com.example.util.ProductRecoveryEngine.reconcileProducts(
                    products = targetProducts,
                    batches = batches,
                    purchaseItems = purchaseItems,
                    saleItems = saleItems,
                    stockOutEntries = stockOuts,
                    markNeedsSync = true,
                    includeStockFromBatches = false,
                    dismissedSignatures = _dismissedProductRecovery.value
                )

                if (report.repairedProducts.isEmpty()) {
                    return@withLock Result.success(report)
                }

                val nowMs = System.currentTimeMillis()
                report.repairedProducts.forEach { prod ->
                    if (prod.id.isNotBlank()) {
                        recentProductRecoveryWriteMs[prod.id] = nowMs
                    }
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
                        val syncedMs = System.currentTimeMillis()
                        report.repairedProducts.forEach { prod ->
                            if (prod.id.isNotBlank()) {
                                recentProductRecoveryWriteMs[prod.id] = syncedMs
                            }
                        }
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
            if (e is CancellationException) throw e
            Log.e(TAG, "repairSafeProductMetadata failed: ${e.message}", e)
            Result.failure(e)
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
                        markNeedsSync = true,
                        includeStockFromBatches = true,
                        dismissedSignatures = _dismissedProductRecovery.value
                    )

                    if (report.repairedProducts.isEmpty()) {
                        return@withLock Result.success(report)
                    }

                    val nowMs = System.currentTimeMillis()
                    report.repairedProducts.forEach { prod ->
                        if (prod.id.isNotBlank()) {
                            recentProductRecoveryWriteMs[prod.id] = nowMs
                        }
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
                            val syncedMs = System.currentTimeMillis()
                            report.repairedProducts.forEach { prod ->
                                if (prod.id.isNotBlank()) {
                                    recentProductRecoveryWriteMs[prod.id] = syncedMs
                                }
                            }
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
                if (e is CancellationException) throw e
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

    // -------------------------------------------------------------------------
    // Daily Cash Register (Galla), Drawer Movements, Reward Coupons & Loyalty
    // -------------------------------------------------------------------------

    private suspend fun mergeCashRegisterClosingsIntoRoom(
        remoteRows: List<CashRegisterClosing>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val dao = database.cashRegisterClosingDao()
        val remoteDeleted = linkedSetOf<String>().apply {
            addAll(softDeletedIds)
            remoteRows.filter { it.isDeleted }.forEach { add(it.id) }
        }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getClosingByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deleteClosingsByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedClosingIdsSync().toSet()
        val toInsert = mutableListOf<CashRegisterClosing>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in remoteDeleted || remote.id in localDeletedIds) continue
            val local = dao.getClosingByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertClosings(toInsert)
        dao.getLatestClosingSync()?.let { latest ->
            com.example.ui.screens.StorePreferences.setLastGallaRetainedFloat(
                context,
                latest.retainedFloatForNextDay.coerceAtLeast(0.0)
            )
        }
        updatePendingSyncCount()
    }

    private suspend fun mergeCashDrawerMovementsIntoRoom(
        remoteRows: List<CashDrawerMovement>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val dao = database.cashDrawerMovementDao()
        val remoteDeleted = linkedSetOf<String>().apply {
            addAll(softDeletedIds)
            remoteRows.filter { it.isDeleted }.forEach { add(it.id) }
        }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getMovementByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deleteMovementsByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedMovementIdsSync().toSet()
        val toInsert = mutableListOf<CashDrawerMovement>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in remoteDeleted || remote.id in localDeletedIds) continue
            val local = dao.getMovementByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertMovements(toInsert)
        updatePendingSyncCount()
    }

    private suspend fun mergeRewardCouponsIntoRoom(
        remoteRows: List<RewardCoupon>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val dao = database.rewardCouponDao()
        val remoteDeleted = linkedSetOf<String>().apply {
            addAll(softDeletedIds)
            remoteRows.filter { it.isDeleted }.forEach { add(it.id) }
        }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getCouponByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deleteCouponsByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedCouponIdsSync().toSet()
        val toInsert = mutableListOf<RewardCoupon>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in remoteDeleted || remote.id in localDeletedIds) continue
            val local = dao.getCouponByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertCoupons(toInsert)
        updatePendingSyncCount()
    }

    private suspend fun mergeLoyaltyTransactionsIntoRoom(
        remoteRows: List<LoyaltyTransaction>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val dao = database.loyaltyTransactionDao()
        val remoteDeleted = linkedSetOf<String>().apply {
            addAll(softDeletedIds)
            remoteRows.filter { it.isDeleted }.forEach { add(it.id) }
        }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getTransactionByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deleteTransactionsByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedLoyaltyTransactionIdsSync().toSet()
        val toInsert = mutableListOf<LoyaltyTransaction>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in remoteDeleted || remote.id in localDeletedIds) continue
            val local = dao.getTransactionByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertTransactions(toInsert)
        updatePendingSyncCount()
    }

    private suspend fun mergeStockTransfersIntoRoom(
        remoteRows: List<StockTransfer>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val dao = database.stockTransferDao()
        val remoteDeleted = linkedSetOf<String>().apply {
            addAll(softDeletedIds)
            remoteRows.filter { it.isDeleted }.forEach { add(it.id) }
        }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getTransferByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deleteTransfersByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedTransferIdsSync().toSet()
        val toInsert = mutableListOf<StockTransfer>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in remoteDeleted || remote.id in localDeletedIds) continue
            val local = dao.getTransferByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertTransfers(toInsert)
        updatePendingSyncCount()
    }

    private suspend fun mergeShop2PaymentsIntoRoom(
        remoteRows: List<Shop2Payment>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val dao = database.shop2PaymentDao()
        val remoteDeleted = linkedSetOf<String>().apply {
            addAll(softDeletedIds)
            remoteRows.filter { it.isDeleted }.forEach { add(it.id) }
        }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getPaymentByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deletePaymentsByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedPaymentIdsSync().toSet()
        val toInsert = mutableListOf<Shop2Payment>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in remoteDeleted || remote.id in localDeletedIds) continue
            val local = dao.getPaymentByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertPayments(toInsert)
        updatePendingSyncCount()
    }

    private suspend fun mergeShop2ShortagesIntoRoom(
        remoteRows: List<Shop2ShortageItem>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val dao = database.shop2ShortageDao()
        val remoteDeleted = linkedSetOf<String>().apply {
            addAll(softDeletedIds)
            remoteRows.filter { it.isDeleted }.forEach { add(it.id) }
        }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getShortageByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deleteShortagesByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedShortageIdsSync().toSet()
        val toInsert = mutableListOf<Shop2ShortageItem>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in remoteDeleted || remote.id in localDeletedIds) continue
            val local = dao.getShortageByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertShortages(toInsert)
        updatePendingSyncCount()
    }

    private suspend fun mergeShop2ChargesIntoRoom(
        remoteRows: List<Shop2Charge>,
        isFromCache: Boolean,
        softDeletedIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val dao = database.shop2ChargeDao()
        val remoteDeleted = linkedSetOf<String>().apply {
            addAll(softDeletedIds)
            remoteRows.filter { it.isDeleted }.forEach { add(it.id) }
        }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getChargeByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deleteChargesByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedChargeIdsSync().toSet()
        val toInsert = mutableListOf<Shop2Charge>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in remoteDeleted || remote.id in localDeletedIds) continue
            val local = dao.getChargeByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertCharges(toInsert)
        updatePendingSyncCount()
    }

    private suspend fun currentActiveShiftIdSync(): String {
        val closings = database.cashRegisterClosingDao().getAllClosingsSync()
        return com.example.util.GallaRegisterCalculator.resolveActiveShiftId(closings)
    }

    private suspend fun adjustLocalBalancesInTx(reserveDelta: Double, bankDelta: Double) {
        if (kotlin.math.abs(reserveDelta) <= 0.0001 && kotlin.math.abs(bankDelta) <= 0.0001) return
        val existing = database.cashBalancesDao().getMainBalancesSync() ?: CashBalancesEntity(id = "main")
        val next = existing.copy(
            id = "main",
            reserveBalance = com.example.util.BillDiscountCalculator.round2(existing.reserveBalance + reserveDelta),
            bankBalance = com.example.util.BillDiscountCalculator.round2(existing.bankBalance + bankDelta),
            updatedAt = System.currentTimeMillis()
        )
        database.cashBalancesDao().upsertMainBalances(next)
    }

    /**
     * Recomputes local Room `cash_balances/main` deterministically from `serverBalances`
     * (or the latest server snapshot cached in-memory) plus any remaining unsynced `cash_ledger`
     * `pendingBalanceDelta` entries. Must be called inside an active Room transaction.
     */
    private suspend fun reconcileLocalCashBalancesInTx(serverBalances: CashBalancesEntity? = null) {
        if (serverBalances != null) {
            lastServerCashBalances = serverBalances
        }
        val base = serverBalances ?: lastServerCashBalances ?: return
        val dao = database.cashBalancesDao()
        val local = dao.getMainBalancesSync()
        if (shouldDeferRemoteCashBalanceOverwrite(local, base.updatedAt)) {
            return
        }
        val (pendingReserve, pendingBank) = daoLetPendingCashLedgerDeltas()
        val merged = CashBalancesEntity(
            id = "main",
            reserveBalance = com.example.util.BillDiscountCalculator.round2(base.reserveBalance + pendingReserve),
            bankBalance = com.example.util.BillDiscountCalculator.round2(base.bankBalance + pendingBank),
            reserveOpeningSet = base.reserveOpeningSet || (local?.reserveOpeningSet == true),
            bankOpeningSet = base.bankOpeningSet || (local?.bankOpeningSet == true),
            updatedAt = maxOf(base.updatedAt, local?.updatedAt ?: 0L),
            updatedByName = base.updatedByName.ifBlank { local?.updatedByName.orEmpty() },
            needsSync = false
        )
        if (local != merged) {
            dao.upsertMainBalances(merged)
        }
    }

    /**
     * Inserts or updates [entries] inside an active Room transaction with strict idempotency:
     * duplicate deterministic IDs will never re-increment `cash_balances/main`.
     */
    private suspend fun persistCashLedgerEntriesInTx(entries: List<CashLedgerEntry>): List<CashLedgerEntry> {
        if (entries.isEmpty()) return emptyList()
        val changed = mutableListOf<CashLedgerEntry>()
        var reserveDeltaToApply = 0.0
        var bankDeltaToApply = 0.0

        for (entry in entries) {
            if (entry.id.isBlank()) continue
            val existing = database.cashLedgerDao().getEntryByIdIncludingDeleted(entry.id)
            if (existing == null) {
                database.cashLedgerDao().insertEntry(entry)
                changed.add(entry)
                if (!entry.isDeleted) {
                    when (entry.pocket.trim().uppercase()) {
                        "RESERVE" -> reserveDeltaToApply += entry.pendingBalanceDelta
                        "BANK" -> bankDeltaToApply += entry.pendingBalanceDelta
                    }
                }
            } else if (existing.isDeleted && !entry.isDeleted) {
                val newSigned = when (entry.pocket.trim().uppercase()) {
                    "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(
                        if (entry.direction.equals("OUT", true)) -entry.amount else entry.amount
                    )
                    else -> 0.0
                }
                val reactivated = entry.copy(
                    isDeleted = false,
                    deletedAt = 0L,
                    pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(
                        existing.pendingBalanceDelta + newSigned
                    ),
                    needsSync = true
                )
                database.cashLedgerDao().insertEntry(reactivated)
                changed.add(reactivated)
                when (entry.pocket.trim().uppercase()) {
                    "RESERVE" -> reserveDeltaToApply += newSigned
                    "BANK" -> bankDeltaToApply += newSigned
                }
            } else if (!existing.isDeleted && !entry.isDeleted) {
                val oldSigned = if (existing.direction.equals("OUT", true)) -existing.amount else existing.amount
                val newSigned = if (entry.direction.equals("OUT", true)) -entry.amount else entry.amount
                val samePocket = existing.pocket.equals(entry.pocket, true)
                if (samePocket && kotlin.math.abs(oldSigned - newSigned) < 0.005) {
                    if (com.example.util.CashPocketEngine.isSameLedgerContent(existing, entry)) {
                        // Already recorded identically: idempotent skip
                        continue
                    }
                    val metaUpdated = entry.copy(
                        pendingBalanceDelta = existing.pendingBalanceDelta,
                        needsSync = true
                    )
                    database.cashLedgerDao().insertEntry(metaUpdated)
                    changed.add(metaUpdated)
                    continue
                }
                val diff = if (samePocket) {
                    com.example.util.BillDiscountCalculator.round2(newSigned - oldSigned)
                } else {
                    newSigned
                }
                val updated = entry.copy(
                    pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(
                        existing.pendingBalanceDelta + diff
                    ),
                    needsSync = true
                )
                database.cashLedgerDao().insertEntry(updated)
                changed.add(updated)
                when (entry.pocket.trim().uppercase()) {
                    "RESERVE" -> reserveDeltaToApply += diff
                    "BANK" -> bankDeltaToApply += diff
                }
                if (!samePocket) {
                    when (existing.pocket.trim().uppercase()) {
                        "RESERVE" -> reserveDeltaToApply -= oldSigned
                        "BANK" -> bankDeltaToApply -= oldSigned
                    }
                }
            }
        }
        adjustLocalBalancesInTx(
            com.example.util.BillDiscountCalculator.round2(reserveDeltaToApply),
            com.example.util.BillDiscountCalculator.round2(bankDeltaToApply)
        )
        return changed
    }

    /**
     * Reconciles all active `cash_ledger` rows for [sourceRef] so edited closings or movements
     * cleanly reverse removed legs and upsert/update desired legs in the same Room transaction.
     */
    private suspend fun reconcileCashLedgerEntriesForSourceRefInTx(
        sourceRef: String,
        desiredEntries: List<CashLedgerEntry>,
        nowMs: Long
    ): List<CashLedgerEntry> {
        val cleanRef = sourceRef.trim()
        val desiredIds = desiredEntries.mapNotNull { it.id.takeIf { id -> id.isNotBlank() } }.toSet()
        val staleEntries = if (cleanRef.isNotBlank()) {
            database.cashLedgerDao().getEntriesBySourceRefSync(cleanRef).filter { it.id !in desiredIds }
        } else {
            emptyList()
        }
        val reversed = if (staleEntries.isNotEmpty()) {
            reverseCashLedgerEntriesInTx(staleEntries, nowMs)
        } else {
            emptyList()
        }
        val upserted = if (desiredEntries.isNotEmpty()) {
            persistCashLedgerEntriesInTx(desiredEntries)
        } else {
            emptyList()
        }
        return (reversed + upserted).associateBy { it.id }.values.toList()
    }

    private suspend fun reverseCashLedgerEntriesInTx(
        entriesToReverse: List<CashLedgerEntry>,
        nowMs: Long
    ): List<CashLedgerEntry> {
        if (entriesToReverse.isEmpty()) return emptyList()
        val reversed = mutableListOf<CashLedgerEntry>()
        var reserveDeltaToApply = 0.0
        var bankDeltaToApply = 0.0

        for (existing in entriesToReverse) {
            if (existing.isDeleted) continue
            val oldSigned = if (existing.direction.equals("OUT", true)) -existing.amount else existing.amount
            val delta = when (existing.pocket.trim().uppercase()) {
                "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                else -> 0.0
            }
            val tombstone = existing.copy(
                isDeleted = true,
                deletedAt = nowMs,
                updatedAt = nowMs,
                pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(existing.pendingBalanceDelta + delta),
                needsSync = true
            )
            database.cashLedgerDao().insertEntry(tombstone)
            reversed.add(tombstone)
            when (existing.pocket.trim().uppercase()) {
                "RESERVE" -> reserveDeltaToApply += delta
                "BANK" -> bankDeltaToApply += delta
            }
        }
        adjustLocalBalancesInTx(
            com.example.util.BillDiscountCalculator.round2(reserveDeltaToApply),
            com.example.util.BillDiscountCalculator.round2(bankDeltaToApply)
        )
        return reversed
    }

    private suspend fun markCashLedgerEntriesSyncedInTx(
        entries: List<CashLedgerEntry>,
        serverBalances: CashBalancesEntity? = null
    ) {
        if (entries.isEmpty()) {
            if (serverBalances != null) {
                reconcileLocalCashBalancesInTx(serverBalances)
            }
            return
        }
        val toPurge = mutableListOf<String>()
        val toClear = mutableListOf<CashLedgerEntry>()
        for (entry in entries) {
            val current = database.cashLedgerDao().getEntryByIdIncludingDeleted(entry.id) ?: continue
            if (current.isDeleted) {
                toPurge.add(current.id)
            } else {
                toClear.add(current.copy(needsSync = false, pendingBalanceDelta = 0.0))
            }
        }
        if (toClear.isNotEmpty()) database.cashLedgerDao().insertEntries(toClear)
        if (toPurge.isNotEmpty()) database.cashLedgerDao().deleteEntriesByIdsFromSync(toPurge)
        reconcileLocalCashBalancesInTx(serverBalances)
    }

    private suspend fun mergeCashLedgerIntoRoom(
        remoteRows: List<CashLedgerEntry>,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
        val dao = database.cashLedgerDao()
        val remoteDeleted = remoteRows.filter { it.isDeleted }.map { it.id }
        val purgeIds = mutableListOf<String>()
        for (delId in remoteDeleted) {
            val local = dao.getEntryByIdIncludingDeleted(delId) ?: continue
            if (local.isDeleted && local.needsSync && isFromCache) continue
            purgeIds.add(delId)
        }
        deleteInChunks(purgeIds) { dao.deleteEntriesByIdsFromSync(it) }

        val localDeletedIds = dao.getDeletedEntryIdsSync().toSet()
        val toInsert = mutableListOf<CashLedgerEntry>()
        for (remote in remoteRows) {
            if (remote.isDeleted || remote.id in localDeletedIds) continue
            val local = dao.getEntryByIdIncludingDeleted(remote.id)
            if (local != null && (local.needsSync || local.isDeleted)) continue
            val candidate = remote.copy(isDeleted = false, deletedAt = 0L, pendingBalanceDelta = 0.0, needsSync = false)
            if (local != candidate) toInsert.add(candidate)
        }
        if (toInsert.isNotEmpty()) dao.insertEntries(toInsert)
    }

    private suspend fun mergeCashBalancesIntoRoom(
        remote: CashBalancesEntity?,
        isFromCache: Boolean
    ) = withContext(Dispatchers.IO) {
        if (remote == null) return@withContext
        database.withTransaction {
            val dao = database.cashBalancesDao()
            if (!isFromCache) {
                lastServerCashBalances = remote
            }
            val local = dao.getMainBalancesSync()
            if (shouldDeferRemoteCashBalanceOverwrite(local, remote.updatedAt)) {
                return@withTransaction
            }
            val base = if (!isFromCache) remote else (lastServerCashBalances ?: remote)
            val (pendingReserve, pendingBank) = daoLetPendingCashLedgerDeltas()
            val merged = CashBalancesEntity(
                id = "main",
                reserveBalance = com.example.util.BillDiscountCalculator.round2(base.reserveBalance + pendingReserve),
                bankBalance = com.example.util.BillDiscountCalculator.round2(base.bankBalance + pendingBank),
                reserveOpeningSet = base.reserveOpeningSet || (local?.reserveOpeningSet == true),
                bankOpeningSet = base.bankOpeningSet || (local?.bankOpeningSet == true),
                updatedAt = maxOf(base.updatedAt, local?.updatedAt ?: 0L),
                updatedByName = base.updatedByName.ifBlank { local?.updatedByName.orEmpty() },
                needsSync = false
            )
            val hasPending = kotlin.math.abs(pendingReserve) > 0.0001 || kotlin.math.abs(pendingBank) > 0.0001
            if (local == null || !isFromCache || !hasPending) {
                if (local != merged) dao.upsertMainBalances(merged)
            }
        }
    }

    private suspend fun getUnblockedPendingCashLedgerEntries(): List<CashLedgerEntry> {
        val pending = database.cashLedgerDao().getEntriesNeedingSync() +
            database.cashLedgerDao().getDeletedEntriesNeedingSync()
        val isPhoneGuarded = !com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
            com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        return if (isPhoneGuarded) {
            pending.filter { !com.example.util.PhoneOldRecordGuard.isOldRecordBlocked(context, "cash_ledger", it.id) }
        } else {
            pending
        }
    }

    private suspend fun shouldDeferRemoteCashBalanceOverwrite(
        local: CashBalancesEntity?,
        remoteUpdatedAtMs: Long
    ): Boolean {
        if (getUnblockedPendingCashLedgerEntries().isNotEmpty()) {
            return true
        }
        val isTablet = com.example.util.DeviceRoleHelper.isTabletDevice(context)
        if (isTablet) {
            return com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context) ||
                local?.needsSync == true
        }
        // On phones, never permanently freeze Reserve/Bank balances behind old pre-migration flags
        // or guarded local rows when the server has an authoritative balance snapshot.
        val migrationPending = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)
        if (migrationPending && remoteUpdatedAtMs <= (local?.updatedAt ?: 0L)) {
            return true
        }
        val phoneGuardActive = com.example.util.PhoneOldRecordGuard.hasSnapshot(context)
        if (!phoneGuardActive && local?.needsSync == true) {
            return true
        }
        return false
    }

    private suspend fun daoLetPendingCashLedgerDeltas(): Pair<Double, Double> {
        val pending = getUnblockedPendingCashLedgerEntries()
        var reserve = 0.0
        var bank = 0.0
        for (row in pending) {
            when (row.pocket.trim().uppercase()) {
                "RESERVE" -> reserve += row.pendingBalanceDelta
                "BANK" -> bank += row.pendingBalanceDelta
            }
        }
        return com.example.util.BillDiscountCalculator.round2(reserve) to
            com.example.util.BillDiscountCalculator.round2(bank)
    }

    private fun buildSaleCashLedgerEntries(sale: Sale, shiftId: String): List<CashLedgerEntry> {
        if (sale.isHeld || sale.isDeleted) return emptyList()
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
        val summary = com.example.data.model.PaymentModeRegistry.summarizeSales(
            sales = listOf(sale),
            configuredModes = configuredModes,
            behaviorHistory = emptyMap(),
            saleRevenueResolver = { com.example.util.PnlCalculations.resolveSaleRevenue(it) }
        )
        var cashAmount = summary.cashLikeTotal
        var upiAmount = summary.upiLikeTotal
        if (sale.khataDeposit > 0.005) {
            val behavior = com.example.data.model.PaymentModeRegistry.resolveBehavior(
                sale.paymentMode,
                configuredModes
            )
            if (behavior == com.example.data.model.PaymentModeBehavior.UPI_LIKE) {
                upiAmount += sale.khataDeposit
            } else {
                cashAmount += sale.khataDeposit
            }
        }
        val billLabel = com.example.util.BengaliReceiptTranslator.formatBillNumber(sale.id)
        val out = mutableListOf<CashLedgerEntry>()
        if (cashAmount > 0.005) {
            val amt = com.example.util.BillDiscountCalculator.round2(cashAmount)
            out += CashLedgerEntry(
                id = com.example.util.CashLedgerIds.saleCash(sale.id),
                pocket = com.example.util.CashPocket.DRAWER.key,
                direction = com.example.util.LedgerDirection.IN.key,
                amount = amt,
                type = "SALE",
                note = "Cash sale $billLabel",
                shiftId = shiftId,
                createdAt = sale.datetime,
                createdByName = sale.staffName,
                sourceRef = sale.id,
                pendingBalanceDelta = 0.0,
                updatedAt = sale.datetime,
                needsSync = true
            )
        }
        if (upiAmount > 0.005) {
            val amt = com.example.util.BillDiscountCalculator.round2(upiAmount)
            out += CashLedgerEntry(
                id = com.example.util.CashLedgerIds.saleUpi(sale.id),
                pocket = com.example.util.CashPocket.BANK.key,
                direction = com.example.util.LedgerDirection.IN.key,
                amount = amt,
                type = "SALE",
                note = "UPI sale $billLabel",
                shiftId = shiftId,
                createdAt = sale.datetime,
                createdByName = sale.staffName,
                sourceRef = sale.id,
                pendingBalanceDelta = amt,
                updatedAt = sale.datetime,
                needsSync = true
            )
        }
        return out
    }

    private fun buildCustomerPaymentCashLedger(
        ledgerEntryId: String,
        amount: Double,
        paymentMode: String,
        customerName: String,
        shiftId: String,
        createdAtMs: Long
    ): List<CashLedgerEntry> {
        if (amount <= 0.005) return emptyList()
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
        val behavior = com.example.data.model.PaymentModeRegistry.resolveBehavior(paymentMode, configuredModes)
        val rounded = com.example.util.BillDiscountCalculator.round2(amount)
        return if (behavior == com.example.data.model.PaymentModeBehavior.UPI_LIKE) {
            listOf(
                CashLedgerEntry(
                    id = com.example.util.CashLedgerIds.khataUpi(ledgerEntryId),
                    pocket = com.example.util.CashPocket.BANK.key,
                    direction = com.example.util.LedgerDirection.IN.key,
                    amount = rounded,
                    type = "KHATA_PAYMENT",
                    note = "Khata collection from $customerName ($paymentMode)",
                    shiftId = shiftId,
                    createdAt = createdAtMs,
                    sourceRef = ledgerEntryId,
                    pendingBalanceDelta = rounded,
                    updatedAt = createdAtMs,
                    needsSync = true
                )
            )
        } else {
            listOf(
                CashLedgerEntry(
                    id = com.example.util.CashLedgerIds.khataCash(ledgerEntryId),
                    pocket = com.example.util.CashPocket.DRAWER.key,
                    direction = com.example.util.LedgerDirection.IN.key,
                    amount = rounded,
                    type = "KHATA_PAYMENT",
                    note = "Khata cash collection from $customerName",
                    shiftId = shiftId,
                    createdAt = createdAtMs,
                    sourceRef = ledgerEntryId,
                    pendingBalanceDelta = 0.0,
                    updatedAt = createdAtMs,
                    needsSync = true
                )
            )
        }
    }

    private fun buildExpenseCashLedger(
        expense: Expense,
        shiftId: String,
        createdAtMs: Long
    ): List<CashLedgerEntry> {
        if (expense.amount <= 0.005) return emptyList()
        val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
        val behavior = com.example.data.model.PaymentModeRegistry.resolveBehavior(expense.paymentMode, configuredModes)
        val rounded = com.example.util.BillDiscountCalculator.round2(expense.amount)
        val isBank = behavior == com.example.data.model.PaymentModeBehavior.UPI_LIKE ||
            expense.paymentMode.trim().uppercase().let { it == "BANK" || it == "UPI" || it == "BANK_TRANSFER" }
        return if (isBank) {
            listOf(
                CashLedgerEntry(
                    id = com.example.util.CashLedgerIds.expenseBank(expense.id),
                    pocket = com.example.util.CashPocket.BANK.key,
                    direction = com.example.util.LedgerDirection.OUT.key,
                    amount = rounded,
                    type = "EXPENSE",
                    note = "${expense.category}: ${expense.note}".trim(':', ' '),
                    shiftId = shiftId,
                    createdAt = createdAtMs,
                    sourceRef = expense.id,
                    pendingBalanceDelta = -rounded,
                    updatedAt = createdAtMs,
                    needsSync = true
                )
            )
        } else {
            listOf(
                CashLedgerEntry(
                    id = com.example.util.CashLedgerIds.expenseCash(expense.id),
                    pocket = com.example.util.CashPocket.DRAWER.key,
                    direction = com.example.util.LedgerDirection.OUT.key,
                    amount = rounded,
                    type = "EXPENSE",
                    note = "${expense.category}: ${expense.note}".trim(':', ' '),
                    shiftId = shiftId,
                    createdAt = createdAtMs,
                    sourceRef = expense.id,
                    pendingBalanceDelta = 0.0,
                    updatedAt = createdAtMs,
                    needsSync = true
                )
            )
        }
    }

    private suspend fun buildSupplierPaymentCashLedger(
        paymentKey: String,
        isPurchaseBill: Boolean,
        totalPaid: Double,
        paidVia: String,
        note: String,
        supplierName: String,
        shiftId: String,
        createdAtMs: Long,
        createdByName: String,
        sourceRef: String,
        cashSourcePlan: com.example.util.SupplierCashPaymentPlan?,
        includeOwnerAddedCash: Boolean
    ): List<CashLedgerEntry> {
        val safeTotal = com.example.util.BillDiscountCalculator.round2(totalPaid.coerceAtLeast(0.0))
        if (safeTotal <= 0.005) return emptyList()

        val splitCash = com.example.util.SupplierPaymentModeHelper.resolveSplitCashAmountOrNull(
            totalPaid = safeTotal,
            paidVia,
            note
        )
        val extractedMode = com.example.util.SupplierPaymentModeHelper.extractPaidViaFromLedgerNote(
            note = note,
            totalPaid = safeTotal,
            fallbackMode = paidVia
        )
        val canonicalMode = com.example.util.SupplierPaymentModeHelper.normalizeCanonicalMode(
            if (paidVia.isNotBlank()) paidVia else extractedMode
        )

        val (cashPart, upiPart) = when {
            splitCash != null -> {
                val c = com.example.util.BillDiscountCalculator.round2(splitCash.coerceIn(0.0, safeTotal))
                c to com.example.util.BillDiscountCalculator.round2((safeTotal - c).coerceAtLeast(0.0))
            }
            canonicalMode == com.example.util.SupplierPaymentModeHelper.MODE_UPI ||
                canonicalMode == com.example.util.SupplierPaymentModeHelper.MODE_BANK ||
                canonicalMode == com.example.util.SupplierPaymentModeHelper.MODE_BANK_TRANSFER ||
                canonicalMode == com.example.util.SupplierPaymentModeHelper.MODE_CHEQUE -> {
                0.0 to safeTotal
            }
            canonicalMode == com.example.util.SupplierPaymentModeHelper.MODE_CREDIT -> 0.0 to 0.0
            else -> safeTotal to 0.0
        }

        val out = mutableListOf<CashLedgerEntry>()
        if (upiPart > 0.005) {
            val id = if (isPurchaseBill) {
                com.example.util.CashLedgerIds.purchasePaymentLeg(paymentKey, "bank")
            } else {
                com.example.util.CashLedgerIds.supplierPaymentLeg(paymentKey, "bank")
            }
            out += CashLedgerEntry(
                id = id,
                pocket = com.example.util.CashPocket.BANK.key,
                direction = com.example.util.LedgerDirection.OUT.key,
                amount = upiPart,
                type = "SUPPLIER_PAYMENT",
                note = "Paid ${supplierName.ifBlank { "Supplier" }} via UPI/Bank",
                shiftId = shiftId,
                createdAt = createdAtMs,
                createdByName = createdByName,
                sourceRef = sourceRef,
                pendingBalanceDelta = -upiPart,
                updatedAt = createdAtMs,
                needsSync = true
            )
        }
        if (cashPart > 0.005) {
            val plan = cashSourcePlan ?: run {
                val bal = database.cashBalancesDao().getMainBalancesSync()
                val reserveAvail = bal?.reserveBalance?.coerceAtLeast(0.0) ?: 0.0
                com.example.util.CashPocketEngine.planSupplierCashPayment(
                    requestedCash = cashPart,
                    drawerAvailable = cashPart,
                    reserveAvailable = reserveAvail,
                    preferredSource = com.example.util.SupplierCashSource.DRAWER
                )
            }
            out += com.example.util.CashPocketEngine.buildSupplierCashLedgerEntries(
                paymentKey = paymentKey,
                isPurchaseBill = isPurchaseBill,
                plan = plan,
                supplierName = supplierName,
                shiftId = shiftId,
                createdAtMs = createdAtMs,
                createdByName = createdByName,
                sourceRef = sourceRef,
                includeOwnerAddedCash = includeOwnerAddedCash
            )
        }
        return out
    }

    private fun buildMovementCashLedgerEntries(
        movement: CashDrawerMovement,
        shiftId: String
    ): List<CashLedgerEntry> {
        val amt = com.example.util.BillDiscountCalculator.round2(movement.amount.coerceAtLeast(0.0))
        if (amt <= 0.005) return emptyList()
        val type = movement.type.trim().uppercase(java.util.Locale.ROOT)
        val pocket = com.example.util.CashPocket.fromKey(movement.pocket).key
        val target = com.example.util.CashPocket.fromKey(movement.targetPocket.ifBlank { pocket }).key
        val noteSuffix = movement.note.trim().let { if (it.isBlank()) "" else " — $it" }
        val byName = movement.staffName
        val ts = movement.datetime

        return when (type) {
            com.example.util.GallaRegisterCalculator.MOVEMENT_CASH_ADDED,
            com.example.util.GallaRegisterCalculator.MOVEMENT_FLOAT_IN -> listOf(
                CashLedgerEntry(
                    id = com.example.util.CashLedgerIds.movementLeg(movement.id, "in"),
                    pocket = if (target == com.example.util.CashPocket.RESERVE.key) "RESERVE" else "DRAWER",
                    direction = com.example.util.LedgerDirection.IN.key,
                    amount = amt,
                    type = type,
                    note = "Cash added$noteSuffix",
                    shiftId = shiftId,
                    createdAt = ts,
                    createdByName = byName,
                    sourceRef = movement.id,
                    pendingBalanceDelta = if (target == com.example.util.CashPocket.RESERVE.key) amt else 0.0,
                    updatedAt = ts,
                    needsSync = true
                )
            )
            com.example.util.GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL -> {
                val dest = if (target == com.example.util.CashPocket.RESERVE.key) "RESERVE" else "DRAWER"
                listOf(
                    CashLedgerEntry(
                        id = com.example.util.CashLedgerIds.movementLeg(movement.id, "bank_out"),
                        pocket = com.example.util.CashPocket.BANK.key,
                        direction = com.example.util.LedgerDirection.OUT.key,
                        amount = amt,
                        type = type,
                        note = "Bank withdrawal to $dest$noteSuffix",
                        shiftId = shiftId,
                        createdAt = ts,
                        createdByName = byName,
                        sourceRef = movement.id,
                        pendingBalanceDelta = -amt,
                        updatedAt = ts,
                        needsSync = true
                    ),
                    CashLedgerEntry(
                        id = com.example.util.CashLedgerIds.movementLeg(movement.id, "dest_in"),
                        pocket = dest,
                        direction = com.example.util.LedgerDirection.IN.key,
                        amount = amt,
                        type = type,
                        note = "Bank withdrawal$noteSuffix",
                        shiftId = shiftId,
                        createdAt = ts,
                        createdByName = byName,
                        sourceRef = movement.id,
                        pendingBalanceDelta = if (dest == com.example.util.CashPocket.RESERVE.key) amt else 0.0,
                        updatedAt = ts,
                        needsSync = true
                    )
                )
            }
            com.example.util.GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT -> {
                val src = if (pocket == com.example.util.CashPocket.RESERVE.key) "RESERVE" else "DRAWER"
                listOf(
                    CashLedgerEntry(
                        id = com.example.util.CashLedgerIds.movementLeg(movement.id, "src_out"),
                        pocket = src,
                        direction = com.example.util.LedgerDirection.OUT.key,
                        amount = amt,
                        type = type,
                        note = "Bank deposit from $src$noteSuffix",
                        shiftId = shiftId,
                        createdAt = ts,
                        createdByName = byName,
                        sourceRef = movement.id,
                        pendingBalanceDelta = if (src == com.example.util.CashPocket.RESERVE.key) -amt else 0.0,
                        updatedAt = ts,
                        needsSync = true
                    ),
                    CashLedgerEntry(
                        id = com.example.util.CashLedgerIds.movementLeg(movement.id, "bank_in"),
                        pocket = com.example.util.CashPocket.BANK.key,
                        direction = com.example.util.LedgerDirection.IN.key,
                        amount = amt,
                        type = type,
                        note = "Cash deposited from $src$noteSuffix",
                        shiftId = shiftId,
                        createdAt = ts,
                        createdByName = byName,
                        sourceRef = movement.id,
                        pendingBalanceDelta = amt,
                        updatedAt = ts,
                        needsSync = true
                    )
                )
            }
            com.example.util.GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN -> emptyList()
            else -> {
                val dir = if (com.example.util.GallaRegisterCalculator.isPositiveMovementType(type)) {
                    com.example.util.LedgerDirection.IN.key
                } else {
                    com.example.util.LedgerDirection.OUT.key
                }
                listOf(
                    CashLedgerEntry(
                        id = com.example.util.CashLedgerIds.movementLeg(movement.id, dir.lowercase()),
                        pocket = com.example.util.CashPocket.DRAWER.key,
                        direction = dir,
                        amount = amt,
                        type = type,
                        note = "${type.replace('_', ' ')}$noteSuffix",
                        shiftId = shiftId,
                        createdAt = ts,
                        createdByName = byName,
                        sourceRef = movement.id,
                        pendingBalanceDelta = 0.0,
                        updatedAt = ts,
                        needsSync = true
                    )
                )
            }
        }
    }

    suspend fun setPocketOpeningBalance(
        pocket: String,
        amount: Double,
        byName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val normPocket = com.example.util.CashPocket.fromKeyOrNull(pocket)
            ?.takeIf { it == com.example.util.CashPocket.RESERVE || it == com.example.util.CashPocket.BANK }
            ?: return@withContext Result.failure(IllegalArgumentException("Only Reserve or Bank support opening balance"))
        if (amount < 0.0) {
            return@withContext Result.failure(IllegalArgumentException("Opening balance cannot be negative"))
        }
        val safeAmount = com.example.util.BillDiscountCalculator.round2(amount)

        cashPocketMutex.withLock {
            val now = System.currentTimeMillis()
            val shiftId = currentActiveShiftIdSync()
            val entry = CashLedgerEntry(
                id = com.example.util.CashLedgerIds.openingBalance(normPocket),
                pocket = normPocket.key,
                direction = com.example.util.LedgerDirection.IN.key,
                amount = safeAmount,
                type = "OPENING_BALANCE",
                note = "Opening balance set for ${normPocket.key}",
                shiftId = shiftId,
                createdAt = now,
                createdByName = byName,
                sourceRef = "opening_${normPocket.key.lowercase()}",
                pendingBalanceDelta = safeAmount,
                updatedAt = now,
                needsSync = true
            )

            var alreadySetInTx = false
            var persisted: List<CashLedgerEntry> = emptyList()
            database.withTransaction {
                val base = database.cashBalancesDao().getMainBalancesSync() ?: CashBalancesEntity(id = "main")
                val flagSet = if (normPocket == com.example.util.CashPocket.RESERVE) {
                    base.reserveOpeningSet
                } else {
                    base.bankOpeningSet
                }
                val existingEntry = database.cashLedgerDao().getEntryByIdIncludingDeleted(entry.id)
                if (flagSet || (existingEntry != null && !existingEntry.isDeleted)) {
                    alreadySetInTx = true
                    return@withTransaction
                }
                val updatedBal = if (normPocket == com.example.util.CashPocket.RESERVE) {
                    base.copy(reserveOpeningSet = true, updatedAt = now, updatedByName = byName)
                } else {
                    base.copy(bankOpeningSet = true, updatedAt = now, updatedByName = byName)
                }
                database.cashBalancesDao().upsertMainBalances(updatedBal)
                persisted = persistCashLedgerEntriesInTx(listOf(entry))
            }
            if (alreadySetInTx) {
                return@withLock Result.failure(IllegalStateException("Opening balance is already set. Use Adjust balance instead."))
            }
            updatePendingSyncCount()

            if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val res = firestoreManager.commitCashLedgerAndBalanceBatch(
                    entries = persisted,
                    updatedByName = byName,
                    reserveOpeningSet = if (normPocket == com.example.util.CashPocket.RESERVE) true else null,
                    bankOpeningSet = if (normPocket == com.example.util.CashPocket.BANK) true else null
                )
                if (res.isSuccess) {
                    database.withTransaction {
                        markCashLedgerEntriesSyncedInTx(persisted, res.getOrNull())
                    }
                    updatePendingSyncCount()
                } else {
                    com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                }
            } else {
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            }
            Result.success(Unit)
        }
    }

    suspend fun adjustPocketBalance(
        pocket: String,
        signedDelta: Double,
        note: String,
        byName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val normPocket = com.example.util.CashPocket.fromKeyOrNull(pocket)
            ?.takeIf { it == com.example.util.CashPocket.RESERVE || it == com.example.util.CashPocket.BANK }
            ?: return@withContext Result.failure(IllegalArgumentException("Select Reserve or Bank pocket"))
        val cleanNote = note.trim()
        if (cleanNote.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("A note is required for balance adjustment"))
        }
        val roundedDelta = com.example.util.BillDiscountCalculator.round2(signedDelta)
        if (kotlin.math.abs(roundedDelta) < 0.01) {
            return@withContext Result.failure(IllegalArgumentException("Enter a non-zero adjustment amount"))
        }

        cashPocketMutex.withLock {
            val now = System.currentTimeMillis()
            val shiftId = currentActiveShiftIdSync()
            val dir = if (roundedDelta >= 0.0) com.example.util.LedgerDirection.IN.key else com.example.util.LedgerDirection.OUT.key
            val absAmt = com.example.util.BillDiscountCalculator.round2(kotlin.math.abs(roundedDelta))
            val entry = CashLedgerEntry(
                id = com.example.util.CashLedgerIds.adjustment(UUID.randomUUID().toString()),
                pocket = normPocket.key,
                direction = dir,
                amount = absAmt,
                type = "ADJUSTMENT",
                note = cleanNote,
                shiftId = shiftId,
                createdAt = now,
                createdByName = byName,
                sourceRef = "manual_adjustment",
                pendingBalanceDelta = roundedDelta,
                updatedAt = now,
                needsSync = true
            )

            var persisted: List<CashLedgerEntry> = emptyList()
            database.withTransaction {
                persisted = persistCashLedgerEntriesInTx(listOf(entry))
            }
            updatePendingSyncCount()

            if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                val res = firestoreManager.commitCashLedgerAndBalanceBatch(
                    entries = persisted,
                    updatedByName = byName
                )
                if (res.isSuccess) {
                    database.withTransaction {
                        markCashLedgerEntriesSyncedInTx(persisted, res.getOrNull())
                    }
                    updatePendingSyncCount()
                } else {
                    com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                }
            } else {
                com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
            }
            Result.success(Unit)
        }
    }

    /**
     * Owner-only helper: pushes any pending local `cash_ledger` mutations first (so offline edits aren't lost),
     * then reads authoritative server `cash_ledger` + `cash_balances/main` and computes a before/after preview.
     */
    suspend fun previewRecalculateCashBalances(): Result<com.example.util.RecalculatedPocketBalancesPreview> =
        withContext(Dispatchers.IO) {
            if (!canSyncWithFirestore() || !isNetworkConnected()) {
                return@withContext Result.failure(
                    IllegalStateException("Connect to the internet before recalculating cloud balances.")
                )
            }
            if (com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                return@withContext Result.failure(
                    IllegalStateException("Cloud sync is temporarily paused due to quota limits.")
                )
            }
            cashPocketMutex.withLock {
                val pendingEntries = (database.cashLedgerDao().getEntriesNeedingSync() +
                    database.cashLedgerDao().getDeletedEntriesNeedingSync())
                    .associateBy { it.id }
                    .values
                    .toList()
                if (pendingEntries.isNotEmpty()) {
                    val pushRes = firestoreManager.commitCashLedgerAndBalanceBatch(
                        entries = pendingEntries,
                        updatedByName = ""
                    )
                    if (pushRes.isFailure) {
                        return@withLock Result.failure(
                            pushRes.exceptionOrNull()
                                ?: IllegalStateException("Failed to sync pending cash entries before recalculation.")
                        )
                    }
                    database.withTransaction {
                        markCashLedgerEntriesSyncedInTx(pendingEntries, pushRes.getOrNull())
                    }
                    updatePendingSyncCount()
                }

                val entriesRes = firestoreManager.fetchAllCashLedgerEntriesServer()
                if (entriesRes.isFailure) {
                    return@withLock Result.failure(
                        entriesRes.exceptionOrNull() ?: IllegalStateException("Failed to fetch cloud cash ledger.")
                    )
                }
                val balRes = firestoreManager.fetchMainCashBalancesServer()
                if (balRes.isFailure) {
                    return@withLock Result.failure(
                        balRes.exceptionOrNull() ?: IllegalStateException("Failed to fetch cloud cash balances.")
                    )
                }

                val remoteEntries = entriesRes.getOrThrow()
                val remoteBal = balRes.getOrNull()
                val localBal = database.cashBalancesDao().getMainBalancesSync()
                val beforeReserve = remoteBal?.reserveBalance ?: localBal?.reserveBalance ?: 0.0
                val beforeBank = remoteBal?.bankBalance ?: localBal?.bankBalance ?: 0.0
                val reserveOpen = (remoteBal?.reserveOpeningSet == true) || (localBal?.reserveOpeningSet == true)
                val bankOpen = (remoteBal?.bankOpeningSet == true) || (localBal?.bankOpeningSet == true)

                val preview = com.example.util.CashPocketEngine.recalculateFromAllLedgerEntries(
                    beforeReserve = beforeReserve,
                    beforeBank = beforeBank,
                    allEntries = remoteEntries,
                    currentReserveOpeningSet = reserveOpen,
                    currentBankOpeningSet = bankOpen
                )
                Result.success(preview)
            }
        }

    /**
     * Owner-only helper: commits the recalculated `reserveBalance` and `bankBalance` to
     * Firestore `cash_balances/main` inside a transaction and updates local Room immediately.
     */
    suspend fun applyRecalculateCashBalances(
        preview: com.example.util.RecalculatedPocketBalancesPreview,
        byName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!canSyncWithFirestore() || !isNetworkConnected()) {
            return@withContext Result.failure(
                IllegalStateException("Connect to the internet before saving recalculated balances.")
            )
        }
        cashPocketMutex.withLock {
            val res = firestoreManager.overwriteMainCashBalancesFromRecalculation(
                reserveBalance = preview.afterReserve,
                bankBalance = preview.afterBank,
                reserveOpeningSet = preview.reserveOpeningSet,
                bankOpeningSet = preview.bankOpeningSet,
                updatedByName = byName
            )
            if (res.isFailure) {
                return@withLock Result.failure(
                    res.exceptionOrNull() ?: IllegalStateException("Failed to save recalculated balances.")
                )
            }
            val saved = res.getOrThrow()
            database.withTransaction {
                reconcileLocalCashBalancesInTx(saved)
            }
            updatePendingSyncCount()
            Result.success(Unit)
        }
    }

    suspend fun loadPocketLedgerHistory(pocket: String): List<CashLedgerEntry> = withContext(Dispatchers.IO) {
        val cleanPocket = com.example.util.CashPocket.fromKey(pocket).key
        if (cleanPocket == com.example.util.CashPocket.DRAWER.key) {
            val activeShiftId = currentActiveShiftIdSync()
            return@withContext database.cashLedgerDao().getDrawerEntriesForShiftSync(activeShiftId)
        }
        if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            firestoreManager.fetchCashLedgerForPocket(cleanPocket, 100L)
                .onSuccess { remote -> mergeCashLedgerIntoRoom(remote, isFromCache = false) }
        }
        database.cashLedgerDao().getEntriesForPocket(cleanPocket).first()
    }

    private suspend fun ensureRemoteClosingLedgerCachedInRoom(closingId: String) {
        if (closingId.isBlank()) return
        if (database.cashLedgerDao().getEntriesBySourceRefSync(closingId).isNotEmpty()) return
        if (!canSyncWithFirestore() || !isNetworkConnected() || com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) return
        firestoreManager.fetchCashLedgerBySourceRef(closingId)
            .onSuccess { remote ->
                if (remote.isNotEmpty()) {
                    mergeCashLedgerIntoRoom(remote, isFromCache = false)
                }
            }
    }

    suspend fun saveCashRegisterClosing(closing: CashRegisterClosing): Result<Unit> =
        saveCashRegisterClosingWithTransfer(closing)

    suspend fun saveCashRegisterClosingWithTransfer(closing: CashRegisterClosing): Result<Unit> =
        withContext(Dispatchers.IO) {
            cashPocketMutex.withLock {
                val now = System.currentTimeMillis()
                val closingId = closing.id.ifBlank { UUID.randomUUID().toString() }
                val existing = database.cashRegisterClosingDao().getClosingByIdIncludingDeleted(closingId)
                if (existing != null) {
                    ensureRemoteClosingLedgerCachedInRoom(closingId)
                }

                val stableOpenedAt = existing?.openedAt?.takeIf { it > 0L } ?: closing.openedAt
                val stableClosedAt = existing?.closedAt?.takeIf { it > 0L } ?: closing.closedAt
                val activeShiftId = closing.shiftId
                    .ifBlank { existing?.shiftId.orEmpty() }
                    .ifBlank {
                        if (existing != null) {
                            val priorClosing = database.cashRegisterClosingDao()
                                .getAllClosingsSync()
                                .filter { !it.isDeleted && it.id != closingId && it.closedAt < stableClosedAt }
                                .maxByOrNull { it.closedAt }
                            priorClosing?.let { "shift_${it.closedAt}_${it.id}" } ?: "shift_legacy_$closingId"
                        } else {
                            currentActiveShiftIdSync()
                        }
                    }

                val prepared = com.example.util.CashPocketEngine.prepareClosingSubmission(
                    closing = closing.copy(
                        id = closingId,
                        openedAt = stableOpenedAt,
                        closedAt = stableClosedAt
                    ),
                    activeShiftId = activeShiftId,
                    nowMs = now
                )
                val validation = prepared.validation
                if (!validation.canClose) {
                    val parsedReason = com.example.util.VarianceReason.fromKeyOrNull(closing.varianceReason)
                    val msg = when {
                        !validation.isBalanced -> "Keep + Reserve + Owner must equal Counted cash"
                        validation.variance < -0.50 && parsedReason?.isExplainedAsCashIn == true ->
                            "Owner added cash / Bank withdrawal cannot be used for a cash shortage"
                        else -> "Please select a reason for cash difference"
                    }
                    return@withLock Result.failure(IllegalArgumentException(msg))
                }

                val row = prepared.closing
                if (existing != null && !existing.isDeleted) {
                    val unchanged = kotlin.math.abs(existing.countedCash - row.countedCash) < 0.005 &&
                        kotlin.math.abs(existing.expectedCash - row.expectedCash) < 0.005 &&
                        kotlin.math.abs(existing.variance - row.variance) < 0.005 &&
                        kotlin.math.abs(existing.explainedDifferenceAmount - row.explainedDifferenceAmount) < 0.005 &&
                        kotlin.math.abs(existing.retainedFloatForNextDay - row.retainedFloatForNextDay) < 0.005 &&
                        kotlin.math.abs(existing.movedToReserveAmount - row.movedToReserveAmount) < 0.005 &&
                        kotlin.math.abs(existing.handedOverAmount - row.handedOverAmount) < 0.005 &&
                        existing.varianceReason.trim() == row.varianceReason.trim() &&
                        existing.notes.trim() == row.notes.trim() &&
                        existing.shiftDate.trim() == row.shiftDate.trim()
                    if (unchanged) {
                        return@withLock Result.success(Unit)
                    }
                }

                val ledgerEntries = prepared.desiredLedgerEntries
                var persistedEntries: List<CashLedgerEntry> = emptyList()
                database.withTransaction {
                    database.cashRegisterClosingDao().insertClosing(row)
                    persistedEntries = reconcileCashLedgerEntriesForSourceRefInTx(
                        sourceRef = closingId,
                        desiredEntries = ledgerEntries,
                        nowMs = now
                    )
                }
                updatePendingSyncCount()

                if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    scope.launch {
                        val pushRes = firestoreManager.commitCashLedgerAndBalanceBatch(
                            entries = persistedEntries,
                            updatedByName = row.closedByStaffName,
                            closing = row
                        )
                        if (pushRes.isSuccess) {
                            database.withTransaction {
                                database.cashRegisterClosingDao().insertClosing(row.copy(needsSync = false))
                                markCashLedgerEntriesSyncedInTx(persistedEntries, pushRes.getOrNull())
                            }
                            updatePendingSyncCount()
                        } else {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                    }
                } else {
                    com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                }
                Result.success(Unit)
            }
        }

    suspend fun getLatestRetainedFloatSync(): Double =
        withContext(Dispatchers.IO) {
            database.cashRegisterClosingDao()
                .getLatestClosingSync()
                ?.retainedFloatForNextDay
                ?.coerceAtLeast(0.0)
                ?: 0.0
        }

    suspend fun deleteCashRegisterClosing(closingId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cleanId = closingId.trim()
            if (cleanId.isBlank()) return@withContext Result.success(Unit)
            cashPocketMutex.withLock {
                val now = System.currentTimeMillis()
                ensureRemoteClosingLedgerCachedInRoom(cleanId)
                val linkedEntries = database.cashLedgerDao().getEntriesBySourceRefSync(cleanId)
                var persistedReversals: List<CashLedgerEntry> = emptyList()
                database.withTransaction {
                    database.cashRegisterClosingDao().softDeleteClosing(cleanId, now)
                    if (linkedEntries.isNotEmpty()) {
                        persistedReversals = reverseCashLedgerEntriesInTx(linkedEntries, now)
                    }
                }
                updatePendingSyncCount()
                if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    scope.launch {
                        var serverBalances: CashBalancesEntity? = null
                        val delRes = if (persistedReversals.isEmpty()) {
                            firestoreManager.softDeleteFirestoreDoc("cash_register_closings", cleanId, now)
                        } else {
                            val closingRow = database.cashRegisterClosingDao().getClosingByIdIncludingDeleted(cleanId)
                            if (closingRow != null) {
                                val batchRes = firestoreManager.commitCashLedgerAndBalanceBatch(
                                    entries = persistedReversals,
                                    updatedByName = "",
                                    closing = closingRow
                                )
                                serverBalances = batchRes.getOrNull()
                                batchRes.map { Unit }
                            } else {
                                val batchRes = firestoreManager.commitCashLedgerAndBalanceBatch(
                                    entries = persistedReversals,
                                    updatedByName = ""
                                )
                                serverBalances = batchRes.getOrNull()
                                val docRes = firestoreManager.softDeleteFirestoreDoc("cash_register_closings", cleanId, now)
                                if (batchRes.isFailure) batchRes.map { Unit } else docRes
                            }
                        }
                        if (delRes.isSuccess) {
                            database.withTransaction {
                                database.cashRegisterClosingDao().deleteClosingFromSync(cleanId)
                                markCashLedgerEntriesSyncedInTx(persistedReversals, serverBalances)
                            }
                            updatePendingSyncCount()
                        } else {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                    }
                } else {
                    com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                }
                Result.success(Unit)
            }
        }

    suspend fun addCashDrawerMovement(movement: CashDrawerMovement): Result<Unit> =
        withContext(Dispatchers.IO) {
            cashPocketMutex.withLock {
                val now = System.currentTimeMillis()
                val mvId = movement.id.ifBlank { UUID.randomUUID().toString() }
                val existingMv = database.cashDrawerMovementDao().getMovementById(mvId)
                val normType = movement.type.trim().uppercase(java.util.Locale.ROOT)
                val isCustomerCredit = com.example.util.GallaRegisterCalculator.isCustomerCreditMovementType(normType)

                if (isCustomerCredit) {
                    return@withLock saveManualCustomerCreditFromGallaLocked(
                        movement = movement,
                        mvId = mvId,
                        normType = normType,
                        existingMv = existingMv,
                        now = now
                    )
                }

                val cleanCustomerId = movement.customerId.trim()
                var resolvedCustomerName = movement.customerName.trim()
                var oldLedgerToDelete: LedgerEntry? = null
                var oldCustAfterRemoval: Customer? = null

                val oldLedgerId = existingMv?.linkedLedgerId?.trim().orEmpty()
                val switchingAwayFromOldLedger = oldLedgerId.isNotBlank()

                val shiftId = movement.shiftId.ifBlank { existingMv?.shiftId.orEmpty() }.ifBlank { currentActiveShiftIdSync() }
                val normPocket = com.example.util.CashPocket.fromKey(movement.pocket).key
                val normTargetPocket = movement.targetPocket.trim().uppercase(java.util.Locale.ROOT).let {
                    when (normType) {
                        com.example.util.GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT -> com.example.util.CashPocket.BANK.key
                        com.example.util.GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL,
                        com.example.util.GallaRegisterCalculator.MOVEMENT_CASH_ADDED,
                        com.example.util.GallaRegisterCalculator.MOVEMENT_FLOAT_IN ->
                            if (it == com.example.util.CashPocket.RESERVE.key) "RESERVE" else "DRAWER"
                        else -> it
                    }
                }

                val rowBase = movement.copy(
                    id = mvId,
                    type = normType,
                    pocket = normPocket,
                    targetPocket = normTargetPocket,
                    shiftId = shiftId,
                    sourceRef = movement.sourceRef.ifBlank { mvId },
                    customerId = cleanCustomerId,
                    customerName = resolvedCustomerName,
                    linkedLedgerId = "",
                    deviceId = movement.deviceId.ifBlank { com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context) },
                    deviceName = movement.deviceName.ifBlank { com.example.ui.screens.StorePreferences.getDeviceDisplayName() },
                    updatedAt = now,
                    isDeleted = false,
                    deletedAt = 0L,
                    needsSync = true
                )

                var finalRow = rowBase
                val mvCashLedgerEntries = buildMovementCashLedgerEntries(rowBase, shiftId)
                var persistedMvLedger: List<CashLedgerEntry> = emptyList()

                database.withTransaction {
                    if (switchingAwayFromOldLedger) {
                        val oldEntry = database.ledgerDao().getLedgerEntryById(oldLedgerId)
                        if (oldEntry != null) {
                            oldLedgerToDelete = oldEntry
                            database.ledgerDao().softDeleteLedgerEntry(oldLedgerId, now)
                            if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(oldEntry)) {
                                val oldCustomer = database.customerDao().getCustomerById(oldEntry.partyId)
                                if (oldCustomer != null) {
                                    val remaining = database.ledgerDao().getEntriesForPartySync(oldCustomer.id)
                                    val recomputedBal = com.example.util.LedgerCalculator.calculateCustomerBalance(
                                        oldCustomer.id,
                                        remaining
                                    )
                                    oldCustAfterRemoval = oldCustomer.copy(balance = recomputedBal, needsSync = true)
                                    database.customerDao().insertCustomer(oldCustAfterRemoval!!)
                                }
                            }
                        }
                    }

                    if (cleanCustomerId.isNotBlank()) {
                        val cust = database.customerDao().getCustomerById(cleanCustomerId)
                        if (cust != null) {
                            resolvedCustomerName = cust.name
                            finalRow = finalRow.copy(customerName = cust.name)
                        }
                    }

                    database.cashDrawerMovementDao().insertMovement(finalRow)
                    persistedMvLedger = reconcileCashLedgerEntriesForSourceRefInTx(
                        sourceRef = mvId,
                        desiredEntries = mvCashLedgerEntries,
                        nowMs = now
                    )
                }

                updatePendingSyncCount()
                if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    scope.launch {
                        oldLedgerToDelete?.let { oldEntry ->
                            val delRes = firestoreManager.deleteLedgerEntryAtomically(oldEntry, oldCustAfterRemoval, null)
                            if (delRes.isSuccess) {
                                database.withTransaction {
                                    database.ledgerDao().deleteLedgerEntryFromSync(oldEntry.id)
                                    oldCustAfterRemoval?.let { oc ->
                                        database.customerDao().insertCustomer(oc.copy(needsSync = false))
                                    }
                                }
                            }
                        }
                        val batchRes = firestoreManager.commitCashLedgerAndBalanceBatch(
                            entries = persistedMvLedger,
                            updatedByName = finalRow.staffName,
                            movement = finalRow
                        )
                        if (batchRes.isSuccess) {
                            database.withTransaction {
                                database.cashDrawerMovementDao().insertMovement(finalRow.copy(needsSync = false))
                                markCashLedgerEntriesSyncedInTx(persistedMvLedger, batchRes.getOrNull())
                            }
                        } else {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                        updatePendingSyncCount()
                    }
                } else {
                    com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                }
                Result.success(Unit)
            }
        }

    /**
     * All-or-nothing manual customer credit flow (called under [cashPocketMutex]):
     * Uses identical ID & timestamp across Customer Khata `LedgerEntry` and Galla `CashDrawerMovement`.
     * When Firestore is initialized, executes ONE Firestore transaction first; if it fails or is offline,
     * nothing is written locally to Room so Khata and Galla either both succeed or both fail.
     */
    private suspend fun saveManualCustomerCreditFromGallaLocked(
        movement: CashDrawerMovement,
        mvId: String,
        normType: String,
        existingMv: CashDrawerMovement?,
        now: Long
    ): Result<Unit> {
        val cleanCustomerId = movement.customerId.trim()
        if (cleanCustomerId.isBlank()) {
            return Result.failure(IllegalArgumentException("Please select a customer for Credit Given"))
        }
        val safeAmount = com.example.util.BillDiscountCalculator.round2(movement.amount)
        if (safeAmount <= 0.005) {
            return Result.failure(IllegalArgumentException("Please enter a valid amount greater than 0"))
        }
        val targetCust = database.customerDao().getCustomerById(cleanCustomerId)
            ?: return Result.failure(IllegalStateException("Selected customer not found"))

        val oldLedgerId = existingMv?.linkedLedgerId?.trim().orEmpty()
        val oldCustomerId = existingMv?.customerId?.trim().orEmpty()
        val targetLedgerId = if (oldLedgerId.isNotBlank() && oldCustomerId == targetCust.id) {
            oldLedgerId
        } else {
            mvId
        }
        val sharedTimestamp = if (movement.datetime > 0L) movement.datetime else now
        val isGoodsCredit = com.example.util.GallaRegisterCalculator.isGoodsCreditMovementType(normType)
        val cleanNote = movement.note.trim()
        val ledgerNote = cleanNote.ifBlank {
            if (isGoodsCredit) "Credit Given (Daily Galla)" else "Cash Udhar Given (Daily Galla)"
        }
        val shiftId = movement.shiftId.ifBlank { existingMv?.shiftId.orEmpty() }.ifBlank { currentActiveShiftIdSync() }

        val existingLedgerForSource = database.ledgerDao().getLedgerEntryById(targetLedgerId)
        val resolvedCashSource = when {
            existingLedgerForSource != null &&
                existingLedgerForSource.cashSource.isBlank() &&
                existingMv != null &&
                existingMv.type.equals(normType, ignoreCase = true) -> ""
            isGoodsCredit -> com.example.util.CustomerCreditCashSource.NONE.key
            else -> com.example.util.CustomerCreditCashSource.DRAWER.key
        }
        val ledgerEntry = LedgerEntry(
            id = targetLedgerId,
            partyType = "CUSTOMER",
            partyId = targetCust.id,
            partyName = targetCust.name,
            type = "CREDIT_GIVEN",
            amount = safeAmount,
            datetime = sharedTimestamp,
            note = ledgerNote,
            referenceId = targetLedgerId,
            dueDate = "",
            isDeleted = false,
            deletedAt = 0L,
            needsSync = true,
            cashSource = resolvedCashSource
        )

        val finalMovement = movement.copy(
            id = mvId,
            datetime = sharedTimestamp,
            type = normType,
            amount = safeAmount,
            note = cleanNote,
            customerId = targetCust.id,
            customerName = targetCust.name,
            linkedLedgerId = targetLedgerId,
            pocket = com.example.util.CashPocket.DRAWER.key,
            targetPocket = "",
            shiftId = shiftId,
            sourceRef = mvId,
            deviceId = movement.deviceId.ifBlank { com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context) },
            deviceName = movement.deviceName.ifBlank { com.example.ui.screens.StorePreferences.getDeviceDisplayName() },
            updatedAt = now,
            isDeleted = false,
            deletedAt = 0L,
            needsSync = true
        )

        val desiredCashLedger = buildMovementCashLedgerEntries(finalMovement, shiftId)
        val desiredCashIds = desiredCashLedger.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
        val staleCashReversals = database.cashLedgerDao().getEntriesBySourceRefSync(mvId)
            .filter { !it.isDeleted && it.id !in desiredCashIds }
            .map { existing ->
                val oldSigned = if (existing.direction.equals("OUT", true)) -existing.amount else existing.amount
                val delta = when (existing.pocket.trim().uppercase()) {
                    "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                    else -> 0.0
                }
                existing.copy(
                    isDeleted = true,
                    deletedAt = now,
                    updatedAt = now,
                    pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(existing.pendingBalanceDelta + delta),
                    needsSync = true
                )
            }
        val cloudCashEntries = desiredCashLedger + staleCashReversals

        if (firestoreManager.isInitialized) {
            if (!canSyncWithFirestore() ||
                !isNetworkConnected() ||
                com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
            ) {
                return Result.failure(
                    IllegalStateException("Internet and cloud sync are required so Customer Khata and Daily Galla save together.")
                )
            }

            val mirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForEntry(
                entry = ledgerEntry,
                linkedSale = null,
                saleItems = emptyList(),
                configuredPaymentModes = com.example.data.store.StoreInfoManager.currentPaymentModes
            )
            val oldLedgerToClean = oldLedgerId.takeIf { it.isNotBlank() && it != targetLedgerId }.orEmpty()
            val oldCustToClean = oldCustomerId.takeIf { it.isNotBlank() && it != targetCust.id }.orEmpty()

            val txRes = firestoreManager.commitManualCustomerCreditFromGallaAtomically(
                targetCustomer = targetCust,
                ledgerEntry = ledgerEntry,
                movement = finalMovement,
                mirrorDetails = mirrorDetails,
                cashLedgerEntries = cloudCashEntries,
                updatedByName = finalMovement.staffName,
                oldLedgerEntryId = oldLedgerToClean,
                oldCustomerId = oldCustToClean
            )
            if (txRes.isFailure) {
                return Result.failure(
                    txRes.exceptionOrNull() ?: IllegalStateException("Failed to commit Khata & Galla credit transaction")
                )
            }

            val commitResult = txRes.getOrThrow()
            lastCreatedLedgerEntryIdByCustomer[targetCust.id] = ledgerEntry.id
            database.withTransaction {
                if (oldLedgerToClean.isNotBlank()) {
                    database.ledgerDao().deleteLedgerEntryFromSync(oldLedgerToClean)
                }
                if (oldCustToClean.isNotBlank()) {
                    val oldCust = database.customerDao().getCustomerById(oldCustToClean)
                    if (oldCust != null) {
                        val nextOldBal = commitResult.oldCustomerBalance ?: run {
                            val rem = database.ledgerDao().getEntriesForPartySync(oldCust.id)
                            com.example.util.LedgerCalculator.calculateCustomerBalance(oldCust.id, rem)
                        }
                        database.customerDao().insertCustomer(oldCust.copy(balance = nextOldBal, needsSync = false))
                    }
                }
                database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                database.customerDao().insertCustomer(
                    targetCust.copy(
                        balance = com.example.utils.LedgerCalculator.roundMoney(commitResult.customerBalance),
                        needsSync = false
                    )
                )
                database.cashDrawerMovementDao().insertMovement(finalMovement.copy(needsSync = false))
                val persistedCash = reconcileCashLedgerEntriesForSourceRefInTx(mvId, desiredCashLedger, now)
                markCashLedgerEntriesSyncedInTx(persistedCash, commitResult.cashBalances)
            }
            updatePendingSyncCount()
            return Result.success(Unit)
        }

        // Local-only fallback (e.g. unit/Robolectric tests where Firebase isn't configured): single Room transaction
        lastCreatedLedgerEntryIdByCustomer[targetCust.id] = ledgerEntry.id
        database.withTransaction {
            if (oldLedgerId.isNotBlank() && oldLedgerId != targetLedgerId) {
                database.ledgerDao().softDeleteLedgerEntry(oldLedgerId, now)
            }
            if (oldCustomerId.isNotBlank() && oldCustomerId != targetCust.id) {
                val oldCust = database.customerDao().getCustomerById(oldCustomerId)
                if (oldCust != null) {
                    val rem = database.ledgerDao().getEntriesForPartySync(oldCust.id)
                    val newOldBal = com.example.util.LedgerCalculator.calculateCustomerBalance(oldCust.id, rem)
                    database.customerDao().insertCustomer(oldCust.copy(balance = newOldBal, needsSync = false))
                }
            }
            database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
            val partyEntries = database.ledgerDao().getEntriesForPartySync(targetCust.id)
            val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(targetCust.id, partyEntries)
            database.customerDao().insertCustomer(targetCust.copy(balance = newBal, needsSync = false))
            database.cashDrawerMovementDao().insertMovement(finalMovement.copy(needsSync = false))
            reconcileCashLedgerEntriesForSourceRefInTx(mvId, desiredCashLedger, now)
        }
        updatePendingSyncCount()
        return Result.success(Unit)
    }

    private suspend fun findLinkedCustomerCreditMovement(entry: LedgerEntry): CashDrawerMovement? {
        val refTrim = entry.referenceId.trim()
        val candidate = database.cashDrawerMovementDao().getMovementById(entry.id)
            ?: refTrim.takeIf { it.startsWith("GALLA_MV_") }?.let {
                database.cashDrawerMovementDao().getMovementById(it.removePrefix("GALLA_MV_"))
            }
            ?: refTrim.takeIf { it.isNotBlank() }?.let {
                database.cashDrawerMovementDao().getMovementById(it)
            }
            ?: database.cashDrawerMovementDao().getAllMovementsSync().firstOrNull { mv ->
                !mv.isDeleted && mv.linkedLedgerId == entry.id
            }
        return candidate?.takeIf {
            com.example.util.GallaRegisterCalculator.isCustomerCreditMovementType(it.type) &&
                (it.id == entry.id || it.linkedLedgerId == entry.id)
        }
    }

    /**
     * Atomically creates or edits a Customer Khata CREDIT_GIVEN entry with an explicit
     * [com.example.util.CustomerCreditCashSource]:
     * - DRAWER: reduces drawer cash & appears in Daily Galla Cash Out as UDHAR_GIVEN.
     * - RESERVE: reduces ONLY Reserve cash (NO drawer movement created).
     * - NONE: increases customer due only (NO drawer movement, NO cash ledger entry).
     * Switching pockets or editing amount reverses the exact old pocket with zero double counting.
     */
    private suspend fun saveCustomerCreditWithCashSourceLocked(
        entry: LedgerEntry,
        now: Long,
        staffId: String = "",
        staffName: String = ""
    ): Result<Unit> {
        val src = com.example.util.CustomerCreditCashSource.fromKeyOrNull(entry.cashSource)
            ?: return Result.failure(IllegalArgumentException("Invalid cash source for customer credit"))
        val cleanCustomerId = entry.partyId.trim()
        if (cleanCustomerId.isBlank()) {
            return Result.failure(IllegalArgumentException("Please select a customer"))
        }
        val safeAmount = com.example.util.BillDiscountCalculator.round2(entry.amount)
        if (safeAmount <= 0.005) {
            return Result.failure(IllegalArgumentException("Please enter a valid amount greater than 0"))
        }
        val targetCust = database.customerDao().getCustomerById(cleanCustomerId)
            ?: return Result.failure(IllegalStateException("Selected customer not found"))

        val cleanLedgerId = entry.id.ifBlank { UUID.randomUUID().toString() }
        val existingLedger = database.ledgerDao().getLedgerEntryById(cleanLedgerId)
        val existingMv = findLinkedCustomerCreditMovement(existingLedger ?: entry)
        val mvId = existingMv?.id?.ifBlank { cleanLedgerId } ?: cleanLedgerId
        val oldCustomerId = existingLedger?.partyId?.trim().orEmpty()
            .ifBlank { existingMv?.customerId?.trim().orEmpty() }
        val sharedTimestamp = if (entry.datetime > 0L) entry.datetime else (existingLedger?.datetime ?: now)
        val shiftId = existingMv?.shiftId?.takeIf { it.isNotBlank() } ?: currentActiveShiftIdSync()
        val cleanNote = entry.note.trim()
        val ledgerNote = cleanNote.ifBlank {
            when (src) {
                com.example.util.CustomerCreditCashSource.DRAWER -> "Cash Udhar Given (Galla)"
                com.example.util.CustomerCreditCashSource.RESERVE -> "Cash Udhar Given (Reserve)"
                com.example.util.CustomerCreditCashSource.NONE -> "Manual Credit Entry"
            }
        }

        val ledgerEntry = entry.copy(
            id = cleanLedgerId,
            partyType = "CUSTOMER",
            partyId = targetCust.id,
            partyName = targetCust.name,
            type = "CREDIT_GIVEN",
            amount = safeAmount,
            datetime = sharedTimestamp,
            note = ledgerNote,
            referenceId = if (src == com.example.util.CustomerCreditCashSource.DRAWER) {
                mvId
            } else {
                entry.referenceId.takeIf { it.isNotBlank() && !it.startsWith("GALLA_MV_") } ?: cleanLedgerId
            },
            isDeleted = false,
            deletedAt = 0L,
            needsSync = true,
            cashSource = src.key
        )

        val resolvedStaffName = staffName.ifBlank { existingMv?.staffName.orEmpty() }
        val resolvedStaffId = staffId.ifBlank { existingMv?.staffId.orEmpty() }

        val movementForTx: CashDrawerMovement?
        val desiredCashLedger: List<CashLedgerEntry>
        when (src) {
            com.example.util.CustomerCreditCashSource.DRAWER -> {
                val mv = (existingMv ?: CashDrawerMovement(id = mvId)).copy(
                    id = mvId,
                    datetime = sharedTimestamp,
                    type = com.example.util.GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN,
                    amount = safeAmount,
                    note = cleanNote,
                    customerId = targetCust.id,
                    customerName = targetCust.name,
                    linkedLedgerId = cleanLedgerId,
                    pocket = com.example.util.CashPocket.DRAWER.key,
                    targetPocket = "",
                    shiftId = shiftId,
                    sourceRef = mvId,
                    staffId = resolvedStaffId,
                    staffName = resolvedStaffName,
                    deviceId = existingMv?.deviceId?.ifBlank { "" }.orEmpty()
                        .ifBlank { com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context) },
                    deviceName = existingMv?.deviceName?.ifBlank { "" }.orEmpty()
                        .ifBlank { com.example.ui.screens.StorePreferences.getDeviceDisplayName() },
                    updatedAt = now,
                    isDeleted = false,
                    deletedAt = 0L,
                    needsSync = true
                )
                movementForTx = mv
                desiredCashLedger = buildMovementCashLedgerEntries(mv, shiftId)
            }
            com.example.util.CustomerCreditCashSource.RESERVE -> {
                movementForTx = existingMv?.copy(
                    isDeleted = true,
                    deletedAt = now,
                    updatedAt = now,
                    needsSync = true
                )
                desiredCashLedger = listOf(
                    CashLedgerEntry(
                        id = com.example.util.CashLedgerIds.customerCreditReserveOut(cleanLedgerId),
                        pocket = com.example.util.CashPocket.RESERVE.key,
                        direction = com.example.util.LedgerDirection.OUT.key,
                        amount = safeAmount,
                        type = com.example.util.GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN,
                        note = "Cash Udhar from Reserve${if (cleanNote.isNotBlank()) " - $cleanNote" else ""}",
                        shiftId = shiftId,
                        createdAt = sharedTimestamp,
                        createdByName = resolvedStaffName,
                        sourceRef = cleanLedgerId,
                        pendingBalanceDelta = -safeAmount,
                        updatedAt = now,
                        isDeleted = false,
                        deletedAt = 0L,
                        needsSync = true
                    )
                )
            }
            com.example.util.CustomerCreditCashSource.NONE -> {
                movementForTx = existingMv?.copy(
                    isDeleted = true,
                    deletedAt = now,
                    updatedAt = now,
                    needsSync = true
                )
                desiredCashLedger = emptyList()
            }
        }

        val candidateSourceRefs = setOf(cleanLedgerId, mvId).filter { it.isNotBlank() }
        val desiredCashIds = desiredCashLedger.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
        val staleActiveCashRows = candidateSourceRefs
            .flatMap { database.cashLedgerDao().getEntriesBySourceRefSync(it) }
            .distinctBy { it.id }
            .filter { !it.isDeleted && it.id !in desiredCashIds }
        val staleCashReversals = staleActiveCashRows.map { existing ->
            val oldSigned = if (existing.direction.equals("OUT", true)) -existing.amount else existing.amount
            val delta = when (existing.pocket.trim().uppercase(java.util.Locale.ROOT)) {
                "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                else -> 0.0
            }
            existing.copy(
                isDeleted = true,
                deletedAt = now,
                updatedAt = now,
                pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(existing.pendingBalanceDelta + delta),
                needsSync = true
            )
        }
        val cloudCashEntries = desiredCashLedger + staleCashReversals

        if (firestoreManager.isInitialized) {
            if (!canSyncWithFirestore() ||
                !isNetworkConnected() ||
                com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
            ) {
                return Result.failure(
                    IllegalStateException("Internet and cloud sync are required so Customer Khata and cash pockets save together.")
                )
            }
            val mirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForEntry(
                entry = ledgerEntry,
                linkedSale = null,
                saleItems = emptyList(),
                configuredPaymentModes = com.example.data.store.StoreInfoManager.currentPaymentModes
            )
            val oldCustToClean = oldCustomerId.takeIf { it.isNotBlank() && it != targetCust.id }.orEmpty()
            val txRes = firestoreManager.commitManualCustomerCreditFromGallaAtomically(
                targetCustomer = targetCust,
                ledgerEntry = ledgerEntry,
                movement = movementForTx,
                mirrorDetails = mirrorDetails,
                cashLedgerEntries = cloudCashEntries,
                updatedByName = resolvedStaffName,
                oldCustomerId = oldCustToClean
            )
            if (txRes.isFailure) {
                return Result.failure(
                    txRes.exceptionOrNull() ?: IllegalStateException("Failed to commit Khata & cash pocket transaction")
                )
            }
            val commitResult = txRes.getOrThrow()
            lastCreatedLedgerEntryIdByCustomer[targetCust.id] = ledgerEntry.id
            database.withTransaction {
                if (oldCustToClean.isNotBlank()) {
                    val oldCust = database.customerDao().getCustomerById(oldCustToClean)
                    if (oldCust != null) {
                        val nextOldBal = commitResult.oldCustomerBalance ?: run {
                            val rem = database.ledgerDao().getEntriesForPartySync(oldCust.id)
                            com.example.util.LedgerCalculator.calculateCustomerBalance(oldCust.id, rem)
                        }
                        database.customerDao().insertCustomer(oldCust.copy(balance = nextOldBal, needsSync = false))
                    }
                }
                database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                database.customerDao().insertCustomer(
                    targetCust.copy(
                        balance = com.example.utils.LedgerCalculator.roundMoney(commitResult.customerBalance),
                        needsSync = false
                    )
                )
                if (movementForTx != null) {
                    if (movementForTx.isDeleted) {
                        database.cashDrawerMovementDao().deleteMovementFromSync(movementForTx.id)
                    } else {
                        database.cashDrawerMovementDao().insertMovement(movementForTx.copy(needsSync = false))
                    }
                }
                val reversedRows = if (staleActiveCashRows.isNotEmpty()) {
                    reverseCashLedgerEntriesInTx(staleActiveCashRows, now)
                } else emptyList()
                val upsertedRows = if (desiredCashLedger.isNotEmpty()) {
                    persistCashLedgerEntriesInTx(desiredCashLedger)
                } else emptyList()
                val persistedCash = (reversedRows + upsertedRows).associateBy { it.id }.values.toList()
                markCashLedgerEntriesSyncedInTx(persistedCash, commitResult.cashBalances)
            }
            updatePendingSyncCount()
            triggerAutoPublicKhataSyncForCustomer(targetCust.id)
            if (oldCustToClean.isNotBlank()) {
                triggerAutoPublicKhataSyncForCustomer(oldCustToClean)
            }
            return Result.success(Unit)
        }

        // Local-only fallback (unit tests / Firebase uninitialized): single Room transaction
        lastCreatedLedgerEntryIdByCustomer[targetCust.id] = ledgerEntry.id
        database.withTransaction {
            if (oldCustomerId.isNotBlank() && oldCustomerId != targetCust.id) {
                val oldCust = database.customerDao().getCustomerById(oldCustomerId)
                if (oldCust != null) {
                    val rem = database.ledgerDao().getEntriesForPartySync(oldCust.id)
                    val newOldBal = com.example.util.LedgerCalculator.calculateCustomerBalance(oldCust.id, rem)
                    database.customerDao().insertCustomer(oldCust.copy(balance = newOldBal, needsSync = false))
                }
            }
            database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
            val partyEntries = database.ledgerDao().getEntriesForPartySync(targetCust.id)
            val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(targetCust.id, partyEntries)
            database.customerDao().insertCustomer(targetCust.copy(balance = newBal, needsSync = false))
            if (movementForTx != null) {
                if (movementForTx.isDeleted) {
                    database.cashDrawerMovementDao().softDeleteMovement(movementForTx.id, now)
                } else {
                    database.cashDrawerMovementDao().insertMovement(movementForTx.copy(needsSync = false))
                }
            }
            if (staleActiveCashRows.isNotEmpty()) {
                reverseCashLedgerEntriesInTx(staleActiveCashRows, now)
            }
            if (desiredCashLedger.isNotEmpty()) {
                persistCashLedgerEntriesInTx(desiredCashLedger)
            }
        }
        updatePendingSyncCount()
        return Result.success(Unit)
    }

    suspend fun updateCashDrawerMovement(movement: CashDrawerMovement): Result<Unit> =
        addCashDrawerMovement(movement)

    suspend fun deleteCashDrawerMovement(movementId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cleanId = movementId.trim()
            if (cleanId.isBlank()) return@withContext Result.success(Unit)
            cashPocketMutex.withLock {
                val now = System.currentTimeMillis()
                val existing = database.cashDrawerMovementDao().getMovementById(cleanId)
                val linkedCashEntries = database.cashLedgerDao().getEntriesBySourceRefSync(cleanId)

                if (existing != null &&
                    existing.type.equals(com.example.util.GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND, ignoreCase = true)
                ) {
                    val linkedRefundId = existing.linkedLedgerId.trim().ifBlank { cleanId }
                    val linkedRefundLedger = database.ledgerDao().getLedgerEntryById(linkedRefundId)
                    if (linkedRefundLedger != null &&
                        com.example.util.SupplierKhataHelper.isSupplierRefundEntry(linkedRefundLedger)
                    ) {
                        return@withLock deleteSupplierRefundLocked(linkedRefundLedger.id, existing.staffName)
                    }
                }

                val isCustomerCredit = existing != null &&
                    com.example.util.GallaRegisterCalculator.isCustomerCreditMovementType(existing.type)

                if (isCustomerCredit) {
                    val resolvedLedgerId = existing!!.linkedLedgerId.trim().ifBlank { cleanId }
                    val linkedEntry = database.ledgerDao().getLedgerEntryById(resolvedLedgerId)
                        ?: if (resolvedLedgerId != cleanId) database.ledgerDao().getLedgerEntryById(cleanId) else null
                    val reversalsToSync = linkedCashEntries.filter { !it.isDeleted }.map { entry ->
                        val oldSigned = if (entry.direction.equals("OUT", true)) -entry.amount else entry.amount
                        val delta = when (entry.pocket.trim().uppercase()) {
                            "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                            else -> 0.0
                        }
                        entry.copy(
                            isDeleted = true,
                            deletedAt = now,
                            updatedAt = now,
                            pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(entry.pendingBalanceDelta + delta),
                            needsSync = true
                        )
                    }

                    if (firestoreManager.isInitialized) {
                        if (!canSyncWithFirestore() ||
                            !isNetworkConnected() ||
                            com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
                        ) {
                            return@withLock Result.failure(
                                IllegalStateException("Internet and cloud sync are required to delete linked Khata & Galla entries together.")
                            )
                        }
                        val delRes = firestoreManager.deleteManualCreditFromGallaAtomically(
                            movement = existing.copy(isDeleted = true, deletedAt = now, updatedAt = now),
                            ledgerEntry = linkedEntry,
                            cashLedgerReversals = reversalsToSync,
                            updatedByName = existing.staffName
                        )
                        if (delRes.isFailure) {
                            return@withLock Result.failure(
                                delRes.exceptionOrNull() ?: IllegalStateException("Failed to delete Khata & Galla entry atomically")
                            )
                        }
                        val commitResult = delRes.getOrThrow()
                        database.withTransaction {
                            database.cashDrawerMovementDao().deleteMovementFromSync(cleanId)
                            if (linkedEntry != null) {
                                database.ledgerDao().deleteLedgerEntryFromSync(linkedEntry.id)
                                val cust = database.customerDao().getCustomerById(linkedEntry.partyId)
                                if (cust != null) {
                                    database.customerDao().insertCustomer(
                                        cust.copy(balance = commitResult.customerBalance, needsSync = false)
                                    )
                                }
                            }
                            val persistedRev = reverseCashLedgerEntriesInTx(linkedCashEntries, now)
                            markCashLedgerEntriesSyncedInTx(persistedRev, commitResult.cashBalances)
                        }
                        updatePendingSyncCount()
                        return@withLock Result.success(Unit)
                    } else {
                        database.withTransaction {
                            database.cashDrawerMovementDao().deleteMovementFromSync(cleanId)
                            if (linkedEntry != null) {
                                database.ledgerDao().deleteLedgerEntryFromSync(linkedEntry.id)
                                val cust = database.customerDao().getCustomerById(linkedEntry.partyId)
                                if (cust != null) {
                                    val remaining = database.ledgerDao().getEntriesForPartySync(cust.id)
                                    val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(cust.id, remaining)
                                    database.customerDao().insertCustomer(cust.copy(balance = newBal, needsSync = false))
                                }
                            }
                            reverseCashLedgerEntriesInTx(linkedCashEntries, now)
                        }
                        updatePendingSyncCount()
                        return@withLock Result.success(Unit)
                    }
                }

                var linkedEntryToDelete: LedgerEntry? = null
                var updatedCust: Customer? = null
                var persistedReversals: List<CashLedgerEntry> = emptyList()

                database.withTransaction {
                    database.cashDrawerMovementDao().softDeleteMovement(cleanId, now)
                    if (linkedCashEntries.isNotEmpty()) {
                        persistedReversals = reverseCashLedgerEntriesInTx(linkedCashEntries, now)
                    }
                    val linkedId = existing?.linkedLedgerId?.trim().orEmpty()
                    if (linkedId.isNotBlank()) {
                        val linkedEntry = database.ledgerDao().getLedgerEntryById(linkedId)
                        if (linkedEntry != null) {
                            linkedEntryToDelete = linkedEntry
                            database.ledgerDao().softDeleteLedgerEntry(linkedId, now)
                            if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(linkedEntry)) {
                                val cust = database.customerDao().getCustomerById(linkedEntry.partyId)
                                if (cust != null) {
                                    val remaining = database.ledgerDao().getEntriesForPartySync(cust.id)
                                    val newBal = com.example.util.LedgerCalculator.calculateCustomerBalance(cust.id, remaining)
                                    updatedCust = cust.copy(balance = newBal, needsSync = true)
                                    database.customerDao().insertCustomer(updatedCust!!)
                                }
                            }
                        }
                    }
                }
                updatePendingSyncCount()
                if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                    scope.launch {
                        val mvDeletedRow = (existing ?: CashDrawerMovement(id = cleanId))
                            .copy(id = cleanId, isDeleted = true, deletedAt = now, updatedAt = now)
                        val mvSyncRes = firestoreManager.commitCashLedgerAndBalanceBatch(
                            entries = persistedReversals,
                            updatedByName = "",
                            movement = mvDeletedRow
                        )
                        if (mvSyncRes.isSuccess) {
                            database.withTransaction {
                                database.cashDrawerMovementDao().deleteMovementFromSync(cleanId)
                                markCashLedgerEntriesSyncedInTx(persistedReversals, mvSyncRes.getOrNull())
                            }
                        } else {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                        linkedEntryToDelete?.let { entry ->
                            if (firestoreManager.deleteLedgerEntryAtomically(entry, updatedCust, null).isSuccess) {
                                database.withTransaction {
                                    database.ledgerDao().deleteLedgerEntryFromSync(entry.id)
                                    updatedCust?.let { oc ->
                                        database.customerDao().insertCustomer(oc.copy(needsSync = false))
                                    }
                                }
                            }
                        }
                        updatePendingSyncCount()
                    }
                } else {
                    com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                }
                Result.success(Unit)
            }
        }

    /**
     * Read-only scan for the one-time Galla Reconcile dialog.
     * Inspects existing customer Khata entries and active Galla movements WITHOUT modifying anything.
     */
    suspend fun findMissingCustomerCreditsForGalla(): List<com.example.util.MissingGallaCreditCandidate> =
        withContext(Dispatchers.IO) {
            val customers = database.customerDao().getAllCustomersSync()
            val entries = database.ledgerDao().getAllLedgerEntriesSync()
            val movements = database.cashDrawerMovementDao().getAllMovementsSync()
            val sales = database.saleDao().getAllSalesSync()
            com.example.util.GallaRegisterCalculator.findMissingCustomerCreditsForGalla(
                customers = customers,
                ledgerEntries = entries,
                movements = movements,
                sales = sales
            )
        }

    /**
     * Read-only scan for old unlinked supplier refunds (both Galla movements and Supplier Khata
     * entries mentioning "refund"). Never modifies any record automatically.
     */
    suspend fun findOldSupplierRefundCandidates(): List<com.example.util.OldSupplierRefundCandidate> =
        withContext(Dispatchers.IO) {
            val ledgerEntries = database.ledgerDao().getAllLedgerEntriesSync()
            val movements = database.cashDrawerMovementDao().getAllMovementsSync()
            val cashLedgerEntries = database.cashLedgerDao().getAllEntriesSync()
            val suppliers = database.supplierDao().getAllSuppliersSync()
            val reviewedIds = com.example.data.store.StoreInfoManager.state.value.reviewedOldSupplierRefundIds
            com.example.util.GallaRegisterCalculator.findOldSupplierRefundCandidates(
                ledgerEntries = ledgerEntries,
                movements = movements,
                cashLedgerEntries = cashLedgerEntries,
                suppliers = suppliers,
                reviewedCandidateIds = reviewedIds
            )
        }

    /**
     * Marks an old supplier refund entry as reviewed so its warning is hidden across all devices.
     * NEVER modifies any supplier balance, Galla, Money Overview, or ledger entry, and never
     * deletes the old record.
     */
    suspend fun markOldSupplierRefundReviewed(
        candidateId: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val cleanId = candidateId.trim()
        if (cleanId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid refund entry ID."))
        }
        val updatedState = com.example.data.store.StoreInfoManager.addLocalReviewedOldSupplierRefundId(
            context = context,
            candidateId = cleanId
        )
        if (!canSyncWithFirestore() || !isNetworkConnected() ||
            com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
        ) {
            updatePendingSyncCount()
            return@withContext Result.success(false)
        }
        val idsToPush = updatedState.pendingReviewedOldSupplierRefundIds + cleanId
        val pushRes = firestoreManager.pushReviewedOldSupplierRefundIds(idsToPush)
        if (pushRes.isSuccess) {
            com.example.data.store.StoreInfoManager.markReviewedOldSupplierRefundIdsSynced(
                context = context,
                syncedIds = idsToPush
            )
            com.example.util.QuotaCircuitBreaker.recordBackgroundWrites(context, 1)
            updatePendingSyncCount()
            Result.success(true)
        } else {
            updatePendingSyncCount()
            Result.success(false)
        }
    }

    suspend fun getSupplierRefundForEdit(refundId: String): Pair<LedgerEntry?, CashDrawerMovement?> =
        withContext(Dispatchers.IO) {
            val cleanId = refundId.trim()
            if (cleanId.isBlank()) return@withContext null to null
            val ledger = database.ledgerDao().getLedgerEntryById(cleanId)
            val mv = database.cashDrawerMovementDao().getMovementById(cleanId)
                ?: database.cashDrawerMovementDao().getAllMovementsSync()
                    .firstOrNull { !it.isDeleted && (it.linkedLedgerId == cleanId || it.sourceRef == cleanId) }
            ledger to mv
        }

    /**
     * Read-only detector for saved supplier refunds with mismatched type/sign, stale balance,
     * or missing money pocket entries. Modifies nothing until confirmed by the user.
     */
    suspend fun findBrokenSupplierRefundCandidates(): List<com.example.util.BrokenSupplierRefundCandidate> =
        withContext(Dispatchers.IO) {
            val suppliers = database.supplierDao().getAllSuppliersSync()
            val ledgerEntries = database.ledgerDao().getAllLedgerEntriesSync()
            val movements = database.cashDrawerMovementDao().getAllMovementsSync()
            val cashLedgerEntries = database.cashLedgerDao().getAllEntriesSync()
            com.example.util.GallaRegisterCalculator.findBrokenSupplierRefundCandidates(
                suppliers = suppliers,
                ledgerEntries = ledgerEntries,
                movements = movements,
                cashLedgerEntries = cashLedgerEntries
            )
        }

    /**
     * Links an old unlinked Galla `SUPPLIER_REFUND` movement (e.g. ₹1540) to a chosen Supplier.
     * Updates ONLY the supplier's balance (Advance ↓ / Due ↑) and links the Khata entry to the
     * existing movement, touching ZERO money pocket balances (`Drawer`, `Reserve`, `UPI/Bank`).
     */
    suspend fun linkOldGallaRefundToSupplier(
        movementId: String,
        supplierId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanMvId = movementId.trim()
        val cleanSupId = supplierId.trim()
        if (cleanMvId.isBlank() || cleanSupId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please choose a supplier to link this refund."))
        }
        cashPocketMutex.withLock {
            val mv = database.cashDrawerMovementDao().getMovementById(cleanMvId)
                ?: return@withLock Result.failure(IllegalStateException("Old refund movement not found."))
            if (mv.isDeleted || !mv.type.trim().equals(com.example.util.GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND, ignoreCase = true)) {
                return@withLock Result.failure(IllegalStateException("Selected entry is not an active Galla supplier refund."))
            }
            val safeAmount = com.example.util.BillDiscountCalculator.round2(mv.amount)
            if (safeAmount <= 0.005) {
                return@withLock Result.failure(IllegalArgumentException("Refund amount must be greater than ₹0."))
            }
            val targetSupplier = database.supplierDao().getSupplierById(cleanSupId)
                ?: return@withLock Result.failure(IllegalStateException("Selected supplier not found."))

            val resolvedPocket = mv.pocket.trim().uppercase(java.util.Locale.ROOT).ifBlank {
                com.example.util.CashPocket.DRAWER.key
            }
            val now = System.currentTimeMillis()
            val cleanMvNote = mv.note.trim()
            val ledgerNote = cleanMvNote.ifBlank {
                "Refund via ${com.example.util.SupplierKhataHelper.refundPocketLabel(resolvedPocket, false)}"
            }
            val ledgerEntry = LedgerEntry(
                id = mv.id,
                partyType = "SUPPLIER",
                partyId = targetSupplier.id,
                partyName = targetSupplier.name,
                type = "SUPPLIER_REFUND",
                amount = safeAmount,
                datetime = mv.datetime.takeIf { it > 0L } ?: now,
                note = ledgerNote,
                referenceId = "SUP_REF_LINKED_${mv.id}",
                cashSource = resolvedPocket,
                isDeleted = false,
                deletedAt = 0L,
                needsSync = true
            )
            val updatedMv = mv.copy(
                linkedLedgerId = mv.id,
                sourceRef = mv.id,
                updatedAt = now,
                needsSync = true
            )

            if (firestoreManager.isInitialized) {
                if (!canSyncWithFirestore() ||
                    !isNetworkConnected() ||
                    com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
                ) {
                    return@withLock Result.failure(
                        IllegalStateException("Internet and cloud sync are required to link this old refund.")
                    )
                }
                val txRes = firestoreManager.linkOldGallaRefundToSupplierAtomically(
                    targetSupplier = targetSupplier,
                    movement = updatedMv,
                    ledgerEntry = ledgerEntry
                )
                if (txRes.isFailure) {
                    return@withLock Result.failure(
                        txRes.exceptionOrNull() ?: IllegalStateException("Failed to link old refund in cloud")
                    )
                }
                val newBal = txRes.getOrThrow()
                database.withTransaction {
                    database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                    database.cashDrawerMovementDao().insertMovement(updatedMv.copy(needsSync = false))
                    database.supplierDao().insertSupplier(
                        targetSupplier.copy(
                            balance = com.example.utils.LedgerCalculator.roundMoney(newBal),
                            needsSync = false
                        )
                    )
                }
                updatePendingSyncCount()
                return@withLock Result.success(Unit)
            }

            // Local-only fallback (unit tests / Firebase uninitialized): single Room transaction
            database.withTransaction {
                database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                database.cashDrawerMovementDao().insertMovement(updatedMv.copy(needsSync = false))
                val partyEntries = database.ledgerDao().getEntriesForPartySync(targetSupplier.id)
                val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(targetSupplier.id, partyEntries)
                database.supplierDao().insertSupplier(targetSupplier.copy(balance = newBal, needsSync = false))
            }
            updatePendingSyncCount()
            Result.success(Unit)
        }
    }

    /**
     * Applies user-confirmed fixes for already-saved broken supplier refunds (correcting ledger type
     * to `SUPPLIER_REFUND`, refreshing supplier balance, and optionally creating missing money legs).
     */
    suspend fun applySupplierRefundRepairs(
        selections: List<com.example.util.SupplierRefundRepairSelection>,
        staffId: String = "",
        staffName: String = ""
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (selections.isEmpty()) return@withContext Result.success(0)
        cashPocketMutex.withLock {
            val now = System.currentTimeMillis()
            val allSuppliersById = database.supplierDao().getAllSuppliersSync().associateBy { it.id }
            val allLedger = database.ledgerDao().getAllLedgerEntriesSync()
            val allLedgerById = allLedger.associateBy { it.id }
            val deviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
            val deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()
            val activeShiftId = currentActiveShiftIdSync()

            val ledgerUpdates = mutableListOf<LedgerEntry>()
            val movementUpserts = mutableListOf<CashDrawerMovement>()
            val cashLedgerWrites = mutableListOf<CashLedgerEntry>()
            val targetBalBySupplier = linkedMapOf<String, Double>()
            val fallbackSupById = linkedMapOf<String, Supplier>()

            for (sel in selections) {
                val cand = sel.candidate
                val sup = allSuppliersById[cand.supplierId] ?: continue
                fallbackSupById[sup.id] = sup

                val fixedForSup = mutableMapOf<String, LedgerEntry>()
                for (entryId in cand.refundEntryIds) {
                    val existing = allLedgerById[entryId] ?: continue
                    if (existing.isDeleted) continue
                    val nextPocket = existing.cashSource.trim().ifBlank { cand.resolvedPocket }
                    val updatedEntry = existing.copy(
                        type = "SUPPLIER_REFUND",
                        cashSource = nextPocket,
                        needsSync = true
                    )
                    if (updatedEntry != existing) {
                        ledgerUpdates += updatedEntry
                    }
                    fixedForSup[existing.id] = updatedEntry

                    if (sel.applyMoneyLegFix && cand.canCreateMoneyLeg && existing.id == cand.primaryEntryId) {
                        val safeAmt = com.example.util.BillDiscountCalculator.round2(existing.amount)
                        val pocketEnum = when (cand.resolvedPocket.uppercase(java.util.Locale.ROOT)) {
                            com.example.util.CashPocket.RESERVE.key -> com.example.util.CashPocket.RESERVE
                            com.example.util.CashPocket.BANK.key -> com.example.util.CashPocket.BANK
                            else -> com.example.util.CashPocket.DRAWER
                        }
                        if (pocketEnum == com.example.util.CashPocket.DRAWER) {
                            val existingMv = database.cashDrawerMovementDao().getMovementById(existing.id)
                            if (existingMv == null || existingMv.isDeleted) {
                                movementUpserts += CashDrawerMovement(
                                    id = existing.id,
                                    datetime = existing.datetime.takeIf { it > 0L } ?: now,
                                    type = com.example.util.GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND,
                                    amount = safeAmt,
                                    note = buildString {
                                        append(sup.name.ifBlank { "Supplier" })
                                        val cleanN = existing.note.trim()
                                        if (cleanN.isNotBlank()) append(" • ").append(cleanN)
                                    },
                                    customerId = "",
                                    customerName = "",
                                    linkedLedgerId = existing.id,
                                    staffId = staffId.trim(),
                                    staffName = staffName.trim(),
                                    deviceId = deviceId,
                                    deviceName = deviceName,
                                    pocket = com.example.util.CashPocket.DRAWER.key,
                                    targetPocket = "",
                                    shiftId = activeShiftId,
                                    sourceRef = existing.id,
                                    updatedAt = now,
                                    isDeleted = false,
                                    deletedAt = 0L,
                                    needsSync = true
                                )
                            }
                        } else {
                            com.example.util.CashPocketEngine.buildSupplierRefundCashLedger(
                                refundId = existing.id,
                                pocket = pocketEnum,
                                amount = safeAmt,
                                supplierName = sup.name,
                                note = existing.note,
                                shiftId = activeShiftId,
                                createdAtMs = existing.datetime.takeIf { it > 0L } ?: now,
                                createdByName = staffName.trim()
                            )?.copy(updatedAt = now)?.let { cashLedgerWrites += it }
                        }
                    }
                }

                val partyEntries = database.ledgerDao().getEntriesForPartySync(sup.id).map { entry ->
                    fixedForSup[entry.id] ?: entry
                }
                val newSupBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(sup.id, partyEntries)
                targetBalBySupplier[sup.id] = newSupBal
            }

            if (targetBalBySupplier.isEmpty()) return@withLock Result.success(0)

            if (firestoreManager.isInitialized) {
                if (!canSyncWithFirestore() ||
                    !isNetworkConnected() ||
                    com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
                ) {
                    return@withLock Result.failure(
                        IllegalStateException("Internet and cloud sync are required to fix saved supplier refunds across devices.")
                    )
                }
                val txRes = firestoreManager.applySupplierRefundRepairsAtomically(
                    targetBalancesBySupplierId = targetBalBySupplier,
                    fallbackSuppliersById = fallbackSupById,
                    ledgerEntriesToUpdate = ledgerUpdates,
                    movementsToUpsert = movementUpserts,
                    cashLedgerEntriesToWrite = cashLedgerWrites,
                    updatedByName = staffName.trim()
                )
                if (txRes.isFailure) {
                    return@withLock Result.failure(
                        txRes.exceptionOrNull() ?: IllegalStateException("Failed to repair supplier refunds in cloud")
                    )
                }
                val commitRes = txRes.getOrThrow()
                database.withTransaction {
                    ledgerUpdates.forEach { database.ledgerDao().insertLedgerEntry(it.copy(needsSync = false)) }
                    movementUpserts.forEach { database.cashDrawerMovementDao().insertMovement(it.copy(needsSync = false)) }
                    for ((supId, bal) in commitRes.updatedSupplierBalances) {
                        val sup = database.supplierDao().getSupplierById(supId) ?: fallbackSupById[supId] ?: continue
                        database.supplierDao().insertSupplier(
                            sup.copy(balance = com.example.utils.LedgerCalculator.roundMoney(bal), needsSync = false)
                        )
                    }
                    if (cashLedgerWrites.isNotEmpty()) {
                        val persisted = persistCashLedgerEntriesInTx(cashLedgerWrites)
                        markCashLedgerEntriesSyncedInTx(persisted, commitRes.cashBalances)
                    }
                }
                updatePendingSyncCount()
                return@withLock Result.success(targetBalBySupplier.size)
            }

            // Local-only fallback (unit tests / Firebase uninitialized)
            database.withTransaction {
                ledgerUpdates.forEach { database.ledgerDao().insertLedgerEntry(it.copy(needsSync = false)) }
                movementUpserts.forEach { database.cashDrawerMovementDao().insertMovement(it.copy(needsSync = false)) }
                for ((supId, bal) in targetBalBySupplier) {
                    val sup = database.supplierDao().getSupplierById(supId) ?: fallbackSupById[supId] ?: continue
                    database.supplierDao().insertSupplier(sup.copy(balance = bal, needsSync = false))
                }
                if (cashLedgerWrites.isNotEmpty()) {
                    persistCashLedgerEntriesInTx(cashLedgerWrites)
                }
            }
            updatePendingSyncCount()
            Result.success(targetBalBySupplier.size)
        }
    }

    /**
     * Single atomic create/edit entry point for Supplier Refunds shared by Suppliers and Daily Galla.
     * Reuses deterministic [refundId] so double-tapping Save or retrying can never duplicate entries.
     */
    suspend fun saveSupplierRefund(
        refundId: String,
        supplierId: String,
        amount: Double,
        pocket: com.example.util.CashPocket,
        note: String,
        datetimeMs: Long = 0L,
        staffId: String = "",
        staffName: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanId = refundId.trim().ifBlank { UUID.randomUUID().toString() }
        val cleanSupplierId = supplierId.trim()
        val safeAmount = com.example.util.BillDiscountCalculator.round2(amount)
        if (cleanSupplierId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please select a supplier"))
        }
        if (safeAmount <= 0.005) {
            return@withContext Result.failure(IllegalArgumentException("Refund amount must be greater than ₹0"))
        }
        cashPocketMutex.withLock {
            val targetSupplier = database.supplierDao().getSupplierById(cleanSupplierId)
                ?: return@withLock Result.failure(IllegalStateException("Supplier not found"))
            val existingLedger = database.ledgerDao().getLedgerEntryById(cleanId)
            val existingMv = database.cashDrawerMovementDao().getMovementById(cleanId)
                ?: database.cashDrawerMovementDao().getAllMovementsSync()
                    .firstOrNull { !it.isDeleted && (it.linkedLedgerId == cleanId || it.sourceRef == cleanId) }
            val existingCashRows = database.cashLedgerDao().getEntriesBySourceRefSync(cleanId)
            val now = System.currentTimeMillis()
            val resolvedTs = when {
                datetimeMs > 0L -> datetimeMs
                existingLedger != null && existingLedger.datetime > 0L -> existingLedger.datetime
                existingMv != null && existingMv.datetime > 0L -> existingMv.datetime
                else -> now
            }
            val preservedShiftId = existingCashRows.firstOrNull { !it.isDeleted && it.shiftId.isNotBlank() }?.shiftId
                ?: existingMv?.shiftId?.takeIf { it.isNotBlank() }
                ?: currentActiveShiftIdSync()
            val resolvedStaffName = staffName.trim().ifBlank { existingMv?.staffName.orEmpty() }
            val resolvedStaffId = staffId.trim().ifBlank { existingMv?.staffId.orEmpty() }
            val cleanNote = note.trim()
            val oldSupplierId = existingLedger?.takeIf {
                !it.isDeleted && it.partyId.isNotBlank() && it.partyId != targetSupplier.id
            }?.partyId.orEmpty()
            val isOldBalanceOnlyLinked = existingLedger?.referenceId?.trim()
                ?.startsWith("SUP_REF_LINKED_", ignoreCase = true) == true
            val preserveBalanceOnlyDrawerLink = isOldBalanceOnlyLinked &&
                pocket == com.example.util.CashPocket.DRAWER

            val ledgerEntry = LedgerEntry(
                id = cleanId,
                partyType = "SUPPLIER",
                partyId = targetSupplier.id,
                partyName = targetSupplier.name,
                type = "SUPPLIER_REFUND",
                amount = safeAmount,
                datetime = resolvedTs,
                note = cleanNote.ifBlank {
                    "Refund via ${com.example.util.SupplierKhataHelper.refundPocketLabel(pocket.key, false)}"
                },
                referenceId = if (preserveBalanceOnlyDrawerLink) {
                    "SUP_REF_LINKED_$cleanId"
                } else {
                    "SUP_REF_$cleanId"
                },
                cashSource = pocket.key,
                isDeleted = false,
                deletedAt = 0L,
                needsSync = true
            )

            val mvNote = buildString {
                append(targetSupplier.name.ifBlank { "Supplier" })
                if (cleanNote.isNotBlank()) {
                    append(" • ")
                    append(cleanNote)
                }
            }
            val deviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
            val deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()
            val resolvedMvId = existingMv?.id?.ifBlank { cleanId } ?: cleanId
            val movementForTx: CashDrawerMovement? = when {
                pocket == com.example.util.CashPocket.DRAWER -> CashDrawerMovement(
                    id = resolvedMvId,
                    datetime = resolvedTs,
                    type = com.example.util.GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND,
                    amount = safeAmount,
                    note = mvNote,
                    customerId = "",
                    customerName = "",
                    linkedLedgerId = cleanId,
                    staffId = resolvedStaffId,
                    staffName = resolvedStaffName,
                    deviceId = existingMv?.deviceId?.ifBlank { deviceId } ?: deviceId,
                    deviceName = existingMv?.deviceName?.ifBlank { deviceName } ?: deviceName,
                    pocket = com.example.util.CashPocket.DRAWER.key,
                    targetPocket = "",
                    shiftId = preservedShiftId,
                    sourceRef = cleanId,
                    updatedAt = now,
                    isDeleted = false,
                    deletedAt = 0L,
                    needsSync = true
                )
                existingMv != null && !existingMv.isDeleted -> existingMv.copy(
                    isDeleted = true,
                    deletedAt = now,
                    updatedAt = now,
                    needsSync = true
                )
                else -> null
            }

            val desiredCashEntry = if (preserveBalanceOnlyDrawerLink) {
                null
            } else {
                com.example.util.CashPocketEngine.buildSupplierRefundCashLedger(
                    refundId = cleanId,
                    pocket = pocket,
                    amount = safeAmount,
                    supplierName = targetSupplier.name,
                    note = cleanNote,
                    shiftId = preservedShiftId,
                    createdAtMs = resolvedTs,
                    createdByName = resolvedStaffName
                )?.copy(updatedAt = now)
            }
            val desiredCashLedger = listOfNotNull(desiredCashEntry)
            val desiredIds = desiredCashLedger.map { it.id }.toSet()
            val staleActiveCashRows = existingCashRows.filter { !it.isDeleted && it.id !in desiredIds }
            val staleCashReversals = staleActiveCashRows.map { existing ->
                val oldSigned = if (existing.direction.equals("OUT", true)) -existing.amount else existing.amount
                val delta = when (existing.pocket.trim().uppercase(java.util.Locale.ROOT)) {
                    "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                    else -> 0.0
                }
                existing.copy(
                    isDeleted = true,
                    deletedAt = now,
                    updatedAt = now,
                    pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(existing.pendingBalanceDelta + delta),
                    needsSync = true
                )
            }
            val cloudCashEntries = desiredCashLedger + staleCashReversals

            if (firestoreManager.isInitialized) {
                if (!canSyncWithFirestore() ||
                    !isNetworkConnected() ||
                    com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
                ) {
                    return@withLock Result.failure(
                        IllegalStateException("Internet and cloud sync are required so Supplier Khata and money ledger save together.")
                    )
                }
                val txRes = firestoreManager.commitSupplierRefundAtomically(
                    targetSupplier = targetSupplier,
                    ledgerEntry = ledgerEntry,
                    movement = movementForTx,
                    cashLedgerEntries = cloudCashEntries,
                    updatedByName = resolvedStaffName,
                    oldSupplierId = oldSupplierId
                )
                if (txRes.isFailure) {
                    return@withLock Result.failure(
                        txRes.exceptionOrNull() ?: IllegalStateException("Failed to save supplier refund to cloud")
                    )
                }
                val commitResult = txRes.getOrThrow()
                database.withTransaction {
                    if (oldSupplierId.isNotBlank()) {
                        val oldSup = database.supplierDao().getSupplierById(oldSupplierId)
                        if (oldSup != null) {
                            val nextOldBal = commitResult.oldSupplierBalance ?: run {
                                val rem = database.ledgerDao().getEntriesForPartySync(oldSup.id)
                                com.example.utils.LedgerCalculator.calculateSupplierBalance(oldSup.id, rem)
                            }
                            database.supplierDao().insertSupplier(oldSup.copy(balance = nextOldBal, needsSync = false))
                        }
                    }
                    database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                    database.supplierDao().insertSupplier(
                        targetSupplier.copy(
                            balance = com.example.utils.LedgerCalculator.roundMoney(commitResult.supplierBalance),
                            needsSync = false
                        )
                    )
                    if (movementForTx != null) {
                        if (movementForTx.isDeleted) {
                            database.cashDrawerMovementDao().deleteMovementFromSync(movementForTx.id)
                        } else {
                            database.cashDrawerMovementDao().insertMovement(movementForTx.copy(needsSync = false))
                        }
                    }
                    val reversedRows = if (staleActiveCashRows.isNotEmpty()) {
                        reverseCashLedgerEntriesInTx(staleActiveCashRows, now)
                    } else emptyList()
                    val upsertedRows = if (desiredCashLedger.isNotEmpty()) {
                        persistCashLedgerEntriesInTx(desiredCashLedger)
                    } else emptyList()
                    val persistedCash = (reversedRows + upsertedRows).associateBy { it.id }.values.toList()
                    markCashLedgerEntriesSyncedInTx(persistedCash, commitResult.cashBalances)
                }
                updatePendingSyncCount()
                return@withLock Result.success(Unit)
            }

            // Local-only fallback (unit tests / Firebase uninitialized): single Room transaction
            database.withTransaction {
                database.ledgerDao().insertLedgerEntry(ledgerEntry.copy(needsSync = false))
                if (oldSupplierId.isNotBlank()) {
                    val oldSup = database.supplierDao().getSupplierById(oldSupplierId)
                    if (oldSup != null) {
                        val rem = database.ledgerDao().getEntriesForPartySync(oldSup.id)
                        val newOldBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(oldSup.id, rem)
                        database.supplierDao().insertSupplier(oldSup.copy(balance = newOldBal, needsSync = false))
                    }
                }
                val partyEntries = database.ledgerDao().getEntriesForPartySync(targetSupplier.id)
                val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(targetSupplier.id, partyEntries)
                database.supplierDao().insertSupplier(targetSupplier.copy(balance = newBal, needsSync = false))
                if (movementForTx != null) {
                    if (movementForTx.isDeleted) {
                        database.cashDrawerMovementDao().softDeleteMovement(movementForTx.id, now)
                    } else {
                        database.cashDrawerMovementDao().insertMovement(movementForTx.copy(needsSync = false))
                    }
                }
                if (staleActiveCashRows.isNotEmpty()) {
                    reverseCashLedgerEntriesInTx(staleActiveCashRows, now)
                }
                if (desiredCashLedger.isNotEmpty()) {
                    persistCashLedgerEntriesInTx(desiredCashLedger)
                }
            }
            updatePendingSyncCount()
            Result.success(Unit)
        }
    }

    suspend fun deleteSupplierRefund(refundId: String, staffName: String = ""): Result<Unit> =
        withContext(Dispatchers.IO) {
            cashPocketMutex.withLock {
                deleteSupplierRefundLocked(refundId, staffName)
            }
        }

    private suspend fun deleteSupplierRefundLocked(refundId: String, staffName: String = ""): Result<Unit> {
        val cleanId = refundId.trim()
        if (cleanId.isBlank()) return Result.success(Unit)
        val now = System.currentTimeMillis()
        val existingLedger = database.ledgerDao().getLedgerEntryById(cleanId)
        val existingMv = database.cashDrawerMovementDao().getMovementById(cleanId)
            ?: database.cashDrawerMovementDao().getAllMovementsSync()
                .firstOrNull { !it.isDeleted && (it.linkedLedgerId == cleanId || it.sourceRef == cleanId) }
        val linkedCashEntries = database.cashLedgerDao().getEntriesBySourceRefSync(cleanId)
        val activeCashEntries = linkedCashEntries.filter { !it.isDeleted }
        val reversalsToSync = activeCashEntries.map { entry ->
            val oldSigned = if (entry.direction.equals("OUT", true)) -entry.amount else entry.amount
            val delta = when (entry.pocket.trim().uppercase(java.util.Locale.ROOT)) {
                "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                else -> 0.0
            }
            entry.copy(
                isDeleted = true,
                deletedAt = now,
                updatedAt = now,
                pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(entry.pendingBalanceDelta + delta),
                needsSync = true
            )
        }
        val resolvedStaff = staffName.trim().ifBlank { existingMv?.staffName.orEmpty() }
        val mvIdToDelete = existingMv?.id?.trim().orEmpty().ifBlank { cleanId }

        if (firestoreManager.isInitialized) {
            if (!canSyncWithFirestore() ||
                !isNetworkConnected() ||
                com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
            ) {
                return Result.failure(
                    IllegalStateException("Internet and cloud sync are required to delete Supplier Refund from Khata and money ledger together.")
                )
            }
            val delRes = firestoreManager.deleteSupplierRefundAtomically(
                refundId = cleanId,
                ledgerEntry = existingLedger,
                movement = existingMv,
                cashLedgerReversals = reversalsToSync,
                updatedByName = resolvedStaff
            )
            if (delRes.isFailure) {
                return Result.failure(
                    delRes.exceptionOrNull() ?: IllegalStateException("Failed to delete supplier refund atomically")
                )
            }
            val commitResult = delRes.getOrThrow()
            database.withTransaction {
                database.ledgerDao().deleteLedgerEntryFromSync(cleanId)
                database.cashDrawerMovementDao().deleteMovementFromSync(mvIdToDelete)
                if (existingLedger != null && existingLedger.partyId.isNotBlank()) {
                    val sup = database.supplierDao().getSupplierById(existingLedger.partyId)
                    if (sup != null) {
                        database.supplierDao().insertSupplier(
                            sup.copy(balance = commitResult.supplierBalance, needsSync = false)
                        )
                    }
                }
                val persistedRev = reverseCashLedgerEntriesInTx(activeCashEntries, now)
                markCashLedgerEntriesSyncedInTx(persistedRev, commitResult.cashBalances)
            }
            updatePendingSyncCount()
            return Result.success(Unit)
        }

        // Local-only fallback (unit tests / Firebase uninitialized): single Room transaction
        database.withTransaction {
            database.ledgerDao().deleteLedgerEntryFromSync(cleanId)
            database.cashDrawerMovementDao().deleteMovementFromSync(mvIdToDelete)
            if (existingLedger != null && existingLedger.partyId.isNotBlank()) {
                val sup = database.supplierDao().getSupplierById(existingLedger.partyId)
                if (sup != null) {
                    val remaining = database.ledgerDao().getEntriesForPartySync(sup.id)
                    val newBal = com.example.utils.LedgerCalculator.calculateSupplierBalance(sup.id, remaining)
                    database.supplierDao().insertSupplier(sup.copy(balance = newBal, needsSync = false))
                }
            }
            if (activeCashEntries.isNotEmpty()) {
                reverseCashLedgerEntriesInTx(activeCashEntries, now)
            }
        }
        updatePendingSyncCount()
        return Result.success(Unit)
    }

    /**
     * Runs ONLY after explicit user confirmation in the Reconcile UI.
     * Creates missing [CashDrawerMovement] records (with exact [entry.id] and [entry.datetime])
     * and optional Cash Out [CashLedgerEntry] rows for Cash Given selections.
     */
    suspend fun confirmReconcileMissingCustomerCredits(
        choices: List<com.example.util.ReconcileGallaCreditChoice>,
        staffId: String,
        staffName: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (choices.isEmpty()) return@withContext Result.success(0)
        cashPocketMutex.withLock {
            val now = System.currentTimeMillis()
            val allEntriesById = database.ledgerDao().getAllLedgerEntriesSync().associateBy { it.id }
            val customersById = database.customerDao().getAllCustomersSync().associateBy { it.id }
            val existingMovements = database.cashDrawerMovementDao().getAllMovementsSync()
            val existingMvIds = existingMovements.map { it.id }.toSet()
            val existingLinkedIds = existingMovements.mapNotNull { it.linkedLedgerId.trim().takeIf(String::isNotBlank) }.toSet()
            val shiftId = currentActiveShiftIdSync()
            val deviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
            val deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()

            val toCreateMovements = mutableListOf<CashDrawerMovement>()
            val toCreateCashLedger = mutableListOf<CashLedgerEntry>()

            for (choice in choices.distinctBy { it.candidate.ledgerEntryId }) {
                val entry = allEntriesById[choice.candidate.ledgerEntryId] ?: continue
                if (entry.isDeleted || entry.amount <= 0.005 || entry.partyId.isBlank()) continue
                if (entry.id in existingMvIds || entry.id in existingLinkedIds) continue

                val mvType = if (choice.isCashGiven) {
                    com.example.util.GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN
                } else {
                    com.example.util.GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN
                }
                val resolvedName = customersById[entry.partyId]?.name?.trim().orEmpty()
                    .ifBlank { choice.candidate.customerName }
                val mv = CashDrawerMovement(
                    id = entry.id,
                    datetime = entry.datetime,
                    type = mvType,
                    amount = com.example.util.BillDiscountCalculator.round2(entry.amount),
                    note = entry.note.trim().ifBlank { "Reconciled from Khata" },
                    customerId = entry.partyId,
                    customerName = resolvedName,
                    linkedLedgerId = entry.id,
                    staffId = staffId,
                    staffName = staffName,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    pocket = com.example.util.CashPocket.DRAWER.key,
                    targetPocket = "",
                    shiftId = shiftId,
                    sourceRef = entry.id,
                    updatedAt = now,
                    isDeleted = false,
                    deletedAt = 0L,
                    needsSync = !firestoreManager.isInitialized
                )
                toCreateMovements += mv
                if (choice.isCashGiven) {
                    toCreateCashLedger += buildMovementCashLedgerEntries(mv, shiftId)
                }
            }

            if (toCreateMovements.isEmpty()) return@withLock Result.success(0)

            var committedBalances: CashBalancesEntity? = null
            if (firestoreManager.isInitialized) {
                if (!canSyncWithFirestore() ||
                    !isNetworkConnected() ||
                    com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
                ) {
                    return@withLock Result.failure(
                        IllegalStateException("Internet and cloud sync are required to reconcile missing Galla credits.")
                    )
                }
                val cloudRes = firestoreManager.commitReconcileMissingGallaCreditsAtomically(
                    movements = toCreateMovements,
                    cashLedgerEntries = toCreateCashLedger,
                    updatedByName = staffName
                )
                if (cloudRes.isFailure) {
                    return@withLock Result.failure(
                        cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to reconcile Galla credits to cloud")
                    )
                }
                committedBalances = cloudRes.getOrNull()
            }

            database.withTransaction {
                database.cashDrawerMovementDao().insertMovements(toCreateMovements.map { it.copy(needsSync = false) })
                if (toCreateCashLedger.isNotEmpty()) {
                    val persisted = persistCashLedgerEntriesInTx(toCreateCashLedger)
                    markCashLedgerEntriesSyncedInTx(persisted, committedBalances)
                }
            }
            updatePendingSyncCount()
            Result.success(toCreateMovements.size)
        }
    }

    suspend fun saveRewardCoupon(coupon: RewardCoupon): Result<Unit> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cleanCode = coupon.code.trim().uppercase()
            if (cleanCode.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Coupon code is required"))
            }
            val row = coupon.copy(
                id = coupon.id.ifBlank { UUID.randomUUID().toString() },
                code = cleanCode,
                updatedAt = now,
                isDeleted = false,
                deletedAt = 0L,
                needsSync = true
            )
            database.rewardCouponDao().insertCoupon(row)
            updatePendingSyncCount()
            if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                scope.launch {
                    if (firestoreManager.pushRewardCoupon(row).isSuccess) {
                        database.rewardCouponDao().insertCoupon(row.copy(needsSync = false))
                        updatePendingSyncCount()
                    }
                }
            }
            Result.success(Unit)
        }

    suspend fun deleteRewardCoupon(couponId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cleanId = couponId.trim()
            if (cleanId.isBlank()) return@withContext Result.success(Unit)
            val now = System.currentTimeMillis()
            database.rewardCouponDao().softDeleteCoupon(cleanId, now)
            updatePendingSyncCount()
            if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
                scope.launch {
                    if (firestoreManager.softDeleteFirestoreDoc("reward_coupons", cleanId, now).isSuccess) {
                        database.rewardCouponDao().deleteCouponFromSync(cleanId)
                        updatePendingSyncCount()
                    }
                }
            }
            Result.success(Unit)
        }

    suspend fun adjustCustomerLoyaltyPoints(
        customerId: String,
        pointsDelta: Double,
        note: String,
        staffId: String,
        staffName: String
    ): Result<Customer> = withContext(Dispatchers.IO) {
        val cust = database.customerDao().getCustomerById(customerId)
            ?: return@withContext Result.failure(IllegalStateException("Customer not found"))
        val now = System.currentTimeMillis()
        val nextBal = com.example.util.BillDiscountCalculator.round2((cust.loyaltyPoints + pointsDelta).coerceAtLeast(0.0))
        val nextLifetime = if (pointsDelta > 0.0) {
            com.example.util.BillDiscountCalculator.round2(cust.lifetimeLoyaltyPoints + pointsDelta)
        } else {
            cust.lifetimeLoyaltyPoints
        }
        val updatedCust = cust.copy(
            loyaltyPoints = nextBal,
            lifetimeLoyaltyPoints = nextLifetime,
            needsSync = true
        )
        val cfg = com.example.ui.screens.StorePreferences.getLoyaltyConfig(context)
        val tx = LoyaltyTransaction(
            id = UUID.randomUUID().toString(),
            customerId = cust.id,
            customerName = cust.name,
            saleId = "",
            type = com.example.util.LoyaltyCouponCalculator.TYPE_BONUS,
            pointsDelta = pointsDelta,
            rupeeValue = com.example.util.LoyaltyCouponCalculator.pointsToRupees(kotlin.math.abs(pointsDelta), cfg),
            datetime = now,
            note = note.trim().ifBlank { "Manual loyalty adjustment" },
            staffId = staffId,
            staffName = staffName,
            updatedAt = now,
            isDeleted = false,
            deletedAt = 0L,
            needsSync = true
        )
        database.withTransaction {
            database.customerDao().insertCustomer(updatedCust)
            database.loyaltyTransactionDao().insertTransaction(tx)
        }
        updatePendingSyncCount()
        if (canSyncWithFirestore() && isNetworkConnected() && !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)) {
            scope.launch {
                if (firestoreManager.pushLoyaltyAdjustmentAtomically(updatedCust, tx).isSuccess) {
                    database.withTransaction {
                        database.customerDao().insertCustomer(updatedCust.copy(needsSync = false))
                        database.loyaltyTransactionDao().insertTransaction(tx.copy(needsSync = false))
                    }
                    updatePendingSyncCount()
                }
            }
        }
        Result.success(updatedCust)
    }

    // -------------------------------------------------------------------------
    // Shop 2 Stock Transfers, Payments & Short/Damaged Workflows
    // -------------------------------------------------------------------------

    /**
     * Sends stock from Main Shop to Shop 2 (status = IN_TRANSIT).
     * Atomically reduces Main Shop stock + FEFO batches once and persists both locally and in Firestore.
     * Uses caller-provided deterministic [transferId] so rapid double-taps can never create duplicates.
     */
    suspend fun sendStockTransfer(
        transferId: String,
        draftLines: List<StockTransferItemLine>,
        note: String,
        staffId: String,
        staffName: String
    ): Result<StockTransfer> = withContext(Dispatchers.IO) {
        val cleanTransferId = transferId.trim().ifBlank { UUID.randomUUID().toString() }
        shop2Mutex.withLock {
            try {
                val existing = database.stockTransferDao().getTransferByIdIncludingDeleted(cleanTransferId)
                if (existing != null && !existing.isDeleted) {
                    return@withLock Result.success(existing)
                }
                val now = System.currentTimeMillis()
                val productIds = draftLines.map { it.productId.trim() }.filter { it.isNotBlank() }.distinct()
                val productsById = database.productDao().getProductsByIds(productIds).associateBy { it.id }

                val validationError = StockTransferEngine.validateDraftLinesAgainstStock(draftLines, productsById)
                if (validationError != null) {
                    return@withLock Result.failure(IllegalArgumentException(validationError))
                }

                val normalizedLines = draftLines.mapIndexed { idx, raw ->
                    val prod = productsById[raw.productId]
                    val chosenUnit = raw.unitType.trim().ifBlank { prod?.unitType?.ifBlank { "pcs" } ?: "pcs" }
                    val baseUnit = raw.baseUnitType.trim().ifBlank { prod?.unitType?.ifBlank { chosenUnit } ?: chosenUnit }
                    val resolvedMult = when {
                        kotlin.math.abs(raw.unitMultiplier - 1.0) > 1e-4 -> StockTransferEngine.preserveMultiplier(raw.unitMultiplier)
                        prod != null -> StockTransferEngine.resolveUnitMultiplier(prod, chosenUnit)
                        else -> 1.0
                    }
                    val qty = StockTransferEngine.roundQty(raw.sentQty)
                    val baseSent = StockTransferEngine.calculateBaseQty(qty, resolvedMult)
                    val unitPrice = StockTransferEngine.preserveUnitPrice(raw.unitPrice.coerceAtLeast(0.0))
                    val sentTotal = StockTransferEngine.calculateLineTotal(qty, unitPrice)
                    StockTransferItemLine(
                        lineId = raw.lineId.trim().ifBlank { "line_${idx + 1}_${raw.productId.takeLast(6)}" },
                        productId = raw.productId.trim(),
                        productName = raw.productName.trim().ifBlank {
                            prod?.nameEn?.ifBlank { prod.nameBn }.orEmpty().ifBlank { "Product" }
                        },
                        unitType = chosenUnit,
                        baseUnitType = baseUnit,
                        unitMultiplier = resolvedMult,
                        sentQty = qty,
                        receivedQty = qty,
                        shortQty = 0.0,
                        baseSentQty = baseSent,
                        baseReceivedQty = baseSent,
                        baseShortQty = 0.0,
                        unitPrice = unitPrice,
                        sentTotal = sentTotal,
                        receivedTotal = 0.0,
                        shortTotal = 0.0
                    )
                }

                val totalQtyByProduct = linkedMapOf<String, Double>()
                for (line in normalizedLines) {
                    totalQtyByProduct[line.productId] = StockTransferEngine.roundQty(
                        (totalQtyByProduct[line.productId] ?: 0.0) + line.effectiveBaseSentQty()
                    )
                }

                val updatedProducts = mutableListOf<Product>()
                val updatedBatches = mutableListOf<ProductBatch>()
                val mirrorCatalogProducts = mutableListOf<Product>()

                for ((productId, deductQty) in totalQtyByProduct) {
                    val prod = productsById[productId]
                        ?: return@withLock Result.failure(IllegalStateException("Product not found"))
                    if (deductQty > prod.currentStock + 1e-4) {
                        return@withLock Result.failure(
                            IllegalArgumentException("Insufficient stock for ${prod.nameEn.ifBlank { prod.nameBn }}")
                        )
                    }
                    val nextStock = StockTransferEngine.roundQty((prod.currentStock - deductQty).coerceAtLeast(0.0))
                    val existingBatches = database.productBatchDao().getBatchesForProductSync(productId)
                    val fefo = com.example.util.ExpiryBatchFefoEngine.deductFromBatches(
                        batches = existingBatches,
                        deductQty = deductQty,
                        nowMillis = now
                    )
                    val nextExpiry = fefo.nextActiveExpiryDate ?: prod.expiryDate
                    val updatedProd = prod.copy(
                        currentStock = nextStock,
                        expiryDate = nextExpiry,
                        needsSync = true
                    )
                    updatedProducts += updatedProd
                    updatedBatches += fefo.updatedBatches.map { it.copy(needsSync = true) }
                    if (shouldMirrorStockChange(productId, prod.currentStock, nextStock, now)) {
                        mirrorCatalogProducts += updatedProd
                    }
                }

                val transfer = StockTransfer(
                    id = cleanTransferId,
                    transferNumber = StockTransferEngine.generateTransferNumber(now),
                    status = StockTransferStatus.IN_TRANSIT,
                    itemsJson = StockTransferEngine.itemsToJson(normalizedLines),
                    sentTotalAmount = StockTransferEngine.roundMoney(normalizedLines.sumOf { it.sentTotal }),
                    receivedTotalAmount = 0.0,
                    shortTotalAmount = 0.0,
                    advanceAppliedAmount = 0.0,
                    paidCashAmount = 0.0,
                    paidUpiAmount = 0.0,
                    creditDueAmount = 0.0,
                    paymentChoice = "",
                    note = note.trim(),
                    staffId = staffId,
                    staffName = staffName,
                    createdAt = now,
                    receivedAt = 0L,
                    cancelledAt = 0L,
                    cancelReason = "",
                    updatedAt = now,
                    isDeleted = false,
                    deletedAt = 0L,
                    needsSync = firestoreManager.isInitialized
                )

                val syncedNow = canSyncWithFirestore() &&
                    isNetworkConnected() &&
                    !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

                val finalTransfer = if (syncedNow) {
                    val cloudProducts = updatedProducts.map { it.copy(needsSync = false) }
                    val cloudBatches = updatedBatches.map { it.copy(needsSync = false) }
                    val cloudTransfer = transfer.copy(needsSync = false)
                    val cloudRes = firestoreManager.commitStockTransferSendOrCancelAtomically(
                        transfer = cloudTransfer,
                        updatedProducts = cloudProducts,
                        updatedBatches = cloudBatches,
                        catalogMirrorProducts = mirrorCatalogProducts.map { it.copy(needsSync = false) }
                    )
                    if (cloudRes.isFailure) {
                        return@withLock Result.failure(
                            cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to sync stock transfer to cloud")
                        )
                    }
                    if (mirrorCatalogProducts.isNotEmpty()) {
                        markCatalogSynced(mirrorCatalogProducts.map { it.id }, now)
                    }
                    database.withTransaction {
                        database.stockTransferDao().insertTransfer(cloudTransfer)
                        database.productDao().insertProducts(cloudProducts)
                        if (cloudBatches.isNotEmpty()) database.productBatchDao().insertBatches(cloudBatches)
                    }
                    cloudTransfer
                } else {
                    database.withTransaction {
                        database.stockTransferDao().insertTransfer(transfer)
                        database.productDao().insertProducts(updatedProducts)
                        if (updatedBatches.isNotEmpty()) database.productBatchDao().insertBatches(updatedBatches)
                    }
                    if (firestoreManager.isInitialized) {
                        com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                    }
                    transfer
                }

                updatePendingSyncCount()
                Result.success(finalTransfer)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "sendStockTransfer failed", e)
                Result.failure(e)
            }
        }
    }

    /**
     * Cancels an IN_TRANSIT transfer before Shop 2 receives it, atomically returning all sent stock.
     */
    suspend fun cancelStockTransfer(
        transferId: String,
        cancelReason: String = ""
    ): Result<StockTransfer> = withContext(Dispatchers.IO) {
        val cleanId = transferId.trim()
        if (cleanId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid transfer ID"))
        shop2Mutex.withLock {
            try {
                val transfer = database.stockTransferDao().getTransferById(cleanId)
                    ?: return@withLock Result.failure(IllegalStateException("Transfer not found"))
                if (transfer.status == StockTransferStatus.CANCELLED) {
                    return@withLock Result.success(transfer)
                }
                if (transfer.status != StockTransferStatus.IN_TRANSIT) {
                    return@withLock Result.failure(IllegalStateException("Only In-Transit transfers can be cancelled"))
                }

                val now = System.currentTimeMillis()
                val lines = StockTransferEngine.itemsFromJson(transfer.itemsJson)
                val qtyByProduct = linkedMapOf<String, Double>()
                for (line in lines) {
                    val baseReturn = line.effectiveBaseSentQty()
                    if (line.productId.isNotBlank() && baseReturn > 0.0005) {
                        qtyByProduct[line.productId] = StockTransferEngine.roundQty(
                            (qtyByProduct[line.productId] ?: 0.0) + baseReturn
                        )
                    }
                }

                val productsById = database.productDao().getProductsByIds(qtyByProduct.keys.toList()).associateBy { it.id }
                val restoredProducts = mutableListOf<Product>()
                val restoredBatches = mutableListOf<ProductBatch>()
                val mirrorCatalogProducts = mutableListOf<Product>()

                for ((productId, returnQty) in qtyByProduct) {
                    val prod = productsById[productId] ?: continue
                    val nextStock = StockTransferEngine.roundQty(prod.currentStock + returnQty)
                    val existingBatches = database.productBatchDao().getBatchesForProductSync(productId)
                    val batchRestores = StockTransferEngine.restoreToBatches(existingBatches, returnQty)
                    val updatedProd = prod.copy(currentStock = nextStock, needsSync = true)
                    restoredProducts += updatedProd
                    restoredBatches += batchRestores
                    if (shouldMirrorStockChange(productId, prod.currentStock, nextStock, now)) {
                        mirrorCatalogProducts += updatedProd
                    }
                }

                val cancelledTransfer = transfer.copy(
                    status = StockTransferStatus.CANCELLED,
                    cancelledAt = now,
                    cancelReason = cancelReason.trim(),
                    updatedAt = now,
                    needsSync = firestoreManager.isInitialized
                )

                val syncedNow = canSyncWithFirestore() &&
                    isNetworkConnected() &&
                    !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

                val finalTransfer = if (syncedNow) {
                    val cloudProducts = restoredProducts.map { it.copy(needsSync = false) }
                    val cloudBatches = restoredBatches.map { it.copy(needsSync = false) }
                    val cloudTransfer = cancelledTransfer.copy(needsSync = false)
                    val cloudRes = firestoreManager.commitStockTransferSendOrCancelAtomically(
                        transfer = cloudTransfer,
                        updatedProducts = cloudProducts,
                        updatedBatches = cloudBatches,
                        catalogMirrorProducts = mirrorCatalogProducts.map { it.copy(needsSync = false) }
                    )
                    if (cloudRes.isFailure) {
                        return@withLock Result.failure(
                            cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to cancel stock transfer in cloud")
                        )
                    }
                    if (mirrorCatalogProducts.isNotEmpty()) {
                        markCatalogSynced(mirrorCatalogProducts.map { it.id }, now)
                    }
                    database.withTransaction {
                        database.stockTransferDao().insertTransfer(cloudTransfer)
                        if (cloudProducts.isNotEmpty()) database.productDao().insertProducts(cloudProducts)
                        if (cloudBatches.isNotEmpty()) database.productBatchDao().insertBatches(cloudBatches)
                    }
                    cloudTransfer
                } else {
                    database.withTransaction {
                        database.stockTransferDao().insertTransfer(cancelledTransfer)
                        if (restoredProducts.isNotEmpty()) database.productDao().insertProducts(restoredProducts)
                        if (restoredBatches.isNotEmpty()) database.productBatchDao().insertBatches(restoredBatches)
                    }
                    if (firestoreManager.isInitialized) {
                        com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                    }
                    cancelledTransfer
                }

                updatePendingSyncCount()
                Result.success(finalTransfer)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "cancelStockTransfer failed", e)
                Result.failure(e)
            }
        }
    }

    /**
     * Marks an IN_TRANSIT transfer as RECEIVED with editable received quantities per line.
     * Charges Shop 2 ONLY for receivedQty, saves shortfalls as PENDING Shop2ShortageItems (without
     * returning to stock), applies Shop 2's pre-existing Advance FIRST, and records Cash (Galla)
     * or UPI (Bank) once for any additional payment.
     */
    suspend fun receiveStockTransfer(
        transferId: String,
        receivedQtyByLineId: Map<String, Double>,
        paymentOption: Shop2ReceivePaymentOption,
        partPayAmount: Double,
        note: String,
        staffId: String,
        staffName: String,
        receivedBaseQtyByLineId: Map<String, Double> = emptyMap()
    ): Result<StockTransfer> = withContext(Dispatchers.IO) {
        val cleanId = transferId.trim()
        if (cleanId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid transfer ID"))
        shop2Mutex.withLock {
            cashPocketMutex.withLock {
                try {
                    val transfer = database.stockTransferDao().getTransferById(cleanId)
                        ?: return@withLock Result.failure(IllegalStateException("Transfer not found"))
                    if (transfer.status == StockTransferStatus.RECEIVED) {
                        return@withLock Result.success(transfer)
                    }
                    if (transfer.status != StockTransferStatus.IN_TRANSIT) {
                        return@withLock Result.failure(IllegalStateException("Only In-Transit transfers can be marked Received"))
                    }

                    val now = System.currentTimeMillis()
                    val draft = StockTransferEngine.buildReceiveDraftResult(
                        transfer = transfer,
                        receivedQtyByLineId = receivedQtyByLineId,
                        nowMs = now,
                        receivedBaseQtyByLineId = receivedBaseQtyByLineId
                    )
                    if (!draft.isValid) {
                        return@withLock Result.failure(IllegalArgumentException(draft.errorMessage ?: "Invalid received quantities"))
                    }

                    val allTransfers = database.stockTransferDao().getAllTransfersSync()
                    val allPayments = database.shop2PaymentDao().getAllPaymentsSync()
                    val allShortages = database.shop2ShortageDao().getAllShortagesSync()
                    val allCharges = database.shop2ChargeDao().getAllChargesSync()
                    val accountBefore = StockTransferEngine.computeShop2AccountSummary(
                        transfers = allTransfers,
                        payments = allPayments,
                        shortages = allShortages,
                        charges = allCharges
                    )

                    val settlement = StockTransferEngine.computeAdvanceFirstSettlement(
                        billTotal = draft.receivedTotalAmount,
                        advanceAvailable = accountBefore.advanceLeft,
                        option = paymentOption,
                        partPayAmountInput = partPayAmount
                    )
                    if (!settlement.isValid) {
                        return@withLock Result.failure(IllegalArgumentException(settlement.errorMessage ?: "Invalid payment split"))
                    }

                    val shiftId = currentActiveShiftIdSync()
                    val deviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
                    val deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()
                    val paymentId = "s2p_rec_${transfer.id}"

                    var payment: Shop2Payment? = null
                    var gallaMovement: CashDrawerMovement? = null
                    var cashLedgerEntries: List<CashLedgerEntry> = emptyList()

                    if (settlement.cashPaid > 0.005) {
                        val mvId = StockTransferEngine.gallaMovementIdForPayment(paymentId)
                        val ledgerId = com.example.util.CashLedgerIds.shop2PaymentCash(paymentId)
                        payment = Shop2Payment(
                            id = paymentId,
                            amount = settlement.cashPaid,
                            paymentMode = Shop2PaymentMode.CASH,
                            paymentKind = Shop2PaymentKind.AT_RECEIVE,
                            transferId = transfer.id,
                            transferNumber = transfer.transferNumber,
                            gallaMovementId = mvId,
                            cashLedgerId = ledgerId,
                            shiftId = shiftId,
                            note = note.trim().ifBlank { "Payment at receive (${transfer.transferNumber})" },
                            staffId = staffId,
                            staffName = staffName,
                            datetime = now,
                            updatedAt = now,
                            needsSync = firestoreManager.isInitialized
                        )
                        val mv = CashDrawerMovement(
                            id = mvId,
                            datetime = now,
                            type = com.example.util.GallaRegisterCalculator.MOVEMENT_SHOP2_CASH_IN,
                            amount = settlement.cashPaid,
                            note = "Shop 2 Transfer ${transfer.transferNumber}",
                            customerId = "",
                            customerName = "Shop 2",
                            linkedLedgerId = paymentId,
                            staffId = staffId,
                            staffName = staffName,
                            deviceId = deviceId,
                            deviceName = deviceName,
                            pocket = com.example.util.CashPocket.DRAWER.key,
                            targetPocket = "",
                            shiftId = shiftId,
                            sourceRef = mvId,
                            updatedAt = now,
                            isDeleted = false,
                            deletedAt = 0L,
                            needsSync = firestoreManager.isInitialized
                        )
                        gallaMovement = mv
                        cashLedgerEntries = buildMovementCashLedgerEntries(mv, shiftId)
                    } else if (settlement.upiPaid > 0.005) {
                        val ledgerId = com.example.util.CashLedgerIds.shop2PaymentBank(paymentId)
                        payment = Shop2Payment(
                            id = paymentId,
                            amount = settlement.upiPaid,
                            paymentMode = Shop2PaymentMode.UPI,
                            paymentKind = Shop2PaymentKind.AT_RECEIVE,
                            transferId = transfer.id,
                            transferNumber = transfer.transferNumber,
                            gallaMovementId = "",
                            cashLedgerId = ledgerId,
                            shiftId = shiftId,
                            note = note.trim().ifBlank { "UPI payment at receive (${transfer.transferNumber})" },
                            staffId = staffId,
                            staffName = staffName,
                            datetime = now,
                            updatedAt = now,
                            needsSync = firestoreManager.isInitialized
                        )
                        cashLedgerEntries = listOf(
                            CashLedgerEntry(
                                id = ledgerId,
                                pocket = com.example.util.CashPocket.BANK.key,
                                direction = com.example.util.LedgerDirection.IN.key,
                                amount = settlement.upiPaid,
                                type = "SHOP2_UPI_IN",
                                note = "Shop 2 Transfer ${transfer.transferNumber}",
                                shiftId = shiftId,
                                createdAt = now,
                                createdByName = staffName,
                                sourceRef = paymentId,
                                pendingBalanceDelta = settlement.upiPaid,
                                updatedAt = now,
                                needsSync = true
                            )
                        )
                    }

                    val updatedTransfer = transfer.copy(
                        status = StockTransferStatus.RECEIVED,
                        itemsJson = StockTransferEngine.itemsToJson(draft.finalizedLines),
                        receivedTotalAmount = draft.receivedTotalAmount,
                        shortTotalAmount = draft.shortTotalAmount,
                        advanceAppliedAmount = settlement.advanceApplied,
                        paidCashAmount = settlement.cashPaid,
                        paidUpiAmount = settlement.upiPaid,
                        creditDueAmount = settlement.creditDue,
                        paymentChoice = settlement.paymentChoiceKey,
                        note = note.trim().ifBlank { transfer.note },
                        receivedAt = now,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    )

                    val syncedNow = canSyncWithFirestore() &&
                        isNetworkConnected() &&
                        !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

                    val finalTransfer = if (syncedNow) {
                        val cloudTransfer = updatedTransfer.copy(needsSync = false)
                        val cloudShortages = draft.shortages.map { it.copy(needsSync = false) }
                        val cloudPayment = payment?.copy(needsSync = false)
                        val cloudMovement = gallaMovement?.copy(needsSync = false)

                        val cloudRes = firestoreManager.commitStockTransferReceiveAtomically(
                            transfer = cloudTransfer,
                            shortages = cloudShortages,
                            payment = cloudPayment,
                            gallaMovement = cloudMovement,
                            cashLedgerEntries = cashLedgerEntries,
                            updatedByName = staffName
                        )
                        if (cloudRes.isFailure) {
                            return@withLock Result.failure(
                                cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to sync Shop 2 receipt to cloud")
                            )
                        }
                        val committedBalances = cloudRes.getOrNull()
                        database.withTransaction {
                            database.stockTransferDao().insertTransfer(cloudTransfer)
                            if (cloudShortages.isNotEmpty()) database.shop2ShortageDao().insertShortages(cloudShortages)
                            if (cloudPayment != null) database.shop2PaymentDao().insertPayment(cloudPayment)
                            if (cloudMovement != null) database.cashDrawerMovementDao().insertMovement(cloudMovement)
                            if (cashLedgerEntries.isNotEmpty()) {
                                val persisted = persistCashLedgerEntriesInTx(cashLedgerEntries)
                                markCashLedgerEntriesSyncedInTx(persisted, committedBalances)
                            } else if (committedBalances != null) {
                                reconcileLocalCashBalancesInTx(committedBalances)
                            }
                        }
                        cloudTransfer
                    } else {
                        val localShortages = draft.shortages.map { it.copy(needsSync = firestoreManager.isInitialized) }
                        database.withTransaction {
                            database.stockTransferDao().insertTransfer(updatedTransfer)
                            if (localShortages.isNotEmpty()) database.shop2ShortageDao().insertShortages(localShortages)
                            if (payment != null) database.shop2PaymentDao().insertPayment(payment)
                            if (gallaMovement != null) database.cashDrawerMovementDao().insertMovement(gallaMovement)
                            if (cashLedgerEntries.isNotEmpty()) {
                                persistCashLedgerEntriesInTx(cashLedgerEntries)
                            }
                        }
                        if (firestoreManager.isInitialized) {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                        updatedTransfer
                    }

                    updatePendingSyncCount()
                    Result.success(finalTransfer)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "receiveStockTransfer failed", e)
                    Result.failure(e)
                }
            }
        }
    }

    /**
     * Records an advance or due settlement payment from Shop 2 (Cash or UPI).
     * Updates Daily Galla Drawer once for Cash or Bank/UPI pocket once for UPI.
     * Never creates any Customer Khata entry, Sale, or Income/Profit entry.
     */
    suspend fun recordShop2Payment(
        paymentId: String,
        amount: Double,
        paymentMode: String,
        note: String,
        staffId: String,
        staffName: String
    ): Result<Shop2Payment> = withContext(Dispatchers.IO) {
        val cleanId = paymentId.trim().ifBlank { UUID.randomUUID().toString() }
        val safeAmount = StockTransferEngine.roundMoney(amount)
        if (safeAmount <= 0.005) {
            return@withContext Result.failure(IllegalArgumentException("Enter an amount greater than ₹0."))
        }
        val normMode = if (paymentMode.equals(Shop2PaymentMode.UPI, ignoreCase = true)) {
            Shop2PaymentMode.UPI
        } else {
            Shop2PaymentMode.CASH
        }

        shop2Mutex.withLock {
            cashPocketMutex.withLock {
                try {
                    val existing = database.shop2PaymentDao().getPaymentByIdIncludingDeleted(cleanId)
                    if (existing != null && !existing.isDeleted) {
                        return@withLock Result.success(existing)
                    }

                    val now = System.currentTimeMillis()
                    val shiftId = currentActiveShiftIdSync()
                    val deviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
                    val deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()

                    val accountBefore = StockTransferEngine.computeShop2AccountSummary(
                        transfers = database.stockTransferDao().getAllTransfersSync(),
                        payments = database.shop2PaymentDao().getAllPaymentsSync(),
                        shortages = database.shop2ShortageDao().getAllShortagesSync(),
                        charges = database.shop2ChargeDao().getAllChargesSync()
                    )
                    val paymentKind = if (accountBefore.dueAmount > 0.005) {
                        Shop2PaymentKind.DUE_SETTLEMENT
                    } else {
                        Shop2PaymentKind.ADVANCE
                    }

                    val gallaMovementId = if (normMode == Shop2PaymentMode.CASH) {
                        StockTransferEngine.gallaMovementIdForPayment(cleanId)
                    } else ""
                    val cashLedgerId = if (normMode == Shop2PaymentMode.CASH) {
                        com.example.util.CashLedgerIds.shop2PaymentCash(cleanId)
                    } else {
                        com.example.util.CashLedgerIds.shop2PaymentBank(cleanId)
                    }

                    val cleanNote = note.trim().ifBlank {
                        if (paymentKind == Shop2PaymentKind.ADVANCE) "Shop 2 Advance ($normMode)" else "Shop 2 Payment ($normMode)"
                    }
                    val payment = Shop2Payment(
                        id = cleanId,
                        amount = safeAmount,
                        paymentMode = normMode,
                        paymentKind = paymentKind,
                        transferId = "",
                        transferNumber = "",
                        gallaMovementId = gallaMovementId,
                        cashLedgerId = cashLedgerId,
                        shiftId = shiftId,
                        note = cleanNote,
                        staffId = staffId,
                        staffName = staffName,
                        datetime = now,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    )

                    val gallaMovement = if (normMode == Shop2PaymentMode.CASH) {
                        CashDrawerMovement(
                            id = gallaMovementId,
                            datetime = now,
                            type = com.example.util.GallaRegisterCalculator.MOVEMENT_SHOP2_CASH_IN,
                            amount = safeAmount,
                            note = cleanNote,
                            customerId = "",
                            customerName = "Shop 2",
                            linkedLedgerId = cleanId,
                            staffId = staffId,
                            staffName = staffName,
                            deviceId = deviceId,
                            deviceName = deviceName,
                            pocket = com.example.util.CashPocket.DRAWER.key,
                            targetPocket = "",
                            shiftId = shiftId,
                            sourceRef = gallaMovementId,
                            updatedAt = now,
                            isDeleted = false,
                            deletedAt = 0L,
                            needsSync = firestoreManager.isInitialized
                        )
                    } else null

                    val cashLedgerEntries = if (gallaMovement != null) {
                        buildMovementCashLedgerEntries(gallaMovement, shiftId)
                    } else {
                        listOf(
                            CashLedgerEntry(
                                id = cashLedgerId,
                                pocket = com.example.util.CashPocket.BANK.key,
                                direction = com.example.util.LedgerDirection.IN.key,
                                amount = safeAmount,
                                type = "SHOP2_UPI_IN",
                                note = cleanNote,
                                shiftId = shiftId,
                                createdAt = now,
                                createdByName = staffName,
                                sourceRef = cleanId,
                                pendingBalanceDelta = safeAmount,
                                updatedAt = now,
                                needsSync = true
                            )
                        )
                    }

                    val syncedNow = canSyncWithFirestore() &&
                        isNetworkConnected() &&
                        !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

                    val finalPayment = if (syncedNow) {
                        val cloudPayment = payment.copy(needsSync = false)
                        val cloudMovement = gallaMovement?.copy(needsSync = false)
                        val cloudRes = firestoreManager.commitShop2PaymentAtomically(
                            payment = cloudPayment,
                            gallaMovement = cloudMovement,
                            cashLedgerEntries = cashLedgerEntries,
                            updatedByName = staffName
                        )
                        if (cloudRes.isFailure) {
                            return@withLock Result.failure(
                                cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to sync Shop 2 payment to cloud")
                            )
                        }
                        val committedBalances = cloudRes.getOrNull()
                        database.withTransaction {
                            database.shop2PaymentDao().insertPayment(cloudPayment)
                            if (cloudMovement != null) database.cashDrawerMovementDao().insertMovement(cloudMovement)
                            val persisted = persistCashLedgerEntriesInTx(cashLedgerEntries)
                            markCashLedgerEntriesSyncedInTx(persisted, committedBalances)
                        }
                        cloudPayment
                    } else {
                        database.withTransaction {
                            database.shop2PaymentDao().insertPayment(payment)
                            if (gallaMovement != null) database.cashDrawerMovementDao().insertMovement(gallaMovement)
                            persistCashLedgerEntriesInTx(cashLedgerEntries)
                        }
                        if (firestoreManager.isInitialized) {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                        payment
                    }

                    updatePendingSyncCount()
                    Result.success(finalPayment)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "recordShop2Payment failed", e)
                    Result.failure(e)
                }
            }
        }
    }

    /**
     * Reverses an erroneous Shop 2 payment after explicit confirmation.
     * Marks payment reversed and soft-deletes/reverses its linked Galla Drawer or UPI/Bank ledger row atomically.
     */
    suspend fun reverseShop2Payment(
        paymentId: String,
        reverseReason: String,
        reversedByName: String
    ): Result<Shop2Payment> = withContext(Dispatchers.IO) {
        val cleanId = paymentId.trim()
        if (cleanId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid payment ID"))
        shop2Mutex.withLock {
            cashPocketMutex.withLock {
                try {
                    val existing = database.shop2PaymentDao().getPaymentById(cleanId)
                        ?: return@withLock Result.failure(IllegalStateException("Payment not found"))
                    if (existing.isReversed) {
                        return@withLock Result.success(existing)
                    }

                    val now = System.currentTimeMillis()
                    val reversedPayment = existing.copy(
                        isReversed = true,
                        reversedAt = now,
                        reverseReason = reverseReason.trim().ifBlank { "Reversed" },
                        reversedByName = reversedByName,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    )

                    val mvId = existing.gallaMovementId.trim().ifBlank {
                        if (existing.paymentMode.equals(Shop2PaymentMode.CASH, ignoreCase = true)) {
                            StockTransferEngine.gallaMovementIdForPayment(existing.id)
                        } else ""
                    }
                    val existingMovement = if (mvId.isNotBlank()) {
                        database.cashDrawerMovementDao().getMovementById(mvId)
                    } else null
                    val deletedMovement = existingMovement?.copy(
                        isDeleted = true,
                        deletedAt = now,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    ) ?: if (mvId.isNotBlank()) {
                        CashDrawerMovement(
                            id = mvId,
                            isDeleted = true,
                            deletedAt = now,
                            updatedAt = now,
                            needsSync = firestoreManager.isInitialized
                        )
                    } else null

                    val linkedCashEntries = buildList {
                        if (existing.cashLedgerId.isNotBlank()) {
                            database.cashLedgerDao().getEntryByIdIncludingDeleted(existing.cashLedgerId)
                                ?.takeIf { !it.isDeleted }
                                ?.let { add(it) }
                        }
                        if (mvId.isNotBlank()) {
                            addAll(database.cashLedgerDao().getEntriesBySourceRefSync(mvId))
                        }
                        addAll(database.cashLedgerDao().getEntriesBySourceRefSync(existing.id))
                    }.filter { !it.isDeleted }.distinctBy { it.id }

                    val cloudCashReversals = linkedCashEntries.map { entry ->
                        val oldSigned = if (entry.direction.equals("OUT", true)) -entry.amount else entry.amount
                        val delta = when (entry.pocket.trim().uppercase()) {
                            "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                            else -> 0.0
                        }
                        entry.copy(
                            isDeleted = true,
                            deletedAt = now,
                            updatedAt = now,
                            pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(entry.pendingBalanceDelta + delta),
                            needsSync = true
                        )
                    }

                    val syncedNow = canSyncWithFirestore() &&
                        isNetworkConnected() &&
                        !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

                    val finalPayment = if (syncedNow) {
                        val cloudPayment = reversedPayment.copy(needsSync = false)
                        val cloudRes = firestoreManager.reverseShop2PaymentAtomically(
                            reversedPayment = cloudPayment,
                            deletedMovement = deletedMovement,
                            cashLedgerReversals = cloudCashReversals,
                            updatedByName = reversedByName
                        )
                        if (cloudRes.isFailure) {
                            return@withLock Result.failure(
                                cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to reverse Shop 2 payment in cloud")
                            )
                        }
                        val committedBalances = cloudRes.getOrNull()
                        database.withTransaction {
                            database.shop2PaymentDao().insertPayment(cloudPayment)
                            if (mvId.isNotBlank()) {
                                database.cashDrawerMovementDao().deleteMovementFromSync(mvId)
                            }
                            if (linkedCashEntries.isNotEmpty()) {
                                val persisted = reverseCashLedgerEntriesInTx(linkedCashEntries, now)
                                markCashLedgerEntriesSyncedInTx(persisted, committedBalances)
                            } else if (committedBalances != null) {
                                reconcileLocalCashBalancesInTx(committedBalances)
                            }
                        }
                        cloudPayment
                    } else {
                        database.withTransaction {
                            database.shop2PaymentDao().insertPayment(reversedPayment)
                            if (mvId.isNotBlank()) {
                                database.cashDrawerMovementDao().softDeleteMovement(mvId, now)
                            }
                            if (linkedCashEntries.isNotEmpty()) {
                                reverseCashLedgerEntriesInTx(linkedCashEntries, now)
                            }
                        }
                        if (firestoreManager.isInitialized) {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                        reversedPayment
                    }

                    updatePendingSyncCount()
                    Result.success(finalPayment)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "reverseShop2Payment failed", e)
                    Result.failure(e)
                }
            }
        }
    }

    /**
     * Resolves a PENDING Short/Damaged line from a received transfer:
     * - [writeOffAsLoss] = true: logs StockOutEntry(Damaged) + Stock Loss Expense WITHOUT deducting Product.currentStock again.
     * - [writeOffAsLoss] = false: returns the short quantity back to Main Shop Product.currentStock + batches.
     */
    suspend fun resolveShop2Shortage(
        shortageId: String,
        writeOffAsLoss: Boolean,
        resolutionNote: String,
        staffId: String,
        staffName: String
    ): Result<Shop2ShortageItem> = withContext(Dispatchers.IO) {
        val cleanId = shortageId.trim()
        if (cleanId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid shortage ID"))
        shop2Mutex.withLock {
            try {
                val shortage = database.shop2ShortageDao().getShortageById(cleanId)
                    ?: return@withLock Result.failure(IllegalStateException("Short/Damaged record not found"))
                if (shortage.resolutionStatus != Shop2ShortageResolution.PENDING) {
                    return@withLock Result.success(shortage)
                }

                val now = System.currentTimeMillis()
                val noteTrim = resolutionNote.trim()

                var updatedShortage: Shop2ShortageItem
                var restoredProduct: Product? = null
                var restoredBatches: List<ProductBatch> = emptyList()
                var mirrorCatalog = false
                var stockOutEntry: StockOutEntry? = null
                var linkedExpense: Expense? = null

                if (writeOffAsLoss) {
                    val stockOutId = "stockout_shop2_${shortage.id}"
                    val expenseId = "stockout_$stockOutId"
                    val lossVal = StockTransferEngine.roundMoney(shortage.lossAmount)
                    val descNote = noteTrim.ifBlank { "Shop 2 Short/Damaged (${shortage.transferNumber})" }
                    val dateStr = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                        .format(java.util.Date(now))

                    stockOutEntry = StockOutEntry(
                        id = stockOutId,
                        productId = shortage.productId,
                        productName = shortage.productName,
                        quantity = shortage.shortQty,
                        unitType = shortage.unitType,
                        reason = com.example.util.StockOutReasonType.DAMAGED.enLabel,
                        costPrice = shortage.unitPrice,
                        costValue = lossVal,
                        countAsExpense = lossVal > 0.0,
                        linkedExpenseId = if (lossVal > 0.0) expenseId else "",
                        note = descNote,
                        datetime = now,
                        staffId = staffId,
                        staffName = staffName,
                        needsSync = firestoreManager.isInitialized
                    )
                    if (lossVal > 0.0) {
                        linkedExpense = Expense(
                            id = expenseId,
                            date = dateStr,
                            category = StockOutAccountingHelper.CATEGORY_STOCK_LOSS,
                            amount = lossVal,
                            note = StockOutAccountingHelper.buildExpenseNote(
                                userNotes = descNote,
                                productName = shortage.productName,
                                quantity = shortage.shortQty,
                                unitType = shortage.unitType
                            ),
                            paymentMode = "STOCK_OUT",
                            stockMovementId = stockOutId,
                            subReason = com.example.util.StockOutReasonType.DAMAGED.enLabel,
                            productId = shortage.productId,
                            productName = shortage.productName,
                            quantity = shortage.shortQty,
                            unitType = shortage.unitType,
                            stockOutNotes = descNote,
                            needsSync = firestoreManager.isInitialized
                        )
                    }
                    updatedShortage = shortage.copy(
                        resolutionStatus = Shop2ShortageResolution.WRITTEN_OFF,
                        resolutionNote = descNote,
                        linkedStockOutId = stockOutId,
                        resolvedAt = now,
                        resolvedByName = staffName,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    )
                } else {
                    val prod = database.productDao().getProductById(shortage.productId)
                    if (prod != null) {
                        val nextStock = StockTransferEngine.roundQty(prod.currentStock + shortage.shortQty)
                        val existingBatches = database.productBatchDao().getBatchesForProductSync(prod.id)
                        restoredBatches = StockTransferEngine.restoreToBatches(existingBatches, shortage.shortQty)
                        restoredProduct = prod.copy(currentStock = nextStock, needsSync = firestoreManager.isInitialized)
                        mirrorCatalog = shouldMirrorStockChange(prod.id, prod.currentStock, nextStock, now)
                    }
                    updatedShortage = shortage.copy(
                        resolutionStatus = Shop2ShortageResolution.RETURNED_TO_STOCK,
                        resolutionNote = noteTrim.ifBlank { "Returned to Main Shop stock" },
                        linkedStockOutId = "",
                        resolvedAt = now,
                        resolvedByName = staffName,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    )
                }

                val syncedNow = canSyncWithFirestore() &&
                    isNetworkConnected() &&
                    !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

                val finalShortage = if (syncedNow) {
                    val cloudShortage = updatedShortage.copy(needsSync = false)
                    val cloudProd = restoredProduct?.copy(needsSync = false)
                    val cloudBatches = restoredBatches.map { it.copy(needsSync = false) }
                    val cloudStockOut = stockOutEntry?.copy(needsSync = false)
                    val cloudExpense = linkedExpense?.copy(needsSync = false)

                    val cloudRes = firestoreManager.resolveShop2ShortageAtomically(
                        shortage = cloudShortage,
                        restoredProduct = cloudProd,
                        restoredBatches = cloudBatches,
                        stockOutEntry = cloudStockOut,
                        linkedExpense = cloudExpense,
                        mirrorCatalog = mirrorCatalog
                    )
                    if (cloudRes.isFailure) {
                        return@withLock Result.failure(
                            cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to sync shortage resolution to cloud")
                        )
                    }
                    if (mirrorCatalog && cloudProd != null) {
                        markCatalogSynced(listOf(cloudProd.id), now)
                    }
                    database.withTransaction {
                        database.shop2ShortageDao().insertShortage(cloudShortage)
                        if (cloudProd != null) database.productDao().insertProduct(cloudProd)
                        if (cloudBatches.isNotEmpty()) database.productBatchDao().insertBatches(cloudBatches)
                        if (cloudStockOut != null) database.stockOutDao().insertStockOut(cloudStockOut)
                        if (cloudExpense != null) database.expenseDao().insertExpense(cloudExpense)
                    }
                    cloudShortage
                } else {
                    database.withTransaction {
                        database.shop2ShortageDao().insertShortage(updatedShortage)
                        if (restoredProduct != null) database.productDao().insertProduct(restoredProduct)
                        if (restoredBatches.isNotEmpty()) database.productBatchDao().insertBatches(restoredBatches)
                        if (stockOutEntry != null) database.stockOutDao().insertStockOut(stockOutEntry)
                        if (linkedExpense != null) database.expenseDao().insertExpense(linkedExpense)
                    }
                    if (firestoreManager.isInitialized) {
                        com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                    }
                    updatedShortage
                }

                updatePendingSyncCount()
                Result.success(finalShortage)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "resolveShop2Shortage failed", e)
                Result.failure(e)
            }
        }
    }

    /**
     * Updates Shop 2 display name & WhatsApp phone number locally in DataStore and syncs
     * to `store_settings/main_store_profile` via SetOptions.merge().
     */
    suspend fun updateShop2Profile(
        shop2Name: String,
        shop2Phone: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanName = shop2Name.trim()
        val cleanPhone = shop2Phone.trim()
        com.example.data.store.StoreInfoManager.saveLocalShop2Profile(
            context = context,
            shop2Name = cleanName,
            shop2Phone = cleanPhone
        )
        if (!canSyncWithFirestore()) {
            return@withContext Result.success(Unit)
        }
        firestoreManager.pushShop2Profile(cleanName, cleanPhone)
    }

    /**
     * Records a historical Previous / Opening Due balance owed by Shop 2.
     * Strictly isolated from Inventory, Sales, P&L, Galla Drawer, Bank, Reserve, and Customer Khata.
     */
    suspend fun recordShop2OpeningDue(
        chargeId: String,
        amount: Double,
        datetimeMs: Long,
        note: String,
        staffId: String,
        staffName: String
    ): Result<Shop2Charge> = withContext(Dispatchers.IO) {
        val cleanId = chargeId.trim().ifBlank { UUID.randomUUID().toString() }
        val safeAmount = StockTransferEngine.roundMoney(amount)
        if (safeAmount <= 0.005) {
            return@withContext Result.failure(IllegalArgumentException("Enter an amount greater than ₹0."))
        }
        val now = System.currentTimeMillis()
        val eventTime = datetimeMs.takeIf { it > 0L } ?: now
        shop2Mutex.withLock {
            try {
                val existing = database.shop2ChargeDao().getChargeByIdIncludingDeleted(cleanId)
                if (existing != null && !existing.isDeleted) {
                    return@withLock Result.success(existing)
                }
                val charge = Shop2Charge(
                    id = cleanId,
                    amount = safeAmount,
                    entryKind = com.example.util.Shop2ChargeKind.OPENING_DUE,
                    sourcePocket = com.example.util.Shop2ChargeSource.NONE,
                    gallaMovementId = "",
                    cashLedgerId = "",
                    shiftId = "",
                    note = note.trim().ifBlank { "Previous opening balance due" },
                    staffId = staffId,
                    staffName = staffName,
                    datetime = eventTime,
                    updatedAt = now,
                    needsSync = firestoreManager.isInitialized
                )
                val syncedNow = canSyncWithFirestore() &&
                    isNetworkConnected() &&
                    !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)
                val finalCharge = if (syncedNow) {
                    val cloudCharge = charge.copy(needsSync = false)
                    val cloudRes = firestoreManager.commitShop2ChargeAtomically(
                        charge = cloudCharge,
                        gallaMovement = null,
                        cashLedgerEntries = emptyList(),
                        updatedByName = staffName
                    )
                    if (cloudRes.isFailure) {
                        return@withLock Result.failure(
                            cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to sync opening due to cloud")
                        )
                    }
                    database.shop2ChargeDao().insertCharge(cloudCharge)
                    cloudCharge
                } else {
                    database.shop2ChargeDao().insertCharge(charge)
                    if (firestoreManager.isInitialized) {
                        com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                    }
                    charge
                }
                updatePendingSyncCount()
                Result.success(finalCharge)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "recordShop2OpeningDue failed", e)
                Result.failure(e)
            }
        }
    }

    /**
     * Records money given from Main Shop to Shop 2 (loan / working cash), increasing Shop 2 Net Due
     * and optionally deducting the selected pocket:
     * - DRAWER -> CashDrawerMovement(MOVEMENT_SHOP2_CASH_OUT) + CashLedgerEntry(DRAWER, OUT)
     * - BANK -> CashLedgerEntry(BANK, OUT)
     * - RESERVE -> CashLedgerEntry(RESERVE, OUT)
     * - OUTSIDE -> ledger-only (no cash pocket deducted)
     */
    suspend fun recordShop2CashGiven(
        chargeId: String,
        amount: Double,
        sourcePocket: String,
        shop2DisplayName: String,
        note: String,
        staffId: String,
        staffName: String
    ): Result<Shop2Charge> = withContext(Dispatchers.IO) {
        val cleanId = chargeId.trim().ifBlank { UUID.randomUUID().toString() }
        val safeAmount = StockTransferEngine.roundMoney(amount)
        if (safeAmount <= 0.005) {
            return@withContext Result.failure(IllegalArgumentException("Enter an amount greater than ₹0."))
        }
        val normSource = when (sourcePocket.trim().uppercase(java.util.Locale.ROOT)) {
            com.example.util.Shop2ChargeSource.DRAWER -> com.example.util.Shop2ChargeSource.DRAWER
            com.example.util.Shop2ChargeSource.BANK -> com.example.util.Shop2ChargeSource.BANK
            com.example.util.Shop2ChargeSource.RESERVE -> com.example.util.Shop2ChargeSource.RESERVE
            else -> com.example.util.Shop2ChargeSource.OUTSIDE
        }
        val targetShop = shop2DisplayName.trim().ifBlank { "Shop 2" }

        shop2Mutex.withLock {
            cashPocketMutex.withLock {
                try {
                    val existing = database.shop2ChargeDao().getChargeByIdIncludingDeleted(cleanId)
                    if (existing != null && !existing.isDeleted) {
                        return@withLock Result.success(existing)
                    }
                    val now = System.currentTimeMillis()
                    val shiftId = currentActiveShiftIdSync()
                    val deviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context)
                    val deviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()
                    val cleanNote = note.trim().ifBlank { "Cash given to $targetShop" }

                    val mvId = if (normSource == com.example.util.Shop2ChargeSource.DRAWER) {
                        StockTransferEngine.gallaMovementIdForCharge(cleanId)
                    } else ""
                    val cashLedgerId = when (normSource) {
                        com.example.util.Shop2ChargeSource.DRAWER,
                        com.example.util.Shop2ChargeSource.BANK,
                        com.example.util.Shop2ChargeSource.RESERVE -> com.example.util.CashLedgerIds.shop2ChargeOut(cleanId)
                        else -> ""
                    }

                    val charge = Shop2Charge(
                        id = cleanId,
                        amount = safeAmount,
                        entryKind = com.example.util.Shop2ChargeKind.CASH_GIVEN,
                        sourcePocket = normSource,
                        gallaMovementId = mvId,
                        cashLedgerId = cashLedgerId,
                        shiftId = shiftId,
                        note = cleanNote,
                        staffId = staffId,
                        staffName = staffName,
                        datetime = now,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    )

                    val gallaMovement = if (normSource == com.example.util.Shop2ChargeSource.DRAWER) {
                        CashDrawerMovement(
                            id = mvId,
                            datetime = now,
                            type = com.example.util.GallaRegisterCalculator.MOVEMENT_SHOP2_CASH_OUT,
                            amount = safeAmount,
                            note = cleanNote,
                            customerId = "",
                            customerName = targetShop,
                            linkedLedgerId = cleanId,
                            staffId = staffId,
                            staffName = staffName,
                            deviceId = deviceId,
                            deviceName = deviceName,
                            pocket = com.example.util.CashPocket.DRAWER.key,
                            targetPocket = "",
                            shiftId = shiftId,
                            sourceRef = mvId,
                            updatedAt = now,
                            isDeleted = false,
                            deletedAt = 0L,
                            needsSync = firestoreManager.isInitialized
                        )
                    } else null

                    val cashLedgerEntries = when (normSource) {
                        com.example.util.Shop2ChargeSource.DRAWER -> {
                            gallaMovement?.let { buildMovementCashLedgerEntries(it, shiftId) }.orEmpty()
                        }
                        com.example.util.Shop2ChargeSource.BANK -> listOf(
                            CashLedgerEntry(
                                id = cashLedgerId,
                                pocket = com.example.util.CashPocket.BANK.key,
                                direction = com.example.util.LedgerDirection.OUT.key,
                                amount = safeAmount,
                                type = "SHOP2_BANK_OUT",
                                note = "$targetShop — $cleanNote",
                                shiftId = shiftId,
                                createdAt = now,
                                createdByName = staffName,
                                sourceRef = cleanId,
                                pendingBalanceDelta = -safeAmount,
                                updatedAt = now,
                                needsSync = true
                            )
                        )
                        com.example.util.Shop2ChargeSource.RESERVE -> listOf(
                            CashLedgerEntry(
                                id = cashLedgerId,
                                pocket = com.example.util.CashPocket.RESERVE.key,
                                direction = com.example.util.LedgerDirection.OUT.key,
                                amount = safeAmount,
                                type = "SHOP2_RESERVE_OUT",
                                note = "$targetShop — $cleanNote",
                                shiftId = shiftId,
                                createdAt = now,
                                createdByName = staffName,
                                sourceRef = cleanId,
                                pendingBalanceDelta = -safeAmount,
                                updatedAt = now,
                                needsSync = true
                            )
                        )
                        else -> emptyList()
                    }

                    val syncedNow = canSyncWithFirestore() &&
                        isNetworkConnected() &&
                        !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

                    val finalCharge = if (syncedNow) {
                        val cloudCharge = charge.copy(needsSync = false)
                        val cloudMovement = gallaMovement?.copy(needsSync = false)
                        val cloudRes = firestoreManager.commitShop2ChargeAtomically(
                            charge = cloudCharge,
                            gallaMovement = cloudMovement,
                            cashLedgerEntries = cashLedgerEntries,
                            updatedByName = staffName
                        )
                        if (cloudRes.isFailure) {
                            return@withLock Result.failure(
                                cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to sync Shop 2 money given to cloud")
                            )
                        }
                        val committedBalances = cloudRes.getOrNull()
                        database.withTransaction {
                            database.shop2ChargeDao().insertCharge(cloudCharge)
                            if (cloudMovement != null) database.cashDrawerMovementDao().insertMovement(cloudMovement)
                            if (cashLedgerEntries.isNotEmpty()) {
                                val persisted = persistCashLedgerEntriesInTx(cashLedgerEntries)
                                markCashLedgerEntriesSyncedInTx(persisted, committedBalances)
                            } else if (committedBalances != null) {
                                reconcileLocalCashBalancesInTx(committedBalances)
                            }
                        }
                        cloudCharge
                    } else {
                        database.withTransaction {
                            database.shop2ChargeDao().insertCharge(charge)
                            if (gallaMovement != null) database.cashDrawerMovementDao().insertMovement(gallaMovement)
                            if (cashLedgerEntries.isNotEmpty()) {
                                persistCashLedgerEntriesInTx(cashLedgerEntries)
                            }
                        }
                        if (firestoreManager.isInitialized) {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                        charge
                    }

                    updatePendingSyncCount()
                    Result.success(finalCharge)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "recordShop2CashGiven failed", e)
                    Result.failure(e)
                }
            }
        }
    }

    /**
     * Reverses an Opening Due or Money Given charge after confirmation, restoring
     * the linked Galla Drawer movement or Bank/Reserve pocket balance atomically.
     */
    suspend fun reverseShop2Charge(
        chargeId: String,
        reverseReason: String,
        reversedByName: String
    ): Result<Shop2Charge> = withContext(Dispatchers.IO) {
        val cleanId = chargeId.trim()
        if (cleanId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid entry ID"))
        shop2Mutex.withLock {
            cashPocketMutex.withLock {
                try {
                    val existing = database.shop2ChargeDao().getChargeById(cleanId)
                        ?: return@withLock Result.failure(IllegalStateException("Entry not found"))
                    if (existing.isReversed) {
                        return@withLock Result.success(existing)
                    }

                    val now = System.currentTimeMillis()
                    val reversedCharge = existing.copy(
                        isReversed = true,
                        reversedAt = now,
                        reverseReason = reverseReason.trim().ifBlank { "Reversed" },
                        reversedByName = reversedByName,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    )

                    val mvId = existing.gallaMovementId.trim().ifBlank {
                        if (existing.sourcePocket.equals(com.example.util.Shop2ChargeSource.DRAWER, ignoreCase = true)) {
                            StockTransferEngine.gallaMovementIdForCharge(existing.id)
                        } else ""
                    }
                    val existingMovement = if (mvId.isNotBlank()) {
                        database.cashDrawerMovementDao().getMovementById(mvId)
                    } else null
                    val deletedMovement = existingMovement?.copy(
                        isDeleted = true,
                        deletedAt = now,
                        updatedAt = now,
                        needsSync = firestoreManager.isInitialized
                    ) ?: if (mvId.isNotBlank()) {
                        CashDrawerMovement(
                            id = mvId,
                            isDeleted = true,
                            deletedAt = now,
                            updatedAt = now,
                            needsSync = firestoreManager.isInitialized
                        )
                    } else null

                    val linkedCashEntries = buildList {
                        if (existing.cashLedgerId.isNotBlank()) {
                            database.cashLedgerDao().getEntryByIdIncludingDeleted(existing.cashLedgerId)
                                ?.takeIf { !it.isDeleted }
                                ?.let { add(it) }
                        }
                        if (mvId.isNotBlank()) {
                            addAll(database.cashLedgerDao().getEntriesBySourceRefSync(mvId))
                        }
                        addAll(database.cashLedgerDao().getEntriesBySourceRefSync(existing.id))
                    }.filter { !it.isDeleted }.distinctBy { it.id }

                    val cloudCashReversals = linkedCashEntries.map { entry ->
                        val oldSigned = if (entry.direction.equals("OUT", true)) -entry.amount else entry.amount
                        val delta = when (entry.pocket.trim().uppercase()) {
                            "RESERVE", "BANK" -> com.example.util.BillDiscountCalculator.round2(-oldSigned)
                            else -> 0.0
                        }
                        entry.copy(
                            isDeleted = true,
                            deletedAt = now,
                            updatedAt = now,
                            pendingBalanceDelta = com.example.util.BillDiscountCalculator.round2(entry.pendingBalanceDelta + delta),
                            needsSync = true
                        )
                    }

                    val syncedNow = canSyncWithFirestore() &&
                        isNetworkConnected() &&
                        !com.example.util.QuotaCircuitBreaker.isQuotaPaused(context)

                    val finalCharge = if (syncedNow) {
                        val cloudCharge = reversedCharge.copy(needsSync = false)
                        val cloudRes = firestoreManager.reverseShop2ChargeAtomically(
                            reversedCharge = cloudCharge,
                            deletedMovement = deletedMovement,
                            cashLedgerReversals = cloudCashReversals,
                            updatedByName = reversedByName
                        )
                        if (cloudRes.isFailure) {
                            return@withLock Result.failure(
                                cloudRes.exceptionOrNull() ?: IllegalStateException("Failed to reverse Shop 2 entry in cloud")
                            )
                        }
                        val committedBalances = cloudRes.getOrNull()
                        database.withTransaction {
                            database.shop2ChargeDao().insertCharge(cloudCharge)
                            if (mvId.isNotBlank()) {
                                database.cashDrawerMovementDao().deleteMovementFromSync(mvId)
                            }
                            if (linkedCashEntries.isNotEmpty()) {
                                val persisted = reverseCashLedgerEntriesInTx(linkedCashEntries, now)
                                markCashLedgerEntriesSyncedInTx(persisted, committedBalances)
                            } else if (committedBalances != null) {
                                reconcileLocalCashBalancesInTx(committedBalances)
                            }
                        }
                        cloudCharge
                    } else {
                        database.withTransaction {
                            database.shop2ChargeDao().insertCharge(reversedCharge)
                            if (mvId.isNotBlank()) {
                                database.cashDrawerMovementDao().softDeleteMovement(mvId, now)
                            }
                            if (linkedCashEntries.isNotEmpty()) {
                                reverseCashLedgerEntriesInTx(linkedCashEntries, now)
                            }
                        }
                        if (firestoreManager.isInitialized) {
                            com.example.data.sync.SyncWorker.enqueueOneTimeSync(context)
                        }
                        reversedCharge
                    }

                    updatePendingSyncCount()
                    Result.success(finalCharge)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "reverseShop2Charge failed", e)
                    Result.failure(e)
                }
            }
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

        fun stopSyncIfInitialized(stoppedForAuthChange: Boolean = false) {
            INSTANCE?.stopSync(stoppedForAuthChange = stoppedForAuthChange)
        }
    }
}
